package com.rpis.backend.repository;

import com.rpis.backend.model.PriorityAgendaSet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PriorityAgendaSetRepository extends JpaRepository<PriorityAgendaSet, Long> {

    /**
     * The set new proposals select agendas from, if any. Partial unique index
     * {@code uk_priority_agenda_set_single_active} guarantees at most one active set.
     */
    Optional<PriorityAgendaSet> findFirstByActiveTrue();

    List<PriorityAgendaSet> findAllByOrderByActiveDescCoverageStartYearDescIdDesc();

    boolean existsByFrameworkNameIgnoreCaseAndCoverageStartYearAndCoverageEndYear(
            String frameworkName, Integer coverageStartYear, Integer coverageEndYear);

    boolean existsByFrameworkNameIgnoreCaseAndCoverageStartYearAndCoverageEndYearAndIdNot(
            String frameworkName, Integer coverageStartYear, Integer coverageEndYear, Long id);
}
