package com.rpis.backend.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Server-side rule for percentages stored in a Quarterly Progress Report.
 *
 * <p>Persisted as numeric text only ("75", "75.5") in 0-100; legacy "80%" input is
 * still normalised so existing reports load. The Project Workplan AVERAGE TOTAL is the
 * mean of monthly percentages that have a value (blanks excluded from sum and divisor);
 * a client-sent total is always replaced by this calculation. Mirrors
 * {@code src/utils/percentageInput.js}.
 */
public final class PercentageValue {

    private static final BigDecimal MIN = BigDecimal.ZERO;
    private static final BigDecimal MAX = new BigDecimal("100");

    private PercentageValue() {
    }

    /**
     * Normalises one percentage; blank stays blank (an empty month is not 0).
     *
     * @param raw stored/request value, optionally with a trailing "%"
     * @param label field name used in the validation message
     */
    public static String normalize(String raw, String label) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim();
        if (value.endsWith("%")) {
            value = value.substring(0, value.length() - 1).trim();
        }
        if (value.isEmpty()) {
            return "";
        }
        BigDecimal number = parse(value, label);
        if (number.compareTo(MIN) < 0 || number.compareTo(MAX) > 0) {
            throw invalid(label);
        }
        return canonical(number);
    }

    /** True when blank or a valid percentage. */
    public static boolean isValid(String raw) {
        try {
            normalize(raw, "Percentage");
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * The AVERAGE TOTAL of a Project Workplan row; only non-blank months count and an
     * empty row yields "" rather than 0 or NaN. Rounded to two places, no trailing zeros.
     */
    public static String average(List<String> months) {
        if (months == null || months.isEmpty()) {
            return "";
        }
        BigDecimal sum = BigDecimal.ZERO;
        int count = 0;
        for (String month : months) {
            String normalized = normalize(month, "Monthly percentage");
            if (normalized.isEmpty()) {
                continue;
            }
            sum = sum.add(new BigDecimal(normalized));
            count++;
        }
        if (count == 0) {
            return "";
        }
        BigDecimal average = sum.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
        return canonical(average);
    }

    private static BigDecimal parse(String value, String label) {
        String number = value;
        if (number.startsWith(".")) {
            number = "0" + number;
        }
        if (number.endsWith(".")) {
            number = number.substring(0, number.length() - 1);
        }
        if (!number.matches("\\d+(?:\\.\\d+)?")) {
            throw invalid(label);
        }
        try {
            return new BigDecimal(number);
        } catch (NumberFormatException e) {
            throw invalid(label);
        }
    }

    private static String canonical(BigDecimal number) {
        BigDecimal stripped = number.stripTrailingZeros();
        if (stripped.scale() < 0) {
            stripped = stripped.setScale(0);
        }
        return stripped.toPlainString();
    }

    private static IllegalArgumentException invalid(String label) {
        return new IllegalArgumentException(
                (label == null || label.isBlank() ? "Percentage" : label)
                        + " must be a number from 0 to 100.");
    }
}
