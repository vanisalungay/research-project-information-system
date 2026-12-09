-- Dynamic document and template management.
--
-- One row per preserved version of a managed template. The active source of a template
-- is the row with active = TRUE in its scope; the previous rows stay in place so a
-- replacement never destroys the version it superseded.
--
-- Scopes:
--   owner_key = 'INSTITUTIONAL'  -> one institutional template (LIB, Special Order)
--   owner_key = 'USER:<id>'      -> one template per Dean (endorsement letter)
--
-- The partial unique index is what enforces "exactly one active version per scope";
-- the service also deactivates the current row in the same transaction.
--
-- Idempotent: safe to apply more than once, and it changes no existing table.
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
