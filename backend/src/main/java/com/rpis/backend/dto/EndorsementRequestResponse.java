package com.rpis.backend.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Read model of an endorsement request that never exposes stored file paths or another
 * account's internal data. {@code canApprove}/{@code canReject} are UI hints only; the
 * backend re-checks every rule. {@code letterTemplateAvailable} is false when the
 * funding program has no official endorsement-letter wording configured, instead of
 * silently reusing the IFP letter.
 */
@Data
public class EndorsementRequestResponse {

    private Long id;
    private String referenceNumber;
    private String status;

    /** Null when left empty (optional). */
    private String programTitle;

    private String projectTitle;

    /** Deprecated alias of {@link #projectTitle}; never carries the program title. */
    private String proposalTitle;

    private String college;
    private String department;
    private String researchSummary;
    private String notes;

    private Long proposalAnnouncementId;
    private String proposalAnnouncementName;
    private String fundingProgram;
    private String fundingProgramLabel;
    private boolean letterTemplateAvailable;

    private Long proponentId;
    private String proponentName;
    private String proponentEmail;

    private Long assignedDeanId;
    private String assignedDeanName;

    private LocalDateTime createdAt;

    private Long decidedByUserId;
    private String decidedByName;
    private String decidedByDesignation;
    private LocalDateTime decidedAt;
    private LocalDate endorsementDate;
    private String rejectionReason;

    private String letterDocumentCode;
    private String letterFileName;
    private Integer letterVersion;
    private boolean hasLetter;
    private boolean hasSignature;

    private Long proposalId;
    private Long certificationId;

    private boolean canApprove;
    private boolean canReject;
}
