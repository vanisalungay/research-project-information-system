package com.rpis.backend.security;

import com.rpis.backend.model.Proposal;
import com.rpis.backend.model.UserRoles;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;

/**
 * Resolves the caller from the Spring Security context established by
 * {@code TokenAuthenticationFilter}. Authorization must use this server-side
 * identity, never a user id supplied by the frontend.
 */
@Component
public class CurrentUser {

    private static final String PROPONENT = UserRoles.PROPONENT;

    /**
     * Roles authorized to see the university-wide proposal set. The Dean is
     * deliberately absent (college-scoped); any role not on this allow-list fails
     * closed to own-records-only access.
     */
    private static final Set<String> PRIVILEGED_ROLES = Set.of(
            UserRoles.RPS_ADMIN, UserRoles.RPS_STAFF, UserRoles.OVCRIGE, UserRoles.OVCAF,
            UserRoles.REC, UserRoles.OC);

    /**
     * Proposal statuses OVCAF may read; earlier stages must not be reachable by id.
     */
    public static final Set<String> OVCAF_VISIBLE_STATUSES = Set.of(
            "FOR_OVCAF_APPROVAL",
            "APPROVED",
            "FOR_OC_APPROVAL",
            "READY_FOR_RELEASE",
            "RELEASED",
            "RETURNED",
            "REJECTED");

    public Long getUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof Long id) {
            return id;
        }
        if (principal instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    public Long requireUserId() {
        Long userId = getUserId();
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }
        return userId;
    }

    public String getRole() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return null;
        }
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            String value = authority.getAuthority();
            if (value != null && value.startsWith("ROLE_")) {
                return value.substring("ROLE_".length());
            }
        }
        return null;
    }

    public boolean isProponent() {
        String role = getRole();
        return role != null && PROPONENT.equalsIgnoreCase(role);
    }

    public boolean isPrivileged() {
        String role = getRole();
        return role != null && PRIVILEGED_ROLES.contains(role.toUpperCase());
    }

    /**
     * Proponents may only reach their own proposals; other authorized roles keep
     * the broad access required by the review/approval workflow.
     */
    public void requireAccessTo(Proposal proposal) {
        // OVCAF only reviews proposals that reached its stage; an early-stage record is
        // treated as not accessible even when its id is guessed.
        if (UserRoles.OVCAF.equalsIgnoreCase(getRole())) {
            String status = proposal != null && proposal.getStatus() != null
                    ? proposal.getStatus().toUpperCase(java.util.Locale.ROOT)
                    : null;
            if (status == null || !OVCAF_VISIBLE_STATUSES.contains(status)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "This proposal is not available for OVCAF review.");
            }
            return;
        }
        if (!isProponent()) {
            return;
        }
        Long userId = requireUserId();
        Long ownerId = proposal != null && proposal.getProponent() != null
                ? proposal.getProponent().getId()
                : null;
        if (ownerId == null || !ownerId.equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not authorized to access this proposal.");
        }
    }

    public void requireSelf(Long userId) {
        if (userId == null || !userId.equals(requireUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not authorized to access this resource.");
        }
    }

    /**
     * Allows the account owner or a privileged review/administrative role; prevents
     * arbitrary callers from reading or updating another account by changing the id.
     */
    public void requireSelfOrPrivileged(Long userId) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not authorized to access this resource.");
        }
        if (isPrivileged()) {
            return;
        }
        if (!userId.equals(requireUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not authorized to access this resource.");
        }
    }
}
