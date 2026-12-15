# W71 · 4J 分支与 worktree 清理及归属登记（2026-12-14）

## 结论摘要

- 盘点时：分支 29 条（含 `main`）、worktree 15 个。
- 两轮执行后：分支 22 条、worktree 11 个（含主检出）。
- 删除：7 条分支 + 4 个 worktree，全部同时满足三条判据；删除前已打 `archive/<...>-20261214` tag 或已有 `--points-at` 归档 tag。
- 第二轮（同日追加）收口了 3 条原先「在 main、worktree 干净但缺归档 tag」的分支；第 4 条 `claude/unruffled-torvalds-3e5941` 因 worktree 出现其他会话的未跟踪产物而保留。
- 保留：15 条分支、10 个 worktree（不含主检出），逐条理由见下。
- 全程只做本地操作：未提交、未推送、未切分支、未跑构建。

判据（三条全满足才动）：

1. 内容在 `main`：`git merge-base --is-ancestor <ref> main` 退出码 0；
2. 无 worktree 占用该分支；
3. 有归档 tag：`git tag --contains <sha>` 非空（或 `--points-at` 精确命中）。

任一不满足 ⇒ 保留。`main` 永不删；有未提交改动的 worktree 永不删。

## 完整分支盘点表（盘点时 29 条）

| 分支 | SHA | worktree | 在 main | 归档 tag | 动作 |
|---|---|---|---|---|---|
| `b8-gapsync-landing-1212` | b026441 | `.claude/worktrees/b8-gapsync-landing-1212`（干净） | 是 | 第二轮补打 | **删除**（第二轮），归档 tag：`archive/b8-gapsync-landing-1212-20261214` |
| `backup/aw16-pin-attempt-20261107` | 55cdaad | 无 | 否 | 无 | 保留：不在 main |
| `chore/b8-gapsync-1210` | b56fa66 | `.claude/worktrees/b8-gapsync-1210`（干净） | 是 | 第二轮补打 | **删除**（第二轮），归档 tag：`archive/chore/b8-gapsync-1210-20261214` |
| `claude/4j-pin-1230` | ed69f79 | 无 | 否 | 无 | 保留：不在 main |
| `claude/c1-mirror-1213` | aedda34 | `.claude/worktrees/c1-mirror-1213`（干净） | 是 | 第二轮补打 | **删除**（第二轮），归档 tag：`archive/claude/c1-mirror-1213-20261214` |
| `claude/dreamy-swanson-38e407` | 0a92546 | 无 | 否 | 无 | 保留：不在 main |
| `claude/frosty-stonebraker-a78846` | a8a217a | 无 | 否 | 无 | 保留：不在 main |
| `claude/g5-blocking-a-1202` | 5f543ff | 无（同名工作树为 detached） | 否 | 无 | 保留：不在 main |
| `claude/hungry-poincare-163624` | d35da15 | 无（同名工作树不在该分支上） | 否 | 无 | 保留：不在 main |
| `claude/merge-precheck-n134-1121` | 7a272c2 | 无 | 否 | 无 | 保留：不在 main |
| `claude/mystifying-burnell-826a68` | 4cb1a0c | `.claude/worktrees/hungry-poincare-163624`（干净） | 是 | 无 | 保留：W32 保护件 + 缺归档 tag |
| `claude/nostalgic-almeida-364dd2` | a218044 | 无 | 否 | 无 | 保留：不在 main |
| `claude/quizzical-proskuriakova-14960a` | 51b0c5f | 无 | 否 | 无 | 保留：W44 争议件，不在 main |
| `claude/reverent-curran-81b7f3` | 6e901f1 | 无 | 否 | 无 | 保留：不在 main |
| `claude/sad-nightingale-a94006` | 850e06f | 无（同名工作树为 detached，已另行移除） | 是 | `git tag --contains` 命中 W44 归档组 | **删除**，归档 tag：`archive/claude/sad-nightingale-a94006-20261214` |
| `claude/unruffled-torvalds-3e5941` | 38fe0d9 → 84f2716（第二轮复查时已被 W54 会话推进） | `.claude/worktrees/vigilant-chatterjee-f9e5c5`（干净） | 否（tip 84f2716 未合入） | 无 | 保留：分支带着 W54 未合入提交，原计划收口**中止** |
| `claude/vigilant-chatterjee-f9e5c5` | 850e06f | 无 | 是 | `git tag --contains` 命中 W44 归档组 | **删除**，归档 tag：`archive/claude/vigilant-chatterjee-f9e5c5-20261214` |
| `claude/w17-outbox-1212` | e0e7f99 | `.claude/worktrees/w17-outbox-1212`（干净） | 否 | 无 | 保留：不在 main |
| `claude/w17-outbox-850e06f` | 45a9920 | `.claude/worktrees/w17-outbox-850e06f`（干净） | 否 | 无 | 保留：不在 main |
| `claude/w17-remote-fix-1213` | 770ffd7 | `.claude/worktrees/w17-remote-fix-1213`（干净） | 否 | 无 | 保留：不在 main |
| `claude/w17-remote-pg-1213` | d4e7d33 | `.claude/worktrees/w17-remote-pg-1213`（干净） | 否 | 无 | 保留：不在 main |
| `claude/w17-remote-write-1213` | 53baddf | `.claude/worktrees/w17-remote-write-1213`（干净） | 否 | 无 | 保留：不在 main |
| `claude/w52-twojvm-1214` | e333185 | `.claude/worktrees/w52-twojvm-1214`（干净） | 否（领先 origin/main 1 笔） | 无 | 保留：未合入 |
| `claude/wonderful-kare-3eccb1` | 88f3a2a | 无 | 否 | 无 | 保留：不在 main |
| `claude/zen-feistel-ac80c5` | 5b13c69 | 无 | 否 | 无 | 保留：不在 main |
| `claude/zen-visvesvaraya-67867b` | 850e06f | 无 | 是 | `git tag --contains` 命中 W44 归档组 | **删除**，归档 tag：`archive/claude/zen-visvesvaraya-67867b-20261214` |
| `main` | 38fe0d9 | 主检出（干净，领先 origin/main 2 笔） | — | — | 保留：永不删 |
| `plan/v1230-4j-pin` | 85ff18f | 无 | 否 | 无 | 保留：不在 main |
| `w14-claim-settle` | fb936eb | 无 | 是 | `git tag --contains` 命中 `archive/20261213/w44/*` 等 | **删除**，归档 tag：`archive/w14-claim-settle-20261214` |

## 完整 worktree 盘点表（盘点时 15 个）

| worktree 路径 | HEAD | 分支 | 未提交 | 在 main | 归档 tag | 动作 |
|---|---|---|---|---|---|---|
| `D:/Rain6fish/KeelBase4J` | 38fe0d9 | `main` | 干净 | — | — | 保留（主检出） |
| `.claude/worktrees/b8-gapsync-1210` | b56fa66 | `chore/b8-gapsync-1210` | 干净 | 是 | 第二轮补打 | **移除 worktree**（第二轮） |
| `.claude/worktrees/b8-gapsync-landing-1212` | b026441 | `b8-gapsync-landing-1212` | 干净 | 是 | 第二轮补打 | **移除 worktree**（第二轮） |
| `.claude/worktrees/c1-mirror-1213` | aedda34 | `claude/c1-mirror-1213` | 干净 | 是 | 第二轮补打 | **移除 worktree**（第二轮） |
| `.claude/worktrees/g5-draft-verify-1203` | 5f543ff | detached | `?? main-repo/`（20K） | 否 | 无 | 保留：有未提交内容 + 不在 main |
| `.claude/worktrees/hungry-poincare-163624` | 4cb1a0c | `claude/mystifying-burnell-826a68` | 干净 | 是 | 无 | 保留：W32 保护件 + 缺归档 tag |
| `.claude/worktrees/sad-nightingale-a94006` | c56ade8 | detached | 干净 | 是 | `archive/20261213/w44/final-fix-1212` 精确指向 | **移除 worktree**（分支已另行删除） |
| `.claude/worktrees/vigilant-chatterjee-f9e5c5` | 38fe0d9 → 84f2716 | `claude/unruffled-torvalds-3e5941` | 干净（W54 产物已提交为 84f2716） | 否 | 无 | 保留：分支未合入，第二轮计划中止 |
| `.claude/worktrees/w17-outbox-1212` | e0e7f99 | `claude/w17-outbox-1212` | 干净 | 否 | 无 | 保留：不在 main |
| `.claude/worktrees/w17-outbox-850e06f` | 45a9920 | `claude/w17-outbox-850e06f` | 干净 | 否 | 无 | 保留：不在 main |
| `.claude/worktrees/w17-remote-fix-1213` | 770ffd7 | `claude/w17-remote-fix-1213` | 干净 | 否 | 无 | 保留：不在 main |
| `.claude/worktrees/w17-remote-pg-1213` | d4e7d33 | `claude/w17-remote-pg-1213` | 干净 | 否 | 无 | 保留：不在 main |
| `.claude/worktrees/w17-remote-write-1213` | 53baddf | `claude/w17-remote-write-1213` | 干净 | 否 | 无 | 保留：不在 main |
| `.claude/worktrees/w52-twojvm-1214` | e333185 | `claude/w52-twojvm-1214` | 干净 | 否 | 无 | 保留：未合入 |
| `D:/Rain6fish/tmp/w17-host-v0122` | 8e6591f | detached | `?? .../drill/`、`?? TheWriteLandedButTheEffectDidNotTest.java` | 是 | `v0.1.22` 精确指向 | 保留：有未提交内容（测试文件） |

## 实际删除清单

分支（4 条，均先打 dated 归档 tag 再 `git branch -D`）：

| 分支 | 删除前 SHA | 三条判据读数 | 归档 tag |
|---|---|---|---|
| `claude/sad-nightingale-a94006` | 850e06f | 在 main：`merge-base --is-ancestor` = 0；worktree 占用：无；归档：`git tag --contains 850e06f` 命中 4 个 W44 归档 tag | `archive/claude/sad-nightingale-a94006-20261214` |
| `claude/vigilant-chatterjee-f9e5c5` | 850e06f | 同上 | `archive/claude/vigilant-chatterjee-f9e5c5-20261214` |
| `claude/zen-visvesvaraya-67867b` | 850e06f | 同上 | `archive/claude/zen-visvesvaraya-67867b-20261214` |
| `w14-claim-settle` | fb936eb | 在 main：`merge-base --is-ancestor` = 0；worktree 占用：无；归档：`git tag --contains fb936eb` 命中 `archive/20261213/w44/*` 等 | `archive/w14-claim-settle-20261214` |
| `b8-gapsync-landing-1212`（第二轮） | b026441 | 在 main：`merge-base --is-ancestor` = 0；worktree 占用：其专属 worktree（干净）；归档：第二轮补打 | `archive/b8-gapsync-landing-1212-20261214` |
| `chore/b8-gapsync-1210`（第二轮） | b56fa66 | 同上（专属 worktree 干净） | `archive/chore/b8-gapsync-1210-20261214` |
| `claude/c1-mirror-1213`（第二轮） | aedda34 | 同上（专属 worktree 干净） | `archive/claude/c1-mirror-1213-20261214` |

`850e06f` 为 W44 合入提交（`merge(audit): land W44 Level 2 and Level 3 outbox`）。三条同指该提交的分支内容完全落在 `main` 历史中，删除只删引用，不删提交。

worktree（1 个）：

| worktree | HEAD | 读数 | 动作 |
|---|---|---|---|
| `.claude/worktrees/sad-nightingale-a94006` | c56ade8（detached） | 未提交：无；在 main：是；归档 tag：`archive/20261213/w44/final-fix-1212` 精确指向 | `git worktree remove` |
| `.claude/worktrees/b8-gapsync-1210`（第二轮） | b56fa66 | 未提交：无；在 main：是；归档 tag：第二轮补打 | `git worktree remove` |
| `.claude/worktrees/b8-gapsync-landing-1212`（第二轮） | b026441 | 未提交：无；在 main：是；归档 tag：第二轮补打 | `git worktree remove` |
| `.claude/worktrees/c1-mirror-1213`（第二轮） | aedda34 | 未提交：无；在 main：是；归档 tag：第二轮补打 | `git worktree remove` |

## 保留清单与理由（分组）

- **未合入 main（16 条分支 / 6 个 worktree）**：`backup/aw16-pin-attempt-20261107`、`claude/4j-pin-1230`、`claude/dreamy-swanson-38e407`、`claude/frosty-stonebraker-a78846`、`claude/g5-blocking-a-1202`、`claude/hungry-poincare-163624`、`claude/merge-precheck-n134-1121`、`claude/nostalgic-almeida-364dd2`、`claude/reverent-curran-81b7f3`、`claude/wonderful-kare-3eccb1`、`claude/zen-feistel-ac80c5`、`plan/v1230-4j-pin`、`claude/quizzical-proskuriakova-14960a`（W44，51b0c5f）、5 条 `claude/w17-*`、`claude/w52-twojvm-1214`（领先 1 笔）。内容不在 main，删了会丢。
- **原「在 main 但缺归档 tag」组（4 条分支 / 4 个 worktree）**：第二轮已收口 `b8-gapsync-landing-1212`、`chore/b8-gapsync-1210`、`claude/c1-mirror-1213` 三条；`claude/unruffled-torvalds-3e5941` 在第二轮复查时已被 W54 会话推进到 84f2716（新增 W54 收口提交，未合入 main），改按「未合入」组保留。
- **有未提交改动的 worktree（2 个）**：`g5-draft-verify-1203`（`main-repo/`）、`D:/Rain6fish/tmp/w17-host-v0122`（两个测试文件）。一律不删。
- **争议保护件**：`claude/mystifying-burnell-826a68`（4cb1a0c，worktree 占用 + 无归档 tag）与 `claude/quizzical-proskuriakova-14960a`（51b0c5f，不在 main），见下节。
- `main`：永不删。

## W32 / W44 争议件归属结论

### W32

- `ace5341`（`test(protocol): reproduce the claim_settle action-closure vector`）：
  - `git branch --contains ace5341` **为空**，`merge-base --is-ancestor ace5341 main` = 非 0 ⇒ 悬空提交；
  - 仅由救援 tag `rescue/w32-ace5341-20261214` 保活。**该 tag 未动、不得删除。**
- 重做件 `4cb1a0c`（同主题 `test(protocol): reproduce ...`）：已在 `main`；分支 `claude/mystifying-burnell-826a68` 指向它，并被 worktree `.claude/worktrees/hungry-poincare-163624` 占用。
- 结论：W32 的落点以 `4cb1a0c` 为准；`ace5341` 只作为历史救援点存在。该分支因「worktree 占用 + 无归档 tag」保留，本轮不动。

### W44

- `51b0c5f`（同主题复现提交）所在分支 `claude/quizzical-proskuriakova-14960a`：`is-ancestor` = 非 0 ⇒ **不在 main**，保留，未删。
- `850e06f`（W44 Level 2/3 outbox 合入）已在 main；三条同指它、且已被 W44 归档 tag 覆盖的分支本轮删除（内容均在 main，另加 dated tag）。
- `hungry-poincare-163624` 的归属错位：worktree 名为 `hungry-poincare-163624`，实际 checkout 的分支是 `claude/mystifying-burnell-826a68`（4cb1a0c）；分支 `claude/hungry-poincare-163624`（d35da15）本身**不在 main、也无 worktree**，单独保留。两者不是同一件东西。
- 结论：W44 争议面剩 `51b0c5f` 分支与 `claude/hungry-poincare-163624` 分支两处未合入内容；无删除动作。

## 附：状态确认

- 两轮删除前 `git status --porcelain`（主检出）均为空。
- 第二轮结束时：`git worktree list` 11 条（含主检出），`git branch --list` 22 条。
- `main` 在两轮之间被其他会话推进到 `0e6a8e2`（W67 handoff 提交），当前领先 `origin/main` 3 笔；本轮**未推送、未提交**。
- 新 tag 仅本地：7 个 `archive/<...>-20261214`。
