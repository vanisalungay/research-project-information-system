package com.rpis.backend.service;

import com.lowagie.text.pdf.PdfReader;
import com.rpis.backend.dto.DocumentTemplateResponse;
import com.rpis.backend.dto.DocumentTemplateVersionResponse;
import com.rpis.backend.model.DocumentTemplateType;
import com.rpis.backend.model.DocumentTemplateVersion;
import com.rpis.backend.model.User;
import com.rpis.backend.model.UserRoles;
import com.rpis.backend.repository.DocumentTemplateVersionRepository;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.security.CurrentUser;
import com.rpis.backend.storage.UploadStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The three dynamically managed templates: each Dean's endorsement letter template,
 * the institutional Line-Item Budget form, and the institutional Special Order form.
 *
 * <h2>Scope and authorization</h2>
 * A template's identity is {@code template_type + owner_key}. The LIB and Special Order
 * templates are institutional ({@code INSTITUTIONAL}); the endorsement template is
 * per-Dean ({@code USER:<id>}), so one Dean replacing theirs never touches another's.
 * The role checks live here and not only in the frontend: a Dean can only manage their
 * own endorsement template, the RPS Administrator alone the LIB, the Chancellor's Office
 * alone the Special Order. Viewing is the same as managing for the endorsement and SO
 * templates; the LIB form is readable by any authenticated account because every
 * Proponent has to download it.
 *
 * <h2>Versioning</h2>
 * A replacement deactivates the current row and inserts the next version in one locked
 * transaction, so a scope never has two active versions and the superseded file is
 * never deleted or overwritten. Previously issued documents do not reference this table
 * at all: issued endorsement letters keep their own stored files and versions, completed
 * LIB uploads hang off the proposal, and issued Special Orders keep their own
 * {@code soFilePath}. Replacing a template therefore cannot change any of them.
 *
 * <h2>Initial upload</h2>
 * A scope starts empty: nothing is seeded on read. The authorized user uploads the
 * initial PDF, which becomes version 1 and the active template. The active template is
 * only reported when its stored file is actually accessible, so a row whose file has
 * disappeared is treated as "no active template" (the manager can upload a new one)
 * instead of surfacing an opaque preview failure.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentTemplateService {

    /** The upload ceiling shared by all three templates. */
    public static final long MAX_FILE_SIZE_BYTES = 10L * 1024 * 1024;

    /** The scope key of the two institutional templates. */
    public static final String INSTITUTIONAL = "INSTITUTIONAL";

    private static final String PDF = "application/pdf";
    private static final byte[] PDF_MAGIC = { 0x25, 0x50, 0x44, 0x46, 0x2d };

    private final DocumentTemplateVersionRepository repository;
    private final UploadStorage uploadStorage;
    private final CurrentUser currentUser;
    private final UserRepository userRepository;
    private final TransactionTemplate transactionTemplate;

    // ==================== READ ====================

    /** Every template the caller may see. */
    public List<DocumentTemplateResponse> listVisible() {
        Long userId = currentUser.requireUserId();
        String role = currentUser.getRole();
        List<DocumentTemplateType> types = new ArrayList<>();
        // The LIB form is downloaded by every Proponent, so every signed-in account
        // may read it.
        types.add(DocumentTemplateType.LIB);
        if (isRole(role, UserRoles.DEAN)) {
            types.add(DocumentTemplateType.DEAN_ENDORSEMENT);
        }
        if (isRole(role, UserRoles.OC)) {
            types.add(DocumentTemplateType.SPECIAL_ORDER);
        }
        List<DocumentTemplateResponse> responses = new ArrayList<>();
        for (DocumentTemplateType type : types) {
            responses.add(get(type, userId));
        }
        return responses;
    }

    /** One template scope with its version history. */
    public DocumentTemplateResponse get(DocumentTemplateType type) {
        return get(type, currentUser.requireUserId());
    }

    private DocumentTemplateResponse get(DocumentTemplateType type, Long userId) {
        Scope scope = scopeForView(type, userId);
        DocumentTemplateVersion active = activeRow(type, scope.ownerKey());
        List<DocumentTemplateVersion> all = repository
                .findByTemplateTypeAndOwnerKeyOrderByVersionNumberDesc(type, scope.ownerKey());
        DocumentTemplateResponse response = DocumentTemplateResponse.of(type, scope.ownerKey(),
                active, all.size(), canManage(type, currentUser.getRole()));
        // A scope with an active version whose stored PDF is gone is not an empty scope:
        // it is reported as a retrieval problem, so the screen shows the error and (for a
        // manager) the replacement action instead of pretending no template exists.
        if (active != null && !uploadStorage.exists(active.getStoredPath())) {
            log.warn("The active template {} version {} points at a missing file {}.", type,
                    active.getVersionNumber(), active.getStoredPath());
            response.setActiveFileMissing(true);
        }
        response.setVersions(all.stream().map(DocumentTemplateVersionResponse::of).toList());
        return response;
    }

    /** The active file, for preview ({@code download=false}) and download. */
    public StoredTemplate openActive(DocumentTemplateType type) {
        Scope scope = scopeForView(type, currentUser.requireUserId());
        DocumentTemplateVersion active = activeRow(type, scope.ownerKey());
        if (active == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "No active " + type.getLabel() + " template has been uploaded yet.");
        }
        if (!uploadStorage.exists(active.getStoredPath())) {
            // Situation C: the record exists but the file does not. Say so - never let it
            // read as "nothing uploaded yet", and never invent an empty state.
            log.warn("The active template {} version {} points at a missing file {}.", type,
                    active.getVersionNumber(), active.getStoredPath());
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, missingFileMessage(type));
        }
        return open(active);
    }

    private static String missingFileMessage(DocumentTemplateType type) {
        return "The active " + type.getLabel()
                + " template file is missing from the server. Upload or replace the template,"
                + " and contact the system administrator if it persists.";
    }

    /** A preserved older version, still readable after many replacements. */
    public StoredTemplate openVersion(DocumentTemplateType type, Integer versionNumber) {
        Scope scope = scopeForView(type, currentUser.requireUserId());
        DocumentTemplateVersion version = repository
                .findFirstByTemplateTypeAndOwnerKeyAndVersionNumber(type, scope.ownerKey(),
                        versionNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Template version " + versionNumber + " does not exist."));
        return open(version);
    }

    // ==================== REPLACE ====================

    /**
     * Replaces the active template of a scope with a new, validated PDF.
     *
     * <p>The file is validated before anything is stored or changed: a missing or
     * non-PDF upload, one over 10 MB, an unreadable, encrypted or multi-page file, or -
     * for the endorsement template - a page that is not a single upright A4 sheet is
     * refused with an explanation and no change is made. The previous version stays on
     * disk and in the history, marked inactive.</p>
     */
    public DocumentTemplateResponse replace(DocumentTemplateType type, MultipartFile file) {
        Scope scope = scopeForManage(type, currentUser.requireUserId());
        byte[] bytes = validate(file, type);
        String originalName = fileNameOf(file);

        String storedPath;
        try {
            storedPath = uploadStorage.store(bytes, type.getStorageFolder(), originalName);
        } catch (RuntimeException e) {
            throw new IllegalStateException(
                    "The template file could not be stored. Please try again.", e);
        }

        Long uploaderId = currentUser.getUserId();
        String uploaderName = uploaderName(uploaderId);

        DocumentTemplateVersion saved;
        try {
            saved = transactionTemplate.execute(status -> {
                Optional<DocumentTemplateVersion> current =
                        repository.findActiveForUpdate(type, scope.ownerKey());
                current.ifPresent(row -> {
                    row.setActive(false);
                    // Flushed before the insert so the partial unique index never sees
                    // two active rows of the same scope, even momentarily.
                    repository.saveAndFlush(row);
                });
                int nextVersion = repository
                        .findFirstByTemplateTypeAndOwnerKeyOrderByVersionNumberDesc(type,
                                scope.ownerKey())
                        .map(row -> row.getVersionNumber() + 1)
                        .orElse(1);
                DocumentTemplateVersion row = new DocumentTemplateVersion();
                row.setTemplateType(type);
                row.setOwnerKey(scope.ownerKey());
                row.setTemplateName(type.getDefaultTemplateName());
                row.setVersionNumber(nextVersion);
                row.setOriginalFileName(originalName);
                row.setStoredPath(storedPath);
                row.setContentType(PDF);
                row.setFileSize((long) bytes.length);
                row.setUploadedByUserId(uploaderId);
                row.setUploadedByName(uploaderName);
                row.setSystemDefault(false);
                row.setActive(true);
                return repository.saveAndFlush(row);
            });
        } catch (DataIntegrityViolationException e) {
            uploadStorage.delete(storedPath);
            throw new IllegalStateException(
                    "Another replacement of this template was saved at the same time. "
                            + "Reload the page and try again.", e);
        } catch (RuntimeException e) {
            uploadStorage.delete(storedPath);
            throw e;
        }
        if (saved == null) {
            uploadStorage.delete(storedPath);
            throw new IllegalStateException("The template could not be saved. Please try again.");
        }
        return get(type, uploaderId);
    }

    // ==================== ISSUANCE ====================

    /**
     * The bytes of the Dean's active custom endorsement template, or {@code null} when
     * they have none (or still have the system default), in which case the built-in
     * layout is used exactly as before.
     *
     * <p>This is a read-only path used while issuing an endorsement letter: it never
     * seeds a row, and a storage or database problem falls back to the built-in layout
     * with a warning rather than blocking the endorsement.</p>
     */
    public byte[] activeDeanTemplate(Long deanId) {
        if (deanId == null) {
            return null;
        }
        try {
            DocumentTemplateVersion active = repository
                    .findFirstByTemplateTypeAndOwnerKeyAndActiveTrueOrderByVersionNumberDesc(
                            DocumentTemplateType.DEAN_ENDORSEMENT, userScope(deanId))
                    .orElse(null);
            if (active == null || active.isSystemDefault()) {
                return null;
            }
            return readBytes(active);
        } catch (DataAccessException e) {
            log.warn("Could not read the active endorsement template of Dean {}: {}", deanId,
                    e.getMessage());
            return null;
        }
    }

    // ==================== SCOPES AND ROLES ====================

    private record Scope(String ownerKey, Long userId) {
    }

    static String userScope(Long userId) {
        return "USER:" + userId;
    }

    private static boolean isRole(String role, String wanted) {
        return role != null && role.equalsIgnoreCase(wanted);
    }

    private static boolean canManage(DocumentTemplateType type, String role) {
        return switch (type) {
            case DEAN_ENDORSEMENT -> isRole(role, UserRoles.DEAN);
            case LIB -> isRole(role, UserRoles.RPS_ADMIN);
            case SPECIAL_ORDER -> isRole(role, UserRoles.OC);
        };
    }

    /** The scope the caller may read, or 403. */
    private Scope scopeForView(DocumentTemplateType type, Long userId) {
        String role = currentUser.getRole();
        if (type.isPerOwner()) {
            // A Dean's endorsement template belongs to that Dean alone.
            return scopeForManage(type, userId);
        }
        if (type == DocumentTemplateType.SPECIAL_ORDER && !isRole(role, UserRoles.OC)) {
            throw forbidden("Only the Chancellor's Office can access the Special Order template.");
        }
        // The LIB form is consumed by every Proponent.
        return new Scope(INSTITUTIONAL, null);
    }

    /** The scope the caller may replace, or 403. */
    private Scope scopeForManage(DocumentTemplateType type, Long userId) {
        String role = currentUser.getRole();
        if (type.isPerOwner()) {
            if (!isRole(role, UserRoles.DEAN)) {
                throw forbidden("Only a Dean can manage the Dean Endorsement Letter template.");
            }
            return new Scope(userScope(userId), userId);
        }
        if (type == DocumentTemplateType.LIB && !isRole(role, UserRoles.RPS_ADMIN)) {
            throw forbidden("Only the RPS Administrator can replace the Line-Item Budget template.");
        }
        if (type == DocumentTemplateType.SPECIAL_ORDER && !isRole(role, UserRoles.OC)) {
            throw forbidden("Only the Chancellor's Office can replace the Special Order template.");
        }
        if (type != DocumentTemplateType.LIB && type != DocumentTemplateType.SPECIAL_ORDER) {
            throw forbidden("You are not allowed to manage this template.");
        }
        return new Scope(INSTITUTIONAL, null);
    }

    private static ResponseStatusException forbidden(String message) {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, message);
    }

    // ==================== ACTIVE TEMPLATE ====================

    /**
     * The active row of the scope, whatever the state of its file. Callers decide how to
     * report a row whose stored file is missing: an empty scope and an orphaned active
     * version are different situations and must not share the empty-state message.
     */
    private DocumentTemplateVersion activeRow(DocumentTemplateType type, String ownerKey) {
        return repository
                .findFirstByTemplateTypeAndOwnerKeyAndActiveTrueOrderByVersionNumberDesc(type,
                        ownerKey)
                .orElse(null);
    }

    // ==================== VALIDATION ====================

    /** Checks the upload and returns its bytes; every failure is a readable 400. */
    private byte[] validate(MultipartFile file, DocumentTemplateType type) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Choose a PDF file to upload.");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException(sizeMessage(type));
        }
        String name = fileNameOf(file);
        if (!name.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            throw new IllegalArgumentException(
                    "The template must be a PDF file (.pdf). The selected file is \"" + name + "\".");
        }
        String declared = file.getContentType();
        if (!declaredContentTypeAllowed(declared)) {
            throw new IllegalArgumentException(
                    "The template must be a PDF file. The selected file is reported as \""
                            + declared + "\".");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException(
                    "The selected file could not be read. Choose it again and retry.", e);
        }
        if (bytes.length == 0) {
            throw new IllegalArgumentException("Choose a PDF file to upload.");
        }
        if (bytes.length > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException(sizeMessage(type));
        }
        if (!startsWithPdfMagic(bytes)) {
            throw new IllegalArgumentException(
                    "This file is not a valid PDF. Its extension is .pdf, but its content is "
                            + "something else.");
        }

        PdfReader reader = null;
        try {
            reader = new PdfReader(bytes);
            if (reader.isEncrypted()) {
                throw new IllegalArgumentException(
                        "This PDF is password-protected. Upload an unprotected PDF so the "
                                + "system can read it.");
            }
            int pages = reader.getNumberOfPages();
            if (pages < 1) {
                throw new IllegalArgumentException("This PDF has no pages.");
            }
            if (type == DocumentTemplateType.DEAN_ENDORSEMENT) {
                String problem = EndorsementLetterService.templateProblem(reader);
                if (problem != null) {
                    throw new IllegalArgumentException(problem);
                }
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "This file could not be read as a PDF. It may be damaged or not a PDF at all.",
                    e);
        } finally {
            if (reader != null) {
                reader.close();
            }
        }
        return bytes;
    }

    private static String sizeMessage(DocumentTemplateType type) {
        return "The " + type.getLabel() + " template must be 10 MB or smaller.";
    }

    /** Tolerates a browser that sends nothing or the generic binary type. */
    private static boolean declaredContentTypeAllowed(String declared) {
        if (declared == null || declared.isBlank()) {
            return true;
        }
        String value = declared.toLowerCase(Locale.ROOT).split(";")[0].trim();
        return value.equals(PDF)
                || value.equals("application/x-pdf")
                || value.equals("application/octet-stream")
                || value.equals("binary/octet-stream");
    }

    private static boolean startsWithPdfMagic(byte[] bytes) {
        if (bytes.length < PDF_MAGIC.length) {
            return false;
        }
        for (int i = 0; i < PDF_MAGIC.length; i++) {
            if (bytes[i] != PDF_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    private static String fileNameOf(MultipartFile file) {
        String name = file == null ? null : file.getOriginalFilename();
        if (name == null || name.isBlank()) {
            return "template.pdf";
        }
        String cleaned = name.replace('\\', '/');
        cleaned = cleaned.substring(cleaned.lastIndexOf('/') + 1).trim();
        return cleaned.isEmpty() ? "template.pdf" : cleaned;
    }

    // ==================== FILE ACCESS ====================

    public record StoredTemplate(String storedLocation, String downloadName, String contentType,
            UploadStorage.StoredUpload stored) {

        public long size() {
            return stored.size();
        }
    }

    private StoredTemplate open(DocumentTemplateVersion version) {
        UploadStorage.StoredUpload stored = uploadStorage.open(version.getStoredPath())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "The template file is no longer available."));
        String contentType = version.getContentType() == null || version.getContentType().isBlank()
                ? PDF : version.getContentType();
        return new StoredTemplate(version.getStoredPath(),
                headerFileName(version.getOriginalFileName()), contentType, stored);
    }

    private byte[] readBytes(DocumentTemplateVersion version) {
        UploadStorage.StoredUpload stored = uploadStorage.open(version.getStoredPath()).orElse(null);
        if (stored == null) {
            log.warn("The active template {} version {} points at a missing file {}.",
                    version.getTemplateType(), version.getVersionNumber(), version.getStoredPath());
            return null;
        }
        try (InputStream in = stored.content()) {
            return in.readAllBytes();
        } catch (IOException e) {
            log.warn("The active template {} version {} could not be read: {}",
                    version.getTemplateType(), version.getVersionNumber(), e.getMessage());
            return null;
        }
    }

    /** A name safe for a quoted Content-Disposition header. */
    private static String headerFileName(String name) {
        String value = name == null || name.isBlank() ? "template.pdf" : name;
        value = value.replace("\\", "_").replace("\"", "_").replace("\r", "_").replace("\n", "_");
        return value;
    }

    private String uploaderName(Long userId) {
        if (userId == null) {
            return null;
        }
        return userRepository.findById(userId)
                .map(User::getName)
                .filter(name -> name != null && !name.isBlank())
                .orElse("User " + userId);
    }

    /** Published for the controller's role echo and tests. */
    public boolean canManage(DocumentTemplateType type) {
        return canManage(type, currentUser.getRole());
    }
}
