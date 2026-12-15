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
| Working tree | clean; `README.md` / `README.zh-CN.md` unmodified since the fix |
| Push hold | none — `D:/Rain6fish/push-holds/` holds only Vue-Pro and contract-sub holds |
| Work-hour guard | `node .git/hooks/nonworking-calendar.cjs working-now` → `1` at 18:15 +0800; pushes are refused until 19:00 |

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

### Close-out checklist for the main repo

1. After 19:00 +0800, push the tip to **both** remotes with the same sha — GitHub first (it starts CI), Gitee second:
   `git -C D:/Rain6fish/KeelBase fetch github origin`, then `git -C D:/Rain6fish/KeelBase push github main`, then `git -C D:/Rain6fish/KeelBase push origin main`.
2. **Contract matrix** triggers on `push: main` — it re-runs by itself and step 7 turns green. Expect green on step 7; the other steps (TS row, generator self-test) were already green and pass locally too.
3. **Weekly cross-side action gate** triggers only on `schedule` (Monday 03:37 UTC = 11:37 +0800) and `workflow_dispatch`. It will **stay red until the next Monday or a manual dispatch** — after the push, dispatch it once: `gh workflow run cross-side-actions-weekly.yml --repo rain6fish/KeelBase`.
4. Nothing else is red on `main`: the last 20 runs show only these two failures; the older CI red (`49080990427`) was on an earlier commit and a later CI run is green.
5. Do not pass `--tags`; the fix is a documentation commit and no tag is needed.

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
| 工作树 | 干净；`README.md` / `README.zh-CN.md` 自修复后未再改 |
| 推送持有闸 | 无 —— `D:/Rain6fish/push-holds/` 只有 Vue-Pro 与 contract-sub 两条 |
| 工作时段闸 | `working-now` 在 18:15 +0800 返回 `1`；19:00 前推送一律被拒 |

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

### 主仓收口清单

1. 19:00 +0800 之后，用同一 sha 推两条远端 —— 先 GitHub（触发 CI），再 Gitee：
   `git -C D:/Rain6fish/KeelBase fetch github origin`，然后 `git -C D:/Rain6fish/KeelBase push github main`，再 `git -C D:/Rain6fish/KeelBase push origin main`。
2. **Contract matrix** 由 `push: main` 触发，推送后自动重跑，第 7 步会转绿。其余步骤（TS 行、生成器自测）本就绿，本地也过。
3. **Weekly cross-side action gate** 只由 `schedule`（周一 03:37 UTC = 11:37 +0800）与 `workflow_dispatch` 触发，**不会因推送自动重跑** —— 推送后手动派发一次：`gh workflow run cross-side-actions-weekly.yml --repo rain6fish/KeelBase`；否则要红到下周。
4. `main` 上没有别的红：近 20 笔 run 只有这两个失败；更早的 CI 红（`49080990427`）在旧提交上，其后的 CI 已绿。
5. 不要加 `--tags`；这是一笔文档提交，不需要新 tag。
