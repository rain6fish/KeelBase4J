# 2026-12-30 second batch — CI coverage for the guarded classes, roadmap re-check, skipped-number reading

Hand-off record. Nothing pushed or merged. Drafted at `50f5519` (`0.1.28-SNAPSHOT`, main clean
before this batch). Companion decision memo: `handoff/b1-decision-20261230.md`.

2026-12-30 第二批的交接记录。未推送、未合并。写作时 `50f5519`（`0.1.28-SNAPSHOT`，本批开始前工作区干净）。
配套决定单：`handoff/b1-decision-20261230.md`。

## Item 1 — the eight guarded assertions now run in CI

### What was true before

`ReadFaceTenantIsolationTest` (7 methods) and `ClaimReleaseCrossProcessTest` (1 method) carry the same
class-level `@EnabledIfEnvironmentVariable(named = "KEELBASE_PG_URL", matches = ".+")` as
`PostgresMigrationTest`. The only job that sets the variable is `postgres-dialect`, and its run is
filtered to `-Dtest=PostgresMigrationTest`; the conformance legs set no database variable. So in every
CI run, both classes were reported skipped and the build stayed green — a guard nobody opened.

### What changed

- **New job `postgres-guarded`** (`.github/workflows/ci.yml`, after `postgres-dialect`): its own
  PostgreSQL 17 service, one database per class (`keelbase_readface`, `keelbase_claimrace`, created
  with `docker exec … psql -c 'create database …'`), then two Maven runs — core for
  `ReadFaceTenantIsolationTest`, runtime for `ClaimReleaseCrossProcessTest` — each followed by a
  surefire assertion. Two databases rather than one because the cross-process class expects to own
  the database it races on.
- **New `scripts/check-surefire-ran.sh <report.xml> <class> [heading]`**: reads
  `tests/skipped/failures/errors` out of the surefire XML, prints them, writes them to the step
  summary when `GITHUB_STEP_SUMMARY` is set, and fails when the report is absent, unreadable, has
  zero tests, or any skip/failure/error. `postgres-dialect` now calls it too, replacing its inline
  copy of the same logic (the heading stays `PostgreSQL dialect`).
- **Header claims updated**: new item 11. `What green does not mean` no longer says "no job starts
  the runtime application" — `postgres-guarded` starts it twice as a server (random port, SERVLET)
  and calls the release service directly; it still serves no HTTP and attaches no provider. The
  dialect job's comment now points at the new job instead of implying the two classes run nowhere.

### Can it run in CI — yes, and this was checked, not assumed

`ClaimReleaseCrossProcessTest` is not a separate harness: it launches two child JVMs from
`System.getProperty("java.class.path")` (the classpath surefire hands the test JVM, test classes
included) and runs `CrossProcessReleaseHarness.main`, which boots the real application with
`WebApplicationType.SERVLET` and `--server.port=0`. The children inherit the job's environment, so
they read the same `KEELBASE_PG_URL` / `KEELBASE_PG_USER` / `KEELBASE_PG_PASSWORD`. Nothing in the
class is OS-specific beyond `java.exe` vs `java`, which it already handles.

Local run against a real `postgres:17` container (Docker, port 55433, two databases):

| Command | Result |
|---|---|
| `mvn -B -ntp -pl keelbase4j-core -am test -Dtest=ReadFaceTenantIsolationTest -Dsurefire.failIfNoSpecifiedTests=false` | `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0`, 18.57 s; build 23 s |
| `mvn -B -ntp -pl keelbase4j-runtime -am test -Dtest=ClaimReleaseCrossProcessTest -Dsurefire.failIfNoSpecifiedTests=false` | `Tests run: 1 … Skipped: 0`, 63.44 s; 8 rounds, two child JVMs, winners 3/5, elapsed 45.6 s; build 1:12 |

Expected CI cost: the job adds roughly 4–6 minutes (two Maven runs; the cross-process one is ~1
minute of test time). Logs kept in the side-session notes folder: `b1-readface.log`,
`b1-crossprocess.log`.

The script was exercised on both real reports and on three fixtures (missing file, a `skipped="1"`
report, a `tests="0"` report): pass, pass, exit 1, exit 1, exit 1, with the step summary written on
the passing run.

### Verified / not verified

- `python -c "yaml.safe_load(...)"` parses the workflow; the job list and step names read as
  intended. `bash -n` on the new script; no shellcheck on this machine.
- **Not verified**: the new job has not executed on GitHub. Nothing pushed.
- `scripts/release-gate.sh` was not re-run end to end (this batch touched CI YAML, docs and the new
  script; the gate's own self-test was untouched).

## Item 4 — roadmap re-check (private repository, read only)

`KeelBase-Private/KeelBase4J/roadmap.md:12,14` (the 2026-12-30 correction clause) was checked
against today's readings:

- CI run `52519528220` is `head=3397f14`, `conclusion=success`, 13 of 13 jobs success
  (`gh run view --json jobs`, counted, not eyeballed). **Recorded and true.**
- Candidate list = 9 items (0 / 6 / 3): matches `handoff/v0128-candidates-20261229.md` §5.
  **Recorded and true.**
- `3397f14` opens `0.1.28-SNAPSHOT`: matches `pom.xml`.

Three things the clause does not say, or says in a way that now misleads:

1. **"only two are standing: B-1 … and B-4①, implemented on 2026-12-30"** is self-contradictory:
   a finished item is not standing. The real standing set is `B-1` **plus `B-4②`** — the second half
   of B-4 (the SM2 verifier's dependence on host `openssl`), which the roadmap never names. `B-4①`'s
   completion closes the counting half only.
2. **B-4① exposed a new B-class gap that no roadmap line carries**: the eight guarded assertions of
   item 1 ran in no CI job. Found and fixed on 2026-12-30 (this batch). The roadmap should carry it,
   with the fix.
3. **B-1's next step changed today**: the memo `handoff/b1-decision-20261230.md` narrows it to
   three decisions (carrier A/B, surface CLI/API, pair with B-4②) plus a contract-side vector. The
   roadmap's "first needs an ADR-level choice … and has no contract-side behaviour vector yet" is
   still true, but "choice between an external signer and BouncyCastle" is the too-wide framing the
   memo retires: the runtime does not sign.

Not a discrepancy: `main` now also carries two local unpushed commits (`9ea0b6d`, `50f5519`); the
roadmap clause speaks about `3397f14` and remains correct as written.

## Item 5 — how to read the skipped numbers

New `docs/verification-and-skipped-tests.md` (bilingual, English block then Chinese block): the two
summary lines verbatim, the two gate-skip categories with what each holds on a default machine, the
table of classes that skip and why (`KEELBASE_PG_URL` ×3 classes = 1 + 7 + 1 methods; `Sm2VerifierTest`
×2 methods without `openssl`), the two runtime classes that **never skip** but only measure
PostgreSQL when the variable is set (`ClaimReleaseConcurrencyTest`, `ClaimReleaseCrossRaceTest` —
so a low `Skipped` is not dialect coverage), and the exact commands to make all four run locally.
`README.md` and `README.zh-CN.md` gained a pointer under the "green CI badge" section.

---

## 中文

（要点同上，逐项对应。）

### 项 1 —— 8 条受守卫的断言现在在 CI 里跑

改动前：`ReadFaceTenantIsolationTest`（7 条）与 `ClaimReleaseCrossProcessTest`（1 条）带着与
`PostgresMigrationTest` 相同的类级 `KEELBASE_PG_URL` 守卫；唯一提供该变量的 `postgres-dialect` 又把运行过滤成
只跑 `PostgresMigrationTest`，conformance 两条腿不提供变量 —— 于是这两个类每轮都被记成 skipped，构建照绿。

改动：新增 `postgres-guarded` job（自己的 PostgreSQL 17 service，每个类一个库
`keelbase_readface` / `keelbase_claimrace`，两个 Maven 运行各跟一道 surefire 断言）；新增
`scripts/check-surefire-ran.sh`（读 tests/skipped/failures/errors，写 step summary，缺报告/读不出/零测试/有跳过
均失败），`postgres-dialect` 也改调它，删掉同一套内联逻辑；头注新增第 11 条，「绿灯不意味着什么」不再说「没有
作业启动运行时应用」—— `postgres-guarded` 会把应用当服务起两遍（随机端口、SERVLET）、直接调释放服务，但仍不对外
提供 HTTP、不接任何 provider。

能不能在 CI 里跑：能，且是核过的。该测试用 surefire 交给测试 JVM 的 `java.class.path` 起两个子 JVM，子进程继承
job 环境变量，`CrossProcessReleaseHarness` 以 SERVLET + `--server.port=0` 引导真实应用；除 `java.exe`/`java` 外
无平台相关代码。本机对真 `postgres:17` 实测：租户隔离 7/7（18.57 s）、跨进程 1/1（63.44 s，8 轮，两个子 JVM，
赢家 3/5）。预计 CI 该 job 增加约 4–6 分钟。

未验：新 job 尚未在 GitHub 上跑过（未推送）；`release-gate.sh` 未整跑（本批只动 CI YAML、文档与新脚本）。

### 项 4 —— roadmap 只读再核

`roadmap.md:12,14` 的两处读数核对为真：CI run `52519528220` 的 `head=3397f14`、13/13 全 success（逐 job 计数）；
候选 9 条（0/6/3）与 `v0128-candidates-20261229.md` §5 一致；`3397f14` 开 `0.1.28-SNAPSHOT` 与 pom 一致。

三处需要改：① 「常态只有两条：B-1 以及 B-4①（已落地）」自相矛盾——落地的不是常态项；真正的常态是 `B-1` 加
`B-4②`（SM2 验签依赖宿主 `openssl` 的那一半），roadmap 从未点名；② B-4① 暴露的新缺口（项 1 那 8 条断言在任何
CI job 里都没跑）没有任何 roadmap 行承载，应在本次修复后补记；③ B-1 的下一步今天变了：决定单已把「外签 vs
BouncyCastle」收窄成三个待裁（载体 A/B、露出方式、与 B-4② 合并裁）加契约侧向量。

### 项 5 —— skipped 数的读法

新增 `docs/verification-and-skipped-tests.md`（双语）：两行汇总原文、两类门跳过各自装了什么、会跳过的类与原因表
（`KEELBASE_PG_URL` 三个类 1+7+1；无 `openssl` 时 `Sm2VerifierTest` 2 条）、两个**从不跳过**但只在设了变量时才量
PostgreSQL 的运行时类（`ClaimReleaseConcurrencyTest`、`ClaimReleaseCrossRaceTest` —— 故 `Skipped` 小不等于方言
覆盖）、以及本机让四者都跑起来的确切命令。`README.md` 与 `README.zh-CN.md` 的绿灯段各加了指针。

### 边界

- 未推送、未合并、未打 tag；未改 pom、CHANGELOG、版本线。
- 本批改动：`.github/workflows/ci.yml` · `scripts/check-surefire-ran.sh`（新）·
  `docs/verification-and-skipped-tests.md`（新）· `README.md` · `README.zh-CN.md` ·
  `handoff/b1-decision-20261230.md`（新）· 本文件。

### Cross-session (2026-12-30)

Two sibling sessions touched this checkout while this batch was in flight. One (`7bb8d23`) ran the same
two classes on its own `postgres:17` container (host port 55432) and committed the result to
`handoff/d30-gate-skip-and-anchor-judgment-20261230.md` — an independent second run, same outcome.
The other (`5da9200`) reviewed this batch's in-flight `ci.yml` diff read-only and raised one finding:
header claim 11 said "the only job that starts the runtime", which the conformance legs' runtime-module
`@SpringBootTest`s already do in-process. A first reword to "the only job whose tests start the
application as a server" was **also wrong** — those tests use `webEnvironment = RANDOM_PORT` and call
the endpoints with `TestRestTemplate` (`AppContractTest`, `AuditLogReadTest`, …), so they do serve
HTTP. The claim is now **"the only job whose tests run the application in separate OS processes"**,
which is what the two child JVMs do and no other job does. The same review surfaced a pre-existing
error this batch had carried over: `README.md`'s "No job starts the runtime application, serves HTTP
from it" was false for the same reason, and is now stated accurately — the tests do boot it and serve
HTTP in-process; what no job does is run it as a deployment.

### 跨会话（2026-12-30）

本批在途期间，同检出上另有两个兄弟会话动过手。一个（`7bb8d23`）用它自己的 `postgres:17` 容器（宿主端口
55432）跑了同样两个类，并把结果提交进 `handoff/d30-gate-skip-and-anchor-judgment-20261230.md` —— 一次独立的
第二跑，结论相同。另一个（`5da9200`）只读复核了本批在途的 `ci.yml` diff，提了一处：头注第 11 条写「唯一一个
启动运行时的 job」，而 conformance 两条腿的 runtime 模块 `@SpringBootTest` 早已在进程内启动过它。先改成「唯一一个
让测试把应用**当服务**启动的 job」**同样不成立** —— 那些测试用 `webEnvironment = RANDOM_PORT`、并用
`TestRestTemplate` 调端点（`AppContractTest`、`AuditLogReadTest` 等），确实在对外提供 HTTP。现在的说法是
「唯一一个让测试在**独立操作系统进程**里跑应用的 job」—— 这正是两个子 JVM 做的、别的 job 都不做的。这轮复核还照出
本批沿用的一处旧错：`README.md` 原本的「没有作业启动运行时应用、从它对外提供 HTTP」按同一理由就不成立，现已改为
准确表述 —— 测试确实会在进程内把它起起来并发 HTTP；没有作业做的是把它**当部署**跑。
