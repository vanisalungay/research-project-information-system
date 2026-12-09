package com.rpis.backend.controller;

import com.rpis.backend.dto.DocumentTemplateResponse;
import com.rpis.backend.dto.DocumentTemplateVersionResponse;
import com.rpis.backend.model.DocumentTemplateType;
import com.rpis.backend.service.DocumentTemplateService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/**
 * The dynamically managed templates: each Dean's endorsement letter template, the
 * institutional Line-Item Budget form and the institutional Special Order form.
 *
 * <p>Route-level authorization is declared in {@code SecurityConfig} and the ownership
 * and role rules are enforced again in {@link DocumentTemplateService}, so a
 * hand-crafted request cannot read or replace another Dean's template. Files are only
 * ever served through these endpoints - never by a path the client can guess - and each
 * read re-checks the caller before opening the stored file.</p>
 */
@RestController
@RequestMapping("/api/document-templates")
@RequiredArgsConstructor
public class DocumentTemplateController {

    private final DocumentTemplateService documentTemplateService;

    // ==================== READ ====================

    /** The templates the authenticated caller may see. */
    @GetMapping
    public ResponseEntity<List<DocumentTemplateResponse>> list() {
        return ResponseEntity.ok(documentTemplateService.listVisible());
    }

    /** One template scope: the active version, its metadata and the version history. */
    @GetMapping("/{type}")
    public ResponseEntity<DocumentTemplateResponse> get(@PathVariable String type) {
        return ResponseEntity.ok(documentTemplateService.get(DocumentTemplateType.fromSlug(type)));
    }

    /** The active version's version history, newest first. */
    @GetMapping("/{type}/versions")
    public ResponseEntity<List<DocumentTemplateVersionResponse>> versions(
            @PathVariable String type) {
        return ResponseEntity.ok(documentTemplateService.get(DocumentTemplateType.fromSlug(type))
                .getVersions());
    }

    /** The active file, displayed in the embedded viewer ({@code inline}). */
    @GetMapping("/{type}/preview")
    public ResponseEntity<InputStreamResource> preview(@PathVariable String type) {
        return stream(documentTemplateService.openActive(DocumentTemplateType.fromSlug(type)), false);
    }

    /** The active file as an attachment. */
    @GetMapping("/{type}/download")
    public ResponseEntity<InputStreamResource> download(@PathVariable String type) {
        return stream(documentTemplateService.openActive(DocumentTemplateType.fromSlug(type)), true);
    }

    /** A preserved older version, inline or as an attachment. */
    @GetMapping("/{type}/versions/{versionNumber}")
    public ResponseEntity<InputStreamResource> version(@PathVariable String type,
            @PathVariable Integer versionNumber,
            @RequestParam(name = "download", defaultValue = "false") boolean download) {
        return stream(documentTemplateService.openVersion(DocumentTemplateType.fromSlug(type),
                versionNumber), download);
    }

    // ==================== REPLACE ====================

    /**
     * Replaces the active template of a scope with a new PDF. The role and ownership
     * checks run here in the service, not only in the UI; the previous version is kept
     * and issued documents are not touched.
     */
    @PutMapping(value = "/{type}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentTemplateResponse> replace(@PathVariable String type,
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(documentTemplateService.replace(DocumentTemplateType.fromSlug(type),
                file));
    }

    // ==================== SUPPORT ====================

    private static ResponseEntity<InputStreamResource> stream(
            DocumentTemplateService.StoredTemplate template, boolean download) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION, (download ? "attachment" : "inline")
                        + "; filename=\"" + template.downloadName() + "\"")
                .contentLength(template.size())
                .contentType(MediaType.APPLICATION_PDF)
                .body(new InputStreamResource(template.stored().content()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", ex.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> handleConflict(IllegalStateException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", ex.getMessage()));
    }

    /** Carries the service's readable reason instead of Spring's empty default body. */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatus(ResponseStatusException ex) {
        String message = ex.getReason() == null || ex.getReason().isBlank()
                ? "This template request is not allowed." : ex.getReason();
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("error", message));
    }
}
