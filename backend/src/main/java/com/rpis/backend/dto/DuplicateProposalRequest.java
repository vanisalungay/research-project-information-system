package com.rpis.backend.dto;

import lombok.Data;

/**
 * Body of {@code POST /api/proposals/{id}/duplicate} ("Make a Copy"). The selected
 * Call for Proposal is re-validated server-side (must exist and be open); nothing is
 * created without it.
 */
@Data
public class DuplicateProposalRequest {

    /** Required. */
    private Long proposalAnnouncementId;
}
