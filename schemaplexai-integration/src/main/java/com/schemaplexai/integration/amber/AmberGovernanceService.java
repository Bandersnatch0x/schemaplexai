package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Amber CLI 调用服务
 *
 * <p>通过进程调用外部 Amber CLI 进行治理分析。
 * Amber CLI 是只读分析工具，不会修改 SchemaPlexAI 的执行状态。
 *
 * <p><b>边界</b>：所有 {@code workspaceRoot} 参数先经 {@link AmberWorkspaceGuard}
 * 校验，只允许落在 {@code amber.workspace-root} 之内，禁止对任意文件系统路径执行分析。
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

    private static final String NODE_EXECUTABLE = "node";
    private static final String TARGET_FLAG = "--target";
    private static final String BUNDLE_PATH_PREFIX = "Handoff bundle created: ";
    private static final String ANSI_ESCAPE_PATTERN = "\u001B\\[[;\\d]*m";
    private static final long REPORT_TIMEOUT_SECONDS = 60;
    private static final long CHECK_TIMEOUT_SECONDS = 30;

    private final ObjectMapper objectMapper;
    private final AmberWorkspaceGuard workspaceGuard;

    /**
     * 生成治理报告
     *
     * @param workspaceRoot 工作空间根目录 (包含 .amber/)
     * @return 治理报告
     * @throws IOException          CLI 调用失败
     * @throws InterruptedException CLI 超时
     */
    public AmberGovernanceReport generateReport(Path workspaceRoot) throws IOException, InterruptedException {
        Path target = workspaceGuard.assertWithinRoot(workspaceRoot);
        String output = invokeCli(REPORT_TIMEOUT_SECONDS, "governance", "report",
                TARGET_FLAG, target.toString(), "--json");
        return objectMapper.readValue(output, AmberGovernanceReport.class);
    }

    /**
     * 生成 handoff bundle
     *
     * @param workspaceRoot 工作空间根目录
     * @return bundle 路径
     * @throws IOException          CLI 调用失败
     * @throws InterruptedException CLI 超时
     */
    public Path generateHandoffBundle(Path workspaceRoot) throws IOException, InterruptedException {
        Path target = workspaceGuard.assertWithinRoot(workspaceRoot);
        String output = invokeCli(REPORT_TIMEOUT_SECONDS, "handoff", "bundle", TARGET_FLAG, target.toString());

        int prefixIndex = output.indexOf(BUNDLE_PATH_PREFIX);
        if (prefixIndex < 0) {
            throw new IOException("Failed to parse bundle path from output: " + output);
        }
        String pathText = output.substring(prefixIndex + BUNDLE_PATH_PREFIX.length())
                .replaceAll(ANSI_ESCAPE_PATTERN, "")
                .trim();
        return workspaceGuard.assertWithinRoot(Path.of(pathText));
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
        return invokeCli(CHECK_TIMEOUT_SECONDS, "audit", TARGET_FLAG, target.toString(), "--summary");
    }

    /**
     * 运行 doctor 检查
     *
     * @param workspaceRoot 工作空间根目录
     * @return doctor 结果文本
     * @throws IOException          CLI 调用失败
     * @throws InterruptedException CLI 超时
     */
    public String runDoctor(Path workspaceRoot) throws IOException, InterruptedException {
        Path target = workspaceGuard.assertWithinRoot(workspaceRoot);
        return invokeCli(CHECK_TIMEOUT_SECONDS, "doctor", TARGET_FLAG, target.toString());
    }

    /**
     * 以独立进程调用 Amber CLI 并返回合并后的标准输出/错误输出。
     *
     * <p>输出先重定向到临时文件再读取，避免子进程输出超过管道缓冲区时阻塞。
     */
    private String invokeCli(long timeoutSeconds, String... args) throws IOException, InterruptedException {
        Path outputFile = Files.createTempFile("amber-cli-", ".log");
        try {
            List<String> command = new ArrayList<>();
            command.add(NODE_EXECUTABLE);
            command.add(amberCliPath());
            command.addAll(List.of(args));

            ProcessBuilder processBuilder = new ProcessBuilder(command);
            processBuilder.redirectErrorStream(true);
            processBuilder.redirectOutput(outputFile.toFile());

            log.info("Invoking Amber CLI: {}", String.join(" ", args));

            Process process = processBuilder.start();
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("Amber CLI timed out after " + timeoutSeconds + "s");
            }

            String output = Files.readString(outputFile);
            if (process.exitValue() != 0) {
                throw new IOException("Amber CLI exited with code " + process.exitValue() + ": " + output);
            }

            log.debug("Amber CLI output: {}", output);
            return output;
        } finally {
            deleteTempFile(outputFile);
        }
    }

    private void deleteTempFile(Path outputFile) {
        try {
            Files.deleteIfExists(outputFile);
        } catch (IOException e) {
            log.debug("Failed to delete Amber CLI temp file {}", outputFile, e);
        }
    }

    /**
     * 获取 Amber CLI 路径
     *
     * <p>优先从环境变量 AMBER_CLI_PATH 读取，否则假设 scripts/amber.js 在当前目录。
     */
    private String amberCliPath() {
        String envPath = System.getenv("AMBER_CLI_PATH");
        if (envPath != null && !envPath.isEmpty()) {
            return envPath;
        }
        return "scripts/amber.js";
    }
}