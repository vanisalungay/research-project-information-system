package com.rpis.backend.service;

import com.rpis.backend.model.ActivityLog;
import com.rpis.backend.model.User;
import com.rpis.backend.model.UserRoles;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.util.EmailNormalizer;
import com.rpis.backend.util.PasswordPolicy;
import com.rpis.backend.util.PersonNameFormatter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final EmailService emailService;
    private final PasswordService passwordService;
    private final InstitutionalCredentialsService credentialsService;
    private final ActivityLogService activityLogService;

    /**
     * Lets the controller answer 403 for pending/rejected and 401 otherwise while the
     * password is verified in one place only.
     */
    public enum LoginStatus {
        OK, INVALID_CREDENTIALS, PENDING, REJECTED
    }

    public record LoginOutcome(User user, LoginStatus status) {
        static LoginOutcome refused(LoginStatus status) {
            return new LoginOutcome(null, status);
        }
    }

    /**
     * Off by default: demo accounts have published passwords and must never appear in a
     * real database. {@code application-dev.properties} enables them for local work.
     */
    @Value("${rpis.seed.default-users.enabled:false}")
    private boolean defaultUsersSeedingEnabled;

    public List<User> getAllUsers() {
        return userRepository.findAll();
    }

    public java.util.Optional<User> findByEmail(String email) {
        String normalized = EmailNormalizer.normalize(email);
        if (normalized == null || normalized.isBlank()) {
            return java.util.Optional.empty();
        }
        return userRepository.findByNormalizedEmail(normalized);
    }

    /**
     * Invalidates every token of the account by incrementing its token version in the
     * database; the authentication filter accepts a token only while its embedded version
     * matches, so the sign-out reaches every instance. Account-wide by design: a
     * per-session logout would require storing every issued token.
     */
    @Transactional
    public void revokeTokens(Long userId) {
        if (userId != null) {
            userRepository.incrementTokenVersion(userId);
        }
    }

    public List<User> getPendingUsers() {
        return userRepository.findByStatus("PENDING");
    }

    public User createUser(User user) {

        // The name is stored in the one RPIS format regardless of how the browser sent it.
        if (user.getName() != null) {
            user.setName(PersonNameFormatter.format(user.getName()));
        }

        // Address is derived server-side and deduplicated; the browser's preview is not trusted.
        user.setEmail(credentialsService.availableEmailFor(user.getName()));

        String role = EmailNormalizer.normalizeRole(user.getRole());
        if (role == null) {
            throw new IllegalArgumentException("Select the account role.");
        }
        // Public registration is the Faculty Proponent path only; other roles are provisioned
        // by an administrator so a self-registered account cannot choose its authority.
        if (!UserRoles.PROPONENT.equals(role)) {
            throw new IllegalArgumentException(
                    "Only a Faculty Proponent account may be registered here.");
        }
        user.setRole(role);
        user.assignRole(role);

        // Shared policy check and hashing happen here so a direct POST cannot skip them
        // and only a BCrypt hash is stored.
        PasswordPolicy.requireValid(user.getPassword());
        user.setPassword(passwordService.hash(user.getPassword()));

        user.setStatus("PENDING");
        user.setDateRegistered(java.time.LocalDate.now());
        user.setEmailVerified(false);

        return userRepository.save(user);
    }

    /**
     * Creates a staff account with server-generated institutional address and temporary
     * password; the credentials are returned once for the administrator to hand over.
     */
    public com.rpis.backend.dto.CreatedAccountResponse createStaffAccountWithGeneratedCredentials(User user) {
        if (user == null || user.getName() == null || user.getName().isBlank()) {
            throw new IllegalArgumentException("A full name is required.");
        }

        // Address and password are derived from the formatted name.
        user.setName(PersonNameFormatter.format(user.getName()));
        String email = credentialsService.availableEmailFor(user.getName());
        boolean adjusted = !email.equalsIgnoreCase(
                InstitutionalCredentialsService.emailFor(user.getName()));
        String temporaryPassword = InstitutionalCredentialsService.temporaryPasswordFor(user.getName());

        user.setEmail(EmailNormalizer.normalize(email));
        user.setPassword(temporaryPassword);
        user.setMustChangePassword(true);

        User saved = createStaffAccount(user);
        activityLogService.success(ActivityLog.ACTION_ACCOUNT_CREATED,
                ActivityLog.MODULE_USER_ACCOUNTS, "Created a new user account",
                saved.getName() + " (" + saved.getEmail() + ") was created with the role "
                        + saved.getRole() + ".");
        return com.rpis.backend.dto.CreatedAccountResponse.of(saved, email, temporaryPassword, adjusted);
    }

    /**
     * Verifies the current password before changing it, hashes the new one with BCrypt, and
     * clears the must-change flag so the account cannot skip the change.
     *
     * @return the account, with its stored hash removed by the caller
     */
    public User changePassword(Long userId, String currentPassword, String newPassword, String confirmPassword) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        if (currentPassword == null || currentPassword.isBlank()) {
            throw new IllegalArgumentException("Your current password is required.");
        }
        if (!passwordService.verify(user.getPassword(), currentPassword).matches()) {
            throw new IllegalArgumentException("Your current password is incorrect.");
        }

        validateNewPassword(newPassword, confirmPassword, currentPassword);

        user.setPassword(passwordService.hash(newPassword));
        user.setMustChangePassword(false);
        User saved = userRepository.save(user);
        // Only the fact that the password changed is recorded, never the password itself.
        activityLogService.success(ActivityLog.ACTION_PASSWORD_CHANGED,
                ActivityLog.MODULE_PROFILE, "Changed administrator password",
                "The password of " + saved.getName() + " (" + saved.getEmail() + ") was changed.");
        return saved;
    }

    /**
     * Adds the confirmation and difference checks on top of the shared {@link PasswordPolicy}.
     */
    static void validateNewPassword(String newPassword, String confirmPassword, String currentPassword) {
        PasswordPolicy.requireValid(newPassword);
        if (!newPassword.equals(confirmPassword)) {
            throw new IllegalArgumentException("The new password and its confirmation do not match.");
        }
        if (newPassword.equals(currentPassword)) {
            throw new IllegalArgumentException("The new password must be different from the current one.");
        }
    }

    public User requirePasswordChange(User user) {
        user.setMustChangePassword(true);
        return userRepository.save(user);
    }

    public User createStaffAccount(User user) {

        if (user.getName() != null) {
            user.setName(PersonNameFormatter.format(user.getName()));
        }

        user.setEmail(EmailNormalizer.normalize(user.getEmail()));
        if (user.getEmail() == null || user.getEmail().isBlank()) {
            throw new IllegalArgumentException("An email address is required.");
        }
        if (!InstitutionalCredentialsService.isInstitutionalAddress(user.getEmail())) {
            throw new IllegalArgumentException(
                    "Only MSU Naawan email addresses are allowed.");
        }

        if (userRepository.findByNormalizedEmail(user.getEmail()).isPresent()) {
            throw new IllegalArgumentException("Email already exists.");
        }

        // The Dean role carries an endorsement scope and is provisioned only by
        // DeanAccountService (validating caller, password/audit); this guard is the backstop.
        if (user.hasRole(UserRoles.DEAN)) {
            throw new IllegalArgumentException(
                    "The Dean role is provisioned by the Dean account service, which only an "
                            + "RPS administrator may use.");
        }

        user.setPassword(passwordService.hash(user.getPassword()));
        user.setStatus("APPROVED");
        user.setEmailVerified(true);
        user.setDateRegistered(java.time.LocalDate.now());
        String role = EmailNormalizer.normalizeRole(user.getRole());
        if (role == null) {
            throw new IllegalArgumentException("Select the account role.");
        }
        user.setRole(role);
        user.assignRole(role);

        return userRepository.save(user);
    }

    public User approveUser(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        user.setStatus("APPROVED");
        User saved = userRepository.save(user);
        emailService.sendApprovalEmail(saved.getEmail(), saved.getName());
        activityLogService.success(ActivityLog.ACTION_ACCOUNT_APPROVED,
                ActivityLog.MODULE_USER_ACCOUNTS, "Approved a user account",
                saved.getName() + " (" + saved.getEmail() + ") was approved and can sign in.");
        return saved;
    }

    public User rejectUser(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        user.setStatus("REJECTED");
        User saved = userRepository.save(user);
        emailService.sendRejectionEmail(saved.getEmail(), saved.getName());
        activityLogService.success(ActivityLog.ACTION_ACCOUNT_REJECTED,
                ActivityLog.MODULE_USER_ACCOUNTS, "Rejected a user account",
                saved.getName() + " (" + saved.getEmail() + ") was rejected.");
        return saved;
    }

    /**
     * Authenticates an account and reports why an attempt failed. The only place that
     * verifies a password. A legacy plain-text password is upgraded in place on success
     * (second migration path beside {@link PasswordMigrationService}). No branch logs the
     * password, stored value, or account existence.
     */
    public LoginOutcome login(String email, String password, String role) {
        String normalizedEmail = EmailNormalizer.normalize(email);
        String selectedRole = EmailNormalizer.normalizeRole(role);
        User user = normalizedEmail == null || normalizedEmail.isBlank()
                ? null
                : userRepository.findByNormalizedEmail(normalizedEmail).orElse(null);
        if (user == null) {
            // Indistinguishable from a wrong password so the endpoint cannot reveal which
            // addresses have accounts.
            return LoginOutcome.refused(LoginStatus.INVALID_CREDENTIALS);
        }
        if (!InstitutionalCredentialsService.isInstitutionalAddress(user.getEmail())) {
            return LoginOutcome.refused(LoginStatus.INVALID_CREDENTIALS);
        }

        // A role the account does not hold is refused exactly like a wrong password.
        boolean roleMatches = selectedRole != null && user.hasRole(selectedRole);
        PasswordService.Verification verification = passwordService.verify(user.getPassword(), password);

        if (!verification.matches() || !roleMatches) {
            return LoginOutcome.refused(LoginStatus.INVALID_CREDENTIALS);
        }

        if ("PENDING".equalsIgnoreCase(user.getStatus())) {
            return LoginOutcome.refused(LoginStatus.PENDING);
        }
        if ("REJECTED".equalsIgnoreCase(user.getStatus())) {
            return LoginOutcome.refused(LoginStatus.REJECTED);
        }
        if (!"APPROVED".equalsIgnoreCase(user.getStatus())) {
            return LoginOutcome.refused(LoginStatus.INVALID_CREDENTIALS);
        }

        if (verification.legacy()) {
            // Replace before the token is issued so a successful sign-in leaves the account hashed.
            upgradeLegacyPassword(user, password);
        }

        return new LoginOutcome(user, LoginStatus.OK);
    }

    /**
     * Failure must not block sign-in: the credentials were correct, and the next sign-in
     * retries the upgrade.
     */
    private void upgradeLegacyPassword(User user, String rawPassword) {
        try {
            user.setPassword(passwordService.hash(rawPassword));
            userRepository.save(user);
            log.info("Upgraded account {} to a hashed password.", user.getId());
        } catch (Exception e) {
            log.warn("Could not upgrade account {} to a hashed password: {}",
                    user.getId(), e.getMessage());
        }
    }

    /**
     * Synthetic seed data with published passwords, so it is opt-in via
     * {@code rpis.seed.default-users.enabled}.
     *
     * @throws IllegalStateException when called while disabled
     */
    public void seedUsers() {
        if (!defaultUsersSeedingEnabled) {
            throw new IllegalStateException(
                    "Default demo accounts are disabled (rpis.seed.default-users.enabled=false). "
                            + "Enable it only for local development.");
        }

        createIfNotExist(
                "Proponent User",
                "proponent@msunaawan.edu.ph",
                "proponentpassword1234",
                "PROPONENT");

        createIfNotExist(
                "RPS Staff",
                "rpsstaff@msunaawan.edu.ph",
                "rpsstaffpassword1234",
                "RPS_STAFF");

        createIfNotExist(
                "RPS Admin",
                "rpsadmin@msunaawan.edu.ph",
                "rpsadminpassword1234",
                "RPS_ADMIN");

        createIfNotExist(
                "OVCRIGE User",
                "ovcrige@msunaawan.edu.ph",
                "ovcrigepassword1234",
                "OVCRIGE");

        createIfNotExist(
                "REC User",
                "rec@msunaawan.edu.ph",
                "recpassword1234",
                "REC");

        createIfNotExist(
                "OVCAF User",
                "ovcaf@msunaawan.edu.ph",
                "ovcafpassword1234",
                "OVCAF");

        createIfNotExist(
                "OC User",
                "oc@msunaawan.edu.ph",
                "ocpassword1234",
                "OC");

        // Only rows actually missing a value are written; a populated database sees no writes.
        List<User> allUsers = userRepository.findAll();
        List<User> needingBackfill = allUsers.stream()
                .filter(u -> u.getStatus() == null
                        || u.getEmailVerified() == null
                        || u.getDateRegistered() == null)
                .toList();

        if (needingBackfill.isEmpty()) {
            log.info("Account bookkeeping is complete; nothing to backfill.");
            return;
        }

        for (User user : needingBackfill) {
            if (user.getStatus() == null) {
                user.setStatus("APPROVED");
            }
            if (user.getEmailVerified() == null) {
                user.setEmailVerified(true);
            }
            if (user.getDateRegistered() == null) {
                user.setDateRegistered(java.time.LocalDate.now());
            }
        }
        userRepository.saveAll(needingBackfill);
        log.info("Backfilled bookkeeping fields on {} account(s).", needingBackfill.size());
    }

    public java.util.Optional<User> getUserById(Long id) {
        return userRepository.findById(id);
    }

    public User updateUser(Long id, User updatedUser) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        if (updatedUser.getName() != null && !updatedUser.getName().trim().isEmpty()) {
            user.setName(PersonNameFormatter.format(updatedUser.getName()));
        }
        if (updatedUser.getEmail() != null && !updatedUser.getEmail().trim().isEmpty()) {
            String normalized = EmailNormalizer.normalize(updatedUser.getEmail());
            if (!InstitutionalCredentialsService.isInstitutionalAddress(normalized)) {
                throw new IllegalArgumentException(
                        "Only MSU Naawan email addresses are allowed.");
            }
            userRepository.findByNormalizedEmail(normalized)
                    .filter(other -> !other.getId().equals(user.getId()))
                    .ifPresent(other -> {
                        throw new IllegalArgumentException("Email already exists.");
                    });
            user.setEmail(normalized);
        }
        if (updatedUser.getPassword() != null && !updatedUser.getPassword().trim().isEmpty()) {
            // Administrator reset path: same policy as user-chosen passwords; raw value is
            // never stored or logged.
            PasswordPolicy.requireValid(updatedUser.getPassword());
            user.setPassword(passwordService.hash(updatedUser.getPassword()));
        }
        if (updatedUser.getDepartmentOffice() != null) {
            user.setDepartmentOffice(updatedUser.getDepartmentOffice());
        }
        if (updatedUser.getContactNumber() != null) {
            user.setContactNumber(updatedUser.getContactNumber());
        }
        if (updatedUser.getSpecialization() != null) {
            user.setSpecialization(updatedUser.getSpecialization());
        }
        // Notification preferences: null leaves the stored selection untouched, an empty list
        // means the user cleared every box. Saving marks the account explicitly configured,
        // which distinguishes "all optional alerts off" from "never opened".
        boolean preferencesSubmitted = updatedUser.getNotifyProposals() != null
                || updatedUser.getNotifyDeadlines() != null;
        if (updatedUser.getNotifyProposals() != null) {
            user.setNotifyProposals(new ArrayList<>(
                    com.rpis.backend.util.NotificationPreferenceKeys.normalize(
                            updatedUser.getNotifyProposals())));
        }
        if (updatedUser.getNotifyDeadlines() != null) {
            user.setNotifyDeadlines(new ArrayList<>(
                    com.rpis.backend.util.NotificationPreferenceKeys.normalize(
                            updatedUser.getNotifyDeadlines())));
        }
        if (preferencesSubmitted) {
            user.setNotifyPreferencesConfigured(true);
        }

        User saved = userRepository.save(user);
        boolean ownProfile = saved.getId() != null
                && saved.getId().equals(activityLogService.currentActorId());
        boolean passwordReset = updatedUser.getPassword() != null
                && !updatedUser.getPassword().trim().isEmpty();
        if (passwordReset && !ownProfile) {
            // Record only the fact; the new password value is never logged.
            activityLogService.success(ActivityLog.ACTION_PASSWORD_RESET,
                    ActivityLog.MODULE_USER_ACCOUNTS, "Reset a user's password",
                    "The password of " + saved.getName() + " (" + saved.getEmail()
                            + ") was reset by the administrator.");
        } else {
            activityLogService.success(
                    ownProfile ? ActivityLog.ACTION_PROFILE_UPDATED : ActivityLog.ACTION_ACCOUNT_UPDATED,
                    ownProfile ? ActivityLog.MODULE_PROFILE : ActivityLog.MODULE_USER_ACCOUNTS,
                    ownProfile ? "Changed administrator profile information"
                            : "Updated an existing user account",
                    saved.getName() + " (" + saved.getEmail() + ") was updated with the role "
                            + saved.getRole() + ".");
        }
        return saved;
    }

    private void createIfNotExist(String name, String email, String password, String role) {
        String normalized = EmailNormalizer.normalize(email);
        if (userRepository.findByNormalizedEmail(normalized).isEmpty()) {
            User user = new User();
            user.setName(name);
            user.setEmail(normalized);
            user.setPassword(passwordService.hash(password));
            user.setRole(EmailNormalizer.normalizeRole(role));
            user.assignRole(role);
            user.setStatus("APPROVED");
            userRepository.save(user);
        }
    }
}
