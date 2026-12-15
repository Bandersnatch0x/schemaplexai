package com.schemaplexai.spec.util;

import com.schemaplexai.spec.entity.SfSpec;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class SpecServerFieldsTest {

    private static final Long ID = 99L;
    private static final Long USER_ID = 7L;
    private static final String TENANT_ID = "999";
    private static final String TITLE = "T";

    @Test
    void clearForCreate_clearsAllServerControlledFields() {
        SfSpec spec = requestSpec();

        SpecServerFields.clearForCreate(spec);

        assertThat(spec.getId()).isNull();
        assertThat(spec.getTenantId()).isNull();
        assertThat(spec.getDeleted()).isNull();
        assertThat(spec.getCreatedAt()).isNull();
        assertThat(spec.getUpdatedAt()).isNull();
        assertThat(spec.getCreatedBy()).isNull();
        assertThat(spec.getUpdatedBy()).isNull();
        assertThat(spec.getTitle()).isEqualTo(TITLE);
    }

    @Test
    void clearForUpdate_keepsPathIdAndClearsServerControlledFields() {
        SfSpec spec = requestSpec();

        SpecServerFields.clearForUpdate(spec);

        assertThat(spec.getId()).isEqualTo(ID);
        assertThat(spec.getTenantId()).isNull();
        assertThat(spec.getDeleted()).isNull();
        assertThat(spec.getCreatedAt()).isNull();
        assertThat(spec.getUpdatedAt()).isNull();
        assertThat(spec.getCreatedBy()).isNull();
        assertThat(spec.getUpdatedBy()).isNull();
        assertThat(spec.getTitle()).isEqualTo(TITLE);
    }

    @Test
    void clearForCreate_nullEntity_isNoOp() {
        SpecServerFields.clearForCreate(null);
    }

    private static SfSpec requestSpec() {
        LocalDateTime old = LocalDateTime.of(2020, 1, 2, 3, 4);
        SfSpec spec = new SfSpec();
        spec.setId(ID);
        spec.setTenantId(TENANT_ID);
        spec.setDeleted(1);
        spec.setCreatedAt(old);
        spec.setUpdatedAt(old);
        spec.setCreatedBy(USER_ID);
        spec.setUpdatedBy(USER_ID);
        spec.setTitle(TITLE);
        return spec;
    }
}
