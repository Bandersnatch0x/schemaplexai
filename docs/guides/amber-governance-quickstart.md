# Amber Protocol 治理集成 - 快速开始指南

## 为什么需要 Amber Protocol？

SchemaPlexAI 提供了强大的 AI Agent 执行能力，但在以下场景中，您可能需要额外的治理能力：

1. **可审计性**：证明 AI 系统的执行符合合规要求
2. **知识移交**：将 Agent 的工作成果完整移交给人类或其他团队
3. **风险评估**：在部署前评估 Agent 执行的 readiness 和潜在风险
4. **持续改进**：分析 Agent 执行历史，识别改进机会

Amber Protocol 是一个专注于治理的轻量级工具，与 SchemaPlexAI 形成互补：

- **SchemaPlexAI**：执行层 - 自治运行，状态机驱动，沙箱隔离
- **Amber Protocol**：治理层 - 只读分析，证据链，移交包

集成边界：

- 只读导出、单向数据流（SchemaPlexAI → Amber），Amber 不控制 SchemaPlexAI 的执行
- 不进入 Agent Server 执行路径
- 代码位于 `schemaplexai-integration`（端口 8088），不依赖 `schemaplexai-agent-engine`

## 5 分钟上手

### 1. 安装 Amber Protocol

```bash
# 克隆 Amber Protocol
cd /opt  # 或您希望的安装目录
git clone https://github.com/Bandersnatch0x/amber-protocol.git
cd amber-protocol
npm install

# 验证安装（以 Amber 仓库实际脚本路径与版本输出为准）
node scripts/amber.js --version
```

### 2. 配置环境变量（可选）

```bash
# 在 ~/.bashrc 或 ~/.zshrc 中添加
export AMBER_CLI_PATH=/opt/amber-protocol/scripts/amber.js
```

- 若未设置 `AMBER_CLI_PATH`，集成按 integration **进程工作目录**下的 `scripts/amber.js` 查找。
- 集成以 `node <AMBER_CLI_PATH 或 scripts/amber.js> ...` 的形式启动独立进程调用 CLI。

工作空间根目录通过 Spring 配置项 `amber.workspace-root` 控制：

```yaml
amber:
  # 默认值；仓库内 schemaplexai-integration 的 application.yml 未覆盖该属性
  workspace-root: ${user.dir}/.amber-workspaces
```

所有接口的 `workspaceRoot` 参数（相对路径基于该根解析；绝对路径必须位于该根内；留空则使用该根自身）都受该配置约束，越界、`..` 逃逸与路径中的符号链接分量会被拒绝。

### 3. 运行第一次导出

```bash
# 假设您已经有一个执行记录 (executionId = 12345)
# X-Tenant-Id 需为纯数字（数据库 tenant_id 为 BIGINT），由可信网关注入；
# 当前网关没有 /governance/** 路由，这里直连 integration 服务（:8088）。
curl -X POST "http://localhost:8088/governance/amber/export/12345?workspaceRoot=my-project" \
  -H "X-Tenant-Id: 1"

# 返回 Result<AmberExportResult>：
# {
#   "code": 200,
#   "message": "success",
#   "data": {
#     "executionId": 12345,
#     "sessionDir": "<amber.workspace-root>/my-project/.amber/sessions/schemaplex-conv-12345",
#     "workspaceRoot": "<amber.workspace-root>/my-project",
#     "fileCount": 4,
#     "message": "Execution exported successfully to Amber format"
#   }
# }
```

- `workspaceRoot` 是查询参数，不是请求体 JSON 字段。
- 目录名：`schemaplex-` 加 `conversationId`（非 `[A-Za-z0-9._-]` 字符替换为 `-`）；`conversationId` 为空时回退为 `executionId`。
- `fileCount`：`sessionDir` 下普通文件数（存在最新快照时 4，否则 3）。
- 缺少租户上下文、租户非纯数字、`X-Tenant-Id` 与已有租户上下文冲突、路径越界都返回 `code = 400`。

### 4. 查看导出的文件

```bash
cd "<amber.workspace-root>/my-project/.amber/sessions/schemaplex-conv-12345"

tree
# .
# ├── manifest.json      # 会话元数据
# ├── timeline.jsonl     # 执行时间线（每条 sf_agent_execution_log 记录一行）
# └── evidence/
#     ├── summary.md
#     └── final-output.json   # 仅当存在最新 sf_agent_execution_snapshot 时生成

cat manifest.json
# {
#   "sessionId": "schemaplex-conv-12345",
#   "routeName": "agent-execution",
#   "goal": "Agent execution 12345",
#   "status": "complete",
#   "currentStage": "complete",
#   "startedAt": "2026-12-15T10:00:00",
#   "completedAt": "2026-12-15T10:05:00",
#   "metadata": {
#     "platform": "SchemaPlexAI",
#     "version": "1.0",
#     "executionId": 12345,
#     "agentId": 1,
#     "tenantId": 1,
#     "exportedAt": "2026-12-15T10:06:00"
#   }
# }

# timeline.jsonl 每行形如：
# {"timestamp":"2026-12-15T10:00:00","stage":"init","event":"INITIALIZING","description":"started","metadata":{"stepId":1,"state":"INITIALIZING"}}
```

### 5. 生成治理报告

```bash
# 使用 Amber CLI 分析（手动调用时目标路径以实际解析后的工作空间目录为准）
node "$AMBER_CLI_PATH" governance report --target "<amber.workspace-root>/my-project" --json

# 或通过 API（integration :8088，60s 超时）
curl -X GET "http://localhost:8088/governance/amber/report?workspaceRoot=my-project"

# 返回 Result<AmberGovernanceReport>，data 为 CLI 2.1.0 的 --json 输出解析结果：
# {
#   "code": 200,
#   "message": "success",
#   "data": {
#     "target": "<解析后的工作空间目录>",
#     "generatedAt": "2026-12-16T08:53:15.571Z",
#     "productValueLoop": "Assess repo -> Score risks -> ...",
#     "decision": "warn",
#     "scores": {
#       "governance": 68, "evidence": 100, "continuity": 80,
#       "safety": 90, "maintenance": 100, "overall": 86
#     },
#     "summary": {
#       "features": 0, "featureEvidence": 0, "readinessFindings": 5,
#       "staleDocs": 0, "maintenanceErrors": 0
#     },
#     "readiness": {
#       "decision": "warn",
#       "findings": [
#         {"severity": "warning", "id": "missing-governance-doc",
#          "message": "Governance document is missing: .amber/governance/POLICY.md",
#          "file": ".amber/governance/POLICY.md"}
#       ],
#       "sections": {...}
#     },
#     "maintenance": {...},
#     "workflowEffectiveness": {...},
#     "memoryChannelMix": null,
#     "attemptMetrics": {...},
#     "nextActions": [
#       {"id": "lifecycle-verify", "severity": "medium", "why": "...",
#        "command": "node scripts/amber.js session verify ...",
#        "expectedOutcome": "...", "blocks": ["product-loop", "next-command"],
#        "finding": "Record session verification"}
#     ],
#     "errors": [],
#     "warnings": ["Governance document is missing: .amber/governance/POLICY.md"],
#     "text": "Amber Governance Report: ..."
#   }
# }
```

> 字段与 amber-protocol 2.1.0 `governance report --json` 对齐（`nextActions` 为对象数组）。

## 典型工作流

### 工作流 1: 单次执行的治理审查

```bash
# 1. Agent 执行（agent-engine :8084；请求体包含 tenantId 与 prompt）
curl -X POST http://localhost:8084/agents/1/execute \
  -H "Content-Type: application/json" \
  -d '{"tenantId": "1", "prompt": "Add login feature"}'
# → Result<SfAgentExecution>，data.id 即 executionId（示例记为 123）

# 2. 等待执行完成（SSE：GET /agents/{agentId}/executions/{execId}/events?token=...，
#    或查询 GET /agents/{agentId}/executions/{execId}/snapshot）

# 3. 导出治理元数据（integration :8088，需要 X-Tenant-Id）
curl -X POST "http://localhost:8088/governance/amber/export/123?workspaceRoot=my-project" \
  -H "X-Tenant-Id: 1"

# 4. 生成治理报告
curl -X GET "http://localhost:8088/governance/amber/report?workspaceRoot=my-project"

# 5. 人工审查报告，决定是否部署
```

### 工作流 2: 批量导出与分析

```bash
# 导出最近 11 次执行
for id in {100..110}; do
  curl -X POST "http://localhost:8088/governance/amber/export/$id?workspaceRoot=my-project" \
    -H "X-Tenant-Id: 1"
done

# 生成（基于该工作空间的）治理报告
curl -X GET "http://localhost:8088/governance/amber/report?workspaceRoot=my-project"

# 识别高风险执行（查看返回的 risks 字段）
```

### 工作流 3: 生成移交包

```bash
# 场景：将 Agent 的工作成果移交给另一个团队

# 1. 导出相关执行
curl -X POST "http://localhost:8088/governance/amber/export/200?workspaceRoot=my-project" \
  -H "X-Tenant-Id: 1"

# 2. 生成 handoff bundle（60s 超时）
curl -X POST "http://localhost:8088/governance/amber/handoff-bundle?workspaceRoot=my-project"

# 返回 Result<AmberHandoffBundleResult>，data.bundlePath 为 CLI 报出的 bundle 目录
# （经校验位于 amber.workspace-root 内），data.warnings 为未阻止写出 bundle 的检查失败项：
# {
#   "code": 200,
#   "message": "success",
#   "data": {
#     "bundlePath": "<amber.workspace-root>/my-project/.amber/handoff/latest",
#     "warnings": ["session-handoff.md is missing."]
#   }
# }

# CLI 2.1.0 在缺少 session-handoff.md 等检查项时会写出 bundle 但以退出码 1 结束，
# 集成仍视为成功并把未通过的检查项放入 warnings。
# 该端点返回的是 bundle 目录路径而非 ZIP 文件流；请按返回路径读取/复制文件。
```

### 工作流 4: 审计与自检

```bash
# 运行 audit（CLI: audit --target <dir> --summary，30s 超时）
curl -X GET "http://localhost:8088/governance/amber/audit?workspaceRoot=my-project"
# 返回 Result<String>，data 为 CLI 合并后的原始文本输出

# 运行 doctor（CLI: doctor --target <dir> --json，30s 超时）
curl -X GET "http://localhost:8088/governance/amber/doctor?workspaceRoot=my-project"
# 返回 Result<AmberDoctorResult>，CLI 退出码 1（存在 FAIL 检查项）仍正常返回：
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

## 前端集成示例

> **前置条件**：当前 `schemaplexai-gateway/src/main/resources/application.yml` 只把 `/integration/**` 路由到 integration（:8088），没有 `/governance/**` 路由；前端 Vite 开发代理也只把 `/api` 转发到网关（:8080）。下面示例假设已为网关新增 `/governance/**` 路由、为该路由配置同源代理，并走同一网关鉴权（`JwtAuthFilter` 会剥离客户端自带的 `X-Tenant-Id` 并按 JWT 重新注入，因此**不要**在前端手动设置 `X-Tenant-Id`）。在配置网关路由前，只能在开发/受信网络内直接访问 integration `:8088`。

```tsx
// src/pages/AgentExecution/ExecutionDetail.tsx

import { Button, Card, message, Modal } from 'antd';
import { ExportOutlined, FileTextOutlined } from '@ant-design/icons';
import { useState } from 'react';

const AMBER_WORKSPACE = 'my-project';

export const ExecutionDetail = ({ execution }) => {
  const [exportLoading, setExportLoading] = useState(false);
  const [reportVisible, setReportVisible] = useState(false);
  const [governanceReport, setGovernanceReport] = useState(null);

  const handleExport = async () => {
    setExportLoading(true);
    try {
      const res = await fetch(
        `/governance/amber/export/${execution.id}?workspaceRoot=${encodeURIComponent(AMBER_WORKSPACE)}`,
        { method: 'POST' }
      );
      const body = await res.json();
      if (body.code !== 200) {
        throw new Error(body.message || 'Export failed');
      }
      message.success(`Exported to ${body.data.sessionDir}`);
      await loadGovernanceReport();
    } catch (error) {
      message.error('Export failed: ' + error.message);
    } finally {
      setExportLoading(false);
    }
  };

  const loadGovernanceReport = async () => {
    try {
      const res = await fetch(
        `/governance/amber/report?workspaceRoot=${encodeURIComponent(AMBER_WORKSPACE)}`
      );
      const body = await res.json();
      if (body.code !== 200) {
        throw new Error(body.message || 'Failed to load report');
      }
      setGovernanceReport(body.data);
      setReportVisible(true);
    } catch (error) {
      message.error('Failed to load report: ' + error.message);
    }
  };

  return (
    <Card title={`Execution #${execution.id}`}>
      {/* 执行详情... */}

      <div style={{ marginTop: 16 }}>
        <Button
          icon={<ExportOutlined />}
          onClick={handleExport}
          loading={exportLoading}
        >
          Export to Amber
        </Button>

        {governanceReport && (
          <Button
            icon={<FileTextOutlined />}
            onClick={() => setReportVisible(true)}
            style={{ marginLeft: 8 }}
          >
            View Governance Report
          </Button>
        )}
      </div>

      {/* 治理报告 Modal */}
      <Modal
        title="Governance Report"
        open={reportVisible}
        onCancel={() => setReportVisible(false)}
        footer={null}
        width={800}
      >
        {governanceReport && (
          <div>
            <h3>Readiness Score: {governanceReport.readinessScore}</h3>

            <h4>Risks:</h4>
            <ul>
              {(governanceReport.risks ?? []).map((risk, i) => (
                <li key={i}>{risk}</li>
              ))}
            </ul>

            <h4>Next Actions:</h4>
            <ul>
              {(governanceReport.nextActions ?? []).map((action, i) => (
                <li key={i}>{action}</li>
              ))}
            </ul>
          </div>
        )}
      </Modal>
    </Card>
  );
};
```

## 常见问题

### Q1: Amber 会影响 SchemaPlexAI 的执行性能吗？

**A**: 导出是手动触发的同步 REST 调用，运行在 integration 服务（:8088）中，不在 agent 执行路径/线程内；它只读三张表（`sf_agent_execution`、`sf_agent_execution_log`、`sf_agent_execution_snapshot`）并写入 `amber.workspace-root` 内的文件，不会阻塞正在进行的 Agent 执行。调用方会等待导出请求返回。

### Q2: 我可以只使用 Amber 的部分功能吗？

**A**: 可以。各端点彼此独立：
- 最小使用：只调用 `POST /governance/amber/export/{executionId}`，手动查看导出文件
- 仅治理报告：在已安装 Amber CLI 后调用 `GET /governance/amber/report`
- 其他：`handoff-bundle`、`audit`、`doctor` 分别按需调用；后三者与 `report` 一样依赖外部 Amber CLI

### Q3: Amber 导出的文件会占用多少空间？

**A**: 占用取决于 `sf_agent_execution_log` 的行数与快照大小（未做实测统计）。集成不会自动清理 `.amber/sessions/`，需要自行按需清理；当前版本没有“超过 30 天自动清理”策略。

### Q4: 可以自定义 Amber 的路由和阶段映射吗？

**A**: 当前路由名是常量 `ROUTE_NAME = "agent-execution"`，阶段映射在 `AmberGovernanceExporter.mapToAmberStage()` 中；修改后需同步单元测试。例如现有映射：

```java
private String mapToAmberStage(String state) {
    return switch (state) {
        case "QUEUED", "INITIALIZING" -> "init";
        case "READY", "THINKING" -> "plan";
        case "TOOL_CALLING", "OBSERVATION" -> "implement";
        case "GATE_BLOCKED" -> "gate";
        case "PAUSED" -> "review";
        case "COMPLETED" -> "complete";
        case "FAILED" -> "failed";
        default -> "unknown";
    };
}
```

说明：`AmberExecutionRow` 只读投影了有限列，当前实现没有按执行元数据区分路由的逻辑；若要按元数据区分，需先扩展 `AmberExecutionMapper` 的只读 SQL 与投影，并同步测试。

### Q5: Amber Protocol 的版本兼容性如何？

**A**: 建议通过 `AMBER_CLI_PATH` 锁定到具体版本的 Amber Protocol 安装路径。升级前运行现有单元测试，并在真实 Amber CLI 与真实数据库下补充集成验证（当前仓库只有 Mockito 单元测试，尚无真实 CLI/真实库验证）。

## 边界与未验证事项

- **只读 / 单向**：导出器与只读 Mapper 只有 SELECT，没有写库能力；Amber 仅做只读分析，不介入执行决策。
- **租户过滤**：integration 服务没有注册 MyBatis-Plus 租户拦截器，3 条查询都显式带 `tenant_id = #{tenantId}`（`Long`，对应 `BIGINT`）与 `deleted = 0`；导出要求租户 ID 为纯数字。
- **目录边界**：所有路径受 `amber.workspace-root`（默认 `${user.dir}/.amber-workspaces`）约束，拒绝 `..` 逃逸、根外绝对路径与路径中的符号链接分量；会话目录名由清理后的 `conversationId`（或回退的 `executionId`）生成。
- **网关信任边界**：控制器不校验 JWT，只绑定 `X-Tenant-Id`（若已有租户上下文则必须一致）并恢复原上下文；网关 `JwtAuthFilter` 会剥离客户端同名头并按 JWT 注入。由于当前网关没有 `/governance/**` 路由，直连 `:8088` 时必须依靠网络隔离，不能直接暴露给不可信调用方。
- **未验证**：本指南基于已合并实现（master `268513b` / PR #16）和代码阅读整理。现有自动化验证只有 3 个 Mockito 单元测试类（mock Mapper + `@TempDir`）：`AmberGovernanceExporterTest`（8 个用例）、`AmberExportControllerTest`（2 个）、`AmberWorkspaceGuardTest`（10 个），共 20 个用例于 2026-12-15 运行通过。**尚未**在真实 PostgreSQL 数据上验证三张表查询，也**尚未**在真实 Amber CLI 下验证 `governance report`、`handoff bundle`、`audit`、`doctor` 的输出格式与报告内容。

## 下一步

- 阅读完整设计文档：`docs/designs/amber-governance-integration.md`
- 查看 API 文档：integration 服务（默认端口 8088）的 Knife4j 页面 `http://localhost:8088/doc.html`
- 运行单元测试：

  ```bash
  mvn -pl schemaplexai-integration -am \
    -Dtest=AmberGovernanceExporterTest,AmberExportControllerTest,AmberWorkspaceGuardTest \
    -Dsurefire.failIfNoSpecifiedTests=false test
  ```

- 探索 Amber Protocol 更多功能：[Amber CLI Reference](https://github.com/Bandersnatch0x/amber-protocol/blob/master/docs/CLI_REFERENCE.md)

## 获取帮助

- 提交 issue：SchemaPlexAI 相关问题 → 本项目 issue tracker
- Amber Protocol 问题 → [Amber Protocol Issues](https://github.com/Bandersnatch0x/amber-protocol/issues)
- 查看示例：`schemaplexai-integration/src/test/java/com/schemaplexai/integration/amber/`
