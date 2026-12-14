-- Migration: Proposal ID and revision tracking fields.
-- Format: MSUN-ORPS-DA-{proposalCode}-{year}-REV{revisionNo}
-- (e.g. MSUN-ORPS-DA-001-2026-REV00).

ALTER TABLE proposals ADD COLUMN IF NOT EXISTS proposal_code VARCHAR(10) UNIQUE;
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS revision_number INT DEFAULT 0;
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS document_id VARCHAR(100) UNIQUE;

COMMENT ON COLUMN proposals.proposal_code IS '3-digit continuous counter: 001, 002, etc.';
COMMENT ON COLUMN proposals.revision_number IS '0 = initial submission, 1 = first revision, etc.';
COMMENT ON COLUMN proposals.document_id IS 'Full format: MSUN-ORPS-DA-001-2026-REV00';

-- Existing proposals keep NULL; ProposalService generates values for new ones.
-- Backfill existing proposals separately in ID order if needed.