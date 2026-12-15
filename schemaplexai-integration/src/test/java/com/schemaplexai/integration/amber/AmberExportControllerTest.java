package com.schemaplexai.integration.amber;

import com.schemaplexai.common.context.TenantContextHolder;
import com.schemaplexai.common.result.Result;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link AmberExportController} 租户上下文绑定测试
 */
class AmberExportControllerTest {

    @Mock
    private AmberGovernanceExporter exporter;

    @Mock
    private AmberGovernanceService governanceService;

    private AmberExportController controller;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        controller = new AmberExportController(exporter, governanceService, new AmberWorkspaceGuard(tempDir.toString()));
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void exportExecution_shouldRejectTenantHeaderConflictingWithContext() {
        TenantContextHolder.setTenantId("7");

        Result<AmberExportResult> result = controller.exportExecution(1L, null, "8");

        assertThat(result.isSuccess()).isFalse();
        assertThat(result.getCode()).isEqualTo(400);
        assertThat(result.getMessage()).contains("does not match");
        verifyNoInteractions(exporter);
    }

    @Test
    void exportExecution_shouldBindTenantHeaderAndClearContext() throws Exception {
        Path sessionDir = tempDir.resolve(".amber/sessions/schemaplex-conv-1");
        Files.createDirectories(sessionDir);
        Files.writeString(sessionDir.resolve("manifest.json"), "{}");
        when(exporter.exportExecution(eq(1L), eq(tempDir.toAbsolutePath().normalize()))).thenReturn(sessionDir);

        Result<AmberExportResult> result = controller.exportExecution(1L, null, " 7 ");

        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getData().getFileCount()).isEqualTo(1);
        verify(exporter).exportExecution(eq(1L), eq(tempDir.toAbsolutePath().normalize()));
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }
}