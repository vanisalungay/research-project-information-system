package com.rpis.backend.model;

/**
 * The canonical role vocabulary of RPIS. Every role comparison, security rule,
 * token claim and database value uses these constants so Spring Security rules
 * and service-level checks cannot drift apart.
 *
 * <p>{@link #DEAN} is deliberately not named {@code RPS_DEAN}: the Dean is an
 * independent academic office with no RPS privilege. It is absent from
 * {@code CurrentUser.PRIVILEGED_ROLES} and {@code FileController.UNRESTRICTED_ROLES},
 * and its authority is limited to the endorsement workflow for its assigned
 * college.
 *
 * <p>These values are stored verbatim in {@code users.role} and embedded in the
 * bearer token, so changing one requires a matching data migration (see
 * {@code backend/migration-rename-dean-role.sql}).
 */
public final class UserRoles {

    private UserRoles() {
    }

    /** Faculty Proponent: submits proposals and reaches only their own records. */
    public static final String PROPONENT = "PROPONENT";

    /**
     * RPS administrator: account management, master data, endorsement letter
     * settings.
     */
    public static final String RPS_ADMIN = "RPS_ADMIN";

    /** RPS staff: completeness review and monitoring. */
    public static final String RPS_STAFF = "RPS_STAFF";

    /** Dean / Department Chair; authority is limited to its college's endorsement requests. */
    public static final String DEAN = "DEAN";

    /** Office of the Vice Chancellor for Research, Innovation and Extension. */
    public static final String OVCRIGE = "OVCRIGE";

    /** Office of the Vice Chancellor for Administration and Finance. */
    public static final String OVCAF = "OVCAF";

    /** Research Ethics Committee. */
    public static final String REC = "REC";

    /** Office of the Chancellor. */
    public static final String OC = "OC";
}
