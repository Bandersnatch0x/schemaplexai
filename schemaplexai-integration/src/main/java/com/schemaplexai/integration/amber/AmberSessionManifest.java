package com.schemaplexai.integration.amber;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Amber Protocol 会话清单
 *
 * <p>对应 Amber session manifest.json 格式。
 * 包含会话的基本元数据、路由、状态和阶段信息。
 *
 * @see <a href="https://github.com/Bandersnatch0x/amber-protocol/blob/master/schemas/session-manifest.schema.json">Session Manifest Schema</a>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AmberSessionManifest {

    /**
     * 唯一会话 ID
     */
    private String sessionId;

    /**
     * 路由名称 (如 feature-standard, bugfix-quick, agent-execution)
     */
    private String routeName;

    /**
     * 会话目标描述
     */
    private String goal;

    /**
     * 会话状态: complete | in_progress | failed | blocked
     */
    private String status;

    /**
     * 当前阶段: init | plan | gate | implement | verify | review | approve | complete | failed
     */
    private String currentStage;

    /**
     * 开始时间 (ISO 8601)
     */
    private String startedAt;

    /**
     * 完成时间 (ISO 8601)
     */
    private String completedAt;

    /**
     * 扩展元数据
     */
    private Map<String, Object> metadata;
}
