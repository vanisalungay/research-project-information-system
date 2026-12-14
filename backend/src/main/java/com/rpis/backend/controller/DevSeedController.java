package com.rpis.backend.controller;

import com.rpis.backend.service.UserService;
import com.rpis.backend.util.DatabaseSafetyGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.util.Map;

/**
 * Starts the optional synthetic data seeding from a request. Requires the
 * {@code rpis.seed.default-users.enabled} opt-in, the {@code RPS_ADMIN} role
 * (enforced in {@code SecurityConfig}), and the isolated test database.
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class DevSeedController {

    private final UserService userService;
    private final DataSource dataSource;

    @Value("${rpis.seed.default-users.enabled:false}")
    private boolean defaultUsersSeedingEnabled;

    @PostMapping("/users/seed")
    public ResponseEntity<?> seedUsers() {
        if (!defaultUsersSeedingEnabled) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Default demo account seeding is disabled."));
        }
        // Reads the live DataSource, not a configuration property, and fails with
        // 403 without writing anything unless the target is rpis_test.
        DatabaseSafetyGuard.requireTestDatabase(dataSource, "seed the default demo accounts");

        userService.seedUsers();
        log.warn("Default demo accounts were seeded through the API (target database: {}).",
                DatabaseSafetyGuard.describe(dataSource));
        return ResponseEntity.ok("Default demo accounts are in place.");
    }
}
