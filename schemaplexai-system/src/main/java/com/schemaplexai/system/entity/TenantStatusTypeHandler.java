package com.schemaplexai.system.entity;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;

/**
 * Bridges {@code SfTenant.status} ({@code Integer}) and the database
 * {@code sf_tenant.status} column (VARCHAR holding {@code ACTIVE} /
 * {@code DISABLED} or legacy numeric {@code 1} / {@code 0} values).
 */
public class TenantStatusTypeHandler extends BaseTypeHandler<Integer> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, Integer parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setString(i, parameter == 0 ? "DISABLED" : "ACTIVE");
    }

    @Override
    public Integer getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parse(rs.getString(columnName));
    }

    @Override
    public Integer getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parse(rs.getString(columnIndex));
    }

    @Override
    public Integer getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parse(cs.getString(columnIndex));
    }

    static Integer parse(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return null;
        }
        return switch (normalized) {
            case "ACTIVE", "ENABLED", "1" -> 1;
            case "DISABLED", "INACTIVE", "0" -> 0;
            default -> null;
        };
    }
}
