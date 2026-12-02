-- validate-usability-seed.sql
--
-- Phase 5 validation for the local usability environment.
--
-- Read-only. Run against rpis_usability only:
--   $env:PGPASSWORD='1234'
--   & "C:\Program Files\PostgreSQL\18\bin\psql.exe" -h localhost -p 5432 -U postgres \
--       -d rpis_usability -v ON_ERROR_STOP=1 -f scripts/validate-usability-seed.sql
--
-- Every count is read from the database; nothing here is assumed.

\pset pager off
\echo '== Target database =='
SELECT current_database() AS database, current_user AS connected_as;

\echo ''
\echo '== Seed batch record =='
SELECT batch_key, generated_at, summary FROM usability_seed_registry;

\echo ''
\echo '== Rows registered by this batch =='
SELECT entity, count(*) AS rows FROM usability_seed_rows
 GROUP BY entity ORDER BY entity;

\echo ''
\echo '== Documents registered by this batch =='
SELECT count(*) AS registered_documents FROM usability_seed_files;

\echo ''
\echo '== Proponent accounts (must be 100) =='
SELECT count(*) AS proponents,
       count(*) FILTER (WHERE u.status = 'APPROVED') AS approved,
       count(*) FILTER (WHERE u.status = 'PENDING')  AS pending,
       count(*) FILTER (WHERE u.status = 'REJECTED') AS rejected
  FROM users u
 WHERE u.role = 'PROPONENT';

SELECT count(*) AS users_holding_proponent_role
  FROM user_roles WHERE role = 'PROPONENT';

\echo ''
\echo '== Proponents by department (users.assigned_college is Dean-only, so the'
\echo '   department is the per-account affiliation; college totals follow from proposals) =='
SELECT u.department_office AS department, count(*) AS proponents
  FROM users u
 WHERE u.role = 'PROPONENT'
 GROUP BY u.department_office ORDER BY u.department_office;

\echo ''
\echo '== Other role accounts =='
SELECT role, status, count(*) AS accounts
  FROM users
 WHERE role <> 'PROPONENT'
 GROUP BY role, status ORDER BY role, status;

\echo ''
\echo '== Active dean per configured college =='
SELECT d.assigned_college AS college, d.dean_name, d.dean_email, d.status, d.date_assigned
  FROM dean_assignments d
 WHERE d.status = 'ACTIVE'
 ORDER BY d.assigned_college;

SELECT d.assigned_college AS college, count(*) AS active_deans
  FROM dean_assignments d
 WHERE d.status = 'ACTIVE'
 GROUP BY d.assigned_college
HAVING count(*) > 1;

\echo ''
\echo '== Calls for proposals =='
SELECT status, count(*) AS calls, min(start_date) AS earliest_start,
       max(end_date) AS latest_end
  FROM proposal_announcements
 GROUP BY status ORDER BY status;

\echo ''
\echo '== Proposals by status (the implemented lifecycle) =='
SELECT status, count(*) AS proposals, min(created_at) AS first_created,
       max(created_at) AS last_created
  FROM proposals
 GROUP BY status ORDER BY proposals DESC;

SELECT count(*) AS total_proposals,
       count(DISTINCT proponent_id) AS distinct_proponents,
       count(*) FILTER (WHERE proposal_announcement_id IS NULL) AS without_call,
       count(*) FILTER (WHERE proponent_id IS NULL) AS without_proponent
  FROM proposals;

\echo ''
\echo '== Statuses outside the configured catalog =='
SELECT p.status FROM proposals p
 WHERE p.status NOT IN (SELECT code FROM proposal_statuses)
 GROUP BY p.status;

\echo ''
\echo '== Proposals by college =='
SELECT college, count(*) AS proposals,
       count(*) FILTER (WHERE status = 'COMPLETED') AS completed
  FROM proposals GROUP BY college ORDER BY college;

\echo ''
\echo '== Status history coverage =='
SELECT count(DISTINCT proposal_id) AS proposals_with_history
  FROM proposal_status_history;
SELECT count(*) AS proposals_missing_history
  FROM proposals p
 WHERE NOT EXISTS (SELECT 1 FROM proposal_status_history h WHERE h.proposal_id = p.id);

\echo ''
\echo '== Endorsement records =='
SELECT status, count(*) AS requests FROM endorsement_requests GROUP BY status;
SELECT count(*) AS certifications FROM certifications;
SELECT count(*) AS letter_versions FROM endorsement_letter_versions;
-- Pre-proposal endorsements are supported by the application: a proponent may request an
-- endorsement before filing, and only an APPROVED request can later be linked to a
-- proposal. These rows are the deans' pending/rejected queues, reported for visibility.
SELECT status, count(*) AS requests_without_proposal
  FROM endorsement_requests WHERE proposal_id IS NULL
 GROUP BY status ORDER BY status;

\echo ''
\echo '== Reviews and OVCAF validations =='
SELECT decision, count(*) AS reviews FROM proposal_reviews GROUP BY decision ORDER BY decision;
SELECT decision, count(*) AS validations FROM ovcaf_validations GROUP BY decision;

\echo ''
\echo '== Reports by type / period / status =='
SELECT report_type, status, count(*) AS reports
  FROM quarterly_progress_reports
 GROUP BY report_type, status ORDER BY report_type, status;

SELECT period, count(*) AS reports
  FROM quarterly_progress_reports
 WHERE report_type = 'QUARTERLY_PROGRESS'
 GROUP BY period ORDER BY period;

SELECT count(*) AS terminal_reports
  FROM quarterly_progress_reports WHERE report_type = 'TERMINAL_REPORT';

\echo ''
\echo '== Completed proposals with incomplete reporting (must be 0) =='
SELECT count(*) AS completed_without_complete_qprs
  FROM proposals p
 WHERE p.status = 'COMPLETED'
   AND (SELECT count(*) FROM quarterly_progress_reports r
         WHERE r.proposal_id = p.id AND r.report_type = 'QUARTERLY_PROGRESS') < 3;

SELECT count(*) AS completed_without_terminal_report
  FROM proposals p
 WHERE p.status = 'COMPLETED'
   AND NOT EXISTS (SELECT 1 FROM quarterly_progress_reports r
                    WHERE r.proposal_id = p.id AND r.report_type = 'TERMINAL_REPORT');

\echo ''
\echo '== Implemented projects without any quarterly report (expected for early ones) =='
SELECT p.status, count(*) AS projects_without_qpr
  FROM proposals p
 WHERE p.status IN ('APPROVED', 'READY_FOR_RELEASE', 'FOR_OVCAF_APPROVAL')
   AND NOT EXISTS (SELECT 1 FROM quarterly_progress_reports r
                    WHERE r.proposal_id = p.id AND r.report_type = 'QUARTERLY_PROGRESS')
 GROUP BY p.status;

\echo ''
\echo '== Notifications =='
SELECT type, count(*) AS notifications, count(*) FILTER (WHERE is_read) AS read
  FROM notifications GROUP BY type ORDER BY type;
SELECT count(*) AS total_notifications,
       count(*) FILTER (WHERE is_read) AS read,
       count(*) FILTER (WHERE NOT is_read) AS unread,
       count(DISTINCT user_id) AS recipients
  FROM notifications;

\echo ''
\echo '== Activity logs =='
SELECT module, action, count(*) AS entries
  FROM activity_logs GROUP BY module, action ORDER BY module, action;

\echo ''
\echo '== Back-dating sanity (each must be 0) =='
SELECT 'proposals created after now' AS check_name, count(*) AS offenders
  FROM proposals WHERE created_at > now()
UNION ALL
SELECT 'proposals updated before created', count(*)
  FROM proposals WHERE updated_at < created_at
UNION ALL
SELECT 'calls created after now', count(*)
  FROM proposal_announcements WHERE created_at > now()
UNION ALL
SELECT 'endorsement requests created after now', count(*)
  FROM endorsement_requests WHERE created_at > now()
UNION ALL
SELECT 'endorsement requests updated before created', count(*)
  FROM endorsement_requests WHERE updated_at < created_at
UNION ALL
SELECT 'notifications created after now', count(*)
  FROM notifications WHERE created_at > now()
UNION ALL
SELECT 'activity logs created after now', count(*)
  FROM activity_logs WHERE created_at > now()
UNION ALL
SELECT 'status history after now', count(*)
  FROM proposal_status_history WHERE changed_at > now();

\echo ''
\echo '== Orphan checks (each must be 0) =='
SELECT 'notifications without user' AS check_name, count(*) AS offenders
  FROM notifications n LEFT JOIN users u ON u.id = n.user_id WHERE u.id IS NULL
UNION ALL
SELECT 'activity logs without user', count(*)
  FROM activity_logs a LEFT JOIN users u ON u.id = a.user_id WHERE u.id IS NULL
UNION ALL
SELECT 'proposals without proponent', count(*)
  FROM proposals p LEFT JOIN users u ON u.id = p.proponent_id WHERE u.id IS NULL
UNION ALL
SELECT 'reports without proposal', count(*)
  FROM quarterly_progress_reports r LEFT JOIN proposals p ON p.id = r.proposal_id
 WHERE p.id IS NULL
UNION ALL
SELECT 'dean assignments without user', count(*)
  FROM dean_assignments d LEFT JOIN users u ON u.id = d.user_id WHERE u.id IS NULL
UNION ALL
SELECT 'proposals pointing at a missing endorsement request', count(*)
  FROM proposals p LEFT JOIN endorsement_requests e ON e.id = p.endorsement_request_id
 WHERE p.endorsement_request_id IS NOT NULL AND e.id IS NULL;

\echo ''
\echo '== No legitimate data was overwritten: reference data still present =='
SELECT (SELECT count(*) FROM proposal_statuses)      AS statuses,
       (SELECT count(*) FROM cooperating_agencies)  AS cooperating_agencies,
       (SELECT count(*) FROM priority_agendas)      AS priority_agendas;
