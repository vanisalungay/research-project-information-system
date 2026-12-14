package com.rpis.backend.storage;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Filesystem implementation of {@link UploadStorage}.
 *
 * <p>The root ({@code rpis.storage.upload-dir} / {@code RPIS_UPLOAD_DIR}) is resolved
 * to an absolute path once at start-up; the default {@code uploads} keeps historic
 * single-instance setups working.
 *
 * <p>{@link #resolve} is the single traversal guard: values escaping via {@code ..},
 * an absolute path or a drive letter resolve to nothing. Both historic row shapes
 * ({@code technology-maps/x.png} and {@code uploads/technology-maps/x.png}) are
 * accepted without a data migration.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "rpis.storage.type", havingValue = "local", matchIfMissing = true)
public class LocalUploadStorage implements UploadStorage {

    private static final String LEGACY_PREFIX = "uploads/";

    private final Path root;

    public LocalUploadStorage(@Value("${rpis.storage.upload-dir:uploads}") String uploadDir) {
        this.root = Paths.get(uploadDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            // Not fatal: the first write reports the problem with a clearer message than a
            // start-up failure would, and read-only operations do not need the directory.
            log.warn("Could not create the upload directory {}: {}", root, e.getMessage());
        }
        log.info("Upload storage: {} (absolute: {})", uploadDir, root);
    }

    @Override
    public String store(byte[] content, String subdirectory, String originalName) {
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("There is nothing to store.");
        }
        String folder = normalizeSubdirectory(subdirectory);
        String extension = extensionOf(originalName);

        try {
            Path directory = resolveInsideRoot(folder);
            if (directory == null) {
                throw new IllegalStateException("The upload directory is not usable.");
            }
            Files.createDirectories(directory);

            // A generated name, never the client's: two proponents uploading
            // "budget.pdf" must not collide, and a crafted name must not be able to
            // address a path.
            String storedName = UUID.randomUUID() + "_" + safeBaseName(originalName) + extension;
            Path target = directory.resolve(storedName).normalize();
            Files.write(target, content);
            return relative(target);
        } catch (IOException e) {
            throw new IllegalStateException("The file could not be stored.", e);
        }
    }

    @Override
    public Optional<StoredUpload> open(String storedPath) {
        Path resolved = resolve(storedPath);
        if (resolved == null) {
            return Optional.empty();
        }
        try {
            if (!Files.isRegularFile(resolved) || !Files.isReadable(resolved)) {
                return Optional.empty();
            }
            Path fileName = resolved.getFileName();
            return Optional.of(new StoredUpload(
                    fileName != null ? fileName.toString() : "document",
                    Files.size(resolved),
                    Files.newInputStream(resolved)));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    @Override
    public boolean exists(String storedPath) {
        Path resolved = resolve(storedPath);
        return resolved != null && Files.isRegularFile(resolved) && Files.isReadable(resolved);
    }

    @Override
    public boolean delete(String storedPath) {
        Path resolved = resolve(storedPath);
        if (resolved == null) {
            return false;
        }
        try {
            return Files.deleteIfExists(resolved);
        } catch (IOException e) {
            // A leftover file must never fail the request that cleared the reference to
            // it; the caller has already removed the reference.
            log.warn("Could not delete stored file {}: {}", resolved, e.getMessage());
            return false;
        }
    }

    @Override
    public String describe() {
        return "local:" + root;
    }

    public Path root() {
        return root;
    }

    /**
     * Turns a stored value into an absolute path, or {@code null} when blank or
     * outside the root.
     */
    private Path resolve(String storedPath) {
        if (storedPath == null || storedPath.isBlank()) {
            return null;
        }
        String cleaned = storedPath.replace('\\', '/').trim();
        // A stored value that already names the root must not be prefixed a second time.
        if (cleaned.startsWith(LEGACY_PREFIX)) {
            cleaned = cleaned.substring(LEGACY_PREFIX.length());
        }
        while (cleaned.startsWith("/")) {
            cleaned = cleaned.substring(1);
        }
        return resolveInsideRoot(cleaned);
    }

    private Path resolveInsideRoot(String relative) {
        if (relative == null || relative.isBlank()) {
            return null;
        }
        Path resolved = root.resolve(relative).normalize();
        // Fails closed for "..", an absolute path and a drive letter alike.
        return resolved.startsWith(root) ? resolved : null;
    }

    private String normalizeSubdirectory(String subdirectory) {
        if (subdirectory == null || subdirectory.isBlank()) {
            return "";
        }
        String cleaned = subdirectory.replace('\\', '/');
        while (cleaned.startsWith("/")) {
            cleaned = cleaned.substring(1);
        }
        while (cleaned.endsWith("/")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        int lastSlash = cleaned.lastIndexOf('/');
        if (lastSlash >= 0) {
            cleaned = cleaned.substring(lastSlash + 1);
        }
        return cleaned.replace("..", "");
    }

    private String extensionOf(String originalName) {
        String name = originalName == null ? "" : originalName.replace('\\', '/');
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "";
        }
        String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        // Only a short alphanumeric extension is carried over.
        return extension.matches("[a-z0-9]{1,10}") ? "." + extension : "";
    }

    private String safeBaseName(String originalName) {
        String name = originalName == null ? "" : originalName.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            name = name.substring(0, dot);
        }
        name = name.replaceAll("[^A-Za-z0-9._-]", "-");
        if (name.length() > 40) {
            name = name.substring(0, 40);
        }
        return name.isBlank() ? "file" : name;
    }

    private String relative(Path target) {
        return root.relativize(target).toString().replace('\\', '/');
    }
}
