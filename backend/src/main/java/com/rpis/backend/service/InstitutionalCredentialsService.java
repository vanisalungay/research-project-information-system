package com.rpis.backend.service;

import com.rpis.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Server-derived institutional credentials for administrator-created accounts: the browser
 * can never choose the address or temporary password. The address is given names run
 * together, a dot, then the surname at the institutional domain, lower-cased and stripped
 * of accents and punctuation. Standard and "First Last" name orders both resolve to the
 * same address, and an existing account's address is never re-derived.
 *
 * <p>The temporary password is {@code [first initial][surname]123}, returned once and
 * stored only as a BCrypt hash. Because the readable derivation is not secret, every such
 * account is created with {@code mustChangePassword} set.
 */
@Service
@RequiredArgsConstructor
public class InstitutionalCredentialsService {

    /**
     * The one accepted institutional domain; migration
     * {@code migration-fix-institutional-email-domain.sql} corrects accounts created with the
     * previous spelling.
     */
    public static final String INSTITUTIONAL_DOMAIN = "@msunaawan.edu.ph";

    private static final int MAX_SUFFIX = 9999;

    private static final String TEMPORARY_PASSWORD_SUFFIX = "123";

    /** Surname particles kept with the surname when splitting a name (e.g. {@code Dela Cruz}). */
    private static final java.util.Set<String> SURNAME_PARTICLES = java.util.Set.of(
            "de", "del", "dela", "delas", "dele", "la", "las", "los", "van", "von",
            "der", "den", "san", "santa", "sta", "mac");

    /** Name suffixes that are not middle names when splitting on commas. */
    private static final java.util.Set<String> SUFFIXES = java.util.Set.of(
            "jr", "sr", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x");

    private record NameParts(java.util.List<String> given, java.util.List<String> surname) {
    }

    private final UserRepository userRepository;

    public static boolean isInstitutionalAddress(String email) {
        if (email == null) {
            return false;
        }
        String value = email.trim().toLowerCase(Locale.ROOT);
        return value.endsWith(INSTITUTIONAL_DOMAIN);
    }

    /** Lower case, no diacritics, a-z and 0-9 only. */
    static String normalizePart(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("[\\u0300-\\u036f]", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
    }

    /**
     * Splits a name into given names and surname in either {@code Last, First, M., Jr.} or
     * legacy {@code First Last} order. With commas, components are surname, given names,
     * then middle initial or suffix; anything later is a suffix. Without a comma, the
     * surname is the last word plus directly preceding particles. Both orders yield the
     * same address.
     */
    static NameParts nameParts(String fullName) {
        String text = fullName == null ? "" : fullName.replaceAll("\\s+", " ").trim();
        if (text.isEmpty()) {
            return new NameParts(java.util.List.of(), java.util.List.of());
        }

        if (text.contains(",")) {
            String[] segments = text.split(",");
            java.util.List<String> surname = normalizedWords(segments[0]);
            java.util.List<String> given = segments.length > 1
                    ? normalizedWords(segments[1])
                    : new java.util.ArrayList<>();
            if (segments.length > 2) {
                String middle = segments[2].trim();
                if (!middle.isEmpty() && !SUFFIXES.contains(normalizePart(middle))) {
                    given.addAll(normalizedWords(middle));
                }
            }
            return new NameParts(given, surname);
        }

        java.util.List<String> parts = normalizedWords(text);
        if (parts.size() <= 1) {
            return new NameParts(java.util.List.of(), parts);
        }
        // Surname is the last word plus preceding particles; mirrors temporaryPasswordFor so
        // both name orders derive the same address.
        int surnameFrom = parts.size() - 1;
        while (surnameFrom > 0 && SURNAME_PARTICLES.contains(parts.get(surnameFrom - 1))) {
            surnameFrom--;
        }
        return new NameParts(parts.subList(0, surnameFrom),
                parts.subList(surnameFrom, parts.size()));
    }

    /** Given names run together, a dot, then the whole surname; both name orders resolve alike. */
    public static String localPart(String fullName) {
        NameParts parts = nameParts(fullName);
        String given = String.join("", parts.given());
        String surname = String.join("", parts.surname());
        if (given.isEmpty() && surname.isEmpty()) {
            return "";
        }
        if (given.isEmpty()) {
            return surname;
        }
        if (surname.isEmpty()) {
            return given;
        }
        return given + "." + surname;
    }

    private static java.util.List<String> normalizedParts(String fullName) {
        return normalizedWords(fullName);
    }

    private static java.util.List<String> normalizedWords(String value) {
        java.util.List<String> parts = new java.util.ArrayList<>();
        if (value == null) {
            return parts;
        }
        for (String word : value.trim().split("\\s+")) {
            String normalized = normalizePart(word);
            if (!normalized.isEmpty()) {
                parts.add(normalized);
            }
        }
        return parts;
    }

    /**
     * First letter of the first given name + whole surname + {@code 123}; the surname keeps
     * preceding particles. One-word names become initial + surname. Stored only as BCrypt.
     */
    public static String temporaryPasswordFor(String fullName) {
        String text = fullName == null ? "" : fullName.replaceAll("\\s+", " ").trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(
                    "A full name is required to generate a temporary password.");
        }

        // Comma order: the surname is the first component.
        if (text.contains(",")) {
            NameParts parts = nameParts(text);
            if (parts.surname().isEmpty()) {
                throw new IllegalArgumentException(
                        "A full name is required to generate a temporary password.");
            }
            String firstGiven = parts.given().isEmpty()
                    ? parts.surname().get(0)
                    : parts.given().get(0);
            StringBuilder password = new StringBuilder();
            password.append(firstGiven.charAt(0));
            for (String word : parts.surname()) {
                password.append(word);
            }
            password.append(TEMPORARY_PASSWORD_SUFFIX);
            return password.toString();
        }

        // Legacy order: the surname is the last word plus its particles.
        java.util.List<String> parts = normalizedParts(text);
        int surnameFrom = parts.size() - 1;
        while (surnameFrom > 0 && SURNAME_PARTICLES.contains(parts.get(surnameFrom - 1))) {
            surnameFrom--;
        }
        StringBuilder password = new StringBuilder();
        password.append(parts.get(0).charAt(0));
        for (int i = surnameFrom; i < parts.size(); i++) {
            password.append(parts.get(i));
        }
        password.append(TEMPORARY_PASSWORD_SUFFIX);
        return password.toString();
    }

    public static String emailFor(String fullName) {
        String local = localPart(fullName);
        return local.isEmpty() ? "" : local + INSTITUTIONAL_DOMAIN;
    }

    /** First free address for the name (2, 3, ... variants); the database is the authority. */
    @Transactional(readOnly = true)
    public String availableEmailFor(String fullName) {
        String local = localPart(fullName);
        if (local.isEmpty()) {
            throw new IllegalArgumentException(
                    "A full name is required to generate an institutional email address.");
        }
        for (int suffix = 1; suffix <= MAX_SUFFIX; suffix++) {
            String candidate = (suffix == 1 ? local : local + suffix) + INSTITUTIONAL_DOMAIN;
            // Normalized lookup: an account stored with an older capitalization still owns
            // its address, so a new account can never be issued a case-only variant of it.
            if (userRepository.findByNormalizedEmail(candidate).isEmpty()) {
                return candidate;
            }
        }
        throw new IllegalStateException(
                "Every email address derived from this name is already taken.");
    }

}