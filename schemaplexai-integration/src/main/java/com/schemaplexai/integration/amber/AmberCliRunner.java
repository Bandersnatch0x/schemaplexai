package com.schemaplexai.integration.amber;

import java.io.IOException;

/**
 * Amber CLI 进程调用抽象。
 *
 * <p>仅负责启动进程、等待超时并返回退出码与合并后的输出；非零退出码不在此处抛异常，
 * 由 {@link AmberGovernanceService} 按各子命令的语义判定为「检查未通过」还是「调用失败」。
 */
@FunctionalInterface
interface AmberCliRunner {

    /**
     * 执行一次 Amber CLI 调用。
     *
     * @param timeoutSeconds 超时时间（秒）
     * @param args           CLI 参数（不含 node 与 script 路径）
     * @return 退出码与合并后的标准输出/错误输出
     * @throws IOException          启动失败或超时
     * @throws InterruptedException 等待进程时被中断
     */
    CliResult run(long timeoutSeconds, String... args) throws IOException, InterruptedException;

    /**
     * CLI 进程调用结果。
     *
     * @param exitCode 进程退出码
     * @param output   合并后的标准输出与标准错误
     */
    record CliResult(int exitCode, String output) {
    }
}
