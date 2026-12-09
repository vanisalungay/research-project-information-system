package com.rpis.backend.service;

import com.rpis.backend.dto.OvcafProposalResponse;
import com.rpis.backend.dto.OvcafValidationRequest;
import com.rpis.backend.model.OvcafValidation;
import com.rpis.backend.model.Proposal;
import com.rpis.backend.model.User;
import com.rpis.backend.repository.OvcafValidationRepository;
import com.rpis.backend.repository.ProposalRepository;
import com.rpis.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for what OVCAF is shown on a proposal card and details page.
 * <p>
 * Two rules are covered here:
 * <ul>
 *   <li>the "Proponent" shown is the name typed into the proposal form
 *       ({@code projectLeader}), not the generic login account that owns the record;</li>
 *   <li>the attached Line-Item Budget document (name + stored path) is carried by the
 *       response, and a draft is never reachable through the OVCAF detail route.</li>
 * </ul>
 */
class OvcafServiceTest {

    private static final Long PROPOSAL_ID = 117L;

    private ProposalRepository proposalRepository;
    private OvcafValidationRepository validationRepository;
    private com.rpis.backend.repository.ProposalStatusHistoryRepository statusHistoryRepository;
    private ProposalNotificationPolicy notificationPolicy;
    private OvcafService service;
    private Proposal proposal;

    @BeforeEach
    void setUp() {
        proposalRepository = mock(ProposalRepository.class);
        validationRepository = mock(OvcafValidationRepository.class);
        statusHistoryRepository = mock(com.rpis.backend.repository.ProposalStatusHistoryRepository.class);
        notificationPolicy = mock(ProposalNotificationPolicy.class);
        UserRepository userRepository = mock(UserRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        service = new OvcafService(proposalRepository, validationRepository, userRepository,
                statusHistoryRepository,
                notificationService,
                notificationPolicy,
                mock(com.rpis.backend.security.CurrentUser.class));

        proposal = new Proposal();
        proposal.setId(PROPOSAL_ID);
        proposal.setDocumentId("MSUN-ORPS-DA-117-2026-REV00");
        proposal.setProjectTitle("Coastal Research");
        proposal.setCollege("College of Engineering");
        proposal.setStatus("FOR_OVCAF_APPROVAL");
        proposal.setNeedsBudget(Boolean.TRUE);
    }

    private OvcafProposalResponse details() {
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(validationRepository.findTopByProposalIdOrderByCreatedAtDesc(PROPOSAL_ID))
                .thenReturn(Optional.empty());
        return service.getProposalDetails(PROPOSAL_ID);
    }

    @Test
    void theProponentIsTheNameOnTheProposalFormNotTheLoginAccount() {
        proposal.setProjectLeader("Andrea Mae Villanueva");
        User account = new User();
        account.setId(9L);
        account.setName("Proponent User");
        proposal.setProponent(account);

        OvcafProposalResponse response = details();

        assertEquals("Andrea Mae Villanueva", response.getProponentName(),
                "the form's Proponent Name must win over the generic account name");
        assertEquals(9L, response.getProponentId(),
                "the account relationship is still reported for authorization/notification");
    }

    @Test
    void theLoginAccountIsOnlyAFallbackWhenTheFormNameIsBlank() {
        proposal.setProjectLeader("   ");
        User account = new User();
        account.setId(9L);
        account.setName("Proponent User");
        proposal.setProponent(account);

        assertEquals("Proponent User", details().getProponentName());
    }

    @Test
    void theAttachedLineItemBudgetDocumentIsCarriedByTheResponse() {
        proposal.setProjectLeader("Andrea Mae Villanueva");
        proposal.setBeneficiariesFileName("Line-Item Budget.pdf");
        proposal.setBeneficiariesFilePath("budget-files/9f8e7d6c_line-item-budget.pdf");

        OvcafProposalResponse response = details();

        assertEquals("Line-Item Budget.pdf", response.getBeneficiariesFileName());
        assertEquals("budget-files/9f8e7d6c_line-item-budget.pdf", response.getBeneficiariesFilePath());
    }

    @Test
    void aProposalWithoutABudgetDocumentReportsNoDocument() {
        OvcafProposalResponse response = details();

        assertNull(response.getBeneficiariesFileName());
        assertNull(response.getBeneficiariesFilePath());
    }

    @Test
    void aDraftIsNotReachableThroughTheOvcafDetailRoute() {
        proposal.setStatus("DRAFT");
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));

        assertThrows(IllegalArgumentException.class, () -> service.getProposalDetails(PROPOSAL_ID));
    }

    @Test
    void aProposalStillInAnEarlierReviewStageIsNotReachable() {
        proposal.setStatus("RPS_REVIEW");
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));

        assertThrows(IllegalArgumentException.class, () -> service.getProposalDetails(PROPOSAL_ID));
    }

    @Test
    void everyStatusInTheOvcafWorkflowCanBeOpened() {
        for (String status : new String[] {
                "FOR_OVCAF_APPROVAL", "APPROVED", "FOR_OC_APPROVAL",
                "READY_FOR_RELEASE", "RELEASED", "RETURNED", "REJECTED" }) {
            proposal.setStatus(status);
            assertEquals(status, details().getStatus(), status + " must remain reviewable");
        }
    }

    private OvcafValidationRequest decision(String value) {
        OvcafValidationRequest request = new OvcafValidationRequest();
        request.setDecision(value);
        return request;
    }

    /** An approval carries the complete six-item checklist. */
    private OvcafValidationRequest approvalDecision() {
        OvcafValidationRequest request = decision("APPROVED_ENDORSED");
        request.setBudgetComplete(true);
        request.setBudgetComputationCorrect(true);
        request.setSupportingDocsComplete(true);
        request.setExpensesReasonable(true);
        request.setFundingSourceIdentified(true);
        request.setComplianceVerified(true);
        return request;
    }

    /** A negative decision must state why. */
    private OvcafValidationRequest decisionWithRemarks(String value, String remarks) {
        OvcafValidationRequest request = decision(value);
        request.setRemarks(remarks);
        return request;
    }

    /**
     * OVCRIGE routed the proposal to OVCAF before the Chancellor's Office ever sees it,
     * so there is no Special Order yet - OC issues it later. OVCAF's budget approval
     * must therefore not depend on one.
     */
    @Test
    void approvingTheBudgetNeedsNoSpecialOrderAndForwardsTheProposalToTheChancellor() {
        assertNull(proposal.getSoNumber(), "OVC has not acted yet, so no SO can exist");
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(validationRepository.save(any(OvcafValidation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(proposalRepository.save(any(Proposal.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        OvcafValidation validation = service.submitValidation(PROPOSAL_ID, approvalDecision());

        assertEquals("APPROVED_ENDORSED", validation.getDecision());
        assertEquals("FOR_OC_APPROVAL", proposal.getStatus(),
                "OVCAF's approval hands the proposal to OC, never to implementation");
        assertEquals(Boolean.TRUE, proposal.getNeedsBudget(),
                "the validated proposal stays on the budget route");
        assertNull(proposal.getSoNumber(), "OVCAF must not invent a Special Order");
        assertTrue(Boolean.TRUE.equals(validation.getBudgetEndorsed()),
                "OVCAF's budget endorsement is recorded");
    }

    @Test
    void aProposalRoutedStraightToTheChancellorIsNotOvcafsToValidate() {
        proposal.setStatus("FOR_OC_APPROVAL");
        proposal.setNeedsBudget(Boolean.FALSE);
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.submitValidation(PROPOSAL_ID, approvalDecision()));

        assertTrue(error.getMessage().contains("forwarded by OVCRIGE for budget validation"),
                error.getMessage());
        assertEquals("FOR_OC_APPROVAL", proposal.getStatus());
    }

    /**
     * A legacy record that already passed through the old OC-first flow: the
     * Chancellor's Office approved it and issued the SO, and it waited with OVCAF for
     * fund release. New proposals no longer take this route; these tests keep the
     * historic release path working for records that do.
     */
    private void makeLegacyReadyForRelease() {
        proposal.setStatus("READY_FOR_RELEASE");
        proposal.setSoNumber("SO-2026-117");
        proposal.setSoUploadedAt(java.time.LocalDateTime.of(2026, 8, 25, 15, 10));
    }

    private OvcafValidation budgetApprovedValidation() {
        OvcafValidation validation = new OvcafValidation();
        validation.setProposal(proposal);
        validation.setBudgetEndorsed(true);
        return validation;
    }

    @Test
    void releasingTheBudgetCompletesTheChainAndMarksTheProposalApprovedForImplementation() {
        makeLegacyReadyForRelease();
        OvcafValidation validation = budgetApprovedValidation();
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(validationRepository.findTopByProposalIdOrderByCreatedAtDesc(PROPOSAL_ID))
                .thenReturn(Optional.of(validation));
        when(validationRepository.save(any(OvcafValidation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(proposalRepository.save(any(Proposal.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Proposal saved = service.releaseFunds(PROPOSAL_ID, 5L);

        assertEquals("APPROVED", saved.getStatus(),
                "the release is the transition to Implementation Approved");
        assertTrue(Boolean.TRUE.equals(validation.getFundsReleased()));
        assertEquals(5L, validation.getReleasedBy());
        assertTrue(validation.getFundsReleasedAt() != null, "the release is dated");
    }

    @Test
    void releasingTheBudgetWithoutARecordedBudgetApprovalIsRefused() {
        makeLegacyReadyForRelease();
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(validationRepository.findTopByProposalIdOrderByCreatedAtDesc(PROPOSAL_ID))
                .thenReturn(Optional.empty());

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.releaseFunds(PROPOSAL_ID, 5L));

        assertTrue(error.getMessage().contains("approve the budget"), error.getMessage());
        assertEquals("READY_FOR_RELEASE", proposal.getStatus(),
                "a refused release must not approve the proposal");
    }

    @Test
    void releasingABudgetWhileItIsStillAwaitingOvcafApprovalIsRefused() {
        // FOR_OVCAF_APPROVAL means OVCAF has not approved the budget yet, whatever a
        // stale validation row says.
        proposal.setStatus("FOR_OVCAF_APPROVAL");
        proposal.setSoNumber("SO-2026-118");
        proposal.setSoUploadedAt(java.time.LocalDateTime.of(2026, 8, 25, 15, 10));
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(validationRepository.findTopByProposalIdOrderByCreatedAtDesc(PROPOSAL_ID))
                .thenReturn(Optional.of(budgetApprovedValidation()));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.releaseFunds(PROPOSAL_ID, 5L));

        assertTrue(error.getMessage().contains("not awaiting fund release"), error.getMessage());
        assertEquals("FOR_OVCAF_APPROVAL", proposal.getStatus());
    }

    @Test
    void returningAProposalHandsItToOrpsForRevision() {
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(validationRepository.save(any(OvcafValidation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(proposalRepository.save(any(Proposal.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.submitValidation(PROPOSAL_ID,
                decisionWithRemarks("RETURNED_FOR_REVISION", "Recompute the MOOE line."));
        assertEquals("RETURNED_TO_RPS", proposal.getStatus());
        assertEquals("REVISION", proposal.getReturnKind());
        assertEquals("Recompute the MOOE line.", proposal.getReturnRemarks());
        assertEquals("OVCAF", proposal.getReturnedByOffice());
    }

    @Test
    void rejectingAProposalHandsItToOrpsForFinalization() {
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(validationRepository.save(any(OvcafValidation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(proposalRepository.save(any(Proposal.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.submitValidation(PROPOSAL_ID,
                decisionWithRemarks("REJECTED", "Not a fundable expense."));
        assertEquals("RETURNED_TO_RPS", proposal.getStatus());
        assertEquals("REJECTION", proposal.getReturnKind());
        assertEquals("Not a fundable expense.", proposal.getReturnRemarks());
        assertEquals("OVCAF", proposal.getReturnedByOffice());
    }

    @Test
    void anApprovalWithAnIncompleteChecklistIsRefused() {
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        OvcafValidationRequest request = decision("APPROVED_ENDORSED");
        request.setBudgetComplete(true);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.submitValidation(PROPOSAL_ID, request));
        assertTrue(error.getMessage().contains("Missing:"), error.getMessage());
        assertEquals("FOR_OVCAF_APPROVAL", proposal.getStatus());
    }

    @Test
    void aReturnOrRejectionWithoutRemarksIsRefused() {
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.submitValidation(PROPOSAL_ID, decision("RETURNED_FOR_REVISION")));
        assertTrue(error.getMessage().contains("Remarks are required"), error.getMessage());
        assertEquals("FOR_OVCAF_APPROVAL", proposal.getStatus());
    }

    @Test
    void aProposalAlreadyForwardedToTheChancellorCannotBeReturnedByOvcaf() {
        proposal.setStatus("FOR_OC_APPROVAL");
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.submitValidation(PROPOSAL_ID,
                        decisionWithRemarks("RETURNED_FOR_REVISION", "Budget revised again.")));
        assertTrue(error.getMessage().contains("not awaiting OVCAF budget evaluation"),
                error.getMessage());
        assertEquals("FOR_OC_APPROVAL", proposal.getStatus(),
                "the hand-off to OC must not be undone by a stale OVCAF request");
    }

    @Test
    void anAlreadyDecidedProposalCannotBeValidatedAgain() {
        proposal.setStatus("APPROVED");
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));

        assertThrows(IllegalStateException.class,
                () -> service.submitValidation(PROPOSAL_ID, decision("APPROVED_ENDORSED")));
        assertEquals("APPROVED", proposal.getStatus());
    }

    @Test
    void anUnknownDecisionIsRejected() {
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));

        assertThrows(IllegalArgumentException.class,
                () -> service.submitValidation(PROPOSAL_ID, decision("MAYBE")));
        assertEquals("FOR_OVCAF_APPROVAL", proposal.getStatus());
    }

    @Test
    void thePendingListShowsWhatOvcrigeRoutedForBudgetValidation() {
        // A proposal OVCRIGE routed to OVCAF is OVCAF's work from that moment; it needs
        // no issued Special Order to appear, because OC has not acted yet.
        assertNull(proposal.getSoNumber());
        when(proposalRepository.findByStatus("FOR_OVCAF_APPROVAL")).thenReturn(java.util.List.of(proposal));
        when(validationRepository.findTopByProposalIdOrderByCreatedAtDesc(PROPOSAL_ID))
                .thenReturn(Optional.empty());

        assertEquals(1, service.getPendingValidationProposals().size());
    }

    @Test
    void anApprovalNotifiesThroughTheSharedPolicyAndRecordsHistory() {
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(validationRepository.save(any(OvcafValidation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(proposalRepository.save(any(Proposal.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.submitValidation(PROPOSAL_ID, approvalDecision());

        org.mockito.Mockito.verify(notificationPolicy).notifyOvcafBudgetApproved(proposal);
        org.mockito.ArgumentCaptor<com.rpis.backend.model.ProposalStatusHistory> row =
                org.mockito.ArgumentCaptor.forClass(com.rpis.backend.model.ProposalStatusHistory.class);
        org.mockito.Mockito.verify(statusHistoryRepository).save(row.capture());
        assertEquals("FOR_OVCAF_APPROVAL", row.getValue().getFromStatus());
        assertEquals("FOR_OC_APPROVAL", row.getValue().getToStatus(),
                "the history records the corrected hand-off from OVCAF to OC");
        assertEquals("OVCAF", row.getValue().getActorRole());
    }

    @Test
    void aReturnNotifiesOrpsOnlyAndRecordsTheHandOff() {
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(validationRepository.save(any(OvcafValidation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(proposalRepository.save(any(Proposal.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.submitValidation(PROPOSAL_ID,
                decisionWithRemarks("RETURNED_FOR_REVISION", "Correct the MOOE line."));

        org.mockito.Mockito.verify(notificationPolicy)
                .notifyOvcafReturned(proposal, "Correct the MOOE line.");
        org.mockito.Mockito.verify(statusHistoryRepository)
                .save(any(com.rpis.backend.model.ProposalStatusHistory.class));
        org.mockito.Mockito.verify(notificationPolicy, org.mockito.Mockito.never())
                .notifyOvcafBudgetApproved(any(Proposal.class));
    }

    @Test
    void aRejectionNotifiesOrpsWithTheReason() {
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));
        when(validationRepository.save(any(OvcafValidation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(proposalRepository.save(any(Proposal.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.submitValidation(PROPOSAL_ID,
                decisionWithRemarks("REJECTED", "Not a fundable expense."));

        org.mockito.Mockito.verify(notificationPolicy)
                .notifyRpsRejectionReturned(proposal, "Not a fundable expense.", "OVCAF");
    }

    @Test
    void authorizingAnImplementationApprovedProjectIsRefused() {
        proposal.setStatus("APPROVED");
        proposal.setSoNumber("SO-2026-119");
        proposal.setSoUploadedAt(java.time.LocalDateTime.of(2026, 8, 25, 15, 10));
        when(proposalRepository.findById(PROPOSAL_ID)).thenReturn(Optional.of(proposal));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.authorizeBudget(PROPOSAL_ID, 5L));
        assertTrue(error.getMessage().contains("not awaiting fund release"), error.getMessage());
        assertEquals("APPROVED", proposal.getStatus());
    }
}
