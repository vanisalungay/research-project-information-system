package com.rpis.backend.dto;

import lombok.Data;

import java.time.LocalDate;

/**
 * Payload of a Dean's decision on an endorsement request. The approving identity is
 * resolved from the authenticated token, never accepted from the client.
 */
@Data
public class EndorsementDecisionRequest {

    /** As it must appear on the letter. */
    private String endorserName;

    private String endorserDesignation;

    /** Printed on the letter. */
    private LocalDate endorsementDate;

    /** Required when rejecting. */
    private String rejectionReason;
}
