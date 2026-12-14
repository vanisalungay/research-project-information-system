-- Migration: unique Document Code per issued endorsement letter.
-- Re-asserts the constraint a Hibernate-provisioned database may lack. Idempotent
-- and additive: never renumbers or changes an existing code.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'uk_endorsement_requests_document_code'
    ) THEN
        ALTER TABLE endorsement_requests
            ADD CONSTRAINT uk_endorsement_requests_document_code UNIQUE (letter_document_code);
    END IF;
END $$;

-- No data change: every existing endorsement keeps the code it was issued with.
