package com.schemaplexai.integration.amber.mapper;

import com.schemaplexai.integration.amber.entity.AmberExecutionLogRow;
import com.schemaplexai.integration.amber.entity.AmberExecutionRow;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * Amber 导出专用的只读 Mapper
 *
 * <p>integration 服务未注册 MyBatis-Plus 租户拦截器，因此每条查询都显式带上
 * {@code tenant_id = #{tenantId}}（Long，对应 BIGINT）与 {@code deleted = 0}。
 * 这里只做 SELECT，不提供任何写入能力。
 */
public interface AmberExecutionMapper {

    @Select("""
            SELECT id,
                   tenant_id AS "tenantId",
                   agent_id AS "agentId",
                   conversation_id AS "conversationId",
                   state,
                   token_budget_json AS "tokenBudgetJson",
                   completed_at AS "completedAt",
                   created_at AS "createdAt"
            FROM sf_agent_execution
            WHERE id = #{executionId}
              AND tenant_id = #{tenantId}
              AND deleted = 0
            """)
    AmberExecutionRow selectExecution(@Param("executionId") Long executionId,
                                      @Param("tenantId") Long tenantId);

    @Select("""
            SELECT id,
                   execution_id AS "executionId",
                   state,
                   message,
                   created_at AS "createdAt"
            FROM sf_agent_execution_log
            WHERE execution_id = #{executionId}
              AND tenant_id = #{tenantId}
              AND deleted = 0
            ORDER BY created_at, id
            """)
    List<AmberExecutionLogRow> selectExecutionLogs(@Param("executionId") Long executionId,
                                                   @Param("tenantId") Long tenantId);

    @Select("""
            SELECT snapshot_json
            FROM sf_agent_execution_snapshot
            WHERE execution_id = #{executionId}
              AND tenant_id = #{tenantId}
              AND deleted = 0
            ORDER BY id DESC
            LIMIT 1
            """)
    String selectLatestSnapshot(@Param("executionId") Long executionId,
                                @Param("tenantId") Long tenantId);
}