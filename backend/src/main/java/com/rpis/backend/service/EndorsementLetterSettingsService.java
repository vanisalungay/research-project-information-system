package com.rpis.backend.service;

import com.rpis.backend.model.EndorsementLetterSettings;
import com.rpis.backend.repository.EndorsementLetterSettingsRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Institutional wording for the official endorsement letter, stored in one settings row
 * seeded from {@code rpis.endorsement.*} properties with official defaults. The ORPS
 * Director is no longer part of the workflow: only office and university wording is used
 * so nothing blocks endorsement, and historical values are retained without an edit screen.
 */
@Service
public class EndorsementLetterSettingsService {

    private final EndorsementLetterSettingsRepository settingsRepository;

    private final String seedDirectorName;
    private final String seedDirectorSurname;
    private final String seedDirectorDesignation;
    private final String seedOfficeName;
    private final String seedUniversityName;

    public EndorsementLetterSettingsService(
            EndorsementLetterSettingsRepository settingsRepository,
            @Value("${rpis.endorsement.director-name:}") String seedDirectorName,
            @Value("${rpis.endorsement.director-surname:}") String seedDirectorSurname,
            @Value("${rpis.endorsement.director-designation:}") String seedDirectorDesignation,
            @Value("${rpis.endorsement.office-name:}") String seedOfficeName,
            @Value("${rpis.endorsement.university-name:}") String seedUniversityName) {
        this.settingsRepository = settingsRepository;
        this.seedDirectorName = seedDirectorName;
        this.seedDirectorSurname = seedDirectorSurname;
        this.seedDirectorDesignation = seedDirectorDesignation;
        this.seedOfficeName = seedOfficeName;
        this.seedUniversityName = seedUniversityName;
    }

    /** Settings row, created with official defaults when absent; wording never blocks generation. */
    @Transactional
    public EndorsementLetterSettings getSettings() {
        return settingsRepository.findById(EndorsementLetterSettings.SETTINGS_ID)
                .orElseGet(this::createDefaultSettings);
    }

    private EndorsementLetterSettings createDefaultSettings() {
        EndorsementLetterSettings settings = new EndorsementLetterSettings();
        settings.setId(EndorsementLetterSettings.SETTINGS_ID);
        settings.setDirectorName(blankToNull(seedDirectorName));
        settings.setDirectorSurname(blankToNull(seedDirectorSurname));
        settings.setDirectorDesignation(orDefault(seedDirectorDesignation,
                EndorsementLetterSettings.DEFAULT_DIRECTOR_DESIGNATION));
        settings.setOfficeName(orDefault(seedOfficeName,
                EndorsementLetterSettings.DEFAULT_OFFICE_NAME));
        settings.setUniversityName(orDefault(seedUniversityName,
                EndorsementLetterSettings.DEFAULT_UNIVERSITY_NAME));
        return settingsRepository.save(settings);
    }

    // Read-only: no screen or endpoint writes this row; stored values are kept for historical letters.

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String orDefault(String value, String fallback) {
        String trimmed = blankToNull(value);
        return trimmed == null ? fallback : trimmed;
    }
}
