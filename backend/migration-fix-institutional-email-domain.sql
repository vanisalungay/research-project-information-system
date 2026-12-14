-- RPIS migration: correct the institutional e-mail domain.
-- Fixes accounts created with misspelled @msunawaan.edu.ph to @msunaawan.edu.ph.
-- Rules:
--   * replace only the domain; keep the local part exactly as stored;
--   * skip rows whose corrected address already belongs to another account (no
--     unique violation, no merged accounts); verification queries list conflicts;
--   * update dean_assignments snapshots only through their matching account and
--     only when the local part agrees;
--   * ids, roles, passwords, names, proposals, endorsements and audit rows are
--     untouched.
-- Idempotent: after correction no row matches the retired domain.
\set ON_ERROR_STOP on
BEGIN;

-- 1. Accounts: replace domain only when the corrected address is free.
UPDATE users u
   SET email = split_part(u.email, '@', 1) || '@msunaawan.edu.ph'
 WHERE LOWER(u.email) LIKE '%@msunawaan.edu.ph'
   AND NOT EXISTS (
       SELECT 1
         FROM users other
        WHERE LOWER(other.email) =
              LOWER(split_part(u.email, '@', 1) || '@msunaawan.edu.ph')
   );

-- 2. Appointment snapshots follow the corrected account when the local part agrees.
UPDATE dean_assignments a
   SET dean_email = u.email
  FROM users u
 WHERE u.id = a.user_id
   AND LOWER(a.dean_email) LIKE '%@msunawaan.edu.ph'
   AND LOWER(u.email) LIKE '%@msunaawan.edu.ph'
   AND LOWER(split_part(a.dean_email, '@', 1)) =
       LOWER(split_part(u.email, '@', 1));

COMMIT;

-- VERIFICATION (read-only)
SELECT 'accounts on the correct domain' AS check_name, count(*)::text AS value
  FROM users
 WHERE LOWER(email) LIKE '%@msunaawan.edu.ph'
UNION ALL
SELECT 'accounts still on the retired domain',
       count(*)::text
  FROM users
 WHERE LOWER(email) LIKE '%@msunawaan.edu.ph'
UNION ALL
SELECT 'accounts with an unresolved conflict',
       count(*)::text
  FROM users u
 WHERE LOWER(u.email) LIKE '%@msunawaan.edu.ph'
   AND EXISTS (
       SELECT 1 FROM users other
        WHERE LOWER(other.email) =
              LOWER(split_part(u.email, '@', 1) || '@msunaawan.edu.ph')
   )
UNION ALL
SELECT 'appointment snapshots still on the retired domain',
       count(*)::text
  FROM dean_assignments
 WHERE LOWER(dean_email) LIKE '%@msunawaan.edu.ph';
