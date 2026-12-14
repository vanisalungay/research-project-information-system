package com.rpis.backend.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One row of the structured Risk Management Plan (section 21) of a proposal, stored as a
 * JSON array in the parent {@link Proposal}'s {@code risk_management_json} column.
 * {@code likelihood} and {@code impact} are constrained to {@code High} / {@code Medium}
 * / {@code Low} (see {@code ProposalService#RISK_LEVELS}); any other value is rejected.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RiskManagementEntry {

    private String identifiedRisks;
    private String likelihood;
    private String impact;
    private String mitigationMeasure;
}
