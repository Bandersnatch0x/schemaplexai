package com.schemaplexai.integration.amber;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 基于独立进程的 Amber CLI 调用器。
 *
 * <p>输出先重定向到临时文件再读取，避免子进程输出超过管道缓冲区时阻塞。
 * 进程退出码原样返回给调用方，不在本类抛异常。
 */
@Slf4j
@Component
public class ProcessAmberCliRunner implements AmberCliRunner {

    private static final String NODE_EXECUTABLE = "node";
    private static final String CLI_PATH_ENV = "AMBER_CLI_PATH";
    private static final String DEFAULT_CLI_PATH = "scripts/amber.js";

    @Override
    public CliResult run(long timeoutSeconds, String... args) throws IOException, InterruptedException {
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
            log.debug("Amber CLI exited with code {}: {}", process.exitValue(), output);
            return new CliResult(process.exitValue(), output);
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
     * 获取 Amber CLI 路径：优先环境变量 AMBER_CLI_PATH，否则假设 scripts/amber.js 在当前目录。
     */
    private String amberCliPath() {
        String envPath = System.getenv(CLI_PATH_ENV);
        if (envPath != null && !envPath.isEmpty()) {
            return envPath;
        }
        return DEFAULT_CLI_PATH;
    }
}
