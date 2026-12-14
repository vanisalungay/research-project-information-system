package com.rpis.backend.service;

import com.rpis.backend.dto.ProposalAnnouncementRequest;
import com.rpis.backend.dto.ProposalAnnouncementUpdateRequest;
import com.rpis.backend.model.ActivityLog;
import com.rpis.backend.model.ProposalAnnouncement;
import com.rpis.backend.model.ProposalAnnouncementUpdate;
import com.rpis.backend.model.User;
import com.rpis.backend.repository.ProposalAnnouncementRepository;
import com.rpis.backend.repository.ProposalAnnouncementUpdateRepository;
import com.rpis.backend.repository.ProposalRepository;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.util.AnnouncementStatus;
import com.rpis.backend.util.NotificationTypes;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ProposalAnnouncementService {

    private final ProposalAnnouncementRepository announcementRepository;
    private final ProposalAnnouncementUpdateRepository announcementUpdateRepository;
    private final ProposalRepository proposalRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final PriorityAgendaService priorityAgendaService;
    private final ActivityLogService activityLogService;

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("MMMM d, yyyy");

    // Stored ACTIVE maps to Scheduled/Open/Closed via AnnouncementStatus (mirrors
    // src/utils/announcementStatus.js); only OPEN and CLOSED are update-notification eligible.
    private static final String DISPLAY_SCHEDULED = AnnouncementStatus.DISPLAY_SCHEDULED;
    private static final String DISPLAY_OPEN = AnnouncementStatus.DISPLAY_OPEN;
    private static final String DISPLAY_CLOSED = AnnouncementStatus.DISPLAY_CLOSED;

    public List<ProposalAnnouncement> getAllAnnouncements() {
        List<ProposalAnnouncement> announcements =
                announcementRepository.findAllByOrderByStartDateDescCreatedAtDescIdDesc();

        Set<Long> announcementIdsWithSubmissions = new HashSet<>(
                proposalRepository.findAnnouncementIdsWithSubmittedProposals());

        for (ProposalAnnouncement announcement : announcements) {
            announcement.setHasSubmittedProposals(
                    announcementIdsWithSubmissions.contains(announcement.getId()));
        }

        return announcements;
    }

    public ProposalAnnouncement getAnnouncementById(Long id) {
        return announcementRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Proposal announcement not found: " + id));
    }

    /**
     * Read-only Proponent view of a Call for Proposals. Drafts are never visible to
     * proponents and are reported as not found.
     *
     * @throws NoSuchElementException when the announcement does not exist or is a draft
     */
    public ProposalAnnouncement getAnnouncementForProponents(Long id) {
        ProposalAnnouncement announcement = getAnnouncementById(id);
        if (ProposalAnnouncement.STATUS_DRAFT.equals(announcement.getStatus())) {
            throw new NoSuchElementException("Proposal announcement not found: " + id);
        }
        // Carries recorded change history oldest-first so earlier deadlines stay reviewable.
        announcement.setUpdates(
                announcementUpdateRepository.findByAnnouncementIdOrderByCreatedAtAscIdAsc(id));
        return announcement;
    }

    /**
     * Authoritative gatekeeper check: ACTIVE announcement whose [startDate, endDate]
     * contains today.
     *
     * @throws NoSuchElementException when no announcement is currently active
     */
    public ProposalAnnouncement getActiveAnnouncement() {
        LocalDate today = LocalDate.now();
        return announcementRepository
                .findFirstByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqualOrderByStartDateDesc(
                        ProposalAnnouncement.STATUS_ACTIVE, today, today)
                .orElseThrow(() -> new NoSuchElementException(
                        "Submissions are currently closed. There is no active proposal announcement at this time."));
    }

    public boolean hasActiveAnnouncement() {
        LocalDate today = LocalDate.now();
        return announcementRepository
                .findFirstByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqualOrderByStartDateDesc(
                        ProposalAnnouncement.STATUS_ACTIVE, today, today)
                .isPresent();
    }

    public ProposalAnnouncement getActiveAnnouncementOrNull() {
        LocalDate today = LocalDate.now();
        return announcementRepository
                .findFirstByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqualOrderByStartDateDesc(
                        ProposalAnnouncement.STATUS_ACTIVE, today, today)
                .orElse(null);
    }

    /**
     * Every ACTIVE call with today inside [startDate, endDate], newest window first.
     * Uses the same rule as {@link #getActiveAnnouncementOrNull()}, returned as a list
     * because multiple calls may be open simultaneously.
     */
    public List<ProposalAnnouncement> getOpenAnnouncements() {
        LocalDate today = LocalDate.now();
        return announcementRepository
                .findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqualOrderByStartDateDescIdDesc(
                        ProposalAnnouncement.STATUS_ACTIVE, today, today);
    }

    /**
     * Calls shown by the Create Proposal first step: open now first (newest window
     * first), then scheduled calls by opening date. Only ACTIVE calls count; expired
     * and draft/closed calls are excluded.
     */
    public List<ProposalAnnouncement> getAvailableAnnouncements() {
        LocalDate today = LocalDate.now();
        List<ProposalAnnouncement> published = announcementRepository
                .findByStatusAndEndDateGreaterThanEqualOrderByStartDateAscIdAsc(
                        ProposalAnnouncement.STATUS_ACTIVE, today);

        List<ProposalAnnouncement> open = new ArrayList<>();
        List<ProposalAnnouncement> scheduled = new ArrayList<>();
        for (ProposalAnnouncement announcement : published) {
            if (DISPLAY_OPEN.equals(displayStatus(announcement, today))) {
                open.add(announcement);
            } else if (DISPLAY_SCHEDULED.equals(displayStatus(announcement, today))) {
                scheduled.add(announcement);
            }
        }

        open.sort(Comparator.comparing(ProposalAnnouncement::getStartDate)
                .reversed()
                .thenComparing(ProposalAnnouncement::getId, Comparator.reverseOrder()));
        scheduled.sort(Comparator.comparing(ProposalAnnouncement::getStartDate)
                .thenComparing(ProposalAnnouncement::getId));

        List<ProposalAnnouncement> available = new ArrayList<>(open);
        available.addAll(scheduled);
        return available;
    }

    /**
     * Every ACTIVE call for the Proponent listing: open now (newest first), then
     * scheduled by opening date, then closed with most recently closed first.
     */
    public List<ProposalAnnouncement> getProponentCalls() {
        LocalDate today = LocalDate.now();
        List<ProposalAnnouncement> published =
                announcementRepository.findByStatus(ProposalAnnouncement.STATUS_ACTIVE);

        List<ProposalAnnouncement> open = new ArrayList<>();
        List<ProposalAnnouncement> scheduled = new ArrayList<>();
        List<ProposalAnnouncement> closed = new ArrayList<>();
        for (ProposalAnnouncement announcement : published) {
            String status = displayStatus(announcement, today);
            if (DISPLAY_OPEN.equals(status)) {
                open.add(announcement);
            } else if (DISPLAY_SCHEDULED.equals(status)) {
                scheduled.add(announcement);
            } else if (DISPLAY_CLOSED.equals(status)) {
                closed.add(announcement);
            }
        }

        open.sort(Comparator.comparing(ProposalAnnouncement::getStartDate)
                .reversed()
                .thenComparing(ProposalAnnouncement::getId, Comparator.reverseOrder()));
        scheduled.sort(Comparator.comparing(ProposalAnnouncement::getStartDate)
                .thenComparing(ProposalAnnouncement::getId));
        closed.sort(Comparator.comparing(ProposalAnnouncement::getEndDate)
                .reversed()
                .thenComparing(ProposalAnnouncement::getId, Comparator.reverseOrder()));

        List<ProposalAnnouncement> all = new ArrayList<>(open);
        all.addAll(scheduled);
        all.addAll(closed);
        return all;
    }

    /**
     * The Call for Proposal selected in Create Proposal, which must still be open (same
     * rule as the submission gatekeeper).
     *
     * @throws IllegalArgumentException when the call does not exist
     * @throws IllegalStateException    when the call is not open for submissions
     */
    public ProposalAnnouncement requireOpenAnnouncement(Long id) {
        ProposalAnnouncement announcement = announcementRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Call for Proposal not found: " + id));
        if (!DISPLAY_OPEN.equals(displayStatus(announcement, LocalDate.now()))) {
            throw new IllegalStateException(
                    "The selected Call for Proposal is no longer open for submissions. "
                            + "Please select an open call for proposal.");
        }
        return announcement;
    }

    @Transactional
    public ProposalAnnouncement createAnnouncement(ProposalAnnouncementRequest request) {
        return createAnnouncement(request, null);
    }

    @Transactional
    public ProposalAnnouncement createAnnouncement(ProposalAnnouncementRequest request, Long actorId) {
        validateRequest(request);

        String name = request.getName().trim();
        if (announcementRepository.existsByNameIgnoreCase(name)) {
            throw new IllegalArgumentException(
                    "A proposal announcement named \"" + name + "\" already exists.");
        }

        ProposalAnnouncement announcement = new ProposalAnnouncement();
        announcement.setName(name);
        announcement.setStartDate(request.getStartDate());
        announcement.setEndDate(request.getEndDate());
        // Defaults to ACTIVE when status is omitted.
        String status = (request.getStatus() == null || request.getStatus().trim().isEmpty())
                ? ProposalAnnouncement.STATUS_ACTIVE
                : normalizeStatus(request.getStatus());
        announcement.setStatus(status);

        // Only active master-data agenda keys are persisted; none is allowed.
        announcement.setPriorityAgendas(ProposalAnnouncementCatalog.normalizeProgramKeys(
                request.getPriorityAgendas(), new ArrayList<>(priorityAgendaService.activeAgendaKeys())));
        // Missing reminderIds use defaults; an explicit selection (even empty) is kept.
        announcement.setReminderIds(ProposalAnnouncementCatalog.normalizeReminderIds(
                request.getReminderIds() == null
                        ? ProposalAnnouncementCatalog.defaultReminderIds()
                        : request.getReminderIds()));
        announcement.setAdditionalAnnouncement(
                normalizeAdditionalAnnouncement(request.getAdditionalAnnouncement()));
        announcement.setFundingProgram(normalizeFundingProgram(request.getFundingProgram()));

        ProposalAnnouncement saved = announcementRepository.save(announcement);

        if (ProposalAnnouncement.STATUS_ACTIVE.equals(saved.getStatus())) {
            notifyAllProponents(saved);
            // Published calls record publication so later deadline changes are reviewable.
            recordUpdate(saved, ProposalAnnouncementUpdate.TYPE_PUBLISHED,
                    null, null, null, null, actorId);
        }

        activityLogService.success(ActivityLog.ACTION_CALL_CREATED,
                ActivityLog.MODULE_CALLS_FOR_PROPOSAL, "Created a call for proposal",
                "Call for proposal \"" + saved.getName() + "\" was created with the status "
                        + saved.getStatus() + " and the submission window " + saved.getStartDate()
                        + " to " + saved.getEndDate() + ".");

        return saved;
    }

    @Transactional
    public ProposalAnnouncement updateAnnouncement(Long id, ProposalAnnouncementUpdateRequest request) {
        return updateAnnouncement(id, request, null);
    }

    /**
     * Updates only the submission window, status and funding program (restricted fields
     * are not declared in {@link ProposalAnnouncementUpdateRequest}). actorId attributes
     * the update-history entry; may be {@code null}.
     */
    @Transactional
    public ProposalAnnouncement updateAnnouncement(Long id, ProposalAnnouncementUpdateRequest request, Long actorId) {
        ProposalAnnouncement announcement = getAnnouncementById(id);

        if (request == null) {
            throw new IllegalArgumentException("Request body is required.");
        }

        // Snapshot before edit: update-notification eligibility depends on the status
        // proponents saw before the change and on whether anything significant changed.
        LocalDate today = LocalDate.now();
        String previousStatus = announcement.getStatus();
        String previousDisplayStatus = displayStatus(announcement, today);
        LocalDate previousStartDate = announcement.getStartDate();
        LocalDate previousEndDate = announcement.getEndDate();

        LocalDate newStartDate = request.getStartDate() != null
                ? request.getStartDate()
                : previousStartDate;
        LocalDate newEndDate = request.getEndDate() != null
                ? request.getEndDate()
                : previousEndDate;
        validateWindow(newStartDate, newEndDate);

        String requestedStatus = request.getStatus();
        String newStatus = (requestedStatus == null || requestedStatus.isBlank())
                ? announcement.getStatus()
                : normalizeStatus(requestedStatus);

        // Funding program is editable to fix a wrong call type; it affects only which
        // endorsement letter the call may use.
        announcement.setStartDate(newStartDate);
        announcement.setEndDate(newEndDate);
        announcement.setStatus(newStatus);
        if (request.getFundingProgram() != null && !request.getFundingProgram().isBlank()) {
            announcement.setFundingProgram(normalizeFundingProgram(request.getFundingProgram()));
        }

        ProposalAnnouncement saved = announcementRepository.save(announcement);

        String newDisplayStatus = displayStatus(saved, today);
        boolean deadlineChanged = !Objects.equals(previousEndDate, saved.getEndDate());
        boolean openingChanged = !Objects.equals(previousStartDate, saved.getStartDate());
        boolean statusChanged = !Objects.equals(previousStatus, saved.getStatus());
        boolean significantChange = deadlineChanged || openingChanged || statusChanged;

        // Only published calls record history; draft edits stay hidden until publication.
        boolean wasPublished = !ProposalAnnouncement.STATUS_DRAFT.equals(previousStatus);
        boolean isPublished = !ProposalAnnouncement.STATUS_DRAFT.equals(saved.getStatus());
        boolean publishedNow = !wasPublished && isPublished;
        if (publishedNow || (wasPublished && significantChange)) {
            String updateType = publishedNow
                    ? ProposalAnnouncementUpdate.TYPE_PUBLISHED
                    : classifyUpdate(previousEndDate, saved.getEndDate(), statusChanged);
            recordUpdate(saved, updateType, previousStatus, previousStartDate, previousEndDate,
                    null, actorId);
        }

        // Notify only on transition into ACTIVE to avoid duplicate notifications.
        if (ProposalAnnouncement.STATUS_ACTIVE.equals(newStatus)
                && !ProposalAnnouncement.STATUS_ACTIVE.equals(previousStatus)) {
            notifyAllProponents(saved);
        }

        // Notify Open/Closed calls on significant change, and Scheduled calls that just
        // opened. Runs after save in the same transaction so rollbacks notify no one.
        boolean scheduledToOpen = DISPLAY_SCHEDULED.equals(previousDisplayStatus)
                && DISPLAY_OPEN.equals(newDisplayStatus);
        if ((isOpenOrClosed(previousDisplayStatus) && significantChange) || scheduledToOpen) {
            notifyProponentsOfUpdate(saved, previousDisplayStatus, newDisplayStatus,
                    previousEndDate, saved.getEndDate());
        }

        boolean closedNow = DISPLAY_CLOSED.equals(newDisplayStatus);
        activityLogService.success(
                closedNow ? ActivityLog.ACTION_CALL_CLOSED : ActivityLog.ACTION_CALL_UPDATED,
                ActivityLog.MODULE_CALLS_FOR_PROPOSAL,
                closedNow ? "Closed a call for proposal" : "Updated a call for proposal",
                "Call for proposal \"" + saved.getName() + "\" changed from " + previousDisplayStatus
                        + " to " + newDisplayStatus + " (submission window " + saved.getStartDate()
                        + " to " + saved.getEndDate() + ").");

        return saved;
    }

    @Transactional
    public ProposalAnnouncement activateAnnouncement(Long id) {
        return activateAnnouncement(id, null);
    }

    @Transactional
    public ProposalAnnouncement activateAnnouncement(Long id, Long actorId) {
        ProposalAnnouncement announcement = getAnnouncementById(id);

        if (ProposalAnnouncement.STATUS_ACTIVE.equals(announcement.getStatus())) {
            throw new IllegalArgumentException(
                    "Proposal announcement \"" + announcement.getName() + "\" is already active.");
        }

        if (announcement.getEndDate().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException(
                    "Cannot activate an expired announcement. The end date has already passed.");
        }

        String previousStatus = announcement.getStatus();
        announcement.setStatus(ProposalAnnouncement.STATUS_ACTIVE);
        ProposalAnnouncement saved = announcementRepository.save(announcement);

        recordUpdate(saved, ProposalAnnouncementUpdate.TYPE_PUBLISHED,
                previousStatus, saved.getStartDate(), saved.getEndDate(), null, actorId);

        notifyAllProponents(saved);
        activityLogService.success(ActivityLog.ACTION_CALL_OPENED,
                ActivityLog.MODULE_CALLS_FOR_PROPOSAL, "Opened a call for proposal",
                "Call for proposal \"" + saved.getName() + "\" was opened for submissions (window "
                        + saved.getStartDate() + " to " + saved.getEndDate() + ").");
        return saved;
    }

    @Transactional
    public void deleteAnnouncement(Long id) {
        ProposalAnnouncement announcement = getAnnouncementById(id);

        if (ProposalAnnouncement.STATUS_ACTIVE.equals(announcement.getStatus())) {
            throw new IllegalArgumentException(
                    "Active proposal announcements cannot be deleted. Close the announcement first.");
        }

        if (hasSubmittedProposals(id)) {
            throw new IllegalArgumentException(
                    "This proposal announcement cannot be deleted because one or more proponents have already submitted proposals under it.");
        }

        String deletedName = announcement.getName();
        String deletedPeriod = announcement.getStartDate() + " to " + announcement.getEndDate();
        announcementRepository.delete(announcement);
        activityLogService.success(ActivityLog.ACTION_CALL_DELETED,
                ActivityLog.MODULE_CALLS_FOR_PROPOSAL,
                "Deleted a call for proposal, " + deletedName,
                "\"" + deletedName + "\" (" + deletedPeriod + ") was deleted.");
    }

    private boolean hasSubmittedProposals(Long announcementId) {
        return proposalRepository.findAnnouncementIdsWithSubmittedProposals().contains(announcementId);
    }

    private void validateRequest(ProposalAnnouncementRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Request body is required.");
        }
        if (request.getName() == null || request.getName().trim().isEmpty()) {
            throw new IllegalArgumentException("Announcement name is required.");
        }
        if (request.getStartDate() == null || request.getEndDate() == null) {
            throw new IllegalArgumentException("Start date and end date are required.");
        }
        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new IllegalArgumentException("End date cannot be earlier than the start date.");
        }
    }

    private void validateWindow(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("Start date and end date are required.");
        }
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("End date cannot be earlier than the start date.");
        }
    }

    /**
     * Missing/blank defaults to IFP. Only a plain program key is accepted; whether a
     * program has an official letter is checked at endorsement time
     * ({@link EndorsementLetterTemplates}), not at call creation.
     */
    private String normalizeFundingProgram(String fundingProgram) {
        if (fundingProgram == null || fundingProgram.isBlank()) {
            return ProposalAnnouncement.FUNDING_PROGRAM_IFP;
        }
        String key = fundingProgram.trim().toUpperCase(java.util.Locale.ROOT);
        if (!key.matches("[A-Z0-9_]{2,40}")) {
            throw new IllegalArgumentException(
                    "The funding program must be a plain program key (letters, digits and "
                            + "underscores, for example IFP).");
        }
        return key;
    }

    private String normalizeStatus(String status) {
        if (status == null || status.trim().isEmpty()) {
            return ProposalAnnouncement.STATUS_DRAFT;
        }
        String normalized = status.trim().toUpperCase();
        if (!ProposalAnnouncement.STATUS_DRAFT.equals(normalized)
                && !ProposalAnnouncement.STATUS_ACTIVE.equals(normalized)
                && !ProposalAnnouncement.STATUS_CLOSED.equals(normalized)) {
            throw new IllegalArgumentException(
                    "Invalid announcement status: " + status + ". Allowed values are DRAFT, ACTIVE, CLOSED.");
        }
        return normalized;
    }

    private String normalizeAdditionalAnnouncement(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String displayStatus(ProposalAnnouncement announcement, LocalDate today) {
        return AnnouncementStatus.displayStatus(announcement, today);
    }

    private static boolean isOpenOrClosed(String displayStatus) {
        return AnnouncementStatus.isOpenOrClosed(displayStatus);
    }

    private void notifyAllProponents(ProposalAnnouncement announcement) {
        String title = "New Proposal Announcement Open";
        String message = String.format(
                "The proposal announcement \"%s\" is now accepting new proposal submissions from %s to %s. Please submit your proposal before the deadline.",
                announcement.getName(),
                announcement.getStartDate().format(DATE_FORMAT),
                announcement.getEndDate().format(DATE_FORMAT));

        fanOutToProponents(announcement, title, message);
    }

    private void notifyProponentsOfUpdate(ProposalAnnouncement announcement,
            String previousDisplayStatus, String newDisplayStatus,
            LocalDate previousEndDate, LocalDate newEndDate) {
        boolean deadlineChanged = !Objects.equals(previousEndDate, newEndDate);
        boolean extended = previousEndDate != null && newEndDate != null
                && newEndDate.isAfter(previousEndDate);

        String title;
        String message;
        if (DISPLAY_SCHEDULED.equals(previousDisplayStatus) && DISPLAY_OPEN.equals(newDisplayStatus)) {
            title = "Call for Proposal Now Open";
            message = String.format(
                    "The Call for Proposals \"%s\" is now open for submissions. Please submit your proposal before %s.",
                    announcement.getName(),
                    newEndDate != null ? newEndDate.format(DATE_FORMAT) : "the deadline");
        } else if (DISPLAY_OPEN.equals(previousDisplayStatus)
                && DISPLAY_CLOSED.equals(newDisplayStatus)) {
            title = "Call for Proposals Closed";
            message = String.format(
                    "The Call for Proposals \"%s\" has been closed. Please review the updated announcement details.",
                    announcement.getName());
        } else if (extended) {
            title = "Call for Proposal Deadline Extended";
            message = String.format(
                    "The deadline for \"%s\" has been extended from %s to %s. View the call details for the updated submission period.",
                    announcement.getName(),
                    previousEndDate.format(DATE_FORMAT),
                    newEndDate.format(DATE_FORMAT));
        } else if (deadlineChanged) {
            title = "Submission Deadline Updated";
            message = String.format(
                    "The submission deadline for \"%s\" has been updated. Please review the latest deadline.",
                    announcement.getName());
        } else {
            title = "Call for Proposals Updated";
            message = String.format(
                    "The Call for Proposals \"%s\" has been updated. Please review the latest announcement details and submission deadline.",
                    announcement.getName());
        }

        fanOutToProponents(announcement, title, message);
    }

    private void fanOutToProponents(ProposalAnnouncement announcement, String title, String message) {
        List<User> proponents = userRepository
                .findByAssignedRoleAndStatusOrderByNameAsc("PROPONENT", "APPROVED");

        // proposalId is null: announcement is carried by proposalAnnouncementId.
        notificationService.notifyUsers(proponents, message, title,
                NotificationTypes.PROPOSAL_ANNOUNCEMENT, null, announcement.getId(), null,
                "PROPONENT");
    }

    private void recordUpdate(ProposalAnnouncement announcement, String updateType,
            String previousStatus, LocalDate previousStartDate, LocalDate previousEndDate,
            String explanation, Long actorId) {
        ProposalAnnouncementUpdate update = new ProposalAnnouncementUpdate();
        update.setAnnouncement(announcement);
        update.setUpdateType(updateType);
        update.setPreviousStatus(previousStatus);
        update.setPreviousStartDate(previousStartDate);
        update.setPreviousEndDate(previousEndDate);
        update.setNewStatus(announcement.getStatus());
        update.setNewStartDate(announcement.getStartDate());
        update.setNewEndDate(announcement.getEndDate());
        update.setEffectiveDate(LocalDate.now());
        update.setExplanation(normalizeExplanation(explanation));
        applyActor(update, actorId);
        announcementUpdateRepository.save(update);
    }

    private static String classifyUpdate(LocalDate previousEndDate, LocalDate newEndDate,
            boolean statusChanged) {
        if (previousEndDate != null && newEndDate != null && newEndDate.isAfter(previousEndDate)) {
            return ProposalAnnouncementUpdate.TYPE_DEADLINE_EXTENDED;
        }
        if (!Objects.equals(previousEndDate, newEndDate)) {
            return ProposalAnnouncementUpdate.TYPE_DEADLINE_CHANGED;
        }
        if (statusChanged) {
            return ProposalAnnouncementUpdate.TYPE_STATUS_CHANGED;
        }
        return ProposalAnnouncementUpdate.TYPE_DETAILS_UPDATED;
    }

    // Name/role are captured at write time so history survives account rename/removal.
    private void applyActor(ProposalAnnouncementUpdate update, Long actorId) {
        if (actorId == null) {
            return;
        }
        userRepository.findById(actorId).ifPresent(actor -> {
            update.setActorId(actor.getId());
            update.setActorName(actor.getName());
            update.setActorRole(actor.getRole());
        });
    }

    private String normalizeExplanation(String explanation) {
        if (explanation == null) {
            return null;
        }
        String trimmed = explanation.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
