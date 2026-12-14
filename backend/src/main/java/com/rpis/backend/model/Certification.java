package com.rpis.backend.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One document in a Proponent's Certifications section, created automatically when a
 * Dean issues an endorsement letter (never uploaded by the Proponent). Ownership of the
 * row resolves preview/download authorization. {@code endorsementRequestId} is unique so
 * retried or concurrent approvals cannot create a duplicate certification.
 */
@Entity
@Table(name = "certifications")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Certification {

    public static final String DOCUMENT_TYPE_ENDORSEMENT_LETTER = "ENDORSEMENT_LETTER";
    public static final String STATUS_ISSUED = "ISSUED";
    public static final String STATUS_SUPERSEDED = "SUPERSEDED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "proponent_id", nullable = false)
    private User proponent;

    @Column(name = "endorsement_request_id")
    private Long endorsementRequestId;

    @Column(name = "proposal_id")
    private Long proposalId;

    @Column(name = "document_type", nullable = false)
    private String documentType = DOCUMENT_TYPE_ENDORSEMENT_LETTER;

    @Column(nullable = false)
    private String title;

    @Column(name = "file_name")
    private String fileName;

    @Column(name = "file_path", length = 500)
    private String filePath;

    @Column(name = "endorsement_date")
    private LocalDate endorsementDate;

    @Column(name = "issuing_dean_name")
    private String issuingDeanName;

    @Column(nullable = false)
    private String status = STATUS_ISSUED;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
