package com.rpis.backend.repository;

import com.rpis.backend.model.ActivityLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Per-administrator activity history. Every finder is keyed by the authenticated
 * principal's {@code userId}; there is deliberately no "find everything" query so one
 * administrator can never read another's history. No update/delete methods: append-only.
 */
@Repository
public interface ActivityLogRepository extends JpaRepository<ActivityLog, Long>,
        JpaSpecificationExecutor<ActivityLog> {

    @Query("select a from ActivityLog a where a.userId = :userId "
            + "order by a.createdAt desc, a.id desc")
    List<ActivityLog> findForUser(@Param("userId") Long userId);

    Optional<ActivityLog> findByIdAndUserId(Long id, Long userId);

    /** Only modules this administrator has entries for, for the filter list. */
    @Query("select distinct a.module from ActivityLog a where a.userId = :userId "
            + "order by a.module asc")
    List<String> findDistinctModulesForUser(@Param("userId") Long userId);
}
