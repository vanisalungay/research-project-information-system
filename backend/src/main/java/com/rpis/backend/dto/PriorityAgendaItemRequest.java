package com.rpis.backend.dto;

import lombok.Data;

/**
 * Create / update payload of one Priority Agenda item. {@code agendaKey} is only
 * honoured on create: it is the stable identifier persisted with proposals and is
 * never editable afterwards.
 */
@Data
public class PriorityAgendaItemRequest {

    private String agendaKey;

    private String name;

    private String subLabel;

    private String description;

    private Integer displayOrder;

    private Boolean active;
}
