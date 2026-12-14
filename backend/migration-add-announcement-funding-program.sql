-- Migration: Funding program (call type) on a Proposal Announcement.
-- funding_program holds a stable program key (currently 'IFP'); NOT NULL DEFAULT
-- 'IFP' keeps existing and legacy-client calls working. No CHECK: the allowed set
-- comes from EndorsementLetterTemplates, and programs lacking an official template
-- are refused at approval time.
-- Additive: every existing row receives the default; no record is modified,
-- deleted or renumbered.
ALTER TABLE proposal_announcements
    ADD COLUMN IF NOT EXISTS funding_program VARCHAR(40) NOT NULL DEFAULT 'IFP';
