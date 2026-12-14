package com.rpis.backend.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Read model for a proposal's section-specific revision remarks, grouped by revision
 * round so earlier rounds remain available as history.
 */
@Data
public class ProposalSectionRemarksResponse {

    private Long proposalId;

    /** Highest (current) revision round, or null when no remarks exist yet. */
    private Integer activeRound;

    /** Ordered newest first. */
    private List<Round> rounds = new ArrayList<>();

    @Data
    public static class Round {

        private Integer round;

        /** The round the Proponent must currently address. */
        private boolean active;

        private List<Item> remarks = new ArrayList<>();
    }

    @Data
    public static class Item {

        private Long id;
        private String sectionKey;
        private String sectionLabel;
        /** Stable field path; null for a section-level remark. */
        private String fieldKey;
        private String fieldLabel;
        private Integer entryIndex;
        private Long entryId;
        private String entrySnapshot;
        private String remark;
        private String reviewerRole;
        private String reviewerName;
        private Long reviewerId;
        private LocalDateTime createdAt;
    }
}
