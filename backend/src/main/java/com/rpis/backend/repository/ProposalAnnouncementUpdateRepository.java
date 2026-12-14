package com.rpis.backend.repository;

import com.rpis.backend.model.ProposalAnnouncementUpdate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProposalAnnouncementUpdateRepository
        extends JpaRepository<ProposalAnnouncementUpdate, Long> {

    /**
     * Chronological history oldest first; the id tie-breaker keeps several updates made the
     * same day in their real order.
     */
    List<ProposalAnnouncementUpdate> findByAnnouncementIdOrderByCreatedAtAscIdAsc(Long announcementId);
}
