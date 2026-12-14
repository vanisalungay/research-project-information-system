package com.rpis.backend.service;

import com.rpis.backend.model.User;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.storage.UploadStorage;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

/**
 * Addressed through the authenticated user's account id from the token, never the
 * request, so one account cannot access another's signature. Images are validated by
 * actual content (only real PNG/JPEG within size/dimension limits; rejects SVG, HTML,
 * executables); stored files use a generated name under uploads/signatures/.
 */
@Service
@RequiredArgsConstructor
public class UserSignatureService {

    private static final String SIGNATURES_SUBDIRECTORY = "signatures";

    public static final long MAX_FILE_BYTES = 2L * 1024 * 1024;

    public static final int MAX_DIMENSION = 4000;

    private static final Set<String> ALLOWED_FORMATS = Set.of("png", "jpeg", "jpg");

    private static final String UNSUPPORTED_MESSAGE =
            "Only PNG and JPEG signature images are supported.";
    private static final String UNREADABLE_MESSAGE =
            "The selected file is not a readable image.";

    private final UserRepository userRepository;
    private final UploadStorage uploadStorage;

    private static final String SIGNATURES_FOLDER = "signatures";

    /** The previous file is removed only after the new one is stored and the row updated. */
    @Transactional
    public User saveSignature(Long userId, MultipartFile file) {
        User user = getUser(userId);

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Please draw or choose a signature image first.");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("The signature image is larger than the 2 MB limit.");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalStateException("The signature image could not be read.");
        }

        ImageInfo image = readImageInfo(bytes);
        String extension = "jpeg".equals(image.format()) ? "jpg" : image.format();
        // The extension is the only part of the client name carried over.
        String stored = uploadStorage.store(bytes, SIGNATURES_SUBDIRECTORY, "signature." + extension);

        String previousPath = user.getSignatureFilePath();
        user.setSignatureFileName(originalName(file, extension));
        user.setSignatureFilePath(stored);
        User saved = userRepository.save(user);

        deleteStoredFile(previousPath);
        return saved;
    }

    /** Content-based validation, so the stored type cannot be spoofed by file name or MIME type. */
    private ImageInfo readImageInfo(byte[] bytes) {
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (stream == null) {
                throw new IllegalArgumentException(UNREADABLE_MESSAGE);
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException(UNSUPPORTED_MESSAGE);
            }

            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName() == null
                        ? ""
                        : reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!ALLOWED_FORMATS.contains(format)) {
                    throw new IllegalArgumentException(UNSUPPORTED_MESSAGE);
                }
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1) {
                    throw new IllegalArgumentException(UNREADABLE_MESSAGE);
                }
                if (width > MAX_DIMENSION || height > MAX_DIMENSION) {
                    throw new IllegalArgumentException("The signature image is larger than "
                            + MAX_DIMENSION + " x " + MAX_DIMENSION + " pixels.");
                }
                return new ImageInfo(format, width, height);
            } catch (IOException e) {
                throw new IllegalArgumentException(UNREADABLE_MESSAGE);
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw new IllegalArgumentException(UNREADABLE_MESSAGE);
        }
    }

    /** Display only: strips directory parts and caps length so a crafted upload cannot store a path. */
    private String originalName(MultipartFile file, String extension) {
        String fallback = "signature." + extension;
        String original = file.getOriginalFilename();
        if (original == null || original.isBlank()) {
            return fallback;
        }
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        if (name.isEmpty()) {
            return fallback;
        }
        return name.length() > 255 ? name.substring(0, 255) : name;
    }

    /** Returns {@code null} when none is stored or the file is unreadable (empty state instead of failure). */
    public SignatureFile loadSignature(Long userId) {
        User user = getUser(userId);
        String storedPath = user.getSignatureFilePath();
        if (storedPath == null || storedPath.isBlank()) {
            return null;
        }

        UploadStorage.StoredUpload stored = uploadStorage.open(storedPath).orElse(null);
        if (stored == null) {
            return null;
        }
        String fileName = user.getSignatureFileName();
        if (fileName == null || fileName.isBlank()) {
            fileName = stored.fileName();
        }
        return new SignatureFile(
                new InputStreamResource(stored.content()),
                fileName,
                contentTypeFor(stored.fileName()));
    }

    @Transactional
    public void deleteSignature(Long userId) {
        User user = getUser(userId);
        String storedPath = user.getSignatureFilePath();
        user.setSignatureFileName(null);
        user.setSignatureFilePath(null);
        userRepository.save(user);
        deleteStoredFile(storedPath);
    }

    /** Storage stays inside its root, and a leftover file never fails the request. */
    private void deleteStoredFile(String storedPath) {
        if (storedPath == null || storedPath.isBlank()) {
            return;
        }
        uploadStorage.delete(storedPath);
    }

    private MediaType contentTypeFor(String storedName) {
        String name = storedName == null ? "" : storedName.toLowerCase(Locale.ROOT);
        return name.endsWith(".jpg") || name.endsWith(".jpeg")
                ? MediaType.IMAGE_JPEG
                : MediaType.IMAGE_PNG;
    }

    private User getUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }

    public record SignatureFile(Resource resource, String fileName, MediaType contentType) {
    }

    private record ImageInfo(String format, int width, int height) {
    }
}
