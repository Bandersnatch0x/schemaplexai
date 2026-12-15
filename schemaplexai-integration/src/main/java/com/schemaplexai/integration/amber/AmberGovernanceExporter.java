package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schemaplexai.common.context.TenantContextHolder;
import com.schemaplexai.integration.amber.entity.AmberExecutionLogRow;
import com.schemaplexai.integration.amber.entity.AmberExecutionRow;
import com.schemaplexai.integration.amber.mapper.AmberExecutionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 导出 SchemaPlexAI Agent 执行记录为 Amber Protocol 治理格式
 *
 * <p>Amber Protocol 是一个仓库本地的治理层协议，专注于审批、审计和证据链。
 * 本导出器将 SchemaPlexAI 的执行记录转换为 Amber 可识别的元数据格式，
 * 以便使用 Amber CLI 进行治理分析。
 *
 * <p><b>重要</b>：这是单向导出，Amber 不控制执行，只做只读分析。
 * 导出器直接读取 integration 模块自己的只读 Mapper，不依赖 agent-engine 模块，
 * 所有查询都显式按当前租户（{@code tenant_id BIGINT}）与 {@code deleted = 0} 过滤。
 *
 * @see <a href="https://github.com/Bandersnatch0x/amber-protocol">Amber Protocol</a>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AmberGovernanceExporter {

    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final String ROUTE_NAME = "agent-execution";
    private static final String PLATFORM_NAME = "SchemaPlexAI";
    private static final String TENANT_ID_PATTERN = "[0-9]+";
    private static final String STATUS_IN_PROGRESS = "in_progress";
    private static final String STATUS_COMPLETE = "complete";
    private static final String STATUS_FAILED = "failed";
    private static final String STAGE_INIT = "init";

    private final AmberExecutionMapper executionMapper;
    private final AmberWorkspaceGuard workspaceGuard;
    private final ObjectMapper objectMapper;

    /**
     * 导出单次执行为 Amber session
     *
     * @param executionId SchemaPlexAI 执行 ID
     * @param targetDir   目标目录（必须位于 amber.workspace-root 内）
     * @return Amber session 目录
     * @throws IOException 写文件失败
     */
    public Path exportExecution(Long executionId, Path targetDir) throws IOException {
        long tenantId = currentTenantId();
        AmberExecutionRow execution = executionMapper.selectExecution(executionId, tenantId);
        if (execution == null) {
            throw new IllegalArgumentException("Execution not found: " + executionId);
        }

        Path sessionDir = workspaceGuard.resolveSessionDir(targetDir, executionId, execution.getConversationId());
        Files.createDirectories(sessionDir);
        sessionDir = workspaceGuard.assertWithinRoot(sessionDir);

        List<AmberExecutionLogRow> logRows = executionMapper.selectExecutionLogs(executionId, tenantId);

        exportManifest(execution, sessionDir);
        exportTimeline(logRows, sessionDir);
        exportEvidence(execution, logRows, tenantId, sessionDir);

        log.info("Exported execution {} to Amber session: {}", executionId, sessionDir);
        return sessionDir;
    }

    /**
     * 解析当前租户上下文，严格按 BIGINT 语义校验。
     *
     * <p>TenantContextHolder 保存的是 String；为空、非纯数字或超出 Long 范围时直接拒绝，
     * 避免把非法值带到 SQL 参数里。
     */
    static long currentTenantId() {
        String rawTenantId = TenantContextHolder.getTenantId();
        if (rawTenantId == null || rawTenantId.isBlank()) {
            throw new IllegalArgumentException("Missing tenant context");
        }
        String trimmed = rawTenantId.trim();
        if (!trimmed.matches(TENANT_ID_PATTERN)) {
            throw new IllegalArgumentException("Invalid tenant id: " + rawTenantId);
        }
        try {
            return Long.parseLong(trimmed);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Tenant id out of range: " + rawTenantId, e);
        }
    }

    private void exportManifest(AmberExecutionRow execution, Path sessionDir) throws IOException {
        AmberSessionManifest manifest = AmberSessionManifest.builder()
                .sessionId(sessionDir.getFileName().toString())
                .routeName(ROUTE_NAME)
                .goal("Agent execution " + execution.getId())
                .status(mapToAmberStatus(execution.getState()))
                .currentStage(mapToAmberStage(execution.getState()))
                .startedAt(formatTimestamp(execution.getCreatedAt()))
                .completedAt(formatTimestamp(execution.getCompletedAt()))
                .metadata(buildMetadata(execution))
                .build();

        Path manifestPath = sessionDir.resolve("manifest.json");
        Files.writeString(manifestPath, objectMapper.writerWithDefaultPrettyPrinter()
                .writeValueAsString(manifest));

        log.debug("Exported manifest for execution {} to {}", execution.getId(), manifestPath);
    }

    private void exportTimeline(List<AmberExecutionLogRow> logRows, Path sessionDir) throws IOException {
        List<String> lines = new ArrayList<>(logRows.size());
        for (AmberExecutionLogRow logRow : logRows) {
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("stepId", logRow.getId());
            metadata.put("state", logRow.getState());

            AmberTimelineEvent event = AmberTimelineEvent.builder()
                    .timestamp(formatTimestamp(logRow.getCreatedAt()))
                    .stage(mapToAmberStage(logRow.getState()))
                    .event(logRow.getState())
                    .description(logRow.getMessage())
                    .metadata(metadata)
                    .build();

            lines.add(objectMapper.writeValueAsString(event));
        }

        Files.write(sessionDir.resolve("timeline.jsonl"), lines);
        log.debug("Exported {} timeline events for {}", lines.size(), sessionDir);
    }

    private void exportEvidence(AmberExecutionRow execution, List<AmberExecutionLogRow> logRows,
                                long tenantId, Path sessionDir) throws IOException {
        Path evidenceDir = sessionDir.resolve("evidence");
        Files.createDirectories(evidenceDir);

        String latestSnapshot = executionMapper.selectLatestSnapshot(execution.getId(), tenantId);
        if (latestSnapshot != null) {
            Files.writeString(evidenceDir.resolve("final-output.json"), latestSnapshot);
        }

        Files.writeString(evidenceDir.resolve("summary.md"), buildExecutionSummary(execution, logRows.size()));
        log.debug("Exported evidence for execution {} to {}", execution.getId(), evidenceDir);
    }

    private String buildExecutionSummary(AmberExecutionRow execution, int stepCount) {
        return """
                # Execution Summary

                - **Execution ID**: %d
                - **Conversation ID**: %s
                - **State**: %s
                - **Started**: %s
                - **Completed**: %s
                - **Steps**: %d

                ## Notes

                This execution was exported read-only from SchemaPlexAI Agent Runtime
                for governance analysis by Amber Protocol. The execution itself was
                performed by SchemaPlexAI's autonomous agent engine.
                """.formatted(
                execution.getId(),
                execution.getConversationId(),
                execution.getState(),
                execution.getCreatedAt(),
                execution.getCompletedAt() != null ? execution.getCompletedAt() : "In progress",
                stepCount
        );
    }

    
    /**
     * 将 SchemaPlexAI 执行状态映射到 Amber 会话状态
     */
    private String mapToAmberStatus(String state) {
        if (state == null) {
            return STATUS_IN_PROGRESS;
        }
        return switch (state) {
            case "COMPLETED" -> STATUS_COMPLETE;
            case "FAILED", "TIMEOUT" -> STATUS_FAILED;
            default -> STATUS_IN_PROGRESS;
        };
    }

    /**
     * 将 SchemaPlexAI 执行状态映射到 Amber 阶段
     *
     * <p>Amber stages: init, plan, gate, implement, verify, review, approve, complete
     */
    private String mapToAmberStage(String state) {
        if (state == null) {
            return STAGE_INIT;
        }
        return switch (state) {
            case "QUEUED", "INITIALIZING" -> STAGE_INIT;
            case "READY", "THINKING" -> "plan";
            case "TOOL_CALLING", "OBSERVATION" -> "implement";
            case "GATE_BLOCKED" -> "gate";
            case "PAUSED" -> "review";
            case "COMPLETED" -> STATUS_COMPLETE;
            case "FAILED" -> STATUS_FAILED;
            default -> "unknown";
        };
    }

    private String formatTimestamp(LocalDateTime dateTime) {
        if (dateTime == null) {
            return null;
        }
        return dateTime.format(TIMESTAMP_FORMAT);
    }

    private Map<String, Object> buildMetadata(AmberExecutionRow execution) {
        return Map.of(
                "platform", PLATFORM_NAME,
                "version", "1.0",
                "executionId", execution.getId(),
                "agentId", execution.getAgentId(),
                "tenantId", execution.getTenantId(),
                "exportedAt", LocalDateTime.now().format(TIMESTAMP_FORMAT)
        );
    }
}