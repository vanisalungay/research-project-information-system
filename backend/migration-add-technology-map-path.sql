-- Migration: Technology Map image upload on a proposal (section 13).
-- Stores the uploaded PNG/JPEG (max 10 MB) under uploads/technology-maps/;
-- roadmap_file_path is relative to `uploads`, used by GET /api/files?path=...
-- and the per-proposal ownership check. roadmap_file_name remains for display.
-- Additive and nullable: existing rows keep roadmap_file_name, path stays NULL
-- until re-uploaded.
ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS roadmap_file_path VARCHAR(500);

-- No index: read only with the proposal, never searched by value.
