package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Amber 治理 Readiness 发现项
 *
 * <p>对应 {@code governance report --json} 输出中 {@code readiness.findings[]} 的元素。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AmberGovernanceFinding {

    /**
     * 严重级别: error | warning
     */
    private String severity;

    /**
     * 发现项规则 ID
     */
    private String id;

    /**
     * 可读说明
     */
    private String message;

    /**
     * 关联文件（可选）
     */
    private String file;
}
