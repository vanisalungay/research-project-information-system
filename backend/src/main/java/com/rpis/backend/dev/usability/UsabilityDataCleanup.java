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
 * Removes exactly the rows and documents a completed usability seed created.
 *
 * <p>Nothing is discovered by pattern or by "looks synthetic": the seeder registered the
 * primary key of every row it inserted, and this cleanup deletes by those ids alone. Any
 * pre-existing record in {@code rpis_usability} (for example reference data copied from
 * {@code rpis_db}) is left untouched.</p>
 *
 * <p>Deletion follows the foreign-key dependency order: the two circular links
 * ({@code proposals.endorsement_request_id} and
 * {@code endorsement_requests.certification_id}) are nulled first, child rows are removed
 * before their parents, and accounts are removed last.</p>
 *
 * <p>Runs only when {@code rpis.usability.cleanup.enabled} is true, only under the
 * {@code usability} profile, and only after {@link UsabilitySeedSafety} confirms the target
 * is the local {@code rpis_usability} database.</p>
 */
@Component
@Profile("usability")
@Order(0)
public class UsabilityDataCleanup implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(UsabilityDataCleanup.class);

    /** Child tables with a plain {@code id} primary key, in safe deletion order. */
    private static final List<String> SIMPLE_TABLES = List.of(
            "proposal_cooperating_agencies",
            "notifications",
            "activity_logs",
            "proposal_reviews",
            "ovcaf_validations",
            "quarterly_progress_reports",
            "certifications",
            "endorsement_letter_versions",
            "endorsement_request_events",
            "endorsement_requests",
            "proposal_versions",
            "proposal_status_history",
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

        // Break the two circular foreign keys before deleting either side.
        deleted += detach("UPDATE proposals SET endorsement_request_id = NULL WHERE id = ?",
                store.rowIds("proposals"));
        deleted += detach("UPDATE endorsement_requests SET certification_id = NULL WHERE id = ?",
                store.rowIds("endorsement_requests"));

        for (String table : SIMPLE_TABLES) {
            List<Long> ids = store.rowIds(table);
            if (ids.isEmpty()) {
                continue;
            }
            jdbcTemplate.batchUpdate("DELETE FROM " + table + " WHERE id = ?", ids, 500,
                    (statement, id) -> statement.setLong(1, id));
            deleted += ids.size();
            log.info("Deleted {} rows from {}", ids.size(), table);
        }
        return deleted;
    }

    private int detach(String sql, List<Long> ids) {
        if (ids.isEmpty()) {
            return 0;
        }
        jdbcTemplate.batchUpdate(sql, ids, 500,
                (statement, id) -> statement.setLong(1, id));
        return ids.size();
    }
}
