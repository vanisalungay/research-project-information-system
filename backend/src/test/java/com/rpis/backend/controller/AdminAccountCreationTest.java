package com.rpis.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rpis.backend.model.EndorsementRequestEvent;
import com.rpis.backend.model.User;
import com.rpis.backend.model.UserRoles;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.service.PasswordService;
import com.rpis.backend.service.TokenService;
import com.rpis.backend.service.UserService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Standard administrator account creation (POST /api/users/admin/create): the route
 * delegates the Dean role to {@code DeanAccountService} so validation, hashing, college
 * scope and auditing share one implementation, while still refusing non-administrators
 * and reusing an existing account instead of duplicating it. Runs against isolated
 * {@code rpis_test}; every test is transactional.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AdminAccountCreationTest {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static final String PASSWORD = "initial-password-1234";
    private static final String COLLEGE = "College of Fisheries and Marine Sciences (CFMS)";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private UserService userService;
    @Autowired
    private PasswordService passwordService;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private EntityManager entityManager;

    private Long adminId;
    private String adminToken;
    private String staffToken;
    private String proponentToken;
    private String deanToken;

    @BeforeEach
    void setUp() throws Exception {
        requireTestDatabase();

        // Clear the audit trail so assertions see only events this test produces; truncation rolls back with the transaction.
        jdbcTemplate.execute("TRUNCATE TABLE endorsement_request_events RESTART IDENTITY CASCADE");

        adminId = account(UserRoles.RPS_ADMIN).getId();
        adminToken = tokenService.generateToken(adminId, UserRoles.RPS_ADMIN);
        staffToken = tokenFor(UserRoles.RPS_STAFF);
        proponentToken = tokenFor(UserRoles.PROPONENT);
        deanToken = tokenFor(UserRoles.DEAN);
    }

    /** Safety guard: this class must never run against the real database. */
    private void requireTestDatabase() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            String url = connection.getMetaData().getURL();
            assertTrue(url.contains("rpis_test"),
                    "Account creation tests must run against the isolated rpis_test database, "
                            + "but connected to: " + url);
        }
    }

    private String uniqueEmail(String prefix) {
        return prefix + ".create" + SEQUENCE.incrementAndGet() + "@msunaawan.edu.ph";
    }

    private User account(String role) {
        User user = new User();
        user.setName(role + " Account");
        user.setEmail(uniqueEmail(role.toLowerCase()));
        user.setPassword(passwordService.hash(PASSWORD));
        user.setRole(role);
        user.setStatus("APPROVED");
        return userRepository.saveAndFlush(user);
    }

    private String tokenFor(String role) {
        return tokenService.generateToken(account(role).getId(), role);
    }

    private Map<String, Object> payload(String email, String role) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "New " + role + " Account");
        body.put("email", email);
        body.put("password", PASSWORD);
        body.put("role", role);
        return body;
    }

    private Map<String, Object> deanPayload(String email) {
        return deanPayload(email, COLLEGE);
    }

    private Map<String, Object> deanPayload(String email, String college) {
        Map<String, Object> body = payload(email, UserRoles.DEAN);
        body.put("designation", "Dean");
        body.put("assignedCollege", college);
        return body;
    }

    private MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder builder,
            String token) {
        return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    /**
     * Detach after the request so the response's nulled password is not flushed as an UPDATE
     * by this test's transaction; a real request's read-only transaction already detaches it.
     */
    private org.springframework.test.web.servlet.ResultActions create(String token,
            Map<String, Object> body) throws Exception {
        org.springframework.test.web.servlet.ResultActions result =
                mockMvc.perform(withToken(post("/api/users/admin/create"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
        entityManager.clear();
        return result;
    }

    /**
     * Restore the managed password before flushing; only needed inside this test transaction.
     */
    private void flushRestoringPassword(Long userId) {
        String stored = jdbcTemplate.queryForObject(
                "SELECT password FROM users WHERE id = ?", String.class, userId);
        User managed = entityManager.find(User.class, userId);
        if (managed != null) {
            managed.setPassword(stored);
        }
        entityManager.flush();
        entityManager.clear();
    }

    private String responseEmail(org.springframework.test.web.servlet.MvcResult result)
            throws Exception {
        return responseText(result, "email");
    }

    private String responseText(org.springframework.test.web.servlet.MvcResult result, String field)
            throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path(field).asText();
    }

    private String localPartOf(String email) {
        int at = email.indexOf(0x40);
        return at < 0 ? email : email.substring(0, at);
    }

    @Test
    void anAdministratorCreatesADeanThroughTheStandardAccountForm() throws Exception {
        String email = uniqueEmail("dean");

        var result = create(adminToken, deanPayload(email))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role").value(UserRoles.DEAN))
                .andExpect(jsonPath("$.user.status").value("APPROVED"))
                .andExpect(jsonPath("$.user.designation").value("Dean"))
                .andExpect(jsonPath("$.user.assignedCollege").value(COLLEGE))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andReturn();

        // The form sends only the name and the role: the address comes from the response.
        String generatedEmail = responseEmail(result);
        assertTrue(generatedEmail.endsWith("@msunaawan.edu.ph"),
                "the generated address must use the institutional domain, was " + generatedEmail);
        User dean = userRepository.findByEmail(generatedEmail).orElseThrow();
        assertEquals(UserRoles.DEAN, dean.getRole(),
                "the account must be stored with the canonical Dean role");
        assertEquals("APPROVED", dean.getStatus(),
                "an account an administrator creates is usable at once");

        // The initial password goes through the Dean provisioning path, which hashes it, so
        // the column never holds a readable password.
        assertFalse(PASSWORD.equals(dean.getPassword()), "the password must not be stored raw");
        assertTrue(passwordService.isHashed(dean.getPassword()),
                "the stored password must be a hash");
        String temporaryPassword = responseText(result, "temporaryPassword");
        assertFalse(temporaryPassword.isBlank(),
                "the response must carry the generated temporary password");
        assertTrue(passwordService.verify(dean.getPassword(), temporaryPassword).matches(),
                "the temporary password the response returned must be the one that works");
        assertTrue(Boolean.TRUE.equals(dean.getMustChangePassword()),
                "a generated password must be changed at the first sign-in");
        assertEquals(com.rpis.backend.service.InstitutionalCredentialsService
                        .temporaryPasswordFor("New " + UserRoles.DEAN + " Account"),
                temporaryPassword,
                "the Dean must be issued the name-based temporary password");

        // And the assignment is in the audit trail, attributed to the administrator.
        Integer audited = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM endorsement_request_events WHERE actor_id = ? AND event_type = ?",
                Integer.class, adminId, EndorsementRequestEvent.TYPE_DEAN_ROLE_ASSIGNED);
        assertEquals(1, audited, "provisioning a Dean must be recorded in the audit trail");
    }

    /**
     * Dean names use First Name Last Name only: title-cased and stored that way, with the
     * address and temporary password derived from the first name and compound surname.
     */
    @Test
    void aDeanNameEnteredAsFirstAndLastNameIsNormalizedAndDrivesTheCredentials() throws Exception {
        Map<String, Object> body = deanPayload(uniqueEmail("ignored"));
        body.put("name", "JUAN DELA CRUZ");

        var result = create(adminToken, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.name").value("Juan Dela Cruz"))
                .andExpect(jsonPath("$.user.role").value(UserRoles.DEAN))
                .andExpect(jsonPath("$.user.assignedCollege").value(COLLEGE))
                .andReturn();

        String generatedEmail = responseEmail(result);
        assertTrue(generatedEmail.matches("juan\\.delacruz\\d*@msunaawan\\.edu\\.ph"),
                "the first name and the whole surname must form the address, was "
                        + generatedEmail);

        assertEquals("jdelacruz123", responseText(result, "temporaryPassword"),
                "the temporary password uses the same compound surname");

        User dean = userRepository.findByEmail(generatedEmail).orElseThrow();
        assertEquals("Juan Dela Cruz", dean.getName(),
                "the stored name must be title-cased, not left in capitals");
    }

    /**
     * The non-Dean path also normalizes First Name Last Name into the same address and
     * temporary password.
     */
    @Test
    void aFirstAndLastNameCreatesAStaffAccountWithTheSimpleAddress() throws Exception {
        var result = create(adminToken, Map.of("name", "JUAN DELA CRUZ", "role", UserRoles.RPS_STAFF))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.name").value("Juan Dela Cruz"))
                .andReturn();

        String generatedEmail = responseEmail(result);
        assertTrue(generatedEmail.matches("juan\\.delacruz\\d*@msunaawan\\.edu\\.ph"),
                "the first name and the whole surname must form the address, was "
                        + generatedEmail);
        assertEquals("jdelacruz123", responseText(result, "temporaryPassword"),
                "the temporary password uses the same compound surname");
    }

    @Test
    void theStandardNameFormatIsStoredAndDrivesTheGeneratedCredentials() throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", "DELA CRUZ, JUAN, M., JR.");
        payload.put("role", UserRoles.RPS_STAFF);

        create(adminToken, payload)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.name").value("Dela Cruz, Juan, M., Jr."))
                .andExpect(jsonPath("$.email").value("juanm.delacruz@msunaawan.edu.ph"))
                .andExpect(jsonPath("$.temporaryPassword").value("jdelacruz123"));

        User created = userRepository.findByEmail("juanm.delacruz@msunaawan.edu.ph").orElseThrow();
        assertEquals("Dela Cruz, Juan, M., Jr.", created.getName(),
                "the stored name must be the standard title-cased form");
    }

    @Test
    void onlyAnAdministratorMayProvisionADean() throws Exception {
        String email = uniqueEmail("dean-staff");

        // RPS Staff may create every other role through this route, but not a Dean: the Dean
        // carries an endorsement scope, and the service that provisions it is RPS_ADMIN only.
        create(staffToken, deanPayload(email)).andExpect(status().isForbidden());
        assertTrue(userRepository.findByEmail(email).isEmpty(),
                "a refused request must not leave an account behind");

        // No other role reaches the route at all.
        for (String token : new String[] { proponentToken, deanToken }) {
            create(token, deanPayload(uniqueEmail("dean-refused"))).andExpect(status().isForbidden());
        }
    }

    @Test
    void theDeanRoleIsStillRefusedByTheGeneralAccountService() {
        // Defence in depth: the controller routes the Dean role to the Dean service, and the
        // general service refuses it, so no future caller of that service can mint a Dean
        // without the administrator check the Dean service performs.
        User dean = new User();
        dean.setName("Bypass Attempt");
        dean.setEmail(uniqueEmail("bypass"));
        dean.setPassword(PASSWORD);
        dean.setRole(UserRoles.DEAN);

        assertThrows(IllegalArgumentException.class, () -> userService.createStaffAccount(dean));
        assertTrue(userRepository.findByEmail(dean.getEmail()).isEmpty(),
                "the refused account must not be stored");
    }

    @Test
    void everyOtherRoleStillCreatesThroughTheStandardAccountForm() throws Exception {
        for (String role : new String[] { UserRoles.RPS_ADMIN, UserRoles.RPS_STAFF,
                UserRoles.OVCRIGE, UserRoles.OVCAF, UserRoles.REC, UserRoles.OC }) {
            String email = uniqueEmail(role.toLowerCase());

            var result = create(adminToken, payload(email, role))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.user.role").value(role))
                    .andExpect(jsonPath("$.mustChangePassword").value(true))
                    .andReturn();

            User created = userRepository.findByEmail(responseEmail(result)).orElseThrow();
            assertEquals(role, created.getRole(),
                    role + " must still be created through the standard form");
            assertTrue(passwordService.isHashed(created.getPassword()),
                    role + " must still get a hashed password");
            assertEquals(com.rpis.backend.service.InstitutionalCredentialsService
                            .temporaryPasswordFor("New " + role + " Account"),
                    responseText(result, "temporaryPassword"),
                    role + " must be issued the name-based temporary password");
            assertTrue(passwordService.verify(created.getPassword(),
                            responseText(result, "temporaryPassword")).matches(),
                    role + " must store a BCrypt hash of the password it returned");
        }
    }

    @Test
    void aDeanAccountIsListedWithTheOtherAccounts() throws Exception {
        String email = uniqueEmail("dean-listed");

        var result = create(adminToken, deanPayload(email)).andExpect(status().isCreated())
                .andReturn();
        String generatedEmail = responseEmail(result);

        mockMvc.perform(withToken(get("/api/users"), adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.email == '" + generatedEmail + "')]", hasSize(1)))
                .andExpect(jsonPath("$[?(@.email == '" + generatedEmail + "')].role")
                        .value(hasItem(UserRoles.DEAN)))
                .andExpect(jsonPath("$[?(@.email == '" + generatedEmail + "')].deanStatus")
                        .value(hasItem("ACTIVE")));
    }

    @Test
    void aDeanOnAnotherDomainIsRefusedWithAReadableReason() throws Exception {
        // The Dean-specific validation still runs behind the standard form: the account is
        // refused, and the reason is what the form shows.
        create(adminToken, deanPayload("dean@example.com"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("MSU Naawan")));
    }

    /**
     * Appointing an existing Proponent as Dean reuses that account and address for both
     * roles instead of creating a duplicate or numbered address.
     */
    @Test
    void anExistingProponentIsReusedAsTheDeanInsteadOfDuplicated() throws Exception {
        User proponent = new User();
        proponent.setName("Vanisa Lungay");
        proponent.setEmail("vanisa.lungay@msunaawan.edu.ph");
        proponent.setPassword(passwordService.hash(PASSWORD));
        proponent.setRole(UserRoles.PROPONENT);
        proponent.assignRole(UserRoles.PROPONENT);
        proponent.setStatus("APPROVED");
        User existing = userRepository.saveAndFlush(proponent);
        entityManager.clear();

        Map<String, Object> body = deanPayload("ignored@msunaawan.edu.ph");
        body.put("name", "Vanisa Lungay");
        var result = mockMvc.perform(withToken(post("/api/users/admin/create"), adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accountReused").value(true))
                .andExpect(jsonPath("$.email").value("vanisa.lungay@msunaawan.edu.ph"))
                .andExpect(jsonPath("$.user.id").value(existing.getId()))
                .andExpect(jsonPath("$.user.email").value("vanisa.lungay@msunaawan.edu.ph"))
                .andExpect(jsonPath("$.user.roles[0]").value(UserRoles.PROPONENT))
                .andExpect(jsonPath("$.user.roles[1]").value(UserRoles.DEAN))
                .andExpect(jsonPath("$.mustChangePassword").value(false))
                .andReturn();

        // The response nulls the password on the managed entity (in a real request it is
        // already detached). Restore it before flushing so the new role assignment is
        // persisted without tripping the not-null column.
        flushRestoringPassword(existing.getId());

        assertTrue(objectMapper.readTree(result.getResponse().getContentAsString())
                        .path("temporaryPassword").isNull(),
                "a reused account keeps its password, so no temporary password is issued");

        // Exactly one account holds the address - no vanisa.lungay2@ account was created.
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE LOWER(email) = ?",
                Long.class, "vanisa.lungay@msunaawan.edu.ph");
        assertEquals(1L, count, "the existing account must be reused, not duplicated");
        Long generatedVariants = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE LOWER(email) LIKE 'vanisa.lungay%'",
                Long.class);
        assertEquals(1L, generatedVariants,
                "no numbered address may be issued for the same person");

        User promoted = userRepository.findById(existing.getId()).orElseThrow();
        assertEquals(UserRoles.PROPONENT, promoted.getRole(),
                "the primary role is preserved when the Dean role is added");
        assertTrue(promoted.hasRole(UserRoles.PROPONENT));
        assertTrue(promoted.hasRole(UserRoles.DEAN));
        assertTrue(passwordService.verify(promoted.getPassword(), PASSWORD).matches(),
                "the existing password must not be changed");
    }

    /**
     * Sign-in ignores case, surrounding whitespace and invisible characters, and an account
     * may sign in under any role it holds but not one it lacks.
     */
    @Test
    void aTypedAddressSignsInWithEveryRoleTheAccountHolds() {
        User proponent = new User();
        proponent.setName("Mira Normalized");
        proponent.setEmail("mira.normalized@msunaawan.edu.ph");
        proponent.setPassword(passwordService.hash(PASSWORD));
        proponent.setRole(UserRoles.PROPONENT);
        proponent.assignRole(UserRoles.PROPONENT);
        proponent.assignRole(UserRoles.DEAN);
        proponent.setStatus("APPROVED");
        userRepository.saveAndFlush(proponent);

        String typed = "   MIRA.Normalized@MSUNAAWAN.EDU.PH  ​";
        assertEquals(UserService.LoginStatus.OK,
                userService.login(typed, PASSWORD, "PROPONENT").status(),
                "a typed address must sign in as the Proponent role");
        assertEquals(UserService.LoginStatus.OK,
                userService.login(typed, PASSWORD, " dean ").status(),
                "the same address must sign in as the Dean role");
        assertEquals(UserService.LoginStatus.INVALID_CREDENTIALS,
                userService.login(typed, PASSWORD, "RPS_ADMIN").status(),
                "a role the account does not hold must be refused");

        // The same address pasted as-is (no formatting noise) reaches the same account.
        assertEquals(UserService.LoginStatus.OK,
                userService.login("mira.normalized@msunaawan.edu.ph", PASSWORD, "DEAN").status());
    }

    @Test
    void aDeanCanBeCreatedForEachOfTheFiveColleges() throws Exception {
        // The Dean Role Management form offers the five colleges as the Dean's college. Each
        // choice must be stored on the account's assignedCollege while the account keeps the
        // DEAN system role and the generated-credentials flow is unchanged.
        String[] colleges = new String[] {
                "College of Fisheries and Marine Sciences (CFMS)",
                "College of Environment and Life Sciences (CELS)",
                "College of Education and Social Sciences (CESS)",
                "College of Business and Information Technology (CBIT)",
                "Integrated Development School (IDS)" };
        for (int i = 0; i < colleges.length; i++) {
            String college = colleges[i];
            // A different person per college: the same name now resolves to the same
            // account and would be reused for the second college.
            Map<String, Object> body = deanPayload(uniqueEmail("dean-college"), college);
            body.put("name", "Dean" + (i + 1) + " College");
            var result = create(adminToken, body)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.user.role").value(UserRoles.DEAN))
                    .andExpect(jsonPath("$.user.assignedCollege").value(college))
                    .andExpect(jsonPath("$.mustChangePassword").value(true))
                    .andReturn();

            User dean = userRepository.findByEmail(responseEmail(result)).orElseThrow();
            assertEquals(UserRoles.DEAN, dean.getRole(),
                    "a Dean created for " + college + " must keep the DEAN system role");
            assertEquals(college, dean.getAssignedCollege(),
                    "the selected college must be stored on the account");
            assertTrue(passwordService.isHashed(dean.getPassword()),
                    "the generated password must still be BCrypt-hashed");
        }
    }
}
