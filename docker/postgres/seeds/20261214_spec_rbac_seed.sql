-- Spec RBAC seed for G2 (issue 925).
--
-- The spec service resolves spec:* authorities from the shared RBAC tables:
-- role codes are bridged by SpecRoleAuthorityMapper (editor / approver /
-- reviewer / admin), and permission codes are passed through verbatim. This
-- seed writes both paths, so the matrix works whichever path a tenant uses.
--
-- Required: -v tenant_id=<tenant id>
-- Optional: -v user_id=<user id>    assigns the role below to that user
--           -v role_code=<code>     one of editor / approver / admin (default editor)
--
-- Usage:
--   psql "$DB_URL" -v ON_ERROR_STOP=1 -v tenant_id=1 -v user_id=42 \
--        -f docker/postgres/seeds/20261214_spec_rbac_seed.sql
--
-- Idempotent: sf_role, sf_user_role and sf_role_permission have unique
-- constraints and use ON CONFLICT DO NOTHING; sf_permission has no unique
-- (tenant_id, code) constraint, so permissions are inserted only when absent.
-- No user id or tenant id is hardcoded.

\set ON_ERROR_STOP on

\if :{?tenant_id}
\else
  \echo 'ERROR: tenant_id is required (-v tenant_id=<id>)'
  \quit
\endif

\if :{?role_code}
\else
  \set role_code editor
\endif

BEGIN;

-- 1) Standard spec roles (well-known codes bridged by SpecRoleAuthorityMapper).
INSERT INTO sf_role (tenant_id, name, code, status)
VALUES (:tenant_id, 'Spec Editor',   'editor',   'ACTIVE'),
       (:tenant_id, 'Spec Approver', 'approver', 'ACTIVE'),
       (:tenant_id, 'Spec Admin',    'admin',    'ACTIVE')
ON CONFLICT (tenant_id, code) DO NOTHING;

-- 2) spec:* permissions (permission passthrough path).
INSERT INTO sf_permission (tenant_id, name, code, type)
SELECT :tenant_id, v.name, v.code, 'API'
FROM (VALUES
    ('编辑需求规格', 'spec:write'),
    ('提交规格评审', 'spec:review'),
    ('发布需求规格', 'spec:publish'),
    ('回滚需求规格', 'spec:rollback'),
    ('删除需求规格', 'spec:delete')
) AS v(name, code)
WHERE NOT EXISTS (
    SELECT 1 FROM sf_permission p
    WHERE p.tenant_id = :tenant_id AND p.code = v.code AND p.deleted = 0
);

-- 3) Role -> permission grants (mirrors the role bridge in code).
INSERT INTO sf_role_permission (tenant_id, role_id, permission_id)
SELECT :tenant_id, r.id, p.id
FROM sf_role r
JOIN sf_permission p
  ON p.tenant_id = r.tenant_id AND p.deleted = 0
WHERE r.tenant_id = :tenant_id
  AND r.deleted = 0
  AND (
        (r.code = 'editor'   AND p.code = 'spec:write')
     OR (r.code = 'approver' AND p.code IN ('spec:review', 'spec:publish'))
     OR (r.code = 'admin'    AND p.code IN ('spec:write', 'spec:review', 'spec:publish',
                                            'spec:rollback', 'spec:delete'))
  )
ON CONFLICT (tenant_id, role_id, permission_id) DO NOTHING;

-- 4) Optional: assign one role to one user.
\if :{?user_id}
INSERT INTO sf_user_role (tenant_id, user_id, role_id)
SELECT :tenant_id, :user_id, r.id
FROM sf_role r
WHERE r.tenant_id = :tenant_id AND r.code = :'role_code' AND r.deleted = 0
ON CONFLICT (tenant_id, user_id, role_id) DO NOTHING;
\endif

COMMIT;

-- Verification: role -> permission counts for the tenant.
SELECT r.code, count(rp.permission_id) AS permissions
FROM sf_role r
LEFT JOIN sf_role_permission rp
  ON rp.tenant_id = r.tenant_id AND rp.role_id = r.id
WHERE r.tenant_id = :tenant_id AND r.deleted = 0
GROUP BY r.code
ORDER BY r.code;
