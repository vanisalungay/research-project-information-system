package com.rpis.backend.service;

import com.rpis.backend.dto.DeanAccountRequest;
import com.rpis.backend.dto.DeanAssignmentResponse;
import com.rpis.backend.dto.DeanReplacementCreateRequest;
import com.rpis.backend.dto.DeanReplacementRequest;
import com.rpis.backend.model.ActivityLog;
import com.rpis.backend.model.DeanAssignment;
import com.rpis.backend.model.EndorsementRequest;
import com.rpis.backend.model.EndorsementRequestEvent;
import com.rpis.backend.model.User;
import com.rpis.backend.model.UserRoles;
import com.rpis.backend.repository.DeanAssignmentRepository;
import com.rpis.backend.repository.EndorsementRequestEventRepository;
import com.rpis.backend.repository.EndorsementRequestRepository;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.util.EmailNormalizer;
import com.rpis.backend.util.NotificationTypes;
import com.rpis.backend.util.PersonNameFormatter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Administrative management of the Dean / Department Chair role.
 *
 * <p>The Dean is an ordinary RPIS account with the Dean role, never a second account
 * system: an existing account is promoted without duplication or one new account is
 * created. Only an RPS_ADMIN reaches these operations (enforced by SecurityConfig and
 * re-checked here), and only the DEAN role can be granted, so the endpoint cannot hand
 * out staff or administrator privileges. Assignments, revocations and scope changes are
 * audited with the responsible administrator.
 */
@Service
@RequiredArgsConstructor
public class DeanAccountService {

    /** The Dean / Department Chair role identifier ({@link UserRoles#DEAN}). */
    public static final String ROLE_DEAN = UserRoles.DEAN;

    private static final String STATUS_APPROVED = "APPROVED";
    private static final String STATUS_INACTIVE = "INACTIVE";
    private static final Set<String> ALLOWED_STATUSES = Set.of(STATUS_APPROVED, STATUS_INACTIVE);

    /**
     * A provisioned Dean account, whether an existing account was reused, and the one-time
     * temporary password (null when reused, since that account keeps its password).
     */
    public record ProvisionedDean(User user, boolean reused, String email,
            String temporaryPassword, boolean emailAdjusted) {
    }

    private final UserRepository userRepository;
    private final EndorsementRequestEventRepository eventRepository;
    private final DeanAssignmentRepository deanAssignmentRepository;
    private final EndorsementRequestRepository endorsementRequestRepository;
    private final PasswordService passwordService;
    private final ActivityLogService activityLogService;
    private final NotificationService notificationService;

    /**
     * Fills read-only {@code deanStatus} from the appointment table (the only source of
     * truth): active appointment -> ACTIVE; closed appointment or lingering Dean role ->
     * REVOKED with a "Dean (Revoked)" role and no invented Proponent role; no appointment ->
     * no Dean status. Writes nothing to the account.
     */
    public void attachDeanStatuses(List<User> users) {
        if (users == null || users.isEmpty()) {
            return;
        }
        Set<Long> active = new HashSet<>();
        Set<Long> history = new HashSet<>();
        for (DeanAssignment assignment : deanAssignmentRepository.findAllByOrderByDateAssignedDesc()) {
            if (assignment.getUserId() == null) {
                continue;
            }
            history.add(assignment.getUserId());
            if (DeanAssignment.STATUS_ACTIVE.equalsIgnoreCase(assignment.getStatus())) {
                active.add(assignment.getUserId());
            }
        }
        for (User user : users) {
            if (user == null || user.getId() == null) {
                continue;
            }
            if (active.contains(user.getId())) {
                user.setDeanStatus(DeanAssignment.STATUS_ACTIVE);
                continue;
            }
            if (history.contains(user.getId()) || user.hasRole(ROLE_DEAN)) {
                user.setDeanStatus(DeanAssignment.STATUS_REVOKED);
                if (!user.hasRole(ROLE_DEAN)) {
                    user.setRevokedRoles(new ArrayList<>(List.of(ROLE_DEAN)));
                }
            }
        }
    }

    /** Every Dean account by name (role read from the assignment table and primary column). */
    public List<User> listDeans() {
        return userRepository.findByAssignedRoleOrderByNameAsc(ROLE_DEAN);
    }

    /** Dean appointment history; {@code filter} is {@code ACTIVE} (default), {@code REVOKED} or {@code ALL}. */
    public List<DeanAssignmentResponse> listAssignments(String filter) {
        String normalized = filter == null ? DeanAssignment.STATUS_ACTIVE
                : filter.trim().toUpperCase(Locale.ROOT);
        List<DeanAssignment> rows;
        if (normalized.isEmpty() || "ALL".equals(normalized)) {
            rows = deanAssignmentRepository.findAllByOrderByDateAssignedDesc();
        } else if (DeanAssignment.STATUS_REVOKED.equals(normalized)) {
            rows = deanAssignmentRepository.findByStatusOrderByDateAssignedDesc(DeanAssignment.STATUS_REVOKED);
        } else {
            rows = deanAssignmentRepository.findByStatusOrderByDateAssignedDesc(DeanAssignment.STATUS_ACTIVE);
        }
        // The account supplies current name/address so both screens match after a rename;
        // the assignment snapshot is the fallback when the account cannot be found.
        Map<Long, User> accounts = new HashMap<>();
        List<Long> userIds = rows.stream()
                .map(DeanAssignment::getUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (!userIds.isEmpty()) {
            for (User user : userRepository.findAllById(userIds)) {
                accounts.put(user.getId(), user);
            }
        }
        return rows.stream()
                .map(row -> DeanAssignmentResponse.of(row, accounts.get(row.getUserId())))
                .toList();
    }

    /**
     * Accounts free to be appointed Dean of a college: approved accounts with the
     * {@link UserRoles#DEAN} role and no active appointment, excluding office roles and the
     * outgoing Dean of the unit.
     */
    public List<User> listCandidates(String college) {
        Set<Long> currentDeans = new HashSet<>();
        for (DeanAssignment assignment : activeAssignmentsForCollege(blankToNull(college))) {
            currentDeans.add(assignment.getUserId());
        }
        List<User> candidates = new ArrayList<>();
        for (User user : userRepository.findAll()) {
            if (currentDeans.contains(user.getId())) {
                continue;
            }
            if (isEligibleReplacement(user)) {
                // The password is WRITE_ONLY, so leave it untouched: clearing it on a managed
                // entity would only dirty the row.
                candidates.add(user);
            }
        }
        candidates.sort(Comparator.comparing(User::getName, String.CASE_INSENSITIVE_ORDER));
        return candidates;
    }

    /** Shared eligibility rule (candidates and direct API calls): approved, holds DEAN role, no active appointment. */
    private boolean isEligibleReplacement(User user) {
        return STATUS_APPROVED.equalsIgnoreCase(user.getStatus())
                && user.hasRole(ROLE_DEAN)
                && !hasActiveAssignment(user.getId());
    }

    /**
     * Replaces the sitting Dean of a college (or the institution-wide fallback) in one
     * transaction, so the college never has two active Deans or none: active appointments
     * (college and incoming Dean's) are closed as REVOKED with date and actor, outgoing
     * Deans with no remaining appointment lose only the DEAN role, and the incoming Dean
     * gets the role/scope and an ACTIVE appointment. Accounts, records and history remain.
     */
    @Transactional
    public DeanAssignmentResponse replaceDean(DeanReplacementRequest request, Long actorId,
            String actorRole) {
        requireAdministrator(actorRole);
        User actor = requireAccount(actorId);

        if (request == null || request.getAssignmentId() == null) {
            throw new IllegalArgumentException(
                    "Open the replacement from the Dean appointment being replaced.");
        }
        if (request.getUserId() == null) {
            throw new IllegalArgumentException("Select the account that will be the new Dean.");
        }
        DeanAssignment outgoingAssignment = deanAssignmentRepository.findById(request.getAssignmentId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "That Dean appointment no longer exists."));
        if (!DeanAssignment.STATUS_ACTIVE.equalsIgnoreCase(outgoingAssignment.getStatus())) {
            throw new IllegalArgumentException(
                    "Only an active Dean appointment can be replaced.");
        }
        // College and designation come from the stored appointment, never the browser.
        String college = blankToNull(outgoingAssignment.getAssignedCollege());
        String designation = blankToNull(outgoingAssignment.getDesignation());

        User replacement = requireAccount(request.getUserId());

        Long currentDeanId = outgoingAssignment.getUserId();
        if (currentDeanId != null && currentDeanId.equals(replacement.getId())) {
            throw new IllegalArgumentException(
                    "The replacement must be a different person from the current Dean.");
        }
        // Authoritative check for direct API calls; nothing is written before it passes.
        if (!isEligibleReplacement(replacement)) {
            throw new IllegalArgumentException(
                    "The selected account is not an eligible Dean. Choose an active account with the Dean role that does not already hold another assignment.");
        }

        // Shared with create-and-replace so the succession has one implementation.
        DeanAssignment savedAssignment = appointDean(actor, replacement, college, designation);
        return DeanAssignmentResponse.of(savedAssignment, replacement);
    }

    /**
     * Creates the incoming Dean and completes the replacement in the caller's transaction
     * (Create Dean Account in the Replace Dean workflow), so a failure cannot leave two
     * active Deans or none. The college is the appointment's college; a different college
     * in the request is refused before any write.
     */
    @Transactional
    public ProvisionedDean createReplacementDean(DeanReplacementCreateRequest request,
            Long actorId, String actorRole) {
        requireAdministrator(actorRole);
        User actor = requireAccount(actorId);

        if (request == null || request.getAssignmentId() == null) {
            throw new IllegalArgumentException(
                    "Open the replacement from the Dean appointment being replaced.");
        }
        DeanAssignment outgoingAssignment = deanAssignmentRepository.findById(request.getAssignmentId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "That Dean appointment no longer exists."));
        if (!DeanAssignment.STATUS_ACTIVE.equalsIgnoreCase(outgoingAssignment.getStatus())) {
            throw new IllegalArgumentException(
                    "Only an active Dean appointment can be replaced.");
        }
        // College comes from the appointment; a browser-sent college must agree with it.
        String college = blankToNull(outgoingAssignment.getAssignedCollege());
        String requestedCollege = blankToNull(request.getAssignedCollege());
        if (requestedCollege != null && !sameCollege(requestedCollege, college)) {
            throw new IllegalArgumentException(
                    "The replacement Dean must be appointed to the same college as the sitting Dean.");
        }
        String designation = blankToNull(request.getDesignation());
        if (designation == null) {
            designation = blankToNull(outgoingAssignment.getDesignation());
        }

        String name = blankToNull(request.getName());
        if (name == null) {
            throw new IllegalArgumentException("The new Dean's full name is required.");
        }
        name = PersonNameFormatter.format(name);

        // Reuse an existing account (typically the Proponent): add the Dean role, leave
        // its address and password untouched.
        String baseEmail = InstitutionalCredentialsService.emailFor(name);
        User existing = reusableAccountFor(name, baseEmail);
        User incoming;
        boolean reused = existing != null;
        String email;
        String temporaryPassword = null;
        if (reused) {
            incoming = existing;
            incoming.assignRole(ROLE_DEAN);
            email = incoming.getEmail();
        } else {
            email = baseEmail;
            temporaryPassword = InstitutionalCredentialsService.temporaryPasswordFor(name);
            DeanAccountRequest accountRequest = new DeanAccountRequest();
            accountRequest.setName(name);
            accountRequest.setEmail(email);
            accountRequest.setPassword(temporaryPassword);
            accountRequest.setDesignation(designation);
            accountRequest.setAssignedCollege(college);
            // Not yet persisted; appointDean saves it and opens the appointment together.
            incoming = createAccount(accountRequest);
        }

        appointDean(actor, incoming, college, designation);
        return new ProvisionedDean(incoming, reused, email, temporaryPassword, false);
    }

    /**
     * Applies a change of leadership: closes active appointments of the college and the
     * incoming Dean, demotes outgoing Deans with no appointment left (only the Dean role),
     * and opens the incoming Dean's ACTIVE appointment. Accounts and history are kept.
     */
    private DeanAssignment appointDean(User actor, User incoming, String college,
            String designation) {
        LocalDateTime now = LocalDateTime.now();

        // 1. Close the sitting Dean's and the incoming Dean's active appointments.
        List<DeanAssignment> toClose = new ArrayList<>(activeAssignmentsForCollege(college));
        if (incoming.getId() != null) {
            toClose.addAll(activeAssignmentsForUser(incoming.getId()));
        }
        Set<Long> outgoingIds = new LinkedHashSet<>();
        for (DeanAssignment assignment : toClose) {
            assignment.setStatus(DeanAssignment.STATUS_REVOKED);
            assignment.setDateRevoked(now);
            assignment.setRevokedBy(actor.getId());
            assignment.setRevokedByName(actor.getName());
            deanAssignmentRepository.save(assignment);
            outgoingIds.add(assignment.getUserId());
        }
        // The partial unique index ux_dean_assignments_active_college allows only one
        // ACTIVE row per college (including the institution-wide '' key). Hibernate flushes
        // INSERTs before UPDATEs, so the new ACTIVE appointment below would be inserted
        // while the outgoing row still looks ACTIVE and the index would reject it. Flush
        // the closes first; they are still part of this transaction and roll back with it.
        deanAssignmentRepository.flush();

        // 2. Activate the incoming Dean and open its appointment; an existing account keeps
        //    its primary and other roles, with the Dean role added.
        incoming.assignRole(ROLE_DEAN);
        incoming.setAssignedCollege(college);
        incoming.setDesignation(designation);
        User savedIncoming = userRepository.save(incoming);

        DeanAssignment active = new DeanAssignment();
        active.setUserId(savedIncoming.getId());
        active.setDeanName(savedIncoming.getName());
        active.setDeanEmail(savedIncoming.getEmail());
        active.setAssignedCollege(college);
        active.setDesignation(designation);
        active.setStatus(DeanAssignment.STATUS_ACTIVE);
        active.setDateAssigned(now);
        active.setCreatedBy(actor.getId());
        active.setCreatedByName(actor.getName());
        DeanAssignment savedAssignment = deanAssignmentRepository.save(active);

        // 3. Transfer pending endorsement requests before the outgoing role is removed, in
        //    this transaction, so failure rolls the whole succession back.
        int transferredRequests = transferPendingEndorsements(outgoingIds, savedIncoming);

        // 4. Demote outgoing Deans with no active appointment; only the Dean role/scope go.
        List<User> demoted = new ArrayList<>();
        for (Long outgoingId : outgoingIds) {
            if (incoming.getId() != null && incoming.getId().equals(outgoingId)) {
                continue;
            }
            if (hasActiveAssignment(outgoingId)) {
                continue;
            }
            User outgoing = userRepository.findById(outgoingId).orElse(null);
            if (outgoing == null || !outgoing.hasRole(ROLE_DEAN)) {
                continue;
            }
            demoteFromDean(outgoing);
            userRepository.save(outgoing);
            demoted.add(outgoing);
            audit(actor, EndorsementRequestEvent.TYPE_DEAN_ROLE_REVOKED,
                    "Dean role revoked from " + outgoing.getName() + " (" + outgoing.getEmail()
                            + ") when " + incoming.getName() + " was appointed"
                            + (college == null ? " for the institution." : " for " + college + ".")
                            + " Pending endorsement requests transferred: " + transferredRequests + ".");
        }

        activityLogService.success(ActivityLog.ACTION_DEAN_REPLACED,
                ActivityLog.MODULE_DEAN_ROLE_MANAGEMENT,
                "Replaced the Dean of " + (college == null ? "the institution" : college),
                "Dean role assigned to " + savedIncoming.getName() + " ("
                        + savedIncoming.getEmail() + ")" + scopeNote(savedIncoming)
                        + " after a change of leadership. Pending endorsement requests transferred: "
                        + transferredRequests + ".");
        audit(actor, EndorsementRequestEvent.TYPE_DEAN_ROLE_REPLACED,
                "Dean of " + (college == null ? "the institution (no college assigned)" : college)
                        + " replaced: " + savedIncoming.getName() + " now holds the appointment as "
                        + (designation == null ? "Dean" : designation) + ". "
                        + "Pending endorsement requests transferred to the new Dean: "
                        + transferredRequests + ".");
        String appointmentMessage = "You have been appointed as Dean"
                + scopeNote(savedIncoming) + ".";
        if (transferredRequests > 0) {
            appointmentMessage += " " + transferredRequests
                    + (transferredRequests == 1
                            ? " pending endorsement request was transferred to you."
                            : " pending endorsement requests were transferred to you.");
        }
        notifyDeanAssignment(savedIncoming, "Dean Role Assigned", appointmentMessage);
        for (User outgoing : demoted) {
            notifyDeanAssignment(outgoing, "Dean Role Revoked",
                    "Your Dean role has been revoked following a change of leadership. "
                            + "Any other role on your account is unchanged.");
        }
        return savedAssignment;
    }

    /**
     * Creates a Dean account, or assigns the Dean role (and scope) to an existing account.
     * An address belonging to the same person is reused rather than duplicated or given a
     * numbered variant; its password is never touched.
     */
    @Transactional
    public ProvisionedDean save(DeanAccountRequest request, Long actorId, String actorRole) {
        requireAdministrator(actorRole);
        User actor = requireAccount(actorId);

        User dean;
        boolean created = false;
        boolean reused = false;
        String email;
        String temporaryPassword = null;
        if (request.getUserId() != null) {
            dean = requireAccount(request.getUserId());
            dean.assignRole(ROLE_DEAN);
            // Name edits use the one RPIS format; the institutional address is not
            // re-derived, so the account keeps the address it was created with.
            if (request.getName() != null && !request.getName().isBlank()) {
                dean.setName(PersonNameFormatter.format(request.getName()));
            }
            reused = true;
            email = dean.getEmail();
        } else {
            String name = blankToNull(request.getName());
            if (name == null) {
                throw new IllegalArgumentException("The Dean's full name is required.");
            }
            name = PersonNameFormatter.format(name);
            String baseEmail = InstitutionalCredentialsService.emailFor(name);
            User existing = reusableAccountFor(name, baseEmail);
            if (existing != null) {
                // Reuse as-is: name, address and password are not rewritten by promotion.
                dean = existing;
                dean.assignRole(ROLE_DEAN);
                reused = true;
                email = dean.getEmail();
            } else {
                request.setName(name);
                request.setEmail(baseEmail);
                request.setPassword(InstitutionalCredentialsService.temporaryPasswordFor(name));
                temporaryPassword = request.getPassword();
                dean = createAccount(request);
                created = true;
                email = baseEmail;
            }
        }

        String previousCollege = dean.getAssignedCollege();
        String previousDesignation = dean.getDesignation();

        if (request.getDesignation() != null) {
            dean.setDesignation(blankToNull(request.getDesignation()));
        }
        if (request.getAssignedCollege() != null) {
            dean.setAssignedCollege(blankToNull(request.getAssignedCollege()));
        }
        if (request.getStatus() != null) {
            String status = request.getStatus().trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_STATUSES.contains(status)) {
                throw new IllegalArgumentException(
                        "The account status must be APPROVED (active) or INACTIVE (deactivated).");
            }
            dean.setStatus(status);
        }

        User saved = userRepository.save(dean);

        // Sync appointment history; a second active Dean is refused here (use replace()).
        syncActiveAssignment(saved, actor);

        activityLogService.success(
                ActivityLog.ACTION_DEAN_ASSIGNED,
                ActivityLog.MODULE_DEAN_ROLE_MANAGEMENT,
                created
                        ? "Created a Dean account"
                                + (saved.getAssignedCollege() == null
                                        ? " (institution-wide)"
                                        : " for " + saved.getAssignedCollege())
                        : "Assigned the Dean role to " + saved.getName(),
                (created ? "Dean account created for " : "Dean role assigned to existing account ")
                        + saved.getName() + " (" + saved.getEmail() + ")" + scopeNote(saved) + ".");

        audit(actor, EndorsementRequestEvent.TYPE_DEAN_ROLE_ASSIGNED,
                (created ? "Dean account created for " : "Dean role assigned to existing account ")
                        + saved.getName() + " (" + saved.getEmail() + ")" + scopeNote(saved) + ".");
        notifyDeanAssignment(saved, "Dean Role Assigned",
                "Your account now holds the Dean role" + scopeNote(saved) + ".");
        if (!Objects.equals(previousCollege, saved.getAssignedCollege())
                || !Objects.equals(previousDesignation, saved.getDesignation())) {
            audit(actor, EndorsementRequestEvent.TYPE_DEAN_SCOPE_CHANGED,
                    "Organizational assignment of " + saved.getName() + " changed from "
                            + describe(previousDesignation, previousCollege) + " to "
                            + describe(saved.getDesignation(), saved.getAssignedCollege()) + ".");
        }
        return new ProvisionedDean(saved, reused, email, temporaryPassword, false);
    }

    /**
     * Revokes the Dean role, preserving every other role and keeping the account and its
     * closed appointment as history. A college's sitting Dean cannot be revoked alone (they
     * own pending endorsement requests) and requires Replace Dean; only an institution-wide
     * Dean, or a college with another sitting Dean, can be revoked directly.
     */
    @Transactional
    public User revoke(Long userId, Long actorId, String actorRole) {
        requireAdministrator(actorRole);
        User actor = requireAccount(actorId);
        User dean = requireAccount(userId);
        if (!dean.hasRole(ROLE_DEAN)) {
            throw new IllegalArgumentException("That account does not hold the Dean role.");
        }
        if (!hasActiveAssignment(userId)) {
            throw new IllegalArgumentException(
                    "That account has no active Dean appointment to revoke.");
        }
        String college = blankToNull(dean.getAssignedCollege());
        if (college != null && !hasOtherActiveDeanForCollege(college, userId)) {
            throw new IllegalArgumentException(
                    "This Dean cannot be revoked yet. Please assign a replacement Dean to this "
                            + "college or department first to ensure that pending endorsement "
                            + "requests and responsibilities are properly transferred.");
        }
        String previous = college;
        demoteFromDean(dean);
        User saved = userRepository.save(dean);
        revokeActiveAssignments(saved.getId(), actor);
        activityLogService.success(ActivityLog.ACTION_DEAN_REVOKED,
                ActivityLog.MODULE_DEAN_ROLE_MANAGEMENT,
                "Revoked the Dean role from " + saved.getName(),
                "The Dean role was revoked from " + saved.getName() + " (" + saved.getEmail()
                        + "); the active Dean role was removed and other roles are unchanged.");

        audit(actor, EndorsementRequestEvent.TYPE_DEAN_ROLE_REVOKED,
                "Dean role revoked from " + saved.getName() + " (" + saved.getEmail() + ")"
                        + (previous == null || previous.isBlank() ? "" : "; former scope: " + previous)
                        + ". The active Dean role was removed; other roles are unchanged.");
        notifyDeanAssignment(saved, "Dean Role Revoked",
                "Your Dean role has been revoked. Any other role on your account is unchanged.");
        return saved;
    }

    /**
     * Syncs the account's ACTIVE appointment after a create or scope update; refuses a
     * second active Dean for a college (use {@link #replaceDean}) and closes a deactivated
     * account's appointment.
     */
    private void syncActiveAssignment(User dean, User actor) {
        if (!STATUS_APPROVED.equalsIgnoreCase(dean.getStatus())) {
            revokeActiveAssignments(dean.getId(), actor);
            return;
        }

        String college = dean.getAssignedCollege();
        for (DeanAssignment other : activeAssignmentsForCollege(college)) {
            if (!other.getUserId().equals(dean.getId())) {
                throw new IllegalArgumentException(
                        "That college already has an active Dean. Use Manage Dean to replace them.");
            }
        }

        DeanAssignment mine = activeAssignmentForUser(dean.getId());
        if (mine == null) {
            mine = new DeanAssignment();
            mine.setUserId(dean.getId());
            mine.setStatus(DeanAssignment.STATUS_ACTIVE);
            mine.setDateAssigned(LocalDateTime.now());
            mine.setCreatedBy(actor != null ? actor.getId() : null);
            mine.setCreatedByName(actor != null ? actor.getName() : "System");
        }
        mine.setDeanName(dean.getName());
        mine.setDeanEmail(dean.getEmail());
        mine.setAssignedCollege(college);
        mine.setDesignation(dean.getDesignation());
        deanAssignmentRepository.save(mine);
    }

    /**
     * Reassigns PENDING endorsement requests from outgoing Deans to the incoming Dean,
     * changing only the owning reference so status, submission, history and proposal link
     * stay intact.
     *
     * @return how many requests were transferred
     */
    private int transferPendingEndorsements(Set<Long> outgoingIds, User incoming) {
        if (incoming == null || incoming.getId() == null) {
            return 0;
        }
        int transferred = 0;
        for (Long outgoingId : outgoingIds) {
            if (outgoingId == null || outgoingId.equals(incoming.getId())) {
                continue;
            }
            for (EndorsementRequest request : endorsementRequestRepository
                    .findByAssignedDeanIdAndStatus(outgoingId, EndorsementRequest.STATUS_PENDING)) {
                request.setAssignedDean(incoming);
                endorsementRequestRepository.save(request);
                transferred++;
            }
        }
        return transferred;
    }

    private boolean hasOtherActiveDeanForCollege(String college, Long userId) {
        for (DeanAssignment assignment : activeAssignmentsForCollege(college)) {
            if (!userId.equals(assignment.getUserId())) {
                return true;
            }
        }
        return false;
    }

    /** Closes every ACTIVE appointment of an account, keeping each row as history. */
    private void revokeActiveAssignments(Long userId, User actor) {
        for (DeanAssignment assignment : activeAssignmentsForUser(userId)) {
            assignment.setStatus(DeanAssignment.STATUS_REVOKED);
            assignment.setDateRevoked(LocalDateTime.now());
            if (actor != null) {
                assignment.setRevokedBy(actor.getId());
                assignment.setRevokedByName(actor.getName());
            }
            deanAssignmentRepository.save(assignment);
        }
    }

    private List<DeanAssignment> activeAssignmentsForCollege(String college) {
        if (college == null) {
            return deanAssignmentRepository.findByStatusAndAssignedCollegeIsNull(DeanAssignment.STATUS_ACTIVE);
        }
        return deanAssignmentRepository
                .findByStatusAndAssignedCollegeIgnoreCase(DeanAssignment.STATUS_ACTIVE, college);
    }

    private List<DeanAssignment> activeAssignmentsForUser(Long userId) {
        return deanAssignmentRepository.findByUserIdAndStatus(userId, DeanAssignment.STATUS_ACTIVE);
    }

    private DeanAssignment activeAssignmentForUser(Long userId) {
        List<DeanAssignment> rows = activeAssignmentsForUser(userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private boolean hasActiveAssignment(Long userId) {
        return deanAssignmentRepository.countByUserIdAndStatus(userId, DeanAssignment.STATUS_ACTIVE) > 0;
    }

    /**
     * The existing account for this generated address, or null when free (matching ignores
     * case/space). A local part derived from a different name is treated as a conflict
     * rather than merging two people, and a non-active account is reported.
     */
    private User reusableAccountFor(String formattedName, String baseEmail) {
        String normalized = EmailNormalizer.normalize(baseEmail);
        if (normalized == null || normalized.isBlank()) {
            return null;
        }
        User existing = userRepository.findByNormalizedEmail(normalized).orElse(null);
        if (existing == null) {
            return null;
        }
        String requestedLocal = InstitutionalCredentialsService.localPart(formattedName);
        String existingLocal = InstitutionalCredentialsService.localPart(existing.getName());
        if (!requestedLocal.equalsIgnoreCase(existingLocal)) {
            throw new IllegalArgumentException(
                    "The institutional email " + existing.getEmail()
                            + " already belongs to " + existing.getName()
                            + ". Verify the name, or manage that account from User Accounts.");
        }
        if (!STATUS_APPROVED.equalsIgnoreCase(existing.getStatus())) {
            throw new IllegalArgumentException(
                    "The account with this institutional email is not active ("
                            + existing.getStatus()
                            + "). Approve it before assigning the Dean role.");
        }
        return existing;
    }

    /**
     * Removes the Dean role while preserving other roles and inventing none; the revoked
     * appointment remains as history, and the primary {@code role} column is left intact.
     */
    private void demoteFromDean(User user) {
        user.removeRole(ROLE_DEAN);
        user.setAssignedCollege(null);
        user.setDesignation(null);
    }

    private User createAccount(DeanAccountRequest request) {
        String name = blankToNull(request.getName());
        if (name == null) {
            throw new IllegalArgumentException("The Dean's full name is required.");
        }
        name = PersonNameFormatter.format(name);
        String email = EmailNormalizer.normalize(blankToNull(request.getEmail()));
        if (email == null) {
            throw new IllegalArgumentException("The Dean's institutional email is required.");
        }
        if (!InstitutionalCredentialsService.isInstitutionalAddress(email)) {
            throw new IllegalArgumentException("Only MSU Naawan email addresses are allowed.");
        }
        if (userRepository.findByNormalizedEmail(email).isPresent()) {
            throw new IllegalArgumentException(
                    "An account already exists for that email address. Use a different "
                            + "institutional email to create a new Dean account.");
        }
        String password = blankToNull(request.getPassword());
        if (password == null || password.length() < 6) {
            throw new IllegalArgumentException(
                    "Choose an initial password of at least 6 characters for the Dean account.");
        }

        User dean = new User();
        dean.setName(name);
        dean.setEmail(email);
        // Hash before storing so this path never writes a readable password.
        dean.setPassword(passwordService.hash(password));
        dean.setRole(ROLE_DEAN);
        dean.assignRole(ROLE_DEAN);
        dean.setStatus(STATUS_APPROVED);
        dean.setEmailVerified(true);
        dean.setDateRegistered(LocalDate.now());
        // The initial password is one an administrator chose or the system generated, never
        // one the Dean picked, so the account must change it at the first sign-in. The flag is
        // part of the INSERT: setting it only after the account exists would leave the window
        // in which the account is usable with the temporary password.
        dean.setMustChangePassword(true);
        return dean;
    }

    private void requireAdministrator(String actorRole) {
        if (!EndorsementRequestService.ROLE_ADMIN.equalsIgnoreCase(actorRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only an RPS administrator may manage Dean accounts.");
        }
    }

    private User requireAccount(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Account not found."));
    }

    /** Account-level audit entry (no endorsement request). */
    private void audit(User actor, String eventType, String detail) {
        EndorsementRequestEvent event = new EndorsementRequestEvent();
        event.setEndorsementRequestId(null);
        event.setEventType(eventType);
        if (actor != null) {
            event.setActorId(actor.getId());
            event.setActorName(actor.getName());
            event.setActorRole(actor.getRole());
        }
        event.setDetail(detail);
        eventRepository.save(event);
    }

    /**
     * Notifies the account of a Dean-role change (no proposal reference; opens the profile).
     * Written in the account-change transaction so a failure leaves no misleading message.
     */
    private void notifyDeanAssignment(User dean, String title, String message) {
        if (dean == null || dean.getId() == null) {
            return;
        }
        notificationService.notifyUsers(List.of(dean), message, title,
                NotificationTypes.DEAN_ASSIGNMENT, null, null, null, ROLE_DEAN);
    }

    private static String scopeNote(User dean) {
        String college = dean.getAssignedCollege();
        if (college == null || college.isBlank()) {
            return " with no college assigned yet (institution-wide fallback)";
        }
        return " for " + college;
    }

    private static String describe(String designation, String college) {
        String left = designation == null || designation.isBlank() ? "no designation" : designation;
        String right = college == null || college.isBlank() ? "no college" : college;
        return left + " / " + right;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    /** College names are compared the way the database does: without case. */
    private static boolean sameCollege(String left, String right) {
        if (left == null || right == null) {
            return left == right;
        }
        return left.equalsIgnoreCase(right);
    }
}
