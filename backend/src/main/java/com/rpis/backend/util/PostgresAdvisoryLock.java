package com.rpis.backend.util;

import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/**
 * A PostgreSQL advisory lock, so a start-up step that must happen once across a
 * cluster actually happens once.
 *
 * <p>Cross-instance races (synthetic seeding, password re-hashing) cannot be fixed
 * with a JVM lock; the lock must live in the shared database. The two-integer
 * {@code (classid, objid)} form namespaces it to this application: {@code classid} is
 * {@link #NAMESPACE} and {@code objid} comes from the {@code PURPOSE_*} constants.
 *
 * <p>{@code pg_try_advisory_lock} never blocks: an instance that cannot get the lock
 * moves on because another instance is doing the work. An unreachable database is
 * treated like contention and the step does not run.
 *
 * <p>Advisory locks belong to the session, so on {@link #close()} the same connection
 * is explicitly unlocked and destroyed (evicted from the pool) rather than returned
 * with the lock still held.
 *
 * <p>This is not a substitute for {@link DatabaseSafetyGuard}: the lock decides
 * <em>which instance</em> runs a step, the guard decides <em>which database</em> it
 * may run against.
 */
@Slf4j
public final class PostgresAdvisoryLock implements AutoCloseable {

    /** The {@code classid} half: ASCII "RPIS" as a 32-bit integer. */
    public static final int NAMESPACE = 0x52504953;

    public static final int PURPOSE_PASSWORD_MIGRATION = 1;

    public static final int PURPOSE_SYNTHETIC_SEED = 2;

    /**
     * Shared by every component that may create reference data (the default priority
     * agenda framework); private locks would still race on the same row.
     */
    public static final int PURPOSE_REFERENCE_DATA = 3;

    /**
     * Private to agency seeding so it never blocks the independent (also idempotent)
     * priority agenda seed.
     */
    public static final int PURPOSE_COOPERATING_AGENCIES = 4;

    public static final int PURPOSE_REVISION_DEADLINE_REMINDERS = 5;

    private final DataSource dataSource;
    private final Connection connection;
    private final int purpose;
    private final String purposeName;
    private boolean held = true;

    private PostgresAdvisoryLock(DataSource dataSource, Connection connection, int purpose, String purposeName) {
        this.dataSource = dataSource;
        this.connection = connection;
        this.purpose = purpose;
        this.purposeName = purposeName;
    }

    /**
     * Tries to take the lock without blocking.
     *
     * @return the held lock, or empty when another instance holds it; the caller must
     *         not run the step
     * @throws IllegalStateException when the lock could not be requested; treat as
     *                               contention and do not run the step
     */
    public static Optional<PostgresAdvisoryLock> tryAcquire(
            DataSource dataSource, int purpose, String purposeName) {
        Connection connection = null;
        try {
            connection = dataSource.getConnection();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT pg_try_advisory_lock(?, ?)")) {
                statement.setInt(1, NAMESPACE);
                statement.setInt(2, purpose);
                try (ResultSet resultSet = statement.executeQuery()) {
                    boolean acquired = resultSet.next() && resultSet.getBoolean(1);
                    if (!acquired) {
                        // Nothing was taken, so the connection can go straight back.
                        closeQuietly(connection);
                        return Optional.empty();
                    }
                }
            }
            log.info("Acquired the cluster lock for {} (namespace {}, purpose {}).",
                    purposeName, NAMESPACE, purpose);
            return Optional.of(new PostgresAdvisoryLock(dataSource, connection, purpose, purposeName));
        } catch (SQLException e) {
            closeQuietly(connection);
            throw new IllegalStateException(
                    "Could not request the cluster lock for " + purposeName + ": " + e.getMessage(), e);
        }
    }

    public boolean isHeld() {
        return held;
    }

    /**
     * Releases the lock and destroys the connection that held it. Idempotent; eviction
     * prevents an orphaned lock on a pooled session if unlock fails.
     */
    @Override
    public void close() {
        if (!held) {
            return;
        }
        held = false;
        try {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT pg_advisory_unlock(?, ?)")) {
                statement.setInt(1, NAMESPACE);
                statement.setInt(2, purpose);
                try (ResultSet resultSet = statement.executeQuery()) {
                    boolean released = resultSet.next() && resultSet.getBoolean(1);
                    if (!released) {
                        log.warn("The cluster lock for {} was no longer held when it was released; "
                                + "the session will be discarded.", purposeName);
                    }
                }
            }
            log.info("Released the cluster lock for {}.", purposeName);
        } catch (SQLException e) {
            log.warn("Could not release the cluster lock for {} explicitly ({}). The connection is "
                    + "being discarded, which releases any lock still held on it.",
                    purposeName, e.getMessage());
        } finally {
            evictAndClose();
        }
    }

    /**
     * {@code evictConnection} removes the checked-out connection from HikariCP so the
     * subsequent {@code close()} closes it for real instead of returning it to the pool.
     */
    private void evictAndClose() {
        try {
            if (dataSource instanceof HikariDataSource hikari) {
                hikari.evictConnection(connection);
            }
        } catch (RuntimeException e) {
            log.debug("Could not evict the lock connection from the pool: {}", e.getMessage());
        }
        closeQuietly(connection);
    }

    private static void closeQuietly(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException e) {
            log.debug("Could not close the lock connection: {}", e.getMessage());
        }
    }
}
