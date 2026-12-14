package com.rpis.backend.service;

import com.rpis.backend.model.EndorsementRequest;
import com.rpis.backend.model.Notification;
import com.rpis.backend.model.Proposal;
import com.rpis.backend.model.ProposalAnnouncement;
import com.rpis.backend.model.User;
import com.rpis.backend.repository.EndorsementRequestRepository;
import com.rpis.backend.repository.NotificationRepository;
import com.rpis.backend.repository.ProposalAnnouncementRepository;
import com.rpis.backend.repository.ProposalRepository;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.util.AnnouncementStatus;
import com.rpis.backend.util.EmailNormalizer;
import com.rpis.backend.util.NotificationEvent;
import com.rpis.backend.util.NotificationTypes;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final ProposalAnnouncementRepository announcementRepository;
    private final ProposalRepository proposalRepository;
    private final EndorsementRequestRepository endorsementRequestRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final NotificationPreferencePolicy preferencePolicy;

    /** Every notification of the account, regardless of role (administrative/legacy use). */
    public List<Notification> getNotificationsForUser(Long userId) {
        return getNotificationsForUser(userId, null);
    }

    /**
     * Notifications visible in the current role. Legacy unscoped rows are served only to
     * single-role accounts; a multi-role account's unscoped rows cannot be attributed.
     */
    public List<Notification> getNotificationsForUser(Long userId, String recipientRole) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        String role = EmailNormalizer.normalizeRole(recipientRole);
        List<Notification> notifications;
        if (role == null) {
            notifications = new ArrayList<>(
                    notificationRepository.findByUserOrderByCreatedAtDesc(user));
        } else {
            notifications = new ArrayList<>(
                    notificationRepository
                            .findByUserAndRecipientRoleIgnoreCaseOrderByCreatedAtDesc(user, role));
            if (user.getRoles().size() <= 1) {
                notifications.addAll(notificationRepository
                        .findByUserAndRecipientRoleIsNullOrderByCreatedAtDesc(user));
                notifications.sort(Comparator.comparing(
                        Notification::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())));
            }
        }
        fillAnnouncementDetails(notifications);
        fillProposalDocumentIds(notifications);
        fillLinkedProposalIds(notifications);
        return notifications;
    }

    /**
     * Fills the computed (not persisted) formatted Proposal ID from the proposal's stored
     * {@code documentId}, never the primary key, preserving revision suffixes. Only
     * proposal-workflow types are resolved: endorsement rows store a request id here.
     */
    private void fillProposalDocumentIds(List<Notification> notifications) {
        Set<Long> proposalIds = new HashSet<>();
        for (Notification notification : notifications) {
            if (NotificationTypes.isProposalWorkflow(notification.getType())
                    && notification.getProposalId() != null) {
                proposalIds.add(notification.getProposalId());
            }
        }
        if (proposalIds.isEmpty()) {
            return;
        }

        Map<Long, String> documentIds = proposalRepository.findAllById(proposalIds)
                .stream()
                .filter(proposal -> proposal.getDocumentId() != null
                        && !proposal.getDocumentId().isBlank())
                .collect(Collectors.toMap(Proposal::getId, Proposal::getDocumentId));

        for (Notification notification : notifications) {
            if (NotificationTypes.isProposalWorkflow(notification.getType())) {
                notification.setProposalDocumentId(
                        documentIds.get(notification.getProposalId()));
            }
        }
    }

    /**
     * Fills the computed (not persisted) proposal link. {@code proposalId} is polymorphic:
     * on {@code ENDORSEMENT} rows it may be a proposal (legacy) or an endorsement request
     * id, and a deleted proposal still leaves a non-null id. Resolves against the database
     * and leaves anything unresolved null.
     */
    private void fillLinkedProposalIds(List<Notification> notifications) {
        Set<Long> workflowIds = new HashSet<>();
        Set<Long> endorsementIds = new HashSet<>();
        for (Notification notification : notifications) {
            if (notification.getProposalId() == null) {
                continue;
            }
            if (NotificationTypes.isProposalWorkflow(notification.getType())) {
                workflowIds.add(notification.getProposalId());
            } else if (NotificationTypes.ENDORSEMENT.equalsIgnoreCase(notification.getType())) {
                endorsementIds.add(notification.getProposalId());
            }
        }

        Set<Long> existingWorkflowIds = existingProposalIds(workflowIds);

        // An ENDORSEMENT id may itself be a proposal (the historical forwarding rows) or an
        // endorsement request whose linked proposal we must look up.
        Set<Long> endorsementIdsThatAreProposals = existingProposalIds(endorsementIds);
        Set<Long> requestIds = new HashSet<>(endorsementIds);
        requestIds.removeAll(endorsementIdsThatAreProposals);

        Map<Long, Long> proposalByRequestId = new HashMap<>();
        if (!requestIds.isEmpty()) {
            for (EndorsementRequest request : endorsementRequestRepository.findAllById(requestIds)) {
                if (request != null && request.getId() != null && request.getProposalId() != null) {
                    proposalByRequestId.put(request.getId(), request.getProposalId());
                }
            }
        }
        Set<Long> linkedByRequest = existingProposalIds(new HashSet<>(proposalByRequestId.values()));

        for (Notification notification : notifications) {
            Long proposalId = notification.getProposalId();
            if (proposalId == null) {
                notification.setLinkedProposalId(null);
                continue;
            }
            Long linked = null;
            if (NotificationTypes.isProposalWorkflow(notification.getType())) {
                linked = existingWorkflowIds.contains(proposalId) ? proposalId : null;
            } else if (NotificationTypes.ENDORSEMENT.equalsIgnoreCase(notification.getType())) {
                if (endorsementIdsThatAreProposals.contains(proposalId)) {
                    linked = proposalId;
                } else {
                    Long requestProposalId = proposalByRequestId.get(proposalId);
                    linked = requestProposalId != null && linkedByRequest.contains(requestProposalId)
                            ? requestProposalId
                            : null;
                }
            }
            notification.setLinkedProposalId(linked);
        }
    }

    private Set<Long> existingProposalIds(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Set.of();
        }
        return proposalRepository.findAllById(ids).stream()
                .map(Proposal::getId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
    }

    /**
     * Fills the computed (not persisted) Call for Proposals title and current status,
     * derived at read time from saved status and dates like the Call for Proposals pages.
     * Announcements are loaded in one batch for the whole page.
     */
    private void fillAnnouncementDetails(List<Notification> notifications) {
        Set<Long> announcementIds = new HashSet<>();
        for (Notification notification : notifications) {
            if (notification.getProposalAnnouncementId() != null) {
                announcementIds.add(notification.getProposalAnnouncementId());
            }
        }
        if (announcementIds.isEmpty()) {
            return;
        }

        LocalDate today = LocalDate.now();
        Map<Long, ProposalAnnouncement> announcements = announcementRepository
                .findAllById(announcementIds)
                .stream()
                .collect(Collectors.toMap(ProposalAnnouncement::getId, Function.identity()));

        for (Notification notification : notifications) {
            ProposalAnnouncement announcement =
                    announcements.get(notification.getProposalAnnouncementId());
            if (announcement != null) {
                notification.setProposalAnnouncementName(announcement.getName());
                notification.setProposalAnnouncementStatus(
                        AnnouncementStatus.displayStatus(announcement, today));
            }
        }
    }

    public Notification createNotification(Long userId, String message) {
        return createNotification(userId, message, null, null, null);
    }

    public Notification createNotification(Long userId, String message, String title, String type, Long proposalId) {
        return createNotification(userId, message, title, type, proposalId, null);
    }

    public Notification createNotification(Long userId, String message, String title, String type,
            Long proposalId, Long proposalAnnouncementId) {
        return createNotification(userId, message, title, type, proposalId,
                proposalAnnouncementId, null);
    }

    public Notification createNotification(Long userId, String message, String title, String type,
            Long proposalId, Long proposalAnnouncementId, NotificationEvent event) {
        return createNotification(userId, message, title, type, proposalId,
                proposalAnnouncementId, event, null);
    }

    /**
     * Multi-role accounts must pass the recipient role here; otherwise the row is unscoped
     * and only visible to a single-role account.
     */
    public Notification createNotification(Long userId, String message, String title, String type,
            Long proposalId, Long proposalAnnouncementId, NotificationEvent event,
            String recipientRole) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        return createNotificationForUser(user, message, title, type, proposalId,
                proposalAnnouncementId, event, recipientRole);
    }

    /** Writes for an already-loaded account, avoiding a query per recipient. */
    public Notification createNotificationForUser(User user, String message, String title,
            String type, Long proposalId) {
        return createNotificationForUser(user, message, title, type, proposalId, null);
    }

    public Notification createNotificationForUser(User user, String message, String title,
            String type, Long proposalId, Long proposalAnnouncementId) {
        return createNotificationForUser(user, message, title, type, proposalId,
                proposalAnnouncementId, null);
    }

    /** Writes unless preferences suppress it or the dedupe key already produced it. */
    public Notification createNotificationForUser(User user, String message, String title,
            String type, Long proposalId, Long proposalAnnouncementId, NotificationEvent event) {
        return createNotificationForUser(user, message, title, type, proposalId,
                proposalAnnouncementId, event, null);
    }

    public Notification createNotificationForUser(User user, String message, String title,
            String type, Long proposalId, Long proposalAnnouncementId, NotificationEvent event,
            String recipientRole) {
        if (user == null) {
            throw new IllegalArgumentException("A recipient account is required.");
        }
        if (!preferencePolicy.shouldNotify(user, type, event)) {
            return null;
        }
        String dedupeKey = event == null ? null : event.dedupeKey();
        if (dedupeKey != null && user.getId() != null
                && notificationRepository.existsByUserIdAndDedupeKey(user.getId(), dedupeKey)) {
            return null;
        }
        Notification notification = new Notification();
        notification.setUser(user);
        notification.setMessage(message);
        notification.setTitle(title != null ? title : "Notification");
        notification.setType(type);
        notification.setRecipientRole(recipientRoleFor(user, recipientRole));
        notification.setProposalId(proposalId);
        notification.setProposalAnnouncementId(proposalAnnouncementId);
        notification.setDedupeKey(dedupeKey);
        notification.setIsRead(false);
        Notification saved = notificationRepository.save(notification);
        // NotificationRealtimePublisher delivers after the workflow transaction commits
        // (immediately when there is no transaction).
        eventPublisher.publishEvent(new NotificationCreatedEvent(saved.getId(), user.getId()));
        return saved;
    }

    /**
     * An explicit role is accepted only when recipient holds it; otherwise a single-role
     * account's role is used and a multi-role account's row stays unscoped.
     */
    private static String recipientRoleFor(User user, String requested) {
        String role = EmailNormalizer.normalizeRole(requested);
        if (role != null && user.hasRole(role)) {
            return role;
        }
        List<String> active = user.getRoles();
        return active.size() == 1 ? active.get(0) : null;
    }

    /** Writes once per distinct recipient; null entries and accounts without an id are ignored. */
    public List<Notification> notifyUsers(Collection<User> recipients, String message, String title,
            String type, Long proposalId, Long proposalAnnouncementId) {
        return notifyUsers(recipients, message, title, type, proposalId,
                proposalAnnouncementId, null);
    }

    public List<Notification> notifyUsers(Collection<User> recipients, String message, String title,
            String type, Long proposalId, Long proposalAnnouncementId, NotificationEvent event) {
        return notifyUsers(recipients, message, title, type, proposalId,
                proposalAnnouncementId, event, null);
    }

    /**
     * The role is applied where the account holds it; otherwise the single-role fallback
     * of {@link #recipientRoleFor} applies.
     */
    public List<Notification> notifyUsers(Collection<User> recipients, String message, String title,
            String type, Long proposalId, Long proposalAnnouncementId, NotificationEvent event,
            String recipientRole) {
        if (recipients == null || recipients.isEmpty()) {
            return List.of();
        }
        Map<Long, User> unique = new LinkedHashMap<>();
        for (User user : recipients) {
            if (user != null && user.getId() != null) {
                unique.putIfAbsent(user.getId(), user);
            }
        }
        List<Notification> created = new ArrayList<>(unique.size());
        for (User user : unique.values()) {
            Notification notification = createNotificationForUser(
                    user, message, title, type, proposalId, proposalAnnouncementId, event,
                    recipientRole);
            if (notification != null) {
                created.add(notification);
            }
        }
        return created;
    }

    public List<Notification> notifyUsers(Collection<User> recipients, String message, String title,
            String type, Long proposalId) {
        return notifyUsers(recipients, message, title, type, proposalId,
                (Long) null, (NotificationEvent) null, null);
    }

    public List<Notification> notifyUsers(Collection<User> recipients, String message, String title,
            String type, Long proposalId, NotificationEvent event, String recipientRole) {
        return notifyUsers(recipients, message, title, type, proposalId, null, event,
                recipientRole);
    }

    public List<Notification> notifyUsers(Collection<User> recipients, String message, String title,
            String type, Long proposalId, NotificationEvent event) {
        return notifyUsers(recipients, message, title, type, proposalId, null, event);
    }

    /** Notifies every approved account in the roles once, even across overlapping roles. */
    public List<Notification> notifyRoles(Collection<String> roles, String message, String title,
            String type, Long proposalId) {
        return notifyRoles(roles, message, title, type, proposalId, null);
    }

    public List<Notification> notifyRoles(Collection<String> roles, String message, String title,
            String type, Long proposalId, NotificationEvent event) {
        if (roles == null || roles.isEmpty()) {
            return List.of();
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String role : roles) {
            if (role != null && !role.isBlank()) {
                distinct.add(role.trim().toUpperCase(Locale.ROOT));
            }
        }
        if (distinct.isEmpty()) {
            return List.of();
        }
        // A multi-role account receives one row tagged with the first matching role, so it
        // appears only in that role's notification view.
        Map<Long, User> recipients = new LinkedHashMap<>();
        for (User user : userRepository.findByAnyAssignedRoleIn(new ArrayList<>(distinct))) {
            if (user != null && user.getId() != null) {
                recipients.putIfAbsent(user.getId(), user);
            }
        }
        List<Notification> created = new ArrayList<>(recipients.size());
        for (User user : recipients.values()) {
            String role = distinct.stream()
                    .filter(user::hasRole)
                    .findFirst()
                    .orElse(null);
            Notification notification = createNotificationForUser(
                    user, message, title, type, proposalId, null, event, role);
            if (notification != null) {
                created.add(notification);
            }
        }
        return created;
    }

    @Transactional
    public Notification markAsRead(Long notificationId) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new IllegalArgumentException("Notification not found: " + notificationId));
        notification.setIsRead(true);
        Notification saved = notificationRepository.save(notification);
        Long ownerId = saved.getUser() != null ? saved.getUser().getId() : null;
        if (ownerId != null) {
            eventPublisher.publishEvent(new NotificationChangedEvent(ownerId, "read"));
        }
        return saved;
    }

    /** Another account's notification id is rejected with 403. */
    @Transactional
    public Notification markAsReadForCurrentUser(Long notificationId, Long requesterId) {
        return markAsReadForCurrentUser(notificationId, requesterId, null);
    }

    /**
     * A notification raised for another role of the same account is refused. Legacy
     * unscoped rows are accepted only when the account has a single role.
     */
    @Transactional
    public Notification markAsReadForCurrentUser(Long notificationId, Long requesterId,
            String requesterRole) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new IllegalArgumentException("Notification not found: " + notificationId));
        User owner = notification.getUser();
        Long ownerId = owner != null ? owner.getId() : null;
        if (ownerId == null || !ownerId.equals(requesterId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not authorized to access this notification.");
        }
        String role = EmailNormalizer.normalizeRole(requesterRole);
        if (role != null) {
            String assigned = EmailNormalizer.normalizeRole(notification.getRecipientRole());
            boolean allowed = assigned != null
                    ? assigned.equals(role)
                    : owner.getRoles().size() <= 1 && owner.hasRole(role);
            if (!allowed) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "This notification belongs to a different role of this account.");
            }
        }
        notification.setIsRead(true);
        Notification saved = notificationRepository.save(notification);
        eventPublisher.publishEvent(new NotificationChangedEvent(requesterId, "read"));
        return saved;
    }

    @Transactional
    public void markAllAsRead(Long userId) {
        markAllAsRead(userId, null);
    }

    /** Marks read only the notifications visible in the caller's current role. */
    @Transactional
    public void markAllAsRead(Long userId, String requesterRole) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        String role = EmailNormalizer.normalizeRole(requesterRole);
        List<Notification> notifications;
        if (role == null) {
            notifications = notificationRepository.findByUserOrderByCreatedAtDesc(user);
        } else {
            notifications = new ArrayList<>(notificationRepository
                    .findByUserAndRecipientRoleIgnoreCaseOrderByCreatedAtDesc(user, role));
            if (user.getRoles().size() <= 1) {
                notifications.addAll(notificationRepository
                        .findByUserAndRecipientRoleIsNullOrderByCreatedAtDesc(user));
            }
        }
        for (Notification notification : notifications) {
            notification.setIsRead(true);
        }
        notificationRepository.saveAll(notifications);
        eventPublisher.publishEvent(new NotificationChangedEvent(userId, "read-all"));
    }
}
