package com.rpis.backend.dto;

import lombok.Data;

/**
 * Administrative payload for replacing the sitting Dean of an appointment in one step.
 * {@link #assignmentId} is the authority for the college; email and temporary password
 * are server-generated, never accepted from the client.
 */
@Data
public class DeanReplacementCreateRequest {

    /** The ACTIVE appointment being replaced. Required. */
    private Long assignmentId;

    /** Required. */
    private String name;

    /** Blank = the outgoing appointment's designation. */
    private String designation;

    /**
     * When present must equal the outgoing appointment's college; blank uses the
     * appointment's college.
     */
    private String assignedCollege;
}
