package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Amber CLI 调用服务
 *
 * <p>通过进程调用外部 Amber CLI 进行治理分析。
 * Amber CLI 是只读分析工具，不会修改 SchemaPlexAI 的执行状态。
 *
 * <p><b>边界</b>：所有 {@code workspaceRoot} 参数先经 {@link AmberWorkspaceGuard}
 * 校验，只允许落在 {@code amber.workspace-root} 之内，禁止对任意文件系统路径执行分析。
 *
 * <p><b>退出码语义</b>（amber-protocol 2.1.0）：
 * <ul>
 *   <li>{@code governance report}：正常返回 0；退出码 1 且输出可解析为结构化报告时仍返回报告。</li>
 *   <li>{@code handoff bundle}：检查项未通过时退出码 1，但 bundle 已写出；只要输出含 bundle 路径即视为成功，
 *       未通过的检查项作为 warning 附带返回。</li>
 *   <li>{@code doctor}：检查项失败时退出码 1，属于正常检查结果；有结构化输出即返回检查结果。</li>
 *   <li>{@code audit}：非零退出码视为调用失败。</li>
 * </ul>
 * 进程启动失败、超时、退出码大于 1、无输出或输出无法识别为对应结构化结果时，均视为调用失败。
 *
 * <p><b>前置条件</b>：
 * <ul>
 *   <li>Node.js 20+ 已安装</li>
 *   <li>Amber Protocol 已克隆并安装 (npm install)</li>
 *   <li>环境变量 AMBER_CLI_PATH 指向 amber.js 路径，或 amber.js 在 PATH 中</li>
 * </ul>
 *
 * @see <a href="https://github.com/Bandersnatch0x/amber-protocol">Amber Protocol</a>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AmberGovernanceService {

    private static final String TARGET_FLAG = "--target";
    private static final List<String> BUNDLE_PATH_PREFIXES = List.of(
            "Handoff bundle written: ",
            "Handoff bundle created: ");
    private static final Pattern ANSI_ESCAPE = Pattern.compile("\u001B\\[[;\\d]*m");
    private static final String LIST_ITEM_PREFIX = "  - ";
    private static final long REPORT_TIMEOUT_SECONDS = 60;
    private static final long CHECK_TIMEOUT_SECONDS = 30;
    private static final int EXIT_SUCCESS = 0;
    private static final int EXIT_FINDINGS = 1;

    private final ObjectMapper objectMapper;
    private final AmberWorkspaceGuard workspaceGuard;
    private final AmberCliRunner cliRunner;

    /**
     * 生成治理报告
     *
     * @param workspaceRoot 工作空间根目录 (包含 .amber/)
     * @return 治理报告（与 amber-protocol 2.1.0 `governance report --json` 输出对齐）
     * @throws IOException          CLI 调用失败或输出无法解析
     * @throws InterruptedException CLI 超时
     */
    public AmberGovernanceReport generateReport(Path workspaceRoot) throws IOException, InterruptedException {
        Path target = workspaceGuard.assertWithinRoot(workspaceRoot);
        AmberCliRunner.CliResult result = cliRunner.run(REPORT_TIMEOUT_SECONDS, "governance", "report",
                TARGET_FLAG, target.toString(), "--json");
        return parseReport(result);
    }

    /**
     * 生成 handoff bundle
     *
     * <p>CLI 在检查项未通过（如缺少 session-handoff.md）时仍会写出 bundle 并返回退出码 1；
     * 此时视为生成成功，未通过的检查项放入 {@code warnings}。
     *
     * @param workspaceRoot 工作空间根目录
     * @return bundle 路径与告警
     * @throws IOException          CLI 调用失败或无法解析 bundle 路径
     * @throws InterruptedException CLI 超时
     */
    public AmberHandoffBundleResult generateHandoffBundle(Path workspaceRoot) throws IOException, InterruptedException {
        Path target = workspaceGuard.assertWithinRoot(workspaceRoot);
        AmberCliRunner.CliResult result = cliRunner.run(REPORT_TIMEOUT_SECONDS, "handoff", "bundle",
                TARGET_FLAG, target.toString());
        return parseHandoffBundle(result);
    }

    /**
     * 运行 audit
     *
     * @param workspaceRoot 工作空间根目录
     * @return audit 结果文本
     * @throws IOException          CLI 调用失败
     * @throws InterruptedException CLI 超时
     */
    public String runAudit(Path workspaceRoot) throws IOException, InterruptedException {
        Path target = workspaceGuard.assertWithinRoot(workspaceRoot);
        AmberCliRunner.CliResult result = cliRunner.run(CHECK_TIMEOUT_SECONDS, "audit",
                TARGET_FLAG, target.toString(), "--summary");
        if (result.exitCode() != EXIT_SUCCESS) {
            throw cliFailure(result.exitCode(), result.output());
        }
        return result.output();
    }

    /**
     * 运行 doctor 检查
     *
     * <p>CLI 在检查项失败时退出码为 1，但会输出结构化检查结果；该结果正常返回，
     * 只有进程崩溃、无输出或输出无法解析时才视为调用失败。
     *
     * @param workspaceRoot 工作空间根目录
     * @return doctor 检查结果（checks + FAIL 项列表 errors + warnings）
     * @throws IOException          CLI 调用失败或输出无法解析
     * @throws InterruptedException CLI 超时
     */
    public AmberDoctorResult runDoctor(Path workspaceRoot) throws IOException, InterruptedException {
        Path target = workspaceGuard.assertWithinRoot(workspaceRoot);
        AmberCliRunner.CliResult result = cliRunner.run(CHECK_TIMEOUT_SECONDS, "doctor",
                TARGET_FLAG, target.toString(), "--json");
        return parseDoctor(result);
    }

    AmberGovernanceReport parseReport(AmberCliRunner.CliResult result) throws IOException {
        String output = stripAnsi(result.output()).trim();
        if (!isAllowedResultExitCode(result.exitCode())) {
            throw cliFailure(result.exitCode(), output);
        }
        AmberGovernanceReport report;
        try {
            report = objectMapper.readValue(output, AmberGovernanceReport.class);
        } catch (JsonProcessingException e) {
            if (result.exitCode() != EXIT_SUCCESS) {
                throw cliFailure(result.exitCode(), output);
            }
            throw new IOException("Failed to parse Amber governance report JSON: " + e.getMessage(), e);
        }
        if (!isGovernanceReport(report)) {
            if (result.exitCode() != EXIT_SUCCESS) {
                throw cliFailure(result.exitCode(), output);
            }
            throw new IOException("Unexpected Amber governance report output: " + output);
        }
        return report;
    }

    AmberHandoffBundleResult parseHandoffBundle(AmberCliRunner.CliResult result) throws IOException {
        String output = stripAnsi(result.output());
        if (!isAllowedResultExitCode(result.exitCode())) {
            throw cliFailure(result.exitCode(), output);
        }
        String pathText = extractBundlePath(output);
        if (pathText == null) {
            if (result.exitCode() != EXIT_SUCCESS) {
                throw cliFailure(result.exitCode(), output);
            }
            throw new IOException("Failed to parse bundle path from output: " + output);
        }
        Path bundlePath;
        try {
            bundlePath = workspaceGuard.assertWithinRoot(Path.of(pathText));
        } catch (InvalidPathException e) {
            throw new IOException("Failed to parse bundle path from output: " + output, e);
        }
        List<String> warnings = extractCheckMessages(output);
        if (result.exitCode() != EXIT_SUCCESS && warnings.isEmpty()) {
            warnings.add("Amber CLI exited with code " + result.exitCode()
                    + " after writing the handoff bundle");
        }
        log.info("Amber handoff bundle written to {} (exitCode={}, warnings={})",
                bundlePath, result.exitCode(), warnings.size());
        return new AmberHandoffBundleResult(bundlePath.toString(), warnings);
    }

    AmberDoctorResult parseDoctor(AmberCliRunner.CliResult result) throws IOException {
        String output = stripAnsi(result.output()).trim();
        if (!isAllowedResultExitCode(result.exitCode())) {
            throw cliFailure(result.exitCode(), output);
        }
        if (output.isEmpty()) {
            throw new IOException("Amber CLI produced no output (exit code " + result.exitCode() + ")");
        }
        AmberDoctorResult doctor;
        try {
            doctor = objectMapper.readValue(output, AmberDoctorResult.class);
        } catch (JsonProcessingException e) {
            if (result.exitCode() != EXIT_SUCCESS) {
                throw cliFailure(result.exitCode(), output);
            }
            throw new IOException("Failed to parse Amber doctor JSON: " + e.getMessage(), e);
        }
        if (doctor == null || doctor.getChecks() == null) {
            if (result.exitCode() != EXIT_SUCCESS) {
                throw cliFailure(result.exitCode(), output);
            }
            throw new IOException("Unexpected Amber doctor output: " + output);
        }
        return doctor;
    }

    private static boolean isGovernanceReport(AmberGovernanceReport report) {
        return report != null
                && (report.getDecision() != null || report.getScores() != null || report.getText() != null);
    }

    private static boolean isAllowedResultExitCode(int exitCode) {
        return exitCode == EXIT_SUCCESS || exitCode == EXIT_FINDINGS;
    }

    private static String extractBundlePath(String output) {
        for (String line : output.split("\\R")) {
            String trimmed = line.trim();
            for (String prefix : BUNDLE_PATH_PREFIXES) {
                int index = trimmed.indexOf(prefix);
                if (index >= 0) {
                    return trimmed.substring(index + prefix.length()).trim();
                }
            }
        }
        return null;
    }

    /**
     * 解析 CLI 文本输出中的 Errors / Warnings 列表项。
     *
     * <p>amber-protocol 2.1.0 的通用文本渲染格式为：
     * <pre>
     * Errors: 1
     *   - session-handoff.md is missing.
     * </pre>
     */
    private static List<String> extractCheckMessages(String output) {
        List<String> messages = new ArrayList<>();
        boolean collecting = false;
        for (String line : output.split("\\R")) {
            String strippedRight = line.stripTrailing();
            if (strippedRight.startsWith("Errors:") || strippedRight.startsWith("Warnings:")) {
                collecting = true;
                continue;
            }
            if (collecting) {
                if (strippedRight.startsWith(LIST_ITEM_PREFIX)) {
                    messages.add(strippedRight.substring(LIST_ITEM_PREFIX.length()).trim());
                } else if (!strippedRight.isBlank() && !strippedRight.startsWith(" ")) {
                    collecting = false;
                }
            }
        }
        return messages;
    }

    private static String stripAnsi(String text) {
        if (text == null) {
            return "";
        }
        return ANSI_ESCAPE.matcher(text).replaceAll("");
    }

    private static IOException cliFailure(int exitCode, String output) {
        return new IOException("Amber CLI exited with code " + exitCode + ": " + output);
    }
}
