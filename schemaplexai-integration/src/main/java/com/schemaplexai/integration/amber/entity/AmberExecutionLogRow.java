package com.schemaplexai.integration.amber.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 只读执行日志投影（sf_agent_execution_log 的导出所需列）
 *
 * <p>每一行对应 Amber timeline.jsonl 中的一个事件。
 */
@Data
public class AmberExecutionLogRow {

    private Long id;

    private Long executionId;

    private String state;

    private String message;

    private LocalDateTime createdAt;
}