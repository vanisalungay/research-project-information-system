package com.rpis.backend.dto;

import lombok.Data;

import java.time.LocalDate;

/**
 * Update payload of an existing Call for Proposal. This DTO is the allow-list: only the
 * submission window, status and funding program are declared, so the published
 * announcement name, priority agenda, reminders and body cannot be changed.
 */
@Data
public class ProposalAnnouncementUpdateRequest {

    /** Omitted keeps the stored opening date. */
    private LocalDate startDate;

    /** Omitted keeps the stored deadline. */
    private LocalDate endDate;

    /** DRAFT / ACTIVE / CLOSED. Omitted keeps the stored status. */
    private String status;

    /**
     * Stable funding-program key (e.g. {@code IFP}). Omitted keeps the stored program.
     * Deliberately editable because it selects the official endorsement-letter template.
     */
    private String fundingProgram;
}
