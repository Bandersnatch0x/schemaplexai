package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schemaplexai.common.constants.CommonConstants;
import com.schemaplexai.common.context.TenantContextHolder;
import com.schemaplexai.integration.config.GatewayTrustFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link AmberExportController} 租户绑定与网关受信标记测试
 */
class AmberExportControllerTest {

    private static final String TRUST_TOKEN = "amber-test-trust-token";
    private static final String EXPORT_URL = "/governance/amber/export/1";

    @Mock
    private AmberGovernanceExporter exporter;

    @Mock
    private AmberGovernanceService governanceService;

    private MockMvc mockMvc;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        AmberExportController controller = new AmberExportController(
                exporter, governanceService, new AmberWorkspaceGuard(tempDir.toString()));
        mockMvc = mockMvcWithTrustedToken(controller, TRUST_TOKEN);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    private MockMvc mockMvcWithTrustedToken(AmberExportController controller, String trustedToken) {
        GatewayTrustFilter filter = new GatewayTrustFilter(trustedToken, new ObjectMapper());
        return MockMvcBuilders.standaloneSetup(controller).addFilters(filter).build();
    }

    @Test
    void exportExecution_shouldRejectTenantHeaderWithoutTrustMarker() throws Exception {
        mockMvc.perform(post(EXPORT_URL)
                        .header(CommonConstants.HEADER_TENANT_ID, "8"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        verifyNoInteractions(exporter);
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void exportExecution_shouldRejectTenantHeaderWithWrongTrustMarker() throws Exception {
        mockMvc.perform(post(EXPORT_URL)
                        .header(CommonConstants.HEADER_TENANT_ID, "8")
                        .header(CommonConstants.HEADER_GATEWAY_TRUST_TOKEN, "wrong-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        verifyNoInteractions(exporter);
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void exportExecution_shouldDenyWhenTrustTokenIsNotConfigured() throws Exception {
        AmberExportController controller = new AmberExportController(
                exporter, governanceService, new AmberWorkspaceGuard(tempDir.toString()));
        MockMvc unconfiguredMvc = mockMvcWithTrustedToken(controller, "");

        unconfiguredMvc.perform(post(EXPORT_URL)
                        .header(CommonConstants.HEADER_TENANT_ID, "8")
                        .header(CommonConstants.HEADER_GATEWAY_TRUST_TOKEN, "any-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        verifyNoInteractions(exporter);
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void exportExecution_shouldRejectTenantHeaderConflictingWithContext() throws Exception {
        TenantContextHolder.setTenantId("7");

        mockMvc.perform(post(EXPORT_URL)
                        .header(CommonConstants.HEADER_TENANT_ID, "8")
                        .header(CommonConstants.HEADER_GATEWAY_TRUST_TOKEN, TRUST_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        verifyNoInteractions(exporter);
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void exportExecution_shouldBindTenantFromTrustedHeaderAndClearContext() throws Exception {
        Path sessionDir = tempDir.resolve(".amber/sessions/schemaplex-conv-1");
        Files.createDirectories(sessionDir);
        Files.writeString(sessionDir.resolve("manifest.json"), "{}");
        AtomicReference<String> tenantSeenByExporter = new AtomicReference<>();
        when(exporter.exportExecution(eq(1L), eq(tempDir.toAbsolutePath().normalize())))
                .thenAnswer(invocation -> {
                    tenantSeenByExporter.set(TenantContextHolder.getTenantId());
                    return sessionDir;
                });

        mockMvc.perform(post(EXPORT_URL)
                        .header(CommonConstants.HEADER_TENANT_ID, " 7 ")
                        .header(CommonConstants.HEADER_GATEWAY_TRUST_TOKEN, TRUST_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.fileCount").value(1));

        assertThat(tenantSeenByExporter.get()).isEqualTo("7");
        verify(exporter).exportExecution(eq(1L), eq(tempDir.toAbsolutePath().normalize()));
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void exportExecution_shouldPassThroughWithoutTenantHeader() throws Exception {
        Path sessionDir = tempDir.resolve(".amber/sessions/schemaplex-conv-2");
        Files.createDirectories(sessionDir);
        Files.writeString(sessionDir.resolve("manifest.json"), "{}");
        when(exporter.exportExecution(eq(1L), eq(tempDir.toAbsolutePath().normalize())))
                .thenReturn(sessionDir);

        mockMvc.perform(post(EXPORT_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void generateReport_shouldReturnStructuredReportFromAmberCli210() throws Exception {
        Path target = tempDir.toAbsolutePath().normalize();
        AmberNextAction action = new AmberNextAction(
                "lifecycle-verify", "medium", "why", "command", "outcome",
                List.of("product-loop", "next-command"), "finding");
        AmberGovernanceReport report = new AmberGovernanceReport(
                target.toString(), "2026-12-16T00:00:00Z", "loop", "warn",
                new AmberGovernanceScores(68, 100, 80, 90, 100, 86),
                new AmberGovernanceSummary(0, 0, 5, 0, 0),
                new AmberGovernanceReadiness("warn", List.of(), Map.of()),
                Map.of(), Map.of(), null, Map.of(),
                List.of(action), List.of(), List.of("warning-1"), "text");
        when(governanceService.generateReport(target)).thenReturn(report);

        mockMvc.perform(get("/governance/amber/report"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.decision").value("warn"))
                .andExpect(jsonPath("$.data.scores.overall").value(86))
                .andExpect(jsonPath("$.data.nextActions[0].id").value("lifecycle-verify"))
                .andExpect(jsonPath("$.data.nextActions[0].blocks[0]").value("product-loop"));
    }

    @Test
    void generateReport_shouldReturnErrorWhenCliInvocationFails() throws Exception {
        Path target = tempDir.toAbsolutePath().normalize();
        when(governanceService.generateReport(target))
                .thenThrow(new IOException("Amber CLI exited with code 1: boom"));

        mockMvc.perform(get("/governance/amber/report"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("Report generation failed")));
    }

    @Test
    void generateHandoffBundle_shouldReturnBundlePathAndWarnings() throws Exception {
        Path target = tempDir.toAbsolutePath().normalize();
        AmberHandoffBundleResult result = new AmberHandoffBundleResult(
                tempDir.resolve(".amber/handoff/latest").toString(),
                List.of("session-handoff.md is missing."));
        when(governanceService.generateHandoffBundle(target)).thenReturn(result);

        mockMvc.perform(post("/governance/amber/handoff-bundle"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.bundlePath").value(result.getBundlePath()))
                .andExpect(jsonPath("$.data.warnings[0]").value("session-handoff.md is missing."));
    }

    @Test
    void runDoctor_shouldReturnStructuredChecksAndFailures() throws Exception {
        Path target = tempDir.toAbsolutePath().normalize();
        AmberDoctorCheck failedCheck = new AmberDoctorCheck(
                "Required harness files", false, "20 missing", "amber init --target .");
        AmberDoctorCheck passedCheck = new AmberDoctorCheck(
                "Artifact protocol version", true, "all match 2.1.0", null);
        AmberDoctorResult result = new AmberDoctorResult(
                target.toString(), Map.of("type", "unharnessed-target-repo"),
                List.of(failedCheck, passedCheck),
                List.of("Missing required file: AGENTS.md"), List.of());
        when(governanceService.runDoctor(target)).thenReturn(result);

        mockMvc.perform(get("/governance/amber/doctor"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.classification.type").value("unharnessed-target-repo"))
                .andExpect(jsonPath("$.data.checks[0].name").value("Required harness files"))
                .andExpect(jsonPath("$.data.checks[0].passed").value(false))
                .andExpect(jsonPath("$.data.checks[0].remedy").value("amber init --target ."))
                .andExpect(jsonPath("$.data.checks[1].passed").value(true))
                .andExpect(jsonPath("$.data.errors[0]").value("Missing required file: AGENTS.md"));
    }
}
