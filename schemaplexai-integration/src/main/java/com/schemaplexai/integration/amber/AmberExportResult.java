package com.schemaplexai.integration.amber;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Amber 导出结果
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AmberExportResult {

    /**
     * SchemaPlexAI 执行 ID
     */
    private Long executionId;

    /**
     * Amber session 目录
     */
    private String sessionDir;

    /**
     * Workspace 根目录
     */
    private String workspaceRoot;

    /**
     * 导出的文件数量
     */
    private Integer fileCount;

    /**
     * 导出状态消息
     */
    private String message;
}
