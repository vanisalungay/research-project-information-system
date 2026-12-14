-- Migration: Proposal Announcement details (RIIDE agenda keys, reminder ids,
-- additional announcement text).
-- Additive: existing announcements keep NULL for the new columns. With
-- spring.jpa.hibernate.ddl-auto=update Hibernate also adds these columns; this
-- script keeps the DDL explicit.
ALTER TABLE proposal_announcements
    ADD COLUMN IF NOT EXISTS priority_agendas TEXT;

ALTER TABLE proposal_announcements
    ADD COLUMN IF NOT EXISTS reminder_ids TEXT;

ALTER TABLE proposal_announcements
    ADD COLUMN IF NOT EXISTS additional_announcement TEXT;
