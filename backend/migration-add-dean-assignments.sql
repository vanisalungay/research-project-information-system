-- Migration: Dean appointment history (Dean succession).
-- Each appointment is its own row: sitting Dean status = 'ACTIVE', predecessors
-- retained as 'REVOKED' with date_revoked/revoked_by.
-- Additive, idempotent, non-destructive: creates one table/indexes; backfill skips
-- accounts that already have an ACTIVE row; users.assigned_college/designation stay
-- as the sitting Dean's current scope.
-- The partial unique index backstops "one active Dean per college" against races.
-- Hibernate also creates this table under ddl-auto=update; provision real databases
-- with this script (ddl-auto=validate in prod).
-- Apply with:
--   psql -h localhost -U postgres -d <database> -f migration-add-dean-assignments.sql

CREATE TABLE IF NOT EXISTS dean_assignments (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT       NOT NULL REFERENCES users(id),
    dean_name       VARCHAR(255),
    dean_email      VARCHAR(255),
    assigned_college VARCHAR(255),
    designation     VARCHAR(255),
    status          VARCHAR(20)  NOT NULL,
    date_assigned   TIMESTAMP    NOT NULL,
    date_revoked    TIMESTAMP,
    created_by      BIGINT,
    created_by_name VARCHAR(255),
    revoked_by      BIGINT,
    revoked_by_name VARCHAR(255)
);

CREATE INDEX IF NOT EXISTS idx_dean_assignments_user   ON dean_assignments (user_id);
CREATE INDEX IF NOT EXISTS idx_dean_assignments_status ON dean_assignments (status);

-- At most one ACTIVE appointment per college (NULL college collapses to '' so the
-- institution-wide fallback is covered too).
CREATE UNIQUE INDEX IF NOT EXISTS ux_dean_assignments_active_college
    ON dean_assignments (COALESCE(assigned_college, ''))
    WHERE status = 'ACTIVE';

-- Backfill: every account that currently holds the Dean role becomes its college's ACTIVE
-- appointment. Guarded so it runs once and never duplicates an existing active row.
INSERT INTO dean_assignments
    (user_id, dean_name, dean_email, assigned_college, designation, status,
     date_assigned, created_by_name)
SELECT u.id, u.name, u.email, u.assigned_college, u.designation, 'ACTIVE',
       COALESCE(u.date_registered::timestamp, now()), 'Migration backfill'
  FROM users u
 WHERE u.role = 'DEAN'
   AND NOT EXISTS (
       SELECT 1 FROM dean_assignments a
        WHERE a.user_id = u.id AND a.status = 'ACTIVE'
   );

-- Verification: one ACTIVE appointment per sitting (DEAN) account, none missing.
SELECT 'active_dean_assignments' AS what, count(*) AS n
  FROM dean_assignments WHERE status = 'ACTIVE'
UNION ALL
SELECT 'deans_without_active_assignment', count(*)
  FROM users u
 WHERE u.role = 'DEAN'
   AND NOT EXISTS (
       SELECT 1 FROM dean_assignments a
        WHERE a.user_id = u.id AND a.status = 'ACTIVE'
   );
