package com.rpis.backend.dto;

import lombok.Data;

/**
 * Payload of a Proponent's Request for Endorsement. Program Title and Project Title are
 * independent values; the Proponent and requesting identity are derived from the
 * authenticated account.
 */
@Data
public class EndorsementRequestCreateRequest {

    private String programTitle;

    /** Required. */
    private String projectTitle;

    /**
     * Deprecated alias of {@link #projectTitle}, kept for older clients. Read only when
     * {@link #projectTitle} is absent; never carries a program title.
     */
    private String proposalTitle;

    /** Required. */
    private Long proposalAnnouncementId;

    /** Required. */
    private String college;

    private String department;

    private String researchSummary;

    private String notes;
}
