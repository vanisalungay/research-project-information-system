-- Migration: Dean / Department Chair endorsement workflow.
-- Adds endorsement requests, the Dean's decision, issued endorsement letters,
-- Certifications entries, and an append-only audit trail.
-- Additive only: no table, column or record dropped, renamed or rewritten.
-- Idempotent: safe to run repeatedly. Hibernate ddl-auto=update creates these
-- structures too, but this script explicitly declares all constraints/indexes
-- (Hibernate does not reliably create every constraint).
--
-- 1. Dean profile information on the existing user account
-- Dean accounts reuse the existing users row, adding designation/title and the
-- authorized college. assigned_college NULL means unconfigured (service uses the
-- institution-wide fallback and records it in the audit trail). The authorized
-- signature reuses the existing account signature columns
-- (migration-add-user-signature.sql).
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS designation VARCHAR(120),
    ADD COLUMN IF NOT EXISTS assigned_college VARCHAR(255);

-- 2. Endorsement requests
CREATE TABLE IF NOT EXISTS endorsement_requests (
    id BIGSERIAL PRIMARY KEY,

    -- Unique reference from endorsement_code_seq: MSUN-ORPS-END-<code>-<year>.
    reference_number VARCHAR(60) NOT NULL,

    proponent_id BIGINT NOT NULL REFERENCES users(id),
    -- NULL when no Dean is configured for the college (stays PENDING; any Dean may pick up).
    assigned_dean_id BIGINT REFERENCES users(id),

    -- Preliminary data only (not the full proposal).
    college VARCHAR(255) NOT NULL,
    department VARCHAR(255),
    proposal_title VARCHAR(500) NOT NULL,
    proposal_announcement_id BIGINT NOT NULL REFERENCES proposal_announcements(id),
    research_summary TEXT,
    notes TEXT,

    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

    -- Decision attribution: the authenticated Dean who approved or rejected.
    decided_by_user_id BIGINT REFERENCES users(id),
    decided_by_name VARCHAR(255),
    decided_by_designation VARCHAR(120),
    decided_at TIMESTAMP,
    endorsement_date DATE,
    rejection_reason TEXT,

    -- Issued letter PDF under uploads/endorsements/; document code is unique.
    -- Signature is copied there at approval so later account signature changes
    -- never alter an issued letter.
    letter_document_code VARCHAR(80),
    letter_file_name VARCHAR(255),
    letter_file_path VARCHAR(500),
    letter_version INT,
    letter_generated_at TIMESTAMP,
    signature_file_name VARCHAR(255),
    signature_file_path VARCHAR(500),

    -- Continued proposal and its Certifications entry.
    proposal_id BIGINT REFERENCES proposals(id),
    certification_id BIGINT,

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uk_endorsement_requests_reference UNIQUE (reference_number),
    CONSTRAINT uk_endorsement_requests_document_code UNIQUE (letter_document_code),
    CONSTRAINT chk_endorsement_requests_status
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    -- Approved requires Dean attribution and letter; rejected requires reason.
    -- Enforced in DB and service so no misleading row can be written.
    CONSTRAINT chk_endorsement_requests_decision CHECK (
        (status = 'PENDING')
        OR (status = 'APPROVED' AND decided_by_user_id IS NOT NULL
            AND decided_at IS NOT NULL AND letter_file_path IS NOT NULL)
        OR (status = 'REJECTED' AND decided_by_user_id IS NOT NULL
            AND decided_at IS NOT NULL AND rejection_reason IS NOT NULL)
    )
);

CREATE INDEX IF NOT EXISTS idx_endorsement_requests_proponent
    ON endorsement_requests (proponent_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_endorsement_requests_dean
    ON endorsement_requests (assigned_dean_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_endorsement_requests_status
    ON endorsement_requests (status);

-- 3. Endorsement request audit trail (append-only)
-- One row per significant event; rows are never updated or deleted, matching
-- proposal_announcement_updates history.
CREATE TABLE IF NOT EXISTS endorsement_request_events (
    id BIGSERIAL PRIMARY KEY,
    -- NULL for account-level events (Dean role/college changes).
    endorsement_request_id BIGINT REFERENCES endorsement_requests(id) ON DELETE CASCADE,
    event_type VARCHAR(40) NOT NULL,
    actor_id BIGINT,
    actor_name VARCHAR(255),
    actor_role VARCHAR(50),
    detail TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_endorsement_request_events_request
    ON endorsement_request_events (endorsement_request_id, created_at);

-- 4. Certifications
-- One row per issued document. UNIQUE endorsement_request_id guarantees a
-- retried approval cannot create a second certification for the same letter.
CREATE TABLE IF NOT EXISTS certifications (
    id BIGSERIAL PRIMARY KEY,
    proponent_id BIGINT NOT NULL REFERENCES users(id),
    endorsement_request_id BIGINT REFERENCES endorsement_requests(id),
    proposal_id BIGINT REFERENCES proposals(id),
    document_type VARCHAR(40) NOT NULL DEFAULT 'ENDORSEMENT_LETTER',
    title VARCHAR(500) NOT NULL,
    file_name VARCHAR(255),
    file_path VARCHAR(500),
    endorsement_date DATE,
    issuing_dean_name VARCHAR(255),
    status VARCHAR(20) NOT NULL DEFAULT 'ISSUED',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_certifications_endorsement_request UNIQUE (endorsement_request_id),
    CONSTRAINT chk_certifications_status CHECK (status IN ('ISSUED', 'SUPERSEDED'))
);

CREATE INDEX IF NOT EXISTS idx_certifications_proponent
    ON certifications (proponent_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_certifications_type
    ON certifications (document_type);

-- Mutual FK added after both tables exist.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_endorsement_requests_certification') THEN
        ALTER TABLE endorsement_requests
            ADD CONSTRAINT fk_endorsement_requests_certification
            FOREIGN KEY (certification_id) REFERENCES certifications(id);
    END IF;
END $$;

-- 5. Stable link from proposal to endorsement (FK, never title match).
-- Nullable: proposals without an endorsement keep working as before.
ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS endorsement_request_id BIGINT;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_proposals_endorsement_request') THEN
        ALTER TABLE proposals
            ADD CONSTRAINT fk_proposals_endorsement_request
            FOREIGN KEY (endorsement_request_id) REFERENCES endorsement_requests(id);
    END IF;
END $$;

-- A single endorsement may back at most one proposal.
CREATE UNIQUE INDEX IF NOT EXISTS uk_proposals_endorsement_request
    ON proposals (endorsement_request_id)
    WHERE endorsement_request_id IS NOT NULL;

-- 6. Endorsement letter settings (single row, id = 1)
-- Director name/surname are not available in the repository, so an RPS_ADMIN
-- supplies them via Endorsement Letter Settings; letters are refused until set,
-- preventing fabricated recipients. Created on first read; optional
-- rpis.endorsement.* properties can seed it on a fresh deployment.
CREATE TABLE IF NOT EXISTS endorsement_letter_settings (
    id BIGINT PRIMARY KEY,
    director_name VARCHAR(255),
    director_surname VARCHAR(120),
    director_designation VARCHAR(160) NOT NULL DEFAULT 'Director',
    office_name VARCHAR(255) NOT NULL DEFAULT 'Office of Research and Publication Services (ORPS)',
    university_name VARCHAR(255) NOT NULL DEFAULT 'Mindanao State University at Naawan',
    updated_by_user_id BIGINT REFERENCES users(id),
    updated_by_name VARCHAR(255),
    updated_at TIMESTAMP
);

-- 7. Concurrency-safe endorsement reference allocation
-- Atomic nextval() (like proposal_code_seq) gives distinct references across
-- instances. Existing records are never renumbered.
CREATE SEQUENCE IF NOT EXISTS endorsement_code_seq;

SELECT setval(
    'endorsement_code_seq',
    GREATEST(
        (SELECT COALESCE(MAX(CAST(substring(reference_number FROM 'END-([0-9]+)-') AS INTEGER)), 1)
           FROM endorsement_requests
          WHERE reference_number ~ '^MSUN-ORPS-END-[0-9]+-[0-9]{4}$'),
        1
    ),
    (SELECT COUNT(*) > 0 FROM endorsement_requests
      WHERE reference_number ~ '^MSUN-ORPS-END-[0-9]+-[0-9]{4}$')
);

CREATE INDEX IF NOT EXISTS idx_endorsement_requests_announcement
    ON endorsement_requests (proposal_announcement_id);
CREATE INDEX IF NOT EXISTS idx_endorsement_requests_college
    ON endorsement_requests (college);
