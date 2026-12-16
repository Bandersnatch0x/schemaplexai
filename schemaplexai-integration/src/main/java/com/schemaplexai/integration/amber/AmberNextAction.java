package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Amber 治理报告建议的下一步行动
 *
 * <p>对应 {@code governance report --json} 输出中 {@code nextActions[]} 的结构化对象。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AmberNextAction {

    private String id;

    /**
     * 优先级: high | medium | low
     */
    private String severity;

    private String why;

    /**
     * 修复命令
     */
    private String command;

    private String expectedOutcome;

    /**
     * 解除此项后可推进的检查域
     */
    private List<String> blocks;

    /**
     * 触发该行动的发现说明
     */
    private String finding;
}
