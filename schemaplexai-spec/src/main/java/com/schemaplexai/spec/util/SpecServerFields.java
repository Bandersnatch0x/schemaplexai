package com.schemaplexai.spec.util;

import com.schemaplexai.model.entity.BaseEntity;

/**
 * Clears server-controlled columns from request-bound entities before a write
 * (review MA-4). Without this, a client body can decide its own tenant, id,
 * logical-delete flag or creator stamp: MyBatis-Plus only auto-fills/injects a
 * value when the column is absent, so a supplied value wins.
 * <p>
 * The cleared fields are then produced by the server side: {@code id} by the
 * id generator, {@code tenantId} by the tenant-line interceptor,
 * {@code deleted} by the DDL default, and the audit columns by the service
 * layer (or left null when no fill handler exists).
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
        clearCommonForUpdate(entity);
    }

    /**
     * Before an UPDATE: the id is already the path id set by the server; drop
     * the remaining server-controlled fields so a body cannot rewrite them.
     */
    public static void clearForUpdate(BaseEntity entity) {
        if (entity == null) {
            return;
        }
        clearCommonForUpdate(entity);
    }

    private static void clearCommonForUpdate(BaseEntity entity) {
        entity.setTenantId(null);
        entity.setDeleted(null);
        entity.setCreatedBy(null);
        entity.setUpdatedBy(null);
    }
}