package com.rpis.backend.dto;

import lombok.Data;

import java.time.LocalDate;
import java.util.List;

@Data
public class ProposalAnnouncementRequest {
    private String name;
    private LocalDate startDate;
    private LocalDate endDate;
    /** DRAFT | ACTIVE | CLOSED. Defaults to DRAFT when omitted. */
    private String status;

    /** Stable RIIDE priority-agenda program keys (e.g. {@code dagat}); may be empty. */
    private List<String> priorityAgendas;

    /**
     * Stable ids of the standard announcement reminders. Null on create means "use the
     * standard defaults"; null on update means "keep the saved selection".
     */
    private List<String> reminderIds;

    private String additionalAnnouncement;

    /**
     * Stable funding-program key. Omitted/blank means the default Internally Funded
     * Project (IFP) program; used to choose the endorsement-letter template.
     */
    private String fundingProgram;
}
