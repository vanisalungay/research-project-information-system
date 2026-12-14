package com.rpis.backend.repository;

import com.rpis.backend.model.ProposalCooperatingAgency;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProposalCooperatingAgencyRepository extends JpaRepository<ProposalCooperatingAgency, Long> {

    List<ProposalCooperatingAgency> findByProposalIdOrderByAgencyNameAsc(Long proposalId);

    /**
     * Used when the selection is replaced (rows recreated from submitted ids) and when the
     * proposal is deleted, so no orphan row keeps an agency referenced.
     */
    void deleteByProposalId(Long proposalId);
}
