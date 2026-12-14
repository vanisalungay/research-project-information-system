package com.rpis.backend.repository;

import com.rpis.backend.model.DeanAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Dean appointment history. Rows are never deleted: an appointment is closed by setting
 * {@code status} to {@code REVOKED} and stamping the revocation so history survives.
 */
@Repository
public interface DeanAssignmentRepository extends JpaRepository<DeanAssignment, Long> {

    List<DeanAssignment> findAllByOrderByDateAssignedDesc();
    List<DeanAssignment> findByStatusOrderByDateAssignedDesc(String status);
    List<DeanAssignment> findByUserIdOrderByDateAssignedDesc(Long userId);
    /** Used to find an account's ACTIVE appointment. */
    List<DeanAssignment> findByUserIdAndStatus(Long userId, String status);
    List<DeanAssignment> findByStatusAndAssignedCollegeIgnoreCase(String status, String college);
    /** Institution-wide fallback when no college is configured. */
    List<DeanAssignment> findByStatusAndAssignedCollegeIsNull(String status);
    /** 0 or 1 for ACTIVE. */
    long countByUserIdAndStatus(Long userId, String status);
}
