-- Migration: server-side invalidation of bearer tokens on sign-out.
-- token_version is a generation embedded in issued tokens; sign-out increments
-- it and the auth filter rejects tokens whose number no longer matches.
-- Shared across instances behind the load balancer.
-- Additive, defaulted, idempotent, non-destructive: existing accounts start at
-- 0 (also how pre-change tokens are read), so no user is signed out.
-- Hibernate also adds the column in the loadtest profile; real databases
-- (ddl-auto=validate) are provisioned with this script.
-- Apply with:
--   psql -h localhost -U postgres -d <database> -f migration-add-token-version.sql

ALTER TABLE users ADD COLUMN IF NOT EXISTS token_version INTEGER;
UPDATE users SET token_version = 0 WHERE token_version IS NULL;
ALTER TABLE users ALTER COLUMN token_version SET DEFAULT 0;
ALTER TABLE users ALTER COLUMN token_version SET NOT NULL;
