package com.rpis.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * One preserved version of an issued endorsement letter. A reissue writes a new file and
 * leaves the superseded one in place; rows are append-only and files are never removed.
 * {@link #filePath} is relative to the configured upload directory.
 */
@Entity
@Table(
        name = "endorsement_letter_versions",
        uniqueConstraints = @UniqueConstraint(
                name = "ux_endorsement_letter_versions_request_version",
                columnNames = { "endorsement_request_id", "version_number" }),
        indexes = @Index(
                name = "idx_endorsement_letter_versions_request",
                columnList = "endorsement_request_id, version_number"))
@Data
@NoArgsConstructor
public class EndorsementLetterVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "endorsement_request_id", nullable = false)
    private Long endorsementRequestId;

    /** 1 for the originally issued letter, incremented by each reissue. */
    @Column(name = "version_number", nullable = false)
    private Integer versionNumber;

    /** The document code printed on this version (stable across reissues). */
    @Column(name = "document_code")
    private String documentCode;

    @Column(name = "file_name")
    private String fileName;

    /** Path of the stored PDF, relative to the upload directory. Never deleted. */
    @Column(name = "file_path", nullable = false, length = 500)
    private String filePath;

    @Column(name = "generated_at")
    private LocalDateTime generatedAt;

    @Column(name = "generated_by_user_id")
    private Long generatedByUserId;

    @Column(name = "generated_by_name")
    private String generatedByName;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
