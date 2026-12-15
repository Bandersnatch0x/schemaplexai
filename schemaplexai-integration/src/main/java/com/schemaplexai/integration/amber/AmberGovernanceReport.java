package com.schemaplexai.integration.amber;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Amber Protocol 治理报告
 *
 * <p>对应 `amber governance report --json` 的输出格式。
 * 包含 readiness 评分、风险清单、下一步行动和证据汇总。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AmberGovernanceReport {

    /**
     * Readiness 评分: low | medium | high
     */
    private String readinessScore;

    /**
     * 风险清单
     */
    private List<String> risks;

    /**
     * 建议的下一步行动
     */
    private List<String> nextActions;

    /**
     * 证据汇总 (如测试通过数、覆盖率等)
     */
    private Map<String, Object> evidence;

    /**
     * 元数据 (报告生成时间、Amber 版本等)
     */
    private Map<String, Object> metadata;
}
