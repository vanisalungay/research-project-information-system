-- Migration: Interactive (structured) Project Workplan.
-- workplan_json on quarterly_progress_reports stores the MSUN Internally Funded
-- Project Workplan for stages 1-3.
-- Additive: existing rows and legacy workplan_file_name/_path attachments are
-- untouched.
ALTER TABLE quarterly_progress_reports
    ADD COLUMN IF NOT EXISTS workplan_json TEXT;
