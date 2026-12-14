package com.rpis.backend.dev.usability;

import com.rpis.backend.util.PostgresAdvisoryLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Resets the synthetic dataset a completed usability seed created. Seeded workflow flows
 * write rows the seeder did not register, so deleting by registered id leaves children
 * blocking parents on non-cascade foreign keys; cleanup therefore clears seed-world tables
 * in dependency order, preserving the copied catalogue tables. The two circular links
 * ({@code proposals.endorsement_request_id}, {@code endorsement_requests.certification_id})
 * are nulled first and accounts removed last. Runs only when
 * {@code rpis.usability.cleanup.enabled} is true, under the {@code usability} profile, after
 * {@link UsabilitySeedSafety} confirms the local {@code rpis_usability} database.
 */
@Component
@Profile("usability")
@Order(0)
public class UsabilityDataCleanup implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(UsabilityDataCleanup.class);

    /** Seed-world tables in deletion order: children before parents, accounts last. */
    private static final List<String> SEED_WORLD_TABLES = List.of(
            "proposal_section_remarks",
            "certifications",
            "endorsement_letter_versions",
            "endorsement_request_events",
            "endorsement_requests",
            "notifications",
            "activity_logs",
            "proposal_reviews",
            "ovcaf_validations",
            "quarterly_progress_reports",
            "project_reports",
            "proposal_announcement_updates",
            "proposal_versions",
            "proposal_status_history",
            "proposal_cooperating_agencies",
            "proposals",
            "dean_assignments",
            "proposal_announcements",
            "users");

    private final UsabilitySeedStore store;
    private final UsabilitySeedSafety safety;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final DataSource dataSource;
    private final boolean enabled;

    public UsabilityDataCleanup(UsabilitySeedStore store, UsabilitySeedSafety safety,
            JdbcTemplate jdbcTemplate, TransactionTemplate transactionTemplate,
            DataSource dataSource,
            @Value("${rpis.usability.cleanup.enabled:false}") boolean enabled) {
        this.store = store;
        this.safety = safety;
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.dataSource = dataSource;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }

        String database = safety.requireIsolatedDatabase("clean usability data");
        log.info("Usability cleanup starting against {} ({})", database, safety.describeTarget());

        Optional<PostgresAdvisoryLock> acquired;
        try {
            acquired = PostgresAdvisoryLock.tryAcquire(dataSource,
                    PostgresAdvisoryLock.PURPOSE_SYNTHETIC_SEED,
                    "usability synthetic data cleanup");
        } catch (RuntimeException exception) {
            throw new IllegalStateException(
                    "Could not acquire the usability cleanup advisory lock.", exception);
        }
        if (acquired.isEmpty()) {
            log.warn("Skipping the usability cleanup: another seed or cleanup is running.");
            return;
        }

        try (PostgresAdvisoryLock held = acquired.get()) {
            store.ensureSchema();
            if (!store.alreadySeeded()) {
                log.info("Usability cleanup skipped: batch {} is not recorded.",
                        UsabilitySeedStore.BATCH_KEY);
                return;
            }

            Map<String, Long> counts = store.rowCounts();
            Integer deleted = transactionTemplate.execute(status -> deleteInTransaction());

            int files = store.deleteFiles();
            store.deleteArtefacts();
            store.clearRegistry();

            log.info("Usability cleanup complete: {} rows deleted across {} tables, {} files.",
                    deleted, counts.size(), files);
            log.info("Deleted rows by table: {}", counts);
            log.info("The rpis_usability database is ready for a fresh seed run.");
        }
    }

    private int deleteInTransaction() {
        int deleted = 0;

        // Break the two circular foreign keys before deleting either side. The letter
        // settings singleton may point at a seeded account, so it is detached too.
        deleted += jdbcTemplate.update(
                "UPDATE proposals SET endorsement_request_id = NULL "
                        + "WHERE endorsement_request_id IS NOT NULL");
        deleted += jdbcTemplate.update(
                "UPDATE endorsement_requests SET certification_id = NULL "
                        + "WHERE certification_id IS NOT NULL");
        jdbcTemplate.update(
                "UPDATE endorsement_letter_settings SET updated_by_user_id = NULL "
                        + "WHERE updated_by_user_id IS NOT NULL");

        for (String table : SEED_WORLD_TABLES) {
            int rows = jdbcTemplate.update("DELETE FROM " + table);
            deleted += rows;
            log.info("Deleted {} rows from {}", rows, table);
        }
        return deleted;
    }
}
