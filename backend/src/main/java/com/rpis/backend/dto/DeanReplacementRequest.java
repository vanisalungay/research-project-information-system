package com.rpis.backend.dto;

import lombok.Data;

/**
 * Administrative payload for replacing the sitting Dean of one college. The outgoing
 * appointment is closed as {@code REVOKED} and a new {@code ACTIVE} appointment opened
 * in one transaction. RPS_ADMIN only.
 */
@Data
public class DeanReplacementRequest {

    /** The ACTIVE appointment being replaced; authoritative for college and designation. */
    private Long assignmentId;

    /** Required. */
    private Long userId;
}
