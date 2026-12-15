# W51 `ps_*` Governance Boundary — Decision Sheet (2026-12-14) / W51 `ps_*` 治理边界——决定单（2026-12-14）

Read-only. No code changed, committed, pushed or merged. Repos read: `D:\Rain6fish\KeelBase-Vue-Pro`
(host) and `D:\Rain6fish\KeelBase4J` (runtime). Parent session: `local_8e578119-0268-44b6-abab-ff7c5b5f5121`.

只读。未改代码、未提交、未推送、未合并。阅读的仓：宿主 `D:\Rain6fish\KeelBase-Vue-Pro`、运行时
`D:\Rain6fish\KeelBase4J`。父会话：`local_8e578119-0268-44b6-abab-ff7c5b5f5121`。

---

# Part I · English

## 1. Ancestry: the residual is in `main` as `4fce2d6d03`; `f8ce123545` is not an ancestor

```
$ git merge-base --is-ancestor 4fce2d6d03 origin/main; echo exit=$?
exit=0
$ git merge-base --is-ancestor f8ce123545 origin/main; echo exit=$?
exit=1
$ git cherry main f8ce123545
+ f8ce12354555da52fbc1525a5bb23354f6a1237b
```

Both commits carry the same subject and the same diffstat (2 files, 362 insertions, 25 deletions). They are
the same change on two bases. Per-tree counts of the role check settle which is which:

| Tree | `isSuperAdministrator` occurrences in `YudaoMcpAuthGate.java` |
|---|---|
| `f8ce123545` | 0 |
| `4fce2d6d03` | 2 |
| `main` (at reading) | 2 |

`git log 4fce2d6d03..main -- <YudaoMcpAuthGate.java>` is empty and `git diff 4fce2d6d03..main --` that file
is empty, so `main`'s gate is byte-identical to `4fce2d6d03`'s. Record the delivery SHA as **`4fce2d6d03`**;
`f8ce123545` itself is not an ancestor and must not be cited as the delivery. "Content landed" is not "that
SHA landed": a rebase/cherry-pick creates a new SHA.

## 2. The eight `ps_*` tools: name, source and current governed path

All eight are upstream sample callbacks (`yudao-module-ai`, `PersonToolCallbacks` / `PersonService`). The
host registers each into `ToolRegistry` as `Origin.HOST_ASSEMBLED` (`YudaoChatToolGovernor.java:173-206`),
so `catalogue()` never gains them.

| # | Name | Risk | Admin-only | Current model-facing path on `main` |
|---|---|---|---|---|
| 1 | `ps_create_person` | R2 write | no | chat path: engine, policy `enabled:false` |
| 2 | `ps_get_person_by_id` | R1 read | no | chat path: engine, runs, audit row |
| 3 | `ps_get_all_persons` | R1 read | no | chat path: engine, runs, audit row |
| 4 | `ps_update_person` | R2 write | no | chat path: engine, policy `enabled:false` |
| 5 | `ps_delete_person` | R2 write | **yes** | chat path: engine, policy `enabled:false` |
| 6 | `ps_search_by_job_title` | R1 read | no | chat path: engine, runs, audit row |
| 7 | `ps_filter_by_sex` | R1 read | no | chat path: engine, runs, audit row |
| 8 | `ps_filter_by_age` | R1 read | no | chat path: engine, runs, audit row |

Three model-facing routes exist, and on `main` all are closed or governed:

1. **MCP surface — closed.** With `spring.ai.mcp.server.enabled=true` the host publishes **zero** tools:
   `PersonToolCallbacks` is deliberately not a `ToolCallback` / `List<ToolCallback>` /
   `ToolCallbackProvider` shape, and the declaration guard refuses any other tool-bearing bean.
2. **Chat surface — governed but unreachable over HTTP.** `AiChatMessageServiceImpl:403,422-423` wraps every
   resolved name with `ChatToolGovernor`; the governor routes each call to `GovernedExecutionEngine`
   (`YudaoChatToolGovernor.java:141-155`), with identity from the host directory, never the caller
   (`:214-220`). The AI HTTP surface answers 404 (`/admin-api/ai/**`, D52 ①).
3. **Deployment catalogue — closed.** `HOST_ASSEMBLED` registration keeps the eight out of every ai1
   agent's `catalogue()`.

## 3. Real HTTP reading — not repeated in this session; the standing reading is cited

**Not run in this session.** Reasons, stated rather than papered over:

- The current checkout has no standalone fat jar: `yudao-server/target/yudao-server.jar` was 575,646 bytes
  at 13:01, mid-build, not the ~549 MB runnable artifact.
- Another session holds this shared checkout's work and its own stack: a host on port 48251
  (`w56_audit`, worktree `funny-elion-520290`) and another on 48311 (`bl04`), both with MCP **off**, plus
  `w56-pg` / `w56-redis` and other containers. Rebuilding here would be a concurrent build on one checkout,
  which this project's discipline forbids; starting a second stack would collide with theirs.
- The reading that this criterion asks for already exists and remains valid: W16's sheet
  (`KeelBase-Vue-Pro/handoff/w16-ps-boundary-2026-12-14.md` §3) ran a real stack with
  `spring.ai.mcp.server.enabled=true`, `protocol=streamable`, `keelbase.coverage.host-own-ai-path=true`,
  and recorded: admin `initialize` **200**, ordinary console user (`common` only) `initialize` **401**
  (`the bearer token does not name a super administrator`), admin `tools/list` **`{"tools":[]}`**, admin
  `tools/call ps_get_all_persons` **Unknown tool**, AI chat send **404**.
- Provenance check performed here: `YudaoMcpAuthGate` has **no commit since `4fce2d6d03`**; the 12-11 jar
  contained that commit; the super-admin refusal is still at `:156-160` with the check at `:304`. So the
  refusal reading is the current `main` behaviour, not a stale one. W55/W33 today cite the same reading
  (E4) and add none.

If a fresh reading is required, it must be taken on a separate checkout/stack, not this one while another
session owns it.

## 4. Does `host-ai-path=true` let the eight bypass governance? No live bypass

`keelbase.coverage.host-own-ai-path` is a **coverage declaration**, not a switch: its only consumer is
`YudaoMcpGovernanceDeclarationGuard`, and it neither wraps nor routes a call. Raising it makes the coverage
report state a gap; it opens no path.

The three bypass edges named by W16 and their current status on `main` (`53b5c055`):

| Edge | What would re-open a bypass | Status on `main` |
|---|---|---|
| E1 — ownership gap | another registrar wins a `ps_*` name; the chat path hands back the raw delegate | **closed**: `SAMPLE_TOOLS` + `RefusedSampleTool` fail closed (`YudaoChatToolGovernor.java:97-100,145-147,357-369`) |
| E2 — raw MCP-client callbacks | chat surface re-enabled and a role carries `mcpClientNames`; `AiChatMessageServiceImpl:437-443` adds `SyncMcpToolCallbackProvider` callbacks ungoverned | **open, design-only**: fixing it touches the upstream module assembly; needs a product ruling |
| E3 — declaration excuses a tool bean | MCP-on host publishes a tool bean while the declaration is `true` | **closed**: the guard refuses any bean outside a `GovernedPublisher`, whatever the declaration says (`YudaoMcpGovernanceDeclarationGuard.java:106-139`) |

## 5. In-flight route B (B-1) changes the boundary once it lands

The working tree of the shared checkout currently carries an **uncommitted, user-ruled** implementation
(claim row `BL-03-B1`, "user ruled: proceed with B-1"): an MCP-on host publishes the **five read** tools
through a `GovernedPublisher` whose every call goes to `GovernedExecutionEngine`, with the authenticated
super-administrator subject carried per request by `YudaoMcpCaller`. The three writes stay unpublished.

Consequences for this boundary, once it lands:

- The five reads are still governed: engine risk level, identity, and audit rows. They do **not** bypass.
- The publication set is checked at assembly against `governor.owns(name)`; a listed-but-unregistered name
  fails startup (`YudaoMcpGovernedTools.java:84-95`). Publication drift therefore fails closed.
- Absent caller identity becomes the runtime's no-identity sentinel and the engine refuses; it never falls
  back to the host directory's owner. A thread-local that does not reach the executing thread fails closed.
- **New consequence to note:** the publisher bean is `matchIfMissing=true` on
  `spring.ai.mcp.server.enabled` (`YudaoMcpGovernedTools.java:77-79`). The shipped `application.yaml` still
  writes `false`, so the default deployment stays off; but a deployment that *deletes* the key would now
  publish five governed read tools, where before it published zero. That is a change in the "absent key"
  case, not in the default.
- Publishing writes over MCP remains a **product decision** and is deliberately not done.

This sheet does not decide B-1; it only states the boundary before and after it. B-1 has its own claim row
and owner.

## 6. Two minimal fixes (options, no preference expressed)

**Fix A — fail closed on a lost sample name (host side, one class).** A static set of the eight names; when
a sample name is not owned, return a refusing callback instead of the delegate. Closes E1; does not touch
upstream or change non-`ps_*` handling. **Landed in `main` as `53b5c055`** (`SAMPLE_TOOLS`,
`RefusedSampleTool`, plus regression test).

**Fix B — refuse an MCP-on host that publishes an ungoverned tool bean.** Drop the declaration's exemption;
refuse at startup any tool-bearing bean that is not a governed publisher. Closes E3. **Landed in `main` as
`53b5c055`**, and route B narrows the exception to the `GovernedPublisher` interface.

Neither fix closes E2. The E2 fix (wrap the raw MCP-client callbacks and fail closed when the governor is
absent) is design-only because it changes upstream module assembly.

## 7. MCP default-off is unchanged

`yudao-server/src/main/resources/application.yaml:187` writes `spring.ai.mcp.server.enabled: false`.
`YudaoMcpAuthWebConfig` installs the gate only when the key is `true` or missing. `AiAutoConfiguration`'s
ungoverned `List<ToolCallback>` exists only when the key is explicitly `false`. Default off ⇒ no MCP
surface, no gate, no published tool. Neither W16, W48 nor this sheet changes that.

## 8. Who decides

- **E2 fix** (upstream chat assembly): the user/CTO, because it reverses a product-surface boundary
  (D52 ①) and touches `yudao-module-ai`.
- **Publishing writes over MCP**: the user/CTO, a product ruling on "an audit row without human approval".
- **Route B / B-1 itself**: already ruled ("proceed with B-1"); completion belongs to its own session.
- No code change follows from this sheet.

## 9. Limits

- One machine; the standing HTTP reading is W16's 12-11 jar, not a fresh rebuild (gate class verified
  unchanged since `4fce2d6d03`).
- `main` moved during this read (`43b4219b6a` → `cd2965b1c8`, a W55 doc copy removal); neither commit
  touches the gate, governor or guard, so no conclusion changes.
- The shared checkout is dirty from another session (route B); this sheet reads it to state the boundary
  but does not depend on it for the `main` conclusions.
- No mutating `ps_*` tool was executed end-to-end.

---

# Part II · 中文

## 1. 祖先核对：残余内容以 `4fce2d6d03` 入 `main`，`f8ce123545` 不是祖先

```
$ git merge-base --is-ancestor 4fce2d6d03 origin/main; echo exit=$?
exit=0
$ git merge-base --is-ancestor f8ce123545 origin/main; echo exit=$?
exit=1
$ git cherry main f8ce123545
+ f8ce12354555da52fbc1525a5bb23354f6a1237b
```

两条提交标题相同、diffstat 也相同（2 个文件、362 行新增、25 行删除），是同一处改动落在两个基线上。
按角色判据在树里出现的次数即可分清：

| 树 | `YudaoMcpAuthGate.java` 中 `isSuperAdministrator` 出现次数 |
|---|---|
| `f8ce123545` | 0 |
| `4fce2d6d03` | 2 |
| `main`（本次读数时） | 2 |

`git log 4fce2d6d03..main -- <YudaoMcpAuthGate.java>` 为空，`git diff 4fce2d6d03..main --` 该文件也为空，
故 `main` 的闸文件与 `4fce2d6d03` 逐字节相同。交付 SHA 记 **`4fce2d6d03`**；`f8ce123545` 本身不是祖先，
不得作为交付 SHA 引用。「内容入了」不等于「这个 SHA 入了」：rebase / cherry-pick 会产生新的 SHA。

## 2. 八个 `ps_*` 工具：名字、来源与当前的受治理路径

八个都是上游示例回调（`yudao-module-ai` 的 `PersonToolCallbacks` / `PersonService`）。宿主把它们以
`Origin.HOST_ASSEMBLED` 注册进 `ToolRegistry`（`YudaoChatToolGovernor.java:173-206`），故 `catalogue()`
不会多出它们。

| # | 名字 | 风险级 | 仅管理员 | 当前 `main` 上到达模型的路径 |
|---|---|---|---|---|
| 1 | `ps_create_person` | R2 写 | 否 | 聊天路径：引擎，策略 `enabled:false` |
| 2 | `ps_get_person_by_id` | R1 读 | 否 | 聊天路径：引擎，执行并留审计行 |
| 3 | `ps_get_all_persons` | R1 读 | 否 | 聊天路径：引擎，执行并留审计行 |
| 4 | `ps_update_person` | R2 写 | 否 | 聊天路径：引擎，策略 `enabled:false` |
| 5 | `ps_delete_person` | R2 写 | **是** | 聊天路径：引擎，策略 `enabled:false` |
| 6 | `ps_search_by_job_title` | R1 读 | 否 | 聊天路径：引擎，执行并留审计行 |
| 7 | `ps_filter_by_sex` | R1 读 | 否 | 聊天路径：引擎，执行并留审计行 |
| 8 | `ps_filter_by_age` | R1 读 | 否 | 聊天路径：引擎，执行并留审计行 |

面向模型的三条路由，在 `main` 上都已关闭或受治理：

1. **MCP 面——已关闭。** `spring.ai.mcp.server.enabled=true` 时宿主发布**零个**工具：
   `PersonToolCallbacks` 刻意不是 `ToolCallback` / `List<ToolCallback>` / `ToolCallbackProvider` 形状，
   声明守卫拒绝其它任何工具型 bean。
2. **聊天面——受治理但经 HTTP 不可达。** `AiChatMessageServiceImpl:403,422-423` 对每个解析出的名字做
   governor 包装；governor 把每次调用送进 `GovernedExecutionEngine`（`YudaoChatToolGovernor.java:141-155`），
   身份取自宿主名录、从不由调用方自述（`:214-220`）。AI 的 HTTP 面答 404（`/admin-api/ai/**`，D52 ①）。
3. **部署目录——已关闭。** `HOST_ASSEMBLED` 注册使八个工具不会进入任何 ai1 agent 的 `catalogue()`。

## 3. 真实 HTTP 读数——本会话未复跑，引用既有读数

**本会话未跑。** 原因如实写明，不用静态阅读冒充：

- 当前检出没有可直接运行的 fat jar：`yudao-server/target/yudao-server.jar` 在 13:01 只有 575,646 字节，
  处于构建中途，不是约 549 MB 的可执行产物。
- 共用检出正被另一会话占用：48251 端口一台宿主（`w56_audit`，worktree `funny-elion-520290`）、48311
  端口另一台（`bl04`），两台都**未开 MCP**；另有 `w56-pg` / `w56-redis` 等容器。在此重构建就是同一检出上
  的并发构建，本项目纪律禁止；另起一套栈会与他们的端口/库冲突。
- 本判据要的读数已经存在且仍有效：W16 的决定单
  （`KeelBase-Vue-Pro/handoff/w16-ps-boundary-2026-12-14.md` §3）用真实栈、以
  `spring.ai.mcp.server.enabled=true`、`protocol=streamable`、`keelbase.coverage.host-own-ai-path=true`
  取到：管理员 `initialize` **200**，普通控制台用户（仅 `common`）`initialize` **401**
  （`the bearer token does not name a super administrator`），管理员 `tools/list` **`{"tools":[]}`**，
  管理员 `tools/call ps_get_all_persons` **Unknown tool**，AI 聊天发送 **404**。
- 本次所做的出处核对：`YudaoMcpAuthGate` **自 `4fce2d6d03` 后没有任何提交**；12-11 的 jar 含该提交；
  超管拒绝仍在 `:156-160`、判据在 `:304`。故该拒绝读数是当前 `main` 的行为，不是陈旧读数。W55/W33 今日
  引用同一读数（E4），未新增。

若必须要有新读数，应在独立检出/独立栈上取，而不是在另一会话占用期间抢这套。

## 4. `host-ai-path=true` 下八个是否绕过治理？不存在活的绕过

`keelbase.coverage.host-own-ai-path` 是一份**覆盖声明**，不是开关：唯一消费方是
`YudaoMcpGovernanceDeclarationGuard`，它既不包装、也不路由调用。抬高它只是让覆盖报告如实说出缺口，
不打开任何路径。

W16 点名的三条绕过边界及其在 `main`（`53b5c055`）上的现状：

| 边界 | 重新打开绕过的条件 | `main` 现状 |
|---|---|---|
| E1——所有权缺口 | 别的注册方抢走某个 `ps_*` 名字；聊天路径把原始 delegate 交回 | **已关闭**：`SAMPLE_TOOLS` + `RefusedSampleTool` 失败关闭（`YudaoChatToolGovernor.java:97-100,145-147,357-369`） |
| E2——原始 MCP 客户端回调 | 聊天面重新打开且角色带 `mcpClientNames`；`AiChatMessageServiceImpl:437-443` 不经治理直接加入 `SyncMcpToolCallbackProvider` 回调 | **仍开着，只出设计**：修它要改上游模块装配，需产品裁定 |
| E3——声明为工具 bean 豁免 | 开 MCP 的宿主在声明为 `true` 时发布工具 bean | **已关闭**：守卫对 `GovernedPublisher` 之外的任何 bean 一律拒绝，不论声明为何（`YudaoMcpGovernanceDeclarationGuard.java:106-139`） |

## 5. 在途的路线 B（B-1）落地后会改变边界

共用检出的工作树里有一份**未提交、但已经用户裁定**的实现（认领行 `BL-03-B1`，「用户裁定：推进 B-1」）：
开 MCP 的宿主经 `GovernedPublisher` 发布**五个读**工具，每个回调都落进 `GovernedExecutionEngine`，已认证
的超管主体由 `YudaoMcpCaller` 按请求携带。三个写工具不发布。

落地后对本边界的影响：

- 五个读工具仍受治理：风险级、身份、审计行都在。它们**不绕过**。
- 发布清单在装配时按 `governor.owns(name)` 核对；列了却未注册的名字让启动失败
  （`YudaoMcpGovernedTools.java:84-95`）。发布清单漂移因此失败关闭。
- 调用方身份缺失即交给无身份哨兵、由引擎拒绝，绝不回落成宿主名录的所有者。线程本地值到不了执行线程时
  同样失败关闭。
- **新增一条要留意：** 发布器 bean 在 `spring.ai.mcp.server.enabled` 上取 `matchIfMissing=true`
  （`YudaoMcpGovernedTools.java:77-79`）。随附的 `application.yaml` 仍写 `false`，故默认部署仍是关；
  但一个**删掉该键**的部署会发布五个受治理读工具，而从前是零工具。变的是「键缺失」这一格，不是默认。

MCP 上发布写工具仍是**产品决定**，刻意不做。本单不裁定 B-1，只陈述它前后边界；B-1 有独立的认领行与
负责人。

## 6. 两个最小修法（并列选项，不预设取舍）

**修法 A——对丢失的示例名失败关闭（宿主侧，一个类）。** 建一个八个名字的静态集合；当示例名不在
`owned` 里时返回拒绝回调，而不是 delegate。关闭 E1；不碰上游，也不改变非 `ps_*` 工具的处理。
**已在 `main` 落地（`53b5c055`）**：`SAMPLE_TOOLS`、`RefusedSampleTool` 及回归用例。

**修法 B——开 MCP 却发布未受治理工具 bean 的宿主拒绝启动。** 取消声明的豁免；启动时拒绝 `GovernedPublisher`
之外的任何工具型 bean。关闭 E3。**已在 `main` 落地（`53b5c055`）**，且路线 B 把例外收窄为
`GovernedPublisher` 接口。

两者都不关闭 E2。E2 的修法（包装原始 MCP 客户端回调、governor 缺席时失败关闭）因改上游模块装配，只出设计。

## 7. MCP 默认关的结论不变

`yudao-server/src/main/resources/application.yaml:187` 写死 `spring.ai.mcp.server.enabled: false`。
`YudaoMcpAuthWebConfig` 仅在该键为 `true` 或缺省时安装闸。`AiAutoConfiguration` 的未受治理
`List<ToolCallback>` 仅在该键显式为 `false` 时存在。默认关 ⇒ 无 MCP 面、无闸、不发布任何工具。
W16、W48 与本单都不改变这一点。

## 8. 需要谁拍板

- **E2 修法**（上游聊天装配）：用户/CTO——它逆转一条产品面边界（D52 ①），且动 `yudao-module-ai`。
- **在 MCP 上发布写工具**：用户/CTO——这是「有审计行、无人工批准」的产品裁定。
- **路线 B / B-1 本身**：已裁定（「推进 B-1」）；完成交付归它自己的会话。
- 本单不引起任何代码改动。

## 9. 本单边界

- 单机；引用的 HTTP 读数是 W16 的 12-11 jar 读数，不是新构建（闸类自 `4fce2d6d03` 起已逐字节核为未变）。
- 阅读期间 `main` 移动过（`43b4219b6a` → `cd2965b1c8`，一次 W55 文档副本删除）；两者都不动闸、governor
  或守卫，结论不变。
- 共用检出因另一会话（路线 B）而脏；本单读它只为陈述边界，`main` 上的结论不依赖它。
- 未端到端执行任何会改数据的 `ps_*` 工具。
