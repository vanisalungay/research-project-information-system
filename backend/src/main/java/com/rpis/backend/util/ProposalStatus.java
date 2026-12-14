package com.rpis.backend.util;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Workflow status of a proposal once submitted to ORPS.
 *
 * <p>A submission is stored as {@link #FOR_REVIEW} ("FOR REVIEW", with a space, never an
 * underscore). Proposals saved before that wording change carry {@link #LEGACY_SUBMITTED};
 * the two mean the same state and are equivalent in every filter, notification and
 * version-history check. The frontend still sends {@code SUBMITTED} as the action; the
 * backend translates it in {@code ProposalService.saveProposal}.
 *
 * <p>Dependency-free helper shared by {@code ProposalService} and
 * {@code ProposalVersionService}, mirroring {@link AnnouncementStatus}. Constants are
 * compile-time constants usable as {@code switch} labels.
 */
public final class ProposalStatus {

    public static final String DRAFT = "DRAFT";

    public static final String FOR_REVIEW = "FOR REVIEW";

    public static final String LEGACY_SUBMITTED = "SUBMITTED";

    /**
     * Every status a proposal or status history row may store.
     *
     * <p>Mirrors {@code public.proposal_statuses} seeded by migration-03, plus
     * {@link #FOR_REVIEW}, added by {@code migration-norm-04-proposal-status-fks.sql}.
     * {@link #LEGACY_SUBMITTED} is accepted as input but always persisted as
     * {@link #FOR_REVIEW}, so it is intentionally not stored.
     */
    public static final Set<String> SUPPORTED_STORED_STATUSES = Set.of(
            DRAFT,
            FOR_REVIEW,
            "RPS_RETURNED",
            "RETURNED_TO_RPS",
            "ENDORSED",
            "OVCRIGE_COORDINATION",
            "UNDER_REVIEW",
            "REC_EVALUATION",
            "REC_APPROVED",
            "OVC_APPROVED",
            "CHANCELLOR_REVIEW",
            "FOR_OC_APPROVAL",
            "FOR_OVCAF_APPROVAL",
            "FINANCE_AUTHORIZATION",
            "READY_FOR_RELEASE",
            "RELEASED",
            "IMPLEMENTATION",
            "APPROVED",
            "APPROVED_ENDORSED",
            "COMPLETED",
            "REJECTED",
            "REC_REJECTED",
            "REVISION",
            "REC_REVISION",
            "PENDING_REVISION",
            "RETURNED",
            "RETURNED_FOR_REVISION",
            "RPS_REVIEW");

    private ProposalStatus() {
    }

    public static String normalize(String status) {
        if (status == null) {
            return null;
        }
        String value = status.trim().toUpperCase(Locale.ROOT);
        return value.isEmpty() ? null : value;
    }

    public static boolean isForReview(String status) {
        String value = normalize(status);
        return FOR_REVIEW.equals(value) || LEGACY_SUBMITTED.equals(value);
    }

    public static boolean isSubmissionRequest(String status) {
        return isForReview(status);
    }

    /** Both submission spellings persist as {@link #FOR_REVIEW}; others keep upper case. */
    public static String toStoredStatus(String requested) {
        String value = normalize(requested);
        if (value == null) {
            return null;
        }
        return isForReview(value) ? FOR_REVIEW : value;
    }

    /**
     * The canonical status to persist, rejecting a missing or unknown value.
     *
     * <p>Guards the proposal-status foreign keys: invalid values fail with a readable
     * {@link IllegalArgumentException} (HTTP 400) instead of a PostgreSQL FK violation.
     * Legacy {@code SUBMITTED} is converted to {@link #FOR_REVIEW}.
     */
    public static String requireSupportedStatus(String status) {
        String stored = toStoredStatus(status);
        if (stored == null) {
            throw new IllegalArgumentException("A proposal status is required.");
        }
        if (!SUPPORTED_STORED_STATUSES.contains(stored)) {
            throw new IllegalArgumentException(
                    "Invalid proposal status '" + normalize(status)
                            + "'. Use a status supported by the proposal workflow.");
        }
        return stored;
    }

    /**
     * Like {@link #requireSupportedStatus(String)}, but blank returns {@code null}; used
     * for optional history values such as {@code from_status} on a baseline row.
     */
    public static String optionalSupportedStatus(String status) {
        return normalize(status) == null ? null : requireSupportedStatus(status);
    }

    /**
     * Expands a status filter so either submission spelling matches both. Outputs are
     * normalized, deduplicated and kept in encounter order.
     */
    public static List<String> withForReviewAliases(List<String> statuses) {
        LinkedHashSet<String> expanded = new LinkedHashSet<>();
        if (statuses != null) {
            for (String status : statuses) {
                String value = normalize(status);
                if (value == null) {
                    continue;
                }
                expanded.add(value);
                if (isForReview(value)) {
                    expanded.add(FOR_REVIEW);
                    expanded.add(LEGACY_SUBMITTED);
                }
            }
        }
        return new ArrayList<>(expanded);
    }
}
