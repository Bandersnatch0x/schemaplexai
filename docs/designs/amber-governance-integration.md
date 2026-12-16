---
topic: amber-governance-integration
stage: proposal
version: v0.2
status: 已与实现同步
supersedes: v0.1
created_at: 2026-09-01
updated_at: 2026-12-15
author: AI Assistant
reviewer: ""
---

# SchemaPlexAI — Amber Protocol 治理层集成方案

> **主题**：`amber-governance-integration`
> **阶段**：`proposal`
> **版本**：v0.2
> **状态**：已与实现同步（master `268513b` / PR #16）
> **日期**：2026-12-15
> **关联文档**：`docs/designs/agent-runtime-task-board.md` (v1.0)

---

## 变更历史

| 版本 | 日期 | 变更内容 | 作者 |
|------|------|---------|------|
| v0.1 | 2026-09-01 | 初始草稿 | AI Assistant |
| v0.2 | 2026-12-15 | 按已合并实现校对：包与类名、REST 路径与响应、`X-Tenant-Id` 与租户过滤、只读表范围、`amber.workspace-root` 与路径边界、CLI 子命令/超时、状态与阶段映射、已验证/未验证范围 | AI Assistant |

---

## 一、背景与决策

### 1.1 Amber Protocol 是什么

[Amber Protocol](https://github.com/Bandersnatch0x/amber-protocol) 是一个仓库本地的治理与控制层协议，专注于：

- **治理优先**：审批、策略、审计、证据链
- **可观测性**：会话清单、时间线、移交包
- **知识移交**：结构化产物、验证门禁、handoff bundle

**Amber 明确不是**：
- ❌ 通用 agent 执行框架
- ❌ 实时编排 runtime
- ❌ CI/CD 替代品
- ❌ 自动化执行平台

### 1.2 为什么不能将 Amber 作为 SchemaPlexAI 的 Runtime

经过架构分析，发现根本性冲突：

| SchemaPlexAI 需求 | Amber 产品边界 | 结论 |
|------------------|---------------|------|
| 动态 agent 委派 (`ParallelAgentExecutor`) | `Not allowed: Live subagent runner invocation` | ❌ 冲突 |
| 自动任务编排 (Task Board 自动分配) | `Not allowed: Scheduled loop execution` | ❌ 冲突 |
| 沙箱自动执行 (OpenSandbox + Computer Use) | `Not allowed: Automatic target project command execution` | ❌ 冲突 |
| 异步状态机驱动执行 | `session start --mode autonomous` → exit 1 (ADR-0001) | ❌ 冲突 |

**核心原因**：
- **Amber 定位**：Governance Layer (Control Priority #1)
- **SchemaPlexAI Runtime**：Execution Layer (Control Priority #7)
- 将 lowest-priority 层作为核心 runtime = 架构倒置

### 1.3 正确的集成方式

```
┌────────────────────────────────────────────────┐
│          Amber Protocol                        │
│     (治理元数据层 - 只读分析)                    │
│  ┌──────────┐  ┌──────────┐  ┌──────────┐     │
│  │  audit   │  │governance│  │ handoff  │     │
│  │  doctor  │  │  report  │  │  bundle  │     │
│  └──────────┘  └──────────┘  └──────────┘     │
└────────────────────────────────────────────────┘
                      ▲
                      │ metadata export (单向)
                      │
┌────────────────────────────────────────────────┐
│      SchemaPlexAI Agent Runtime                │
│          (执行层 - 自治运行)                     │
│  ┌──────────────┐  ┌───────────────────────┐  │
│  │ Agent Engine │  │  OpenSandbox          │  │
│  │ - Orchestrator│  │  - Docker/Firecracker│  │
│  │ - StateHandler│  │  - VNC + Playwright  │  │
│  │ - TaskBoard  │  │  - Computer Use       │  │
│  └──────────────┘  └───────────────────────┘  │
└────────────────────────────────────────────────┘
```

**关键原则**：
1. SchemaPlexAI 保持完全自主的 agent runtime
2. Amber 作为可选的外部治理审计工具
3. 数据流是单向的：SchemaPlexAI → Amber（导出元数据）
4. Amber 只读分析，不介入执行决策
5. 集成不进入 Agent Server 执行路径，只读三张执行相关表并写入 `amber.workspace-root` 内的文件

---

## 二、架构设计

### 2.1 总体流程

```mermaid
sequenceDiagram
    participant User
    participant AgentEngine as SchemaPlexAI<br/>Agent Engine (:8084)
    participant Exporter as Amber Governance<br/>Exporter (integration :8088)
    participant AmberCLI as Amber CLI<br/>(node amber.js)

    User->>AgentEngine: POST /agents/{agentId}/execute
    AgentEngine->>AgentEngine: 正常执行 (状态机 + 沙箱)
    AgentEngine-->>User: Result<SfAgentExecution>

    Note over AgentEngine: 执行记录写入数据库

    User->>Exporter: POST /governance/amber/export/{executionId}<br/>可选 X-Tenant-Id（信任网关注入）
    Exporter->>Exporter: 只读查询<br/>(sf_agent_execution, sf_agent_execution_log,<br/>sf_agent_execution_snapshot)<br/>显式 tenant_id + deleted = 0
    Exporter->>Exporter: 生成 .amber/sessions/schemaplex-{conversationId}/<br/>(manifest.json, timeline.jsonl, evidence/)
    Exporter-->>User: Result<AmberExportResult>

    User->>Exporter: GET /governance/amber/report?workspaceRoot=...
    Exporter->>AmberCLI: governance report --target <dir> --json
    AmberCLI-->>Exporter: JSON 报告
    Exporter-->>User: Result<AmberGovernanceReport>

    User->>Exporter: POST /governance/amber/handoff-bundle?workspaceRoot=...
    Exporter->>AmberCLI: handoff bundle --target <dir>
    AmberCLI-->>Exporter: "Handoff bundle created: <path>"
    Exporter-->>User: Result<String> (bundle 路径)
```

> 说明：Amber CLI 以独立子进程运行（`node <cli> ...`），输出重定向到临时文件后再读取；集成本身只做只读数据库查询与本地文件写入。

### 2.2 模块划分

在 `schemaplexai-integration` 模块（服务端口 8088）新增 Amber 集成包，共 12 个 Java 文件与 1 份 README：

```
schemaplexai-integration/
└── src/main/java/com/schemaplexai/integration/amber/
    ├── AmberExportController.java      # REST API（5 个端点）
    ├── AmberGovernanceExporter.java    # 执行记录 → Amber 元数据导出器
    ├── AmberGovernanceService.java     # 外部 Amber CLI 调用
    ├── AmberWorkspaceGuard.java        # 工作空间与会话目录边界守卫
    ├── AmberSessionManifest.java       # manifest.json DTO
    ├── AmberTimelineEvent.java         # timeline.jsonl 事件 DTO
    ├── AmberGovernanceReport.java      # 治理报告 DTO
    ├── AmberExportResult.java          # 导出响应 DTO
    ├── README.md
    ├── entity/
    │   ├── AmberExecutionRow.java      # sf_agent_execution 只读投影
    │   └── AmberExecutionLogRow.java   # sf_agent_execution_log 只读投影
    └── mapper/
        └── AmberExecutionMapper.java   # 只读 SQL（3 条 SELECT，无写入方法）
```

**模块归属与边界**：
- 代码位于 `schemaplexai-integration`，**不依赖 `schemaplexai-agent-engine`**，避免模块环；不使用 agent-engine 的实体与 Mapper。
- integration 服务**没有注册 MyBatis-Plus 租户拦截器**，因此 3 条查询都显式带 `tenant_id = #{tenantId}`（参数类型 `Long`，对应数据库 `BIGINT`）与 `deleted = 0`。
- 只读查询范围：`sf_agent_execution`、`sf_agent_execution_log`、`sf_agent_execution_snapshot`。
- 所有导出与 CLI 分析路径都限制在配置项 `amber.workspace-root`（默认 `${user.dir}/.amber-workspaces`）之内。

---

## 三、核心实现

### 3.1 Amber 会话元数据导出器

`AmberGovernanceExporter` 依赖 `AmberExecutionMapper`、`AmberWorkspaceGuard` 与 `ObjectMapper`。以下为与实现一致的关键逻辑摘录：

```java
package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schemaplexai.common.context.TenantContextHolder;
import com.schemaplexai.integration.amber.entity.AmberExecutionLogRow;
import com.schemaplexai.integration.amber.entity.AmberExecutionRow;
import com.schemaplexai.integration.amber.mapper.AmberExecutionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class AmberGovernanceExporter {

    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final String ROUTE_NAME = "agent-execution";
    private static final String PLATFORM_NAME = "SchemaPlexAI";
    private static final String TENANT_ID_PATTERN = "[0-9]+";

    private final AmberExecutionMapper executionMapper;
    private final AmberWorkspaceGuard workspaceGuard;
    private final ObjectMapper objectMapper;

    public Path exportExecution(Long executionId, Path targetDir) throws IOException {
        long tenantId = currentTenantId();                       // 必须为纯数字且可转为 Long
        AmberExecutionRow execution = executionMapper.selectExecution(executionId, tenantId);
        if (execution == null) {
            throw new IllegalArgumentException("Execution not found: " + executionId);
        }

        Path sessionDir = workspaceGuard.resolveSessionDir(targetDir, executionId, execution.getConversationId());
        Files.createDirectories(sessionDir);
        sessionDir = workspaceGuard.assertWithinRoot(sessionDir);

        List<AmberExecutionLogRow> logRows = executionMapper.selectExecutionLogs(executionId, tenantId);

        exportManifest(execution, sessionDir);                     // manifest.json
        exportTimeline(logRows, sessionDir);                       // timeline.jsonl
        exportEvidence(execution, logRows, tenantId, sessionDir);  // evidence/
        return sessionDir;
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
        Files.writeString(sessionDir.resolve("manifest.json"),
                objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(manifest));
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
```

**导出目录结构**（相对 `amber.workspace-root` 内解析后的工作空间目录）：

```
<workspace>/.amber/sessions/schemaplex-{sessionName}/
├── manifest.json          # 会话元数据
├── timeline.jsonl         # 每条 sf_agent_execution_log 记录一行
└── evidence/
    ├── summary.md         # 执行摘要（ID、会话 ID、状态、起止时间、步骤数）
    └── final-output.json  # 仅当存在最新 sf_agent_execution_snapshot 时生成
```

- `{sessionName}`：优先取 `conversationId`，把 `[^A-Za-z0-9._-]` 替换为 `-`；`conversationId` 为 null 或空白时回退为 `executionId`。
- `manifest.json` 的 `goal` 固定为 `"Agent execution {executionId}"`（不读取 prompt）；`routeName` 固定为 `"agent-execution"`。
- `timeline.jsonl` 的 `description` 取 `sf_agent_execution_log.message`，`metadata` 仅含 `stepId` 与 `state`（不包含 token 使用量字段）。
- `summary.md` 仅包含 Execution ID、Conversation ID、State、Started、Completed、Steps（日志行数）及说明文字，不包含 token 统计。

**状态映射**（`mapToAmberStatus`）：

| SchemaPlexAI State | Amber Status |
|-------------------|--------------|
| `COMPLETED` | `complete` |
| `FAILED`、`TIMEOUT` | `failed` |
| 其他（含 `null`、`QUEUED`、`INITIALIZING`、`READY` 等） | `in_progress` |

**阶段映射**（`mapToAmberStage`）：

| SchemaPlexAI State | Amber Stage |
|-------------------|-------------|
| `null`、`QUEUED`、`INITIALIZING` | `init` |
| `READY`、`THINKING` | `plan` |
| `TOOL_CALLING`、`OBSERVATION` | `implement` |
| `GATE_BLOCKED` | `gate` |
| `PAUSED` | `review` |
| `COMPLETED` | `complete` |
| `FAILED` | `failed` |
| 其他 | `unknown` |

### 3.2 Amber 治理分析服务

`AmberGovernanceService` 通过可替换的 `AmberCliRunner`（默认 `ProcessAmberCliRunner`）调用 Amber CLI，所有目标路径先经 `AmberWorkspaceGuard.assertWithinRoot` 校验。`AmberCliRunner` 只返回退出码与合并输出，不把非零退出码一律视为失败；由各子命令按 amber-protocol 2.1.0 的退出码语义判定：

```java
package com.schemaplexai.integration.amber;

@Slf4j
@Service
@RequiredArgsConstructor
public class AmberGovernanceService {

    private final ObjectMapper objectMapper;
    private final AmberWorkspaceGuard workspaceGuard;
    private final AmberCliRunner cliRunner;

    public AmberGovernanceReport generateReport(Path workspaceRoot) throws IOException, InterruptedException {
        Path target = workspaceGuard.assertWithinRoot(workspaceRoot);
        AmberCliRunner.CliResult result = cliRunner.run(60, "governance", "report",
                "--target", target.toString(), "--json");
        // exitCode 0/1 且输出可解析为结构化报告时返回（未识别字段忽略）
        return parseReport(result);
    }

    public AmberHandoffBundleResult generateHandoffBundle(Path workspaceRoot)
            throws IOException, InterruptedException {
        Path target = workspaceGuard.assertWithinRoot(workspaceRoot);
        AmberCliRunner.CliResult result = cliRunner.run(60, "handoff", "bundle",
                "--target", target.toString());
        // 兼容 "Handoff bundle written: <path>" 与 "Handoff bundle created: <path>"
        // 只要输出含 bundle 路径（即使 exitCode=1，bundle 已写出），即视为成功；
        // CLI 输出 Errors/Warnings 段中的条目作为 warnings 返回
        return parseHandoffBundle(result);
    }

    public String runAudit(Path workspaceRoot) throws IOException, InterruptedException {
        Path target = workspaceGuard.assertWithinRoot(workspaceRoot);
        AmberCliRunner.CliResult result = cliRunner.run(30, "audit",
                "--target", target.toString(), "--summary");
        // audit 仅在 exitCode=0 时视为成功，返回原始文本
        if (result.exitCode() != 0) {
            throw new IOException("Amber CLI exited with code " + result.exitCode() + ": " + result.output());
        }
        return result.output();
    }

    public AmberDoctorResult runDoctor(Path workspaceRoot) throws IOException, InterruptedException {
        Path target = workspaceGuard.assertWithinRoot(workspaceRoot);
        AmberCliRunner.CliResult result = cliRunner.run(30, "doctor",
                "--target", target.toString(), "--json");
        // exitCode 1 + 结构化 JSON 为正常检查结果（错误列表在 errors 中）；
        // 仅进程崩溃/无输出/非结构化输出才视为调用失败
        return parseDoctor(result);
    }
}
```

| CLI 子命令 | 调用参数 | 超时 | 退出码与输出处理 | 返回类型 |
|-----------|---------|------|-----------------|---------|
| `governance report` | `governance report --target <dir> --json` | 60s | 退出码 0/1 且输出可解析为报告 JSON 时正常返回；退出码 >1、非 JSON/非报告结构时抛 `IOException` | `Result<AmberGovernanceReport>`（字段对齐 2.1.0：`decision`/`scores`/`summary`/`readiness`/`nextActions`(对象数组)/`errors`/`warnings`/`text` 等） |
| `handoff bundle` | `handoff bundle --target <dir>` | 60s | 解析 `Handoff bundle written: <path>` 或 `Handoff bundle created: <path>`（去 ANSI 转义，仅取该行）；输出含路径即成功（退出码 1 表示检查项未过但 bundle 已写出），`Errors`/`Warnings` 段条目作为 `warnings` 返回；无路径或退出码 >1 时抛 `IOException`；路径须位于 `amber.workspace-root` 内 | `Result<AmberHandoffBundleResult>`（`bundlePath` + `warnings`） |
| `audit` | `audit --target <dir> --summary` | 30s | 退出码非 0 抛 `IOException`；返回合并后的原始文本输出 | `Result<String>` |
| `doctor` | `doctor --target <dir> --json` | 30s | 退出码 0/1 且输出为结构化检查结果 JSON 时正常返回（失败项在 `checks[].passed=false` 与 `errors[]`）；空输出、崩溃非 JSON 输出或退出码 >1 时抛 `IOException` | `Result<AmberDoctorResult>`（`target`/`classification`/`checks`/`errors`/`warnings`） |

> 说明：命令行中的 `node` 可执行文件与 Amber CLI 路径都由服务端决定（`AMBER_CLI_PATH` 环境变量或默认 `scripts/amber.js`）；`workspaceRoot` 只能选中 `amber.workspace-root` 内的目录。以上输出格式与退出码语义已按 amber-protocol 2.1.0 真实 CLI 对齐，并以真实 CLI 输出（脱敏）作为测试 fixture（见第七章）。

### 3.3 REST API

控制器位于 `com.schemaplexai.integration.amber`，路由前缀 `/governance/amber`，默认由 integration 服务（端口 8088）承载。控制器**不继承** `BaseController`（该类位于 `schemaplexai-web`，不属于 common，integration 未使用），直接调用 `com.schemaplexai.common.result.Result` 的静态方法，响应统一包装为 `Result<T>`（`code`/`message`/`data`/`timestamp`）。

```java
@Slf4j
@RestController
@RequestMapping("/governance/amber")
@RequiredArgsConstructor
@Tag(name = "Amber 治理集成", description = "Amber Protocol 治理层集成 API")
public class AmberExportController {

    private final AmberGovernanceExporter exporter;
    private final AmberGovernanceService governanceService;
    private final AmberWorkspaceGuard workspaceGuard;

    @PostMapping("/export/{executionId}")
    public Result<AmberExportResult> exportExecution(
            @PathVariable Long executionId,
            @RequestParam(required = false) String workspaceRoot,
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
            result.setMessage("Execution exported successfully to Amber format");
            return Result.success(result);
        } catch (IllegalArgumentException e) {
            return Result.error(ResultCode.PARAM_ERROR.getCode(), e.getMessage()); // code = 400
        } catch (Exception e) {
            return Result.error("Export failed: " + e.getMessage());                 // code = 500
        } finally {
            restoreTenantContext(previousTenantId);
        }
    }

    @GetMapping("/report")
    public Result<AmberGovernanceReport> generateReport(
            @RequestParam(required = false) String workspaceRoot) { /* 同上，调用 governanceService.generateReport */ }

    @PostMapping("/handoff-bundle")
    public Result<AmberHandoffBundleResult> generateHandoffBundle(
            @RequestParam(required = false) String workspaceRoot) { /* 返回 bundlePath 与 warnings */ }

    @GetMapping("/audit")
    public Result<String> runAudit(
            @RequestParam(required = false) String workspaceRoot) { /* 返回 audit 文本 */ }

    @GetMapping("/doctor")
    public Result<AmberDoctorResult> runDoctor(
            @RequestParam(required = false) String workspaceRoot) { /* 返回结构化 doctor 检查结果 */ }
}
```

| 端点 | 方法 | 请求参数 | 响应 | 说明 |
|------|------|---------|------|------|
| `/governance/amber/export/{executionId}` | POST | 路径参数 `executionId`；可选查询参数 `workspaceRoot`；可选请求头 `X-Tenant-Id` | `Result<AmberExportResult>` | 导出执行记录；需要租户上下文 |
| `/governance/amber/report` | GET | 可选 `workspaceRoot` | `Result<AmberGovernanceReport>` | 调用 Amber CLI `governance report --json` |
| `/governance/amber/handoff-bundle` | POST | 可选 `workspaceRoot` | `Result<AmberHandoffBundleResult>` | 生成 handoff bundle，`data.bundlePath` 为 bundle 路径，`data.warnings` 为检查项未过时的告警 |
| `/governance/amber/audit` | GET | 可选 `workspaceRoot` | `Result<String>` | 调用 `audit --summary`，返回原始文本 |
| `/governance/amber/doctor` | GET | 可选 `workspaceRoot` | `Result<AmberDoctorResult>` | 调用 `doctor --json`，返回 `checks`/`errors`/`warnings` 结构化检查结果 |

**请求头与租户绑定（导出端点）**：
- `CommonConstants.HEADER_TENANT_ID` 即 `X-Tenant-Id`。
- `bindTenantContext(header)`：请求头为空/空白时沿用已有的 `TenantContextHolder`；请求头非空时先 trim，若上下文中已有非空租户且与请求头不一致，抛出 `IllegalArgumentException`（响应 `code = 400`，message 含 `does not match`）；否则把请求头写入租户上下文。
- 请求结束后在 `finally` 中恢复原租户上下文（原来为空则 `clear()`）。
- 导出时 `AmberGovernanceExporter.currentTenantId()` 要求租户 ID 非空、仅数字且可转为 `Long`（数据库 `BIGINT`），否则抛出 `IllegalArgumentException`（如 `Missing tenant context`、`Invalid tenant id: ...`）。
- 其余 4 个分析端点不读取、也不修改租户上下文。
- 控制器本身**不做 JWT 校验**；它信任上游（网关或调用方）给出的租户头/上下文。

**网关信任边界**：
- 网关 `JwtAuthFilter` 会先移除客户端自带的 `X-Tenant-Id`，再按 JWT 中的 `tenantId` 重新注入。
- 但当前 `schemaplexai-gateway/src/main/resources/application.yml` 的 integration 路由只匹配 `/integration/**` → `http://localhost:8088`，**没有 `/governance/**` 路由**。
- 因此当前状态下 `/governance/amber/**` 只能直连 integration（8088）；直连时调用方自带的 `X-Tenant-Id` 即被信任，必须依靠网络隔离/受信调用方保护。若要在网关暴露该路径，需要先新增路由，并确保继续沿用“剥离客户端同名头 → 按 JWT 注入”的处理，不能直接把客户端头透传。

**参数与错误处理**：
- `workspaceRoot` 为空/空白：使用 `amber.workspace-root` 根目录本身；
- 相对路径：基于 `amber.workspace-root` 解析后规范化；
- 绝对路径：必须位于 `amber.workspace-root` 内；
- 路径逃逸、`..`、根外绝对路径、路径中的符号链接分量 → `IllegalArgumentException` → `Result.error(400, message)`；
- 其他失败（数据库/IO/CLI）→ `Result.error("... failed: " + e.getMessage())`，`code = 500`。
- 端点方法直接返回 `Result<T>`（未使用 `ResponseEntity` 显式设置 HTTP 状态码），错误体现在响应体的 `code` 与 `message` 中。

**工作空间边界（`AmberWorkspaceGuard`）**：
- 配置：`@Value("${amber.workspace-root:${user.dir}/.amber-workspaces}")`，默认 `${user.dir}/.amber-workspaces`；仓库内 `application.yml` 未显式覆盖该属性。
- `resolveWorkspace(requested)`：解析并 `normalize()` 后交给 `assertWithinRoot`。
- `assertWithinRoot(path)`：
  1. 词法规范化并要求 `normalized.startsWith(root)`；
  2. 逐段检查路径分量，拒绝任何符号链接；
  3. 对已存在的路径段取真实路径（`toRealPath()`）并确认仍在允许根内；不存在的段按词法拼接校验。
- `resolveSessionDir(workspace, executionId, conversationId)`：目录名只由清理后的 `conversationId`（或回退的 `executionId`）拼成 `schemaplex-{name}`，再做一次根内校验；调用方无法注入路径分隔符或 `..`。

### 3.4 数据模型

```java
package com.schemaplexai.integration.amber;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class AmberSessionManifest {
    private String sessionId;
    private String routeName;
    private String goal;
    private String status;          // complete | in_progress | failed（schema 注释还列出 blocked）
    private String currentStage;    // init | plan | gate | implement | verify | review | approve | complete | failed
    private String startedAt;
    private String completedAt;
    private Map<String, Object> metadata;
}

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class AmberTimelineEvent {
    private String timestamp;
    private String stage;
    private String event;
    private String description;
    private Map<String, Object> metadata;
}

@Data @NoArgsConstructor @AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AmberGovernanceReport {
    private String target;
    private String generatedAt;
    private String productValueLoop;
    private String decision;                      // ready | warn | block
    private AmberGovernanceScores scores;         // governance/evidence/continuity/safety/maintenance/overall
    private AmberGovernanceSummary summary;       // features/featureEvidence/readinessFindings/staleDocs/maintenanceErrors
    private AmberGovernanceReadiness readiness;   // decision/findings[]/sections
    private Map<String, Object> maintenance;
    private Map<String, Object> workflowEffectiveness;
    private Map<String, Object> memoryChannelMix;
    private Map<String, Object> attemptMetrics;
    private List<AmberNextAction> nextActions;    // 对象数组: id/severity/why/command/expectedOutcome/blocks/finding
    private List<String> errors;
    private List<String> warnings;
    private String text;
}

@Data @NoArgsConstructor @AllArgsConstructor
public class AmberHandoffBundleResult {
    private String bundlePath;
    private List<String> warnings;
}

@Data @NoArgsConstructor @AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AmberDoctorResult {
    private String target;
    private Map<String, Object> classification;
    private List<AmberDoctorCheck> checks;   // name/passed(Boolean, null=skipped)/detail/remedy
    private List<String> errors;
    private List<String> warnings;
}

@Data @NoArgsConstructor @AllArgsConstructor
public class AmberExportResult {
    private Long executionId;
    private String sessionDir;
    private String workspaceRoot;
    private Integer fileCount;      // sessionDir 下普通文件数量
    private String message;         // "Execution exported successfully to Amber format"
}
```

**只读查询范围（`AmberExecutionMapper`，仅 `@Select`，无写入方法）**：

| 方法 | 表 | 过滤与排序 | 读取列 |
|------|----|-----------|--------|
| `selectExecution(executionId, tenantId)` | `sf_agent_execution` | `id = #{executionId} AND tenant_id = #{tenantId} AND deleted = 0` | `id`, `tenant_id`, `agent_id`, `conversation_id`, `state`, `token_budget_json`, `completed_at`, `created_at` |
| `selectExecutionLogs(executionId, tenantId)` | `sf_agent_execution_log` | `execution_id = #{executionId} AND tenant_id = #{tenantId} AND deleted = 0 ORDER BY created_at, id` | `id`, `execution_id`, `state`, `message`, `created_at` |
| `selectLatestSnapshot(executionId, tenantId)` | `sf_agent_execution_snapshot` | `execution_id = #{executionId} AND tenant_id = #{tenantId} AND deleted = 0 ORDER BY id DESC LIMIT 1` | `snapshot_json` |

> `token_budget_json` 被投影到 `AmberExecutionRow`，但当前导出逻辑未把它写入 manifest/evidence。（旧版文档中的 `sf_agent_execution_step` 表与 agent-engine 侧实体/Mapper 均不存在于当前实现。）

---

## 四、使用场景

> 以下 curl 示例均以 integration 服务直连地址 `http://localhost:8088` 展示（见 3.3 网关信任边界）。agent 执行示例使用 agent-engine 的 `/agents/{id}/execute`。

### 4.1 场景一：执行完成后导出治理元数据

```bash
# 1. SchemaPlexAI 正常执行（agent-engine :8084；网关有 /agents/** 路由）
curl -X POST http://localhost:8084/agents/1/execute \
  -H "Content-Type: application/json" \
  -d '{"tenantId": "1", "prompt": "Implement user authentication"}'
# 返回 Result<SfAgentExecution>，data.id 为 executionId（示例中记为 12345）

# 2. 导出为 Amber 格式（integration :8088）
curl -X POST "http://localhost:8088/governance/amber/export/12345?workspaceRoot=demo-project" \
  -H "X-Tenant-Id: 1"

# 返回 Result<AmberExportResult>：
# {
#   "code": 200,
#   "message": "success",
#   "data": {
#     "executionId": 12345,
#     "sessionDir": "<amber.workspace-root>/demo-project/.amber/sessions/schemaplex-conv-12345",
#     "workspaceRoot": "<amber.workspace-root>/demo-project",
#     "fileCount": 4,
#     "message": "Execution exported successfully to Amber format"
#   }
# }

# 生成:
#   <amber.workspace-root>/demo-project/.amber/sessions/schemaplex-{conversationId}/
#     manifest.json
#     timeline.jsonl
#     evidence/
#       summary.md
#       final-output.json   # 仅当 sf_agent_execution_snapshot 有最新快照时生成（fileCount 相应为 4 或 3）
```

### 4.2 场景二：生成治理报告

```bash
# 调用 integration API，由服务端执行 Amber CLI
curl -X GET "http://localhost:8088/governance/amber/report?workspaceRoot=demo-project"

# 等价的手动 CLI 调用（需要 Amber CLI 已安装；工作目录与脚本路径以实际安装为准）
node "$AMBER_CLI_PATH" governance report --target <解析后的工作空间目录> --json

# 返回 Result<AmberGovernanceReport>，data 为 CLI 2.1.0 的 --json 输出：
# {
#   "target": "<解析后的工作空间目录>",
#   "generatedAt": "2026-12-16T08:53:15.571Z",
#   "decision": "warn",
#   "scores": {
#     "governance": 68, "evidence": 100, "continuity": 80,
#     "safety": 90, "maintenance": 100, "overall": 86
#   },
#   "summary": {
#     "features": 0, "featureEvidence": 0, "readinessFindings": 5,
#     "staleDocs": 0, "maintenanceErrors": 0
#   },
#   "readiness": {
#     "decision": "warn",
#     "findings": [
#       {"severity": "warning", "id": "missing-governance-doc",
#        "message": "Governance document is missing: .amber/governance/POLICY.md",
#        "file": ".amber/governance/POLICY.md"}
#     ],
#     "sections": {"policy": {...}, "docs": {...}, "evidence": {...}}
#   },
#   "maintenance": {...},
#   "workflowEffectiveness": {...},
#   "memoryChannelMix": null,
#   "attemptMetrics": {...},
#   "nextActions": [
#     {"id": "lifecycle-verify", "severity": "medium",
#      "why": "the session has no verification evidence yet.",
#      "command": "node scripts/amber.js session verify ...",
#      "expectedOutcome": "Lifecycle advances past: Record session verification.",
#      "blocks": ["product-loop", "next-command"],
#      "finding": "Record session verification"}
#   ],
#   "errors": [],
#   "warnings": ["Governance document is missing: .amber/governance/POLICY.md"],
#   "text": "Amber Governance Report: ..."
# }
```

> 字段与 amber-protocol 2.1.0 `governance report --json` 对齐；`nextActions` 为结构化对象数组而非字符串数组，未识别的新增字段会被忽略。

### 4.3 场景三：生成 handoff bundle

```bash
# 生成移交包（integration :8088）
curl -X POST "http://localhost:8088/governance/amber/handoff-bundle?workspaceRoot=demo-project"

# 返回 Result<AmberHandoffBundleResult>，data.bundlePath 为 CLI 解析出的 bundle 目录
# （必须位于 amber.workspace-root 内），data.warnings 为未阻止 bundle 写出的检查失败项：
# {
#   "code": 200,
#   "message": "success",
#   "data": {
#     "bundlePath": "<amber.workspace-root>/demo-project/.amber/handoff/latest",
#     "warnings": ["session-handoff.md is missing."]
#   }
# }
```

- CLI 2.1.0 在 workspace 缺少 `session-handoff.md` 等检查项时仍会写出 bundle（7 个文件）并以退出码 1 结束；集成按「bundle 已写出即成功，未通过检查项作为 `warnings`」处理。
- 兼容 CLI 输出前缀 `Handoff bundle written:`（2.1.0 当前前缀）与 `Handoff bundle created:`（旧前缀）。
- 该端点返回的是 bundle 目录路径，不是 ZIP 文件流；需要下载时由调用方按路径读取。

### 4.4 场景四：审计与自检

```bash
# 运行审计（CLI: audit --target <dir> --summary，30s 超时）
curl -X GET "http://localhost:8088/governance/amber/audit?workspaceRoot=demo-project"
# 返回 Result<String>，data 为 CLI 合并后的原始文本输出

# 运行 doctor（CLI: doctor --target <dir> --json，30s 超时）
curl -X GET "http://localhost:8088/governance/amber/doctor?workspaceRoot=demo-project"
# 返回 Result<AmberDoctorResult>，CLI 退出码 1 且结构化输出正常返回：
# {
#   "code": 200,
#   "message": "success",
#   "data": {
#     "target": "<解析后的工作空间目录>",
#     "classification": {"type": "unharnessed-target-repo", "evidence": []},
#     "checks": [
#       {"name": "Required harness files", "passed": false, "detail": "20 missing",
#        "remedy": "amber init --target ..."}
#     ],
#     "errors": ["Missing required file: AGENTS.md", "..."],
#     "warnings": []
#   }
# }
```

---

## 五、集成步骤

### Phase 1: 基础导出（已完成，代码见 `schemaplexai-integration`）

- [x] 实现 `AmberGovernanceExporter`
- [x] 实现 `AmberSessionManifest` / `AmberTimelineEvent` 数据模型
- [x] 实现 `AmberExportController` REST API（含 `/audit`、`/doctor`）
- [x] 实现 `AmberExecutionMapper` 只读查询与 `AmberWorkspaceGuard` 路径守卫
- [x] 单元测试：Mockito mock Mapper + `@TempDir`，验证导出 JSON 结构与路径/租户拒绝（`AmberGovernanceExporterTest`、`AmberWorkspaceGuardTest`、`AmberExportControllerTest`）

### Phase 2: CLI 集成（已对齐 amber-protocol 2.1.0 输出与退出码语义）

- [x] 实现 `AmberGovernanceService`
- [x] 调用 `governance report --target <dir> --json`
- [x] 调用 `handoff bundle --target <dir>`
- [x] 调用 `audit --target <dir> --summary` 与 `doctor --target <dir>`
- [ ] 集成测试：在真实 workspace 中运行 Amber CLI（**未实现，当前无真实 CLI 测试**）

### Phase 3: 前端展示（未开始）

- [ ] 在执行详情页添加"Export to Amber"按钮
- [ ] 展示治理报告（readiness score, risks, next actions）
- [ ] 下载 handoff bundle 功能
- [ ] 若经网关暴露 `/governance/**`：新增网关路由并确认租户头注入

### Phase 4: 持续治理（未开始，可选）

- [ ] 定期任务：每日导出已完成的执行记录
- [ ] 聚合治理报告：多次执行的综合分析
- [ ] Amber 策略配置：`.amber/governance/rules.json` 定制

---

## 六、依赖与风险

### 6.1 依赖项

| 依赖项 | 状态 | 说明 |
|--------|------|------|
| Node.js | 环境要求 | Amber CLI 需要 Node.js 20+（未在真实环境验证） |
| Amber Protocol | 外部工具 | 需要克隆并安装 `npm install`；`AMBER_CLI_PATH` 未设置时按进程工作目录下的 `scripts/amber.js` 解析 |
| `AMBER_CLI_PATH` | 环境变量（可选） | 指向 `amber.js` 的路径；非空时优先于默认 `scripts/amber.js` |
| `amber.workspace-root` | 配置项 | 允许的工作空间根，默认 `${user.dir}/.amber-workspaces`（`AmberWorkspaceGuard` `@Value` 默认值；仓库 `application.yml` 未覆盖）；默认值必须是绝对路径 |
| `schemaplexai-integration` | 已存在 | 在此模块添加 `amber/` 包（端口 8088），不依赖 `schemaplexai-agent-engine` |
| 只读表 | 数据库 | `sf_agent_execution`、`sf_agent_execution_log`、`sf_agent_execution_snapshot`；查询显式带 `tenant_id = #{tenantId}`（`Long`/`BIGINT`）与 `deleted = 0` |

### 6.2 风险

| 风险 | 影响 | 缓解措施 |
|------|------|---------|
| Amber CLI 进程超时 | 中 | report/handoff 60s、audit/doctor 30s 超时 + `destroyForcibly()` |
| Amber schema / 输出格式变更 | 低 | 锁定 Amber 版本；升级前在真实 CLI 下验证；解析失败时抛出带输出的 `IOException` |
| 大量执行导出磁盘占用 | 中 | 每次导出独立 session 目录；当前无自动清理，需运维清理 `.amber/sessions/` |
| 并发导出冲突 | 低 | 每个 execution 独立 session 目录（目录名由 `conversationId`/`executionId` 决定） |
| 目录逃逸 / 符号链接 | 高 | `AmberWorkspaceGuard`：规范化 + 根前缀校验 + 拒绝符号链接分量 + 已存在路径段真实路径校验；会话目录名清理非法字符 |
| 租户越权 / 头伪造 | 高 | 查询显式 `tenant_id = #{tenantId}` 与 `deleted = 0`；控制器绑定 `X-Tenant-Id` 并拒绝与已有上下文冲突；控制器不验 JWT，依赖网络隔离或网关剥离客户端头并按 JWT 注入；当前网关无 `/governance/**` 路由（仅 `/integration/**`） |
| 端点无内建鉴权 | 高 | integration 未配置 Spring Security；不得公网直连 8088，应在受信网络内或经网关路由暴露 |
| 真实环境未验证 | 中 | 已对 amber-protocol 2.1.0 真实 CLI 做四端点冒烟（audit/report/handoff-bundle/doctor）；仍未连真实 PostgreSQL 数据，上线前需补数据侧集成验证 |

---

## 七、验收标准

| 编号 | 验收项 | 验证方式 | 当前状态 |
|------|--------|---------|---------|
| AC-1 | `manifest.json` 包含 `sessionId`/`routeName`/`goal`/`status`/`currentStage`/`startedAt`/`completedAt`/`metadata` 字段且结构与映射符合 3.1/3.4 | 单元测试断言字段与映射（Mockito） | 单测覆盖；未对真实 Amber JSON Schema 验证 |
| AC-2 | `timeline.jsonl` 行数 = 该 execution 在 `sf_agent_execution_log`（同租户、`deleted = 0`）中的记录数 | 单元测试 mock 日志行并断言行数/事件字段 | 单测覆盖；未连真实库 |
| AC-3 | `evidence/summary.md` 生成；存在最新快照时生成 `evidence/final-output.json` | 单元测试断言目录与文件存在/不存在 | 单测覆盖；未连真实库 |
| AC-4 | `GET /governance/amber/report` 返回 `Result<AmberGovernanceReport>`，正确解析 CLI `--json` 输出 | 真实 CLI fixture 单测 + 真实 CLI 冒烟 | **已验证（amber-protocol 2.1.0）** |
| AC-5 | `POST /governance/amber/handoff-bundle` 返回位于 `amber.workspace-root` 内的 bundle 路径；退出码 1 但 bundle 已写出时成功并附 warnings | 真实 CLI fixture 单测 + 真实 CLI 冒烟 | **已验证（amber-protocol 2.1.0）** |
| AC-6 | `..` 逃逸、根外绝对路径、路径中符号链接分量被拒绝；会话目录名不逃逸 | `AmberWorkspaceGuardTest` 单测 | 单测覆盖（符号链接用例在环境不支持时跳过） |
| AC-7 | 缺少租户/非数字租户被拒绝；`X-Tenant-Id` 与已有上下文冲突返回 400；SQL 显式带 `tenant_id` 与 `deleted = 0` | `AmberGovernanceExporterTest`、`AmberExportControllerTest` | 单测覆盖；未连真实库 |
| AC-8 | 只读：Mapper 仅 `@Select`，不写库 | 代码审查 | 已核对 |

> 验证声明：当前仓库内对 Amber 集成的自动化验证包含 `AmberGovernanceServiceTest`（基于真实 CLI 2.1.0 输出 fixture 的解析与退出码语义）、`AmberExportControllerTest`、`AmberGovernanceExporterTest` 与 `AmberWorkspaceGuardTest`。2026-12-16 在 amber-protocol 2.1.0 真实 CLI 下完成四个端点冒烟：`audit` 正常返回、`report` 返回真实结构化 JSON、`handoff-bundle` 返回成功并附带 warning、`doctor` 返回结构化 FAIL 列表。**没有**针对真实 PostgreSQL 三张表的数据验证。

---

## 八、关键设计决策

### ADR-XXX: 采用单向元数据导出而非双向集成

| 项目 | 内容 |
|------|------|
| **背景** | 考虑过将 Amber 作为 SchemaPlexAI 的 runtime，但发现产品边界冲突 |
| **决策** | Amber 仅作为外部治理工具，SchemaPlexAI 单向导出元数据 |
| **理由** | ① Amber 明确禁止 live dispatch/autonomous execution ② SchemaPlexAI 已有完整 runtime ③ 治理与执行分层符合关注点分离 |
| **影响** | SchemaPlexAI 保持独立演进，Amber 可选安装 |
| **替代方案** | 将 Amber 作为 runtime（被否决：架构倒置） |

### ADR-XXX: integration 内只读 Mapper + 显式租户过滤

| 项目 | 内容 |
|------|------|
| **背景** | 导出需要读取执行记录，但 integration 模块不能依赖 agent-engine（会形成模块环），且 integration 服务没有注册 MyBatis-Plus 租户拦截器 |
| **决策** | 在 `integration/amber/mapper` 新增只读 `AmberExecutionMapper`（3 条 `@Select`），每条查询显式带 `tenant_id = #{tenantId}`（`Long`/`BIGINT`）与 `deleted = 0`；入口校验租户 ID 为纯数字 |
| **理由** | 避免模块环；在缺少拦截器的情况下防止跨租户读取；不引入写入能力 |
| **影响** | 只读取 `sf_agent_execution`、`sf_agent_execution_log`、`sf_agent_execution_snapshot` 三张表；租户 ID 必须能转为 `Long` |

### ADR-XXX: 工作空间根边界与网关信任边界

| 项目 | 内容 |
|------|------|
| **背景** | REST 参数 `workspaceRoot` 若不做约束可被用于对任意路径写入或运行 CLI；`X-Tenant-Id` 若由客户端任意伪造会导致跨租户读取 |
| **决策** | ① 所有路径限定在 `amber.workspace-root`（默认 `${user.dir}/.amber-workspaces`），规范化后拒绝 `..`、根外绝对路径与符号链接分量，会话目录名清理非法字符 ② 控制器绑定 `X-Tenant-Id` 并拒绝与已有租户上下文冲突 ③ 租户头信任依赖网关 `JwtAuthFilter` 剥离客户端头并按 JWT 注入；控制器自身不做 JWT 校验 |
| **理由** | 纵深防御；控制器保持无状态且不引入认证框架 |
| **影响 / 已知边界** | 当前网关路由表没有 `/governance/**` → integration 路由（仅 `/integration/**`）；直连 8088 时必须额外做网络隔离，新增网关路由前不能把该端点直接暴露公网 |

---

## 九、参考资料

- [Amber Protocol GitHub](https://github.com/Bandersnatch0x/amber-protocol)
- [Amber Operating Manual](https://github.com/Bandersnatch0x/amber-protocol/blob/master/docs/wiki/AMBER_AGENT_OPERATING_MANUAL.md)
- [Amber CLI Reference](https://github.com/Bandersnatch0x/amber-protocol/blob/master/docs/CLI_REFERENCE.md)
- SchemaPlexAI Agent Runtime Design: `docs/designs/agent-runtime-task-board.md`
- 实现与模块 README：`schemaplexai-integration/src/main/java/com/schemaplexai/integration/amber/README.md`

---

*本文档定义了 SchemaPlexAI 与 Amber Protocol 的正确集成方式：执行与治理分层，单向元数据导出，只读分析，保持各自产品边界。*
