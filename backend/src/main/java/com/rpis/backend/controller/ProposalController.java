package com.rpis.backend.controller;

import com.rpis.backend.dto.DuplicateProposalRequest;
import com.rpis.backend.dto.FieldRemarkRequest;
import com.rpis.backend.dto.ForwardRevisionRequest;
import com.rpis.backend.dto.ProposalRequest;
import com.rpis.backend.dto.ProposalSectionRemarksResponse;
import com.rpis.backend.dto.ProposalVersionResponse;
import com.rpis.backend.dto.RejectToRpsRequest;
import com.rpis.backend.dto.ReturnRevisionRequest;
import com.rpis.backend.dto.ReturnToOvcrigeRequest;
import com.rpis.backend.model.CooperatingAgency;
import com.rpis.backend.model.Proposal;
import com.rpis.backend.model.ProposalReview;
import com.rpis.backend.service.CooperatingAgencyService;
import com.rpis.backend.service.ProposalReviewService;
import com.rpis.backend.service.ProposalSectionRemarkService;
import com.rpis.backend.service.ProposalService;
import com.rpis.backend.service.ProposalVersionService;
import com.rpis.backend.storage.UploadStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@RestController
@RequestMapping("/api/proposals")
@RequiredArgsConstructor
public class ProposalController {

    private final ProposalService proposalService;
    private final ProposalReviewService reviewService;
    private final ProposalVersionService proposalVersionService;
    private final ProposalSectionRemarkService sectionRemarkService;
    private final CooperatingAgencyService cooperatingAgencyService;
    private final UploadStorage uploadStorage;

    @GetMapping
    public ResponseEntity<List<Proposal>> getProposals(
            @RequestParam(required = false) Long proponentId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String[] statusIn,
            @RequestParam(required = false) String sort) {
        // Ownership is resolved from the authenticated principal inside the service;
        // a Proponent can never use proponentId/status params to read another user's
        // proposals.
        List<String> statuses = (statusIn != null && statusIn.length > 0) ? List.of(statusIn) : null;
        // Opt-in: the service recognises submittedAt, endorsedAt, returnedAt,
        // revisionForwardedAt, updatedAt and createdAt; anything else keeps the
        // repository's default ordering for existing callers.
        return ResponseEntity.ok(proposalService.getProposalsForCurrentUser(
                proponentId, status, statuses, sort));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Proposal> getProposalById(@PathVariable Long id) {
        return ResponseEntity.ok(proposalService.getProposalByIdForCurrentUser(id));
    }

    /**
     * One page of the caller's authorized proposals. Filtering, search, ordering and
     * pagination are server-side; the array endpoint above remains for existing callers.
     */
    @GetMapping("/page")
    public ResponseEntity<com.rpis.backend.dto.ProposalPageResponse> getProposalPage(
            @RequestParam(required = false) Long proponentId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String[] statusIn,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String college,
            @RequestParam(required = false) String submittedFrom,
            @RequestParam(required = false) String submittedTo,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        List<String> statuses = (statusIn != null && statusIn.length > 0) ? List.of(statusIn) : null;
        return ResponseEntity.ok(proposalService.getProposalPage(
                proponentId, status, statuses, sort, search, college,
                submittedFrom, submittedTo, page, size));
    }

    /**
     * The cooperating agencies (section 02) selected on a proposal, in directory
     * order. The Create Proposal and Revision forms read this to restore the
     * checklist when a saved proposal is edited. Ownership is enforced by the
     * service, so a Proponent can only read the selection of their own proposal.
     */
    @GetMapping("/{id}/cooperating-agencies")
    public ResponseEntity<List<CooperatingAgency>> getCooperatingAgencies(@PathVariable Long id) {
        proposalService.getProposalByIdForCurrentUser(id);
        return ResponseEntity.ok(cooperatingAgencyService.getSelection(id));
    }

    // ========== SUBMISSION & REVISION HISTORY ==========

    @GetMapping("/{id}/versions")
    public ResponseEntity<List<ProposalVersionResponse>> getProposalVersions(@PathVariable Long id) {
        // Ownership check before exposing revision history.
        proposalService.getProposalByIdForCurrentUser(id);
        return ResponseEntity.ok(proposalVersionService.getVersions(id));
    }

    @GetMapping("/{id}/versions/{versionNumber}")
    public ResponseEntity<ProposalVersionResponse> getProposalVersion(
            @PathVariable Long id,
            @PathVariable Integer versionNumber) {
        proposalService.getProposalByIdForCurrentUser(id);
        return ResponseEntity.ok(proposalVersionService.getVersion(id, versionNumber));
    }

    @PostMapping
    public ResponseEntity<Proposal> createProposal(@RequestBody ProposalRequest request) {
        Proposal saved = proposalService.saveProposal(request, null);
        return new ResponseEntity<>(saved, HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Proposal> updateProposal(
            @PathVariable Long id,
            @RequestBody ProposalRequest request) {
        Proposal saved = proposalService.saveProposal(request, id);
        return ResponseEntity.ok(saved);
    }

    /**
     * Technology Map image (section 13 of the Create Proposal form) upload.
     * <p>
     * The image is stored by the service and recorded on the proposal, so the
     * proposal returned here is the one the form keeps working with. The same
     * checks the form performs in the browser (PNG/JPEG only, at most 10 MB) are
     * repeated server-side and reported as a 400 with the same message.
     */
    @PostMapping(value = "/{id}/technology-map", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Proposal> uploadTechnologyMap(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {
        Proposal saved = proposalService.attachTechnologyMap(id, file);
        return ResponseEntity.ok(saved);
    }

    /**
     * Line-Item Budget file (section 25 of the Create Proposal form) upload.
     * <p>
     * The filled-out budget is stored by the service and recorded on the proposal, so
     * the proposal returned here is the one the form keeps working with. The same
     * checks the form performs in the browser (PDF or DOCX only, at most 10 MB) are
     * repeated server-side and reported as a 400 with the same message.
     */
    @PostMapping(value = "/{id}/budget-file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Proposal> uploadBudgetFile(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {
        Proposal saved = proposalService.attachBudgetFile(id, file);
        return ResponseEntity.ok(saved);
    }

    /**
     * Endorsement document (Certification &amp; Endorsement step, "Endorsed By") upload.
     * <p>
     * The Dean's signed endorsement is stored by the service and recorded on the
     * proposal, so the proposal returned here is the one the form keeps working with and
     * the document stays associated with that exact proposal. The same checks the form
     * performs in the browser (PDF only, at most 10 MB) are repeated server-side, plus
     * opening the document, so a renamed image or a corrupted PDF is answered with the
     * same 400 the form shows.
     */
    @PostMapping(value = "/{id}/endorsement-document", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Proposal> uploadEndorsementDocument(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {
        Proposal saved = proposalService.attachEndorsementDocument(id, file);
        return ResponseEntity.ok(saved);
    }

    /**
     * "Submitted By" signature upload of the Certification &amp; Endorsement step.
     * <p>
     * The proponent's signature (PNG, JPEG or PDF) is stored by the service and recorded
     * on the proposal, so the proposal returned here is the one the form keeps working
     * with and the signature stays associated with that exact proposal. The same checks
     * the form performs in the browser (image/PDF, at most 10 MB) are repeated
     * server-side, plus opening the image or PDF bytes, so a renamed or corrupted file is
     * answered with the same 400 the form shows.
     */
    @PostMapping(value = "/{id}/submitted-by-signature", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Proposal> uploadSubmittedBySignature(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {
        Proposal saved = proposalService.attachSubmittedBySignature(id, file);
        return ResponseEntity.ok(saved);
    }

    /**
     * The only status the generic route may set. Every other transition is owned by its
     * workflow endpoint (OVCRIGE routing, OVCAF budget validation, OC approval + SO,
     * revisions), so the generic route cannot be used to bypass them.
     *
     * <p>READY_FOR_RELEASE was removed from this list: under the corrected workflow no
     * office issues that state. OVCAF validates the budget and hands the proposal to OC;
     * OC alone approves it for implementation. Historical READY_FOR_RELEASE records can
     * still be completed through the fund-release action, which is gated on the
     * OC-issued Special Order.</p>
     */
    private static final Set<String> SELF_SERVICE_STATUSES = Set.of("REC_APPROVED");

    @PutMapping("/{id}/status")
    public ResponseEntity<Proposal> updateProposalStatus(
            @PathVariable Long id,
            @RequestParam String status) {
        String normalised = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!SELF_SERVICE_STATUSES.contains(normalised)) {
            throw new IllegalArgumentException(
                    "This status can only be set through its dedicated workflow action.");
        }
        Proposal updated = proposalService.updateProposalStatus(id, normalised);
        return ResponseEntity.ok(updated);
    }

    // ========== FLOW ACTIONS ==========

    /**
     * RPS endorses a reviewed proposal to OVCRIGE.
     *
     * <p>The transition itself (eligibility, idempotency and the OVCRIGE notification)
     * lives in {@link ProposalService#endorseToOvcrige(Long)} so this route cannot be
     * used to advance a proposal that is not awaiting the RPS decision.</p>
     */
    @PutMapping("/{id}/endorse")
    public ResponseEntity<Proposal> endorseProposal(@PathVariable Long id) {
        Proposal updated = proposalService.endorseToOvcrige(id);
        return ResponseEntity.ok(updated);
    }

    @PutMapping("/{id}/forward-to-rec")
    public ResponseEntity<Proposal> forwardToRec(@PathVariable Long id) {
        // OVCRIGE owns this transition; the service enforces the acting office and the
        // proposal's eligibility, and audits the status change.
        Proposal updated = proposalService.forwardToRec(id);
        return ResponseEntity.ok(updated);
    }

    /**
     * OVCRIGE routes a REC-approved proposal to OVCAF for budget validation (Path A).
     * This transition - including the "budget is required" classification, the status
     * history row and the OVCAF notification - is owned by the service.
     */
    @PutMapping("/{id}/forward-to-ovcaf")
    public ResponseEntity<Proposal> forwardToOvcaf(@PathVariable Long id) {
        Proposal updated = proposalService.forwardToOvcaf(id);
        return ResponseEntity.ok(updated);
    }

    /**
     * Forwards a proposal to the Chancellor's Office for final approval. OVCRIGE uses it
     * at its second stage to skip OVCAF (Path B, no budget). OVCAF's hand-off to OC is
     * its budget-validation decision; OC never decides the routing.
     */
    @PutMapping("/{id}/forward-to-oc")
    public ResponseEntity<Proposal> forwardToOc(@PathVariable Long id) {
        Proposal updated = proposalService.forwardToOc(id);
        return ResponseEntity.ok(updated);
    }

    /**
     * OC records the issued Special Order and gives the final approval in either path of
     * the corrected workflow. The budget routing is not decided here: OVCRIGE already
     * chose between OVCAF and OC at its second stage.
     *
     * <p>The whole decision - validation, SO persistence, status transition and
     * notification - happens in one service transaction. A failure leaves the
     * proposal at its previous stage and records nothing; the response says why so
     * the form can show the real reason instead of a generic failure.
     */
    @PutMapping("/{id}/approve-with-so")
    public ResponseEntity<?> approveWithSpecialOrder(
            @PathVariable Long id,
            @RequestParam("soNumber") String soNumber,
            @RequestParam(value = "soFile", required = false) MultipartFile soFile,
            @RequestParam(value = "needsBudget", required = false) String[] needsBudgetValues,
            @RequestParam(value = "chancellorNotes", required = false) String chancellorNotes,
            @RequestParam(value = "removeSoFile", defaultValue = "false") boolean removeSoFile) {
        try {
            // One proposal has exactly one budget classification. The array form is used on
            // purpose: a request that sends both "true" and "false" is rejected below instead
            // of the server silently keeping whichever value happened to bind first.
            Boolean needsBudget = parseBudgetClassification(needsBudgetValues);
            Proposal saved = proposalService.approveWithSpecialOrder(
                    id, soNumber, soFile, needsBudget, chancellorNotes, removeSoFile);

            Map<String, Object> response = new HashMap<>();
            response.put("proposal", saved);
            response.put("message",
                    "Proposal approved with SO and approved for implementation.");
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Invalid approval request."));
        } catch (IllegalStateException e) {
            // The proposal is no longer awaiting the Chancellor's final approval (already
            // approved, or advanced by a concurrent request). Nothing was changed.
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage()
                            : "This proposal is not awaiting final approval."));
        } catch (ResponseStatusException e) {
            return ResponseEntity.status(e.getStatusCode())
                    .body(Map.of("error", e.getReason() != null ? e.getReason() : "Approval failed."));
        }
    }

    /**
     * Saves the Special Order form of a proposal awaiting OC approval as a draft.
     * Nothing is finalized: the status, the SO date and the downstream notifications
     * are untouched, so the draft can be reopened, edited and saved again. The same
     * validation and error mapping as the final approval apply here.
     */
    @PutMapping("/{id}/special-order-draft")
    public ResponseEntity<?> saveSpecialOrderDraft(
            @PathVariable Long id,
            @RequestParam(value = "soNumber", required = false) String soNumber,
            @RequestParam(value = "soFile", required = false) MultipartFile soFile,
            @RequestParam(value = "needsBudget", required = false) String[] needsBudgetValues,
            @RequestParam(value = "chancellorNotes", required = false) String chancellorNotes,
            @RequestParam(value = "removeSoFile", defaultValue = "false") boolean removeSoFile) {
        try {
            Boolean needsBudget = parseBudgetClassification(needsBudgetValues);
            Proposal saved = proposalService.saveSpecialOrderDraft(
                    id, soNumber, soFile, needsBudget, chancellorNotes, removeSoFile);

            Map<String, Object> response = new HashMap<>();
            response.put("proposal", saved);
            response.put("message", "SO draft saved.");
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Invalid draft request."));
        } catch (IllegalStateException e) {
            // The proposal is no longer awaiting the Chancellor's final approval.
            // Caught here so the class-level handler cannot turn it into a 403.
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage()
                            : "This proposal is not awaiting final approval."));
        } catch (ResponseStatusException e) {
            return ResponseEntity.status(e.getStatusCode())
                    .body(Map.of("error", e.getReason() != null ? e.getReason() : "Saving the draft failed."));
        }
    }

    /**
     * Returns a proposal that is awaiting the Chancellor's final approval to ORPS (RPS).
     * The record goes back to {@code RETURNED_TO_RPS} so ORPS reviews it and forwards the
     * revision; the transition, the actor and the remarks are audited. Error mapping is
     * local for the same reason as {@link #approveWithSpecialOrder}.
     */
    @PutMapping("/{id}/return-to-orps")
    public ResponseEntity<?> returnToOrps(
            @PathVariable Long id,
            @RequestBody(required = false) ReturnToOvcrigeRequest request) {
        try {
            Proposal saved = proposalService.returnToOrps(
                    id, request != null ? request.getRemarks() : null);
            Map<String, Object> response = new HashMap<>();
            response.put("proposal", saved);
            response.put("message", "Proposal returned to ORPS for review and forwarding.");
            return ResponseEntity.ok(response);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage()
                            : "This proposal is not awaiting final approval."));
        } catch (ResponseStatusException e) {
            return ResponseEntity.status(e.getStatusCode())
                    .body(Map.of("error", e.getReason() != null ? e.getReason() : "Return failed."));
        }
    }

    /**
     * The original path of {@link #returnToOrps}. Kept as an alias so a client built
     * against the earlier endpoint keeps working; the action itself now routes to ORPS.
     */
    @PutMapping("/{id}/return-to-ovcrige")
    public ResponseEntity<?> returnToOvcrigeAlias(
            @PathVariable Long id,
            @RequestBody(required = false) ReturnToOvcrigeRequest request) {
        return returnToOrps(id, request);
    }

    @PutMapping("/{id}/return-revision")
    public ResponseEntity<Proposal> returnForRevision(
            @PathVariable Long id,
            @RequestBody(required = false) ReturnRevisionRequest request) {        String remarks = request != null ? request.getRemarks() : null;
        String office = request != null ? request.getReturnedByOffice() : null;
        Long userId = request != null ? request.getReturnedById() : null;
        String userName = request != null ? request.getReturnedByName() : null;
        Proposal updated = proposalService.returnForRevision(id, remarks, office, userId, userName,
                request != null ? request.getSectionRemarks() : null);
        return ResponseEntity.ok(updated);
    }

    /**
     * Section- and field-level revision remarks of a proposal, grouped by revision
     * round. Ownership is enforced by the service, so a Proponent only ever sees the
     * remarks of their own proposal while authorized reviewers keep their existing
     * access.
     */
    @GetMapping({ "/{id}/field-remarks", "/{id}/section-remarks" })
    public ResponseEntity<ProposalSectionRemarksResponse> getSectionRemarks(@PathVariable Long id) {
        proposalService.getProposalByIdForCurrentUser(id);
        return ResponseEntity.ok(sectionRemarkService.getRemarksForProposal(id));
    }

    /**
     * Creates or updates the remark a reviewer leaves beside one specific proposal
     * field (or repeated entry). Persisted immediately so the remark survives
     * navigation and refresh, and so it is available when the proposal is returned
     * for revision. Only authorized reviewer roles may call this.
     */
    @PutMapping("/{id}/field-remarks")
    public ResponseEntity<ProposalSectionRemarksResponse.Item> saveFieldRemark(
            @PathVariable Long id,
            @RequestBody FieldRemarkRequest request) {
        Proposal proposal = proposalService.getProposalByIdForCurrentUser(id);
        return ResponseEntity.ok(sectionRemarkService.upsertFieldRemark(proposal, request));
    }

    /** Removes a single field remark. Only authorized reviewer roles may call this. */
    @DeleteMapping("/{id}/field-remarks/{remarkId}")
    public ResponseEntity<Void> deleteFieldRemark(
            @PathVariable Long id,
            @PathVariable Long remarkId) {
        proposalService.getProposalByIdForCurrentUser(id);
        sectionRemarkService.deleteRemark(id, remarkId);
        return ResponseEntity.noContent().build();
    }

    /**
     * Creates a new DRAFT proposal by reusing the reusable content of an existing
     * proposal, under the Call for Proposal the proponent selected in the picker. The
     * original's status does not matter: the copy starts the normal workflow from
     * scratch and inherits no approval, review or tracking record. The call is
     * re-validated (it must exist and still be open), so no copy is created without a
     * valid selection. Authorization and identifier allocation are enforced
     * server-side.
     */
    @PostMapping("/{id}/duplicate")
    public ResponseEntity<Proposal> duplicateProposal(
            @PathVariable Long id,
            @RequestBody(required = false) DuplicateProposalRequest request) {
        Proposal duplicate = proposalService.duplicateProposal(
                id, request != null ? request.getProposalAnnouncementId() : null);
        return new ResponseEntity<>(duplicate, HttpStatus.CREATED);
    }

    /**
     * RPS-only: set the revision deadline and forward the revision request to the
     * Proponent. Enforced at the HTTP layer via SecurityConfig as well.
     */
    @PutMapping("/{id}/forward-revision")
    public ResponseEntity<Proposal> forwardRevisionToProponent(
            @PathVariable Long id,
            @RequestBody(required = false) ForwardRevisionRequest request) {
        Proposal updated = proposalService.forwardRevisionToProponent(
                id,
                request != null ? request.getDeadline() : null,
                request != null ? request.getNotes() : null,
                request != null ? request.getForwardedById() : null,
                request != null ? request.getForwardedByName() : null,
                request != null ? request.getRemarks() : null,
                request != null ? request.getSectionRemarks() : null);
        return ResponseEntity.ok(updated);
    }

    /**
     * A reviewing office rejects a proposal. The decision is never delivered to the
     * Proponent by the office that made it: OVCRIGE, REC and OVCAF rejections are handed
     * to ORPS (RPS) as a {@code RETURNED_TO_RPS} record with {@code returnKind=REJECTION},
     * and ORPS forwards the final decision. RPS itself is ORPS, so its own rejection is
     * the final one and notifies the Proponent immediately.
     *
     * <p>Remarks are required: the Proponent cannot be told why a proposal was rejected
     * if no office recorded a reason.</p>
     */
    @PutMapping("/{id}/reject")
    public ResponseEntity<Proposal> rejectProposal(
            @PathVariable Long id,
            @RequestBody(required = false) RejectToRpsRequest request) {
        Proposal updated = proposalService.rejectProposal(
                id, request != null ? request.getRemarks() : null);
        return ResponseEntity.ok(updated);
    }

    /**
     * OVCRIGE rejects a proposal by returning it to ORPS (RPS). This is deliberately a
     * separate endpoint from {@code /reject}: the generic rejection closes the proposal
     * and notifies the Proponent, while this one hands the record to ORPS, which owns
     * the final decision and the Proponent notification. SecurityConfig restricts this
     * route to OVCRIGE and the generic route no longer admits OVCRIGE.
     */
    @PutMapping("/{id}/reject-to-rps")
    public ResponseEntity<?> rejectToRps(
            @PathVariable Long id,
            @RequestBody(required = false) RejectToRpsRequest request) {
        try {
            Proposal saved = proposalService.rejectToRps(
                    id, request != null ? request.getRemarks() : null);
            Map<String, Object> response = new HashMap<>();
            response.put("proposal", saved);
            response.put("message", "Proposal rejected and returned to ORPS for processing.");
            return ResponseEntity.ok(response);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage()
                            : "This proposal cannot be rejected at its current stage."));
        } catch (ResponseStatusException e) {
            return ResponseEntity.status(e.getStatusCode())
                    .body(Map.of("error", e.getReason() != null ? e.getReason() : "Rejection failed."));
        }
    }

    /**
     * ORPS completes an OVCRIGE rejection: the proposal becomes REJECTED and the
     * Proponent is notified. Only a proposal returned to ORPS by OVCRIGE at the
     * RETURNED_TO_RPS stage can be finalized this way.
     */
    @PutMapping("/{id}/finalize-rejection")
    public ResponseEntity<?> finalizeRejection(
            @PathVariable Long id,
            @RequestBody(required = false) RejectToRpsRequest request) {
        try {
            Proposal saved = proposalService.finalizeRejection(
                    id, request != null ? request.getRemarks() : null);
            Map<String, Object> response = new HashMap<>();
            response.put("proposal", saved);
            response.put("message", "Rejection forwarded to the proponent.");
            return ResponseEntity.ok(response);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage()
                            : "This proposal is not awaiting ORPS processing."));
        } catch (ResponseStatusException e) {
            return ResponseEntity.status(e.getStatusCode())
                    .body(Map.of("error", e.getReason() != null ? e.getReason() : "Finalizing the rejection failed."));
        }
    }

    // ========== REVIEWS ==========

    @PostMapping("/{id}/reviews")
    public ResponseEntity<ProposalReview> submitReview(
            @PathVariable Long id,
            @RequestParam Long reviewerId,
            @RequestBody ProposalReview review) {
        ProposalReview submitted = reviewService.submitReview(id, reviewerId, review);
        return new ResponseEntity<>(submitted, HttpStatus.CREATED);
    }

    @GetMapping("/{id}/reviews")
    public ResponseEntity<List<ProposalReview>> getProposalReviews(@PathVariable Long id) {
        // Ownership check before exposing reviews (Proponents see only their own).
        proposalService.getProposalByIdForCurrentUser(id);
        return ResponseEntity.ok(reviewService.getReviewsForProposal(id));
    }

    @PutMapping("/{id}/reviewer-info")
    public ResponseEntity<Proposal> updateReviewerInfo(
            @PathVariable Long id,
            @RequestParam String reviewedBy,
            @RequestParam String reviewedByPosition) {
        Proposal updated = proposalService.updateReviewerInfo(id, reviewedBy, reviewedByPosition);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteProposal(@PathVariable Long id) {
        proposalService.deleteProposal(id);
        return ResponseEntity.noContent().build();
    }

    /**
     * Resolve the single optional budget classification of the OC decision.
     *
     * <p>One proposal can only ever be WITH budget or WITHOUT budget. A multipart request
     * that repeats {@code needsBudget} (for example both {@code true} and {@code false}) is
     * exactly the ambiguous state the workflow forbids, so it is rejected with a 400 rather
     * than silently keeping the first value. A missing or blank value means "not chosen"
     * and is left to the service, which requires it for the final approval.</p>
     */
    private static Boolean parseBudgetClassification(String[] values) {
        if (values == null || values.length == 0) {
            return null;
        }
        if (values.length > 1) {
            throw new IllegalArgumentException(
                    "Submit exactly one budget classification - WITH BUDGET (needsBudget=true) "
                            + "or WITHOUT BUDGET (needsBudget=false) - not both.");
        }
        String value = values[0] == null ? "" : values[0].trim();
        if (value.isEmpty()) {
            return null;
        }
        if ("true".equalsIgnoreCase(value)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(value)) {
            return Boolean.FALSE;
        }
        throw new IllegalArgumentException(
                "The budget classification must be WITH BUDGET (true) or WITHOUT BUDGET (false).");
    }

    // Maps Proposal Announcement gatekeeper rejections (closed submissions window) to
    // a readable 403 response instead of a generic 500 error.
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<String> handleSubmissionsClosed(IllegalStateException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ex.getMessage());
    }

    // Invalid request data (e.g. a remark submitted for an unknown proposal section)
    // fails cleanly with a readable 400 instead of a generic 500 error. The same
    // handler reports an invalid or oversized Technology Map image (see
    // ProposalService.attachTechnologyMap).
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleInvalidRequest(IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", ex.getMessage() != null ? ex.getMessage() : "Invalid request."));
    }

    // Safety net for database integrity violations on proposal routes (an identifier
    // unique constraint, a foreign key, a CHECK). The request fails cleanly with 409
    // and no partial record is committed, because every workflow action runs in a
    // single transaction. The exception is logged with its cause so the actual
    // constraint stays diagnosable; the response deliberately does not expose it.
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> handleIdentifierConflict(
            org.springframework.dao.DataIntegrityViolationException ex) {
        log.error("A proposal request was refused by a database integrity constraint", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", "The request conflicts with the data already recorded; nothing was changed. Please retry."));
    }
}
