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
 * Verifies or bootstraps the cooperating agency directory (section 02 of the Create Proposal
 * form): the case-insensitive unique index and the default agency rows.
 *
 * <p>Schema changes belong to backend/migration-add-cooperating-agencies.sql. By default
 * ({@code rpis.bootstrap.cooperating-agencies.enabled=false}) start-up only runs SELECT
 * checks and warns when the index is missing. When explicitly enabled, it applies the
 * idempotent DDL and seed once, under the cluster lock below. Existing rows are never
 * updated, renamed or deleted: ON CONFLICT DO NOTHING preserves renamed agencies.
 */
@Slf4j
@Component
public class CooperatingAgencyInitializer {

    /** Default cooperating agencies in checklist display order; only missing ones are inserted. */
    public static final List<String> DEFAULT_AGENCIES = List.of(
            "Commission on Higher Education (CHED)",
            "Department of Agriculture (DA)",
            "Department of Education (DepEd)",
            "Department of Energy (DOE)",
            "Department of Environment and Natural Resources (DENR)",
            "Department of Health (DOH)",
            "Department of Information and Communications Technology (DICT)",
            "Department of Labor and Employment (DOLE)",
            "Department of Public Works and Highways (DPWH)",
            "Department of Science and Technology (DOST)",
            "Department of Social Welfare and Development (DSWD)",
            "Department of the Interior and Local Government (DILG)",
            "Department of Tourism (DOT)",
            "Department of Trade and Industry (DTI)",
            "Intellectual Property Office of the Philippines (IPOPHL)",
            "Local Government Unit (LGU)",
            "National Commission on Indigenous Peoples (NCIP)",
            "National Disaster Risk Reduction and Management Council (NDRRMC)",
            "National Economic and Development Authority (NEDA)",
            "Philippine Space Agency (PhilSA)",
            "Philippine Statistics Authority (PSA)");

    static final String UNIQUE_INDEX = "uk_cooperating_agencies_name_lower";

    public static final String MIGRATION_FILE = "backend/migration-add-cooperating-agencies.sql";

    private static final String LOCK_PURPOSE = "the cooperating agency directory";

    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;

    /** False unless rpis.bootstrap.cooperating-agencies.enabled=true. */
    private final boolean enabled;

    public CooperatingAgencyInitializer(JdbcTemplate jdbcTemplate, DataSource dataSource,
            @Value("${rpis.bootstrap.cooperating-agencies.enabled:false}") boolean enabled) {
        this.jdbcTemplate = jdbcTemplate;
        this.dataSource = dataSource;
        this.enabled = enabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initializeDirectory() {
        if (!enabled) {
            verifyWithoutChangingAnything();
            return;
        }
        applyDirectory();
    }

    /**
     * Private so the only caller is the gate above and no other path can run DDL/DML without
     * checking the property. Wrapped in the cluster lock so concurrent instances do not both
     * run the seed; the statements are idempotent, so a failed lock logs and skips.
     */
    private void applyDirectory() {
        try (PostgresAdvisoryLock lock = PostgresAdvisoryLock
                .tryAcquire(dataSource, PostgresAdvisoryLock.PURPOSE_COOPERATING_AGENCIES, LOCK_PURPOSE)
                .orElse(null)) {
            if (lock == null) {
                log.info("Another instance is seeding the cooperating agency directory; this instance "
                        + "will not. The directory ends up identical either way.");
                return;
            }
            seedDirectory();
        } catch (Exception e) {
            log.warn("Failed to initialize the cooperating agencies directory ({}). Nothing further "
                    + "was changed by this instance.", e.getMessage());
        }
    }

    private void seedDirectory() {
        jdbcTemplate.execute("CREATE UNIQUE INDEX IF NOT EXISTS " + UNIQUE_INDEX
                + " ON cooperating_agencies (LOWER(name))");

        for (String name : DEFAULT_AGENCIES) {
            jdbcTemplate.update(
                    "INSERT INTO cooperating_agencies (name) VALUES (?) ON CONFLICT DO NOTHING", name);
        }

        Integer total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cooperating_agencies", Integer.class);
        log.info("cooperating_agencies directory is ready ({} agencies)", total);
    }

    private void verifyWithoutChangingAnything() {
        try {
            boolean indexPresent = SchemaVerification.relationExists(jdbcTemplate, UNIQUE_INDEX);
            Integer total = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM cooperating_agencies", Integer.class);
            if (indexPresent) {
                log.info("cooperating_agencies verified read-only: {} row(s), case-insensitive unique index "
                        + "present. Schema bootstrap is disabled, so nothing was changed.", total);
            } else {
                log.warn("The cooperating agencies unique index is MISSING and schema bootstrap is disabled "
                        + "(rpis.bootstrap.cooperating-agencies.enabled=false, environment variable "
                        + "RPIS_BOOTSTRAP_COOPERATING_AGENCIES_ENABLED). Apply {} to add it, or start once "
                        + "with that variable set to true. Nothing was changed by this instance.", MIGRATION_FILE);
            }
        } catch (Exception e) {
            log.warn("Could not verify the cooperating agencies directory ({}). Nothing was changed.",
                    e.getMessage());
        }
    }
}