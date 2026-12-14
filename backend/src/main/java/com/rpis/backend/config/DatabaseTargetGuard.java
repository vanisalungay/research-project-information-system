package com.rpis.backend.config;

import com.rpis.backend.util.DatabaseSafetyGuard;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;

/**
 * Verifies the live database target against {@code rpis.db.expected-name} before start-up
 * completes and refuses to start on a mismatch. The guard is read-only: it opens one
 * connection, reads its URL and closes it. Each profile declares its own expectation.
 */
@Slf4j
@Component
public class DatabaseTargetGuard implements InitializingBean {

    private final DataSource dataSource;
    private final String expectedDatabaseName;

    public DatabaseTargetGuard(DataSource dataSource,
            @Value("${rpis.db.expected-name:}") String expectedDatabaseName) {
        this.dataSource = dataSource;
        this.expectedDatabaseName = expectedDatabaseName;
    }

    @Override
    public void afterPropertiesSet() {
        if (expectedDatabaseName == null || expectedDatabaseName.isBlank()) {
            // Fail closed: a blank expectation is a configuration error, never an invitation
            // to skip the check and start against unverified data.
            throw new IllegalStateException(
                    "REFUSING TO START: rpis.db.expected-name is blank, so the target database cannot be "
                            + "verified. Set RPIS_DB_EXPECTED (for example RPIS_DB_EXPECTED=rpis_db) or "
                            + "remove the blank override so the configured default applies. Nothing was written.");
        }
        String actual = DatabaseSafetyGuard.requireExpectedDatabase(dataSource, expectedDatabaseName,
                "start the application");
        log.info("Database target verified: connected to {}, expected {}.", actual, expectedDatabaseName);
    }
}
