package com.rpis.backend.dto;

import lombok.Data;

/**
 * The next required reporting stage for a single proposal, derived from its own
 * reports. Stages 1-3 are {@code QUARTERLY_PROGRESS} (Q1-Q3, each requiring a Project
 * Workplan); stage 4 is {@code TERMINAL_REPORT}.
 */
@Data
public class NextReportStageResponse {

    private Long proposalId;

    /** QUARTERLY_PROGRESS or TERMINAL_REPORT. Null when all stages are complete. */
    private String reportType;

    /** Q1, Q2, Q3 or TERMINAL. Null when all stages are complete. */
    private String period;

    private boolean requiresWorkplan;

    private boolean requiresTerminalReport;

    /** Existing DRAFT report for this stage, if any. */
    private Long draftReportId;

    private boolean allStagesComplete;
}
