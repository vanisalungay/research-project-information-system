-- Migration: Cooperating Agency directory and per-proposal selection.
-- proposals.cooperating_agencies TEXT is still written on every save for existing
-- views/exports; existing proposals keep their text with no directory selection.
-- With spring.jpa.hibernate.ddl-auto=update Hibernate also creates these tables;
-- this script keeps the DDL explicit.

CREATE TABLE IF NOT EXISTS cooperating_agencies (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Case-insensitive uniqueness prevents duplicate agencies under concurrent adds or
-- seeding; CooperatingAgencyInitializer creates the same index idempotently on startup.
CREATE UNIQUE INDEX IF NOT EXISTS uk_cooperating_agencies_name_lower
    ON cooperating_agencies (LOWER(name));

CREATE TABLE IF NOT EXISTS proposal_cooperating_agencies (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT NOT NULL REFERENCES proposals(id) ON DELETE CASCADE,
    cooperating_agency_id BIGINT NOT NULL REFERENCES cooperating_agencies(id),
    -- A proposal can select an agency only once.
    CONSTRAINT uk_proposal_cooperating_agency UNIQUE (proposal_id, cooperating_agency_id)
);

CREATE INDEX IF NOT EXISTS idx_proposal_cooperating_agencies_proposal
    ON proposal_cooperating_agencies (proposal_id);

-- Default checklist agencies; ON CONFLICT DO NOTHING makes reseeding safe and never
-- overwrites user edits.
INSERT INTO cooperating_agencies (name) VALUES
    ('Commission on Higher Education (CHED)'),
    ('Department of Agriculture (DA)'),
    ('Department of Education (DepEd)'),
    ('Department of Energy (DOE)'),
    ('Department of Environment and Natural Resources (DENR)'),
    ('Department of Health (DOH)'),
    ('Department of Information and Communications Technology (DICT)'),
    ('Department of Labor and Employment (DOLE)'),
    ('Department of Public Works and Highways (DPWH)'),
    ('Department of Science and Technology (DOST)'),
    ('Department of Social Welfare and Development (DSWD)'),
    ('Department of the Interior and Local Government (DILG)'),
    ('Department of Tourism (DOT)'),
    ('Department of Trade and Industry (DTI)'),
    ('Intellectual Property Office of the Philippines (IPOPHL)'),
    ('Local Government Unit (LGU)'),
    ('National Commission on Indigenous Peoples (NCIP)'),
    ('National Disaster Risk Reduction and Management Council (NDRRMC)'),
    ('National Economic and Development Authority (NEDA)'),
    ('Philippine Space Agency (PhilSA)'),
    ('Philippine Statistics Authority (PSA)')
ON CONFLICT DO NOTHING;
