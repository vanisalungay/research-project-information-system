package com.rpis.backend.dto;

import lombok.Data;

import java.util.List;

/**
 * Payload for RPS forwarding a revision request to the Proponent. Only RPS may set the
 * revision deadline and forward the request.
 */
@Data
public class ForwardRevisionRequest {

    private Long forwardedById;

    private String forwardedByName;

    /** Accepts ISO or yyyy-MM-dd. */
    private String deadline;

    private String notes;

    /**
     * Only used when RPS itself is returning during its own review. For office returns
     * the original remarks in {@code return_remarks} are preserved unchanged.
     */
    private String remarks;

    /**
     * Section-specific remarks added by RPS; appended to the same revision round as an
     * office return so both offices' feedback is visible per section.
     */
    private List<SectionRemarkDTO> sectionRemarks;
}
