-- Migration: Performance indexes for RPIS.
-- Indexes justified by repository query patterns; no automatic migration runner
-- (no Flyway/Liquibase), so apply manually:
--   psql -h localhost -U postgres -d rpis_db -f migration-add-performance-indexes.sql
-- Idempotent (IF NOT EXISTS), adds indexes only, and covers column sets not
-- already covered by primary-key or unique-constraint indexes.
-- For large production tables use CONCURRENTLY (cannot run in a transaction;
-- execute each statement in psql autocommit), then confirm no invalid indexes:
--   SELECT c.relname FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid
--    WHERE NOT i.indisvalid;

-- 1) Notifications: per-recipient feed, newest first.
--    Query: NotificationRepository.findByUserOrderByCreatedAtDesc
CREATE INDEX IF NOT EXISTS idx_notifications_user_created_at
    ON notifications (user_id, created_at DESC);

-- 2) Proposals: proponent ownership filter (+ optional status filter).
--    Queries: findByProponent, findByProponentAndStatus, findByProponentAndStatusIn
CREATE INDEX IF NOT EXISTS idx_proposals_proponent_status
    ON proposals (proponent_id, status);

-- 3) Proposals: staff status views / eligibility "status IN (...)" filters.
--    Queries: findByStatus, findByStatusIn, findEligibleForQuarterlyReport
CREATE INDEX IF NOT EXISTS idx_proposals_status
    ON proposals (status);

-- 4) Proposals: announcement link (delete-guard + DISTINCT lookup).
--    Query: findAnnouncementIdsWithSubmittedProposals
CREATE INDEX IF NOT EXISTS idx_proposals_announcement_id
    ON proposals (proposal_announcement_id);

-- 5) Quarterly progress reports: per-proposal history, newest first.
--    Queries: findByProposalIdOrderByCreatedAtDesc / ...Asc
CREATE INDEX IF NOT EXISTS idx_qpr_proposal_created_at
    ON quarterly_progress_reports (proposal_id, created_at);

-- 6) Reviews / reports / validations by proposal.
--    Queries: ProposalReviewRepository.findByProposal;
--             ProjectReportRepository.findByProposalId / ...AndReportType / findByReviewStatus;
--             OvcafValidationRepository.findByProposalId / findTopByProposalIdOrderByCreatedAtDesc
CREATE INDEX IF NOT EXISTS idx_proposal_reviews_proposal
    ON proposal_reviews (proposal_id);
CREATE INDEX IF NOT EXISTS idx_project_reports_proposal
    ON project_reports (proposal_id);
CREATE INDEX IF NOT EXISTS idx_project_reports_review_status
    ON project_reports (review_status);
CREATE INDEX IF NOT EXISTS idx_ovcaf_validations_proposal_created_at
    ON ovcaf_validations (proposal_id, created_at DESC);

-- 7) Proposal child collections (Hibernate loads each by proposal_id; the FK
--    indexes also speed up ON DELETE CASCADE).
CREATE INDEX IF NOT EXISTS idx_proposal_sites_proposal
    ON proposal_sites (proposal_id);
CREATE INDEX IF NOT EXISTS idx_proposal_log_frames_proposal
    ON proposal_log_frames (proposal_id);
CREATE INDEX IF NOT EXISTS idx_proposal_personnel_proposal
    ON proposal_personnel (proposal_id);
CREATE INDEX IF NOT EXISTS idx_proposal_budget_proposal
    ON proposal_budget (proposal_id);
CREATE INDEX IF NOT EXISTS idx_proposal_other_projects_proposal
    ON proposal_other_projects (proposal_id);
CREATE INDEX IF NOT EXISTS idx_proposal_priority_agendas_proposal
    ON proposal_priority_agendas (proposal_id);
CREATE INDEX IF NOT EXISTS idx_proposal_limitations_proposal
    ON proposal_limitations (proposal_id);

-- 8) Users: role lookup for status-change notifications.
--    Query: UserRepository.findByRoleIn (ProposalService.recipientsFor) avoids
--    loading every user on a status change.
CREATE INDEX IF NOT EXISTS idx_users_role
    ON users (role);

-- Verification (run after applying; expect the 17 idx_* names above):
--   SELECT indexname, indexdef FROM pg_indexes
--    WHERE schemaname = 'public' AND indexname LIKE 'idx_%'
--    ORDER BY indexname;
