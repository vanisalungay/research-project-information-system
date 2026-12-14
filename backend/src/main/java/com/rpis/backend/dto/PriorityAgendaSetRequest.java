package com.rpis.backend.dto;

import lombok.Data;

/**
 * Create / update payload of a Priority Agenda framework (agenda set). When
 * {@code active} is true the set becomes the active one and all others are
 * deactivated in the same transaction.
 */
@Data
public class PriorityAgendaSetRequest {

    private String frameworkName;

    private Integer coverageStartYear;

    private Integer coverageEndYear;

    private Boolean active;
}
