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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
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
}
