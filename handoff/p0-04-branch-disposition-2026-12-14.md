# P0-04 · 分支与 worktree 去留记录（2026-12-14）

来源：W68 backlog P0-04；前置盘点见 `handoff/w71-4j-branch-closeout-2026-12-14.md`。

**本件只记录，不删除、不推送、不跑构建、不切分支。** 未执行任何 `branch -D` / `worktree remove` / `push` / 提交。

## 判据（沿用 W71）

1. **内容在 `main`**：`git merge-base --is-ancestor <ref> main` 退出码 0；辅以 `git cherry main <branch>`
   看补丁等价（`-` = main 已有等价补丁，`+` = 没有）。
2. **是否被 worktree 占用**：`git worktree list` 中存在指向该分支的检出。
3. **是否有归档 tag**：`git tag --contains <sha>` / `--points-at <sha>` 非空。

任一不满足 ⇒ 结论「保留」。`main` 与有未提交改动的 worktree 永不动。

## 读数快照

- 读取时间：2026-12-14 18:56（本地）。
- 读取期间 `main` 被其他会话连续推进：`1212749 → d758401 → 54bb270 → c227520 → f2cda58`。
  下表读数在 **`main @ f2cda58`** 上重新核过一遍，7 个对象全部 `is-ancestor = 1`（不在 main）；
  收尾时在 **`main @ 244124b`** 上再核一次，结论不变。
- `git worktree list` 共 14 条（含主检出）；`git branch -vv` 共 24 条分支（含 `main`）。
- 相对 W71 盘点新增的 worktree：`frosty-rosalind-bce20d`、`w17-bl09-1214`、`zealous-booth-7b6c65`。
- 本地 tag 共 72 个；与本节对象相关的归档 tag：**无**（7 个 `archive/<...>-20261214` 均不包含下表任何 SHA）。

## 逐对象判定

| 对象 | SHA | ① 在 main | ② worktree 占用 | ③ 归档 tag | 未合入笔数 / 等价补丁 | 结论 |
|---|---|---|---|---|---|---|
| `claude/unruffled-torvalds-3e5941`（W54 交接件提交） | `84f2716` | 否（ancestor=1） | 是：`.claude/worktrees/vigilant-chatterjee-f9e5c5`，干净，HEAD 即该分支 | 无 | 1 笔（`docs(handoff): record the W54 claim_settle closeout verification`）；`cherry` = `+` | **保留** |
| `claude/quizzical-proskuriakova-14960a`（W44 争议件） | `51b0c5f` | 否（ancestor=1） | 否 | 无 | 1 笔；`cherry` = `-`（main 已有等价补丁 `4cb1a0c`） | **保留** |
| `claude/w17-outbox-1212` | `e0e7f99` | 否（ancestor=1） | 是：`.claude/worktrees/w17-outbox-1212`，干净 | 无 | 7 笔；`cherry` = `+` | **保留** |
| `claude/w17-outbox-850e06f` | `45a9920` | 否（ancestor=1） | 是：`.claude/worktrees/w17-outbox-850e06f`，干净 | 无 | 7 笔；`cherry` = `+` | **保留** |
| `claude/w17-remote-fix-1213` | `770ffd7` | 否（ancestor=1） | 是：`.claude/worktrees/w17-remote-fix-1213`，干净 | 无 | 8 笔；`cherry` = `+` | **保留** |
| `claude/w17-remote-pg-1213` | `d4e7d33` | 否（ancestor=1） | 是：`.claude/worktrees/w17-remote-pg-1213`，干净 | 无 | 8 笔；`cherry` = `+` | **保留** |
| `claude/w17-remote-write-1213` | `53baddf` | 否（ancestor=1） | 是：`.claude/worktrees/w17-remote-write-1213`，干净 | 无 | 7 笔；`cherry` = `+` | **保留** |
| `claude/frosty-rosalind-bce20d`（W52 新 worktree） | `5ae0965` | 否（ancestor=1） | 是：`.claude/worktrees/frosty-rosalind-bce20d`，干净 | 无 | 3 笔（`e333185`、`d9e08f4`、`5ae0965`）；`cherry` = `+` | **保留** |

### 逐条理由与细节

**1. `84f2716` / `claude/unruffled-torvalds-3e5941` —— 保留**

- 只新增 `handoff/w54-claim-settle-closeout-2026-12-14.md`（190 行）；该文件**不在 main**
  （`main:handoff/` 下只有 `fp11-…`、`generated-readface-1121.md`、`push-order-amend-1126.md`、
  `w67-4j-pin-host-gap-2026-12-14.md`）。
- 判据①不满足（1 笔未合入，且 main 无等价补丁）⇒ 保留。worktree 干净且 HEAD 就在该分支上，
  另两个判据也不构成删除条件（②占用、③无 tag）。

**2. `51b0c5f` / `claude/quizzical-proskuriakova-14960a` —— 保留（内容已在 main，但缺归档 tag）**

- 补丁等价成立：`git cherry main` 命中 `-`；把 `51b0c5f` 新增的
  `keelbase4j-protocol/src/test/java/cn/com/keelbase/protocol/AuditPayloadActionsTest.java`
  与 main 中 `4cb1a0c` 版本逐字节比对，`git diff` **为空**；与 W54 交接指针
  （补丁哈希同为 `3e5080…`、blob 相同）一致。
- 但判据①按祖先条件仍不满足，判据③无 tag ⇒ 按规则**保留**，不在这里补 tag、不删。
- 无 worktree 占用（判据②本身满足）。

**3–7. 五个 `claude/w17-*` —— 全部保留**

- 各自专属 worktree 均干净、HEAD 与分支名一致；均不在 main，且 `cherry` 全为 `+`（无等价补丁）。
- 三个 remote 系分支互相包含：`53baddf`（remote-write）是 `770ffd7`（remote-fix）与 `d4e7d33`（remote-pg）
  的共同祖先；`770ffd7` 新增的「远端写收回写声明租约门」按 W52 交棒指针**需产品裁决**，未合并。
- `w17-outbox-1212`（`e0e7f99`）与 `w17-outbox-850e06f`（`45a9920`）提交主题相同、SHA 不同，
  是两个变体，不能互相替代。

**8. `5ae0965` / `claude/frosty-rosalind-bce20d` —— 保留**

- 3 笔相对 main 未合入：`e333185`（两 JVM 幂等）、`d9e08f4`（PG 上跑两 JVM 演练）、`5ae0965`（记录基线）。
- worktree 干净；无归档 tag；W52 交棒指针说明「三项已收口，未推送、未合并、未打 tag」，停在 ADR 等产品裁决。

## 下一步由谁处理

| 对象 | 负责方 | 下一步（均需明确指示后才动） |
|---|---|---|
| `84f2716` | W54 会话（`w54-claim-settle`，当前 idle） | 决定合入 main（纯文档）或先打 `archive/…` 再删分支；worktree `vigilant-chatterjee-f9e5c5` 随分支一并处理 |
| `51b0c5f` | W32/W44 仲裁方（用户） | 等价性已证；若确认以 `4cb1a0c` 为准，可打 `archive/claude/quizzical-proskuriakova-14960a-20261214` 后删分支 |
| 五个 `claude/w17-*` | W17 线负责人 | 先裁 `770ffd7` 的远端写租约门；裁决后其余四分支按结论合并或归档 |
| `5ae0965` | W52 会话（`w52-w17-l2`，当前 idle） | ADR-0019 L2 落地裁决后再定合并；在此之前保留 |

## 附：本次读取中发现、不属本任务范围的事项

- `zealous-booth-7b6c65`（`1059104`）worktree **有未提交改动**：4 个已修改文件
  （`handoff/w56-audit-create-2026-12-14.md`、`keelbase4j-generator` 两处、`scripts/demo-generated-app.sh`），
  按规则永不动，建议交 W56 会话确认。
- `g5-draft-verify-1203` 仍有未跟踪 `main-repo/`（W71 已记录）。
- `w17-bl09-1214`（`732e3b3`）已在 main，但 worktree 内有未跟踪 `drill/` 目录，属 W17 线自管。
- main 在本件读取期间被其他会话推进约 5 次（见「读数快照」），后续以最新 main 复核祖先条件为准。

## 状态声明

本件**只记录**：未删除任何分支或 worktree、未打 tag、未提交、未推送、未跑构建、未切换分支。
