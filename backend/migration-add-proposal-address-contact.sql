-- Migration: Structured Address and Contact sections on a proposal.
-- Replaces one free-text field with PSGC-based address parts (manual entry
-- outside the Philippines) and a typed contact. The combined `address` column
-- is still written on every save so existing views/exports keep working.
-- Additive and nullable: existing rows keep `address`; new columns stay NULL
-- until edited, so no saved data is discarded.
ALTER TABLE proposals
    ADD COLUMN IF NOT EXISTS address_country VARCHAR(120),
    ADD COLUMN IF NOT EXISTS address_region VARCHAR(120),
    ADD COLUMN IF NOT EXISTS address_province VARCHAR(120),
    ADD COLUMN IF NOT EXISTS address_district VARCHAR(120),
    ADD COLUMN IF NOT EXISTS address_municipality VARCHAR(120),
    ADD COLUMN IF NOT EXISTS address_barangay VARCHAR(120),
    ADD COLUMN IF NOT EXISTS contact_type VARCHAR(30),
    ADD COLUMN IF NOT EXISTS contact_value VARCHAR(255);

-- No index: parts are read with their proposal, never searched by value.
