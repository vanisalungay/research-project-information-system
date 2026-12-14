package com.rpis.backend.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Join row between a proposal and the shared cooperating agency directory. Rows are
 * replaced on save and removed with the proposal; the directory itself is never touched.
 * The unique constraint on {@code (proposal_id, cooperating_agency_id)} prevents
 * duplicate selections.
 */
@Entity
@Table(name = "proposal_cooperating_agencies", uniqueConstraints = @UniqueConstraint(
        name = "uk_proposal_cooperating_agency", columnNames = { "proposal_id", "cooperating_agency_id" }))
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProposalCooperatingAgency {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "proposal_id", nullable = false)
    @JsonIgnore
    private Proposal proposal;

    @ManyToOne(optional = false)
    @JoinColumn(name = "cooperating_agency_id", nullable = false)
    private CooperatingAgency agency;
}
