# Contract impact: BL-93 and BL-94 on the Java line / 契约影响：BL-93 与 BL-94 对本线

This document records the consumer surface, not a change to protocol semantics. If either item
reaches a contract bump, the places listed here are the ones a consumer must revisit; nothing in
this document grants or performs such a bump.

本文记录消费面，不改协议语义。若其中任一项走到契约升版，消费方必须回看的正是这里列出的位置；
本文既不授权、也不执行任何升版。

## BL-93 — off-chain attribution columns on audit rows (C-3) / 审计行的链外归因列（C-3）

**Contract state.** `ai-audit-log-row` v5 added `outcome` (a frozen result vocabulary) and `tool`;
v7 added `not_executed`; v9 added `unknown`. The columns are chain-external and never enter the hash
payload, so adding them leaves every existing chain verifiable.

**契约现状。** `ai-audit-log-row` v5 新增 `outcome`（冻结结果词表）与 `tool`；v7 新增
`not_executed`；v9 新增 `unknown`。两列都是链外列，永不进入哈希载荷，故加列不破坏既有链的可验证性。

| Consumer in this repository / 本仓消费方 | Role / 作用 |
|---|---|
| `conformance/vectors/ai-audit-log-outcome-v4-vector.json:3` | Vendored vocabulary input; names the row schema it belongs to. / vendored 词表输入，并声明所属行 schema。 |
| `conformance/vectors/schemas/v9/ai-audit-log-row.schema.json:1` | Frozen row shape carrying `outcome` and `tool`. / 带 `outcome` 与 `tool` 的冻结行形状。 |
| `keelbase4j-core/src/main/java/cn/com/keelbase/runtime/audit/AuditLog.java:62,72` | Entity columns, declared chain-external. / 实体列，声明为链外。 |
| `keelbase4j-core/src/main/java/cn/com/keelbase/runtime/audit/AuditService.java:143-144,171-172,187-188,212,255` | Append paths that write `outcome` and `tool`. / 写入 `outcome` 与 `tool` 的追加路径。 |
| `keelbase4j-core/src/main/java/cn/com/keelbase/runtime/web/AuditController.java:183,255` | Read surface; filters by error/outcome. / 读面，按错误/结局筛选。 |
| `keelbase4j-core/src/main/resources/db/keelbase-migration/{h2,mysql,postgresql}/V7__audit_row_outcome_and_tool.sql` | Adds the two columns in every dialect. / 三种方言各自加两列。 |
| `keelbase4j-core/src/main/resources/db/keelbase-migration/{h2,mysql,postgresql}/V8__audit_row_outcome_backfill.sql` | Backfills existing rows. / 回填存量行。 |
| `keelbase4j-runtime/src/test/java/cn/com/keelbase/runtime/AuditLogReadTest.java:172-178` | Asserts every row's `outcome` is legal for its `action`, read from the vector. / 从向量读词表，断言每行的 `outcome` 对其 `action` 合法。 |
| `keelbase4j-runtime/src/test/java/cn/com/keelbase/runtime/ClaimReleaseTest.java:160-166` | Asserts the release row conforms to `ai-audit-log-row` and the vocabulary. / 断言释放行符合 `ai-audit-log-row` 与词表。 |
| `conformance/vectors/README.md:158` | Mapping table: vector → Java consumer. / 映射表：向量 → Java 消费方。 |
| `keelbase4j-core/src/main/java/cn/com/keelbase/runtime/audit/AuditTerminalOutbox.java:78-79` | Re-read 2026-12-22: the comment now names contract `v1.29.0`, so the stale-version candidate is closed. / 2026-12-22 复读：该注释已改为点名契约 `v1.29.0`，陈旧版本候选已关闭。 |

**Effect.** Additive only. A later contract change to the vocabulary or the row schema must revisit
the list above.

**影响。** 纯加性。日后契约若改词表或行 schema，必须回看上面这份清单。

## BL-94 — independent protocol version identity (CE-4) / 协议独立版本身份（CE-4）

**Contract state.** A proposal, contract-gated; its three deliverables (protocol semver, CHANGELOG,
compatibility policy) are tracked as BL-119. The Java line is already a declared consumer, through
four mechanisms:

**契约现状。** 尚为提案，受契约窗口门控；三件交付（协议 semver、CHANGELOG、兼容性政策）转 BL-119。
本 Java 线已通过四条机制声明为消费方：

| Consumer in this repository / 本仓消费方 | Role / 作用 |
|---|---|
| `pom.xml:200-216` | `contract-version` profile writes `KeelBase-Contract-Version` into every jar manifest (`:204` property, `:215` entry). / `contract-version` profile 把 `KeelBase-Contract-Version` 写进每个 jar 的清单。 |
| `scripts/check-jar-contract-version.sh:225-247` | Reads the entry back from built jars. / 从构建出的 jar 读回该条。 |
| `.github/workflows/ci.yml:426` | Contract `ref: v1.29.0`. / 契约 `ref: v1.29.0`。 |
| `.github/workflows/release.yml:193` | Same ref; the release refuses a mismatch. / 同一 ref；不一致时发布拒绝运行。 |
| `scripts/sync-vectors.sh:20-21,187-202` | Bumps and reads the two refs. / 抬升并读取两处 ref。 |
| `scripts/check-pin-lag.sh` | Compares the pin with the newest contract tag. / 把 pin 与契约最新 tag 比较。 |
| `scripts/check-push-order.mjs` | Lines up contract tag push, pin bump and consumer push (CT-4). / 对齐契约 tag 推送、pin bump 与消费方推送（CT-4）。 |
| `README.md:368,413` | Snapshot statement, now `v1.29.0`. / 快照陈述，现为 `v1.29.0`。 |
| `conformance/vectors/README.md:49` | Correspondence statement. / 对应关系陈述。 |
| `CLAUDE.md:56-63` | The rule that an artifact answers "which contract?". / 产物自答「哪一版契约？」的规则。 |

**Effect.** If BL-94 lands a protocol semver, these are the places that must distinguish the
implementation version from the protocol version. No code change is made by this task.

**影响。** 若 BL-94 落地协议 semver，需要区分实现版本与协议版本的正是这些位置。本任务不改代码。

## Cross-repository declarations (not landed) / 跨仓声明（未落地）

| Repository / 仓 | Location / 位置 | Reading → required / 现值 → 待改 |
|---|---|---|
| KeelBase | `README.md:318-319`, `README.zh-CN.md:307-308` | `v0.1.24 | v1.28.0` and `main | v1.29.0` — already correct; no change. / 已正确，不改。 |
| KeelBase | submodule `Server-NestJS/specs/protocol` | Committed pointer `bc46931` = `v1.29.0` (same peeled sha on both remotes, read 2026-12-22). The working tree is one commit ahead (`91ccecd`, family-section sync) and shows as an uncommitted submodule change in the main repository — recorded here, not changed. / 已提交指针 `bc46931` = `v1.29.0`（2026-12-22 读数，两远端 peel 同 sha）；工作树领先一笔（`91ccecd`，家族段同步），在主仓中显示为未提交的子模块改动 —— 仅记录，未改。 |
| KeelBase-Vue-Pro | `yudao-server/src/main/resources/application-keelbase.yaml:32-38` | Already reworded (read 2026-12-22): it separates the source pin (`0.1.24`, the pom) from the deployed artifact (`0.1.22`, 2026-12-15 reading). No change. / 已改写（2026-12-22 读数）：区分源码 pin（pom 的 `0.1.24`）与部署产物（`0.1.22`，2026-12-15 读数）。不改。 |
| KeelBase-Vue-Pro | `README.md:146-150`, `README.zh-CN.md:131-135` | States pin `0.1.24`, contract `v1.28.0` — correct for the pinned release; no change. / 对钉住的发布正确，不改。 |
| keelbase-contract | `README.md:221-262` describes consumers; no per-implementation version matrix. / 描述消费方，无逐实现版本矩阵。 | No change. / 不改。 |

## Readings, 2026-12-22 / 2026-12-22 读数

Remote readings are read-only; GitHub went through the local proxy, Gitee was read directly.

远端读数只读；GitHub 走本机代理，Gitee 直连。

| Reading / 读数 | Command / 命令 | Result / 结果 |
|---|---|---|
| Contract `v1.29.0`, GitHub | `git -c http.proxy=http://127.0.0.1:7890 ls-remote --tags origin "refs/tags/v1.29.0*"` | `37bbeb4 refs/tags/v1.29.0`, `bc46931 refs/tags/v1.29.0^{}` |
| Contract `v1.29.0`, Gitee | `git ls-remote --tags gitee "refs/tags/v1.29.0*"` | Same two lines / 同上两行 |
| `KeelBase4J` `v0.1.24`, GitHub and Gitee | `git ls-remote --tags <remote> "refs/tags/v0.1.24*"` | `2447d30 refs/tags/v0.1.24`, `41ff4f6 refs/tags/v0.1.24^{}` on both / 两远端同值 |
| `v0.1.24` GitHub release page | `gh release view v0.1.24 -R rain6fish/KeelBase4J --json ...` | Exists, not draft or prerelease, published 2026-12-16T12:41:16Z / 存在，非草稿、非预发布 |
| `v0.1.24` Gitee release page | `curl https://gitee.com/api/v5/repos/rain6fish/KeelBase4J/releases/tags/v0.1.24` | id `1463734`, `target_commitish` `41ff4f6` |

| Local reading / 本地读数 | Location / 位置 | Value / 值 |
|---|---|---|
| Workflow pins (main) | `.github/workflows/ci.yml:426`, `.github/workflows/release.yml:193` | `v1.29.0`; `scripts/check-pin-lag.sh --print-pin` prints the same / 同值 |
| Snapshot statements | `README.md:373`, `README.md:418`, `conformance/vectors/README.md:49` | `v1.29.0` |
| `v0.1.24` tag contents | `git show v0.1.24:.github/workflows/{ci,release}.yml`, `git show v0.1.24:README.md` | `v1.28.0` in both workflows (`:426`, `:193`) and README (`:368`), matching the matrix row / 与矩阵行一致 |
| Main-repo matrix | `KeelBase/README.md:318-319`, `KeelBase/README.zh-CN.md:307-308` | `v0.1.24 | v1.28.0`, `main | v1.29.0` |
| Matrix gate | `node scripts/check-contract-matrix.mjs` in `KeelBase` | exit 0; warning: pin leads the released tag by 1 unreleased commit (`91ccecd`) / 退出 0；告警：pin 领先已发布 tag 一笔未发布提交 |
| Host poms | `keelbase-codegen/pom.xml:41`, `yudao-module-ai1-springai/pom.xml:44`, `yudao-server/pom.xml:39,55` | `0.1.24` in all four / 四处均 `0.1.24` |
| Host declarations | `KeelBase-Vue-Pro/README.md:146-150`, `README.zh-CN.md:131-135` | Pin `0.1.24`, contract `v1.28.0`, explicitly no `v1.29.0` claim / 不主张 v1.29 |
