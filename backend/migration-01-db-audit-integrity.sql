-- RPIS database audit - Migration 01 of 03: referential integrity.
-- ADDITIVE ONLY: adds 16 foreign keys, 2 indexes and 15 CHECK constraints; no
-- table, column or row is created, dropped, renamed or rewritten, and no existing
-- constraint is altered. Nothing is dropped; 0 rows updated/deleted.
--
-- PRESERVED DECISIONS
--   * endorsement_request_events ids 11 and 12 are NOT modified, and no FK is
--     created for endorsement_request_events.actor_id.
--   * No notifications.proposal_id FK; proposals.proposal_id is not rewritten.
--   * No college/department FK; no agency backfill; no archive table or
--     legacy-column cleanup; existing audit records preserved.
--
-- IDEMPOTENCY
--   PostgreSQL lacks "ADD CONSTRAINT IF NOT EXISTS", so every constraint is
--   created in a DO block that checks pg_constraint first; indexes use CREATE
--   INDEX IF NOT EXISTS. Safe to re-run before or after 02 and 03: verification
--   counts only this file's named objects, never a global schema total.
--
-- DOLLAR-QUOTE TAGS
--   Every DO block uses a unique tag: PostgreSQL cannot nest dollar-quoted strings
--   sharing a tag. Inside $m01_checks$...$m01_checks$ an inner $$ is legal.
--
-- TRANSACTION AND FAILURE BEHAVIOUR
--   All statements run in one transaction between BEGIN and COMMIT.
--   * ON_ERROR_STOP=1 is MANDATORY: a RAISE EXCEPTION aborts the transaction,
--     psql stops without running the rest, exits non-zero, and the server rolls
--     back when the connection closes. Nothing is partially applied.
--   * RAISE WARNING does NOT abort the transaction or stop the script.
--   * Without ON_ERROR_STOP psql continues in the aborted transaction, printing
--     "current transaction is aborted" for every later statement.
--   * Verification SELECTs run AFTER COMMIT and read committed state.
--
--   CHECK constraints are added NOT VALID: existing rows are not checked, but
--   new INSERT/UPDATE rows are enforced. Until VALIDATE CONSTRAINT is run the
--   constraint remains not-validated (convalidated = false); VALIDATE is
--   deliberately not run here.
--
--   FKs are added FULLY VALIDATED, safe because Section 1A guards abort first on
--   any orphan. A validated ADD FOREIGN KEY scans the child table and blocks
--   concurrent writes for its duration (largest child: notifications, 1,047 rows,
--   so instantaneous). For large production tables, ADD ... NOT VALID followed by
--   VALIDATE CONSTRAINT is the documented pattern, intentionally not the default.
--
--   Indexes use plain CREATE INDEX because CREATE INDEX CONCURRENTLY cannot run
--   inside a transaction block.
--
-- Preconditions verified against the rpis_db snapshot of 2026-11-08:
--   29 base tables, 30 sequences, 29 PK, 33 FK, 10 UNIQUE, 4 CHECK, 77 indexes,
--   26 proposals (all with a status), 27 users, 1047 notifications,
--   16 quarterly reports.
--
-- Apply with:
--   psql -v ON_ERROR_STOP=1 -h localhost -U postgres -d <database> \
--        -f migration-01-db-audit-integrity.sql
\set ON_ERROR_STOP on
BEGIN;

-- SECTION 0 - PRECONDITIONS
-- Fails with an explicit list if the schema does not match the audited snapshot,
-- and proves each parent table has a single-column primary key named "id"
-- (verified for all 29 tables; guards below rely on "p.id").
DO $m01_pre$
DECLARE
    ref     record;
    missing text := '';
    bad_pk  text := '';
BEGIN
    FOR ref IN
        SELECT * FROM (VALUES
            ('proposals',                     'proposal_announcement_id'),
            ('proposals',                     'returned_by_user_id'),
            ('proposals',                     'revision_forwarded_by_user_id'),
            ('quarterly_progress_reports',    'proposal_id'),
            ('quarterly_progress_reports',    'created_by'),
            ('quarterly_progress_reports',    'submitted_by'),
            ('quarterly_progress_reports',    'copied_from_report_id'),
            ('project_reports',               'proposal_id'),
            ('project_reports',               'submitted_by'),
            ('project_reports',               'reviewed_by'),
            ('activity_logs',                 'user_id'),
            ('proposal_section_remarks',      'reviewer_id'),
            ('ovcaf_validations',             'released_by'),
            ('dean_assignments',              'created_by'),
            ('dean_assignments',              'revoked_by'),
            ('proposal_announcement_updates', 'actor_id'),
            ('endorsement_request_events',    'actor_id'),
            ('proposal_announcements',        'id'),
            ('proposals',                     'id'),
            ('users',                         'id'),
            ('quarterly_progress_reports',    'id'),
            ('endorsement_requests',          'id')
        ) AS t(tbl, col)
    LOOP
        IF to_regclass(format('public.%I', ref.tbl)) IS NULL THEN
            missing := missing || format(E'\n  - missing TABLE public.%s', ref.tbl);
        ELSIF NOT EXISTS (
            SELECT 1 FROM pg_attribute a
              JOIN pg_class     c ON c.oid = a.attrelid
              JOIN pg_namespace n ON n.oid = c.relnamespace
             WHERE n.nspname = 'public' AND c.relname = ref.tbl
               AND a.attname = ref.col AND a.attnum > 0 AND NOT a.attisdropped)
        THEN
            missing := missing || format(E'\n  - missing COLUMN public.%s.%s', ref.tbl, ref.col);
        END IF;
    END LOOP;

    -- every parent table must expose a single-column primary key named "id".
    -- pg_index.indkey is an int2vector and is 0-based, so indkey[0] is column 1.
    SELECT string_agg(pt.t, ', ') INTO bad_pk
      FROM (VALUES ('proposal_announcements'), ('proposals'), ('users'),
                   ('quarterly_progress_reports'), ('endorsement_requests')) AS pt(t)
     WHERE NOT EXISTS (
        SELECT 1
          FROM pg_index i
          JOIN pg_class     c ON c.oid = i.indrelid
          JOIN pg_namespace n ON n.oid = c.relnamespace
          JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum = i.indkey[0]
         WHERE n.nspname = 'public'
           AND c.relname = pt.t
           AND i.indisprimary
           AND i.indnkeyatts = 1
           AND a.attname = 'id');

    IF missing <> '' THEN
        RAISE EXCEPTION 'PRECONDITION FAILED - the schema does not match the audited snapshot:%', missing;
    END IF;
    IF bad_pk IS NOT NULL THEN
        RAISE EXCEPTION 'PRECONDITION FAILED - these parent tables lack a single-column primary key named "id": %', bad_pk;
    END IF;

    RAISE NOTICE 'M01 Section 0 preconditions OK.';
END $m01_pre$;
-- SECTION 1A - FATAL ORPHAN GUARDS (16 checks, run before any DDL)
-- One entry per FK created in Section 2; reports child column, parent table and
-- up to 20 offending primary keys. If ANY check finds an orphan the migration
-- aborts and NOTHING is created. No row is deleted or modified.
-- NULL HANDLING: a NULL referencing value is NOT an orphan. Every entry filters
-- "c.<col> IS NOT NULL", matching MATCH SIMPLE semantics. Reported nullability
-- in rpis_db: activity_logs.user_id, project_reports.proposal_id and
-- quarterly_progress_reports.proposal_id are NOT NULL; the other 13 are nullable.
DO $m01_guards$
DECLARE
    entry    record;
    n        bigint;
    sample   text;
    failures text := '';
BEGIN
    FOR entry IN
        SELECT * FROM (VALUES
            ('proposals',                     'proposal_announcement_id',      'proposal_announcements'),
            ('quarterly_progress_reports',    'proposal_id',                   'proposals'),
            ('quarterly_progress_reports',    'created_by',                    'users'),
            ('quarterly_progress_reports',    'submitted_by',                  'users'),
            ('quarterly_progress_reports',    'copied_from_report_id',         'quarterly_progress_reports'),
            ('project_reports',               'proposal_id',                   'proposals'),
            ('project_reports',               'submitted_by',                  'users'),
            ('project_reports',               'reviewed_by',                   'users'),
            ('activity_logs',                 'user_id',                       'users'),
            ('proposal_section_remarks',      'reviewer_id',                   'users'),
            ('ovcaf_validations',             'released_by',                   'users'),
            ('dean_assignments',              'created_by',                    'users'),
            ('dean_assignments',              'revoked_by',                    'users'),
            ('proposal_announcement_updates', 'actor_id',                      'users'),
            ('proposals',                     'returned_by_user_id',           'users'),
            ('proposals',                     'revision_forwarded_by_user_id', 'users')
        ) AS t(child_table, child_col, parent_table)
    LOOP
        EXECUTE format(
            'SELECT count(*) FROM public.%I c WHERE c.%I IS NOT NULL '
            'AND NOT EXISTS (SELECT 1 FROM public.%I p WHERE p.id = c.%I)',
            entry.child_table, entry.child_col, entry.parent_table, entry.child_col)
        INTO n;

        IF n > 0 THEN
            EXECUTE format(
                'SELECT string_agg(s.id::text, '', '' ORDER BY s.id) FROM ('
                '  SELECT c.id FROM public.%I c WHERE c.%I IS NOT NULL '
                '  AND NOT EXISTS (SELECT 1 FROM public.%I p WHERE p.id = c.%I) '
                '  ORDER BY c.id LIMIT 20) s',
                entry.child_table, entry.child_col, entry.parent_table, entry.child_col)
            INTO sample;

            failures := failures || format(
                E'\n  - %s.%s -> %s(id): %s orphan row(s); offending id(s) (max 20): %s',
                entry.child_table, entry.child_col, entry.parent_table, n,
                coalesce(sample, '(none)'));
        ELSE
            RAISE NOTICE 'FATAL guard OK: %.% -> %(id)',
                entry.child_table, entry.child_col, entry.parent_table;
        END IF;
    END LOOP;

    IF failures <> '' THEN
        RAISE EXCEPTION
            'FATAL ORPHAN GUARDS FAILED (16 fatal checks). No constraint was created and '
            'no row was modified. Correct the data (or approve a documented correction), '
            'then re-run:%', failures;
    END IF;

    RAISE NOTICE 'M01 Section 1A: all 16 fatal orphan guards passed.';
END $m01_guards$;
-- SECTION 1B - NON-FATAL DIAGNOSTIC (1 check, NEVER aborts the migration)
-- endorsement_request_events.actor_id is deliberately excluded from this
-- migration's FKs; a fatal check would make the migration impossible to run.
-- Confirmed state (read-only, 2026-11-08): 2 orphan rows, ids 11 and 12, both
-- actor_id = 79 ("Probe Dean Creator"), which no longer exists (users.id spans
-- 1..76).
-- THIS BLOCK ONLY REPORTS: it never updates, deletes or nulls those rows and
-- never stops the migration. The FK is intentionally not created so the gap
-- remains visible.
DO $m01_diag$
DECLARE
    n      bigint;
    sample text;
BEGIN
    EXECUTE 'SELECT count(*) FROM public.endorsement_request_events c '
            'WHERE c.actor_id IS NOT NULL '
            'AND NOT EXISTS (SELECT 1 FROM public.users p WHERE p.id = c.actor_id)'
    INTO n;

    IF n > 0 THEN
        EXECUTE 'SELECT string_agg(s.id::text, '', '' ORDER BY s.id) FROM ('
                '  SELECT c.id FROM public.endorsement_request_events c '
                '   WHERE c.actor_id IS NOT NULL '
                '   AND NOT EXISTS (SELECT 1 FROM public.users p WHERE p.id = c.actor_id) '
                '   ORDER BY c.id LIMIT 20) s'
        INTO sample;

        RAISE WARNING
            'NON-FATAL DIAGNOSTIC - endorsement_request_events.actor_id -> users(id): % orphan row(s); offending id(s): %. These rows are PRESERVED and the foreign key is NOT created (approved decision). This warning does not stop the migration.',
            n, coalesce(sample, '(none)');
    ELSE
        RAISE NOTICE 'DIAGNOSTIC OK: endorsement_request_events.actor_id has no orphans (the foreign key is still not created by design).';
    END IF;
END $m01_diag$;
-- SECTION 2 - FOREIGN KEYS (16 constraints)
-- Names checked against the 33 existing constraints: no collision. Child columns
-- stay plain BIGINT in JPA entities and must NOT be mapped as @ManyToOne, or the
-- dev profile (ddl-auto=update) would add a duplicate auto-named FK.
-- The guard detects an EXISTING relationship by (child table, child column ->
-- parent table, id), not constraint name, because feature migrations create
-- anonymous <table>_<column>_fkey constraints. The surviving delete action is
-- normalised by migration-norm-03-fk-consolidation.sql.
DO $m01_fks$
DECLARE
    entry record;
BEGIN
    FOR entry IN
        SELECT * FROM (VALUES
            ('fk_proposals_proposal_announcement',       'proposals',                     'proposal_announcement_id',      'proposal_announcements',     'RESTRICT'),
            ('fk_qpr_proposal',                          'quarterly_progress_reports',    'proposal_id',                   'proposals',                  'RESTRICT'),
            ('fk_qpr_created_by',                        'quarterly_progress_reports',    'created_by',                    'users',                      'SET NULL'),
            ('fk_qpr_submitted_by',                      'quarterly_progress_reports',    'submitted_by',                  'users',                      'SET NULL'),
            ('fk_qpr_copied_from',                       'quarterly_progress_reports',    'copied_from_report_id',         'quarterly_progress_reports', 'SET NULL'),
            ('fk_project_reports_proposal',              'project_reports',               'proposal_id',                   'proposals',                  'RESTRICT'),
            ('fk_project_reports_submitted_by',          'project_reports',               'submitted_by',                  'users',                      'SET NULL'),
            ('fk_project_reports_reviewed_by',           'project_reports',               'reviewed_by',                   'users',                      'SET NULL'),
            ('fk_activity_logs_user',                    'activity_logs',                 'user_id',                       'users',                      'RESTRICT'),
            ('fk_psr_reviewer',                          'proposal_section_remarks',      'reviewer_id',                   'users',                      'SET NULL'),
            ('fk_ovcaf_released_by',                     'ovcaf_validations',             'released_by',                   'users',                      'SET NULL'),
            ('fk_dean_assignments_created_by',           'dean_assignments',              'created_by',                    'users',                      'SET NULL'),
            ('fk_dean_assignments_revoked_by',           'dean_assignments',              'revoked_by',                    'users',                      'SET NULL'),
            ('fk_pau_actor',                             'proposal_announcement_updates', 'actor_id',                      'users',                      'SET NULL'),
            ('fk_proposals_returned_by_user',            'proposals',                     'returned_by_user_id',           'users',                      'SET NULL'),
            ('fk_proposals_revision_forwarded_by_user',  'proposals',                     'revision_forwarded_by_user_id', 'users',                      'SET NULL')
        ) AS t(conname, child_table, child_col, parent_table, on_delete)
    LOOP
        IF NOT EXISTS (
            SELECT 1
              FROM pg_constraint c
              JOIN pg_class      t  ON t.oid = c.conrelid
              JOIN pg_namespace  ns ON ns.oid = t.relnamespace
              JOIN pg_class      pt ON pt.oid = c.confrelid
             WHERE c.contype = 'f'
               AND ns.nspname = 'public'
               AND t.relname  = entry.child_table
               AND pt.relname = entry.parent_table
               AND array_length(c.conkey, 1) = 1
               AND c.conkey[1]  = (SELECT a.attnum FROM pg_attribute a
                                    WHERE a.attrelid = c.conrelid
                                      AND a.attname  = entry.child_col)
               AND c.confkey[1] = (SELECT a.attnum FROM pg_attribute a
                                    WHERE a.attrelid = c.confrelid
                                      AND a.attname  = 'id'))
        THEN
            EXECUTE format(
                'ALTER TABLE public.%I ADD CONSTRAINT %I FOREIGN KEY (%I) '
                'REFERENCES public.%I(id) ON DELETE %s',
                entry.child_table, entry.conname, entry.child_col,
                entry.parent_table, entry.on_delete);
        END IF;
    END LOOP;
END $m01_fks$;
-- SECTION 3 - INDEXES (2 indexes)
-- Only the two documented by migrations but absent from live rpis_db:
--   idx_users_role         - UserRepository.findByRoleIn.
--   idx_psr_proposal_field - proposal_section_remarks(proposal_id, field_key),
--                            from migration-add-field-level-remarks.sql.
-- Adding an FK creates NO index in PostgreSQL. Deliberately not created
-- (redundant): proposal_versions(proposal_id), activity_logs(user_id),
-- notifications(proposal_id).
CREATE INDEX IF NOT EXISTS idx_users_role
    ON public.users (role);

CREATE INDEX IF NOT EXISTS idx_psr_proposal_field
    ON public.proposal_section_remarks (proposal_id, field_key);

-- SECTION 4 - CHECK CONSTRAINTS (15 constraints, all NOT VALID)
-- Allowed-value lists come from stored rpis_db values and every backend literal;
-- 0 existing rows violate any. NOT VALID preserves all existing records untouched
-- while enforcing new and updated rows immediately.
-- chk_certifications_status is deliberately NOT created: rpis_db already has an
-- identical CHECK on certifications, so creating it would be a no-op and
-- overstate the count. Verification lists the 15 names explicitly.
-- Deliberately NOT constrained:
--   proposals.status - not knowable; client-supplied status accepted unchecked.
--   proposals.reviewed_by_position - three incompatible vocabularies coexist.
--   endorsement_request_events.event_type - literal set not fully enumerable.
--   project_reports.period - client-supplied free string.
DO $m01_checks$
DECLARE
    entry record;
BEGIN
    FOR entry IN
        SELECT * FROM (VALUES
            ('users', 'chk_users_role',
             $$role IN ('PROPONENT','RPS_ADMIN','RPS_STAFF','DEAN','OVCRIGE','OVCAF','REC','OC')$$),
            ('users', 'chk_users_status',
             $$status IS NULL OR status IN ('PENDING','APPROVED','REJECTED','INACTIVE')$$),
            ('notifications', 'chk_notifications_type',
             $$type IS NULL OR type IN ('PROPOSAL_UPDATE','REVIEW_REQUEST','APPROVAL','REVISION','REJECTION','FUNDING','ENDORSEMENT','PROPOSAL_ANNOUNCEMENT')$$),
            ('activity_logs', 'chk_activity_logs_status',
             $$status IN ('SUCCESS','FAILED')$$),
            ('activity_logs', 'chk_activity_logs_action',
             $$action IN ('ACCOUNT_CREATED','ACCOUNT_UPDATED','ACCOUNT_APPROVED','ACCOUNT_REJECTED','ROLE_CHANGED','PASSWORD_CHANGED','PROFILE_UPDATED','CALL_CREATED','CALL_UPDATED','CALL_OPENED','CALL_CLOSED','SETTINGS_UPDATED')$$),
            ('activity_logs', 'chk_activity_logs_module',
             $$module IN ('User Accounts','Profile','Calls for Proposal','System Settings')$$),
            ('certifications', 'chk_certifications_document_type',
             $$document_type IN ('ENDORSEMENT_LETTER')$$),
            ('proposal_section_remarks', 'chk_psr_status',
             $$status IN ('ACTIVE','SUPERSEDED')$$),
            ('quarterly_progress_reports', 'chk_qpr_status',
             $$status IN ('DRAFT','SUBMITTED')$$),
            ('quarterly_progress_reports', 'chk_qpr_report_type',
             $$report_type IS NULL OR report_type IN ('QUARTERLY_PROGRESS','TERMINAL_REPORT')$$),
            ('dean_assignments', 'chk_dean_assignments_status',
             $$status IN ('ACTIVE','REVOKED')$$),
            ('ovcaf_validations', 'chk_ovcaf_decision',
             $$decision IN ('APPROVED_ENDORSED','RETURNED_FOR_REVISION','REJECTED')$$),
            ('proposal_reviews', 'chk_proposal_reviews_decision',
             $$decision IS NULL OR decision IN ('APPROVED','REJECTED','REVISION_REQUIRED','REVISION')$$),
            ('project_reports', 'chk_project_reports_report_type',
             $$report_type IN ('QUARTERLY_PROGRESS','FINANCIAL')$$),
            ('project_reports', 'chk_project_reports_review_status',
             $$review_status IS NULL OR review_status IN ('PENDING','APPROVED','RETURNED')$$)
        ) AS t(tbl, conname, expr)
    LOOP
        IF NOT EXISTS (
            SELECT 1 FROM pg_constraint c
              JOIN pg_class     t  ON t.oid = c.conrelid
              JOIN pg_namespace ns ON ns.oid = t.relnamespace
             WHERE c.conname = entry.conname AND ns.nspname = 'public')
        THEN
            -- NOTE: the inner double-dollar delimiters below are legal because the
            -- enclosing block uses a unique dollar-quote tag, not double-dollar.
            EXECUTE format('ALTER TABLE public.%I ADD CONSTRAINT %I CHECK (%s) NOT VALID',
                           entry.tbl, entry.conname, entry.expr);
        END IF;
    END LOOP;
END $m01_checks$;

COMMIT;

-- VERIFICATION - counts ONLY this file's named objects (output identical whether
-- or not 02/03 ran). The 15 CHECK names are explicit, so the pre-existing
-- chk_certifications_status can never be counted.
SELECT 'M01 fk constraints present (expected 16)' AS check_name, count(*)::text AS value
  FROM pg_constraint
 WHERE connamespace = 'public'::regnamespace AND contype = 'f'
   AND conname IN (
       'fk_proposals_proposal_announcement','fk_qpr_proposal','fk_qpr_created_by',
       'fk_qpr_submitted_by','fk_qpr_copied_from','fk_project_reports_proposal',
       'fk_project_reports_submitted_by','fk_project_reports_reviewed_by',
       'fk_activity_logs_user','fk_psr_reviewer','fk_ovcaf_released_by',
       'fk_dean_assignments_created_by','fk_dean_assignments_revoked_by','fk_pau_actor',
       'fk_proposals_returned_by_user','fk_proposals_revision_forwarded_by_user')
UNION ALL
SELECT 'M01 check constraints present (expected 15)', count(*)::text
  FROM pg_constraint
 WHERE connamespace = 'public'::regnamespace AND contype = 'c'
   AND conname IN (
       'chk_users_role','chk_users_status','chk_notifications_type',
       'chk_activity_logs_status','chk_activity_logs_action','chk_activity_logs_module',
       'chk_certifications_document_type','chk_psr_status','chk_qpr_status',
       'chk_qpr_report_type','chk_dean_assignments_status','chk_ovcaf_decision',
       'chk_proposal_reviews_decision','chk_project_reports_report_type',
       'chk_project_reports_review_status')
UNION ALL
SELECT 'M01 check constraints still NOT VALID (expected 15; VALIDATE is a separate step)',
       count(*)::text
  FROM pg_constraint
 WHERE connamespace = 'public'::regnamespace AND contype = 'c' AND NOT convalidated
   AND conname IN (
       'chk_users_role','chk_users_status','chk_notifications_type',
       'chk_activity_logs_status','chk_activity_logs_action','chk_activity_logs_module',
       'chk_certifications_document_type','chk_psr_status','chk_qpr_status',
       'chk_qpr_report_type','chk_dean_assignments_status','chk_ovcaf_decision',
       'chk_proposal_reviews_decision','chk_project_reports_report_type',
       'chk_project_reports_review_status')
UNION ALL
SELECT 'M01 indexes present (expected 2)', count(*)::text
  FROM pg_indexes
 WHERE schemaname = 'public' AND indexname IN ('idx_users_role','idx_psr_proposal_field')
UNION ALL
SELECT 'no foreign key created for endorsement_request_events.actor_id (expected 0)',
       count(*)::text
  FROM pg_constraint
 WHERE connamespace = 'public'::regnamespace AND contype = 'f'
   AND conrelid = to_regclass('public.endorsement_request_events')
   AND pg_get_constraintdef(oid) ILIKE '%actor_id%'
UNION ALL
SELECT 'endorsement_request_events rows with actor_id = 79 (must still be 2 - never nulled)',
       (SELECT count(*)::text FROM public.endorsement_request_events WHERE actor_id = 79)
UNION ALL
SELECT 'schema totals (informational, NOT asserted)',
       (SELECT count(*)::text FROM pg_constraint WHERE connamespace='public'::regnamespace AND contype='f')
       || ' fk / '
       || (SELECT count(*)::text FROM pg_constraint WHERE connamespace='public'::regnamespace AND contype='c')
       || ' check / '
       || (SELECT count(*)::text FROM pg_indexes WHERE schemaname='public')
       || ' index / '
       || (SELECT count(*)::text FROM information_schema.tables
            WHERE table_schema='public' AND table_type='BASE TABLE') || ' tables';
