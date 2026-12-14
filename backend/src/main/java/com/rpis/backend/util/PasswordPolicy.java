package com.rpis.backend.util;

import java.util.ArrayList;
import java.util.List;

/**
 * The authoritative password policy for every user-chosen password in RPIS.
 *
 * <p>The browser mirrors the rules live (src/utils/passwordPolicy.js), but this class is
 * the authority for registration, password change, admin reset and first-login change.
 * Server-generated temporary passwords are deliberately exempt: they are short-lived,
 * name-derived and must be replaced before other actions.
 *
 * <p>Rules: at least eight characters, upper-case, lower-case, digit and symbol. The
 * lower-case rule is kept from the earlier control. Nothing here logs or exposes the
 * submitted password; messages name only the missing requirement.
 */
public final class PasswordPolicy {

    public static final int MINIMUM_LENGTH = 8;

    private PasswordPolicy() {
    }

    /** Missing requirements in interface order; empty means acceptable. */
    public static List<String> violations(String password) {
        String value = password == null ? "" : password;
        List<String> missing = new ArrayList<>();

        if (value.length() < MINIMUM_LENGTH) {
            missing.add("at least 8 characters");
        }

        boolean upper = false;
        boolean lower = false;
        boolean digit = false;
        boolean symbol = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isUpperCase(c)) {
                upper = true;
            } else if (Character.isLowerCase(c)) {
                lower = true;
            } else if (Character.isDigit(c)) {
                digit = true;
            } else {
                symbol = true;
            }
        }
        if (!upper) {
            missing.add("at least one uppercase letter (A-Z)");
        }
        if (!lower) {
            missing.add("at least one lowercase letter (a-z)");
        }
        if (!digit) {
            missing.add("at least one number (0-9)");
        }
        if (!symbol) {
            missing.add("at least one special character or symbol");
        }

        return List.copyOf(missing);
    }

    public static boolean isValid(String password) {
        return violations(password).isEmpty();
    }

    /**
     * Throws with a requirement-only message when unacceptable; the password itself is
     * never in the message.
     */
    public static void requireValid(String password) {
        List<String> missing = violations(password);
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException(
                    "The password must include " + String.join(", ", missing) + ".");
        }
    }
}
