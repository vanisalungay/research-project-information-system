package com.rpis.backend.dto;

import lombok.Data;

/**
 * The body of a password change. No account identifier is accepted: the account is
 * taken from the authenticated principal.
 */
@Data
public class ChangePasswordRequest {

    private String currentPassword;

    private String newPassword;

    /** Repeated so a typo cannot lock the account out. */
    private String confirmPassword;
}