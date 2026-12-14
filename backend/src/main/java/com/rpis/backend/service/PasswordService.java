package com.rpis.backend.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

/**
 * Single place hashing and verifying account passwords with BCrypt (the
 * {@link PasswordEncoder} bean in {@code SecurityConfig}). Legacy plain-text rows still
 * verify and report {@link Verification#legacy() legacy} so callers replace them without
 * lockout, alongside {@link PasswordMigrationService}. Nothing here logs a password, hash
 * or comparison result; callers must log only the account id.
 */
@Slf4j
@Service
public class PasswordService {

    /** BCrypt hash shape; anything else is treated as legacy plain text. */
    private static final Pattern BCRYPT_HASH =
            Pattern.compile("^\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}$");

    private final PasswordEncoder passwordEncoder;

    public PasswordService(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    public boolean isHashed(String stored) {
        return stored != null && BCRYPT_HASH.matcher(stored).matches();
    }

    /** @throws IllegalArgumentException when the password is null or blank */
    public String hash(String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank()) {
            throw new IllegalArgumentException("A password is required.");
        }
        return passwordEncoder.encode(rawPassword);
    }

    public String hashIfPresent(String rawPassword) {
        return rawPassword == null || rawPassword.isBlank() ? null : passwordEncoder.encode(rawPassword);
    }

    /**
     * Checks a BCrypt hash with the encoder or compares a legacy plain-text value
     * directly; {@link Verification#legacy()} tells the caller to replace the stored value.
     */
    public Verification verify(String stored, String presented) {
        if (stored == null || presented == null) {
            return new Verification(false, false);
        }
        if (isHashed(stored)) {
            return new Verification(passwordEncoder.matches(presented, stored), false);
        }
        // Legacy plain-text row; compared without the encoder, the caller upgrades it.
        return new Verification(stored.equals(presented), true);
    }

    /**
     * @param matches whether the presented password is correct
     * @param legacy  whether the stored value was plain text and should be hashed
     */
    public record Verification(boolean matches, boolean legacy) {
    }
}
