package com.rpis.backend.controller;

import com.rpis.backend.model.Notification;
import com.rpis.backend.model.Proposal;
import com.rpis.backend.model.User;
import com.rpis.backend.repository.NotificationRepository;
import com.rpis.backend.repository.OvcafValidationRepository;
import com.rpis.backend.repository.ProposalRepository;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.service.TokenService;
import com.rpis.backend.util.NotificationTypes;
import com.rpis.backend.storage.UploadStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end HTTP verification of the corrected OVCRIGE -&gt; OVCAF -&gt; OC approval
 * workflow against the isolated {@code rpis_test} database and the real Spring
 * Security filter chain.
 *
 * <p>This is the acceptance test that a unit test cannot replace: it asserts the
 * actual database transitions and the actual API responses of
 * <ol>
 *   <li>OVCRIGE alone choosing the route: OVCAF for budget validation or OC directly;</li>
 *   <li>OVCAF validating the budget of an OVCRIGE-routed proposal and handing it to
 *       OC without ever issuing the final approval itself;</li>
 *   <li>the Chancellor's Office recording an SO and issuing the final approval in
 *       both routes;</li>
 *   <li>the proposal becoming eligible for quarterly reporting only after the full
 *       chain, and a failed or unauthorised action leaving everything unchanged.</li>
 * </ol>
 *
 * <p>Deliberately <em>not</em> {@code @Transactional}: each request must commit its own
 * transaction (or be rolled back by it) exactly as in production. The assertions then
 * read the committed database state, so a status or SO that only existed inside a test
 * transaction could never be mistaken for a persisted transition.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OcOvcafWorkflowApiTest {

    private static final byte[] PDF = "%PDF-1.4\n% special order\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired private MockMvc mockMvc;
    @Autowired private TokenService tokenService;
    @Autowired private UserRepository userRepository;
    @Autowired private ProposalRepository proposalRepository;
    @Autowired private OvcafValidationRepository validationRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private UploadStorage uploadStorage;
    @Autowired private JdbcTemplate jdbcTemplate;

    private String ocToken;
    private String ovcafToken;
    private String ovcrigeToken;
    private String proponentToken;
    private User proponent;
    private User ovcaf;
    private User ovcrige;
    private User oc;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE proposals RESTART IDENTITY CASCADE");
        jdbcTemplate.execute("TRUNCATE TABLE users RESTART IDENTITY CASCADE");

        proponent = user("Maria Proponent", "maria.oc.workflow@msunaawan.edu.ph", "PROPONENT");
        oc = user("Chancellor", "chancellor.oc.workflow@msunaawan.edu.ph", "OC");
        ovcaf = user("OVCAF Reviewer", "ovcaf.oc.workflow@msunaawan.edu.ph", "OVCAF");
        ovcrige = user("OVCRIGE Director", "ovcrige.oc.workflow@msunaawan.edu.ph", "OVCRIGE");
        user("ORPS Staff", "rps.oc.workflow@msunaawan.edu.ph", "RPS_STAFF");

        proponentToken = tokenService.generateToken(proponent.getId(), "PROPONENT");
        ocToken = tokenService.generateToken(oc.getId(), "OC");
        ovcafToken = tokenService.generateToken(ovcaf.getId(), "OVCAF");
        ovcrigeToken = tokenService.generateToken(ovcrige.getId(), "OVCRIGE");
    }

    private User user(String name, String email, String role) {
        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setPassword("secret");
        user.setRole(role);
        user.setStatus("APPROVED");
        return userRepository.saveAndFlush(user);
    }

    private Proposal proposal(String status) {
        Proposal proposal = new Proposal();
        proposal.setDocumentId("TEST-OC-OVCAF-" + System.nanoTime());
        proposal.setProjectTitle("Controlled Workflow Proposal");
        proposal.setProjectLeader("Maria Proponent");
        proposal.setCollege("College of Science");
        proposal.setBeneficiariesFileName("Line-Item Budget.docx");
        proposal.setBeneficiariesFilePath("budget-files/test_line-item-budget.docx");
        proposal.setStatus(status);
        proposal.setProponent(proponent);
        return proposalRepository.saveAndFlush(proposal);
    }

    private org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder
            approveRequest(Long id, MockMultipartFile file, String soNumber, String needsBudget) {
        var builder = multipart("/api/proposals/{id}/approve-with-so", id);
        if (file != null) {
            builder.file(file);
        }
        if (soNumber != null) {
            builder.param("soNumber", soNumber);
        }
        if (needsBudget != null) {
            builder.param("needsBudget", needsBudget);
        }
        // The endpoint is a PUT; multipart() builds a POST by default. The method is
        // overridden last because with(...) returns the base builder type.
        builder.with(request -> {
            request.setMethod("PUT");
            return request;
        });
        return builder;
    }

    private org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder
            draftRequest(Long id, MockMultipartFile file, String soNumber, String needsBudget,
                         String notes) {
        var builder = multipart("/api/proposals/{id}/special-order-draft", id);
        if (file != null) {
            builder.file(file);
        }
        if (soNumber != null) {
            builder.param("soNumber", soNumber);
        }
        if (needsBudget != null) {
            builder.param("needsBudget", needsBudget);
        }
        if (notes != null) {
            builder.param("chancellorNotes", notes);
        }
        builder.with(request -> {
            request.setMethod("PUT");
            return request;
        });
        return builder;
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
            forwardToOvcaf(Long id) {
        return put("/api/proposals/{id}/forward-to-ovcaf", id);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
            forwardToOc(Long id) {
        return put("/api/proposals/{id}/forward-to-oc", id);
    }

    /**
     * A draft is staged for the record but never counts as the OC approval: the
     * status stays FOR_OC_APPROVAL, no SO date is written and OVCAF cannot see the
     * proposal. Finalizing afterwards issues the same staged record exactly once.
     */
    @Test
    void aDraftIsPersistedWithoutCompletingTheOcApprovalAndCanThenBeFinalized() throws Exception {
        // Path B: OVCRIGE already decided no budget validation is required.
        Proposal proposal = proposal("FOR_OC_APPROVAL");
        proposal.setNeedsBudget(Boolean.FALSE);
        proposalRepository.saveAndFlush(proposal);
        MockMultipartFile file = new MockMultipartFile("soFile", "Draft SO.pdf", "application/pdf", PDF);

        mockMvc.perform(draftRequest(proposal.getId(), file, "SO-DRAFT-1", null, "draft notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposal.status").value("FOR_OC_APPROVAL"))
                .andExpect(jsonPath("$.proposal.soNumber").value("SO-DRAFT-1"));

        proposalRepository.flush();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, so_number, so_uploaded_at, so_file_name, so_file_path, needs_budget, remarks "
                        + "FROM proposals WHERE id = ?", proposal.getId());
        assertEquals("FOR_OC_APPROVAL", row.get("status"), "a draft must not advance the status");
        assertEquals("SO-DRAFT-1", row.get("so_number"));
        assertNull(row.get("so_uploaded_at"), "a draft must never record an issued date");
        assertEquals("Draft SO.pdf", row.get("so_file_name"));
        assertEquals(Boolean.FALSE, row.get("needs_budget"),
                "the draft form cannot change OVCRIGE's routing decision");
        assertEquals("draft notes", row.get("remarks"));
        String draftPath = (String) row.get("so_file_path");
        assertNotNull(draftPath);
        assertTrue(uploadStorage.exists(draftPath), "the staged document must exist on disk");

        assertEquals(0, ovcafNotifications(NotificationTypes.SPECIAL_ORDER_DRAFT).size(),
                "an unsent OC draft is internal and must not notify any office");

        // Re-saving exactly the same values is not a new event.
        mockMvc.perform(draftRequest(proposal.getId(), null, "SO-DRAFT-1", null, "draft notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isOk());
        assertEquals(0, ovcafNotifications(NotificationTypes.SPECIAL_ORDER_DRAFT).size(),
                "an identical re-save must not create a notification");

        // The without-budget route never reaches OVCAF, draft or not.
        mockMvc.perform(get("/api/ovcaf/proposals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id",
                        org.hamcrest.Matchers.not(hasItem(proposal.getId().intValue()))));
        mockMvc.perform(get("/api/ovcaf/proposals/{id}", proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isNotFound());

        // Finalizing issues the staged SO and keeps its document.
        mockMvc.perform(approveRequest(proposal.getId(), null, "SO-DRAFT-1", null)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposal.status").value("APPROVED"));

        proposalRepository.flush();
        Map<String, Object> finalized = jdbcTemplate.queryForMap(
                "SELECT status, so_number, so_uploaded_at, so_file_path, needs_budget FROM proposals WHERE id = ?",
                proposal.getId());
        assertEquals("APPROVED", finalized.get("status"));
        assertEquals("SO-DRAFT-1", finalized.get("so_number"));
        assertNotNull(finalized.get("so_uploaded_at"), "final approval records the issued date");
        assertEquals(draftPath, finalized.get("so_file_path"),
                "final approval must keep the staged document");
        assertEquals(Boolean.FALSE, finalized.get("needs_budget"));
        assertTrue(uploadStorage.exists(draftPath));
        assertEquals(0, ovcafNotifications(NotificationTypes.FUNDING).size(),
                "the without-budget route never asks OVCAF to validate a budget");
    }

    private java.util.List<Notification> ovcafNotifications(String type) {
        return notificationRepository.findByUserOrderByCreatedAtDesc(ovcaf).stream()
                .filter(notification -> type.equals(notification.getType()))
                .toList();
    }

    @Test
    void onlyTheChancellorCanSaveADraft() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");

        mockMvc.perform(draftRequest(proposal.getId(), null, "SO-DRAFT-2", null, null)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + proponentToken))
                .andExpect(status().isForbidden());

        proposalRepository.flush();
        assertNull(jdbcTemplate.queryForObject(
                "SELECT so_number FROM proposals WHERE id = ?", String.class, proposal.getId()));
    }

    @Test
    void theFullOvcrigeToOvcafToOcReportingChainIsPersisted() throws Exception {
        Proposal proposal = proposal("REC_APPROVED");
        MockMultipartFile file = new MockMultipartFile("soFile", "SO No. 42.pdf", "application/pdf", PDF);

        // OVCRIGE alone chooses the budget route at its second stage.
        mockMvc.perform(forwardToOvcaf(proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcrigeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FOR_OVCAF_APPROVAL"));

        proposalRepository.flush();
        Map<String, Object> routed = jdbcTemplate.queryForMap(
                "SELECT status, needs_budget, so_number, so_uploaded_at FROM proposals WHERE id = ?",
                proposal.getId());
        assertEquals("FOR_OVCAF_APPROVAL", routed.get("status"));
        assertEquals(Boolean.TRUE, routed.get("needs_budget"),
                "OVCRIGE's routing decision is the recorded budget classification");
        assertNull(routed.get("so_number"), "no SO can exist before the Chancellor approves");
        assertNull(routed.get("so_uploaded_at"));

        // OVCAF is the office that now sees the proposal.
        mockMvc.perform(get("/api/ovcaf/proposals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(proposal.getId().intValue())));
        mockMvc.perform(get("/api/ovcaf/proposals/{id}", proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.beneficiariesFilePath").value("budget-files/test_line-item-budget.docx"));

        // OVCAF records its budget decision, which hands the proposal to OC.
        String body = "{\"decision\":\"APPROVED_ENDORSED\",\"budgetComplete\":true,"
                + "\"budgetComputationCorrect\":true,\"supportingDocsComplete\":true,"
                + "\"expensesReasonable\":true,\"fundingSourceIdentified\":true,"
                + "\"complianceVerified\":true}";
        mockMvc.perform(post("/api/ovcaf/proposals/{id}/validate", proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.decision").value("APPROVED_ENDORSED"));

        proposalRepository.flush();
        assertEquals("FOR_OC_APPROVAL", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
        assertTrue(validationRepository.findTopByProposalIdOrderByCreatedAtDesc(proposal.getId())
                        .orElseThrow().getBudgetEndorsed(),
                "OVCAF's own approval record must be persisted");
        assertEquals(1, ocNotifications("Budget Validated by OVCAF"),
                "OVCAF's validation must hand the proposal to the Chancellor");

        // The budget is validated but not yet approved, so the project cannot report.
        mockMvc.perform(get("/api/quarterly-reports/next-stage/{id}", proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + proponentToken))
                .andExpect(status().isForbidden());

        // Only the Chancellor issues the final approval and the SO.
        mockMvc.perform(approveRequest(proposal.getId(), file, "SO-2026-042", null)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposal.status").value("APPROVED"))
                .andExpect(jsonPath("$.proposal.soNumber").value("SO-2026-042"));

        proposalRepository.flush();
        Map<String, Object> approved = jdbcTemplate.queryForMap(
                "SELECT status, so_number, so_uploaded_at, so_file_name, so_file_path, needs_budget "
                        + "FROM proposals WHERE id = ?", proposal.getId());
        assertEquals("APPROVED", approved.get("status"));
        assertEquals("SO-2026-042", approved.get("so_number"));
        assertNotNull(approved.get("so_uploaded_at"), "the OC approval time must be persisted");
        assertEquals("SO No. 42.pdf", approved.get("so_file_name"));
        assertEquals(Boolean.TRUE, approved.get("needs_budget"),
                "the Chancellor's approval must not rewrite OVCRIGE's routing decision");
        String storedPath = (String) approved.get("so_file_path");
        assertNotNull(storedPath);
        assertTrue(uploadStorage.exists(storedPath), "the issued SO document must exist on disk");

        // Only the complete chain makes quarterly reporting available.
        mockMvc.perform(get("/api/quarterly-reports/next-stage/{id}", proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + proponentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period").value("Q1"));
    }

    /**
     * The release can never stand in for OVCAF's budget decision: without the recorded
     * approval the proposal must not become Implementation Approved.
     */
    @Test
    void aBudgetReleaseWithoutTheOvcafApprovalRecordIsRefused() throws Exception {
        Proposal proposal = proposal("FOR_OVCAF_APPROVAL");
        proposal.setSoNumber("SO-2026-300");
        proposal.setSoUploadedAt(java.time.LocalDateTime.of(2026, 8, 25, 15, 10));
        proposal.setNeedsBudget(Boolean.TRUE);
        proposalRepository.saveAndFlush(proposal);

        mockMvc.perform(put("/api/ovcaf/proposals/{id}/release", proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error", containsString("approve the budget")));

        assertEquals("FOR_OVCAF_APPROVAL", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
    }

    /**
     * A proposal without a budget is approved by the Chancellor alone; OVCAF is never
     * involved and no budget release is required.
     */
    @Test
    void aWithoutBudgetProposalIsApprovedForImplementationByTheChancellorAlone() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");

        mockMvc.perform(approveRequest(proposal.getId(), null, "SO-2026-301", "false")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposal.status").value("APPROVED"));

        assertEquals("APPROVED", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
        // The approved project can start reporting immediately.
        mockMvc.perform(get("/api/quarterly-reports/next-stage/{id}", proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + proponentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period").value("Q1"));
    }

    @Test
    void aFailedOcApprovalChangesNothingAndDoesNotExposeTheProposal() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");
        proposal.setNeedsBudget(Boolean.FALSE);
        proposalRepository.saveAndFlush(proposal);
        MockMultipartFile file = new MockMultipartFile("soFile", "SO.pdf", "application/pdf", PDF);

        mockMvc.perform(approveRequest(proposal.getId(), file, "   ", null)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());

        proposalRepository.flush();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, so_number, so_uploaded_at, so_file_path FROM proposals WHERE id = ?",
                proposal.getId());
        assertEquals("FOR_OC_APPROVAL", row.get("status"), "a failed approval must not advance the status");
        assertNull(row.get("so_number"), "a failed approval must not create an SO record");
        assertNull(row.get("so_uploaded_at"));
        assertNull(row.get("so_file_path"));

        mockMvc.perform(get("/api/ovcaf/proposals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", org.hamcrest.Matchers.not(hasItem(proposal.getId().intValue()))));
        mockMvc.perform(get("/api/ovcaf/proposals/{id}", proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isNotFound());
    }

    /**
     * A proposal has exactly one budget classification. A request that submits both
     * values is the ambiguous state the workflow forbids, so it is rejected before
     * anything is written - the server must never silently keep the first value.
     */
    @Test
    void aRequestThatSubmitsBothBudgetClassificationsIsRejected() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");

        mockMvc.perform(approveRequest(proposal.getId(), null, "SO-2026-070", "true")
                        .param("needsBudget", "false")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("exactly one budget classification")));

        proposalRepository.flush();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, needs_budget, so_number FROM proposals WHERE id = ?", proposal.getId());
        assertEquals("FOR_OC_APPROVAL", row.get("status"), "a rejected classification must not advance the status");
        assertNull(row.get("needs_budget"), "a rejected classification must not be stored");
        assertNull(row.get("so_number"));
    }

    /** An unrecognised classification is not a valid value and is refused. */
    @Test
    void anInvalidBudgetClassificationIsRejected() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");

        mockMvc.perform(approveRequest(proposal.getId(), null, "SO-2026-071", "maybe")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("WITH BUDGET")));

        assertEquals("FOR_OC_APPROVAL", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
    }

    /**
     * OVCRIGE already decided the route, so the Chancellor's form no longer chooses it.
     * An approval without a classification is legal and keeps the stored decision.
     */
    @Test
    void anApprovalWithoutAClassificationKeepsTheOvcrigeRoutingDecision() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");
        proposal.setNeedsBudget(Boolean.FALSE);
        proposalRepository.saveAndFlush(proposal);

        mockMvc.perform(approveRequest(proposal.getId(), null, "SO-2026-072", null)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposal.status").value("APPROVED"));

        proposalRepository.flush();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, needs_budget, so_number FROM proposals WHERE id = ?", proposal.getId());
        assertEquals("APPROVED", row.get("status"));
        assertEquals(Boolean.FALSE, row.get("needs_budget"),
                "the approval must not rewrite OVCRIGE's routing decision");
        assertEquals("SO-2026-072", row.get("so_number"));
    }

    /** The same two guards apply to the draft endpoint, which can store the classification. */
    @Test
    void aDraftThatSubmitsBothBudgetClassificationsIsRejected() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");

        mockMvc.perform(draftRequest(proposal.getId(), null, "SO-DRAFT-070", "true", null)
                        .param("needsBudget", "false")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("exactly one budget classification")));

        proposalRepository.flush();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, needs_budget, so_number FROM proposals WHERE id = ?", proposal.getId());
        assertEquals("FOR_OC_APPROVAL", row.get("status"));
        assertNull(row.get("needs_budget"));
        assertNull(row.get("so_number"));
    }

    /**
     * OVCAF validates a budget only when OVCRIGE routed the proposal to it, and only
     * while that validation is the outstanding step. It cannot act on a proposal that
     * is already with the Chancellor, and it cannot invent a budget for one OVCRIGE
     * approved without budget validation.
     */
    @Test
    void ovcafCanOnlyValidateAProposalThatOvcrigeRoutedToIt() throws Exception {
        Proposal atOc = proposal("FOR_OC_APPROVAL");
        atOc.setNeedsBudget(Boolean.TRUE);
        proposalRepository.saveAndFlush(atOc);

        mockMvc.perform(post("/api/ovcaf/proposals/{id}/validate", atOc.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validationBody("APPROVED_ENDORSED", null, true)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").exists());

        assertEquals("FOR_OC_APPROVAL", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, atOc.getId()));
        assertTrue(validationRepository.findByProposalId(atOc.getId()).isEmpty(),
                "a refused OVCAF approval must not create a validation record");

        Proposal withoutBudget = proposal("FOR_OVCAF_APPROVAL");
        withoutBudget.setNeedsBudget(Boolean.FALSE);
        proposalRepository.saveAndFlush(withoutBudget);

        mockMvc.perform(post("/api/ovcaf/proposals/{id}/validate", withoutBudget.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validationBody("APPROVED_ENDORSED", null, true)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error", containsString("forwarded by OVCRIGE")));

        assertEquals("FOR_OVCAF_APPROVAL", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, withoutBudget.getId()));
        assertTrue(validationRepository.findByProposalId(withoutBudget.getId()).isEmpty());
    }

    @Test
    void onlyTheChancellorCanApproveWithAnSo() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");

        mockMvc.perform(approveRequest(proposal.getId(), null, "SO-2026-099", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + proponentToken))
                .andExpect(status().isForbidden());

        proposalRepository.flush();
        assertEquals("FOR_OC_APPROVAL", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT so_number FROM proposals WHERE id = ?", String.class, proposal.getId()));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
            returnRequest(Long id, String remarks) {
        var builder = put("/api/proposals/{id}/return-to-orps", id)
                .contentType(MediaType.APPLICATION_JSON);
        if (remarks != null) {
            builder.content("{\"remarks\":\"" + remarks + "\"}");
        }
        return builder;
    }

    private int historyCount(Long proposalId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM proposal_status_history WHERE proposal_id = ?",
                Integer.class, proposalId);
        return count == null ? 0 : count;
    }

    @Test
    void aDuplicateApprovalIsRefusedAndDoesNotOverwriteTheRecordedSo() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");
        proposal.setNeedsBudget(Boolean.TRUE);
        proposalRepository.saveAndFlush(proposal);
        MockMultipartFile file = new MockMultipartFile("soFile", "SO.pdf", "application/pdf", PDF);

        mockMvc.perform(approveRequest(proposal.getId(), file, "SO-2026-100", null)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isOk());

        // The proposal is no longer awaiting the Chancellor, so a second approval is refused.
        mockMvc.perform(approveRequest(proposal.getId(), file, "SO-DIFFERENT", null)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").exists());

        proposalRepository.flush();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT so_number, status FROM proposals WHERE id = ?", proposal.getId());
        assertEquals("SO-2026-100", row.get("so_number"));
        assertEquals("APPROVED", row.get("status"));
    }

    /**
     * The Chancellor's Office returning a proposal is a real transition into the
     * existing ORPS hand-off state, recorded with its actor, remarks and time.
     */
    @Test
    void theChancellorCanReturnAProposalToOrpsAndTheTransitionIsPersisted() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");

        mockMvc.perform(returnRequest(proposal.getId(), "Please re-check the budget routing.")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposal.status").value("RETURNED_TO_RPS"))
                .andExpect(jsonPath("$.message").exists());

        proposalRepository.flush();
        assertEquals("RETURNED_TO_RPS", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));

        Map<String, Object> history = jdbcTemplate.queryForMap(
                "SELECT from_status, to_status, actor_role, actor_name, remarks, source, changed_at "
                        + "FROM proposal_status_history WHERE proposal_id = ?", proposal.getId());
        assertEquals("FOR_OC_APPROVAL", history.get("from_status"));
        assertEquals("RETURNED_TO_RPS", history.get("to_status"));
        assertEquals("OC", history.get("actor_role"), "the office that acted is recorded");
        assertEquals("Chancellor", history.get("actor_name"));
        assertEquals("Please re-check the budget routing.", history.get("remarks"));
        assertEquals("APPLICATION", history.get("source"));
        assertNotNull(history.get("changed_at"), "the transition is dated");
    }

    @Test
    void onlyTheChancellorCanReturnAProposalToOrps() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");

        mockMvc.perform(returnRequest(proposal.getId(), "not allowed")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + proponentToken))
                .andExpect(status().isForbidden());

        proposalRepository.flush();
        assertEquals("FOR_OC_APPROVAL", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
        assertEquals(0, historyCount(proposal.getId()), "a refused action records nothing");
    }

    @Test
    void aSecondReturnIsRefusedAndRecordsOnlyOneTransition() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");

        mockMvc.perform(returnRequest(proposal.getId(), null)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isOk());
        mockMvc.perform(returnRequest(proposal.getId(), null)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").exists());

        proposalRepository.flush();
        assertEquals("RETURNED_TO_RPS", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
        assertEquals(1, historyCount(proposal.getId()));
    }

    @Test
    void aProposalThatIsNotAwaitingTheChancellorCannotBeReturned() throws Exception {
        Proposal proposal = proposal("FOR_OVCAF_APPROVAL");

        mockMvc.perform(returnRequest(proposal.getId(), null)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").exists());

        proposalRepository.flush();
        assertEquals("FOR_OVCAF_APPROVAL", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
        assertEquals(0, historyCount(proposal.getId()));
    }

    /** An approval is audited too: the same transition the status shows is recorded. */
    @Test
    void anOcApprovalRecordsItsTransitionInTheHistoryTable() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");

        mockMvc.perform(approveRequest(proposal.getId(), null, "SO-2026-200", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isOk());

        proposalRepository.flush();
        Map<String, Object> history = jdbcTemplate.queryForMap(
                "SELECT from_status, to_status, actor_role, actor_name "
                        + "FROM proposal_status_history WHERE proposal_id = ?", proposal.getId());
        assertEquals("FOR_OC_APPROVAL", history.get("from_status"));
        assertEquals("APPROVED", history.get("to_status"));
        assertEquals("OC", history.get("actor_role"));
        assertEquals("Chancellor", history.get("actor_name"));
        assertEquals(1, historyCount(proposal.getId()));
    }

    /** A proposal OVCRIGE routed to OVCAF for budget validation. */
    private Proposal ovcafProposal() {
        Proposal proposal = proposal("FOR_OVCAF_APPROVAL");
        proposal.setNeedsBudget(Boolean.TRUE);
        return proposalRepository.saveAndFlush(proposal);
    }

    private static final String CHECKED =
            "\"budgetComplete\":true,\"budgetComputationCorrect\":true,"
            + "\"supportingDocsComplete\":true,\"expensesReasonable\":true,"
            + "\"fundingSourceIdentified\":true,\"complianceVerified\":true";

    private static String validationBody(String decision, String remarks, boolean checked) {
        String checks = checked ? CHECKED
                : "\"budgetComplete\":false,\"budgetComputationCorrect\":false,"
                    + "\"supportingDocsComplete\":false,\"expensesReasonable\":false,"
                    + "\"fundingSourceIdentified\":false,\"complianceVerified\":false";
        String remarkValue = remarks == null ? "null" : "\"" + remarks + "\"";
        return "{\"decision\":\"" + decision + "\",\"remarks\":" + remarkValue + "," + checks + "}";
    }

    private int ocNotifications(String title) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM notifications WHERE user_id = ? AND title = ?",
                Integer.class, oc.getId(), title);
    }

    private int rpsNotifications(String type) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM notifications n JOIN users u ON u.id = n.user_id "
                        + "WHERE u.role = 'RPS_STAFF' AND n.type = ?",
                Integer.class, type);
    }

    @Test
    void ovcafBudgetApprovalNotifiesOcOnceAndRecordsTheTransition() throws Exception {
        Proposal proposal = ovcafProposal();

        mockMvc.perform(post("/api/ovcaf/proposals/{id}/validate", proposal.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validationBody("APPROVED_ENDORSED", null, true))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isCreated());

        proposalRepository.flush();
        assertEquals("FOR_OC_APPROVAL", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
        assertEquals(1, ocNotifications("Budget Validated by OVCAF"),
                "OVCAF approving the budget must tell the Chancellor's Office exactly once");
        assertEquals(0, ocNotifications("Proposal Approved for Implementation"),
                "OVCAF must never issue the final approval itself");
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM proposal_status_history WHERE proposal_id = ? "
                        + "AND from_status = 'FOR_OVCAF_APPROVAL' AND to_status = 'FOR_OC_APPROVAL'",
                Integer.class, proposal.getId()),
                "the OVCAF transition must be audited");

        // The same decision cannot be submitted twice, and it cannot duplicate the alert.
        mockMvc.perform(post("/api/ovcaf/proposals/{id}/validate", proposal.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validationBody("APPROVED_ENDORSED", null, true))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isConflict());
        assertEquals(1, ocNotifications("Budget Validated by OVCAF"));
    }

    @Test
    void ovcafReturnRequiresRemarksAndHandsTheProposalToOrps() throws Exception {
        Proposal proposal = ovcafProposal();

        mockMvc.perform(post("/api/ovcaf/proposals/{id}/validate", proposal.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validationBody("RETURNED_FOR_REVISION", null, false))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("Remarks are required")));

        mockMvc.perform(post("/api/ovcaf/proposals/{id}/validate", proposal.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validationBody("RETURNED_FOR_REVISION", "Correct the MOOE line.", false))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isCreated());

        proposalRepository.flush();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, return_kind, return_remarks, returned_by_office "
                        + "FROM proposals WHERE id = ?", proposal.getId());
        assertEquals("RETURNED_TO_RPS", row.get("status"));
        assertEquals("REVISION", row.get("return_kind"));
        assertEquals("Correct the MOOE line.", row.get("return_remarks"));
        assertEquals("OVCAF", row.get("returned_by_office"));
        assertTrue(rpsNotifications(NotificationTypes.REVISION) >= 1,
                "ORPS must be told that the proposal awaits its revision hand-off");
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM proposal_status_history WHERE proposal_id = ? "
                        + "AND to_status = 'RETURNED_TO_RPS'",
                Integer.class, proposal.getId()));
    }

    @Test
    void ovcafRejectionRequiresRemarksAndHandsTheProposalToOrps() throws Exception {
        Proposal proposal = ovcafProposal();

        mockMvc.perform(post("/api/ovcaf/proposals/{id}/validate", proposal.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validationBody("REJECTED", " ", false))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/ovcaf/proposals/{id}/validate", proposal.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validationBody("REJECTED", "Not a fundable expense.", false))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isCreated());

        proposalRepository.flush();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, return_kind, return_remarks FROM proposals WHERE id = ?", proposal.getId());
        assertEquals("RETURNED_TO_RPS", row.get("status"));
        assertEquals("REJECTION", row.get("return_kind"));
        assertEquals("Not a fundable expense.", row.get("return_remarks"));
        assertTrue(rpsNotifications(NotificationTypes.REJECTION) >= 1,
                "ORPS must receive the rejection reason for finalization");
        // The proponent is not notified until ORPS finalizes the rejection.
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM notifications WHERE user_id = ? AND type = 'REJECTION'",
                Integer.class, proponent.getId()));
    }

    @Test
    void anImplementationApprovedProposalCannotBeEvaluatedAgain() throws Exception {
        Proposal proposal = proposal("APPROVED");
        proposal.setSoNumber("SO-2026-LOCK-" + System.nanoTime());
        proposal.setSoUploadedAt(java.time.LocalDateTime.now());
        proposalRepository.saveAndFlush(proposal);

        mockMvc.perform(post("/api/ovcaf/proposals/{id}/validate", proposal.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validationBody("APPROVED_ENDORSED", null, true))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isConflict());

        proposalRepository.flush();
        assertEquals("APPROVED", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM ovcaf_validations WHERE proposal_id = ?",
                Integer.class, proposal.getId()),
                "no evaluation record may be created for a finalized decision");
    }

    @Test
    void anIncompleteChecklistCannotApproveThroughTheApi() throws Exception {
        Proposal proposal = ovcafProposal();

        mockMvc.perform(post("/api/ovcaf/proposals/{id}/validate", proposal.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validationBody("APPROVED_ENDORSED", null, false))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("Complete every financial validation checklist item")))
                .andExpect(jsonPath("$.error", containsString("Line-Item Budget is complete")));

        proposalRepository.flush();
        assertEquals("FOR_OVCAF_APPROVAL", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM ovcaf_validations WHERE proposal_id = ?",
                Integer.class, proposal.getId()),
                "an incomplete approval must not create a validation record");
    }

    private int ovcafNotificationCount(String title) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM notifications WHERE user_id = ? AND title = ?",
                Integer.class, ovcaf.getId(), title);
    }

    /**
     * The routing decision belongs to OVCRIGE alone. Neither the Chancellor's Office,
     * which receives the proposal later, nor the proponent may choose the budget route.
     */
    @Test
    void onlyOvcrigeCanChooseTheBudgetRoute() throws Exception {
        Proposal proposal = proposal("REC_APPROVED");

        mockMvc.perform(forwardToOvcaf(proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(forwardToOc(proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(forwardToOvcaf(proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + proponentToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(forwardToOc(proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + proponentToken))
                .andExpect(status().isForbidden());

        assertEquals("REC_APPROVED", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
        assertNull(jdbcTemplate.queryForObject(
                "SELECT needs_budget FROM proposals WHERE id = ?", Boolean.class, proposal.getId()));
        assertEquals(0, historyCount(proposal.getId()), "a refused action records nothing");
        assertEquals(0, ocNotifications("Final Approval Required"),
                "the Chancellor's Office must not be alerted by a refused route");
    }

    /**
     * A proposal can be routed only from OVCRIGE's second stage. Once the proposal has
     * moved on, re-routing it is refused rather than silently rewriting the decision.
     */
    @Test
    void aProposalCannotBeRoutedOutsideOvcrigesSecondStage() throws Exception {
        Proposal atOc = proposal("FOR_OC_APPROVAL");
        proposalRepository.saveAndFlush(atOc);

        mockMvc.perform(forwardToOvcaf(atOc.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcrigeToken))
                .andExpect(status().isForbidden());

        assertEquals("FOR_OC_APPROVAL", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, atOc.getId()));

        // At FOR_OC_APPROVAL an OVCRIGE forward-to-oc is a no-op; once approved the
        // proposal is final, so the same call is refused.
        Proposal approved = proposal("APPROVED");
        proposalRepository.saveAndFlush(approved);

        mockMvc.perform(forwardToOc(approved.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcrigeToken))
                .andExpect(status().isForbidden());

        assertEquals("APPROVED", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, approved.getId()));
    }

    /** Path A: OVCRIGE routes to OVCAF, and only OVCAF is asked to act. */
    @Test
    void ovcrigeRoutesAProposalToOvcafAndOnlyOvcafIsAlerted() throws Exception {
        Proposal proposal = proposal("REC_APPROVED");

        mockMvc.perform(forwardToOvcaf(proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcrigeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FOR_OVCAF_APPROVAL"));

        proposalRepository.flush();
        assertEquals("FOR_OVCAF_APPROVAL", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
        assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject(
                "SELECT needs_budget FROM proposals WHERE id = ?", Boolean.class, proposal.getId()),
                "the route itself records that the budget must be validated");
        assertEquals(1, ovcafNotificationCount("Proposal for OVCAF Budget Validation"),
                "OVCAF is notified of the proposal routed to it");
        assertEquals(0, ocNotifications("Final Approval Required"),
                "the Chancellor's Office is not responsible yet");

        Map<String, Object> history = jdbcTemplate.queryForMap(
                "SELECT from_status, to_status, actor_role, actor_name "
                        + "FROM proposal_status_history WHERE proposal_id = ?", proposal.getId());
        assertEquals("REC_APPROVED", history.get("from_status"));
        assertEquals("FOR_OVCAF_APPROVAL", history.get("to_status"));
        assertEquals("OVCRIGE", history.get("actor_role"), "the office that routed is recorded");
        assertEquals("OVCRIGE Director", history.get("actor_name"));
    }

    /** Path B: OVCRIGE routes straight to OC and OVCAF is never involved. */
    @Test
    void ovcrigeRoutesAProposalStraightToOcWithoutBudgetValidation() throws Exception {
        Proposal proposal = proposal("REC_APPROVED");

        mockMvc.perform(forwardToOc(proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcrigeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FOR_OC_APPROVAL"));

        proposalRepository.flush();
        assertEquals("FOR_OC_APPROVAL", jdbcTemplate.queryForObject(
                "SELECT status FROM proposals WHERE id = ?", String.class, proposal.getId()));
        assertEquals(Boolean.FALSE, jdbcTemplate.queryForObject(
                "SELECT needs_budget FROM proposals WHERE id = ?", Boolean.class, proposal.getId()),
                "the route itself records that no budget validation is required");
        assertEquals(1, ocNotifications("Final Approval Required"),
                "the Chancellor's Office is notified of the proposal routed to it");
        assertEquals(0, ovcafNotifications(NotificationTypes.FUNDING).size(),
                "OVCAF is never asked to validate a budget it was not routed");

        mockMvc.perform(get("/api/ovcaf/proposals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id",
                        org.hamcrest.Matchers.not(hasItem(proposal.getId().intValue()))));
        mockMvc.perform(get("/api/ovcaf/proposals/{id}", proposal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ovcafToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(approveRequest(proposal.getId(), null, "SO-2026-400", null)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposal.status").value("APPROVED"));
    }

    @Test
    void ovcafEndpointsRequireTheOvcafRole() throws Exception {
        mockMvc.perform(get("/api/ovcaf/proposals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ocToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/ovcaf/proposals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + proponentToken))
                .andExpect(status().isForbidden());
    }
}
