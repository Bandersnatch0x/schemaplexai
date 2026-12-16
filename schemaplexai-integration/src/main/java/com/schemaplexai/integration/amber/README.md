# Amber Protocol 治理集成 - README

## 概述

本模块提供 SchemaPlexAI 与 [Amber Protocol](https://github.com/Bandersnatch0x/amber-protocol) 的集成，实现治理元数据导出和分析能力。

**重要原则**：
- Amber 是**治理层工具**，不是执行 runtime
- 数据流是**单向的**：SchemaPlexAI → Amber（导出元数据）
- Amber 只做**只读分析**，不控制 SchemaPlexAI 的执行

**模块归属与边界**：
- 代码位于 `schemaplexai-integration` 模块，由 integration 服务（端口 8088）承载；
  不依赖 `schemaplexai-agent-engine`，避免模块环。
- 导出只读取 `sf_agent_execution`、`sf_agent_execution_log`、
  `sf_agent_execution_snapshot` 三张表，查询显式带 `tenant_id = #{tenantId}`
  （BIGINT，Long 绑定）与 `deleted = 0`；integration 服务没有注册 MyBatis-Plus
  租户拦截器，必须依赖该显式条件。
- 所有工作空间路径以配置 `amber.workspace-root` 为允许根，规范化后拒绝 `..`
  逃逸、根外绝对路径与路径中的符号链接分量；会话输出目录只由清理后的
  conversationId/executionId 生成。

## 架构

```
┌────────────────────────────────────────────────┐
│          Amber Protocol (治理层)                │
│  - 只读分析                                     │
│  - 治理报告                                     │
│  - 移交包生成                                   │
└────────────────────────────────────────────────┘
                      ▲
                      │ 元数据导出 (单向)
                      │
┌────────────────────────────────────────────────┐
│      SchemaPlexAI Agent Runtime (执行层)        │
│  - 自治执行                                     │
│  - 状态机驱动                                   │
│  - 沙箱隔离                                     │
└────────────────────────────────────────────────┘
```

## 核心组件

### 1. AmberGovernanceExporter
导出 SchemaPlexAI 执行记录为 Amber 治理格式。执行记录、时间线日志与最新快照
分别来自 integration 模块内的只读 Mapper（`AmberExecutionMapper`），不引入
agent-engine 的实体与 Mapper。

生成的目录结构：
```
.amber/
└── sessions/
    └── schemaplex-{conversationId}/
        ├── manifest.json      # 会话元数据
        ├── timeline.jsonl     # 执行时间线
        └── evidence/          # 证据目录
            ├── final-output.json
            └── summary.md
```

### 2. AmberGovernanceService
调用外部 Amber CLI 进行治理分析（对齐 amber-protocol 2.1.0 的输出格式与退出码语义）。

支持的命令：
- `governance report --json` - 生成治理报告（`decision` / `scores` / `readiness` / `nextActions` 对象数组）
- `handoff bundle` - 生成移交包；CLI 写出 bundle 但检查项未过（退出码 1）时仍视为成功并附带 `warnings`
- `audit --summary` - 审计元数据完整性（原始文本）
- `doctor --json` - 返回结构化检查结果（`checks` / `errors` FAIL 列表 / `warnings`），退出码 1 属于正常检查结果

### 3. AmberExportController
REST API 端点（integration 服务，默认端口 8088）。

| 端点 | 方法 | 说明 |
|------|------|------|
| `/governance/amber/export/{executionId}` | POST | 导出执行记录（需要网关受信标记 + `X-Tenant-Id`） |
| `/governance/amber/report` | GET | 生成治理报告 |
| `/governance/amber/handoff-bundle` | POST | 生成移交包 |
| `/governance/amber/audit` | GET | 运行审计 |
| `/governance/amber/doctor` | GET | 运行 doctor |

所有端点都接受可选查询参数 `workspaceRoot`：相对路径基于允许根解析，绝对路径
必须位于允许根内，留空则使用配置根目录。

### 4. AmberWorkspaceGuard
目录边界守卫：解析并校验工作空间与 `.amber/sessions/{session-id}` 输出目录，
拒绝越界路径。

## 配置

```yaml
amber:
  # Amber 允许的工作空间根目录，默认 ${user.dir}/.amber-workspaces
  workspace-root: ${user.dir}/.amber-workspaces

integration:
  gateway:
    # 网关注入的 X-Gateway-Trust-Token 共享密钥；未配置时拒绝携带 X-Tenant-Id 的请求（401）
    trust-token: ${INTEGRATION_GATEWAY_TRUST_TOKEN:}
```

### 网关受信约定

`integration` 服务不直接信任 `X-Tenant-Id`。网关完成认证后必须剥离客户端自带的
`X-Tenant-Id` 与 `X-Gateway-Trust-Token`，并在转发到 `/integration/**` 时注入
`X-Gateway-Trust-Token: ${INTEGRATION_GATEWAY_TRUST_TOKEN}`。服务端用常量时间比较
校验该标记，通过后才读取 `X-Tenant-Id` 绑定租户上下文；缺省未配置共享密钥时默认拒绝。

## 安装

### 前置条件

1. **Node.js 20+**
   ```bash
   node --version  # v20.x.x 或更高
   ```

2. **Amber Protocol**
   ```bash
   git clone https://github.com/Bandersnatch0x/amber-protocol.git
   cd amber-protocol
   npm install
   ```

3. **环境变量**（可选）
   ```bash
   export AMBER_CLI_PATH=/path/to/amber-protocol/scripts/amber.js
   ```

   如果不设置，默认假设 `scripts/amber.js` 在当前目录。

## 使用示例

### 场景一：导出单次执行

```bash
# 1. SchemaPlexAI 正常执行 agent
curl -X POST http://localhost:8082/agent/execute \
  -H "Content-Type: application/json" \
  -d '{
    "agentId": 1,
    "prompt": "Implement user authentication"
  }'

# 返回: {"executionId": 12345}

# 2. 导出为 Amber 格式（经网关调用，网关按 JWT 注入 X-Tenant-Id 与 X-Gateway-Trust-Token）
curl -X POST "http://localhost:8080/integration/governance/amber/export/12345?workspaceRoot=demo-project" \
  -H "Authorization: Bearer <token>"

# 返回:
# {
#   "executionId": 12345,
#   "sessionDir": "<amber.workspace-root>/demo-project/.amber/sessions/schemaplex-conv-12345",
#   "workspaceRoot": "<amber.workspace-root>/demo-project",
#   "fileCount": 4,
#   "message": "Execution exported successfully to Amber format"
# }
```

### 场景二：生成治理报告

```bash
# 在导出后，调用 Amber CLI 分析
curl -X GET "http://localhost:8088/governance/amber/report?workspaceRoot=demo-project"

# 返回 Result<AmberGovernanceReport>，data 为 CLI 2.1.0 --json 输出（节选）：
# {
#   "decision": "warn",
#   "scores": {
#     "governance": 68, "evidence": 100, "continuity": 80,
#     "safety": 90, "maintenance": 100, "overall": 86
#   },
#   "readiness": {"decision": "warn", "findings": [...], "sections": {...}},
#   "nextActions": [
#     {"id": "lifecycle-verify", "severity": "medium", "why": "...",
#      "command": "node scripts/amber.js session verify ...",
#      "expectedOutcome": "...", "blocks": ["product-loop", "next-command"],
#      "finding": "Record session verification"}
#   ],
#   "errors": [],
#   "warnings": ["..."],
#   "text": "Amber Governance Report: ..."
# }
```

### 场景三：生成 handoff bundle

```bash
# 生成移交包
curl -X POST "http://localhost:8088/governance/amber/handoff-bundle?workspaceRoot=demo-project"

# 返回 Result<AmberHandoffBundleResult>:
# {
#   "bundlePath": "<amber.workspace-root>/demo-project/.amber/handoff/latest",
#   "warnings": ["session-handoff.md is missing."]
# }

# CLI 2.1.0 在检查项未通过时仍写出 bundle（退出码 1），集成视为成功并附带 warnings。
# Bundle 包含 session-summary.md / next-actions.md / risks.md / recovery-commands.md /
# verification-evidence.md / README.md / manifest.json。
```

### 场景四：运行审计

```bash
# 验证元数据完整性
curl -X GET "http://localhost:8088/governance/amber/audit?workspaceRoot=demo-project"

# 返回 (文本格式):
# Audit Summary:
#   ✓ .amber/sessions/ exists
#   ✓ 3 sessions found
#   ✓ All manifests valid
#   ⚠ Warning: 1 session missing evidence

# 运行 doctor（CLI: doctor --target <dir> --json）
curl -X GET "http://localhost:8088/governance/amber/doctor?workspaceRoot=demo-project"

# 返回 Result<AmberDoctorResult>，CLI 退出码 1（存在 FAIL 检查项）仍正常返回：
# {
#   "classification": {"type": "unharnessed-target-repo", "evidence": []},
#   "checks": [{"name": "Required harness files", "passed": false, "detail": "20 missing",
#               "remedy": "amber init --target ..."}],
#   "errors": ["Missing required file: AGENTS.md", "..."],
#   "warnings": []
# }
```

## 与前端集成

在执行详情页添加"Export to Amber"按钮：

```typescript
// src/pages/AgentExecution/ExecutionDetail.tsx

import { Button, message } from 'antd';

const exportToAmber = async (executionId: number) => {
  try {
    const res = await axios.post(`/governance/amber/export/${executionId}`, null, {
      params: { workspaceRoot: 'demo-project' }
    });

    message.success('Exported to Amber: ' + res.data.sessionDir);

    // 可选：立即生成治理报告
    const report = await axios.get('/governance/amber/report', {
      params: { workspaceRoot: 'demo-project' }
    });
    
    console.log('Governance Report:', report.data);
  } catch (error) {
    message.error('Export failed: ' + error.message);
  }
};

// 在 UI 中渲染
<Button onClick={() => exportToAmber(execution.id)}>
  Export to Amber
</Button>
```

## 状态映射

### SchemaPlexAI 状态 → Amber 状态

| SchemaPlexAI State | Amber Status |
|-------------------|--------------|
| COMPLETED | complete |
| FAILED, TIMEOUT | failed |
| QUEUED, INITIALIZING, READY | in_progress |
| 其他 | in_progress |

### SchemaPlexAI 状态 → Amber 阶段

| SchemaPlexAI State | Amber Stage |
|-------------------|-------------|
| QUEUED, INITIALIZING | init |
| READY, THINKING | plan |
| TOOL_CALLING, OBSERVATION | implement |
| GATE_BLOCKED | gate |
| PAUSED | review |
| COMPLETED | complete |
| FAILED | failed |

## 故障排查

### 问题 1: Amber CLI 超时

**现象**：
```
IOException: Amber CLI timed out after 60s
```

**解决**：
- 检查 Amber CLI 是否可执行：`node /path/to/amber.js --version`
- 增加超时时间（在 `AmberGovernanceService` 中修改 `waitFor` 参数）
- 检查工作空间目录是否过大（影响分析速度）

### 问题 2: Amber CLI 找不到

**现象**：
```
IOException: Cannot run program "node"
```

**解决**：
- 确认 Node.js 已安装：`node --version`
- 设置环境变量：`export AMBER_CLI_PATH=/full/path/to/amber.js`
- 检查 PATH 是否包含 Node.js

### 问题 3: 导出的 JSON 格式不正确

**现象**：
Amber CLI 报告 schema 验证失败

**解决**：
- 运行单元测试：`mvn test -Dtest=AmberGovernanceExporterTest`
- 检查 Amber Protocol 版本（建议使用最新版）
- 对比生成的 manifest.json 与 Amber 的 schema 文件

## 性能考虑

- **导出频率**：建议仅在执行完成后导出，避免频繁调用
- **清理策略**：定期清理超过 30 天的 `.amber/sessions/`
- **并发控制**：每个 execution 独立目录，无并发冲突
- **CLI 超时**：默认 60s，可根据工作空间大小调整

## 路线图

- [x] Phase 1: 基础导出（manifest, timeline, evidence）
- [x] Phase 2: CLI 集成（report, handoff, audit）
- [ ] Phase 3: 前端展示（治理报告 UI）
- [ ] Phase 4: 持续治理（定期导出、聚合报告）

## 参考资料

- [Amber Protocol GitHub](https://github.com/Bandersnatch0x/amber-protocol)
- [Amber Operating Manual](https://github.com/Bandersnatch0x/amber-protocol/blob/master/docs/wiki/AMBER_AGENT_OPERATING_MANUAL.md)
- [Amber CLI Reference](https://github.com/Bandersnatch0x/amber-protocol/blob/master/docs/CLI_REFERENCE.md)
- [SchemaPlexAI Agent Runtime Design](../../../../../../../../docs/designs/agent-runtime-task-board.md)

## License

MIT
