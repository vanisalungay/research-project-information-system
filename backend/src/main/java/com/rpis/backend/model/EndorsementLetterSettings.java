package com.rpis.backend.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * The institutional wording of the official endorsement letter, held as a single
 * administrative setting (row id = 1). The ORPS Director is no longer part of the
 * workflow: the letter is addressed to the office, and the Director name/surname fields
 * are legacy data preserved but never required or read.
 */
@Entity
@Table(name = "endorsement_letter_settings")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EndorsementLetterSettings {

    public static final Long SETTINGS_ID = 1L;

    public static final String DEFAULT_DIRECTOR_DESIGNATION = "Director";
    public static final String DEFAULT_OFFICE_NAME =
            "Office of Research and Publication Services (ORPS)";
    public static final String DEFAULT_UNIVERSITY_NAME = "Mindanao State University at Naawan";

    @Id
    private Long id = SETTINGS_ID;

    /** Given name(s) of the ORPS Director. Legacy: preserved, never read. */
    @Column(name = "director_name")
    private String directorName;

    /** Surname of the ORPS Director. Legacy, like {@link #directorName}. */
    @Column(name = "director_surname")
    private String directorSurname;

    @Column(name = "director_designation", nullable = false)
    private String directorDesignation = DEFAULT_DIRECTOR_DESIGNATION;

    @Column(name = "office_name", nullable = false)
    private String officeName = DEFAULT_OFFICE_NAME;

    @Column(name = "university_name", nullable = false)
    private String universityName = DEFAULT_UNIVERSITY_NAME;

    @Column(name = "updated_by_user_id")
    private Long updatedByUserId;

    @Column(name = "updated_by_name")
    private String updatedByName;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    // No "Director configured?" check: the letter is addressed to the office.
}
