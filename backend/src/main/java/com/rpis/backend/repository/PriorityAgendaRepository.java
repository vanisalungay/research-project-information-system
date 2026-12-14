package com.rpis.backend.repository;

import com.rpis.backend.model.PriorityAgenda;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PriorityAgendaRepository extends JpaRepository<PriorityAgenda, Long> {

    List<PriorityAgenda> findByAgendaSetIdOrderByDisplayOrderAscIdAsc(Long agendaSetId);

    List<PriorityAgenda> findByAgendaSetIdAndActiveTrueOrderByDisplayOrderAscIdAsc(Long agendaSetId);

    /**
     * Resolves display metadata for arbitrary keys, including deactivated sets or items, so
     * a historical proposal keeps showing the agenda name it was submitted under.
     */
    List<PriorityAgenda> findByAgendaKeyInIgnoreCase(Collection<String> agendaKeys);

    boolean existsByAgendaSetIdAndAgendaKeyIgnoreCase(Long agendaSetId, String agendaKey);

    boolean existsByAgendaSetIdAndNameIgnoreCase(Long agendaSetId, String name);

    boolean existsByAgendaSetIdAndNameIgnoreCaseAndIdNot(Long agendaSetId, String name, Long id);

    /** Used to derive a unique key when the administrator does not supply one. */
    Optional<PriorityAgenda> findFirstByAgendaSetIdAndAgendaKeyIgnoreCase(Long agendaSetId, String agendaKey);
}
