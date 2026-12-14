package com.rpis.backend.util;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;

/**
 * Refuses to let a data-writing bootstrap step run against the wrong database.
 *
 * <p>Reads the live connection metadata rather than configuration properties, so an
 * overridden property cannot fool it. Nothing here writes, truncates or drops
 * anything.
 */
public final class DatabaseSafetyGuard {

    private DatabaseSafetyGuard() {
    }

    /** The only database tests and synthetic data may write to; anything else is production. */
    public static final String TEST_DATABASE_MARKER = "rpis_test";

    /** Returns the JDBC URL the data source is actually connected to. */
    public static String currentUrl(DataSource dataSource) {
        if (dataSource == null) {
            throw new IllegalStateException("No DataSource is available to verify the target database.");
        }
        try (Connection connection = dataSource.getConnection()) {
            return connection.getMetaData().getURL();
        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Could not read the database URL to verify the target database: " + e.getMessage(), e);
        }
    }

    /** True when the connected URL contains {@code marker} (case-insensitive). */
    public static boolean targetsDatabase(DataSource dataSource, String marker) {
        if (marker == null || marker.isBlank()) {
            return false;
        }
        String url = currentUrl(dataSource);
        return url != null && url.toLowerCase().contains(marker.toLowerCase());
    }

    /**
     * Fails with 403 unless connected to the isolated test database; returns the URL
     * for logging.
     */
    public static String requireTestDatabase(DataSource dataSource, String action) {
        String url = currentUrl(dataSource);
        if (url == null || !url.toLowerCase().contains(TEST_DATABASE_MARKER)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Refusing to " + action + ": this step may only run against the isolated '"
                            + TEST_DATABASE_MARKER + "' database, but the application is connected to '"
                            + url + "'. Nothing was written.");
        }
        return url;
    }

    /** Trims the URL to the database name so credentials are never logged. */
    public static String describe(DataSource dataSource) {
        String url = currentUrl(dataSource);
        if (url == null) {
            return "<unknown>";
        }
        int slash = url.lastIndexOf('/');
        return slash >= 0 && slash < url.length() - 1 ? url.substring(slash + 1) : url;
    }

    /**
     * Fails unless the live connection reports the expected database. An empty
     * expectation disables the check.
     */
    public static String requireExpectedDatabase(DataSource dataSource, String expectedDatabaseName, String action) {
        String actual = currentDatabaseName(dataSource);
        if (expectedDatabaseName == null || expectedDatabaseName.isBlank()) {
            return actual;
        }
        if (!expectedDatabaseName.equalsIgnoreCase(actual)) {
            throw new IllegalStateException(
                    "REFUSING TO " + action.toUpperCase(Locale.ROOT) + ": the live connection reports database \""
                            + actual + "\" but this configuration expects \"" + expectedDatabaseName
                            + "\". Nothing was written. Fix RPIS_DB_URL (or RPIS_DB_EXPECTED) before starting.");
        }
        return actual;
    }

    /**
     * Reads {@code current_database()} from the server rather than parsing the JDBC URL,
     * whose extra parameters (for example {@code ?sslmode=require}) would break a name
     * comparison.
     */
    public static String currentDatabaseName(DataSource dataSource) {
        if (dataSource == null) {
            throw new IllegalStateException("No DataSource is available to verify the target database.");
        }
        try (Connection connection = dataSource.getConnection();
                java.sql.Statement statement = connection.createStatement();
                java.sql.ResultSet rows = statement.executeQuery("SELECT current_database()")) {
            return rows.next() ? rows.getString(1) : null;
        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Could not read current_database() to verify the target database: " + e.getMessage(), e);
        }
    }
}
