# v0.1.23 发布核验（2026-12-15）

只读核验；后经用户授权仅补记 GitHub Release 正文（未创建任何发布页、未重打 tag、未推送、
未改仓库既有文件）。

**结论先行**：发布完整——Central 四坐标 0.1.23 可达、metadata release=0.1.23，三个可发布 jar 自述
`KeelBase-Contract-Version: v1.28.0`，GitHub Release 页存在，两远端 tag 一致，Release 工作流成功。
唯一实质缺口是**发布说明漏记 W44 第 3 档排空守卫**（tag 正文与 GitHub Release 正文都漏，
CHANGELOG 有），与 0.1.11 漏记 execution↔trace 同类。无「说明写了但产物未含」的情形。

## 1. Central 四坐标（2026-12-15 实测）

| artifact | pom | jar | maven-metadata `<release>` |
|---|---|---|---|
| `keelbase4j`（父 pom） | 200 | 404（pom packaging，无 jar，正常） | 0.1.23 |
| `keelbase4j-protocol` | 200 | 200 | 0.1.23 |
| `keelbase4j-core` | 200 | 200 | 0.1.23 |
| `keelbase4j-springai` | 200 | 200 | 0.1.23 |

背景中「发布后一度 404」现已回转：四坐标 pom 均 200、jar 齐（父 pom 除外），索引延迟已结束。

## 2. jar 自述契约版本

- Central 下载 `keelbase4j-core-0.1.23.jar`：sha1 `e2bb4cfc6668dfd90c09c8df6c233a419543c412`
  与 Central `.sha1` 一致；`META-INF/MANIFEST.MF` 含
  `Implementation-Version: 0.1.23`、`KeelBase-Contract-Version: v1.28.0`。
- 本机 `~/.m2` 的 `keelbase4j-protocol-0.1.23.jar`：同样 `KeelBase-Contract-Version: v1.28.0`。
- Central `keelbase4j-springai-0.1.23.jar`：同样 `KeelBase-Contract-Version: v1.28.0`。
- 三个可发布 jar 均有该行；未发现缺席。

## 3. 发布说明逐条对

比对对象：`git log --oneline v0.1.22..v0.1.23`（56 个提交，含 13 个 merge；tag 剥开为
`dba3a56`）、annotated tag `v0.1.23` 正文、`CHANGELOG.md` 的 `[0.1.23]` 条目、GitHub Release 正文。

### A. tag 实际包含但说明未提

1. **W44 第 3 档排空守卫（有守卫、无排空端）**——`markAlreadyTerminalAsDispatched()` /
   `markDispatchedIfTerminal(...)` / `drainable(...)` / `claimForDispatch(...)` /
   `dispatchLeased(...)` / `purgeDispatchedBefore(...)` / `purgeDispatched(...)`，内联终局追加取同一
   outbox 行锁。**CHANGELOG「新增」第一条有；tag 正文与 GitHub Release 正文都没有。** 代表提交：
   `a1ce344`、`ab3066f`、`850e06f`、`fefbddb`、`c2256e4`、`d30a5f4`、`57fd2a7`、`c56ade8`、
   `64999fa`、`bc3a1fd`、`7074e42`、`117f7b3`/`bd78705`、`10e7995`/`e4fff5b`。
2. 两条覆盖缺口镜像（`record-review-not-applicable`、`tool-output-not-in-audit-row`）与运行时豁免事实
   ——tag 正文未提；GitHub Release 用一行概括提了。提交：`17df59c`、`b56fa66`、`aedda34`、
   `cf4e299`、`01cbc6b`。
3. MCP 写保持在本地业务事务之外（`McpToolAdapter.writesWithinTransaction() == false`）——tag 正文未提；
   GitHub Release 提了。提交：`a1ce344`、`ab3066f`、`7fbd98d`。
4. `scripts/host-up.sh` 一条命令起 Java 宿主 + 半灌库坑——tag 正文未提；GitHub Release 提了。
   提交：`3d69ce6`、`e57aa11`。
5. 发布后 bump 门（把「高于最新 tag 的非 SNAPSHOT」视为发布窗口）——tag 正文未提；GitHub Release 提了。
   提交：`651422e`、`d758401`。
6. 快照校验忽略嵌套 worktree（`30ff065`）、证据签名向量 Java 覆盖记录（`60efb83`）、向量映射与
   双语注释对齐（`54bb270`）——三处说明均未提，工具/文档类。
7. claim_settle 的边界声明设计件与 FP-11 目的地绑定设计（`e1f6ca8`、`31ead9b`）——tag 正文只提
   「无法复现的缺口」，未提设计/边界交接件；属内部文档。

`execution↔trace`：本区间**没有**相关提交，不涉及（那是 0.1.11 的历史缺口）。

### B. 说明写了但 tag 未含

**无。** 逐项核过：

- 契约 v1.28.0 / 结局词表 v4 / schema v9：`conformance/vectors/README.md` 陈述 v1.28.0，
  `ai-audit-log-outcome-v4-vector.json` 与 `schemas/` v1…v9 均在快照内 ✓
- V19 三方言加性：h2/mysql/postgresql 三个 `V19__audit_terminal_outbox.sql` 均为
  `CREATE TABLE` + `CREATE INDEX`，无 `ALTER`/`DROP` ✓
- 模式默认 outbox、`inline` 恢复：`GovernedExecutionEngine.java:128`
  `@Value("${keelbase.audit.terminal.mode:outbox}")`，`application.properties:58` 同值 ✓
- 内联终局追加取同一 outbox 行锁：`AuditTerminalOutboxService.appendTerminalInline` /
  `markDispatchedIfTerminal` 在行锁下重读 ✓
- `unknown` 结局：词表 v4 与代码路径均在 ✓
- `claim_settle` 仅作为词、无生产写路径：只在 `AuditAction` 与 `AuditPayloadActionsTest` 出现 ✓
- failure-semantics 读 v2：`FailureSemanticsTest.java:137` 读 `failure-semantics-v2-vector.json` ✓
- `sync-vectors.sh --check` 头行打印来源提交与 CI pin：`scripts/sync-vectors.sh:47-49`、`87-88` ✓
- 每个发布 jar 自述契约版本：protocol/core/springai 三个 jar manifest 均有 `v1.28.0` ✓

## 4. 发布页状态

- **GitHub Release `v0.1.23` 已存在**：draft=false、prerelease=false、author=rain6fish、
  created 2026-12-14T11:54:06Z、published 2026-12-14T12:10:22Z，
  <https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.23>。
  `gh release list -L 8` 同时显示 v0.1.23/22/21/20…——背景中「GitHub Releases 止于 v0.1.20」
  **已不成立**（v0.1.21–23 页面现均存在）。
- Release 正文比 tag 正文多 4 条（覆盖缺口、MCP、host-up、bump 门）；原先同样漏第 3 档排空守卫，
  **2026-12-15 已补入**，现正文含该条。
- Gitee：`/releases` 列表页 200 但只列出 v0.1.20；`/releases/tag/v0.1.23` 302 后跟到
  blazearchive 下载并返回 400（Gitee reject）⇒ **Gitee Release 状态未核**（按不可达记录）。
- tag 两远端一致：annotated `9f47dec` → 提交 `dba3a56`（origin 与 gitee 读数相同）。
- Release 工作流 run `49280250595`：completed / success，headSha `dba3a56`。

## 5. 结论

发布完整：Central 0.1.23 四坐标 200、metadata release=0.1.23；三个可发布 jar 自述
`v1.28.0`（Central core jar 的 sha1 与索引一致）；GitHub Release 页存在且已发布；两远端 tag 一致；
发布工作流成功。

唯一实质缺口：tag 正文与 GitHub Release 正文都漏记 **W44 第 3 档排空守卫**（本版本 `Added` 的第一条、
体量最大的一批改动）。已发布的 tag 正文不能重打；**2026-12-15 经用户授权，已在 GitHub Release 正文的
Highlights / 亮点各补一条排空守卫，未改 tag**。CHANGELOG 本身记录完整。

未创建任何发布页、未推送、未改既有文件（仅本条报告与上述 Release 正文）。
