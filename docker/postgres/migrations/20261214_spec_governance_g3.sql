-- Spec governance G3 migration: version-number uniqueness (review finding M2).
--
-- A spec may not contain two snapshots with the same version number. The
-- application turns a duplicate into a business CONFLICT, and this constraint
-- is the last line of defence for concurrent publishes.
--
-- Idempotent: the constraint is added only when it does not exist yet.
-- Duplicate rows are NOT deleted automatically: section 0 prints the offending
-- (spec_id, version) groups and the migration refuses to proceed until an
-- operator has resolved them.

-- 0) Pre-check (read-only). Resolve every returned row manually before
--    continuing; the ALTER below fails while duplicates remain.
SELECT spec_id, version, count(*) AS copies
FROM sf_spec_version
GROUP BY spec_id, version
HAVING count(*) > 1
ORDER BY spec_id, version;

-- 1) Unique constraint, added only if absent.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'uk_spec_version_spec_version'
          AND conrelid = to_regclass('sf_spec_version')
    ) THEN
        ALTER TABLE sf_spec_version
            ADD CONSTRAINT uk_spec_version_spec_version UNIQUE (spec_id, version);
    END IF;
END $$;

-- 2) Verification: the constraint must now exist.
SELECT conname, pg_get_constraintdef(oid) AS definition
FROM pg_constraint
WHERE conname = 'uk_spec_version_spec_version';