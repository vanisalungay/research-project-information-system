-- RPIS migration: budget-return notifications use the FUNDING type.
-- Historical budget returns were stored as REVISION, but REVISION now opens the
-- revision form while budget returns belong on proposal details (financial
-- remarks). Only the two budget-specific titles are re-typed; proposal-revision
-- rows keep REVISION. Idempotent: re-running matches nothing.

BEGIN;

UPDATE public.notifications
SET type = 'FUNDING'
WHERE type = 'REVISION'
  AND title IN ('Budget Revision Required', 'Budget Request Returned');

COMMIT;
