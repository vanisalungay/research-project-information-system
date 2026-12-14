package com.rpis.backend.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

import java.util.Map;

/**
 * Turns a multipart rejection into the JSON error shape the frontend reads
 * ({@code {"error": "..."}}). The container rejects these requests before any controller
 * runs; application limits sit below the container ceilings, so this fires only beyond the
 * ceiling itself and still reports the largest accepted size.
 */
@Slf4j
@RestControllerAdvice
public class MultipartExceptionHandler {

    /** Kept in step with the Special Order limit, the largest upload the forms offer. */
    @Value("${rpis.special-order.max-size-mb:10}")
    private long maxFileSizeMb = 10;

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, String>> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        log.warn("Rejected an oversized multipart upload: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(Map.of("error", "The uploaded file is too large. The maximum accepted size is "
                        + maxFileSizeMb + " MB. Please upload a smaller file."));
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<Map<String, String>> handleMultipartError(MultipartException ex) {
        log.warn("Rejected a malformed multipart request: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", "The file upload could not be read. Please choose the file again."));
    }
}
