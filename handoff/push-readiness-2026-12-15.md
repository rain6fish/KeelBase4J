# Push readiness at 2026-12-15 12:08 +0800: three remotes, nothing pushed — 2026-12-15 12:08 推送就绪审计：三条远端，零推送

Read-only audit. Nothing was pushed, no commit was made, and no existing file was modified. This file
is the only write. All readings below were taken against the live remote with `git ls-remote`, not only
against local remote-tracking refs.

只读审计。没有推送、没有提交、没有改动既有文件；本文件是唯一写入。下面的读数都用 `git ls-remote`
对远端实测过，不只是本地跟踪引用。

## English

### Baselines

| Repo | HEAD | Remote `main` (live) | ahead / behind |
|---|---|---|---|
| `KeelBase4J` `origin` (GitHub) | `268242c` | `233c870` | `0 / 15` |
| `KeelBase4J` `gitee` (Gitee) | `268242c` | `233c870` | `0 / 15` |
| `KeelBase-Private` `origin` (GitHub) | `fb54ea42` | `d5a45e09` | `0 / 3` |

The 4J figure moved from the 9 commits named in the hand-off (then `00a58b2`): `e57e5a3`/`0bed230`
landed at 23:02–23:03, `752ff18` landed as the Gitee correction, `0537a90` and `7f07629` followed,
and `268242c` landed this file plus the p1-02 update. **These readings drift while other sessions
commit** — before pushing, re-read `git rev-parse HEAD` and `git rev-list --count origin/main..HEAD`;
do not trust this table as the push-time tip. Commit timestamps in this repo are rewritten by the
non-working hook, so read them as labels, not as real clock times.

Push holds: `D:/Rain6fish/push-holds/` holds only `keelbase-contract-sub.hold` and a cleared contract
hold. Neither repo audited here is held.

Hooks: both checkouts have a `pre-push` that refuses **any** push during work hours (weekdays
05:00–19:00 +0800). `node .git/hooks/nonworking-calendar.cjs working-now` returned `1` at
2026-12-15 12:08 Tuesday, so a push now would be rejected. There is no bypass:
`SKIP_NONWORKING_PUSH_GUARD` is itself refused, and a hold is cleared by the user, not the hook.

### 4J — the 15 commits, oldest first

All are `docs(...)` (13) or `test(...)` (2). No `feat`, no `pom.xml`, no workflow, no CHANGELOG, no tag
points at any of them (`git tag --points-at` empty for all 15). `v0.1.23` is already on both remotes.

| # | Commit | Type | Files | Verdict |
|---|---|---|---|---|
| 1 | `f723413` | docs | `handoff/w2-0123-release-decision-2026-12-14.md` | pushable |
| 2 | `9354ea5` | test | 3 files under `keelbase4j-runtime/src/test/java/.../runtime/` (TwoJvm config/harness/test) | pushable — test scope only |
| 3 | `ead599b` | test | the same harness, +15/−3 | pushable |
| 4 | `90f14e5` | docs | `handoff/p0-03-twojvm-merge-2026-12-15.md` | pushable |
| 5 | `d8ef8c2` | docs | `handoff/p0-06-matrix-2026-12-15.md` | pushable |
| 6 | `1559c19` | docs | `handoff/v0123-release-verify-2026-12-15.md` | pushable |
| 7 | `b3cc129` | docs | `handoff/p1-07-pushorder-2026-12-15.md`, `handoff/w68-4j-backlog-2026-12-14.md` | pushable |
| 8 | `1efa3a6` | docs | 11 hand-off files | pushable |
| 9 | `00a58b2` | docs | `CLAUDE.md`, `docs/ARCHITECTURE.md`, `osv-scanner.toml` (comment-only, +27/−3) | pushable — documents the scan boundary, changes no scanner config |
| 10 | `e57e5a3` | docs | `handoff/p0-02-sixcells-closeout-2026-12-15.md`, `handoff/w68-4j-backlog-2026-12-14.md` | pushable |
| 11 | `0bed230` | docs | `handoff/gitee-v0123-verify-2026-12-15.md`, `handoff/p0-07-claim-settle-status-2026-12-15.md`, `handoff/pg-main-verify-2026-12-15.md` | pushable — superseded on the Gitee file by 12 |
| 12 | `752ff18` | docs | `handoff/gitee-v0123-verify-2026-12-15.md` (+50/−35) | pushable — replaces the stale Gitee conclusion; verified as the only file in the commit |
| 13 | `0537a90` | docs | `handoff/p1-09-install-shadow-2026-12-15.md`, `scripts/release-gate.sh` (+19, comment only) | pushable — no scanner or build behaviour change |
| 14 | `7f07629` | docs | `handoff/host-pin-decision`, `p0-05-daily-ci`, `p1-02-release-pages` and this file (997 lines) | pushable — hand-off records only; audit verified no secrets |
| 15 | `268242c` | docs | `handoff/p1-02-release-pages-2026-12-15.md`, `handoff/push-readiness-2026-12-15.md` (33 lines) | pushable — hand-off records only |

Total diff `origin/main..HEAD`: 33 files, +4487/−3. No binary files, no file over 200 KB, no
`*.key`/`*.pem`/`*.env`/keystore paths. A secret-pattern grep found only test-fixture literals —
`-e POSTGRES_PASSWORD=keelbase` in a Docker example and `envOrDefault("KEELBASE_PG_PASSWORD", "keelbase")`
in the harness — neither is a real credential.

### 4J — uncommitted work in flight (not part of any push)

At this final revision the p1-02 edit has been committed in `268242c`; the only remaining 4J edit is
this file itself, which the next commit records. After that commit, 4J has no uncommitted files.

Untracked hand-off files from other sessions sat here during the audit and most have since been
committed by `7f07629`. Pushing now moves only the committed SHA; a local edit not yet committed
travels with no push.

### `KeelBase-Private` — the 3 commits

| Commit | Type | Files |
|---|---|---|
| `0f2cdaa7` | docs | `notes/CTO每周例会/nightly/2026-12-15.md` + `2026-12-15-triage.md` |
| `02420369` | docs | `KeelBase4J/roadmap.md` (+14, the P0-06 three-way matrix) |
| `fb54ea42` | docs | `notes/决定索引.md`, `KeelBase4TS/roadmap.md` (D90: React preview kept, Taro removed) |

Docs only, no secrets, no binaries.

### `KeelBase-Private` — uncommitted work in flight (do **not** `git add -A`)

| Path | Change | Owner / reading |
|---|---|---|
| `notes/会话认领约定.md` | ~40 claim rows added | Many running sessions; file was being written at 12:08 during this audit |
| `notes/backlog.md` | BL-45/46/47 rows + 14 execution rows | BL-45/46/47 sessions and their parent |
| `KeelBase4J/roadmap.md` | 2 lines (EN/ZH), the P0-07 correction | p0-07-claims session |
| `KeelBase-execution-log.md` | +6 lines, the BL-39/41/42/43 branch archive entry | BL-47 branch-closeout session |
| `notes/对外反馈台账.md` | 2026-12-13 backfill of B1/B8/C1 | Older session; untouched since 12-13 10:01 |
| `notes/CTO每周例会/nightly/2026-12-14-review.md` (1.8 KB), `2026-12-15-review.md` (1.9 KB) | untracked | Nightly observation sessions |
| `notes/项目周例会/2026-12-13.md` (41 KB) | untracked, 12-13 22:17 | No claim row found; check before anyone commits it |
| `对外文章/infoq/audit-evidence/publish/figs/upload-test.jpg` (8 KB, 800×600) | untracked, 12-07 | A test upload, not ignored; should be gitignored rather than committed |

### Risks

1. **Resolved at 12:15 by `752ff18`.** When this audit started, `0bed230` carried the *old*
   `handoff/gitee-v0123-verify-2026-12-15.md`, which said the Gitee release pages were absent and asked
   the user to decide, while the working tree already said the three releases had been created. The
   `gitee-verify` session has now committed the correction (`752ff18`, one file, +50/−35, no push).
   Verified: `git show --stat 752ff18` lists only that file, and the file is clean in the work tree.
2. **No CI has seen these 15 commits** — they are unpushed, so `conformance` / `vector-drift` /
   `bilingual-comments` have not run on `268242c`. Local evidence only: `TwoJvmIdempotencyTest` green
   on PostgreSQL at `00a58b2` (P0-03 re-run) and `AuditPayloadActionsTest` 9/9 at `4cb1a0c`; no full
   `release-gate.sh` run is recorded against the tip.
3. `gitee` is a mirror of `origin` for 4J only; the private repo has a single remote (`origin`).
4. The one dirty 4J file and the private dirty set are other sessions' in-flight work. A broad
   `git add -A` in the private repo would sweep the claim table (still being written) and the test JPEG.

### Command shapes (after 19:00 +0800, no force, no `--tags`)

4J, two remotes, same SHA on both:

```sh
git -C D:/Rain6fish/KeelBase4J fetch origin gitee
git -C D:/Rain6fish/KeelBase4J push origin main
git -C D:/Rain6fish/KeelBase4J push gitee main
```

Private repo, one remote, commits only (dirty files stay local unless their owners commit them):

```sh
git -C D:/Rain6fish/KeelBase-Private fetch origin
git -C D:/Rain6fish/KeelBase-Private push origin main
```

### Recommended order after 19:00

1. Risk 1 is closed: the correction is committed (`752ff18`), so the tip carries the final Gitee
   conclusion.
2. Push 4J to `origin` (GitHub) first — that starts CI; then `gitee` with the same SHA.
3. Push `KeelBase-Private` last. Its records cite 4J SHAs (matrix rows, hand-off pointers), so pushing
   4J first makes every cited SHA resolvable on the public remote; the private repo has no CI to wait on.

### User decision (2026-12-15): wait for the correction before pushing

The user chose to wait for the Gitee hand-off correction before pushing 4J. That correction has now
landed as `752ff18` (requested from the `gitee-verify` session at 12:15, committed and reported back
the same hour). So 4J is unblocked: after 19:00, push the current tip — 15 commits at the time of
writing, `268242c`; re-read HEAD at push time since sessions keep committing — to both
remotes. The private repo was never blocked by this and may be pushed in the same window.

The CT-4 push-order gate (contract tag → pin bump → consumer push, same day) is not in play: these
commits carry no pin bump, and `v1.28.0` was bumped and pushed back on 12-11/12-12.

### Why nothing was pushed

The work-hour `pre-push` guard refuses every push from 05:00 to 19:00 on weekdays, and the user's
instruction is to retry after 19:00. Bypassing it is forbidden. By 12:20 the correction that risk 1
described has landed; what still keeps this hour unusable is the guard itself.

## 中文

### 基线

| 仓库 | HEAD | 远端 `main`（实测） | ahead / behind |
|---|---|---|---|
| `KeelBase4J` `origin`（GitHub） | `268242c` | `233c870` | `0 / 15` |
| `KeelBase4J` `gitee`（Gitee） | `268242c` | `233c870` | `0 / 15` |
| `KeelBase-Private` `origin`（GitHub） | `fb54ea42` | `d5a45e09` | `0 / 3` |

4J 的读数已从交接时点的 9 笔（当时 `00a58b2`）变成 15 笔：`e57e5a3`/`0bed230` 于 23:02–23:03 落地，
Gitee 更正件 `752ff18` 随后落地，再有 `0537a90`、`7f07629`，以及把本文件与 p1-02 更新一并提交的
`268242c`。**这些读数会随着其它会话提交而漂移**——推送前重取 `git rev-parse HEAD` 与
`git rev-list --count origin/main..HEAD`，不要把本表当作推送时的尖端。本仓提交时间被非工作时段钩子
改写过，只能当标签看，不是真实钟点。

推送闸：`D:/Rain6fish/push-holds/` 下只有 `keelbase-contract-sub.hold` 与一个已清除的契约闸，
本次审计的两个仓都没有被持有。

钩子：两个检出的 `pre-push` 都无条件拦截工作时段（工作日 05:00–19:00 +0800）的推送。
`node .git/hooks/nonworking-calendar.cjs working-now` 在 2026-12-15 12:08（周二）返回 `1`，此刻推送会被拒。
没有豁免：`SKIP_NONWORKING_PUSH_GUARD` 本身也被拒；持有闸由用户清除，不由钩子绕过。

### 4J —— 15 笔逐笔（由旧到新）

全部是 `docs(...)`（13 笔）或 `test(...)`（2 笔）。没有 `feat`，不动 `pom.xml`、工作流、CHANGELOG；
没有任何 tag 指向这 15 笔（`git tag --points-at` 全空）。`v0.1.23` 早已在两条远端上。

| # | 提交 | 类型 | 文件 | 判断 |
|---|---|---|---|---|
| 1 | `f723413` | docs | `handoff/w2-0123-release-decision-2026-12-14.md` | 可推 |
| 2 | `9354ea5` | test | `keelbase4j-runtime/src/test/java/.../runtime/` 下 3 个文件 | 可推——仅 test scope |
| 3 | `ead599b` | test | 同一个 harness，+15/−3 | 可推 |
| 4 | `90f14e5` | docs | `handoff/p0-03-twojvm-merge-2026-12-15.md` | 可推 |
| 5 | `d8ef8c2` | docs | `handoff/p0-06-matrix-2026-12-15.md` | 可推 |
| 6 | `1559c19` | docs | `handoff/v0123-release-verify-2026-12-15.md` | 可推 |
| 7 | `b3cc129` | docs | `handoff/p1-07-pushorder-2026-12-15.md`、`handoff/w68-4j-backlog-2026-12-14.md` | 可推 |
| 8 | `1efa3a6` | docs | 11 份交接件 | 可推 |
| 9 | `00a58b2` | docs | `CLAUDE.md`、`docs/ARCHITECTURE.md`、`osv-scanner.toml`（只加注释，+27/−3） | 可推——只写扫描覆盖边界，不改扫描配置 |
| 10 | `e57e5a3` | docs | `handoff/p0-02-sixcells-closeout-2026-12-15.md`、`handoff/w68-4j-backlog-2026-12-14.md` | 可推 |
| 11 | `0bed230` | docs | `handoff/gitee-v0123-verify-2026-12-15.md`、`handoff/p0-07-claim-settle-status-2026-12-15.md`、`handoff/pg-main-verify-2026-12-15.md` | 可推——其中 Gitee 件已被第 12 笔取代 |
| 12 | `752ff18` | docs | `handoff/gitee-v0123-verify-2026-12-15.md`（+50/−35） | 可推——替换过时的 Gitee 结论；已核实该提交只含这一个文件 |
| 13 | `0537a90` | docs | `handoff/p1-09-install-shadow-2026-12-15.md`、`scripts/release-gate.sh`（+19，只加注释） | 可推——不改扫描器或构建行为 |
| 14 | `7f07629` | docs | `handoff/host-pin-decision`、`p0-05-daily-ci`、`p1-02-release-pages` 与本文件（997 行） | 可推——只有交接记录；已核无密钥 |
| 15 | `268242c` | docs | `handoff/p1-02-release-pages-2026-12-15.md`、`handoff/push-readiness-2026-12-15.md`（33 行） | 可推——只有交接记录 |

`origin/main..HEAD` 合计 33 个文件、+4487/−3。没有二进制文件，没有超过 200 KB 的文件，没有
`*.key`/`*.pem`/`*.env`/keystore 路径。密钥模式扫描只命中测试夹具字面量——Docker 示例里的
`-e POSTGRES_PASSWORD=keelbase` 与 harness 里的 `envOrDefault("KEELBASE_PG_PASSWORD", "keelbase")`，
都不是真凭据。

### 4J —— 在途未提交改动（不属于任何一次推送）

| 路径 | 状态 | 体量 | 归属 / 读数 |
|---|---|---|---|
| `handoff/p1-02-release-pages-2026-12-15.md` | 提交后又改 | p1-02-pages 会话，目前等用户 |
| `handoff/push-readiness-2026-12-15.md` | 提交后又改 | 本次审计后续读数（尖端 `268242c`、15 笔）；随下一批提交或留着——已提交的那份是 12 笔快照 |

审计期间出现的其它未跟踪交接件，多数已被 `7f07629` 一并提交。现在推送只会移动已提交的 SHA，
未提交的本地编辑不随推送走。

### `KeelBase-Private` —— 3 笔待推

| 提交 | 类型 | 文件 |
|---|---|---|
| `0f2cdaa7` | docs | `notes/CTO每周例会/nightly/2026-12-15.md` 与 `2026-12-15-triage.md` |
| `02420369` | docs | `KeelBase4J/roadmap.md`（+14，P0-06 三方矩阵） |
| `fb54ea42` | docs | `notes/决定索引.md`、`KeelBase4TS/roadmap.md`（D90：React 维持预览、Taro 移除） |

只有文档，无密钥、无二进制。

### `KeelBase-Private` —— 在途未提交改动（**不要** `git add -A`）

| 路径 | 改动 | 归属 / 读数 |
|---|---|---|
| `notes/会话认领约定.md` | 约 40 行认领 | 多个在跑会话；本次审计的 12:08 还在被写 |
| `notes/backlog.md` | BL-45/46/47 行 + 14 行执行记录 | BL-45/46/47 会话及其父会话 |
| `KeelBase4J/roadmap.md` | 2 行（中英各一），P0-07 更正 | p0-07-claims 会话 |
| `KeelBase-execution-log.md` | +6 行，BL-39/41/42/43 分支归档 | BL-47 分支收口会话 |
| `notes/对外反馈台账.md` | 2026-12-13 的 B1/B8/C1 回填 | 较早的会话；自 12-13 10:01 未再动 |
| `notes/CTO每周例会/nightly/2026-12-14-review.md`（1.8 KB）、`2026-12-15-review.md`（1.9 KB） | 未跟踪 | 夜间观察会话 |
| `notes/项目周例会/2026-12-13.md`（41 KB） | 未跟踪，12-13 22:17 | 认领表里查不到归属；谁提交前先核 |
| `对外文章/infoq/audit-evidence/publish/figs/upload-test.jpg`（8 KB，800×600） | 未跟踪，12-07 | 测试上传件，未被忽略；应当进 `.gitignore` 而不是提交 |

### 风险

1. **已在 12:15 由 `752ff18` 解决。** 审计开始时 `0bed230` 里带的是**旧版**
   `handoff/gitee-v0123-verify-2026-12-15.md`，写着 Gitee 发行版页不存在、请用户决定，而工作树已改成
   「三版已补建」。`gitee-verify` 会话现已把更正提交为 `752ff18`（一个文件、+50/−35、未推送）。
   已核实：`git show --stat 752ff18` 只列这一个文件，该文件在工作树里已干净。
2. **这 15 笔没经过 CI**——尚未推送，`conformance` / `vector-drift` / `bilingual-comments` 都没在
   `268242c` 上跑过。本地证据只有：`TwoJvmIdempotencyTest` 在 PostgreSQL 上于 `00a58b2` 通过（P0-03 复跑）、
   `AuditPayloadActionsTest` 在 `4cb1a0c` 9/9；尖端上没有完整的 `release-gate.sh` 记录。
3. `gitee` 只是 4J 的镜像；私库只有 `origin` 一条远端。
4. 4J 的一处脏文件、私库的一批脏文件都是别人在途的工作。私库跑一次 `git add -A` 会把仍在被写的认领表和
   那张测试 JPEG 一起卷走。

### 命令形状（19:00 +0800 之后，不用 force、不带 `--tags`）

4J，两条远端同一 SHA：

```sh
git -C D:/Rain6fish/KeelBase4J fetch origin gitee
git -C D:/Rain6fish/KeelBase4J push origin main
git -C D:/Rain6fish/KeelBase4J push gitee main
```

私库，单远端，只推已提交内容（脏文件留在本地，除非其归属会话自行提交）：

```sh
git -C D:/Rain6fish/KeelBase-Private fetch origin
git -C D:/Rain6fish/KeelBase-Private push origin main
```

### 19:00 后的建议顺序

1. 风险 1 已关闭：更正已提交（`752ff18`），尖端带着最终的 Gitee 结论。
2. 先把 4J 推到 `origin`（GitHub），让 CI 跑起来；随后用同一 SHA 推 `gitee`。
3. 最后推 `KeelBase-Private`。它的记录会引用 4J 的 SHA（矩阵行、交接件指针），4J 先推能让每个被引用的
   SHA 在公开远端可解析；私库没有 CI 要等。

### 用户裁定（2026-12-15）：等更正再推

用户选择等 Gitee 核验件的更正提交后再推 4J。该更正已以 `752ff18` 落地（12:15 请 `gitee-verify` 会话
提交，同小时内提交并回执）。因此 4J 已解阻：19:00 后把当前尖端——写作时是 15 笔、`268242c`；推送前
重取 HEAD，因为会话仍在提交——推到两条远端。
私库从未受这条阻塞，可在同一时段推。

CT-4 推送顺序闸（契约 tag → pin bump → 消费方推送，同日）本次不涉及：这批提交没有 pin bump，
`v1.28.0` 早在 12-11/12-12 就 bump 并推过了。

### 未推的原因

工作时段 `pre-push` 闸会拦下 05:00–19:00 的每一次推送，用户的指示也是 19:00 后再试；绕过是被禁止的。
12:20 时风险 1 所指的更正已落地；此刻不能推的唯一原因就是这道闸。
