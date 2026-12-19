package com.schemaplexai.model.config;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.schemaplexai.common.context.TenantContextHolder;
import com.schemaplexai.model.entity.BaseEntity;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class BaseEntityMetaObjectHandlerTest {

    private static final String TENANT_ONE = "1";
    private static final String TENANT_TWO = "2";

    private final BaseEntityMetaObjectHandler handler = new BaseEntityMetaObjectHandler();

    @BeforeAll
    static void initTableInfo() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(configuration, "model-test");
        TableInfoHelper.initTableInfo(assistant, FillProbe.class);
        TableInfoHelper.initTableInfo(assistant, PlainProbe.class);
    }

    @AfterEach
    void cleanup() {
        TenantContextHolder.clear();
    }

    @Test
    void insertFill_fillsTenantTimestampsAndDeletedFromContext() {
        TenantContextHolder.setTenantId(TENANT_ONE);
        FillProbe probe = new FillProbe();
        MetaObject metaObject = SystemMetaObject.forObject(probe);

        handler.insertFill(metaObject);

        assertThat(probe.getTenantId()).isEqualTo(TENANT_ONE);
        assertThat(probe.getCreatedAt()).isNotNull();
        assertThat(probe.getUpdatedAt()).isNotNull();
        assertThat(probe.getDeleted()).isEqualTo(0);
    }

    @Test
    void insertFill_withoutTenantContext_leavesTenantNull() {
        FillProbe probe = new FillProbe();

        handler.insertFill(SystemMetaObject.forObject(probe));

        assertThat(probe.getTenantId()).isNull();
        assertThat(probe.getCreatedAt()).isNotNull();
        assertThat(probe.getUpdatedAt()).isNotNull();
        assertThat(probe.getDeleted()).isEqualTo(0);
    }

    @Test
    void insertFill_withBlankTenantContext_leavesTenantNull() {
        TenantContextHolder.setTenantId("   ");
        FillProbe probe = new FillProbe();

        handler.insertFill(SystemMetaObject.forObject(probe));

        assertThat(probe.getTenantId()).isNull();
        assertThat(probe.getCreatedAt()).isNotNull();
        assertThat(probe.getUpdatedAt()).isNotNull();
        assertThat(probe.getDeleted()).isEqualTo(0);
    }

    @Test
    void insertFill_keepsExistingValues() {
        TenantContextHolder.setTenantId(TENANT_ONE);
        LocalDateTime explicitCreated = LocalDateTime.of(2020, 1, 2, 3, 4);
        FillProbe probe = new FillProbe();
        probe.setTenantId(TENANT_TWO);
        probe.setCreatedAt(explicitCreated);
        probe.setDeleted(0);

        handler.insertFill(SystemMetaObject.forObject(probe));

        assertThat(probe.getTenantId()).isEqualTo(TENANT_TWO);
        assertThat(probe.getCreatedAt()).isEqualTo(explicitCreated);
    }

    @Test
    void updateFill_refreshesUpdatedAtEvenWhenPreviouslySet() {
        LocalDateTime oldUpdatedAt = LocalDateTime.of(2020, 1, 2, 3, 4);
        FillProbe probe = new FillProbe();
        probe.setUpdatedAt(oldUpdatedAt);

        handler.updateFill(SystemMetaObject.forObject(probe));

        assertThat(probe.getUpdatedAt()).isAfter(oldUpdatedAt);
    }

    @Test
    void updateFill_ignoresEntitiesWithoutAnnotatedUpdatedAt() {
        PlainProbe probe = new PlainProbe();
        Instant oldUpdatedAt = Instant.parse("2020-01-02T03:04:05Z");
        probe.setUpdatedAt(oldUpdatedAt);

        handler.updateFill(SystemMetaObject.forObject(probe));

        assertThat(probe.getUpdatedAt()).isEqualTo(oldUpdatedAt);
    }

    @Test
    void updateFill_ignoresObjectsWithoutTableInfo() {
        UnregisteredProbe probe = new UnregisteredProbe();
        Instant oldUpdatedAt = Instant.parse("2020-01-02T03:04:05Z");
        probe.setUpdatedAt(oldUpdatedAt);

        handler.updateFill(SystemMetaObject.forObject(probe));

        assertThat(probe.getUpdatedAt()).isEqualTo(oldUpdatedAt);
    }

    @TableName("sf_fill_probe")
    static class FillProbe extends BaseEntity {
    }

    static class UnregisteredProbe {
        private Instant updatedAt;

        public Instant getUpdatedAt() {
            return updatedAt;
        }

        public void setUpdatedAt(Instant updatedAt) {
            this.updatedAt = updatedAt;
        }
    }

    @TableName("sf_plain_probe")
    static class PlainProbe {
        private Instant updatedAt;

        public Instant getUpdatedAt() {
            return updatedAt;
        }

        public void setUpdatedAt(Instant updatedAt) {
            this.updatedAt = updatedAt;
        }
    }
}
