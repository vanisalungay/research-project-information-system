package com.rpis.backend.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Canonical rules for a Proposal Announcement's priority-agenda program keys and standard
 * reminders. Agenda keys are stable identifiers of Priority Agenda master data resolved by
 * {@link PriorityAgendaService} and passed in as {@code allowedKeys}, so configured
 * frameworks become selectable without code changes; reminders remain static. Unknown or
 * duplicated client identifiers are dropped, so a call never references a missing item.
 */
public final class ProposalAnnouncementCatalog {

    /** The three standard announcement reminders, in display order. */
    public static final List<String> REMINDER_IDS =
            List.of("research-plan", "eligible-submitters", "collaboration");

    private ProposalAnnouncementCatalog() {
    }

    public static List<String> defaultReminderIds() {
        return new ArrayList<>(REMINDER_IDS);
    }

    public static List<String> normalizeProgramKeys(List<String> programKeys, List<String> allowedKeys) {
        return normalize(programKeys, allowedKeys);
    }

    public static List<String> normalizeReminderIds(List<String> reminderIds) {
        return normalize(reminderIds, REMINDER_IDS);
    }

    /**
     * Trims, lower-cases, drops unknown identifiers and returns allowed order so the
     * persisted value and API response are stable across round-trips.
     */
    private static List<String> normalize(List<String> values, List<String> allowed) {
        if (values == null) {
            return new ArrayList<>();
        }
        List<String> safeAllowed = allowed == null ? List.of() : allowed;
        Set<String> requested = new LinkedHashSet<>();
        for (String value : values) {
            if (value != null) {
                requested.add(value.trim().toLowerCase(Locale.ROOT));
            }
        }
        List<String> normalized = new ArrayList<>();
        for (String allowedKey : safeAllowed) {
            if (allowedKey != null && requested.contains(allowedKey.toLowerCase(Locale.ROOT))) {
                normalized.add(allowedKey);
            }
        }
        return normalized;
    }
}
