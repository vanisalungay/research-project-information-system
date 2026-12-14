package com.rpis.backend.dev.usability;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.rpis.backend.storage.UploadStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bookkeeping tables so cleanup deletes exactly what the seed created:
 * {@code usability_seed_registry} (run guard), {@code usability_seed_rows} (inserted row ids by
 * table), and {@code usability_seed_files} (document paths written through {@link UploadStorage}).
 * They live only in {@code rpis_usability} and are created here rather than in {@code schema.sql}
 * so the copied schema is untouched; combined with the seeder's re-run guard, execution is
 * idempotent.
 */
@Component
@Profile("usability")
class UsabilitySeedStore {

    static final String BATCH_KEY = "rpis-usability-v1";

    private static final String CREATE_REGISTRY = """
            CREATE TABLE IF NOT EXISTS usability_seed_registry (
                batch_key    VARCHAR(120) PRIMARY KEY,
                generated_at TIMESTAMP    NOT NULL,
                summary      TEXT
            )""";

    private static final String CREATE_ROWS = """
            CREATE TABLE IF NOT EXISTS usability_seed_rows (
                batch_key VARCHAR(120) NOT NULL,
                entity    VARCHAR(60)  NOT NULL,
                row_id    BIGINT       NOT NULL,
                PRIMARY KEY (batch_key, entity, row_id)
            )""";

    private static final String CREATE_FILES = """
            CREATE TABLE IF NOT EXISTS usability_seed_files (
                batch_key VARCHAR(120)  NOT NULL,
                file_path VARCHAR(500)  NOT NULL,
                PRIMARY KEY (batch_key, file_path)
            )""";

    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    record Credential(String role, String status, String name, String email, String password,
            String note) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final UploadStorage uploadStorage;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);
    private final Path credentialsFile;
    private final Path reportFile;

    private final List<Object[]> pendingRows = new ArrayList<>();
    private final List<Object[]> pendingFiles = new ArrayList<>();

    UsabilitySeedStore(JdbcTemplate jdbcTemplate, UploadStorage uploadStorage,
            @Value("${rpis.usability.credentials-file:usability-credentials.local.txt}")
            String credentialsPath,
            @Value("${rpis.usability.seed-report-file:usability-seed-report.local.json}")
            String reportPath) {
        this.jdbcTemplate = jdbcTemplate;
        this.uploadStorage = uploadStorage;
        this.credentialsFile = Paths.get(credentialsPath).toAbsolutePath().normalize();
        this.reportFile = Paths.get(reportPath).toAbsolutePath().normalize();
    }

    /** Creates any missing bookkeeping table. */
    void ensureSchema() {
        jdbcTemplate.execute(CREATE_REGISTRY);
        jdbcTemplate.execute(CREATE_ROWS);
        jdbcTemplate.execute(CREATE_FILES);
    }

    boolean alreadySeeded() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM usability_seed_registry WHERE batch_key = ?",
                Integer.class, BATCH_KEY);
        return count != null && count > 0;
    }

    void registerRow(String entity, Long rowId) {
        if (rowId != null) {
            pendingRows.add(new Object[] {BATCH_KEY, entity, rowId});
        }
    }

    void registerFile(String path) {
        if (path != null && !path.isBlank()) {
            pendingFiles.add(new Object[] {BATCH_KEY, path});
        }
    }

    void flushRegistrations() {
        if (!pendingRows.isEmpty()) {
            jdbcTemplate.batchUpdate(
                    "INSERT INTO usability_seed_rows (batch_key, entity, row_id) "
                            + "VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                    pendingRows);
            pendingRows.clear();
        }
        if (!pendingFiles.isEmpty()) {
            jdbcTemplate.batchUpdate(
                    "INSERT INTO usability_seed_files (batch_key, file_path) "
                            + "VALUES (?, ?) ON CONFLICT DO NOTHING",
                    pendingFiles);
            pendingFiles.clear();
        }
    }

    /** Marks the batch complete; called last, inside the seeding transaction. */
    void recordBatch(String summary) {
        jdbcTemplate.update(
                "INSERT INTO usability_seed_registry (batch_key, generated_at, summary) "
                        + "VALUES (?, ?, ?)",
                BATCH_KEY, LocalDateTime.now(), summary);
    }

    List<Long> rowIds(String entity) {
        return jdbcTemplate.queryForList(
                "SELECT row_id FROM usability_seed_rows WHERE batch_key = ? AND entity = ?",
                Long.class, BATCH_KEY, entity);
    }

    boolean hasRows(String entity) {
        return !rowIds(entity).isEmpty();
    }

    List<String> files() {
        return jdbcTemplate.queryForList(
                "SELECT file_path FROM usability_seed_files WHERE batch_key = ?",
                String.class, BATCH_KEY);
    }

    Map<String, Long> rowCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        jdbcTemplate.query(
                "SELECT entity, count(*) AS total FROM usability_seed_rows "
                        + "WHERE batch_key = ? GROUP BY entity ORDER BY entity",
                resultSet -> {
                    counts.put(resultSet.getString("entity"), resultSet.getLong("total"));
                },
                BATCH_KEY);
        return counts;
    }

    int deleteFiles() {
        int deleted = 0;
        for (String path : files()) {
            try {
                if (uploadStorage.delete(path)) {
                    deleted++;
                }
            } catch (RuntimeException ignored) {
                // A file that cannot be deleted must not abort database cleanup.
            }
        }
        return deleted;
    }

    /** Removes files left behind by a seeding transaction that rolled back. */
    void deleteRegisteredFile(String path) {
        if (path != null && !path.isBlank()) {
            uploadStorage.delete(path);
        }
    }

    /** Called after rows and files are gone, so a subsequent seed starts clean. */
    void clearRegistry() {
        jdbcTemplate.update("DELETE FROM usability_seed_rows WHERE batch_key = ?", BATCH_KEY);
        jdbcTemplate.update("DELETE FROM usability_seed_files WHERE batch_key = ?", BATCH_KEY);
        jdbcTemplate.update("DELETE FROM usability_seed_registry WHERE batch_key = ?", BATCH_KEY);
    }

    /** Writes the git-ignored credential sheet for the local synthetic accounts. */
    void writeCredentials(Map<String, Object> header, List<Credential> credentials)
            throws IOException {
        StringBuilder text = new StringBuilder();
        text.append("RPIS / PRISM - LOCAL USABILITY TESTING CREDENTIALS\n");
        text.append("=================================================\n");
        text.append("SYNTHETIC DATA ONLY. These accounts exist only in the rpis_usability\n");
        text.append("database on this machine. Do not reuse these passwords anywhere else.\n");
        text.append("This file is ignored by git; do not commit or share it.\n\n");
        header.forEach((key, value) ->
                text.append(String.format("%-22s %s%n", key + ":", value)));
        text.append('\n');
        text.append(String.format("%-12s %-9s %-28s %-40s %-16s%n",
                "ROLE", "STATUS", "NAME", "EMAIL", "PASSWORD"));
        text.append("-".repeat(110)).append('\n');
        for (Credential credential : credentials) {
            text.append(String.format("%-12s %-9s %-28s %-40s %-16s%n",
                    credential.role(), credential.status(), truncate(credential.name(), 28),
                    credential.email(), credential.password()));
            if (credential.note() != null && !credential.note().isBlank()) {
                text.append("             note: ").append(credential.note()).append('\n');
            }
        }
        text.append('\n').append("Every proponent account shares the password shown above.\n");
        text.append("Generated: ").append(TIMESTAMP.format(LocalDateTime.now())).append('\n');

        createParentDirectories();
        Files.writeString(credentialsFile, text.toString(), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    void writeReport(Map<String, Object> report) throws IOException {
        createParentDirectories();
        objectMapper.writeValue(reportFile.toFile(), report);
    }

    String credentialsLocation() {
        return credentialsFile.toString();
    }

    String reportLocation() {
        return reportFile.toString();
    }

    void deleteArtefacts() {
        try {
            Files.deleteIfExists(credentialsFile);
        } catch (IOException ignored) {
            // The stale file can be removed by hand; it does not block the cleanup.
        }
        try {
            Files.deleteIfExists(reportFile);
        } catch (IOException ignored) {
        }
    }

    private void createParentDirectories() throws IOException {
        if (credentialsFile.getParent() != null) {
            Files.createDirectories(credentialsFile.getParent());
        }
        if (reportFile.getParent() != null) {
            Files.createDirectories(reportFile.getParent());
        }
    }

    private static String truncate(String value, int width) {
        if (value == null) {
            return "";
        }
        return value.length() <= width ? value : value.substring(0, width - 1) + "…";
    }
}
