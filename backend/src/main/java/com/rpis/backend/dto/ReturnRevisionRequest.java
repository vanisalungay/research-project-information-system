package com.rpis.backend.dto;

import lombok.Data;

import java.util.List;

/**
 * Payload for an authorized reviewing office returning a proposal for revision. The
 * return is always routed to RPS, never directly to the Proponent.
 */
@Data
public class ReturnRevisionRequest {

    private Long returnedById;

    private String returnedByName;

    /** E.g. REC, OVCRIGE. */
    private String returnedByOffice;

    /** Preserved verbatim. */
    private String remarks;

    /**
     * Optional section-specific remarks. Blank entries are ignored; unknown section
     * keys are rejected.
     */
    private List<SectionRemarkDTO> sectionRemarks;
}
