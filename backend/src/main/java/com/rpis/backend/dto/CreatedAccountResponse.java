package com.rpis.backend.dto;

import com.rpis.backend.model.User;
import lombok.Data;

/**
 * The one response that ever carries a temporary password: returned once by the
 * create-account endpoint, never by account reads, lists or login.
 */
@Data
public class CreatedAccountResponse {

    private User user;

    private String email;

    private String temporaryPassword;

    private boolean emailAdjusted;

    private boolean mustChangePassword;

    /**
     * True when an existing account was reused. A reused account keeps its password, so
     * {@link #temporaryPassword} is null.
     */
    private boolean accountReused;

    /** Builds the response, never serializing the stored hash. */
    public static CreatedAccountResponse of(
            User user, String email, String temporaryPassword, boolean emailAdjusted) {
        return of(user, email, temporaryPassword, emailAdjusted, false);
    }

    public static CreatedAccountResponse of(User user, String email, String temporaryPassword,
            boolean emailAdjusted, boolean accountReused) {
        CreatedAccountResponse response = new CreatedAccountResponse();
        // The password field is WRITE_ONLY on the entity, so the stored hash is never
        // serialized; do NOT null it here. Mutating the account would mark a managed row
        // dirty and, inside a surrounding transaction, fail the not-null column.
        response.setUser(user);
        response.setEmail(email);
        response.setTemporaryPassword(temporaryPassword);
        response.setEmailAdjusted(emailAdjusted);
        response.setAccountReused(accountReused);
        response.setMustChangePassword(user != null && Boolean.TRUE.equals(user.getMustChangePassword()));
        return response;
    }
}