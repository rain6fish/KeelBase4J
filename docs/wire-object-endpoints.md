# Wire object → endpoint (this runtime)

The replay corpus (`conformance/vectors/scenarios/`, see `conformance/vectors/README.md`) asserts about
**wire objects**, not paths — a `call` names an object or a tool, and each runtime maps that to its own
surface. This is **this runtime's answer to that mapping**, written down so a third party can run the
corpus against it without reverse-engineering the mapping out of `ScenarioReplayTest`, and so that **an
object this runtime does not expose** can be told apart from **a mapping that is wrong**. (Two carriers
replaying the same corpus is what surfaced the need for this: see `docs/ARCHITECTURE.md` §3.2.1.)

## Served

| wire object | this runtime's surface | notes |
|---|---|---|
| `audit-chain-verification` | `GET /api/v1/audit/verify` | the frozen object, `chain` included — **administrators or a read-only audit reader** (`read` on `AuditLog`), as the object's own implementation gates it |
| `ai-audit-log-row` | `GET /api/v1/audit/logs` | one row per audit record, filtered by `userId` / `since` / `until` / `isError` and by a business object (`objectType` + `objectId`, given together) — **administrators or a read-only audit reader** (`read` on `AuditLog`); the reference's `agentId` / `orgId` / `denied` filters are **refused** rather than ignored (see below) |
| `chat-response` | `POST /api/v1/ai/chat` | the frozen object with nothing added — see below for where the outcome went |
| `side-effect-revoke` — an effect | `GET /api/v1/ai/tool-effects` | list envelope `{total, page, limit, items}`. **Administrators or a read-only audit reader** (`read` on `ToolEffect`) see every caller's effects; anyone else sees their own only. The projection is the same for both readers — the field whitelist for a read-only reader is still to be decided, and this change adds no field |
| `side-effect-revoke` — revoke result | `DELETE /api/v1/ai/tool-effects/{id}` | `{effectId, resultType, revokeClass, revokeStatus, revoked}` |
| `permission-capability-list` | `GET /api/v1/auth/me/permissions` | what this identity may do, and on what basis |
| `capabilities` | `GET /api/v1/app/capabilities` | |
| `app-provenance` | `GET /api/v1/app/provenance` | |
| `ai-tool-inventory` | `GET /api/v1/ai/tools` | one item per registered tool — **administrators or a read-only audit reader** (`read` on `ToolInventory`). The governance half is **asked of the engine's own gate** rather than restated, so a tool cannot be described one way and gated another. Three fields answer their defaults because nothing here declares them — see below |
| `conversation-data` | `GET /api/v1/ai/conversations` · `GET /api/v1/ai/conversations/{id}/trace` (its `conversation`) | the caller's **own** conversations — user-scoped rather than administrator-only. A list item carries its **two most recent** turns and derives `lastActivityAt` from the newest; a trace's carries the whole conversation |
| `trace-step` | `GET /api/v1/ai/conversations/{id}/trace` (`steps`) | the conversation's turns as `input` / `assistant` steps, merged in time order with the **governance half** — the `tool_call`, `confirmation` and `effect` steps its own audit and side-effect rows carry. A row written with no conversation (a task run, an MCP caller) is genuinely not this conversation's and does not appear — see below |
| `operation-audit-log-row` | `GET /api/v1/audit/operations/logs` | the **operations** chain — business writes, **administrators or a read-only audit reader** (`read` on `OperationAudit`), newest first, envelopes as `{total, page, limit, items}`. A **second, separate** chain from the AI audit beside it: nothing joins the two, and neither is derived from the other. What the row deliberately does not carry is named below rather than left blank |
| `my-confirmation-item` (the queue across callers) | `GET /api/v1/ai/confirmations` | every confirmation record, read-only, newest first, envelopes as `{total, page, limit, items}` — **administrators or a read-only audit reader** (`read` on `Confirmation`). One projection with `/ai/my/confirmations`: nothing is added for the reader. Reading moves nothing; deciding, approving and executing keep their own entries and guards |
| `governance-policy` | `GET` / `PUT /api/v1/ai/governance/policy` | the policy in force and the surface a console changes it on — **readable by administrators or a read-only audit reader** (`read` on `GovernancePolicy`); **writable by administrators only** (the write action is the seam's `update`, which `manage` expands into). A written policy is **enforced** on the gate the engine runs every call through, not merely stored — see below. A submission naming a tool, a mode or a role this deployment cannot apply is refused with a `400` rather than stored and ignored |

**The business-object filter has two roads, and the second road's spelling is defined once.**
`objectType` + `objectId` first resolves through the effect ledger — the executions carrying that pair
give their rows, the writes that landed. Only when the ledger answers nothing **inside the request's
own scope** (caller, period, outcome) does the second road run: rows whose own sentence ends with a
typed key (` · object MCP connection #12`), which is how an action with no tool (an MCP connect test)
names its object. That spelling is defined in `conformance/typed-object-key.json`: end-anchored, no
trailing-whitespace tolerance, kind word trimmed and compared literally (case-sensitive), business key
1–18 ASCII digits with leading zeros significant. This runtime is the authority for that grammar; the
host console's reader answers to the same definition, and `scripts/check-object-key-contract.mjs`
compares the console's reader and the host writer's constant against it (run it where the host
checkout exists; `--strict` turns a divergence into a non-zero exit).

**业务对象过滤有两条路，第二条路的拼写只定义一次。** `objectType` + `objectId` 先经副作用台账解析 ——
带这一对的执行给出它们的行，即**已落地的写**。只有台账在**本次请求自己的范围**（调用方、区间、结果）
**内**什么都没答时，第二条路才跑：**自己句末**带类型键（` · object MCP connection #12`）的行 ——
那是一次没有工具的动作（如 MCP 连通测试）点名自己对象的方式。这条拼写定义在
`conformance/typed-object-key.json`：锚在句末、不容忍尾随空白、种类词 trim 后**逐字**比较（区分大小写）、
业务主键为 1–18 位 ASCII 数字且**前导零有意义**。本运行时是这套文法的**权威**；宿主控制台的读取器以同一份
定义为准，`scripts/check-object-key-contract.mjs` 拿控制台读取器与宿主写入方常量与它比对（在有宿主检出
的环境跑；`--strict` 把分叉变成非零退出）。

**Two of `ai-tool-inventory`'s fields now come from the governance policy; the third still has no
source.** `enabled` and `allowedRoles` are read from the same per-tool override store the gate reads its
switches from, so the inventory and the gate cannot disagree about whether a tool is on or who may call
it; with no policy written they answer their defaults (`true` and an empty list), which is what "nothing
was declared" looks like here. `permissions` still answers `null`, and `null` is the honest form: the
reference fills it from a permission set this runtime does not have, and inventing one would put a
permission on a console nobody set.

**A written policy changes what happens next, not only what a page shows.** The store refuses rather
than stores a setting it cannot apply, and the three it can apply are applied where it matters: a
disabled tool and a role allowlist refuse at the gate, a gate mode moves it in either direction (R5, the
irreversible or external tools, is decided before the policy is read, so a policy cannot relax it), and
the audit granularity governs the AI audit chain — `off` writes no rows, while `write` and `all` come to
the same chain here because this runtime records only tool-scoped rows. A decision's authorization
reasons name which check refused it (`risk_policy` / `tool_enabled` / `role_allowed`) and carry the
`revision` of the policy it was taken under.

**`ai-tool-inventory` 里有两个字段现在取自治理策略，第三个仍无来源。** `enabled` 与 `allowedRoles` 读自
**那道闸自己读开关的同一个逐工具覆盖存储**，故这张清单与那道闸**不可能**对「工具开没开、谁能调」各执一词；未写过
策略时它们答默认值（`true` 与空表），那就是「什么都没声明」在本运行时的样子。`permissions` 仍答 `null`，而 `null`
是**诚实**的形态：参照实现用一个本运行时没有的权限集去填它，**编造一个**等于把一项**没人设过**的权限显示到控制台上。

**一份写下的策略改变的是「接下来会发生什么」，不只是页面显示什么。** 存储**拒绝**它施加不了的设置、而不是存下来，
而它能施加的三项都施加在**要紧的地方**：被禁用的工具与角色白名单在闸上拒绝，门控档位把闸**双向**移动（R5 —— 不可逆
或对外的工具 —— 在**读策略之前**就定了，故策略**不能**把它放宽），审计粒度管的是 **AI 审计链** —— `off` 一行不写，
而 `write` 与 `all` 在这里落到同一条链，因为本运行时只记**工具范围**的行。一次决定的授权依据说得清是**哪条检查**拒的
（`risk_policy` / `tool_enabled` / `role_allowed`），并带上做出该决定时所依据策略的 `revision`。

**A trace here holds both halves of the conversation's story.** The reference's decision trace carries
the turns and, with them, the tool calls, the confirmation decisions and their side effects. So does
this one now: the id of the conversation a call was made in is recorded where the call is made — on the
audit row, on the confirmation row that carries a proposal from proposal time to decision time, and on
the side-effect row the write produced — so the trace places all three inside the conversation. The
turns and the governance events are merged into one timeline in the order they happened, because a tool
call belongs between the message that proposed it and the reply that reports it.

**What a trace still does not carry.** A row written with no conversation — a task run, an MCP caller —
is genuinely not this conversation's, so it does not appear; and neither does a call's argument string,
because this runtime does not store one on the audit row, and inventing it would describe a call the row
never held. Those absences are the row's own, not a statement about the conversation, and a test holds
the linked steps in place so they cannot go quiet.

**这里的追踪装的是会话故事的两半。** 参照实现的决策轨迹带回合，也带工具调用、确认裁决与它们的副作用。
本运行时现在也一样：一次调用所在的**那条会话的 id**，就在**调用发生的地方**被记下 —— 记在审计行上、记在把提议从
「提议时刻」带到「裁决时刻」的那条确认行上、也记在那次写产出的副作用行上 —— 于是追踪把这三者都放进会话里。
回合与治理事件按**事情发生的先后**并成一条时间线，因为一次工具调用落在**提议它的那句**与**报告它的那句回复**之间。

**追踪仍然不装的东西。** **没有会话**时写下的行 —— 一次任务运行、一个 MCP 调用方 —— 本来就不属于这条会话，故不
出现；也没有调用的参数串，因为本运行时**不在审计行上存它**，编一个等于**描述一次那一行从未持有过的调用**。这些缺席
是**行自身**的、不是关于这条会话的陈述；并有测试把**已链接的那些步**钉住，不许它们悄声消失。

**The operations row carries what this runtime sources, and names what it does not.** The reference
stores a request body (redacted field by field against a PII declaration), a field-level before/after
diff, the feature names a mapping declares, and two hash columns. This runtime has no PII declaration to
redact by, nothing that produces a diff, no feature map, and — for the hashes — no second chain head, so
each of those is **absent rather than invented**; `V9__operation_audit_log.sql` states the same list where
the table is created. What the rows do carry is all sourced: the action in the frozen vocabulary
(`LOGIN` / `LOGOUT` / `UPLOAD` / `CREATE` / `UPDATE` / `DELETE`), the method and path, the caller read
*before* the request's security context is gone, the route's `id` where it declares one, the status, the
direct peer, and the user agent.

**The recorder is on by default**, and `keelbase.operations-audit.enabled=false` turns it off. It is a
request interceptor, so it captures the writes of whatever application embeds this runtime — which is
what makes a console page work in a host at all — and the switch is there for a host that already keeps
an operations log of its own. The AI surface is deliberately outside it: its calls have the chain next
door, and a turn, a confirmation and a revoke are read as a decision trace, not as business operations.

**操作审计那一行装的是本运行时取得到的，并点明它没有的。** 参照实现会存请求正文（按 PII 声明**逐字段**打码）、
字段级前后差异、映射声明的功能名，以及两个哈希列。本运行时**没有 PII 声明**可依、**没有产出差异的东西**、**没有功能
映射**，而哈希那两列**没有第二个链头** —— 所以每一样都是**缺着、而不是编的**；`V9__operation_audit_log.sql` 在建表
处写着同一份清单。它**确实**装的是：冻结词表里的 `action`（`LOGIN` / `LOGOUT` / `UPLOAD` / `CREATE` / `UPDATE` /
`DELETE`）、方法与路径、**在请求的安全上下文消失之前**读到的调用者、路由声明了的那个 `id`、状态、直接对端、以及
user agent。

**记录器默认开着**，`keelbase.operations-audit.enabled=false` 关掉它。它是一个**请求拦截器**，所以它捕获的是
**嵌入本运行时的那个应用**的写 —— 这正是控制台的页在宿主里跑得起来的原因 —— 而那个开关是给**自己已经有一份操作日志**
的宿主留的。**AI 面刻意在它之外**：那些调用有隔壁那条链，而一个回合、一次确认、一次撤销读的是**决策轨迹**、不是业务操作。

**One answer is this runtime's own object rather than the frozen one** — it is a mapping, not a
divergence, and it is declared in `docs/ARCHITECTURE.md` §3.2.1: the approve response is an
`ExecutionOutcome` and not `confirmation-decision`.

**The chat answer used to be a second row in that sentence, and where its outcome went is this
runtime's answer to a corpus question.** The answer carried `status`, `data`, `token`, `effectId` and
`error` alongside the conversation turn, so a corpus expectation about a tool call could be read off
`POST /api/v1/ai/chat` (`executed` ⇔ `status=executed`; `requiresConfirmation` ⇔
`status=pending_confirmation`). The contract files `chat-response.schema.json` under the title naming
that path with `additionalProperties: false`, the reference puts none of those fields there, and the
protocol's prose says a non-streaming call returns no confirmation token — so the answer is now that
object with nothing added, and the facts live on surfaces of their own: a tool call's result is
reported as **events** on `POST /api/v1/ai/chat/stream`, and a pending write is found in
`GET /api/v1/ai/my/confirmations`, whose items carry the token. A reader of this table should take the
stream, not the reply text, as the structured place those facts are found — the replier is a
replaceable bean.

**聊天那条答案过去是上面那句话里的**第二条**，而它的结果去了哪里，就是本运行时对语料那一问的回答。** 那条答案
在对话回合之外还带着 `status`、`data`、`token`、`effectId`、`error`，于是关于一次工具调用的语料期望可以直接从
`POST /api/v1/ai/chat` 读出来（`executed` ⇔ `status=executed`；`requiresConfirmation` ⇔
`status=pending_confirmation`）。而契约把 `chat-response.schema.json` 登记在**指名那条路径**的标题之下、
写着 `additionalProperties: false`，参照实现在那儿**一个都不放**，协议散文也说**非流式调用不返回确认 token**
—— 所以这条答案现在**就是**那个对象、一点没多加，而那些事实住在**它们自己的面**上：一次工具调用的结果是
`POST /api/v1/ai/chat/stream` 上的**事件**，而待确认的写要在 `GET /api/v1/ai/my/confirmations` 里找 ——
它的项**带着 token**。读这张表的人应当把**流式**（不是 reply 的文字）当作那些事实的结构化去处：replier 是
**可替换的 bean**。

**What is *not* in doubt.** The corpus judges a tool call by the facts `executed` /
`requiresConfirmation` and never names `status`, `token` or `effectId`, which is why it survived the
move: the runner reaches those facts on the stream, where the reference reports the same turn.

**不存疑的一点是**：语料**按 `executed` / `requiresConfirmation` 这两个**事实**判一次工具调用**，
**从不点名** `status`、`token` 或 `effectId` —— 这也正是它**扛住了这次搬家**的原因：runner 在**流式**那条上
够到那两个事实，而参照实现报**同一个回合**走的也是那条路。

**The audit rows are readable now, and one of the filters is a refusal by design.** The chain could be
appended to and verified but not read, so "which rows did this caller leave in this period" had no
answer. `GET /audit/logs` answers it in the frozen `ai-audit-log-row` shape — the six fields this
runtime has, and only those. The fields the object declares that this runtime does not record
(conversations, agent and delegation identity, token counts, feedback, an authorisation verdict) are
**absent** rather than sent as nulls: absence says "this deployment has no such concept", while a null
claims the row could have carried a value. The reference's query also filters on agent, organisation
and an authorisation-verdict view; this runtime records none of those, and a filter that is accepted
and not applied returns a list that **looks filtered and is not** — so those are refused, not ignored.

**审计行现在读得回来了，而其中一个筛选按设计是「拒绝」。** 链能追加、能校验，却**读不回来**，于是
「这个调用方在这一段时间里留下了哪几行」**没有答案**。`GET /audit/logs` 按冻结的 `ai-audit-log-row` 形状答它 ——
本运行时**有的那六个字段**，也**只有**那六个。对象声明了、而本运行时不记的那些字段（会话、agent 与委托身份、
token 计数、反馈、授权结论）是**缺席**的、不是发成 null：**缺席**说的是「本部署没有这个概念」，而 null 会**主张**
这一行本可以带一个值。参照实现那条查询还按 agent、组织与一个授权结论视图筛选，本运行时**一个都不记** —— 而一个
**被接受却没被施加**的筛选回出来的是一份**看着像筛过、其实没有**的列表，所以那三个是**被拒绝**、不是被忽略。

## Not served

An object below is one the corpus names and this runtime **does not expose** — a **"not applicable"**,
not a mapping to fix. (The same list, from the runner's side, is the classification its inventory test
asserts.)

| wire object | why not |
|---|---|
| `permission-decision` | the frozen decision is computed (`PermissionAuthorizer.decide`) but only the capability list is on the wire — there is no decision-over-action×subject endpoint |
| `evidence-package` | no evidence-root export exists here — under a Java host deployment, evidence packages are obtained from the TypeScript governance console, not from this runtime (`JV-64`, decision 乙, 2026-10-17). See [README "What this is not"](../README.md#what-this-is-not) item 8 and `docs/deployment-first-token.md` §7 |
| `audit-chain-anchor` | **not served**: this runtime does not sign or publish one, and offers no route; since v0.1.28 a published record can be verified offline by the CLI (`-Dkeelbase.anchor.verify=<path>` with `-Dkeelbase.anchor.public-key=<hex>`), which is a reading rather than an endpoint. The record commits to **two** chains' tails (`rows` / `lastId` / `lastHash` at `observedAt`) under an SM2 signature; here only the AI audit chain is hash-chained — the operation audit is a table, not a second chain (`OperationAuditLog` records why) — neither JDK this line builds on carries SM2/SM3, and the private key never enters a serving container. What the runtime does provide is the two halves that need neither: `ChainAnchorService` reads the chained tail and compares the chain against a tail read elsewhere (`ok` / `grew` / `tail-missing` / `last-row-changed` / `tail-replaced`), and `-Dkeelbase.anchor.command=payload` prints the **signable subset** of the record — five keys (`period`, `date`, `observedAt`, `chains`, `rootDigest`); publishing adds `publishedAt` and `sm2` per the vendored schema, and the unsigned-payload warning is out of band (stderr and docs), not in the payload. `packageHasExternalAnchor` therefore stays `false` — and the `chain-tail-deletion` gap stays applicable — unless the deployment declares otherwise under `keelbase.coverage.package-has-external-anchor`; that declaration is recorded as given, not verified. See [README "What this is not"](../README.md#what-this-is-not) item 10 and `docs/deployment-first-token.md` §7 |
| `side-effect-revoke` read as the **governance view** | no governance-view endpoint; and this runtime's only local target type is `follow_up`, so a `resultType` of `crm_task` could not hold even if there were one |
| the reference application's tools — `delete_customer` · `create_event` · `query_events` | a tool **inventory** belongs to the **application**, not the contract: this runtime registers `analyze_customer_risk` and `create_followup`. The packs declare the tools they assume (the pack's `tools`), so "this runtime lacks that tool" is readable off the corpus. **⚠ 2026-10-13, corrected in place (original kept):** the reason as written — "a tool inventory belongs to the application, not the contract" — **no longer holds literally**, because the contract **freezes** an `ai-tool-inventory` **object** and this runtime now **serves** it (see the table above). **What still holds is the other half**: *which tools exist* is the application's, and the contract freezes the **shape**, not the **list** |
| `confirm-decision-body` | a **request** body — the corpus names it for callers. There is nothing here to *produce*, so "does this runtime serve it" is not a question with a yes or a no |
| `api-error-code` | a **vocabulary**, not a payload. No endpoint emits it; the check it would support is a different one (are the codes this runtime *does* emit inside the list), which is not conformance to an object |
| `mcp-tool-list` | nothing is emitted here: `keelbase4j-mcp`'s `McpServerTools.listTools()` is this runtime **consuming** a tool list from an external server, not publishing one |

**The `evidence-package` row is a declaration, not a gap to close.** This runtime keeps an audit chain and serves `GET /audit/verify`, but it has **no** evidence-package / evidence-root export, and none is planned on this line — under a Java host deployment, evidence packages are obtained from the TypeScript governance console (`JV-64`, option 乙). Any coverage statement for such a package must also carry `D28 ④`: a host that owns the business write does not write that write and its audit row in one transaction.

**`evidence-package` 这一行是一份声明，不是一个待补的缺口。** 本运行时持有一条审计链、也服务 `GET /audit/verify`，但**没有**证据包 / 证据根导出，本线当前也没有计划加——Java 宿主部署下的证据包从 TypeScript 治理控制台取得（`JV-64`，乙案）。这类证据包的任何覆盖声明还必须带上 `D28 ④`：自己持有业务写的宿主，不会把那次写与它的审计行写在同一个事务里。

**The `audit-chain-anchor` row states an absence; it does not license the gap it leaves.** Contract `v1.22.0` adds the object and this repository vendors it, but producing or verifying an anchor is not part of this runtime — and that is a fact about the runtime, not a preference. The record commits to **two** chains and only the AI audit chain is hashed here, so its `operationAudit` half could only ever be `null`; and SM2/SM3 are absent from both JDKs this line builds with (Temurin 17 and 25), so signing or verifying would each need a new dependency or an external process. Note the difference from `evidence-package` above: there the TypeScript console is a real alternative carrier, while a chain-tail anchor has to read the database that holds the chain — the TypeScript producer fails against a Java deployment's tables today because `operation_audit_logs` has no `hash` column. Declaring this does **not** move `packageHasExternalAnchor`: that fact asks whether an anchor was published outside the trust domain, not whether a producer exists, so `chain-tail-deletion` stays an applicable gap unless the deployment declares publication itself (`keelbase.coverage.package-has-external-anchor`) — a declaration the runtime records, not one it checks. Since 2026-11-20 the runtime does produce the **unsigned** half and answer the comparison — `ChainAnchorService` reads the tail and says whether one read elsewhere is still present, and `-Dkeelbase.anchor.command=payload` prints the **signable subset** — five keys, with `publishedAt` and `sm2` still to be added at publication per the schema — but that is not the object on the wire: nothing here signs; since 2026-12-30 the CLI verifies a published record offline (digest recomputation plus SM2 under the verifier's key), which is a reading, not an endpoint, and it publishes nothing.

**`audit-chain-anchor` 这一行说的是「没有」，而不是给那条缺口发放许可。** 契约 `v1.22.0` 新增了这个对象，本仓也 vendor 了它，但产出或校验锚**不属于**本运行时 —— 这是运行时的事实，不是偏好。记录承诺的是**两条**链，而这里只有 AI 审计链是一条哈希链，故它的 `operationAudit` 一半只能永远是 `null`；SM2/SM3 在本线构建所用的两个 JDK 上（Temurin 17 与 25）都不存在，签名与验签各需一个新依赖或一个外部进程。与上面的 `evidence-package` 有一处不同要看清：那里 TypeScript 控制台是一个**真实**的替代载体，而链尾锚必须读**持有这条链的那个库** —— TypeScript 的产出脚本对着 Java 部署的表今天跑不通，因为 `operation_audit_logs` 没有 `hash` 列。写下这一条**不会**改变 `packageHasExternalAnchor`：那个事实问的是「有没有把锚发布到信任域之外」，不是「有没有产出方」，故 `chain-tail-deletion` 仍是一条适用的缺口 —— 除非部署方自己声明了发布（`keelbase.coverage.package-has-external-anchor`），那是运行时记录、而非核实的声明。自 2026-11-20 起，运行时产出**未签名**的那一半、并回答对照 —— `ChainAnchorService` 读链尾、判断一份从别处读来的链尾是否还在，`-Dkeelbase.anchor.command=payload` 打印**可签名子集** —— 五个键，`publishedAt` 与 `sm2` 仍要在发布时按 schema
补上 —— 但那不是把对象放上 wire：这里不签名；自 2026-12-30 起 CLI 可离线校验一份已发布记录（重算摘要 + 用验证方公钥验 SM2），那是读数、不是端点，也不发布。

**These three were moved out of "the objects this runtime produces" by decision, not discovered to be missing.** The map in `KeelBase-Private/KeelBase4J/JV-46-覆盖图_2026-10-09.md` had listed them as remaining positions to read (§9.4); reading each one showed that the registry sources the objects this runtime *does* answer at the reference implementation — so a row saying "not produced here" is the honest form, and the alternative (making this runtime emit them) is a product change this runtime has not chosen.

**那条「工具清单属于应用、不属于契约」的读法，2026-10-13 就地更正。** 它**字面上已不成立**：契约**冻着一个**
`ai-tool-inventory` **对象**，而本运行时现在也**服务它**（见上面那张表）。**仍然成立的是另一半**：**哪些工具存在**
是应用的，契约冻的是**形状**、不是**清单** —— 所以那一行说的「参照实现的这几个工具名在这里没有」仍然对。

## This runtime's own surface (not a wire object)

`GET /api/v1/keelbase/status` is **not** a frozen wire object and the corpus does not assert it. It is
this runtime's integration-health report: registered tools by read/write and risk, the effective R3/R4
gate read from the engine's own `GovernanceService.decide` call, audit row counts and timestamps plus
chain verification, and a local delegation sign-then-verify probe. Each dimension carries its own status
and the reading behind it; a dimension that cannot be measured reports `unknown` or `not_applicable`
rather than green. It is authenticated and guarded by `read` on `IntegrationStatus`.

`GET /api/v1/audit/coverage` is the **host-side coverage statement** (AW-3): what a window was read
from, and what reading it cannot show. It answers the same shape the TypeScript console renders —
`registryRevision`, `scope`, `sources` (only the sources actually read), a **derived** verdict
(`complete` / `partial` / `unknown`), and the applicable gaps — and every gap comes from the
vendored registry, so adding one there makes it appear here with no code change. It defaults to the
last 30 days and is gated by `read` on `AuditLog`, the same as the rest of the audit reads: an audit
reader reaches it, an ordinary caller does not. Deployment facts (`host`, whether the host owns the
business write, whether it runs an AI path of its own) are declared under `keelbase.coverage.*`; a
standalone runtime answers `none` / `false` / `false`, and the two host gaps then correctly do not
apply. This statement is **not** a package: it is what must accompany one, and it is what a delivery
acceptance form must carry.
Every finding is also carried as a structured diagnostic (`dimension`, `severity`, `code`, `subject`,
`what`, `why`, `nextStep`): the dimension block and `health.diagnostics` both carry it, and
`health.errors` / `health.warnings` are the same objects' one-line summaries rather than a second copy.
A clean deployment carries no `diagnostics` key at all. The delegation block states
`inboundFailureVisible: false`, because a refused inbound token cannot reach the report — that refusal
is diagnosed on the 401 itself.

`POST /api/v1/ai/tool-effects/claims/{id}/release` is this runtime's own act rather than a wire
object: it closes a write hold that outlived its lease as `closed_unknown` and appends one
`claim_release` row — the contract's additive `audit-payload` v4 action — carrying the operator's note
and evidence reference, with no `outcome`. The conclusion stays unknown and the claim's key stays
occupied, so the same call is refused rather than silently retried. It is gated by `update` on
`ToolEffect` and by the claim's row range: an owner-scoped grant closes only the holds taken for its
own user. The close and its `claim_release` row commit together, so a failed append leaves the hold
open and the retry is the repair.

**本运行时自己的面（不是 wire 对象）。** `POST /api/v1/ai/tool-effects/claims/{id}/release` 也是本运行时
自己的动作、不是 wire 对象：它把一份越过租约的写占位关闭为 `closed_unknown`，并追加一行 `claim_release`
—— 契约的加性 `audit-payload` v4 动作 —— 带着运维的说明与证据引用，**没有 `outcome`**。结论仍然未知、
占位的键仍被占住，故同一次调用会被拒绝、而不是被静默重试。它由 `ToolEffect` 上的 `update` 把关，同时还受
占位的**行范围**约束：按主人收窄的授予只够得到为本人取的那些占位。关闭与它那一行 `claim_release` **一起提交**，
故失败的追加会让占位保持打开，而**重试就是修复**。

`GET /api/v1/keelbase/status` **不是**冻结 wire 对象，语料也不断言它。
它是本运行时的接入健康度报告：按读/写与风险统计的已注册工具、从引擎自己的 `GovernanceService.decide` 读出的
生效 R3/R4 门控、审计行条数与时刻加链校验、以及本地委托签发/验签探针。每个维度带自己的状态与状态背后的读数；
测不到的维度报 `unknown` 或 `not_applicable`，而不是绿色。它已认证，由 `IntegrationStatus` 上的 `read` 把关。

`GET /api/v1/audit/coverage` 是**宿主侧的覆盖声明**（AW-3）：一个时间窗是从什么读来的，以及这么读
**看不了**什么。它答的就是 TypeScript 控制台渲染的那个形状 —— `registryRevision`、`scope`、
`sources`（只列**真的读过**的源）、**算出来**的结论（`complete` / `partial` / `unknown`）、以及适用的
缺口 —— 每一条缺口都来自 vendored 的登记表，故在那里加一条就会出现在这里、代码一字不改。默认最近
30 天，闸是 `AuditLog` 上的 `read`，与其余审计读面相同：审计读者够得到，普通调用方够不到。部署事实
（`host`、宿主是否拥有业务写、是否有自己的一条 AI 路径）在 `keelbase.coverage.*` 下声明；独立运行时答
`none` / `false` / `false`，两条宿主缺口于是**正确地不适用**。这份声明**不是**一个包：它是**必须随包
给出**的东西，也是交付验收单必须携带的字段。
每条发现同时以结构化诊断携带（`dimension`、`severity`、`code`、`subject`、`what`、`why`、`nextStep`）：
维度块与 `health.diagnostics` 都带着它，而 `health.errors` / `health.warnings` 是同一批对象的一行摘要、
不是第二份副本。干净的部署根本不含 `diagnostics` 键。委托块写明 `inboundFailureVisible: false`，因为被拒的
入站令牌到不了这份报告 —— 那次拒绝在 401 本身上被诊断。

## Scope

The table covers the objects the corpus asserts about. It is deliberately not the whole registry — a
row here means "the corpus may name this and we answer it", and a missing row means we do not. A tool
call is reached by a **message the planner routes** rather than by a tool name (`ScenarioReplayTest`
carries the routing table), which is the one place this runtime's mapping is not a plain path.
