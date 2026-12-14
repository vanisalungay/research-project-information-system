package com.rpis.backend.service;

import java.util.List;
import java.util.Locale;

/**
 * Registry of official endorsement-letter templates, keyed by the Call for Proposal's
 * funding program. Only the Internally Funded Project Proposal (IFP) wording exists, so
 * {@link #requireImplemented(String)} refuses other programs rather than silently using
 * the IFP letter; new wording is added here and rendered by
 * {@code EndorsementLetterService}.
 */
public final class EndorsementLetterTemplates {

    public static final String PROGRAM_IFP = "IFP";

    /** Official letter wording for IFP. */
    public static final String PROGRAM_IFP_LABEL = "Internally Funded Project Proposal (IFP)";

    /** Full user-facing IFP name for screens; the letter keeps {@link #PROGRAM_IFP_LABEL}. */
    public static final String PROGRAM_IFP_DISPLAY_LABEL = "Internally Funded Proposal";

    public static final String UNSPECIFIED_LABEL = "Unspecified funding program";

    private static final List<String> IMPLEMENTED = List.of(PROGRAM_IFP);

    private EndorsementLetterTemplates() {
    }

    /** Defaults to IFP when no funding program is stored. */
    public static String normalize(String fundingProgram) {
        if (fundingProgram == null || fundingProgram.isBlank()) {
            return PROGRAM_IFP;
        }
        return fundingProgram.trim().toUpperCase(Locale.ROOT);
    }

    public static boolean isImplemented(String fundingProgram) {
        return IMPLEMENTED.contains(normalize(fundingProgram));
    }

    public static String labelFor(String fundingProgram) {
        String key = normalize(fundingProgram);
        if (PROGRAM_IFP.equals(key)) {
            return PROGRAM_IFP_DISPLAY_LABEL;
        }
        if (fundingProgram == null || fundingProgram.isBlank()) {
            return UNSPECIFIED_LABEL;
        }
        return key;
    }

    public static List<String> implementedPrograms() {
        return IMPLEMENTED;
    }

    /** Fails when no official letter exists, so IFP wording cannot be issued elsewhere. */
    public static void requireImplemented(String fundingProgram) {
        if (!isImplemented(fundingProgram)) {
            throw new IllegalStateException(
                    "No official endorsement letter is configured for the funding program \""
                            + labelFor(fundingProgram)
                            + "\" yet. Only " + PROGRAM_IFP_LABEL
                            + " may be endorsed until the university supplies the official wording "
                            + "of the other program.");
        }
    }
}
