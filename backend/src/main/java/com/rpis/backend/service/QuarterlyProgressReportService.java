package com.rpis.backend.service;

import com.rpis.backend.dto.NextReportStageResponse;
import com.rpis.backend.dto.QuarterlyProgressReportRequest;
import com.rpis.backend.model.Proposal;
import com.rpis.backend.model.ProposalStatusHistory;
import com.rpis.backend.model.QuarterlyObjective;
import com.rpis.backend.model.QuarterlyProgressReport;
import com.rpis.backend.model.TerminalReportData;
import com.rpis.backend.model.TerminalReportSection;
import com.rpis.backend.model.UserRoles;
import com.rpis.backend.model.WorkplanData;
import com.rpis.backend.model.WorkplanObjective;
import com.rpis.backend.repository.OvcafValidationRepository;
import com.rpis.backend.repository.ProposalRepository;
import com.rpis.backend.repository.QuarterlyProgressReportRepository;
import com.rpis.backend.storage.UploadStorage;
import com.rpis.backend.util.NotificationTypes;
import com.rpis.backend.util.PercentageValue;
import com.rpis.backend.util.PersonNameFormatter;
import com.rpis.backend.util.ProposalStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class QuarterlyProgressReportService {

    /** Proposal statuses that mean "approved for implementation", including legacy IMPLEMENTATION. */
    public static final List<String> IMPLEMENTATION_STATUSES =
            List.of("APPROVED", "RELEASED", "IMPLEMENTATION");

    /** Written by this service only when the Terminal Report is submitted, never by a draft. */
    public static final String PROPOSAL_COMPLETED = "COMPLETED";

    /**
     * Readable statuses: {@link #IMPLEMENTATION_STATUSES} plus COMPLETED so filed reports stay
     * accessible; creating a new report still requires an {@link #IMPLEMENTATION_STATUSES} project.
     */
    public static final List<String> REPORTABLE_STATUSES =
            List.of("APPROVED", "RELEASED", "IMPLEMENTATION", PROPOSAL_COMPLETED);

    private static final int WORKPLAN_MONTHS = 12;

    public static final String TYPE_QUARTERLY = "QUARTERLY_PROGRESS";
    public static final String TYPE_TERMINAL = "TERMINAL_REPORT";
    private static final List<String> QUARTERLY_PERIODS = List.of("Q1", "Q2", "Q3");
    private static final String TERMINAL_PERIOD = "TERMINAL";
    /** One-page limit of the Terminal Report abstract (official ORPS format). */
    public static final int MAX_ABSTRACT_WORDS = 350;

    public static final String DOC_WORKPLAN = "workplan";
    public static final String DOC_TERMINAL = "terminal";

    private static final String REPORTS_FOLDER = "reports";

    private final QuarterlyProgressReportRepository reportRepository;
    private final ProposalRepository proposalRepository;
    private final UploadStorage uploadStorage;
    private final OvcafValidationRepository ovcafValidationRepository;
    private final NotificationService notificationService;

    public List<QuarterlyProgressReport> getReportsByProposal(Long proposalId) {
        return reportRepository.findByProposalIdOrderByCreatedAtDesc(proposalId);
    }

    public QuarterlyProgressReport getReport(Long id) {
        return reportRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Quarterly progress report not found: " + id));
    }

    public List<Proposal> getEligibleProjects() {
        // The repository query only narrows by status and SO number; the authoritative
        // per-proposal check is applied here so the list cannot disagree with it.
        // Completed projects stay listed but cannot start another stage.
        return proposalRepository.findEligibleForQuarterlyReport(REPORTABLE_STATUSES).stream()
                .filter(this::isReportable)
                .toList();
    }

    /**
     * Next required reporting stage from the proposal's own SUBMITTED reports; drafts,
     * failed uploads and retries never advance the sequence.
     */
    public NextReportStageResponse getNextStage(Long proposalId) {
        // A completed project still resolves its stage (as "all stages complete") so the
        // reporting page keeps showing the reports it filed.
        Proposal proposal = getReportableProposal(proposalId);
        return computeNextStage(proposal.getId());
    }

    private NextReportStageResponse computeNextStage(Long proposalId) {
        List<QuarterlyProgressReport> reports = reportRepository.findByProposalIdOrderByCreatedAtAsc(proposalId);
        NextReportStageResponse response = new NextReportStageResponse();
        response.setProposalId(proposalId);

        for (String period : QUARTERLY_PERIODS) {
            if (!hasSubmitted(reports, TYPE_QUARTERLY, period)) {
                response.setReportType(TYPE_QUARTERLY);
                response.setPeriod(period);
                response.setRequiresWorkplan(true);
                response.setRequiresTerminalReport(false);
                response.setDraftReportId(findDraftId(reports, TYPE_QUARTERLY, period));
                return response;
            }
        }

        if (!hasSubmitted(reports, TYPE_TERMINAL, TERMINAL_PERIOD)) {
            response.setReportType(TYPE_TERMINAL);
            response.setPeriod(TERMINAL_PERIOD);
            response.setRequiresWorkplan(false);
            response.setRequiresTerminalReport(true);
            response.setDraftReportId(findDraftId(reports, TYPE_TERMINAL, TERMINAL_PERIOD));
            return response;
        }

        response.setAllStagesComplete(true);
        return response;
    }

    @Transactional
    public QuarterlyProgressReport create(QuarterlyProgressReportRequest request) {
        Proposal proposal = getEligibleProposal(request.getProposalId());
        NextReportStageResponse stage = computeNextStage(proposal.getId());
        if (stage.isAllStagesComplete()) {
            throw new IllegalStateException(
                    "All required reporting stages for this project have already been submitted.");
        }

        // Validate the requested stage against the required next stage.
        String requestedType = normalizeType(request.getReportType());
        if (requestedType != null && !requestedType.equals(stage.getReportType())) {
            throw new IllegalArgumentException("Invalid report type. The next required report is "
                    + stage.getReportType() + " (" + stage.getPeriod() + ").");
        }
        if (request.getPeriod() != null && !request.getPeriod().isBlank()
                && !request.getPeriod().trim().equalsIgnoreCase(stage.getPeriod())) {
            throw new IllegalArgumentException(
                    "Invalid reporting stage. The next required stage is " + stage.getPeriod() + ".");
        }

        String type = stage.getReportType();
        String period = stage.getPeriod();

        List<QuarterlyProgressReport> reports = reportRepository.findByProposalIdOrderByCreatedAtAsc(proposal.getId());
        QuarterlyProgressReport report = findReport(reports, type, period);
        if (report != null) {
            // Duplicate/retry guard: never create a second record for the same
            // proposal + stage. An existing submitted report cannot be resubmitted.
            if ("SUBMITTED".equals(report.getStatus())) {
                throw new IllegalStateException(
                        "The " + stageLabel(type) + " for " + period + " has already been submitted.");
            }
        } else {
            report = new QuarterlyProgressReport();
            report.setProposalId(proposal.getId());
            report.setCreatedBy(proponentId(proposal));
            // "Create a Copy" traceability: which report this one was started from. Only a
            // report of this same project is ever stored; anything else is ignored.
            report.setCopiedFromReportId(
                    resolveCopySource(proposal.getId(), request.getCopiedFromReportId()));
        }

        report.setReportType(type);
        report.setPeriod(period);
        applyRequest(report, request);
        // A new report (and a legacy draft missing them) takes the identification
        // fields from the saved proposal, never from the request body.
        applyProposalProjectInfo(report, proposal);

        if ("SUBMITTED".equalsIgnoreCase(request.getStatus())) {
            validateRequiredDocuments(report);
            return submit(report, proposal);
        }
        report.setStatus("DRAFT");
        return reportRepository.save(report);
    }

    @Transactional
    public QuarterlyProgressReport update(Long id, QuarterlyProgressReportRequest request) {
        QuarterlyProgressReport report = getReport(id);
        if ("SUBMITTED".equals(report.getStatus())) {
            throw new IllegalStateException("A submitted quarterly progress report can no longer be edited.");
        }
        // A completed project resolves through the reportable rule so a legacy draft on
        // an already-completed project can still be saved or submitted.
        Proposal proposal = getReportableProposal(report.getProposalId());
        // The reporting stage is immutable; only content and required documents are validated.
        applyRequest(report, request);
        // Preserve the snapshot the report already recorded; only a legacy blank field
        // is filled from the project.
        applyProposalProjectInfo(report, proposal);
        if ("SUBMITTED".equalsIgnoreCase(request.getStatus())) {
            validateRequiredDocuments(report);
            return submit(report, proposal);
        }
        return reportRepository.save(report);
    }


    @Transactional
    public QuarterlyProgressReport attachDocuments(Long id, MultipartFile workplan, MultipartFile terminalReport) {
        QuarterlyProgressReport report = getReport(id);
        if ("SUBMITTED".equals(report.getStatus())) {
            throw new IllegalStateException("A submitted report can no longer be modified.");
        }
        try {
            if (workplan != null && !workplan.isEmpty()) {
                SavedFile saved = storeFile(workplan, "workplan");
                report.setWorkplanFileName(saved.originalName());
                report.setWorkplanFilePath(saved.path());
            }
            if (terminalReport != null && !terminalReport.isEmpty()) {
                SavedFile saved = storeFile(terminalReport, "terminal-report");
                report.setTerminalReportFileName(saved.originalName());
                report.setTerminalReportFilePath(saved.path());
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to store the uploaded document: " + e.getMessage());
        }
        return reportRepository.save(report);
    }

    /** Authorization is enforced by the security layer on the {@code /api/quarterly-reports/**} GET rule. */
    public DocumentDownload loadDocument(Long id, String docType) {
        QuarterlyProgressReport report = getReport(id);
        String path;
        String fileName;
        if (DOC_WORKPLAN.equalsIgnoreCase(docType)) {
            path = report.getWorkplanFilePath();
            fileName = report.getWorkplanFileName();
        } else if (DOC_TERMINAL.equalsIgnoreCase(docType)) {
            path = report.getTerminalReportFilePath();
            fileName = report.getTerminalReportFileName();
        } else {
            throw new IllegalArgumentException("Unknown document type: " + docType);
        }
        if (isBlank(path)) {
            throw new IllegalArgumentException("No " + docType + " document is attached to this report.");
        }
        UploadStorage.StoredUpload stored = uploadStorage.open(path)
                .orElseThrow(() -> new IllegalArgumentException("The stored document could not be read."));
        String downloadName = !isBlank(fileName) ? fileName : stored.fileName();
        return new DocumentDownload(stored, downloadName);
    }

    private void validateRequiredDocuments(QuarterlyProgressReport report) {
        if (TYPE_TERMINAL.equals(typeOf(report))) {
            // Legacy uploaded Terminal Report files remain a valid compatibility path so
            // historical drafts can still submit.
            boolean hasStructuredReport = hasTerminalReportContent(report.getTerminalReport());
            boolean hasLegacyTerminalFile = !isBlank(report.getTerminalReportFilePath());
            if (!hasStructuredReport && !hasLegacyTerminalFile) {
                throw new IllegalStateException(
                        "The Terminal Report content is required before this report can be submitted. "
                                + "Please complete the Terminal Report form (report title, abstract, "
                                + "introduction and results and discussion).");
            }
            if (hasStructuredReport) {
                validateTerminalReportContent(report.getTerminalReport());
            }
        } else {
            // Stages 1-3 require an interactive Project Workplan form; legacy uploaded
            // workplan files remain a valid compatibility path.
            boolean hasStructuredWorkplan = hasWorkplanContent(report.getWorkplan());
            boolean hasLegacyWorkplanFile = !isBlank(report.getWorkplanFilePath());
            if (!hasStructuredWorkplan && !hasLegacyWorkplanFile) {
                throw new IllegalStateException(
                        "The Project Workplan is required before this report can be submitted. "
                                + "Please complete the Project Workplan form (at least one objective).");
            }
        }
    }

    private boolean hasWorkplanContent(WorkplanData workplan) {
        if (workplan == null || workplan.getObjectives() == null) {
            return false;
        }
        return workplan.getObjectives().stream()
                .anyMatch(o -> o != null && o.getObjective() != null && !o.getObjective().isBlank());
    }

    /**
     * True when the Terminal Report carries the official format's core content (title,
     * abstract, introduction, results and discussion); the remaining sections are optional.
     */
    public boolean hasTerminalReportContent(TerminalReportData report) {
        return report != null
                && !isBlank(report.getProjectTitle())
                && !isBlank(report.getAbstractText())
                && hasSectionText(report.getIntroduction())
                && hasSectionText(report.getResultsAndDiscussion());
    }

    /** True when a section or any of its subsections holds text. */
    private boolean hasSectionText(TerminalReportSection section) {
        return section != null && section.hasText();
    }

    /**
     * Terminal Report content rule enforced on submission: the abstract may not exceed
     * the one-page limit. Drafts may be saved while incomplete.
     */
    private void validateTerminalReportContent(TerminalReportData report) {
        int words = wordCount(report.getAbstractText());
        if (words > MAX_ABSTRACT_WORDS) {
            throw new IllegalStateException("The abstract must not exceed " + MAX_ABSTRACT_WORDS
                    + " words (currently " + words + " words). Please shorten it before submitting.");
        }
    }

    private static int wordCount(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return text.trim().split("\\s+").length;
    }

    /**
     * Every submission path goes through here. The report is persisted as SUBMITTED first
     * so the completion check reads it from stored stages; both happen in the caller's
     * transaction.
     */
    private QuarterlyProgressReport submit(QuarterlyProgressReport report, Proposal proposal) {
        boolean alreadyCompleted = PROPOSAL_COMPLETED.equals(proposal.getStatus());
        report.setStatus("SUBMITTED");
        report.setSubmittedAt(LocalDateTime.now());
        report.setSubmittedBy(proponentId(proposal));
        QuarterlyProgressReport saved = reportRepository.save(report);
        completeProjectWhenReportingFinished(proposal, saved);
        boolean justCompleted = !alreadyCompleted && PROPOSAL_COMPLETED.equals(proposal.getStatus());
        notifyReportSubmitted(proposal, saved, justCompleted);
        // Lets the client show a project that just became COMPLETED without a separate read.
        saved.setProposalStatus(proposal.getStatus());
        return saved;
    }

    /**
     * Tells ORPS and OVCRIGE a report was filed. On the final stage the proponent is told
     * too and the event is raised once as a completion rather than a report update.
     */
    private void notifyReportSubmitted(Proposal proposal, QuarterlyProgressReport report,
            boolean justCompleted) {
        if (proposal == null || proposal.getId() == null) {
            return;
        }
        String label = TYPE_TERMINAL.equals(report.getReportType())
                ? "Terminal Report"
                : (report.getPeriod() == null ? "Quarterly Report" : report.getPeriod() + " Quarterly Report");
        Long proposalId = proposal.getId();

        if (justCompleted) {
            notificationService.notifyRoles(
                    List.of(UserRoles.RPS_ADMIN, UserRoles.RPS_STAFF, UserRoles.OVCRIGE),
                    "The final " + label + " was submitted for \"" + proposal.getProjectTitle()
                            + "\"; the project is now complete.",
                    "Project Completed", NotificationTypes.PROJECT_COMPLETION, proposalId);
            if (proposal.getProponent() != null) {
                notificationService.notifyUsers(List.of(proposal.getProponent()),
                        "Your project \"" + proposal.getProjectTitle()
                                + "\" is complete. All required reporting stages have been submitted.",
                        "Project Completed", NotificationTypes.PROJECT_COMPLETION, proposalId,
                        null, null, UserRoles.PROPONENT);
            }
            return;
        }

        notificationService.notifyRoles(
                List.of(UserRoles.RPS_ADMIN, UserRoles.RPS_STAFF, UserRoles.OVCRIGE),
                "A " + label + " was submitted for \"" + proposal.getProjectTitle() + "\".",
                "Quarterly Report Submitted", NotificationTypes.QUARTERLY_REPORT, proposalId);
    }

    /**
     * Runs only after a report was stored as SUBMITTED: when Q1, Q2, Q3 and the Terminal
     * Report are all submitted, an implementation-phase project becomes COMPLETED. A draft
     * never completes the project; a project missing any stage or in another status keeps
     * its current status.
     */
    private void completeProjectWhenReportingFinished(Proposal proposal,
            QuarterlyProgressReport savedReport) {
        if (proposal == null || !"SUBMITTED".equals(savedReport.getStatus())) {
            return;
        }
        String status = proposal.getStatus() == null ? "" : proposal.getStatus().trim().toUpperCase();
        if (!IMPLEMENTATION_STATUSES.contains(status)) {
            return;
        }
        if (!computeNextStage(proposal.getId()).isAllStagesComplete()) {
            return;
        }
        recordCompletion(proposal, status);
        proposal.setStatus(PROPOSAL_COMPLETED);
        proposalRepository.save(proposal);
    }

    /** Records the transition in the same transaction as the status change; actor is the Proponent. */
    private void recordCompletion(Proposal proposal, String fromStatus) {
        ProposalStatusHistory entry = new ProposalStatusHistory();
        entry.setProposal(proposal);
        // Recorded values must satisfy the same proposal-status lookup as proposals.status.
        entry.setFromStatus(ProposalStatus.requireSupportedStatus(fromStatus));
        entry.setToStatus(ProposalStatus.requireSupportedStatus(PROPOSAL_COMPLETED));
        if (proposal.getProponent() != null) {
            entry.setActorUserId(proposal.getProponent().getId());
            entry.setActorRole(proposal.getProponent().getRole());
            entry.setActorName(proposal.getProponent().getName());
        }
        entry.setRemarks("All required reporting stages were submitted: Q1, Q2, Q3 and "
                + "the Terminal Report.");
        entry.setSource(ProposalStatusHistory.SOURCE_APPLICATION);
        entry.setChangedAt(LocalDateTime.now());
        proposal.getStatusHistory().add(entry);
    }

    private Long proponentId(Proposal proposal) {
        return proposal.getProponent() != null ? proposal.getProponent().getId() : null;
    }

    /**
     * Traceability source for a copied draft: only a report from the same project is
     * stored; a missing or foreign id is ignored because the reference is informational.
     */
    private Long resolveCopySource(Long proposalId, Long copiedFromReportId) {
        if (copiedFromReportId == null) {
            return null;
        }
        return reportRepository.findById(copiedFromReportId)
                .filter(source -> proposalId.equals(source.getProposalId()))
                .map(QuarterlyProgressReport::getId)
                .orElse(null);
    }

    private Proposal getEligibleProposal(Long proposalId) {
        return requireProposal(proposalId, false);
    }

    private Proposal getReportableProposal(Long proposalId) {
        return requireProposal(proposalId, true);
    }

    private Proposal requireProposal(Long proposalId, boolean allowCompleted) {
        if (proposalId == null) {
            throw new IllegalArgumentException("Proposal id is required.");
        }
        Proposal proposal = proposalRepository.findById(proposalId)
                .orElseThrow(() -> new IllegalArgumentException("Proposal not found: " + proposalId));
        boolean permitted = allowCompleted ? isReportable(proposal) : isEligible(proposal);
        if (!permitted) {
            throw new IllegalStateException(
                    "This project has not completed the full approval chain: it must be approved "
                            + "for implementation with a recorded Office of the Chancellor Special "
                            + "Order (SO) and, where budget evaluation was required, a completed "
                            + "OVCAF budget approval. Quarterly progress reports are only available "
                            + "to such projects.");
        }
        return proposal;
    }

    /**
     * The authoritative quarterly-reporting eligibility rule. Every part of the
     * approval chain must be evidenced by a persisted record:
     * <ol>
     *   <li>the project status is approved for implementation;</li>
     *   <li>the Office of the Chancellor recorded the issued SO - both the SO number
     *       and the time it was recorded, which are written together by the OC
     *       final-approval transaction (a value typed straight into the column is not
     *       an OC approval record);</li>
     *   <li>when the OC routed the proposal for budget evaluation
     *       ({@code needsBudget = true}), OVCAF recorded an approved, endorsed
     *       decision. The status "APPROVED" alone is never treated as that record.</li>
     * </ol>
     * A null status/flag is handled conservatively: null {@code needsBudget} means the
     * historic records that never used the routing flag, which are not retroactively
     * required to carry an OVCAF record.
     */
    public boolean isEligible(Proposal proposal) {
        return isInApprovalChain(proposal, IMPLEMENTATION_STATUSES);
    }

    /**
     * True when the project's reports may still be read and its reporting stage resolved:
     * the same approval-chain evidence as {@link #isEligible(Proposal)}, with a completed
     * project also accepted. This never grants the right to create a new report.
     */
    public boolean isReportable(Proposal proposal) {
        return isInApprovalChain(proposal, REPORTABLE_STATUSES);
    }

    private boolean isInApprovalChain(Proposal proposal, List<String> acceptedStatuses) {
        if (proposal == null) {
            return false;
        }
        // Case/whitespace-insensitive status; a blank SO number is not an issued SO.
        boolean hasSo = proposal.getSoNumber() != null && !proposal.getSoNumber().isBlank();
        boolean soRecorded = hasSo && proposal.getSoUploadedAt() != null;
        String status = proposal.getStatus() == null ? "" : proposal.getStatus().trim().toUpperCase();
        boolean approved = acceptedStatuses.contains(status);
        if (!approved || !soRecorded) {
            return false;
        }
        if (Boolean.TRUE.equals(proposal.getNeedsBudget())) {
            return proposal.getId() != null
                    && ovcafValidationRepository.existsByProposalIdAndDecisionAndBudgetEndorsedTrue(
                            proposal.getId(), "APPROVED_ENDORSED");
        }
        return true;
    }


    private void applyRequest(QuarterlyProgressReport report, QuarterlyProgressReportRequest request) {
        // year is NOT NULL; the terminal stage has no form fields, so default it
        // to the current year when it is not supplied and none is stored yet.
        if (request.getYear() != null) {
            report.setYear(request.getYear());
        } else if (report.getYear() == null) {
            report.setYear(LocalDate.now().getYear());
        }
        // The project identification fields (title, leader, gender, duration, start
        // date, end date) are NOT taken from the request: they are the saved proposal
        // snapshot applied by applyProposalProjectInfo. A client can therefore never
        // make a report describe a different project.
        report.setBaseStation(request.getBaseStation());
        report.setSitesOfImplementation(request.getSitesOfImplementation());
        report.setCatchUpPlan(request.getCatchUpPlan());
        report.setProblemsConcerns(request.getProblemsConcerns());
        report.setSuggestedSolutions(request.getSuggestedSolutions());
        report.setObjectives(request.getObjectives() != null ? request.getObjectives() : new ArrayList<>());
        report.setOutputs(request.getOutputs() != null ? request.getOutputs() : new ArrayList<>());
        // Only replace the stored workplan when the request actually carries one,
        // so unrelated updates (e.g. the terminal stage) never wipe it.
        if (request.getWorkplan() != null) {
            report.setWorkplan(request.getWorkplan());
        }
        // Same for the structured Terminal Report: an update that does not carry it
        // (for example a stage 1-3 save, or a terminal draft that only attaches a file)
        // never wipes the content the proponent already entered.
        if (request.getTerminalReport() != null) {
            // The Project Team is printed as the report's authors, one name per line, so
            // each line is stored in the same name format as every other person field.
            TerminalReportData terminalReport = request.getTerminalReport();
            terminalReport.setProjectTeam(
                    PersonNameFormatter.formatLines(terminalReport.getProjectTeam()));
            report.setTerminalReport(terminalReport);
        }
        normalizePercentages(report);
    }

    /**
     * Fills blank identification fields from the saved proposal; existing values are never
     * replaced so a filed report keeps its snapshot.
     */
    private void applyProposalProjectInfo(QuarterlyProgressReport report, Proposal proposal) {
        if (proposal == null) {
            return;
        }
        if (isBlank(report.getProjectTitle())) {
            report.setProjectTitle(proposal.getProjectTitle());
        }
        if (isBlank(report.getProjectLeader())) {
            report.setProjectLeader(proposal.getProjectLeader());
        }
        if (isBlank(report.getLeaderGender())) {
            report.setLeaderGender(proposal.getProjectLeaderSex());
        }
        if (isBlank(report.getProjectDuration())) {
            report.setProjectDuration(proposal.getDuration());
        }
        if (report.getProjectStartDate() == null) {
            report.setProjectStartDate(proposal.getStartDate());
        }
        if (report.getProjectEndDate() == null) {
            report.setProjectEndDate(proposal.getEndDate());
        }
    }

    /**
     * Validates/normalises all percentages; the workplan average total is always
     * recalculated from stored month values, and an invalid value rejects the whole request.
     */
    private void normalizePercentages(QuarterlyProgressReport report) {
        if (report.getObjectives() != null) {
            for (QuarterlyObjective row : report.getObjectives()) {
                if (row == null) {
                    continue;
                }
                row.setPercentagePeriod(PercentageValue.normalize(
                        row.getPercentagePeriod(), "Percentage for the period"));
                row.setPercentageCumulative(PercentageValue.normalize(
                        row.getPercentageCumulative(), "Cumulative percentage"));
            }
        }

        WorkplanData workplan = report.getWorkplan();
        if (workplan == null || workplan.getObjectives() == null) {
            return;
        }
        for (WorkplanObjective row : workplan.getObjectives()) {
            if (row == null) {
                continue;
            }
            List<String> months = new ArrayList<>();
            if (row.getMonths() != null) {
                for (String month : row.getMonths()) {
                    if (months.size() == WORKPLAN_MONTHS) {
                        break;
                    }
                    months.add(PercentageValue.normalize(month, "Monthly percentage"));
                }
            }
            while (months.size() < WORKPLAN_MONTHS) {
                months.add("");
            }
            row.setMonths(months);
            // Derived, never trusted from the request.
            row.setTotal(PercentageValue.average(months));
        }
    }

    public static String typeOf(QuarterlyProgressReport report) {
        String type = report.getReportType();
        return (type == null || type.isBlank()) ? TYPE_QUARTERLY : type;
    }

    private String normalizeType(String type) {
        if (type == null || type.isBlank()) {
            return null;
        }
        String normalized = type.trim().toUpperCase();
        if (!TYPE_QUARTERLY.equals(normalized) && !TYPE_TERMINAL.equals(normalized)) {
            throw new IllegalArgumentException("Unknown report type: " + type);
        }
        return normalized;
    }

    private boolean hasSubmitted(List<QuarterlyProgressReport> reports, String type, String period) {
        return reports.stream().anyMatch(r -> typeOf(r).equals(type)
                && "SUBMITTED".equals(r.getStatus())
                && r.getPeriod() != null && r.getPeriod().equalsIgnoreCase(period));
    }

    private QuarterlyProgressReport findReport(List<QuarterlyProgressReport> reports, String type, String period) {
        return reports.stream()
                .filter(r -> typeOf(r).equals(type)
                        && r.getPeriod() != null && r.getPeriod().equalsIgnoreCase(period))
                .findFirst().orElse(null);
    }

    private Long findDraftId(List<QuarterlyProgressReport> reports, String type, String period) {
        QuarterlyProgressReport report = findReport(reports, type, period);
        return (report != null && !"SUBMITTED".equals(report.getStatus())) ? report.getId() : null;
    }

    private String stageLabel(String type) {
        return TYPE_TERMINAL.equals(type) ? "Terminal Report" : "Quarterly Progress Report";
    }

    private SavedFile storeFile(MultipartFile file, String prefix) throws IOException {
        String stored = uploadStorage.store(file.getBytes(), REPORTS_FOLDER, prefix + "-report");
        return new SavedFile(file.getOriginalFilename(), stored);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private record SavedFile(String originalName, String path) {
    }

    public record DocumentDownload(UploadStorage.StoredUpload stored, String fileName) {
    }
}

