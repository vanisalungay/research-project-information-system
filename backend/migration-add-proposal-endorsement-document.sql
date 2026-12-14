-- Migration: Endorsement document of a proposal (Certification & Endorsement).
-- Stores the uploaded PDF name and path (relative to "uploads", served through
-- GET /api/files?path=...) on the proposal for review/download/audit.
-- Additive, nullable, re-runnable: existing proposals keep NULL; existing
-- endorsement/signature data in other columns/tables is untouched. PDF-only
-- applies to new uploads/replacements; replacement removes only the file this
-- proposal stored before.
ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS endorsement_file_name VARCHAR(255);

ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS endorsement_file_path VARCHAR(500);

-- No index: read only with the proposal.
