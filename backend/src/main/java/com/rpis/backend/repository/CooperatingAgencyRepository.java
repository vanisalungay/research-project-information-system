package com.rpis.backend.repository;

import com.rpis.backend.model.CooperatingAgency;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CooperatingAgencyRepository extends JpaRepository<CooperatingAgency, Long> {

    /**
     * The whole directory in display order. Ordering by lower-cased name keeps seeded
     * agencies in documented order on every database collation (byte-wise collation would
     * misplace "Department of the Interior ...") and slots custom agencies in alphabetically.
     */
    @Query("SELECT a FROM CooperatingAgency a ORDER BY LOWER(a.name) ASC, a.id ASC")
    List<CooperatingAgency> findAllOrdered();

    Optional<CooperatingAgency> findFirstByNameIgnoreCase(String name);
}
