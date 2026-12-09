package com.rpis.backend.controller;

import com.rpis.backend.dto.OvcafProposalPageResponse;
import com.rpis.backend.dto.OvcafProposalResponse;
import com.rpis.backend.dto.OvcafReportsSummaryResponse;
import com.rpis.backend.dto.OvcafValidationRequest;
import com.rpis.backend.model.OvcafValidation;
import com.rpis.backend.model.Proposal;
import com.rpis.backend.service.OvcafService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/ovcaf")
@RequiredArgsConstructor
public class OvcafController {

    private final OvcafService ovcafService;

    /**
     * Get all proposals for OVCAF review
     */
    @GetMapping("/proposals")
    public ResponseEntity<List<OvcafProposalResponse>> getProposalsForOvcaf() {
        return ResponseEntity.ok(ovcafService.getProposalsForOvcaf());
    }

    /**
     * Get proposals pending validation only
     */
    @GetMapping("/proposals/pending")
    public ResponseEntity<List<OvcafProposalResponse>> getPendingValidationProposals() {
        return ResponseEntity.ok(ovcafService.getPendingValidationProposals());
    }

    /**
     * One page of the OVCAF proposals page. Filtering, ordering (default: Date Received,
     * newest first) and pagination are performed on the server.
     */
    @GetMapping("/proposals/page")
    public ResponseEntity<OvcafProposalPageResponse> getProposalPage(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String college,
            @RequestParam(required = false) String program,
            @RequestParam(defaultValue = "receivedAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(ovcafService.getProposalPage(
                search, status, college, program, sortBy, sortDir, page, size));
    }

    /**
     * Get complete proposal details for OVCAF review
     */
    @GetMapping("/proposals/{id}")
    public ResponseEntity<OvcafProposalResponse> getProposalDetails(@PathVariable Long id) {
        try {
            OvcafProposalResponse response = ovcafService.getProposalDetails(id);
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * Submit validation decision for a proposal
     */
    @PostMapping("/proposals/{id}/validate")
    public ResponseEntity<?> submitValidation(
            @PathVariable Long id,
            @RequestBody OvcafValidationRequest request) {
        try {
            OvcafValidation validation = ovcafService.submitValidation(id, request);
            return new ResponseEntity<>(validation, HttpStatus.CREATED);
        } catch (IllegalStateException e) {
            // A domain rule (for example: a proposal OVCRIGE did not route to
            // budget validation) is reported with the exact reason, never a
            // generic 400.
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Record OVCAF's budget approval and hand the proposal to the Chancellor's
     * Office for final approval (FOR_OC_APPROVAL). OVCAF never approves the
     * proposal for implementation.
     */
    @PutMapping("/proposals/{id}/endorse")
    public ResponseEntity<?> endorseBudget(
            @PathVariable Long id,
            @RequestParam(required = false) Long endorsedById) {
        try {
            Proposal proposal = ovcafService.endorseBudget(id, endorsedById);
            return ResponseEntity.ok(proposal);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * Authorize budget release
     */
    @PutMapping("/proposals/{id}/authorize")
    public ResponseEntity<?> authorizeBudget(
            @PathVariable Long id,
            @RequestParam(required = false) Long authorizedById) {
        try {
            Proposal proposal = ovcafService.authorizeBudget(id, authorizedById);
            return ResponseEntity.ok(proposal);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * Release project funds
     */
    @PutMapping("/proposals/{id}/release")
    public ResponseEntity<?> releaseFunds(
            @PathVariable Long id,
            @RequestParam(required = false) Long releasedById) {
        try {
            Proposal proposal = ovcafService.releaseFunds(id, releasedById);
            return ResponseEntity.ok(proposal);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * Get reports summary for OVCAF dashboard
     */
    @GetMapping("/reports/summary")
    public ResponseEntity<OvcafReportsSummaryResponse> getReportsSummary() {
        return ResponseEntity.ok(ovcafService.getReportsSummary());
    }

    /**
     * Get validation history for a proposal
     */
    @GetMapping("/proposals/{id}/validations")
    public ResponseEntity<List<OvcafValidation>> getValidationHistory(@PathVariable Long id) {
        try {
            List<OvcafValidation> history = ovcafService.getValidationHistory(id);
            return ResponseEntity.ok(history);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }
}
