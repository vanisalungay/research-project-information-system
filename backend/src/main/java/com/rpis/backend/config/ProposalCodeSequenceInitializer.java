package com.rpis.backend.config;

import com.rpis.backend.util.SchemaVerification;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Ensures the PostgreSQL sequence used to allocate proposal codes exists and is aligned with
 * stored codes. Schema DDL lives in backend/migration-add-proposal-code-sequence.sql;
 * start-up only verifies with SELECTs unless {@code rpis.bootstrap.sequences.enabled=true}.
 *
 * <p>Codes are allocated with atomic {@code nextval('proposal_code_seq')}, so concurrent
 * submissions receive distinct numbers. Alignment is a single {@code setval} with
 * {@code GREATEST(current last_value, MAX(stored code) + 1)}: the sequence can never move
 * backwards (codes already handed out are never reused) or below the highest stored code + 1
 * (new codes cannot collide). Concurrent instances compute the same target value, so no
 * advisory lock is needed. On a fresh sequence with no stored codes, the first allocation is
 * set to 001.
 */
@Slf4j
@Component
public class ProposalCodeSequenceInitializer {

    private static final String SEQUENCE = "proposal_code_seq";

    public static final String MIGRATION_FILE = "backend/migration-add-proposal-code-sequence.sql";

    private final JdbcTemplate jdbcTemplate;

    private final boolean enabled;

    /**
     * Explicit instead of {@code @RequiredArgsConstructor}: Lombok-injected constructors are
     * misreported by the Eclipse/JDT language server as requiring source level 25
     * (vscode-java#4521 false positive).
     */
    public ProposalCodeSequenceInitializer(JdbcTemplate jdbcTemplate,
            @Value("${rpis.bootstrap.sequences.enabled:false}") boolean enabled) {
        this.jdbcTemplate = jdbcTemplate;
        this.enabled = enabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initializeSequence() {
        if (!enabled) {
            verifyWithoutChangingAnything();
            return;
        }
        applySequence();
    }

    /** Private so only the gated caller above can run DDL or advance the sequence. */
    private void applySequence() {
        jdbcTemplate.execute("CREATE SEQUENCE IF NOT EXISTS " + SEQUENCE);

        Boolean called = jdbcTemplate.queryForObject("SELECT is_called FROM " + SEQUENCE, Boolean.class);
        Long maxCode = highestStoredCode();

        if (maxCode == null && !Boolean.TRUE.equals(called)) {
            // Fresh unused sequence with nothing stored: first allocation must be 001. Cannot
            // move backwards because is_called was false.
            jdbcTemplate.queryForObject("SELECT setval('" + SEQUENCE + "', 1, false)", Long.class);
            log.info("{} is ready; the next proposal code allocated will be 001.", SEQUENCE);
            return;
        }

        // One statement, so there is no window between reading the sequence and writing it
        // back. GREATEST keeps the value from moving backwards and from sitting below the
        // highest stored code.
        Long aligned = jdbcTemplate.queryForObject(
                "SELECT setval('" + SEQUENCE + "', GREATEST("
                        + "COALESCE((SELECT last_value FROM " + SEQUENCE + "), 1), "
                        + "COALESCE((SELECT MAX(CAST(proposal_code AS INTEGER)) FROM proposals "
                        + "WHERE proposal_code ~ '" + "^[0-9]+$" + "'), 0) + 1), true)",
                Long.class);
        log.info("{} is ready: aligned to {} (highest stored code: {}). The sequence is never moved "
                + "backwards.", SEQUENCE, aligned, maxCode);
    }

    private Long highestStoredCode() {
        return jdbcTemplate.queryForObject(
                "SELECT MAX(CAST(proposal_code AS INTEGER)) FROM proposals "
                        + "WHERE proposal_code ~ '" + "^[0-9]+$" + "'",
                Long.class);
    }

    private void verifyWithoutChangingAnything() {
        try {
            if (!SchemaVerification.relationExists(jdbcTemplate, SEQUENCE)) {
                log.warn("The sequence {} is MISSING and schema bootstrap is disabled "
                        + "(rpis.bootstrap.sequences.enabled=false, environment variable "
                        + "RPIS_BOOTSTRAP_SEQUENCES_ENABLED). Proposal creation inserts nextval({}) and "
                        + "will fail until it exists: apply {} or start once with that variable set to "
                        + "true. Nothing was changed by this instance.", SEQUENCE, SEQUENCE, MIGRATION_FILE);
                return;
            }
            Long maxCode = highestStoredCode();
            log.info("{} verified read-only: the sequence exists and {} has/have been stored. Schema "
                    + "bootstrap is disabled, so nothing was created, advanced or aligned.",
                    SEQUENCE, maxCode == null ? "no numeric proposal codes" : (maxCode + " numeric proposal codes"));
        } catch (Exception e) {
            log.warn("Could not verify the sequence {} ({}). Nothing was changed.", SEQUENCE, e.getMessage());
        }
    }
}