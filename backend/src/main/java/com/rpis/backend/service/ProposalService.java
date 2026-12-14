package com.rpis.backend.service;

import com.rpis.backend.dto.ProposalRequest;
import com.rpis.backend.dto.SectionRemarkDTO;
import com.rpis.backend.model.*;
import com.rpis.backend.repository.ProposalRepository;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.security.CurrentUser;
import com.rpis.backend.storage.UploadStorage;
import com.rpis.backend.util.NotificationEvent;
import com.rpis.backend.util.NotificationTypes;
import com.rpis.backend.util.PersonNameFormatter;
import com.rpis.backend.util.ProposalStatus;
import com.lowagie.text.pdf.PdfReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Year;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProposalService {

    private final ProposalRepository proposalRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final ProposalNotificationPolicy proposalNotificationPolicy;
    private final ProposalAnnouncementService proposalAnnouncementService;
    private final ProposalVersionService proposalVersionService;
    private final ProposalSectionRemarkService proposalSectionRemarkService;
    private final CurrentUser currentUser;
    private final CooperatingAgencyService cooperatingAgencyService;
    private final PriorityAgendaService priorityAgendaService;
    private final UploadStorage uploadStorage;

    /** Project durations (months) allowed for an internally funded MSUN project. */
    public static final Set<String> SUPPORTED_DURATIONS = Set.of("12", "24", "36");

    // Server-side mirror of the form limits so a bypassing request cannot store an
    // oversized file or a non-image with a .png / .jpg name.

    /** Largest accepted Technology Map image: 10 MB (10 * 1024 * 1024 bytes). */
    public static final long TECHNOLOGY_MAP_MAX_BYTES = 10L * 1024 * 1024;

    /** Raster formats accepted for the Technology Map (ImageIO format names). */
    private static final Set<String> TECHNOLOGY_MAP_FORMATS = Set.of("png", "jpeg");

    /** Messages shown by the form as well, so both layers report the same reason. */
    public static final String TECHNOLOGY_MAP_SIZE_MESSAGE =
            "File size exceeds the 10 MB limit. Please upload a smaller image.";
    public static final String TECHNOLOGY_MAP_FORMAT_MESSAGE =
            "Invalid file format. Please upload a PNG or JPEG image.";

    /** Directory every uploaded document lives in (see {@code FileController}). */
    private static final String UPLOAD_ROOT = "uploads";

    /** Folder the Technology Map images are stored in, inside the uploads root. */
    private static final String TECHNOLOGY_MAP_DIR = "technology-maps";

    /** Largest accepted Line-Item Budget file: 10 MB (10 * 1024 * 1024 bytes). */
    public static final long BUDGET_FILE_MAX_BYTES = 10L * 1024 * 1024;

    /** Document formats accepted for the Line-Item Budget. */
    private static final Set<String> BUDGET_FILE_FORMATS = Set.of("pdf", "docx");

    /** Media types an upload may declare for those formats. */
    private static final Set<String> BUDGET_FILE_MEDIA_TYPES = Set.of(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            // A .docx is an OOXML package (a ZIP archive), which some clients report
            // as a ZIP media type.
            "application/zip",
            "application/x-zip-compressed");

    /** Messages shown by the form as well, so both layers report the same reason. */
    public static final String BUDGET_FILE_SIZE_MESSAGE =
            "File size exceeds the 10 MB limit. Please upload a smaller file.";
    public static final String BUDGET_FILE_FORMAT_MESSAGE =
            "Invalid file format. Please upload a PDF or DOCX file.";

    /** Folder the Line-Item Budget documents are stored in, inside the uploads root. */
    private static final String BUDGET_FILE_DIR = "budget-files";

    /** "%PDF-" header. */
    private static final byte[] PDF_HEADER = { 0x25, 0x50, 0x44, 0x46, 0x2d };

    /** "PK" ZIP header, also used by OOXML (.docx) packages. */
    private static final byte[] ZIP_HEADER = { 0x50, 0x4b };

    /** Largest accepted endorsement document: 10 MB (10 * 1024 * 1024 bytes). */
    public static final long ENDORSEMENT_DOCUMENT_MAX_BYTES = 10L * 1024 * 1024;

    /** Media type an endorsement document may declare. */
    private static final Set<String> ENDORSEMENT_DOCUMENT_MEDIA_TYPES = Set.of("application/pdf");

    /** Messages shown by the form as well, so both layers report the same reason. */
    public static final String ENDORSEMENT_DOCUMENT_SIZE_MESSAGE =
            "File size exceeds the 10 MB limit. Please upload a smaller PDF file.";
    public static final String ENDORSEMENT_DOCUMENT_FORMAT_MESSAGE =
            "Invalid file format. Please upload the endorsement document as a PDF (.pdf) file.";
    public static final String ENDORSEMENT_DOCUMENT_EMPTY_MESSAGE =
            "Please choose the endorsement document (PDF) first.";

    /** Folder the endorsement documents are stored in, inside the uploads root. */
    private static final String ENDORSEMENT_DOCUMENT_DIR = "endorsement-documents";

    /** Largest accepted submitted signature: 10 MB (10 * 1024 * 1024 bytes). */
    public static final long SUBMITTED_BY_SIGNATURE_MAX_BYTES = 10L * 1024 * 1024;

    /** Raster formats accepted for the submitted signature (ImageIO format names). */
    private static final Set<String> SUBMITTED_BY_SIGNATURE_IMAGE_FORMATS = Set.of("png", "jpeg");

    /** Messages shown by the form as well, so both layers report the same reason. */
    public static final String SUBMITTED_BY_SIGNATURE_SIZE_MESSAGE =
            "File size exceeds the 10 MB limit. Please upload a smaller signature file.";
    public static final String SUBMITTED_BY_SIGNATURE_FORMAT_MESSAGE =
            "Invalid file format. Please upload a PNG, JPEG or PDF file.";
    public static final String SUBMITTED_BY_SIGNATURE_EMPTY_MESSAGE =
            "Please choose the signature file first.";

    /** Folder the submitted signatures are stored in, inside the uploads root. */
    private static final String SUBMITTED_BY_SIGNATURE_DIR = "submitted-by-signatures";

    /** Folder the issued Special Order documents are stored in, inside the uploads root. */
    private static final String SPECIAL_ORDER_DIR = "special-orders";

    /** Document formats accepted for an issued Special Order. */
    private static final Set<String> SPECIAL_ORDER_FORMATS = Set.of("pdf", "doc", "docx");

    /** Media types an SO upload may declare for those formats. */
    private static final Set<String> SPECIAL_ORDER_MEDIA_TYPES = Set.of(
            "application/pdf",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/zip",
            "application/x-zip-compressed");

    /** The OLE2 compound-document header shared by legacy Word (.doc) files. */
    private static final byte[] DOC_HEADER = {
            (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1 };

    /**
     * Largest accepted Special Order document, in megabytes. Deliberately below the
     * servlet multipart ceiling so a file between this limit and that ceiling gets a
     * readable 400 instead of an opaque 413.
     */
    @Value("${rpis.special-order.max-size-mb:10}")
    private long specialOrderMaxSizeMb = 10;

    public static final String SPECIAL_ORDER_NUMBER_REQUIRED_MESSAGE =
            "A Special Order (SO) number is required to approve this proposal.";
    public static final String SPECIAL_ORDER_NUMBER_TOO_LONG_MESSAGE =
            "The Special Order number must be 100 characters or fewer.";
    public static final String FORWARD_TO_OVCAF_NOT_ALLOWED_MESSAGE =
            "Only OVCRIGE can forward a proposal to OVCAF, and only after REC approval. "
                    + "The proposal must be at REC_APPROVED.";
    public static final String FORWARD_TO_OC_NOT_ALLOWED_MESSAGE =
            "Only OVCRIGE, after REC approval, can forward a proposal to the Chancellor's Office. "
                    + "OVCAF hands the proposal over by approving the budget validation.";
    public static final String SPECIAL_ORDER_FORMAT_MESSAGE =
            "Invalid file format. Please upload the Special Order as a PDF, DOC or DOCX file.";
    public static final String SPECIAL_ORDER_EMPTY_MESSAGE =
            "The uploaded Special Order document is empty. Please choose a valid file.";
    public static final String SPECIAL_ORDER_NOT_AT_OC_MESSAGE =
            "Only a proposal awaiting the Chancellor's final approval can be approved. "
                    + "The proposal must be at FOR_OC_APPROVAL.";
    public static final String SPECIAL_ORDER_DRAFT_EMPTY_MESSAGE =
            "Enter the SO number or attach the SO document before saving a draft.";
    public static final String RETURN_TO_ORPS_NOT_AT_OC_MESSAGE =
            "Only a proposal awaiting the Chancellor's final approval can be returned to ORPS. "
                    + "The proposal must be at FOR_OC_APPROVAL.";

    /** Accepted range of the personnel percentage. */
    public static final int TIME_DEVOTED_MIN = 0;
    public static final int TIME_DEVOTED_MAX = 100;

    /** Message shown by the form as well, so both layers report the same reason. */
    public static final String TIME_DEVOTED_MESSAGE =
            "% Time Devoted must be a number between 0 and 100.";

    // Proposal ID: 3-digit continuous counter; revision: 2 digits (00 = initial).
    // Document format: MSUN-ORPS-DA-{proposalId}-{year}-REV{revisionNo}

    /**
     * Allocates the next 3-digit proposal code from the database sequence; safe
     * under concurrent submissions and multiple backend instances.
     */
    private String generateNextProposalCode() {
        Number next = proposalRepository.nextProposalCodeSequence();
        if (next == null) {
            throw new IllegalStateException(
                    "Unable to allocate the next proposal code: the proposal_code_seq sequence is unavailable.");
        }
        return String.format("%03d", next.longValue());
    }

    /** Builds MSUN-ORPS-DA-{proposalCode}-{year}-REV{revisionNo}. */
    private String generateDocumentId(String proposalCode, int revisionNumber) {
        int year = Year.now().getValue();
        return String.format("MSUN-ORPS-DA-%s-%d-REV%02d", proposalCode, year, revisionNumber);
    }

    public List<Proposal> getAllProposals() {
        return proposalRepository.findAll();
    }

    public List<Proposal> getProposalsByStatus(String status) {
        return proposalRepository.findByStatus(status.toUpperCase());
    }

    public List<Proposal> getProposalsByProponent(Long proponentId) {
        User proponent = userRepository.findById(proponentId)
                .orElseThrow(() -> new IllegalArgumentException("Proponent not found: " + proponentId));
        return proposalRepository.findByProponent(proponent);
    }

    public List<Proposal> getProposalsByStatusIn(List<String> statuses) {
        return proposalRepository.findByStatusIn(statuses);
    }

    public Proposal getProposalById(Long id) {
        return proposalRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Proposal not found: " + id));
    }

    /**
     * Lists proposals for the caller, enforcing ownership server-side.
     * <p>
     * Only explicitly authorized staff/reviewer roles ({@link CurrentUser#isPrivileged()})
     * may see the university-wide set. Every other caller — a Faculty Proponent or
     * any unrecognized role — is scoped to their own proposals, so the endpoint
     * fails closed instead of leaking records. The {@code requestedProponentId}
     * supplied by the frontend is ignored for non-privileged callers.
     */
    public List<Proposal> getProposalsForCurrentUser(Long requestedProponentId, String status, List<String> statusIn) {
        return getProposalsForCurrentUser(requestedProponentId, status, statusIn, (String) null);
    }

    /** Backwards-compatible shorthand for the original submission-date ordering. */
    public List<Proposal> getProposalsForCurrentUser(Long requestedProponentId, String status,
            List<String> statusIn, boolean sortBySubmittedAt) {
        return getProposalsForCurrentUser(requestedProponentId, status, statusIn,
                sortBySubmittedAt ? "submittedAt" : null);
    }

    /**
     * As above, optionally ordered by workflow event date. Newest first, nulls last,
     * id descending as tie-breaker; opt-in (`sort=<field>`) so other callers keep the
     * repository's default order.
     */
    public List<Proposal> getProposalsForCurrentUser(Long requestedProponentId, String status,
            List<String> statusIn, String sort) {
        List<Proposal> proposals = new ArrayList<>(
                loadProposalsForCurrentUser(requestedProponentId, status, statusIn));
        Comparator<Proposal> ordering = orderingFor(sort);
        if (ordering != null) {
            proposals.sort(ordering);
        }
        return proposals;
    }

    /** One page of the caller's authorized proposals; the legacy array endpoint is unchanged. */
    public com.rpis.backend.dto.ProposalPageResponse getProposalPage(Long requestedProponentId,
            String status, List<String> statusIn, String sort, String search, int page, int size) {
        return getProposalPage(requestedProponentId, status, statusIn, sort, search,
                null, null, null, page, size);
    }

    /**
     * As above, narrowed by college and inclusive {@code yyyy-MM-dd} submission range.
     * Malformed dates are ignored; the response reports the distinct colleges in the
     * category so the filter dropdown stays accurate.
     */
    public com.rpis.backend.dto.ProposalPageResponse getProposalPage(Long requestedProponentId,
            String status, List<String> statusIn, String sort, String search,
            String college, String submittedFrom, String submittedTo, int page, int size) {
        List<Proposal> proposals = new ArrayList<>(
                getProposalsForCurrentUser(requestedProponentId, null, statusIn, sort));

        String exactStatus = ProposalStatus.normalize(status);
        if (exactStatus != null) {
            proposals = proposals.stream()
                    .filter(proposal -> exactStatus.equals(ProposalStatus.normalize(proposal.getStatus())))
                    .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        }

        String keyword = search == null ? null : search.trim().toLowerCase(java.util.Locale.ROOT);
        if (keyword != null && !keyword.isEmpty()) {
            proposals = proposals.stream()
                    .filter(proposal -> matchesListSearch(proposal, keyword))
                    .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        }

        // The dropdown offers every college the current category (and search) actually
        // contains, computed before the college filter narrows the page.
        List<String> colleges = proposals.stream()
                .map(Proposal::getCollege)
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));

        String wantedCollege = college == null ? null : college.trim();
        if (wantedCollege != null && !wantedCollege.isEmpty()) {
            proposals = proposals.stream()
                    .filter(proposal -> proposal.getCollege() != null
                            && wantedCollege.equalsIgnoreCase(proposal.getCollege().trim()))
                    .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        }

        LocalDate from = parseDateBound(submittedFrom);
        LocalDate to = parseDateBound(submittedTo);
        if (from != null || to != null) {
            proposals = proposals.stream()
                    .filter(proposal -> {
                        LocalDateTime submittedAt = proposal.getSubmittedAt();
                        if (submittedAt == null) {
                            return false;
                        }
                        LocalDate submitted = submittedAt.toLocalDate();
                        return (from == null || !submitted.isBefore(from))
                                && (to == null || !submitted.isAfter(to));
                    })
                    .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        }

        int safeSize = Math.min(Math.max(size, 1), 100);
        int totalItems = proposals.size();
        int totalPages = Math.max(1, (int) Math.ceil(totalItems / (double) safeSize));
        int safePage = Math.min(Math.max(page, 1), totalPages);
        int fromIndex = Math.min((safePage - 1) * safeSize, totalItems);
        int toIndex = Math.min(fromIndex + safeSize, totalItems);

        com.rpis.backend.dto.ProposalPageResponse response =
                new com.rpis.backend.dto.ProposalPageResponse();
        response.setItems(new ArrayList<>(proposals.subList(fromIndex, toIndex)));
        response.setPage(safePage);
        response.setSize(safeSize);
        response.setTotalItems(totalItems);
        response.setTotalPages(totalPages);
        response.setColleges(colleges);
        return response;
    }

    /** An optional {@code yyyy-MM-dd} bound; anything unparseable is treated as absent. */
    private static LocalDate parseDateBound(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private static boolean matchesListSearch(Proposal proposal, String keyword) {
        return containsIgnoreCase(proposal.getDocumentId(), keyword)
                || containsIgnoreCase(proposal.getProposalCode(), keyword)
                || containsIgnoreCase(proposal.getProjectTitle(), keyword)
                || containsIgnoreCase(proposal.getProjectLeader(), keyword)
                || containsIgnoreCase(proposal.getProgramTitle(), keyword);
    }

    private static boolean containsIgnoreCase(String value, String keyword) {
        return value != null && value.toLowerCase(java.util.Locale.ROOT).contains(keyword);
    }

    /** Supported sort keys; an unrecognised value is ignored. */
    private static Comparator<Proposal> orderingFor(String sort) {
        if (sort == null) {
            return null;
        }
        return switch (sort.trim()) {
            case "submittedAt" -> newestFirst(Proposal::getSubmittedAt);
            case "endorsedAt" -> newestFirst(Proposal::getEndorsedAt);
            case "returnedAt" -> newestFirst(Proposal::getReturnedAt);
            case "revisionForwardedAt" -> newestFirst(Proposal::getRevisionForwardedAt);
            case "updatedAt" -> newestFirst(Proposal::getUpdatedAt);
            case "createdAt" -> newestFirst(Proposal::getCreatedAt);
            default -> null;
        };
    }

    /** Newest first, nulls last, id descending as tie-breaker. */
    private static Comparator<Proposal> newestFirst(
            java.util.function.Function<Proposal, LocalDateTime> timestamp) {
        return Comparator
                .comparing(timestamp, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(Proposal::getId, Comparator.nullsLast(Comparator.reverseOrder()));
    }

    private List<Proposal> loadProposalsForCurrentUser(Long requestedProponentId, String status,
            List<String> statusIn) {
        String normalizedStatus = ProposalStatus.normalize(status);
        List<String> normalizedStatuses = ProposalStatus.withForReviewAliases(statusIn);
        // A filter for either submission spelling must return both the current and the
        // legacy rows, so it is served by a statusIn query instead of an exact match.
        if (normalizedStatus != null && ProposalStatus.isForReview(normalizedStatus)) {
            normalizedStatuses = ProposalStatus.withForReviewAliases(List.of(normalizedStatus));
            normalizedStatus = null;
        }

        if (!currentUser.isPrivileged()) {
            // Own-records-only. requireUserId() fails with 401 when unauthenticated,
            // so an unidentified caller can never fall through to the full list.
            User me = userRepository.findById(currentUser.requireUserId())
                    .orElseThrow(() -> new IllegalArgumentException("Proponent not found"));
            if (normalizedStatus != null) {
                return proposalRepository.findByProponentAndStatus(me, normalizedStatus);
            }
            if (!normalizedStatuses.isEmpty()) {
                return proposalRepository.findByProponentAndStatusIn(me, normalizedStatuses);
            }
            return proposalRepository.findByProponent(me);
        }

        // Privileged staff/reviewers keep the existing university-wide view.
        if (requestedProponentId != null) {
            return getProposalsByProponent(requestedProponentId);
        }
        if (normalizedStatus != null) {
            return getProposalsByStatus(normalizedStatus);
        }
        if (!normalizedStatuses.isEmpty()) {
            return getProposalsByStatusIn(normalizedStatuses);
        }
        return getAllProposals();
    }

    /** Loads a proposal with ownership enforced for Proponents. */
    public Proposal getProposalByIdForCurrentUser(Long id) {
        Proposal proposal = getProposalById(id);
        currentUser.requireAccessTo(proposal);
        return proposal;
    }

    @Transactional
    public Proposal saveProposal(ProposalRequest request, Long proposalId) {
        Proposal proposal;
        boolean isNewProposal = (proposalId == null);
        boolean isRevisionResubmission = false;
        String revisionRemarks = null;

        if (proposalId != null) {
            // Lock the row for the duration of the transaction so two simultaneous
            // revision resubmissions of the same proposal are serialized and cannot
            // allocate the same revision number / document id.
            proposal = proposalRepository.findByIdForUpdate(proposalId)
                    .orElseThrow(() -> new IllegalArgumentException("Proposal not found: " + proposalId));
            // A Proponent may only modify a proposal they own.
            currentUser.requireAccessTo(proposal);
            // Only a request carrying a submission status is a resubmission; a draft
            // save leaves revision state, number and deadline untouched.
            if (proposalVersionService.isRevisionStatus(proposal.getStatus())
                    && ProposalStatus.isSubmissionRequest(request.getStatus())) {
                isRevisionResubmission = true;
                // Preserve the reviewer's return remarks before the row is overwritten, and
                // snapshot the previous submission so it is never lost from history.
                revisionRemarks = proposal.getRemarks();
                proposalVersionService.ensureBaseline(proposal);

                // Enforce the RPS-set revision deadline: the Proponent cannot submit the
                // revised proposal after the deadline.
                if (proposal.getRevisionDeadline() != null
                        && LocalDateTime.now().isAfter(proposal.getRevisionDeadline())) {
                    throw new IllegalStateException(
                            "The revision deadline has passed. Revision submission is no longer available.");
                }
            }
        } else {
            proposal = new Proposal();
            // The owner is always derived from the authenticated principal, never from
            // the (spoofable) request payload.
            proposal.setProponent(resolveOwnerForNewProposal(request));
        }

        // Notifications are raised only for a real status transition, so re-saving an
        // already submitted draft cannot duplicate them.
        String previousStatus = ProposalStatus.normalize(proposal.getStatus());

        // Validate before writing so an unsupported status returns a readable 400
        // instead of a PostgreSQL foreign-key violation. Both submission spellings are
        // stored as FOR REVIEW.
        String requestedStatus = ProposalStatus.toStoredStatus(request.getStatus());
        if (requestedStatus != null) {
            ProposalStatus.requireSupportedStatus(requestedStatus);
        }

        // Announcement gatekeeper: new proposals and final submissions require an active
        // announcement; revision resubmissions of an already submitted proposal do not.
        boolean isSubmission = ProposalStatus.isSubmissionRequest(request.getStatus());

        // The "Address *" / "Contact *" sections are validated again here, so a
        // request cannot bypass the form's own checks. Drafts are exempt: they are
        // saved while the proponent is still filling the form in.
        if (isSubmission) {
            validateAddressAndContact(request);
            validateCooperatingAgencies(request);
        }
        ProposalAnnouncement activeAnnouncement = null;
        // An explicit call selection wins over the implicit active announcement.
        Long selectedAnnouncementId = request.getProposalAnnouncementId();
        boolean hasSelectedCall = selectedAnnouncementId != null;

        if ((isNewProposal || isSubmission) && !isRevisionResubmission && !hasSelectedCall) {
            activeAnnouncement = proposalAnnouncementService.getActiveAnnouncementOrNull();
            if (activeAnnouncement == null) {
                throw new IllegalStateException(
                        "Submissions are currently closed. There is no active proposal announcement at this time.");
            }
        }

        // Associate the proposal with the active submission window so RPS can later
        // enforce that announcements with submitted proposals cannot be deleted.
        if (activeAnnouncement != null) {
            proposal.setProposalAnnouncementId(activeAnnouncement.getId());
        }

        // Validate the selected call when it is used or changed; re-saving a draft that
        // already carries its (possibly closed) call stays possible.
        if (hasSelectedCall && !isRevisionResubmission
                && (isNewProposal || isSubmission
                        || !selectedAnnouncementId.equals(proposal.getProposalAnnouncementId()))) {
            proposal.setProposalAnnouncementId(
                    proposalAnnouncementService.requireOpenAnnouncement(selectedAnnouncementId).getId());
        }

        if (isNewProposal) {
            String proposalCode = generateNextProposalCode();
            proposal.setProposalCode(proposalCode);
            proposal.setRevisionNumber(0);
            proposal.setDocumentId(generateDocumentId(proposalCode, 0));
        }
        else if (isRevisionResubmission) {
            int newRevisionNumber = (proposal.getRevisionNumber() != null ? proposal.getRevisionNumber() : 0) + 1;
            proposal.setRevisionNumber(newRevisionNumber);
            proposal.setDocumentId(generateDocumentId(proposal.getProposalCode(), newRevisionNumber));
        }

        // Owner reassignment is only permitted for privileged roles on an existing
        // proposal; a Proponent can never move their proposal to another user.
        if (!isNewProposal && currentUser.isPrivileged() && request.getProponentId() != null) {
            User proponent = userRepository.findById(request.getProponentId())
                    .orElseThrow(
                            () -> new IllegalArgumentException("Proponent not found: " + request.getProponentId()));
            proposal.setProponent(proponent);
        }

        proposal.setProgramTitle(request.getProgramTitle());
        proposal.setProjectTitle(request.getProjectTitle());
        // Person names are stored in the one RPIS format (see PersonNameFormatter), so a
        // client that bypasses the browser cannot save an all-uppercase or lowercase name.
        proposal.setProjectLeader(PersonNameFormatter.format(request.getProjectLeader()));
        proposal.setProjectLeaderSex(request.getProjectLeaderSex());
        // Validated server-side on new proposals and drafts; proposal in review keep
        // their existing duration handling.
        boolean applySelectedDuration = isNewProposal
                || proposal.getStatus() == null
                || "DRAFT".equalsIgnoreCase(proposal.getStatus());
        proposal.setDuration(applySelectedDuration
                ? validateSelectedDuration(request.getDuration())
                : request.getDuration());
        proposal.setCollege(request.getCollege());
        applyAddressAndContact(proposal, request);
        // Cooperating agencies: the legacy text is only written when the request carries
        // it. A null value means "this client does not edit the section" and preserves the
        // stored text; an explicitly sent empty string still clears it.
        if (request.getCooperatingAgencies() != null) {
            proposal.setCooperatingAgencies(request.getCooperatingAgencies());
        }
        proposal.setResearchType(request.getResearchType());
        proposal.setInnovationGoals(request.getInnovationGoals());
        proposal.setSectorRelevance(request.getSectorRelevance());
        // Only when sent: a partial save must not wipe the stored SDGs. An explicitly
        // empty list still clears them.
        if (request.getSdg() != null) {
            proposal.setSdg(request.getSdg());
        }
        proposal.setExecutiveSummary(request.getExecutiveSummary());
        proposal.setRationale(request.getRationale());
        proposal.setFramework(request.getFramework());
        proposal.setObjectivesGeneral(request.getObjectivesGeneral());
        proposal.setObjectivesSpecific(request.getObjectivesSpecific());
        proposal.setReview(request.getReview());
        // Uploaded-document names: null means "this save does not mention the document"
        // and preserves the stored reference; an explicit '' is the revision form's
        // Remove action and clears it. The bytes and stored paths are managed by the
        // dedicated upload endpoints, never by this DTO.
        if (request.getReviewFileName() != null) {
            proposal.setReviewFileName(request.getReviewFileName());
        }
        proposal.setMethodology(request.getMethodology());
        if (request.getRoadmapFileName() != null) {
            proposal.setRoadmapFileName(request.getRoadmapFileName());
        }
        proposal.setTechnologyTrl(request.getTechnologyTrl());
        proposal.setOutputs(request.getOutputs());
        proposal.setOutcomes(request.getOutcomes());
        proposal.setImpactEconomic(request.getImpactEconomic());
        proposal.setImpactSocial(request.getImpactSocial());
        proposal.setBeneficiaries(request.getBeneficiaries());
        if (request.getBeneficiariesFileName() != null) {
            proposal.setBeneficiariesFileName(request.getBeneficiariesFileName());
        }
        // Display name only; bytes and stored path come from #attachEndorsementDocument.
        if (request.getEndorsementFileName() != null) {
            proposal.setEndorsementFileName(request.getEndorsementFileName());
        }
        proposal.setSustainability(request.getSustainability());

        // Written only when carried by the request; an explicit empty string clears.
        if (request.getSubmittedByName() != null) {
            proposal.setSubmittedByName(PersonNameFormatter.format(request.getSubmittedByName()));
        }
        if (request.getSubmittedByDesignation() != null) {
            proposal.setSubmittedByDesignation(request.getSubmittedByDesignation());
        }
        if (request.getSubmittedByDate() != null) {
            proposal.setSubmittedByDate(request.getSubmittedByDate());
        }
        if (request.getEndorsedByName() != null) {
            proposal.setEndorsedByName(PersonNameFormatter.format(request.getEndorsedByName()));
        }
        if (request.getEndorsedByDesignation() != null) {
            proposal.setEndorsedByDesignation(request.getEndorsedByDesignation());
        }
        if (request.getEndorsedByDate() != null) {
            proposal.setEndorsedByDate(request.getEndorsedByDate());
        }

        // Section 19 - GAD Checklist 2. Total and completion are recalculated here,
        // never trusted from the client, and mirrored onto legacy gadScore.
        GadChecklistData incomingChecklist = request.getGadChecklist();
        boolean hadStoredChecklist = proposal.getGadChecklist() != null;
        if (incomingChecklist != null) {
            GadChecklistScoring.recalculate(incomingChecklist);
            boolean draft = request.getStatus() == null || "DRAFT".equalsIgnoreCase(request.getStatus());
            if (!draft && !Boolean.TRUE.equals(incomingChecklist.getCompleted())) {
                throw new IllegalArgumentException(
                        "Please select No, Partly or Yes for every GAD assessment item before submitting the proposal.");
            }
            proposal.setGadChecklist(incomingChecklist);
            // Mirror the derived total only when the checklist is actually in use: a legacy
            // proposal that only has a stored GAD score/file must not be zeroed by an empty
            // checklist object, while a checklist the proponent clears on purpose (it was
            // stored before) does update the score.
            boolean hasResponses = incomingChecklist.getResponses() != null
                    && incomingChecklist.getResponses().values().stream()
                            .anyMatch(value -> value != null && !value.isBlank());
            if (hasResponses || hadStoredChecklist) {
                proposal.setGadScore(incomingChecklist.getTotalScore());
            }
        } else if (request.getGadScore() != null) {
            proposal.setGadScore(request.getGadScore());
        }
        if (request.getGadFileName() != null) {
            proposal.setGadFileName(request.getGadFileName());
        }

        // Server-side GAD requirement of a final submission: a proposal that neither sends
        // nor already stores a completed checklist must carry a legacy GAD document. Old
        // proposals (legacy document) and revision resubmissions stay accepted. A proposal
        // that is already FOR REVIEW (or the legacy SUBMITTED spelling of the same state)
        // is not a new submission either - that is the state a losing thread sees when two
        // revision resubmissions race (the winner has already written the status), and
        // re-validating it there would replace the integrity violation the workflow relies
        // on with an unrelated content error.
        if (isSubmission && !isRevisionResubmission && incomingChecklist == null
                && !ProposalStatus.isForReview(proposal.getStatus())) {
            boolean storedChecklistComplete = proposal.getGadChecklist() != null
                    && Boolean.TRUE.equals(proposal.getGadChecklist().getCompleted());
            if (!storedChecklistComplete && isBlank(proposal.getGadFileName())) {
                throw new IllegalArgumentException(
                        "Please select No, Partly or Yes for every GAD assessment item before submitting the proposal.");
            }
        }
        // The legacy single-text plan is only written when the request actually carries it,
        // so a client that does not send the section (the RPS flows, an integration) can
        // never blank the stored plan. An empty string still clears it deliberately.
        if (request.getRisks() != null) {
            proposal.setRisks(request.getRisks());
        }
        // Section 21 - Risk Management Plan. The structured table is the authoritative
        // form of the plan: every complete entry is stored with its four fields kept
        // separate, and the legacy `risks` column above is filled with the readable
        // rendering of those entries so every screen, export and print view that predates
        // the table keeps working. The section is only touched when the request actually
        // carries it, so a client that does not edit it (the RPS forward flows, a legacy
        // client) can never wipe the stored rows, and an old proposal whose plan is only
        // hand-written text keeps that text as it is.
        if (request.getRiskManagement() != null) {
            List<RiskManagementEntry> riskEntries = validateRiskManagement(request.getRiskManagement(),
                    isSubmission);
            proposal.setRiskManagement(riskEntries);
            if (!riskEntries.isEmpty()) {
                proposal.setRisks(renderRiskManagement(riskEntries));
            }
        }
        proposal.setLimitationsText(request.getLimitationsText());
        proposal.setOtherProjectsNumber(request.getOtherProjectsNumber());

        // Status. Both submission spellings ("SUBMITTED" from the current client and the
        // stored "FOR REVIEW") are persisted as FOR REVIEW; every other supported status
        // is uppercased exactly as before. The value was validated above, so only a
        // workflow status can reach the entity.
        if (request.getStatus() != null) {
            if (requestedStatus != null) {
                proposal.setStatus(requestedStatus);
            }
        } else if (proposal.getStatus() == null) {
            proposal.setStatus(ProposalStatus.DRAFT);
        }

        // Only a transition into FOR REVIEW records the submission date, so later edits
        // never overwrite it.
        if (ProposalStatus.isForReview(proposal.getStatus())
                && !ProposalStatus.isForReview(previousStatus)) {
            proposal.setSubmittedAt(LocalDateTime.now());
        }

        try {
            if (request.getStartDate() != null && !request.getStartDate().isEmpty()) {
                proposal.setStartDate(LocalDate.parse(request.getStartDate()));
            }
        } catch (DateTimeParseException e) {
        }
        try {
            if (request.getEndDate() != null && !request.getEndDate().isEmpty()) {
                proposal.setEndDate(LocalDate.parse(request.getEndDate()));
            }
        } catch (DateTimeParseException e) {
        }

        // End Date is computed from start + duration (see validateProjectPeriod), enforced
        // here too so an API request cannot store another date.
        if (applySelectedDuration) {
            validateProjectPeriod(proposal.getStartDate(), proposal.getEndDate(), proposal.getDuration());
        }

        // Section 23 (Literature Cited): null leaves stored values untouched.
        if (request.getReferencesText() != null) {
            proposal.setReferencesText(request.getReferencesText().trim());
        }
        if (request.getReferencesJson() != null) {
            proposal.setReferencesJson(request.getReferencesJson().trim());
        }

        // Legacy clients send the structured list of author/title/year instead: keep
        // formatting it as text (they do not send referencesText).
        if (request.getReferences() != null && request.getReferencesText() == null) {
            StringBuilder sb = new StringBuilder();
            for (ProposalRequest.ReferenceDTO ref : request.getReferences()) {
                if (ref.getAuthor() != null || ref.getTitle() != null || ref.getYear() != null) {
                    sb.append(ref.getAuthor()).append(". (")
                            .append(ref.getYear()).append("). ")
                            .append(ref.getTitle()).append(".\n");
                }
            }
            proposal.setReferencesText(sb.toString().trim());
        }

        // Stored keys captured before clearing: they let a revision resubmit an agenda
        // from an older (now deactivated) framework.
        List<String> storedAgendaKeys = request.getPriorityAgenda() != null
                ? proposal.getPriorityAgendas().stream()
                        .map(ProposalPriorityAgenda::getAgendaKey)
                        .filter(Objects::nonNull)
                        .toList()
                : List.of();

        // Each child list is cleared only when the request carries it, so a partial save
        // never deletes rows it did not mention.
        if (request.getSites() != null) {
            proposal.getSites().clear();
        }
        if (request.getLogFrame() != null) {
            proposal.getLogFrames().clear();
        }
        if (request.getPersonnel() != null) {
            proposal.getPersonnel().clear();
        }
        if (request.getBudget() != null) {
            proposal.getBudget().clear();
        }
        if (request.getOtherProjects() != null) {
            proposal.getOtherProjects().clear();
        }
        if (request.getPriorityAgenda() != null) {
            proposal.getPriorityAgendas().clear();
        }

        // Save parent proposal to generate ID if new
        proposal = proposalRepository.save(proposal);

        // Selection is stored relationally and the legacy text column derived from it,
        // so the two cannot drift; old clients send only the text.
        if (request.getCooperatingAgencyIds() != null) {
            List<CooperatingAgency> selectedAgencies = cooperatingAgencyService
                    .replaceSelection(proposal, request.getCooperatingAgencyIds());
            proposal.setCooperatingAgencies(CooperatingAgencyService.describeSelection(selectedAgencies));
        }

        if (request.getSites() != null) {
            for (ProposalRequest.SiteDTO s : request.getSites()) {
                ProposalSite site = new ProposalSite(null, proposal, s.getCountry(), s.getRegion(), s.getProvince(),
                        s.getDistrict(), s.getMunicipality(), s.getBarangay());
                proposal.getSites().add(site);
            }
        }

        if (request.getLogFrame() != null) {
            for (ProposalRequest.LogFrameDTO lf : request.getLogFrame()) {
                ProposalLogFrame logFrame = new ProposalLogFrame(null, proposal, lf.getOutcome(), lf.getOutput());
                proposal.getLogFrames().add(logFrame);
            }
        }

        // Section 24 "% Time Devoted" values are normalized to a plain 0-100 number;
        // a non-number is rejected on submission but kept on a draft.
        if (request.getPersonnel() != null) {
            int position = 0;
            for (ProposalRequest.PersonnelDTO p : request.getPersonnel()) {
                position++;
                String timeDevoted = normalizeTimeDevoted(p.getTime(), position, isSubmission);
                ProposalPersonnel personnel = new ProposalPersonnel(null, proposal, p.getPosition(), timeDevoted,
                        p.getResponsibilities());
                proposal.getPersonnel().add(personnel);
            }
        }

        if (request.getBudget() != null) {
            for (ProposalRequest.BudgetDTO b : request.getBudget()) {
                ProposalBudget budget = new ProposalBudget(null, proposal, b.getAgency(), b.getPs(), b.getMooe(),
                        b.getEo(), b.getTotal());
                proposal.getBudget().add(budget);
            }
        }

        if (request.getOtherProjects() != null) {
            for (ProposalRequest.OtherProjectDTO op : request.getOtherProjects()) {
                ProposalOtherProject otherProject = new ProposalOtherProject(null, proposal, op.getTitle(),
                        op.getAgency(), op.getInvolvement());
                proposal.getOtherProjects().add(otherProject);
            }
        }

        // Limitations table. Only touched when the request actually carries the table,
        // so a form that does not edit it (the revision form) can never wipe existing
        // rows — that previously caused silent data loss on every resubmission.
        if (request.getLimitationsTable() != null) {
            proposal.getLimitations().clear();
            for (ProposalRequest.LimitationDTO l : request.getLimitationsTable()) {
                ProposalLimitation limitation = new ProposalLimitation(null, proposal, l.getLimitation(),
                        l.getRemarks());
                proposal.getLimitations().add(limitation);
            }
        }

        // Section 05: keys must exist in active master data or in this proposal's stored
        // keys; unknown or inactive keys get a 400.
        if (request.getPriorityAgenda() != null) {
            Set<String> allowedAgendaKeys = priorityAgendaService.allowedProposalKeys(storedAgendaKeys);
            for (Map.Entry<String, ProposalRequest.PriorityAgendaDTO> entry : request.getPriorityAgenda().entrySet()) {
                String agendaKey = entry.getKey() == null ? "" : entry.getKey().trim();
                if (agendaKey.isEmpty()
                        || allowedAgendaKeys == null
                        || !allowedAgendaKeys.contains(agendaKey.toLowerCase(Locale.ROOT))) {
                    throw new IllegalArgumentException(
                            "Unknown or inactive priority agenda: " + entry.getKey());
                }
                ProposalRequest.PriorityAgendaDTO val = entry.getValue();
                ProposalPriorityAgenda agenda = new ProposalPriorityAgenda(null, proposal, agendaKey,
                        val.getSelected(), val.getValue());
                proposal.getPriorityAgendas().add(agenda);
            }
        }

        // Save again to cascade save child collections
        proposal = proposalRepository.save(proposal);

        // Versions are immutable; previous versions are never overwritten.
        if (proposalVersionService.isSubmissionStatus(proposal.getStatus())) {
            proposalVersionService.recordSubmission(proposal, isRevisionResubmission, revisionRemarks);
        }

        // A resubmission closes the open remark round so prior feedback becomes history.
        if (isRevisionResubmission) {
            proposalSectionRemarkService.closeActiveRound(proposal);
        }

        // Notify only when this save actually moved the proposal to a new status. A
        // resubmission gets its own wording so it is not reported as a brand-new proposal.
        // Both submission spellings are the same workflow state.
        boolean statusChanged = requestedStatus != null
                && !requestedStatus.equals(previousStatus)
                && !(ProposalStatus.isForReview(requestedStatus)
                        && ProposalStatus.isForReview(previousStatus));
        if (statusChanged) {
            proposalNotificationPolicy.notifyForStatus(proposal, isRevisionResubmission);
        }

        return proposal;
    }

    /**
     * Proponents always own new proposals; privileged roles may create on behalf of
     * another proponent.
     */
    private User resolveOwnerForNewProposal(ProposalRequest request) {
        if (!currentUser.isPrivileged()) {
            // Faculty Proponent (or any non-privileged role) always owns their own
            // submission; requireUserId() fails closed with 401 if unauthenticated.
            return userRepository.findById(currentUser.requireUserId())
                    .orElseThrow(() -> new IllegalArgumentException("Proponent not found"));
        }
        if (request.getProponentId() != null) {
            return userRepository.findById(request.getProponentId())
                    .orElseThrow(
                            () -> new IllegalArgumentException("Proponent not found: " + request.getProponentId()));
        }
        return null;
    }

    /**
     * Validates a proponent-selected project duration. Only the supported internally
     * funded durations (12, 24 or 36 months) are accepted.
     */
    private String validateSelectedDuration(String duration) {
        String normalized = duration == null ? null : duration.trim();
        if (normalized == null || !SUPPORTED_DURATIONS.contains(normalized)) {
            throw new IllegalArgumentException("Project duration must be one of 12, 24 or 36 months.");
        }
        return normalized;
    }

    /**
     * End Date is start date plus the selected months, clamped to the last valid day
     * (matches {@code src/utils/projectDates.js}). Unsupported durations only get the
     * ordering check.
     */
    private void validateProjectPeriod(LocalDate startDate, LocalDate endDate, String duration) {
        if (startDate == null || endDate == null) {
            return;
        }
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException(
                    "The project end date cannot be earlier than the start date (" + startDate + ").");
        }
        Integer months = supportedDurationMonths(duration);
        if (months == null) {
            return;
        }
        LocalDate calculatedEndDate = startDate.plusMonths(months);
        if (!endDate.equals(calculatedEndDate)) {
            throw new IllegalArgumentException("The project end date is calculated from the duration and"
                    + " the start date: a " + months + "-month project starting " + startDate
                    + " must end on " + calculatedEndDate + ".");
        }
    }

    /** Whole months of a supported duration, or null when the value is not one of them. */
    private Integer supportedDurationMonths(String duration) {
        String normalized = duration == null ? null : duration.trim();
        if (normalized == null || !SUPPORTED_DURATIONS.contains(normalized)) {
            return null;
        }
        try {
            return Integer.valueOf(normalized);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Statuses that must only be set through the RPS revision workflow. */
    private static final Set<String> REVISION_STATUSES = Set.of(
            "RPS_RETURNED", "REVISION", "REC_REVISION", "PENDING_REVISION", "RETURNED_TO_RPS");

    @Transactional
    public Proposal updateProposalStatus(Long id, String status) {
        String upper = ProposalStatus.normalize(status);
        if (upper == null) {
            throw new IllegalArgumentException("A proposal status is required.");
        }
        if (REVISION_STATUSES.contains(upper)) {
            throw new IllegalStateException(
                    "Revision statuses can only be set through the RPS revision workflow.");
        }
        // READY_FOR_RELEASE is a legacy state for records that predate the corrected
        // workflow. New proposals reach implementation only through OC's final approval;
        // OVCAF has no final-approval action, so the generic path must not create it.
        if ("READY_FOR_RELEASE".equals(upper)) {
            throw new IllegalStateException(
                    "READY_FOR_RELEASE is a legacy state and cannot be set through the "
                            + "generic status route.");
        }
        // Reject an unknown status before loading or changing the proposal. The legacy
        // SUBMITTED spelling is accepted and stored as FOR REVIEW, exactly like a save.
        String storedStatus = ProposalStatus.requireSupportedStatus(upper);
        Proposal proposal = getProposalById(id);
        currentUser.requireAccessTo(proposal);
        String previousStatus = ProposalStatus.normalize(proposal.getStatus());
        if (storedStatus.equals(previousStatus)) {
            // A retried or repeated request must not create a second notification for the
            // same transition.
            return proposal;
        }
        // An implementation-approved project has already passed the financial evaluation.
        // OVCAF must not be able to move it back through the budget route with the generic
        // status endpoint; its financial decision is closed.
        if (UserRoles.OVCAF.equalsIgnoreCase(currentUser.getRole())
                && "APPROVED".equals(previousStatus)) {
            throw new IllegalStateException(
                    "This proposal is Implementation Approved; its financial evaluation is closed.");
        }
        proposal.setStatus(storedStatus);
        if ("ENDORSED".equals(storedStatus)) {
            // The generic transition is the same workflow event as the dedicated
            // endorsement endpoint, so the endorsement date is recorded here too.
            proposal.setEndorsedAt(LocalDateTime.now());
        }
        recordStatusChange(proposal, previousStatus, storedStatus, null);
        proposal = proposalRepository.save(proposal);

        // Dispatch notifications to the next user level and the proponent
        proposalNotificationPolicy.notifyForStatus(proposal);

        return proposal;
    }

    /** Statuses at which OVCRIGE makes the second-stage budget-routing decision. */
    private static final Set<String> OVCRIGE_ROUTING_STATUSES = Set.of(
            "REC_APPROVED", "OVC_APPROVED");

    /** The signed-in role as a stored role name (upper case), or null when unauthenticated. */
    private String currentOffice() {
        String role = currentUser.getRole();
        return role == null ? null : role.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * OVCRIGE forwards an endorsed proposal to REC for review. The acting office is
     * recorded in the status history, so the timeline can show the actual office that
     * made the transition.
     */
    @Transactional
    public Proposal forwardToRec(Long proposalId) {
        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposal not found."));
        currentUser.requireAccessTo(proposal);
        if (!UserRoles.OVCRIGE.equals(currentOffice())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only OVCRIGE can forward a proposal to REC.");
        }
        String previousStatus = ProposalStatus.normalize(proposal.getStatus());
        if ("UNDER_REVIEW".equals(previousStatus)) {
            // Idempotent: a retried request must not notify REC twice.
            return proposal;
        }
        if (!"ENDORSED".equals(previousStatus)
                && !"OVCRIGE_COORDINATION".equals(previousStatus)
                && !ProposalStatus.isForReview(proposal.getStatus())) {
            throw new IllegalStateException(
                    "Only an endorsed proposal can be forwarded to REC for review.");
        }
        proposal.setStatus("UNDER_REVIEW");
        recordStatusChange(proposal, previousStatus, "UNDER_REVIEW", null);
        Proposal saved = proposalRepository.save(proposal);
        proposalNotificationPolicy.notifyForStatus(saved);
        return saved;
    }

    /**
     * OVCRIGE routes a REC-approved proposal to OVCAF for budget validation (Path A).
     * This is the only place the budget-required classification is set; OVCAF preserves
     * it when forwarding to OC.
     */
    @Transactional
    public Proposal forwardToOvcaf(Long proposalId) {
        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposal not found."));
        currentUser.requireAccessTo(proposal);
        if (!UserRoles.OVCRIGE.equals(currentOffice())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    FORWARD_TO_OVCAF_NOT_ALLOWED_MESSAGE);
        }
        String previousStatus = ProposalStatus.normalize(proposal.getStatus());
        if ("FOR_OVCAF_APPROVAL".equals(previousStatus)) {
            // Idempotent: a retried request must not notify OVCAF twice.
            return proposal;
        }
        if (!OVCRIGE_ROUTING_STATUSES.contains(previousStatus)) {
            throw new IllegalStateException(FORWARD_TO_OVCAF_NOT_ALLOWED_MESSAGE);
        }
        proposal.setNeedsBudget(Boolean.TRUE);
        proposal.setStatus("FOR_OVCAF_APPROVAL");
        recordStatusChange(proposal, previousStatus, "FOR_OVCAF_APPROVAL", null);
        Proposal saved = proposalRepository.save(proposal);
        proposalNotificationPolicy.notifyForStatus(saved);
        return saved;
    }

    /**
     * OVCRIGE forwards a REC-approved proposal needing no budget validation (Path B) to
     * OC. OVCAF never routes here; its hand-off to OC is the APPROVED_ENDORSED decision.
     */
    @Transactional
    public Proposal forwardToOc(Long proposalId) {
        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposal not found."));
        currentUser.requireAccessTo(proposal);
        String office = currentOffice();
        String previousStatus = ProposalStatus.normalize(proposal.getStatus());
        if (!UserRoles.OVCRIGE.equals(office)) {
            // OVCAF reaches OC only through the APPROVED_ENDORSED validation record;
            // routing here would hand the proposal to OC with no budget validation.
            throw new IllegalStateException(FORWARD_TO_OC_NOT_ALLOWED_MESSAGE);
        }
        if ("FOR_OC_APPROVAL".equals(previousStatus)) {
            // Idempotent: a retried request must not notify OC twice.
            return proposal;
        }
        if (!OVCRIGE_ROUTING_STATUSES.contains(previousStatus)) {
            throw new IllegalStateException(FORWARD_TO_OC_NOT_ALLOWED_MESSAGE);
        }
        proposal.setNeedsBudget(Boolean.FALSE);
        proposal.setStatus("FOR_OC_APPROVAL");
        recordStatusChange(proposal, previousStatus, "FOR_OC_APPROVAL", null);
        Proposal saved = proposalRepository.save(proposal);
        proposalNotificationPolicy.notifyForStatus(saved);
        return saved;
    }

    /** The roles that make up ORPS itself: they own the final rejection decision. */
    private static final Set<String> ORPS_ROLES = Set.of(
            UserRoles.RPS_ADMIN, UserRoles.RPS_STAFF);

    /** A proposal that has already moved past evaluation can no longer be rejected. */
    private static final Set<String> NON_REJECTABLE_STATUSES = Set.of(
            "APPROVED", "RELEASED", "COMPLETED");

    /**
     * A reviewing office rejects a proposal; centralized so offices cannot bypass the
     * rejection chain:
     * <ul>
     *   <li>ORPS finalizes directly to {@code REJECTED} and notifies the Proponent;</li>
     *   <li>other reviewing offices return the record to ORPS as
     *       {@code RETURNED_TO_RPS} with {@code return_kind='REJECTION'}; ORPS then
     *       forwards through {@link #finalizeRejection(Long, String)};</li>
     *   <li>OC's rejection at {@code FOR_OC_APPROVAL} is final and never handed to ORPS.</li>
     * </ul>
     * Remarks are mandatory and stored on the proposal, status history and notification.
     */
    @Transactional
    public Proposal rejectProposal(Long proposalId, String remarks) {
        String role = currentUser.getRole();
        String office = role == null ? null : role.trim().toUpperCase(Locale.ROOT);
        String reason = remarks == null || remarks.isBlank() ? null : truncate(remarks.trim(), 2000);
        if (reason == null) {
            throw new IllegalArgumentException("Rejection remarks are required.");
        }
        if (office == null) {
            throw new IllegalStateException("A signed-in reviewing role is required to reject a proposal.");
        }
        if (UserRoles.OC.equals(office)) {
            return rejectAsOc(proposalId, reason);
        }
        return ORPS_ROLES.contains(office)
                ? rejectAsOrps(proposalId, reason)
                : rejectToOrpsFromOffice(proposalId, office, reason);
    }

    /** ORPS rejects a proposal outright; this is the decision the Proponent receives. */
    private Proposal rejectAsOrps(Long proposalId, String reason) {
        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposal not found."));
        currentUser.requireAccessTo(proposal);

        String previousStatus = ProposalStatus.normalize(proposal.getStatus());
        if ("REJECTED".equals(previousStatus)) {
            // Idempotent: a retried request must not notify the Proponent twice.
            return proposal;
        }
        if (REVISION_STATUSES.contains(previousStatus)) {
            throw new IllegalStateException(
                    "Revision statuses can only be set through the RPS revision workflow.");
        }
        if (NON_REJECTABLE_STATUSES.contains(previousStatus)) {
            throw new IllegalStateException(
                    "This proposal has already completed its evaluation and can no longer be rejected.");
        }

        proposal.setStatus("REJECTED");
        proposal.setRemarks(reason);
        recordStatusChange(proposal, previousStatus, "REJECTED", reason);

        Proposal saved = proposalRepository.save(proposal);
        proposalNotificationPolicy.notifyForStatus(saved);
        return saved;
    }

    /** OC's rejection is final, notified directly to the Proponent and not handed to ORPS. */
    private Proposal rejectAsOc(Long proposalId, String reason) {
        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposal not found."));
        currentUser.requireAccessTo(proposal);

        String previousStatus = ProposalStatus.normalize(proposal.getStatus());
        if ("REJECTED".equals(previousStatus)) {
            // Idempotent: a retried request must not notify the Proponent twice.
            return proposal;
        }
        if (!"FOR_OC_APPROVAL".equals(previousStatus)) {
            throw new IllegalStateException(
                    "Only a proposal awaiting the Chancellor's final approval can be rejected by OC; its current status is "
                            + (previousStatus == null ? "unknown" : previousStatus) + ".");
        }

        Long actorId = currentUser.requireUserId();
        String actorName = userRepository.findById(actorId).map(User::getName).orElse(null);

        proposal.setStatus("REJECTED");
        proposal.setRemarks(reason);
        proposal.setReturnRemarks(reason);
        proposal.setReturnedByOffice(UserRoles.OC);
        proposal.setReturnKind("REJECTION");
        proposal.setReturnedByUserId(actorId);
        proposal.setReturnedByName(PersonNameFormatter.format(actorName));
        proposal.setReturnedAt(LocalDateTime.now());

        recordStatusChange(proposal, previousStatus, "REJECTED", reason);

        Proposal saved = proposalRepository.save(proposal);
        proposalNotificationPolicy.notifyForStatus(saved);
        return saved;
    }

    /** A reviewing office routes its rejection to ORPS instead of notifying the Proponent. */
    private Proposal rejectToOrpsFromOffice(Long proposalId, String office, String reason) {
        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposal not found."));
        currentUser.requireAccessTo(proposal);

        String previousStatus = ProposalStatus.normalize(proposal.getStatus());
        boolean alreadyHandedOff = "RETURNED_TO_RPS".equals(previousStatus)
                && "REJECTION".equalsIgnoreCase(
                        proposal.getReturnKind() == null ? "" : proposal.getReturnKind().trim());
        if (alreadyHandedOff || "REJECTED".equals(previousStatus)) {
            // Idempotent: a repeated click must not create a second ORPS notification.
            return proposal;
        }
        if (NON_REJECTABLE_STATUSES.contains(previousStatus)) {
            throw new IllegalStateException(
                    "This proposal has already completed its evaluation and can no longer be rejected.");
        }

        Long actorId = currentUser.requireUserId();
        String actorName = userRepository.findById(actorId).map(User::getName).orElse(null);

        proposal.setStatus("RETURNED_TO_RPS");
        proposal.setRemarks(reason);
        proposal.setReturnRemarks(reason);
        proposal.setReturnedByOffice(office);
        proposal.setReturnKind("REJECTION");
        proposal.setReturnedByUserId(actorId);
        proposal.setReturnedByName(PersonNameFormatter.format(actorName));
        proposal.setReturnedAt(LocalDateTime.now());
        // A fresh rejection hand-off restarts the revision-forward metadata; ORPS owns
        // the next step and no deadline has been set yet.
        proposal.setRevisionDeadline(null);
        proposal.setRevisionForwardedAt(null);
        proposal.setRevisionForwardedByName(null);
        proposal.setRevisionForwardedByUserId(null);
        proposal.setRevisionNotes(null);

        recordStatusChange(proposal, previousStatus, "RETURNED_TO_RPS", reason);

        Proposal saved = proposalRepository.save(proposal);
        proposalNotificationPolicy.notifyRpsRejectionReturned(saved, reason, office);
        return saved;
    }

    /**
     * RPS endorses a submitted proposal to OVCRIGE. Row lock serializes repeated clicks
     * (second sees {@code ENDORSED} and returns). Only submitted states ({@code FOR REVIEW}
     * or legacy {@code SUBMITTED}) may be endorsed. Notification is written in the same
     * status change, so a failure leaves neither a partial status nor a stray notification
     * behind.
     *
     * @param id the proposal the RPS has reviewed
     * @return the saved proposal, now at {@code ENDORSED}
     */
    @Transactional
    public Proposal endorseToOvcrige(Long id) {
        Proposal proposal = proposalRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new IllegalArgumentException("Proposal not found: " + id));
        currentUser.requireAccessTo(proposal);
        String previousStatus = ProposalStatus.normalize(proposal.getStatus());
        if ("ENDORSED".equals(previousStatus)) {
            // A retried or repeated submission is a no-op, not a second transition.
            return proposal;
        }
        if (!ProposalStatus.isForReview(previousStatus)) {
            throw new IllegalArgumentException(
                    "Only a proposal submitted for RPS review can be endorsed to OVCRIGE; its current status is "
                            + (previousStatus == null ? "unknown" : previousStatus) + ".");
        }
        proposal.setStatus("ENDORSED");
        proposal.setEndorsedAt(LocalDateTime.now());
        recordStatusChange(proposal, previousStatus, "ENDORSED", null);
        Proposal saved = proposalRepository.save(proposal);
        proposalNotificationPolicy.notifyForStatus(saved);
        return saved;
    }

    /**
     * Save a proposal entity directly (used when fields are set manually on the
     * entity).
     * Also dispatches notifications based on the current status.
     *
     * <p>Note: the endorsement -> proposal association is <em>not</em> applied here.
     * It is owned by the dedicated endpoint
     * {@code PUT /api/endorsements/{id}/link} ({@code EndorsementRequestService.linkProposal}),
     * which validates the endorsement, records the audit event and updates the
     * certification. An earlier draft of this method also tried to link the
     * endorsement from the proposal payload; that code was never called and did not
     * compile (it referenced members that do not exist), so it has been removed
     * rather than duplicated here.
     */
    @Transactional
    public Proposal saveProposalDirect(Proposal proposal) {
        proposal = proposalRepository.save(proposal);
        proposalNotificationPolicy.notifyForStatus(proposal);
        return proposal;
    }

    /**
     * The Chancellor's Office records the Special Order it has actually issued and gives
     * the final approval.
     *
     * <p>OC is the final approving authority in both paths of the corrected workflow: the
     * proposal reached it either directly from OVCRIGE (no budget) or after OVCAF validated
     * the budget. The budget routing is therefore no longer decided here - it was decided by
     * OVCRIGE at its second stage - and the classification is only written when the client
     * explicitly sends one.
     *
     * <p>Everything that can be checked without side effects is checked first (SO
     * number, document size/format). The proposal row is then locked
     * for the rest of the transaction and must still be at {@code FOR_OC_APPROVAL};
     * that check is what makes a retried or concurrent request harmless - it can
     * neither overwrite the first recorded SO nor advance a proposal a second time,
     * and an approval can never be recorded for a proposal that is not awaiting it.
     *
     * <p>An uploaded document is optional (records approved before document upload
     * existed carry only an SO number), but when one is supplied it is validated
     * before it is stored. The stored file is deleted again if the transaction rolls
     * back, including a commit-time failure, so a proposal can never keep a reference
     * to a file that was removed - and a failed request never leaves a stray upload
     * behind. When no document is supplied the previously recorded SO fields are
     * left untouched rather than blanked.
     *
     * @param proposalId      the proposal awaiting the Chancellor's final approval
     * @param soNumber        the SO number actually issued (required)
     * @param soFile          the issued SO document (optional)
     * @param needsBudget     only accepted for legacy records that were never routed; a
     *                        classification that contradicts the routed one is refused
     * @param chancellorNotes optional notes recorded with the approval
     * @return the saved proposal, now at {@code APPROVED}
     */
    @Transactional
    public Proposal approveWithSpecialOrder(Long proposalId, String soNumber, MultipartFile soFile,
                                            Boolean needsBudget, String chancellorNotes) {
        return approveWithSpecialOrder(proposalId, soNumber, soFile, needsBudget, chancellorNotes, false);
    }

    /**
     * Finalizes the OC approval. {@code removeSoFile} discards an SO document saved
     * earlier as a draft, so a file the Chancellor's Office removed in the form is
     * not resurrected by the final approval.
     */
    @Transactional
    public Proposal approveWithSpecialOrder(Long proposalId, String soNumber, MultipartFile soFile,
                                            Boolean needsBudget, String chancellorNotes,
                                            boolean removeSoFile) {
        String normalisedSoNumber = soNumber == null ? "" : soNumber.trim();
        if (normalisedSoNumber.isEmpty()) {
            throw new IllegalArgumentException(SPECIAL_ORDER_NUMBER_REQUIRED_MESSAGE);
        }
        if (normalisedSoNumber.length() > 100) {
            throw new IllegalArgumentException(SPECIAL_ORDER_NUMBER_TOO_LONG_MESSAGE);
        }

        // Read and validate the document before the row lock is taken, so an invalid
        // or oversized upload never holds a database lock.
        byte[] soBytes = null;
        String soFormat = null;
        if (soFile != null && !soFile.isEmpty()) {
            if (soFile.getSize() > getSpecialOrderMaxBytes()) {
                throw new IllegalArgumentException(getSpecialOrderMaxSizeMessage());
            }
            try {
                soBytes = soFile.getBytes();
            } catch (IOException e) {
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "The Special Order document could not be read.");
            }
            soFormat = readSpecialOrderFileFormat(soFile, soBytes);
        }

        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposal not found."));
        String status = proposal.getStatus() == null
                ? ""
                : proposal.getStatus().trim().toUpperCase(Locale.ROOT);
        if (!"FOR_OC_APPROVAL".equals(status)) {
            throw new IllegalStateException(SPECIAL_ORDER_NOT_AT_OC_MESSAGE);
        }

        // A document saved by an earlier SO draft, if any, is replaced or removed by
        // this approval. It is deleted only after the transaction commits.
        String previousPath = proposal.getSoFilePath();

        String storedPath = null;
        if (soBytes != null) {
            try {
                storedPath = uploadStorage.store(soBytes, SPECIAL_ORDER_DIR, "special-order." + soFormat);
            } catch (RuntimeException e) {
                // Surface the storage failure as an actionable server error; nothing has
                // been recorded on the proposal, so the previous state is intact.
                log.error("Could not store the Special Order document of proposal {}: {}",
                        proposalId, e.getMessage());
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "The Special Order document could not be stored. Please try again.", e);
            }
            deleteStoredSpecialOrderOnRollback(storedPath);
        }

        try {
            proposal.setSoNumber(normalisedSoNumber);
            // OVCRIGE decided the budget route when it forwarded the proposal. The
            // Chancellor's Office approves; it never chooses the path, so a conflicting
            // classification is refused rather than silently re-routing the record past
            // (or through) OVCAF. A legacy record with no stored classification keeps the
            // value supplied by the form.
            requireBudgetRoutingUnchanged(proposal, needsBudget);
            if (proposal.getNeedsBudget() == null) {
                proposal.setNeedsBudget(needsBudget);
            }
            proposal.setSoUploadedAt(LocalDateTime.now());
            if (storedPath != null) {
                proposal.setSoFileName(specialOrderDisplayName(soFile, soFormat));
                proposal.setSoFilePath(storedPath);
            } else if (removeSoFile) {
                proposal.setSoFileName(null);
                proposal.setSoFilePath(null);
            }
            String normalisedNotes = chancellorNotes != null && !chancellorNotes.isBlank()
                    ? truncate(chancellorNotes.trim(), 2000)
                    : null;
            if (normalisedNotes != null) {
                proposal.setRemarks(normalisedNotes);
            }
            // OC gives the final approval in both paths: after OVCAF budget validation
            // (Path A) or directly after OVCRIGE routed the proposal (Path B). The SO is
            // issued, so the proposal is approved for implementation.
            String targetStatus = "APPROVED";
            proposal.setStatus(targetStatus);
            // The transition is audited in the same transaction as the status change.
            recordStatusChange(proposal, "FOR_OC_APPROVAL", targetStatus, normalisedNotes);

            Proposal saved = proposalRepository.save(proposal);
            proposalNotificationPolicy.notifyForStatus(saved);
            if (previousPath != null && !previousPath.isBlank()
                    && (storedPath != null || removeSoFile)) {
                deleteStoredSpecialOrderAfterCommit(previousPath);
            }
            return saved;
        } catch (RuntimeException e) {
            // Compensates the filesystem write for a failure before commit. The rollback
            // synchronization above covers a failure during commit as well.
            if (storedPath != null) {
                uploadStorage.delete(storedPath);
            }
            throw e;
        }
    }

    /**
     * Saves the Special Order form as a draft without finalizing the approval: the
     * proposal's status is unchanged, no SO date is recorded and no notification is
     * sent. Only the fields entered in the form are written, so the form can be
     * reopened later and continue from where it was left.
     *
     * <p>At least an SO number or an SO document must be present (a budget value or
     * notes alone cannot be distinguished from an untouched proposal). Because a
     * draft never sets {@code soUploadedAt} and never changes the status, it is not an
     * approval, and it cannot move the proposal past the Chancellor's decision.
     *
     * @param proposalId      the proposal awaiting the Chancellor's final approval
     * @param soNumber        the SO number entered so far (optional)
     * @param soFile          an SO document to stage (optional)
     * @param needsBudget     only for a legacy record with no stored classification
     * @param chancellorNotes notes entered so far (optional)
     * @param removeSoFile    whether a previously staged SO document must be removed
     * @return the saved proposal, still at {@code FOR_OC_APPROVAL}
     */
    @Transactional
    public Proposal saveSpecialOrderDraft(Long proposalId, String soNumber, MultipartFile soFile,
                                          Boolean needsBudget, String chancellorNotes,
                                          boolean removeSoFile) {
        String normalisedSoNumber = soNumber == null ? "" : soNumber.trim();
        if (normalisedSoNumber.length() > 100) {
            throw new IllegalArgumentException(SPECIAL_ORDER_NUMBER_TOO_LONG_MESSAGE);
        }

        // Validate the document before the row lock is taken, so an invalid or
        // oversized upload never holds a database lock.
        byte[] soBytes = null;
        String soFormat = null;
        if (soFile != null && !soFile.isEmpty()) {
            if (soFile.getSize() > getSpecialOrderMaxBytes()) {
                throw new IllegalArgumentException(getSpecialOrderMaxSizeMessage());
            }
            try {
                soBytes = soFile.getBytes();
            } catch (IOException e) {
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "The Special Order document could not be read.");
            }
            soFormat = readSpecialOrderFileFormat(soFile, soBytes);
        }

        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposal not found."));
        String status = proposal.getStatus() == null
                ? ""
                : proposal.getStatus().trim().toUpperCase(Locale.ROOT);
        if (!"FOR_OC_APPROVAL".equals(status)) {
            throw new IllegalStateException(SPECIAL_ORDER_NOT_AT_OC_MESSAGE);
        }

        String previousPath = proposal.getSoFilePath();
        String previousFileName = proposal.getSoFileName();
        boolean keepsStoredFile = previousPath != null && !previousPath.isBlank() && !removeSoFile;
        if (normalisedSoNumber.isEmpty() && soBytes == null && !keepsStoredFile) {
            throw new IllegalArgumentException(SPECIAL_ORDER_DRAFT_EMPTY_MESSAGE);
        }
        // Whether an earlier draft wrote the SO fields (and therefore owned `remarks`).
        // On a first save with no notes, remarks may still hold REC/return comments and
        // must not be wiped; on a later save, an empty notes box clears the draft notes.
        boolean draftExisted = (proposal.getSoNumber() != null && !proposal.getSoNumber().isBlank())
                || (previousPath != null && !previousPath.isBlank());

        String storedPath = null;
        if (soBytes != null) {
            try {
                storedPath = uploadStorage.store(soBytes, SPECIAL_ORDER_DIR, "special-order." + soFormat);
            } catch (RuntimeException e) {
                log.error("Could not store the draft Special Order document of proposal {}: {}",
                        proposalId, e.getMessage());
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "The Special Order document could not be stored. Please try again.", e);
            }
            deleteStoredSpecialOrderOnRollback(storedPath);
        }

        try {
            String newSoNumber = normalisedSoNumber.isEmpty() ? null : normalisedSoNumber;
            // The route was fixed by OVCRIGE. A draft can carry a classification only for
            // a legacy record that has none yet; it can never change a routed one.
            requireBudgetRoutingUnchanged(proposal, needsBudget);
            String newFileName = previousFileName;
            if (storedPath != null) {
                newFileName = specialOrderDisplayName(soFile, soFormat);
            } else if (removeSoFile) {
                newFileName = null;
            }
            String newPath = storedPath != null ? storedPath : (removeSoFile ? null : previousPath);

            proposal.setSoNumber(newSoNumber);
            if (proposal.getNeedsBudget() == null) {
                proposal.setNeedsBudget(needsBudget);
            }
            if (storedPath != null) {
                proposal.setSoFileName(newFileName);
                proposal.setSoFilePath(newPath);
            } else if (removeSoFile) {
                proposal.setSoFileName(null);
                proposal.setSoFilePath(null);
            }
            if (chancellorNotes != null && !chancellorNotes.isBlank()) {
                proposal.setRemarks(truncate(chancellorNotes.trim(), 2000));
            } else if (draftExisted) {
                proposal.setRemarks(null);
            }
            // Deliberately no soUploadedAt and no status change: the draft is not an OC
            // approval. OVCAF is not notified: its budget task is already finished before
            // the proposal reaches the Chancellor's Office, so a draft is OC's own state.

            Proposal saved = proposalRepository.save(proposal);
            if (previousPath != null && !previousPath.isBlank() && !previousPath.equals(storedPath)
                    && (storedPath != null || removeSoFile)) {
                deleteStoredSpecialOrderAfterCommit(previousPath);
            }
            return saved;
        } catch (RuntimeException e) {
            if (storedPath != null) {
                uploadStorage.delete(storedPath);
            }
            throw e;
        }
    }

    /**
     * Refuses a Special Order request that would re-route an already classified
     * proposal. The budget route (with or without OVCAF) is decided once, by OVCRIGE,
     * when it forwards the REC-approved proposal; the Chancellor's Office approves the
     * record and issues the SO, but must not switch the path. A record with no stored
     * classification (approved before the routing decision existed) accepts the value.
     */
    private static void requireBudgetRoutingUnchanged(Proposal proposal, Boolean requested) {
        if (requested == null || proposal.getNeedsBudget() == null) {
            return;
        }
        if (!requested.equals(proposal.getNeedsBudget())) {
            throw new IllegalStateException(
                    "The budget route was decided by OVCRIGE when the proposal was forwarded "
                            + "and cannot be changed at the Chancellor's approval.");
        }
    }

    /** Largest accepted Special Order document in bytes. */
    public long getSpecialOrderMaxBytes() {
        long megabytes = specialOrderMaxSizeMb > 0 ? specialOrderMaxSizeMb : 10;
        return megabytes * 1024 * 1024;
    }

    /** The readable reason shown when the SO document exceeds the configured limit. */
    public String getSpecialOrderMaxSizeMessage() {
        long megabytes = specialOrderMaxSizeMb > 0 ? specialOrderMaxSizeMb : 10;
        return "The Special Order document must be " + megabytes + " MB or smaller.";
    }

    /**
     * Deletes a just-stored SO document when the surrounding transaction does not
     * commit. The filesystem does not participate in the transaction, so without this
     * a commit-time failure (a constraint raised while flushing, for example) would
     * leave an orphaned upload behind.
     */
    private void deleteStoredSpecialOrderOnRollback(String storedPath) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != TransactionSynchronization.STATUS_COMMITTED) {
                    uploadStorage.delete(storedPath);
                }
            }
        });
    }

    /**
     * Deletes an SO document that a committed transaction replaced or removed. The
     * row is updated only if the transaction commits, so deleting before that point
     * could leave the database pointing at a file that a rollback still needs.
     */
    private void deleteStoredSpecialOrderAfterCommit(String storedPath) {
        if (storedPath == null || storedPath.isBlank()) {
            return;
        }
        Runnable delete = () -> {
            try {
                uploadStorage.delete(storedPath);
            } catch (RuntimeException e) {
                // The approval/draft is already committed; an orphaned old file must
                // not turn a successful request into an error.
                log.warn("Could not delete the replaced Special Order document {}: {}",
                        storedPath, e.getMessage());
            }
        };
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            delete.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                delete.run();
            }
        });
    }

    /** Validates extension, declared media type and magic bytes; returns the detected format. */
    private String readSpecialOrderFileFormat(MultipartFile file, byte[] bytes) {
        String original = file.getOriginalFilename();
        String name = original == null ? "" : original.replace('\\', '/');
        int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot + 1).trim().toLowerCase(Locale.ROOT);
        if (!SPECIAL_ORDER_FORMATS.contains(extension)) {
            throw new IllegalArgumentException(SPECIAL_ORDER_FORMAT_MESSAGE);
        }

        String declared = file.getContentType() == null
                ? ""
                : file.getContentType().trim().toLowerCase(Locale.ROOT);
        boolean genericType = declared.isEmpty() || "application/octet-stream".equals(declared);
        if (!genericType && !SPECIAL_ORDER_MEDIA_TYPES.contains(declared)) {
            throw new IllegalArgumentException(SPECIAL_ORDER_FORMAT_MESSAGE);
        }

        String detected;
        if (startsWith(bytes, PDF_HEADER)) {
            detected = "pdf";
        } else if (startsWith(bytes, DOC_HEADER)) {
            detected = "doc";
        } else if (startsWith(bytes, ZIP_HEADER)) {
            detected = "docx";
        } else {
            throw new IllegalArgumentException(SPECIAL_ORDER_FORMAT_MESSAGE);
        }
        if (!extension.equals(detected)) {
            throw new IllegalArgumentException(SPECIAL_ORDER_FORMAT_MESSAGE);
        }
        return detected;
    }

    /**
     * The Chancellor's own file name, kept for display only: any directory part is
     * stripped and the length is capped to the column size.
     */
    private String specialOrderDisplayName(MultipartFile file, String extension) {
        String fallback = "special-order." + extension;
        String original = file == null ? null : file.getOriginalFilename();
        if (original == null || original.isBlank()) {
            return fallback;
        }
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        if (name.isEmpty()) {
            return fallback;
        }
        return truncate(name, 255);
    }

    @Transactional
    public Proposal updateReviewerInfo(Long id, String reviewedBy, String reviewedByPosition) {
        Proposal proposal = getProposalById(id);
        currentUser.requireAccessTo(proposal);
        proposal.setReviewedBy(PersonNameFormatter.format(reviewedBy));
        proposal.setReviewedByPosition(reviewedByPosition);
        return proposalRepository.save(proposal);
    }

    @Transactional
    public Proposal returnForRevision(Long id, String remarks, String returnedByOffice,
                                      Long returnedByUserId, String returnedByName) {
        return returnForRevision(id, remarks, returnedByOffice, returnedByUserId, returnedByName, null);
    }

    /**
     * Returns a proposal for revision, optionally recording section-specific remarks.
     * The section remarks open a new revision round so any previous round's feedback
     * is retained as history instead of being overwritten.
     */
    @Transactional
    public Proposal returnForRevision(Long id, String remarks, String returnedByOffice,
                                      Long returnedByUserId, String returnedByName,
                                      List<SectionRemarkDTO> sectionRemarks) {
        Proposal proposal = getProposalById(id);
        currentUser.requireAccessTo(proposal);
        String previousStatus = ProposalStatus.normalize(proposal.getStatus());
        // A return from a reviewing office goes to RPS first, never directly to the
        // Proponent. RPS is the only party that can forward the request and set the
        // revision deadline.
        proposal.setStatus("RETURNED_TO_RPS");
        proposal.setRemarks(remarks);
        proposal.setReturnRemarks(remarks);
        proposal.setReturnedByOffice(returnedByOffice);
        proposal.setReturnKind("REVISION");
        proposal.setReturnedByUserId(returnedByUserId);
        proposal.setReturnedByName(PersonNameFormatter.format(returnedByName));
        proposal.setReturnedAt(LocalDateTime.now());
        // Reset any previous forward/deadline metadata so a fresh return restarts the flow.
        proposal.setRevisionDeadline(null);
        proposal.setRevisionForwardedAt(null);
        proposal.setRevisionForwardedByName(null);
        proposal.setRevisionForwardedByUserId(null);
        proposal.setRevisionNotes(null);
        recordStatusChange(proposal, previousStatus, "RETURNED_TO_RPS", remarks);
        proposal = proposalRepository.save(proposal);

        proposalSectionRemarkService.recordReturnRemarks(
                proposal, sectionRemarks, returnedByOffice, returnedByUserId, returnedByName);

        // RPS forwarding later adds the deadline as a second event.
        proposalNotificationPolicy.notifyForStatus(proposal);
        proposalNotificationPolicy.notifyProponentRevisionReturned(proposal, returnedByOffice);

        return proposal;
    }

    /**
     * OC returns a proposal to ORPS ({@code RETURNED_TO_RPS}). ORPS forwards it to the
     * Proponent; the Proponent is also notified directly so they are not left waiting.
     */
    @Transactional
    public Proposal returnToOrps(Long proposalId, String remarks) {
        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposal not found."));

        String status = proposal.getStatus() == null
                ? ""
                : proposal.getStatus().trim().toUpperCase(Locale.ROOT);
        if (!"FOR_OC_APPROVAL".equals(status)) {
            throw new IllegalStateException(RETURN_TO_ORPS_NOT_AT_OC_MESSAGE);
        }

        String normalisedRemarks = remarks == null || remarks.isBlank()
                ? null
                : truncate(remarks.trim(), 2000);
        Long actorId = currentUser.requireUserId();
        String actorName = userRepository.findById(actorId).map(User::getName).orElse(null);

        proposal.setStatus("RETURNED_TO_RPS");
        proposal.setReturnKind("REVISION");
        proposal.setReturnedByOffice("OC");
        proposal.setReturnedByUserId(actorId);
        proposal.setReturnedByName(PersonNameFormatter.format(actorName));
        proposal.setReturnedAt(LocalDateTime.now());
        if (normalisedRemarks != null) {
            proposal.setRemarks(normalisedRemarks);
            proposal.setReturnRemarks(normalisedRemarks);
        }
        // A fresh return restarts the revision-forward metadata; ORPS sets the deadline.
        proposal.setRevisionDeadline(null);
        proposal.setRevisionForwardedAt(null);
        proposal.setRevisionForwardedByName(null);
        proposal.setRevisionForwardedByUserId(null);
        proposal.setRevisionNotes(null);
        recordStatusChange(proposal, "FOR_OC_APPROVAL", "RETURNED_TO_RPS", normalisedRemarks);

        Proposal saved = proposalRepository.save(proposal);
        // RETURNED_TO_RPS tells ORPS it has work to review; the Proponent is told their
        // proposal was returned for revision by the Chancellor's Office. This is not an
        // REC recommendation, so the message never says the proposal was approved.
        proposalNotificationPolicy.notifyForStatus(saved);
        proposalNotificationPolicy.notifyProponentRevisionReturned(saved, "OC");
        return saved;
    }

    /**
     * The statuses in which OVCRIGE still owns the proposal and may reject it back to
     * ORPS. Once a proposal has been forwarded to OVCAF or the Chancellor's Office it
     * has left OVCRIGE's stage and can no longer be rejected from this action.
     */
    private static final Set<String> OVCRIGE_REJECTABLE_STATUSES = Set.of(
            "ENDORSED", "UNDER_REVIEW", "REC_APPROVED", "OVC_APPROVED");

    /**
     * OVCRIGE rejects a proposal by returning it to ORPS ({@code RETURNED_TO_RPS}), not
     * closing it. Only ORPS is notified; it finalizes via
     * {@link #finalizeRejection(Long, String)}. Row lock prevents duplicate history or
     * notifications on retries.
     */
    @Transactional
    public Proposal rejectToRps(Long proposalId, String remarks) {
        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposal not found."));
        currentUser.requireAccessTo(proposal);

        String previousStatus = ProposalStatus.normalize(proposal.getStatus());
        if ("RETURNED_TO_RPS".equals(previousStatus)) {
            // A retried request must not produce a second ORPS notification.
            return proposal;
        }
        if (previousStatus == null || !OVCRIGE_REJECTABLE_STATUSES.contains(previousStatus)) {
            throw new IllegalStateException(
                    "Only a proposal still in OVCRIGE review can be rejected and returned to ORPS.");
        }

        String reason = remarks == null || remarks.isBlank() ? null : truncate(remarks.trim(), 2000);
        Long actorId = currentUser.requireUserId();
        String actorName = userRepository.findById(actorId).map(User::getName).orElse(null);

        proposal.setStatus("RETURNED_TO_RPS");
        if (reason != null) {
            proposal.setRemarks(reason);
            proposal.setReturnRemarks(reason);
        }
        proposal.setReturnedByOffice("OVCRIGE");
        proposal.setReturnKind("REJECTION");
        proposal.setReturnedByUserId(actorId);
        proposal.setReturnedByName(PersonNameFormatter.format(actorName));
        proposal.setReturnedAt(LocalDateTime.now());
        // A fresh return restarts the revision-forward metadata; no deadline is set here.
        proposal.setRevisionDeadline(null);
        proposal.setRevisionForwardedAt(null);
        proposal.setRevisionForwardedByName(null);
        proposal.setRevisionForwardedByUserId(null);
        proposal.setRevisionNotes(null);

        recordStatusChange(proposal, previousStatus, "RETURNED_TO_RPS", reason);

        Proposal saved = proposalRepository.save(proposal);
        proposalNotificationPolicy.notifyRpsRejectionReturned(saved, reason);
        return saved;
    }

    /**
     * ORPS finalizes an OVCRIGE rejection into {@code REJECTED}. A revision return
     * continues through the forward-revision workflow instead. The OVCRIGE reason is
     * kept in {@code return_remarks}; an optional ORPS note is appended to {@code remarks}.
     */
    @Transactional
    public Proposal finalizeRejection(Long proposalId, String remarks) {
        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposal not found."));
        currentUser.requireAccessTo(proposal);

        String previousStatus = ProposalStatus.normalize(proposal.getStatus());
        if ("REJECTED".equals(previousStatus)) {
            // Idempotent: a retried ORPS confirmation must not notify the Proponent twice.
            return proposal;
        }
        String returnKind = proposal.getReturnKind() == null
                ? null
                : proposal.getReturnKind().trim();
        if (!"RETURNED_TO_RPS".equals(previousStatus)
                || !"REJECTION".equalsIgnoreCase(returnKind)) {
            throw new IllegalStateException(
                    "This proposal is not awaiting ORPS processing of a reviewing office rejection.");
        }

        String note = remarks == null || remarks.isBlank() ? null : truncate(remarks.trim(), 2000);
        String ovcrigeReason = proposal.getReturnRemarks();
        if (ovcrigeReason == null || ovcrigeReason.isBlank()) {
            ovcrigeReason = proposal.getRemarks();
        }
        String finalRemarks;
        if (ovcrigeReason == null || ovcrigeReason.isBlank()) {
            finalRemarks = note;
        } else if (note == null) {
            finalRemarks = ovcrigeReason;
        } else {
            finalRemarks = ovcrigeReason + "\n\nORPS note: " + note;
        }

        proposal.setStatus("REJECTED");
        if (finalRemarks != null) {
            proposal.setRemarks(finalRemarks);
        }
        recordStatusChange(proposal, previousStatus, "REJECTED", finalRemarks);

        Proposal saved = proposalRepository.save(proposal);
        // The existing REJECTED rule notifies the Proponent only; ORPS is the sender.
        proposalNotificationPolicy.notifyForStatus(saved);
        return saved;
    }

    /**
     * Appends one audited status transition to the proposal. The row is cascaded by
     * the proposal's own save, so it commits (or rolls back) with the status change.
     */
    private void recordStatusChange(Proposal proposal, String fromStatus, String toStatus, String remarks) {
        // History rows carry the same codes as proposals.status, so they are validated by
        // the same rule. A baseline-style empty from_status stays NULL.
        String storedFromStatus = ProposalStatus.optionalSupportedStatus(fromStatus);
        String storedToStatus = ProposalStatus.requireSupportedStatus(toStatus);

        Long actorUserId = currentUser.getUserId();
        String actorRole = currentUser.getRole();
        String actorName = null;
        if (actorUserId != null) {
            actorName = userRepository.findById(actorUserId)
                    .map(User::getName)
                    .orElse(null);
        }

        ProposalStatusHistory entry = new ProposalStatusHistory();
        entry.setProposal(proposal);
        entry.setFromStatus(storedFromStatus);
        entry.setToStatus(storedToStatus);
        entry.setActorUserId(actorUserId);
        entry.setActorRole(actorRole);
        entry.setActorName(actorName);
        entry.setRemarks(remarks);
        entry.setSource(ProposalStatusHistory.SOURCE_APPLICATION);
        entry.setChangedAt(LocalDateTime.now());
        proposal.getStatusHistory().add(entry);
    }

    /** Sets the revision deadline and forwards the revision request to the Proponent. */
    @Transactional
    public Proposal forwardRevisionToProponent(Long id, String deadline, String notes,
                                               Long forwardedByUserId, String forwardedByName,
                                               String remarks) {
        return forwardRevisionToProponent(id, deadline, notes, forwardedByUserId, forwardedByName,
                remarks, null);
    }

    /**
     * Sets the revision deadline and forwards to the Proponent. RPS section remarks are
     * appended to the returning office's open round, keeping both visible per section.
     */
    @Transactional
    public Proposal forwardRevisionToProponent(Long id, String deadline, String notes,
                                               Long forwardedByUserId, String forwardedByName,
                                               String remarks, List<SectionRemarkDTO> sectionRemarks) {
        Proposal proposal = getProposalById(id);
        currentUser.requireAccessTo(proposal);
        if ("REJECTION".equalsIgnoreCase(proposal.getReturnKind())) {
            throw new IllegalStateException(
                    "This proposal was rejected by a reviewing office and must be finalized, not forwarded as a revision.");
        }
        String previousStatus = ProposalStatus.normalize(proposal.getStatus());
        LocalDateTime deadlineLdt = parseDeadline(deadline);

        // If no office return was recorded yet (RPS returning directly), capture the
        // remarks + attribution here so the record is complete.
        if (proposal.getReturnRemarks() == null || proposal.getReturnRemarks().isBlank()) {
            proposal.setReturnRemarks(remarks);
            proposal.setReturnedByOffice("RPS");
            proposal.setReturnKind("REVISION");
            proposal.setReturnedByUserId(forwardedByUserId);
            proposal.setReturnedByName(PersonNameFormatter.format(forwardedByName));
            if (proposal.getReturnedAt() == null) {
                proposal.setReturnedAt(LocalDateTime.now());
            }
        }

        proposal.setStatus("RPS_RETURNED");
        proposal.setRevisionDeadline(deadlineLdt);
        proposal.setRevisionForwardedAt(LocalDateTime.now());
        proposal.setRevisionForwardedByUserId(forwardedByUserId);
        proposal.setRevisionForwardedByName(PersonNameFormatter.format(forwardedByName));
        proposal.setRevisionNotes(notes);

        // Keep the proponent-facing remarks in sync with the office's original remarks so
        // the revision history continues to capture them.
        proposal.setRemarks(proposal.getReturnRemarks());
        recordStatusChange(proposal, previousStatus, "RPS_RETURNED", proposal.getRemarks());

        proposal = proposalRepository.save(proposal);

        proposalSectionRemarkService.recordForwardRemarks(
                proposal, sectionRemarks, "RPS", forwardedByUserId, forwardedByName);

        // Notify the Proponent of the revision request, the deadline and the feedback.
        // The same deadline is the idempotency key: pressing Forward twice cannot write
        // the same revision request again, while setting a new deadline is a new event.
        if (proposal.getProponent() != null) {
            String deadlineText = deadlineLdt != null
                    ? deadlineLdt.toLocalDate().toString()
                    : "not set";
            String feedback = proposal.getRemarks() == null || proposal.getRemarks().isBlank()
                    ? ""
                    : " Remarks: " + proposal.getRemarks().trim();
            notificationService.createNotification(
                    proposal.getProponent().getId(),
                    "Your proposal \"" + proposal.getProjectTitle()
                            + "\" has been returned for revision. Please review the remarks and "
                            + "make the necessary corrections. Deadline: " + deadlineText + "."
                            + feedback,
                    "Proposal Returned for Revision",
                    NotificationTypes.REVISION,
                    proposal.getId(), null,
                    NotificationEvent.STATUS_UPDATED.withDedupeKey(
                            "proposal:" + proposal.getId() + ":revision-forwarded:" + deadlineText),
                    "PROPONENT");
        }

        return proposal;
    }

    private LocalDateTime parseDeadline(String deadline) {
        if (deadline == null || deadline.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(deadline);
        } catch (DateTimeParseException e) {
            try {
                return LocalDate.parse(deadline).atTime(23, 59, 59);
            } catch (DateTimeParseException e2) {
                return null;
            }
        }
    }

    @Transactional
    public void deleteProposal(Long id) {
        Proposal proposal = getProposalById(id);
        currentUser.requireAccessTo(proposal);
        // The proposal's agency links go with it; the shared directory rows stay, so
        // the same agencies remain selectable on every other proposal.
        cooperatingAgencyService.deleteSelection(proposal.getId());
        proposalRepository.delete(proposal);
    }

    /**
     * Creates an independent DRAFT copied from an existing proposal: own code/document
     * id, fresh child rows, no workflow state or attachments carried over (proponent
     * re-uploads them). Any source status may be copied; only ownership is checked.
     *
     * @param sourceId       id of the proposal to copy
     * @param announcementId id of the Call for Proposal the copy belongs to
     * @return the newly created DRAFT proposal
     */
    @Transactional
    public Proposal duplicateProposal(Long sourceId, Long announcementId) {
        Proposal source = getProposalById(sourceId);
        currentUser.requireAccessTo(source);

        // A proposal with no proponent would produce an orphan duplicate.
        if (source.getProponent() == null) {
            throw new IllegalStateException(
                    "This proposal has no proponent on record and cannot be duplicated.");
        }

        // Selected call is validated with the same open-call rule as submission.
        if (announcementId == null) {
            throw new IllegalArgumentException(
                    "Please select a call for proposal before making a copy.");
        }
        ProposalAnnouncement announcement = proposalAnnouncementService.requireOpenAnnouncement(announcementId);

        Proposal copy = new Proposal();
        copy.setProponent(source.getProponent());
        copy.setProposalAnnouncementId(announcement.getId());
        copy.setStatus("DRAFT");
        copy.setRevisionNumber(0);
        String proposalCode = generateNextProposalCode();
        copy.setProposalCode(proposalCode);
        copy.setDocumentId(generateDocumentId(proposalCode, 0));

        copyReusableContent(source, copy);

        // Two-step save mirrors saveProposal(): the parent is inserted first so the
        // child collections can be cascaded with the generated foreign key. Everything
        // happens in one transaction, so a failure leaves no partial duplicate behind.
        copy = proposalRepository.save(copy);
        copyChildCollections(source, copy);
        // The duplicate points at the same shared directory agencies as the original:
        // the agencies are referenced again, never copied and never removed from the
        // original proposal.
        cooperatingAgencyService.copySelection(source.getId(), copy);
        return proposalRepository.save(copy);
    }

    /** Longest accepted value per structured address part (mirrors the columns). */
    static final int ADDRESS_PART_MAX_LENGTH = 120;
    /** Longest accepted contact type / contact value (mirrors the columns). */
    static final int CONTACT_TYPE_MAX_LENGTH = 30;
    static final int CONTACT_VALUE_MAX_LENGTH = 255;

    /** Contact types the Create Proposal form offers. */
    static final Set<String> CONTACT_TYPES = Set.of("CONTACT_NUMBER", "EMAIL_ADDRESS");

    /** General email shape; mirrors the frontend's contactDetails rules. */
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}$");

    /**
     * A contact number may hold digits, spaces, dashes, dots, parentheses and a
     * single leading "+" (so a Philippine number keeps its leading zero and an
     * international one its country code).
     */
    private static final Pattern CONTACT_NUMBER_PATTERN = Pattern.compile("^\\+?[()\\d\\s.-]*$");

    /**
     * Server-side validation of the "Address *" and "Contact *" sections. Only
     * sections sent by the client are validated; the address is Philippine-only, so a
     * missing country defaults to the Philippines ({@link #addressCountryOrDefault}).
     */
    static void validateAddressAndContact(ProposalRequest request) {
        boolean addressSupplied = request.getAddressCountry() != null
                || request.getAddressRegion() != null
                || request.getAddressProvince() != null
                || request.getAddressDistrict() != null
                || request.getAddressMunicipality() != null
                || request.getAddressBarangay() != null;
        if (addressSupplied) {
            requireAddressPart(request.getAddressRegion(), "Region");
            requireAddressPart(request.getAddressMunicipality(), "Municipality / City");
            requireAddressPart(request.getAddressBarangay(), "Barangay");
            validateAddressHierarchy(request);
        }

        validateSiteCountries(request);

        if (request.getContactType() == null && request.getContactValue() == null) {
            return;
        }
        String type = trimToNull(request.getContactType());
        String value = trimToNull(request.getContactValue());
        if (type == null) {
            throw new IllegalArgumentException("Contact type is required when a contact value is given.");
        }
        if (!CONTACT_TYPES.contains(type)) {
            throw new IllegalArgumentException("Unsupported contact type: " + type);
        }
        if (value == null) {
            throw new IllegalArgumentException("Contact value is required for the selected contact type.");
        }
        if ("EMAIL_ADDRESS".equals(type) && !EMAIL_PATTERN.matcher(value).matches()) {
            throw new IllegalArgumentException("Please provide a valid email address.");
        }
        if ("CONTACT_NUMBER".equals(type) && !isValidContactNumber(value)) {
            throw new IllegalArgumentException("Please provide a valid contact number.");
        }
    }

    /**
     * Section 02: when ids are sent, at least one agency must be selected. Directory
     * existence is validated in {@link CooperatingAgencyService#replaceSelection}.
     */
    static void validateCooperatingAgencies(ProposalRequest request) {
        if (request.getCooperatingAgencyIds() == null) {
            return;
        }
        boolean hasAgency = request.getCooperatingAgencyIds().stream().anyMatch(Objects::nonNull);
        if (!hasAgency) {
            throw new IllegalArgumentException("At least one cooperating agency must be selected.");
        }
    }

    private static void requireAddressPart(String value, String label) {
        if (isBlank(value)) {
            throw new IllegalArgumentException(label + " is required for the address.");
        }
    }

    /**
     * The three levels a risk entry may carry in its {@code likelihood} and
     * {@code impact} columns. The values are matched case-insensitively and stored in
     * their canonical form, so a client can never persist free text ("maybe", "very high")
     * in a column the form renders as a High / Medium / Low dropdown.
     */
    public static final List<String> RISK_LEVELS = List.of("High", "Medium", "Low");

    /**
     * Validates and normalizes the structured Risk Management Plan (section 21). Empty
     * rows are dropped; likelihood/impact must be High, Medium or Low; all fields are
     * required on submission, while partial rows are kept on a draft.
     */
    static List<RiskManagementEntry> validateRiskManagement(List<ProposalRequest.RiskManagementDTO> rows,
            boolean submission) {
        List<RiskManagementEntry> entries = new ArrayList<>();
        if (rows == null) {
            return entries;
        }
        for (int i = 0; i < rows.size(); i++) {
            ProposalRequest.RiskManagementDTO row = rows.get(i);
            String identifiedRisks = row == null ? null : trimToNull(row.getIdentifiedRisks());
            String likelihood = row == null ? null : trimToNull(row.getLikelihood());
            String impact = row == null ? null : trimToNull(row.getImpact());
            String mitigationMeasure = row == null ? null : trimToNull(row.getMitigationMeasure());

            if (identifiedRisks == null && likelihood == null && impact == null && mitigationMeasure == null) {
                continue;
            }

            if (submission) {
                requireRiskField(identifiedRisks, i, "the identified risk is required");
                requireRiskField(likelihood, i, "the likelihood is required");
                requireRiskField(impact, i, "the impact is required");
                requireRiskField(mitigationMeasure, i, "the mitigation measure is required");
            }

            entries.add(new RiskManagementEntry(identifiedRisks,
                    normalizeRiskLevel(likelihood, i, "likelihood"),
                    normalizeRiskLevel(impact, i, "impact"),
                    mitigationMeasure));
        }
        return entries;
    }

    private static void requireRiskField(String value, int index, String message) {
        if (value == null) {
            throw new IllegalArgumentException("Risk entry #" + (index + 1) + ": " + message + ".");
        }
    }

    /** Canonical High / Medium / Low, or a 400 naming the row and the column. */
    static String normalizeRiskLevel(String value, int index, String field) {
        if (value == null) {
            return null;
        }
        String candidate = value.trim();
        for (String level : RISK_LEVELS) {
            if (level.equalsIgnoreCase(candidate)) {
                return level;
            }
        }
        throw new IllegalArgumentException("Risk entry #" + (index + 1) + ": " + field
                + " must be High, Medium or Low.");
    }

    /**
     * The readable rendering of the structured Risk Management Plan, one entry per line.
     * It is what the legacy {@code risks} column of the proposal holds while structured
     * entries exist, so every screen and export that predates the table still shows the
     * plan instead of an empty field.
     */
    static String renderRiskManagement(List<RiskManagementEntry> entries) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            RiskManagementEntry entry = entries.get(i);
            if (i > 0) {
                text.append('\n');
            }
            text.append(i + 1).append(". ").append(riskText(entry.getIdentifiedRisks()));
            List<String> levels = new ArrayList<>();
            if (!isBlank(entry.getLikelihood())) {
                levels.add("Likelihood: " + entry.getLikelihood());
            }
            if (!isBlank(entry.getImpact())) {
                levels.add("Impact: " + entry.getImpact());
            }
            if (!levels.isEmpty()) {
                text.append(" (").append(String.join(", ", levels)).append(')');
            }
            if (!isBlank(entry.getMitigationMeasure())) {
                text.append("\n   Mitigation: ").append(entry.getMitigationMeasure());
            }
        }
        return text.toString();
    }

    private static String riskText(String value) {
        return value == null ? "" : value;
    }

    /**
     * Normalizes one "% Time Devoted" value (section 24) to a plain 0-100 number.
     * Blank stays blank; "%", spacing and trailing "." are stripped; non-numbers are
     * rejected on submission but kept as-is on a draft.
     */
    static String normalizeTimeDevoted(String value, int position, boolean submission) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            // "" and null both mean "nothing entered"; the value is kept as it came.
            return value;
        }

        String digits = trimmed.replace("%", "").replaceAll("\\s", "");
        // "50." is a value still being typed; it is the number 50.
        if (digits.endsWith(".")) {
            digits = digits.substring(0, digits.length() - 1);
        }
        if (digits.isEmpty()) {
            return value;
        }

        BigDecimal number;
        try {
            number = new BigDecimal(digits);
        } catch (NumberFormatException e) {
            if (submission) {
                throw new IllegalArgumentException(
                        "Personnel entry #" + position + ": " + TIME_DEVOTED_MESSAGE);
            }
            return trimmed;
        }

        BigDecimal capped = number
                .max(BigDecimal.valueOf(TIME_DEVOTED_MIN))
                .min(BigDecimal.valueOf(TIME_DEVOTED_MAX));
        // Canonical form: "50", "12.5" - never "50.00" and never with a % symbol.
        return capped.stripTrailingZeros().toPlainString();
    }

    /**
     * Ensures address parts belong to each other against the PSGC catalog
     * ({@link PhilippineAddressCatalog}). Foreign addresses have no structured
     * hierarchy, so they only require a province or district.
     */
    static void validateAddressHierarchy(ProposalRequest request) {
        String country = addressCountryOrDefault(request);
        PhilippineAddressCatalog catalog = PhilippineAddressCatalog.shared();
        if (catalog != null && !catalog.isKnownCountry(country)) {
            throw new IllegalArgumentException("Unknown country: " + country + ".");
        }
        if (catalog == null || !catalog.isPhilippines(country)) {
            // Without the bundled hierarchy (or for a foreign address) only the
            // presence of an area level can be checked.
            if (isBlank(request.getAddressProvince()) && isBlank(request.getAddressDistrict())) {
                throw new IllegalArgumentException("Province or district is required for the address.");
            }
            return;
        }
        String problem = catalog.describeProblem(request.getAddressRegion(), request.getAddressProvince(),
                request.getAddressDistrict(), request.getAddressMunicipality());
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
    }

    /**
     * Sites of Implementation are Philippine-only; a blank country means the
     * Philippines. Re-checked server-side because clients can bypass the form.
     */
    static void validateSiteCountries(ProposalRequest request) {
        if (request == null || request.getSites() == null) {
            return;
        }
        int position = 1;
        for (ProposalRequest.SiteDTO site : request.getSites()) {
            String country = trimToNull(site == null ? null : site.getCountry());
            if (country != null && !PhilippineAddressCatalog.PHILIPPINES.equalsIgnoreCase(country)) {
                throw new IllegalArgumentException(
                        "Site " + position + ": only the Philippines is accepted as the country.");
            }
            position += 1;
        }
    }

    /** Country of the "Address *" section; defaults to the Philippines because RPIS handles Philippine addresses only. */
    static String addressCountryOrDefault(ProposalRequest request) {
        String country = request == null ? null : trimToNull(request.getAddressCountry());
        return country == null ? PhilippineAddressCatalog.PHILIPPINES : country;
    }

    /** 7-15 digits, an optional leading "+" and the usual separators. */
    static boolean isValidContactNumber(String value) {
        if (value == null || !CONTACT_NUMBER_PATTERN.matcher(value).matches()) {
            return false;
        }
        int digits = value.replaceAll("\\D", "").length();
        return digits >= 7 && digits <= 15;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Applies the structured "Address *" and "Contact *" fields. Only non-null
     * values are written so older clients cannot wipe saved data; when structured
     * values are supplied the combined {@code address} text is regenerated for
     * views and exports.
     */
    static void applyAddressAndContact(Proposal proposal, ProposalRequest request) {
        boolean addressPartsSupplied = request.getAddressCountry() != null
                || request.getAddressRegion() != null
                || request.getAddressProvince() != null
                || request.getAddressDistrict() != null
                || request.getAddressMunicipality() != null
                || request.getAddressBarangay() != null;
        boolean supplied = addressPartsSupplied
                || request.getContactType() != null
                || request.getContactValue() != null;

        if (request.getAddressCountry() != null) {
            proposal.setAddressCountry(truncate(request.getAddressCountry(), ADDRESS_PART_MAX_LENGTH));
        } else if (addressPartsSupplied) {
            // The Address section is Philippine-only and its form no longer sends a
            // country, so the parts are stored as a Philippine address: the structured
            // columns and the combined "Address / Contact" text stay complete.
            proposal.setAddressCountry(PhilippineAddressCatalog.PHILIPPINES);
        }
        if (request.getAddressRegion() != null) {
            proposal.setAddressRegion(truncate(request.getAddressRegion(), ADDRESS_PART_MAX_LENGTH));
        }
        if (request.getAddressProvince() != null) {
            proposal.setAddressProvince(truncate(request.getAddressProvince(), ADDRESS_PART_MAX_LENGTH));
        }
        if (request.getAddressDistrict() != null) {
            proposal.setAddressDistrict(truncate(request.getAddressDistrict(), ADDRESS_PART_MAX_LENGTH));
        }
        if (request.getAddressMunicipality() != null) {
            proposal.setAddressMunicipality(truncate(request.getAddressMunicipality(), ADDRESS_PART_MAX_LENGTH));
        }
        if (request.getAddressBarangay() != null) {
            proposal.setAddressBarangay(truncate(request.getAddressBarangay(), ADDRESS_PART_MAX_LENGTH));
        }
        if (request.getContactType() != null) {
            proposal.setContactType(truncate(request.getContactType(), CONTACT_TYPE_MAX_LENGTH));
        }
        if (request.getContactValue() != null) {
            proposal.setContactValue(truncate(request.getContactValue(), CONTACT_VALUE_MAX_LENGTH));
        }

        proposal.setAddress(supplied ? combineAddressAndContact(proposal) : request.getAddress());
    }

    /**
     * The combined "Address / Contact" text kept in {@code address}: narrowest
     * part first (the order the old free-text field asked for), then the contact.
     */
    static String combineAddressAndContact(Proposal proposal) {
        List<String> parts = new ArrayList<>();
        for (String part : List.of(
                nullToEmpty(proposal.getAddressBarangay()),
                nullToEmpty(proposal.getAddressMunicipality()),
                nullToEmpty(proposal.getAddressDistrict()),
                nullToEmpty(proposal.getAddressProvince()),
                nullToEmpty(proposal.getAddressRegion()),
                nullToEmpty(proposal.getAddressCountry()))) {
            if (!part.isBlank()) {
                parts.add(part.trim());
            }
        }
        String address = String.join(", ", parts);
        String contact = nullToEmpty(proposal.getContactValue()).trim();
        if (address.isEmpty()) {
            return contact;
        }
        return contact.isEmpty() ? address : address + " / " + contact;
    }

    /** Trims a value and caps it at the column length; {@code null} stays {@code null}. */
    static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /**
     * Attaches a PNG/JPEG Technology Map to the caller's own proposal. Stored under
     * a generated name; replacing it deletes the previous file.
     */
    @Transactional
    public Proposal attachTechnologyMap(Long proposalId, MultipartFile file) {
        Proposal proposal = getProposalByIdForCurrentUser(proposalId);

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Please choose a Technology Map image first.");
        }
        if (file.getSize() > TECHNOLOGY_MAP_MAX_BYTES) {
            throw new IllegalArgumentException(TECHNOLOGY_MAP_SIZE_MESSAGE);
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "The Technology Map image could not be read.");
        }

        String format = readTechnologyMapFormat(bytes);
        String extension = "jpeg".equals(format) ? "jpg" : format;
        String storedPath = writeTechnologyMap(bytes, extension);

        String previousPath = proposal.getRoadmapFilePath();
        proposal.setRoadmapFileName(technologyMapDisplayName(file, extension));
        proposal.setRoadmapFilePath(storedPath);
        Proposal saved = proposalRepository.save(proposal);

        deleteStoredTechnologyMap(previousPath);
        return saved;
    }

    /**
     * Detects the real image format from the bytes so it cannot be spoofed via the
     * file name or declared MIME type; rejects anything but PNG/JPEG.
     */
    private String readTechnologyMapFormat(byte[] bytes) {
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (stream == null) {
                throw new IllegalArgumentException(TECHNOLOGY_MAP_FORMAT_MESSAGE);
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException(TECHNOLOGY_MAP_FORMAT_MESSAGE);
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName() == null
                        ? ""
                        : reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!TECHNOLOGY_MAP_FORMATS.contains(format)) {
                    throw new IllegalArgumentException(TECHNOLOGY_MAP_FORMAT_MESSAGE);
                }
                return format;
            } catch (IOException e) {
                throw new IllegalArgumentException(TECHNOLOGY_MAP_FORMAT_MESSAGE);
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw new IllegalArgumentException(TECHNOLOGY_MAP_FORMAT_MESSAGE);
        }
    }

    /** Stores under a generated name and returns the path relative to the upload root. */
    private String writeTechnologyMap(byte[] bytes, String extension) {
        return uploadStorage.store(bytes, TECHNOLOGY_MAP_DIR, "technology-map." + extension);
    }

    /** Display-only file name with any directory part stripped and length capped. */
    private String technologyMapDisplayName(MultipartFile file, String extension) {
        String fallback = "technology-map." + extension;
        String original = file.getOriginalFilename();
        if (original == null || original.isBlank()) {
            return fallback;
        }
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        if (name.isEmpty()) {
            return fallback;
        }
        return truncate(name, 255);
    }

    /** Deletes the previous upload; the storage layer only touches paths inside its own root. */
    private void deleteStoredTechnologyMap(String storedPath) {
        uploadStorage.delete(storedPath);
    }

    /**
     * Attaches a PDF/DOCX Line-Item Budget to the caller's own proposal. Format is
     * checked against the extension, declared media type and real bytes; replacing
     * the file deletes the previous one.
     */
    @Transactional
    public Proposal attachBudgetFile(Long proposalId, MultipartFile file) {
        Proposal proposal = getProposalByIdForCurrentUser(proposalId);

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Please choose a Line-Item Budget file first.");
        }
        if (file.getSize() > BUDGET_FILE_MAX_BYTES) {
            throw new IllegalArgumentException(BUDGET_FILE_SIZE_MESSAGE);
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "The Line-Item Budget file could not be read.");
        }

        String format = readBudgetFileFormat(file, bytes);
        String storedPath = writeBudgetFile(bytes, format);

        String previousPath = proposal.getBeneficiariesFilePath();
        proposal.setBeneficiariesFileName(budgetFileDisplayName(file, format));
        proposal.setBeneficiariesFilePath(storedPath);
        Proposal saved = proposalRepository.save(proposal);

        deleteStoredBudgetFile(previousPath);
        return saved;
    }

    /**
     * Verifies the extension is PDF/DOCX, the declared media type matches, and the
     * first bytes are a PDF or ZIP (OOXML) header so renamed files are rejected.
     */
    private String readBudgetFileFormat(MultipartFile file, byte[] bytes) {
        String original = file.getOriginalFilename();
        String name = original == null ? "" : original.replace('\\', '/');
        int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot + 1).trim().toLowerCase(Locale.ROOT);
        if (!BUDGET_FILE_FORMATS.contains(extension)) {
            throw new IllegalArgumentException(BUDGET_FILE_FORMAT_MESSAGE);
        }

        String declared = file.getContentType() == null
                ? ""
                : file.getContentType().trim().toLowerCase(Locale.ROOT);
        boolean genericType = declared.isEmpty() || "application/octet-stream".equals(declared);
        if (!genericType && !BUDGET_FILE_MEDIA_TYPES.contains(declared)) {
            throw new IllegalArgumentException(BUDGET_FILE_FORMAT_MESSAGE);
        }

        String detected = detectBudgetFileFormat(bytes);
        if (!extension.equals(detected)) {
            throw new IllegalArgumentException(BUDGET_FILE_FORMAT_MESSAGE);
        }
        return detected;
    }

    /** The format of the first bytes: "pdf", "docx" (a ZIP / OOXML package) or "". */
    private String detectBudgetFileFormat(byte[] bytes) {
        if (startsWith(bytes, PDF_HEADER)) {
            return "pdf";
        }
        if (startsWith(bytes, ZIP_HEADER)) {
            return "docx";
        }
        return "";
    }

    private boolean startsWith(byte[] bytes, byte[] signature) {
        if (bytes.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (bytes[i] != signature[i]) {
                return false;
            }
        }
        return true;
    }

    /** Stores under a generated name and returns the path relative to the upload root. */
    private String writeBudgetFile(byte[] bytes, String extension) {
        return uploadStorage.store(bytes, BUDGET_FILE_DIR, "line-item-budget." + extension);
    }

    /** Display-only file name with any directory part stripped and length capped. */
    private String budgetFileDisplayName(MultipartFile file, String extension) {
        String fallback = "line-item-budget." + extension;
        String original = file.getOriginalFilename();
        if (original == null || original.isBlank()) {
            return fallback;
        }
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        if (name.isEmpty()) {
            return fallback;
        }
        return truncate(name, 255);
    }

    /** Deletes the previous upload; the storage layer only touches paths inside its own root. */
    private void deleteStoredBudgetFile(String storedPath) {
        uploadStorage.delete(storedPath);
    }

    /**
     * Attaches the "Endorsed By" endorsement PDF to the caller's own proposal. The
     * file must open as a valid PDF with at least one page; replacing it deletes the
     * previous one.
     */
    @Transactional
    public Proposal attachEndorsementDocument(Long proposalId, MultipartFile file) {
        Proposal proposal = getProposalByIdForCurrentUser(proposalId);

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(ENDORSEMENT_DOCUMENT_EMPTY_MESSAGE);
        }
        if (file.getSize() > ENDORSEMENT_DOCUMENT_MAX_BYTES) {
            throw new IllegalArgumentException(ENDORSEMENT_DOCUMENT_SIZE_MESSAGE);
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "The endorsement document could not be read.");
        }

        requireEndorsementPdf(file, bytes);
        String storedPath = uploadStorage.store(bytes, ENDORSEMENT_DOCUMENT_DIR,
                "endorsement-document.pdf");

        String previousPath = proposal.getEndorsementFilePath();
        proposal.setEndorsementFileName(endorsementDocumentDisplayName(file));
        proposal.setEndorsementFilePath(storedPath);
        Proposal saved = proposalRepository.save(proposal);

        deleteStoredEndorsementDocument(previousPath);
        return saved;
    }

    /**
     * Requires a .pdf extension, matching media type, PDF header and at least one
     * readable page, rejecting corrupted files that merely start with "%PDF-".
     */
    private void requireEndorsementPdf(MultipartFile file, byte[] bytes) {
        String original = file.getOriginalFilename();
        String name = original == null ? "" : original.replace('\\', '/');
        int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot + 1).trim().toLowerCase(Locale.ROOT);
        if (!"pdf".equals(extension)) {
            throw new IllegalArgumentException(ENDORSEMENT_DOCUMENT_FORMAT_MESSAGE);
        }

        String declared = file.getContentType() == null
                ? ""
                : file.getContentType().trim().toLowerCase(Locale.ROOT);
        boolean genericType = declared.isEmpty() || "application/octet-stream".equals(declared);
        if (!genericType && !ENDORSEMENT_DOCUMENT_MEDIA_TYPES.contains(declared)) {
            throw new IllegalArgumentException(ENDORSEMENT_DOCUMENT_FORMAT_MESSAGE);
        }

        if (!startsWith(bytes, PDF_HEADER)) {
            throw new IllegalArgumentException(ENDORSEMENT_DOCUMENT_FORMAT_MESSAGE);
        }

        try {
            PdfReader reader = new PdfReader(bytes);
            int pages = reader.getNumberOfPages();
            reader.close();
            if (pages < 1) {
                throw new IllegalArgumentException(ENDORSEMENT_DOCUMENT_FORMAT_MESSAGE);
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            // Not a readable PDF document: refused instead of stored.
            throw new IllegalArgumentException(ENDORSEMENT_DOCUMENT_FORMAT_MESSAGE);
        }
    }

    /** Display-only file name with any directory part stripped and length capped. */
    private String endorsementDocumentDisplayName(MultipartFile file) {
        String fallback = "endorsement-document.pdf";
        String original = file.getOriginalFilename();
        if (original == null || original.isBlank()) {
            return fallback;
        }
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        if (name.isEmpty()) {
            return fallback;
        }
        return truncate(name, 255);
    }

    /** Deletes the previous endorsement upload; paths outside the storage root are never touched. */
    private void deleteStoredEndorsementDocument(String storedPath) {
        uploadStorage.delete(storedPath);
    }

    /**
     * Attaches the "Submitted By" signature to the caller's own proposal. Accepts a
     * readable PNG/JPEG or valid PDF; replacing it deletes only the previous signature.
     */
    @Transactional
    public Proposal attachSubmittedBySignature(Long proposalId, MultipartFile file) {
        Proposal proposal = getProposalByIdForCurrentUser(proposalId);

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(SUBMITTED_BY_SIGNATURE_EMPTY_MESSAGE);
        }
        if (file.getSize() > SUBMITTED_BY_SIGNATURE_MAX_BYTES) {
            throw new IllegalArgumentException(SUBMITTED_BY_SIGNATURE_SIZE_MESSAGE);
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "The signature file could not be read.");
        }

        String extension = requireSubmittedBySignature(file, bytes);
        String storedPath = uploadStorage.store(bytes, SUBMITTED_BY_SIGNATURE_DIR,
                "signature." + extension);

        String previousPath = proposal.getSubmittedByFilePath();
        proposal.setSubmittedByFileName(submittedBySignatureDisplayName(file, extension));
        proposal.setSubmittedByFilePath(storedPath);
        Proposal saved = proposalRepository.save(proposal);

        deleteStoredSubmittedBySignature(previousPath);
        return saved;
    }

    /**
     * Verifies the signature bytes and returns the stored extension: .pdf must be a
     * valid PDF, anything else must be a readable PNG/JPEG image.
     */
    private String requireSubmittedBySignature(MultipartFile file, byte[] bytes) {
        String original = file.getOriginalFilename();
        String name = original == null ? "" : original.replace('\\', '/');
        int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot + 1).trim().toLowerCase(Locale.ROOT);

        if ("pdf".equals(extension)) {
            requireEndorsementPdf(file, bytes);
            return "pdf";
        }

        String imageFormat;
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (stream == null) {
                throw new IllegalArgumentException(SUBMITTED_BY_SIGNATURE_FORMAT_MESSAGE);
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException(SUBMITTED_BY_SIGNATURE_FORMAT_MESSAGE);
            }
            ImageReader reader = readers.next();
            try {
                imageFormat = reader.getFormatName() == null
                        ? ""
                        : reader.getFormatName().toLowerCase(Locale.ROOT);
            } catch (IOException e) {
                throw new IllegalArgumentException(SUBMITTED_BY_SIGNATURE_FORMAT_MESSAGE);
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw new IllegalArgumentException(SUBMITTED_BY_SIGNATURE_FORMAT_MESSAGE);
        }
        if (!SUBMITTED_BY_SIGNATURE_IMAGE_FORMATS.contains(imageFormat)) {
            throw new IllegalArgumentException(SUBMITTED_BY_SIGNATURE_FORMAT_MESSAGE);
        }
        return "jpeg".equals(imageFormat) ? "jpg" : imageFormat;
    }

    /** The proponent's own file name, kept for display only (directory part stripped). */
    private String submittedBySignatureDisplayName(MultipartFile file, String extension) {
        String fallback = "signature." + extension;
        String original = file.getOriginalFilename();
        if (original == null || original.isBlank()) {
            return fallback;
        }
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        if (name.isEmpty()) {
            return fallback;
        }
        return truncate(name, 255);
    }

    /** Deletes the previous signature upload; paths outside the storage root are never touched. */
    private void deleteStoredSubmittedBySignature(String storedPath) {
        uploadStorage.delete(storedPath);
    }

    /**
     * Copies reusable proposal content onto a duplicate. Uploaded documents and
     * certification fields are deliberately not copied so a copy never points at
     * another proposal's stored file.
     */
    private void copyReusableContent(Proposal source, Proposal copy) {
        copy.setProgramTitle(source.getProgramTitle());
        copy.setProjectTitle(source.getProjectTitle());
        copy.setProjectLeader(source.getProjectLeader());
        copy.setProjectLeaderSex(source.getProjectLeaderSex());
        copy.setDuration(source.getDuration());
        copy.setStartDate(source.getStartDate());
        copy.setEndDate(source.getEndDate());
        copy.setCollege(source.getCollege());
        copy.setAddress(source.getAddress());
        copy.setAddressCountry(source.getAddressCountry());
        copy.setAddressRegion(source.getAddressRegion());
        copy.setAddressProvince(source.getAddressProvince());
        copy.setAddressDistrict(source.getAddressDistrict());
        copy.setAddressMunicipality(source.getAddressMunicipality());
        copy.setAddressBarangay(source.getAddressBarangay());
        copy.setContactType(source.getContactType());
        copy.setContactValue(source.getContactValue());
        copy.setCooperatingAgencies(source.getCooperatingAgencies());
        copy.setResearchType(source.getResearchType());
        copy.setInnovationGoals(source.getInnovationGoals());
        copy.setSectorRelevance(source.getSectorRelevance());
        copy.setSdg(source.getSdg() != null ? new ArrayList<>(source.getSdg()) : new ArrayList<>());
        copy.setExecutiveSummary(source.getExecutiveSummary());
        copy.setRationale(source.getRationale());
        copy.setFramework(source.getFramework());
        copy.setObjectivesGeneral(source.getObjectivesGeneral());
        copy.setObjectivesSpecific(source.getObjectivesSpecific());
        copy.setReview(source.getReview());
        copy.setMethodology(source.getMethodology());
        copy.setTechnologyTrl(source.getTechnologyTrl());
        copy.setOutputs(source.getOutputs());
        copy.setOutcomes(source.getOutcomes());
        copy.setImpactEconomic(source.getImpactEconomic());
        copy.setImpactSocial(source.getImpactSocial());
        copy.setBeneficiaries(source.getBeneficiaries());
        copy.setSustainability(source.getSustainability());
        copy.setGadScore(source.getGadScore());
        // Section 19: the GAD Checklist 2 is duplicated map by map (a new object with new
        // maps), so editing the copy can never change the original proposal's responses or
        // comments. The derived totals are copied as they stood; the backend recalculates
        // them whenever the copy is saved.
        if (source.getGadChecklist() != null) {
            GadChecklistData sourceChecklist = source.getGadChecklist();
            GadChecklistData copiedChecklist = new GadChecklistData();
            copiedChecklist.setResponses(sourceChecklist.getResponses() == null
                    ? new LinkedHashMap<>()
                    : new LinkedHashMap<>(sourceChecklist.getResponses()));
            copiedChecklist.setComments(sourceChecklist.getComments() == null
                    ? new LinkedHashMap<>()
                    : new LinkedHashMap<>(sourceChecklist.getComments()));
            copiedChecklist.setTotalScore(sourceChecklist.getTotalScore());
            copiedChecklist.setInterpretation(sourceChecklist.getInterpretation());
            copiedChecklist.setCompleted(sourceChecklist.getCompleted());
            copy.setGadChecklist(copiedChecklist);
        }
        copy.setRisks(source.getRisks());
        // Section 21: the structured Risk Management Plan is duplicated entry by entry, so
        // editing the copy can never change the original proposal's plan.
        List<RiskManagementEntry> copiedRiskEntries = new ArrayList<>();
        if (source.getRiskManagement() != null) {
            for (RiskManagementEntry entry : source.getRiskManagement()) {
                copiedRiskEntries.add(new RiskManagementEntry(entry.getIdentifiedRisks(),
                        entry.getLikelihood(), entry.getImpact(), entry.getMitigationMeasure()));
            }
        }
        copy.setRiskManagement(copiedRiskEntries);
        copy.setLimitationsText(source.getLimitationsText());
        copy.setReferencesText(source.getReferencesText());
        copy.setReferencesJson(source.getReferencesJson());
        copy.setOtherProjectsNumber(source.getOtherProjectsNumber());
    }

    /**
     * Deep-copies the reusable child collections onto the duplicate. Every row is a
     * brand-new entity bound to the copy, so editing the duplicate can never mutate
     * the original proposal's related records.
     */
    private void copyChildCollections(Proposal source, Proposal copy) {
        for (ProposalSite s : source.getSites()) {
            copy.getSites().add(new ProposalSite(null, copy, s.getCountry(), s.getRegion(),
                    s.getProvince(), s.getDistrict(), s.getMunicipality(), s.getBarangay()));
        }
        for (ProposalLogFrame lf : source.getLogFrames()) {
            copy.getLogFrames().add(new ProposalLogFrame(null, copy, lf.getOutcome(), lf.getOutput()));
        }
        for (ProposalPersonnel p : source.getPersonnel()) {
            copy.getPersonnel().add(new ProposalPersonnel(null, copy, p.getPosition(),
                    p.getTimeDevoted(), p.getResponsibilities()));
        }
        for (ProposalBudget b : source.getBudget()) {
            copy.getBudget().add(new ProposalBudget(null, copy, b.getAgency(), b.getPs(),
                    b.getMooe(), b.getEo(), b.getTotal()));
        }
        for (ProposalOtherProject op : source.getOtherProjects()) {
            copy.getOtherProjects().add(new ProposalOtherProject(null, copy, op.getTitle(),
                    op.getAgency(), op.getInvolvement()));
        }
        for (ProposalPriorityAgenda pa : source.getPriorityAgendas()) {
            copy.getPriorityAgendas().add(new ProposalPriorityAgenda(null, copy, pa.getAgendaKey(),
                    pa.getSelected(), pa.getValue()));
        }
        for (ProposalLimitation l : source.getLimitations()) {
            copy.getLimitations().add(new ProposalLimitation(null, copy, l.getLimitation(),
                    l.getRemarks()));
        }
    }

}
