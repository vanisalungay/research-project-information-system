package com.rpis.backend.service;

import com.rpis.backend.dto.EndorsementDecisionRequest;
import com.rpis.backend.dto.EndorsementEventResponse;
import com.rpis.backend.dto.EndorsementLetterVersionResponse;
import com.rpis.backend.dto.EndorsementRequestCreateRequest;
import com.rpis.backend.dto.EndorsementRequestResponse;
import com.rpis.backend.model.Certification;
import com.rpis.backend.model.EndorsementLetterSettings;
import com.rpis.backend.model.EndorsementLetterVersion;
import com.rpis.backend.model.EndorsementRequest;
import com.rpis.backend.model.EndorsementRequestEvent;
import com.rpis.backend.model.Proposal;
import com.rpis.backend.model.ProposalAnnouncement;
import com.rpis.backend.model.User;
import com.rpis.backend.model.UserRoles;
import com.rpis.backend.repository.EndorsementLetterVersionRepository;
import com.rpis.backend.repository.EndorsementRequestEventRepository;
import com.rpis.backend.repository.EndorsementRequestRepository;
import com.rpis.backend.repository.ProposalAnnouncementRepository;
import com.rpis.backend.repository.ProposalRepository;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.security.CurrentUser;
import com.rpis.backend.storage.UploadStorage;
import com.rpis.backend.util.PersonNameFormatter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Dean / Department Chair endorsement workflow: a Proponent requests endorsement, the
 * request is routed to the Dean for its college, and that Dean approves (issuing the
 * official letter, certification entry and notification) or rejects with a reason.
 *
 * <p>Identity and authorization: every identity resolves from the token via
 * {@link CurrentUser}, never the request body, so a Proponent cannot act for another
 * account or approve their own request, and a Dean is limited to their authorized scope.
 *
 * <p>Transaction safety: approval locks the request
 * ({@link EndorsementRequestRepository#findByIdForUpdate}), re-checks PENDING, then issues
 * the letter; the certification is keyed by the request. PDF and signature snapshot are
 * written before the DB work and removed on failure, so a failed generation cannot leave
 * an approved request without its letter.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EndorsementRequestService {

    public static final String ROLE_PROPONENT = UserRoles.PROPONENT;
    public static final String ROLE_DEAN = UserRoles.DEAN;
    public static final String ROLE_ADMIN = UserRoles.RPS_ADMIN;
    public static final String ROLE_STAFF = UserRoles.RPS_STAFF;

    static final String NOTIFICATION_TYPE_ENDORSEMENT = "ENDORSEMENT";

    static final String REFERENCE_FORMAT = "MSUN-ORPS-END-%03d-%d";

    /** Matches the {@code endorsement_requests.proposal_title} column width so validation wins over a DB error. */
    static final int MAX_PROJECT_TITLE_LENGTH = 500;

    /** Matches {@code proposals.program_title} so a title can carry over to the proposal unchanged. */
    static final int MAX_PROGRAM_TITLE_LENGTH = 255;

    static final String ENDORSEMENTS_FOLDER = "endorsements";

    private final EndorsementRequestRepository requestRepository;
    private final EndorsementRequestEventRepository eventRepository;
    private final EndorsementLetterVersionRepository letterVersionRepository;
    private final UserRepository userRepository;
    private final ProposalAnnouncementRepository announcementRepository;
    private final ProposalAnnouncementService announcementService;
    private final ProposalRepository proposalRepository;
    private final CertificationService certificationService;
    private final EndorsementLetterService letterService;
    private final EndorsementLetterSettingsService settingsService;
    private final UserSignatureService signatureService;
    private final NotificationService notificationService;
    private final CurrentUser currentUser;
    private final JdbcTemplate jdbcTemplate;
    private final UploadStorage uploadStorage;
    /** Supplies the deciding Dean's active template (letterhead/page only; the letter is generated here). */
    private final DocumentTemplateService documentTemplateService;

    private volatile boolean sequenceChecked;

    @Transactional
    public EndorsementRequestResponse create(EndorsementRequestCreateRequest request) {
        requireRole(ROLE_PROPONENT, "Only a Faculty Proponent may request an endorsement.");
        Long proponentId = currentUser.requireUserId();
        User proponent = userRepository.findById(proponentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Account not found."));

        // Independent titles as on Create Proposal: Project Title required, Program Title
        // optional; the legacy single-title field falls back to the project title only.
        String projectTitle = firstNonBlank(trimmed(request.getProjectTitle()),
                trimmed(request.getProposalTitle()));
        if (projectTitle == null) {
            throw new IllegalArgumentException("The project title is required.");
        }
        if (projectTitle.length() > MAX_PROJECT_TITLE_LENGTH) {
            throw new IllegalArgumentException("The project title must be "
                    + MAX_PROJECT_TITLE_LENGTH + " characters or fewer.");
        }
        String programTitle = trimmed(request.getProgramTitle());
        if (programTitle != null && programTitle.length() > MAX_PROGRAM_TITLE_LENGTH) {
            throw new IllegalArgumentException("The program title must be "
                    + MAX_PROGRAM_TITLE_LENGTH + " characters or fewer.");
        }
        String college = trimmed(request.getCollege());
        if (college == null) {
            throw new IllegalArgumentException("The implementing college/department is required.");
        }
        if (request.getProposalAnnouncementId() == null) {
            throw new IllegalArgumentException("The Call for Proposal being applied to is required.");
        }
        ProposalAnnouncement announcement = requireEligibleAnnouncement(request.getProposalAnnouncementId());

        EndorsementRequest entity = new EndorsementRequest();
        entity.setReferenceNumber(nextReference());
        entity.setProponent(proponent);
        entity.setCollege(college);
        entity.setDepartment(trimmed(request.getDepartment()));
        entity.setProgramTitle(programTitle);
        entity.setProjectTitle(projectTitle);
        entity.setProposalAnnouncementId(announcement.getId());
        entity.setResearchSummary(trimmed(request.getResearchSummary()));
        entity.setNotes(trimmed(request.getNotes()));
        entity.setStatus(EndorsementRequest.STATUS_PENDING);

        User dean = findDeanFor(college);
        entity.setAssignedDean(dean);

        EndorsementRequest saved = requestRepository.save(entity);
        audit(saved, EndorsementRequestEvent.TYPE_CREATED, proponent,
                "Request created for \"" + projectTitle + "\""
                        + (programTitle == null ? "" : " (Program: \"" + programTitle + "\")")
                        + " under " + announcement.getName() + ".");
        if (dean != null) {
            audit(saved, EndorsementRequestEvent.TYPE_ASSIGNED, proponent,
                    "Routed to " + dean.getName() + deanScopeNote(dean) + ".");
            notifyUser(dean, saved, "New endorsement request",
                    saved.getReferenceNumber() + " from " + proponent.getName()
                            + " is waiting for your endorsement.", ROLE_DEAN);
        } else {
            audit(saved, EndorsementRequestEvent.TYPE_ASSIGNED, proponent,
                    "No Dean is configured for " + college
                            + "; the request stays unassigned for any Dean to pick up.");
        }
        return toResponse(saved, announcement);
    }

    private String deanScopeNote(User dean) {
        String scope = dean.getAssignedCollege();
        if (scope == null || scope.isBlank()) {
            return " (no college configured, institution-wide fallback)";
        }
        return " (" + scope + ")";
    }

    private User findDeanFor(String college) {
        List<User> scoped = userRepository
                .findByAssignedRoleAndCollegeAndStatusOrderByNameAsc(ROLE_DEAN, college,
                        "APPROVED");
        if (!scoped.isEmpty()) {
            return scoped.get(0);
        }
        List<User> institutionWide = userRepository
                .findByAssignedRoleWithoutCollegeAndStatusOrderByNameAsc(ROLE_DEAN, "APPROVED");
        return institutionWide.isEmpty() ? null : institutionWide.get(0);
    }

    /**
     * Must exist and be currently available to the Proponent (same rule as Create
     * Proposal); an arbitrary announcement id is rejected.
     */
    private ProposalAnnouncement requireEligibleAnnouncement(Long announcementId) {
        return announcementService.getAvailableAnnouncements().stream()
                .filter(call -> announcementId.equals(call.getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "The selected Call for Proposal is not open for submissions."));
    }

    public List<EndorsementRequestResponse> listMine() {
        requireRole(ROLE_PROPONENT, "Only a Faculty Proponent has their own endorsement requests.");
        Long proponentId = currentUser.requireUserId();
        return toResponses(requestRepository.findByProponentIdOrderByCreatedAtDesc(proponentId));
    }

    /**
     * Dean sees requests routed to them plus unassigned requests in scope; RPS admin/staff
     * see all. Optional status filter.
     */
    public List<EndorsementRequestResponse> listForReviewer(String status) {
        String role = currentUser.getRole();
        Long userId = currentUser.requireUserId();

        List<EndorsementRequest> requests;
        if (isAdminOrStaff(role)) {
            requests = new ArrayList<>(requestRepository.findAll());
        } else if (isDean(role)) {
            User dean = requireAccount(userId);
            requests = new ArrayList<>(
                    requestRepository.findByAssignedDeanIdOrderByCreatedAtDesc(userId));
            for (EndorsementRequest unassigned : requestRepository
                    .findByAssignedDeanIdIsNullOrderByCreatedAtDesc()) {
                if (inScope(dean, unassigned)) {
                    requests.add(unassigned);
                }
            }
        } else {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not authorized to review endorsement requests.");
        }

        String wanted = trimmed(status);
        if (wanted != null) {
            requests.removeIf(request -> !wanted.equalsIgnoreCase(request.getStatus()));
        }
        requests.sort(java.util.Comparator.comparing(EndorsementRequest::getCreatedAt,
                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())));
        return toResponses(requests);
    }

    public EndorsementRequestResponse getForCurrentUser(Long id) {
        return toResponse(requireVisible(id));
    }

    public List<EndorsementEventResponse> eventsForCurrentUser(Long id) {
        requireVisible(id);
        List<EndorsementEventResponse> events = new ArrayList<>();
        for (EndorsementRequestEvent event : eventRepository
                .findByEndorsementRequestIdOrderByCreatedAtAsc(id)) {
            EndorsementEventResponse response = new EndorsementEventResponse();
            response.setEventType(event.getEventType());
            response.setActorId(event.getActorId());
            response.setActorName(event.getActorName());
            response.setActorRole(event.getActorRole());
            response.setDetail(event.getDetail());
            response.setCreatedAt(event.getCreatedAt());
            events.add(response);
        }
        return events;
    }

    /** Stored official letter; {@link #requireVisible} keeps a Proponent to their own request. */
    public EndorsementRequestService.StoredLetter loadLetter(Long id) {
        EndorsementRequest entity = requireVisible(id);
        if (!entity.hasIssuedLetter()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "No endorsement letter has been issued for this request yet.");
        }
        UploadStorage.StoredUpload stored = uploadStorage.open(entity.getLetterFilePath()).orElse(null);
        if (stored == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "The stored endorsement letter is no longer available.");
        }
        String fileName = entity.getLetterFileName();
        if (fileName == null || fileName.isBlank()) {
            fileName = "endorsement-letter.pdf";
        }
        return new StoredLetter(stored, fileName);
    }

    public record StoredLetter(UploadStorage.StoredUpload stored, String fileName) {
    }

    /**
     * Preserved letter versions, newest first, current flagged. A legacy letter with no
     * version row gets one for its current file so the list is never empty.
     */
    @Transactional
    public List<EndorsementLetterVersionResponse> letterVersions(Long id) {
        EndorsementRequest entity = requireVisible(id);
        if (!entity.hasIssuedLetter()) {
            return List.of();
        }
        ensureCurrentLetterVersion(entity);
        // Legacy letters without a version number are version 1 (original).
        Integer current = entity.getLetterVersion() == null ? 1 : entity.getLetterVersion();
        return letterVersionRepository
                .findByEndorsementRequestIdOrderByVersionNumberDesc(id).stream()
                .map(version -> EndorsementLetterVersionResponse.of(version,
                        current != null && current.equals(version.getVersionNumber())))
                .toList();
    }

    /**
     * One preserved version; same authorization as the current letter, and the version
     * must belong to the request in the route.
     */
    @Transactional(readOnly = true)
    public StoredLetter loadLetterVersion(Long id, Long versionId) {
        requireVisible(id);
        EndorsementLetterVersion version = letterVersionRepository
                .findByIdAndEndorsementRequestId(versionId, id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "That letter version was not found for this request."));
        UploadStorage.StoredUpload stored = uploadStorage.open(version.getFilePath()).orElse(null);
        if (stored == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "The stored endorsement letter version is no longer available.");
        }
        String fileName = version.getFileName();
        if (fileName == null || fileName.isBlank()) {
            fileName = "endorsement-letter-v" + version.getVersionNumber() + ".pdf";
        }
        return new StoredLetter(stored, fileName);
    }

    /** Records or refreshes a version row from the request; keeps the original generator info. */
    private void recordLetterVersion(EndorsementRequest request, Integer versionNumber,
            Long userId, String userName) {
        if (versionNumber == null || request == null || !request.hasIssuedLetter()) {
            return;
        }
        EndorsementLetterVersion version = letterVersionRepository
                .findByEndorsementRequestIdAndVersionNumber(request.getId(), versionNumber)
                .orElseGet(EndorsementLetterVersion::new);
        version.setEndorsementRequestId(request.getId());
        version.setVersionNumber(versionNumber);
        version.setDocumentCode(request.getLetterDocumentCode());
        version.setFileName(request.getLetterFileName());
        version.setFilePath(request.getLetterFilePath());
        version.setGeneratedAt(request.getLetterGeneratedAt());
        if (version.getGeneratedByUserId() == null
                && version.getGeneratedByName() == null) {
            version.setGeneratedByUserId(userId);
            version.setGeneratedByName(userName);
        }
        letterVersionRepository.save(version);
    }

    /**
     * Ensures the current letter has a history row. Legacy letters have null version
     * (original, version 1); recording it before a reissue overwrites the file pointer
     * keeps the first PDF from being orphaned.
     */
    private void ensureCurrentLetterVersion(EndorsementRequest request) {
        Integer version = request.getLetterVersion() == null ? 1 : request.getLetterVersion();
        recordLetterVersion(request, version,
                request.getDecidedByUserId(), request.getDecidedByName());
    }

    /**
     * Approves a pending request and issues the endorsement letter in one transaction:
     * PDF stored, recorded, filed in Certifications, audited. The approving identity is
     * the authenticated Dean, never a request value, and the row lock prevents a second
     * or concurrent approval from issuing another letter.
     */
    @Transactional
    public EndorsementRequestResponse approve(Long id, EndorsementDecisionRequest request) {
        requireRole(ROLE_DEAN, "Only an authorized Dean may issue an endorsement.");
        Long deanId = currentUser.requireUserId();
        User dean = requireAccount(deanId);

        EndorsementRequest entity = requestRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Endorsement request not found."));
        requireDeanScope(entity, dean);
        requirePending(entity, "approved");

        ProposalAnnouncement announcement = announcementRepository
                .findById(entity.getProposalAnnouncementId())
                .orElseThrow(() -> new IllegalStateException(
                        "The Call for Proposal of this request no longer exists."));
        // IFP wording requires an official endorsement letter template for the Call.
        EndorsementLetterTemplates.requireImplemented(announcement.getFundingProgram());
        // Optional wording only; the ORPS Director is no longer configured, so a missing
        // settings row must never block an endorsement.
        EndorsementLetterSettings settings = settingsService.getSettings();

        String endorserName = PersonNameFormatter.format(
                firstNonBlank(trimmed(request.getEndorserName()), dean.getName()));
        String designation = firstNonBlank(trimmed(request.getEndorserDesignation()),
                firstNonBlank(trimmed(dean.getDesignation()), "Dean"));
        LocalDate endorsementDate = request.getEndorsementDate() != null
                ? request.getEndorsementDate()
                : LocalDate.now();

        byte[] signature = readSignature(deanId);
        if (signature == null || signature.length == 0) {
            throw new IllegalArgumentException(
                    "Save your electronic signature in Manage Profile -> Electronic Signature "
                            + "before approving a request: the official letter is signed with it.");
        }

        // The document code is issued once and reused (a legacy row gets a unique
        // sequence-backed code here); it is also the reference number used by the header
        // and file name, so letter, header and file name cannot disagree.
        String documentCode = trimmed(entity.getLetterDocumentCode());
        if (documentCode == null) {
            documentCode = trimmed(entity.getReferenceNumber());
        }
        if (documentCode == null) {
            documentCode = nextReference();
        }
        // The letter names the Project Title, never the Program Title. The deciding
        // Dean's active template supplies the letterhead; body and signature are drawn here.
        byte[] deanTemplate = documentTemplateService.activeDeanTemplate(deanId);
        EndorsementLetterService.GeneratedLetter letter = letterService.generate(
                new EndorsementLetterService.LetterContext(settings, documentCode, entity.getCollege(),
                        endorsementDate, entity.getProjectTitle(), entity.getProponent().getName(),
                        entity.getDepartment(), endorserName, designation, signature, deanTemplate));

        StoredFile letterFile = storeFile(letter.content(), "endorsement-letter.pdf");
        StoredFile signatureFile = storeSignatureSnapshot(deanId, signature);
        try {
            return applyApproval(entity, dean, announcement, endorserName, designation,
                    endorsementDate, documentCode, letterFile, signatureFile);
        } catch (RuntimeException e) {
            // DB work rolls back; remove the written files so they cannot orphan.
            deleteQuietly(letterFile.storedPath());
            deleteQuietly(signatureFile.storedPath());
            throw e;
        }
    }

    /** The database half of an approval, inside the caller's transaction. */
    private EndorsementRequestResponse applyApproval(EndorsementRequest entity, User dean,
            ProposalAnnouncement announcement, String endorserName, String designation,
            LocalDate endorsementDate, String documentCode, StoredFile letterFile,
            StoredFile signatureFile) {

        entity.setStatus(EndorsementRequest.STATUS_APPROVED);
        entity.setDecidedByUserId(dean.getId());
        entity.setDecidedByName(endorserName);
        entity.setDecidedByDesignation(designation);
        entity.setDecidedAt(LocalDateTime.now());
        entity.setEndorsementDate(endorsementDate);
        entity.setRejectionReason(null);
        entity.setLetterDocumentCode(documentCode);
        entity.setLetterFileName(letterFile.originalName());
        entity.setLetterFilePath(letterFile.storedPath());
        entity.setLetterVersion(entity.getLetterVersion() == null ? 1 : entity.getLetterVersion());
        entity.setLetterGeneratedAt(LocalDateTime.now());
        entity.setSignatureFileName(signatureFile.originalName());
        entity.setSignatureFilePath(signatureFile.storedPath());

        EndorsementRequest saved = requestRepository.save(entity);
        // Version 1 of the issued letter is a preserved record from the moment it exists.
        ensureCurrentLetterVersion(saved);
        audit(saved, EndorsementRequestEvent.TYPE_LETTER_GENERATED, dean,
                "Official endorsement letter " + documentCode + " generated (version "
                        + saved.getLetterVersion() + ").");
        audit(saved, EndorsementRequestEvent.TYPE_APPROVED, dean,
                "Approved by " + endorserName + " (" + designation + ").");

        Certification certification = certificationService.issueEndorsementLetter(saved);
        saved.setCertificationId(certification.getId());
        saved = requestRepository.save(saved);
        audit(saved, EndorsementRequestEvent.TYPE_CERTIFICATION_CREATED, dean,
                "The issued letter is available in " + saved.getProponent().getName()
                        + "'s Certifications section.");

        notifyUser(saved.getProponent(), saved, "Endorsement approved",
                saved.getReferenceNumber() + " was endorsed by " + endorserName
                        + ". The official endorsement letter is now in your Certifications.",
                ROLE_PROPONENT);
        return toResponse(saved, announcement);
    }

    /**
     * Rejects a pending request; a reason is required and shown to the Proponent. No
     * letter or Certifications entry is produced, so it can never be treated as endorsed.
     */
    @Transactional
    public EndorsementRequestResponse reject(Long id, EndorsementDecisionRequest request) {
        requireRole(ROLE_DEAN, "Only an authorized Dean may decide an endorsement request.");
        Long deanId = currentUser.requireUserId();
        User dean = requireAccount(deanId);

        EndorsementRequest entity = requestRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Endorsement request not found."));
        requireDeanScope(entity, dean);
        requirePending(entity, "rejected");

        String reason = trimmed(request.getRejectionReason());
        if (reason == null) {
            throw new IllegalArgumentException("A reason is required to reject an endorsement request.");
        }

        entity.setStatus(EndorsementRequest.STATUS_REJECTED);
        entity.setDecidedByUserId(deanId);
        entity.setDecidedByName(firstNonBlank(trimmed(request.getEndorserName()), dean.getName()));
        entity.setDecidedByDesignation(firstNonBlank(trimmed(request.getEndorserDesignation()),
                firstNonBlank(trimmed(dean.getDesignation()), "Dean")));
        entity.setDecidedAt(LocalDateTime.now());
        entity.setRejectionReason(reason);

        EndorsementRequest saved = requestRepository.save(entity);
        audit(saved, EndorsementRequestEvent.TYPE_REJECTED, dean,
                "Rejected by " + saved.getDecidedByName() + ": " + reason);
        notifyUser(saved.getProponent(), saved, "Endorsement request rejected",
                saved.getReferenceNumber() + " was not endorsed: " + reason,
                ROLE_PROPONENT);
        return toResponse(saved);
    }

    /**
     * Reissues an issued letter as a new version: new file and incremented version, with
     * the superseded file kept and named in the audit trail. Only the issuing Dean or an
     * RPS administrator may do this.
     */
    @Transactional
    public EndorsementRequestResponse reissue(Long id, EndorsementDecisionRequest request) {
        Long actorId = currentUser.requireUserId();
        String role = currentUser.getRole();
        User actor = requireAccount(actorId);

        EndorsementRequest entity = requestRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Endorsement request not found."));

        boolean administrator = ROLE_ADMIN.equalsIgnoreCase(role);
        boolean issuingDean = ROLE_DEAN.equalsIgnoreCase(role)
                && actorId.equals(entity.getDecidedByUserId());
        if (!administrator && !issuingDean) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only the Dean who issued the letter or an RPS administrator may reissue it.");
        }
        if (!EndorsementRequest.STATUS_APPROVED.equals(entity.getStatus())) {
            throw new IllegalStateException(
                    "Only an approved endorsement letter can be reissued.");
        }

        ProposalAnnouncement announcement = announcementRepository
                .findById(entity.getProposalAnnouncementId())
                .orElseThrow(() -> new IllegalStateException(
                        "The Call for Proposal of this request no longer exists."));
        EndorsementLetterTemplates.requireImplemented(announcement.getFundingProgram());
        // Optional wording only, never a requirement; see EndorsementLetterSettingsService.
        EndorsementLetterSettings settings = settingsService.getSettings();

        Long signerId = entity.getDecidedByUserId();
        byte[] signature = signerId == null ? null : readSignature(signerId);
        if (signature == null || signature.length == 0) {
            throw new IllegalStateException(
                    "The signature the letter was signed with is no longer available, so the letter "
                            + "cannot be reissued. The Dean must save an electronic signature again.");
        }

        String endorserName = firstNonBlank(trimmed(request.getEndorserName()),
                entity.getDecidedByName());
        String designation = firstNonBlank(trimmed(request.getEndorserDesignation()),
                entity.getDecidedByDesignation());
        LocalDate endorsementDate = request.getEndorsementDate() != null
                ? request.getEndorsementDate()
                : entity.getEndorsementDate();
        int nextVersion = (entity.getLetterVersion() == null ? 1 : entity.getLetterVersion()) + 1;

        // A reissue never renumbers the letter and keeps the issuing Dean's template
        // (an administrator reissue does not switch letterheads), falling back to the
        // built-in layout when none exists.
        String documentCode = firstNonBlank(trimmed(entity.getLetterDocumentCode()),
                trimmed(entity.getReferenceNumber()));
        byte[] deanTemplate = documentTemplateService
                .activeDeanTemplate(entity.getDecidedByUserId());
        EndorsementLetterService.GeneratedLetter letter = letterService.generate(
                new EndorsementLetterService.LetterContext(settings, documentCode,
                        entity.getCollege(), endorsementDate, entity.getProjectTitle(),
                        entity.getProponent().getName(), entity.getDepartment(), endorserName,
                        designation, signature, deanTemplate));

        StoredFile newFile = storeFile(letter.content(), "endorsement-letter.pdf");
        String supersededPath = entity.getLetterFilePath();
        Integer supersededVersion = entity.getLetterVersion();
        // Record the superseded file before repointing; covers legacy letters too.
        ensureCurrentLetterVersion(entity);
        try {
            entity.setLetterFileName(newFile.originalName());
            entity.setLetterFilePath(newFile.storedPath());
            entity.setLetterVersion(nextVersion);
            entity.setLetterGeneratedAt(LocalDateTime.now());
            entity.setEndorsementDate(endorsementDate);
            entity.setDecidedByName(endorserName);
            entity.setDecidedByDesignation(designation);

            EndorsementRequest saved = requestRepository.save(entity);
            recordLetterVersion(saved, nextVersion, actorId, actor.getName());
            audit(saved, EndorsementRequestEvent.TYPE_LETTER_REISSUED, actor,
                    "Letter reissued as version " + nextVersion + " by " + actor.getName() + " ("
                            + role + "). Superseded version " + supersededVersion
                            + " remains stored at " + supersededPath + ".");
            certificationService.refreshDocument(saved);
            notifyUser(saved.getProponent(), saved, "Endorsement letter reissued",
                    "The endorsement letter of " + saved.getReferenceNumber()
                            + " was reissued (version " + nextVersion + ").",
                    ROLE_PROPONENT);
            return toResponse(saved, announcement);
        } catch (RuntimeException e) {
            deleteQuietly(newFile.storedPath());
            throw e;
        }
    }

    /**
     * Links an approved endorsement to the proposal via the
     * {@code proposals.endorsement_request_id} FK, never a title match; one endorsement
     * can back at most one proposal.
     */
    @Transactional
    public EndorsementRequestResponse linkProposal(Long id, Long proposalId) {
        if (proposalId == null) {
            throw new IllegalArgumentException("A proposal id is required.");
        }
        Long userId = currentUser.requireUserId();
        String role = currentUser.getRole();
        EndorsementRequest entity = requestRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Endorsement request not found."));

        boolean owner = entity.getProponent() != null
                && userId.equals(entity.getProponent().getId());
        if (!owner && !isAdminOrStaff(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not authorized to link this endorsement.");
        }
        if (proposalId.equals(entity.getProposalId())) {
            return toResponse(entity);
        }
        if (entity.getProposalId() != null) {
            throw new IllegalStateException(
                    "This endorsement is already linked to another proposal.");
        }
        if (!EndorsementRequest.STATUS_APPROVED.equals(entity.getStatus())) {
            throw new IllegalStateException("Only an approved endorsement can be linked to a proposal.");
        }

        Proposal proposal = proposalRepository.findById(proposalId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Proposal not found."));
        if (proposal.getProponent() == null
                || !proposal.getProponent().getId().equals(entity.getProponent().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "The proposal belongs to another account.");
        }
        requestRepository.findByProposalId(proposalId).ifPresent(other -> {
            throw new IllegalStateException("That proposal is already linked to endorsement "
                    + other.getReferenceNumber() + ".");
        });

        entity.setProposalId(proposalId);
        proposal.setEndorsementRequestId(entity.getId());
        proposalRepository.save(proposal);
        EndorsementRequest saved = requestRepository.save(entity);
        certificationService.linkProposal(saved);

        String reference = proposal.getDocumentId() != null
                ? proposal.getDocumentId()
                : String.valueOf(proposalId);
        audit(saved, EndorsementRequestEvent.TYPE_PROPOSAL_LINKED, requireAccount(userId),
                "Linked to proposal " + reference + ".");
        return toResponse(saved);
    }

    private void requireRole(String role, String message) {
        if (!role.equalsIgnoreCase(currentUser.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, message);
        }
    }

    private User requireAccount(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Account not found."));
    }

    /** The request when visible to the caller: owning Proponent, in-scope Dean, or RPS. */
    private EndorsementRequest requireVisible(Long id) {
        EndorsementRequest entity = requestRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Endorsement request not found."));
        String role = currentUser.getRole();
        Long userId = currentUser.requireUserId();

        if (isAdminOrStaff(role)) {
            return entity;
        }
        if (isDean(role)) {
            User dean = requireAccount(userId);
            boolean assignedToMe = entity.getAssignedDean() != null
                    && userId.equals(entity.getAssignedDean().getId());
            if (assignedToMe || inScope(dean, entity)) {
                return entity;
            }
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "This endorsement request is outside your authorized scope.");
        }
        if (isProponent(role) && entity.getProponent() != null
                && userId.equals(entity.getProponent().getId())) {
            return entity;
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "You are not authorized to access this endorsement request.");
    }

    private void requireDeanScope(EndorsementRequest entity, User dean) {
        boolean assignedToMe = entity.getAssignedDean() != null
                && dean.getId().equals(entity.getAssignedDean().getId());
        if (!assignedToMe && !inScope(dean, entity)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "This endorsement request is outside your authorized scope.");
        }
    }

    /**
     * In the Dean's college scope, or institution-wide when no college is configured
     * (that fallback is recorded in the audit trail at routing).
     */
    private boolean inScope(User dean, EndorsementRequest entity) {
        String scope = dean.getAssignedCollege();
        if (scope == null || scope.isBlank()) {
            return true;
        }
        String college = entity.getCollege();
        return college != null && scope.trim().equalsIgnoreCase(college.trim());
    }

    private void requirePending(EndorsementRequest entity, String action) {
        if (!EndorsementRequest.STATUS_PENDING.equals(entity.getStatus())) {
            throw new IllegalStateException("This endorsement request is already "
                    + entity.getStatus().toLowerCase(Locale.ROOT)
                    + " and can no longer be " + action + ".");
        }
    }

    private static boolean isDean(String role) {
        return ROLE_DEAN.equalsIgnoreCase(role);
    }

    private static boolean isProponent(String role) {
        return ROLE_PROPONENT.equalsIgnoreCase(role);
    }

    private static boolean isAdminOrStaff(String role) {
        return ROLE_ADMIN.equalsIgnoreCase(role) || ROLE_STAFF.equalsIgnoreCase(role);
    }

    private static String trimmed(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String firstNonBlank(String preferred, String fallback) {
        return preferred == null ? fallback : preferred;
    }

    /** Allocates the next reference from a PostgreSQL sequence (concurrency-safe). */
    private String nextReference() {
        ensureSequence();
        Long value = jdbcTemplate.queryForObject("SELECT nextval('endorsement_code_seq')", Long.class);
        long code = value == null ? 1L : value;
        return String.format(REFERENCE_FORMAT, code, LocalDate.now().getYear());
    }

    /** Belt-and-braces sequence creation when neither the migration nor initializer ran. */
    private void ensureSequence() {
        if (sequenceChecked) {
            return;
        }
        try {
            jdbcTemplate.execute("CREATE SEQUENCE IF NOT EXISTS endorsement_code_seq");
        } catch (RuntimeException e) {
            throw new IllegalStateException(
                    "The endorsement reference sequence could not be prepared: " + e.getMessage(), e);
        }
        sequenceChecked = true;
    }

    /** Stores under {@code uploads/endorsements/}; path is relative to uploads. */
    private StoredFile storeFile(byte[] content, String originalName) {
        String relative = uploadStorage.store(content, ENDORSEMENTS_FOLDER, originalName);
        return new StoredFile(originalName, relative);
    }

    /** Keeps the exact signed image even if the account later replaces its signature. */
    private StoredFile storeSignatureSnapshot(Long deanId, byte[] signature) {
        String originalName = signatureNameOf(deanId);
        return storeFile(signature, originalName);
    }

    private String signatureNameOf(Long userId) {
        UserSignatureService.SignatureFile stored = signatureService.loadSignature(userId);
        if (stored == null || stored.fileName() == null || stored.fileName().isBlank()) {
            return "signature.png";
        }
        return stored.fileName();
    }

    private byte[] readSignature(Long userId) {
        UserSignatureService.SignatureFile stored = signatureService.loadSignature(userId);
        if (stored == null) {
            return null;
        }
        try {
            Resource resource = stored.resource();
            return resource.getInputStream().readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }

    private void deleteQuietly(String storedPath) {
        if (storedPath == null || storedPath.isBlank()) {
            return;
        }
        // Storage restricts deletes to its root and does not throw; a leftover file must
        // not mask the transaction failure.
        uploadStorage.delete(storedPath);
    }

    private record StoredFile(String originalName, String storedPath) {
    }

    public String accountName(Long userId) {
        if (userId == null) {
            return null;
        }
        return userRepository.findById(userId).map(User::getName).orElse(null);
    }

    /** Appends to the immutable request audit trail. */
    private void audit(EndorsementRequest entity, String eventType, User actor, String detail) {
        EndorsementRequestEvent event = new EndorsementRequestEvent();
        event.setEndorsementRequestId(entity.getId());
        event.setEventType(eventType);
        if (actor != null) {
            event.setActorId(actor.getId());
            event.setActorName(actor.getName());
            // The role this session acted in, not the account's primary role: a Proponent
            // who is also a Dean records a Dean decision as Dean.
            String role = actor.getId() != null
                    && actor.getId().equals(currentUser.getUserId())
                    && currentUser.getRole() != null
                    ? currentUser.getRole()
                    : actor.getRole();
            event.setActorRole(role);
        }
        event.setDetail(detail);
        eventRepository.save(event);
    }

    /**
     * Courtesy notification that must never fail an already-issued letter.
     * {@code proposal_id} holds the endorsement request id and is the click destination;
     * {@code proposal_announcement_id} is display-only because a Dean cannot open a
     * Proponent's announcement page.
     */
    private void notifyUser(User recipient, EndorsementRequest entity, String title,
            String message, String recipientRole) {
        if (recipient == null || recipient.getId() == null) {
            return;
        }
        try {
            notificationService.createNotification(recipient.getId(), message, title,
                    NOTIFICATION_TYPE_ENDORSEMENT, entity.getId(),
                    entity.getProposalAnnouncementId(), null, recipientRole);
        } catch (RuntimeException e) {
            log.warn("Endorsement notification for account {} could not be created: {}",
                    recipient.getId(), e.getMessage());
        }
    }

    private EndorsementRequestResponse toResponse(EndorsementRequest entity) {
        return toResponse(entity, null);
    }

    private EndorsementRequestResponse toResponse(EndorsementRequest entity,
            ProposalAnnouncement knownAnnouncement) {
        ProposalAnnouncement announcement = knownAnnouncement;
        if (announcement == null && entity.getProposalAnnouncementId() != null) {
            announcement = announcementRepository.findById(entity.getProposalAnnouncementId())
                    .orElse(null);
        }
        return buildResponse(entity, announcement);
    }

    private List<EndorsementRequestResponse> toResponses(List<EndorsementRequest> requests) {
        Map<Long, ProposalAnnouncement> announcements = new HashMap<>();
        List<Long> ids = requests.stream()
                .map(EndorsementRequest::getProposalAnnouncementId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (!ids.isEmpty()) {
            for (ProposalAnnouncement announcement : announcementRepository.findAllById(ids)) {
                announcements.put(announcement.getId(), announcement);
            }
        }
        List<EndorsementRequestResponse> responses = new ArrayList<>();
        for (EndorsementRequest request : requests) {
            responses.add(buildResponse(request,
                    announcements.get(request.getProposalAnnouncementId())));
        }
        return responses;
    }

    private EndorsementRequestResponse buildResponse(EndorsementRequest entity,
            ProposalAnnouncement announcement) {
        EndorsementRequestResponse response = new EndorsementRequestResponse();
        response.setId(entity.getId());
        response.setReferenceNumber(entity.getReferenceNumber());
        response.setStatus(entity.getStatus());
        response.setProgramTitle(entity.getProgramTitle());
        response.setProjectTitle(entity.getProjectTitle());
        // Deprecated alias: single title expected by old clients, always the Project Title.
        response.setProposalTitle(entity.getProjectTitle());
        response.setCollege(entity.getCollege());
        response.setDepartment(entity.getDepartment());
        response.setResearchSummary(entity.getResearchSummary());
        response.setNotes(entity.getNotes());
        response.setProposalAnnouncementId(entity.getProposalAnnouncementId());

        if (announcement != null) {
            response.setProposalAnnouncementName(announcement.getName());
            response.setFundingProgram(
                    EndorsementLetterTemplates.normalize(announcement.getFundingProgram()));
            response.setFundingProgramLabel(
                    EndorsementLetterTemplates.labelFor(announcement.getFundingProgram()));
            response.setLetterTemplateAvailable(
                    EndorsementLetterTemplates.isImplemented(announcement.getFundingProgram()));
        } else {
            response.setFundingProgram(EndorsementLetterTemplates.PROGRAM_IFP);
            response.setFundingProgramLabel(EndorsementLetterTemplates.UNSPECIFIED_LABEL);
            response.setLetterTemplateAvailable(false);
        }

        User proponent = entity.getProponent();
        if (proponent != null) {
            response.setProponentId(proponent.getId());
            response.setProponentName(proponent.getName());
            response.setProponentEmail(proponent.getEmail());
        }
        if (entity.getAssignedDean() != null) {
            response.setAssignedDeanId(entity.getAssignedDean().getId());
            response.setAssignedDeanName(entity.getAssignedDean().getName());
        }

        response.setCreatedAt(entity.getCreatedAt());
        response.setDecidedByUserId(entity.getDecidedByUserId());
        response.setDecidedByName(entity.getDecidedByName());
        response.setDecidedByDesignation(entity.getDecidedByDesignation());
        response.setDecidedAt(entity.getDecidedAt());
        response.setEndorsementDate(entity.getEndorsementDate());
        response.setRejectionReason(entity.getRejectionReason());
        response.setLetterDocumentCode(entity.getLetterDocumentCode());
        response.setLetterFileName(entity.getLetterFileName());
        response.setLetterVersion(entity.getLetterVersion());
        response.setHasLetter(entity.hasIssuedLetter());
        response.setHasSignature(entity.getSignatureFilePath() != null
                && !entity.getSignatureFilePath().isBlank());
        response.setProposalId(entity.getProposalId());
        response.setCertificationId(entity.getCertificationId());

        boolean pending = EndorsementRequest.STATUS_PENDING.equals(entity.getStatus());
        response.setCanApprove(pending && response.isLetterTemplateAvailable());
        response.setCanReject(pending);
        return response;
    }
}
