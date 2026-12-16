package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Amber Protocol 治理报告
 *
 * <p>对应 amber-protocol 2.1.0 {@code governance report --json} 的输出格式。
 * 顶层字段与 CLI 输出一一对应；未识别的字段（更高版本 CLI 新增字段）会被忽略。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AmberGovernanceReport {

    /**
     * 分析目标路径
     */
    private String target;

    /**
     * 报告生成时间 (ISO-8601)
     */
    private String generatedAt;

    /**
     * 产品价值循环说明
     */
    private String productValueLoop;

    /**
     * 总体裁决: ready | warn | block
     */
    private String decision;

    /**
     * 分项评分与总分 (0-100)
     */
    private AmberGovernanceScores scores;

    /**
     * 报告摘要计数
     */
    private AmberGovernanceSummary summary;

    /**
     * Readiness 检查结果 (decision / findings / sections)
     */
    private AmberGovernanceReadiness readiness;

    /**
     * 维护性检查原始结果
     */
    private Map<String, Object> maintenance;

    /**
     * 工作流有效性评估结果
     */
    private Map<String, Object> workflowEffectiveness;

    /**
     * 记忆提名渠道分布（无记录时为 null）
     */
    private Map<String, Object> memoryChannelMix;

    /**
     * 运行尝试指标汇总
     */
    private Map<String, Object> attemptMetrics;

    /**
     * 建议的下一步行动（结构化对象数组）
     */
    private List<AmberNextAction> nextActions;

    /**
     * 阻塞级错误
     */
    private List<String> errors;

    /**
     * 告警列表
     */
    private List<String> warnings;

    /**
     * CLI 渲染的纯文本报告
     */
    private String text;
}
