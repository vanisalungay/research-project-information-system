package com.rpis.backend.dev.usability;

import com.rpis.backend.util.DatabaseSafetyGuard;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.util.List;
import java.util.Locale;

/**
 * Guards the usability seeder and cleanup. Requires the {@code usability} profile, the
 * database named exactly {@code rpis_usability}, and a local JDBC host so a misconfigured
 * remote host never receives synthetic data; {@code rpis_test} and URLs containing
 * {@code prod} are refused explicitly.
 */
@Component
@Profile("usability")
public class UsabilitySeedSafety {

    public static final String DATABASE_NAME = "rpis_usability";

    private static final List<String> LOCAL_HOST_MARKERS =
            List.of("localhost", "127.0.0.1", "[::1]", "::1");

    private final DataSource dataSource;
    private final Environment environment;

    public UsabilitySeedSafety(DataSource dataSource, Environment environment) {
        this.dataSource = dataSource;
        this.environment = environment;
    }

    /**
     * Validates the target and returns the verified database name.
     *
     * @param action what the caller is about to do, used in the failure message
     * @throws IllegalStateException when any isolation condition fails
     */
    public String requireIsolatedDatabase(String action) {
        if (!List.of(environment.getActiveProfiles()).contains("usability")) {
            throw new IllegalStateException(
                    "Refusing to " + action + ": the 'usability' profile is not active.");
        }

        String name = DatabaseSafetyGuard.currentDatabaseName(dataSource);
        if (name == null || name.isBlank()) {
            throw new IllegalStateException(
                    "Refusing to " + action + ": the database name could not be read.");
        }
        String normalizedName = name.trim().toLowerCase(Locale.ROOT);
        if (!DATABASE_NAME.equals(normalizedName)) {
            throw new IllegalStateException("Refusing to " + action + ": connected to database '"
                    + name + "', but only '" + DATABASE_NAME + "' may receive usability data.");
        }

        String url = DatabaseSafetyGuard.currentUrl(dataSource);
        String normalizedUrl = url == null ? "" : url.trim().toLowerCase(Locale.ROOT);
        if (normalizedUrl.contains("rpis_test")) {
            throw new IllegalStateException(
                    "Refusing to " + action + ": the JDBC URL targets rpis_test.");
        }
        if (normalizedUrl.contains("prod")) {
            throw new IllegalStateException(
                    "Refusing to " + action + ": the JDBC URL looks like a production target.");
        }
        boolean local = LOCAL_HOST_MARKERS.stream().anyMatch(normalizedUrl::contains);
        if (!local) {
            throw new IllegalStateException("Refusing to " + action
                    + ": the database is not local ("
                    + DatabaseSafetyGuard.describe(dataSource) + ").");
        }
        return name;
    }

    public String describeTarget() {
        return DatabaseSafetyGuard.describe(dataSource);
    }
}
