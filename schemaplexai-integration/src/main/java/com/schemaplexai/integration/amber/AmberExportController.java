package com.schemaplexai.integration.amber;

import com.schemaplexai.common.constants.CommonConstants;
import com.schemaplexai.common.context.TenantContextHolder;
import com.schemaplexai.common.result.Result;
import com.schemaplexai.common.result.ResultCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * Amber 治理集成 API
 *
 * <p>提供 SchemaPlexAI 与 Amber Protocol 的集成接口：
 * <ul>
 *   <li>导出执行记录为 Amber 治理格式</li>
 *   <li>生成治理报告</li>
 *   <li>生成 handoff bundle</li>
 *   <li>运行审计检查</li>
 * </ul>
 *
 * <p><b>注意</b>：Amber 是外部治理工具，不控制 SchemaPlexAI 的执行。
 * 这些 API 仅用于导出元数据和生成报告。
 */
@Slf4j
@RestController
@RequestMapping("/governance/amber")
@RequiredArgsConstructor
@Tag(name = "Amber 治理集成", description = "Amber Protocol 治理层集成 API")
public class AmberExportController {

    private static final String WORKSPACE_ROOT_DESCRIPTION =
            "工作空间根目录（相对 amber.workspace-root 或位于其内的绝对路径；留空使用配置根目录）";
    private static final String EXPORT_SUCCESS_MESSAGE = "Execution exported successfully to Amber format";

    private final AmberGovernanceExporter exporter;
    private final AmberGovernanceService governanceService;
    private final AmberWorkspaceGuard workspaceGuard;

    /**
     * 导出执行记录为 Amber 治理格式
     */
    @PostMapping("/export/{executionId}")
    @Operation(summary = "导出执行记录", description = "将 SchemaPlexAI 执行记录导出为 Amber Protocol 治理格式")
    public Result<AmberExportResult> exportExecution(
            @Parameter(description = "执行 ID") @PathVariable Long executionId,
            @Parameter(description = WORKSPACE_ROOT_DESCRIPTION) @RequestParam(required = false) String workspaceRoot,
            @RequestHeader(value = CommonConstants.HEADER_TENANT_ID, required = false) String tenantIdHeader) {
        String previousTenantId = TenantContextHolder.getTenantId();
        try {
            bindTenantContext(tenantIdHeader);
            Path targetDir = workspaceGuard.resolveWorkspace(workspaceRoot);
            Path sessionDir = exporter.exportExecution(executionId, targetDir);

            AmberExportResult result = new AmberExportResult();
            result.setExecutionId(executionId);
            result.setSessionDir(sessionDir.toString());
            result.setWorkspaceRoot(targetDir.toString());
            result.setFileCount(countExportedFiles(sessionDir));
            result.setMessage(EXPORT_SUCCESS_MESSAGE);
            return Result.success(result);
        } catch (IllegalArgumentException e) {
            log.warn("Amber export rejected for execution {}: {}", executionId, e.getMessage());
            return Result.error(ResultCode.PARAM_ERROR.getCode(), e.getMessage());
        } catch (Exception e) {
            log.error("Failed to export execution {} to Amber format", executionId, e);
            return Result.error("Export failed: " + e.getMessage());
        } finally {
            restoreTenantContext(previousTenantId);
        }
    }

    /**
     * 生成治理报告
     */
    @GetMapping("/report")
    @Operation(summary = "生成治理报告", description = "调用 Amber CLI 生成治理报告 (readiness, risks, next actions)")
    public Result<AmberGovernanceReport> generateReport(
            @Parameter(description = WORKSPACE_ROOT_DESCRIPTION) @RequestParam(required = false) String workspaceRoot) {
        try {
            Path targetDir = workspaceGuard.resolveWorkspace(workspaceRoot);
            return Result.success(governanceService.generateReport(targetDir));
        } catch (IllegalArgumentException e) {
            log.warn("Amber report rejected: {}", e.getMessage());
            return Result.error(ResultCode.PARAM_ERROR.getCode(), e.getMessage());
        } catch (Exception e) {
            log.error("Failed to generate governance report", e);
            return Result.error("Report generation failed: " + e.getMessage());
        }
    }

    /**
     * 生成 handoff bundle
     */
    @PostMapping("/handoff-bundle")
    @Operation(summary = "生成 handoff bundle", description = "生成 Amber 移交包 (包含所有治理元数据的可移植归档)")
    public Result<String> generateHandoffBundle(
            @Parameter(description = WORKSPACE_ROOT_DESCRIPTION) @RequestParam(required = false) String workspaceRoot) {
        try {
            Path targetDir = workspaceGuard.resolveWorkspace(workspaceRoot);
            Path bundlePath = governanceService.generateHandoffBundle(targetDir);
            return Result.success(bundlePath.toString());
        } catch (IllegalArgumentException e) {
            log.warn("Amber handoff bundle rejected: {}", e.getMessage());
            return Result.error(ResultCode.PARAM_ERROR.getCode(), e.getMessage());
        } catch (Exception e) {
            log.error("Failed to generate handoff bundle", e);
            return Result.error("Bundle generation failed: " + e.getMessage());
        }
    }

    /**
     * 运行审计检查
     */
    @GetMapping("/audit")
    @Operation(summary = "运行审计", description = "调用 Amber audit 检查治理元数据完整性")
    public Result<String> runAudit(
            @Parameter(description = WORKSPACE_ROOT_DESCRIPTION) @RequestParam(required = false) String workspaceRoot) {
        try {
            Path targetDir = workspaceGuard.resolveWorkspace(workspaceRoot);
            return Result.success(governanceService.runAudit(targetDir));
        } catch (IllegalArgumentException e) {
            log.warn("Amber audit rejected: {}", e.getMessage());
            return Result.error(ResultCode.PARAM_ERROR.getCode(), e.getMessage());
        } catch (Exception e) {
            log.error("Failed to run audit", e);
            return Result.error("Audit failed: " + e.getMessage());
        }
    }

    /**
     * 运行 doctor 检查
     */
    @GetMapping("/doctor")
    @Operation(summary = "运行 doctor", description = "调用 Amber doctor 验证 Amber 安装和配置")
    public Result<String> runDoctor(
            @Parameter(description = WORKSPACE_ROOT_DESCRIPTION) @RequestParam(required = false) String workspaceRoot) {
        try {
            Path targetDir = workspaceGuard.resolveWorkspace(workspaceRoot);
            return Result.success(governanceService.runDoctor(targetDir));
        } catch (IllegalArgumentException e) {
            log.warn("Amber doctor rejected: {}", e.getMessage());
            return Result.error(ResultCode.PARAM_ERROR.getCode(), e.getMessage());
        } catch (Exception e) {
            log.error("Failed to run doctor", e);
            return Result.error("Doctor check failed: " + e.getMessage());
        }
    }

    /**
     * 从网关注入的 X-Tenant-Id 绑定租户上下文。
     *
     * <p>若上层已基于已验证身份写入租户上下文，则头部只允许与之相同，否则拒绝；
     * 网关必须剥离客户端自带的同名头再按 JWT 重新注入。
     */
    private void bindTenantContext(String tenantIdHeader) {
        if (tenantIdHeader == null || tenantIdHeader.isBlank()) {
            return;
        }
        String headerTenantId = tenantIdHeader.trim();
        String existingTenantId = TenantContextHolder.getTenantId();
        if (existingTenantId != null && !existingTenantId.isBlank()
                && !existingTenantId.equals(headerTenantId)) {
            throw new IllegalArgumentException("Tenant header does not match tenant context");
        }
        TenantContextHolder.setTenantId(headerTenantId);
    }

    private void restoreTenantContext(String previousTenantId) {
        if (previousTenantId == null) {
            TenantContextHolder.clear();
        } else {
            TenantContextHolder.setTenantId(previousTenantId);
        }
    }

    private int countExportedFiles(Path sessionDir) throws IOException {
        try (Stream<Path> files = Files.walk(sessionDir)) {
            return (int) files.filter(Files::isRegularFile).count();
        }
    }
}