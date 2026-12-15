# P0-03 — two-JVM idempotency test, ready to merge / P0-03 —— 两 JVM 幂等测试，可合入

**Verdict.** The two-JVM idempotency drill from W52 now sits on top of current `main` (`f723413`) as two test-only commits. It runs green on H2 and on PostgreSQL 17.12, and goes red when the stable-key normalisation is removed. Nothing was pushed, merged into `main` or tagged. The worktree is clean; the uncommitted P1-06 doc changes in the main checkout were not carried.

**结论。** W52 的两 JVM 幂等演练现已落在当前 `main`（`f723413`）之上，为两笔仅测试的提交。它在 H2 与 PostgreSQL 17.12 上都跑绿，拿掉稳定化键后会红。未推送、未合入 `main`、未打 tag。worktree 干净；主检出的 P1-06 未提交文档改动没有带入。

## 1. Branch and commits

- **Worktree:** `D:/Rain6fish/KeelBase4J/.claude/worktrees/vigilant-chatterjee-f9e5c5`
- **Branch:** `claude/angry-curie-868d7b`
- **Base:** `f723413e5c7f7639e96d43d15c3f9ef17da500ab` (local `main`, ahead of origin by one docs commit)
- **Commits:**
  - `9354ea5a113275837fa23a1d0d0aa7946dd52d54` — the test trio (`TwoJvmIdempotencyConfig`, `TwoJvmIdempotencyHarness`, `TwoJvmIdempotencyTest`); cherry-picked from W52's `e333185`.
  - `ead599b58710018bc4071a3c534423f5801ca8b` — the PostgreSQL fixture fix (derive `spring.datasource.driver-class-name` from the URL); from W52's `d9e08f4`, handoff part excluded.
- **Changed files:** three new files under `keelbase4j-runtime/src/test/java/cn/com/keelbase/runtime/`. No production code, no main-source changes.

## 2. Commands and readings

All runs used:

```bash
mvn -B -pl keelbase4j-runtime -am -Dtest=TwoJvmIdempotencyTest -Dsurefire.failIfNoSpecifiedTests=false test
```

| Leg | Reading | Exit |
|---|---|---|
| H2 (first green on `f723413`) | `engine=h2 key=296139cf…4cc6e3 claim=1 effect=1 business=1 effectId=1`; `Tests run: 1, Failures: 0` | 0 |
| Red: `SideEffectService.idempotencyKey` hashes raw `argsJson`, bypassing `stableArgs` | `two JVMs ... must derive one key ==> expected: <be741540…e55c72> but was: <531099f0…c2425>`; `Failures: 1` | 1 |
| H2 (restored, second green) | `engine=h2 key=c6ac6d45…5bf4fc claim=1 effect=1 business=1 effectId=1`; `Tests run: 1, Failures: 0` | 0 |
| PostgreSQL 17.12 (`postgres:17`, host port 55473, container `p0-03-pg`, fresh DB) | `engine=postgresql key=26c9ffa8…a54fe7 claim=1 effect=1 business=1 effectId=1`; `Tests run: 1, Failures: 0` | 0 |

PostgreSQL ledger readback for the last key: `write_claims` = 1 row, `status=settled`; `side_effects` = 1 row; `follow_ups` = 1 row. The container was stopped and removed after the reading.

## 3. What the test asserts

Two real child JVMs boot the production runtime against one shared database. One spells the call `customerId, note`, the other `note, customerId`. The parent asserts:

- both exit 0 and print the same 64-hex stable key;
- exactly one `write_claims` row, `settled`, pointing at an existing effect;
- exactly one `side_effects` row under that key;
- exactly one business row (`follow_ups`);
- two `attempted` audit rows and two `executed` audit rows — the second call reused the first effect;
- the audit chain verifies after both calls.

The red run shows the stable-key normalisation is what makes the two spellings agree; without it the same logical call takes two keys.

## 4. Merge steps for the parent session

From the main checkout (all worktrees share the object database, so the commit SHAs are reachable):

```bash
git -C D:/Rain6fish/KeelBase4J status          # expect a clean tree apart from P1-06's uncommitted docs, which stay out
git -C D:/Rain6fish/KeelBase4J checkout main
git -C D:/Rain6fish/KeelBase4J cherry-pick 9354ea5a113275837fa23a1d0d0aa7946dd52d54 ead599b58710018bc4071a3c534423f5801ca8b
```

That brings the two test commits and nothing else. If a merge commit is preferred instead, `git merge --no-ff claude/angry-curie-868d7b` also carries this handoff document; the test change itself is the first two commits either way.

After merging, re-run the H2 leg to confirm on the merged tree:

```bash
mvn -B -pl keelbase4j-runtime -am -Dtest=TwoJvmIdempotencyTest -Dsurefire.failIfNoSpecifiedTests=false test
```

## 5. Boundaries

- **No push, no merge into `main`, no tag.**
- **No production code changed.** The red run's temporary edit to `SideEffectService.idempotencyKey` was reverted; `git status` was clean before this handoff was written.
- **P1-06's uncommitted docs** (`CLAUDE.md`, `ARCHITECTURE`, `osv-scanner.toml` in the main checkout) were not copied in.
- **Evidence level:** E2 for the drill itself (real PostgreSQL, real child JVMs, same machine and operator).

---

# 中文

**结论。** W52 的两 JVM 幂等演练现已落在当前 `main`（`f723413`）之上，为两笔仅测试的提交。它在 H2 与 PostgreSQL 17.12 上都跑绿，拿掉稳定化键后会红。未推送、未合入 `main`、未打 tag。worktree 干净；主检出的 P1-06 未提交文档改动没有带入。

## 一、分支与提交

- **Worktree：** `D:/Rain6fish/KeelBase4J/.claude/worktrees/vigilant-chatterjee-f9e5c5`
- **分支：** `claude/angry-curie-868d7b`
- **基线：** `f723413e5c7f7639e96d43d15c3f9ef17da500ab`（本地 `main`，领先 origin 一笔文档提交）
- **提交：**
  - `9354ea5a113275837fa23a1d0d0aa7946dd52d54` —— 测试三件套（`TwoJvmIdempotencyConfig`、`TwoJvmIdempotencyHarness`、`TwoJvmIdempotencyTest`），cherry-pick 自 W52 的 `e333185`。
  - `ead599b58710018bc4071a3c534423f5801ca8b` —— PostgreSQL 夹具修复（按 URL 推导 `spring.datasource.driver-class-name`），取自 W52 的 `d9e08f4`，去掉了交接件部分。
- **改动文件：** `keelbase4j-runtime/src/test/java/cn/com/keelbase/runtime/` 下三个新文件。未改生产代码、未动主源码。

## 二、命令与读数

四条腿都用：

```bash
mvn -B -pl keelbase4j-runtime -am -Dtest=TwoJvmIdempotencyTest -Dsurefire.failIfNoSpecifiedTests=false test
```

| 那一腿 | 读数 | 退出码 |
|---|---|---|
| H2（`f723413` 上首次绿） | `engine=h2 key=296139cf…4cc6e3 claim=1 effect=1 business=1 effectId=1`；`Tests run: 1, Failures: 0` | 0 |
| 红：`SideEffectService.idempotencyKey` 直接哈希原始 `argsJson`、绕开 `stableArgs` | `two JVMs ... must derive one key ==> expected: <be741540…e55c72> but was: <531099f0…c2425>`；`Failures: 1` | 1 |
| H2（恢复修复后第二次绿） | `engine=h2 key=c6ac6d45…5bf4fc claim=1 effect=1 business=1 effectId=1`；`Tests run: 1, Failures: 0` | 0 |
| PostgreSQL 17.12（`postgres:17`，宿主端口 55473，容器 `p0-03-pg`，全新库） | `engine=postgresql key=26c9ffa8…a54fe7 claim=1 effect=1 business=1 effectId=1`；`Tests run: 1, Failures: 0` | 0 |

PostgreSQL 上对最后一个键回读账本：`write_claims` 1 行、`status=settled`；`side_effects` 1 行；`follow_ups` 1 行。读数后容器已停止并删除。

## 三、测试断言了什么

两个真实子 JVM 对同一个共享库引导生产运行时。一个按 `customerId, note` 拼，另一个按 `note, customerId` 拼。父测试断言：

- 两者都退出 0，且打印同一个 64 位十六进制稳定键；
- `write_claims` 恰好一行、`settled`、指向存在的副作用；
- 该键下 `side_effects` 恰好一行；
- 业务数据（`follow_ups`）恰好一行；
- 两行 `attempted` 审计行、两行 `executed` 审计行 —— 第二次调用复用了第一条副作用；
- 两次调用后审计链校验通过。

红跑说明正是稳定化键的规范化让两种拼写一致；没有它，同一次逻辑调用会拿到两个键。

## 四、给父会话的合并步骤

在主检出执行（所有 worktree 共享对象库，故提交 SHA 可达）：

```bash
git -C D:/Rain6fish/KeelBase4J status          # 期望干净；P1-06 的未提交文档留在外面
git -C D:/Rain6fish/KeelBase4J checkout main
git -C D:/Rain6fish/KeelBase4J cherry-pick 9354ea5a113275837fa23a1d0d0aa7946dd52d54 ead599b58710018bc4071a3c534423f5801ca8b
```

这样只带入两笔测试提交，别的都不带。若更希望合并提交，`git merge --no-ff claude/angry-curie-868d7b` 会连本交接件一起带入；测试改动本身无论哪种方式都是前两笔。

合入后重跑 H2 那一腿，在合并后的树上确认：

```bash
mvn -B -pl keelbase4j-runtime -am -Dtest=TwoJvmIdempotencyTest -Dsurefire.failIfNoSpecifiedTests=false test
```

## 五、边界

- **未推送、未合入 `main`、未打 tag。**
- **未改生产代码。** 红跑时对 `SideEffectService.idempotencyKey` 的临时改动已还原；写本交接件前 `git status` 干净。
- **未带入 P1-06 的未提交文档**（主检出的 `CLAUDE.md`、`ARCHITECTURE`、`osv-scanner.toml`）。
- **证据等级：** 演练本身为 E2（真 PostgreSQL、真子 JVM，同机同操作者）。
