-- Migration: trace the report a quarterly progress report was copied from.
-- Records the source quarterly_progress_reports.id for "Create a Copy"; NULL for
-- scratch reports. Plain id without FK/cascade for traceability only: the source
-- is never modified or removed. Service stores only same-project reports.
-- Additive and nullable: existing reports have no source. Hibernate also adds the
-- column in dev; this script keeps the DDL explicit.

ALTER TABLE quarterly_progress_reports
    ADD COLUMN IF NOT EXISTS copied_from_report_id BIGINT;
