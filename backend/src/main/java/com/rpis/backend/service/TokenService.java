package com.rpis.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * Stateless bearer token {@code base64(userId:role:issuedAtMillis:tokenVersion:hmacSha256)};
 * shared instances need only the configured signing key and the account's database
 * {@code tokenVersion}. Signing out increments that version
 * ({@link com.rpis.backend.service.UserService#revokeTokens(Long)}), invalidating earlier
 * tokens everywhere. Defaults preserve the old compile-time key/lifetime so existing
 * tokens still validate; pre-versioning tokens are accepted as version 0 and survive
 * until the account's first sign-out.
 */
@Service
public class TokenService {

    private static final String ALGORITHM = "HmacSHA256";
    private static final String TOKEN_SEPARATOR = ":";
    private static final int TOKEN_PARTS = 5;
    /** Legacy format: userId:role:issuedAt:signature. */
    private static final int LEGACY_TOKEN_PARTS = 4;

    private final byte[] signingKey;
    private final long expirationTimeMs;

    public TokenService(
            @Value("${rpis.security.token-secret:RPIS_SUPER_SECURE_HMAC_SIGNING_KEY_2026_CHANGE_THIS_IN_PROD}") String secret,
            @Value("${rpis.security.token-ttl-ms:86400000}") long expirationTimeMs) {
        this.signingKey = secret.getBytes(StandardCharsets.UTF_8);
        this.expirationTimeMs = expirationTimeMs;
    }

    /**
     * Parsed once per request instead of three separate base64 decodes (validate + user id + role).
     * {@code versioned} is false for legacy tokens without a version segment (treated as 0).
     */
    public record ParsedToken(Long userId, String role, long issuedAtMillis,
                              int tokenVersion, boolean versioned, String signature) {
    }

    /** Version-0 overload for tests and callers that do not track a version. */
    public String generateToken(Long userId, String role) {
        return generateToken(userId, role, 0);
    }

    /** Sign-in passes the account's current version; the two-argument overload means version 0. */
    public String generateToken(Long userId, String role, int tokenVersion) {
        long timestamp = System.currentTimeMillis();
        String data = userId + TOKEN_SEPARATOR + role + TOKEN_SEPARATOR + timestamp
                + TOKEN_SEPARATOR + tokenVersion;
        String signature = hmacSha256(data);
        String rawToken = data + TOKEN_SEPARATOR + signature;
        return Base64.getEncoder().encodeToString(rawToken.getBytes(StandardCharsets.UTF_8));
    }

    /** Decodes without verifying signature or expiry; {@code null} when malformed. */
    public ParsedToken parse(String tokenStr) {
        if (tokenStr == null || tokenStr.isEmpty()) {
            return null;
        }
        try {
            String decoded = new String(Base64.getDecoder().decode(tokenStr), StandardCharsets.UTF_8);
            String[] parts = decoded.split(TOKEN_SEPARATOR);
            if (parts.length == LEGACY_TOKEN_PARTS) {
                return new ParsedToken(
                        Long.parseLong(parts[0]),
                        parts[1],
                        Long.parseLong(parts[2]),
                        0,
                        false,
                        parts[3]);
            }
            if (parts.length != TOKEN_PARTS) {
                return null;
            }
            return new ParsedToken(
                    Long.parseLong(parts[0]),
                    parts[1],
                    Long.parseLong(parts[2]),
                    Integer.parseInt(parts[3]),
                    true,
                    parts[4]);
        } catch (Exception e) {
            // Malformed tokens are expected client input, not an error worth a stack trace.
            return null;
        }
    }

    /**
     * Returns the parsed token only when the signature matches and it has not expired;
     * {@code null} otherwise. Decoding once halves the work per request.
     */
    public ParsedToken parseValid(String tokenStr) {
        ParsedToken parsed = parse(tokenStr);
        if (parsed == null) {
            return null;
        }
        if (System.currentTimeMillis() - parsed.issuedAtMillis() > expirationTimeMs) {
            return null;
        }
        // Legacy signed payloads have no version segment; adding one would reject them.
        String data = parsed.userId() + TOKEN_SEPARATOR + parsed.role() + TOKEN_SEPARATOR
                + parsed.issuedAtMillis()
                + (parsed.versioned() ? TOKEN_SEPARATOR + parsed.tokenVersion() : "");
        String expected = hmacSha256(data);
        // Constant-time comparison so a forged signature cannot be probed byte by byte.
        if (!MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                parsed.signature().getBytes(StandardCharsets.UTF_8))) {
            return null;
        }
        return parsed;
    }

    public boolean validateToken(String tokenStr) {
        return parseValid(tokenStr) != null;
    }

    public Long getUserIdFromToken(String tokenStr) {
        ParsedToken parsed = parse(tokenStr);
        return parsed != null ? parsed.userId() : null;
    }

    public String getRoleFromToken(String tokenStr) {
        ParsedToken parsed = parse(tokenStr);
        return parsed != null ? parsed.role() : null;
    }

    private String hmacSha256(String data) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            // Mac is not thread-safe, so create one per call.
            mac.init(new SecretKeySpec(signingKey, ALGORITHM));
            byte[] hash = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("Error computing HMAC signature", e);
        }
    }
}

