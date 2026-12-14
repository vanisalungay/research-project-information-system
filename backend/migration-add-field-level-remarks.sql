-- Migration: Field-level revision remarks.
-- Adds field_key (stable data path, e.g. personnel[1].time; NULL = section-level),
-- entry_snapshot and entry_index to re-align remarks after row edits/reordering,
-- and entry_id as a best-effort hint (child ids are regenerated each submission).
-- Also persists proposals.project_leader_sex and proposals.limitations_text.
-- Idempotent; Hibernate also creates the columns in development, but this script
-- is required when provisioning outside the application.

-- Field-level remark columns.
ALTER TABLE proposal_section_remarks ADD COLUMN IF NOT EXISTS field_key VARCHAR(120);
ALTER TABLE proposal_section_remarks ADD COLUMN IF NOT EXISTS field_label VARCHAR(255);
ALTER TABLE proposal_section_remarks ADD COLUMN IF NOT EXISTS entry_index INT;
ALTER TABLE proposal_section_remarks ADD COLUMN IF NOT EXISTS entry_id BIGINT;
ALTER TABLE proposal_section_remarks ADD COLUMN IF NOT EXISTS entry_snapshot TEXT;

COMMENT ON COLUMN proposal_section_remarks.field_key IS
    'Stable field path within the section, e.g. projectTitle, personnel[1].time. NULL = section-level remark.';
COMMENT ON COLUMN proposal_section_remarks.entry_snapshot IS
    'JSON snapshot of the repeated entry as reviewed, used to re-align the remark after edits/reordering.';

-- Fast lookup of a proposal's remarks for one field.
CREATE INDEX IF NOT EXISTS idx_psr_proposal_field
    ON proposal_section_remarks(proposal_id, field_key);

-- Persist two previously dropped proposal fields.
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS project_leader_sex VARCHAR(20);
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS limitations_text TEXT;

COMMENT ON COLUMN proposals.project_leader_sex IS 'Sex of the project leader (Project Profile section).';
COMMENT ON COLUMN proposals.limitations_text IS 'Free-text Limitations of the Project (section 20).';
