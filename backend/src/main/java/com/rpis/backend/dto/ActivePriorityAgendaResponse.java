package com.rpis.backend.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * The active Priority Agenda configuration a new proposal selects from. Fields are
 * null/empty when no set is active; this is a 200 response, never an error.
 * {@code label} is composed from the stored framework name and coverage period.
 */
@Data
public class ActivePriorityAgendaResponse {

    private Long agendaSetId;

    private String frameworkName;

    private Integer coverageStartYear;

    private Integer coverageEndYear;

    private String label;

    private List<Item> agendas = new ArrayList<>();

    @Data
    public static class Item {
        private Long id;
        private String agendaKey;
        private String name;
        private String subLabel;
        private String description;
        private Integer displayOrder;
    }
}
