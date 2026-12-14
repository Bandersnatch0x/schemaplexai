-- Spec governance G1 migration (d8d10954 + f43de2a7 + type/DDL alignment).
--
-- Run BEFORE rolling out the spec service: the new edit guard only accepts the
-- lowercase vocabulary, so legacy rows must be migrated first.
-- Idempotent: safe to re-run.
--
-- Sections:
--   0) pre-checks (read-only, review the output before continuing)
--   1) status vocabulary mapping (known values only; unknown values untouched)
--   2) sf_spec_version.version column type alignment
--   3) BaseEntity column parity for sf_spec* tables
--
-- Unknown status values are intentionally NOT mapped; list them with the
-- section 0 queries and resolve them manually before the service rollout.
-- REJECTED maps to the terminal 'rejected' state (SpecStatus.REJECTED).
-- DEPRECATED (part of the authoritative spec vocabulary) has no application
-- state in this release and is reported by section 0 only; its semantics must
-- be decided by a human — it is never auto-mapped here.

-- 0) Pre-checks (read-only)
SELECT status, count(*) FROM sf_spec GROUP BY status ORDER BY 1;
-- DEPRECATED rows: decide manually (keep / map / archive), do NOT auto-map.
SELECT id, status FROM sf_spec WHERE upper(status) = 'DEPRECATED' ORDER BY id;
SELECT count(*) FROM sf_spec WHERE upper(status) = 'DEPRECATED';
-- version::text keeps these queries valid whether the column is INT already
-- or still VARCHAR on a legacy database.
SELECT id, spec_id, version FROM sf_spec_version WHERE version::text !~ '^[0-9]+$' LIMIT 50;
SELECT count(*) FROM sf_spec_version WHERE version::text !~ '^[0-9]+$';

-- 1) Status vocabulary (only maps known legacy values)
UPDATE sf_spec SET status = CASE upper(status)
    WHEN 'DRAFT'             THEN 'draft'
    WHEN 'ACTIVE'            THEN 'draft'
    WHEN 'IN_REVIEW'         THEN 'in_review'
    WHEN 'CHANGES_REQUESTED' THEN 'draft'
    WHEN 'APPROVED'          THEN 'approved'
    WHEN 'PUBLISHED'         THEN 'published'
    WHEN 'ARCHIVED'          THEN 'archived'
    WHEN 'REJECTED'          THEN 'rejected'
  END
WHERE upper(status) IN ('DRAFT','ACTIVE','IN_REVIEW','CHANGES_REQUESTED',
                        'APPROVED','PUBLISHED','ARCHIVED','REJECTED');

ALTER TABLE sf_spec ALTER COLUMN status SET DEFAULT 'draft';

-- 2) Version number type (no-op when the column is already INT).
--    Fails if non-numeric rows exist; resolve them from section 0 first.
ALTER TABLE sf_spec_version ALTER COLUMN version TYPE INT USING version::int;

-- 3) BaseEntity column parity
ALTER TABLE sf_spec_version  ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                             ADD COLUMN IF NOT EXISTS updated_by BIGINT;
ALTER TABLE sf_spec_review   ADD COLUMN IF NOT EXISTS created_by BIGINT,
                             ADD COLUMN IF NOT EXISTS updated_by BIGINT;
ALTER TABLE sf_spec_document ADD COLUMN IF NOT EXISTS created_by BIGINT,
                             ADD COLUMN IF NOT EXISTS updated_by BIGINT;
ALTER TABLE sf_spec_template ADD COLUMN IF NOT EXISTS created_by BIGINT,
                             ADD COLUMN IF NOT EXISTS updated_by BIGINT;
ALTER TABLE sf_spec_steering ADD COLUMN IF NOT EXISTS created_by BIGINT,
                             ADD COLUMN IF NOT EXISTS updated_by BIGINT;
