-- Migration: structured Terminal Report content (reporting stage 4).
-- Proponents may complete the Terminal Report in-system in the official
-- MSUN-Naawan format instead of uploading a file only.
-- terminal_report_json lives on quarterly_progress_reports (like workplan_json);
-- NULL for stages 1-3 and legacy terminal rows with only an uploaded file.
-- Existing reports/files are untouched and an uploaded file remains valid.
-- Additive and nullable. Hibernate also adds the column in dev; this script
-- keeps the DDL explicit.

ALTER TABLE quarterly_progress_reports
    ADD COLUMN IF NOT EXISTS terminal_report_json TEXT;
