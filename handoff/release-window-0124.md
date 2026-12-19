# 19:00 发布窗口 · 0.1.24 合入 main —— 已停下，未推送

时间：2026-12-16 19:00 窗口（定时任务 `release-window-0124`）
结论：**步骤 3 判据不满足（不能 ff-only）⇒ 未合并、未推送、未等 CI。** 未打 tag、未发布、未构建/部署宿主。

## 一、阻断原因

`git merge-base --is-ancestor main claude/youthful-aryabhata-ca9ff4` 失败：

```
main...branch  =  2  3      （左 = main 独有 2 笔，右 = 发布分支独有 3 笔）
```

发布分支从 `ab7e710` 切出，之后 **main 上又落了两笔 web 提交**，发布分支没有它们。

### main 独有（远端也没有，属本次窗口期间新落的改动）

| 提交 | 时间 | 标题 | 触及文件 |
|---|---|---|---|
| `850d684` | 2026-12-16 23:07:53 | fix(web): bound the anonymous readiness DB probe — 给匿名就绪探测加上限 | `keelbase4j-core/.../web/ReadinessController.java`（+4） |
| `e68ff68` | 2026-12-16 23:40:39 | docs(web): note that the readiness revision prefix is intentional — 注明就绪清单的 revision 前缀是有意公开 | 同上（+3，注释） |

两笔仅存在于本地 `main`；`git branch -a --contains e68ff68` 只有 `main`。未推任何远端。

### 发布分支独有

| 提交 | 时间 | 标题 |
|---|---|---|
| `bd0c3dc` | 23:01:42 | chore(release): the line moves to 0.1.24 — 版本线收束到 0.1.24 |
| `2f0344c` | 23:03:20 | docs(changelog): add the 0.1.24 entry — 补写 0.1.24 的 CHANGELOG 条目 |
| `a0ba470` | 23:43:09 | chore(release): close the module parents onto 0.1.24 — 模块 parent 版本一并收束到 0.1.24 |

### 文件层面

两侧改动**不重叠**（发布会话动 pom / CHANGELOG / docs；main 那两笔只动 `ReadinessController.java`），
普通 merge 不会冲突 —— 但任务要求 ff-only，且明确「不许造 merge 绕过」，故不动。

**实质影响**：发布分支的 `ReadinessController` 缺少 `statement.setQueryTimeout(2)`（匿名就绪探测的语句上限）
与那条 revision 前缀注释。若把发布分支直接推上去，发布物会**丢掉 main 上已有的探测上限修复**。
发布说明与 CHANGELOG 未提这项，所以不算「说明超载」，但代码会回退一个真实修复。

## 二、已完成的前置核对（只读）

| 步骤 | 结果 |
|---|---|
| 1. `git status --short` | 仅 `M handoff/w68-4j-backlog-2026-12-14.md`、`?? handoff/backlog-status-2026-12-15.md`；无 pom / 发布说明的未提交改动 ✅ |
| 1. `git log --oneline -6`（main） | `e68ff68 · 850d684 · ab7e710 · 5f1a6b4 · cc7e575 · 10876d2`，尖端 `e68ff68` ✅ |
| 2. `grep 0.1.24-SNAPSHOT`（main） | 8 处命中（父 pom + 7 模块），main 仍是 `0.1.24-SNAPSHOT` 开发线 ✅ 符合预期 |
| 2. 发布分支上的 SNAPSHOT | 无命中；reactor = `0.1.24`（非 SNAPSHOT，发布窗口）✅ |
| 2. `check-post-release-bump.mjs --root .` | `OK main is 37 commit(s) past v0.1.23; reactor is 0.1.24-SNAPSHOT`，exit 0 ✅ |
| 3. ff-only | **失败 —— 见上** ❌ |

## 三、远端状态（未改动）

| 位置 | SHA |
|---|---|
| `origin/main` | `678725ba99e73b3e66499bf696946d201f2a9521` |
| `gitee/main` | `678725ba99e73b3e66499bf696946d201f2a9521` |
| 本地 `main` | `e68ff68819ead448c1ef2f5f2e8483dc684c411e`（领先两远端 9 笔） |
| 发布分支（本地） | `a0ba47018613ee69a9680039a2e8c4c3ff5f0e8f` |
| 发布分支（远端） | 两远端均无此分支 |

## 四、未执行的动作

- 未 `git merge`、未 rebase、未强推、未建 merge 提交、未改写任何历史；
- 未 `git push origin main` / `git push gitee main`；
- 未 `gh run list` / `gh run watch`（没有新提交可跑）；
- 未打 tag、未发布 Central、未构建或部署宿主；未动宿主 `claude/loving-kowalevski-5c1245`。

## 五、需要用户裁的三条路（都未执行）

1. **把 main 那两笔并入发布分支，再 ff**：把 `youthful-aryabhata-ca9ff4` 变基或合并到含 `850d684`/`e68ff68`
   的基底上，然后 main ff 到它。要动发布分支历史（尚未推过，改写代价为零）。
2. **直接 merge（非 ff）**：在 main 上生成一个合并提交把发布分支并进来 —— 任务当前明确禁止，需用户解禁。
3. **先推 main 现有 9 笔、暂缓 0.1.24**：只完成「推 main」，发布窗口另行安排。

建议取 1：发布分支未推过，`git rebase ab7e710` 之外的代价只是把基底换成 `e68ff68`（两笔 additive、无冲突），
发布物就能同时带上探测上限修复；但这是改写发布分支历史，需用户点头。
