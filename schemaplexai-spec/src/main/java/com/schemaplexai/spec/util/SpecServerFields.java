package com.schemaplexai.spec.util;

import com.schemaplexai.model.entity.BaseEntity;

/**
 * Clears server-controlled columns from request-bound entities before a write
 * (review MA-4). Without this, a client body can decide its own tenant, id,
 * logical-delete flag or audit stamps: MyBatis-Plus only auto-fills a value
 * when the column is null/absent, so a supplied value wins.
 * <p>
 * The cleared fields are then produced by the server side: {@code id} by the
 * id generator, {@code tenantId} (from the current tenant context),
 * {@code createdAt}, {@code updatedAt} and {@code deleted} by
 * {@code BaseEntityMetaObjectHandler}, and the user audit columns
 * {@code createdBy}/{@code updatedBy} stay null (or are refreshed by the
 * service layer).
 */
public final class SpecServerFields {

    private SpecServerFields() {
    }

    /**
     * Before an INSERT: drop every server-controlled field, including the id
     * so the id generator assigns it.
     */
    public static void clearForCreate(BaseEntity entity) {
        if (entity == null) {
            return;
        }
        entity.setId(null);
        clearCommonServerFields(entity);
    }

    /**
     * Before an UPDATE: the id is already the path id set by the server; drop
     * the remaining server-controlled fields so a body cannot rewrite them.
     * {@code updatedAt} is refilled by the server-side fill handler.
     */
    public static void clearForUpdate(BaseEntity entity) {
        if (entity == null) {
            return;
        }
        clearCommonServerFields(entity);
    }

    private static void clearCommonServerFields(BaseEntity entity) {
        entity.setTenantId(null);
        entity.setDeleted(null);
        entity.setCreatedAt(null);
        entity.setUpdatedAt(null);
        entity.setCreatedBy(null);
        entity.setUpdatedBy(null);
    }
}