package com.rpis.backend.dto;

/**
 * Request body for {@code POST /api/documents/pdf}. The document's own {@code <title>}
 * supplies the PDF metadata title and is never drawn on a page.
 */
public record DocumentPdfRequest(String html) {
}
