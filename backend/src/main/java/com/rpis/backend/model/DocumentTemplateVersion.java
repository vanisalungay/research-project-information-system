package com.rpis.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * One preserved version of a dynamically managed template.
 *
 * <p>The active template is the row in a scope with {@link #active} set; every earlier
 * version is kept, marked inactive, and remains downloadable through the version
 * history. Replacing a template therefore never deletes the file it superseded, and no
 * issued document (endorsement letter, completed LIB, SO attachment) points at this
 * table at all - those keep their own immutable files.
 *
 * <p>The scope is {@code TEMPLATE_TYPE + owner_key}: {@code INSTITUTIONAL} for the LIB
 * and Special Order templates, and {@code USER:<id>} for each Dean's endorsement
 * template. The partial unique index on {@code (template_type, owner_key) WHERE active}
 * is the database-level guarantee that a scope never has two active versions.
 */
@Entity
@Table(
        name = "document_template_versions",
        uniqueConstraints = @UniqueConstraint(
                name = "ux_document_template_versions_scope_version",
                columnNames = { "template_type", "owner_key", "version_number" }),
        indexes = {
                @Index(
                        name = "idx_document_template_versions_scope",
                        columnList = "template_type, owner_key, version_number"),
        })
@Data
@NoArgsConstructor
public class DocumentTemplateVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "template_type", nullable = false, length = 40)
    private DocumentTemplateType templateType;

    /** {@code INSTITUTIONAL} or {@code USER:<id>}; the ownership scope of the row. */
    @Column(name = "owner_key", nullable = false, length = 80)
    private String ownerKey;

    /** Human-readable name of the template, e.g. "Line-Item Budget Template". */
    @Column(name = "template_name", nullable = false, length = 150)
    private String templateName;

    /** 1 for the first version, incremented by each replacement within the scope. */
    @Column(name = "version_number", nullable = false)
    private Integer versionNumber;

    /** The file name the uploader supplied; the stored name is different and safe. */
    @Column(name = "original_file_name", nullable = false)
    private String originalFileName;

    /** Path relative to the upload storage root. Never accepted from a client. */
    @Column(name = "stored_path", nullable = false, length = 500)
    private String storedPath;

    @Column(name = "content_type", length = 100)
    private String contentType;

    @Column(name = "file_size", nullable = false)
    private Long fileSize;

    /** Null for a system-seeded default, which has no human uploader. */
    @Column(name = "uploaded_by_user_id")
    private Long uploadedByUserId;

    @Column(name = "uploaded_by_name")
    private String uploadedByName;

    /** True only for the initial row seeded from the application's shipped sample. */
    @Column(name = "system_default", nullable = false)
    private boolean systemDefault;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
