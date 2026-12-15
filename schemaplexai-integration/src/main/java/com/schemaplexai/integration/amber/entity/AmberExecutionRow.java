package com.schemaplexai.integration.amber.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 只读执行记录投影（sf_agent_execution 的导出所需列）
 *
 * <p>仅用于 Amber 导出的只读查询，不承载任何写操作。
 */
@Data
public class AmberExecutionRow {

    private Long id;

    private Long tenantId;

    private Long agentId;

    private String conversationId;

    private String state;

    private String tokenBudgetJson;

    private LocalDateTime completedAt;

    private LocalDateTime createdAt;
}