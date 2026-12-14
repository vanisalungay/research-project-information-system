package com.rpis.backend.dto;

import lombok.Data;

/**
 * Administrative payload for creating a Dean account or assigning the Dean role to an
 * existing account. RPS_ADMIN only; the service refuses any role other than Dean.
 * When {@code userId} is supplied, the Dean role is assigned to that account and the
 * password is ignored.
 */
@Data
public class DeanAccountRequest {

    /** Existing account to promote to Dean. Null = create a new account. */
    private Long userId;

    /** Required when creating a new account. */
    private String name;

    /** Required when creating a new account. */
    private String email;

    /** Required when creating a new account. */
    private String password;

    private String designation;

    private String assignedCollege;

    /** APPROVED (active) or INACTIVE (deactivated). */
    private String status;
}
