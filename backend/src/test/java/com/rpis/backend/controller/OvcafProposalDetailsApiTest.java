package com.rpis.backend.controller;

import com.rpis.backend.model.Proposal;
import com.rpis.backend.model.User;
import com.rpis.backend.repository.OvcafValidationRepository;
import com.rpis.backend.repository.ProposalRepository;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.service.NotificationService;
import com.rpis.backend.service.OvcafService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP-level wiring test for the OVCAF proposal detail response: the JSON exposes the
 * form's Project Leader and the stored Line-Item Budget path (without a display name),
 * and reachability follows OVCRIGE's {@code needsBudget} routing decision rather than an
 * OC-issued Special Order, since OC acts after OVCAF.
 */
class OvcafProposalDetailsApiTest {

    private static final Long PROPOSAL_ID = 78L;
    private static final String STORED_PATH =
            "budget-files/e2e28185-53ba-4b72-b745-231e9d8a0b9a_line-item-budget.docx";

    private ProposalRepository proposalRepository;
    private OvcafValidationRepository validationRepository;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        proposalRepository = mock(ProposalRepository.class);
        validationRepository = mock(OvcafValidationRepository.class);
        OvcafService service = new OvcafService(proposalRepository, validationRepository,
                mock(UserRepository.class),
                mock(com.rpis.backend.repository.ProposalStatusHistoryRepository.class),
                mock(NotificationService.class),
                mock(com.rpis.backend.service.ProposalNotificationPolicy.class),
                mock(com.rpis.backend.security.CurrentUser.class));
        mockMvc = MockMvcBuilders.standaloneSetup(new OvcafController(service)).build();
    }

    private Proposal proposal(String status) {
        Proposal proposal = new Proposal();
        proposal.setId(PROPOSAL_ID);
        proposal.setDocumentId("MSUN-ORPS-DA-117-2026-REV00");
        proposal.setProjectTitle("Mangrove Monitoring");
        proposal.setCollege("College of Science and Mathematics");
        proposal.setStatus(status);
        proposal.setSoNumber("SO-2026-117");
        proposal.setSoUploadedAt(java.time.LocalDateTime.of(2026, 8, 25, 15, 10));

        User account = new User();
        account.setId(9L);
        account.setName("Proponent User");
        proposal.setProponent(account);
        return proposal;
    }

    private void returned(Proposal proposal) {
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(validationRepository.findTopByProposalIdOrderByCreatedAtDesc(PROPOSAL_ID))
                .thenReturn(Optional.empty());
    }

    @Test
    void theResponseCarriesTheFormProjectLeaderAndTheAttachedDocument() throws Exception {
        Proposal proposal = proposal("FOR_OC_APPROVAL");
        proposal.setProjectLeader("Andrea Mae Villanueva");
        // Existing records store only the path; the client derives the display name.
        proposal.setBeneficiariesFilePath(STORED_PATH);
        returned(proposal);

        mockMvc.perform(get("/api/ovcaf/proposals/{id}", PROPOSAL_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectLeader").value("Andrea Mae Villanueva"))
                .andExpect(jsonPath("$.proponentName").value("Andrea Mae Villanueva"))
                .andExpect(jsonPath("$.beneficiariesFilePath").value(STORED_PATH))
                .andExpect(jsonPath("$.beneficiariesFileName").doesNotExist());
    }

    @Test
    void aProposalWithoutADocumentReportsNoReference() throws Exception {
        Proposal proposal = proposal("FOR_OVCAF_APPROVAL");
        proposal.setProjectLeader("Andrea Mae Villanueva");
        returned(proposal);

        mockMvc.perform(get("/api/ovcaf/proposals/{id}", PROPOSAL_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.beneficiariesFileName").doesNotExist())
                .andExpect(jsonPath("$.beneficiariesFilePath").doesNotExist());
    }

    @Test
    void aDraftIsNotReachableThroughTheOvcafDetailRoute() throws Exception {
        returned(proposal("DRAFT"));

        mockMvc.perform(get("/api/ovcaf/proposals/{id}", PROPOSAL_ID))
                .andExpect(status().isNotFound());
    }

    /** OC issues the SO after budget validation, so a missing SO must not hide a proposal from OVCAF. */
    @Test
    void aProposalAwaitingBudgetValidationIsReachableBeforeTheSpecialOrder() throws Exception {
        Proposal awaiting = proposal("FOR_OVCAF_APPROVAL");
        awaiting.setSoNumber(null);
        awaiting.setSoUploadedAt(null);
        returned(awaiting);

        mockMvc.perform(get("/api/ovcaf/proposals/{id}", PROPOSAL_ID))
                .andExpect(status().isOk());
    }

    /** Routed straight to OC ({@code needsBudget} false), so it must not be reachable even by id. */
    @Test
    void aProposalRoutedWithoutBudgetValidationIsNotReachable() throws Exception {
        Proposal withoutBudget = proposal("FOR_OC_APPROVAL");
        withoutBudget.setNeedsBudget(false);
        returned(withoutBudget);

        mockMvc.perform(get("/api/ovcaf/proposals/{id}", PROPOSAL_ID))
                .andExpect(status().isNotFound());
    }
}
