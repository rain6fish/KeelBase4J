# Roadmap release write-back 2026-12-15 — 发布记录回写

Hand-off only. `KeelBase-Private/KeelBase4J/roadmap.md` was appended; nothing was committed or pushed
in either repository.

只改交接件与私库 roadmap 一个文件；两仓均未提交、未推送。

## English

### What was written

One new section appended at the end of `KeelBase-Private/KeelBase4J/roadmap.md` (after
`## 2026-12-15 三方版本矩阵（P0-06 回写）`, now lines 550–554):

**`## 2026-12-15 v0.1.23 发布收口：Release 读数 · Gitee 三版 · postgres-dialect · push-order · 宿主 pin`**

Six items, each with a commit / run id or a file pointer:

| Item | Evidence written into the entry |
|---|---|
| v0.1.23 release readings | tag `9f47dec0` → `dba3a56`; Release run `49280250595` success; Central four coordinates 200 at `0.1.23` (parent pom has no jar, expected); core jar sha1 `e2bb4cfc…` matches the index; protocol/core/springai manifests carry `KeelBase-Contract-Version: v1.28.0`; pointer `handoff/v0123-release-verify-2026-12-15.md` |
| Gitee three releases + v0.1.22 correction | ids `1455409` / `1455411` / `1455412`, HTTP 201, zero U+FFFD; anonymous read-back 200, `/releases/latest` → `v0.1.23`; Gitee `PATCH /releases/1455411` for the `0.1.22-SNAPSHOT` line, GitHub `gh release edit` recorded in `6d480d1`; no tag re-cut; pointers to the two Gitee/release-page hand-offs |
| P1-08 `postgres-dialect` | commits `23a3c1a` + `cb2fcb6`, merge `ba9cc18`, local `main` only; pending check on the next push (step 2 `Tests run: 1, … Skipped: 0`, step 3 green, missing XML red); pointer `handoff/p1-08-ci-postgres-2026-12-15.md` |
| P1-07 push-order | `check-push-order.mjs --online --strict` for `v1.28.0` → **VIOLATION** (bump `e21bc20` 2026-12-11T21:33:35, push 2026-12-12T07:55:18, `order` ok); four bumps in the line, three violations (`v1.26.0`, `v1.27.0` tag pushed after bump); self-test 9/9 + 10/10; pointer `handoff/p1-07-pushorder-2026-12-15.md` |
| Host pin | not raised — `0.1.22` / declared `v1.24.0`, four pom declarations; zero host hits for `claim_settle`, outbox, failure-semantics, `unknown`; pointer `handoff/host-pin-decision-2026-12-15.md` |
| 19:00 push pending | workday `pre-push` guard 05:00–19:00; order 4J `origin` → 4J `gitee` → private; readings at writing time: 4J `6d480d1` ahead 20 on both remotes, private `304dc272` ahead 14; pointer `handoff/push-readiness-2026-12-15.md` |

Format follows the file's existing entries: one English block, then one Chinese block; the heading
line is the only mixed-language line. Existing sections were not edited.

### Preconditions checked

- `git -C D:/Rain6fish/KeelBase-Private status --porcelain` showed only
  `M notes/backlog.md`, `M "notes/会话认领约定.md"` and the untracked `对外文章/infoq/audit-evidence/publish/figs/upload-test.jpg`.
  `KeelBase4J/roadmap.md` was clean, so the append could not collide with another session's edit;
  those three in-flight files were left untouched.
- The private repository HEAD moved from the push-readiness reading (`fb54ea42`, ahead 3) to
  `304dc272`, ahead 14, while other sessions committed; the entry states its own reading time.

### Not changed

- No conclusion in existing roadmap rows was amended; the P0-06 matrix section above the new entry
  already carries the release/contract readings and was left as is.
- No pom, workflow, tag, CHANGELOG, Gitee or GitHub release page was touched by this task.
- Nothing committed, nothing pushed in either repository.

## 中文

### 写了什么

在 `KeelBase-Private/KeelBase4J/roadmap.md` 末尾追加一节（位于
`## 2026-12-15 三方版本矩阵（P0-06 回写）` 之后，现为第 548–554 行）：

**`## 2026-12-15 v0.1.23 发布收口：Release 读数 · Gitee 三版 · postgres-dialect · push-order · 宿主 pin`**

六项，每项都带 commit / run id 或文件指针：

| 项 | 写进条目的证据 |
|---|---|
| v0.1.23 发布读数 | tag `9f47dec0` → `dba3a56`；Release run `49280250595` success；Central 四坐标 `0.1.23` 均 200（父 pom 无 jar，正常）；core jar sha1 `e2bb4cfc…` 与索引一致；protocol/core/springai 清单带 `KeelBase-Contract-Version: v1.28.0`；指针 `handoff/v0123-release-verify-2026-12-15.md` |
| Gitee 三版补建 + v0.1.22 更正 | id `1455409` / `1455411` / `1455412`，均 201、U+FFFD 为 0；匿名回读 200、`/releases/latest` → `v0.1.23`；Gitee 端 `PATCH /releases/1455411` 更正 `0.1.22-SNAPSHOT` 行，GitHub 端 `gh release edit` 记录于 `6d480d1`；未重打 tag；指向两份 Gitee / 发布页交接件 |
| P1-08 `postgres-dialect` | 提交 `23a3c1a` + `cb2fcb6`，合并 `ba9cc18`，仅本地 `main`；核验待下次推送（第 2 步 `Tests run: 1, … Skipped: 0`、第 3 步绿、XML 缺失即红）；指针 `handoff/p1-08-ci-postgres-2026-12-15.md` |
| P1-07 push-order | `v1.28.0` 的 `check-push-order.mjs --online --strict` 判 **VIOLATION**（bump `e21bc20` 2026-12-11T21:33:35，推送 2026-12-12T07:55:18，`order` ok）；本线四次 bump、三次违规（`v1.26.0`、`v1.27.0` 是 tag 在 bump 之后才推）；自检 9/9 + 10/10；指针 `handoff/p1-07-pushorder-2026-12-15.md` |
| 宿主 pin | 不抬 —— `0.1.22` / 声明 `v1.24.0`，三份 pom 四处声明；`claim_settle`、outbox、failure-semantics、`unknown` 在宿主零命中；指针 `handoff/host-pin-decision-2026-12-15.md` |
| 19:00 推送待办 | 工作日 `pre-push` 钩子 05:00–19:00；顺序 4J `origin` → 4J `gitee` → 私库；写作时读数：4J `6d480d1` 两远端均领先 20、私库 `304dc272` 领先 14；指针 `handoff/push-readiness-2026-12-15.md` |

版式沿用文件既有条目：英文一整块、中文一整块；只有标题行中英混排。既有小节未改动。

### 前置核对

- `git -C D:/Rain6fish/KeelBase-Private status --porcelain` 只有 `M notes/backlog.md`、
  `M "notes/会话认领约定.md"` 与未跟踪的 `对外文章/infoq/audit-evidence/publish/figs/upload-test.jpg`。
  `KeelBase4J/roadmap.md` 干净，追加不会与他人改动冲突；那三个在途文件未动。
- 私库 HEAD 由推送就绪读数时的 `fb54ea42`（领先 3）漂到 `304dc272`（领先 14）—— 其它会话仍在提交；
  条目里写明了它自己的读数时点。

### 未改项

- 既有 roadmap 行未改任何结论；新条目之上的 P0-06 矩阵节已载发布/契约读数，原样保留。
- 未改 pom、工作流、tag、CHANGELOG，也未改 Gitee / GitHub 发布页。
- 两仓均未提交、未推送。
