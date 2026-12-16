package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Amber 治理报告分项评分
 *
 * <p>对应 {@code governance report --json} 输出中的 {@code scores} 对象。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AmberGovernanceScores {

    private Integer governance;
    private Integer evidence;
    private Integer continuity;
    private Integer safety;
    private Integer maintenance;
    private Integer overall;
}
