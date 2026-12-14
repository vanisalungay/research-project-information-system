-- Migration: dynamic, admin-managed Priority Agendas (section 05 of Create Proposal).
-- Replaces hard-coded framework/agenda master data:
--   priority_agenda_sets - framework name and coverage period.
--   priority_agendas     - agenda items; agenda_key is persisted on proposals in
--                          proposal_priority_agendas.agenda_key and immutable.
-- proposal_priority_agendas is NOT touched: historical selections (including
-- later-deactivated agendas) remain intact. Nothing deleted or renumbered.
-- Partial unique index uk_priority_agenda_set_single_active guarantees at most
-- one active set even under concurrency.
-- Hibernate ddl-auto=update creates the tables but not the partial/case-insensitive
-- unique indexes or CHECK constraint; PriorityAgendaInitializer also creates them
-- idempotently at startup.

CREATE TABLE IF NOT EXISTS priority_agenda_sets (
    id BIGSERIAL PRIMARY KEY,
    framework_name VARCHAR(150) NOT NULL,
    coverage_start_year INT NOT NULL,
    coverage_end_year INT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_priority_agenda_period CHECK (coverage_end_year >= coverage_start_year)
);

-- Framework + coverage period unique (case-insensitive).
CREATE UNIQUE INDEX IF NOT EXISTS uk_priority_agenda_set_framework_period
    ON priority_agenda_sets (LOWER(framework_name), coverage_start_year, coverage_end_year);

-- At most one active set.
CREATE UNIQUE INDEX IF NOT EXISTS uk_priority_agenda_set_single_active
    ON priority_agenda_sets (active) WHERE active = TRUE;

CREATE TABLE IF NOT EXISTS priority_agendas (
    id BIGSERIAL PRIMARY KEY,
    agenda_set_id BIGINT NOT NULL REFERENCES priority_agenda_sets(id),
    -- Stable identifier persisted on proposals; immutable after creation.
    agenda_key VARCHAR(50) NOT NULL,
    name VARCHAR(150) NOT NULL,
    sub_label VARCHAR(80),
    description TEXT,
    display_order INT NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Key and display name unique per set (case-insensitive).
CREATE UNIQUE INDEX IF NOT EXISTS uk_priority_agendas_set_key
    ON priority_agendas (agenda_set_id, LOWER(agenda_key));
CREATE UNIQUE INDEX IF NOT EXISTS uk_priority_agendas_set_name_lower
    ON priority_agendas (agenda_set_id, LOWER(name));

CREATE INDEX IF NOT EXISTS idx_priority_agendas_set_active
    ON priority_agendas (agenda_set_id, active, display_order);

-- Seed the previously hard-coded framework and agenda keys. Inserted only when
-- absent, so re-runs never duplicate or overwrite admin edits.
INSERT INTO priority_agenda_sets
    (framework_name, coverage_start_year, coverage_end_year, active, created_at, updated_at)
SELECT 'MSUN RIIDE', 2025, 2028, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (
    SELECT 1 FROM priority_agenda_sets
    WHERE LOWER(framework_name) = LOWER('MSUN RIIDE')
      AND coverage_start_year = 2025
      AND coverage_end_year = 2028
);

INSERT INTO priority_agendas
    (agenda_set_id, agenda_key, name, sub_label, description, display_order, active, created_at, updated_at)
SELECT s.id, a.agenda_key, a.name, a.sub_label, a.description, a.display_order, TRUE,
       CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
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
  AND s.coverage_end_year = 2028
ON CONFLICT DO NOTHING;
