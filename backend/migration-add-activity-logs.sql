-- Activity Log: per-administrator activity history behind the RPS ADMIN page.
-- Additive and idempotent: creates the table if missing, never modifies existing
-- data, and invents nothing for actions before this migration. Append-only; no
-- API route updates or deletes rows.
--   psql -h localhost -U postgres -d rpis_db -f backend/migration-add-activity-logs.sql

CREATE TABLE IF NOT EXISTS activity_logs (
    id          BIGSERIAL    PRIMARY KEY,
    user_id     BIGINT       NOT NULL,
    user_name   VARCHAR(255),
    action      VARCHAR(255) NOT NULL,
    description TEXT         NOT NULL,
    module      VARCHAR(255) NOT NULL,
    details     TEXT,
    status      VARCHAR(255) NOT NULL,
    created_at  TIMESTAMP
);

-- The page always reads one administrator's rows, newest first, and the module
-- filter groups them, so both are indexed.
CREATE INDEX IF NOT EXISTS idx_activity_logs_user_created ON activity_logs (user_id, created_at);
CREATE INDEX IF NOT EXISTS idx_activity_logs_module ON activity_logs (module);
