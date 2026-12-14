-- DEVELOPMENT RESET SCRIPT - DO NOT RUN AGAINST A REAL DATABASE
-- Drops and recreates the RPIS schema for a clean local development database.
--
--   ***  IT DESTROYS EVERY ROW OF EVERY TABLE IT TOUCHES.  ***
--   ***  NEVER RUN IT AGAINST rpis_db OR ANY OTHER DATABASE WITH REAL DATA. ***
--
-- Real databases use the additive, idempotent backend/migration-*.sql scripts,
-- which are safe to re-run and never drop anything. The check below only allows
-- database names ending in "_dev" or "_test".
-- Usage (development only):
--   psql -h localhost -U postgres -d rpis_dev -f schema.sql

DO $$
BEGIN
    IF current_database() NOT LIKE '%\_dev' AND current_database() NOT LIKE '%\_test' THEN
        RAISE EXCEPTION
            'Refusing to run the development reset script against database "%". '
            'This script drops every table. Use backend/migration-*.sql for a real database.',
            current_database();
    END IF;
END
$$;

DROP TABLE IF EXISTS quarterly_progress_reports CASCADE;
DROP TABLE IF EXISTS project_reports CASCADE;
DROP TABLE IF EXISTS notifications CASCADE;
DROP TABLE IF EXISTS proposal_reviews CASCADE;
DROP TABLE IF EXISTS proposal_section_remarks CASCADE;
DROP TABLE IF EXISTS proposal_limitations CASCADE;
DROP TABLE IF EXISTS priority_agendas CASCADE;
DROP TABLE IF EXISTS priority_agenda_sets CASCADE;
DROP TABLE IF EXISTS proposal_priority_agendas CASCADE;
DROP TABLE IF EXISTS proposal_other_projects CASCADE;
DROP TABLE IF EXISTS proposal_budget CASCADE;
DROP TABLE IF EXISTS proposal_personnel CASCADE;
DROP TABLE IF EXISTS proposal_log_frames CASCADE;
DROP TABLE IF EXISTS proposal_sites CASCADE;
DROP TABLE IF EXISTS proposal_versions CASCADE;
DROP TABLE IF EXISTS proposal_cooperating_agencies CASCADE;
DROP TABLE IF EXISTS cooperating_agencies CASCADE;
DROP TABLE IF EXISTS proposals CASCADE;
DROP TABLE IF EXISTS users CASCADE;

CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    email VARCHAR(100) UNIQUE NOT NULL,
    password VARCHAR(255) NOT NULL,
    -- Role vocabulary, canonical in com.rpis.backend.model.UserRoles: PROPONENT,
    -- RPS_ADMIN, RPS_STAFF, DEAN, OVCRIGE, OVCAF, REC, OC. The Dean / Department Chair
    -- is an independent role, not an RPS sub-role, so its value is DEAN and never
    -- RPS_DEAN (see migration-rename-dean-role.sql).
    role VARCHAR(50) NOT NULL,
    -- Generation of bearer tokens valid for the account. Signing out increments it,
    -- which invalidates every token issued before the sign-out (see
    -- migration-add-token-version.sql and TokenAuthenticationFilter).
    token_version INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE proposals (
    id BIGSERIAL PRIMARY KEY,
    proponent_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    proposal_announcement_id BIGINT,          -- announcement (submission window) this proposal was submitted under
    -- Proposal ID and Revision tracking
    proposal_code VARCHAR(10) UNIQUE,     -- 3-digit continuous counter: '001', '002', etc.
    revision_number INT DEFAULT 0,        -- 0 = initial submission, 1 = first revision, etc.
    document_id VARCHAR(100) UNIQUE,      -- Full format: MSUN-ORPS-DA-001-2026-REV00
    program_title VARCHAR(255),
    project_title VARCHAR(255) NOT NULL,
    project_leader VARCHAR(255),
    duration VARCHAR(50),
    start_date DATE,
    end_date DATE,
    college VARCHAR(255),
    address TEXT,
    -- Structured section 01 address/contact; `address` above keeps the combined
    -- text for existing screens.
    address_country VARCHAR(120),
    address_region VARCHAR(120),
    address_province VARCHAR(120),
    address_district VARCHAR(120),
    address_municipality VARCHAR(120),
    address_barangay VARCHAR(120),
    contact_type VARCHAR(30),
    contact_value VARCHAR(255),
    cooperating_agencies TEXT,
    research_type VARCHAR(50),
    innovation_goals TEXT,
    sector_relevance TEXT,
    sdg TEXT,                              -- JSON array of selected SDG names
    executive_summary TEXT,
    rationale TEXT,
    framework TEXT,
    objectives_general TEXT,
    objectives_specific TEXT,
    review TEXT,
    review_file_name VARCHAR(255),
    methodology TEXT,
    roadmap_file_name VARCHAR(255),
    roadmap_file_path VARCHAR(500),         -- stored Technology Map image, relative to "uploads"
    technology_trl VARCHAR(50),
    outputs TEXT,
    outcomes TEXT,
    impact_economic TEXT,
    impact_social TEXT,
    beneficiaries TEXT,
    beneficiaries_file_name VARCHAR(255),
    beneficiaries_file_path VARCHAR(500),   -- stored Line-Item Budget file, relative to "uploads"
    -- Endorsement PDF display name + path (relative to "uploads"); NULL for
    -- proposals predating upload support.
    endorsement_file_name VARCHAR(255),
    endorsement_file_path VARCHAR(500),
    -- Certification & Endorsement signatory fields and uploaded proponent
    -- signature (path relative to "uploads"); NULL for older proposals.
    submitted_by_name VARCHAR(255),
    submitted_by_designation VARCHAR(255),
    submitted_by_date VARCHAR(50),
    submitted_by_file_name VARCHAR(255),
    submitted_by_file_path VARCHAR(500),
    endorsed_by_name VARCHAR(255),
    endorsed_by_designation VARCHAR(255),
    endorsed_by_date VARCHAR(50),
    sustainability TEXT,
    gad_score DECIMAL(5,2),
    gad_file_name VARCHAR(255),
    gad_checklist_json TEXT,                -- GAD Checklist 2 (section 19): responses, comments + derived score (JSON)
    risks TEXT,
    -- Section 21 structured risk table: JSON array of
    -- {identifiedRisks, likelihood, impact, mitigationMeasure}; `risks` above keeps
    -- the readable rendering.
    risk_management_json TEXT,
    references_text TEXT,
    references_json TEXT,                   -- structured entries behind the literature cited (JSON)
    other_projects_number VARCHAR(50),
    status VARCHAR(50) DEFAULT 'DRAFT',
    reviewed_by VARCHAR(255),
    reviewed_by_position VARCHAR(50),
    remarks TEXT,
    project_leader_sex VARCHAR(20),         -- Sex of the project leader (Project Profile)
    limitations_text TEXT,                  -- Free-text Limitations of the Project (section 20)
    -- Special Order (SO) fields issued by Office of the Chancellor
    so_number VARCHAR(100),
    so_file_name VARCHAR(255),
    so_file_path VARCHAR(500),
    so_uploaded_at TIMESTAMP,
    needs_budget BOOLEAN,                    -- Whether the proposal requires OVCAF funding step
    -- Return-for-Revision routing metadata
    returned_by_office VARCHAR(50),
    returned_by_name VARCHAR(255),
    returned_by_user_id BIGINT,
    returned_at TIMESTAMP,
    return_remarks TEXT,
    revision_deadline TIMESTAMP,
    revision_forwarded_at TIMESTAMP,
    revision_forwarded_by_name VARCHAR(255),
    revision_forwarded_by_user_id BIGINT,
    revision_notes TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Proposal code allocator. nextval() is atomic, so simultaneous submissions
-- (from any number of backend instances) always receive a distinct, increasing
-- 3-digit code. The sequence never resets across years and is aligned with the
-- highest existing code at application startup (ProposalCodeSequenceInitializer).
CREATE SEQUENCE IF NOT EXISTS proposal_code_seq;

CREATE TABLE proposal_sites (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT REFERENCES proposals(id) ON DELETE CASCADE,
    country VARCHAR(100),
    region VARCHAR(100),
    province VARCHAR(100),
    district VARCHAR(100),
    municipality VARCHAR(100),
    barangay VARCHAR(100)
);

CREATE TABLE proposal_log_frames (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT REFERENCES proposals(id) ON DELETE CASCADE,
    outcome TEXT,
    output TEXT
);

CREATE TABLE proposal_personnel (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT REFERENCES proposals(id) ON DELETE CASCADE,
    position VARCHAR(100),
    time_devoted VARCHAR(50),
    responsibilities TEXT
);

CREATE TABLE proposal_budget (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT REFERENCES proposals(id) ON DELETE CASCADE,
    agency VARCHAR(255),
    ps VARCHAR(50),
    mooe VARCHAR(50),
    eo VARCHAR(50),
    total VARCHAR(50)
);

CREATE TABLE proposal_other_projects (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT REFERENCES proposals(id) ON DELETE CASCADE,
    title VARCHAR(255),
    agency VARCHAR(255),
    involvement VARCHAR(255)
);

CREATE TABLE proposal_priority_agendas (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT REFERENCES proposals(id) ON DELETE CASCADE,
    agenda_key VARCHAR(50) NOT NULL,
    selected BOOLEAN DEFAULT FALSE,
    value VARCHAR(255)
);

-- Priority agenda master data: exactly one set may be active
-- (uk_priority_agenda_set_single_active); sets/items are deactivated, never
-- deleted, and agenda_key is immutable because proposal_priority_agendas stores it.
CREATE TABLE priority_agenda_sets (
    id BIGSERIAL PRIMARY KEY,
    framework_name VARCHAR(150) NOT NULL,
    coverage_start_year INT NOT NULL,
    coverage_end_year INT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_priority_agenda_period CHECK (coverage_end_year >= coverage_start_year)
);

CREATE UNIQUE INDEX uk_priority_agenda_set_framework_period
    ON priority_agenda_sets (LOWER(framework_name), coverage_start_year, coverage_end_year);
CREATE UNIQUE INDEX uk_priority_agenda_set_single_active
    ON priority_agenda_sets (active) WHERE active = TRUE;

CREATE TABLE priority_agendas (
    id BIGSERIAL PRIMARY KEY,
    agenda_set_id BIGINT NOT NULL REFERENCES priority_agenda_sets(id),
    agenda_key VARCHAR(50) NOT NULL,
    name VARCHAR(150) NOT NULL,
    sub_label VARCHAR(80),
    description TEXT,
    display_order INT NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX uk_priority_agendas_set_key ON priority_agendas (agenda_set_id, LOWER(agenda_key));
CREATE UNIQUE INDEX uk_priority_agendas_set_name_lower ON priority_agendas (agenda_set_id, LOWER(name));
CREATE INDEX idx_priority_agendas_set_active ON priority_agendas (agenda_set_id, active, display_order);

-- Seed the framework the form used to hard-code (PriorityAgendaInitializer does the
-- same idempotently on startup, so the feature works on an existing database too).
INSERT INTO priority_agenda_sets (framework_name, coverage_start_year, coverage_end_year, active)
VALUES ('MSUN RIIDE', 2025, 2028, TRUE);

INSERT INTO priority_agendas (agenda_set_id, agenda_key, name, sub_label, description, display_order)
SELECT s.id, a.agenda_key, a.name, a.sub_label, a.description, a.display_order
FROM priority_agenda_sets s
CROSS JOIN (VALUES
    ('dagat', 'DAGAT Program', 'Commodity',
     'Development of Aquatic Governance and Advanced Technologies', 1),
    ('punla', 'PUNLA Program', 'Priority Topic',
     'Progressive Upliftment for Nutrition, Livelihood, and Agriculture', 2),
    ('kalikasan', 'KALIKASAN Program', 'Sector',
     'Knowledge and Actions for Lasting Impact: Keeping Atmospheres, Seas, and Nature Sustainable', 3),
    ('negosyo', 'NEGOSYO Program', 'Sector',
     'Nurturing Entrepreneurship and Growth through Outstanding Strategic Yielding Opportunities', 4),
    ('tanglaw', 'TANGLAW Program', 'Sector',
     'Transforming Academia through Nurturing Growth, Leadership, Advancement, and Wisdom', 5)
) AS a(agenda_key, name, sub_label, description, display_order)
WHERE LOWER(s.framework_name) = LOWER('MSUN RIIDE')
  AND s.coverage_start_year = 2025
  AND s.coverage_end_year = 2028;

CREATE TABLE proposal_limitations (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT REFERENCES proposals(id) ON DELETE CASCADE,
    limitation TEXT,
    remarks TEXT
);

CREATE TABLE proposal_reviews (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT REFERENCES proposals(id) ON DELETE CASCADE,
    reviewer_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    reviewer_role VARCHAR(50),
    -- Soundness of Proposal (20%)
    soundness_sector_need_score INT,
    soundness_effective_solution_score INT,
    soundness_reasonable_budget_score INT,
    soundness_doable_workplan_score INT,
    -- Suitability of Output (30%)
    suitability_cost_effective_score INT,
    suitability_partners_identified_score INT,
    suitability_commercialization_score INT,
    suitability_timely_utilization_score INT,
    -- Significance of Outcome (30%)
    significance_economic_impact_score INT,
    significance_social_impact_score INT,
    significance_environmental_impact_score INT,
    significance_sustainability_score INT,
    -- Competence of Proponent (20%)
    competence_alignment_score INT,
    competence_collaboration_score INT,
    competence_deliverables_understanding_score INT,
    -- Overall comments and decision
    overall_comments TEXT,
    decision VARCHAR(50), -- e.g., 'APPROVED', 'REJECTED', 'REVISION_REQUIRED'
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE notifications (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT REFERENCES users(id) ON DELETE CASCADE,
    message TEXT NOT NULL,
    title VARCHAR(255) NOT NULL,
    type VARCHAR(100),
    proposal_id BIGINT,
    -- Call for Proposals (proposal announcement) this notification refers to, when the
    -- notification was raised for an announcement instead of for a proposal. Nullable:
    -- every other notification keeps NULL and simply has no announcement to open.
    proposal_announcement_id BIGINT,
    is_read BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE project_reports (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT REFERENCES proposals(id) ON DELETE CASCADE,
    report_type VARCHAR(50) NOT NULL, -- QUARTERLY_PROGRESS, FINANCIAL
    period VARCHAR(20) NOT NULL, -- Q1, Q2, Q3, Q4, FINAL
    file_name VARCHAR(255),
    file_path VARCHAR(500),
    remarks VARCHAR(1000),
    submitted_by BIGINT REFERENCES users(id) ON DELETE SET NULL,
    submitted_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    reviewed_by BIGINT REFERENCES users(id) ON DELETE SET NULL,
    reviewed_at TIMESTAMP,
    review_status VARCHAR(20) DEFAULT 'PENDING', -- PENDING, APPROVED, RETURNED
    review_comments VARCHAR(1000)
);

CREATE TABLE ovcaf_validations (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT NOT NULL REFERENCES proposals(id) ON DELETE CASCADE,
    validated_by BIGINT REFERENCES users(id) ON DELETE SET NULL,
    validated_at TIMESTAMP,
    decision VARCHAR(50) NOT NULL, -- APPROVED_ENDORSED, RETURNED_FOR_REVISION, REJECTED
    remarks TEXT,
    -- Validation Checklist
    budget_complete BOOLEAN DEFAULT FALSE,
    budget_computation_correct BOOLEAN DEFAULT FALSE,
    supporting_docs_complete BOOLEAN DEFAULT FALSE,
    expenses_reasonable BOOLEAN DEFAULT FALSE,
    funding_source_identified BOOLEAN DEFAULT FALSE,
    compliance_verified BOOLEAN DEFAULT FALSE,
    -- Budget authorization fields
    budget_endorsed BOOLEAN DEFAULT FALSE,
    budget_endorsed_at TIMESTAMP,
    budget_authorized BOOLEAN DEFAULT FALSE,
    budget_authorized_at TIMESTAMP,
    funds_released BOOLEAN DEFAULT FALSE,
    funds_released_at TIMESTAMP,
    released_by BIGINT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE proposal_announcements (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(150) NOT NULL UNIQUE,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT', -- DRAFT | ACTIVE | CLOSED
    -- Selected RIIDE agenda keys and reminder ids (JSON arrays of stable ids),
    -- plus optional announcement body.
    priority_agendas TEXT,
    reminder_ids TEXT,
    additional_announcement TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_announcement_dates CHECK (end_date >= start_date),
    CONSTRAINT chk_announcement_status CHECK (status IN ('DRAFT', 'ACTIVE', 'CLOSED'))
);

CREATE TABLE proposal_versions (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT NOT NULL REFERENCES proposals(id) ON DELETE CASCADE,
    version_number INT NOT NULL,
    document_id VARCHAR(100),
    status VARCHAR(50),
    submitted_by BIGINT REFERENCES users(id) ON DELETE SET NULL,
    submitted_by_name VARCHAR(255),
    submission_date TIMESTAMP,
    revision_date TIMESTAMP,
    revision_remarks TEXT,
    details_json TEXT,
    is_current BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_proposal_versions UNIQUE (proposal_id, version_number)
);

-- Section- and field-level revision feedback, grouped into revision rounds;
-- previous ACTIVE rows become SUPERSEDED rather than being overwritten.
CREATE TABLE proposal_section_remarks (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT NOT NULL REFERENCES proposals(id) ON DELETE CASCADE,
    section_key VARCHAR(10) NOT NULL,              -- canonical "01".."27"
    section_label VARCHAR(150),
    field_key VARCHAR(120),                        -- stable field path; NULL = section-level
    field_label VARCHAR(255),
    entry_index INT,                               -- position of the repeated entry (last resort)
    entry_id BIGINT,                               -- best-effort stable id of the repeated entry
    entry_snapshot TEXT,                           -- JSON snapshot of the entry as reviewed
    remark TEXT NOT NULL,
    round INT NOT NULL,                            -- 1-based revision round
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | SUPERSEDED
    reviewer_role VARCHAR(50),
    reviewer_name VARCHAR(255),
    reviewer_id BIGINT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE quarterly_progress_reports (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT NOT NULL REFERENCES proposals(id) ON DELETE CASCADE,
    period VARCHAR(10) NOT NULL, -- Q1, Q2, Q3, Q4, TERMINAL
    year INT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT', -- DRAFT, SUBMITTED
    report_type VARCHAR(30) NOT NULL DEFAULT 'QUARTERLY_PROGRESS', -- QUARTERLY_PROGRESS | TERMINAL_REPORT
    project_title VARCHAR(255),
    project_leader VARCHAR(255),
    leader_gender VARCHAR(20),
    base_station TEXT,
    sites_of_implementation TEXT,
    project_duration VARCHAR(50),
    project_start_date DATE,
    project_end_date DATE,
    catch_up_plan TEXT,
    problems_concerns TEXT,
    suggested_solutions TEXT,
    objectives_json TEXT,
    outputs_json TEXT,
    created_by BIGINT REFERENCES users(id) ON DELETE SET NULL,
    submitted_by BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    submitted_at TIMESTAMP,
    -- Reporting documents under uploads/reports (workplan stages 1-3; terminal report stage 4).
    workplan_file_name VARCHAR(255),
    workplan_file_path VARCHAR(500),
    terminal_report_file_name VARCHAR(255),
    terminal_report_file_path VARCHAR(500),
    -- Structured Project Workplan (stages 1-3); legacy uploaded files above are preserved.
    workplan_json TEXT,
    -- Structured Terminal Report (stage 4); legacy uploaded files above are preserved.
    terminal_report_json TEXT,
    -- Source report for "Create a Copy" (traceability only; source is never modified).
    copied_from_report_id BIGINT
);

-- Shared agency directory; the case-insensitive unique index prevents duplicates.
-- CooperatingAgencyInitializer creates it idempotently and seeds 21 defaults.
CREATE TABLE cooperating_agencies (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX uk_cooperating_agencies_name_lower ON cooperating_agencies (LOWER(name));

-- Join table: rows are replaced on proposal save and removed on proposal delete;
-- the agency directory is never modified by either operation.
CREATE TABLE proposal_cooperating_agencies (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT NOT NULL REFERENCES proposals(id) ON DELETE CASCADE,
    cooperating_agency_id BIGINT NOT NULL REFERENCES cooperating_agencies(id),
    CONSTRAINT uk_proposal_cooperating_agency UNIQUE (proposal_id, cooperating_agency_id)
);

CREATE INDEX idx_proposal_cooperating_agencies_proposal ON proposal_cooperating_agencies (proposal_id);

-- Append-only public-facing change history for proposal announcements; the
-- foreign key cascades, so deleting a call removes its history too.
CREATE TABLE proposal_announcement_updates (
    id BIGSERIAL PRIMARY KEY,
    announcement_id BIGINT NOT NULL REFERENCES proposal_announcements(id) ON DELETE CASCADE,
    update_type VARCHAR(30) NOT NULL, -- PUBLISHED | DEADLINE_EXTENDED | DEADLINE_CHANGED | STATUS_CHANGED | DETAILS_UPDATED
    previous_status VARCHAR(20),
    previous_start_date DATE,
    previous_end_date DATE,
    new_status VARCHAR(20),
    new_start_date DATE,
    new_end_date DATE,
    effective_date DATE,
    -- Optional public-facing announcement/explanation provided by the administrator.
    explanation TEXT,
    -- Administrator/source responsible for the change, when available.
    actor_id BIGINT,
    actor_name VARCHAR(255),
    actor_role VARCHAR(50),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_proposal_announcement_updates_announcement
    ON proposal_announcement_updates (announcement_id, created_at);

