package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Amber doctor 检查结果
 *
 * <p>对应 amber-protocol 2.1.0 {@code doctor --json} 的结构化输出。
 * 当存在失败检查项时 CLI 退出码为 1，但这属于正常检查结果而非调用失败。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AmberDoctorResult {

    /**
     * 检查目标路径
     */
    private String target;

    /**
     * 目标分类信息 (type / evidence)
     */
    private Map<String, Object> classification;

    /**
     * 全部检查项（含通过、失败与跳过项）
     */
    private List<AmberDoctorCheck> checks;

    /**
     * 失败检查项明细（FAIL 项列表）
     */
    private List<String> errors;

    /**
     * 告警列表
     */
    private List<String> warnings;
}
