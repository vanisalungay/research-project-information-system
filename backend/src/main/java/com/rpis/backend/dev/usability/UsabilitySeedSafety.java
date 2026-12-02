package com.rpis.backend.dev.usability;

import com.rpis.backend.util.DatabaseSafetyGuard;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.util.List;
import java.util.Locale;

/**
 * The last line of defence around the usability seeder and cleanup.
 *
 * <p>Three independent conditions must hold before either routine touches a row:</p>
 * <ol>
 *   <li>the {@code usability} Spring profile is active (these beans do not even exist
 *       under any other profile, but the check is repeated defensively);</li>
 *   <li>the connected database is named exactly {@code rpis_usability};</li>
 *   <li>the JDBC URL points at the local machine, so a misconfigured remote host can
 *       never receive synthetic usability data.</li>
 * </ol>
 *
 * <p>{@code rpis_db}, {@code rpis_test} and anything with {@code prod} in its URL are
 * refused explicitly rather than by omission.</p>
 */
@Component
@Profile("usability")
public class UsabilitySeedSafety {

    /** The only database the seeder and cleanup are permitted to operate on. */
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

    /** Describes the verified target for logs and the seed report. */
    public String describeTarget() {
        return DatabaseSafetyGuard.describe(dataSource);
    }
}
