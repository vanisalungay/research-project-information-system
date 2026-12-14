-- Migration: Notification Routing preferences on the account.
-- Manage Profile -> Notifications selections are persisted as JSON arrays instead
-- of being lost on reload.
-- Additive, nullable, idempotent, non-destructive: existing accounts read as
-- "nothing selected". Hibernate also adds these columns in dev; provision real
-- databases with this script.
-- Apply with:
--   psql -h localhost -U postgres -d <database> -f migration-add-notification-preferences.sql

ALTER TABLE users ADD COLUMN IF NOT EXISTS notify_proposals TEXT;
ALTER TABLE users ADD COLUMN IF NOT EXISTS notify_deadlines TEXT;
