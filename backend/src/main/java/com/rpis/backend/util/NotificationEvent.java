package com.rpis.backend.util;

import java.util.Set;

/**
 * What a notification represents for preference purposes: governed events are filtered
 * by the account's preferences; ungoverned events ({@link #NONE}) are always delivered.
 * The notification type still decides mandatory status, so core workflow alerts bypass
 * optional checkboxes even when governed.
 */
public record NotificationEvent(
        String name,
        boolean governed,
        Set<String> proposalKeys,
        Set<String> deadlineKeys,
        boolean deadlineOptIn,
        String dedupeKey) {

    public NotificationEvent {
        proposalKeys = proposalKeys == null ? Set.of() : Set.copyOf(proposalKeys);
        deadlineKeys = deadlineKeys == null ? Set.of() : Set.copyOf(deadlineKeys);
    }

    public static final NotificationEvent NONE =
            new NotificationEvent("none", false, Set.of(), Set.of(), false, null);

    public static final NotificationEvent NEW_PROPOSAL = new NotificationEvent(
            "new_proposal", true,
            Set.of(NotificationPreferenceKeys.PROPOSAL_NEW_ASSIGNED),
            Set.of(), false, null);

    public static final NotificationEvent REVISION_SUBMITTED = new NotificationEvent(
            "revision_submitted", true,
            Set.of(NotificationPreferenceKeys.PROPOSAL_REVISION_SUBMITTED),
            Set.of(), false, null);

    public static final NotificationEvent STATUS_UPDATED = new NotificationEvent(
            "status_updated", true,
            Set.of(NotificationPreferenceKeys.PROPOSAL_STATUS_UPDATED),
            Set.of(), false, null);

    public static final NotificationEvent ATTACHMENT_UPLOADED = new NotificationEvent(
            "attachment_uploaded", true,
            Set.of(NotificationPreferenceKeys.PROPOSAL_ATTACHMENT_UPLOADED),
            Set.of(), false, null);

    public static NotificationEvent soDraftChanged(boolean statusChanged, boolean attachmentChanged) {
        Set<String> keys = new java.util.LinkedHashSet<>();
        if (statusChanged) {
            keys.add(NotificationPreferenceKeys.PROPOSAL_STATUS_UPDATED);
        }
        if (attachmentChanged) {
            keys.add(NotificationPreferenceKeys.PROPOSAL_ATTACHMENT_UPLOADED);
        }
        return new NotificationEvent("so_draft_changed", true, keys, Set.of(), false, null);
    }

    public static final NotificationEvent REVISION_DEADLINE_REMINDER = new NotificationEvent(
            "revision_deadline_reminder", true,
            Set.of(),
            Set.of(NotificationPreferenceKeys.DEADLINE_REVISION),
            true, null);

    public static final NotificationEvent EVALUATION_DEADLINE_REMINDER = new NotificationEvent(
            "evaluation_deadline_reminder", true,
            Set.of(),
            Set.of(NotificationPreferenceKeys.DEADLINE_EVALUATION),
            true, null);

    public NotificationEvent withDedupeKey(String key) {
        return new NotificationEvent(name, governed, proposalKeys, deadlineKeys,
                deadlineOptIn, key);
    }
}
