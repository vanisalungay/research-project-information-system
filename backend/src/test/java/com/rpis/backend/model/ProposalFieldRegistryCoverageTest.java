package com.rpis.backend.model;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the field-level remark feature against drift: every reviewable field of
 * {@link Proposal} (and of each repeated child entity) must appear in the frontend field
 * registry {@code src/utils/proposalFields.js}, otherwise a new field can silently lack
 * a remark control. Non-reviewable fields are listed in {@link #NOT_REVIEWABLE}.
 */
class ProposalFieldRegistryCoverageTest {

    /** Proposal fields that are deliberately not reviewable. */
    private static final Set<String> NOT_REVIEWABLE = Set.of(
            "id", "proposalCode", "revisionNumber", "documentId",
            "proponent", "proposalAnnouncementId",
            "status", "reviewedBy", "reviewedByPosition", "remarks",
            "soNumber", "soFileName", "soFilePath", "soUploadedAt", "needsBudget",
            // uploaded-file storage metadata: the reviewable document is the file name
            // above (the path only addresses the stored bytes)
            "roadmapFilePath", "beneficiariesFilePath",
            // uploaded-file storage metadata: the reviewable document is the file name
            // in section 28 (the path only addresses the stored bytes)
            "endorsementFilePath", "submittedByFilePath",
            // structured literature-cited entries: the reviewable value is the plain
            // text in `referencesText`, this column only keeps the builder's entries so
            // the proponent can edit a reference again (and its italics survive)
            "referencesJson",
            // return-for-revision routing metadata
            "returnedByOffice", "returnKind", "returnedByName", "returnedByUserId", "returnedAt", "returnRemarks",
            "revisionDeadline", "revisionForwardedAt", "revisionForwardedByName",
            "revisionForwardedByUserId", "revisionNotes",
            // the Dean endorsement this proposal was submitted under: a structural link to
            // the endorsement record (the endorsement letter itself is reviewed in the
            // Certifications section), not a field of the proposal form
            "endorsementRequestId",
            // timestamps: when the draft row was first saved, when it last changed and
            // when it was actually submitted (the last one drives the RPS submitted list)
            "createdAt", "updatedAt", "submittedAt", "endorsedAt",
            // the audited status transitions (who moved the proposal, when and why):
            // workflow history rather than proposal content, so it has no remark control
            "statusHistory",
            // repeated collections: covered through their columns below
            "sites", "logFrames", "personnel", "budget", "otherProjects", "priorityAgendas", "limitations",
            // Section 21 (Risk Management Plan): the structured table is a repeated
            // collection of its own - it is declared in the registry as
            // `prop: 'riskManagement'` with the four columns (identifiedRisks, likelihood,
            // impact, mitigationMeasure), each of which carries its own remark control
            "riskManagement");

    /** Child-entity fields that are structural rather than reviewable. */
    private static final Set<String> CHILD_STRUCTURAL = Set.of("id", "proposal");

    /** Collections addressed by a natural key ({@code priorityAgenda.<key>.value}). */
    private static final Set<String> KEYED_COLLECTIONS = Set.of("priorityAgendas");

    private Path registryFile() {
        // Surefire runs with the backend module as the working directory.
        Path path = Paths.get("..", "src", "utils", "proposalFields.js");
        assertTrue(Files.exists(path), "field registry not found at " + path.toAbsolutePath());
        return path;
    }

    private String registry() throws Exception {
        return Files.readString(registryFile());
    }

    @Test
    void everyReviewableProposalFieldIsPresentInTheFieldRegistry() throws Exception {
        String source = registry();
        List<String> missing = new ArrayList<>();

        for (Field field : Proposal.class.getDeclaredFields()) {
            String name = field.getName();
            if (NOT_REVIEWABLE.contains(name) || field.isSynthetic()) {
                continue;
            }
            if (!source.contains("key: '" + name + "'")) {
                missing.add(name);
            }
        }

        assertTrue(missing.isEmpty(),
                "These proposal fields have no entry in src/utils/proposalFields.js: " + missing);
    }

    @Test
    void everyRepeatedEntryFieldIsPresentInTheFieldRegistry() throws Exception {
        String source = registry();
        List<String> missing = new ArrayList<>();

        for (Field field : Proposal.class.getDeclaredFields()) {
            Class<?> elementType = elementTypeOf(field);
            if (elementType == null || elementType.equals(String.class)) {
                continue;
            }
            if (NOT_REVIEWABLE.contains(field.getName())
                    || KEYED_COLLECTIONS.contains(field.getName())) {
                continue;
            }
            if (!source.contains("prop: '" + field.getName() + "'")) {
                missing.add(field.getName() + " (collection)");
            }
            for (Field childField : elementType.getDeclaredFields()) {
                String childName = childField.getName();
                if (CHILD_STRUCTURAL.contains(childName) || childField.isSynthetic()) {
                    continue;
                }
                if (!source.contains("key: '" + childName + "'")) {
                    missing.add(field.getName() + "." + childName);
                }
            }
        }

        assertTrue(missing.isEmpty(),
                "These repeated-entry fields have no entry in src/utils/proposalFields.js: " + missing);
    }

    @Test
    void keyedPriorityAgendaFieldsAreCovered() throws Exception {
        String source = registry();
        assertTrue(source.contains("priorityAgenda."),
                "keyed priority-agenda fields must be present in the field registry");
        for (String agendaKey : List.of("dagat", "punla", "kalikasan", "negosyo", "tanglaw")) {
            assertTrue(source.contains("priorityAgenda." + agendaKey + ".value"),
                    "priority agenda key not covered: " + agendaKey);
        }
    }

    @Test
    void registryCoversAllTwentyEightNumberedSections() throws Exception {
        String source = registry();
        for (int i = 1; i <= 28; i++) {
            String key = String.format("%02d", i);
            assertTrue(source.contains("key: '" + key + "'"), "section not covered: " + key);
        }
    }

    @Test
    void theGadChecklistAndCertificationFieldsAreReviewable() throws Exception {
        String source = registry();
        // Section 19 is the interactive checklist now, not only a legacy document.
        assertTrue(source.contains("key: 'gadChecklist'"),
                "GAD Checklist 2 must be reviewable");
        // Section 28 carries the certification & endorsement metadata and documents.
        for (String key : List.of(
                "submittedByName", "submittedByDesignation", "submittedByDate",
                "submittedByFileName", "endorsedByName", "endorsedByDesignation",
                "endorsedByDate", "endorsementFileName")) {
            assertTrue(source.contains("key: '" + key + "'"),
                    "certification field not covered: " + key);
        }
    }

    @Test
    void thePreviouslyDroppedFieldsAreNowCoveredAndWrongKeysAreGone() throws Exception {
        String source = registry();
        assertTrue(source.contains("key: 'projectLeaderSex'"), "Sex must be reviewable");
        assertTrue(source.contains("key: 'limitationsText'"), "Limitations text must be reviewable");
        assertTrue(source.contains("key: 'review'"), "Review of Literature text must be reviewable");
        assertTrue(source.contains("key: 'timeDevoted'"), "Personnel time must use the entity key");
        assertFalse(source.contains("key: 'literatureCited'"),
                "the registry must not use the non-existent literatureCited key");
        assertFalse(source.contains("key: 'budgetFileName'"),
                "the registry must not use the non-existent budgetFileName key");
        assertFalse(source.contains("key: 'logFrame'"),
                "the registry must not use the singular logFrame key");
    }

    private Class<?> elementTypeOf(Field field) {
        if (!List.class.isAssignableFrom(field.getType())) {
            return null;
        }
        String signature = field.getGenericType().getTypeName();
        int start = signature.indexOf('<');
        int end = signature.lastIndexOf('>');
        if (start < 0 || end < 0) {
            return null;
        }
        try {
            return Class.forName(signature.substring(start + 1, end));
        } catch (ClassNotFoundException e) {
            return null;
        }
    }
}
