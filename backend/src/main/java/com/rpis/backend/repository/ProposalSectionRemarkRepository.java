package com.rpis.backend.repository;

import com.rpis.backend.model.ProposalSectionRemark;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProposalSectionRemarkRepository extends JpaRepository<ProposalSectionRemark, Long> {

    List<ProposalSectionRemark> findByProposalIdOrderByRoundDescIdAsc(Long proposalId);

    List<ProposalSectionRemark> findByProposalIdAndRoundOrderByIdAsc(Long proposalId, Integer round);

    /** Used to resolve the currently open round. */
    List<ProposalSectionRemark> findByProposalIdAndStatus(Long proposalId, String status);
    @Query("SELECT MAX(r.round) FROM ProposalSectionRemark r WHERE r.proposal.id = :proposalId")
    Integer findMaxRound(@Param("proposalId") Long proposalId);
}
