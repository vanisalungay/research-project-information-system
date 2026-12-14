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
 * One preserved version of a dynamically managed template. Replacing a template never
 * deletes the superseded file; issued documents keep their own immutable files. The
 * scope is {@code template_type + owner_key}; the partial unique index on
 * {@code (template_type, owner_key) WHERE active} guarantees one active version per scope.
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
