package com.schemaplexai.model.config;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.schemaplexai.common.context.TenantContextHolder;
import org.apache.ibatis.reflection.MetaObject;

import java.time.LocalDateTime;

/**
 * Fills the {@code FieldFill} columns declared on {@code BaseEntity}.
 * <p>
 * MyBatis-Plus always lists a {@code FieldFill} column in the generated
 * INSERT (and INSERT_UPDATE column in the generated UPDATE), binding the
 * entity value as-is. Without a handler those values are null, which violates
 * the PostgreSQL NOT NULL constraints on tenant_id / created_at / updated_at,
 * and prevents TenantLineInnerInterceptor from injecting tenant_id because
 * the INSERT column list already contains it.
 * <p>
 * Only fields annotated with the matching fill on the mapped entity receive a
 * value (strict fill): request-supplied non-null values are not overwritten
 * for insert, while {@code updatedAt} is always refreshed on update because a
 * selected entity carries its previous timestamp.
 */
public class BaseEntityMetaObjectHandler implements MetaObjectHandler {

    private static final String TENANT_ID_FIELD = "tenantId";
    private static final String CREATED_AT_FIELD = "createdAt";
    private static final String UPDATED_AT_FIELD = "updatedAt";
    private static final String DELETED_FIELD = "deleted";
    private static final int NOT_DELETED = 0;

    @Override
    public void insertFill(MetaObject metaObject) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId != null && !tenantId.isBlank()) {
            strictInsertFill(metaObject, TENANT_ID_FIELD, String.class, tenantId);
        }
        LocalDateTime now = LocalDateTime.now();
        strictInsertFill(metaObject, CREATED_AT_FIELD, LocalDateTime.class, now);
        strictInsertFill(metaObject, UPDATED_AT_FIELD, LocalDateTime.class, now);
        strictInsertFill(metaObject, DELETED_FIELD, Integer.class, NOT_DELETED);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        TableInfo tableInfo = findTableInfo(metaObject);
        if (tableInfo == null) {
            return;
        }
        boolean hasUpdateFill = tableInfo.getFieldList().stream()
                .anyMatch(field -> UPDATED_AT_FIELD.equals(field.getProperty()) && field.isWithUpdateFill());
        if (hasUpdateFill) {
            setFieldValByName(UPDATED_AT_FIELD, LocalDateTime.now(), metaObject);
        }
    }
}
