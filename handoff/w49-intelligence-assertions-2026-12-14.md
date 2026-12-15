# W49 · 情报对照清单：可测断言（2026-12-14）

只出清单：未改代码、未引依赖、未改 Runtime、未提交、未推送。本文件是本次唯一写入。

- **来源**：`KeelBase-Private/notes/CTO每周例会/2026-12-13.md` §16（情报决定）→ `KeelBase-Intelligence/Weekly/KeelBase-Intelligence-Weekly-2026-12-12.md`（第 006 期，E0）。
- **判据**：每条四要素齐（断言 / 反向证伪 / 落点 / 现状）；反向证伪 = 拿掉修复、注入坏值或改错字段后，断言必须变红。
- **不做的边界**：只能靠重写 Runtime 或新增依赖才能测的，标「不做」并写原因（§4），不算 W49 任务。
- **只登记不认领**：需宿主 / TS / 契约仓的，进 §5 指针，不冒充 4J 任务。

## 0. 一页结论

16 条断言：**已有测试 6**、**部分覆盖 5**（A-3/A-4/I-1/I-2/M-1）、**无覆盖 4**（A-1/M-3/M-4/M-6）、**仅声明边界 1**（M-5）。
优先级：先补 A-1（审批参数绑定）与 M-3（跨信任域纯数据）——两条都是「状态码全对、实现做错也不红」的类型。

---

## 1. 审批契约

**A-1 批准执行的是行上那组参数（请求体 / 目标参数绑定）**
- 情报：Intent-Bound 的 Tamarin 反例——签名不覆盖 request body 即可换用；Escrow/A2SI 的对象级 target 校验。
- 断言：确认行落下后，批准所执行的实参恒等于创建该行时的 `argsJson`；`POST /ai/confirmations/{token}` 只收 `decision`，多带任何字段都不改变被执行的参数。
- 证伪：把 `performApproval` 改为从请求上下文取参数，或给 `DecisionRequest` 加 `args` 并优先使用 ⇒ 批准后写入的对象/参数与提案不同，断言红。
- 落点：扩 `TwoPersonApprovalTest.theWholePathRunsOverHttp`——批准请求里多带一个指向**另一个客户**的 `customerId`，断言写入的仍是提案里的那个；或新增一例直接比 `parseArgs(row.getArgsJson())` 与工具实收。`mvn test`（`conformance` job 的 reactor）。代码锚：`GovernedExecutionEngine.java:547`。
- 现状：**结构成立、无断言**。`DecisionRequest` 只有 `decision`（`DecisionRequest.java:5`），列表投影里 `arguments` 只断言非空（`MyConfirmationsListTest.java:121`），未断言等值、也未断言它就是执行所用。

**A-2 单次消费（claim 先于执行）**
- 情报：SnapClaw 逐步骤 grant、Intent-Bound 单次消费、openclaw allow-once 去重。
- 断言：同一 token 两个并发批准，恰好一个 `executed`、另一个 409，工具只跑一次、副作用行只有一条。
- 证伪：把 `ConfirmationStore.claim` 改成先读后写（非条件更新）⇒ 两个线程都执行，副作用计数为 2，断言红。
- 落点：`TwoPersonApprovalTest.java:163`（`twoApproversAtOnceExecuteOnce`）、`ConfirmationConcurrencyTest`、`FailureSemanticsTest`（`replayedConfirmationTokenIsRejected`）。
- 现状：**已有测试**。

**A-3 撤销即停（裁决前撤销 / 超时后不得再执行）**
- 情报：SnapClaw「进入下一步前完全撤销」、AWS AgentCore（撤销不清上下文）、openclaw「撤销停止后续」。
- 断言：pending 行被 decline、offline 窗口到期转 timeout、或已被并发裁决后，任何 approve 路径都拒绝且不执行工具。
- 证伪：让 `claim` 接受非 `pending` 状态 ⇒ 超时行仍被执行，`written()` 非空，断言红。
- 落点：`TwoPersonApprovalTest.java:149`（decline）、`ConfirmationOfflineWindowTest`（sweep 转 timeout）、`FailureSemanticsTest`（重放）。
- 现状：**部分**。decline 与重放有断言；「timeout 行再 approve」只由 `claim` 的 `PENDING` 条件隐式保证，无显式断言。

**A-4 审批状态外置、可跨实例消费**
- 情报：Apache Maka「审批状态不得存执行器进程内」。
- 断言：pending 行落在数据库；第二个应用上下文能读到同一 token 并由所有者裁决，且只落一次。
- 证伪：把 pending 状态改成进程内 map ⇒ 第二个上下文看不到该 token，断言红。
- 落点：新增 `ConfirmationCrossProcessTest`（照 `ClaimReleaseCrossProcessTest` 的两进程模式）；`mvn test`。
- 现状：**部分**。JPA 行承载是结构事实、单进程并发已测；跨上下文未断言。

**A-5 effect 前先落链（attempted 先于执行）**
- 情报：AaOS「每个 effect 前写 hash-chained log」、Maka `CallerIntent`。
- 断言：工具执行的那一刻链上已有 `attempted` 行，结果行在其后；链仍 `verify().valid()`。
- 证伪：把 intent 行移到 `run` 之后写 ⇒ 工具运行时链上无 attempted 行，断言红。
- 落点：`AnAttemptIsRecordedBeforeTheToolRunsTest.java:111`、`AuditChainTest`。
- 现状：**已有测试**。

**A-6 无法判定即拒绝（fail-closed）**
- 情报：Intent-Bound `fail-closed`；MaxKB 沙箱 fail-open 作反例。
- 断言：未知审计动作词、未知策略工具、未知决策词一律拒绝且不落业务行；R5 恒 `blocked`。
- 证伪：把未知词当默认值写入或放行 ⇒ `AuditActionFailClosedTest` 与 `ConfirmationLifecycleTest`（`decisionVocabularyIsClosed`）红。
- 落点：`AuditActionFailClosedTest`、`GovernancePolicyStoreEnsureDisabledTest`（`anUnknownToolIsRefusedRatherThanStored`）、`ConfirmationLifecycleTest`。
- 现状：**已有测试**。附注：未知**风险级**走 `RiskLevel.java:41` 抛 `IllegalArgumentException`，不是受治理的 `BLOCK`（不执行、但入口会 500）；改成 BLOCK 需改 Runtime，按停止条件不做，登记为后续。

**A-7 框架能力边界（langchain4j 语义不越权）**
- 情报：langchain4j 1.25.0 把 approval / guardrails / compensation 做进框架；4J 须明确对齐还是自持。
- 断言：模型可见的工具定义只有名字、描述、声明参数，不含 `riskLevel` / `requiresConfirmation` / `revokeClass`；工具调用的执行只经引擎，回调不是第二条绕行路径。
- 证伪：在 `GovernedToolCallbacks` 把治理元数据塞进 schema，或让回调直接执行工具 ⇒ 断言红。
- 落点：`GovernedToolCallbacksTest`（`theModelIsShownTheNameAndTheDescriptionAndNothingElse`、`theCallbackIsNotASecondWayAroundTheEngine`）。
- 现状：**已有测试**。

---

## 2. 身份与撤销

**I-1 身份不可自报，claim 不能扩权**
- 情报：Self-Govern（39 个虚构身份挤进陪审团）、微软「每 agent 独立身份 + 可问责 owner」、AaOS「capabilities 只收缩」。
- 断言：请求头声明的 user id / role 不改变主体与角色；令牌里额外带 `role: admin` 也不改变角色与权限集（映射后只看本地目录）。
- 证伪：让 resolver 读 header 或 payload 里的 role / 权限 claim ⇒ 角色变 admin，断言红。
- 落点：`AuthenticationTest`（`aCallerCannotGrantItselfARoleOrNameAnotherUser`、`identityHeadersAloneNoLongerAuthenticate`）；新增一例用 `DelegationToken.sign` 签带 `role` 的 payload；`AuthorizationMappingTest`。
- 现状：**部分**。角色自报已测；令牌内 `role` claim 在结构上被丢弃（`DelegationToken.sign` 只写固定 claim），但无断言。

**I-2 令牌三重校验（aud / iss / exp）**
- 情报：WAG「一次信任 IdP、仅目标 MCP server 的令牌、45 秒 grant」。
- 断言：为另一 audience 签的令牌被拒 401（失败体带 expected/actual audience）；过期令牌被拒；`iss != keelbase` 被拒。
- 证伪：跳过 `aud` 比较或 `exp` 比较 ⇒ `AuthenticationTest` 与 `DelegationTokenTest` 红；把 `iss` 检查删掉 ⇒ 目前没有用例会红。
- 落点：`AuthenticationTest`（`aTokenForAnotherAudienceIsRefused`、`anExpiredTokenIsRefused`、`everyAuthenticationRefusalSaysWhatWhyAndNextStep`）；`DelegationTokenTest`。
- 现状：**部分**。`aud`/`exp` 有断言；`iss` 由 `DelegationToken.verify` 实现，但没有独立用例，向量里也没有 unknown-issuer 案例。边界：4J 只验证、不签发、不设 TTL 上限；45 秒是签发方（宿主/IdP）策略。

**I-3 第二人审批（delegation 自建边界）**
- 情报：WAG 明确 out of scope 用户委托 ⇒ 审批 delegation、请求人≠审批人必须自建；微软四要件。
- 断言：高影响动作需第二人；发起人不能批准自己的行；别人批准时写以发起人身份执行，行上记 approver。
- 证伪：去掉 `initiator ≠ approver` 守卫 ⇒ 自批通过，断言红。
- 落点：`TwoPersonApprovalTest.java:115`（自批被拒）、`:132`（以发起人身份执行）、`:149`（可拒不可批）。
- 现状：**已有测试**。

> 单独撤销一个令牌 / `jti` 单次消费：见 §4「不做」。

---

## 3. MCP

**M-1 声明是唯一授权来源（未声明不暴露；不由名字推断风险）**
- 情报：MCP v2.7.0 的 capability 轴、landing-rate 调查（没有部署能自动拿到修复）。
- 断言：① 服务端宣称但部署未声明的工具不进入注册表；② 名字像写的工具（`drop_everything`）若被声明为 R1，就不要求确认；名字像读的工具若被声明为 R3，就要求确认；③ 宿主装配（含 MCP）的同名工具不能顶替部署已有的工具。
- 证伪：① 把 `policy.grantFor` 的空值当默认放行；② 从工具名推导风险（含 `delete` 即 R3）⇒ 现有用例不会红（名字与声明一致），必须用「名字与声明相反」的判别用例才抓得到；③ 让同名注册覆盖已有项 ⇒ `ToolRegistryDynamicTest` 红。
- 落点：`McpDiscoveryAndPolicyTest.java:81`（未声明不暴露）；`:96`（声明决定是否问人，但名字与声明一致）；新增一例把两者写成相反。`McpToolOnTheSeamTest`（未声明工具注册失败）。`ToolRegistryDynamicTest.aHostAssembledToolCannotShadowTheDeployments`。
- 现状：**部分**。①③ 已有测试；② 只有「一致」的用例，没有判别性用例。

**M-2 写工具未批准前不触达服务端**
- 情报：MCP 对风险沉默；治理只能由运行时下游施加，不能由 server 自称。
- 断言：未获人工批准前，MCP 服务端没有收到写调用；批准之后才到达。
- 证伪：让适配器在 `execute` 前自判风险或直接调用 ⇒ `SERVER_SAW` 非空，断言红。
- 落点：`McpToolOnTheSeamTest.java:211`（`aWriteDoesNotReachTheServerBeforeAHumanApproves`）。
- 现状：**已有测试**。

**M-3 跨信任域只传纯数据**
- 情报：FrontMCP `_zod` 膜逃逸（CVSS 9.3）——交出 live 对象即可被读到宿主 `Function`。
- 断言：服务端 input schema 只被读成字符串属性名 / 类型 / required 布尔；属性名即使叫 `__proto__`、`constructor` 也只是惰性参数名；到模型手里的 schema 是纯 JSON，不含宿主对象。
- 证伪：让 `McpToolAdapter.parameters()` 直接持有或返回 `McpSchema.JsonSchema`，或对属性名做属性访问 ⇒ 类型/断言红。
- 落点：`McpDiscoveryAndPolicyTest` 新增一例（原型关键字作属性名）；`GovernedToolCallbacksTest`（模型面 schema 是纯 JSON）。
- 现状：**无覆盖**。现实现只读 `properties` 的标量字段，但没有断言把这条性质钉住。

**M-4 不在本地执行被处理对象里的配置**
- 情报：MCP v2.7.0 的 `filter` / `hook` / `gpg.program` 突破仓库隔离；`--yolo` 式参数注入翻转审批。
- 断言：`keelbase4j-mcp` 生产源码没有 `ProcessBuilder` / `Runtime.exec` / 脚本解释；工具参数原样交给服务端，运行时不在本地解释。
- 证伪：在适配器加入任何本地进程或脚本执行 ⇒ 静态闸红（当前源码 0 命中，但无闸）。
- 落点：新增 `scripts/check-mcp-no-local-exec.sh`，并入 `release-gate.sh` 一维；不进 `mvn test`。
- 现状：**无覆盖**。

**M-5 SDK 版本钉死、已知漏洞不静默**
- 情报：MCP v2.7.0「版本 pin + 缓存刷新 + capability 最小化」；landing-rate「没有一个能自动拿到 32 项修复」。
- 断言：`mcp-core` / `mcp-json-jackson2` 是精确版本；`dependency-scan` 扫到它们；`osv-scanner.toml` 的每条忽略有 ID、理由与修复条件。
- 证伪：把版本改成范围或 `LATEST` ⇒ 静态检查红；删掉忽略条目而不升版本 ⇒ `dependency-scan` 红。
- 落点：`keelbase4j-mcp/pom.xml:35`、`:40`；`dependency-scan` job；`osv-scanner.toml:22` / `:32`；建议新增 `scripts/check-mcp-pin.sh`（只读本地 pom）。
- 现状：**仅声明边界**。0.18.0 是精确版本，两条 GHSA（`GHSA-hv2w-8mjj-jw22`、`GHSA-8jxr-pr72-r468`）有理由；「必须精确」没有自动断言。

**M-6 未配置即不接线（默认关）**
- 情报：MCP 默认关（W48 复验）与 fail-closed。
- 断言：无 `keelbase.mcp.server-url` 时上下文没有 `mcpSyncClient`、没有 `mcp_*` 工具；配了但服务端不可达 ⇒ 启动失败，而不是「工具少了几件」。
- 证伪：去掉 `@ConditionalOnProperty`，或把连接失败吞掉 ⇒ 上下文出现 MCP bean，断言红。
- 落点：新增 `McpAbsentConfigurationTest`（`ApplicationContextRunner` 或 `@SpringBootTest(properties=...)`）。
- 现状：**无覆盖**。条件注册在 `McpToolAutoConfiguration.java:51`；「不可达即启动失败」只有注释声明。

---

## 4. 不做（停止条件触发，写明原因）

1. **逐步骤 grant / capabilities 只收缩**（SnapClaw / AaOS）——4J 没有 grant 生命周期这一层；要测得先造授权模型与状态机，属于重写 Runtime。可先由契约仓冻结 grant 形状，再排期。
2. **令牌 `jti` 单次消费 / 单独撤销**（WAG）——需契约仓给 `delegation-token-claims` 加 `jti`，再在 4J 加重放缓存与撤销表，并要宿主签发侧配合；只加测试证明不了。
3. **身份 / 凭证单独撤销**（WAG、微软四要件）——4J 只验 `exp/aud/iss`，撤销是 IdP / 宿主的职责；在 4J 自建撤销表会与宿主身份源分叉。
4. **`prompt_sha256` / 完整决策轨迹哈希**（Intent-Bound、Meta replay）——需契约仓先给审计行加字段，再改 Runtime 写入；当前 `evidence-signature-v1` 也没有 Java 发射器（`conformance/vectors/README.md:134` 已登记）。
5. **MCP 服务端二进制版本、配置缓存刷新、落地率**（v2.7.0 第二条轴）——部署 / 宿主侧的事实；4J 只能钉住 SDK，钉不到对端跑的是哪一版。

## 5. 需宿主 / TS / 契约仓测（只登记指针）

- MCP server 默认关的三路径 404/401、`ps_*` 8 工具治理绕过（W16/W48/W51）→ 宿主。
- MCP 服务端版本 pin、配置缓存、capability 双清单 → 宿主 / 部署。
- WAG「一次信任 IdP、45 秒 grant、per-workload 标识」→ 宿主 IdP 适配器；不是 4J。
- 审批 delegation、step-up 重验（WAG 明确留给使用者）→ TS 主实现 / 主仓协议；4J 只落 ADR-0018 的第二人审批。
- 新增契约形状（`jti`、prompt 摘要、逐步骤 grant）→ 契约仓先落向量，本仓只消费。
- 证据包发射器（`evidence-signature-v1` 的 Java 消费）→ 新能力，先立项，不作为断言。

## 6. 读数边界

情报原文是 E0（二手/声明），论文数字均未独立复现；本清单只把机制转成「我们实现的可证伪性质」，不引用其数字作预算。每条断言的落点都是本仓已有测试或明确的新增点，没有「应加强」类条目。
