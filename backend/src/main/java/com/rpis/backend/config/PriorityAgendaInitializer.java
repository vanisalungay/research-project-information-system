package com.rpis.backend.config;

import com.rpis.backend.util.PostgresAdvisoryLock;
import com.rpis.backend.util.SchemaVerification;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.util.List;

/**
 * Verifies or bootstraps the Priority Agenda master data (section 05 of the Create Proposal
 * form): constraints Hibernate cannot express and the default framework.
 *
 * <p>Schema DDL belongs to backend/migration-add-priority-agendas.sql. By default
 * (rpis.bootstrap.priority-agendas.enabled=false) start-up only runs read-only checks and
 * warns when constraints are missing. When explicitly enabled, it applies the idempotent
 * DDL and seed once, under the advisory lock. Gating by an explicit property rather than a
 * profile keeps the same rule for developer, test and deployment.
 */
@Slf4j
@Component
public class PriorityAgendaInitializer {

    public static final String DEFAULT_FRAMEWORK_NAME = "MSUN RIIDE";
    public static final int DEFAULT_COVERAGE_START_YEAR = 2025;
    public static final int DEFAULT_COVERAGE_END_YEAR = 2028;

    public static final String MIGRATION_FILE = "backend/migration-add-priority-agendas.sql";

    /**
     * Default agenda items in display order. The keys are the stable identifiers persisted
     * by the proponent form and the Proposal Announcement catalogue, so historical proposals
     * and announcements keep resolving.
     */
    public static final List<Object[]> DEFAULT_AGENDAS = List.of(
            new Object[] { "dagat", "DAGAT Program", "Commodity",
                    "Development of Aquatic Governance and Advanced Technologies" },
            new Object[] { "punla", "PUNLA Program", "Priority Topic",
                    "Progressive Upliftment for Nutrition, Livelihood, and Agriculture" },
            new Object[] { "kalikasan", "KALIKASAN Program", "Sector",
                    "Knowledge and Actions for Lasting Impact: Keeping Atmospheres, Seas, and Nature Sustainable" },
            new Object[] { "negosyo", "NEGOSYO Program", "Sector",
                    "Nurturing Entrepreneurship and Growth through Outstanding Strategic Yielding Opportunities" },
            new Object[] { "tanglaw", "TANGLAW Program", "Sector",
                    "Transforming Academia through Nurturing Growth, Leadership, Advancement, and Wisdom" });

    private static final String SINGLE_ACTIVE_INDEX = "uk_priority_agenda_set_single_active";
    private static final String PERIOD_CONSTRAINT = "chk_priority_agenda_period";

    private static final String LOCK_PURPOSE = "the priority agenda master data";

    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;

    private final boolean enabled;

    public PriorityAgendaInitializer(JdbcTemplate jdbcTemplate, DataSource dataSource,
            @Value("${rpis.bootstrap.priority-agendas.enabled:false}") boolean enabled) {
        this.jdbcTemplate = jdbcTemplate;
        this.dataSource = dataSource;
        this.enabled = enabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initializeMasterData() {
        if (!enabled) {
            verifyWithoutChangingAnything();
            return;
        }

        // One instance at a time. The constraint DDL below is genuinely idempotent, but the
        // seed is a check-then-insert: two instances that both see "the framework is absent"
        // both try to insert it and the second fails on the unique index, which aborts that
        // instance's start-up. This step also shares its row with SyntheticTestDataSeeder, so
        // the lock is shared with it rather than private to this class.
        try (PostgresAdvisoryLock lock = PostgresAdvisoryLock
                .tryAcquire(dataSource, PostgresAdvisoryLock.PURPOSE_REFERENCE_DATA, LOCK_PURPOSE)
                .orElse(null)) {
            if (lock == null) {
                log.info("Another instance is initialising the priority agenda master data; this "
                        + "instance will not. The constraints and the default framework end up "
                        + "identical either way.");
                return;
            }
            try {
                createConstraints();
                seedDefaultFramework();
            } catch (Exception e) {
                log.warn("Failed to initialize the priority agenda master data: {}", e.getMessage());
            }
        }
    }

    private void verifyWithoutChangingAnything() {
        try {
            boolean constraintsPresent = SchemaVerification.relationExists(jdbcTemplate, SINGLE_ACTIVE_INDEX)
                    && SchemaVerification.constraintExists(jdbcTemplate, PERIOD_CONSTRAINT);
            Integer sets = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM priority_agenda_sets", Integer.class);
            Integer agendas = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM priority_agendas", Integer.class);

            if (constraintsPresent) {
                log.info("Priority agenda master data verified read-only: constraints present, {} framework(s) "
                        + "and {} agenda item(s) stored. Schema bootstrap is disabled, so nothing was changed.",
                        sets, agendas);
            } else {
                log.warn("Priority agenda schema constraints are MISSING and schema bootstrap is disabled "
                        + "(rpis.bootstrap.priority-agendas.enabled=false, environment variable \""
                        + "RPIS_BOOTSTRAP_PRIORITY_AGENDAS_ENABLED). Apply {} to add them. "
                        + "Nothing was changed by this instance.", MIGRATION_FILE);
            }
        } catch (Exception e) {
            log.warn("Could not verify the priority agenda master data ({}). Nothing was changed.",
                    e.getMessage());
        }
    }

    /**
     * Creates the constraints the entity mapping cannot declare. All are idempotent; the
     * partial unique index guarantees a second active framework can never be stored.
     */
    private void createConstraints() {
        jdbcTemplate.execute("CREATE UNIQUE INDEX IF NOT EXISTS uk_priority_agenda_set_framework_period "
                + "ON priority_agenda_sets (LOWER(framework_name), coverage_start_year, coverage_end_year)");
        jdbcTemplate.execute("CREATE UNIQUE INDEX IF NOT EXISTS " + SINGLE_ACTIVE_INDEX
                + " ON priority_agenda_sets (active) WHERE active = TRUE");
        jdbcTemplate.execute("CREATE UNIQUE INDEX IF NOT EXISTS uk_priority_agendas_set_key "
                + "ON priority_agendas (agenda_set_id, LOWER(agenda_key))");
        jdbcTemplate.execute("CREATE UNIQUE INDEX IF NOT EXISTS uk_priority_agendas_set_name_lower "
                + "ON priority_agendas (agenda_set_id, LOWER(name))");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_priority_agendas_set_active "
                + "ON priority_agendas (agenda_set_id, active, display_order)");
        jdbcTemplate.execute("ALTER TABLE priority_agenda_sets DROP CONSTRAINT IF EXISTS " + PERIOD_CONSTRAINT);
        jdbcTemplate.execute("ALTER TABLE priority_agenda_sets ADD CONSTRAINT " + PERIOD_CONSTRAINT
                + " CHECK (coverage_end_year >= coverage_start_year)");
    }

    private void seedDefaultFramework() {
        int inserted = jdbcTemplate.update(
                "INSERT INTO priority_agenda_sets "
                        + "(framework_name, coverage_start_year, coverage_end_year, active, created_at, updated_at) "
                        + "SELECT ?, ?, ?, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP "
                        + "WHERE NOT EXISTS (SELECT 1 FROM priority_agenda_sets "
                        + "WHERE LOWER(framework_name) = LOWER(?) AND coverage_start_year = ? "
                        + "AND coverage_end_year = ?) "
                        + "ON CONFLICT DO NOTHING",
                DEFAULT_FRAMEWORK_NAME, DEFAULT_COVERAGE_START_YEAR, DEFAULT_COVERAGE_END_YEAR,
                DEFAULT_FRAMEWORK_NAME, DEFAULT_COVERAGE_START_YEAR, DEFAULT_COVERAGE_END_YEAR);
        if (inserted == 0) {
            log.debug("Default priority agenda framework already present; nothing seeded.");
            return;
        }

        Long setId = jdbcTemplate.queryForObject(
                "SELECT id FROM priority_agenda_sets WHERE LOWER(framework_name) = LOWER(?) "
                        + "AND coverage_start_year = ? AND coverage_end_year = ?",
                Long.class, DEFAULT_FRAMEWORK_NAME, DEFAULT_COVERAGE_START_YEAR, DEFAULT_COVERAGE_END_YEAR);

        int order = 1;
        for (Object[] agenda : DEFAULT_AGENDAS) {
            jdbcTemplate.update(
                    "INSERT INTO priority_agendas "
                            + "(agenda_set_id, agenda_key, name, sub_label, description, display_order, active, "
                            + "created_at, updated_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) "
                            + "ON CONFLICT DO NOTHING",
                    setId, agenda[0], agenda[1], agenda[2], agenda[3], order++);
        }
        log.info("Seeded the default priority agenda framework {} {}-{} with {} agendas",
                DEFAULT_FRAMEWORK_NAME, DEFAULT_COVERAGE_START_YEAR, DEFAULT_COVERAGE_END_YEAR,
                DEFAULT_AGENDAS.size());
    }
}
