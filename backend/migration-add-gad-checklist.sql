-- Migration: interactive GAD Checklist 2 for Section 19 (GAD Score).
-- gad_checklist_json stores responses, comments and derived score/interpretation;
-- backend recalculates derived values on every save (GadChecklistScoring).
-- Additive and nullable: existing proposals keep gad_file_name and NULL checklist.
ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS gad_checklist_json TEXT;

-- No index: the checklist is only ever read together with its proposal.
