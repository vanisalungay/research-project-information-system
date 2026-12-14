-- RPIS database audit - Migration 02 of 03: missing relationship columns.
-- HISTORICAL FILENAME NOTE: an earlier plan named this step "dedupe" (drop
-- application_cycles, drop 7 legacy proposals columns, backfill cooperating
-- agencies). That plan was WITHDRAWN ("Do not drop tables or columns") and the
-- backfill was impossible. This file performs NO deduplication and removes
-- NOTHING; the accurate name would be migration-02-db-audit-relationship-columns.sql.
--
-- APPROVED SCOPE: 2 nullable columns | 2 foreign keys. Nothing else.
-- NO BACKFILL. NO UPDATE. NO DELETE. 0 rows written; no column/table dropped.
-- No college/department FK, no agency backfill, no archive table, no FK for
-- endorsement_request_events.actor_id, notifications.proposal_id untouched.
--
--   notifications.endorsement_request_id (nullable BIGINT, FK -> endorsement_requests)
--     notifications.proposal_id is polymorphic and type='ENDORSEMENT' is not a
--     reliable discriminator (services store either an endorsement_requests id or a
--     proposals id under the same type; snapshot: 31/76/46 resolve to request/proposal/
--     neither, 0 ambiguous). Created NULL and left NULL. Going forward
--     EndorsementRequestService writes it IN PARALLEL with proposal_id; existing
--     tests and notificationTarget.js rely on proposalId == endorsement request id,
--     so the API contract is unchanged.
--
--   proposals.rps_reviewer_id (nullable BIGINT, FK -> users)
--     Backfill impossible: 0 of 20 reviewed_by values uniquely match users.name
--     (19 match nobody, 1 ambiguous; users has 10 duplicated names). reviewed_by
--     and reviewed_by_position are preserved; the new column stays NULL pending
--     human decision.
--
-- PRESERVED DECISIONS: endorsement_request_events ids 11/12 and
-- notifications.proposal_id are NOT modified; no college/department or agency data
-- invented; existing audit records preserved.
--
-- IDEMPOTENCY: Section 1 asserts both columns exist BEFORE any query references
-- them, so no statement runs against a missing column. ADD COLUMN IF NOT EXISTS
-- plus pg_constraint-guarded FKs handle fresh, partially applied (missing FK) and
-- complete states; no archive is created and no column dropped. Safe to re-run
-- before or after 01 and 03: verification counts only this file's two columns and
-- two FKs, never a global schema total.
--
-- TRANSACTION AND FAILURE BEHAVIOUR: one explicit transaction. ON_ERROR_STOP=1 is
-- MANDATORY: RAISE EXCEPTION aborts the transaction, psql stops without running
-- the rest, exits non-zero, and the server rolls back when the connection closes.
-- Nothing is partially applied. Verification SELECTs run after COMMIT.
--
-- Preconditions verified against the rpis_db snapshot of 2026-11-08.
-- Apply with:
--   psql -v ON_ERROR_STOP=1 -h localhost -U postgres -d <database> \
--        -f migration-02-db-audit-dedupe.sql

\set ON_ERROR_STOP on
BEGIN;

-- SECTION 0 - COLUMN CREATION (idempotent).
ALTER TABLE public.notifications
    ADD COLUMN IF NOT EXISTS endorsement_request_id BIGINT;

ALTER TABLE public.proposals
    ADD COLUMN IF NOT EXISTS rps_reviewer_id BIGINT;
-- SECTION 1 - PRECONDITIONS
-- Runs AFTER Section 0, so both columns are guaranteed to exist. Aborts before
-- any query if a column is absent (dropped, partial run, mistyped table).
DO $m02_pre$
DECLARE
    ref     record;
    missing text := '';
BEGIN
    FOR ref IN
        SELECT * FROM (VALUES
            ('notifications',        'endorsement_request_id'),
            ('proposals',            'rps_reviewer_id'),
            ('endorsement_requests', 'id'),
            ('users',                'id')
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

    IF missing <> '' THEN
        RAISE EXCEPTION 'PRECONDITION FAILED - cannot proceed:%', missing;
    END IF;
    RAISE NOTICE 'M02 Section 1 preconditions OK (both columns present).';
END $m02_pre$;

-- SECTION 2 - ORPHAN GUARDS (fatal; both pass on the audited snapshot)
-- Both columns are NULL here, so guards can fail only on a re-run against later
-- data. NULL is not an orphan (MATCH SIMPLE), so both filter "IS NOT NULL".
DO $m02_guards$
DECLARE
    n        bigint;
    sample   text;
    failures text := '';
BEGIN
    EXECUTE 'SELECT count(*) FROM public.notifications c '
            'WHERE c.endorsement_request_id IS NOT NULL '
            'AND NOT EXISTS (SELECT 1 FROM public.endorsement_requests p '
            '                 WHERE p.id = c.endorsement_request_id)'
    INTO n;
    IF n > 0 THEN
        EXECUTE 'SELECT string_agg(s.id::text, '', '' ORDER BY s.id) FROM ('
                '  SELECT c.id FROM public.notifications c '
                '   WHERE c.endorsement_request_id IS NOT NULL '
                '   AND NOT EXISTS (SELECT 1 FROM public.endorsement_requests p '
                '                    WHERE p.id = c.endorsement_request_id) '
                '   ORDER BY c.id LIMIT 20) s'
        INTO sample;
        failures := failures || format(
            E'\n  - notifications.endorsement_request_id -> endorsement_requests(id): % orphan row(s); offending id(s) (max 20): %',
            n, coalesce(sample, '(none)'));
    ELSE
        RAISE NOTICE 'FATAL guard OK: notifications.endorsement_request_id -> endorsement_requests(id)';
    END IF;

    EXECUTE 'SELECT count(*) FROM public.proposals c '
            'WHERE c.rps_reviewer_id IS NOT NULL '
            'AND NOT EXISTS (SELECT 1 FROM public.users p WHERE p.id = c.rps_reviewer_id)'
    INTO n;
    IF n > 0 THEN
        EXECUTE 'SELECT string_agg(s.id::text, '', '' ORDER BY s.id) FROM ('
                '  SELECT c.id FROM public.proposals c '
                '   WHERE c.rps_reviewer_id IS NOT NULL '
                '   AND NOT EXISTS (SELECT 1 FROM public.users p WHERE p.id = c.rps_reviewer_id) '
                '   ORDER BY c.id LIMIT 20) s'
        INTO sample;
        failures := failures || format(
            E'\n  - proposals.rps_reviewer_id -> users(id): % orphan row(s); offending id(s) (max 20): %',
            n, coalesce(sample, '(none)'));
    ELSE
        RAISE NOTICE 'FATAL guard OK: proposals.rps_reviewer_id -> users(id)';
    END IF;

    IF failures <> '' THEN
        RAISE EXCEPTION
            'FATAL ORPHAN GUARDS FAILED. No constraint was created and no row was modified:%', failures;
    END IF;
END $m02_guards$;

-- SECTION 3 - FOREIGN KEYS (2 constraints)
-- Fully validated (safe because guards abort first). Names checked against the
-- 33 existing FKs: no collision. Columns stay plain Long in JPA and must NOT
-- become @ManyToOne, or the dev profile would add a duplicate FK.
DO $m02_fks$
DECLARE
    entry record;
BEGIN
    FOR entry IN
        SELECT * FROM (VALUES
            ('fk_notifications_endorsement_request', 'notifications', 'endorsement_request_id', 'endorsement_requests', 'SET NULL'),
            ('fk_proposals_rps_reviewer',            'proposals',     'rps_reviewer_id',        'users',                'SET NULL')
        ) AS t(conname, child_table, child_col, parent_table, on_delete)
    LOOP
        IF NOT EXISTS (
            SELECT 1 FROM pg_constraint c
              JOIN pg_class     t  ON t.oid = c.conrelid
              JOIN pg_namespace ns ON ns.oid = t.relnamespace
             WHERE c.conname = entry.conname AND ns.nspname = 'public')
        THEN
            EXECUTE format(
                'ALTER TABLE public.%I ADD CONSTRAINT %I FOREIGN KEY (%I) '
                'REFERENCES public.%I(id) ON DELETE %s',
                entry.child_table, entry.conname, entry.child_col,
                entry.parent_table, entry.on_delete);
        END IF;
    END LOOP;
END $m02_fks$;
COMMIT;

-- VERIFICATION - this file's own objects only.
-- This migration adds nullable columns and FKs only; it writes 0 rows. Rows
-- labelled "INFO" count application-populated rows (non-zero is not a failure).
-- Only "ASSERTION" rows are assertions.
SELECT 'M02 ASSERTION - columns present (expected 2)' AS check_name, count(*)::text AS value
  FROM information_schema.columns
 WHERE table_schema = 'public'
   AND ((table_name = 'notifications' AND column_name = 'endorsement_request_id')
     OR (table_name = 'proposals'     AND column_name = 'rps_reviewer_id'))
UNION ALL
SELECT 'M02 ASSERTION - foreign keys present (expected 2)', count(*)::text
  FROM pg_constraint
 WHERE connamespace = 'public'::regnamespace AND contype = 'f'
   AND conname IN ('fk_notifications_endorsement_request','fk_proposals_rps_reviewer')
UNION ALL
SELECT 'INFO - proposals rows with rps_reviewer_id set (this migration wrote 0; the application populates it later)',
       count(*)::text
  FROM public.proposals WHERE rps_reviewer_id IS NOT NULL
UNION ALL
SELECT 'INFO - notifications rows with endorsement_request_id set (this migration wrote 0; the application populates it later)',
       count(*)::text
  FROM public.notifications WHERE endorsement_request_id IS NOT NULL
UNION ALL
SELECT 'INFO - notifications rows with proposal_id set (this migration performs no UPDATE, so this matches the pre-migration value)',
       count(*)::text
  FROM public.notifications WHERE proposal_id IS NOT NULL
UNION ALL
SELECT 'M02 ASSERTION - indexes covering either new column (expected 0: adding a foreign key creates no index in PostgreSQL)',
       count(*)::text
  FROM pg_index i
  JOIN pg_class     c ON c.oid = i.indrelid
  JOIN pg_namespace n ON n.oid = c.relnamespace
  JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum = ANY(i.indkey)
 WHERE n.nspname = 'public'
   AND ((c.relname = 'notifications' AND a.attname = 'endorsement_request_id')
     OR (c.relname = 'proposals'     AND a.attname = 'rps_reviewer_id'));
