package com.rpis.backend.repository;

import com.rpis.backend.model.ProposalAnnouncement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProposalAnnouncementRepository extends JpaRepository<ProposalAnnouncement, Long> {

    List<ProposalAnnouncement> findByStatus(String status);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    /**
     * The announcement currently accepting submissions: status is ACTIVE and today falls
     * within [startDate, endDate] (inclusive on both ends).
     */
    Optional<ProposalAnnouncement> findFirstByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqualOrderByStartDateDesc(
            String status, LocalDate endDate, LocalDate startDate);

    /**
     * Every Call for Proposal currently accepting submissions (several windows may
     * overlap), newest window first then most recently created for a stable order.
     */
    List<ProposalAnnouncement> findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqualOrderByStartDateDescIdDesc(
            String status, LocalDate endDate, LocalDate startDate);

    /**
     * Published calls not past their deadline: open today or opening later (scheduled);
     * expired calls are never returned. Order is only a stable base - the service puts open
     * calls first and upcoming ones by opening date.
     */
    List<ProposalAnnouncement> findByStatusAndEndDateGreaterThanEqualOrderByStartDateAscIdAsc(
            String status, LocalDate today);

    /**
     * Full announcement list for the ORPS Proposal Announcements page, newest first, with
     * creation order as tie-breaker so announcements sharing a Start Date stay stable.
     */
    List<ProposalAnnouncement> findAllByOrderByStartDateDescCreatedAtDescIdDesc();
}
