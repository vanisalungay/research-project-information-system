package com.rpis.backend.controller;

import com.rpis.backend.dto.DocumentPdfRequest;
import com.rpis.backend.service.DocumentPdfService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Server-side PDF rendering for every proposal Download action, avoiding the
 * browser's automatic print headers/footers. Authentication is required by the
 * security chain's catch-all rule; the endpoint reads no record itself and renders
 * only the supplied HTML.
 */
@RestController
@RequestMapping("/api/documents")
@RequiredArgsConstructor
public class DocumentPdfController {

    private final DocumentPdfService documentPdfService;

    @PostMapping(value = "/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> pdf(@RequestBody DocumentPdfRequest request) {
        byte[] pdf = documentPdfService.render(request == null ? null : request.html());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                // The browser saves the file using the download attribute the frontend
                // sets; this header keeps the endpoint's own default name sane.
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"proposal.pdf\"")
                .body(pdf);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalidDocument(IllegalArgumentException error) {
        return ResponseEntity.badRequest().body(Map.of(
                "message", error.getMessage() == null ? "The document is invalid." : error.getMessage()));
    }
}
