package com.schemaplexai.model.typehandler;

import org.apache.ibatis.type.JdbcType;
import org.junit.jupiter.api.Test;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantIdTypeHandlerTest {

    private static final String TENANT_COLUMN = "tenant_id";
    private static final int PARAM_INDEX = 1;

    private final TenantIdTypeHandler handler = new TenantIdTypeHandler();

    @Test
    void setNonNullParameter_bindsNumericTenantAsLong() throws Exception {
        PreparedStatement ps = mock(PreparedStatement.class);

        handler.setNonNullParameter(ps, PARAM_INDEX, "1", JdbcType.BIGINT);

        verify(ps).setLong(PARAM_INDEX, 1L);
        verify(ps, never()).setString(anyInt(), anyString());
    }

    @Test
    void setNonNullParameter_keepsNonNumericTenantAsString() throws Exception {
        PreparedStatement ps = mock(PreparedStatement.class);

        handler.setNonNullParameter(ps, PARAM_INDEX, "tenant-001", JdbcType.VARCHAR);

        verify(ps).setString(PARAM_INDEX, "tenant-001");
        verify(ps, never()).setLong(anyInt(), anyLong());
    }

    @Test
    void getNullableResult_readsTenantIdAsString() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString(TENANT_COLUMN)).thenReturn("42");
        when(rs.getString(PARAM_INDEX)).thenReturn("tenant-001");

        assertThat(handler.getNullableResult(rs, TENANT_COLUMN)).isEqualTo("42");
        assertThat(handler.getNullableResult(rs, PARAM_INDEX)).isEqualTo("tenant-001");
    }

    @Test
    void getNullableResult_readsCallableStatementAsString() throws Exception {
        CallableStatement cs = mock(CallableStatement.class);
        when(cs.getString(PARAM_INDEX)).thenReturn("7");

        assertThat(handler.getNullableResult(cs, PARAM_INDEX)).isEqualTo("7");
    }
}
