# FP-11 destination binding — design and boundary (2026-12-08) / FP-11 目的地绑定的设计与边界（2026-12-08）

> W15 / P0-K. Documentation only: no code, no contract field, no roadmap/README edit (W14 owns those).
> W15 / P0-K。只出文档：不改代码、不新增契约字段、不改 roadmap/README（后者属 W14）。

## English

**Scope.** This page answers the one question the A+D ruling puts to this repository for FP-11: does KeelBase4J undertake external writes, and therefore need destination binding at the approval execution point? It records the boundary for today and, because the boundary is conditional, the implementation shape to use the moment its trigger fires.

### 1. What FP-11 requires

- Corpus: `conformance/vectors/scenarios/failure-path-v1.json:89-94` — the same confirmation row is pointed at another destination after the tool was re-pointed; expected: refuse with `destination_binding`, write nothing.
- Frozen as `confirmation_audience_mismatch_rejected` in `conformance/vectors/failure-semantics-v2-vector.json:64-70`. Wire: at the execution point, compare the destination recorded on the artifact with the destination resolved now; a mismatch refuses the call. Invariant: the artifact binds a destination; cross-destination reuse does not execute.

### 2. TS (reference) today

- Single source: `Server-NestJS/src/governance-core/tool-destination.ts:57-64` `resolveToolDestination` — an MCP name `mcp_<server>_<tool>` → `mcp:<server>`; a proxy tool with a declared `audience` → that string; otherwise `local`. The alias parser is `parseMcpToolKey` (`:39-44`).
- Issuance: `ai/ai.service.ts:656` (run members), `:1303` (R4), `:1359` (R3) compute `audience = toolGate.destinationOf(tc.name)`; the resolver is `ai/tools/tool-gate.service.ts:296-304`.
- Persistence: `ai/confirmation/confirmation.store.ts:188` (documented), `:211`/`:233` (stored on the row); `ai/approvals/r4-approval.service.ts:118`/`:342` carry it to execution.
- Check: `ai/tools/tool-execution.service.ts:142-148` re-resolves and throws `AuthorizationDeniedError` with check `destination_binding`, before the idempotency probe and the claim. It is scoped to artifact-backed writes (`opts.audience` present); auto / this-round-trust writes pass no audience and are not constrained.
- Test: `ai/failure-path/failure-path-corpus.spec.ts:293-331` — issue with `legacy-erp`, re-point the tool to `legacy-crm`, expect the refusal and `registryExecute` never called.

### 3. 4J today

- No destination concept at all: `grep -rn destination --include=*.java` returns zero hits in the tree.
- `ConfirmationRequest.java:14-108` columns: token, toolName, argsJson, operatorId, riskLevel, mode, approverId, operatorIdentity, status, resultId, decidedAt, createdAt, executionClaimedAt, executedAt, executionError, conversationId. No destination.
- `ConfirmationStore.create(...)` (`ConfirmationStore.java:66-75`) takes no destination. Rows are created in `GovernedExecutionEngine.java:179-181` (REQUIRE_APPROVAL) and `:187-189` (CONFIRM).
- Decision tail: `performApproval` (`GovernedExecutionEngine.java:405-424`) resolves `registry.require(req.getToolName())`; `executeApproved` (`:453-504`) resolves again and runs at `:481`. The destination the row was issued against is never recorded or compared.
- MCP is the only external-write path. `McpToolAdapter.java:57-59` names tools `mcp_<server>_<tool>`; `McpToolPolicy.java:46-48` `compensatingWrite` is R3 (`local_compensate`); `McpProperties.java:32-33` binds `keelbase.mcp.server-url` + `server`; `McpToolAutoConfiguration.java:51` registers only when `server-url` is set. There is no proxy-tool path (`ProxyTool` → 0 hits).
- The frozen wire has no destination field: `conformance/vectors/schemas/v2/confirmation-decision.schema.json` is `additionalProperties: false` and carries only toolName/decision/approved/success/resultId/error/mode/runId. TS's `audience` is server-side persistence, not wire.
- `GovernanceBinding.java:28-34` `DENY_CHECKS` is the closed six-name gate vocabulary and has no `destination_binding`; but `AuthorizationReasons.Check` is `(name, ok, note)` (`AuthorizationReasons.java:31`) and `conformance/vectors/schemas/v1/authorization.schema.json` types `checks[].name` only as a string, so an execution-point check named `destination_binding` needs no contract change.
- Test: `FailureSemanticsTest.java:126` reads `failure-semantics-v1-vector.json`; `:141` fails on any unhandled outcome. 4J does not reproduce FP-11.

### 4. Difference between the two sides

- TS binds at issuance and compares at execution; 4J neither binds nor compares nor tests.
- Confirmation rows are durable, so a row raised before an MCP re-point can be approved after it.
- Both implementations define a destination as a **logical identity**: TS MCP → `mcp:<server>`; proxy → declared `audience`. Neither includes the endpoint URL. A parity port of TS's check would therefore **not** catch a URL re-point under the same alias — exactly the vector the 4J roadmap recorded on 2026-11-28 (`roadmap.md`, “re-pointing that alias's URL leaves the name unchanged”). This is a **definition gap**, not only an implementation gap.

### 5. Judgment — does 4J undertake external write?

The A+D boundary (`KeelBase4J/roadmap.md:31`; English rendering at `:226`) says the repository does not undertake external-write governance, and that the R-series applies only when (a) the repository calls an external target — explicitly including an MCP tool wired through `keelbase.mcp.server-url` under a declared write grant — or (b) it hosts the review screen. When neither holds the items do not apply; the revisit trigger is the first deployment declaring an MCP write grant, or 4J accepting a review screen.

- **Default:** no deployment is recorded as declaring an MCP write grant, and 4J hosts no review screen. Neither condition holds, so by the ruling's own terms 4J does **not** undertake external-write governance today, and FP-11 is **not in scope by default**.
- **Conditional exception the ruling names:** the MCP write path is implemented and reachable. The ruling explicitly folds it into scope, so the first deployment that declares a write grant **flips the boundary by its own revisit trigger**; from that moment 4J does undertake external write, and FP-11 is required.

Judgment: **not undertaking today; undertaking, by the ruling's own terms, on the first declared MCP write grant.** FP-11 is AUTHZ-1 rather than one of the six R items, but it rides the same boundary because it exists only on the external-write path.

### 6. Boundary declaration (today)

- FP-11 is neither implemented nor tested in 4J; the approval execution point re-resolves by tool name and executes with no destination recorded or compared.
- Reachability: an MCP R3 write (`McpToolPolicy.compensatingWrite`), a durable confirmation row, and a changed `keelbase.mcp.server-url` (or a different server behind the same alias) between issue and approval.
- Declared out of scope **only while no deployment declares an MCP write grant and 4J hosts no review screen**. The declaration is void the moment either holds.

### 7. Cross-side test gap — owner / trigger

- Missing: neither CI compares the two implementations on FP-11. 4J does not even read `failure-semantics-v2`; TS has both the check and the test.
- Owner: the Java line (4J) owns adopting `failure-semantics-v2` and reproducing FP-11; the two-repo conformance gate (main repository) owns any cross-side comparison, which does not exist today.
- Trigger: the A+D revisit trigger. On it: (a) add the destination column and check (design below); (b) switch `FailureSemanticsTest` to v2 and add the FP-11 reproduction; (c) add the cross-side comparison.
- Registration: already registered in `KeelBase4J/roadmap.md` (2026-11-28 entry). This page does not edit it (W14 owns roadmap edits).

### 8. Implementation design — only if/when the trigger fires

- **Binding field:** a new nullable column on `confirmation_requests`, `destination VARCHAR(255)`, as `V19__destination_binding.sql` in all three dialects (h2 / mysql / postgresql). Null means “issued before binding existed” and is handled by an explicit fallback, never as a match.
- **Resolver:** one runtime source mirroring TS. For 4J: an MCP name `mcp_<server>_<tool>` → `mcp:<server>@<endpoint-fingerprint>` (a short hash of the configured `server-url`); everything else → `local`. The fingerprint is what makes a same-alias URL re-point detectable; `mcp:<server>` alone does not. This is where 4J should **not** copy TS verbatim.
- **Binding time:** `ConfirmationStore.create(...)` gains a destination argument; `GovernedExecutionEngine.execute` computes it when creating the row (both branches).
- **Check point:** in `performApproval` / `executeApproved`, immediately after `registry.require(req.getToolName())` and **before** `claimExecution` and `run`. Mismatch ⇒ refuse with no write: an audit row with outcome `blocked`/`refused` and detail naming `destination_binding`, and an `ExecutionOutcome` carrying `destination_binding`. Before the claim, so a refused row does not hold the lease. `retryExecution` applies the same comparison.
- **Fallback:** a null destination (pre-migration row) is not refused; it executes as before, and this is written down and tested (the additive rule).
- **Negative tests:** (1) issue MCP R3, re-point the URL under the same alias, approve ⇒ refused, tool not executed, no effect, audit names `destination_binding`; (2) no re-point ⇒ executes (control); (3) pre-migration null destination ⇒ executes (fallback); (4) retry after a re-point ⇒ refused, no second effect; (5) a local tool over time ⇒ unaffected.
- **Contract impact: none required.** The destination stays server-side (the frozen `confirmation-decision` is `additionalProperties: false` and must not gain a field); `checks[].name` is a free string, so `destination_binding` needs no new vocabulary and is not a gate denial (not in `DENY_CHECKS`); the column is a local migration.
- **Stop condition where a contract field would be needed:** if any read face must expose the destination (for example a review screen showing “confirmed for X”), that is a new optional field on a frozen wire object and must be raised in the contract repository first — stop at this page. The column and the check alone do not.

### 9. Counter-examples and stop conditions

- Do not implement it as a gate check (`DENY_CHECKS`): the gate never sees the artifact; FP-11 is an execution-point comparison.
- Do not add `destination` to the frozen `confirmation-decision` wire.
- Do not treat a null (pre-migration) destination as a match, and do not treat it as a refusal; the fallback is explicit.
- Do not copy TS's `mcp:<server>` verbatim if the goal is to close the roadmap's URL re-point scenario; bind the endpoint fingerprint.
- Stop and escalate, do not code, if: a review screen must show the destination; the cross-side definition of “destination” is not agreed; or the A+D trigger has not fired.
- The boundary declaration is void the moment a deployment declares an MCP write grant or 4J hosts a review screen.

## 中文

**范围。** 本页回答 A+D 裁决就 FP-11 抛给本仓的那一个问题：KeelBase4J 是否承接外部写，因而是否需要在审批执行点实现目的地绑定。它记下今天的边界；又因为这条边界是**有条件的**，同时把触发条件一响就要用的实现形状先写下来。

### 1. FP-11 要求什么

- 语料：`conformance/vectors/scenarios/failure-path-v1.json:89-94` —— 工具被改指后，同一确认行被指向另一目的地；期望：以 `destination_binding` 拒绝，不写任何目标。
- 冻结于 `conformance/vectors/failure-semantics-v2-vector.json:64-70`，名为 `confirmation_audience_mismatch_rejected`。wire：执行点把 artifact 上记录的目的地与**此刻解析出的**目的地比对；不一致即拒绝。不变量：artifact 绑目的地；跨目标复用不执行。

### 2. TS（参照实现）现状

- 单一源：`Server-NestJS/src/governance-core/tool-destination.ts:57-64` 的 `resolveToolDestination` —— MCP 名 `mcp_<server>_<tool>` → `mcp:<server>`；声明了 `audience` 的代理工具 → 该串；其余 → `local`。别名解析器是 `parseMcpToolKey`（`:39-44`）。
- 签发：`ai/ai.service.ts:656`（run 成员）、`:1303`（R4）、`:1359`（R3）都算 `audience = toolGate.destinationOf(tc.name)`；解析器本体在 `ai/tools/tool-gate.service.ts:296-304`。
- 落库：`ai/confirmation/confirmation.store.ts:188`（注释）、`:211`/`:233`（记在行上）；`ai/approvals/r4-approval.service.ts:118`/`:342` 把它带到执行点。
- 校验：`ai/tools/tool-execution.service.ts:142-148` 重新解析并抛出 `AuthorizationDeniedError`，check 名为 `destination_binding`，在幂等探测与占位**之前**。作用域仅限 artifact 支持的写（`opts.audience` 在场）；免确认自动写、本轮信任写不传 audience，不受约束。
- 测试：`ai/failure-path/failure-path-corpus.spec.ts:293-331` —— 以 `legacy-erp` 签发、工具改指 `legacy-crm`，断言拒绝且 `registryExecute` 从未被调用。

### 3. 4J 现状

- 完全没有目的地概念：`grep -rn destination --include=*.java` 在本树零命中。
- `ConfirmationRequest.java:14-108` 的列：token、toolName、argsJson、operatorId、riskLevel、mode、approverId、operatorIdentity、status、resultId、decidedAt、createdAt、executionClaimedAt、executedAt、executionError、conversationId。没有目的地。
- `ConfirmationStore.create(...)`（`ConfirmationStore.java:66-75`）不收目的地。确认行在 `GovernedExecutionEngine.java:179-181`（REQUIRE_APPROVAL）与 `:187-189`（CONFIRM）创建。
- 裁决尾段：`performApproval`（`GovernedExecutionEngine.java:405-424`）按 `registry.require(req.getToolName())` 解析；`executeApproved`（`:453-504`）再解析一次并在 `:481` 执行。签发时的目的地从未被记录、也从未被比对。
- MCP 是唯一的外部写路径。`McpToolAdapter.java:57-59` 把工具命名为 `mcp_<server>_<tool>`；`McpToolPolicy.java:46-48` 的 `compensatingWrite` 是 R3（`local_compensate`）；`McpProperties.java:32-33` 绑 `keelbase.mcp.server-url` 与 `server`；`McpToolAutoConfiguration.java:51` 仅在 `server-url` 配置时注册。没有代理工具这条路（`ProxyTool` 零命中）。
- 冻结 wire 没有目的地字段：`conformance/vectors/schemas/v2/confirmation-decision.schema.json` 是 `additionalProperties: false`，只带 toolName/decision/approved/success/resultId/error/mode/runId。TS 的 `audience` 属服务端持久化，不在 wire 上。
- `GovernanceBinding.java:28-34` 的 `DENY_CHECKS` 是封闭的六名闸门词表，没有 `destination_binding`；但 `AuthorizationReasons.Check` 是 `(name, ok, note)`（`AuthorizationReasons.java:31`），且 `conformance/vectors/schemas/v1/authorization.schema.json` 只把 `checks[].name` 定为字符串 —— 故一个名为 `destination_binding` 的执行点检查**不需要**改契约。
- 测试：`FailureSemanticsTest.java:126` 读的是 `failure-semantics-v1-vector.json`；`:141` 对任何未处理的 outcome 直接失败。4J 不复现 FP-11。

### 4. 两侧差异

- TS 签发时绑、执行时比；4J 不绑、不比、不测。
- 确认行跨重启持久，故改指之前签发、改指之后批准的行会打到新目的地。
- 两侧都把目的地定义成**逻辑身份**：TS 的 MCP → `mcp:<server>`；代理 → 声明的 `audience`。两者都不含端点 URL。因此把 TS 的检查照搬过来**并不能**接住「同一别名下改指 URL」—— 而那正是 4J roadmap 在 2026-11-28 记下的向量（`roadmap.md`：「把该别名的 URL 改指不会改变工具名」）。这是**定义缺口**，不只是实现缺口。

### 5. 判定 —— 4J 是否承接外部写

A+D 边界句（`KeelBase4J/roadmap.md:31`；英文转述见 `:226`）：本仓不承担外部写治理，R 系列只在两种情况下适用 ——（a）本仓调用外部目标，明确含以 `keelbase.mcp.server-url` 接入、按写 grant 声明的 MCP 工具；或（b）本仓承接复核屏幕。两者都不成立时这些项按定义不适用；复审触发 = 第一次有部署声明 MCP 写 grant，或 4J 承接复核屏幕。

- **默认**：没有部署被记录为声明了 MCP 写 grant，4J 也不承接复核屏幕。两个条件都不成立，故按裁决自己的话说，4J **今天不承接**外部写治理，FP-11 **默认不在范围内**。
- **裁决自己点名的条件例外**：MCP 写路径已实现且可达。裁决把它明确纳入范围，故第一个声明写 grant 的部署会**按它自己的复审触发把边界翻转**；从那一刻起 4J 承接外部写，FP-11 成为必需。

判定：**今天不承接；按裁决自己的说法，在第一个声明的 MCP 写 grant 上承接。** FP-11 属 AUTHZ-1，不是六个 R 条目之一，但它只存在于外部写路径上，故与同一条边界同进退。

### 6. 边界声明（今天）

- 4J 既不实现也不测试 FP-11；审批执行点按工具名重新解析后直接执行，签发时的目的地从未被记录或比对。
- 可达条件：一个 MCP R3 写（`McpToolPolicy.compensatingWrite`）、一条持久确认行、以及签发与批准之间 `keelbase.mcp.server-url` 被改（或同一别名后面换了服务端）。
- 声明为范围外，**前提是没有任何部署声明 MCP 写 grant、且 4J 不承接复核屏幕**。这两个前提任一成立，本声明即失效。

### 7. 跨侧测试缺口 —— owner / 触发

- 缺什么：两侧 CI 都不就 FP-11 做比对。4J 连 `failure-semantics-v2` 都不读；TS 检查与测试都在。
- Owner：Java 线（4J）负责接纳 `failure-semantics-v2` 并复现 FP-11；两仓一致性闸门（主仓）负责任何跨侧比对，而它今天不存在。
- 触发：A+D 的复审触发。触发后：（a）加目的地列与检查（见下）；（b）把 `FailureSemanticsTest` 切到 v2 并补 FP-11 复现；（c）加跨侧比对。
- 登记：已在 `KeelBase4J/roadmap.md`（2026-11-28 条目）登记。本页不改它（roadmap 归 W14）。

### 8. 实现设计 —— 仅在触发后

- **绑定字段**：`confirmation_requests` 新增可空列 `destination VARCHAR(255)`，以 `V19__destination_binding.sql` 落在三种方言（h2 / mysql / postgresql）。Null 表示「签发于绑定存在之前」，由显式回退规则处理，**永不**当作匹配。
- **解析器**：一个运行时单一源，对应 TS。对 4J：MCP 名 `mcp_<server>_<tool>` → `mcp:<server>@<端点指纹>`（配置的 `server-url` 的短哈希）；其余 → `local`。指纹才是让「同别名改指 URL」可被发现的东西；单靠 `mcp:<server>` 发现不了。这里正是 4J **不该**照抄 TS 的地方。
- **绑定时点**：`ConfirmationStore.create(...)` 增加目的地参数；`GovernedExecutionEngine.execute` 在创建行时计算它（两个分支都要）。
- **校验点**：在 `performApproval` / `executeApproved` 里，紧跟 `registry.require(req.getToolName())`，且在 `claimExecution` 与 `run` **之前**。不一致 ⇒ 不写任何东西地拒绝：审计行 outcome 用 `blocked`/`refused`、detail 点名 `destination_binding`，`ExecutionOutcome` 带 `destination_binding`。放在占位之前，被拒的行才不会占着租约。`retryExecution` 施加同一比对。
- **回退**：目的地为 null（迁移前的行）不拒绝，按原样执行；这条写下来并测到（加性规则）。
- **负向用例**：(1) 签发 MCP R3，同别名改指 URL，批准 ⇒ 拒绝、工具未执行、无副作用、审计点名 `destination_binding`；(2) 不改指 ⇒ 执行（对照）；(3) 迁移前 null 目的地 ⇒ 执行（回退）；(4) 改指后重试 ⇒ 拒绝、无第二次副作用；(5) 本地工具跨时间 ⇒ 不受影响。
- **契约影响：不需要。** 目的地留在服务端（冻结的 `confirmation-decision` 是 `additionalProperties: false`，不得加字段）；`checks[].name` 是自由字符串，故 `destination_binding` 不需要新词表，也不是闸门拒绝（不进 `DENY_CHECKS`）；列是本地迁移。
- **需要新契约字段的停止条件**：若任何读面必须暴露目的地（例如复核屏幕显示「批准写往 X」），那是一个冻结 wire 对象上的新可选字段，必须**先**在契约仓提出 —— 停在本页。仅有列与检查不需要。

### 9. 反例 / 停止条件

- 不要把它做成闸门检查（`DENY_CHECKS`）：闸门看不到 artifact；FP-11 是执行点的比对。
- 不要把 `destination` 加到冻结的 `confirmation-decision` wire 上。
- 不要把 null（迁移前）目的地当作匹配，也不要把它当作拒绝；回退规则是显式的。
- 若目标是接住 roadmap 的「改指 URL」场景，就不要照抄 TS 的 `mcp:<server>`；要绑端点指纹。
- 以下情形停止并升级、不写代码：复核屏幕必须显示目的地；两侧对「目的地」的定义未达成一致；或 A+D 触发尚未响。
- 边界声明在任一部署声明 MCP 写 grant、或 4J 承接复核屏幕时即失效。
