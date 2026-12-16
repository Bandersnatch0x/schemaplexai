---
topic: amber-integration-summary
stage: proposal
version: v1.0
status: 已与实现同步
created_at: 2026-09-01
updated_at: 2026-12-16
---

# Amber Protocol 治理集成 - 总结文档

> 本文档为 SchemaPlexAI 与 Amber Protocol 集成的完整总结，涵盖架构决策、实现清单和关键结论。

## 执行摘要

经过深入分析，确定了 **frige (SchemaPlexAI)** 与 **Amber Protocol** 的正确集成方式：

### ✅ 推荐方案：治理层集成（单向元数据导出）

**核心原则**：
- Amber 作为**外部治理工具**，不作为 runtime 嵌入
- SchemaPlexAI 保持完全自主的 agent 执行能力
- 数据流是**单向的**：SchemaPlexAI → Amber（导出元数据）
- Amber 只做**只读分析**（audit, governance report, handoff bundle）

### ❌ 不推荐方案：将 Amber 作为 Agent Runtime

**根本性冲突**：

| SchemaPlexAI 需求 | Amber 产品边界 | 结论 |
|------------------|---------------|------|
| 动态 agent 委派 | `Not allowed: Live subagent runner invocation` | ❌ 冲突 |
| 自动任务编排 | `Not allowed: Scheduled loop execution` | ❌ 冲突 |
| 沙箱自动执行 | `Not allowed: Automatic target project command execution` | ❌ 冲突 |
| 异步状态机驱动 | `session start --mode autonomous` → exit 1 | ❌ 冲突 |

---

## 架构对比

### 当前架构（错误方向）

```
┌──────────────────────────┐
│  frige Agent Runtime     │  ← 试图让 Amber 在这里
│  (execution layer)       │     （违反 Amber 产品边界）
└──────────────────────────┘
```

### 正确架构（分层协作）

```
┌────────────────────────────────────────────────┐
│          Amber Protocol (治理层)                │
│  - 只读分析 (audit, doctor)                     │
│  - 治理报告 (governance report)                 │
│  - 移交包生成 (handoff bundle)                  │
└────────────────────────────────────────────────┘
                      ▲
                      │ 元数据导出 (单向，异步)
                      │
┌────────────────────────────────────────────────┐
│      SchemaPlexAI Agent Runtime (执行层)        │
│  - 自治执行 (AgentExecutionEngine)              │
│  - 状态机驱动 (11 states + handlers)            │
│  - 沙箱隔离 (OpenSandbox + VNC + Playwright)    │
│  - 任务编排 (Task Board + CoordinatorAgent)     │
└────────────────────────────────────────────────┘
```

---

## 实现清单

### ✅ 已完成的产物

#### 1. 设计文档
- `docs/designs/amber-governance-integration.md` - 完整架构设计
- `docs/guides/amber-governance-quickstart.md` - 5 分钟上手指南

#### 2. Java 实现
- `AmberGovernanceExporter.java` - 元数据导出核心
- `AmberGovernanceService.java` - CLI 调用服务
- `AmberExportController.java` - REST API
- `AmberSessionManifest.java` - 会话清单 DTO
- `AmberTimelineEvent.java` - 时间线事件 DTO
- `AmberGovernanceReport.java` - 治理报告 DTO
- `AmberExportResult.java` - 导出结果 DTO

#### 3. 测试
- `AmberGovernanceExporterTest.java` - 单元测试（覆盖核心场景）

#### 4. 文档
- `schemaplexai-integration/src/main/java/com/schemaplexai/integration/amber/README.md` - 模块 README

### 📂 文件结构

```
frige/
├── docs/
│   ├── designs/
│   │   └── amber-governance-integration.md          # 架构设计
│   └── guides/
│       └── amber-governance-quickstart.md           # 快速开始
│
└── schemaplexai-integration/
    └── src/
        ├── main/java/com/schemaplexai/integration/amber/
        │   ├── AmberGovernanceExporter.java         # 导出器
        │   ├── AmberGovernanceService.java          # CLI 服务
        │   ├── AmberExportController.java           # REST API
        │   ├── AmberSessionManifest.java            # DTO
        │   ├── AmberTimelineEvent.java              # DTO
        │   ├── AmberGovernanceReport.java           # DTO
        │   ├── AmberExportResult.java               # DTO
        │   └── README.md                            # 模块文档
        │
        └── test/java/com/schemaplexai/integration/amber/
            └── AmberGovernanceExporterTest.java     # 单元测试
```

---

## 核心 API

### 1. 导出执行记录

```bash
POST /governance/amber/export/{executionId}
Content-Type: application/json

{
  "workspaceRoot": "/path/to/project"
}

# 返回:
{
  "executionId": 12345,
  "sessionDir": "/path/to/project/.amber/sessions/schemaplex-conv-xxx",
  "workspaceRoot": "/path/to/project",
  "fileCount": 3,
  "message": "Execution exported successfully to Amber format"
}
```

### 2. 生成治理报告

```bash
GET /governance/amber/report?workspaceRoot=/path/to/project

# 返回 (Result<AmberGovernanceReport>，对齐 amber-protocol 2.1.0):
{
  "code": 200,
  "message": "success",
  "data": {
    "decision": "warn",
    "scores": {"governance": 68, "evidence": 100, "continuity": 80,
               "safety": 90, "maintenance": 100, "overall": 86},
    "readiness": {"decision": "warn", "findings": [], "sections": {}},
    "nextActions": [{"id": "lifecycle-verify", "severity": "medium", "why": "...",
                     "command": "...", "expectedOutcome": "...",
                     "blocks": ["product-loop"], "finding": "..."}],
    "errors": [],
    "warnings": [],
    "text": "Amber Governance Report: ..."
  }
}
```

### 3. 生成 handoff bundle

```bash
POST /governance/amber/handoff-bundle?workspaceRoot=/path/to/project

# 返回 (Result<AmberHandoffBundleResult>):
{
  "code": 200,
  "message": "success",
  "data": {
    "bundlePath": "/path/to/project/.amber/handoff/latest",
    "warnings": ["session-handoff.md is missing."]
  }
}
```

### 4. 运行审计

```bash
GET /governance/amber/audit?workspaceRoot=/path/to/project

# 返回 (文本):
Audit Summary:
  ✓ .amber/sessions/ exists
  ✓ 3 sessions found
  ...
```

---

## 关键设计决策

### ADR: 采用单向元数据导出而非双向集成

| 项目 | 内容 |
|------|------|
| **背景** | 考虑过将 Amber 作为 SchemaPlexAI 的 runtime，但发现产品边界冲突 |
| **决策** | Amber 仅作为外部治理工具，SchemaPlexAI 单向导出元数据 |
| **理由** | ① Amber 明确禁止 live dispatch/autonomous execution<br>② SchemaPlexAI 已有完整 runtime（AgentExecutionEngine + OpenSandbox）<br>③ 治理与执行分层符合关注点分离<br>④ 控制优先级：Governance (1) vs Execution (7) |
| **影响** | SchemaPlexAI 保持独立演进，Amber 可选安装，无运行时依赖 |
| **替代方案** | 将 Amber 作为 runtime（被否决：架构倒置，违反 Amber ADR-0001/0005） |

---

## 状态映射

### SchemaPlexAI → Amber 状态

| SchemaPlexAI State | Amber Status | Amber Stage |
|-------------------|--------------|-------------|
| QUEUED | in_progress | init |
| INITIALIZING | in_progress | init |
| READY | in_progress | plan |
| THINKING | in_progress | plan |
| TOOL_CALLING | in_progress | implement |
| OBSERVATION | in_progress | implement |
| GATE_BLOCKED | in_progress | gate |
| PAUSED | in_progress | review |
| COMPLETED | complete | complete |
| FAILED | failed | failed |
| TIMEOUT | failed | failed |

---

## 实施路线图

### Phase 1: 基础导出（2 周）✅

- [x] 实现 `AmberGovernanceExporter`
- [x] 实现数据模型（DTO）
- [x] 实现 `AmberExportController` REST API
- [x] 单元测试：验证导出的 JSON 符合 Amber schema

### Phase 2: CLI 集成（1 周）

- [ ] 部署测试环境并安装 Amber CLI
- [ ] 集成测试：在真实 workspace 中运行 Amber CLI
- [ ] 错误处理：CLI 超时、解析失败等边界情况

### Phase 3: 前端展示（2 周）

- [ ] 在执行详情页添加"Export to Amber"按钮
- [ ] 展示治理报告（readiness score, risks, next actions）
- [ ] 下载 handoff bundle 功能
- [ ] SSE 实时反馈导出进度

### Phase 4: 持续治理（可选）

- [ ] 定期任务：每日导出已完成的执行记录
- [ ] 聚合治理报告：多次执行的综合分析
- [ ] Amber 策略配置：`.amber/governance/rules.json` 定制
- [ ] 治理看板：可视化 readiness trends

---

## 前置条件

### 环境要求

1. **Node.js 20+**
   ```bash
   node --version  # v20.19.0 或更高
   ```

2. **Amber Protocol**
   ```bash
   git clone https://github.com/Bandersnatch0x/amber-protocol.git
   cd amber-protocol
   npm install
   node scripts/amber.js --version
   ```

3. **环境变量**（可选）
   ```bash
   export AMBER_CLI_PATH=/opt/amber-protocol/scripts/amber.js
   ```

---

## 性能与容量

| 指标 | 估算值 | 说明 |
|------|--------|------|
| 单次导出耗时 | 50-200ms | 取决于步骤数量 |
| 导出文件大小 | 10-50 KB | 每次执行 |
| CLI 调用超时 | 60s | 可配置 |
| 并发导出 | 无限制 | 每个 execution 独立目录 |
| 磁盘占用增长 | ~1 MB/天 | 假设每天 20 次执行 |

**建议**：
- 定期清理超过 30 天的 `.amber/sessions/`
- 对于高频执行场景，考虑异步导出队列

---

## 风险与缓解

| 风险 | 影响 | 缓解措施 | 状态 |
|------|------|---------|------|
| Amber CLI 进程超时 | 中 | 60s 超时 + `destroyForcibly()` | ✅ 已实现 |
| Amber schema 变更 | 低 | 版本锁定 + 单元测试 | ✅ 已实现 |
| 大量执行导出磁盘占用 | 中 | 清理策略（保留 30 天） | 📋 待实现 |
| 并发导出冲突 | 低 | 独立 session 目录 | ✅ 架构保证 |
| CLI 路径配置错误 | 中 | 环境变量 fallback + 错误日志 | ✅ 已实现 |

---

## 与其他模块的集成

### 1. 与 Agent Engine 的集成
- **读取执行记录**：`SfAgentExecutionMapper.selectById()`
- **读取执行步骤**：`SfAgentExecutionStepMapper.selectByExecutionId()`
- **无写入操作**：完全只读，不影响执行状态

### 2. 与 Task Board 的集成（未来）
- 在任务完成后自动触发导出
- 在看板上显示治理报告徽章

### 3. 与 Quality 模块的集成（未来）
- 将 Amber 的 risks 输入到 Quality 门禁
- AWAITING_REVIEW 阶段运行 Amber audit

---

## 验收标准

| 编号 | 验收项 | 验证方式 | 状态 |
|------|--------|---------|------|
| AC-1 | 导出 manifest.json 符合 Amber schema | JSON Schema 验证通过 | ✅ 单元测试 |
| AC-2 | timeline.jsonl 包含所有执行步骤 | 行数 = `sf_agent_execution_step` 记录数 | ✅ 单元测试 |
| AC-3 | 导出后可被 Amber CLI 识别 | `amber audit --target .` 成功运行 | 📋 待集成测试 |
| AC-4 | 治理报告返回 JSON 格式 | API 返回 `decision`/`scores`/`nextActions` 等 2.1.0 字段 | ✅ 真实 CLI 冒烟 |
| AC-5 | handoff bundle 返回路径与告警 | 输出含 bundle 路径即成功（退出码 1 附 warnings） | ✅ 真实 CLI 冒烟 |
| AC-6 | 单元测试覆盖率 ≥ 80% | `mvn test` 覆盖核心逻辑 | ✅ 已完成 |

---

## 下一步行动

### 立即行动（Phase 1 完成后）

1. **部署测试环境**
   ```bash
   # 在测试服务器上安装 Amber Protocol
   cd /opt
   git clone https://github.com/Bandersnatch0x/amber-protocol.git
   cd amber-protocol
   npm install
   ```

2. **运行集成测试**
   ```bash
   # 启动 SchemaPlexAI
   mvn spring-boot:run -pl schemaplexai-web
   
   # 执行一次 agent
   curl -X POST http://localhost:8082/agent/execute ...
   
   # 导出并验证
   curl -X POST http://localhost:8082/governance/amber/export/1
   node /opt/amber-protocol/scripts/amber.js audit --target /tmp/workspace
   ```

3. **完善文档**
   - 在 SchemaPlexAI 主 README 中添加 Amber 集成说明
   - 更新 API 文档（Knife4j）

### 短期规划（2-4 周）

- [ ] 前端 UI：执行详情页集成
- [ ] 异步导出队列（避免阻塞 API）
- [ ] 清理策略：定期删除旧会话
- [ ] 监控指标：导出成功率、耗时

### 长期规划（1-3 个月）

- [ ] 治理看板：可视化 readiness trends
- [ ] 自动化流程：执行完成 → 自动导出 → 自动生成报告
- [ ] 策略定制：项目级 `.amber/governance/rules.json`
- [ ] 与 CI/CD 集成：在部署前检查治理报告

---

## 关键结论

### ✅ 应该做的

1. **将 Amber 作为外部治理工具**，导出元数据进行只读分析
2. **保持 SchemaPlexAI 的执行自主性**，不让 Amber 介入运行时
3. **单向数据流**：SchemaPlexAI → Amber（导出元数据）
4. **分层架构**：执行层（SchemaPlexAI） + 治理层（Amber）

### ❌ 不应该做的

1. **不将 Amber 作为 agent runtime 嵌入**（违反 Amber 产品边界）
2. **不让 Amber 控制 SchemaPlexAI 的执行**（架构倒置）
3. **不依赖 Amber 的 session/route 机制驱动执行**（Amber 是治理层，不是编排层）
4. **不在运行时调用 Amber CLI**（只在导出和分析时调用）

### 🎯 核心价值

通过这种集成方式，SchemaPlexAI 获得了：

- **可审计性**：完整的执行元数据和时间线
- **可移交性**：标准化的 handoff bundle
- **风险可见性**：治理报告识别潜在问题
- **灵活性**：Amber 可选安装，不影响核心功能

同时保持了：

- **执行自主性**：SchemaPlexAI 完全控制 agent 运行时
- **技术独立性**：不受 Amber 版本和 API 变化影响
- **性能**：导出是异步的，不阻塞执行

---

## 参考资料

- [Amber Protocol GitHub](https://github.com/Bandersnatch0x/amber-protocol)
- [Amber Operating Manual](https://github.com/Bandersnatch0x/amber-protocol/blob/master/docs/wiki/AMBER_AGENT_OPERATING_MANUAL.md)
- [Amber CLI Reference](https://github.com/Bandersnatch0x/amber-protocol/blob/master/docs/CLI_REFERENCE.md)
- SchemaPlexAI Agent Runtime Design: `docs/designs/agent-runtime-task-board.md`
- Amber 治理集成设计: `docs/designs/amber-governance-integration.md`
- 快速开始指南: `docs/guides/amber-governance-quickstart.md`

---

**文档版本**: v0.1  
**创建日期**: 2026-09-01  
**作者**: AI Assistant  
**审查状态**: 待审查
