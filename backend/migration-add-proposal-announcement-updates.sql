-- Migration: Call for Proposal update history.
-- proposal_announcements holds only current values; this table records
-- significant public-facing changes so proponents can review the original
-- deadline and every announced change chronologically.
-- update_type: PUBLISHED | DEADLINE_EXTENDED | DEADLINE_CHANGED |
--              STATUS_CHANGED | DETAILS_UPDATED.
-- previous_* is NULL for the first publication; actor_* when available;
-- explanation is optional public text.
-- Only genuine changes are recorded; nothing is fabricated for pre-existing calls.
-- Additive: existing calls have no history until next updated. Hibernate also
-- creates this table in dev; this script keeps the DDL explicit.

CREATE TABLE IF NOT EXISTS proposal_announcement_updates (
    id BIGSERIAL PRIMARY KEY,
    announcement_id BIGINT NOT NULL REFERENCES proposal_announcements(id) ON DELETE CASCADE,
    update_type VARCHAR(30) NOT NULL,
    previous_status VARCHAR(20),
    previous_start_date DATE,
    previous_end_date DATE,
    new_status VARCHAR(20),
    new_start_date DATE,
    new_end_date DATE,
    effective_date DATE,
    explanation TEXT,
    actor_id BIGINT,
    actor_name VARCHAR(255),
    actor_role VARCHAR(50),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_proposal_announcement_updates_announcement
    ON proposal_announcement_updates (announcement_id, created_at);
