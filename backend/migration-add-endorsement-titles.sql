-- Migration: separate Program Title and Project Title on an endorsement request.
-- Program Title is optional and added here (width matches proposals.program_title).
-- Project Title needs no new column: proposal_title already holds it; the historic
-- name is kept because renaming would rewrite existing records (API: projectTitle).
-- Additive and idempotent: no existing table, column or row is dropped or rewritten;
-- existing records keep their project title and NULL program title.

ALTER TABLE endorsement_requests
    ADD COLUMN IF NOT EXISTS program_title VARCHAR(255);

COMMENT ON COLUMN endorsement_requests.program_title IS
    'Optional Program Title the Proponent selected or created (the programme the project belongs to). NULL when the field was left empty.';

COMMENT ON COLUMN endorsement_requests.proposal_title IS
    'Historic column name. Holds the PROJECT TITLE (API field projectTitle). Kept because renaming it would rewrite existing records.';
