-- Migration: distinguish "never configured" from "all optional alerts off".
-- users.notify_proposals/notify_deadlines formerly stored an empty array for both.
-- FALSE (default): no explicit choice; optional proposal alerts use defaults and
-- deadline reminders stay off (opt-in). TRUE: account saved the tab, so an empty
-- array is a real all-off choice.
-- Additive and idempotent. Existing rows keep their arrays; code treats a legacy
-- non-empty array as configured without rewriting it.
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS notify_preferences_configured BOOLEAN NOT NULL DEFAULT FALSE;
