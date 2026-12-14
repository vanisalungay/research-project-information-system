-- Migration: needs_budget flag on proposals.
-- Recorded by the Office of the Chancellor at final approval: whether OVCAF
-- funding is required. Previously only Hibernate/schema.sql created it, so
-- migration-provisioned databases failed schema validation for needs_budget.
-- Additive, nullable, idempotent, non-destructive; existing proposals keep
-- NULL ("not yet decided").

ALTER TABLE proposals ADD COLUMN IF NOT EXISTS needs_budget BOOLEAN;

COMMENT ON COLUMN proposals.needs_budget IS
    'Set by the Office of the Chancellor at final approval: TRUE = require the OVCAF funding step, FALSE = implement immediately, NULL = not yet decided.';
