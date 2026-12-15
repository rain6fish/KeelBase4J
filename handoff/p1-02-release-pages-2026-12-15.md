# P1-02: missing release pages — drafts and creation checklist — P1-02：缺失的发布页——草案与创建清单

Date: 2026-12-15. Read-only work plus this handoff file. **At the time of this draft** no release was
created, nothing was pushed, no existing file was changed. Later the same day, on the user's
instruction, the three Gitee releases were created; see `handoff/gitee-v0123-verify-2026-12-15.md`
for the creation run.

日期：2026-12-15。只读工作加本交接件。**本草案写成时**未创建任何发行版、未推送、未改动既有文件。
同日稍后按用户指示补建了三版 Gitee 发行版；执行读数见
`handoff/gitee-v0123-verify-2026-12-15.md`。

## English

### 1. The gap

| Version | GitHub Release | Gitee release page | tag on both remotes |
|---|---|---|---|
| v0.1.21 | exists (created 2026-11-26T12:46:45Z) | **missing** | tag `edb27b14…`, peels to `e8e9cad1…` |
| v0.1.22 | exists (created 2026-11-30T13:50:41Z) | **missing** | tag `4c5e5d18…`, peels to `8e6591fb…` |
| v0.1.23 | exists (created 2026-12-14T11:54:06Z) | **missing** | tag `9f47dec0…`, peels to `dba3a562…` |

- GitHub: `gh release list -L 12` shows v0.1.23 / v0.1.22 / v0.1.21 all present, each with a
  bilingual Highlights/Also body. **No GitHub release needs to be created.** The GitHub v0.1.23 body
  already carries the W44 stage-3 drain guard (added 2026-12-15, see §3).
- Gitee: `git ls-remote --tags gitee 'v0.1.2*'` shows all three tags present with the same objects as
  GitHub; the releases API (`/releases?per_page=100`, 16 entries) stops at v0.1.20. **The gap is
  Gitee-only and three releases wide.**
- The Gitee-side read was done in `handoff/gitee-v0123-verify-2026-12-15.md`; this file re-confirmed
  the tag SHAs against the local objects.

### 2. Paste-ready bodies

All three bodies below were cross-checked against `git log` for the range, the version's
`CHANGELOG.md` entry and the tag message. Format: title line, Highlights / 亮点, Also / 其它, and the
Full details / 完整详情 line in both blocks. English block first, Chinese block second.

One correction against the GitHub v0.1.22 body: its last Also bullet says the reactor opens at
`0.1.22-SNAPSHOT` *after this release*. That is false — `69a487c` opened 0.1.22-SNAPSHOT on 2026-11-28
(before the 2026-11-30 release commit `8e6591f`), and `651422e` opened 0.1.23-SNAPSHOT after v0.1.22.
The draft below states it correctly ("opened at 0.1.22-SNAPSHOT ahead of this release"). The GitHub
body can be edited (a release body is editable; the tag is not), see §3.

The `Full details` links below point at the GitHub blob. Keeping them makes the body byte-identical
to the GitHub Release body; if the user prefers Gitee-local links, swap only the URL host
(`https://gitee.com/rain6fish/KeelBase4J/blob/vX.Y.Z/CHANGELOG.md`) — the Gitee blob route answered
405 to scripted requests during this check, so it was not verified as a 200.

#### v0.1.21

Title:

```
v0.1.21 — the closed action vocabulary, owner-scoped reads and a capped object page / 闭动作词表、带主人范围的读面与有上限的对象分页
```

<!-- body:v0.1.21 -->
Highlights

* The contract pin moves to v1.23.0, whose audit row carries the v8 shape — an optional `releaseLookups` column on `claim_release` rows — and the vendored snapshot follows it with no drift.
* `AuditService.append` now refuses an action outside the contract's closed vocabulary: the row's `action` is checked against the `audit-payload` v4 enum before anything is written, and an unknown word raises `UnknownAuditActionException` instead of being chained. Rows already on a chain are untouched.
* The governance read faces honour an owner-scoped grant: `GET /audit/logs` (including its object search), `GET /ai/confirmations` and `GET /audit/operations/logs` narrow to the caller's own rows, while a global reader still reads across callers. An owner-scoped grant that resolves to a principal with no local user id is refused with 403 rather than widened.

Also

* Both typed-object-key gates are kept and run in CI and the release gate, with both self-tests and the written-definition check by default.
* The object read face has an assertable page cap: default 50, maximum 200, maximum offset 1000, all configurable and validated at startup; every filter is applied inside the query before pagination.
* A generated application's audit read face answers the same object and period questions as the runtime's (`until`, `objectType`, `objectId`; half an object filter is refused with 400).
* A repeated tool call answers with the payload captured in that write's after-snapshot, not an id-only summary.

Full details: [CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.21/CHANGELOG.md)

亮点

* 契约 pin 移到 v1.23.0，其审计行带着 v8 形态 —— `claim_release` 行上一个可选的 `releaseLookups` 列 —— vendored 快照跟随且无漂移。
* `AuditService.append` 现在拒绝契约闭词表之外的动作：行的 `action` 在写入之前先对照 `audit-payload` v4 枚举，未知的词抛 `UnknownAuditActionException`，而不是被串上链。已在链上的行不受影响。
* 治理读面兑现带主人范围的授予：`GET /audit/logs`（含对象检索）、`GET /ai/confirmations` 与 `GET /audit/operations/logs` 收窄到调用者本人的行，全局读者仍跨调用方读。主人范围授予若解析到没有本地 user id 的 principal，则答 403 而不放宽。

其它

* 带类型对象键的两道闸保留，CI 与发布门禁都跑；两道自检与写下来的定义检查默认执行。
* 对象读面有可断言的分页上限：默认 50、封顶 200、翻页深度 1000，均可配置且启动期校验；所有筛选在查询内先于分页施加。
* 生成应用的审计读面回答与运行时相同的对象与区间问题（`until`、`objectType`、`objectId`；半个对象过滤回 400）。
* 重复的工具调用按那次写 after-snapshot 里捕获的载荷作答，而不是只回 id 摘要。

完整详情：[CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.21/CHANGELOG.md)
<!-- /body -->

#### v0.1.22

Title:

```
v0.1.22 — the v7 evidence package and a JDK gate that reads both version shapes / v7 证据包与两种版本形状都读对的 JDK 闸
```

<!-- body:v0.1.22 -->
Highlights

* The vendored contract snapshot moves to v1.24.0 and carries the evidence package's v7 schema with its `/5` and `/6` samples: `/5` adds a signed `releaseReadings` section and `/6` adds signed `targetStatusReadings`, while `/1`–`/4` are unchanged.
* The Java replay records the corpus's evidence-root expectation as unservable, not as a pass: `trust-proof-v1`'s `evidence_root`, `golden-application-v1`'s `governance_view` and all four `cross-entry-v1` steps are named as unservable, and the declared set is asserted. The TypeScript governance console is the single producer of evidence packages and roots; this runtime serves the chain reads only.
* The JDK build-number gate reads three-part and four-part version shapes separately and prints one machine-readable `jdk-build-gate` line; both legs assert the fix line directly, and a build below 17.0.21+9 or 25.0.5+8 is red.

Also

* The scenario-pack pin moves to v1.5.1, whose only changed scenario is `trust-proof-v1.json` (its evidence-root expectation names `keelbase-audit-evidence/6`).
* A transient Maven Central 429 is waited out rather than judged a failed build: seven attempts ten seconds apart, for 429/503 only, with each wait under the resolver's 300 s cap.
* `scripts/sync-vectors.sh` runs to completion on Git Bash.
* The reactor opened at `0.1.22-SNAPSHOT` ahead of this release.

Full details: [CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.22/CHANGELOG.md)

亮点

* vendored 契约快照移到 v1.24.0，并带着证据包的 v7 schema 与 `/5`、`/6` 两份样例：`/5` 加一段入签的 `releaseReadings`，`/6` 加一段入签的 `targetStatusReadings`，`/1`–`/4` 不变。
* Java 重放把语料的证据根期望记为不可服务，而不是记为通过：`trust-proof-v1` 的 `evidence_root`、`golden-application-v1` 的 `governance_view` 与 `cross-entry-v1` 的四步全部点名，并精确断言这个集合。证据包与证据根的唯一生产者是 TypeScript 治理控制台；本运行时只提供链读面。
* JDK 构建号闸分别读三段与四段两种版本形状，并打印一行机器可读的 `jdk-build-gate`；两条腿都直接断言修复线，低于 17.0.21+9 或 25.0.5+8 的构建变红。

其它

* 场景包 pin 移到 v1.5.1，唯一变化的场景是 `trust-proof-v1.json`（其证据根期望写 `keelbase-audit-evidence/6`）。
* 一次 Maven Central 429 会被等过去而不是判成失败的构建：仅对 429/503 七次尝试、间隔 10 秒，单次等待仍受 resolver 的 300 秒上限约束。
* `scripts/sync-vectors.sh` 在 Git Bash 上能跑完。
* reactor 在本次发布之前已开于 `0.1.22-SNAPSHOT`。

完整详情：[CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.22/CHANGELOG.md)
<!-- /body -->

#### v0.1.23

Title:

```
v0.1.23 — write-key stability and the level-2 outbox / 写键稳定与第 2 档 outbox
```

<!-- body:v0.1.23 -->
Highlights

* The claim/effect write key is now derived from a recursively sorted, lossless serialisation of the arguments instead of their insertion-ordered JSON, so one logical call reaches one key across JVMs and a retry after a restart takes over the existing claim instead of writing again.
* The level-2 transactional outbox lands: the business write, the effect row, the outbox row and the claim settlement commit together, and V19 is additive in h2, mysql and postgresql. `keelbase.audit.terminal.mode=outbox` is the default; `inline` restores the pre-outbox boundaries.
* The level-3 outbox drain guards land without the drainer: `AuditTerminalOutboxService` marks an execution's already-inline terminal row as dispatched instead of appending a second one, pages due rows without starving them, leases a row under an attempt-count fence, appends a leased row exactly once, and purges dispatched rows past a seven-day default. The inline terminal append takes the same outbox-row lock.
* A write that failed outside a wrapping transaction records the terminal outcome `unknown` instead of claiming `refused`, and is not retried on the assumption that it did nothing.

Also

* `claim_settle` is accepted as a word under audit-payload v5, but no production path here writes it; that absence is the declared boundary.
* The vendored contract snapshot moves to v1.28.0 (outcome vocabulary v4, schema v9).
* The failure-semantics conformance test reads v2 and declares the destination-binding gap it cannot reproduce.
* Two more coverage gaps are mirrored from the single source; MCP writes stay outside the local business transaction; `scripts/host-up.sh` reaches the Java host in one command; a local `sync-vectors.sh --check` now names its comparison objects.
* The post-release bump gate now treats a non-SNAPSHOT version greater than the latest tag as the release window, so the release commit can be CI-green; the reverse-proof covers the window and the still-on-tag case.

Full details: [CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.23/CHANGELOG.md)

亮点

* 写声明/副作用的写键改由实参的递归排序、无损序列化推导，不再用插入序 JSON；同一次逻辑调用跨 JVM 得到同一个键，重启后的重试会接管已有写声明，而不是再写一次。
* 第 2 档事务性 outbox 落地：业务写、副作用行、outbox 行与写声明落定一起提交，V19 在 h2、mysql 与 postgresql 上都是加性迁移。`keelbase.audit.terminal.mode=outbox` 是默认值；`inline` 恢复 outbox 之前的边界。
* 第 3 档 outbox 排空守卫落地，但不含排空端：`AuditTerminalOutboxService` 能把一次执行已有的内联终局行标为已派发，而不是补写第二条；能分页取到期行而不被已在链上的行饿死；能以尝试计数作围栏租用一行；能把租来的行恰好追加一次；能给已派发行按默认七天封顶清理。内联终局追加取同一把 outbox 行锁。
* 未包在事务里的写失败时记终局 `unknown`，而不是声称 `refused`，且不得按「第一次什么都没做」重试。

其它

* `claim_settle` 在 audit-payload v5 下作为词被接纳，但本仓没有生产写路径写它；这个缺席就是声明边界。
* vendored 契约快照移到 v1.28.0（结局词表 v4、schema v9）。
* failure-semantics 一致性测试改读 v2，并声明它无法复现的目的地绑定缺口。
* 又两条覆盖缺口从单一真源镜像进来；MCP 写保持在本地业务事务之外；`scripts/host-up.sh` 一条命令起 Java 宿主；本地 `sync-vectors.sh --check` 现在写明比对对象。
* 发布后 bump 门现在把「高于最新 tag 的非 SNAPSHOT 版本」视为发布窗口，使发布提交可以 CI 全绿；反向证明覆盖发布窗口与仍在 tag 上两种情形。

完整详情：[CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.23/CHANGELOG.md)
<!-- /body -->

### 3. v0.1.23: the W44 stage-3 guard, and what to do about it

- CHANGELOG 0.1.23 has the W44 stage-3 entry ("Stage 3 of the W44 outbox: the drain guards, without
  the drainer", lines 36–41 English, 116–121 Chinese).
- The **tag message** for v0.1.23 does not mention it. The tag is published and must not be re-cut.
- The **GitHub Release body** did omit it; per `handoff/v0123-release-verify-2026-12-15.md` it was
  added on 2026-12-15 by user instruction, and the live `gh release view v0.1.23` confirms the bullet
  is now in both blocks.
- The **Gitee draft above includes it** (third Highlights / 亮点 bullet).
- Recommendation: **edit release bodies only, never the tag.** For any further correction, use
  `gh release edit` / the Gitee edit page; the tag object `9f47dec0…` stays as it is.

### 4. Creation checklist

#### GitHub (reference only — nothing to create)

All three exist. For a future gap or a body edit, the command shapes are:

```bash
# extract one body from this handoff
awk '/^<!-- body:v0.1.22 -->$/{f=1;next}/^<!-- \/body -->$/{f=0}f' \
  handoff/p1-02-release-pages-2026-12-15.md > /tmp/body-v0.1.22.md

# create (only if the release were absent)
gh release create v0.1.22 --verify-tag \
  --title 'v0.1.22 — the v7 evidence package and a JDK gate that reads both version shapes / v7 证据包与两种版本形状都读对的 JDK 闸' \
  --notes-file /tmp/body-v0.1.22.md

# edit an existing body (the allowed repair path)
gh release edit v0.1.22 --notes-file /tmp/body-v0.1.22.md
```

Do not run these as part of this task.

#### Gitee — web UI（三版各做一次）

1. 登录 Gitee，打开 `https://gitee.com/rain6fish/KeelBase4J`。
2. 进入「发行版 / Releases」→「新建发行版」。
3. 版本号选择**已有** tag（`v0.1.21`、`v0.1.22`、`v0.1.23` 下拉里都有；不要新建 tag）。
4. 发行版标题粘贴上面该版的 Title 行。
5. 描述粘贴上面该版 `<!-- body:… -->` 之间的正文（从 `Highlights` 到最后一行 `完整详情：…`）。
6. 不勾选「预发行版本」（prerelease=false）。
7. 点「发布」。

#### Gitee — API（同样三版各一次；正文用文件传，避免 shell 转义）

前置：Gitee 私人令牌（`https://gitee.com/profile/personal_access_tokens`），scope 至少 `projects`；
令牌放环境变量 `GITEE_TOKEN`，不要贴进聊天或日志。仓库所有者或管理员账号才有建发行版权限。

```bash
awk '/^<!-- body:v0.1.21 -->$/{f=1;next}/^<!-- \/body -->$/{f=0}f' \
  handoff/p1-02-release-pages-2026-12-15.md > /tmp/body-v0.1.21.md

curl -sS -X POST 'https://gitee.com/api/v5/repos/rain6fish/KeelBase4J/releases' \
  --data-urlencode "access_token=$GITEE_TOKEN" \
  --data-urlencode 'tag_name=v0.1.21' \
  --data-urlencode 'name=v0.1.21 — the closed action vocabulary, owner-scoped reads and a capped object page / 闭动作词表、带主人范围的读面与有上限的对象分页' \
  --data-urlencode 'body@/tmp/body-v0.1.21.md' \
  --data-urlencode 'target_commitish=main' \
  --data-urlencode 'prerelease=false'
```

Repeat with `v0.1.22` / `v0.1.23` and their titles and bodies. `--data-urlencode 'body@file'` sends the
file content as one form field, so markdown backticks, brackets and newlines need no escaping.

#### Post-creation checks (per version)

1. API reports the release: `GET /api/v5/repos/rain6fish/KeelBase4J/releases/tags/v0.1.21` returns an
   object (not `null`).
2. Body verbatim: fetch `.body` from the API and `diff` it against `/tmp/body-v0.1.21.md`; any
   difference is a paste failure, not a rendering issue.
3. Page renders: `https://gitee.com/rain6fish/KeelBase4J/releases/tag/v0.1.21` with a browser UA and
   `Accept: text/html` → 200 (scripted clients get 400 by design — see the Gitee verify handoff).
4. Tag unchanged: `git ls-remote --tags gitee v0.1.21` still shows `edb27b14…` peeling to `e8e9cad1…`.
5. After all three: `https://gitee.com/rain6fish/KeelBase4J/releases/latest` redirects to v0.1.23.

### 5. Needs the user's decision

1. Create the three Gitee releases? (This task created none.)
2. Full details link host: GitHub blob (current draft, byte-identical to GitHub bodies) or Gitee blob
   (host swapped; Gitee blob route was not verified as 200 for scripted clients).
3. Accept "release bodies only, tag untouched" for v0.1.23 and for the v0.1.22 reactor-line wording?
4. Should the GitHub v0.1.22 body's `0.1.22-SNAPSHOT` bullet also be corrected with
   `gh release edit`? The draft here is correct; the live GitHub body still says "after this release".

### 6. What was and was not verified

Verified: GitHub release list and each body/title/URL; Gitee tag SHAs; Gitee release absence (from the
sibling handoff, re-checked against its quoted readings); tag messages; CHANGELOG entries for all three
versions; commit ranges (`v0.1.20..v0.1.21` 63, `..v0.1.22` 86, `..v0.1.23` 142 commits); the bump
commits `69a487c` / `651422e`; the W44 guard text in CHANGELOG and in the live GitHub v0.1.23 body.

Not verified: Gitee release creation itself (deliberately not executed), Gitee blob link status
(405 to scripted requests), and the Gitee UI's exact button labels (wording may differ).

## 中文

### 1. 缺口

| 版本 | GitHub Release | Gitee 发行版 | 双远端 tag |
|---|---|---|---|
| v0.1.21 | 有（创建于 2026-11-26T12:46:45Z） | **缺** | `edb27b14…`，peel 到 `e8e9cad1…` |
| v0.1.22 | 有（创建于 2026-11-30T13:50:41Z） | **缺** | `4c5e5d18…`，peel 到 `8e6591fb…` |
| v0.1.23 | 有（创建于 2026-12-14T11:54:06Z） | **缺** | `9f47dec0…`，peel 到 `dba3a562…` |

- GitHub：`gh release list -L 12` 显示 v0.1.23 / v0.1.22 / v0.1.21 全在，正文都是双语
  Highlights/Also 版式。**GitHub 一版都不需要新建。** GitHub v0.1.23 正文已带 W44 第 3 档排空守卫
  （2026-12-15 补的，见 §3）。
- Gitee：`git ls-remote --tags gitee 'v0.1.2*'` 显示三个 tag 都在、对象与 GitHub 相同；发行版 API
  （`/releases?per_page=100`，共 16 条）止于 v0.1.20。**缺口只在 Gitee，且是三版宽。**
- Gitee 侧读数出自 `handoff/gitee-v0123-verify-2026-12-15.md`；本文件只把 tag SHA 与本地对象重核了一遍。

### 2. 可粘贴正文

下面三版正文都对照过该区间的 `git log`、该版 `CHANGELOG.md` 条目与 tag 正文。版式固定：标题行、
Highlights / 亮点、Also / 其它，末尾中英两段的 Full details / 完整详情。英文整块在前、中文整块在后。

对 GitHub v0.1.22 正文有一处更正：它最后一条 Also 写「本次发布**之后** reactor 开于
`0.1.22-SNAPSHOT`」，这是错的——`69a487c` 在 2026-11-28 就开了 0.1.22-SNAPSHOT（早于 2026-11-30 的
发布提交 `8e6591f`），v0.1.22 之后开的是 0.1.23-SNAPSHOT（`651422e`）。下面的草案按正确时序写
（"ahead of this release"）。GitHub 正文可改（发行版正文可编辑，tag 不可），见 §3。

草案里的 `Full details` 链接指向 GitHub blob：这样正文与 GitHub Release 正文逐字一致。若用户偏好
Gitee 本地链接，只换主机（`https://gitee.com/rain6fish/KeelBase4J/blob/vX.Y.Z/CHANGELOG.md`）即可——
本次核验里 Gitee blob 路由对脚本请求答 405，未能确认 200。

#### v0.1.21

标题：

```
v0.1.21 — the closed action vocabulary, owner-scoped reads and a capped object page / 闭动作词表、带主人范围的读面与有上限的对象分页
```

正文即上文 `<!-- body:v0.1.21 -->` 之间内容。

#### v0.1.22

标题：

```
v0.1.22 — the v7 evidence package and a JDK gate that reads both version shapes / v7 证据包与两种版本形状都读对的 JDK 闸
```

正文即上文 `<!-- body:v0.1.22 -->` 之间内容。

#### v0.1.23

标题：

```
v0.1.23 — write-key stability and the level-2 outbox / 写键稳定与第 2 档 outbox
```

正文即上文 `<!-- body:v0.1.23 -->` 之间内容。

（三版正文不在此重复，见英文块的对应标记段；提取命令见 §4。）

### 3. v0.1.23 的 W44 第 3 档守卫

- CHANGELOG 0.1.23 有 W44 第 3 档条目（"Stage 3 of the W44 outbox: the drain guards, without the
  drainer"，英文第 36–41 行，中文第 116–121 行）。
- v0.1.23 的 **tag 正文**没有它。tag 已发布，不得重打。
- **GitHub Release 正文**原先也漏了；按 `handoff/v0123-release-verify-2026-12-15.md`，2026-12-15
  已按用户指示补上，现行 `gh release view v0.1.23` 确认中英两块都有该条。
- 上面的 **Gitee 草案已包含它**（Highlights / 亮点 第三条）。
- 建议：**只改发布正文，不动 tag。** 后续再有更正，用 `gh release edit` / Gitee 编辑页；tag 对象
  `9f47dec0…` 保持原样。

### 4. 创建清单

#### GitHub（仅作参考——无需新建）

三版都在。将来若缺版或要改正文，命令形状见英文块 §4；改正文用 `gh release edit`，不重打 tag。

#### Gitee 网页（三版各一次）

1. 登录 Gitee，打开 `https://gitee.com/rain6fish/KeelBase4J`。
2. 进入「发行版 / Releases」→「新建发行版」。
3. 版本号选**已有** tag（`v0.1.21`、`v0.1.22`、`v0.1.23` 都在；不要新建 tag）。
4. 标题粘贴该版 Title 行。
5. 描述粘贴该版 `<!-- body:… -->` 之间的正文（从 `Highlights` 到最后一行 `完整详情：…`）。
6. 不勾选「预发行版本」。
7. 点「发布」。

#### Gitee API（三版各一次；正文走文件）

前置：Gitee 私人令牌（`https://gitee.com/profile/personal_access_tokens`），scope 至少 `projects`；
令牌放环境变量 `GITEE_TOKEN`，不贴进聊天或日志。仓库所有者/管理员才有建发行版权限。命令形状见
英文块 §4；`--data-urlencode 'body@file'` 把文件内容作为一个表单字段发送，反引号、方括号、换行都
不用转义。

#### 建后核对（每版）

1. API `GET /releases/tags/v0.1.21` 返回对象（不是 `null`）。
2. 正文逐字：取 API 的 `.body` 与草稿文件 `diff`；有差异就是粘贴失败，不是渲染问题。
3. 页面渲染：浏览器 UA + `Accept: text/html` 打开 `/releases/tag/v0.1.21` → 200（脚本客户端按设计
   会被 400，见 Gitee 核验交接件）。
4. tag 未变：`git ls-remote --tags gitee v0.1.21` 仍是 `edb27b14…` peel 到 `e8e9cad1…`。
5. 三版都建完后：`/releases/latest` 跳到 v0.1.23。

### 5. 需用户确认

1. 是否补建 Gitee 三版发行版？（本任务未创建任何发布页）
2. `Full details` 链接用 GitHub blob（现草案，与 GitHub 正文逐字一致）还是 Gitee blob（只换主机；
   Gitee blob 对脚本请求未确认 200）？
3. v0.1.23 与 v0.1.22 的措辞是否按「只改发布正文、不动 tag」处理？
4. GitHub v0.1.22 正文里那条 `0.1.22-SNAPSHOT` 是否也用 `gh release edit` 更正？草案已写对，线上
   GitHub 正文仍是 "after this release"。

### 6. 核过与未核

核过：GitHub 三版列表、正文、标题、URL；Gitee tag SHA；Gitee 发行版缺失（出自同组交接件，并对其
引用的读数复核）；三版 tag 正文；三版 CHANGELOG 条目；提交区间（`v0.1.20..v0.1.21` 63 个、
`..v0.1.22` 86 个、`..v0.1.23` 142 个）；bump 提交 `69a487c` / `651422e`；W44 守卫在 CHANGELOG 与
现行 GitHub v0.1.23 正文里的文本。

未核：Gitee 建发行版本身（按任务要求未执行）；Gitee blob 链接状态（脚本请求 405）；Gitee 网页的
确切按钮文案（可能有出入）。

### 7. Creation and correction record (2026-12-15, after the user said yes)

The three Gitee releases had already been created at 12:07 by a sibling session
(`1455409` v0.1.21, `1455411` v0.1.22, `1455412` v0.1.23; each `target_commitish` = the tag's peel
commit, `prerelease=false`). This session did not create duplicate pages. It verified each one:

- v0.1.21 and v0.1.23: body byte-identical to the draft above (v0.1.23 carries the W44 stage-3 bullet);
  the only difference on v0.1.23 is two trailing newlines.
- v0.1.22: the body carried the incorrect `0.1.22-SNAPSHOT` bullet copied from GitHub. Corrected with
  `PATCH /releases/1455411` (HTTP 200; name, tag name and target unchanged; body now byte-identical
  to the draft; U+FFFD count 0). The tag was not touched.
- All three pages answer 200 to a browser UA; `/releases/latest` redirects to v0.1.23.
- The same one-line correction was applied to the GitHub v0.1.22 release body with
  `gh release edit v0.1.22 --notes-file …` on 2026-12-15: the body now matches the draft, the title
  is unchanged, the page answers 200, and tag `4c5e5d18…` (→ `8e6591fb…`) is untouched.

### 7. 补建与更正记录（2026-12-15，用户确认之后）

Gitee 三版发行版已由同组会话在 12:07 建好（`1455409` v0.1.21、`1455411` v0.1.22、`1455412`
v0.1.23；`target_commitish` 均为 tag 的 peel 提交，`prerelease=false`）。本会话没有再建重复页，
逐版核对如下：

- v0.1.21 与 v0.1.23：正文与上面草案逐字一致（v0.1.23 带 W44 第 3 档条目）；v0.1.23 仅多两个行尾
  换行。
- v0.1.22：正文带着从 GitHub 抄来的错误 `0.1.22-SNAPSHOT` 条目。已用 `PATCH /releases/1455411`
  更正（HTTP 200；标题、tag 名与 target 未变；正文现与草案逐字一致；U+FFFD 计数 0）。tag 未动。
- 三版页面用浏览器 UA 访问均 200；`/releases/latest` 跳到 v0.1.23。
- 同一处一行更正已于 2026-12-15 用 `gh release edit v0.1.22 --notes-file …` 施加到 GitHub 的
  Release 正文：正文现与草案一致，标题未变，页面 200，tag `4c5e5d18…`（→ `8e6591fb…`）未动。
