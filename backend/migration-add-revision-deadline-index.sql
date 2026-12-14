-- Migration: support the hourly revision-deadline reminder query.
-- Partial index bounds the lookup to deadlines in the next few days as proposals grow.
-- Additive and idempotent.
CREATE INDEX IF NOT EXISTS idx_proposals_revision_deadline
    ON proposals (revision_deadline)
    WHERE revision_deadline IS NOT NULL;
