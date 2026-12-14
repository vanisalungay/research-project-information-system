package com.rpis.backend.util;

import com.rpis.backend.model.ProposalAnnouncement;

import java.time.LocalDate;

/**
 * Display status proponents see for a Call for Proposal: DRAFT, SCHEDULED, OPEN or
 * CLOSED, derived from the stored status plus the submission window. Mirrors
 * {@code src/utils/announcementStatus.js}. Dependency-free so
 * {@code ProposalAnnouncementService} and {@code NotificationService} share the rule
 * without a circular bean dependency.
 */
public final class AnnouncementStatus {

    public static final String DISPLAY_DRAFT = "DRAFT";
    public static final String DISPLAY_SCHEDULED = "SCHEDULED";
    public static final String DISPLAY_OPEN = "OPEN";
    public static final String DISPLAY_CLOSED = "CLOSED";

    private AnnouncementStatus() {
    }

    /** Status as of the given day; null for a missing announcement. */
    public static String displayStatus(ProposalAnnouncement announcement, LocalDate today) {
        if (announcement == null) {
            return null;
        }
        if (ProposalAnnouncement.STATUS_DRAFT.equals(announcement.getStatus())) {
            return DISPLAY_DRAFT;
        }
        if (ProposalAnnouncement.STATUS_CLOSED.equals(announcement.getStatus())) {
            return DISPLAY_CLOSED;
        }
        if (announcement.getStartDate() != null && announcement.getStartDate().isAfter(today)) {
            return DISPLAY_SCHEDULED;
        }
        if (announcement.getEndDate() != null && announcement.getEndDate().isBefore(today)) {
            return DISPLAY_CLOSED;
        }
        return DISPLAY_OPEN;
    }

    public static String displayStatus(ProposalAnnouncement announcement) {
        return displayStatus(announcement, LocalDate.now());
    }

    /** True for the statuses eligible for an update notification. */
    public static boolean isOpenOrClosed(String displayStatus) {
        return DISPLAY_OPEN.equals(displayStatus) || DISPLAY_CLOSED.equals(displayStatus);
    }
}
