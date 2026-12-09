package com.rpis.backend.service;

import com.rpis.backend.dto.OvcafProposalFilterOptions;
import com.rpis.backend.dto.OvcafProposalPageResponse;
import com.rpis.backend.dto.OvcafProposalResponse;
import com.rpis.backend.dto.OvcafReportsSummaryResponse;
import com.rpis.backend.dto.OvcafValidationRequest;
import com.rpis.backend.model.OvcafValidation;
import com.rpis.backend.model.Proposal;
import com.rpis.backend.model.ProposalBudget;
import com.rpis.backend.model.ProposalStatusHistory;
import com.rpis.backend.model.User;
import com.rpis.backend.model.UserRoles;
import com.rpis.backend.repository.OvcafValidationRepository;
import com.rpis.backend.repository.ProposalRepository;
import com.rpis.backend.repository.ProposalStatusHistoryRepository;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.security.CurrentUser;
import com.rpis.backend.util.NotificationEvent;
import com.rpis.backend.util.NotificationTypes;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OvcafService {

    /**
     * Proposals OVCAF may open. A draft (or a proposal still in an earlier review stage)
     * must not be reachable through the OVCAF detail route, even by guessing its id.
     * The allow-list lives on {@link CurrentUser} so the proposal routes agree.
     */
    private static final Set<String> OVCAF_DETAIL_STATUSES = CurrentUser.OVCAF_VISIBLE_STATUSES;

    /**
     * The statuses the proposals page lists, in workflow order. OVCAF receives a
     * proposal only when OVCRIGE routes it to budget validation (Path A): it validates
     * the budget at FOR_OVCAF_APPROVAL and then forwards the proposal to the
     * Chancellor's Office (FOR_OC_APPROVAL). READY_FOR_RELEASE and RELEASED are the
     * legacy post-OC fund-release states and are still listed so old records keep
     * their history.
     */
    private static final List<String> OVCAF_LIST_STATUSES = List.of(
            "FOR_OVCAF_APPROVAL", "FOR_OC_APPROVAL", "READY_FOR_RELEASE", "APPROVED", "RELEASED");

    /** The six financial-validation checklist items and the label shown to the reviewer. */
    private static final Map<String, String> CHECKLIST_LABELS;
    static {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("budgetComplete", "Line-Item Budget is complete and matches all pages");
        labels.put("budgetComputationCorrect", "Budget computations are mathematically correct");
        labels.put("supportingDocsComplete", "All supporting financial files are attached and verified");
        labels.put("expensesReasonable", "Proposed expenses are reasonable and justified");
        labels.put("fundingSourceIdentified", "Funding source is officially identified and compliant");
        labels.put("complianceVerified",
                "Compliance with standard government/university funding guidelines verified");
        CHECKLIST_LABELS = Collections.unmodifiableMap(labels);
    }

    private static final String CHECKLIST_INCOMPLETE_MESSAGE =
            "Complete every financial validation checklist item before approving. Missing: ";
    private static final String REMARKS_REQUIRED_MESSAGE =
            "Remarks are required when returning or rejecting a proposal.";
    private static final int REMARKS_MAX_LENGTH = 2000;

    private final ProposalRepository proposalRepository;
    private final OvcafValidationRepository validationRepository;
    private final UserRepository userRepository;
    private final ProposalStatusHistoryRepository statusHistoryRepository;
    private final NotificationService notificationService;
    private final ProposalNotificationPolicy notificationPolicy;
    private final CurrentUser currentUser;

    /**
     * Get all proposals that are pending OVCAF review
     * Statuses: FOR_OVCAF_APPROVAL, APPROVED (awaiting budget processing)
     */
    public List<OvcafProposalResponse> getProposalsForOvcaf() {
        List<Proposal> proposals = loadOvcafVisibleProposals();
        Map<Long, LocalDateTime> receipts = receiptDates(proposals);
        proposals.sort(receivedAtComparator(receipts, true)
                .thenComparing(Proposal::getId, Comparator.nullsLast(Comparator.reverseOrder())));
        return proposals.stream()
                .map(proposal -> mapToResponse(proposal, receivedAtOf(proposal, receipts)))
                .collect(Collectors.toList());
    }

    /**
     * Get proposals pending validation (FOR_OVCAF_APPROVAL status only)
     */
    public List<OvcafProposalResponse> getPendingValidationProposals() {
        List<Proposal> proposals = proposalRepository.findByStatus("FOR_OVCAF_APPROVAL").stream()
                // Only OVCRIGE creates this status, by routing a REC-approved proposal
                // to OVCAF. A record that carries it without that classification is a
                // legacy leftover and is not presented as newly received.
                .filter(OvcafService::isBudgetRouteProposal)
                .collect(Collectors.toCollection(ArrayList::new));
        Map<Long, LocalDateTime> receipts = receiptDates(proposals);
        proposals.sort(receivedAtComparator(receipts, true)
                .thenComparing(Proposal::getId, Comparator.nullsLast(Comparator.reverseOrder())));
        return proposals.stream()
                .map(proposal -> mapToResponse(proposal, receivedAtOf(proposal, receipts)))
                .collect(Collectors.toList());
    }

    /**
     * One page of the OVCAF proposals page. Filtering, ordering and pagination happen on
     * the server so the page shows the same data regardless of client state.
     */
    @Transactional(readOnly = true)
    public OvcafProposalPageResponse getProposalPage(String search, String status, String college,
            String program, String sortBy, String sortDir, int page, int size) {
        List<Proposal> visible = loadOvcafVisibleProposals();
        Map<Long, LocalDateTime> receipts = receiptDates(visible);
        OvcafProposalFilterOptions options = filterOptions(visible);

        String keyword = trimToNull(search) == null ? null : search.trim().toLowerCase(Locale.ROOT);
        String statusFilter = trimToNull(status);
        String collegeFilter = trimToNull(college);
        String programFilter = trimToNull(program);

        List<Proposal> filtered = visible.stream()
                .filter(p -> statusFilter == null
                        || normaliseStatus(p.getStatus()).equals(normaliseStatus(statusFilter)))
                .filter(p -> collegeFilter == null || matches(p.getCollege(), collegeFilter))
                .filter(p -> programFilter == null || matches(p.getProgramTitle(), programFilter))
                .filter(p -> keyword == null || matchesSearch(p, keyword))
                .collect(Collectors.toCollection(ArrayList::new));

        boolean descending = !"asc".equalsIgnoreCase(trimToNull(sortDir) == null ? "desc" : sortDir.trim());
        filtered.sort(comparatorFor(sortBy, receipts, descending)
                .thenComparing(Proposal::getId, Comparator.nullsLast(Comparator.reverseOrder())));

        int safeSize = Math.min(Math.max(size, 1), 100);
        int totalItems = filtered.size();
        int totalPages = Math.max(1, (int) Math.ceil(totalItems / (double) safeSize));
        int safePage = Math.min(Math.max(page, 1), totalPages);
        int from = Math.min((safePage - 1) * safeSize, totalItems);
        int to = Math.min(from + safeSize, totalItems);

        List<OvcafProposalResponse> items = filtered.subList(from, to).stream()
                .map(proposal -> mapToResponse(proposal, receivedAtOf(proposal, receipts)))
                .collect(Collectors.toList());

        OvcafProposalPageResponse response = new OvcafProposalPageResponse();
        response.setItems(items);
        response.setPage(safePage);
        response.setSize(safeSize);
        response.setTotalItems(totalItems);
        response.setTotalPages(totalPages);
        response.setFilterOptions(options);
        return response;
    }

    /** The OVCAF-visible proposals, newest receipt first. */
    private List<Proposal> loadOvcafVisibleProposals() {
        return proposalRepository.findByStatusIn(OVCAF_LIST_STATUSES).stream()
                // OVCAF only sees the budget route (Path A). A proposal OVCRIGE sent
                // straight to OC has needs_budget=false and must never appear as
                // OVCAF's, even though both paths pass through FOR_OC_APPROVAL.
                .filter(OvcafService::isBudgetRouteProposal)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    /** Real receipt events; the first (oldest) row per proposal wins. */
    private Map<Long, LocalDateTime> receiptDates(List<Proposal> proposals) {
        if (proposals.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = proposals.stream().map(Proposal::getId).filter(Objects::nonNull).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, LocalDateTime> receipts = new HashMap<>();
        for (ProposalStatusHistory row : statusHistoryRepository.findOvcafReceiptEvents(ids)) {
            if (row.getProposal() != null && row.getProposal().getId() != null) {
                receipts.putIfAbsent(row.getProposal().getId(), row.getChangedAt());
            }
        }
        return receipts;
    }

    /** The actual moment OVCAF received the proposal; its last update is the fallback. */
    private static LocalDateTime receivedAtOf(Proposal proposal, Map<Long, LocalDateTime> receipts) {
        LocalDateTime event = proposal.getId() == null ? null : receipts.get(proposal.getId());
        return event != null ? event : proposal.getUpdatedAt();
    }

    private LocalDateTime receivedAtFor(Proposal proposal) {
        if (proposal == null || proposal.getId() == null) {
            return proposal == null ? null : proposal.getUpdatedAt();
        }
        List<ProposalStatusHistory> rows =
                statusHistoryRepository.findOvcafReceiptEvents(List.of(proposal.getId()));
        if (!rows.isEmpty()) {
            return rows.get(0).getChangedAt();
        }
        return proposal.getUpdatedAt();
    }

    private static Comparator<Proposal> receivedAtComparator(Map<Long, LocalDateTime> receipts,
            boolean descending) {
        Comparator<LocalDateTime> order =
                descending ? Comparator.reverseOrder() : Comparator.naturalOrder();
        return Comparator.comparing(
                (Proposal p) -> receivedAtOf(p, receipts),
                Comparator.nullsLast(order));
    }

    private Comparator<Proposal> comparatorFor(String sortBy, Map<Long, LocalDateTime> receipts,
            boolean descending) {
        String key = trimToNull(sortBy) == null ? "receivedAt" : sortBy.trim();
        return switch (key) {
            case "documentId" -> textComparator(Proposal::getDocumentId, descending);
            case "projectTitle" -> textComparator(Proposal::getProjectTitle, descending);
            case "projectLeader" -> textComparator(Proposal::getProjectLeader, descending);
            case "college" -> textComparator(Proposal::getCollege, descending);
            case "status" -> textComparator(Proposal::getStatus, descending);
            default -> receivedAtComparator(receipts, descending);
        };
    }

    private static Comparator<Proposal> textComparator(java.util.function.Function<Proposal, String> value,
            boolean descending) {
        Comparator<String> order = descending ? Comparator.reverseOrder() : Comparator.naturalOrder();
        return Comparator.comparing(
                proposal -> {
                    String text = value.apply(proposal);
                    return text == null ? null : text.toLowerCase(Locale.ROOT);
                },
                Comparator.nullsLast(order));
    }

    private static boolean matchesSearch(Proposal proposal, String keyword) {
        return contains(proposal.getDocumentId(), keyword)
                || contains(proposal.getProposalCode(), keyword)
                || contains(proposal.getProjectTitle(), keyword)
                || contains(proposal.getProjectLeader(), keyword)
                || contains(proposal.getCollege(), keyword)
                || contains(proposal.getProgramTitle(), keyword);
    }

    private static boolean contains(String value, String keyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(keyword);
    }

    private static boolean matches(String value, String expected) {
        return value != null && value.trim().equalsIgnoreCase(expected.trim());
    }

    private static OvcafProposalFilterOptions filterOptions(List<Proposal> proposals) {
        Set<String> statuses = new LinkedHashSet<>();
        for (String status : OVCAF_LIST_STATUSES) {
            if (proposals.stream().anyMatch(p -> status.equals(normaliseStatus(p.getStatus())))) {
                statuses.add(status);
            }
        }
        List<String> colleges = proposals.stream()
                .map(Proposal::getCollege)
                .map(OvcafService::trimToNull)
                .filter(Objects::nonNull)
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
        List<String> programs = proposals.stream()
                .map(Proposal::getProgramTitle)
                .map(OvcafService::trimToNull)
                .filter(Objects::nonNull)
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
        return new OvcafProposalFilterOptions(new ArrayList<>(statuses), colleges, programs);
    }

    /**
     * Get complete proposal details for OVCAF review
     */
    public OvcafProposalResponse getProposalDetails(Long proposalId) {
        Proposal proposal = proposalRepository.findById(proposalId)
                .orElseThrow(() -> new IllegalArgumentException("Proposal not found: " + proposalId));
        // Same visibility rule as the listing: a draft or a proposal that is not on the
        // budget route is reported as not found, so its content is never exposed here.
        if (proposal.getStatus() == null
                || !OVCAF_DETAIL_STATUSES.contains(proposal.getStatus().toUpperCase(Locale.ROOT))
                || !isBudgetRouteProposal(proposal)) {
            throw new IllegalArgumentException("Proposal not found: " + proposalId);
        }
        return mapToResponse(proposal, receivedAtFor(proposal));
    }

    /**
     * Submit validation decision for a proposal
     */
    @Transactional
    public OvcafValidation submitValidation(Long proposalId, OvcafValidationRequest request) {
        Proposal proposal = proposalRepository.findById(proposalId)
                .orElseThrow(() -> new IllegalArgumentException("Proposal not found: " + proposalId));

        // OVCAF's validation is a separate institutional act from the Chancellor's. It
        // is only valid for a proposal OVCRIGE routed to budget validation, and only
        // while the proposal is actually awaiting budget evaluation - so a repeated or
        // stale request can never overwrite an earlier OVCAF record or advance a
        // proposal that has already moved on.
        if (Boolean.FALSE.equals(proposal.getNeedsBudget())) {
            throw new IllegalStateException(
                    "OVCAF only validates budgets for proposals forwarded by OVCRIGE for budget validation.");
        }
        requireAwaitingBudgetEvaluation(proposal);

        String decision = request.getDecision();
        if (!"APPROVED_ENDORSED".equals(decision)
                && !"RETURNED_FOR_REVISION".equals(decision)
                && !"REJECTED".equals(decision)) {
            throw new IllegalArgumentException(
                    "Unknown OVCAF decision. Use APPROVED_ENDORSED, RETURNED_FOR_REVISION or REJECTED.");
        }

        String remarks = normaliseRemarks(request.getRemarks());

        // The checklist certifies a budget that is being approved; it is not a
        // precondition for returning or rejecting an incomplete budget, which needs a
        // written reason instead. The backend enforces both rules independently of the
        // form.
        if ("APPROVED_ENDORSED".equals(decision)) {
            requireCompleteChecklist(request);
        } else {
            requireRemarks(remarks);
        }

        User validator = null;
        if (request.getValidatedById() != null) {
            validator = userRepository.findById(request.getValidatedById())
                    .orElse(null);
        }

        String fromStatus = normaliseStatus(proposal.getStatus());
        String returnedByName = actorName(validator, request.getValidatedById());

        OvcafValidation validation = new OvcafValidation();
        validation.setProposal(proposal);
        validation.setValidatedBy(validator);
        validation.setValidatedAt(LocalDateTime.now());
        validation.setDecision(request.getDecision());
        validation.setRemarks(remarks);

        // Set checklist values
        validation.setBudgetComplete(Boolean.TRUE.equals(request.getBudgetComplete()));
        validation.setBudgetComputationCorrect(Boolean.TRUE.equals(request.getBudgetComputationCorrect()));
        validation.setSupportingDocsComplete(Boolean.TRUE.equals(request.getSupportingDocsComplete()));
        validation.setExpensesReasonable(Boolean.TRUE.equals(request.getExpensesReasonable()));
        validation.setFundingSourceIdentified(Boolean.TRUE.equals(request.getFundingSourceIdentified()));
        validation.setComplianceVerified(Boolean.TRUE.equals(request.getComplianceVerified()));

        // Update proposal status based on decision
        switch (decision) {
            case "APPROVED_ENDORSED":
                // The budget is validated. OC is the final approving authority in both
                // paths, so the proposal is handed to the Chancellor's Office - OVCAF
                // never approves a proposal for implementation itself. needs_budget is
                // pinned true so the record is never reclassified onto the no-budget
                // path after budget validation.
                validation.setBudgetEndorsed(true);
                validation.setBudgetEndorsedAt(LocalDateTime.now());
                proposal.setNeedsBudget(Boolean.TRUE);
                proposal.setStatus("FOR_OC_APPROVAL");
                break;
            case "RETURNED_FOR_REVISION":
                // The reviewing office returns the proposal to ORPS, which owns the
                // revision hand-off to the proponent. This is the same routing the
                // OVCRIGE return uses, so the record enters the existing RPS queue.
                proposal.setStatus("RETURNED_TO_RPS");
                proposal.setRemarks(remarks);
                applyReturnRouting(proposal, "REVISION", remarks, validator, request.getValidatedById(),
                        returnedByName);
                break;
            case "REJECTED":
                // A rejection is also a hand-off: ORPS records the final decision and
                // notifies the proponent. It is never a direct OVCAF -> Proponent move.
                proposal.setStatus("RETURNED_TO_RPS");
                proposal.setRemarks(remarks);
                applyReturnRouting(proposal, "REJECTION", remarks, validator, request.getValidatedById(),
                        returnedByName);
                break;
            default:
                break;
        }

        proposalRepository.save(proposal);
        OvcafValidation saved = validationRepository.save(validation);

        String toStatus = normaliseStatus(proposal.getStatus());
        if (!toStatus.equals(fromStatus)) {
            recordStatusChange(proposal, fromStatus, toStatus, remarks, validator,
                    request.getValidatedById());
        }

        // The notification recipients follow the hand-off: an approval tells the
        // proponent, ORPS and OC; a return/rejection tells ORPS only, because ORPS owns
        // the next step.
        switch (decision) {
            case "APPROVED_ENDORSED" -> notificationPolicy.notifyOvcafBudgetApproved(proposal);
            case "RETURNED_FOR_REVISION" -> notificationPolicy.notifyOvcafReturned(proposal, remarks);
            case "REJECTED" -> notificationPolicy.notifyRpsRejectionReturned(proposal, remarks, "OVCAF");
            default -> {
                // No decision, no notification.
            }
        }

        return saved;
    }

    /** Stores the office-return metadata the RPS revision/rejection workflow reads. */
    private void applyReturnRouting(Proposal proposal, String returnKind, String remarks,
            User actor, Long suppliedActorId, String actorName) {
        proposal.setReturnRemarks(remarks);
        proposal.setReturnedByOffice(UserRoles.OVCAF);
        proposal.setReturnKind(returnKind);
        proposal.setReturnedAt(LocalDateTime.now());
        Long actorId = actor != null ? actor.getId() : suppliedActorId;
        if (actorId == null) {
            actorId = currentUser.getUserId();
        }
        proposal.setReturnedByUserId(actorId);
        proposal.setReturnedByName(actorName);
    }

    /** The six-item checklist must be fully verified before a budget is approved. */
    private static void requireCompleteChecklist(OvcafValidationRequest request) {
        List<String> missing = new ArrayList<>();
        if (!Boolean.TRUE.equals(request.getBudgetComplete())) missing.add(CHECKLIST_LABELS.get("budgetComplete"));
        if (!Boolean.TRUE.equals(request.getBudgetComputationCorrect())) {
            missing.add(CHECKLIST_LABELS.get("budgetComputationCorrect"));
        }
        if (!Boolean.TRUE.equals(request.getSupportingDocsComplete())) {
            missing.add(CHECKLIST_LABELS.get("supportingDocsComplete"));
        }
        if (!Boolean.TRUE.equals(request.getExpensesReasonable())) missing.add(CHECKLIST_LABELS.get("expensesReasonable"));
        if (!Boolean.TRUE.equals(request.getFundingSourceIdentified())) {
            missing.add(CHECKLIST_LABELS.get("fundingSourceIdentified"));
        }
        if (!Boolean.TRUE.equals(request.getComplianceVerified())) missing.add(CHECKLIST_LABELS.get("complianceVerified"));
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException(CHECKLIST_INCOMPLETE_MESSAGE + String.join("; ", missing) + ".");
        }
    }

    /** A return or rejection must state why. */
    private static void requireRemarks(String remarks) {
        if (remarks == null || remarks.isBlank()) {
            throw new IllegalArgumentException(REMARKS_REQUIRED_MESSAGE);
        }
    }

    private static String normaliseRemarks(String remarks) {
        String trimmed = trimToNull(remarks);
        if (trimmed == null) {
            return null;
        }
        return trimmed.length() > REMARKS_MAX_LENGTH
                ? trimmed.substring(0, REMARKS_MAX_LENGTH).trim()
                : trimmed;
    }

    /** The reviewer's name, with the authenticated account as the fallback. */
    private String actorName(User actor, Long suppliedActorId) {
        if (actor != null) {
            return actor.getName();
        }
        Long actorId = suppliedActorId != null ? suppliedActorId : currentUser.getUserId();
        if (actorId == null) {
            return null;
        }
        return userRepository.findById(actorId).map(User::getName).orElse(null);
    }

    /** Records one audited transition; the caller must already be in a transaction. */
    private void recordStatusChange(Proposal proposal, String fromStatus, String toStatus,
            String remarks, User actor, Long suppliedActorId) {
        ProposalStatusHistory entry = new ProposalStatusHistory();
        entry.setProposal(proposal);
        entry.setFromStatus(com.rpis.backend.util.ProposalStatus.optionalSupportedStatus(fromStatus));
        entry.setToStatus(com.rpis.backend.util.ProposalStatus.requireSupportedStatus(toStatus));
        Long actorId = actor != null ? actor.getId() : suppliedActorId;
        if (actorId == null) {
            actorId = currentUser.getUserId();
        }
        entry.setActorUserId(actorId);
        entry.setActorRole(UserRoles.OVCAF);
        entry.setActorName(actorName(actor, suppliedActorId));
        entry.setRemarks(remarks);
        entry.setSource(ProposalStatusHistory.SOURCE_APPLICATION);
        entry.setChangedAt(LocalDateTime.now());
        statusHistoryRepository.save(entry);
    }

    /**
     * Endorse budget - record OVCAF's budget approval and hand the proposal to the
     * Chancellor's Office for final approval (the SO is issued by OC, after OVCAF).
     */
    @Transactional
    public Proposal endorseBudget(Long proposalId, Long endorsedById) {
        Proposal proposal = proposalRepository.findById(proposalId)
                .orElseThrow(() -> new IllegalArgumentException("Proposal not found: " + proposalId));

        // Same rules as submitValidation: OVCAF may only act on a proposal OVCRIGE
        // routed to budget validation, and only while it awaits budget evaluation.
        if (Boolean.FALSE.equals(proposal.getNeedsBudget())) {
            throw new IllegalStateException(
                    "OVCAF only validates budgets for proposals forwarded by OVCRIGE for budget validation.");
        }
        requireAwaitingBudgetEvaluation(proposal);

        String fromStatus = normaliseStatus(proposal.getStatus());

        // Get or create validation record
        OvcafValidation validation = validationRepository
                .findTopByProposalIdOrderByCreatedAtDesc(proposalId)
                .orElseGet(() -> {
                    OvcafValidation v = new OvcafValidation();
                    v.setProposal(proposal);
                    return v;
                });

        validation.setBudgetEndorsed(true);
        validation.setBudgetEndorsedAt(LocalDateTime.now());
        User endorser = null;
        if (validation.getDecision() == null) {
            // The endorsement is OVCAF's budget approval. Recording the decision keeps
            // the reporting-eligibility check (which requires an APPROVED_ENDORSED
            // record) consistent with the proposal's approved-for-implementation status.
            validation.setDecision("APPROVED_ENDORSED");
            validation.setValidatedAt(LocalDateTime.now());
        }
        if (endorsedById != null) {
            endorser = userRepository.findById(endorsedById).orElse(null);
            validation.setValidatedBy(endorser);
        }
        validationRepository.save(validation);

        // The budget is validated: the proposal now awaits OC's final approval, which
        // also issues the Special Order. OVCAF never approves it for implementation.
        proposal.setNeedsBudget(Boolean.TRUE);
        proposal.setStatus("FOR_OC_APPROVAL");
        Proposal saved = proposalRepository.save(proposal);

        if (!"FOR_OC_APPROVAL".equals(fromStatus)) {
            recordStatusChange(saved, fromStatus, "FOR_OC_APPROVAL", validation.getRemarks(),
                    endorser, endorsedById);
        }

        // One approval event: proponent, ORPS and OC are told, and the dedupe key makes
        // a retried endorsement produce no second row.
        notificationPolicy.notifyOvcafBudgetApproved(saved);

        return saved;
    }

    /**
     * Authorize budget release (legacy post-OC step kept for records already at
     * READY_FOR_RELEASE). New proposals never enter that state: OVCAF validates the
     * budget before OC, and OC's approval is the final one.
     */
    @Transactional
    public Proposal authorizeBudget(Long proposalId, Long authorizedById) {
        Proposal proposal = proposalRepository.findById(proposalId)
                .orElseThrow(() -> new IllegalArgumentException("Proposal not found: " + proposalId));
        requireIssuedSpecialOrder(proposal);

        // Authorization only applies to a proposal that is actually awaiting the
        // release. It must never move an Implementation Approved (APPROVED) project
        // backwards to READY_FOR_RELEASE.
        String status = normaliseStatus(proposal.getStatus());
        if (!"READY_FOR_RELEASE".equals(status)) {
            throw new IllegalStateException(
                    "This proposal is not awaiting fund release (current status: "
                            + (status.isEmpty() ? "none" : status) + ").");
        }

        OvcafValidation validation = validationRepository
                .findTopByProposalIdOrderByCreatedAtDesc(proposalId)
                .orElseGet(() -> {
                    OvcafValidation v = new OvcafValidation();
                    v.setProposal(proposal);
                    return v;
                });

        validation.setBudgetAuthorized(true);
        validation.setBudgetAuthorizedAt(LocalDateTime.now());
        validationRepository.save(validation);

        Proposal saved = proposalRepository.save(proposal);

        // Notify the finance office.
        notificationService.notifyRoles(List.of(UserRoles.OVCAF),
                "Budget authorized. Ready for fund release: \"" + saved.getProjectTitle() + "\"",
                "Budget Authorized", NotificationTypes.FUNDING, saved.getId(),
                NotificationEvent.STATUS_UPDATED);

        return saved;
    }

    /**
     * Release project funds (legacy post-OC step kept for records already at
     * READY_FOR_RELEASE).
     *
     * <p>In the corrected workflow OVCAF never reaches this state: it validates the
     * budget before the Chancellor's Office and forwards the proposal to OC, which
     * issues the SO and approves it for implementation. The route survives so a
     * historical READY_FOR_RELEASE record can still be completed, and it is gated on
     * the OC-issued SO so it can never approve a proposal OC has not approved.</p>
     */
    @Transactional
    public Proposal releaseFunds(Long proposalId, Long releasedById) {
        Proposal proposal = proposalRepository.findById(proposalId)
                .orElseThrow(() -> new IllegalArgumentException("Proposal not found: " + proposalId));
        requireIssuedSpecialOrder(proposal);

        OvcafValidation validation = validationRepository
                .findTopByProposalIdOrderByCreatedAtDesc(proposalId)
                .orElseGet(() -> {
                    OvcafValidation v = new OvcafValidation();
                    v.setProposal(proposal);
                    return v;
                });

        // A release is never a substitute for OVCAF's budget decision: without the
        // recorded approval the proposal would be marked Implementation Approved while
        // its budget had never actually been approved.
        if (!Boolean.TRUE.equals(validation.getBudgetEndorsed())) {
            throw new IllegalStateException(
                    "OVCAF must approve the budget before funds can be released. Record the "
                            + "budget approval first; the proposal then becomes ready for release.");
        }

        String status = normaliseStatus(proposal.getStatus());
        if (!"READY_FOR_RELEASE".equals(status) && !"APPROVED".equals(status)) {
            throw new IllegalStateException(
                    "This proposal is not awaiting fund release (current status: "
                            + (status.isEmpty() ? "none" : status) + ").");
        }
        // A replay of the release is harmless. When the project is already approved the
        // only possible repair is to restore the release flags; the transition and its
        // notifications already happened and must not be repeated.
        if ("APPROVED".equals(status)) {
            if (!Boolean.TRUE.equals(validation.getFundsReleased())) {
                validation.setFundsReleased(true);
                validation.setFundsReleasedAt(LocalDateTime.now());
                validation.setReleasedBy(releasedById);
                validationRepository.save(validation);
            }
            return proposal;
        }

        validation.setFundsReleased(true);
        validation.setFundsReleasedAt(LocalDateTime.now());
        validation.setReleasedBy(releasedById);
        validationRepository.save(validation);

        // The budget release completes the approval chain: the proposal is now approved
        // for implementation. RELEASED is intentionally not the final status.
        proposal.setStatus("APPROVED");
        Proposal saved = proposalRepository.save(proposal);

        User releaser = releasedById == null ? null
                : userRepository.findById(releasedById).orElse(null);
        recordStatusChange(saved, "READY_FOR_RELEASE", "APPROVED", null, releaser, releasedById);

        // Notify proponent and RPS
        if (saved.getProponent() != null) {
            notificationService.createNotification(
                    saved.getProponent().getId(),
                    "Funds have been released for your project \"" + saved.getProjectTitle()
                            + "\". It is now approved for implementation.",
                    "Proposal Approved for Implementation",
                    NotificationTypes.APPROVAL,
                    saved.getId(), null, NotificationEvent.STATUS_UPDATED,
                    UserRoles.PROPONENT);
        }
        notifyRps(saved,
                "Funds released. Ready for implementation monitoring: \"" + saved.getProjectTitle() + "\"",
                "Implementation Monitoring", NotificationTypes.PROPOSAL_UPDATE);

        return saved;
    }

    /**
     * Get reports summary for OVCAF dashboard
     */
    public OvcafReportsSummaryResponse getReportsSummary() {
        OvcafReportsSummaryResponse response = new OvcafReportsSummaryResponse();

        // Get all OVCAF-related proposals
        List<String> ovcafStatuses = Arrays.asList(
                "FOR_OVCAF_APPROVAL",
                "APPROVED",
                "FOR_OC_APPROVAL",
                "READY_FOR_RELEASE",
                "RELEASED",
                "RETURNED_TO_RPS",
                "RETURNED",
                "REJECTED");
        // Only proposals on the budget route are OVCAF's to report on; a proposal
        // OVCRIGE sent straight to OC was never OVCAF's, even though both paths pass
        // through FOR_OC_APPROVAL.
        List<Proposal> proposals = proposalRepository.findByStatusIn(ovcafStatuses).stream()
                .filter(OvcafService::isBudgetRouteProposal)
                .toList();

        // Calculate totals
        BigDecimal totalBudget = BigDecimal.ZERO;
        Map<String, Long> statusCounts = new HashMap<>();
        Map<String, BigDecimal> statusBudgets = new HashMap<>();
        Map<String, OvcafReportsSummaryResponse.CollegeSummary> collegeMap = new HashMap<>();

        // Initialize status counts
        statusCounts.put("Approved", 0L);
        statusCounts.put("Pending", 0L);
        statusCounts.put("Returned", 0L);
        statusCounts.put("Rejected", 0L);
        statusBudgets.put("Approved", BigDecimal.ZERO);
        statusBudgets.put("Pending", BigDecimal.ZERO);
        statusBudgets.put("Returned", BigDecimal.ZERO);
        statusBudgets.put("Rejected", BigDecimal.ZERO);

        for (Proposal p : proposals) {
            BigDecimal proposalBudget = calculateTotalBudget(p);
            totalBudget = totalBudget.add(proposalBudget);

            // Categorize by status
            String statusCategory = categorizeStatus(p.getStatus());
            statusCounts.merge(statusCategory, 1L, Long::sum);
            statusBudgets.merge(statusCategory, proposalBudget, BigDecimal::add);

            // College summary
            String college = p.getCollege() != null ? p.getCollege() : "Unknown";
            OvcafReportsSummaryResponse.CollegeSummary cs = collegeMap.computeIfAbsent(college, k -> {
                OvcafReportsSummaryResponse.CollegeSummary s = new OvcafReportsSummaryResponse.CollegeSummary();
                s.setCollege(college);
                s.setProposalCount(0);
                s.setTotalBudget(BigDecimal.ZERO);
                return s;
            });
            cs.setProposalCount(cs.getProposalCount() + 1);
            cs.setTotalBudget(cs.getTotalBudget().add(proposalBudget));
        }

        response.setTotalValidatedBudget(totalBudget);
        response.setTotalProposals(proposals.size());
        response.setAverageProjectBudget(proposals.isEmpty() ? BigDecimal.ZERO
                : totalBudget.divide(BigDecimal.valueOf(proposals.size()), 2, java.math.RoundingMode.HALF_UP));

        // Calculate endorsement rate
        long approvedCount = statusCounts.getOrDefault("Approved", 0L);
        long reviewedCount = approvedCount + statusCounts.getOrDefault("Returned", 0L)
                + statusCounts.getOrDefault("Rejected", 0L);
        response.setEndorsementRate(reviewedCount > 0 ? (double) approvedCount / reviewedCount * 100 : 0);

        response.setStatusCounts(statusCounts);
        response.setStatusBudgets(statusBudgets);
        response.setCollegeSummary(new ArrayList<>(collegeMap.values()));
        response.setApprovedCount(approvedCount);
        response.setPendingCount(statusCounts.getOrDefault("Pending", 0L));
        response.setReturnedCount(statusCounts.getOrDefault("Returned", 0L));
        response.setRejectedCount(statusCounts.getOrDefault("Rejected", 0L));

        return response;
    }

    // ========== Helper Methods ==========

    /**
     * True when the proposal is on OVCAF's route: OVCRIGE routed a REC-approved
     * proposal to budget validation. {@code FOR_OVCAF_APPROVAL} is created only by
     * that routing, and {@code READY_FOR_RELEASE}/{@code RELEASED} are the legacy
     * post-OC states of the old flow. {@code FOR_OC_APPROVAL} and {@code APPROVED} are
     * shared by both paths (OC after OVCAF, or OC straight from OVCRIGE), so only the
     * budget classification separates them; a null classification is a record that
     * predates the routing decision and is kept visible.
     */
    static boolean isBudgetRouteProposal(Proposal proposal) {
        if (proposal == null) {
            return false;
        }
        String status = normaliseStatus(proposal.getStatus());
        if ("FOR_OVCAF_APPROVAL".equals(status)
                || "READY_FOR_RELEASE".equals(status)
                || "RELEASED".equals(status)) {
            return true;
        }
        return !Boolean.FALSE.equals(proposal.getNeedsBudget());
    }

    /**
     * OVCAF may only evaluate a proposal that is still awaiting its budget decision.
     * This is what makes a retry or a double submission harmless: it cannot create a
     * second validation record or advance an already-decided proposal.
     */
    private void requireAwaitingBudgetEvaluation(Proposal proposal) {
        String status = normaliseStatus(proposal.getStatus());
        if (!"FOR_OVCAF_APPROVAL".equals(status)) {
            throw new IllegalStateException(
                    "This proposal is not awaiting OVCAF budget evaluation "
                            + "(current status: " + (status.isEmpty() ? "none" : status) + ").");
        }
    }

    /**
     * An implementation approval is only valid once the Office of the Chancellor has
     * issued the Special Order. Rejecting the approval here keeps every
     * "APPROVED for implementation" record consistent with the quarterly-reporting
     * rule (approved for implementation AND issued SO); the caller is told exactly
     * what is missing instead of the proposal being silently marked approved.
     */
    private void requireIssuedSpecialOrder(Proposal proposal) {
        String soNumber = proposal != null ? trimToNull(proposal.getSoNumber()) : null;
        if (soNumber == null) {
            throw new IllegalStateException(
                    "This proposal has no issued Special Order (SO). The Office of the Chancellor "
                            + "must record the SO number (Final Approval) before the proposal can be "
                            + "approved for implementation.");
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** The same trim + upper-case comparison the rest of the workflow uses. */
    private static String normaliseStatus(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private OvcafProposalResponse mapToResponse(Proposal proposal, LocalDateTime receivedAt) {
        OvcafProposalResponse response = new OvcafProposalResponse();
        response.setId(proposal.getId());
        response.setDocumentId(proposal.getDocumentId());
        response.setProjectTitle(proposal.getProjectTitle());
        response.setProjectLeader(proposal.getProjectLeader());
        response.setCollege(proposal.getCollege());
        response.setProgramTitle(proposal.getProgramTitle());
        response.setStatus(proposal.getStatus());
        response.setDuration(proposal.getDuration());
        response.setStartDate(proposal.getStartDate());
        response.setEndDate(proposal.getEndDate());
        response.setExecutiveSummary(proposal.getExecutiveSummary());
        response.setRemarks(proposal.getRemarks());
        response.setCreatedAt(proposal.getCreatedAt());
        response.setUpdatedAt(proposal.getUpdatedAt());
        // The actual OVCAF receipt event (history), falling back to the record's last
        // update. It is never the draft's creation date.
        response.setReceivedAt(receivedAt);

        // Proponent info. The card and the details view must name the person typed into the
        // proposal form ("Proponent Name"), not the generic account that owns the record.
        // The form value is persisted as `projectLeader`; the account name is only a fallback
        // for records that predate the form field.
        if (proposal.getProponent() != null) {
            response.setProponentId(proposal.getProponent().getId());
        }
        String formProponent = trimToNull(proposal.getProjectLeader());
        if (formProponent != null) {
            response.setProponentName(formProponent);
        } else if (proposal.getProponent() != null) {
            response.setProponentName(proposal.getProponent().getName());
        }

        // Budget breakdown (legacy amount rows; not the section 25 source any more)
        List<ProposalBudget> budgets = proposal.getBudget();
        response.setBudgetBreakdown(budgets != null ? budgets : new ArrayList<>());
        response.setTotalBudget(calculateTotalBudget(proposal));

        // Section 25: the attached Line-Item Budget document, served by /api/files.
        response.setBeneficiariesFileName(proposal.getBeneficiariesFileName());
        response.setBeneficiariesFilePath(proposal.getBeneficiariesFilePath());

        // The Special Order already issued by OC, when there is one. Approval for
        // implementation is only valid after this exists.
        response.setSoNumber(proposal.getSoNumber());
        response.setSoFileName(proposal.getSoFileName());
        response.setSoUploadedAt(proposal.getSoUploadedAt());

        // Get latest validation if exists
        validationRepository.findTopByProposalIdOrderByCreatedAtDesc(proposal.getId())
                .ifPresent(validation -> {
                    response.setOvcafDecision(validation.getDecision());
                    response.setOvcafRemarks(validation.getRemarks());
                    response.setBudgetEndorsed(validation.getBudgetEndorsed());
                    response.setBudgetAuthorized(validation.getBudgetAuthorized());
                    response.setFundsReleased(validation.getFundsReleased());
                    response.setFundsReleasedAt(validation.getFundsReleasedAt());
                    response.setBudgetComplete(validation.getBudgetComplete());
                    response.setBudgetComputationCorrect(validation.getBudgetComputationCorrect());
                    response.setSupportingDocsComplete(validation.getSupportingDocsComplete());
                    response.setExpensesReasonable(validation.getExpensesReasonable());
                    response.setFundingSourceIdentified(validation.getFundingSourceIdentified());
                    response.setComplianceVerified(validation.getComplianceVerified());
                });

        return response;
    }

    private BigDecimal calculateTotalBudget(Proposal proposal) {
        if (proposal.getBudget() == null || proposal.getBudget().isEmpty()) {
            return BigDecimal.ZERO;
        }
        return proposal.getBudget().stream()
                .map(b -> {
                    try {
                        return new BigDecimal(b.getTotal() != null ? b.getTotal() : "0");
                    } catch (NumberFormatException e) {
                        return BigDecimal.ZERO;
                    }
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String categorizeStatus(String status) {
        if (status == null)
            return "Pending";
        switch (status.toUpperCase()) {
            case "RELEASED":
            case "FOR_OC_APPROVAL":
            case "APPROVED":
                return "Approved";
            case "RETURNED":
            case "RETURNED_TO_RPS":
                return "Returned";
            case "REJECTED":
                return "Rejected";
            default:
                return "Pending";
        }
    }

    /** Notifies both ORPS roles; the service de-duplicates an account that holds both. */
    private void notifyRps(Proposal proposal, String message, String title, String type) {
        notificationService.notifyRoles(
                List.of(UserRoles.RPS_ADMIN, UserRoles.RPS_STAFF),
                message, title, type, proposal.getId(), NotificationEvent.STATUS_UPDATED);
    }

    /**
     * Get validation history for a proposal
     */
    public List<OvcafValidation> getValidationHistory(Long proposalId) {
        // Verify proposal exists
        proposalRepository.findById(proposalId)
                .orElseThrow(() -> new IllegalArgumentException("Proposal not found: " + proposalId));
        return validationRepository.findByProposalId(proposalId);
    }
}
