package com.rpis.backend.dto;

import lombok.Data;

/**
 * A reviewer's remark for one specific proposal section, used when a reviewing office
 * returns a proposal and when RPS forwards the revision request. {@code sectionKey} is
 * the canonical section number (01-27) and must match {@code ProposalSectionCatalog}.
 */
@Data
public class SectionRemarkDTO {

    private String sectionKey;

    /** The server catalog is the source of truth. */
    private String sectionLabel;

    /** Blank remarks are ignored. */
    private String remark;

    /**
     * Optional stable field path inside the section (e.g. {@code projectTitle} or
     * {@code personnel[1].time}); when set, attaches the remark to that field.
     */
    private String fieldKey;

    private String fieldLabel;

    /** Zero-based position of the repeated entry referred to. */
    private Integer entryIndex;

    /** Best-effort id of the repeated entry referred to. */
    private Long entryId;

    /** JSON snapshot of the repeated entry as reviewed. */
    private String entrySnapshot;
}
