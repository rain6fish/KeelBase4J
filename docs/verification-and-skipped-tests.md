# Read the release gate's skipped numbers / 怎么读发布门禁的「跳过」数

## English

`bash scripts/release-gate.sh` ends with a summary of two different kinds of non-verification. This
page says what each number counts, and how to make the skipped runs run.

### The two lines

```
═══ Release Gate: PASS（17 pass / 0 fail / 6 道门未验）═══
未验 6 道门 —— 凭据缺失 2 · 条件不满足 4：
  ↷ [凭据缺失] … — …
  …
测试：Tests run 613 / Skipped 9 —— 跳过 ≠ 验过。
```

- **道门未验 (unverified gates)** are whole steps of the gate that did not run, each named on its own
  line with its reason. Only two reasons are accepted, and an unknown one makes the script exit 2
  rather than fold into either count:
  - `凭据缺失` (credential) — no model key. On this machine: the two Spring AI demos
    (`demo-springai.sh`, `demo-springai-task.sh`), skipped whether or not `LLM_ENV=1` is set.
  - `条件不满足` (condition) — no Docker, or no sibling checkout. On this machine: the PostgreSQL
    demo (needs `PG_ENV=1` **and** Docker), and the three cross-repository object-key comparisons
    (need `HOST_ENV=1` **and** a KeelBase-Vue-Pro checkout).
- **Tests run X / Skipped Y** is the surefire total of the conformance gate's `mvn verify`. `Y`
  names classes that decided their conditions were absent; each such class is listed on its own line
  under it. A skip is neither a pass nor a failure, and it exits 0 — which is why it is counted here
  rather than inferred from a green build.

### What can skip, and why

| Class | Methods | Skips when | Needs |
|---|---|---|---|
| `cn.com.keelbase.coretest.PostgresMigrationTest` | 1 | `KEELBASE_PG_URL` is unset | a real PostgreSQL: applies `postgresql/V*.sql` and validates the entities against it |
| `cn.com.keelbase.coretest.ReadFaceTenantIsolationTest` | 7 | `KEELBASE_PG_URL` is unset | a real PostgreSQL: what each read face returns to each kind of reader |
| `cn.com.keelbase.runtime.ClaimReleaseCrossProcessTest` | 1 | `KEELBASE_PG_URL` is unset | a real PostgreSQL: two child JVMs release the same hold at one instant |
| `cn.com.keelbase.protocol.Sm2VerifierTest` | 2 | host `openssl` is absent (or older than 1.1.1) | `openssl` on `PATH`; the verdict without it is `NOT_CHECKED`, never a pass |

Nine skips = the three PostgreSQL classes without a database (1 + 7 + 1). The two `Sm2VerifierTest`
methods do not skip on a machine with `openssl`; there they are counted in `Tests run`.

**A low `Skipped` does not mean the dialect was covered.** Two runtime classes never skip but only
measure PostgreSQL when `KEELBASE_PG_URL` is set — `ClaimReleaseConcurrencyTest` and
`ClaimReleaseCrossRaceTest` run on the embedded H2 otherwise. They are real tests on H2 and only a
PostgreSQL measurement when given one; they never appear in `Skipped`.

**Nothing else is hiding.** A run that cannot find any surefire totals prints
`未采集到 surefire 汇总 …… 本次未验` instead of silence, and the counter reads the exact totals
Maven printed. `demo-golden-path.sh` and `demo-pm-reference.sh` are out of the gate by decision, so
they are not counted as skipped; `HOST_ENV=1` with a missing checkout still FAILs rather than skips.

### Making them run

CI already does all four: `postgres-dialect` runs `PostgresMigrationTest`, `postgres-guarded` runs
the other two PostgreSQL classes, each against its own database, and both jobs re-read the surefire
report so a class that skipped fails the job instead of greening it. Locally, with Docker:

```bash
docker run -d --name kb-pg -e POSTGRES_DB=keelbase -e POSTGRES_USER=keelbase \
  -e POSTGRES_PASSWORD=keelbase -p 5432:5432 postgres:17
export KEELBASE_PG_URL=jdbc:postgresql://localhost:5432/keelbase
export KEELBASE_PG_USER=keelbase KEELBASE_PG_PASSWORD=keelbase

mvn -B -ntp -pl keelbase4j-core -am test -Dtest=PostgresMigrationTest,ReadFaceTenantIsolationTest \
  -Dsurefire.failIfNoSpecifiedTests=false
mvn -B -ntp -pl keelbase4j-runtime -am test -Dtest=ClaimReleaseCrossProcessTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```

`ClaimReleaseCrossProcessTest` starts two child JVMs on the classpath surefire hands it, so it runs
under `mvn test` like any other class — it is not a separate harness. It needs a database both
processes can reach, which an in-memory H2 cannot be, hence the guard. Allow about a minute: two
real application starts plus eight rounds.

## 中文

`bash scripts/release-gate.sh` 的收尾会报出两类不同的「没验」。这一页说清每个数数的是什么，以及怎么让被跳过
的那些跑起来。

### 那两行

```
═══ Release Gate: PASS（17 pass / 0 fail / 6 道门未验）═══
未验 6 道门 —— 凭据缺失 2 · 条件不满足 4：
  ↷ [凭据缺失] … — …
  …
测试：Tests run 613 / Skipped 9 —— 跳过 ≠ 验过。
```

- **道门未验** 是整个 gate 里没跑的步骤，逐条点名并给出原因。只认两种原因，未知原因会让脚本 exit 2，而不是
  被并进两个计数之一：
  - `凭据缺失` —— 没有模型 key。本机上即两个 Spring AI demo（`demo-springai.sh`、
    `demo-springai-task.sh`），无论 `LLM_ENV=1` 与否都会跳过。
  - `条件不满足` —— 没有 Docker，或没有兄弟检出。本机上即 PostgreSQL demo（需 `PG_ENV=1` **且** Docker），
    以及三道跨仓对象键比对（需 `HOST_ENV=1` **且** KeelBase-Vue-Pro 检出）。
- **Tests run X / Skipped Y** 是 conformance 那道 `mvn verify` 的 surefire 总数。`Y` 点名的是自己判定
  条件不满足的类，逐类各一行。跳过既不是通过也不是失败，且它以 0 退出 —— 所以要在这里数出来，而不是从绿色构建
  里去猜。

### 什么会跳过、为什么

| 类 | 方法数 | 何时跳过 | 需要什么 |
|---|---|---|---|
| `PostgresMigrationTest` | 1 | 没有 `KEELBASE_PG_URL` | 真 PostgreSQL：应用 `postgresql/V*.sql` 并让实体对 schema 校验 |
| `ReadFaceTenantIsolationTest` | 7 | 没有 `KEELBASE_PG_URL` | 真 PostgreSQL：每条读面对每类读者返回什么 |
| `ClaimReleaseCrossProcessTest` | 1 | 没有 `KEELBASE_PG_URL` | 真 PostgreSQL：两个子 JVM 在同一瞬间释放同一份占位 |
| `Sm2VerifierTest` | 2 | 宿主没有 `openssl`（或低于 1.1.1） | `PATH` 上的 `openssl`；没有它结论是「未核」，绝不判通过 |

九条跳过 = 三个 PostgreSQL 类在没有库时的 1 + 7 + 1。`Sm2VerifierTest` 那两条在有 `openssl` 的机器上不跳过，
计入 `Tests run`。

**`Skipped` 小不等于方言覆盖了。** 有两个运行时类从不跳过，但只有在设了 `KEELBASE_PG_URL` 时才真量
PostgreSQL —— `ClaimReleaseConcurrencyTest` 与 `ClaimReleaseCrossRaceTest` 否则跑在嵌入式 H2 上。它们在 H2 上
是真实的测试、给了库才是 PostgreSQL 上的测量；它们永远不出现在 `Skipped` 里。

**没有别的藏起来。** 一次跑不出 surefire 汇总时，门禁明说「未采集到 surefire 汇总 …… 本次未验」，而不是沉默；
计数读的是 Maven 实际打印的合计。`demo-golden-path.sh` 与 `demo-pm-reference.sh` 按决定不在门禁内，故不计为
跳过；`HOST_ENV=1` 但缺检出仍判 FAIL，不是跳过。

### 让它们跑起来

CI 四类都跑了：`postgres-dialect` 跑 `PostgresMigrationTest`，`postgres-guarded` 跑另外两个 PostgreSQL 类、
各用自己的数据库，两个 job 都把 surefire 报告读回来 —— 被跳过的类在那里失败，而不是把构建染绿。本机用 Docker：

```bash
docker run -d --name kb-pg -e POSTGRES_DB=keelbase -e POSTGRES_USER=keelbase \
  -e POSTGRES_PASSWORD=keelbase -p 5432:5432 postgres:17
export KEELBASE_PG_URL=jdbc:postgresql://localhost:5432/keelbase
export KEELBASE_PG_USER=keelbase KEELBASE_PG_PASSWORD=keelbase

mvn -B -ntp -pl keelbase4j-core -am test -Dtest=PostgresMigrationTest,ReadFaceTenantIsolationTest \
  -Dsurefire.failIfNoSpecifiedTests=false
mvn -B -ntp -pl keelbase4j-runtime -am test -Dtest=ClaimReleaseCrossProcessTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```

`ClaimReleaseCrossProcessTest` 用 surefire 交给它的 classpath 起两个子 JVM，故它跟别的类一样在 `mvn test` 下
跑 —— 不是另一套 harness。它需要一个两个进程都能连到的库，内存 H2 做不到，这就是那道守卫的由来。留出一分钟
左右：两次真实应用启动加八轮。
