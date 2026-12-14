package com.rpis.backend.util;

import java.util.Locale;
import java.util.Set;

/**
 * Canonical notification type vocabulary.
 *
 * <p>Types are stored as free text in {@code notifications.type}, so producers and
 * consumers must agree on spelling. A Dean endorsement request is {@link #ENDORSEMENT};
 * a proposal the RPS endorsed onward to OVCRIGE is {@link #PROPOSAL_ENDORSED}.
 * Historical rows before {@link #PROPOSAL_ENDORSED} still carry {@code ENDORSEMENT} for
 * proposal forwarding; the frontend resolver handles them by recipient role, so no data
 * rewrite is required.
 */
public final class NotificationTypes {

    private NotificationTypes() {
    }

    public static final String PROPOSAL_UPDATE = "PROPOSAL_UPDATE";

    public static final String REVIEW_REQUEST = "REVIEW_REQUEST";

    public static final String APPROVAL = "APPROVAL";

    public static final String REVISION = "REVISION";

    public static final String REJECTION = "REJECTION";

    public static final String FUNDING = "FUNDING";

    /** Dean endorsement request and decisions; {@code proposalId} is the request id. */
    public static final String ENDORSEMENT = "ENDORSEMENT";

    /** RPS endorsement of a proposal to OVCRIGE; {@code proposalId} is the proposal id. */
    public static final String PROPOSAL_ENDORSED = "PROPOSAL_ENDORSED";

    /**
     * Proposal submission confirmation; a core lifecycle alert always delivered by the
     * preference policy, not an optional status update.
     */
    public static final String PROPOSAL_SUBMISSION = "PROPOSAL_SUBMISSION";

    public static final String PROPOSAL_ANNOUNCEMENT = "PROPOSAL_ANNOUNCEMENT";

    public static final String QUARTERLY_REPORT = "QUARTERLY_REPORT";

    public static final String PROJECT_COMPLETION = "PROJECT_COMPLETION";

    public static final String DEAN_ASSIGNMENT = "DEAN_ASSIGNMENT";

    public static final String SPECIAL_ORDER_DRAFT = "SPECIAL_ORDER_DRAFT";

    public static final String REVISION_DEADLINE_REMINDER = "REVISION_DEADLINE_REMINDER";

    /** Reserved for a future evaluation deadline source; no producer exists today. */
    public static final String EVALUATION_DEADLINE_REMINDER = "EVALUATION_DEADLINE_REMINDER";

    /**
     * Types whose {@code proposalId} is a proposal id, not an endorsement request id.
     */
    public static final Set<String> PROPOSAL_WORKFLOW = Set.of(
            PROPOSAL_UPDATE,
            REVIEW_REQUEST,
            APPROVAL,
            REVISION,
            REJECTION,
            FUNDING,
            PROPOSAL_ENDORSED,
            PROPOSAL_SUBMISSION,
            QUARTERLY_REPORT,
            PROJECT_COMPLETION,
            SPECIAL_ORDER_DRAFT,
            REVISION_DEADLINE_REMINDER,
            EVALUATION_DEADLINE_REMINDER);

    /** True when the type belongs to the proposal workflow (case-insensitive). */
    public static boolean isProposalWorkflow(String type) {
        if (type == null) {
            return false;
        }
        return PROPOSAL_WORKFLOW.contains(type.trim().toUpperCase(Locale.ROOT));
    }
}
