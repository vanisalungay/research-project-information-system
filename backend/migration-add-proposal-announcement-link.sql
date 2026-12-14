-- Migration: link proposals to the announcement (submission window) they were
-- created/submitted under. Lets RPS block deletion of announcements with
-- submitted proposals. Nullable so historical proposals are unaffected.
-- Hibernate also adds the column in dev; this script keeps the DDL explicit.

ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS proposal_announcement_id BIGINT;

CREATE INDEX IF NOT EXISTS idx_proposals_announcement_id ON proposals (proposal_announcement_id);
