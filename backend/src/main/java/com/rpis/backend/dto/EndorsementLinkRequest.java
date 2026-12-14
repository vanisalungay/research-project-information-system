package com.rpis.backend.dto;

import lombok.Data;

/**
 * Request to link an approved endorsement to a proposal. The service validates that
 * the caller owns the proposal, the endorsement is approved, and neither is already
 * linked.
 */
@Data
public class EndorsementLinkRequest {
    private Long proposalId;
}
