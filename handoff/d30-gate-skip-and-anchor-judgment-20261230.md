# 2026-12-30 · B-4① 实现 · B-1 开工判断 · roadmap 回写

Hand-off record for the 2026-12-30 daytime batch. Nothing pushed or merged. `scripts/release-gate.sh`
and this file are local changes in KeelBase4J; `KeelBase-Private/KeelBase4J/roadmap.md` is a local change
in the private repository. Drafted at HEAD `3397f14` (`0.1.28-SNAPSHOT`, CI run `52519528220` 13/13).

2026-12-30 白天批次的交接记录。未推送、未合并。`scripts/release-gate.sh` 与本文件是 KeelBase4J 的本地改动；
`KeelBase-Private/KeelBase4J/roadmap.md` 是私库的本地改动。写作时 HEAD `3397f14`（`0.1.28-SNAPSHOT`，
CI run `52519528220` 13/13）。

## Item 1 — `release-gate.sh` states how much was not verified

### What changed

`scripts/release-gate.sh`:

- The closing line is now `═══ Release Gate: PASS|FAIL（N pass / M fail / K 道门未验）═══`, followed by a
  breakdown of `K`: `凭据缺失 a · 条件不满足 b`, then one named line per skipped gate
  (`↷ [凭据缺失] … — …` / `↷ [条件不满足] … — …`). Zero skips are stated, not implied by silence.
- New `skip()` records a gate that did not run, with the kind of reason. Only `credential` (no model
  key) and `condition` (no Docker, no sibling checkout) are accepted; an unknown kind exits 2, so a typo
  cannot be silently folded into one of the two counts.
- Wired: the two adapter demos (credential; also when `LLM_ENV=1` but `DEEPSEEK_API_KEY` is empty, which
  previously would have run and failed), the PostgreSQL demo (condition), the three cross-repository
  object-key comparisons (condition).
- `note_tests()` reads the surefire counts out of the transcript the conformance gate already captured:
  totals from the per-module `Tests run: … Skipped: N` lines, names from the per-class `… -- in <class>`
  lines, and prints them as `测试：Tests run X / Skipped Y —— 跳过 ≠ 验过。` plus one line per class that
  skipped. A failed or early-stopped `mvn verify` prints `未采集到 surefire 汇总 … 本次未验` instead of
  silence.
- `--self-test` runs only the accounting (no Maven, no sibling checkout, seconds), following the
  `--self-test` idiom of the other gates in this repository.

Header comment gained claim 10 in the English block and its Chinese counterpart; the usage and output
lines name `--self-test` and the new summary.

### Red first, then green

- Red: with `self_test` and its dispatch added but `skip()` / `render_summary()` / `note_tests()` still
  undefined, `bash scripts/release-gate.sh --self-test` printed
  `line 186: skip: command not found` and exited `127`.
- Green after the implementation: 9/9 checks pass (`self-test: PASS（9 项）`), covering the three-number
  headline, the credential/condition split, both categories being named, surefire totals and skipped
  class names from a fixture, the zero-skip wording, and the unknown-category refusal.

### Full run on this machine (exit 0)

`bash scripts/release-gate.sh` → `═══ Release Gate: PASS（17 pass / 0 fail / 6 道门未验）═══`,
`未验 6 道门 —— 凭据缺失 2 · 条件不满足 4`, followed by the six named gates. The test line read
`测试：Tests run 613 / Skipped 9 —— 跳过 ≠ 验过。` and named three classes that had been skipping
silently until now:

- `cn.com.keelbase.coretest.PostgresMigrationTest` — 1
- `cn.com.keelbase.coretest.ReadFaceTenantIsolationTest` — 7
- `cn.com.keelbase.runtime.ClaimReleaseCrossProcessTest` — 1

Those nine skips are the evidence this item exists for: before the change the run said only `17 pass /
0 fail` and nothing about them.

### Why the nine skipped (follow-up, same day)

All nine sit in three classes carrying the same class-level guard,
`@EnabledIfEnvironmentVariable(named = "KEELBASE_PG_URL", matches = ".+")`. `KEELBASE_PG_URL` was unset in
this run, so JUnit reports every method of each class as skipped — the counts match the method counts
exactly:

| Class | Skipped | Methods | What it needs PostgreSQL for |
|---|---|---|---|
| `cn.com.keelbase.coretest.PostgresMigrationTest` | 1 | 1 | applies `postgresql/V*.sql` to a real PG and validates the entities against it |
| `cn.com.keelbase.coretest.ReadFaceTenantIsolationTest` | 7 | 7 | two-tenant read-face isolation over real roles and SQL |
| `cn.com.keelbase.runtime.ClaimReleaseCrossProcessTest` | 1 | 1 | two child JVMs sharing one PG; an in-memory H2 cannot be shared across processes |

CI covers only the first: the `postgres-dialect` job supplies `KEELBASE_PG_URL` (`.github/workflows/ci.yml:290`)
and filters the run to `-Dtest=PostgresMigrationTest` (`:326-329`). The other two classes are skipped in
every CI job — the conformance legs carry no `KEELBASE_PG_URL`, and no other workflow or script supplies
one (checked across `.github/`, `scripts/`). The job's own comment at `:249` cites the runtime module's
guarded tests as a reason not to share the database, but no job was added for them, so those 8 assertions
run nowhere unless a person exports the variable and runs them by hand. This is a pre-existing coverage
gap that the new summary makes visible; this task did not change it.

### Run on a real PostgreSQL (follow-up, same day)

A local `postgres:17` container (Docker, host port 55432, one database per class) with
`KEELBASE_PG_URL` / `KEELBASE_PG_USER` / `KEELBASE_PG_PASSWORD` set:

- `mvn -pl keelbase4j-core -am test -Dtest=ReadFaceTenantIsolationTest` →
  `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS (28 s total).
- `mvn -pl keelbase4j-runtime -am test -Dtest=ClaimReleaseCrossProcessTest` →
  `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS (70 s total; the test itself 63.58 s,
  including the two child JVMs and eight rounds).

So the nine skips are environmental only: both classes are healthy and pass when something supplies the
URL. The gap is coverage, not correctness — CI supplies it only to `PostgresMigrationTest`.

### Disposition of the gap (2026-12-30, after the run)

The user ruled "wire them into CI". A concurrent session (`d30-4j-ci-gap`, started by the same parent)
already had the change in flight in this checkout — a `postgres-guarded` job with one database per class,
`check-surefire-ran.sh` factored out of the dialect job, and the header claims updated — so this session
did not write `ci.yml`. Read-only review of that diff: YAML parses (12 jobs), the per-class databases and
filters match what the local run proved, and the surefire guard is equivalent to the dialect job's inline
one. One finding was sent to that session: header claim 11 says "the only job that starts the runtime",
which is not true — the conformance legs' runtime-module `@SpringBootTest`s boot `KeelBase4JApplication`
in-process too; the accurate claim is "boots it in separate processes" (the two child JVMs). The first CI
run remains unverified until the change is pushed.

### Not covered

- The three environment-gated families are the ones counted. `demo-golden-path.sh` and
  `demo-pm-reference.sh` are not counted: they are out of the gate by decision, not skipped by this run.
- `HOST_ENV=1` with a missing KeelBase-Vue-Pro checkout still FAILs rather than skips: an explicitly
  requested comparison that cannot run is a failure, not an unverified dimension.

## Item 2 — B-1 (chain-tail anchor signing/verification): can it start now?

### Judgment

**No code should be started yet, and the framing "external signer vs BouncyCastle" is one question too
wide.** Three facts narrow it:

1. **The runtime must not sign.** The vendored schema (`conformance/vectors/schemas/v1/audit-chain-anchor.schema.json`)
   says publishing and receiving the record are the deployer's obligation, off-domain ("a self-held
   anchor is an empty promise"), and `README.md:409-412` repeats that the private key never enters a
   serving container. A runtime route that signs would contradict both. The runtime already prints the
   **signable subset** (`ChainAnchorService.payload`, `:124`; `-Dkeelbase.anchor.command=payload`).
2. **Verification is fully specified and cheap to reach.** `rootDigest` is
   `sha256(canonicalJSON({period, date, observedAt, chains}))`, and `sm2` is the SM2-with-SM3 signature
   over that digest's UTF-8 bytes (schema `:88-107`). The repository already has the canonical encoder and
   an SM2 verifier that shells out to host `openssl` (`keelbase4j-protocol/.../Sm2Verifier.java:17-28`,
   zero third-party dependencies), plus the tail comparison (`ChainAnchorService.compare`, `:137`). So the
   only genuinely open choice is **the verification carrier**, not who signs.
3. **Nothing frozen to reproduce.** The contract snapshot carries the anchor's schema and a sample only —
   no behaviour vector (`conformance/vectors/README.md:56`). Hard rules 1 and 2 put the vector first, in
   the contract repository, and this repository only consumes. Implementing verification here without a
   vector would add behaviour no frozen file proves.

### Options

| Option | Shape | Verdict |
|---|---|---|
| A. External `openssl` verification (recommended) | Reuse `Sm2Verifier`, recompute `rootDigest`, compare tails via `ChainAnchorService.compare`; expose it as a service/CLI result, not a new wire route (the contract defines no endpoint) | No new dependency; consistent with the evidence-package verifier; keeps the hard-rule-5 line intact. Needs a contract-side vector. |
| B. BouncyCastle behind a protocol SPI | In-process SM2 verification, `bcprov` in `core` only, protocol keeps the interface | Allowed by the *letter* of hard rule 5, but adds a third-party dependency to every generated app and to the supply-chain scan; buys in-process verification (no host `openssl`) |
| C. BouncyCastle inside `keelbase4j-protocol` | — | **Ruled out** — violates hard rule 5 |
| D. Signing inside the runtime | — | **Ruled out** — contradicts off-domain publication and the private-key-outside rule |

### What unblocks B-1

1. A decision that the runtime implements **verification only**, carrier A (or B with the dependency
   accepted in `core`).
2. A behaviour vector for the anchor in the contract repository (valid signature verifies; tampered
   `rootDigest`/`observedAt`/tails fail; absent signature is `NOT_CHECKED`), then a snapshot refresh.
3. A product decision on where the verdict surfaces (service API vs CLI), since no endpoint is defined.

Until 1 and 2 land, the honest next artefact is a decision memo, not code.

## Item 3 — roadmap write-back

`KeelBase-Private/KeelBase4J/roadmap.md`, the 2026-12-29 `v0.1.27` section: appended a
`〔2026-12-30 correction: …〕` clause to both the English and the Chinese paragraph, preserving the
original text. It records that `3397f14` opens `0.1.28-SNAPSHOT` and its CI run `52519528220` is 13/13
(all jobs enumerated with `gh run view --json jobs`), so the by-design post-release red no longer applies;
the `v0.1.28` candidate list holds 9 items (0/6/3), with only `B-1` and `B-4①` standing — `B-4①`
implemented on 2026-12-30 — and the other seven waiting on named triggers. The `v0.1.27` release itself
(tag `070c93b0` → `6f6a343`, release run `52509905712`) was already recorded there and was not rewritten.

---

## 中文

### 项 1 —— `release-gate.sh` 说出这次有多少没验

改动在 `scripts/release-gate.sh`：

- 收尾行改为 `═══ Release Gate: PASS|FAIL（N pass / M fail / K 道门未验）═══`，随后拆出 `K` 的构成
  `凭据缺失 a · 条件不满足 b`，并逐条点名跳过的门（`↷ [凭据缺失] …` / `↷ [条件不满足] …`）。零跳过也明说。
- 新增 `skip()`：记录一道没跑的门及其原因类别。只认 `credential`（无模型 key）与 `condition`
  （无 Docker、无兄弟检出）；未知类别直接 exit 2，打错字不会被静默并进两个计数之一。
- 接线：两个适配器 demo（凭据；另含 `LLM_ENV=1` 但 `DEEPSEEK_API_KEY` 为空的情形 —— 此前会真跑然后失败）、
  PostgreSQL demo（条件）、三道跨仓对象键比对（条件）。
- `note_tests()` 从 Conformance 已捕获的输出里读 surefire：总量取自按模块的 `Tests run: … Skipped: N` 行，
  类名取自按类的 `… -- in <class>` 行；打印 `测试：Tests run X / Skipped Y —— 跳过 ≠ 验过。`，并逐类点名。
  `mvn verify` 未跑到测试时明说「未采集到 surefire 汇总 …… 本次未验」，而不是沉默。
- `--self-test` 只跑这层计账（不起 Maven、不碰兄弟检出、几秒），与仓里其它门禁的自检同一个惯例。

头注英文块新增第 10 条、中文块对应；用法与输出行也写明 `--self-test` 与新汇总。

**先红后绿**：只加 `self_test` 与分派、尚未实现三个函数时，`bash scripts/release-gate.sh --self-test`
报 `line 186: skip: command not found`、退出 `127`；实现后 9/9 通过。

**本机整跑（exit 0）**：`bash scripts/release-gate.sh` → `═══ Release Gate: PASS（17 pass / 0 fail / 6 道门未验）═══`，
`未验 6 道门 —— 凭据缺失 2 · 条件不满足 4`，逐条点名六道门。测试行读作
`测试：Tests run 613 / Skipped 9 —— 跳过 ≠ 验过。`，并点名三个此前静默跳过的类：
`PostgresMigrationTest` 1 条、`ReadFaceTenantIsolationTest` 7 条、`ClaimReleaseCrossProcessTest` 1 条。
这 9 条正是本条存在的理由：改动前这次运行只说「17 pass / 0 fail」，对它们一字未提。

**这 9 条为什么跳过（同日跟进）**：它们全在三个类里，带同一个类级守卫
`@EnabledIfEnvironmentVariable(named = "KEELBASE_PG_URL", matches = ".+")`。本次运行 `KEELBASE_PG_URL`
未设，于是 JUnit 把每个类的每个方法都报成 skipped —— 计数与方法数逐一吻合：
`PostgresMigrationTest` 1/1（把 `postgresql/V*.sql` 应用到真 PG 并让实体校验 schema）、
`ReadFaceTenantIsolationTest` 7/7（两租户读面隔离，靠真角色与 SQL）、
`ClaimReleaseCrossProcessTest` 1/1（两个子 JVM 共用一个 PG；内存 H2 无法跨进程共享）。

CI 只覆盖第一个：`postgres-dialect` job 提供 `KEELBASE_PG_URL`（`ci.yml:290`）并把运行过滤为
`-Dtest=PostgresMigrationTest`（`:326-329`）。另外两类在**每个** CI job 里都被跳过 —— conformance 两条腿
没有 `KEELBASE_PG_URL`，其它工作流与脚本也没有提供（已在整个 `.github/`、`scripts/` 内核对）。job 注释
`:249` 把 runtime 模块那批受守卫的测试当作「不共用数据库」的理由，但从没为它们加过 job，故这 8 条断言
除非有人手工导出变量去跑，否则哪儿都不跑。这是新汇总照出来的**既有覆盖缺口**，本任务没有改动它。

**在真 PostgreSQL 上实跑（同日跟进）**：本机 `postgres:17` 容器（Docker，宿主端口 55432，每个类一个独立库），
设好 `KEELBASE_PG_URL` / `KEELBASE_PG_USER` / `KEELBASE_PG_PASSWORD` 后：

- `mvn -pl keelbase4j-core -am test -Dtest=ReadFaceTenantIsolationTest` →
  `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS（全程 28 s）。
- `mvn -pl keelbase4j-runtime -am test -Dtest=ClaimReleaseCrossProcessTest` →
  `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS（全程 70 s；用例本身 63.58 s，
  含两个子 JVM 与八轮）。

故九条跳过纯粹是环境原因：两个类都是健康的，只要有东西提供 URL 就能通过。缺口在**覆盖**，不在正确性 ——
CI 只把 URL 给了 `PostgresMigrationTest`。

**缺口的处置（2026-12-30，实跑之后）**：用户裁「接进 CI」。同一父会话派生的并发会话 `d30-4j-ci-gap` 已在
本检出里做同一件事 —— 新增 `postgres-guarded` job、每类一个独立库、把 dialect job 的内联 surefire 判据
抽成 `check-surefire-ran.sh`、并改了头注 —— 故本会话**不写** `ci.yml`。只读复核其 diff：YAML 可解析
（12 个 job）、每类独立库与过滤器与本机实跑所证明的一致、surefire 守卫与原内联版等价。向其提了一处发现：
头注第 11 条写「the only job that starts the runtime」不成立 —— conformance 两条腿的 runtime 模块
`@SpringBootTest` 同样在进程内启动 `KeelBase4JApplication`；准确说法是「在独立进程里启动它」（两个子 JVM）。
该改动推送后的首轮 CI 仍属未验证项。

**未覆盖**：只统计三个环境条件族。`demo-golden-path.sh` 与 `demo-pm-reference.sh` 不计 —— 它们按决定不在
门禁内，不是「本次跳过」。`HOST_ENV=1` 但缺宿主检出仍判 FAIL（显式要求的比对跑不了是失败，不是「未验」）。

### 项 2 —— B-1 能不能开工

**现在不应动代码，且「外签 vs BouncyCastle」这个提法宽了一格。** 三个事实把它收窄：

1. **运行时不得签名。** vendored schema（`conformance/vectors/schemas/v1/audit-chain-anchor.schema.json`）
   写明发布与接收是部署方的义务、在信任域外（「自持锚是空心承诺」），`README.md:409-412` 也写明私钥不进服务容器。
   运行时已在打印**可签名子集**（`ChainAnchorService.payload:124`、`-Dkeelbase.anchor.command=payload`）。
2. **验签已被写死、够得着。** `rootDigest = sha256(canonicalJSON({period,date,observedAt,chains}))`，
   `sm2` 是对该摘要 UTF-8 字节的 SM2-with-SM3 签名（schema `:88-107`）。仓里已有规范化编码与走宿主
   `openssl` 的 SM2 验签（`Sm2Verifier.java:17-28`，协议模块零依赖），以及链尾比对
   （`ChainAnchorService.compare:137`）。所以真正待裁的是**验签载体**，不是「谁来签」。
3. **没有可复现的冻结件。** 契约快照只有 schema 与样例，没有该成员的行为向量
   （`conformance/vectors/README.md:56`）。硬规则 1、2 要求向量先在契约仓落地，本仓只消费；没有向量就实现，
   等于加一段没有冻结文件证明的行为。

选项：A 外签式验签（复用 `Sm2Verifier` + 重算 `rootDigest` + 比对链尾，结果走服务/CLI，不新增 wire 路由）——
推荐，零新依赖；B BouncyCastle 放在 `core`、协议模块只留 SPI —— 合硬规则 5 的字面，但每个生成应用多一份三方依赖；
C 把 BouncyCastle 放进 `keelbase4j-protocol` —— 违反硬规则 5，排除；D 运行时内签名 —— 与域外发布、私钥不进容器
冲突，排除。

开工前提：① 裁定「只实现验签」并选定载体（推荐 A）；② 契约仓补该成员的行为向量并刷新快照；③ 裁定结论从哪里
露出（服务 API 还是 CLI —— 契约没有定义端点）。①② 未落地前，下一步产物应是决定单，不是代码。

### 项 3 —— roadmap 回写

`KeelBase-Private/KeelBase4J/roadmap.md` 的 2026-12-29 `v0.1.27` 节：给英文段与中文段各追加一段
`〔2026-12-30 更正：…〕`，原文保留。记录 `3397f14` 开 `0.1.28-SNAPSHOT`、其 CI run `52519528220` 为 13/13
（`gh run view --json jobs` 逐 job 枚举），故发版后「按设计红」不再成立；`v0.1.28` 候选 9 条（0/6/3），
常态只有 `B-1` 与 `B-4①`（后者已于 2026-12-30 落地），其余七条挂触发条件。`v0.1.27` 发布本身
（tag `070c93b0` → `6f6a343`、Release run `52509905712`）原本就在该节，未改写。

### 边界

- 未推送、未合并、未打 tag；未改 pom、CHANGELOG、发布页。
- 本批只改了 `scripts/release-gate.sh`、本文件，以及私库 `roadmap.md`。
