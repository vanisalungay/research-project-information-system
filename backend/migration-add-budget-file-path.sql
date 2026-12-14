-- Migration: Line-Item Budget file upload on a proposal.
-- Section 25 files are stored under uploads/budget-files/; beneficiaries_file_path
-- is relative to uploads and used by GET /api/files ownership checks.
-- beneficiaries_file_name predates this feature and is kept for display.
-- Additive and nullable: existing rows keep their file name and NULL path.
ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS beneficiaries_file_path VARCHAR(500);

-- No index: the path is only ever read together with its proposal, never
-- searched by value.
