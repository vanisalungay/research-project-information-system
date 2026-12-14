-- Dynamic document/template versions: one row per preserved version; active = TRUE
-- is the current scope owner_key 'INSTITUTIONAL' or 'USER:<id>'.
-- Partial unique index enforces one active version per scope; service deactivates
-- the old row in the same transaction.
-- Idempotent and changes no existing table.
\set ON_ERROR_STOP on

BEGIN;

CREATE TABLE IF NOT EXISTS document_template_versions (
    id BIGSERIAL PRIMARY KEY,
    template_type VARCHAR(40) NOT NULL,
    owner_key VARCHAR(80) NOT NULL,
    template_name VARCHAR(150) NOT NULL,
    version_number INTEGER NOT NULL,
    original_file_name VARCHAR(255) NOT NULL,
    stored_path VARCHAR(500) NOT NULL,
    content_type VARCHAR(100),
    file_size BIGINT NOT NULL,
    uploaded_by_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    uploaded_by_name VARCHAR(255),
    system_default BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_document_template_versions_scope_version
        UNIQUE (template_type, owner_key, version_number)
);

CREATE INDEX IF NOT EXISTS idx_document_template_versions_scope
    ON document_template_versions (template_type, owner_key, version_number DESC);

CREATE UNIQUE INDEX IF NOT EXISTS uk_document_template_versions_single_active
    ON document_template_versions (template_type, owner_key)
    WHERE active = TRUE;

COMMIT;

-- Verification (read-only).
SELECT template_type, owner_key, version_number, original_file_name,
       active, system_default, created_at
FROM document_template_versions
ORDER BY template_type, owner_key, version_number;
