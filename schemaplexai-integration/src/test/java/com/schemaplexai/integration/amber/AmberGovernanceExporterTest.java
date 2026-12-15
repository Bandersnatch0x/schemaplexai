package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.schemaplexai.common.context.TenantContextHolder;
import com.schemaplexai.integration.amber.entity.AmberExecutionLogRow;
import com.schemaplexai.integration.amber.entity.AmberExecutionRow;
import com.schemaplexai.integration.amber.mapper.AmberExecutionMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link AmberGovernanceExporter} 单元测试
 */
class AmberGovernanceExporterTest {

    private static final long TENANT_ID = 42L;
    private static final String TENANT_ID_TEXT = "42";

    @Mock
    private AmberExecutionMapper executionMapper;

    private ObjectMapper objectMapper;
    private AmberWorkspaceGuard workspaceGuard;
    private AmberGovernanceExporter exporter;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        objectMapper = new ObjectMapper();
        workspaceGuard = new AmberWorkspaceGuard(tempDir.toString());
        exporter = new AmberGovernanceExporter(executionMapper, workspaceGuard, objectMapper);
        TenantContextHolder.setTenantId(TENANT_ID_TEXT);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void exportExecution_shouldCreateAmberSessionStructure() throws Exception {
        Long executionId = 1L;
        AmberExecutionRow execution = createExecution(executionId);
        List<AmberExecutionLogRow> logs = createLogs(executionId);

        when(executionMapper.selectExecution(executionId, TENANT_ID)).thenReturn(execution);
        when(executionMapper.selectExecutionLogs(executionId, TENANT_ID)).thenReturn(logs);
        when(executionMapper.selectLatestSnapshot(executionId, TENANT_ID)).thenReturn("{\"result\": \"success\"}");

        Path sessionDir = exporter.exportExecution(executionId, tempDir);

        assertThat(sessionDir).exists();
        assertThat(sessionDir.resolve("manifest.json")).exists();
        assertThat(sessionDir.resolve("timeline.jsonl")).exists();
        assertThat(sessionDir.resolve("evidence")).isDirectory();
        assertThat(sessionDir.resolve("evidence/summary.md")).exists();
        assertThat(sessionDir.resolve("evidence/final-output.json")).exists();

        AmberSessionManifest manifest = objectMapper.readValue(
                Files.readString(sessionDir.resolve("manifest.json")), AmberSessionManifest.class);
        assertThat(manifest.getSessionId()).isEqualTo("schemaplex-conv-" + executionId);
        assertThat(manifest.getRouteName()).isEqualTo("agent-execution");
        assertThat(manifest.getStatus()).isEqualTo("complete");
        assertThat(manifest.getGoal()).isEqualTo("Agent execution " + executionId);

        List<String> timelineLines = Files.readAllLines(sessionDir.resolve("timeline.jsonl"));
        assertThat(timelineLines).hasSize(logs.size());
        JsonNode firstEvent = objectMapper.readTree(timelineLines.get(0));
        assertThat(firstEvent.get("event").asText()).isEqualTo("INITIALIZING");
        assertThat(firstEvent.get("stage").asText()).isEqualTo("init");
        assertThat(firstEvent.get("description").asText()).isEqualTo("started");
    }

    @Test
    void exportExecution_shouldThrowException_whenExecutionNotFound() {
        Long executionId = 999L;
        when(executionMapper.selectExecution(executionId, TENANT_ID)).thenReturn(null);

        assertThrows(IllegalArgumentException.class, () -> exporter.exportExecution(executionId, tempDir));
    }

    @Test
    void exportExecution_shouldMapStatesCorrectly() throws Exception {
        Long executionId = 2L;
        AmberExecutionRow execution = createExecution(executionId);
        execution.setState("FAILED");

        when(executionMapper.selectExecution(executionId, TENANT_ID)).thenReturn(execution);
        when(executionMapper.selectExecutionLogs(executionId, TENANT_ID)).thenReturn(List.of());
        when(executionMapper.selectLatestSnapshot(executionId, TENANT_ID)).thenReturn(null);

        Path sessionDir = exporter.exportExecution(executionId, tempDir);

        AmberSessionManifest manifest = objectMapper.readValue(
                Files.readString(sessionDir.resolve("manifest.json")), AmberSessionManifest.class);
        assertThat(manifest.getStatus()).isEqualTo("failed");
        assertThat(manifest.getCurrentStage()).isEqualTo("failed");
        assertThat(sessionDir.resolve("timeline.jsonl")).exists();
        assertThat(sessionDir.resolve("evidence/final-output.json")).doesNotExist();
    }

    @Test
    void exportExecution_shouldIncludeMetadata() throws Exception {
        Long executionId = 3L;
        AmberExecutionRow execution = createExecution(executionId);
        execution.setAgentId(123L);

        when(executionMapper.selectExecution(executionId, TENANT_ID)).thenReturn(execution);
        when(executionMapper.selectExecutionLogs(executionId, TENANT_ID)).thenReturn(List.of());
        when(executionMapper.selectLatestSnapshot(executionId, TENANT_ID)).thenReturn(null);

        Path sessionDir = exporter.exportExecution(executionId, tempDir);

        AmberSessionManifest manifest = objectMapper.readValue(
                Files.readString(sessionDir.resolve("manifest.json")), AmberSessionManifest.class);
        assertThat(manifest.getMetadata()).containsEntry("platform", "SchemaPlexAI");
        assertThat(((Number) manifest.getMetadata().get("executionId")).longValue()).isEqualTo(executionId);
        assertThat(((Number) manifest.getMetadata().get("agentId")).longValue()).isEqualTo(123L);
        assertThat(((Number) manifest.getMetadata().get("tenantId")).longValue()).isEqualTo(TENANT_ID);
    }

    @Test
    void exportExecution_shouldRejectMissingTenantContext() {
        TenantContextHolder.clear();

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> exporter.exportExecution(1L, tempDir));

        assertThat(error).hasMessage("Missing tenant context");
        verifyNoInteractions(executionMapper);
    }

    @Test
    void exportExecution_shouldRejectNonNumericTenantContext() {
        TenantContextHolder.setTenantId("tenant-456");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> exporter.exportExecution(1L, tempDir));

        assertThat(error).hasMessageContaining("Invalid tenant id");
        verifyNoInteractions(executionMapper);
    }

    @Test
    void exportExecution_shouldTrimTenantContextBeforeParsing() throws Exception {
        Long executionId = 4L;
        TenantContextHolder.setTenantId(" " + TENANT_ID_TEXT + " ");

        when(executionMapper.selectExecution(executionId, TENANT_ID))
                .thenReturn(createExecution(executionId));
        when(executionMapper.selectExecutionLogs(executionId, TENANT_ID)).thenReturn(List.of());
        when(executionMapper.selectLatestSnapshot(executionId, TENANT_ID)).thenReturn(null);

        exporter.exportExecution(executionId, tempDir);

        verify(executionMapper).selectExecution(executionId, TENANT_ID);
    }

    @Test
    void exportExecution_shouldRejectTargetInsideWorkspaceEscape() {
        Long executionId = 5L;
        when(executionMapper.selectExecution(executionId, TENANT_ID))
                .thenReturn(createExecution(executionId));

        Path escapingTarget = tempDir.resolve(".." + java.io.File.separator + "outside");

        assertThrows(IllegalArgumentException.class,
                () -> exporter.exportExecution(executionId, escapingTarget));
    }

    private AmberExecutionRow createExecution(Long id) {
        AmberExecutionRow execution = new AmberExecutionRow();
        execution.setId(id);
        execution.setTenantId(TENANT_ID);
        execution.setAgentId(1L);
        execution.setConversationId("conv-" + id);
        execution.setState("COMPLETED");
        execution.setTokenBudgetJson("{\"maxInputTokens\": 32000}");
        execution.setCreatedAt(LocalDateTime.now().minusHours(1));
        execution.setCompletedAt(LocalDateTime.now());
        return execution;
    }

    private List<AmberExecutionLogRow> createLogs(Long executionId) {
        AmberExecutionLogRow started = new AmberExecutionLogRow();
        started.setId(1L);
        started.setExecutionId(executionId);
        started.setState("INITIALIZING");
        started.setMessage("started");
        started.setCreatedAt(LocalDateTime.now().minusMinutes(5));

        AmberExecutionLogRow thought = new AmberExecutionLogRow();
        thought.setId(2L);
        thought.setExecutionId(executionId);
        thought.setState("THINKING");
        thought.setMessage("planning");
        thought.setCreatedAt(LocalDateTime.now().minusMinutes(3));

        return List.of(started, thought);
    }
}