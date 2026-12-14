-- Migration: Electronic signature on the user account (Manage Profile).
-- Stores the image under uploads/signatures/; the row keeps only the original
-- file name and stored path, never image data.
-- Additive and nullable: existing accounts keep working without a signature
-- (API returns 404 until one is saved).
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS signature_file_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS signature_file_path VARCHAR(500);

-- No index: signatures are addressed through the authenticated user's account id.
