package com.rpis.backend.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Structured "MSUN Internally Funded Project Workplan" attached to reporting stages 1-3,
 * stored as JSON in the parent {@link QuarterlyProgressReport}'s {@code workplan_json}
 * column. Each quarter's workplan is its own row, so one never overwrites another.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WorkplanData {

    /** "As of" date in ISO form (yyyy-MM-dd), or null when not provided. */
    private String asOf;

    private String projectTitle;
    private String projectLeader;
    private String projectDuration;

    /** Numbered objective rows (OBJECTIVES / monthly activities / TOTAL). */
    private List<WorkplanObjective> objectives = new ArrayList<>();

    private String remarks;
}
