package com.schemaplexai.agent.engine.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SchemaValidatorTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldBeValidWhenAllTablesAndColumnsExist() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(Object[].class)))
                .thenReturn(1);

        SchemaValidator validator = new SchemaValidator(jdbcTemplate);

        assertThat(validator.validate()).isTrue();
        assertThat(validator.validateDetailed().errors()).isEmpty();
        // Second call is served from cache
        assertThat(validator.validate()).isTrue();
        verify(jdbcTemplate, org.mockito.Mockito.atMost(6))
                .queryForObject(anyString(), eq(Integer.class), any(Object[].class));
    }

    @Test
    void shouldReportMissingTablesAndColumns() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    String sql = invocation.getArgument(0);
                    Object[] raw = invocation.getArguments();
                    Object table = raw[2];
                    Object column = raw.length > 3 ? raw[3] : null;
                    if (sql.contains("information_schema.tables")) {
                        return "sf_approval_ticket".equals(table) ? 0 : 1;
                    }
                    return "last_event_seq".equals(column) ? null : 1;
                });

        SchemaValidator validator = new SchemaValidator(jdbcTemplate);
        var result = validator.validateDetailed();

        assertThat(result.isValid()).isFalse();
        assertThat(result.errors())
                .extracting(e -> e.errorCode())
                .containsExactly("TABLE_MISSING", "COLUMN_MISSING");
        assertThat(result.errors().get(0).message()).contains("sf_approval_ticket");
        assertThat(result.errors().get(1).message()).contains("last_event_seq");
    }

    @Test
    void shouldReportDatabaseErrorsFromTableAndColumnChecks() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    String sql = invocation.getArgument(0);
                    if (sql.contains("information_schema.tables")) {
                        throw new DataAccessResourceFailureException("db down");
                    }
                    throw new DataAccessResourceFailureException("column query failed");
                });

        SchemaValidator validator = new SchemaValidator(jdbcTemplate);
        var result = validator.validateDetailed();

        assertThat(result.isValid()).isFalse();
        assertThat(result.errors()).hasSize(6);
        assertThat(result.errors().stream().filter(e -> "DB_ERROR".equals(e.errorCode()))).hasSize(2);
        assertThat(result.errors().stream().filter(e -> "TABLE_MISSING".equals(e.errorCode()))).hasSize(4);
    }

    @Test
    void shouldSkipValidationWhenJdbcTemplateIsNull() {
        SchemaValidator validator = new SchemaValidator(null);

        assertThat(validator.validateDetailed().isValid()).isTrue();
        assertThat(validator.validateDetailed().errors()).isEmpty();
    }
}
