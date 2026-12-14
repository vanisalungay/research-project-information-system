-- Migration: APA reference builder for the Literature Cited section (section 23).
-- references_json stores structured entries ({type, fields, text}) written by
-- the builder, allowing re-editing and preserving italics; NULL for legacy or
-- hand-written proposals, which fall back to the plain references_text value
-- still read by existing screens/exports.
-- Additive and nullable.
ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS references_json TEXT;

-- No index: read only with the proposal.
