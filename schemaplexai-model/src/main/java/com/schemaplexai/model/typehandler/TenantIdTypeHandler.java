package com.schemaplexai.model.typehandler;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Bridges {@code BaseEntity.tenantId} ({@code String}) and the database
 * {@code tenant_id} column (BIGINT in PostgreSQL).
 * <p>
 * Binding a raw String parameter to a BIGINT column fails on PostgreSQL with
 * {@code column "tenant_id" is of type bigint but expression is of type
 * character varying}. Numeric tenant ids are therefore bound as LONG; any
 * non-numeric value is left as a String so VARCHAR test tables keep working
 * and BIGINT columns still reject it at the database boundary.
 * <p>
 * Reads use {@link ResultSet#getString(String)}, which works for both BIGINT
 * and VARCHAR columns without changing the String entity type.
 */
public class TenantIdTypeHandler extends BaseTypeHandler<String> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType)
            throws SQLException {
        try {
            ps.setLong(i, Long.parseLong(parameter));
        } catch (NumberFormatException e) {
            ps.setString(i, parameter);
        }
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return rs.getString(columnName);
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return rs.getString(columnIndex);
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return cs.getString(columnIndex);
    }
}
