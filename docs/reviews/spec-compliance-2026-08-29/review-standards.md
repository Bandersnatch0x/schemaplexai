# SchemaPlexAI 代码评审报告 — Standards 轴（编码标准符合性）

- **评审对象**:分支 `worktree-spec-compliance-fix` 自合并基 `6e0c781`(含)之后的全部提交(共 45 个提交,`git log --oneline 6e0c781..HEAD`,Spec 合规修复批 901–929)
- **改动规模**:约 230 个文件,+17,407 / −1,133 行(`git diff --stat 6e0c781..HEAD`)
- **标准依据**:仓库根 `AGENTS.md`「开发规范」节(包名规范、代码分层规范、API 规范)与「安全考量」节(禁止硬编码密钥、外部调用必须超时降级、租户隔离全链路)
- **评审方法**:全部 findings 基于对实际代码的逐文件实读(新增文件全读、修改文件读 diff + 上下文);测试代码(`src/test/**`)不受分层规范约束,已排除;先排除"标准本身不适用"的情形再定性
- **评审日期**:2026-08-29(评审轴:Standards;Spec 轴另见同目录其他报告)
- **评审人**:Qoder code-review(Standards 轴)

---

## 一、总览

### 结论摘要

| 严重度 | 数量 |
|--------|------|
| Critical | 0 |
| High | 1 |
| Medium | 3 |
| Low | 6 |
| **合计** | **10** |

| 类别 | 编号 |
|------|------|
| 硬违规(5) | ST-01、ST-02、ST-03、ST-04、ST-08 |
| 判断分歧(5) | ST-05、ST-06、ST-07、ST-09、ST-10 |

总体评价:本批修复的**标准遵循质量整体较高**。包名规范 100% 符合;所有新增/改动的 Controller 均返回 `Result<T>` 且使用 `@RequiredArgsConstructor`;所有映射到完整列集表的新实体均继承 `BaseEntity` + `@TableName` + `tenant_id`;CRUD Service 均符合 `IService`/`ServiceImpl` 模式;全部改动过的 `application.yml` 的密钥均经环境变量注入;全部新增外部调用路径均已加超时与降级。唯一 High 级问题是 ops 模块新增预算告警端点的租户隔离缺失(该模块历史上未注册租户拦截器,属"旧缺口 + 新端点"叠加)。

### 合规基线(实读确认)

以下标准项已逐条抽查并确认合规(抽样证据):

1. **包名规范** — 全部新增类落在模块根包规范内(`com.schemaplexai.agent.config.*` / `.agent.engine.*` / `.workflow.*` / `.spec.*` / `.quality.*` / `.ops.*` / `.task.*` / `.context.*` / `.gateway.*` / `.system.*` / `.web.*` / `.integration.*`),无越界。
2. **Entity 分层** — `SfSpecChange`(spec/entity/SfSpecChange.java:21)、`AiModelPrice`(ops/entity/AiModelPrice.java:23)、`SfNotification`(Boolean read 与 DDL 03 对齐)、`SfWorkflowInstance`(新增 4 字段)、`SfSpec`(新增 `@Version` 乐观锁,SfSpec.java:31)均继承 `BaseEntity` + `@TableName`,tenant_id 由基类携带。
3. **Mapper 分层** — 绑定实体的新 Mapper 全部继承 `BaseMapperX<T>`:`AgentExecutionStatsMapper`(agent-config/mapper/AgentExecutionStatsMapper.java:13)、`AiModelPriceMapper`、`SfSpecChangeMapper`。
4. **Service 分层** — CRUD 服务符合规范:`WorkflowInstanceService extends IService` / `WorkflowInstanceServiceImpl extends ServiceImpl`(workflow/service/impl/WorkflowInstanceServiceImpl.java:33);Spec 系列同。
5. **Controller 规范** — 实读 9 个新增/改动 Controller(`AgentConfigController`、`InternalMilvusSyncController`、`RagController`、`WorkflowInstanceController`、`BudgetController`、`NotificationController`、`ExecutionWebController`、`SpecController`、`SpecVersionController`),全部 `Result<T>` + `@RequiredArgsConstructor`。
6. **异常规范** — 业务失败路径实读样本(`GitIntegrationService`、`WorkflowInstanceServiceImpl`、`HttpMilvusSyncRequestHandler`、`IntegrationCredentialEncryptor`、`BudgetServiceImpl`)全部使用 `BaseException` + `ResultCode`。
7. **常量规范** — MQ 发布方(`CostRecordedEventPublisher`、`QualityCheckEventPublisher`、`BudgetAlertNotifier`)统一使用 `CommonConstants.EXCHANGE_SCHEMAPLEXAI` / `RK_*`;租户头统一使用 `CommonConstants.HEADER_TENANT_ID`(context/web/TenantContextFilter.java:36、agent-config TenantContextInterceptor.java:27)。
8. **Redis Key 规范** — 新代码使用 `TenantRedisKeyResolver`(`CaffeineRedisTenantValidator.java:55`、`TenantCacheSyncer.java:44`),与 `CommonConstants` 中 Redis 常量已标注的废弃指引一致。
9. **分页返回体** — `PageResult`(model/dto/PageResult.java)字段 `records/total/current/size/pages` 与文档化分页返回体一致;`SpecController.page`、`WorkflowInstanceController.page` 使用 `PageParam`(current/size,默认 1/10)合规。
10. **外部调用超时降级**(安全考量第 3 条)— 本批新增/修复的**每一条**外部调用路径均有界:
    - integration RestTemplate connect/read 30s(IntegrationConfig.java,可配)
    - git CLI `waitFor(timeout) + destroyForcibly` + `REQUEST_TIMEOUT` BaseException(GitIntegrationService,`GIT_TERMINAL_PROMPT=0` 防交互挂起)
    - workflow HTTP 节点 read 30s / connect 5s(HttpNodeExecutor.java:88-93);AI_MODEL 节点 read 300s / connect 10s;SCRIPT 节点 60s 超时熔断 + `future.cancel(true)`(ScriptNodeExecutor.java:79-89)
    - task→context HTTP connect 5s / read 300s(ContextServiceClientConfig.java:21-26)
11. **密钥管理** — 实读全部改动过的 `application.yml`(gateway/context/quality/spec/task/integration):密钥一律 `${VAR:?required}` 或 `${VAR:}` 环境变量注入;全 diff 扫描未发现主代码硬编码凭据(命中的凭据字面量全部位于 `src/test/` 测试文件,标准不适用)。

---

## 二、Findings 表

| 编号 | 严重度 | 类别 | 标准条目 | 位置(证据) | 一句话描述 |
|------|--------|------|----------|--------------|------------|
| ST-01 | High | 硬违规 | 租户隔离(全链路 / DAO 自动过滤) | `schemaplexai-ops/src/main/java/com/schemaplexai/ops/controller/BudgetController.java:27-29` + `NotificationServiceImpl.java:104-112` | 新增预算告警端点 `tenantId` 参数可省略,省略时返回**全部租户**的告警;ops 模块无租户拦截器也无租户上下文装配 |
| ST-02 | Medium | 硬违规 | API 规范(分页参数 `current`/`size`,默认 1/10) | `schemaplexai-web/.../NotificationController.java:32-33`、`ExecutionWebController.java:44-45`(本批 926 改动) | 分页参数名为 `page` 而非 `current`,size 默认 20 而非 10;本批修改了这两个签名(加校验)却未对齐命名 |
| ST-03 | Medium | 硬违规 | 常量使用 `CommonConstants` | `schemaplexai-quality/.../QualityVerdictPublisher.java:36` + `schemaplexai-agent-engine/.../QualityVerdictConsumer.java:63-65` | 新路由键 `sf.quality.verdict` 未入 `CommonConstants`,在两个模块各自定义字面量常量,靠注释"Must match"维持脆弱耦合;AGENTS.md MQ Topic 表亦未收录 |
| ST-04 | Medium | 硬违规(有先例缓解) | 禁止硬编码密钥 / 密钥经环境变量注入 | `schemaplexai-integration/.../IntegrationCredentialEncryptor.java:57-63` | 主密钥缺省时回退到**代码内字面量** `"dev-only-...-secret-do-not-use-in-prod!"`,仅 warn 不失败;与 `JwtSecretStartupValidator` 对 JWT_SECRET 的 fail-fast 不对称 |
| ST-05 | Low | 判断分歧 | Mapper 必须继承 `BaseMapperX<T>` | `agent-config/.../ChatMessageTokenMapper.java:18`、`spec/.../SpecAuthMapper.java:18` | 无实体绑定的注解式聚合/联表 Mapper 无法泛型化继承 `BaseMapperX`;代码以显式 `tenant_id` 谓词 + 拦截器双保险并文档化 |
| ST-06 | Low | 判断分歧 | Entity 必须继承 `BaseEntity` | `agent-config/.../entity/SfAgentExecution.java:20-22` | 只读投影实体不继承 `BaseEntity`;理由(表无 `created_by`/`updated_by`)已核对 `02-init-schema-agent.sql:62-78` DDL 属实 |
| ST-07 | Low | 判断分歧 | Service 接口继承 `IService` / 实现继承 `ServiceImpl` | `AgentStatsService.java:35`、`SpecChangeTracker.java:27`、`BudgetAlertNotifier.java:39`、`TokenUsageRecorder.java:34` 等 | 非实体 CRUD 的领域服务为朴素 `@Service`/`@Component`;与仓库存量惯例一致(全仓约 70+ 个同形态服务),标准条文对非 CRUD 服务的适用性未界定 |
| ST-08 | Low | 硬违规(轻微/存量) | 异常统一使用 `BaseException` | `GitIntegrationService.executeGitCommandInDir`(非零退出码处 `throw new RuntimeException(...)`) | 内部抛出原始 `RuntimeException`,外层捕获后包装为 `BaseException(TOOL_EXECUTION_FAILED)`;该行为合并基前已存在,本批保留 |
| ST-09 | Low | 判断分歧 | 异常统一使用 `BaseException` | `agent-engine/.../tool/parser/ToolCallParseException.java:12` | 新异常类直接继承 `RuntimeException`;但仓库存量已有同形态领域异常先例(`A2aProtocolException`、`ToolExecutionAuditException`、`SubAgentQuotaExceededException`、common 的 `ManifestParseException`) |
| ST-10 | Low | 判断分歧 | 租户隔离 | `schemaplexai-task/.../mapper/MilvusReconciliationMapper.java:7-12,28-41` | 跨租户对账查询,`@Mapper` Javadoc 显式记录偏离理由(对账作业需扫全租户,下发消息自带 tenantId 且消费侧强制);属文档化设计偏离 |

---

## 三、Findings 详述

### ST-01 — ops 预算告警端点租户隔离缺失【High / 硬违规】

**证据**:
- `BudgetController.java:27-29`(本批提交 `37d1de3`,issue 921 新增):
  ```java
  @GetMapping("/alerts")
  public Result<List<SfNotification>> listAlerts(@RequestParam(required = false) String tenantId) {
      return Result.success(notificationService.listBudgetAlerts(tenantId));
  }
  ```
- `NotificationServiceImpl.java:104-112`:`tenantId` 为空时**不追加任何租户条件**,返回全租户 `BUDGET_ALERT` 通知。
- 结构性缺口:`grep -rln MybatisPlusInterceptor */src/main/java` 仅命中 7 个模块,**不含 `schemaplexai-ops`**;ops 模块亦无任何读取 `X-Tenant-Id` 写入 `TenantContextHolder` 的 Filter/Interceptor(`grep` 确认 main 源码中零处装配)。

**违反的标准**:「租户隔离:DAO 层已配置 TenantLineInterceptor,自动过滤租户数据」「多租户:从 Gateway 到 DAO 全链路租户隔离」。

**影响**:任何通过网关认证的任意租户用户,可省略 `tenantId` 读取全平台预算告警(含各租户预算水位、阈值、用量),或指定他人租户 ID 定向读取。端点亦无任何角色/权限校验。

**缓解因素(定性时已考虑)**:① 存量 `listBudgetsByTenant(@RequestParam String tenantId)`(合并基 BudgetController.java:79)已有"租户由客户端传参"的先例,本批是沿用而非首创;② ops 模块承担跨租户分析职能(`BudgetAlertJob` 本就扫描全租户预算),可能隐含"运营/管理端"用途——但代码中没有任何管理角色约束支撑该解读;③ 端点位于网关认证之后。

**建议**:
1. 端点改为从网关注入的 `X-Tenant-Id`(经 `TenantContextHolder`)取租户,不接受客户端参数;如确有跨租户运营视图需求,另建带管理角色校验(`@PreAuthorize`)的显式端点。
2. 为 ops 模块补注册 `MybatisPlusInterceptor`(`TenantLineInnerInterceptor` + `PaginationInnerInterceptor`),与其他 7 个模块对齐(可参照本批为 web 模块新增的 `schemaplexai-web/.../config/MyBatisPlusConfig.java`)。

---

### ST-02 — web 模块分页参数命名/默认值偏离 API 规范【Medium / 硬违规】

**证据**:
- `NotificationController.java:32-33`:`@RequestParam(defaultValue = "1") Integer page`(参数名 `page`),`size` 默认 `20`。
- `ExecutionWebController.java:44-45`:同。
- 本批提交 `086e302`(issue 926)恰好修改了这两处签名(新增 `@Min/@Max` 边界校验与 `@Validated`),但未对齐参数命名。
- 对照组:`PageParam`(common/page/PageParam.java)为 `current` 默认 1、`size` 默认 10;`SpecController.page`(spec/controller/SpecController.java:59-62)与 `WorkflowInstanceController.page`(workflow/controller/WorkflowInstanceController.java:56-59)均用 `PageParam`,合规。

**违反的标准**:「分页请求参数:`current`(默认 1)、`size`(默认 10)」。

**影响**:同一平台两套分页契约(`page`/`current`),前端需按端点区分;默认 size 20 与文档 10 不一致。返回体侧 `IPage`/`PageResult` 字段已对齐文档,故仅请求侧偏离。

**建议**:将参数更名为 `current`、默认值改 10(或统一改走 `PageParam` 绑定);若因前端兼容需要保留 `page`,应同时在 AGENTS.md API 规范中登记为显式例外。

---

### ST-03 — 新 MQ 路由键 `sf.quality.verdict` 游离于 `CommonConstants` 之外【Medium / 硬违规】

**证据**:
- `QualityVerdictPublisher.java:36`(quality,本批新增):`public static final String RK_QUALITY_VERDICT = "sf.quality.verdict";`
- `QualityVerdictConsumer.java:63-65`(agent-engine,本批新增):`/** Must match QualityVerdictPublisher.RK_QUALITY_VERDICT in schemaplexai-quality. */ static final String RK_QUALITY_VERDICT = "sf.quality.verdict";` —— 注释自认跨模块字面量耦合。
- `CommonConstants.java:34-44` 收录了全部 9 个既有 `RK_*` 键,但无 `RK_QUALITY_VERDICT`;AGENTS.md「消息队列 Topic」表同样未收录(该批的文档提交 `0f521bc` 修正了其他漂移,此键仍遗漏)。

**违反的标准**:「常量:使用 `CommonConstants`」(CommonConstants 即路由键的单一权威出处)。

**影响**:发布方与消费方靠人工维持字面量一致,任一侧改名即静默断链(消息进无人消费的队列);文档化 Topic 清单失真。

**建议**:在 `CommonConstants` 增加 `RK_QUALITY_VERDICT = "sf.quality.verdict"`,两处改为引用;同步更新 AGENTS.md MQ Topic 表。

---

### ST-04 — 集成加密主密钥的代码内字面量回退【Medium / 硬违规(有先例缓解)】

**证据**:`IntegrationCredentialEncryptor.java:57-63`(本批提交 `fad2188` 新增):
```java
if (masterSecret == null || masterSecret.isBlank()) {
    log.warn("No integration master secret configured — using fallback (DEV ONLY). ...");
    this.masterSecret = "dev-only-integration-fallback-secret-do-not-use-in-prod!";
}
```
`application.yml`(integration)绑定为 `master-secret: ${INTEGRATION_MASTER_SECRET:}` —— 缺省为空,即触发回退。

**违反的标准**:「密码、Token、密钥等通过环境变量注入」「禁止在代码中硬录数据库密码或 API Key」。此处密钥字面量直接写死在生产代码路径中,且保护的是 Git 访问令牌 / OAuth token 的 AES-256-GCM 主密钥——回退态下所有租户共享一个公开可见的密钥,租户级密钥隔离(`deriveKey` 按 tenantId 派生)形同虚设。

**不对称对照**:`JwtSecretStartupValidator`(common/security/JwtSecretStartupValidator.java:38-54)对 `JWT_SECRET` 缺失/过短采取**启动即失败**;集成主密钥缺失仅 warn。

**缓解因素**:仓库存量已有完全相同的模式(`agent-engine/.../memory/TenantKeyService.java:47-48`,早于本批),本批是复刻既有惯例;且回退伴随显著 warn 日志。

**建议**:与 `JwtSecretStartupValidator` 对齐,缺省即启动失败(或至少提供 `integration.encryption.allow-dev-fallback` 显式开关,默认 false);把 `TenantKeyService` 一并纳入同一治理。

---

### ST-05 — 注解式聚合 Mapper 未继承 `BaseMapperX`【Low / 判断分歧】

**证据**:
- `ChatMessageTokenMapper.java:18-21`:`@Select` 聚合查询,无实体类型可绑定,直接声明为朴素接口;Javadoc(13-16 行)说明显式 `tenant_id` 谓词 + 拦截器叠加、缺租户上下文时零行返回的失败闭合设计。
- `SpecAuthMapper.java:18-37`:跨治理表的只读 RBAC 联表查询,同样无实体;Javadoc 说明双重租户过滤。

**分歧点**:标准条文「Mapper 必须继承 `BaseMapperX<T>`」预设了实体映射场景;`BaseMapperX<T>` 的泛型约束使纯聚合/联表查询在技术上无法继承。两处实现均以更强的显式租户谓词补偿,且 `AgentStatsService.parseTenantId` 对非法租户上下文做了降级。**建议修订标准条文**为"绑定实体的 Mapper 必须继承 `BaseMapperX<T>`;注解式查询 Mapper 必须显式携带租户谓词或书面说明豁免理由"。

---

### ST-06 — 只读投影实体不继承 `BaseEntity`【Low / 判断分歧】

**证据**:`SfAgentExecution.java:17-22`(本批新增,issue 927):Javadoc 声明不继承 `BaseEntity` 的原因是 `sf_agent_execution` 表无 `created_by`/`updated_by` 列。已核对 `02-init-schema-agent.sql:62-78`:该表确无这两列;若强行继承基类,`FieldFill.INSERT` 会对不存在列赋值导致 SQL 失败。实体仍携带 `tenantId`、`@TableLogic deleted`,并经 `AgentExecutionStatsMapper extends BaseMapperX` 享受租户拦截器。

**分歧点**:属"标准与 DDL 现实冲突"下的合理偏离,理由已文档化。建议标准增补"跨模块只读投影实体可按表实际列集裁剪基类字段,须书面注明理由"。

---

### ST-07 — 非 CRUD 领域服务不走 `IService`/`ServiceImpl`【Low / 判断分歧】

**证据**:本批新增 `AgentStatsService`(多 Mapper 聚合)、`SpecChangeTracker`(审计组件)、`BudgetAlertNotifier`(通知分发)、`TokenUsageRecorder`(用量采集)、`TenantCacheSyncer`(缓存同步)等均为朴素 `@Service`/`@Component`。全仓基线:115 个 `@Service` 类中约 70+ 个不继承 `ServiceImpl`(含合并基前既有的 `ExecutionAdmissionService`、`ApprovalService` 等)。

**分歧点**:标准第 3 条的 `IService/ServiceImpl` 模式以"单实体 CRUD"为前提;对聚合、编排、适配类服务不适用。本批实现与仓库存量惯例完全一致,不计为违规,但标准条文应明确适用边界。

---

### ST-08 — git 命令非零退出码处抛原始 `RuntimeException`【Low / 硬违规(轻微/存量保留)】

**证据**:`GitIntegrationService.executeGitCommandInDir`:`throw new RuntimeException("Git command failed with exit code " + exitCode)`。

**定性**:违反「异常统一使用 `BaseException`」,但:① 该行在合并基前已存在,本批重构同方法时保留;② 语义为内部控制流信号,所有公开方法的出口均已包装为 `BaseException(TOOL_EXECUTION_FAILED)`。顺手可修:改为 `BaseException(ResultCode.TOOL_EXECUTION_FAILED, ...)`。

---

### ST-09 — `ToolCallParseException` 直接继承 `RuntimeException`【Low / 判断分歧】

**证据**:`agent-engine/.../tool/parser/ToolCallParseException.java:12`(本批新增,issue 905)。

**分歧点**:与 ST-08 同涉「统一使用 `BaseException`」条文,但仓库存量已有 4 个同形态领域异常(`A2aProtocolException`、`ToolExecutionAuditException`、`SubAgentQuotaExceededException`,以及 common 模块自己的 `ManifestParseException`)。该异常携带结构化字段 `providerName`、用于状态机的精确失败路由,是"领域异常"而非"业务错误码异常"。计为判断分歧;若团队决定收紧条文,应同时治理存量 4 例。

---

### ST-10 — task 模块跨租户对账查询【Low / 判断分歧】

**证据**:`MilvusReconciliationMapper.java:7-12` Javadoc 显式记录:"task 模块刻意不注册租户拦截器;每日对账作业跨租户修复文档,每条下发消息自带 tenantId,消费侧强制(TenantMqFilter + 租户作用域的 context-service 调用)"。配套实现已核实:`HttpMilvusSyncRequestHandler.java:35-39` 对空 `tenantId` 失败闭合;`ContextServiceClient.java:37,59` 每次调用显式携带 `X-Tenant-Id`。

**分歧点**:跨租户读是后台对账作业的固有需求,偏离有书面理由且下游逐层补偿;与 ST-01 的本质区别在于它不在 HTTP 请求面暴露、且有完整的租户再注入链。计为文档化设计偏离。

---

## 四、总结论

**Standards 轴判定:基本合规,存在 1 个 High 级缺口需在合并前处置。**

1. **必须处置(合并前)**:ST-01 —— ops 预算告警端点改为服务端租户作用域(或显式管理角色端点),并为 ops 模块补注册租户/分页拦截器。该问题是全批唯一可能直接造成跨租户数据暴露的标准偏离。
2. **建议处置(合并前或紧随其后)**:ST-02(分页参数对齐,趁本批已触碰该签名)、ST-03(路由键收编进 `CommonConstants` + 文档)、ST-04(主密钥缺失改启动失败或显式开关)。
3. **标准修订建议**(源自判断分歧类):AGENTS.md「代码分层规范」宜补三条适用边界——①注解式无实体 Mapper 的租户谓词要求;②只读投影实体的基类裁剪豁免;③`IService`/`ServiceImpl` 仅约束单实体 CRUD 服务。这三处分歧的实现本身均有合理理由且带文档化说明,不是代码缺陷,而是标准条文覆盖不足。
4. **正面结论**:包名、`Result<T>`/`@RequiredArgsConstructor`、`BaseEntity`/`@TableName`、`BaseMapperX`、`BaseException`、`CommonConstants`、Redis Key 解析器、分页返回体、密钥环境变量注入、外部调用超时降级(含 git CLI / HTTP / LLM / 脚本四类路径)等核心条目,在本批约 70+ 个后端主代码改动文件上未发现系统性偏离;前端改动(`agent-engine.ts`、`Cockpit/index.tsx`)亦未引入已知前端安全缺陷模式(无 JWT 入 URL)。

---

*报告生成:Qoder code-review(Standards 轴)。证据文件路径均相对于仓库根;行号以 HEAD(`d40eb89`)为准。*
