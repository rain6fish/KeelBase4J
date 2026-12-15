# W69 夜间守卫与 CI 观察快照（2026-12-14）

只读快照：未提交、未推送、未改代码。观察窗口为各仓 `gh run list --limit 10`
（实际覆盖 2026-12-10 ～ 2026-12-13；快照时 12-14 尚无新 run）。
命令一律按 `--repo` 指定远端仓，结论只对这些 run 成立。

## 一、四仓最近 run

### 4J · `rain6fish/KeelBase4J`

| run id | 工作流 | sha | 事件 | 结论 | 时间(UTC) |
|---|---|---|---|---|---|
| 49103653962 | CI | 01cbc6b | push | success | 12-13 11:25 |
| 49081002057 | CI | cf4e299 | push | success | 12-13 07:17 |
| 49053873918 | CI | bc3a1fd | push | success | 12-13 01:58 |
| 48967702433 | CI | b026441 | push | success | 12-12 11:16 |
| 48911396178 | CI | af4e7d8 | push | success | 12-12 01:13 |
| 48909669314 | CI | 57fd2a7 | push | success | 12-12 00:59 |
| 48909367014 | CI | 64999fa | push | success | 12-12 00:56 |
| 48901786554 | CI | 850e06f | push | success | 12-11 23:55 |
| 48793083677 | CI | e906c53 | push | success | 12-11 13:32 |
| 48772209051 | CI | 30ff065 | push | success | 12-11 11:20 |

近 10 次全部 success；最新尖端 run `49103653962` 已逐 job 枚举：**12/12 success**，非 success = 0。
4J 无定时工作流（只有 CI 与 Release），因此不存在夜间漏跑。

### 主仓 · `rain6fish/KeelBase`

| run id | 工作流 | sha | 事件 | 结论 | 时间(UTC) |
|---|---|---|---|---|---|
| 49145949964 | Dependabot Merge | 5999cf8 | schedule | success | 12-13 18:18 |
| 49091843357 | G5 artifact contract (advisory) | 5999cf8 | schedule | success | 12-13 09:18 |
| 49084526385 | P0-19 readings (nightly) | 5999cf8 | schedule | success | 12-13 07:58 |
| 49081632120 | CI | 5999cf8 | push | success | 12-13 07:24 |
| 49081632052 | Contract matrix | 5999cf8 | push | success | 12-13 07:24 |
| 49081632033 | CodeQL | 5999cf8 | push | success | 12-13 07:24 |
| **49080990427** | **CI** | **de95afd** | push | **failure** | 12-13 07:17 |
| 49080990332 | CodeQL | de95afd | push | success | 12-13 07:17 |
| 49080990307 | Contract matrix | de95afd | push | success | 12-13 07:17 |
| 49080990263 | Compose Image Scan | de95afd | push | success | 12-13 07:17 |

三个定时任务（P0-19 夜间读数 / G5 咨询性契约 / Dependabot 合并）均 success，各 1 job。

### 宿主 · `rain6fish/KeelBase-Vue-Pro`

| run id | 工作流 | sha | 事件 | 结论 | 时间(UTC) |
|---|---|---|---|---|---|
| 49103679588 | Real-stack scenario gates | 0fce8c6 | push | success | 12-13 11:25 |
| 49103679543 | CI | 0fce8c6 | push | success | 12-13 11:25 |
| 49080920903 | Real-stack scenario gates | da2116f | push | success | 12-13 07:16 |
| **49080920892** | **CI** | **da2116f** | push | **failure** | 12-13 07:16 |
| 48963111145 | Real-stack scenario gates | 45382cd | push | success | 12-12 10:26 |
| 48963111125 | CI | 45382cd | push | success | 12-12 10:26 |
| 48901181176 | Real-stack scenario gates | 4cf6e44 | push | success | 12-11 23:50 |
| 48901181073 | CI | 4cf6e44 | push | success | 12-11 23:50 |
| 48780501785 | CI | 7e1c3bb | workflow_dispatch | success | 12-11 12:14 |
| 48539625347 | CI | 2ec7fa2 | push | success | 12-10 11:51 |

宿主无定时工作流。

### 契约仓 · `rain6fish/keelbase-contract`

| run id | 工作流 | sha | 事件 | 结论 | 时间(UTC) |
|---|---|---|---|---|---|
| 48771923542 | Tag lineage | f27300c | push | success | 12-11 11:19 |
| 48771923110 | CI | f27300c | push | success | 12-11 11:19 |
| 48766071887 | CI | 7a260ae | push | success | 12-11 10:41 |
| 48765859420 | Tag lineage | 7a260ae | push | success | 12-11 10:40 |
| 48053475799 | CI | e60d10e | push | success | 12-08 11:49 |
| 48053475598 | Tag lineage | e60d10e | push | success | 12-08 11:49 |
| 47641948289 | Tag lineage | 6b1059d | push | success | 12-06 11:05 |
| 47513546891 | CI | 6b1059d | push | success | 12-05 11:15 |
| 46112121328 | CI | 0e370fd | push | success | 11-28 05:26 |
| 46108143952 | Tag lineage | 0d45fa1 | push | success | 11-28 04:34 |

契约仓无定时工作流；近 10 次全部 success。

## 二、非 success run 的全部 job 枚举与归因

两笔非 success run 均用 `gh run view <id> --json jobs` **枚举全部 job**（不依赖网页前 12 行）。

### 1. 主仓 CI `49080990427`（sha `de95afd`，push）

- **job 总数 39；非 success 1。**
- 红格：`audit-vocabulary`，失败步骤 `Run node scripts/check-audit-vocabulary.mjs`。
- 失败输出（原文摘录）：
  - `zh 字典缺覆盖声明词条（或没放在根级）：coverageGap_tool-output-not-in-audit-row`
  - `en 字典缺覆盖声明词条（或没放在根级）：coverageGap_tool-output-not-in-audit-row`
- 处理：下一次推送 `5999cf8`（`fix(i18n): add the tool-output coverage-gap vocabulary`，改
  `Web-Admin-Vue/src/i18n/{zh,en}.ts` 各 +2 行）后，CI run `49081632120` 全绿。
- 归因：**记录漂移**。新增的覆盖缺口声明（`coverageGap_tool-output-not-in-audit-row`）未同步进两份词典；
  闸门按设计拦下，没有产品行为错误。同一 run 其余 38 个 job 全 success。

### 2. 宿主 CI `49080920892`（sha `da2116f`，push）

- **job 总数 13；非 success 1。**
- 红格：`Every script test this repository ships runs`，失败步骤 `Run every script test`。
- 测试汇总：512 条，pass 509 · **fail 1** · skipped 2。
- 失败子测试：#257 `the host-up test strips the caller's bootstrap-only names before it spawns the wrapper`
  （`scripts/gates.test.mjs:371/379`）；`strictEqual` **expected 2 / actual 3**，
  报错句 `both spawn helpers must build the same sanitized env`。
- 处理：`9e4f1191`（`expect three sanitized-spawn sites after da2116f`）把期望值改为 3，
  合并 `0fce8c64` 后 CI run `49103679543` 全绿。
- 归因：**记录漂移**。闸门把「脱敏 spawn 点数」写死为 2，`da2116f` 新增第三处直连 spawn 后断言未同步；
  确认第三处同样脱敏后改期望值 —— 闸门确实拦到了真实变更，但不是产品缺陷。

### 四类归因合计

| 类别 | 数量 | 说明 |
|---|---|---|
| 真缺陷 | 0 | 两笔红格均未指向产品行为错误 |
| 环境低于修复线 | 0 | 无 runner / JDK / 镜像 / 依赖下载类失败 |
| 记录漂移 | 2 | 词典缺词条 1；断言计数未随新增 spawn 同步 1 |
| 被吞掉的失败 | 0 | 39/13 个 job 全枚举；无 success job 内含 failure 步骤；两笔红格在下一次推送后均转绿 |

## 三、漏红与未核项

- 观察窗口内**只有上述两笔**非 success run；其余全部 success，无漏红迹象。
- 定时任务只存在于主仓：P0-19 nightly（12-13 07:58Z）· G5 advisory（12-13 09:18Z）·
  Dependabot Merge（12-13 18:18Z）均 success。12-14 的 nightly 在快照时刻（约 05:0xZ）尚未到点，
  **未跑不等于漏跑**；更早的定时 run 不在近 10 条窗口内，**未核**。
- 4J `Release`、宿主 `Java CI with Maven` / `yudao-ui-admin CI` 未出现在近 10 次 run 中：
  **未触发 ≠ 通过**，本次未核。
- 各仓只逐 job 枚举了两笔失败 run；绿 run 未逐 job 复核（结论字段为 success，但不构成逐 job 证据）。

## 四、4J 本地未推尖端 vs 已绿尖端

- 已推尖端：`origin/main` = **`01cbc6b`**，run **`49103653962`（12/12 success）** —— 这是唯一可称「已绿」的尖端。
- 本地 `main` 实际领先 **4 笔**（非交办所述的 3 笔）：
  `4cb1a0c` · `38fe0d9` · `0e6a8e2` · **`732e3b3`**。
  这 4 笔**尚未推送，没有任何 CI**；不得写成已绿，也不得把本地尖端与 `01cbc6b` 的绿混为一谈。

## 五、绿不等于能力验证

以上绿只证明**确定性门禁**在对应 sha 上跑通；不含真模型适配器、PostgreSQL 方言、宿主真实栈的
夜间可用性（这些门禁不在 CI 内），也不证明发布物可发 —— 发布仍需 release 彩排与本机全量验证。
