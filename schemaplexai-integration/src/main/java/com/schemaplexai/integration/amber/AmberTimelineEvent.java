package com.schemaplexai.integration.amber;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Amber Protocol 时间线事件
 *
 * <p>对应 Amber timeline.jsonl 中的单行事件。
 * 记录执行过程中的状态转换和关键步骤。
 *
 * @see <a href="https://github.com/Bandersnatch0x/amber-protocol/blob/master/schemas/timeline-event.schema.json">Timeline Event Schema</a>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AmberTimelineEvent {

    /**
     * 事件时间戳 (ISO 8601)
     */
    private String timestamp;

    /**
     * 事件所属阶段
     */
    private String stage;

    /**
     * 事件类型/名称
     */
    private String event;

    /**
     * 事件描述
     */
    private String description;

    /**
     * 扩展元数据 (如 token 使用量、执行时长等)
     */
    private Map<String, Object> metadata;
}
