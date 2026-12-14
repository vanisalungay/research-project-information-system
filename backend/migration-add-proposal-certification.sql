-- Migration: Certification & Endorsement metadata of a proposal.
-- Persists Submitted By / Endorsed By name, designation and verbatim date fields,
-- plus the Proponent's signature file name and path (relative to "uploads",
-- served via GET /api/files?path=...), which were previously lost on reload.
-- Additive, nullable, re-runnable: existing proposals keep NULL; the separate
-- endorsement document columns are untouched. Signature name/path are written
-- only by the upload endpoint, never accepted from the JSON DTO, preventing a
-- client from pointing at arbitrary stored files.
ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS submitted_by_name VARCHAR(255);

ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS submitted_by_designation VARCHAR(255);

ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS submitted_by_date VARCHAR(50);

ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS submitted_by_file_name VARCHAR(255);

ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS submitted_by_file_path VARCHAR(500);

ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS endorsed_by_name VARCHAR(255);

ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS endorsed_by_designation VARCHAR(255);

ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS endorsed_by_date VARCHAR(50);

-- No index: read only with the proposal.
