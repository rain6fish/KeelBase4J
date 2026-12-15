# Main-repo v0.1.23 matrix-row fix — verification and close-out (2026-12-15) / 主仓 v0.1.23 矩阵行修复核验与收口

Read-only audit of `D:/Rain6fish/KeelBase`. Nothing was committed, pushed or edited there; this file is the only write.
对 `D:/Rain6fish/KeelBase` 的只读核验。主仓未提交、未推送、未改动；本文件是唯一写入。

## English

### Verdict

`9b81b65a` is **sufficient** for both red runs. Each of the two runs has exactly one job and one failed step — step 7, "The Java rows match the 4J release pins" — and that step now exits 0 locally against the same inputs CI uses. No other failure survives in either run.

### Baseline

| Reading | Value |
|---|---|
| Local `HEAD` | `cb5ce06b` (moved during this audit: `ab331fca` → `cb5ce06b`, another session committed) |
| `github/main` (live `ls-remote`) | `2259841a` |
| `origin` / Gitee `main` (live `ls-remote`) | `2259841a` |
| Ahead of both | 8 commits |
| Working tree | one modified file — `docs/ts-java-differential-verification-design-2026-11-29.md`, in another session's hands; it is not part of any commit and must not be swept into this push |
| Push hold | none — `D:/Rain6fish/push-holds/` holds only Vue-Pro and contract-sub holds |
| Work-hour guard | `node .git/hooks/nonworking-calendar.cjs working-now` → `1` at 18:27 +0800; pushes are refused until 19:00 |

`9b81b65a` sits 5 commits below the tip and is an ancestor of neither remote branch, so it is unpushed as reported.

### What the fix changed (`git show --stat 9b81b65a`)

Two files, +4/−2: one edited Java row and one added Java row per README.

Current rows, by line:

- `README.md:318` — `v0.1.23` → **v1.28.0**
- `README.md:319` — `main`, **unreleased** → **v1.28.0**
- `README.md:320` — `v0.1.22`, **superseded** → **v1.24.0**
- `README.zh-CN.md:307` — `v0.1.23` → **v1.28.0**
- `README.zh-CN.md:308` — `main`，**未发布** → **v1.28.0**
- `README.zh-CN.md:309` — `v0.1.22`，**已被取代** → **v1.24.0**

Rows below (v0.1.21 / v0.1.20 / v0.1.17 / v0.1.16) are untouched, as the generator intends. Links are unchanged and point at `https://github.com/rain6fish/KeelBase4J`. No other file in the repository mentions `v0.1.22` or `v0.1.23` — the matrix is the only carrier.

### Pins agree with the tags

The generator reads each tag's own pin, so the rows can only be right if the tags say what CI will read:

| Ref in `KeelBase4J` | Contract `ref:` in `.github/workflows/ci.yml` |
|---|---|
| tag `v0.1.23` (`9f47dec`, peeled `dba3a56` — same sha as the GitHub remote) | `v1.28.0` |
| tag `v0.1.22` | `v1.24.0` |
| `main` (`6d480d1` local, `233c870` remote) | `v1.28.0` |

The GitHub remote has `v0.1.23` (`ls-remote --tags` → `9f47dec`), and the CI checkout uses `fetch-depth: 0`, so tags are present in both workflows.

### Checks run locally (exit codes are the real readings)

| Command | Result |
|---|---|
| `node scripts/sync-4j-matrix.mjs --check --4j D:/Rain6fish/KeelBase4J` | **exit 0** — `OK — README.md: v0.1.23 / main / v0.1.22`, same for zh-CN |
| `node --test scripts/sync-4j-matrix.test.mjs` | **exit 0** — 3/3 pass, including "the real READMEs match the 4J pins" |
| `node scripts/check-contract-matrix.mjs` | **exit 0** — `main` row = pin tag = v1.28.0 |
| `node scripts/check-cross-side-actions.mjs --java D:/Rain6fish/KeelBase4J` | **exit 0** |
| `node --test scripts/check-cross-side-actions.test.mjs` | **exit 0** — 25/25 pass |
| `npm run cli:test` | **exit 0** — 514/514 pass in 62 s |

Not run, with reasons:

- `scripts/verify-full-profile.mjs` — **does not exist** in this checkout; the named step is `sync-4j-matrix.mjs --check`.
- Weekly steps 11–13 (Java 17 + `npm ci` + the four Jest specs under `Server-NestJS`) — needs network installs and the JS toolchain; **not run**.
- 4J-side `AuditActionTest` — out of this audit's scope; **not run**.

### Red runs enumerated (all jobs, not the web table)

| Run | Workflow | Jobs | Failing step |
|---|---|---|---|
| `49289561559` | Contract matrix | 1 job, `failure` | step 7 only |
| `49378903233` | Weekly cross-side action gate | 1 job, `failure` | step 7 only |

Both ran on `2259841a` — the remote tip. Steps after 7 in the weekly run were skipped, not failed.

### Push set — 8 commits (`github/main..HEAD`, readings at 18:27 +0800)

| # | Commit | Type | Files |
|---|---|---|---|
| 1 | `5d3cfa1c` | fix | `Server-NestJS/.../http-exception.filter.ts` + its spec — maps `PayloadTooLargeError` to 413 |
| 2 | `040a5085` | merge | merge of 1 |
| 3 | `9b81b65a` | docs | `README.md`, `README.zh-CN.md` — the matrix fix verified here |
| 4 | `64b8855f` | test | `scripts/sync-4j-matrix.test.mjs` — self-test fixture follows the three-tag shape |
| 5 | `cae9bcd5` | docs | `CLAUDE.md` — corrects the React preview CI status |
| 6 | `1b162bc9` | docs | `docs/cross-platform-matrix.md` — D90 decision |
| 7 | `4acbbda6` | fix | `nginx.conf`, `nginx.https.conf` — reject bodies over 1 MiB at the edge |
| 8 | `cb5ce06b` | docs | `handoff/enterprise-delivery-base-onepage-2026-12-07.md` |

No tag points at any of them; no `pom.xml`, workflow or CHANGELOG is touched. Two of the eight are code (NestJS filter, nginx), so CI's test and build jobs matter, not only the docs gates.

### Close-out checklist for the main repo

1. **Re-read at push time** — other sessions keep committing, and the tip moved twice during this audit:
   `git -C D:/Rain6fish/KeelBase rev-parse --short HEAD`, `git -C D:/Rain6fish/KeelBase rev-list --count github/main..HEAD`, and the same against `origin/main`. At 18:27 the tip was `cb5ce06b`, both remotes `2259841a`, 8 ahead.
2. **Re-run the matrix check against the live 4J main** — the gate reads the sibling checkout's tags and pins, not a frozen copy: `git -C D:/Rain6fish/KeelBase4J fetch origin` then `node scripts/sync-4j-matrix.mjs --check --4j D:/Rain6fish/KeelBase4J`. Today the 4J pin is v1.28.0 on `v0.1.23`, `main` and the v0.1.22 tag, so it is green; a 4J push that raised the pin would stale these rows again.
3. **After 19:00 +0800** (the guard still returned `1` at 18:27), push both remotes with the same sha — GitHub first, since it starts CI:
   `git -C D:/Rain6fish/KeelBase fetch github origin`, then `git -C D:/Rain6fish/KeelBase push github main`, then `git -C D:/Rain6fish/KeelBase push origin main`.
4. **What starts on push**: the `CI` workflow (lint · security-scan · test · migration-consistency · migration-consistency-postgres · workflow-invariants · build · test-types · core-boundary · navigation-parity · tool-label-parity · audit-vocabulary · version-parity · generated-samples · contract-matrix · env-example · readme-parity · family-block · gates-wired · admin-pages · audit-write-points · contract-not-edited-here · protocol-conformance · java-vector-drift), the **Contract matrix** workflow, and CodeQL.
5. **Which runs turn green**: **Contract matrix** re-runs on `push: main` and step 7 turns green. **Weekly cross-side action gate** triggers only on `schedule` (Monday 03:37 UTC = 11:37 +0800) and `workflow_dispatch`, so it stays red until the next Monday or a manual dispatch: `gh workflow run cross-side-actions-weekly.yml --repo rain6fish/KeelBase`.
6. **Checked on this tree before pushing** (all exit 0): `sync-4j-matrix --check`, its self-test 3/3, `check-contract-matrix`, `check-cross-side-actions` and its self-test 25/25, `check-readme-parity`, `check-family-block`, `check-version-parity`, and the 514-case `npm run cli:test`. **Not checked locally**: the Java/Maven, PostgreSQL and NestJS jobs — they need toolchains and services and will first run only on CI.
7. **No tag** — pass no `--tags`; this is a push of commits, not a release. CT-4 (contract tag → pin bump → consumer push) is not in play: no pin bump is among the eight.
8. Nothing else is red on `main`: the last 12 runs show only the two matrix failures; the older CI red (`49080990427`) is on an earlier commit and a later CI run is green.

## 中文

### 结论

`9b81b65a` 对两个红 run **足够**。两个 run 各只有一个 job、一个失败步骤 —— 第 7 步「The Java rows match the 4J release pins」；该步骤在本地用与 CI 相同的输入已退出 0。两个 run 里都没有别的失败残留。

### 基线

| 读数 | 值 |
|---|---|
| 本地 `HEAD` | `cb5ce06b`（核验期间移动过：`ab331fca` → `cb5ce06b`，其它会话提交） |
| `github/main`（`ls-remote` 实测） | `2259841a` |
| `origin` / Gitee `main`（实测） | `2259841a` |
| 领先两条远端 | 8 笔 |
| 工作树 | 一处修改 —— `docs/ts-java-differential-verification-design-2026-11-29.md`，在别的会话手上；不属于任何提交，推送时不得卷走 |
| 推送持有闸 | 无 —— `D:/Rain6fish/push-holds/` 只有 Vue-Pro 与 contract-sub 两条 |
| 工作时段闸 | `working-now` 在 18:27 +0800 返回 `1`；19:00 前推送一律被拒 |

`9b81b65a` 位于尖端之下 5 笔，也不是任何远端分支的祖先，确系未推。

### 修复改了什么（`git show --stat 9b81b65a`）

两个文件、+4/−2：每版 README 各改一行、加一行。当前行与行号：

- `README.md:318` — `v0.1.23` → **v1.28.0**
- `README.md:319` — `main`, **unreleased** → **v1.28.0**
- `README.md:320` — `v0.1.22`, **superseded** → **v1.24.0**
- `README.zh-CN.md:307` — `v0.1.23` → **v1.28.0**
- `README.zh-CN.md:308` — `main`，**未发布** → **v1.28.0**
- `README.zh-CN.md:309` — `v0.1.22`，**已被取代** → **v1.24.0**

再往下的旧行（v0.1.21 / v0.1.20 / v0.1.17 / v0.1.16）未动，符合生成器的范围。链接未变，均指向 `https://github.com/rain6fish/KeelBase4J`。全仓只有这两份 README 提到 `v0.1.22` / `v0.1.23`，矩阵是唯一载体。

### pin 与 tag 一致

矩阵行由 tag 自身的 pin 生成，故 tag 写什么 CI 就读什么：

| `KeelBase4J` 的 ref | `ci.yml` 里契约的 `ref:` |
|---|---|
| tag `v0.1.23`（`9f47dec`，peel 后 `dba3a56`，与 GitHub 远端同一 sha） | `v1.28.0` |
| tag `v0.1.22` | `v1.24.0` |
| `main`（本地 `6d480d1`，远端 `233c870`） | `v1.28.0` |

GitHub 远端有 `v0.1.23`（`ls-remote --tags` 实测 `9f47dec`），且两个工作流的检出都带 `fetch-depth: 0`，tag 可用。

### 本地跑过的检查（退出码就是读数）

| 命令 | 结果 |
|---|---|
| `node scripts/sync-4j-matrix.mjs --check --4j D:/Rain6fish/KeelBase4J` | **退出 0** —— `OK — README.md: v0.1.23 / main / v0.1.22`，zh-CN 同 |
| `node --test scripts/sync-4j-matrix.test.mjs` | **退出 0** —— 3/3 通过，含「真实 README 与 4J pin 一致」 |
| `node scripts/check-contract-matrix.mjs` | **退出 0** —— `main` 行 = pin 的 tag = v1.28.0 |
| `node scripts/check-cross-side-actions.mjs --java D:/Rain6fish/KeelBase4J` | **退出 0** |
| `node --test scripts/check-cross-side-actions.test.mjs` | **退出 0** —— 25/25 通过 |
| `npm run cli:test` | **退出 0** —— 514/514 通过，62 秒 |

未跑及原因：

- `scripts/verify-full-profile.mjs` —— 本检出里**不存在**；简报点名的实际是 `sync-4j-matrix.mjs --check`。
- Weekly 第 11–13 步（Java 17 + `npm ci` + `Server-NestJS` 下四个 Jest spec）—— 需联网装依赖与 JS 工具链，**未跑**。
- 4J 侧 `AuditActionTest` —— 超出本次范围，**未跑**。

### 红 run 逐 job 枚举（不看网页表格）

| Run | 工作流 | job 数 | 失败步骤 |
|---|---|---|---|
| `49289561559` | Contract matrix | 1 个 job，`failure` | 仅第 7 步 |
| `49378903233` | Weekly cross-side action gate | 1 个 job，`failure` | 仅第 7 步 |

两者都跑在 `2259841a`（远端尖端）。Weekly 第 7 步之后的步骤是被跳过，不是失败。

### 待推集合 —— 8 笔（`github/main..HEAD`，读数取于 18:27 +0800）

| # | 提交 | 类型 | 文件 |
|---|---|---|---|
| 1 | `5d3cfa1c` | fix | `Server-NestJS/.../http-exception.filter.ts` 及其 spec —— 把 `PayloadTooLargeError` 映射为 413 |
| 2 | `040a5085` | merge | 第 1 笔的合并 |
| 3 | `9b81b65a` | docs | `README.md`、`README.zh-CN.md` —— 本次核验的矩阵修复 |
| 4 | `64b8855f` | test | `scripts/sync-4j-matrix.test.mjs` —— 自测夹具跟进三行形状 |
| 5 | `cae9bcd5` | docs | `CLAUDE.md` —— 更正 React 预览版 CI 状态 |
| 6 | `1b162bc9` | docs | `docs/cross-platform-matrix.md` —— D90 决定 |
| 7 | `4acbbda6` | fix | `nginx.conf`、`nginx.https.conf` —— 在边缘拒绝超过 1 MiB 的正文 |
| 8 | `cb5ce06b` | docs | `handoff/enterprise-delivery-base-onepage-2026-12-07.md` |

没有任何 tag 指向这 8 笔；不碰 `pom.xml`、工作流、CHANGELOG。其中两笔是代码（NestJS 过滤器、nginx），所以 CI 的 test 与 build 作业不是走过场。

### 主仓收口清单

1. **推送时重取读数** —— 其它会话仍在提交，本次核验期间尖端就动过两次：
   `git -C D:/Rain6fish/KeelBase rev-parse --short HEAD`、`git -C D:/Rain6fish/KeelBase rev-list --count github/main..HEAD`，对 `origin/main` 同样取一次。18:27 时尖端 `cb5ce06b`、两条远端均 `2259841a`、领先 8 笔。
2. **推送前对**活的** 4J main 复跑矩阵检查** —— 门禁读的是同级检出里的 tag 与 pin，不是冻结副本：`git -C D:/Rain6fish/KeelBase4J fetch origin`，再 `node scripts/sync-4j-matrix.mjs --check --4j D:/Rain6fish/KeelBase4J`。今天 4J 的 `v0.1.23`、`main` 与 `v0.1.22` tag 的 pin 都是 v1.28.0，故为绿；若 4J 先推且抬了 pin，这几行会再次陈旧。
3. **19:00 +0800 之后**（18:27 时闸仍返回 `1`）用同一 sha 推两条远端 —— 先 GitHub，它会拉起 CI：
   `git -C D:/Rain6fish/KeelBase fetch github origin`，然后 `git -C D:/Rain6fish/KeelBase push github main`，再 `git -C D:/Rain6fish/KeelBase push origin main`。
4. **推送会拉起什么**：`CI` 工作流（lint · security-scan · test · migration-consistency · migration-consistency-postgres · workflow-invariants · build · test-types · core-boundary · navigation-parity · tool-label-parity · audit-vocabulary · version-parity · generated-samples · contract-matrix · env-example · readme-parity · family-block · gates-wired · admin-pages · audit-write-points · contract-not-edited-here · protocol-conformance · java-vector-drift）、**Contract matrix** 工作流，以及 CodeQL。
5. **哪些 run 会转绿**：**Contract matrix** 由 `push: main` 触发，第 7 步转绿。**Weekly cross-side action gate** 只由 `schedule`（周一 03:37 UTC = 11:37 +0800）与 `workflow_dispatch` 触发，会一直红到下周一手动派发为止：`gh workflow run cross-side-actions-weekly.yml --repo rain6fish/KeelBase`。
6. **推送前已在本树跑过**（全部退出 0）：`sync-4j-matrix --check`、其自测 3/3、`check-contract-matrix`、`check-cross-side-actions` 及其自测 25/25、`check-readme-parity`、`check-family-block`、`check-version-parity`，以及 514 例的 `npm run cli:test`。**未在本地跑**：Java/Maven、PostgreSQL、NestJS 三个作业 —— 需要工具链与服务，只在 CI 上首次跑。
7. **不打 tag** —— 不要带 `--tags`；这是推提交，不是发版。CT-4（契约 tag → 抬 pin → 消费方推送）不涉及：这 8 笔里没有抬 pin。
8. `main` 上没有别的红：近 12 笔 run 只有这两个矩阵失败；更早的 CI 红（`49080990427`）在旧提交上，其后的 CI 已绿。
