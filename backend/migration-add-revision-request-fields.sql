-- Migration: Return-for-Revision routing fields.
-- Returned proposals go to RPS first; only RPS sets the revision deadline and
-- forwards to the Proponent. Columns preserve the office's remarks/attribution
-- and RPS forward/deadline metadata without overwriting submission/version history.
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS returned_by_office VARCHAR(50);
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS returned_by_name VARCHAR(255);
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS returned_by_user_id BIGINT;
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS returned_at TIMESTAMP;
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS return_remarks TEXT;
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS revision_deadline TIMESTAMP;
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS revision_forwarded_at TIMESTAMP;
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS revision_forwarded_by_name VARCHAR(255);
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS revision_forwarded_by_user_id BIGINT;
ALTER TABLE proposals ADD COLUMN IF NOT EXISTS revision_notes TEXT;
