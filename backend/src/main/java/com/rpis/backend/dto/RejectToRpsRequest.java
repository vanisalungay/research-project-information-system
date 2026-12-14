package com.rpis.backend.dto;

import lombok.Data;

/**
 * Payload for OVCRIGE returning a rejected proposal to ORPS. OVCRIGE never notifies
 * the Proponent directly; the proposal is closed as rejected only when ORPS forwards
 * the rejection.
 */
@Data
public class RejectToRpsRequest {

    private String remarks;
}
