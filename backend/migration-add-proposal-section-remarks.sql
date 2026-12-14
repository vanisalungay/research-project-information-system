-- Migration: Section-specific revision remarks.
-- One remark per proposal section (canonical key "01".."27").
-- Revision rounds: a reviewing office's return opens a new round and demotes
-- prior ACTIVE remarks to SUPERSEDED; RPS forwarding appends to the open round.
-- The Proponent works through the ACTIVE round while history is retained. Rows
-- are never deleted/modified by submission or revision.
-- Idempotent; Hibernate also creates the table in dev, but this script is
-- required when provisioning outside the application.
CREATE TABLE IF NOT EXISTS proposal_section_remarks (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT NOT NULL REFERENCES proposals(id) ON DELETE CASCADE,
    section_key VARCHAR(10) NOT NULL,              -- canonical "01".."27"
    section_label VARCHAR(150),                    -- human-readable section title
    remark TEXT NOT NULL,
    round INT NOT NULL,                            -- 1-based revision round
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | SUPERSEDED
    reviewer_role VARCHAR(50),                     -- REC | OVCRIGE | RPS
    reviewer_name VARCHAR(255),
    reviewer_id BIGINT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Lookup remark history / open round.
CREATE INDEX IF NOT EXISTS idx_psr_proposal_round
    ON proposal_section_remarks(proposal_id, round, status);

-- Lookup remarks for a single section.
CREATE INDEX IF NOT EXISTS idx_psr_proposal_section
    ON proposal_section_remarks(proposal_id, section_key);
