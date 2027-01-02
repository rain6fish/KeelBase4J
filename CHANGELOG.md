# Changelog

All notable changes to this project are documented in this file. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

This repository is a conformance implementation, so its version describes *this implementation* — not
the protocol. The protocol is frozen in its own repository (`rain6fish/keelbase-contract`) and is cited
by contract version; a number in this file never renames or re-versions a contract.

Each version is written in two blocks — English first, then Chinese — marked as such.

## [0.1.31] - unreleased

> 〔2027-01-02 说明〕本节原标头为 `## [0.1.30] - 2027-01-02`。`v0.1.30` 的 tag 被推在一个仍是
> `0.1.30-SNAPSHOT` 的提交（`fa2e963`）上，发布任务在版本闸停住——**没有任何产物到达 Central，发布页
> 也未生成**。该 tag 按用户裁定保留、不改写，因此 **0.1.30 这个版本号作废**，本节内容改以 `v0.1.31`
> 发布。原文标头保留在上句引用里，不静默删除。

**English**

### Added

- **Every vendored evidence sample is walked by a table-driven test.** The verifier advertises the
  package formats `/1`–`/10` and the root formats `/3`, `/4`, `/6` and `/7`, but before this test only
  `/9` and `/10` had ever been fed a sample — the rest were accepted because the code read correctly.
  `EvidenceSamplesTest` walks `schemas/*/samples/` for the whole tree, asserts every package sample
  verifies, and asserts that a run with neither HMAC keys nor a trusted SM2 key never claims every
  assertion was checked. It also pins the boundaries it relies on: the root samples carry placeholder
  hashes, so `root.digest` and `root.sideAnchor` cannot pass on them, and the day a sample carries
  real digests the test says so instead of quietly continuing.
- **An evidence package or evidence root can be verified from the command line.**
  `-Dkeelbase.evidence.verify=<path>` answers one question — does this document hold up on its own —
  and nothing else: it does not produce a package, does not sign, does not read the database and adds
  no route. Three outcomes, never two: `valid` means no assertion failed, not that everything was
  checked, so the body always carries `fullyChecked` and, when that is false, the assertions left
  alone. Exit codes follow the anchor command — `0` nothing failed, `1` at least one assertion failed
  or the file is not JSON, `2` usage or environment — and they become process exit codes only under
  `keelbase.evidence.exit=true`.
- **Four sections that enter the signed bytes had no assertion behind them.** The package's
  `releaseReadings` (`/5`, `/8`–`/10`) and the evidence root's `coverage` (`/4`, `/6`, `/7`),
  `targetStatusReadings` (`/6`, `/7`) and `revokeState` (`/7`) are covered by the signature but were
  never examined — and with neither an HMAC key nor an SM2 key the signature is not checked either, so
  a document could lose one of those sections whole and still verify. Each now gets a structural
  assertion at the strength the contract states: the section is required, is an array or object as its
  schema says, and every entry carries that format's required keys. The contract keeps two entry shapes
  — six keys for `/5`, nine for `/8` through `/10` — and both are honoured, so an older package the
  contract accepts is not failed by a newer rule.
- **Five verification gaps are now closed by tests that can fail.** Each of them previously had a test
  that could pass without looking at the thing it named: the accepted formats were compared against a
  copy of the verifier's own private sets instead of being asked of the verifier, and every root sample
  carries placeholder hashes, so `root.digest` could only ever be seen failing. The formats are now
  asked of the verifier itself — `/1` through `/10` taken, `/0`, `/11`, `/1x` refused, with `/1`
  getting its first execution — and a root whose digest and side-effect anchor reproduce from its own
  content now verifies, with the same test mutating one anchor and requiring the digest to fail.

### Fixed

- **A numeric `resultId` no longer reads as a mismatch.** The contract types `action.resultId` as
  `["number","string"]` and every vendored root carries a number, but the expected id was built with
  a reader that answers null for anything that is not a String, so `crm_task:42` was compared against
  `crm_task:null` and a root the contract allows was reported as `root.action` mismatched. The id is
  now built from a scalar reader that keeps a number as its digits, dropping a trailing `.0`. The
  characterization test that pinned the defect is rewritten as the requirement, and a new negative
  case keeps a genuinely wrong id failing, so the widened lookup cannot become a rubber stamp.
- **The published 0.1.28 notes said the streamed reply is forwarded "as it is written"; it is not.**
  The tagged artifact (`ea5e8b5`) does send one frame per piece — `ChatStreamController.java:103` is
  `delta -> sendUnlessGone(emitter, gone, "text", …)` — but `open()` (`:96`) ran the turn at `:100` on
  the request thread and returned the emitter only afterwards, so every frame waited in Spring's
  `earlySendAttempts` buffer and they arrived together when the turn ended. The granularity claim was
  true and is kept; only the timing was wrong. Live delivery landed in 0.1.29 (`70613f1`). Both the
  English and the Chinese bullets in `docs/releases/v0.1.28.md` and in this file's 0.1.28 section are
  corrected in place. The published GitHub page reflects the correction; **the Gitee page still carries
  the old wording** until `scripts/release-pages.sh gitee v0.1.28` is re-run with a token — that script
  edits the page and does not move the tag.

**中文**

### 新增

- **每一份 vendored 证据样例都被一条表驱动测试走到。** 验证器自称接受包格式 `/1`–`/10` 与证据根格式
  `/3`、`/4`、`/6`、`/7`，但在这条测试之前，只有 `/9` 与 `/10` 真被喂过样例 —— 其余是靠「代码读起来
  是对的」被接受的。`EvidenceSamplesTest` 走遍 `schemas/*/samples/` 整棵树，断言每份包样例都验过，
  并断言「既没给 HMAC 密钥、也没给信任的 SM2 公钥」的那次运行绝不声称所有断言都查过。它还钉住自己依赖
  的边界：根样例带的是占位哈希，故 `root.digest` 与 `root.sideAnchor` 在它们上面不可能通过；哪天样例
  换成真摘要，这条测试会报出来，而不是悄悄照旧。
- **证据包或证据根可以从命令行校验。** `-Dkeelbase.evidence.verify=<路径>` 只回答一个问题 —— 这份
  文档自己站得住吗 —— 别的一概不做：不产出证据包、不签名、不读库、不加路由。三态结论，绝不两态：
  `valid` 只表示没有断言失败，**不**表示全都查过，所以正文始终带 `fullyChecked`，为假时还列出被留下
  的断言。退出码沿用锚那个命令 —— `0` 无断言失败、`1` 至少一条断言失败或文件不是 JSON、`2` 用法或
  环境问题 —— 且只在 `keelbase.evidence.exit=true` 时变成进程退出码。
- **四段进入入签字节的内容，原先背后没有任何断言。** 证据包的 `releaseReadings`（`/5`、`/8`–`/10`），
  以及证据根的 `coverage`（`/4`、`/6`、`/7`）、`targetStatusReadings`（`/6`、`/7`）、`revokeState`
  （`/7`），都被签名覆盖却从未被检查 —— 而既没给 HMAC 密钥、也没给 SM2 公钥时签名本身也不验，于是
  一份文档把其中某一段整个丢掉，仍然能验过。现在每一段都有了契约所声明强度的结构性断言：该段必须存在、
  必须按 schema 说是数组或对象、每个条目必须带该格式要求的键。契约保留两种条目形状 —— `/5` 六个键、
  `/8` 到 `/10` 九个 —— 两种都照办，因此契约接受的旧包不会被新规则判失败。
- **五个验证缺口现在由「会红的测试」补上。** 它们此前每条都有一个「不看它自己声称要看的东西也能过」的
  测试：可接受的格式是拿验证器自己的私有集合副本去比，而不是去问验证器；而每份根样例都带占位哈希，
  所以 `root.digest` 只可能被看到失败。现在格式直接问验证器本身 —— `/1` 到 `/10` 必须接受，`/0`、
  `/11`、`/1x` 必须拒绝，`/1` 也因此第一次被真正执行 —— 并且「摘要与副作用锚都能从自身内容复算出来」
  的根现在会验过，同一条测试随后改动其中一个锚并要求摘要必须失败。

### 修复

- **数字 `resultId` 不再被读成不一致。** 契约把 `action.resultId` 定为 `["number","string"]`，每份
  vendored 证据根用的正是数字，但期望 id 是用一个「非 String 一律返回 null」的取值拼出来的，于是
  `crm_task:42` 被拿去和 `crm_task:null` 比较，契约允许的根被报 `root.action` 不一致。现在期望 id
  由标量取值拼出、数字保留为它的数字形式（去掉多余的 `.0`）。原先钉住这条缺陷的 characterization
  测试改写成要求本身，另加一条反向用例守住「真正不符的 id 仍然失败」，免得取值放宽后悄悄变成橡皮图章。
- **已发布的 0.1.28 说明写流式回复「边写边发」，这是错的。** 被 tag 住的产物（`ea5e8b5`）确实一片一帧
  —— `ChatStreamController.java:103` 就是 `delta -> sendUnlessGone(emitter, gone, "text", …)` —— 但
  `open()`（`:96`）在 `:100` 于请求线程上跑完整个回合才返回 emitter，于是每一帧都停在 Spring 的
  `earlySendAttempts` 缓冲里、回合结束时一起到达。「一片一帧」为真，予以保留；错的只有时序。实时送达是
  0.1.29（`70613f1`）才落地的。`docs/releases/v0.1.28.md` 与本文件的 0.1.28 段各两处（中英）已就地更正。
  已发布的 GitHub 页已反映更正；**Gitee 页仍是旧措辞**，要等带令牌重跑
  `scripts/release-pages.sh gitee v0.1.28` 才一致 —— 该脚本只改页、不动 tag。

## [0.1.29] - 2027-01-01

**English**

### Added

- **The release gate asserts that every recursive delete under `scripts/` is registered.** The nightly
  guard reads a gate script's body before running it during working hours, but it reaches this gate's
  sub-scripts only through `bash x.sh` shapes — `if bash …`, `X=$(bash …)`, a bare `scripts/x.sh` and
  `out=$(bash "$script")` are none of them — so the subtree ran unscanned. The invariant that replaces
  that scan is now asserted statically: every recursive delete under `scripts/` names a variable, and
  every (file, target) pair is registered with a reason in `scripts/check-gate-deletions.mjs`. CI runs
  the same check beside the bilingual-comments job, so a new deletion cannot become invisible.
- **The publish set is written once.** The `-pl` of every publish step was a literal copied into seven
  Maven invocations across `release.yml`, `ci.yml` and the release gate — and the deploy was the one
  copy no assertion read, because the "exactly four" step validated its own string. The set now lives
  in `scripts/publish-set`; both workflows export it as `PUBLISH_SET` and the count check, the publish
  build and the deploy all pass that one value, while the gate reads the same file and fails when it
  is missing or empty. The root pom's stale comment blocks now name the four published artifacts
  instead of the pre-0.1.2 pair.

### Changed

- **The vendored contract snapshot moves to v1.32.1.** The contract published a PATCH that narrows the
  tenant scope in prose and in two descriptions; `schemas/v5/org-membership-scope.schema.json` and
  `wire-schema-registry.json` carry the change, so the snapshot is refreshed with it and both workflow
  pins move together — a consumer reading the pin is not told a version that does not describe what it
  ships. `sync-vectors.sh --check` reports 272 files and no drift, and the released artifacts' manifests
  declare `v1.32.1` as the contract they carry.

- **The demos stop colliding and the keyserver self-test stops sitting on its own cap.** Several sessions
  share this checkout, so two demo runs could meet on a fixed port or on `target/gen-demo`, and the
  second run's cleanup turned a healthy tree red; the generated-app demo now takes the first free port in
  18080–18099 and a lock directory serialises runs within one checkout. The keyserver self-test's caps
  were derived as attempts × (timeout + kill grace) and budgeted nothing for process startup, so under
  load it reddened on its own limit; `overhead` now carries that per-attempt cost.

### Fixed

- **The streamed reply now reaches the caller while the turn is still running.** `0.1.28` produced the
  reply as several `text` frames but handed all of them over only after the turn had finished:
  `open()` ran the whole turn on the request thread before returning the emitter, and Spring's
  `ResponseBodyEmitter` holds every `send` made before `initialize()` in `earlySendAttempts` and
  replays them once the controller returns. Against a real model the difference is not subtle — 610
  frames arrived within 4 ms of each other, all at the end, and `tool_start` was held back with them
  even though it is produced before the first word. `open()` now returns immediately and runs the turn
  on a bounded executor, sending each frame from the callback; the stream marks itself gone on the
  first refused frame, releases its watcher exactly once, and leaves the confirmation path waiting
  across requests as before. The same measurement now reads 757 frames spanning 3302 ms. The
  generator's stream template carries the same arrangement.
- **The release gate runs during working hours again.** The drift dimension unpacked the contract tag
  into a `mktemp` directory and removed it through an `EXIT` trap; the nightly guard reads a gate
  script's body and denies `rm -r` wherever it appears, a trap body included, so that one line made
  the whole gate — the three-second `--self-test` as well — unrunnable from 05:00 to 19:00. The
  snapshot is now left under a fixed prefixed path and swept by the nightly push run, so the gate
  itself deletes nothing and the guard answers `ALLOW` for a bare run and for `--self-test` in
  working-hours mode.

**中文**

### 新增

- **发布门禁断言 `scripts/` 下每一处递归删除都已登记。** 夜间守卫在工作时段会先读门禁脚本正文再放行，
  但它只能经 `bash x.sh` 这类形状到达本门禁的子脚本 —— `if bash …`、`X=$(bash …)`、裸 `scripts/x.sh`
  与 `out=$(bash "$script")` 一个都不是，于是整棵子树在未被扫描的情况下执行。替代那次扫描的不变量
  现在被静态断言：`scripts/` 下每一处递归删除都指向变量，且每个 (文件, 目标) 对都在
  `scripts/check-gate-deletions.mjs` 里登记了理由。CI 在双语注释 job 旁边跑同一道检查，新加的删除
  不会变成隐形。
- **发布集合只写一处。** 发布每一步的 `-pl` 原本是散在 `release.yml`、`ci.yml` 与门禁脚本里七条 Maven
  调用的字面量 —— 其中 deploy 那一条没有断言读到，因为「恰为四个」那一步校验的是它自己那份字符串。
  现在集合只写在 `scripts/publish-set`：两个工作流把它导出为 `PUBLISH_SET`，计数步、发布构建与 deploy
  传的都是这一个值，门禁读同一个文件、缺失或为空即判红。根 pom 的两处旧注释也改成四个已发布的
  artifact，不再是 0.1.2 之前的那两个。

### 变更

- **vendored 契约快照抬到 v1.32.1。** 契约发布了 PATCH，在散文与两处描述里收窄租户口径；
  `schemas/v5/org-membership-scope.schema.json` 与 `wire-schema-registry.json` 带着这个改动，快照随之刷新，
  两个工作流的 pin 一起前移 —— 读 pin 的消费方不会被告知一个并不描述它所携带内容的版本。
  `sync-vectors.sh --check` 报 272 个文件、无漂移，发布产物的清单也随本次发布声明它所携带的契约是
  `v1.32.1`。

- **demo 不再相撞，公钥自检也不再卡在自己的上限上。** 多个会话共用本检出，两份 demo 可能在同一端口或
  同一个 `target/gen-demo` 上相遇，后一份的清理会把完好的树弄红；生成物 demo 现在取 18080–18099 里第一个
  空闲端口，同一检出内再用一把锁串行化。公钥自检的上限原本按「尝试次数 ×（超时 + 击杀宽限）」推出，没给
  进程启动留余量，负载高时翻红的是它自己的上限；现在由 `overhead` 承载这份每次尝试的开销。

### 修复

- **流式回复现在在回合还在跑的时候就已经到达调用方。** `0.1.28` 把回复拆成了多个 `text` 帧，但它们是
  在回合结束之后才一起交出去的：`open()` 在请求线程里跑完整个回合才返回 emitter，而 Spring 的
  `ResponseBodyEmitter` 会把 `initialize()` 之前的每一次 `send` 都攒在 `earlySendAttempts` 里，等控制器
  返回后一次性重放。在真模型上这个差别并不细微 —— 610 帧在 4 毫秒之内一起到达、全在末尾，连 `tool_start`
  都被一起压到了那里，尽管它是在第一个字之前就产生的。现在 `open()` 立即返回，回合跑在有界执行器上，
  每片从回调里发出；流在第一次被拒的帧上标记自己已断，watcher 只释放一次，确认那条路照旧跨请求等待。
  同一次测量现在读到 757 帧、跨度 3302 毫秒。生成器的流式模板带着同一套安排。
- **发布门禁在工作时段又能跑了。** drift 维度把契约 tag 解到一个 `mktemp` 目录，再靠 `EXIT` trap 删掉它；
  夜间守卫会读门禁脚本正文，`rm -r` 无论出现在哪里（含 trap 正文）都拦下，于是这一行让整份门禁 —— 连三秒的
  `--self-test` 也算上 —— 在 05:00–19:00 完全跑不了。快照现在留在带固定前缀的路径下，由夜间推送那轮清扫；
  门禁本身不删任何东西，守卫在工作时段对裸调用与 `--self-test` 都答 `ALLOW`。

## [0.1.28] - 2026-12-31

**English**

### Added

- **A published chain-tail anchor can now be verified offline.** `-Dkeelbase.anchor.verify=<path>`
  reads an `audit-chain-anchor` record, recomputes its `rootDigest` from the record's own payload, and
  checks the SM2-with-SM3 signature against the verifier's trusted key
  (`-Dkeelbase.anchor.public-key=<hex>`) — never the key embedded in the record, which sits outside
  the signature. The verdict is `valid` (exit 0), `invalid` (1), or `not-checked` (2) when the trusted
  key, `openssl`, or the `sm2` block is missing; the command does not sign, publish, compare the chain,
  or add a route. The contract vector's `payload` and `compare` cases are replayed by `AnchorVectorTest`;
  the new `AnchorVerifyVectorTest` replays its `record` and `signature` verdicts through this CLI.
- **The release gate's closing line says what it did not verify.** The summary carries a third number
  — the dimensions that did not run — split into missing credentials and unmet conditions, and names
  each skipped gate. The conformance transcript's surefire totals are read back with their skipped
  count and the classes that skipped, so a skipped test cannot be read as a verified one; a `mvn
  verify` that never reached the tests is reported as unverified rather than as zero skipped.
- **CI runs the PostgreSQL-guarded classes.** A new `postgres-guarded` job runs
  `ReadFaceTenantIsolationTest` and `ClaimReleaseCrossProcessTest` against PostgreSQL 17, each class
  in a database of its own, and re-reads the surefire report so a skipped class fails the job instead
  of greening it; `postgres-dialect` now calls the same `scripts/check-surefire-ran.sh` instead of its
  inline copy. `docs/verification-and-skipped-tests.md` explains what the gate's unverified-gate and
  skipped-test counts hold, and both READMEs point at it.
- **The release job refuses a tag whose version is not the reactor's.** Nothing compared the tag with
  the poms, so a `v0.1.28` tag cut on a `0.1.28-SNAPSHOT` reactor would have reached Central before
  the tag could be taken back. `scripts/check-tag-version.sh` compares the tag's number with the root
  pom's project version, refuses any `-SNAPSHOT` version with a message that names the bump, and
  requires every module pom's parent version to agree so a half-applied bump cannot pass. The publish
  job runs the check's own cases first and then the real one, before any build or network step.
- **A deployment can declare that it published a chain-tail anchor outside its trust domain.** The
  coverage statement's `packageHasExternalAnchor` fact was hard-coded `false`, so a deployment that
  had signed and published such an anchor still kept the `chain-tail-deletion` gap. It now reads
  `keelbase.coverage.package-has-external-anchor` (default `false`) — a declaration the runtime
  records, not one it verifies, because publication and receiver independence cannot be observed from
  the operator's side. The default is unchanged, so a standalone runtime still carries the gap.

### Changed

- **The development line opens at `0.1.28-SNAPSHOT` after v0.1.27.** The tag was cut on 2026-12-29 at
  `6f6a343` but the reactor kept reading `0.1.27`, so `main` sat on the released number: the
  post-release gate went red on the two commits after the tag ("reactor version 0.1.27 is not greater
  than the released 0.1.27"), while the other twelve jobs passed. The reactor and all seven module poms
  now read `0.1.28-SNAPSHOT` until this release closed them at `0.1.28`.
- **The vendored contract snapshot moves to v1.32.0.** The snapshot now carries the
  `audit-chain-anchor` vector and its schema. `AnchorVectorTest` replays the five-key signed subset's
  exact bytes and digest, the six-state tail comparison, each record's digest fact, and the closed
  status vocabulary against `ChainAnchorService`; signature verdicts stay with a consumer that has a
  verifier — the anchor CLI above.
- **The local release build starts from a clean tree.** `target/` can still hold jars from earlier
  0.1.x versions built under an older contract pin, and `check-jar-contract-version.sh` reads every
  jar under a module's `target/`. The gate's release package step now runs `clean package`, so it
  reads only the jars this build produced; a fresh CI checkout never had the problem.

### Fixed

- **The streamed reply is forwarded piece by piece, one frame per piece.** `/ai/chat/stream` sent the
  finished reply as exactly one `text` frame however long the turn took; the frozen `sse-event` set
  never said a turn carries one such frame, and the reference forwards the provider's pieces as they
  arrive. `ChatReplier` gains a default delta-reporting overload, so a replier that cannot stream
  hands its whole answer over as a single piece and a host's own implementation keeps compiling;
  `ChatTurnService` reports the settled proposal before the first word, which keeps `tool_start` ahead
  of `text` in the frozen order, and keeps the one-shot method for a caller that did not ask for
  pieces — the non-streaming endpoint never opens the provider's streaming route. The generated
  application carries the same classes, and the generator test now pins the grain.
  What this release does not do is deliver them live: the turn still runs on the request thread, so
  the frames wait in Spring's `earlySendAttempts` buffer and arrive together when it ends. `0.1.29`
  moves the turn onto a bounded executor and returns the emitter immediately.

- **A reply is kept even when the reader hangs up mid-answer.** The transcript is written after the
  replier returns, so a frame that threw while the caller was disconnecting took an already-produced
  reply with it — for a write, the result nobody would ever see. The stream now marks itself gone on
  the first refused frame, stops attempting the rest, and lets the turn finish, so the transcript
  keeps its reply and the stream closes quietly instead of failing a turn no one is listening to. The
  generator's stream template carries the same guard, because a generated controller has the same
  ordering, and `GeneratorTest` pins it so a template left behind cannot pass on event names alone.

- **The PostgreSQL demo script creates its log directory before redirecting into it.** A fresh
  checkout has no `target/`, and the two run logs sit beside `$GEN_DIR`, so the redirect failed to
  open before the generator was ever invoked — and the script blamed the generator ("produced
  nothing"). The parent directory is now created once `GEN_DIR` is resolved; the gate's own `mvn
  clean` no longer removes a directory the script assumed was there.

**中文**

### 新增

- **已发布的链尾锚现在可以离线校验。** `-Dkeelbase.anchor.verify=<path>` 读入一条
  `audit-chain-anchor` 记录，从记录自身的载荷重算 `rootDigest`，并用验证方自持的公钥
  （`-Dkeelbase.anchor.public-key=<hex>`）复核 SM2-with-SM3 签名 —— 绝不用记录内嵌的那把（它在签名
  之外、可与签名一起被换）。结论为 `valid`（退出 0）、`invalid`（1）；缺信任公钥、`openssl` 或
  `sm2` 段时为 `not-checked`（2）。该命令不签名、不发布、不做链尾对照，也不加路由。契约向量的
  `payload` 与 `compare` 用例由 `AnchorVectorTest` 重放；新增的 `AnchorVerifyVectorTest` 用这个 CLI
  重放它的 `record` 与 `signature` 结论。
- **发布门禁的收尾行写明它没验什么。** 汇总多出第三个数 —— 没跑的维度 —— 并拆成「凭据缺失」与「条件
  不满足」两类，逐道点名；同时从 Conformance 的输出里读回 surefire 的 skipped 数与跳过的测试类，被跳过
  的测试不再被当成验过；`mvn verify` 根本没跑到测试时，这一项报「未验」，而不是报零跳过。
- **CI 会跑受 PostgreSQL 守卫的类。** 新增 `postgres-guarded` job，在 PostgreSQL 17 上跑
  `ReadFaceTenantIsolationTest` 与 `ClaimReleaseCrossProcessTest`，每个类各用一个数据库，并把 surefire
  报告读回来，让被跳过的类在这个 job 里失败而不是把构建染绿；`postgres-dialect` 改调同一个
  `scripts/check-surefire-ran.sh`，删掉内联的那份。`docs/verification-and-skipped-tests.md` 说明门禁的
  「道门未验」与「测试跳过」两个数各装了什么，两份 README 都加了指针。
- **发布 job 拒绝版本与 reactor 不一致的 tag。** 此前没有任何一步比对 tag 与 pom，`v0.1.28` 打在
  `0.1.28-SNAPSHOT` 的 reactor 上，会在 tag 已经收不回来之后被 Central 拒收。`scripts/check-tag-version.sh`
  把 tag 号（去掉 v）与根 pom 的项目版本比对，任何 `-SNAPSHOT` 版本直接拒绝并给出指向改号的信息，同时
  要求每个模块 pom 的 parent 版本一致，使只改了一半的改号无法通过。publish job 先跑这道检查自己的用例、
  再跑这一次真判，都在任何构建与联网步骤之前。
- **部署方可以声明自己在信任域外发布过链尾锚。** 覆盖声明的 `packageHasExternalAnchor` 原本写死
  `false`，故已在信任域外签名并发布链尾锚的部署仍带着 `chain-tail-deletion` 缺口。现在改读
  `keelbase.coverage.package-has-external-anchor`（默认 `false`）—— 这是运行时**记录**的部署方声明，
  不是它核实的事实，因为发布与接收方的独立性在运维侧观察不到。默认行为不变，独立运行时仍带该缺口。

### 变更

- **开发线在 v0.1.27 之后开于 `0.1.28-SNAPSHOT`。** tag 于 2026-12-29 打在 `6f6a343`，但 reactor 仍写着
  `0.1.27`，`main` 停在已发布号上：发布后门禁在 tag 之后的两笔提交上判红（「reactor 版本 0.1.27 不高于
  已发布的 0.1.27」），其余十二个 job 均通过。reactor 与全部七个模块 pom 在发布前读 `0.1.28-SNAPSHOT`，
  由本次发布收在 `0.1.28`。
- **vendored 契约快照抬到 v1.32.0。** 快照现在带着 `audit-chain-anchor` 的向量与 schema。
  `AnchorVectorTest` 对 `ChainAnchorService` 重放五键可签名子集的精确字节与摘要、六状态链尾对照、每条
  记录的摘要事实，以及封闭状态词表；验签结论留给持有验证器的消费方 —— 即上面的锚 CLI。
- **本机发布构建从干净状态开始。** `target/` 里可能还留着按旧契约 pin 构建的其它 0.1.x 版本的 jar，而
  `check-jar-contract-version.sh` 会读一个模块 `target/` 下的每个 jar。门禁里的发布打包步骤现在跑
  `clean package`，只读本次构建产出的 jar；新鲜的 CI 检出从来没有这个问题。

### 修复

- **流式回复逐片转发，一片一帧。** `/ai/chat/stream` 此前把写完的回复作为恰好一帧 `text` 发出，不论
  这一回合跑了多久；冻结的 `sse-event` 从未说过一个回合只带一帧，而参照实现是逐块转发供应商片段的。
  `ChatReplier` 增加默认的增量上报重载，不能流式的 replier 把整段答案作为一片交出，宿主自己的实现照常
  编译；`ChatTurnService` 在落笔之前报出已裁决的提议，`tool_start` 靠这一点保持在 `text` 之前，同时保留
  了一次性那条路给没要片段的调用方 —— 非流式端点根本不进供应商的流式路径。生成应用带着同样的类，生成器
  测试钉住了这个颗粒。
  **本版本不实时送达**：回合仍在请求线程里跑完，帧停在 Spring 的 `earlySendAttempts` 缓冲里、结束时
  一起到达。0.1.29 把回合移上有界执行器并让 emitter 立即返回。

- **读者中途挂断时，回复仍然保留。** 会话记录是在 replier 返回之后才写的，所以调用方正在断开时一个抛出的
  帧会带走已经产出的回复 —— 若是一次写，就是谁都看不到的那个结果。流现在在第一次被拒的帧上标记自己已断、
  不再尝试其余的帧，让回合跑完：会话记录留住回复，流安静收尾，而不是对一个无人收听的回合报失败。生成器的
  流式模板带着同一道闸，因为生成物的控制器有同样的时序；`GeneratorTest` 把它钉住，免得漏改的模板靠事件名
  检查蒙混过关。

- **PG 演示脚本先建日志目录再重定向。** 全新检出没有 `target/`，而两个运行日志与 `$GEN_DIR` 同级，于是
  重定向在生成器被调用之前就打不开，脚本却报「生成器什么都没产出」—— 说的是另一件不相干的事。现在在
  `GEN_DIR` 定下来之后建出上一级目录；门禁自己的 `mvn clean` 也不会再把脚本假定存在的目录删掉。

## [0.1.27] - 2026-12-29

**English**

### Fixed

- **The SM2 verifier's subprocess wait is bounded.** `Sm2Verifier` ran `openssl dgst -sm3 -verify` and
  waited on it with no limit, so a hung verifier blocked the caller indefinitely — and one that
  eventually exited zero could be read as a pass. The wait now stops at `DEFAULT_TIMEOUT` (10 seconds,
  overridable through a package-private overload); past it the child is destroyed and the outcome is
  `NOT_CHECKED`, because a timeout is neither a pass nor a signature failure. A test stands a JVM
  fixture in for the hung verifier, so the bound is exercised on hosts whether or not `openssl` is
  installed.

**中文**

### 修复

- **SM2 验签的子进程等待有了上界。** `Sm2Verifier` 运行 `openssl dgst -sm3 -verify` 后对它无限期等待，
  验签进程一挂住就把调用方一起挂住；而它最终零退出时，还可能被读成「通过」。现在等待止于
  `DEFAULT_TIMEOUT`（10 秒，可经同包重载覆盖）；超过即销毁子进程并判 `NOT_CHECKED`——超时既不是通过，
  也不是签名错误。测试用一个 JVM 夹具冒充挂起的验签进程，故无论宿主有没有 `openssl` 都真跑这道上界。

## [0.1.26] - 2026-12-28

**English**

### Added

- **A caller can tell "nothing failed" from "everything was verified".** `Report` gains
  `fullyChecked()` (no failure *and* nothing left unchecked) and `unchecked()` (the assertions that
  were skipped rather than passed). `valid()` alone is true for a structure-only run — no HMAC key,
  no SM2 key, or a host without `openssl` — so it cannot carry a claim that the evidence verified;
  such a statement now has to print the three counts or ask `fullyChecked()`.
- **The protocol module gains a read-only evidence-package verifier (JV-75).** `EvidenceVerifier`
  accepts the package formats `/1`–`/9` (and `/10`, whose bytes rule is identical plus the signed
  `coverage` section) and the evidence-root formats `/3 /4 /6 /7`. It re-runs the structural checks
  (`seq` continuity, 64-hex hashes, `prevHash` continuity, first-row genesis), recomputes every row's
  hash from the supplied HMAC keys, verifies the package or root signature in its historical string
  form and in the `{hmac, sm2}` object form, and asserts that the `/9` `rowRoles` projection covers
  each chain row exactly once in chain order. SM2-with-SM3 verification is delegated to the host
  `openssl`, as the reference does, so the artifact stays JDK-only; with no `openssl`, or no trusted
  key, the outcome is "not checked" and never a pass. Tests replay the vendored
  `evidence-signature` vector byte for byte and fail on each of the four projection mutations the
  ruling names: a missing row, a duplicate, an extra row and a reorder.
- **The Java conformance gate consumes the registry's negative samples.** The registry lists each
  shape change's old form under `negativeSamples`, but nothing here read it, so a target schema that
  grew permissive enough to accept the old form would still pass. A dynamic test now reads the
  vendored registry on every run and asserts both halves — the sample is valid under the shape it was
  taken from (`validUnder`, resolved by `$id`) and rejected by the target — and fails rather than
  skips on a missing fixture or an unresolvable baseline. An empty registry fails too, so the suite
  cannot pass vacuously.
- **The coverage gaps mirror R-22's never-written action.** `action-never-recorded` records what
  `chain-tail-deletion` never covered: an action that occurred but never reached a governed write
  point leaves no row, and this package carries no independent census, so an absence here is not
  evidence that nothing happened. The closed fact set, the service's fact table and the test fixture
  move together, the pinned gap count goes 16 → 17, and a new test asserts the predicate and the
  verdict both ways.

### Changed

- **The development line opened at `0.1.26-SNAPSHOT` after v0.1.25.** The tag was cut on 2026-12-23 but
  the reactor kept reading `0.1.25`, so `main` sat on the released number: the post-release gate went
  red ("reactor version 0.1.25 is not greater than the released 0.1.25") and the drift gate reported
  every module's `0.1.25` coordinate as built from a tree the tag does not describe. The reactor and
  all seven module poms read `0.1.26-SNAPSHOT` until this release closed them at `0.1.26`.
- **The vendored contract snapshot moves to v1.31.0.** `sync-vectors.sh --bump v1.31.0` moves the pin
  in both workflows and the snapshot README and re-syncs the vendored set: three content files change
  (the signed evidence-signature vector and both registries), and the evidence-package v10 schema and
  its sample are added. `check-pin-lag --strict` reports no released tag behind, and the README states
  the contract version the snapshot answers.

### Fixed

- **A `$id` shared by two schema version trees resolves to the higher version.** Two documents
  claiming one `$id` collided (`my-confirmation-item.schema.json` is both the v1 and the v2 id), and
  walk order let v1 win, so the v2 negative sample was measured against a document that does not
  declare `executionState`. The index is now built in numeric `vN` order, so the higher version
  supersedes — the rule the contract's runner and the main repository's spec apply — and `v10` no
  longer loses to `v9`.
- **The cross-check finds the terminal audit row wherever it sits.** One execution leaves several
  audit rows (an R4 leaves approval, attempt and terminal), and deciding "executed" from the first
  two rows returned could read an approved write as SOURCE_MISMATCH while both keys agreed — a false
  accusation against the data side. The predicate now lives in the SQL, a real-write-path test drives
  `escalate_customer` through the two-person gate and requires CROSS_CHECKED, and a regression puts
  the terminal row third.
- **Release-page verification compares the tag's peeled commit, not the tag object.**
  `actions/checkout@v5` rewrites the local tag ref to the commit it sees, so comparing `rev-parse` on
  both sides reported "the tag moved" on every release. Both sides now compare the peeled commit, the
  final line echoes it, and a Gitee 401/403 hints at an expired token.
- **A generated application's create tool records the fields it wrote, not only the row id.** The
  emitted tool's result map carried only `success` and `resultId`, so the audit console's fourth
  question ("what did it become") had no field values to show for a create. It now also carries
  `customerId` and `note` from the saved entity, which the runtime stores as the ledger's
  `afterSnapshot`. A generator test pins the emitted source, and the generated-app demo requires the
  escaped `note` key inside `afterSnapshot`.

**中文**

### 新增

- **调用方可以区分「没有失败」与「全部验过」。** `Report` 新增 `fullyChecked()`（既无失败、也没有
  未核）与 `unchecked()`（被跳过而非通过的断言）。只做结构校验的一次运行——没有 HMAC 密钥、没有
  SM2 密钥、或宿主没有 `openssl`——`valid()` 同样为真，故它承担不了「证据已验证」的说法；这类表述
  现在必须打出三项计数，或改问 `fullyChecked()`。
- **协议模块新增只读证据包验证器（JV-75）。** `EvidenceVerifier` 接受包格式 `/1`–`/9`（以及 `/10`：
  字节规则相同，只多一个入签的 `coverage` 段）与证据根格式 `/3 /4 /6 /7`：重跑结构检查（`seq` 连续、
  64 hex hash、`prevHash` 连续、首行 genesis）、用给定 HMAC 密钥重算每行 hash、按历史字符串形态与
  `{hmac, sm2}` 对象形态验包或证据根的签名，并断言 `/9` 的 `rowRoles` 投影在链序上恰好覆盖每条链行
  一次。SM2-with-SM3 验签委托宿主 `openssl`（与参照实现一致），故产物仍保持零第三方依赖；无
  `openssl` 或无验证方公钥时结论是「未核」，绝不判通过。测试对 vendored `evidence-signature` 向量
  逐字节重放，并对裁定点名的四种投影变形各判失败：缺行、重复、多行、换序。
- **Java 一致性门开始消费 registry 的负样例。** registry 把每次形状变更的旧形态登记在
  `negativeSamples` 下，而本仓此前没有任何地方读它，于是目标 schema 松到新旧都收时仍然全绿。新增的
  动态测试每次运行现读 vendored registry 并断言两半——样例在它取自的那份形状下合法（`validUnder`，
  按 `$id` 解析），且被目标形状拒绝；样例缺失或基准解不开时**失败**而不是跳过。registry 为空也判
  失败，故不会空转通过。
- **覆盖缺口镜像 R-22 的「从未写入」。** `action-never-recorded` 记下 `chain-tail-deletion` 从未
  覆盖的那一半：动作发生了却从未走到受治理的写入点，就不留任何行；本包没有独立于治理写入的动作
  清单，故「这里没有」不能当作「什么都没发生」的证据。闭集事实名、服务的事实表与测试夹具三处一起
  动，钉死的缺口条数 16 → 17，新用例双向断言谓词与结论。

### 变更

- **开发线在 v0.1.25 之后开于 `0.1.26-SNAPSHOT`。** tag 在 2026-12-23 就打下了，但 reactor 仍写着
  `0.1.25`，`main` 停在已发布号上：发布后门禁判红（「reactor 版本 0.1.25 不高于已发布的 0.1.25」），
  漂移门禁把各模块 `0.1.25` 坐标报成「从 tag 描述不了的那棵树构建」。reactor 与全部七个模块 pom
  在该版一直是 `0.1.26-SNAPSHOT`，本次发布收束为 `0.1.26`。
- **vendor 的契约快照移到 v1.31.0。** `sync-vectors.sh --bump v1.31.0` 把两个 workflow 与快照
  README 里的 pin 抬到 v1.31.0 并重新同步 vendored 集：三个内容文件有变化（入签的
  evidence-signature 向量与两份 registry），另补入证据包 v10 schema 及其样例。
  `check-pin-lag --strict` 报落后 0 个发布 tag，README 写明快照应答的契约版本。

### 修复

- **两份 schema 版本树共用的 `$id` 由高版本胜出。** 两个文档占用同一个 `$id` 时会撞车
  （`my-confirmation-item.schema.json` 同时是 v1 与 v2 的 id），遍历顺序让 v1 拿到它，于是 v2 的
  负样例被拿去对一份不声明 `executionState` 的文档校验。索引现按数值 `vN` 排序建立，高版本覆盖 ——
  与契约仓 runner 及主仓 spec 同一条规则 —— `v10` 也不再输给 `v9`。
- **交叉校验不论终局审计行排第几都能找到它。** 一次执行留下数条审计行（R4 有批准、尝试与终局），
  用「先读两行」判 executed 会把已批准的写在两个键相同时读成 SOURCE_MISMATCH —— 对数据侧的
  假指控。谓词现落在 SQL 里；真实写路径测试让 `escalate_customer` 走完双人门并要求报出
  CROSS_CHECKED，另加一条把终局行放在第三位的回归。
- **发布页校验改比 tag 解引用后的提交，不比 tag 对象。** `actions/checkout@v5` 会把本地 tag ref
  改写成它看到的提交，用 `rev-parse` 两侧比对会让每次发版都误报「tag 移动了」。现两侧都比 peel
  后的提交，末行回显它，Gitee 401/403 时提示 token 过期。
- **生成应用的新建工具记下它写了哪些字段，而不只是行 id。** 发出的工具结果 map 原本只有 `success`
  与 `resultId`，故审计控制台的第四问（「改成了什么」）对一次新建没有字段值可显示。现在还会带上
  保存后实体的 `customerId` 与 `note`，由运行时存成台账的 `afterSnapshot`。生成器测试钉住发出的
  源码，生成应用演示则要求 `afterSnapshot` 里带转义后的 `note` 键。

## [0.1.25] - 2026-12-23

**English**

### Added

- **A read-only cross-check answers "did the write really happen?"** `BusinessRowCrossCheck` rebuilds a
  call's arguments from its business row and recomputes the idempotency key, comparing it with the
  pre-write claim key from a different table and a different derivation. Verdicts are explicit
  (`cross-checked`, `source-mismatch`, `missing-in-data`, `landed-unrecorded`, `ambiguous`,
  `unverifiable`, `unknown`), and a tool without a spec, a missing mapped column or a blank claim key
  is `unverifiable` rather than silently cross-checked. `BusinessRowCrossCheckReader` is the
  SELECT-only adapter, `cross-check-specs.json` registers which tools can be rebuilt; **no HTTP
  endpoint exposes it yet**.
- **Chat replies carry the provider's token usage.** `ChatUsage` rides on `ChatReply` when the provider
  reported both counters; `/ai/chat` emits the contract's `usage` object in that case and `null`
  otherwise. No table and no hash-chain change.
- **The vendored contract snapshot moves to v1.30.0.** It carries `my-confirmation-item` v3, the v9
  evidence-package schema and the four-role attestation; the runtime's v3 answer keeps `summary` null,
  and `audit-chain-anchor` stays unimplemented here.

### Changed

- **The development line opens at `0.1.25-SNAPSHOT` after v0.1.24.** The post-release gate requires
  `main` to be ahead of the latest release tag and the reactor version to be a SNAPSHOT greater than
  the released one.

### Fixed

- **The release-page job's absent-release sentinel fits in one byte.** `gh_release_state` returned
  404 for "no release", but a shell exit status is taken modulo 256, so the caller received 148 and
  the `case 404)` never matched; the job failed with no message. It now returns 44 while the HTTP
  status in the log stays 404. v0.1.24's GitHub page was created by hand for this reason.
- **V14's comment marker is spaced in the H2 and PostgreSQL migrations.** The MySQL copy already had
  the space. Flyway checksums the file body, so a database that recorded V14 from an earlier build
  needs its recorded checksum updated once before a later jar starts; the host deploy runbooks carry
  the statement.
- **The Gitee release page PATCH works and keeps its title in UTF-8.**

**中文**

### 新增

- **一个只读的交叉核对回答「写真的发生了吗」。** `BusinessRowCrossCheck` 从业务行重建这次调用的参数、
  重算幂等键，再与写前 claim 键比对——两者来自不同的表、不同的推导。结论是显式的（`cross-checked`、
  `source-mismatch`、`missing-in-data`、`landed-unrecorded`、`ambiguous`、`unverifiable`、
  `unknown`）；没有 spec、映射列缺失或 claim 键为空时一律判 `unverifiable`，不会被静默算作交叉。
  `BusinessRowCrossCheckReader` 是只发 SELECT 的取数适配层，`cross-check-specs.json` 登记哪些工具可重建；
  **目前还没有 HTTP 端点暴露它**。
- **对话回复带出供应商的 token 用量。** 供应商两个计数都报出时，`ChatUsage` 随 `ChatReply` 返回；
  `/ai/chat` 在这种情况下发出契约的 `usage` 对象，否则为 `null`。不加表、不改哈希链。
- **vendor 的契约快照移到 v1.30.0。** 它带着 `my-confirmation-item` v3、v9 证据包 schema 与四角色背书；
  运行时按其 v3 形状作答，`summary` 保持 null；`audit-chain-anchor` 在本仓仍未实现。

### 变更

- **开发线在 v0.1.24 之后开于 `0.1.25-SNAPSHOT`。** 发布后门禁要求 `main` 领先最新发布 tag，且
  reactor 版本是高于该发布版本的 SNAPSHOT。

### 修复

- **发布页 job 的「查无」哨兵值留在一个字节内。** `gh_release_state` 在「查无」时返回 404，而
  shell 退出码按 256 取模，调用方拿到 148，`case 404)` 匹配不上，job 无输出地失败。现改为返回 44，
  日志里的 HTTP 状态仍是 404。v0.1.24 的 GitHub 页因此是手工补建的。
- **H2 与 PostgreSQL 迁移里 V14 的注释标记补了空格。** MySQL 版本来就有这个空格。Flyway 按文件正文
  算校验和，故在更早的构建下记录过 V14 的库，换更新的 jar 之前需要把记录的校验和改一次；宿主部署
  runbook 里带着这条语句。
- **Gitee 发布页的改页请求能正常工作，标题也保住 UTF-8。**

## [0.1.24] - 2026-12-16

**English**

### Added

- **The runtime answers its own readiness.** `GET /app/readiness` reports five dimensions — runtime,
  db, ai, governance, demo — each with `ready`, `detail` and `nextStep`. The overall `ready` is the
  AND of the four core dimensions; `demo` reports not-seeded because this runtime keeps no seed
  marker. The endpoint is on the public permit list, its shape is pinned by a structural test and the
  app-readiness schema check, and the response is cached for five seconds so anonymous callers cannot
  probe the database at will. A two-second statement timeout bounds the probe itself, so a stalled
  database cannot park an anonymous request thread.

- **The capabilities response carries the v2 display block.** `GET /app/capabilities` now includes
  `currencySymbol`, taken from the deployment-owned `keelbase.app.currency-symbol` property (default
  `¥`); `AppContractTest` asserts the five frozen fields and that the symbol is non-empty.

- **A two-JVM drill proves one call writes once.** Two child JVMs boot against one shared H2 TCP or
  PostgreSQL database, spell the same logical call in opposite insertion orders, and assert exactly
  one write claim, one side effect and one business row, with both JVMs printing the same stable key.
  The harness derives the JDBC driver from the URL, so the drill also runs on PostgreSQL rather than
  failing at Flyway startup.

### Changed

- **CI measures PostgreSQL instead of skipping it.** The new `postgres-dialect` job starts a
  `postgres:17` service, points `PostgresMigrationTest` at it, and reads the surefire report back so
  a skipped class fails the job. It stays separate from `conformance`, leaving the two JDK legs on
  H2.

- **Release pages are created from the tag.** A `release-pages` job runs after Maven Central accepts
  the artifacts and upserts the GitHub Release and the Gitee 发行版 from `docs/releases/<tag>.md`;
  the file's body markers, block order, both CHANGELOG links and U+FFFD are checked before upload,
  and a missing file fails the job with the manual checklist rather than blocking a tag.

- **The documented boundaries say what is not covered.** Both README halves now state that a green
  CI badge proves the build and its gates, not runtime behaviour on a real stack; the dependency
  scan's coverage boundary (`--no-resolve` leaves 2 scannable declarations of 34 extracted on a fresh
  checkout); and the destination-binding boundary (`confirmation_audience_mismatch_rejected`) with
  its deployment rule — clear pending confirmations when re-pointing a tool, or keep the destination
  identity in the tool name. The release-gate header also warns that a local `mvn install` shadows
  Central.

### Fixed

- **The two-JVM drill no longer leaks a tool into component-scanned tests.** `TwoJvmIdempotencyConfig`
  was a top-level `@Configuration` beside the application class, so every `@SpringBootTest` picked it
  up, registered an extra R1 tool and shifted every tool and risk count by one; it is now a
  `@TestConfiguration` that only the drill registers explicitly.

**中文**

### 新增

- **运行时自己回答就绪状态。** `GET /app/readiness` 报告五个维度——runtime、db、ai、governance、
  demo——各带 `ready`、`detail` 与 `nextStep`。总体 `ready` 取四个核心维度的与；`demo` 因本运行时
  不留种子标记而如实报未播种。该端点在公开放行清单上，形状由结构测试与 app-readiness schema 校验
  钉住，响应缓存五秒，匿名调用者不能随意触库。数据库探测本身带两秒语句超时，库卡死时不会把匿名请求
  线程挂住。

- **能力响应带上 v2 的 display 块。** `GET /app/capabilities` 现在包含 `currencySymbol`，取值来自
  部署自答的 `keelbase.app.currency-symbol` 属性（默认 `¥`）；`AppContractTest` 断言五个冻结字段
  且符号非空。

- **两 JVM 演练证明同一次调用只写一次。** 两个子 JVM 引导到同一个共享 H2 TCP 或 PostgreSQL 库，
  把同一次逻辑调用按相反的插入序拼写，断言恰好一份写声明、一条副作用与一行业务数据，且两个 JVM
  打印同一个稳定键。harness 按 URL 推导 JDBC 驱动，故该演练在 PostgreSQL 上也能跑，而不是在 Flyway
  启动阶段失败。

### 变更

- **CI 真的测量 PostgreSQL，而不是跳过它。** 新增的 `postgres-dialect` job 起一个 `postgres:17`
  服务、把 `PostgresMigrationTest` 指向它，并回读 surefire 报告，被跳过的类会让 job 判红。它独立于
  `conformance`，两条 JDK 腿仍留在 H2 上。

- **发布页取自 tag 文件生成。** `release-pages` job 在 Maven Central 接受构件之后运行，从
  `docs/releases/<tag>.md` upsert GitHub Release 与 Gitee 发行版；上传前检查文件的正文标记、块顺序、
  两行 CHANGELOG 链接与 U+FFFD，文件缺失则让 job 红着失败并给出手工清单，而不是拦住一个再也带不上
  文件的 tag。

- **写明的边界说明未覆盖什么。** README 两段都写明 CI 绿灯证明的是构建与门禁、不是运行时在真栈上
  的行为；写明依赖扫描的覆盖边界（`--no-resolve` 在新鲜检出上提取 34 条、仅 2 条可扫）；并写明
  目的地绑定边界（`confirmation_audience_mismatch_rejected`）及其部署规则——改指工具时清空待决确认，
  或把目的地身份保留在工具名里。发布门禁头注还提示本地 `mvn install` 会遮蔽 Central。

### 修复

- **两 JVM 演练不再把工具漏进组件扫描的测试。** `TwoJvmIdempotencyConfig` 原本是与应用类同包的顶层
  `@Configuration`，每个 `@SpringBootTest` 都会捡到它、多注册一个 R1 工具并使所有工具与风险计数
  +1；现改为 `@TestConfiguration`，只由演练显式注册。

## [0.1.23] - 2026-12-14

**English**

### Added

- **Stage 3 of the W44 outbox: the drain guards, without the drainer.** `AuditTerminalOutboxService`
  now provides what a level-3 drainer needs. `markAlreadyTerminalAsDispatched()` and
  `markDispatchedIfTerminal(...)` find an execution's inline terminal row by `execution_id` and mark
  the outbox row dispatched instead of appending a second one; `drainable(now, limit)` returns due
  rows only, is empty under `audit.granularity=off`, and excludes rows already on the chain in SQL so
  a full page of them cannot starve the drainable rows behind it; `claimForDispatch(...)` leases due
  rows into `sending` with an attempt counter as the fence, and `dispatchLeased(...)` appends a
  leased row exactly once. The inline terminal append now takes the same outbox-row lock and marks
  the row dispatched, so the pre-flight and the append cannot interleave. `purgeDispatchedBefore(...)`
  / `purgeDispatched(...)` bound the transport table (default seven days) without touching pending,
  sending or dead rows. No scheduler is added; the operator runbook is in `application.properties`.

- **A terminal `unknown` outcome for a write that failed outside a wrapping transaction.** A remote
  tool that fails after the call left the process, a local write under
  `keelbase.audit.terminal.mode=inline` that fails after writing, and a write through an engine
  constructed without the outbox all may have landed. The terminal
  audit row says `unknown` instead of claiming `refused`; the claim stays held, and the same call is
  not retried on the assumption that it did nothing. The value is part of the frozen outcome
  vocabulary v4 (`ai-audit-log-outcome-v4-vector.json`, contract v1.28.0); a consumer that validates
  against an older vector treats it as outside the vocabulary.

- **The `claim_settle` action is accepted as a word, not produced as a row.** Contract v1.25.0's
  `audit-payload` v5 adds `claim_settle`, so a settle decision and its refusal can be recorded under
  their own action instead of under `claim_release`. `AuditAction` carries the word and
  `AuditPayloadActionsTest` reproduces the action-closure vector: v4 rejects the word, v5 accepts it,
  and v5 adds exactly this one value over v4. No production path here writes it — the runtime settles
  a write claim by moving the ledger row to `settled` — so the word never appears on this runtime's
  chain. That absence is the declared boundary in the README, not an unclassified row.

### Changed

- **V19 (`audit_terminal_outbox`) and the level-2 behaviour it carries.** The migration is additive
  in all three dialects. A bookkeeping failure (effect, outbox row, settle) now rolls the local
  business write back; `keelbase.audit.terminal.mode=inline` restores the pre-outbox boundaries. The
  mode defaults to `outbox`, so an embedder that upgrades without setting the property gets the new
  boundary.

- **The development line opens at `0.1.23-SNAPSHOT` after v0.1.22.** A post-release CI gate now
  requires `main` to be ahead of the latest release tag and the reactor version to be a SNAPSHOT
  greater than the released one; a tag whose release was never followed by a bump stays red.

- **The write key no longer depends on argument insertion order.** The claim/effect idempotency key is
  derived from a recursively sorted, lossless serialisation of the arguments (`CanonicalJson.stable`)
  instead of their insertion-ordered JSON, so one logical call reaches one key across JVMs and a retry
  after a restart takes over the existing claim instead of writing again. The console-facing args
  digest uses the same stable form for new rows. Existing rows are not
  migrated — raw arguments were never stored, so keys cannot be recomputed; calls whose previous
  insertion order was already sorted keep the same key.

- **The vendored contract snapshot moves to v1.28.0.** The snapshot carries outcome vocabulary v4
  (`unknown`) and schema v9; the pin is read by both workflows from one place, and
  `sync-vectors.sh --check` reports no drift against the contract tag and the scenario pack.

- **The failure-semantics conformance test reads v2.** Every outcome in the vector is still handled;
  v2's `confirmation_audience_mismatch_rejected` is reproduced only as far as this runtime has a
  surface — the artifact's binding to the tool and arguments recorded when it was issued — and the
  destination-binding gap is declared rather than silently passed.

- **Two more coverage gaps are mirrored from the single source.** `record-review-not-applicable`
  (this runtime declares no record class exempt from review) and `tool-output-not-in-audit-row`
  (medium / this_package / partial) are now in the vendored registry; the registry exposes its entry
  count so a test pins the mirrored list.

- **MCP writes stay outside the local business transaction.** `McpToolAdapter` reports
  `writesWithinTransaction() == false`, so the engine does not hold a local connection across a
  remote call; such a write keeps the pre-outbox path and its stated residual.

- **A clean checkout reaches the Java host in one command.** `scripts/host-up.sh` starts the
  datastore and the generated host from a fresh checkout, and its runbook records the partial-load
  trap.

- **A local `sync-vectors.sh --check` now names its comparison objects.** A bare check reads the two
  sibling checkouts' working trees while CI checks both out at the pinned refs, so the two verdicts
  can disagree while nothing in this repository moves. The first lines now print the commit each
  source sits on and the pin CI uses for it, and whether they are the same commit.

**中文**

### 新增

- **W44 outbox 第 3 档：排空守卫，不含排空端。** `AuditTerminalOutboxService` 现在提供第 3 档排空端
  所需的部件。`markAlreadyTerminalAsDispatched()` 与 `markDispatchedIfTerminal(...)` 按
  `execution_id` 找到一次执行的内联终局行，把 outbox 行标成已派发，而不是补写第二条；`drainable(now,
  limit)` 只返回到期行，在 `audit.granularity=off` 下为空，并**在 SQL 里**排除已在链上的行，故一页
  全是这类行也不会把后面的可排空行饿死；`claimForDispatch(...)` 把到期行租成 `sending`，以尝试计数
  作围栏，`dispatchLeased(...)` 把租来的行恰好追加一次。内联终局追加现在取同一把 outbox 行锁并把该行
  标成已派发，故前置检查与追加不会交错。`purgeDispatchedBefore(...)` / `purgeDispatched(...)` 给传输表
  封顶（默认七天），不碰 pending、sending 与 dead 行。没有新增调度器；运维说明写在
  `application.properties`。

- **未包在事务里的写失败时的终局 `unknown`。** 远端工具在调用离开本进程之后失败、
  `keelbase.audit.terminal.mode=inline` 下本地写写完再抛，以及不带 outbox 手工构造的引擎上的写，
  都可能已经落地。终局审计行写
  `unknown`，而不是声称 `refused`；占位继续被持有，不得按「第一次什么都没做」的假设重试同一次调用。
  该值属于冻结的结局词表 v4（`ai-audit-log-outcome-v4-vector.json`，契约 v1.28.0）；按更旧向量
  校验的消费方会把它视为词表之外的值。

- **`claim_settle` 是已接纳的词，不是本仓产出的行。** 契约 v1.25.0 的 `audit-payload` v5 新增
  `claim_settle`，使落定决定及其拒绝能记在自己的动作下，而不是挂在 `claim_release` 下。`AuditAction`
  带着这个词，`AuditPayloadActionsTest` 复现动作闭集向量：v4 拒绝该词、v5 接受，且 v5 相对 v4 恰好只加
  这一个值。本仓没有任何生产写路径写它——运行时落定一份写占位的方式是把账上行移到 `settled`——故这个
  词永远不会出现在本运行时的链上。**这个缺席就是 README 里的声明边界，不是一行没归类的记录。**

### 变更

- **V19（`audit_terminal_outbox`）与它承载的第 2 档行为。** 迁移在三个方言上都是加性的。记账失败
  （副作用、outbox 行、落定）现在会回滚本地业务写；`keelbase.audit.terminal.mode=inline` 恢复 outbox
  之前的边界。该模式默认就是 `outbox`，故升级而不设该属性的嵌入方会直接拿到新边界。

- **开发线在 v0.1.22 之后开于 `0.1.23-SNAPSHOT`。** 新增发布后 CI 门禁：`main` 必须领先最新发布
  tag，且 reactor 版本是高于该发布版本的 SNAPSHOT；发布后未 bump 的树保持红。

- **写键不再依赖参数插入序。** 写声明/副作用的幂等键改由参数的递归排序、无损序列化
  （`CanonicalJson.stable`）推导，不再用插入序 JSON，于是同一次逻辑调用跨 JVM 得到同一个键，重启后
  的重试会接管已有写声明、而不是再写一次。控制台读的参数摘要对新行使用同一个稳定形态。存量行不迁移
  —— 原始参数从未落盘，键无法重算；旧插入序本就有序的调用保持同一个键。

- **vendored 契约快照移到 v1.28.0。** 快照带着结局词表 v4（`unknown`）与 schema v9；pin 由两个工作流从
  同一处读取，`sync-vectors.sh --check` 对契约 tag 与场景包报告无漂移。

- **failure-semantics 一致性测试改读 v2。** 向量里的每个 outcome 仍被处理；v2 的
  `confirmation_audience_mismatch_rejected` 只在运行时**有面**的那一半被复现——artifact 对签发时写下的
  工具与参数的绑定——目的地绑定缺口被声明，而不是悄悄算通过。

- **又两条覆盖缺口从单一真源镜像进来。** `record-review-not-applicable`（本运行时不声明任何记录类无需
  复核）与 `tool-output-not-in-audit-row`（medium / this_package / partial）现在都在 vendored 登记表里；
  登记表暴露条目数，好让测试钉住镜像清单。

- **MCP 写保持在本地业务事务之外。** `McpToolAdapter` 报 `writesWithinTransaction() == false`，故引擎
  不会在一次远端调用期间占着本地连接；这样的写保持 outbox 之前的路径与已声明的残余。

- **干净检出用一条命令起 Java 宿主。** `scripts/host-up.sh` 从全新检出启动数据存储与生成的宿主，运行
  手册记下部分灌库的坑。

- **本地 `sync-vectors.sh --check` 现在写明它的比对对象。** 裸校验读的是两个兄弟检出的工作树，而 CI
  按钉住的 ref 检出两者，故本仓什么都没动，两边判决也可能不一致。头几行现在打印每个来源停在哪个提交、
  CI 对它用哪个 pin，以及两者是否为同一提交。

## [0.1.22] - 2026-11-30

**English**

### Added

- **The vendored conformance snapshot now carries the evidence package's v7 schema and both of its
  samples.** Three files: the v7 schema and the `/5` and `/6` samples. `/5` is the `/2` package shape
  plus a signed `releaseReadings` section; `/6` is the `/4` evidence-root shape plus a signed
  `targetStatusReadings` section; `/1`–`/4` are unchanged. The `/6` sample's `root.digest` follows the
  contract's recomputed value, so the cross-repository corpus check stays single-sourced.

### Changed

- **The contract pin moves to `v1.24.0`, and the vendored snapshot follows it.** v1.24.0 is the
  contract release that carries the evidence package's v7 shape described above. The snapshot is
  re-copied from that tag, every file already vendored stays — nothing is removed — and
  `scripts/sync-vectors.sh --check` reports no drift.

- **The reactor version opens at `0.1.22-SNAPSHOT`.** The parent pom and the seven module poms move
  together, so the next release window starts from one version everywhere.

- **The scenario-pack pin moves from `v1.2.0` to `v1.5.1`.** Both workflows read the main repository's
  scenario packs at a pinned release. The raise passes through `v1.5.0`, whose scenario tree is
  byte-identical to the tag it leaves, and ends on `v1.5.1`, whose only changed scenario is
  `trust-proof-v1.json` — its evidence-root expectation now names `keelbase-audit-evidence/6`; the
  other seven are byte-identical.

- **The Java replay records the corpus's evidence-root expectation as unservable, not as a pass.**
  `trust-proof-v1.json` now expects `keelbase-audit-evidence/6`, and this runtime produces no evidence
  package of any format (`/1`–`/6`). `ScenarioReplayTest` therefore records `evidence_root` — beside
  `cross_user_denied` and `r5_blocked` — as unservable, and asserts that exact set;
  `golden-application-v1` records `governance_view` the same way, and `cross-entry-v1` records all
  four of its steps. The TypeScript governance console is the single producer of evidence packages
  and roots; this runtime serves only the chain reads `GET /audit/verify` and `GET /audit/coverage`.
  The boundary is the Q11 decision in the main repository,
  `docs/evidence-package-producer-boundary-2026-11-28.md`.

### Fixed

- **The JDK build-number gate reads both version shapes, and both legs assert the fix line directly.**
  The split put the build number of a three-part fix line (`25.0.5+8`) into the update slot, so a
  four-part running JDK (`25.0.5.1+2`) was compared in the wrong field and read as below a line it is
  above; the 17 leg stayed green because `17.0.21+9` compared against itself still passed. The two
  shapes are matched separately now, `--self-test` drives a stand-in `java` through both of them, and
  the gate prints one machine-readable `jdk-build-gate: {...}` line. The conformance and
  release-rehearsal 25 legs carried `--tolerate-below` for the day the parse was wrong; it is
  withdrawn once the parse is fixed, so a below-line build now turns the leg red. The fix lines
  themselves (`17.0.21+9`, `25.0.5+8`) are unchanged.

- **A transient Maven Central 429 no longer reddens the build.** One 429 against the surefire provider
  — the artifact a restored cache did not carry — failed a run; the stock resolver budget is four
  attempts 5/10/15 s apart or the server's `Retry-After`, so a throttle lasting longer than half a
  minute became a failed build. Both workflows now set `MAVEN_ARGS` to seven attempts ten seconds
  apart and name 429/503 explicitly; each wait stays under the resolver's 300 s cap, and a failing
  test is still not retried.

- **`scripts/sync-vectors.sh` runs to completion on Git Bash.** On a host where each MSYS fork costs
  0.3–30 s, the per-file comparison — roughly a thousand processes — ran for tens of minutes and read
  as a hang. The comparison now runs on bash builtins, the `EXIT` trap checks `BASHPID` so an
  inherited trap cannot delete the work files mid-run, and file lists and the left side of `diff` go
  through temporary files. Output format, exit codes, LF normalisation and the "extra reported, never
  deleted" semantics are unchanged.

**中文**

### 新增

- **vendored 一致性快照现在带着证据包的 v7 schema 与它的两份样例。** 共三个文件：v7 schema 以及
  `/5`、`/6` 两份样例。`/5` 是 `/2` 的包形状再加一段入签的 `releaseReadings`；`/6` 是 `/4` 的
  证据根形状再加一段入签的 `targetStatusReadings`；`/1`–`/4` 不变。`/6` 样例的 `root.digest` 采用
  契约重算后的值，跨仓语料检查因此保持单源。

### 变更

- **契约 pin 移到 `v1.24.0`，vendored 快照跟随。** v1.24.0 就是带着上面所述证据包 v7 形态的那个契约
  发布。快照从该 tag 重新复制，已引入的文件全部保留 —— 不删任何文件 —— 且
  `scripts/sync-vectors.sh --check` 报无漂移。

- **reactor 版本开口于 `0.1.22-SNAPSHOT`。** 父 pom 与七个模块 pom 一同移动，下一个发布窗口从处处的
  同一个版本开始。

- **场景包 pin 由 `v1.2.0` 移到 `v1.5.1`。** 两个工作流都按钉住的发布 tag 读取主仓的场景包。这次抬动
  途经 `v1.5.0`（其场景树与离开的那个 tag 逐字节相同），落在 `v1.5.1` —— 唯一变化的是
  `trust-proof-v1.json`：它的证据根期望现在写 `keelbase-audit-evidence/6`，其余七份逐字节相同。

- **Java 重放把语料的证据根期望记为不可服务，而不是记为通过。** `trust-proof-v1.json` 现在期望
  `keelbase-audit-evidence/6`，而本运行时**不产出任何格式（`/1`–`/6`）的证据包**。因此
  `ScenarioReplayTest` 把 `evidence_root` —— 与 `cross_user_denied`、`r5_blocked` 并列 —— 记为
  不可服务，并精确断言这个集合；`golden-application-v1` 同样把 `governance_view` 记为不可服务，
  `cross-entry-v1` 的四步全部记为不可服务。证据包与证据根的唯一生产者是 TypeScript 治理控制台；
  本运行时只提供链读面 `GET /audit/verify` 与 `GET /audit/coverage`。该边界即主仓 Q11 的决定：
  `docs/evidence-package-producer-boundary-2026-11-28.md`。

### 修复

- **JDK 构建号闸两种版本形状都读对，两条腿都直接断言修复线。** 拆分曾把三段修复线（`25.0.5+8`）的
  构建号挪进 update 槽，于是四段的运行构建（`25.0.5.1+2`）在错误的字段上被比较、被读成低于一条它其实
  在之上的线；17 那条腿一直绿，是因为 `17.0.21+9` 与自身比较仍然通过。现在两种形状分开匹配，
  `--self-test` 用替身 `java` 把两种形状都跑一遍，闸还打印一行机器可读的 `jdk-build-gate: {...}`。
  conformance 与 release-rehearsal 的 25 腿在解析出错期间挂过 `--tolerate-below`；解析修好即
  撤掉，此后再有低于修复线的构建，这条腿就变红。修复线本身（`17.0.21+9`、`25.0.5+8`）未动。

- **一次 Maven Central 429 不再把构建判红。** 一次针对 surefire provider 的 429 —— 恢复出来的缓存
  唯一没带的那件 —— 判红了一个 run；resolver 的默认预算是四次尝试、间隔 5/10/15 秒，或服务器给的
  `Retry-After`，于是超过半分钟的限流就变成一次失败的构建。两个工作流现在通过 `MAVEN_ARGS` 把预算抬到
  七次尝试、间隔 10 秒，并显式点名 429/503；单次等待仍受 resolver 的 300 秒上限约束，失败的测试仍不会
  被重试。

- **`scripts/sync-vectors.sh` 在 Git Bash 上能跑完。** 在本机这种每次 MSYS fork 要 0.3–30 秒的环境里，
  逐文件比较 —— 约一千个进程 —— 要跑几十分钟，看起来就是挂死。现在比较全部走 bash 内建，`EXIT` trap
  增加 `BASHPID` 判定，命令替换/进程替换继承的 trap 不会再中途删掉工作文件；文件清单与 `diff` 的左半边
  改走临时文件。输出格式、退出码、LF 归一与「extra 只报不删」语义不变。

## [0.1.21] - 2026-11-26

**English**

### Changed

- **The contract pin moves to `v1.23.0`, and the vendored snapshot follows it.** v1.23.0 carries the
  audit row's v8 shape — an optional `releaseLookups` column on `claim_release` rows. The pin had
  stayed on v1.22.0 while the snapshot already carried the v8 files, so the drift gate read five files
  as extra or changed; the pin now names the version the snapshot was taken from, and
  `scripts/sync-vectors.sh --check` reports no drift.

- **`AuditService.append` now refuses an action outside the contract's closed vocabulary.** The row's
  `action` is checked against the `audit-payload` v4 enum (`AuditAction` in `keelbase4j-protocol`)
  before anything is written; an unknown word raises `UnknownAuditActionException` instead of being
  chained. A host still writing a pre-contract word such as `mcp_connect_test` now fails where it
  writes, rather than landing a row no consumer can classify. Every word this runtime and its
  generated applications write — `tool_call`, `tool_confirmation`, `effect_revoke`, `claim_release` —
  behaves as before, and `analyze` (what the host records a connect test as) is on the vocabulary.
  Rows already on a chain are untouched: the guard covers new writes, and verification still
  recomputes their hashes without consulting the vocabulary. A conformance test pins the Java list to
  the vendored schema, so a contract bump that adds or removes a word fails there rather than drifting.

- **The governance read faces now honour an owner-scoped grant.** When a capability for `AuditLog`,
  `Confirmation` or `OperationAudit` carries an owner field, `GET /audit/logs` (including its object
  search), `GET /ai/confirmations` and `GET /audit/operations/logs` narrow to the caller's own rows
  instead of answering every caller's; a global reader keeps reading across callers. On the audit
  face an owner-scoped grant that resolves to a principal with no local user id is refused with 403
  rather than widened, because there is no key to narrow to.

### Fixed

- **Both typed-object-key gates are kept, as the 2026-11-21 hold required.** The source-level checker
  (`scripts/check-host-object-key.mjs`) had been removed by `5629f3a`, which merged after the hold; it is
  restored byte-for-byte from `9eb76f9`, and CI and the release gate now run it beside the
  written-definition check. Both self-tests and the definition check run by default; both
  cross-repository comparisons run behind `HOST_ENV=1`.

- **The object read face has an assertable page cap.** `GET /audit/logs` resolves `limit` and `offset`
  through `AuditReadLimits` — default 50, maximum 200, maximum offset 1000, all configurable and
  validated at startup — applies every filter inside the query before pagination, and gives both
  object roads the same `offset + limit` window. A query can no longer return or scan beyond the cap,
  and the scan no longer grows with the chain. No contract field changed.

- **A generated application's audit read face now answers the same object and period questions as the
  runtime's.** The generated `GET /audit/logs` declared only a start time and no object filter, so a
  caller asking for one business object silently got the wider list. It now declares `until`,
  `objectType` and `objectId`, refuses half an object filter with 400, resolves the object through the
  generated ledger's result and an internal execution id, falls back to the typed key at the end of a
  row's sentence when the ledger answers nothing, and applies the object filter before pagination.
  The internal execution id is not part of the frozen row shape or the hash payload.

- **A repeated tool call answers with what the write produced.** An idempotent retry used to answer
  with an id-only summary of the earlier write; it now returns the payload captured in that write's
  after-snapshot, so the caller gets the fields the tool returned. A row from before the snapshot
  column, or one whose snapshot is not readable, still answers with the id.

**中文**

### 变更

- **契约 pin 移到 `v1.23.0`，vendored 快照跟随。** v1.23.0 带着审计行的 v8 形态 —— `claim_release` 行上
  一个可选的 `releaseLookups` 列。此前 pin 停在 v1.22.0，而快照已带着 v8 文件，于是漂移闸把五个文件读成
  extra 或 changed；现在 pin 就是快照所取自的那个版本，`scripts/sync-vectors.sh --check` 报无漂移。

- **`AuditService.append` 拒绝契约闭词表之外的动作。** 行的 `action` 在写入之前先对照 `audit-payload`
  v4 枚举（`keelbase4j-protocol` 的 `AuditAction`）检查；未知的词抛 `UnknownAuditActionException`，
  而不是被串上链。仍写契约前旧词（如 `mcp_connect_test`）的宿主，现在**在写入处失败**，而不是落下
  一行没有消费方能归类的记录。本运行时与它生成的应用写下的每一个词 —— `tool_call`、
  `tool_confirmation`、`effect_revoke`、`claim_release` —— 行为不变；宿主用于连通测试的 `analyze`
  本身就在词表内。**已在链上的行不受影响**：这道闸只覆盖新的写入，而校验仍只重算哈希、不查词表。
  一份符合性测试把 Java 词表钉在 vendored schema 上，故契约增删一个词会在那里失败，而不是两边漂开。

- **治理读面现在兑现带主人范围的授予。** `AuditLog`、`Confirmation`、`OperationAudit` 的能力带 owner 字段
  时，`GET /audit/logs`（含其对象检索）、`GET /ai/confirmations` 与 `GET /audit/operations/logs` 收窄到
  调用者本人的行，而不是答所有调用方的；全局读者仍跨调用方读。审计面上，主人范围授予若解析到没有本地
  user id 的 principal，则答 403 而**不放宽** —— 没有可收窄到的键。

### 修复

- **带类型对象键的两道闸按 2026-11-21 的 hold 保留。** 源码级检查器（`scripts/check-host-object-key.mjs`）
  曾被在 hold 之后合入的 `5629f3a` 删除；现从 `9eb76f9` 逐字节恢复，CI 与发布门禁把它与单一定义检查并列
  执行。两道闸的自检与定义检查默认跑，两处跨仓比对都在 `HOST_ENV=1` 之后。

- **对象读面现在有可断言的分页上限。** `GET /audit/logs` 的 `limit` 与 `offset` 经 `AuditReadLimits`
  解析 —— 默认 50、封顶 200、翻页深度 1000，均可配置且启动期校验 —— 所有筛选都在查询内先于分页施加，
  对象的两条路共用同一个 `offset + limit` 窗口。查询不可能返回或扫描超过上限，扫描也不再随链的规模增长。
  未改契约字段。

- **生成应用的审计读面现在回答与运行时相同的对象与区间问题。** 生成物的 `GET /audit/logs` 过去只声明
  起点、没有对象过滤，于是按一个业务对象去问的调用方会静默拿到更宽的列表。现在它声明 `until`、
  `objectType` 与 `objectId`，半个对象过滤回 400，经生成物自己的台账与内部执行 id 解析对象，台账答不出时
  回落到行末句子里那个带类型的键，并在分页之前施加对象过滤。内部执行 id 不进冻结的行形状，也不进哈希载荷。

- **重复的工具调用按这次写产出了什么作答。** 幂等重发过去只回先前那次写的「只有 id」摘要；现在回那次写
  的 after-snapshot 里捕获的载荷，调用方因此拿得到工具返回的字段。快照列之前写下的行、或快照读不回来的行，
  仍只回 id。


## [0.1.20] - 2026-11-21

**English**

### Added

- **The typed object key's spelling now has one definition and a cross-repository check.**
  `conformance/typed-object-key.json` states the exact spelling the fallback object filter matches
  (` · object <kind> #<id>` — end-anchored, kind trimmed and compared literally, business key 1–18
  ASCII digits with leading zeros significant) together with the pairs and row samples the runtime
  answers to. A core unit test asserts the matcher against that file instead of restating the values,
  and `scripts/check-object-key-contract.mjs` compares the host writer's kind constant and the host
  console's reader against it — the two parties that live in another repository and could drift
  silently. The check is report-only by default and takes `--host` / `KEELBASE_HOST_REPO` (it skips,
  saying so, when there is no sibling checkout); `--strict` turns a divergence into an exit 1, and
  `--definition-only` checks the file without a host. `release-gate.sh` runs the definition check by
  default and the host comparison plus its self-test behind `HOST_ENV=1`, with `--require` making a
  missing host checkout a failure there; CI runs the definition-only check.

- **A published jar now says which contract it was built against.** Every jar carries
  `KeelBase-Contract-Version` in `META-INF/MANIFEST.MF`, written at build time by `maven-jar-plugin`
  from a property the release workflow fills from the contract pin. `keelbase4j-core:0.1.19` on
  Central did not: a consumer could not tell from the downloaded bytes which contract version the
  artifact installed, and the only evidence lived in this repository. The pin is not restated in a
  new place — `scripts/check-pin-lag.sh` gained a print mode that reads it out of
  `.github/workflows/release.yml`, and both the release job and the release rehearsal pass that value
  in. A build that does not pass the property writes no entry, rather than an empty claim.
- **A stranded write hold can be released, and the act is a row on the chain (AW-16).**
  `POST /ai/tool-effects/claims/{id}/release` closes a hold that outlived its lease as
  `closed_unknown` and appends a `claim_release` row carrying the operator's note and evidence
  reference — the additive `audit-payload` v4 action published by contract `v1.21.0`. The row has no
  `outcome`: the conclusion stays unknown, and the claim's key stays occupied, so the same call is
  refused rather than silently retried. A hold still inside its lease, a settled one, and one already
  closed are each refused with the reason named; only an identity holding `update` on the ledger may
  release, and only for holds inside its row range — an owner-scoped grant cannot close another
  user's hold. An operator release has no conversation, so it is read in `/audit/logs` rather than in
  a conversation's timeline; the takeover below has one and appears in both. No schema change — the
  status is a string column, and the new value rides it.
- **The automatic takeover of a stranded hold leaves one `claim_release` row, and the timeline shows
  it.** When `WriteClaimService`'s lease door takes over a hold whose outcome nobody knows, it now
  appends exactly one row — action `claim_release`, no `outcome`, with the hold id, its tool, both
  owners and the reason in `detail`. The append is best effort: the audit service is resolved lazily,
  and a failed append is logged without blocking the takeover, because the key has already moved.
  The conversation timeline maps the row to the frozen `notice` step — one English line and one
  Chinese line in `content`, the specifics in `detail` — and both `/trace` and `/audit/logs` return
  it.
- **The chain tail is readable, comparable, and printable as an unsigned anchor payload.**
  `ChainAnchorService` reads the AI chain's chained tail (`rows` / `lastId` / `lastHash`;
  `operationAudit` is `null`, because that table is not a chain) and answers whether a tail read
  elsewhere is still present — `ok`, `grew`, `tail-missing`, `last-row-changed`, `tail-replaced` —
  without touching the chain's internal integrity, which stays `/audit/verify`'s job.
  `-Dkeelbase.anchor.command=payload` prints the contract's record **without** its `sm2` segment, for
  a deployer to sign and publish outside this runtime, and the digest is taken over the same bytes as
  the contract's own sample. No route and no new dependency: signing and verification stay outside by
  decision, and `packageHasExternalAnchor` stays `false`.

### Changed

- **The bilingual-comments gate now reads line and block comments, not only javadoc.** A Chinese `//`
  line followed by an English one could sit in the tree while the gate stayed silent. The check now
  classifies each line rather than a paragraph, excludes indented code samples, tables, block tags,
  inline code and quoted material from both sides, and its self-test covers the two known misreadings.
  The wider scan found eight blocks with English after Chinese; all eight were reordered with comment
  lines only. `--strict` was already wired into CI and `release-gate.sh`.
- **The object filter has a second road: the typed key at the end of a row's own sentence.** A connect
  test, a probe, any action that is not a tool call writes no ledger row, so the ledger answers "no
  match" for the object it dialled — and until now `GET /audit/logs?objectType=…&objectId=…` could not
  find that row at all. When the ledger selects nothing, the read face now matches the pair against a
  suffix of `detail` (` · object MCP connection #12`), word for word, with the period the caller gave
  as the bound. The ledger still decides whenever it answers, the word is compared literally so another
  kind matches nothing, and the suffix scan is a literal `LIKE` (`!` escapes `%` and `_`). The word in
  that key is a readable kind word, never a table name — this text reaches a console's export, where an
  internal name refuses the whole file.

### Fixed

- **A database failure during an anchor reading is reported, not fatal.** `ChainAnchorCommand` caught
  only usage and file errors, so a `DataAccessException` escaped `run()` and the application failed to
  start even with `exit=false` — the opposite of what the class promises. It now reports the failure
  and answers the CLI's environment code (2), and the application keeps running.
- **A known anchor record is checked for the shape the contract fixes before it is compared.**
  `rows` and `lastId` must be whole numbers with `rows >= 1` and `lastId >= 1`, and `lastHash` must be
  64 lowercase hex characters; a damaged or hand-edited record is now refused with exit 2 instead of
  being compared and possibly answered `grew` or `ok`. Shape only — whether the record was signed is
  not a question this command answers.
- **The anchor payload is described as what it is: the signable subset, not "the record without
  `sm2`".** An `audit-chain-anchor` also requires `publishedAt`, which the payload does not carry and
  which is added at publication beside `sm2`. `docs/wire-object-endpoints.md`,
  `docs/deployment-first-token.md`, the READMEs and the CLI's own note now say so, and state that the
  unsigned-payload warning travels out of band (stderr and docs) because the schema forbids extra
  keys in the payload.
- **The runtime is the stated authority for the typed key's grammar, and the console's divergence from
  it is now measured.** The host console used to accept a key followed by trailing whitespace, read
  `#007` as `#7`, and drop a 17–18 digit key (`Number.isSafeInteger`). Those cases are now row samples
  in `conformance/typed-object-key.json` and are reported, case by case, by the cross-repo check; the
  console-side fix (end-anchored, digits kept as written past `Number`'s safe range) belongs to the
  host repository and is not part of this change. `docs/wire-object-endpoints.md` now states the
  grammar and names this runtime as its authority, beside the two roads of the object filter.
- **The object filter's second road is scoped like the answer.** When the ledger answered for the
  pair, the read face never considered the sentence road — even when the ledger's rows were outside
  the caller, period or outcome the request named. A write under another caller, after `until`, or
  with the other `isError` value therefore hid a row that named the object inside the request's own
  scope. The ledger is now asked with the same caller, period and outcome the answer is scoped to;
  only when it answers nothing there does the sentence road run. The ledger still wins whenever it
  answers inside that scope.

- **Releasing a stranded write hold is one transaction with its row, and reaches only the caller's own
  holds.** `POST /ai/tool-effects/claims/{id}/release` used to close the hold and then append
  `claim_release` in a second transaction: a failed append answered 500 with the hold already
  `closed_unknown`, no row on the chain, and every retry `already_closed` — the act was unrecorded and
  impossible to record afterwards. The close and the append now commit together, so a failed append
  rolls the close back, the hold stays `claimed`, and the retry is the repair. The release also judges
  the row rather than only the action: a tier-B `ToolEffect:update` grant scoped to its owner closes
  only that owner's holds (a hold carries no organization or department, so a range naming one tightens
  to ownership), while an administrator still closes any. At the lease boundary the refusal is now
  `not_stale`, the condition that actually refused it, instead of `not_claimable`; both staleness
  checks ask "strictly past the lease", the same boundary the conditional updates ask in SQL.

### Known limitations

- **`audit-chain-anchor` (contract v1.22.0) is not signed or verified here.** This runtime reads the
  chain tail, compares it against a tail read elsewhere, and can print the record without its `sm2`
  segment — but nothing here signs, verifies or publishes an anchor: no route, no signing key, and no
  SM2/SM3 on JDK 17 or 25. The operation audit log is not a hash chain (no `hash`/`prevHash`
  columns), so the record's `operationAudit` half is always `null`. Signing, publishing and key
  custody are the deployer's. See the README's "Contract coverage" section.

**中文**

### 新增

- **带类型对象键的拼写现在只有一份定义，并有一道跨仓检查。**
  `conformance/typed-object-key.json` 写明回落对象过滤所匹配的**精确**拼写
  （` · object <kind> #<id>` —— 锚在句末、种类词 trim 后逐字比较、业务主键 1–18 位 ASCII 数字且前导零
  有意义），以及运行时要作答的那些配对与行样例。core 的单元测试拿这个文件里的值断言匹配器，而不是在测试
  里再写一遍；`scripts/check-object-key-contract.mjs` 拿宿主写入方的种类常量与宿主控制台的读取器与它比对
  —— 那两方住在另一个仓，本来可以**静默**漂开。该检查默认只报告，用 `--host` / `KEELBASE_HOST_REPO`
  指定宿主检出（没有兄弟仓检出的环境会**跳过并说明**）；`--strict` 才让分叉变成退出码 1，
  `--definition-only` 让检查不依赖宿主。`release-gate.sh` 默认跑定义检查，`HOST_ENV=1` 时再跑宿主比对、
  自检，并以 `--require` 让宿主检出缺席变成失败；CI 跑只查定义的检查。

- **已发布的 jar 现在自述它按哪一版契约构建。** 每个 jar 的 `META-INF/MANIFEST.MF` 都带
  `KeelBase-Contract-Version`，由 `maven-jar-plugin` 在构建期写入，值来自发布工作流按契约 pin 填好的
  属性。Central 上的 `keelbase4j-core:0.1.19` 并不带它：消费者无法从下载到的字节得知这份产物装的是哪
  一版契约，唯一的证据只在本仓里。pin 没有在新增的一处地方被重述——`scripts/check-pin-lag.sh` 新增了
  打印模式，从 `.github/workflows/release.yml` 里读出它，发布 job 与发布彩排都传入这个值。没传该属性的
  构建不写这一条，而不是留一条空口声称。
- **滞留的写占位可以被释放，而这个动作是链上的一行（AW-16）。** `POST /ai/tool-effects/claims/{id}/release`
  把一份越过租约的占位关闭为 `closed_unknown`，并追加一行 `claim_release`，带着运维的说明与证据引用 ——
  即契约 `v1.21.0` 发布的加性 `audit-payload` v4 动作。这一行**没有 `outcome`**：结论仍然未知，且占位的
  键仍被占住，故同一次调用会被拒绝、而不是被静默重试。仍在租约内、已落定、以及此前已关闭的占位都会被拒，
  并报出原因；只有在这本账上持有 `update` 的身份可以释放，且只关得了落在其**行范围**内的占位 —— 按主人
  收窄的授予关不掉别人的占位。运维释放没有会话，故它只在 `/audit/logs` 里读到，不进某段对话的时间线；
  下面那条接管有会话，两个面都看得到。**无 schema 变更** —— 状态是字符串列，新取值直接通过它承载。
- **滞留占位的自动接管恰留一行 `claim_release`，会话时间线也看得到。** `WriteClaimService` 的租约门
  接管一份没人知道结论的占位时，现在恰好追加一行 —— action 为 `claim_release`、不写 `outcome`，
  `detail` 带着占位 id、所属工具、两任主人与原因。追加是尽力而为：审计经惰性取用，写失败只记日志、
  不阻断接管，因为键已经换了主人。会话时间线把这一行映成冻结的 `notice` 步 —— `content` 一句英文、
  一句中文，具体信息仍在 `detail` —— `/trace` 与 `/audit/logs` 两个读面都读得到。
- **链尾可读、可对照，并可打印成未签名的锚载荷。** `ChainAnchorService` 读 AI 链的已入链链尾（`rows` /
  `lastId` / `lastHash`；`operationAudit` 为 `null`，因为那张表不是链），并回答一份从别处读来的链尾是否还在
  —— `ok`、`grew`、`tail-missing`、`last-row-changed`、`tail-replaced` —— 不碰链的内部连续性，那仍然归
  `/audit/verify`。`-Dkeelbase.anchor.command=payload` 打印契约记录、但**不带 `sm2` 段**，供部署方在本运行时
  之外签名并发布；摘要取的是与契约样例相同的字节。无路由、无新依赖：按裁定签名与验签都留在本运行时之外，
  `packageHasExternalAnchor` 保持 `false`。

### 变更

- **双语注释门禁现在也读行注释与块注释，不再只读 javadoc。** 中文 `//` 行后面跟英文行此前可以留在树里而
  门禁一言不发。检查现在按**行**判类（不是按段落），并把缩进的代码样例、表格、块标签、内联代码与引文两边
  都不算；自检覆盖了两种已知误判。更宽的扫描查出八处「中文在前、英文在后」，八处都只调了注释行序 ——
  `--strict` 本已接在 CI 与 `release-gate.sh` 上。
- **对象筛选多了第二条路：行末那句自带里那个带类型的键。** 一次连通测试、一次探测、任何**不是工具调用**的动作
  都不写台账行，故台账对它拨的那条对象只答「无匹配」—— 在此之前，`GET /audit/logs?objectType=…&objectId=…`
  **根本找不到**这一行。台账一条都没选出来时，读面改为把这一对与 `detail` 的后缀
  （` · object MCP connection #12`）**逐字**对上，并以调用方给的区间为界。台账答得出来时仍由台账决定；词逐字
  比较，故另一种对象什么都不命中；后缀扫描是**字面** `LIKE`（`!` 转义 `%` 与 `_`）。键上的词是**可读的种类
  词**、绝不是表名 —— 这段文字会进控制台的导出，那里出现内部名会让整份文件被拒。

### 修复

- **读锚时读不了库，会被如实报出，而不是把应用打下去。** `ChainAnchorCommand` 过去只捕用法错误与文件
  错误，于是 `DataAccessException` 会从 `run()` 逃出、即使 `exit=false` 应用也会启动失败 —— 与类注释的
  承诺相反。现在它会报出这次失败并答 CLI 的环境退出码（2），应用照常运行。
- **已知锚记录在参与对照之前，先按契约固定的形状校验。** `rows` 与 `lastId` 必须是整数且 `rows >= 1`、
  `lastId >= 1`，`lastHash` 必须是 64 位小写十六进制；被损坏或手改过的记录现在以退出码 2 拒绝，而不是被拿去
  对照、甚至答出 `grew` 或 `ok`。这里只查形状 —— 记录有没有被签名，不是本命令回答的问题。
- **锚载荷按它实际是什么来写：可签名子集，而不是「不带 `sm2` 的记录」。** 一条 `audit-chain-anchor` 还要求
  `publishedAt`，载荷里没有它，它和 `sm2` 一样在发布时补上。`docs/wire-object-endpoints.md`、
  `docs/deployment-first-token.md`、两份 README 与 CLI 自己的提示都改成了这个说法，并写明「未签名载荷」的
  告诫**带外**传递（stderr 与文档），因为 schema 不许多余键进载荷。
- **运行时被写明为带类型键文法的权威，而控制台与它的分叉现在可被量出来。** 宿主控制台过去容忍键后的尾随
  空白、把 `#007` 读成 `#7`、并且丢掉 17–18 位主键（`Number.isSafeInteger`）。这三种情形现在都是
  `conformance/typed-object-key.json` 里的行样例，并由跨仓检查**逐条**报出；控制台一侧的修法
  （句末严格收尾、超出 `Number` 安全范围的主键按写下的字符串保留）属于宿主仓，不在本次改动内。
  `docs/wire-object-endpoints.md` 现在写明这套文法、点名本运行时是它的权威，并与对象过滤的两条路写在一起。
- **对象筛选的第二条路与答案同范围。** 台账对这一对答得出东西时，读面从不再看句末路 —— 哪怕台账那些行
  落在所问的调用方、区间或结果之外。于是别的调用方名下的写、`until` 之后的写、或另一个 `isError` 取值的
  写，会挡住本次请求范围内点名对象的那一行。台账现在按与答案相同的调用方、区间和结果先作答；只有它在这个
  范围内什么都没答时，句末路才跑。台账只要在该范围内答得出来，仍由它决定。

- **释放滞留的写占位现在与它那一行同处一个事务，且只够得到调用方行范围内的占位。**
  `POST /ai/tool-effects/claims/{id}/release` 此前先关闭占位、再在另一个事务里追加 `claim_release`：
  追加失败时答复 500，而占位已是 `closed_unknown`、链上没有任何行，之后每次重试都是 `already_closed`
  —— 这个动作既没有留痕、也无法事后补记。现在关闭与追加一起提交，故追加失败会把关闭一并回滚、占位仍是
  `claimed`，重试即修复。释放也不再只看动作、而要看行：档 B 中按主人收窄的 `ToolEffect:update` 授予
  只关得了本人的占位（占位不携带组织或部门事实，故点名组织的档位收紧到归属判定），而管理员仍能关闭任意
  一份。租约边界处的拒绝改为 `not_stale` —— 那才是真正拒绝它的条件 —— 而不是 `not_claimable`；两处
  陈旧性判断都改为「严格越过租约」，与条件更新在 SQL 里问的边界一致。

### 已知限制

- **`audit-chain-anchor`（契约 v1.22.0）在这里既不签名也不验签。** 本运行时读链尾、把它与一份从别处读来的
  链尾对照，并能打印不带 `sm2` 段的记录 —— 但这里**不签名、不验签、也不发布**锚：没有路由、没有签名密钥，
  JDK 17 与 25 上也都没有 SM2/SM3。操作审计日志不是哈希链（无 `hash`/`prevHash` 列），故记录的
  `operationAudit` 一半永远是 `null`。签名、发布与密钥托管都是部署方的事。见 README 的「契约覆盖」一节。

## [0.1.19] - 2026-11-15

**English**

### Fixed

- **Object search keeps the approval row that let a write through.** `GET /audit/logs?objectType=…&objectId=…`
  selected rows by execution id, and the `tool_confirmation approved` row carried none: the write was
  found and the second person who approved it was not, so the six-question read could not name the
  approver. An approval row (and a retry's attempt row) now carries the execution it authorized, and
  the object answer includes the decision beside the write. No contract field, route or action was
  added — `executionId` is the optional v6 correlation key and simply gains these rows. **Rows written
  before this change keep a null id on their approval row and stay unlinkable:** the link was never
  recorded, and rebuilding it from tool name, conversation and timestamps is the guess
  `V14__execution_link` exists to refuse. A blocked, pending or declined proposal still has no
  execution and is not part of the object answer — it is a mention of the object, not a write to it.
- **The `0.1.18` entry's claim about older runtimes is corrected.** It said an older runtime answers
  the same query alike; it does not. Spring ignores unknown query parameters rather than refusing
  them, so a runtime without the object filter answers the wider list. The correction sits in the
  `0.1.18` section itself.

**中文**

### 修复

- **对象检索保留放行那次写的那条批准行。** `GET /audit/logs?objectType=…&objectId=…` 按执行 id 选行，而
  `tool_confirmation approved` 那一行不带执行 id：写找得到、批准它的第二个人找不到，六问读面因此点不出
  批准人。批准行（以及重试的那条尝试行）现在带着它所授权的那次执行，对象答案把裁决放在写旁边。**没有新增
  契约字段、路由或动作** —— `executionId` 是 v6 那个可选关联键，只是多了这几行。**本次改动之前写下的行，
  批准行上仍是 null、仍然接不回来：** 那条关联从未被记录过，而用工具名、会话与时间戳去重建它，正是
  `V14__execution_link` 立在那里要拒绝的**猜**。被拦截、待决与否决的提议仍然没有执行，故仍不在对象答案里
  —— 它们是对这条对象的**提及**，不是对它的**写**。
- **`0.1.18` 条目里关于旧运行时的那句陈述已更正。** 原文说旧运行时对同一条查询答得一样；并非如此。
  Spring 对不认识的查询参数是**忽略**、不是拒绝，故没有对象过滤的运行时答的是**更宽**的那份列表。
  更正落在 `0.1.18` 一节本身。

## [0.1.18] - 2026-11-13

**English**

### Added

- **The audit read face takes the range's end and a business object.** `GET /audit/logs` accepted a
  start and no end, and had no object filter, so an auditor's question — "everything that happened to
  customer #9005 last week" — could only be answered by scanning a bounded window on the console side.
  It now takes `until` (a closed upper bound on the row's own time) and `objectType` + `objectId`: the
  effects carrying that pair give their execution ids, and the rows of exactly those executions are
  the answer, applied before paging. Half an object filter is a **400** rather than a silently wider
  read; an object nothing touched is a no-match rather than the whole chain; a deployment with no
  effect ledger answers **503** rather than an empty page that would read as "nothing happened". No
  contract field was added — the endpoint's parameters are not part of the frozen row schema. The host
  console now sends all three alongside `since`. **An older runtime does not answer the same query
  alike:** 0.1.17 has no such parameters, Spring ignores unknown query parameters rather than refusing
  them, and the console can only narrow the rows it already holds — so an older runtime answers the
  wider list. This entry said the opposite; the correction is part of the object-search fix below.

### Changed

- **The contract pin is `v1.22.0`, and the vendored snapshot follows it.** v1.21.0 added the additive
  `audit-payload` v4 whose `action` enum carries `claim_release`, the row an operator leaves when
  releasing a write hold whose outcome stayed unknown; v1.22.0 adds the `audit-chain-anchor` v1 wire
  object — a periodic, SM2-signed commitment to the two audit chains' tails (`rows` / `lastId` /
  `lastHash` at `observedAt`), so a tail deletion that leaves no evidence-package digest behind is
  visible beside the package anchor. This repository vendors the schema; producing or verifying such
  an anchor is not yet part of the runtime. Snapshots are exported from the tags themselves, so the
  parked membership change is not carried. The `audit-payload` v3 schema was published by `v1.20.0`
  and the v4 schema by `v1.21.0`; both are in the vendored corpus.

**中文**

### 新增

- **审计读面收下区间的终点与业务对象。** `GET /audit/logs` 只收起点、没有终点，也没有对象过滤，于是审计员
  那个问题 —— 「客户 #9005 上周发生过什么」—— 只能在控制台一侧扫一段有界窗口才答得出。它现在收 `until`
  （行自己时间上的闭合上界）与 `objectType` + `objectId`：带该对的副作用给出它们的执行 id，**恰好**那些
  执行的行就是答案，且在分页之前施加。半个对象过滤是 **400**、不是悄悄放宽的读；没有东西碰过的对象是
  「无匹配」、不是整条链；没有副作用台账的部署答 **503**、不是一个会被读成「什么都没发生」的空页。**没有
  新增契约字段** —— 端点的参数不属于冻结的行 schema。宿主控制台现在把三个参数与 `since` 一并发送。**旧运行时
  答同一条查询答得不一样：** 0.1.17 没有这些形参，Spring 对不认识的查询参数是**忽略**、不是拒绝，而控制台只能
  收窄它**已经拿到**的那些行 —— 故旧运行时答的是**更宽**的那份列表。本条原先写的是相反的结论；更正随下面那条
  对象检索修复一并落下。

### 变更

- **契约 pin 是 `v1.22.0`，vendored 快照跟随。** v1.21.0 加上加性的 `audit-payload` v4 —— 它的
  `action` 枚举带上 `claim_release`，即运维释放一份结局始终未知的写占位时留下的行类型；v1.22.0 新增
  `audit-chain-anchor` v1 wire 对象 —— 对两条审计链尾的定期 SM2 签名承诺（`observedAt` 时的 `rows` /
  `lastId` / `lastHash`），于是不留下任何证据包 digest 的尾部删除也能与包锚并列可见。本仓 vendor 该
  schema；产出或校验这类锚尚未进入运行时。快照取自 tag 本身，故被压住的成员性改动不在其中。
  `audit-payload` v3 由 `v1.20.0` 发布、v4 由 `v1.21.0` 发布，两者都在 vendored 语料里。

## [0.1.17] - 2026-11-06

**English**

### Fixed

- **A revocation that fails is recorded, on the effect and on the chain.** `SideEffectService.revoke`
  wrote its audit line only after the compensation succeeded, so a compensator that threw rolled the
  whole transaction back and the attempt vanished: the effect stayed `executed`, the chain gained
  nothing, and "tried and failed" read exactly like "never tried". A failed local compensation now
  leaves `revoke_status = revoke_failed` — written by a `REQUIRES_NEW` recorder while the failed
  transaction is abandoned — and its own audit row (`effect_revoke` + `failed`) under the vendored
  `ai-audit-log-outcome` v3, which is additive: a success still reads `revoked`. Refusals before the
  attempt (unknown effect, not yours, not revocable) stay unmarked, so nobody can stamp a failure onto
  somebody else's row. The effect list and the trace project the value, a failed attempt stays
  retryable, and generated applications get the same two endings from the generator, whose output was
  regenerated rather than hand-edited.

### Added

- **A blocked call records which record it meant to touch.** A call the gate refuses on risk level
  writes an audit row and nothing else — no ledger row, no confirmation record — so its arguments were
  the one thing that never reached storage, and a reader asking "which business object was that about"
  could only be told "not recorded". The block branch now appends ` · intended object #<key>` to the
  row's sentence, on the existing `detail` column: no new column, no new action, no new field on the
  wire. The key is read **narrowly** — the value under `id`, else the value under the single name ending
  in `Id` (`delete_project(projectId)`), else the single numeric value, and nothing when two candidates
  tie, because a key read out of an ambiguous map would be printed as a fact and point at the wrong
  record. The suffix is read back mechanically by a host console's six-question projection, so its
  spelling is part of the line's contract; the comment at the append site says so. Nothing else about a
  blocked call changes: the row is still `is_error`, the outcome is still `blocked`, and the gate still
  refuses before the policy is consulted.

### Changed

- **The contract pin is `v1.20.0`, and the vendored snapshot follows it.** v1.18.0 published the
  membership-report populations (`tableIds`, `verifiedIds`, `unverifiedIds`, `unaccounted`) and an
  optional `ordering` block on `api-response` v2; v1.19.0 added the additive `ai-audit-log-outcome` v3
  the failed-revoke row needs; v1.20.0 adds the additive `audit-payload` v3 whose `action` enum
  carries `audit_review`, the row a human review receipt uses. Snapshots are exported from the tags
  themselves, so the parked membership change is not carried.
- **The conformance set mirrors two more coverage gaps from the main repository.** AW-17's
  `target-status-unavailable` and AW-12's record-review gaps are in `conformance/coverage-gaps.json`,
  and the closed fact set plus `CoverageService` carry the facts they read:
  `externalWriteTargetWithoutStatusQuery` behind the deployment flag
  `keelbase.coverage.external-write-target-without-status-query` (default false — this runtime does not
  claim the gap for a target it cannot see), and "this runtime writes no review receipts, so every row
  it wrote is unreviewed". The `audit-payload` v3 schema those review rows are described by is
  vendored with this pin: `v1.20.0` publishes it, so the snapshot carries it like every other
  published schema.

### Docs

- The `0.1.16` entry states `0.1.16`, not `0.1.16-SNAPSHOT`.

**中文**

### 修复

- **失败的撤销现在被记下来 —— 记在 effect 上，也记在链上。** `SideEffectService.revoke` 过去只在补偿成功
  之后才写审计行，故补偿器一抛异常整笔事务回滚、尝试消失：effect 仍是 `executed`，链上什么也不多，
  「试过但失败」读起来与「从未尝试」一模一样。失败的本地补偿现在留下 `revoke_status = revoke_failed`
  —— 由 `REQUIRES_NEW` 的记录器在失败事务被放弃的同时写下 —— 以及它自己的一行审计
  （`effect_revoke` + `failed`），后者依据 vendored 的 `ai-audit-log-outcome` v3；那是加性的：成功仍读
  `revoked`。尝试之前的拒绝（effect 不存在、不是你的、不可撤销）不标记，故谁也不能往别人的行上盖失败。
  清单与轨迹投影这个取值，失败的尝试仍可重试；生成的应用由生成器得到同样的两种结局，生成物重出、未手改。

### 新增

- **被拦下的调用记下它本来要动哪条记录。** 闸门按风险级拒掉的调用只写一行审计、别的什么都没有 ——
  没有台账行、没有确认记录 —— 于是它的实参成了唯一从未落盘的东西，读者问「这次是冲着哪个业务对象去的」
  只能得到「未记录」。阻断分支现在把 ` · intended object #<key>` 追加到那一行的话尾，落在既有的
  `detail` 列上：没有新列、没有新动作、wire 上没有新字段。键读得**窄** —— 先取 `id` 下的值，否则取
  唯一那个以 `Id` 结尾的键（`delete_project(projectId)`），否则取唯一那个数值；两个候选并列时什么都
  不写，因为从含糊的 map 里读出来的键会被当成事实印出来，指向错的记录。这个后缀会被宿主控制台的六问
  投影**机械地**读回，故它的拼写是这一行契约的一部分；追加处的那段注释写明了这一点。被拦下的调用其余
  一律不变：这一行仍是 `is_error`、结局仍是 `blocked`，闸仍在读策略之前就拒掉。

### 变更

- **契约 pin 是 `v1.20.0`，vendored 快照跟随。** v1.18.0 公布了成员性报表的人口
  （`tableIds`、`verifiedIds`、`unverifiedIds`、`unaccounted`）以及 `api-response` v2 上可选的
  `ordering` 块；v1.19.0 加上失败撤销行所需的加性 `ai-audit-log-outcome` v3；v1.20.0 加上加性的
  `audit-payload` v3 —— 它的 `action` 枚举带上 `audit_review`，即人类复核回执所用的行类型。快照取自
  tag 本身，故被压住的成员性改动不在其中。
- **一致性集合再镜像主仓的两条覆盖缺口。** AW-17 的 `target-status-unavailable` 与 AW-12 的记录复核缺口进了
  `conformance/coverage-gaps.json`，闭集与 `CoverageService` 带上它们读取的事实：
  `externalWriteTargetWithoutStatusQuery` 由部署开关
  `keelbase.coverage.external-write-target-without-status-query` 提供（默认 false —— 运行时不为看不见的
  目标认领缺口），以及「本运行时不写复核回执，故它写下的每一行都未复核」。复核行所依据的
  `audit-payload` v3 schema **随本次 pin 进入** vendored 语料：`v1.20.0` 发布了它，故快照与其它已发布
  schema 一样带上它。

### 文档

- `0.1.16` 条目改记 `0.1.16`，不再是 `0.1.16-SNAPSHOT`。

## [0.1.16] - 2026-11-01

**English**

### Fixed

- **A write that names a text id is recorded, instead of ending as an unrecorded failure.** The effect
  ledger stored `result_id` as `BIGINT` and read an id out of a tool's result only when it was a
  `Number`, so a tool whose object is keyed by a UUID — a Flowable process instance, for one — had its
  call executed and then reported as `no result id`: the row was gone from the business table, no
  effect row existed, the write claim stayed taken, and `GET /ai/tool-effects` showed nothing. The
  column now holds text (`V18__effect_result_id_text`, all three dialects), and the engine accepts a
  number or a text id. The wire is unchanged for what already existed: an id that is the canonical
  decimal form of a `long` is still emitted as a number (`ResultIds#wire`), so no stored effect and no
  existing payload changes shape.

### Changed

- **`POST /ai/chat` carries `targetId` as text.** It was a `Long`, which refused a Flowable UUID at
  deserialization — before any route could read it. A JSON number still binds and reaches routes as a
  number, exactly as before; a non-numeric id reaches them as the text it is. `customerId` still binds
  as an alias. **Source-compatible for HTTP callers, not for Java callers**: `ChatRequest.targetId()`
  now returns `String`, `SideEffect.getResultId()` now returns `String`, and the `SideEffectService.record`
  overloads take a `String` result id.
- **The version is `0.1.16`.** All eight poms finish at `0.1.16`; the published set is unchanged.

**中文**

### 修复

- **点名文本 id 的写会被记下，而不是收成一条记不下来的失败。** 副作用账本把 `result_id` 存成 `BIGINT`，
  并且只在工具结果的 id 是 `Number` 时才读它，于是对象以 UUID 为键的工具（Flowable 流程实例就是一例）其调用
  被执行了、随后被报成 `no result id`：业务表里的那行已经不在了，却没有副作用行、写认领一直占着、
  `GET /ai/tool-effects` 什么也看不到。这一列现在收文本（`V18__effect_result_id_text`，三个方言），
  而引擎接受数字或文本 id。wire 对既有的东西不变：某个 `long` 的规范十进制写法的 id 仍写成数字
  （`ResultIds#wire`），故没有一条存下的 effect、也没有一个既有载荷改变形状。

### 变更

- **`POST /ai/chat` 的 `targetId` 以文本携带。** 它曾是 `Long`，会在反序列化阶段拒掉 Flowable 的 UUID ——
  在任何路由读到它之前。JSON 数字照样绑得上、并以数字到达路由，与从前完全一样；非数字的 id 以它本来的文本到达。
  `customerId` 作为别名照样绑。**对 HTTP 调用方兼容，对 Java 调用方不是**：`ChatRequest.targetId()` 现在返回
  `String`，`SideEffect.getResultId()` 现在返回 `String`，而 `SideEffectService.record` 的各重载收 `String`
  结果 id。
- **版本为 `0.1.16`。** 八个 pom 最终落到 `0.1.16`；发布集合不变。

## [0.1.15] - 2026-10-29

**English**

### Added

- **A conversation can be named, and the list says how long it is.** Conversations in this runtime are
  derived from their messages, so a name had nowhere to live; `conversation-data` v2 has carried an optional
  `title` since the contract was written. `V17__conversation_titles` adds one row per named conversation, so
  "no name" has exactly one representation (no row), and `PUT /ai/conversations/{id}/title` names it — owner
  only, by the same rule the trace uses; a blank title clears the name, and one over 200 characters is refused
  rather than truncated, because a silently shortened name would look like the one the user typed. The list
  and the trace now carry `title` and `messageCount`; the count is the whole transcript's, because the list
  carries only the newest two turns and `messages.length` would say "2" for every conversation past its first
  exchange.

- **The chain verification answer says how many rows the table has.** `GET /audit/verify` now carries
  `tableRows` beside `checked` — the table's whole row count, not only the rows the walk verified. The two
  differ wherever a row exists without a hash, and a rate quoted over `checked` alone hides its own
  denominator. `audit-chain-verification` v2 is what asks for the field, and this release moves the contract
  pin to `v1.16.0` to carry it.

### Changed

- **The version is `0.1.15`.** All eight poms finish at `0.1.15`; the published set is unchanged: the parent
  pom, `keelbase4j-protocol`, `keelbase4j-core` and `keelbase4j-springai`.

**中文**

### 新增

- **会话可以起名，列表也会说出它有多长。** 本运行时的会话由消息推出来，名字没有地方可放；`conversation-data`
  v2 从写下契约起就带着可选的 `title`。`V17__conversation_titles` 一条命名会话一行，故「没有名字」只有一种
  表示（没有这一行）；`PUT /ai/conversations/{id}/title` 给它起名 —— 仅属主，与追踪同一条规则；空白标题
  清除名字，超过 200 字**拒绝**而不是截断，因为被悄悄截短的名字看起来会与用户写下的那个一样。列表与追踪
  现在都带 `title` 与 `messageCount`；条数是**整段**对话记录的，因为列表只带最新两条回合，`messages.length`
  会对每一条超过一回合的会话都说「2」。

- **链校验的答案说出表里有多少行。** `GET /audit/verify` 现在在 `checked` 旁带上 `tableRows` —— 整张表的
  行数，不只是这次走校验过的那些行。只要有一行没有 hash，两者就会不同，而只看 `checked` 报出的验证率会把
  自己的分母藏起来。要求这个字段的是 `audit-chain-verification` v2，本次发版为此把契约 pin 抬到 `v1.16.0`。

### 变更

- **版本为 `0.1.15`。** 八个 pom 最终落到 `0.1.15`；发布集合不变：父 pom、`keelbase4j-protocol`、
  `keelbase4j-core` 与 `keelbase4j-springai`。

## [0.1.14] - 2026-10-28

**English**

### Added

- **The release gate exercises the signing-key upload instead of describing it.**
  `scripts/publish-signing-key.sh --self-test` drives a deliberately hanging fake `gpg` and prints, per
  scenario, the exit status, the elapsed time and the keyservers actually tried. The gate runs it, and
  separately checks that `release.yml` still calls the script rather than sending with a bare
  `gpg --send-keys`: a script nobody calls protects nothing, and a self-test nobody runs stops being true.

### Fixed

- **The signing-key upload fails in minutes, not after six hours.** The step ran two bare
  `gpg --send-keys` calls with no bound. On 2026-10-26 `keyserver.ubuntu.com` stopped answering mid-send,
  the job ran until GitHub's six-hour cap cancelled it, and Central received nothing; the same tag had to
  be published on a re-run. Each attempt now carries an outer `timeout`, is retried with backoff, and
  falls back to a second keyserver Central reads. The step is capped at ten minutes and the job at
  sixty. If every server fails *and* the key is retrievable nowhere, the step stops with the next step
  spelled out, rather than deploying signatures Central cannot verify. The self-test's time caps follow
  the timeout's kill grace (`KEYSERVER_KILL_AFTER`), so they mean the same thing on a host that cannot
  deliver SIGTERM into the child process.

- **The local-debug demo runs the bootable jar, not the javadoc one.** The release profile writes
  `-javadoc.jar` and `-sources.jar` beside the bootable jar, and their names sort first, so the demo
  handed `java -jar` a jar with no `Main-Class` and the gate went red on a tree whose code was fine.

### Changed

- **Release notes are checked against the tag's commits.** `CLAUDE.md` now requires comparing
  `git log --oneline <previous tag>..HEAD` with the tag body and that version's `CHANGELOG.md` entry
  before a `v*` tag is cut: `0.1.11` shipped the execution↔trace linking and its notes omitted it, and a
  published tag cannot be re-cut. The `0.1.11` post-release note now says the tag object `1b038a2`
  points at commit `ffea517`, so it no longer reads like a commit range.

- **The version is `0.1.14`.** All eight poms move from `0.1.13` to `0.1.14`; the published set is
  unchanged: the parent pom, `keelbase4j-protocol`, `keelbase4j-core` and `keelbase4j-springai`.

**中文**

### 新增

- **发布门禁实际跑一遍签名公钥上传，而不是只在文字里描述它。**
  `scripts/publish-signing-key.sh --self-test` 驱动一个故意挂起的假 `gpg`，逐场景打印退出码、耗时与真正
  试过的 keyserver。门禁会跑它，另外还会检查 `release.yml` 是否仍在调用这个脚本、而不是退回裸的
  `gpg --send-keys`：没人调用的脚本保护不了任何东西，没人跑的自检也会慢慢不再成立。

### 修复

- **签名公钥上传几分钟内失败，不再挂满六小时。** 那一步原先跑两条没有界的裸 `gpg --send-keys`。
  2026-10-26 `keyserver.ubuntu.com` 发到一半不再回应，作业一直跑到 GitHub 六小时上限被取消，Central 什么
  都没收到，同一 tag 只能重跑才发出去。现在每次尝试外面都套一层 `timeout`，带退避重试，失败就换一台
  Central 也认的 keyserver。该步骤封顶十分钟、整个作业封顶六十分钟。如果所有服务器都失败**且**这把钥匙
  哪台都查不到，这一步就停下并把下一步写清楚，而不是把一批 Central 验不了签名的构件发上去。自检的时间
  上限跟着 `timeout` 的击杀宽限（`KEYSERVER_KILL_AFTER`）走，于是在无法把 SIGTERM 投递进子进程的主机上，
  它们仍然说同一件事。

- **本地调试 demo 跑的是可执行 jar，不是 javadoc 包。** 发布档会在可执行 jar 旁边写出 `-javadoc.jar` 与
  `-sources.jar`，它们的名字排在前面，于是 demo 把一个没有 `Main-Class` 的包交给 `java -jar`，门禁在一棵
  代码没问题的树上判红。

### 变更

- **发布说明对照 tag 实际包含的提交。** `CLAUDE.md` 现在要求在打 `v*` tag 之前，把
  `git log --oneline <上一 tag>..HEAD` 与该版本 tag 正文、`CHANGELOG.md` 条目逐条比对：`0.1.11` 就带着
  execution↔trace 关联而说明里没有它，而已发布的 tag 重打不了。`0.1.11` 的发布后补记也改为「tag 对象
  `1b038a2` 指向提交 `ffea517`」，不再读起来像一个提交区间。

- **版本为 `0.1.14`。** 八个 pom 由 `0.1.13` 落到 `0.1.14`；发布集合不变：父 pom、`keelbase4j-protocol`、
  `keelbase4j-core` 与 `keelbase4j-springai`。

## [0.1.13] - 2026-10-26

**English**

### Added

- **A host can register tools after startup, and the registry remembers where each one came from.**
  `ToolRegistry.register(AiTool, Origin)` is public, idempotent and synchronized, and it keeps the one
  declaration rule: a governed write without a `resultType` is still refused. `Origin.DEPLOYMENT` is a
  Spring `AiTool` bean the deployment wrote; `Origin.HOST_ASSEMBLED` is a tool a host registers while it
  assembles a turn (an MCP server's tool, a SKILL's shell). `all()` still answers the engine, the policy
  store, the inventory and the confirmation views; the new `catalogue()` answers the two model faces, so
  a host-assembled tool cannot be offered to every agent as if it were the deployment's own. A
  host-assembled tool cannot shadow a deployment tool of the same name.

- **`GovernancePolicyStore.ensureDisabled(names)`.** It adds `{enabled:false}` for tools that have no
  override yet, through the same validation and history path under the same lock. `set` replaces the
  whole document and would race a policy console; this only adds the missing entries and never touches
  an override a person wrote. It is the gate a host-assembled external tool starts behind.

### Changed

- **`SpringAiToolCallPlanner` reads `catalogue()`.** A tool a host assembled for one agent is not
  plannable for every caller of `/ai/chat`.

- **`/keelbase/status` counts R2 and above as writes.** An external tool that declares no `resultType`
  is an action surface, not a read, so the reading no longer under-reports it.

- **The version is `0.1.13`.** All eight poms move from `0.1.12` to `0.1.13`; the published set remains
  the parent pom, `keelbase4j-protocol`, `keelbase4j-core` and `keelbase4j-springai`.

**中文**

### 新增

- **宿主可以在启动之后注册工具，注册表也记得每个工具来自哪里。** `ToolRegistry.register(AiTool, Origin)`
  公开、幂等、加锁，并保留唯一那条声明规则：受治理的写没有 `resultType` 仍然被拒。`Origin.DEPLOYMENT`
  是部署自己写的 Spring `AiTool` bean；`Origin.HOST_ASSEMBLED` 是宿主在装配一轮会话时注册的工具（某个
  MCP 服务的工具、某个 SKILL 的 shell）。`all()` 继续回答引擎、策略库、清单与确认视图；新增的
  `catalogue()` 回答两个模型面，于是宿主装配的工具不会被当成部署自己的目录发给每个 agent。宿主装配的
  工具不能顶替同名的部署工具。

- **`GovernancePolicyStore.ensureDisabled(names)`。** 它为还没有覆盖的工具补 `{enabled:false}`，走同一套
  校验与历史路径、同一把锁。`set` 会替换整份文档并与策略控制台撞车；这个方法只补缺失的条目，绝不改动
  人写下的覆盖。它正是宿主装配的外部工具一开始所在的那道闸。

### 变更

- **`SpringAiToolCallPlanner` 改读 `catalogue()`。** 宿主为某一个 agent 装配的工具，不是 `/ai/chat`
  每个调用方都能规划的东西。

- **`/keelbase/status` 把 R2 及以上计为写。** 不声明 `resultType` 的外部工具是动作面、不是只读，读数
  不再少报它。

- **版本为 `0.1.13`。** 八个 pom 由 `0.1.12` 落到 `0.1.13`；发布集合仍是父 pom、`keelbase4j-protocol`、
  `keelbase4j-core` 与 `keelbase4j-springai`。

## [0.1.12] - 2026-10-26

**English**

### Fixed

- **A row denial now names the subject and the action it refused.** `ruleDeniedGuidance` wrote the whole
  `explanation` only when the refusal claimed a deny basis, so a row denial — which deliberately claims
  none, because the frozen `permission-decision` defines none for it — dropped the subject and action the
  guard had already computed: the exception carried them, the wire did not. The guidance is now written
  whenever there is anything to explain, and a row denial emits `{"reason", "subject", "action"}` with
  `deniedBy` absent. That absence is the statement — no basis is claimed — and the shape stays inside
  `error-body.schema.json`, which types `explanation` as `["object", "string"]` with no inner schema.

**中文**

### 修复

- **行拒绝现在点名它拒了哪个主体、哪个动作。** `ruleDeniedGuidance` 只在拒绝**声称了依据**时才写整段
  `explanation`，于是行拒绝——它**刻意不声称**依据，因为冻结的 `permission-decision` 不为它定义——把守卫
  已经算出来的 subject 与 action 丢掉了：异常带着它们，线缆上没有。现在只要有可解释的东西就写，行拒绝交出
  `{"reason", "subject", "action"}` 而 `deniedBy` 缺席。那个缺席本身就是那句话——不声称依据——且形状仍在
  `error-body.schema.json` 之内：它把 `explanation` 定为 `["object", "string"]`、内部无 schema。

## [0.1.11] - 2026-10-23

**English**

### Added

- **`permissions.adminOnly` — a tool can declare that it serves administrators only.** The declaration
  is opt-in and defaults to `false`. A non-administrator calling such a tool is refused at the gate,
  before any confirmation exists, as the frozen `admin_only` check; the tool inventory reports
  `{"adminOnly": true}` for it and `null` for a tool that declares nothing, rather than inventing a
  permission the tool never declared.

### Changed

- **A confirmed write keeps its `authorization_basis`.** The executed row of a write that arrived
  through a confirmation used to carry no basis: only the ALLOW path recorded the gate's structured
  reasons, so an approved write left "why was this allowed" unanswered on the row that actually wrote.
  The execution tail now records the same snapshot, and the idempotent-reuse branch does too. The basis
  stays beside the hash chain, never inside its payload.

- **The version is `0.1.11`.** All eight poms move from `0.1.10` to `0.1.11`; the published set remains
  the parent pom, `keelbase4j-protocol`, `keelbase4j-core` and `keelbase4j-springai`.

### Post-release note

- **`0.1.11` also carries the execution↔trace linking, which this section had not said.** Commit
  `ffea517` — "feat(audit): pair each execution with the host trace id" — is inside the `v0.1.11` tag
  (the tag object `1b038a2` points at commit `ffea517`). Every governed attempt now writes one
  `execution_trace_links` row, keyed by the `executionId` the audit and effect rows already carry, in a
  separate best-effort transaction, and records the host's trace id or null when the host sets none.
  The tag's own message does not mention this either. The tag stays as published; this note only records
  what the artifact contains.

**中文**

### 新增

- **`permissions.adminOnly` —— 工具可以声明自己只服务管理员。** 该声明是选择加入的，默认 `false`。
  非管理员调用这类工具时，会在闸门、在任何确认行出现之前被拒，理由是冻结的 `admin_only` 检查项；
  工具清单对它报 `{"adminOnly": true}`，对什么都没声明的工具报 `null`，而不是凭空编一项它从未声明的权限。

### 变更

- **经确认路径的写保留 `authorization_basis`。** 经确认路径执行的那一次写，落下的结果行过去不带依据：
  只有 ALLOW 路径记录闸门的结构化理由，于是被批准的写让「凭什么放它」在真正写了东西的那一行上没有答案。
  执行尾段现在记下同一份快照，幂等复用分支也一样。依据仍存在哈希链旁边，从不进入链的载荷。

- **版本为 `0.1.11`。** 八个 pom 由 `0.1.10` 落到 `0.1.11`；发布集合仍是父 pom、`keelbase4j-protocol`、
  `keelbase4j-core` 与 `keelbase4j-springai`。

### 发布后补记

- **`0.1.11` 还带着 execution↔trace 关联，而本节此前没有写。** 提交 `ffea517`（`feat(audit)`：为每次
  执行记录宿主 trace 关联）就在 `v0.1.11` tag 之内（tag 对象 `1b038a2` 指向提交 `ffea517`）：每次受治理
  尝试现在写一行 `execution_trace_links`，键是审计行与副作用行已经携带的 `executionId`，走独立的事务尽力
  写，并记下宿主的 trace id、宿主没有时存 null。tag 自己的正文也没提这一条。tag 保持已发布状态不动；
  本补记只记录发布产物实际包含什么。

## [0.1.10] - 2026-10-21

**English**

### Added

- **`GET /keelbase/status` — the integration-health report.** Four dimensions, each with its own
  status and the reading behind it: registered tools (total, read/write, risk distribution, invalid
  declarations), the effective R3/R4 gate read from the same `GovernanceService.decide` call the
  execution engine makes, audit rows (count, last-24h count, latest time and id, chain verification),
  and a local delegation sign-then-verify probe kept separate from the inbound token. A dimension that
  cannot be measured reports `unknown` or `not_applicable` rather than green. Authenticated, and
  guarded by `read` on `IntegrationStatus`.

- **`GET /audit/coverage` — the host answers its own coverage statement.** The statement is assembled
  from the vendored gap registry and the rows in the requested window: it declares the registry
  revision, the sources actually read, a derived verdict and the applicable gaps, and it is gated by
  `read` on `AuditLog`, so an audit reader reaches it and an ordinary caller does not. Deployment
  facts (`host`, whether the host owns the business write, whether it has an AI path of its own) are
  declared under `keelbase.coverage.*`; the registry is a build-time mirror of
  `conformance/coverage-gaps.json`, never a second source.

- **A PM reference project on the same governance chain.** `PmProject` and `PmTask` with four tools at
  R1/R3/R4/R5 use the same gate, audit chain and local compensation as the CRM sample, with a
  one-command demo of 36 assertions and schema V15 for H2, MySQL and PostgreSQL.

- **An explicit offline local-debug mode.** `keelbase.local-debug.enabled` (default off) lets a
  deployment that carries a provider start without a model key; without the switch the same
  deployment still fails on the missing key.

### Changed

- **Both read projections carry `executionId`**, so a client pairs an effect with the audit row of the
  same execution instead of matching tool, user and time; the vendored snapshot moves to contract
  `v1.14.0`, and the trace effect step emits the `status` that v3 requires.
- **The wire conformance check compares `type`**, not only presence.
- **`tool_start` sends `presentationText`** (`{key, fallback}`) rather than a bare string.
- **A read-only reader gets no caller linkage**: items omit `userId` and `conversationId`, while the
  administrator's 19-key projection and an ordinary caller's own list are unchanged.
- **The three refusals say what happened, why, and what to do**: the 401 distinguishes five causes
  inside the frozen error body's existing keys, the 403 names the action and subject it refused, and
  `keelbase/status` carries structured diagnostics (dimension, severity, code, subject, what, why,
  nextStep) for every finding.
- **Only a missing after-snapshot counts as an uncaptured change**, so a create is not reported as a
  false coverage gap.
- **Integration health no longer warns about an R5 tool's missing compensation**: a write that can
  never run has no side effect to compensate.
- **The release workflow checks out the contract tag the snapshot was built from** (`v1.14.0`), the
  same pin `ci.yml` already carried, so a published tag verifies against the contract CI checks.

### Fixed

- **A governed write that declares no `resultType` is refused registration.** R3/R4/R5 tools (or any
  tool overriding `requiresConfirmation`) are no longer registered as reads: they are not offered to
  a model and cannot be executed, the refusal is logged at startup, `keelbase/status` names it under
  `missingResultTypes`, and `ToolRegistry.require` returns the same diagnosis. R0–R2 reads are
  unaffected.

**中文**

### 新增

- **`GET /keelbase/status` —— 接入健康度报告。** 四个维度，每个维度带自己的状态与状态背后的读数：
  已注册工具（总数、读/写、风险分布、非法声明）、从执行引擎所做的同一次 `GovernanceService.decide`
  调用读出的生效 R3/R4 门控、审计行（条数、近 24 小时条数、最近时刻与 id、链校验），以及与入站令牌
  **分开**记录的本地委托签发/验签探针。测不到的维度报 `unknown` 或 `not_applicable`，而不是绿色。
  已认证，由 `IntegrationStatus` 上的 `read` 把关。

- **`GET /audit/coverage` —— 宿主能答出自己的覆盖声明。** 声明由 vendored 的缺口登记表与时间窗内的行
  组装：给出登记表版本、真的读过的源、算出的结论与适用的缺口；闸是 `AuditLog` 上的 `read`，故审计
  读者够得到、普通调用方够不到。部署事实（`host`、宿主是否拥有业务写、是否有自己的一条 AI 路径）在
  `keelbase.coverage.*` 下声明；登记表是 `conformance/coverage-gaps.json` 的构建期镜像，不是第二份源。

- **PM 参考项目走同一条治理链。** `PmProject` 与 `PmTask` 的四个工具分处 R1/R3/R4/R5，闸、审计链与
  本地补偿都与 CRM 样例同一条；附一条命令的演示（36 项断言）与 H2 / MySQL / PostgreSQL 三种方言的
  schema V15。

- **显式的离线本地调试模式。** `keelbase.local-debug.enabled`（默认关）让带着 provider 的部署在没有
  模型 key 时也能启动；去掉开关后，同一个部署仍会因缺 key 失败。

### 变更

- **两个读投影都发出 `executionId`**，客户端可把一条副作用与同一次执行的审计行精确配对，而不必按
  工具、用户和时间去凑；vendored 快照移到契约 `v1.14.0`，轨迹 effect 步也发出 v3 所要求的 `status`。
- **线上形态一致性检查开始比较 `type`**，不再只看字段在不在。
- **`tool_start` 改发 `presentationText`**（`{key, fallback}`），不再发裸字符串。
- **只读读者不再收到调用方关联**：每一项去掉 `userId` 与 `conversationId`；管理员的 19 键投影与
  普通调用方本人清单保持不变。
- **三类拒绝说清发生了什么、为什么、怎么办**：401 在冻结错误体既有的键里区分五种原因，403 点名被拒
  的动作与主体，`keelbase/status` 的每条发现都带结构化诊断（dimension、severity、code、subject、
  what、why、nextStep）。
- **只有缺 after 快照才算变更未被捕获**，故新建不会被报成假覆盖缺口。
- **接入健康度不再为 R5 工具缺补偿告警**：一次永远跑不了的写，没有会补偿的副作用。
- **发布工作流检出的契约 tag 与快照所依据的一致**（`v1.14.0`），与 `ci.yml` 早已携带的 pin 相同，
  故发出去的 tag 校验的是 CI 校验的那份契约。

### 修复

- **没有声明 `resultType` 的受治理写被拒绝注册。** R3/R4/R5 工具（或任何覆写
  `requiresConfirmation` 的工具）不再被登记成只读：它们不会被交给模型、也无法执行，启动日志记下
  拒绝，`keelbase/status` 在 `missingResultTypes` 里点名，`ToolRegistry.require` 交回同一份诊断。
  R0–R2 的读不受影响。

## [0.1.9] - 2026-10-18

**English**

### Fixed

- **A generated application's confirmation card says `approval` when a second person is required.**
  The pending outcome now carries `requiresApproval`, and the stream derives the mode from it — the
  initiator no longer sees a self-confirm card that the application then refuses with a 403.

- **The intent row carries the authorization basis.** The result row is best-effort; if its append
  fails, the basis is no longer lost with it.

- **A successful sign-in is attributed in the operations chain.** The generated login publishes the
  authenticated identity into the interceptor's attribute, so the `LOGIN` row names the operator
  instead of nobody.

- **`execution_id` is indexed in all three dialects**, so the in-database joins the key exists for do
  not degrade into a full scan.

**中文**

### 修复

- **生成物的确认卡在需要第二个人时显示 `approval`。** 待决结果现在带上 `requiresApproval`，流式从它
  取模式 —— 发起者不再看到一张随后被应用 403 拒绝的「自己确认」卡。

- **intent 行带上授权依据。** 结果行是尽力而为；它写失败时，依据不再随之丢失。

- **成功的登录在操作链里有归属。** 生成物的登录把认证后的身份写进拦截器的属性，`LOGIN` 行因此说得清
  操作者是谁，而不是空着。

- **`execution_id` 在三种方言里都建了索引**，这个键存在的目的（库内 join）不再退化成全表扫描。

## [0.1.8] - 2026-10-18

**English**

### Added

- **A generated application now carries its own operations checklist, and says which half of its state a
  restart destroys.** The README the generator emits gained an `## Operations` section — what survives
  (the business tables and `flyway_schema_history`), what does not (the audit chain, the pending
  confirmations and the side-effect records, which is where a revocation is remembered, are held in
  memory), how to point the application at PostgreSQL, the secrets whose shipped values are spike
  values, a `pg_dump` of the durable half, and an upgrade that is an additive migration with
  `ddl-auto=validate` failing the boot on a mismatch. The volatile half is declared **demo-grade on
  purpose** rather than left to read as an oversight: it is a deliberate simplification, and moving that
  state into its own tables is the change a deployment that leans on it should make.

- **The governance policy answers on the wire, and what it says is enforced.** The frozen
  `governance-policy` object is now served at `GET` / `PUT /api/v1/ai/governance/policy` — writable by
  administrators, readable by administrators or an audit reader: the per-tool overrides and the audit
  granularity, plus the object's own `updatedAt` and `revision`. Writing it changes what happens next rather than only what a console shows — a disabled
  tool and a role allowlist refuse at the gate the engine runs every call through, a gate mode moves it,
  and the granularity governs the AI audit chain — because a policy that is stored and ignored is the
  failure the surface exists to avoid. The store refuses a submission it cannot apply (a tool this
  deployment does not register, a mode outside the frozen three, a role outside its vocabulary, an
  unknown key) with a `400` and the reason, in whole rather than field by field. `revision` is the
  frozen object's first-twelve-hex content fingerprint, so the same policy submitted twice fingerprints
  the same. The `ai-tool-inventory`'s `enabled` and `allowedRoles` now read from this same policy, so the
  inventory and the gate cannot disagree.

- **A generated application's tool catalogue answers the frozen `ai-tool-inventory` too.** The
  generator's emitted `GET /ai/tools` answered a hand-rolled `{name, riskLevel}`; it now answers the
  frozen object field for field, the same shape the runtime serves — so a console reading the runtime
  reads a generated application unchanged. Its governance half is asked of the gate the generated engine
  itself runs, never restated, so the write tool is listed as the one the gate confirms (its `R3`
  deriving `riskStrategy: "confirmation"`) and the read tool as one that runs by itself. What a
  revocation would be is read off what the tool writes — a tool that writes a row is undone locally, one
  that writes nothing has nothing to revoke — and the two dimensions this application declares nowhere
  (`parameters`, `permissions`) answer empty and `null` rather than an invented value. The generated
  `AiTool` gained the `description()` it was missing, since the object requires one.

- **A conversation's decision trace now answers its governance half, not only its turns.** The
  conversation a call was made in is recorded where the call is made — on the audit row, on the
  confirmation row that carries the proposal from proposal time to decision time, and on the side-effect
  row the write produced — so `GET /api/v1/ai/conversations/{id}/trace` merges the turns with the
  `tool_call`, `confirmation` and `effect` steps in the order they happened, rather than answering the
  turns and stating that the rest cannot be placed. Three nullable columns and an additive migration
  (`V11`) carry the link; a row written with no conversation (a task run, an MCP caller) carries null and
  appears in no trace, which is what "no conversation" honestly is. Nothing already written changes, and
  the audit hash chain — over `{action, userId, detail}` — still verifies, because the link is stored
  beside it.

- **A generated application carries the operations chain too — a second audit, of the business writes
  themselves.** The generated `GET /audit/operations/logs` answers the frozen `operation-audit-log-row`
  (administrators only, `{total, page, limit, items}`, newest first), and it reads a chain the AI one is
  not: its rows are the business writes, including the ones no AI took part in. A request interceptor
  records a write method on a business path after the handler has answered — so the row can say how the
  request ended — while reading the identity before that, because a request's security context is gone by
  then; a request that carried no identity is recorded with nobody attached rather than dropped, and the
  AI surface is left out because its calls have the chain next door. Failing to write a row never fails
  the request. The rows are a table (`operation_audit_logs`, migration `V3`), so unlike the AI chain they
  survive a restart — which the generated README's "where the state lives" table now says, and it names
  what it lists as in-memory the **AI** audit chain, since that is what it is.

- **A generated application's decision trace answers its governance half too.** The generated
  `GET /ai/conversations` lists the caller's own conversations, and
  `GET /ai/conversations/{id}/trace` answers `{conversation, steps}` — the turns plus the governance
  events those turns produced, merged into one timeline in the order they happened. The conversation id
  is recorded beside every row the engine writes: on the audit row, on the pending record that carries
  the proposal from proposal time to decision time, and on the effect the approval produces — so a write
  approved in a request of its own still names the conversation that proposed it. A row written with no
  conversation (a task run) carries null and appears in no trace, which is what "no conversation"
  honestly is. The effect list's `conversationId` is no longer hard-coded null, and the generated
  README no longer says it is.

- **A generated application serves the governance policy too, and enforces it.** The generated
  `GET` / `PUT /ai/governance/policy` answers the frozen `governance-policy` — administrators only —
  with the per-tool overrides and the audit granularity plus the object's own `updatedAt` and
  `revision`, and what a GET returns is also a valid PUT body. What it says is enforced on the gate the
  engine runs every call through: a disabled tool and a role allowlist refuse, an explicit gate mode
  moves the gate, and the granularity governs the AI audit chain (`off` writes no rows). The store
  refuses a submission it cannot apply — an unregistered tool, a mode outside the frozen three, a role
  outside this application's vocabulary, an unknown key — with a 400 and the reason, in whole rather
  than field by field. The catalogue's `enabled` and `allowedRoles` read from this same policy, so the
  list and the gate cannot disagree, and `revision` is the frozen object's first-twelve-hex content
  fingerprint taken over ordered content.

- **An execution id links the three rows one attempt leaves.** Every attempt mints one `execution_id`
  and writes it on the intent row, the result row and the side-effect row; `V14` adds the nullable
  column to `ai_audit_logs` and `side_effects` in all three dialects, beside the hash chain rather
  than inside it, so existing chains still verify. The id names an attempt, not a conversation or an
  effect: the idempotent-reuse branch writes its own intent row and deliberately adds no effect row,
  because nothing was written there.

- **A side-effect row says who it was for.** `EffectController.view()` now carries `userId`, the
  caller the write was made for. The column has been non-null since it was added; only the wire field
  was missing. The vendored snapshot moves to `side-effect-revoke` v5, which declares the field
  optional, so v4-shaped payloads stay valid while this runtime always sends it.

- **The governance read faces answer to the capability seam.** The four governance read endpoints call
  `OwnershipGuard.requireAction` with per-surface subjects instead of inlining `isManager()`, and the
  policy write keeps its write action. The side-effect list gains a global read-only branch that reuses
  the manager's exact projection, and a read-only confirmation queue (`GET /ai/confirmations`) is added
  on the same seam. Administrators still see everything, ordinary callers are still refused, and an
  audit reader is granted reads only, so it cannot approve or execute by construction.

- **The chat request's structured slot is generic, and the old name still binds.** `customerId` becomes
  `targetId`; the old name is kept as a JSON alias and behind a deprecated accessor, because callers
  outside this repository still post it. The context key the routes read follows the new name.

- **The trail keeps what a write changed and what allowed it.** `side_effects` gains `before_snapshot`,
  and `ai_audit_logs` gains the authorization basis — the frozen reasons a call was allowed or refused
  — carried on the row rather than only inside a sentence. Neither field needs a contract change; both
  are already declared.

- **The tool inventory answers the frozen object, and its governance half is asked rather than
  restated.** `GET /ai/tools` answers `ai-tool-inventory` for every registered tool, administrators
  only; `gateMode` and its two derived flags come from the same `GovernanceService.decide` call the
  engine makes, so a tool cannot be described one way and gated another.

### Fixed

- **A high-impact action in a generated application needs a second person.** The generated engine
  treated `REQUIRE_APPROVAL` like an ordinary confirmation, so an R4 tool or a policy
  `mode: "approval"` could be approved by its own initiator — a declared control turned into one
  click. The pending row now carries the mode, and the claim refuses self-approval while leaving
  decline open to whoever holds the token, as the runtime does.

- **An own-scoped read on the side-effect ledger no longer widens to everyone's rows.** The list
  treated any `read` grant as global; a tier-B rule with an owner field now stays narrowed to the
  caller's own rows. The global branch requires the capability's scope to be `all`.

- **An over-long `User-Agent` can no longer suppress an operations-audit row.** Client-controlled
  values are truncated to their column widths before the insert, so the row is recorded rather than
  lost when the value would have overflowed.

- **An unchanged policy no longer appends a duplicate history snapshot.** The store compares the
  content revision with the latest snapshot before saving.

- **The operations-audit row's `userId` matches the frozen object.** `userId` is `number|null` there,
  so a numeric identity is emitted as a number and any other identity as null, with the string carried
  in `username` instead of dropped. The generated application emits the same shape.

**中文**

### 新增

- **生成物现在自带运维清单，并说清它的状态有哪一半活不过一次重启。** 生成器发出的 `README` 多了一节 `## Operations` —— 什么留得下（业务表与 `flyway_schema_history`）、什么留不下（**审计链**、待裁决的确认、以及副作用记录 —— **撤销就记在那里** —— **都在内存**）、怎么把它指向 PostgreSQL、哪些密钥的出厂值是 spike 值、对**持久那一半**做 `pg_dump`，以及「升级就是一条加性迁移、`ddl-auto=validate` 在不一致时让启动失败」。**活不过重启的那一半被声明为「刻意 demo 级」**，而不是留给读者当成疏漏：它是**刻意的简化**，而把这份状态搬进它自己的表，才是**真的依赖它的部署**该做的改动。

- **治理策略在线缆上答得出来，而它说的东西是被施加的。** 冻结的 `governance-policy` 对象现在服务在 `GET` / `PUT /api/v1/ai/governance/policy` —— **写由管理员、读由管理员或审计读者**：逐工具的覆盖与审计粒度，外加对象自带的 `updatedAt` 与 `revision`。写下它改变的是**接下来会发生什么**、不只是控制台显示什么 —— 被禁用的工具与角色白名单在引擎每次调用都要过的**那道闸**上拒绝、门控档位把闸移动、粒度管的是 AI 审计链 —— 因为**被存下却被忽略**的策略正是这条面生来要避免的失败。存储**拒绝**它施加不了的提交（本部署没有注册的工具、冻结三值之外的 `mode`、本部署词表之外的角色、未识别的键），回 `400` 并给出理由，且是**整份**拒绝、不是逐字段半应用。`revision` 是冻结对象写明的**前十二位十六进制内容指纹**，故同一份策略提交两次指纹相同。工具清单的 `enabled` 与 `allowedRoles` 现在读自同一份策略，故清单与那道闸不可能各执一词。

- **生成物的工具名录也答冻结的 `ai-tool-inventory` 了。** 生成器发出的 `GET /ai/tools` 原本答的是手搓的 `{name, riskLevel}`；现在按冻结对象**逐字段**作答，与运行时服务的是**同一个形状** —— 故读运行时的控制台**原样**读生成物。它的治理那一半向**生成物引擎自己用的那道闸**问来、从不复述：写工具列成闸会确认的那个（它的 `R3` 推出 `riskStrategy: "confirmation"`）、读工具列成自己就跑的那个。撤销会是什么，从**它写什么**读出 —— 写下一行的工具靠**本地**撤销、什么都不写的**没有可撤的** —— 而本应用**哪里都没声明**的两个维度（`parameters`、`permissions`）答**空**与 `null`、不是编一个。生成物的 `AiTool` 补上了它缺的 `description()`，因为对象要求这一项。

- **一条会话的决策轨迹现在答得出它的治理那一半，不只是回合。** 一次调用所在的**那条会话**，就在**调用发生的地方**被记下 —— 记在审计行上、记在把提议从「提议时刻」带到「裁决时刻」的那条确认行上、也记在那次写产出的副作用行上 —— 于是 `GET /api/v1/ai/conversations/{id}/trace` 把回合与 `tool_call` / `confirmation` / `effect` 三种步**按发生先后**并成一条时间线，而不是只答回合、再说其余放不进去。三个**可空**列与一条**加性**迁移（`V11`）承载这条链；**没有会话**时写下的行（一次任务运行、一个 MCP 调用方）带 null、也不出现在任何追踪里 —— 而「没有会话」本来就该如此。已经写下的一切都不变，审计哈希链（取自 `{action, userId, detail}`）仍验得过，因为这条链**存在链旁边**。

- **生成物也带上操作链了 —— 第二条审计，记的是业务写本身。** 生成物发出的 `GET /audit/operations/logs` 按冻结的 `operation-audit-log-row` 作答（仅管理员 · `{total, page, limit, items}` · 最新在前），而它读的这条链**不是** AI 那条：它的行是**业务写本身**，包括**没有 AI 参与**的那些。一个请求拦截器在**业务路径的写方法**上、于处理器**答完之后**记下一行 —— 所以那一行说得出这次请求**怎么结束的** —— 而**身份在之前**读，因为到那时请求的安全上下文已经没了；**没带身份**的请求被记下、只是**不挂人**，而不是丢掉；**AI 面被排除**，因为它的调用有隔壁那条链。**写不进这一行不会让请求失败**。这些行是一张**表**（`operation_audit_logs`、迁移 `V3`），故与 AI 链不同、**活得过重启** —— 生成物 README 的「状态住在哪里」表现在这么说，并把原先笼统写作「审计链·在内存」的那一格点明为 **AI** 审计链（它本来就是）。

- **生成物的决策轨迹也答得出它的治理那一半了。** 生成物发出的 `GET /ai/conversations` 列出调用方自己的会话，`GET /ai/conversations/{id}/trace` 答 `{conversation, steps}` —— 回合，加上那些回合产出的治理事件，按**事情发生的先后**并成一条时间线。会话 id 记在**引擎写下的每一行旁边**：审计行上、把提议从「提议时刻」带到「裁决时刻」的待决记录上、以及批准产出的副作用上 —— 故一个**在自己的请求里**到达的批准，仍点得出提议它的那条会话。**没有会话**时写下的行（一次任务运行）带 null、也不出现在任何追踪里 —— 而「没有会话」本来就该如此。副作用清单的 `conversationId` 不再是写死的 null，生成物 README 也不再那么说。

- **生成物也服务治理策略了，而且施加它。** 生成物发出的 `GET` / `PUT /ai/governance/policy` 按冻结的 `governance-policy` 作答 —— 仅管理员 —— 给出逐工具的覆盖与审计粒度，外加对象自带的 `updatedAt` 与 `revision`，而一次 GET 的结果也是一份合法的 PUT 体。它说的东西在**引擎每次调用都要过的那道闸**上被施加：被禁用的工具与角色白名单拒绝、显式的门控档位移动那道闸、粒度管的是 AI 审计链（`off` 一行不写）。存储**拒绝**它施加不了的提交 —— 未注册的工具、冻结三值之外的 `mode`、本应用词表之外的角色、未识别的键 —— 回 `400` 并给出理由，且是**整份**拒绝、不是逐字段半应用。名录的 `enabled` 与 `allowedRoles` 读自**同一份**策略，故清单与那道闸不可能各执一词；`revision` 是冻结对象写明的**前十二位十六进制内容指纹**，取自**有序内容**。

### 修复

- **生成物里的高影响动作需要第二个人。** 生成物引擎原先把 `REQUIRE_APPROVAL` 当成普通确认，于是 R4 工具或策略
  `mode: "approval"` 可由其发起者自己批准 —— 一项声明的控制被降成一次点击。待决行现在带上模式，认领时拒绝自批准，
  而否决仍对持有 token 的任何人开放，与运行时一致。

- **副作用账本上的 own 范围读不再扩大到所有人的行。** 列表原先把任何 `read` 授予都当作全局；带 owner 字段的
  档 B 规则现在仍收窄到调用方自己的行。全局分支要求能力的范围是 `all`。

- **过长的 `User-Agent` 不再能抑制一条操作审计行。** 客户端可控的值在插入前先截到列宽，故行会被记下，而不是在
  值溢出时丢掉。

- **未变更的策略不再追加重复的历史快照。** 存储先比对内容 revision 与最新快照，再决定是否写入。

- **操作审计行的 `userId` 与冻结对象一致。** 那里 `userId` 是 `number|null`，故数字形式的身份发成 number、
  其它身份发 null，并把字符串保留在 `username` 里而不是丢掉。生成物发出同一形状。

## [0.1.7] - 2026-10-12

**English**

### Added

- **A turn can name a place in a console, and both endpoints say so.** Navigation is an ordinary tool —
  a read, so it takes no write claim, records no side effect and asks for no confirmation — but what it
  returns is a route, and until now no route could leave this runtime. `chat-response` declares
  `navigateTo` and `sse-event` declares a `navigate` event; the reference fills and emits both, and this
  runtime did neither. `/ai/chat` now answers with the field when a turn named one, and the stream sends
  the event after the reply, where a console has already begun rendering the turn. The extraction lives
  in one place, `ChatTurnService.Turn.navigateTo()`, because both endpoints report the same turn and a
  second reading would be a second place for them to disagree. **No contract change was needed** —
  both are already declared by the frozen objects.

- **The model-backed replier is told what the deployment is.** Its system prompt now carries the preset,
  the feature flags, the business modules and the tool catalogue, because "what modules does this system
  have" is a question only the system can answer, and a model left to guess will guess. It carries no
  governance metadata: the risk level, the confirmation flag and the revoke class stay server-side,
  which is the planner's own rule applied to the second seam. Blank in, blank out — a deployment that
  declared nothing gets no block rather than an empty heading.

> **⚠ Known, and deliberately not fixed in this version.** The chat stream does not conform to the
> frozen `sse-event` schema in two places, both of which predate this change: `tool_start` omits the
> `summary` its payload requires, and `confirmation_request` sends `mode: "confirmation"` where the
> frozen enum is `immediate` / `approval` / `run`. Nothing in this repository asserted the stream
> against the schema at all. `ConsoleNavigationTest` now holds the `navigate` event to it and records
> the gap in place rather than narrowing the check quietly.

### Changed

- **A successful execution now leaves two lines on the audit trail, not one.** An intent row is written
  before the tool runs, answering the contract's `attempted` — the value whose own description says it is
  not an outcome, and that its outcome is the line after it. The result line was already best-effort: it
  is written after the tool's write, so a host write that landed and a bookkeeping step that did not
  would otherwise leave the attempt unrecorded, which is the half an operator goes looking for.
  **Anything that counts rows now sees one more per execution** — a host's own gates included — and the
  generated application writes the same row in the same place.

### Fixed

- **A thrown execution frees its write claim only when the throw proves nothing was written.** The
  pre-execution claim is released on failure so that a call which failed can be made again — but the
  release was made on *any* `RuntimeException` out of the engine's try, and a throw from the tool is not
  proof: the tool is where the write happens, so it can write and then fail. The ledger probe cannot
  catch that either, because the effect is only recorded after `execute` returns. The key is now freed
  only for a refusal raised *before* the tool does anything — the authorization rule's or a host row
  scope's — and everything else holds it until the lease runs out. The audit is unchanged and stays as
  broad as it was: every throw is still a line, whatever its type.

- **A write that names no result fails on the record, instead of throwing a constraint violation past
  its own audit line.** The ledger requires every effect to name what it produced — the contract's
  effect object makes `resultId` required, and the column will not take null — so a tool that declared
  a result type and then returned no numeric `id` reached an insert that threw. It threw *after* the
  tool had already run, and before the block's own audit line, leaving a landed write, no effect, no
  outcome on the trail, and a 500. Such a call now ends as a recorded failure with a reason: the
  effect stays unrecorded (nothing can record a subject it was never shown) and the claim stays taken,
  because the tool ran and the write may have landed. Naming a result id in the tool's result is what
  keeps it from happening, and `AiTool.resultType()` now says so where a tool's author will read it.

**中文**

### 新增

- **一个回合可以点名控制台里的一处，而两条端点都说出来。** 导航就是一个**普通工具** —— 读，故不占写声明、不记副作用、不要确认 —— 但它交回的**是一条路径**，而在此之前**没有任何路径能离开这个运行时**。`chat-response` 声明了 `navigateTo`、`sse-event` 声明了 `navigate` 事件；参照实现两者都填、都发，而本运行时一个都没做。现在 `/ai/chat` 在本回合点过名时答出那个字段，流则把事件发在 reply **之后** —— 那是控制台**已经**开始渲染本回合的位置。提取只有一处（`ChatTurnService.Turn.navigateTo()`），因为两条端点报的是**同一个回合**，第二次读就是第二个「两处会不一致」的地方。**契约无需改动** —— 两者都是冻结对象自己声明过的。

- **模型版的 replier 现在知道这个部署是什么。** 它的 system prompt 里带上了 preset、特性开关、业务模块与工具目录，因为「这个系统有哪些模块」是**只有系统自己**答得上来的问题，而放任不管的模型**会去猜**。它不携带任何治理元数据：风险级、是否需确认、撤销档都留在服务端 —— 那是 planner 自己的规矩用在**第二条缝**上。空进空出：什么都没声明的部署得到的是**没有那一块**，不是一个空的抬头。

> **⚠ 已知、且本版刻意不修。** 这条聊天流在冻结的 `sse-event` schema 上有两处不合规，且都早于本次改动：`tool_start` 漏了它载荷所要求的 `summary`，而 `confirmation_request` 发的 `mode: "confirmation"` 不在冻结枚举（`immediate` / `approval` / `run`）里。本仓**别处没有任何断言**把这条流拿去对 schema。`ConsoleNavigationTest` 现在把 `navigate` 事件钉在它上面，并把缺口**记在原地**，而不是把检查悄悄收窄。

### 变更

- **一次成功的执行从此在审计轨上留下两行，而不是一行。** 在工具跑之前先写一条 intent 行，作答契约的 `attempted` —— 那个值自己的说明就写着**它不是一次结局**、结局在它**后面那一行**。结果行本来就是 best-effort：它写在工具的写**之后**，于是一次落了地的宿主写、加一步没落地的记账，本来会让这次尝试**无人记录** —— 而那正是运维第一个会去找的那一半。**凡是要数行的地方，从此每次执行都多一行** —— **宿主自己的门禁也在内**；生成物在**同一位置**写同一行。

### 修复

- **一次抛出的执行，只在抛出**证明**什么都没写时，才放走它的写声明。** 执行前的声明在失败时被释放，好让一次失败的调用可以重做——但那次释放发生在引擎 try 内**任何** `RuntimeException` 上，而**工具的抛出不是证据**：工具正是写发生的地方，所以它可以写了才失败。账本探测也接不住这件事，因为 effect 只在 `execute` 返回**之后**才记。现在**只有工具做任何事之前**抛出的拒绝才放走键——授权规则的、或宿主行范围的——其余一切把键留到租约跑完。**审计未动、照旧一样宽**：每一次抛出都仍然是一行，无论它是哪一类。

- **一次没说清结果是什么的写，**在轨上**失败，而不是把一条约束违例抛过它自己的审计行。** 账本要求每条 effect 说清它产出了什么——契约的 effect 对象把 `resultId` 列为必填，而那一列不收 null——于是一个声明了结果类型、却交回不出数字 `id` 的工具，会走到一条抛异常的插入。而它是在**工具已经跑完之后**、又在**这个块自己的审计行之前**抛的，留下的是：写落了、没有 effect、轨上没有结局、以及一个 500。这样的调用现在以**记录式失败**收尾、带理由：effect 仍然不落（没有东西能记下一个它从未被展示过的主体），领取仍然占着——因为工具跑过了、写可能已落地。**在工具的结果里点名一个结果 id** 才是让它不发生的办法，而 `AiTool.resultType()` 现在把这句话写在工具作者会读到的地方。

## [0.1.6] - 2026-10-11

**English**

### Added

- **An audit row says what happened, and which tool it was about.** `GET /api/v1/audit/logs` answers the
  frozen `ai-audit-log-row` **v5**: two out-of-chain columns, `outcome` — a frozen vocabulary of ten
  values — and `tool`. Until now the outcome could only be read by matching free text in `detail` and the
  tool name by taking that string's first token — a parse that holds on one implementation and not the
  other, because their `detail` grammars differ. The runtime now writes both at every one of its eleven
  audit sites. `ai_audit_logs` gains the two columns (**V7**, h2 · mysql · postgresql), and neither
  enters the hashed payload, so every row already written still verifies.

- **A write whose type a deployment owns can now be revoked.** `local_compensate` used to name one
  entity — the sample module's follow-up — so any other type ended in a conflict that, thrown before the
  audit line, left no trace that a revocation had been attempted at all. `SideEffectCompensator` is the
  seam that replaces it: one bean per `resultType`, looked up rather than known, and two compensators on
  one type fail the application at startup instead of being resolved silently at revoke time. A
  registered compensator also takes precedence over the built-in path, so a deployment can replace that
  rather than live beside it.

### Changed

- **This implementation answers contract `v1.7.0`.** The vendored snapshot and both workflows' pins moved
  from `v1.1.0` — a version this runtime had long stopped answering for, which is why the drift gate
  stayed green while the snapshot fell two schema generations behind. The gate now compares against the
  contract this repository actually speaks.

- **The vendored snapshot gained the schemas it had been missing.** Refreshing it brought `schemas/v4`
  and `schemas/v5` in full, and those are not only the audit row: `trace-step` is now v2, and
  `side-effect-revoke` v4, `capabilities` v2. Every file is byte-identical to contract `v1.7.0` and none
  of it changes what this runtime serves — it was the snapshot that had fallen behind, not the code. It
  is named here because a consumer comparing versions would otherwise see the objects move without
  anything saying so.

**中文**

### 新增

- **审计行说得清发生了什么、以及它是关于哪一个工具的。** `GET /api/v1/audit/logs` 现在答冻结的
  `ai-audit-log-row` **v5**：两列链外归因列 —— `outcome`（**十个值**的冻结词表）与 `tool`。在此之前，结局只能
  靠在 `detail` 里匹配自由文本读出、工具名只能取那串的第一个 token —— 而那个解析**在一个实现上成立、在另一个
  上不成立**，因为两者的 `detail` 文法不同。现在运行时**十一处**审计写入点都会写下这两列。`ai_audit_logs` 加
  这两列（**V7**，h2 · mysql · postgresql），且两者都**不进哈希载荷** ⇒ **已经写下的每一行仍然验得过**。

- **部署自己那种类型的写，现在撤得动。** `local_compensate` 此前只点名一个实体 —— 样例模块的 follow-up ——
  于是别的类型都以一个冲突收场；而那个冲突抛在审计行**之前**，连「试过撤销」都不留痕。取而代之的是
  `SideEffectCompensator` 这条缝：**一个 `resultType` 一个 bean**，运行时**查表**而不是**知道**；同一个类型上
  两个补偿器会让应用**启动即失败**，而不是在撤销那一刻被悄悄定夺。注册的补偿器**优先于**内置那条路，故部署可以
  **替换**它、而不是与它并存。

### 变更

- **本实现回答契约 `v1.7.0`。** vendored 快照与两个 workflow 的 pin 从 `v1.1.0` 抬起 —— 那是一个本运行时早已
  不再回答的版本，也正是**快照落后两代 schema 而漂移闸一直绿着**的原因。闸现在比的是**本仓真正在说的那份契约**。

- **vendored 快照补回了它一直缺的那些 schema。** 刷新一次带进来完整的 `schemas/v4` 与 `schemas/v5`，而那不只是
  审计行：`trace-step` 现在 v2、`side-effect-revoke` v4、`capabilities` v2。每一个文件都与契约 `v1.7.0`
  **逐字节一致**，且都不改变本运行时**伺服的东西** —— 落后的是**那份快照**，不是代码。在这里点名，是因为否则
  一个对着版本号比对的消费者会看到对象动了、却没有任何一句话说明过。

## [0.1.5] - 2026-10-10

**English**

### Added

- **The audit chain reads back.** The runtime could append to the chain and verify it, but nothing could
  hand the rows out — so "which rows did this caller leave in this period" had no answer at all, and a
  run's operator could not point at the rows their run put there. `GET /api/v1/audit/logs` answers the
  frozen `ai-audit-log-row`, filtered by caller, period and outcome, and `ai_audit_logs` gains an
  `is_error` column (h2, mysql, postgresql) kept deliberately **outside** the hashed payload: folding it
  in would make every row already written unverifiable and report a deployment's own history as a broken
  chain. The filters the reference offers over columns this runtime does not record — agent,
  organisation, and the authorization-verdict view — are **refused** rather than ignored, because a list
  that looks filtered and is not cannot be told from one that is.

- **A side effect carries what the tool produced.** `/api/v1/ai/tool-effects` answered an item that
  matched neither branch of the frozen `side-effect-revoke`: it carried `argsHash`, which belongs to
  `traceItem`, without that branch's snapshots. The write path now captures the tool's result where it
  still is what the decision produced, `SideEffect` stores it (`after_snapshot`, three dialects), and the
  item answers `traceItem`. One stored column was being written into two contract fields whose
  vocabularies differ; they are now derived apart, so a row nobody tried to revoke reports no revoke word
  rather than the effect's own status.

- **Three objects this runtime does not produce are listed as *not served*.** A request body, an error
  code vocabulary and a tool list a client fetches from elsewhere — each was named by the corpus, and
  none of them is something a runtime *publishes*, so the mapping document now says so rather than
  leaving the absence to be inferred.
- **Where a deployment's first token comes from is written down.** Core has no sign-in endpoint by design
  — it verifies a delegation token and never issues one — and what was missing was never code but a
  written, executable answer to where that token comes from: what the entry verifier actually requires,
  and the two ways a deployment produces one. `docs/deployment-first-token.md`.
- **Four shapes two hosts arrived at independently are now in this module.** `ActingCaller` — the caller
  published for the length of the code an AI tool runs, because the engine's tool path is outside the
  request's security filter chain, where the framework's own "current user" throws or answers nothing.
  `ActingCallerId` — ask the request's own identity, fall back to the published caller, parse or null.
  `ModuleRoute` — a module contributes its routes as beans. `ModuleRoutePlanner` — the deployment's
  routes first, the runtime's rule-based router last, delegated rather than copied. **Only the shapes are
  lifted**: which utility reads a request's identity stays with each deployment, both hosts are unchanged
  by this, and this is not a host contract — two integrations are not enough to draw one.

### Changed

- **`POST /api/v1/ai/chat` answers the frozen `chat-response` and nothing more.** The answer used to
  carry `status`, `data`, `token`, `effectId` and `error` alongside the conversation turn, which the
  contract forbids (`additionalProperties: false`), which the reference never did on that path, and
  which the protocol's prose contradicts — a non-streaming call returns no confirmation token. The facts
  moved rather than vanished: a tool call's result is reported as events on `/api/v1/ai/chat/stream`, and
  a pending write is found in `/api/v1/ai/my/confirmations`, whose items carry the token. `GET
  /api/v1/audit/verify` now returns the chain it walked, and is gated at administrator as the object's
  own implementation gates it.

- **The generated application follows on both surfaces.** Its chat answer is the frozen object too, and
  its effect row answers `traceItem`. A generated application serves no confirmation list, so a
  non-streaming caller there reaches a pending write through the stream — the way the reference's callers
  do.

**中文**

### 新增

- **审计链读得回来了。** 运行时能给链追加、能校验它，却**没有任何东西把行交出来** —— 于是「这个调用方在这一段
  时间里留下了哪几行」**根本没有答案**，一次运行的操作者也**指不出**自己那次留下的行。`GET /api/v1/audit/logs`
  按冻结的 `ai-audit-log-row` 作答，可按调用者、一段时间与结果筛选；`ai_audit_logs` 加一列 `is_error`
  （h2、mysql、postgresql），**刻意留在哈希载荷之外**：折进去会让**已经写下的每一行**都验不过，并把一个部署
  **自己的历史**报成断链。参照实现另有的、而本运行时**不记那些列**的筛选 —— agent、组织、授权结论视图 ——
  一律**拒绝**、不是忽略，因为一份**看着像筛过、其实没有**的列表，与真筛过的分不出来。

- **副作用带上工具产出的东西。** `/api/v1/ai/tool-effects` 此前回的项**两个分支都不满足**冻结的
  `side-effect-revoke`：它带着属于 `traceItem` 的 `argsHash`，却没有那个分支要的快照。写路径现在**在结果仍然是
  这次决策产出的那个样子时**捕获它，`SideEffect` 把它存下来（`after_snapshot`，三方言），项改答 `traceItem`。
  另有一条存储列被同时写进契约里**词表不同**的两个字段；现在分开推导，于是一行**没人试过撤销**的记录报的是
  **没有**撤销词，而不是把 effect 自己的状态抄进去。

### 变更

- **本运行时不产出的三个对象，现在明列为 `not served`。** 一个**请求体**、一份**错误码词表**、一张**客户端自己去别处取的**
  工具清单 —— 三个都曾被语料点名，而**没有一个是运行时「发布」的东西**，所以映射文档现在**说出来**，而不是把「没有」留给
  别人去推。
- **一个部署的第一枚令牌从哪来，写下来了。** core **故意没有登录端点** —— 它只验证委托令牌、从不签发 ——
  而缺的**从来不是代码**，是一个**能照着做**的答案：入口验签器究竟要求什么、部署方**产它的两条路**是什么。
  见 `docs/deployment-first-token.md`。
- **两个宿主各自独立走到的四个形状，现在住在本模块里。** `ActingCaller` —— 正在行动的那个调用者，在 **AI 工具
  跑的那一段**里发布出来，因为引擎的工具路径在请求的安全过滤器链**之外**，框架自己那个「当前用户」在那儿要么抛、
  要么什么也答不出。`ActingCallerId` —— 先问请求自己的身份、落回已发布的那位、解析成 id 否则 null。
  `ModuleRoute` —— 模块以 bean 形式贡献自己的路由。`ModuleRoutePlanner` —— 部署方自己的路由在前、运行时的
  规则路由器在后，**委托**而不是抄。**上提的只有形状**：**读请求身份的是哪一个工具类**留在各部署手里，两个宿主
  都不因本次改动而改变，而且这**不是**一份宿主契约 —— **两次集成不够画一份**。

- **`POST /api/v1/ai/chat` 答的就是冻结的 `chat-response`，别无其它。** 这条答案过去在对话回合之外还带
  `status`、`data`、`token`、`effectId`、`error` —— 契约禁止（`additionalProperties: false`）、参照实现在
  那条路径上从不这么做、协议散文也与它相悖（**非流式调用不返回确认 token**）。那些事实是**搬家**、不是消失：
  一次工具调用的结果在 `/api/v1/ai/chat/stream` 上以**事件**报出，待确认的写在 `/api/v1/ai/my/confirmations`
  里找（它的项**带着 token**）。`GET /api/v1/audit/verify` 现在把它走过的链一并回出来，并按这个对象**自己的
  实现**守在管理员上。

- **生成的应用在两个面上都跟上了。** 它的聊天答案也是冻结对象，它的效应行也答 `traceItem`。生成的应用**没有**
  确认列表，所以它这边的非流式调用方要经**流式**够到待确认的写 —— 参照实现的调用方走的也是这条路。

## [0.1.4] - 2026-10-08

**English**

### Added

- **A tool declares the arguments it reads, and the gate checks every proposal against that
  declaration.** `AiTool.parameters()` — a `default` returning an empty list, so nothing compiled
  against an earlier version breaks — and `ToolParameter`: a name, a type drawn from the vocabulary the
  conformance vectors already use, a description, and whether it is required. The engine checks in
  `execute`, after the block decision and before any confirmation row exists: an argument the tool does
  not read, or a required one left out, is refused with `invalid_arguments`, an audit line, and no row
  for a person to answer. The refusal is an outcome rather than an exception because the framework's
  own tool-calling loop hands it back to the model, which is what lets it correct itself and propose
  again.

- **The declared arguments are also what the model is shown.** `GovernedToolCallbacks` builds the tool
  definition's `inputSchema` from them, and the plain planner's catalogue lists them beside each tool.
  Until this, a tool reached the model as an object with no stated properties, so the model had to
  guess the names — and the guess is what produced a confirmation somebody approved and an execution
  that wrote nothing.

- **The MCP adapter forwards the input schema it has always held.** `McpSchema.JsonSchema` was captured
  and never passed on; once arguments are checked, an adapter that keeps it to itself refuses every MCP
  call for carrying arguments the tool is not known to read.

### Changed

- **A tool that declares nothing is not checked.** The empty default is deliberate: a deployment's own
  tools and every generated application keep working untouched, and a tool that has not yet said what
  it reads is not silently read as taking no arguments.

**中文**

### 新增

- **工具声明它读哪些入参，闸口拿这份声明核对每一份提议。** `AiTool.parameters()` —— 一个
  `default`、返回空表，故对着更早版本编译的东西一个都不破 —— 与 `ToolParameter`：名字、类型（取自
  conformance 向量早已在用的那套词表）、描述、以及是否必填。引擎在 `execute` 里核对，位置在 block 判定
  **之后**、任何确认行存在**之前**：工具不读的参数、漏掉的必填参数，都以 `invalid_arguments` 被拒、留一行
  审计、**不产生等人回答的行**。拒绝是**结果**而不是异常，因为框架自己的工具调用循环会把它交回模型 ——
  那正是模型能自己改对、再来一次的原因。

- **这份声明同时也是给模型看的东西。** `GovernedToolCallbacks` 按它生成工具定义的 `inputSchema`，朴素
  规划器的目录也在每个工具旁列出它。在此之前，工具是以一个**没有声明任何属性**的对象到达模型的，模型只能
  去猜名字 —— 而那个猜测，正是「一条被人批准的确认 + 一次什么都没写的执行」的来源。

- **MCP 适配器转发它一直握着的 input schema。** `McpSchema.JsonSchema` 此前被捕获、却从未转出去；在入参
  已受校验之后，一个把它留给自己的适配器会让**每一次 MCP 调用**都因「带了工具不知会读的参数」而被拒。

### 变更

- **什么都没声明的工具不被校验。** 空默认是刻意的：部署自己的工具、以及每一套生成应用，都原样继续工作；
  而一个还没说过自己读什么的工具，**不会被悄悄读成「不接受任何参数」**。

## [0.1.3] - 2026-10-07

**English**

### Added

- **The multi-step path has a seam of its own, and a route.** `TaskRunner` joins `ToolCallPlanner` as
  this runtime's second AI seam: one message, and the framework's own calling loop takes as many
  governed steps as it needs — with every step still arriving at the engine, because the callbacks it
  invokes have no other path. The seam and `POST /ai/task` live in the runtime rather than in an
  adapter, so a host that embeds this runtime gets the route without adding one of its own, and the
  deployments that drive it share **one** implementation instead of one each.

- **A deployment with no orchestration adapter is told so, not refused.** `POST /ai/task` answers
  `available: false` with a reason and a next step, as a 200 — the shape this runtime already uses
  where a deployment lacks something (`/auth/oauth/providers` answers an empty list). Two cheaper
  answers are both wrong: a 5xx reaches the caller as "服务器内部错误" and says nothing about what is
  missing, and an empty run would claim that a run happened.

- **The Spring AI adapter drives that seam.** `GovernedToolCallbacks` hands the model the runtime's
  tools as callbacks whose only path is the engine, and the model is shown name and description only —
  no risk level, no confirmation flag, no revoke class. `GovernedTaskRunner` implements `TaskRunner`,
  and a run reports every step in order with the tool it was an attempt at, plus the token of a step
  still waiting on a person.

### Changed

- **A run's shape is the seam's, not an adapter's.** `TaskRun` and its `Step` moved from the adapter
  into the runtime: what a route answers with belongs to the runtime that answers. For anyone who
  compiled against the adapter's own copy in 0.1.2 — published hours before this — that is a source
  break: the type is gone and the list accessor is now `steps()` rather than `calls()`.

- **This release is driven by a test rather than only by a demo.** The loop now has one that runs
  without a model — a stand-in that *advertises* tool calling behind a client that carries the
  tool-calling advisor — so "the framework's call reaches the engine, and what it said comes back in
  the run" is checked on every push. That pair is not incidental: a stub that does not advertise the
  capability has its tools stripped from the request, and a client without the advisor never sends
  them, which is what a previous attempt at this was measuring without knowing it.

**中文**

### 新增

- **多步路径有了自己的接缝，也有了自己的路由。** `TaskRunner` 与 `ToolCallPlanner` 并列成为本运行时的**第二条**
  AI 接缝：一句话进去，由**框架自己的调用循环**走完它需要的若干受治理步骤 —— 而每一步仍然到达引擎，因为它调用的
  那些回调**没有别的路**。接缝与 `POST /ai/task` 都住在**运行时**而不是某个适配器里，于是嵌入本运行时的宿主
  **不必自己再加一条**，而驱动它的那些部署**共用一份实现**、不是各写一份。

- **没有编排适配器的部署会被如实告知，而不是被拒。** `POST /ai/task` 答 `available: false` 加一个原因与下一步，
  状态 200 —— 这正是本运行时在「部署缺了某样东西」时已经在用的形状（`/auth/oauth/providers` 答空列表）。
  两个看起来更省事的答案都错：5xx 到调用方手上是「服务器内部错误」、**说不出缺了什么**，而一次空的运行会
  **声称跑过**。

- **Spring AI 适配器驱动这条接缝。** `GovernedToolCallbacks` 把运行时的工具当作回调交给模型，而那些回调**唯一的
  路径**是引擎；模型只看见 name 与 description —— 没有风险级、没有确认标记、没有撤销档。`GovernedTaskRunner`
  实现 `TaskRunner`，而一次运行会**按序**汇报每一步、带上它冲的是哪个工具，以及某个仍在等人的步骤的 token。

### 变更

- **一次运行的形状属于接缝，不属于适配器。** `TaskRun` 与它的 `Step` 从适配器搬进了运行时：一条路由拿来作答的形状，
  属于**作答的那个运行时**。对**按 0.1.2 适配器自己那份**编译过的人来说 —— 那一版几小时前才发布 —— 这是一处
  **源码级破坏**：类型没了，取列表的访问器也从 `calls()` 变成了 `steps()`。

- **这一版由测试驱动，而不只是由 demo 驱动。** 那条循环现在有一条**不需要模型**的测试 —— 一个**声明了** tool calling
  的替身，站在一个**带 tool-calling advisor** 的 client 后面 —— 于是「框架的那次调用到达引擎、而它说的话被报回运行」
  在**每次 push** 上都被检查。这两个条件不是可有可无的：不声明该能力的 stub，工具会被从请求上**摘掉**；而不带 advisor
  的 client **根本发不出它们** —— 先前那几次尝试量的正是这件事，只是当时不知道。

## [0.1.2] - 2026-10-07

**English**

### Added

- **A model can drive several governed steps.** The Spring AI adapter hands the model the runtime's
  tools and lets the framework's own calling loop sequence them, instead of asking for one plan and
  handing it back. Every step still arrives at the engine, because the callbacks the loop invokes have
  no other path — a call the gate blocks, or one waiting on a person, is reported as that rather than
  executed anyway. A run reports what it did: the answer, each step with the tool it was an attempt
  at, and the token of a step still waiting. The demo deployment exposes it as `POST /ai/task`, and
  `scripts/demo-springai-task.sh` drives it against a real model over HTTP — which is also how the
  claim was checked, since the question ("which callbacks does the framework actually invoke?") is
  about a running deployment. The tool list the framework hands the model carries no risk level,
  confirmation flag or revoke class: **measured**, not assumed.

- **A generated application can be signed into.** `POST /auth/login` and `GET /auth/me` let the
  runtime-neutral console reach its workbench against a generated application, instead of stopping at
  its own login page. Login signs in the identities `LocalIdentities` declares, and mints *the same*
  delegation token the application already verifies — same secret, same audience — so there stays one
  verification path rather than a second token format to keep in step. It is **off unless
  `KEELBASE_DEMO_PASSWORD` is injected**: no passphrase ships in the generated source or in
  `application.properties`, and with none set every attempt is refused.

### Changed

- **What this repository publishes has grown, and that is a boundary change rather than a packaging
  one.** Until now only the parent pom and `keelbase4j-protocol` reached Maven Central, so a host that
  embeds this runtime could resolve the protocol but had to build this repository locally to get the
  core and the adapter. Those two are now published alongside it: `keelbase4j-core` and
  `keelbase4j-springai` are a public API surface from this version on. The other four modules are
  deliberately **not** published: `keelbase4j-runtime` and `keelbase4j-demo` are applications, and
  `keelbase4j-generator` and `keelbase4j-mcp` are pieces a deployment composes for itself rather than
  resolves. The protocol library itself did not change in this release.

- **The response envelope can be told which packages to leave bare**, so a host whose own controllers
  answer in a shape of their own does not have this runtime's envelope wrapped around them.

### Fixed

- **The generated application's tool catalogue and chain state no longer answer anonymous callers.**
  `GET /ai/tools` and `GET /audit/verify` are now gated the way this runtime gates them; a plain user
  gets a refusal rather than a `200`.

- **A revocation in a generated application leaves a line on the audit chain**, and that chain's state
  stops at a caller this runtime knows — which is what every other governance transition there already
  did, and what the revocation path had been missing.

- **A revocation is audited under the contract's own value for it**, rather than a generic one that
  happened to be legal.

- **The adapter keeps the confirmation token with the caller, and refuses malformed tool arguments**
  instead of running the call with none.

- **The multi-step runner's conditions sit on the bean method.** On the auto-configuration class they
  were evaluated before the chat client other configurations contribute existed, so the runner was
  silently absent from a context that had everything it needed.

**中文**

### 新增

- **模型可以驱动若干受治理的步骤。** Spring AI 适配器把运行时的工具交给模型，让**框架自己的调用循环**来排步骤，
  而不是要一个计划、然后交回。每一步仍然到达引擎 —— 循环调的那些回调**没有别的路**：被闸拦下的、或在等人的调用，
  都会被**如实报告**，而不是照样执行。一次运行会汇报它做了什么：答复、每一步**冲着哪个工具**去的、以及仍在等人的
  那一个的 token。demo 部署把它作为 `POST /ai/task` 露出来，而 `scripts/demo-springai-task.sh` 用一个**真模型**
  经 HTTP 驱动它 —— 这也正是当初核对它的方式：那个问题（「框架**真的**调了哪些回调」）问的是**一个跑着的部署**。
  框架交给模型的工具列表里**没有**风险级、确认标记与撤销档：这是**量出来的**，不是想当然的。

- **生成的应用可以被登录进去。** `POST /auth/login` 与 `GET /auth/me` 让运行时中立的控制台能在一个
  生成物上走进工作台，而不是停在它自己的登录页。登录签入的是 `LocalIdentities` 声明的那些身份，并铸出
  **同一枚**本应用已经在验的委托令牌——同一 secret、同一 audience——于是始终只有一条验证路径，而不是
  多出第二种要同步保持一致的令牌格式。它**在未注入 `KEELBASE_DEMO_PASSWORD` 时是关的**：生成物源码与
  `application.properties` 都不带口令，而未设时每一次尝试都会被拒绝。

### 变更

- **本仓发布的东西变多了，而这是一次边界变更、不是打包细节。** 先前只有父 pom 与 `keelbase4j-protocol`
  会到 Maven Central，于是**嵌入本运行时的宿主**能解析协议，却必须先把本仓在本地构建一遍才拿得到 core 与适配器。
  这两个现在与它一同发布：从本版起，`keelbase4j-core` 与 `keelbase4j-springai` 是**对外的 API 面**。
  其余四个模块**有意不发布**：`keelbase4j-runtime` 与 `keelbase4j-demo` 是**应用**，而
  `keelbase4j-generator` 与 `keelbase4j-mcp` 是**部署自己拼进去的部件**，不是从仓库里解析来的。
  协议库本身在这一版没有变化。

- **响应信封可以被声明「哪些包原样作答」**，于是一个自带控制器、按自己的形状作答的宿主，不会发现自己的正文被套上
  本运行时的信封。

### 修复

- **生成物的工具名录与链状态不再答匿名调用者。** `GET /ai/tools` 与 `GET /audit/verify` 现在按本运行时的方式加闸；
  普通用户拿到的是拒绝，而不是 `200`。

- **生成物里的撤销在审计链上留一行**，且那条链的状态停在**本运行时认识的调用者**那里 —— 那是那里**每一次别的治理迁移**
  早就在做的事，而撤销那条路一直缺着它。

- **撤销按契约给它自己的取值留痕**，而不是用一个**合法但泛化**的取值。

- **适配器把确认令牌留在调用方那一侧，并拒掉形状不对的工具参数**，而不是拿空参数去跑那次调用。

- **多步 runner 的条件放在 bean 方法上。** 挂在自动配置**类**上时，它们的求值早于别的配置贡献的 chat client 存在，
  于是 runner 在一个**什么都不缺**的上下文里**一声不响地缺席**。

## [0.1.1] - 2026-10-05

**English**

A version that matches what this repository says. Content kept landing after the `0.1.0` tag while the
version number stayed where it was, so the number no longer described the tree it was cut from; this
release moves the number to the content.

What is published is unchanged: the parent pom and `cn.com.keelbase:keelbase4j-protocol`, the artifact
a generated application resolves. For the protocol library this release is a **version update only** —
its public API and its compiled classes are identical to `0.1.0`'s, which is measured rather than
assumed: the two published jars carry the same 31 entries, and the only differences are the version
strings in the manifest and the embedded pom. (An earlier version of this note, and the tag message it
was written for, claimed the release carried the PostgreSQL migrations the published `0.1.0` lacked.
It does not: those migrations live in `keelbase4j-core`, which this repository does not publish. The
claim was taken from a roadmap note without being checked, and is corrected here.)

What the repository itself gained since `0.1.0` lives in modules that are **not** published — an
embeddable core, tools a server advertises over MCP, a third SQL dialect, two-person approval for
high-impact actions — and is listed below.

### Added

- **The runtime can be embedded in a host.** It is split into `keelbase4j-core` — an embeddable core
  holding the trust loop, the governance surface and the security chain — and `keelbase4j-runtime`, a
  thin application over it. The core assembles itself through one auto-configuration, and a host's own
  security chain, error handling and identity source coexist with the runtime's rather than displacing
  it. Its configuration classes were renamed to names that cannot collide with a host's.
- **Tools a server advertises** (MCP) are governed exactly like the ones compiled in.
- **A third dialect.** The core ships PostgreSQL migrations beside the H2 and MySQL ones, and a
  generated application carries the driver and the Flyway module it needs. A test applies them and
  runs `ddl-auto=validate` against a real PostgreSQL, rather than reading them.
- **Two-person approval.** A high-impact action is written as a durable row and waits for somebody
  other than the person who asked for it; the write then runs as that person, not as the approver.
  Answers are taken at `approve-by`, and an approved execution that died can be asked for again at
  `retry-execution`.
- **A write is claimed before it runs**, so two identical calls cannot both perform the action. A
  claim whose lease has run out is taken again, so an attempt that died is not a permanent dead end.
- **Policy a deployment can replace** — the rule source, the row range and the department tree become
  defaults, which is what delivery tier B was built to allow.

### Changed

- **A refusal is an event.** It gets an audit line; a revocation reaches the chain (it previously
  wrote the ledger row and nothing else, so the trace could not say who undid what); and a path no
  handler matches arrives as a 404 in the frozen error-body. A host's own exception handler can no
  longer take the runtime's refusal — the order is declared rather than left to registration order.
- **A tool's description carries no governance metadata.** A description reaches a model verbatim, so
  the risk level is where the verdict belongs and nowhere else. A test reads the tools that actually
  ship — in the runtime and in the generator — because the earlier assertion read a hand-written stub
  and passed while a real description leaked.
- **Every rule that grants a subject counts**, not only the first one seen.
- CI gains a third gate: the bilingual-comment rule is now checked rather than left to a reviewer, and
  the checker tests itself before it judges the tree.

### Fixed

- A repeated call no longer writes a row nothing can revoke.
- A row with no department belongs to no department set, instead of raising at the row gate.
- The capability surface names the module, not one of its entities.
- The spec the generator emits from no longer writes a governance verdict into a tool's description.

**中文**

**一版与仓库版本号一致的发布。** `0.1.0` 那个 tag 之后内容继续落地，而版本号停在原地——于是那个号不再
描述它被裁出来的那棵树；本版把**号**挪到**内容**上。

**发布的东西没有变**：父 pom 与 `cn.com.keelbase:keelbase4j-protocol`——生成物要解析的那个 artifact。
对协议库而言，本版**只是版本号更新**——它的公开 API 与**编译产物**与 `0.1.0` 完全相同，这一点是**实测**的
而不是假定的：两个已发布的 jar 条目数同为 31，差异只有 manifest 与内嵌 pom 里的版本串。（本条目**先前
的版本**、以及它当初为之写的 tag message，声称本版承载了已发布的 `0.1.0` 所缺的 **PostgreSQL 迁移**。
**并没有**：那些迁移住在 `keelbase4j-core`，而本仓**不发布**它。那句话是从一条路线图备注里**转述**来的、
**未经核实**，在此更正。）

仓库自身自 `0.1.0` 以来新增的东西，都在**不发布**的模块里——可嵌入核心 · 服务端经 MCP 宣称的工具 ·
第三种方言 · 高影响动作的双人审批——列在下面。

### 新增

- **运行时可以被嵌进宿主**：拆成 `keelbase4j-core`（可嵌入核心：信任闭环 + 治理面 + 安全链）与
  `keelbase4j-runtime`（薄应用）。核心由**一条自动配置**自装配；宿主自己的安全链、错误处理与身份来源
  与运行时**并存**，而不是被顶掉。库的配置类改了名，换成**不可能与宿主相撞**的名字。
- **服务端宣称的工具**（MCP）与编译进来的那些受**同一种治理**。
- **第三种方言**：core 在 H2 与 MySQL 之外带上 **PostgreSQL** 迁移，生成物带上它需要的驱动与 Flyway 模块。
  有测试对**真的 PostgreSQL** 应用迁移并跑 `ddl-auto=validate`，而不是读一遍。
- **双人审批**：高影响动作写成一条持久行，等**发起人以外的人**；随后这次写**以发起人身份**执行，不是以
  审批人身份。在 `approve-by` 作答；一次已批准但死掉的执行可以在 `retry-execution` 再要一次。
- **写在执行前被认领**：两次相同调用不会都执行。跑完租约的认领可被再次取走，所以**崩溃不再是一条死路**。
- **部署方可替换的策略**：规则源、数据范围与部门树都成为默认值——这正是交付档 B 当初要放行的事。

### 变更

- **拒绝是一个事件**：它有自己的审计行；撤销**进链**（此前只写账本行、别的什么都不写，于是轨迹说不出
  「谁撤的」）；没有处理器接手的路径以**冻结 error-body 的 404** 到达。宿主的全局异常处理器**再也拿不走**
  运行时的拒绝——顺序是**声明的**，不再听凭注册顺序。
- **工具描述不带治理元数据**：描述会被逐字送到模型面前，所以那个结论只该由**风险级**承载。守卫读的是
  **真正发货的工具**（运行时与生成器各一处）——此前那条断言读的是**手写的桩**，于是一条真实描述在泄露、
  它却一路绿着。
- **每一条授予主体的规则都算数**，不只是最先看到的那条。
- CI 多一道门：**注释的双语规则**改为受检，而不是留给评审人；且检查器**先自检**、再判全树。

### 修复

- 重复调用不再写下**没有任何撤销路径**的行。
- 没有部门的行**不在任何部门集合里**，而不是在行闸上抛错。
- 能力面报的是**模块**名，不是它某个实体的名字。
- 生成器据以发射的 spec，不再把治理结论写进工具描述。

## [0.1.0] - 2026-09-22

**English**

The first release: a KeelBase implementation written in Java, plus the library a generated
application depends on.

### Added

- **The protocol library** (`cn.com.keelbase:keelbase4j-protocol`) — the frozen AI Governance
  Protocol in pure Java, with **no third-party runtime dependency**: canonical JSON, the audit hash
  chain, the delegation token, risk levels, the governance binding, the confirmation lifecycle, and
  the permission/authorization wire contracts. The vendored vectors reproduce on every build, and CI
  diffs that snapshot against the sources it comes from — the contract, at the version this repository
  answers for, plus the main repository's scenario packs — so neither side can move alone.
- **The runtime** (`keelbase4j-runtime`) — a Spring Boot application whose AI operations run only
  inside the trust loop: Identity → Permission → Governance → Confirmation → Audit → Revoke.
  Delegation-token authentication at the request entry; authorization decided by the frozen contracts
  rather than by role rules in the security configuration; an audit hash chain serialized on a
  database row lock; side effects recorded with revoke; and a confirmation that stays decidable after
  the conversation that raised it has ended.
- **The conversation surface** — `/ai/chat` answers in the shape the frontends already read (a
  superset of the reference's, carrying the governance facts alongside the reply), and
  `/ai/chat/stream` (with its `/admin/...` sibling) is the channel the web console uses. That stream
  stays open while a confirmation is undecided, because some decisions are not the client's to make —
  a wait expiring, or one taken on another surface — and this is the only channel that can carry them.
- **The generator** (`keelbase4j-generator`) — a business request becomes an explicit, reviewable spec
  and then real, standalone Spring Boot source: the files are ordinary `.java` that a developer can
  open and edit, they carry their own governance wiring and migrations, and they do not need this
  repository at runtime.
- **The model seam** (`keelbase4j-springai`) — the runtime's planner is replaceable, and this adapter
  is one implementation of it. A planner proposes; the runtime disposes. No provider is bound here,
  and the governance metadata never reaches the model.
- **The demo deployment** (`keelbase4j-demo`) — the runtime with one provider attached, so "the
  runtime, with a model on the seam" is something you can start rather than something described.
- **Verification alongside the code** — the trust loop, changeability, migration and generated-app
  demos, plus an L3 golden path that drives the frontend's own API modules against this runtime, so
  "one frontend, two runtimes" is measured rather than asserted.

### Changed

- Generated projects depend on the published protocol version, which is filtered from this project's
  own version: a release moves both, so the template cannot be one release behind.

### Notes

- **Published to Maven Central**: the parent pom and `keelbase4j-protocol` (with its sources, javadoc
  and the test jar it attaches) — the artifact a generated application resolves. The runtime,
  generator, adapter and demo are a deployment and studio-side tooling; they opt out of deployment in
  the `release` profile of their own poms. **[Corrected 2026-10-07: that last clause is not true —
  no module has ever declared `maven.deploy.skip` in its own pom (`git grep deploy.skip v0.1.0` finds
  only a comment). What publishes has always been the *reactor*, and 0.1.2's `release.yml` header now
  says so. The original wording is kept above.]**
- The runtime's conversation store is a **transcript, not memory**: no embeddings, no retrieval, no
  memory policy.

**中文**

首次发布：用 Java 写的一份 KeelBase 实现，以及生成物所依赖的那个库。

### 新增

- **协议库**（`cn.com.keelbase:keelbase4j-protocol`）——冻结的 AI 治理协议，纯 Java、**零第三方运行时依赖**：
  规范化 JSON、审计哈希链、委托令牌、风险级、治理绑定、确认生命周期，以及权限/授权的 wire 契约。
  随仓快照的向量每次构建都复现，CI 还会与主仓比对，两边任一方单独移动都会被拦下。
- **运行时**（`keelbase4j-runtime`）——Spring Boot 应用，AI 操作只在信任闭环内执行：
  身份 → 权限 → 治理 → 确认 → 审计 → 撤销。请求入口做委托令牌认证；是否放行由**冻结契约**决定，
  而不是在安全配置里写死角色规则；审计哈希链在数据库行锁上串行；副作用可撤销；确认在提出它的
  对话结束之后**仍可裁决**。
- **对话面**——`/ai/chat` 按前端**已经在读**的形状作答（参照实现的超集，治理事实与回复并列返回）；
  `/ai/chat/stream`（及其 `/admin/...` 兄弟）是 Web 控制台走的那条。这条流在确认未决期间**保持打开**，
  因为有一类决策客户端做不了——等待到期、或别处批的——而这是唯一能把它送达的通道。
- **生成器**（`keelbase4j-generator`）——一句业务请求变成显式可审的 spec，再变成**真实、可独立运行**的
  Spring Boot 源码：文件就是普通 `.java`，能打开能改，自带治理接线与迁移，运行期不需要本仓。
- **模型接缝**（`keelbase4j-springai`）——运行时的规划器可替换，这个适配器是其中一种实现。
  规划器只提议，运行时来裁断；这里不绑任何 provider，治理元数据也不发给模型。
- **演示部署**（`keelbase4j-demo`）——接上一个 provider 的运行时，让「运行时 + 接缝上有个模型」
  成为**能启动**的东西，而不是文档里的一句话。
- **与代码同仓的验证**——信任闭环、变更性、迁移、生成物四个 demo，外加一条 L3 金路径：用**前端自己的**
  API 模块打本运行时，让「一套前端、两个运行时」是**量出来的**而不是宣称的。

### 变更

- 生成物依赖的协议版本改为**从本项目版本过滤而来**：发版时两者一起动，模板不会落后一个版本。

### 说明

- **发布到 Maven Central 的**：父 pom 与 `keelbase4j-protocol`（含 sources、javadoc，以及它附带的
  test jar）——生成物要解析的那个 artifact。运行时、生成器、适配器与 demo 属部署与工作室侧工具，
  在各自 pom 的 `release` profile 里声明不发布。**[2026-10-07 更正：这后半句不成立 ——
  **没有任何模块**在自己的 pom 里声明过 `maven.deploy.skip`（`git grep deploy.skip v0.1.0` 只剩一条注释）。
  发布什么一直是由 **reactor** 决定的，0.1.2 的 `release.yml` 头注已按实况写明。原文保留在上。]**
- 运行时的会话存储是 **transcript，不是 memory**：没有嵌入、没有检索、没有记忆策略。

[0.1.31]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.31
[0.1.30]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.30
[0.1.29]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.29
[0.1.28]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.28
[0.1.27]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.27
[0.1.26]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.26
[0.1.25]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.25
[0.1.24]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.24
[0.1.23]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.23
[0.1.22]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.22
[0.1.21]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.21
[0.1.20]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.20
[0.1.19]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.19
[0.1.18]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.18
[0.1.3]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.3
[0.1.2]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.2
[0.1.1]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.1
[0.1.0]: https://github.com/rain6fish/KeelBase4J/releases/tag/v0.1.0
