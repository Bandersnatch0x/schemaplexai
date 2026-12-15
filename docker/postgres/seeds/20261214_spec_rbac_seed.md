# Spec governance G2 — RBAC seed and deployment prerequisites

G2 (`d5a0408a` + authorization gap fixes) makes every `/spec/**` business
endpoint require an authenticated principal and enforces the `spec:*` matrix
with `@PreAuthorize`. Two deployment prerequisites must be satisfied **before**
the spec service is rolled out:

1. **`JWT_SECRET` must be set and at least 32 bytes long.** `GatewayAuthFilter`
   builds a HMAC key with `Keys.hmacShaKeyFor(jwtSecret.getBytes(UTF_8))`;
   HS256 requires ≥256 bits, otherwise the service fails at startup. The same
   secret must be used by the gateway/token issuer.
2. **RBAC data must exist for every tenant.** The repository previously had no
   seed (`git grep "INSERT INTO sf_role"` had no hits). Without it, every write
   returns 403 after the rollout.

## Order of operations

1. Run the spec migrations in the order given by
   `docker/postgres/migrations/README.md` (G1 → G3 → G4 audit table).
2. Run this seed once per tenant (and optionally per user):
   ```bash
   psql "$DB_URL" -v ON_ERROR_STOP=1 -v tenant_id=1 -v user_id=42 \
        -f docker/postgres/seeds/20261214_spec_rbac_seed.sql
   ```
   `user_id` is optional (roles/permissions only); `role_code` defaults to
   `editor` and accepts `editor` / `approver` / `admin`.
3. Verify the printed role → permission counts, then restart the spec service
   with `JWT_SECRET` set (≥32 bytes).

## Granted matrix

| Role (sf_role.code) | Authorities |
|---|---|
| `editor` | `spec:write` |
| `approver` | `spec:review`, `spec:publish` |
| `admin` | `spec:write`, `spec:review`, `spec:publish`, `spec:rollback`, `spec:delete` |

`SpecRoleAuthorityMapper` bridges these role codes; `sf_permission` codes that
look like authorities (`spec:*`) are passed through verbatim, so a tenant can
also grant the matrix purely through permissions.

## Behaviour notes

- `SpecRoleProvider` caches authorities per user for 60 s; a role revocation can
  take up to 60 s to apply.
- Tokens that already carry a `roles` claim bypass the RBAC lookup entirely.
- Business errors (403/409 from the service layer) return HTTP 200 with the
  real code in the `Result` body; authentication/authorization failures from the
  security chain return real HTTP 401/403 with a `Result` body.
- The seed never hardcodes a tenant or user id; it is idempotent and safe to
  re-run.
