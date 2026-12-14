-- Spec governance G4 migration: change-audit table upgrade (review BL-1).
--
-- Databases created before the audit trail was introduced do not have
-- sf_spec_change. Every spec write then performs an audit insert inside the
-- same transaction and fails with "relation sf_spec_change does not exist",
-- rolling the business write back as well.
--
-- Idempotent: CREATE TABLE / CREATE INDEX use IF NOT EXISTS and the definition
-- mirrors docker/postgres/init/01-init-schema.sql.

CREATE TABLE IF NOT EXISTS sf_spec_change (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    spec_id         BIGINT NOT NULL,
    version_id      BIGINT,
    change_type     VARCHAR(16) NOT NULL, -- ADD / MODIFY / DELETE
    field_name      VARCHAR(64) NOT NULL, -- title / type / status / content / *(whole document)
    old_value       TEXT,
    new_value       TEXT,
    changed_by      BIGINT,
    changed_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         INT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_spec_change_spec ON sf_spec_change(spec_id);

-- Verification: the table must now resolve.
SELECT to_regclass('sf_spec_change') AS sf_spec_change_table;