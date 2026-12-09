package com.rpis.backend.repository;

import com.rpis.backend.model.DocumentTemplateType;
import com.rpis.backend.model.DocumentTemplateVersion;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DocumentTemplateVersionRepository
        extends JpaRepository<DocumentTemplateVersion, Long> {

    /** The active row of a scope, locked so two replacements cannot both supersede it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from DocumentTemplateVersion v where v.templateType = :type "
            + "and v.ownerKey = :ownerKey and v.active = true")
    Optional<DocumentTemplateVersion> findActiveForUpdate(
            @Param("type") DocumentTemplateType type, @Param("ownerKey") String ownerKey);

    Optional<DocumentTemplateVersion> findFirstByTemplateTypeAndOwnerKeyAndActiveTrueOrderByVersionNumberDesc(
            DocumentTemplateType type, String ownerKey);

    List<DocumentTemplateVersion> findByTemplateTypeAndOwnerKeyOrderByVersionNumberDesc(
            DocumentTemplateType type, String ownerKey);

    Optional<DocumentTemplateVersion> findFirstByTemplateTypeAndOwnerKeyOrderByVersionNumberDesc(
            DocumentTemplateType type, String ownerKey);

    Optional<DocumentTemplateVersion> findFirstByTemplateTypeAndOwnerKeyAndVersionNumber(
            DocumentTemplateType type, String ownerKey, Integer versionNumber);

    boolean existsByTemplateTypeAndOwnerKey(DocumentTemplateType type, String ownerKey);
}
