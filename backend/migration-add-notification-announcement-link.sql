-- Migration: link a notification to the Proposal Announcement it was raised for.
-- proposal_announcement_id is NULL for non-announcement notifications.
-- Additive and nullable: existing notifications keep their behaviour; only future
-- notifications carry the reference. Hibernate also adds the column in dev; this
-- script keeps the DDL explicit.

ALTER TABLE notifications
    ADD COLUMN IF NOT EXISTS proposal_announcement_id BIGINT;

CREATE INDEX IF NOT EXISTS idx_notifications_proposal_announcement_id
    ON notifications (proposal_announcement_id);
