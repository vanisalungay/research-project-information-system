package com.rpis.backend.util;

import java.util.Locale;

/**
 * The single normalization for e-mail addresses before storing, comparing or looking up.
 *
 * <p>Auto-capitalization, trailing spaces and pasted non-breaking or zero-width characters
 * made byte-for-byte sign-in comparisons fail. Removes only invisible formatting and
 * letter case; nothing inside the address is rewritten, so invalid addresses stay invalid
 * and are refused by validation.
 */
public final class EmailNormalizer {

    private EmailNormalizer() {
    }

    /**
     * Normalized address, or {@code null} when there is none; blank returns "" (not null)
     * so callers can distinguish missing from empty.
     */
    public static String normalize(String email) {
        if (email == null) {
            return null;
        }
        String cleaned = email
                // A non-breaking space is not Character.isWhitespace, so strip() alone would
                // leave it attached to the address.
                .replace(' ', ' ')
                .replace(' ', ' ')
                .replace(' ', ' ')
                // Zero-width characters are invisible in the UI but are still characters in
                // the value. They can never be part of an address this system issues.
                .replace("​", "")
                .replace("‌", "")
                .replace("‍", "")
                .replace("﻿", "")
                .replace("⁠", "");
        // strip() removes the Unicode whitespace that trim() (<= U+0020) does not.
        return cleaned.strip().toLowerCase(Locale.ROOT);
    }

    public static String normalizeRole(String role) {
        if (role == null) {
            return null;
        }
        String cleaned = role.replace(' ', ' ').strip();
        return cleaned.isEmpty() ? null : cleaned.toUpperCase(Locale.ROOT);
    }
}
