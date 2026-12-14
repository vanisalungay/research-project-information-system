-- Migration: Unique revision identifier on proposal_versions.
-- Database-level guarantee that a proposal cannot have duplicate version numbers;
-- safety net for concurrent resubmissions, which the application also serializes
-- with a row-level lock (ProposalRepository.findByIdForUpdate).
-- Data-preserving, guarded (aborts on existing duplicates), idempotent (skips if
-- present).
-- Apply with:  psql -h localhost -U postgres -d rpis_db -f migration-add-proposal-version-unique.sql
-- (or any SQL client). Hibernate also creates the constraint on fresh databases
-- via @UniqueConstraint.

DO $$
BEGIN
    -- Guard: refuse to proceed if existing data already violates the rule.
    IF EXISTS (
        SELECT 1
          FROM proposal_versions
         GROUP BY proposal_id, version_number
        HAVING COUNT(*) > 1
    ) THEN
        RAISE EXCEPTION
            'Cannot add uq_proposal_versions: duplicate (proposal_id, version_number) rows exist';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'uq_proposal_versions'
    ) THEN
        ALTER TABLE proposal_versions
            ADD CONSTRAINT uq_proposal_versions UNIQUE (proposal_id, version_number);
    END IF;
END $$;

-- Lookup a proposal's version history.
CREATE INDEX IF NOT EXISTS idx_proposal_versions_proposal ON proposal_versions(proposal_id);
