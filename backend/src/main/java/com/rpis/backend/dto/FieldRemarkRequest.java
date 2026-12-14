package com.rpis.backend.dto;

import lombok.Data;

/**
 * Payload for saving a single field-level remark. {@code fieldKey} is a stable data
 * path, never a display label (e.g. {@code projectTitle}, {@code personnel[1]} or
 * {@code personnel[1].time}); blank stores a section-level remark.
 */
@Data
public class FieldRemarkRequest {

    /** Required. */
    private String sectionKey;

    private String fieldKey;

    /** Resolved by the server when omitted. */
    private String fieldLabel;

    private Integer entryIndex;

    private Long entryId;

    private String entrySnapshot;

    /** Required and non-blank. */
    private String remark;
}
