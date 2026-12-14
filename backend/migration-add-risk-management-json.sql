-- Migration: Structured Risk Management Plan (section 21).
-- risk_management_json stores an ordered JSON array of
-- {identifiedRisks, likelihood, impact, mitigationMeasure} (likelihood/impact are
-- High/Medium/Low).
-- Additive, nullable, re-runnable: existing proposals keep NULL and display their
-- legacy `risks` text as before. `risks` is retained; the backend also writes a
-- readable rendering into it for older screens/printing/exports.
ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS risk_management_json TEXT;

-- No index: read only with the proposal.
