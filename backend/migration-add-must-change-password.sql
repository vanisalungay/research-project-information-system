-- Migration: first-login password change flag on the account.
-- Admin-created accounts must replace their temporary password before using the
-- app; login reports the flag and the API blocks until changed.
-- Additive, idempotent, non-destructive: existing accounts default to FALSE.
-- Hibernate also adds this column in dev; provision real databases with this script.
-- Apply with:
--   psql -h localhost -U postgres -d <database> -f migration-add-must-change-password.sql

ALTER TABLE users ADD COLUMN IF NOT EXISTS must_change_password BOOLEAN DEFAULT FALSE;
UPDATE users SET must_change_password = FALSE WHERE must_change_password IS NULL;