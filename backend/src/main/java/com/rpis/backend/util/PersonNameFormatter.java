package com.rpis.backend.util;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Server-side person-name format: {@code Last Name, First Name, Middle Initial (optional),
 * Suffix (optional)}. Each name is title-cased while commas, periods, spaces, hyphens and
 * apostrophes are preserved; Roman-numeral suffixes (II, III, IV) stay upper case while
 * "JR." becomes "Jr.".
 *
 * <p>Mirrors {@code src/utils/personName.js} so requests bypassing the browser are stored
 * in the same form. Formatting is idempotent.
 */
public final class PersonNameFormatter {

    /** Roman-numeral suffixes keep capitals; "Jr" is title-cased. */
    private static final Pattern ROMAN_NUMERAL =
            Pattern.compile("(?i)^(i{1,3}|iv|v|vi{1,3}|ix|x)$");

    /** One run of letters, accents included. */
    private static final Pattern LETTER_RUN = Pattern.compile("\\p{L}+");

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private PersonNameFormatter() {
    }

    /** Standard form of one name; null stays null and blank stays blank. */
    public static String format(String raw) {
        if (raw == null) {
            return null;
        }
        String text = WHITESPACE.matcher(raw.trim()).replaceAll(" ");
        if (text.isEmpty()) {
            return "";
        }

        StringBuilder result = new StringBuilder();
        for (String segment : text.split(",")) {
            String trimmed = segment.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (result.length() > 0) {
                result.append(", ");
            }
            result.append(formatSegment(trimmed));
        }
        return result.toString();
    }

    /**
     * Formats one name per line (terminal report Project Team), preserving line structure
     * including blank lines.
     */
    public static String formatLines(String raw) {
        if (raw == null) {
            return null;
        }
        String[] lines = raw.split("\\R", -1);
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                result.append('\n');
            }
            result.append(format(lines[i]));
        }
        return result.toString();
    }

    private static String formatSegment(String segment) {
        String[] words = WHITESPACE.split(segment);
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (result.length() > 0) {
                result.append(' ');
            }
            result.append(formatWord(word));
        }
        return result.toString();
    }

    private static String formatWord(String word) {
        Matcher matcher = LETTER_RUN.matcher(word);
        StringBuilder result = new StringBuilder();
        int last = 0;
        while (matcher.find()) {
            result.append(word, last, matcher.start());
            String run = matcher.group();
            result.append(ROMAN_NUMERAL.matcher(run).matches()
                    ? run.toUpperCase(Locale.ROOT)
                    : titleCase(run));
            last = matcher.end();
        }
        result.append(word.substring(last));
        return result.toString();
    }

    private static String titleCase(String run) {
        return run.substring(0, 1).toUpperCase(Locale.ROOT)
                + run.substring(1).toLowerCase(Locale.ROOT);
    }
}
