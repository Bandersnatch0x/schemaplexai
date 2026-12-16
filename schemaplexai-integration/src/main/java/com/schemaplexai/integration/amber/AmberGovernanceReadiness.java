package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Amber 治理 Readiness 检查结果
 *
 * <p>对应 {@code governance report --json} 输出中的 {@code readiness} 对象。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AmberGovernanceReadiness {

    /**
     * Readiness 裁决: ready | warn | block
     */
    private String decision;

    /**
     * Readiness 发现项列表
     */
    private List<AmberGovernanceFinding> findings;

    /**
     * 各检查域原始结果（policy / docs / routes / workflowPacks / security / evidence / glx）
     */
    private Map<String, Object> sections;
}
