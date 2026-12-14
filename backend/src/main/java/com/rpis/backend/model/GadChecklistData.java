package com.rpis.backend.model;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Section 19 - the interactive GAD Checklist 2, stored as JSON in the
 * {@code gad_checklist_json} column of {@link Proposal}. {@code responses} and
 * {@code comments} are keyed by assessment item id ("1.1" ... "10.3"). The score,
 * interpretation and completed flag are always recalculated by the backend (see
 * {@code GadChecklistScoring}) so a client can never persist a wrong score.
 */
@Data
@NoArgsConstructor
public class GadChecklistData {

    /** One response per assessment item: NO / PARTLY / YES. */
    private Map<String, String> responses = new LinkedHashMap<>();

    private Map<String, String> comments = new LinkedHashMap<>();

    /** The total GAD score out of 20 (derived; never trusted from the client). */
    private BigDecimal totalScore;

    /** The official interpretation of the total (derived; empty while the checklist is incomplete). */
    private String interpretation;

    /** True once all 17 assessment items carry a response (derived). */
    private Boolean completed;
}
