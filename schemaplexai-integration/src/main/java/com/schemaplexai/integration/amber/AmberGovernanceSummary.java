package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Amber 治理报告摘要计数
 *
 * <p>对应 {@code governance report --json} 输出中的 {@code summary} 对象。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AmberGovernanceSummary {

    private Integer features;
    private Integer featureEvidence;
    private Integer readinessFindings;
    private Integer staleDocs;
    private Integer maintenanceErrors;
}
