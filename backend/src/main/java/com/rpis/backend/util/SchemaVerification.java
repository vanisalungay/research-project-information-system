package com.rpis.backend.util;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Read-only PostgreSQL catalog checks for objects whose DDL belongs in
 * {@code backend/migration-*.sql}. Every method issues only a {@code SELECT} and fails
 * closed to {@code false}, so a caller can verify a database it must not modify.
 */
public final class SchemaVerification {

    public static final String SCHEMA = "public";

    private SchemaVerification() {
    }

    /**
     * True when a relation (table, view, index or sequence) exists. Uses
     * {@code to_regclass} with a bind parameter.
     */
    public static boolean relationExists(JdbcTemplate jdbcTemplate, String relationName) {
        try {
            String resolved = jdbcTemplate.queryForObject(
                    "SELECT to_regclass(?)::text", String.class, SCHEMA + "." + relationName);
            return resolved != null && !resolved.isBlank();
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean constraintExists(JdbcTemplate jdbcTemplate, String constraintName) {
        try {
            Integer found = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM pg_constraint WHERE conname = ? AND connamespace = ?::regnamespace",
                    Integer.class, constraintName, SCHEMA);
            return found != null && found > 0;
        } catch (Exception e) {
            return false;
        }
    }
}
