-- Migration: complete projects whose required reporting is already finished.
-- Fixes proposals stuck at APPROVED after Q1/Q2/Q3 + Terminal Report submission
-- (new submissions now persist COMPLETED transactionally in
-- QuarterlyProgressReportService).
--
-- Moves implementation-phase proposals (APPROVED, RELEASED, IMPLEMENTATION) to
-- COMPLETED only when records prove completion: SUBMITTED Q1/Q2/Q3
-- QUARTERLY_PROGRESS reports, SUBMITTED TERMINAL_REPORT, issued SO number
-- (so_uploaded_at set), and OVCAF APPROVED_ENDORSED when needs_budget is TRUE.
-- Updates proposals.status/updated_at and inserts one proposal_status_history row
-- (source 'DATA_CORRECTION') with no actor.
--
-- NOT DONE: no report/document/attachment/other proposal field is updated, nothing
-- deleted; projects with missing/DRAFT/returned reports are never completed; no
-- report approval or actor is invented.
--
-- IDEMPOTENCE: excludes COMPLETED, so re-runs update 0 rows and insert 0 history
-- rows.
--
-- NORMALIZATION (must match QuarterlyProgressReportService exactly):
--   * Proposal status: trim().toUpperCase().
--   * Report period: equalsIgnoreCase(), no trim (whitespace does not match; no
--     btrim() deliberately).
--   * Report type: typeOf() treats NULL/blank as QUARTERLY_PROGRESS, else exact;
--     CASES below mirror this (including legacy rows with report_type NULL).
--   * Report status: exactly 'SUBMITTED'.

WITH finished AS (
    SELECT p.id, upper(btrim(p.status)) AS from_status
    FROM proposals p
    WHERE upper(btrim(p.status)) IN ('APPROVED', 'RELEASED', 'IMPLEMENTATION')
      AND p.so_number IS NOT NULL
      AND btrim(p.so_number) <> ''
      AND p.so_uploaded_at IS NOT NULL
      AND (
            p.needs_budget IS DISTINCT FROM TRUE
            OR EXISTS (
                SELECT 1
                FROM ovcaf_validations v
                WHERE v.proposal_id = p.id
                  AND v.decision = 'APPROVED_ENDORSED'
                  AND v.budget_endorsed = TRUE
            )
          )
      AND EXISTS (
            SELECT 1 FROM quarterly_progress_reports r
            WHERE r.proposal_id = p.id
              AND (CASE
                       WHEN r.report_type IS NULL
                            OR r.report_type ~ '^[[:space:]]*$'
                       THEN 'QUARTERLY_PROGRESS'
                       ELSE r.report_type
                   END) = 'QUARTERLY_PROGRESS'
              AND upper(r.period) = 'Q1'
              AND r.status = 'SUBMITTED'
          )
      AND EXISTS (
            SELECT 1 FROM quarterly_progress_reports r
            WHERE r.proposal_id = p.id
              AND (CASE
                       WHEN r.report_type IS NULL
                            OR r.report_type ~ '^[[:space:]]*$'
                       THEN 'QUARTERLY_PROGRESS'
                       ELSE r.report_type
                   END) = 'QUARTERLY_PROGRESS'
              AND upper(r.period) = 'Q2'
              AND r.status = 'SUBMITTED'
          )
      AND EXISTS (
            SELECT 1 FROM quarterly_progress_reports r
            WHERE r.proposal_id = p.id
              AND (CASE
                       WHEN r.report_type IS NULL
                            OR r.report_type ~ '^[[:space:]]*$'
                       THEN 'QUARTERLY_PROGRESS'
                       ELSE r.report_type
                   END) = 'QUARTERLY_PROGRESS'
              AND upper(r.period) = 'Q3'
              AND r.status = 'SUBMITTED'
          )
      AND EXISTS (
            SELECT 1 FROM quarterly_progress_reports r
            WHERE r.proposal_id = p.id
              AND r.report_type = 'TERMINAL_REPORT'
              AND upper(r.period) = 'TERMINAL'
              AND r.status = 'SUBMITTED'
          )
),
updated AS (
    UPDATE proposals p
    SET status = 'COMPLETED',
        updated_at = CURRENT_TIMESTAMP
    FROM finished f
    WHERE p.id = f.id
    RETURNING p.id
)
-- Audit transition only; no approval or workflow event invented.
INSERT INTO proposal_status_history
    (proposal_id, from_status, to_status, remarks, source, changed_at)
SELECT f.id,
       f.from_status,
       'COMPLETED',
       'Data correction: all required reporting stages (Q1, Q2, Q3 and the Terminal '
           || 'Report) were already submitted.',
       'DATA_CORRECTION',
       CURRENT_TIMESTAMP
FROM finished f
JOIN updated u ON u.id = f.id;
