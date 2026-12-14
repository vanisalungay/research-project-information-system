package com.rpis.backend.storage;

import java.io.InputStream;
import java.util.Optional;

/**
 * Where uploaded documents live.
 *
 * <p>Stored paths are relative to the storage root with {@code /} separators. Historic
 * rows carry two shapes (some with a leading {@code uploads/}), so implementations must
 * accept both. The byte/stream interface allows non-filesystem backends; only
 * {@link LocalUploadStorage} is implemented today.
 */
public interface UploadStorage {

    /**
     * Stores content and returns the path relative to the storage root.
     *
     * <p>The original name is client-supplied and used only for its extension; the
     * stored name must never be the client's name.
     *
     * @param subdirectory a single-level folder such as {@code technology-maps}
     */
    String store(byte[] content, String subdirectory, String originalName);

    /**
     * Opens a stored file; returns {@link Optional#empty()} when blank, outside the
     * root or missing.
     */
    Optional<StoredUpload> open(String storedPath);

    boolean exists(String storedPath);

    /**
     * Removes a stored file.
     *
     * @return true when a file was removed
     */
    boolean delete(String storedPath);

    /** Short description of the configured location (for logs/health); no credentials. */
    String describe();

    /**
     * A readable stored file; the caller closes {@code content}.
     */
    record StoredUpload(String fileName, long size, InputStream content) {
    }
}
