-- Migration: record the actual proposal submission timestamp.
-- created_at is draft creation and updated_at tracks edits; neither is the
-- submission event. Written when a proposal enters FOR REVIEW (initial or
-- revision) and used to order Submitted Proposals.
-- Backfilled from immutable proposal_versions.submission_date; never-submitted
-- rows keep NULL and sort last in the application.

ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS submitted_at TIMESTAMP WITHOUT TIME ZONE;

UPDATE proposals p
SET submitted_at = versions.last_submission
FROM (
    SELECT proposal_id, MAX(submission_date) AS last_submission
    FROM proposal_versions
    WHERE submission_date IS NOT NULL
    GROUP BY proposal_id
) AS versions
WHERE p.id = versions.proposal_id
  AND p.submitted_at IS NULL;

COMMENT ON COLUMN proposals.submitted_at IS
    'When the proposal was actually submitted/resubmitted into FOR REVIEW; NULL if never submitted.';

-- Supports ORDER BY submitted_at DESC NULLS LAST, id DESC without a sort of the whole table.
CREATE INDEX IF NOT EXISTS idx_proposals_submitted_at
    ON proposals (submitted_at DESC NULLS LAST, id DESC);
