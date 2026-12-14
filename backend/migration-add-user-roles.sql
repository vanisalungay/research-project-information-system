-- RPIS migration: allow one account to hold several roles.
-- users.role stays the primary role; user_roles lists every sign-in role and is
-- back-filled once from the existing value.
-- Additive and idempotent: table/index created if missing, back-fill inserts
-- only missing rows. No user row is updated and no records are removed.
\set ON_ERROR_STOP on
BEGIN;

CREATE TABLE IF NOT EXISTS user_roles (
    user_id BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role    VARCHAR(50) NOT NULL,
    PRIMARY KEY (user_id, role)
);

-- Back-fill existing roles, normalized (trimmed, upper case) as in the application.
INSERT INTO user_roles (user_id, role)
SELECT id, UPPER(TRIM(role))
  FROM users
 WHERE role IS NOT NULL
   AND TRIM(role) <> ''
ON CONFLICT (user_id, role) DO NOTHING;

CREATE INDEX IF NOT EXISTS idx_user_roles_role ON user_roles (role);

COMMIT;

-- Verification (read-only).
SELECT 'user role assignments' AS check_name, count(*)::text AS value
  FROM user_roles
UNION ALL
SELECT 'accounts with no role assignment',
       count(*)::text
  FROM users u
 WHERE NOT EXISTS (SELECT 1 FROM user_roles r WHERE r.user_id = u.id)
UNION ALL
SELECT 'accounts holding more than one role',
       count(*)::text
  FROM (SELECT user_id FROM user_roles GROUP BY user_id HAVING count(*) > 1) multi;
