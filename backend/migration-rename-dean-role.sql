-- Migration: rename the Dean role value RPS_DEAN -> DEAN.
-- Dean is independent of RPS; the app now uses DEAN (UserRoles.java and Spring
-- Security rules reference the same constant). The role is stored verbatim in
-- users.role, embedded in the bearer token and compared by SecurityConfig, so a
-- database still holding RPS_DEAN cannot authenticate/authorize a Dean:
--   * login compares submitted role with stored role -> 401;
--   * token filter grants ROLE_<stored value>, so ROLE_RPS_DEAN fails hasRole(DEAN)
--     and approval/rejection endpoints return 403.
-- Run this migration with the deployment, before the new build serves traffic.
-- Idempotent: statements match only the retired value, so re-running is a no-op.
-- Non-destructive: no row, table, column, index or constraint is dropped; only one
-- role spelling changes. No DDL: role columns are free text (users.role NOT NULL)
-- with no CHECK/enum/trigger, so plain UPDATEs suffice.
-- Order: run after migration-add-endorsement-workflow.sql,
-- migration-add-proposal-announcement-updates.sql and
-- migration-add-proposal-section-remarks.sql (last in DEPLOYMENT.md section 4).
-- Apply with (safe in a transaction; all statements are data updates):
--   BEGIN;
--   \i migration-rename-dean-role.sql
--   COMMIT;

-- Authoritative account role.
UPDATE users
   SET role = 'DEAN'
 WHERE role = 'RPS_DEAN';

-- Audit/history snapshots; displayed as-is (e.g. actor_role in the timeline).
UPDATE endorsement_request_events
   SET actor_role = 'DEAN'
 WHERE actor_role = 'RPS_DEAN';

UPDATE proposal_announcement_updates
   SET actor_role = 'DEAN'
 WHERE actor_role = 'RPS_DEAN';

UPDATE proposal_reviews
   SET reviewer_role = 'DEAN'
 WHERE reviewer_role = 'RPS_DEAN';

UPDATE proposal_section_remarks
   SET reviewer_role = 'DEAN'
 WHERE reviewer_role = 'RPS_DEAN';

-- Verification: every count must be 0 (same check as DeanRoleValueCountTest).
SELECT 'users.role' AS role_column, count(*) AS retired_values
  FROM users WHERE role = 'RPS_DEAN'
UNION ALL
SELECT 'endorsement_request_events.actor_role', count(*)
  FROM endorsement_request_events WHERE actor_role = 'RPS_DEAN'
UNION ALL
SELECT 'proposal_announcement_updates.actor_role', count(*)
  FROM proposal_announcement_updates WHERE actor_role = 'RPS_DEAN'
UNION ALL
SELECT 'proposal_reviews.reviewer_role', count(*)
  FROM proposal_reviews WHERE reviewer_role = 'RPS_DEAN'
UNION ALL
SELECT 'proposal_section_remarks.reviewer_role', count(*)
  FROM proposal_section_remarks WHERE reviewer_role = 'RPS_DEAN';
