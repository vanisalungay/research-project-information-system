package com.rpis.backend.config;

import com.rpis.backend.service.ProposalVersionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * On startup, backfills a "Version 1 – Original Submission" snapshot for proposals submitted
 * before version history existed. Both steps are idempotent but scan the whole proposal
 * table, so the runner is off by default and enabled deliberately (for example on a single
 * maintenance instance) via {@code rpis.bootstrap.proposal-version-backfill.enabled}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProposalVersionBackfillRunner {

    private final ProposalVersionService proposalVersionService;

    @Value("${rpis.bootstrap.proposal-version-backfill.enabled:false}")
    private boolean enabled;

    @EventListener(ApplicationReadyEvent.class)
    public void backfill() {
        if (!enabled) {
            log.info("Proposal version backfill is disabled (rpis.bootstrap.proposal-version-backfill.enabled=false).");
            return;
        }
        try {
            proposalVersionService.backfillExistingSubmissions();
            proposalVersionService.reconcileVersionGaps();
        } catch (Exception e) {
            log.warn("Failed to reconcile proposal version history: {}", e.getMessage());
        }
    }
}

