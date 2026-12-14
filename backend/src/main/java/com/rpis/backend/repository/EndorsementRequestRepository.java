package com.rpis.backend.repository;

import com.rpis.backend.model.EndorsementRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EndorsementRequestRepository extends JpaRepository<EndorsementRequest, Long> {

    List<EndorsementRequest> findByProponentIdOrderByCreatedAtDesc(Long proponentId);

    List<EndorsementRequest> findByAssignedDeanIdOrderByCreatedAtDesc(Long deanId);

    /** Used on dean succession to transfer pending requests. */
    List<EndorsementRequest> findByAssignedDeanIdAndStatus(Long deanId, String status);

    List<EndorsementRequest> findByAssignedDeanIdIsNullOrderByCreatedAtDesc();

    /**
     * Loads a request under a row-level write lock so concurrent approvals or rejection
     * races are serialized: the second transaction sees the committed status and is
     * refused. Same pattern as {@code ProposalRepository.findByIdForUpdate}.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from EndorsementRequest r where r.id = :id")
    Optional<EndorsementRequest> findByIdForUpdate(@Param("id") Long id);

    Optional<EndorsementRequest> findByProposalId(Long proposalId);

    boolean existsByProposalId(Long proposalId);

    List<EndorsementRequest> findByProposalAnnouncementId(Long proposalAnnouncementId);

    long countByStatus(String status);

    long countByCollegeIgnoreCaseAndStatus(String college, String status);
}
