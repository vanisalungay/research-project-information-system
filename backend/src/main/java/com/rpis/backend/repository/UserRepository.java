package com.rpis.backend.repository;

import com.rpis.backend.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);

    /**
     * The account whose stored address matches the normalized one, ignoring case and
     * surrounding whitespace. Older rows may predate normalization, so the stored value is
     * compared case-insensitively too.
     */
    @Query("SELECT u FROM User u WHERE LOWER(TRIM(u.email)) = :email")
    Optional<User> findByNormalizedEmail(@Param("email") String email);

    /**
     * Accounts holding the role via the primary column or the {@code user_roles} assignment
     * table. The primary-column branch keeps legacy rows usable; the assignment branch makes
     * additional roles (a Proponent appointed Dean) discoverable everywhere.
     */
    @Query("SELECT DISTINCT u FROM User u LEFT JOIN u.roleAssignments r "
            + "WHERE (UPPER(u.role) = :role OR UPPER(r) = :role) AND u.status = :status "
            + "ORDER BY u.name")
    List<User> findByAssignedRoleAndStatusOrderByNameAsc(
            @Param("role") String role, @Param("status") String status);

    @Query("SELECT DISTINCT u FROM User u LEFT JOIN u.roleAssignments r "
            + "WHERE (UPPER(u.role) = :role OR UPPER(r) = :role) "
            + "AND UPPER(u.assignedCollege) = UPPER(:college) AND u.status = :status "
            + "ORDER BY u.name")
    List<User> findByAssignedRoleAndCollegeAndStatusOrderByNameAsc(
            @Param("role") String role, @Param("college") String college,
            @Param("status") String status);

    @Query("SELECT DISTINCT u FROM User u LEFT JOIN u.roleAssignments r "
            + "WHERE (UPPER(u.role) = :role OR UPPER(r) = :role) "
            + "AND u.assignedCollege IS NULL AND u.status = :status "
            + "ORDER BY u.name")
    List<User> findByAssignedRoleWithoutCollegeAndStatusOrderByNameAsc(
            @Param("role") String role, @Param("status") String status);

    @Query("SELECT DISTINCT u FROM User u LEFT JOIN u.roleAssignments r "
            + "WHERE UPPER(u.role) = :role OR UPPER(r) = :role ORDER BY u.name")
    List<User> findByAssignedRoleOrderByNameAsc(@Param("role") String role);

    @Query("SELECT DISTINCT u FROM User u LEFT JOIN u.roleAssignments r "
            + "WHERE UPPER(u.role) IN :roles OR UPPER(r) IN :roles")
    List<User> findByAnyAssignedRoleIn(@Param("roles") List<String> roles);

    List<User> findByStatus(String status);

    List<User> findByRoleAndStatus(String role, String status);

    /**
     * The Dean accounts of one college, by name. Used to route an endorsement
     * request to the Dean authorized for its college.
     */
    List<User> findByRoleAndAssignedCollegeIgnoreCaseAndStatusOrderByNameAsc(
            String role, String assignedCollege, String status);

    /** Dean accounts with no college configured yet (institution-wide fallback). */
    List<User> findByRoleAndAssignedCollegeIsNullAndStatusOrderByNameAsc(String role, String status);

    List<User> findByRoleOrderByNameAsc(String role);

    /**
     * The accounts in any of the given roles. Lets a proposal status change notify only
     * the relevant accounts instead of loading the whole user table; backed by
     * {@code idx_users_role} (see migration-add-performance-indexes.sql).
     */
    List<User> findByRoleIn(List<String> roles);

    /**
     * Invalidates every bearer token issued to one account so far via an atomic
     * single-statement increment, keeping the counter accurate under concurrent sign-outs.
     * {@code clearAutomatically} matters for the sign-out request itself and for tests
     * sharing one persistence context: without it an already-loaded {@code User} would keep
     * the old version.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE User u SET u.tokenVersion = u.tokenVersion + 1 WHERE u.id = :id")
    int incrementTokenVersion(@Param("id") Long id);

    /**
     * Counts accounts whose stored password is still plain text, measuring the legacy
     * migration without loading the table. The regex deliberately matches
     * {@code PasswordService.BCRYPT_HASH}; {@code PasswordPlainTextCountTest} asserts they
     * agree so the query and migration cannot drift apart. {@code !=} avoids angle brackets;
     * PostgreSQL treats it identically to {@code &lt;&gt;}.
     */
    @Query(value = "SELECT COUNT(*) FROM users "
            + "WHERE password IS NOT NULL "
            + "AND btrim(password) != '' "
            + "AND password !~ '^\\$2[aby]\\$[0-9]{2}\\$[./A-Za-z0-9]{53}$'",
            nativeQuery = true)
    long countPlainTextPasswords();
}
