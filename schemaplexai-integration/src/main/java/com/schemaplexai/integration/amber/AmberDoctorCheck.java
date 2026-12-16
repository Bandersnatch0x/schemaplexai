package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Amber doctor 单项检查结果
 *
 * <p>对应 {@code doctor --json} 输出中 {@code checks[]} 的元素。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AmberDoctorCheck {

    private String name;

    /**
     * 检查是否通过；{@code null} 表示 CLI 跳过该检查（如可选文件不存在）。
     */
    private Boolean passed;

    private String detail;

    /**
     * 修复建议命令（仅失败项可能提供）
     */
    private String remedy;
}
