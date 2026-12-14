package com.rpis.backend.dto;

import lombok.Data;

@Data
public class CooperatingAgencyRequest {

    /** Trimmed and validated by the service. */
    private String name;
}
