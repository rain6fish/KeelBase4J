# Host pin decision — `KeelBase-Vue-Pro` against `KeelBase4J` 0.1.23 / 宿主 pin 决策单

Read-only investigation dated 2026-12-15. Nothing was changed in either repository: no `pom.xml` edit, no
commit, no push. The only write is this file.

只读调查，2026-12-15。两个仓都没有改动：未改 `pom.xml`、未提交、未推送。本次唯一的写入是本文件。

> **Status: superseded (2026-12-25).** The "do not move the pin" decision — holding `0.1.22` / contract
> `v1.24.0` — was later overturned. The host moved to `0.1.24` / `v1.28.0` on 2026-12-19
> (`KeelBase-Vue-Pro` `2a3094d20e`), then to `0.1.25` / `v1.30.0` on 2026-12-24 (`7dac110d40`). The text
> below is the 2026-12-15 decision, kept as history; the current pin is `0.1.25` / `v1.30.0`.
>
> **〔2026-12-25 记录更正 · 本决策单已作废〕** 结论「**不抬 pin**（保持 `0.1.22` / 契约 `v1.24.0`）」已被后续提交推翻：
> 宿主先在 **2026-12-19** 抬到 `0.1.24` / `v1.28.0`（`KeelBase-Vue-Pro` `2a3094d20e`），再于 **2026-12-24**
> 抬到 `0.1.25` / `v1.30.0`（`7dac110d40`）。下文为 2026-12-15 决策时的原文，保留为历史；现行 pin 以
> `0.1.25` / `v1.30.0` 为准。

---

## English

### 1. The pin as it stands

| Where | What it says | File:line |
| --- | --- | --- |
| `yudao-server` (core) | `keelbase4j-core 0.1.22` | `yudao-server/pom.xml:39` |
| `yudao-server` (adapter) | `keelbase4j-springai 0.1.22` | `yudao-server/pom.xml:55` |
| `yudao-module-ai1-springai` | `keelbase4j-core 0.1.22` | `yudao-module-ai1-springai/pom.xml:44` |
| `keelbase-codegen` | `keelbase4j-protocol 0.1.22` | `keelbase-codegen/pom.xml:41` |
| README (en) | pins `0.1.22`, answers contract `v1.24.0`, names `claim_settle` as the v1.25 object it does not consume | `README.md:146-153` |
| README (zh) | same statement | `README.zh-CN.md:131-136` |

Read back with `git grep -n '<version>0.1.22</version>' -- '*pom.xml'` — four declarations, no fifth.
The host carries no separate contract pin; the declared contract version exists only in those two README
sections. `KeelBase4J v0.1.23` answers for contract `v1.28.0` (its tag body says so), so the declared
distance is runtime one patch release and contract four versions — already registered by W67 as declared,
not blocking.

### 2. What 0.1.23 adds over 0.1.22

From `git log --oneline v0.1.22..v0.1.23`, the v0.1.23 tag body and `CHANGELOG.md`:

- **`claim_settle`** — accepted as an `AuditAction` word under `audit-payload` v5; no runtime write path
  emits it (the runtime settles a claim by moving the ledger row). `AuditAction.java` only.
- **Failure-semantics v2** — a conformance test now reads v2; the runtime declares it cannot reproduce
  the destination-binding case.
- **Audit-payload v4/v5, outcome vocabulary v4** — adds terminal outcome `unknown` for a write that may
  have landed outside a wrapping transaction; the vendored snapshot moves to v1.28.0 / schema v9.
- **Level-2 transactional outbox + V19** — the only schema change between the tags
  (`diff` of `keelbase4j-core/src/main/resources/db` shows exactly `V19__audit_terminal_outbox.sql` in h2,
  mysql, postgresql). Mode defaults to `outbox`; `keelbase.audit.terminal.mode=inline` restores the
  previous boundary. Level-3 guards (`drainable`, `claimForDispatch`, `dispatchLeased`, purge) ship
  without a drainer.
- **Stable write key** — the claim/effect idempotency key is derived from recursively sorted arguments
  instead of insertion-ordered JSON; existing rows are not migrated.
- **`sync-vectors.sh --check` header** and the contract pin — Java-side tooling, nothing a host imports.

API surface: `ExecutionOutcome`, `AuditLog` and every class the host imports are unchanged; `AiTool`
gains one default method (`writesWithinTransaction()`, default `true`), and no HTTP endpoint is added
(`git diff` over `runtime/web` is empty). `keelbase4j-springai` has no source change. So a bump would be
source- and binary-compatible; the changes that reach a host are the V19 migration and the default
transaction boundary, not compilation.

### 3. What the host actually consumes

`git grep` over the host, excluding `handoff/`, `docs/` and conformance reports:

| Probe | Result |
| --- | --- |
| `claim_settle` | zero hits outside the two README boundary statements |
| `AuditTerminalOutbox`, `outbox`, `drainable` | zero hits in production code (only a prose line in `keelbase-docs/KEELBASE-AUDIT-TRANSACTION.md`) |
| `keelbase.audit.terminal.mode`, `keelbase.audit.granularity` | zero hits; deploy configs pass only `--keelbase.audit.hmac-key` |
| `failure-semantics` | zero hits |
| outcome `unknown` | no host branch handles it; `Ai1GovernedOutcome` falls through to `error()`/raw status |

The runtime imports the host actually uses are the 0.1.x stable ones: `ExecutionOutcome`,
`AuditService`, `AuditLog`, `AuditLogRepository`, `AuditChainHead`, `GovernancePolicyStore`,
`ExecutionTraceHolder`, `AiTool`/`ToolResult`/`Principal`, `authz`/`pipeline`. The embedded console's
`labels.ts` keeps a closed outcome set of `ai-audit-log-row` v5 — `attempted`, `executed`, `pending`,
`blocked`, `refused`, `declined`, `failed`, `approved`, `timeout`, `revoked` — with **no `unknown`**
(`keelbase-ui/host-overlay/src/keelbase/labels.ts:37-40`); an unrecognised code falls back to the raw
word by design, so this degrades rather than breaks.

### 4. Decision

**Do not move the pin.** No production path in the host uses an object or endpoint introduced by 0.1.23,
so the release-rhythm rule ("a bump needs a named consumer or a fix item") is not met on the consumer
side. The gap stays declared at `0.1.22` / contract `v1.24.0`, and the W67 ledger remains the record.

### 5. Impact if a bump is ever taken

- **Schema:** V19 runs on host startup (Flyway, baselined at 0) — additive, but it changes the host's DB
  and should be proved against a copy of the host schema first.
- **Transaction boundary:** level-2 outbox is the default; a bookkeeping failure would roll back the
  local business write. The host sets no `terminal.mode`, so it would inherit that. Decide explicitly:
  `outbox` or `inline`.
- **Audit console:** add `unknown` to the outcome vocabulary (word, colour, i18n keys) or accept the raw
  code; an `unknown` row would otherwise read as a code.
- **Remote tool adapters:** check whether any host `AiTool` that writes remotely (e.g.
  `Ai1ExternalToolAdapter`) must override `writesWithinTransaction()` to `false`; the default is `true`.
  Its `resultType()` is null today, so the engine may not classify it as a write at all — verify, do not
  assume.
- **Write key:** no migration; calls whose old argument order was unsorted can produce a new key.
- **Contract declaration:** the README pin statement and the matrix row move to `0.1.23` / `v1.28.0`.

### 6. Review triggers

Reopen this decision on the first of:

1. A project or feature needing `claim_settle` on the chain, an outbox drainer, or failure-semantics v2
   assertions in the host's own conformance run.
2. A duplicate-write incident traced to the argument-order idempotency key (the defect 0.1.23 fixes).
3. A host decision to run the level-2 transactional boundary for audit completeness.
4. The next host release that already re-tests the full stack, when a pin bump can ride that gate.

---

## 中文

### 一、现状 pin

| 位置 | 声明 | 文件:行 |
| --- | --- | --- |
| `yudao-server`（core） | `keelbase4j-core 0.1.22` | `yudao-server/pom.xml:39` |
| `yudao-server`（适配器） | `keelbase4j-springai 0.1.22` | `yudao-server/pom.xml:55` |
| `yudao-module-ai1-springai` | `keelbase4j-core 0.1.22` | `yudao-module-ai1-springai/pom.xml:44` |
| `keelbase-codegen` | `keelbase4j-protocol 0.1.22` | `keelbase-codegen/pom.xml:41` |
| README（英） | 钉 `0.1.22`、应答契约 `v1.24.0`，并点名 `claim_settle` 为本仓不消费的 v1.25 对象 | `README.md:146-153` |
| README（中） | 同上 | `README.zh-CN.md:131-136` |

复跑 `git grep -n '<version>0.1.22</version>' -- '*pom.xml'` 得四处，无第五处。宿主没有独立的契约 pin，
声明契约版本只在那两节 README 里。`KeelBase4J v0.1.23` 按契约 `v1.28.0` 作答（其 tag 正文写明），故差距是
运行时一个补丁版、契约四个版本 —— W67 已登记为「已声明、不阻断」。

### 二、0.1.23 相对 0.1.22 多了什么

依据 `git log --oneline v0.1.22..v0.1.23`、v0.1.23 tag 正文与 `CHANGELOG.md`：

- **`claim_settle`** —— 在 `audit-payload` v5 下作为 `AuditAction` 的词被接纳；运行时没有写路径发它
  （写声明以台账行移到 `settled` 结清）。改动只在 `AuditAction.java`。
- **failure-semantics v2** —— 一致性测试改读 v2，并声明无法复现目的地绑定那一例。
- **audit-payload v4/v5、结局词表 v4** —— 新增终局结局 `unknown`（写在事务之外、可能已落地的失败）；快照
  前移到 v1.28.0 / schema v9。
- **第 2 档事务性 outbox 与 V19** —— 两 tag 之间**唯一**的 schema 变化（`diff` 迁移目录：h2、mysql、
  postgresql 各一条 `V19__audit_terminal_outbox.sql`）。模式默认为 `outbox`，`keelbase.audit.terminal.mode=inline`
  恢复原边界。第 3 档排空守卫（`drainable`、`claimForDispatch`、`dispatchLeased`、purge）只带守卫、不带排空端。
- **稳定写键** —— 写声明/副作用幂等键改由递归排序的实参推导，不再依赖插入序；存量行不迁移。
- **`sync-vectors.sh --check` 头行**与契约 pin —— Java 侧工具，宿主不导入。

API 面：`ExecutionOutcome`、`AuditLog` 以及宿主导入的其余类均未变；`AiTool` 只加了一个默认方法
（`writesWithinTransaction()`，默认 `true`）；`runtime/web` 的 `diff` 为空，没有新增端点；
`keelbase4j-springai` 无源码改动。故若抬 pin，源码与二进制都兼容；真正会落到宿主身上的是 V19 迁移与默认事务
边界，而不是编译。

### 三、宿主实际消费面

对宿主 `git grep`（排除 `handoff/`、`docs/` 与 conformance 报告）：

| 探查 | 结果 |
| --- | --- |
| `claim_settle` | 除两处 README 边界声明外零命中 |
| `AuditTerminalOutbox`、`outbox`、`drainable` | 生产代码零命中（仅 `keelbase-docs/KEELBASE-AUDIT-TRANSACTION.md` 一句散文） |
| `keelbase.audit.terminal.mode`、`keelbase.audit.granularity` | 零命中；部署配置只传 `--keelbase.audit.hmac-key` |
| `failure-semantics` | 零命中 |
| 结局 `unknown` | 宿主无分支处理；`Ai1GovernedOutcome` 回落到 `error()` / 原状态串 |

宿主导入的运行时类都是 0.1.x 稳定面：`ExecutionOutcome`、`AuditService`、`AuditLog`、
`AuditLogRepository`、`AuditChainHead`、`GovernancePolicyStore`、`ExecutionTraceHolder`、
`AiTool`/`ToolResult`/`Principal`、`authz`/`pipeline`。内嵌控制台的 `labels.ts` 保持
`ai-audit-log-row` v5 的封闭结局集 —— `attempted`、`executed`、`pending`、`blocked`、`refused`、
`declined`、`failed`、`approved`、`timeout`、`revoked` —— **没有 `unknown`**
（`keelbase-ui/host-overlay/src/keelbase/labels.ts:37-40`）；不认识的码按设计回落到原词，故这是降级而非
故障。

### 四、结论

**不抬 pin。** 宿主没有任何生产路径使用 0.1.23 引入的对象或端点，发布节奏规则（「抬 pin 需要具名消费方或
修复项」）在消费方这一侧不成立。差距继续按已声明处理，停在 `0.1.22` / 契约 `v1.24.0`，W67 台账即记录。

### 五、若将来抬 pin 的影响面

- **Schema：** V19 会在宿主启动时由 Flyway（基线 0）执行 —— 属加性迁移，但会改宿主的库，应先对宿主
  schema 的副本证明一遍。
- **事务边界：** 第 2 档 outbox 默认生效；记账失败会回滚本地业务写。宿主未设 `terminal.mode`，会继承该默认，
  须显式决定 `outbox` 还是 `inline`。
- **审计控制台：** 要么给结局词表补 `unknown`（词、配色、i18n 键），要么接受原码显示；否则该行读作一串码。
- **远端工具适配器：** 检查宿主里写走远端的 `AiTool`（如 `Ai1ExternalToolAdapter`）是否须把
  `writesWithinTransaction()` 覆写为 `false`；默认是 `true`。它当前 `resultType()` 为 null，引擎可能根本不把
  它算作写 —— 这一点要核，不能假设。
- **写键：** 不做迁移；旧参数顺序未排序的调用会得到新键。
- **契约声明：** README 的 pin 段与矩阵行随之前移到 `0.1.23` / `v1.28.0`。

### 六、复审触发

出现下列任一情况即重开本决策：

1. 有项目或功能需要在链上出现 `claim_settle`、需要 outbox 排空端，或宿主自己的 conformance 要断言
   failure-semantics v2。
2. 出现追溯到「实参顺序影响幂等键」这一缺陷（0.1.23 所修）的重复写入事故。
3. 宿主决定启用第 2 档事务边界以补全审计。
4. 宿主下一次本就要重跑全栈的门禁，抬 pin 可以搭那次门禁一起过。
