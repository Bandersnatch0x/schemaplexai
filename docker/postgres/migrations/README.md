# Spec governance migrations — operations notes

Run the spec migrations **before** rolling out the corresponding spec service.
Both files are idempotent; the pre-check queries are read-only and print the
rows that need a human decision.

## Order

1. `20261214_spec_governance_g1.sql` — status vocabulary, `version` column type,
   `BaseEntity` column parity.
2. `20261214_spec_governance_g3.sql` — `UNIQUE (spec_id, version)` on
   `sf_spec_version`.

## G1: status vocabulary

- Known legacy values are mapped to the lowercase vocabulary
  (draft / in_review / approved / published / archived / rejected).
- `REJECTED` maps to **rejected**, a terminal state: the spec can no longer be
  edited or reviewed, and is not publishable.
- `DEPRECATED` is part of the authoritative spec vocabulary but has **no
  application state** in this release. The pre-check prints those rows; decide
  manually whether to keep them, archive them, or map them. The migration does
  **not** auto-map DEPRECATED (or any unknown value).
- Review every unknown status value printed by the first query before the
  service rollout: an unmapped value behaves as a terminal, non-editable state.

## G3: duplicate versions

- The pre-check prints every `(spec_id, version)` group with more than one row.
- Duplicates are **not** deleted. Resolve them manually; the `ALTER TABLE ...
  ADD CONSTRAINT` step fails while any duplicate remains.
- After the constraint exists, the application turns duplicate version numbers
  into a business CONFLICT instead of overwriting.

## Deployment prerequisites

- `JWT_SECRET` must be set (≥ 32 bytes) for the spec service.
- RBAC data must exist per tenant — see
  `docker/postgres/seeds/20261214_spec_rbac_seed.md`.