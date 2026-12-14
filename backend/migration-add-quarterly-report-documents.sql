-- Migration: Reporting-stage documents for implementation-phase reporting.
-- Stages 1-3 may carry a Project Workplan and stage 4 a Terminal Report file.
-- Additive: existing rows/files preserved; report_type defaults to
-- QUARTERLY_PROGRESS so legacy records keep current behaviour.
ALTER TABLE quarterly_progress_reports
    ADD COLUMN IF NOT EXISTS report_type VARCHAR(30) NOT NULL DEFAULT 'QUARTERLY_PROGRESS',
    ADD COLUMN IF NOT EXISTS workplan_file_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS workplan_file_path VARCHAR(500),
    ADD COLUMN IF NOT EXISTS terminal_report_file_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS terminal_report_file_path VARCHAR(500);

-- Treat legacy rows as quarterly progress reports.
UPDATE quarterly_progress_reports
    SET report_type = 'QUARTERLY_PROGRESS'
    WHERE report_type IS NULL;
