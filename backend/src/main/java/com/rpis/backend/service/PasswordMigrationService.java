package com.rpis.backend.service;

import com.rpis.backend.model.User;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.util.PostgresAdvisoryLock;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.util.List;
import java.util.Optional;

/**
 * Bulk-converts legacy plain-text passwords to BCrypt, closing the exposure window for
 * accounts that have not signed in yet. Off by default
 * ({@code rpis.security.password-migration.enabled=true}); runs under a PostgreSQL advisory
 * lock on one instance, is idempotent, and cannot lock anyone out (same credentials,
 * partially converted rows still verify). Only a count is logged, never passwords, hashes
 * or e-mail addresses. Uses the entity/repository in pages rather than raw SQL.
 */
@Slf4j
@Component
public class PasswordMigrationService {

    private static final int BATCH_SIZE = 200;

    private static final String LOCK_PURPOSE = "the plain-text password migration";

    private final UserRepository userRepository;
    private final PasswordService passwordService;
    private final DataSource dataSource;

    @Value("${rpis.security.password-migration.enabled:false}")
    private boolean enabled;

    public PasswordMigrationService(UserRepository userRepository,
                                    PasswordService passwordService,
                                    DataSource dataSource) {
        this.userRepository = userRepository;
        this.passwordService = passwordService;
        this.dataSource = dataSource;
    }

    /**
     * Deliberately not a hard failure: if it does not complete, affected accounts are
     * still upgraded on their next sign-in by {@link UserService#login}.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void migrateOnStartup() {
        if (!enabled) {
            log.info("Password migration is disabled (rpis.security.password-migration.enabled=false). "
                    + "Legacy plain-text passwords are still upgraded on the owner's next sign-in.");
            return;
        }

        Optional<PostgresAdvisoryLock> acquired;
        try {
            acquired = PostgresAdvisoryLock.tryAcquire(
                    dataSource, PostgresAdvisoryLock.PURPOSE_PASSWORD_MIGRATION, LOCK_PURPOSE);
        } catch (IllegalStateException e) {
            // Without proof of exclusivity, do not run the pass at all.
            log.warn("Could not request the cluster lock for the password migration ({}). Nothing was "
                    + "converted by this instance; affected accounts are still upgraded on their "
                    + "next successful sign-in.", e.getMessage());
            return;
        }

        if (acquired.isEmpty()) {
            log.info("Another instance is already running the password migration, so this instance "
                    + "will not run it. Affected accounts are still upgraded on their next "
                    + "successful sign-in.");
            return;
        }

        try (PostgresAdvisoryLock held = acquired.get()) {
            int converted = migratePlainTextPasswords();
            if (converted == 0) {
                log.info("Password migration: no plain-text passwords found.");
            } else {
                log.info("Password migration: converted {} account(s) to BCrypt.", converted);
            }
        } catch (Exception e) {
            log.warn("Password migration did not complete ({}). Affected accounts are still upgraded "
                    + "on their next successful sign-in.", e.getMessage());
        }
    }

    /** Callers must hold the cluster lock; this method does not take one itself. */
    @Transactional
    public int migratePlainTextPasswords() {
        int converted = 0;
        int page = 0;

        while (true) {
            List<User> batch = userRepository.findAll(PageRequest.of(page, BATCH_SIZE)).getContent();
            if (batch.isEmpty()) {
                break;
            }

            boolean touched = false;
            for (User user : batch) {
                String stored = user.getPassword();
                if (stored == null || stored.isBlank() || passwordService.isHashed(stored)) {
                    continue;
                }
                // The stored value is the plain password, so it can be hashed directly.
                user.setPassword(passwordService.hash(stored));
                converted++;
                touched = true;
            }

            if (touched) {
                userRepository.saveAll(batch);
            }
            page++;
        }

        return converted;
    }

    /** Operator-safe: returns only a count, computed in the database rather than loading the user table. */
    public long countPlainTextPasswords() {
        return userRepository.countPlainTextPasswords();
    }
}