-- Migration: idempotency key for generated notifications.
-- Scheduled revision reminders are advisory-lock serialized; a unique key makes
-- deduplication durable even if a lock is lost or a retry runs twice.
-- dedupe_key is NULL for ordinary notifications (ignored by the partial index);
-- otherwise one row per recipient per generated event.
-- Additive and idempotent. No existing row is changed.
ALTER TABLE notifications
    ADD COLUMN IF NOT EXISTS dedupe_key VARCHAR(200);

CREATE UNIQUE INDEX IF NOT EXISTS ux_notifications_user_dedupe
    ON notifications (user_id, dedupe_key)
    WHERE dedupe_key IS NOT NULL;
