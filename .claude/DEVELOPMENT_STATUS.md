<!-- AUTO-GENERATED: gen-dev-status.sh at 2026-05-09T17:44:24Z -->
<!-- 手工更新：2026-12-16 由维护流程改写（自动生成 Stop hook 已在 PR #12 停用）；保留首行标记以满足 docs lint。 -->

# Development Status — 2026-12-16

## Recently Merged

以下为 2026-12-15 至 2026-12-16 合入 master 的变更（均为 merge commit 合并）。

### Spec 治理（PR #11–#15）

- **PR #11** spec-governance-fixes2 — Spec 治理批次：草稿守卫、RBAC、乐观锁、审计与发布门禁
- **PR #12** chore/stop-hook-manual — 停用 DEVELOPMENT_STATUS.md 自动生成 Stop hook
- **PR #13** fix/tenant-field-fill — 修复 BaseEntity 租户与审计字段在 PostgreSQL 上的填充缺陷
- **PR #14** fix/spec-tenant-conditions — 移除重复的手写租户条件
- **PR #15** feat/spec-review-semantics — in_review 成为真实状态（submitForReview），回滚限定到活跃来源状态

真库验证已完成：乐观锁、版本唯一约束、租户拦截器、RBAC 端到端链路、Spec 生命周期完整链路（见 Orca items 203–218）。

### Amber（harness）集成（PR #16–#18）

- **PR #16** fix/amber-integration-compile — 新增 Amber 治理导出模块（不引入 agent-engine 循环依赖），加固工作区符号链接与租户绑定，覆盖导出租户与路径边界测试
- **PR #17** docs/amber-integration-sync — Amber 治理集成文档与已合并实现对齐（[设计文档](docs/designs/amber-governance-integration.md)、[快速开始](docs/guides/amber-governance-quickstart.md)）
- **PR #18** fix/amber-tenant-binding — Amber 租户绑定要求受信网关标记（X-Gateway-Trust-Token），伪造 X-Tenant-Id 请求头被拒绝，补测试证明

### UI 测试（PR #19）

- **PR #19** test/login-page-smoke-spec — 新增登录页 e2e smoke spec（Playwright）

## Deployment Notes

- gateway 与 integration 通过共享环境变量 `INTEGRATION_GATEWAY_TRUST_TOKEN` 建立受信关系（配置键 `integration.gateway.trust-token`，默认空值拒绝）；两端需配置同一值，轮换时同步更新并滚动重启。

## Active Changes

| Change | Phases | Status |
|--------|--------|--------|
| agent-engine-core-completion | Propose Spec Design Plan | proposed |
| v1-release-readiness | Propose Spec - Plan | draft |
| v1-test-fixes-and-coverage | Propose Spec - Plan | draft |
| ui-alignment | - Spec Design Plan | unknown |
| agents-sdk-2026-alignment | - - - Plan | unknown |
| core-ai-engine-design | - - - - | unknown |
| hybrid-mode-integration | - - - - | unknown |
| wiki-gaps-completion | - - - - | unknown |

## Recent Decisions

- **cursor-sdk-to-opensandbox** (已批准) — ADR-002-cursor-sdk-to-opensandbox.md
- **tool-call-parsing-strategy** (accepted) — ADR-004-tool-call-parsing-strategy.md
- **jwt-key-rotation-sla** (已批准) — ADR-011-jwt-key-rotation-sla.md
- **cost-analytics-v1-short-path** (已批准) — ADR-012-cost-analytics-v1-short-path.md
- **notification-v1-channel-reduction** (已批准) — ADR-013-notification-v1-channel-reduction.md
- **agent-engine-flyway-schema-owner** (已批准) — ADR-014-agent-engine-flyway-schema-owner.md
- **approval-domain-module-ownership** (已批准) — ADR-015-approval-domain-module-ownership.md
- **event-driven-architecture-outbox-inbox** (已批准) — ADR-016-event-driven-architecture-outbox-inbox.md
- **mybatis-plus-optimistic-locking-execution-concurrency** (已批准) — ADR-017-mybatis-plus-optimistic-locking-execution-concurrency.md

## Links

- [Specs](docs/specs/) | [Plans](docs/plans/) | [Designs](docs/designs/)
- [Amber 集成设计](docs/designs/amber-governance-integration.md) | [Amber 快速开始](docs/guides/amber-governance-quickstart.md)
- [Wiki Index](wiki/index.md) | [Change Log](wiki/log.md) | [Active Areas](wiki/active-areas.md)
- [Decisions](docs/decisions/) | [Standards](docs/standards/)
