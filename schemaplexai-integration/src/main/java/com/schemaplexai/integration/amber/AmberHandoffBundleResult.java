package com.schemaplexai.integration.amber;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Amber handoff bundle 生成结果
 *
 * <p>当 CLI 已写出 bundle 但检查项未通过（例如缺少 session-handoff.md）时，
 * bundle 仍视为生成成功，未通过的检查项作为 {@code warnings} 返回。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AmberHandoffBundleResult {

    /**
     * CLI 输出的 bundle 目录路径（已校验位于 amber.workspace-root 内）
     */
    private String bundlePath;

    /**
     * CLI 报告但未阻止 bundle 写出的告警/检查失败项
     */
    private List<String> warnings;
}
