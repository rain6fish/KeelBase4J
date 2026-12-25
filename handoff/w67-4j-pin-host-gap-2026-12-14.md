# W67 · 4J 侧读数与台账（2026-12-14）

只读读数，未改代码、未提交、未推送。共用检出，本文件是本次唯一的写入。

## 1. 读数表

| 项 | 读数 | 退出码 / 备注 |
|---|---|---|
| `check-pin-lag.sh --print-pin` | `v1.28.0` | 0 |
| `check-pin-lag.sh --pins-only --strict` | `ci.yml=v1.28.0 release.yml=v1.28.0` | 0（该脚本自述「最新 tag 落后」未读，只比两处 pin 与形状） |
| 契约 pin（工作流） | `ci.yml:270` = `v1.28.0`；`release.yml:183` = `v1.28.0` | 两处一致 |
| 场景包 pin（非契约 pin） | 两文件均为 `ref: v1.5.2`（`path: main-repo`，来自 `rain6fish/KeelBase`） | 同一版本，非契约仓 |
| `pom.xml:16` | `0.1.23-SNAPSHOT` | 未发布开发线 |
| `sync-vectors.sh --check` | `262 files, no drift` | 0 |
| 快照比对对象 | 本机合同检出 `v1.28.0`（`f27300c`）；主仓检出 `v1.5.2-32-g1dcd34c0`（比 pin 领先 32 个提交） | 本地检查读的是工作树而非 pin；CI 的 `vector-drift` job 按两个 pin 检出并通过，见 §3 |
| 最新 CI run | `49103653962`，`headSha=01cbc6b`（origin/main tip），`conclusion=success` | 12 个 job，非 success **0** |
| 本地 main 同步 | `origin/main...HEAD` = `0 2` ⇒ **领先 2**、落后 0；工作树干净 | 领先的两个提交（`4cb1a0c`、`38fe0d9`）尚未推送，故无 CI |

## 2. 三方版本矩阵

> **〔2026-12-25 记录更正〕** 下表宿主 `KeelBase-Vue-Pro` 行为 **2026-12-14 读数**，已过时。宿主 pin 此后两次抬升：
> **0.1.24 / v1.28.0**（`KeelBase-Vue-Pro` `2a3094d20e`，2026-12-19）→ **0.1.25 / v1.30.0**（`7dac110d40`，2026-12-24）。
> 现行宿主值以 `0.1.25` / `v1.30.0` 为准；下文其余读数保留为当日快照。

| 实体 | 运行时版本 | 声明/期望的契约 |
|---|---|---|
| 已发布运行时（Maven Central） | `0.1.22`（tag `v0.1.22` = `8e6591f`，Central `lastUpdated=2026-11-30`） | `v1.24.0`（tag 的 `ci.yml:270` / `release.yml:183` 均 pin `v1.24.0`；场景 `v1.5.1`） |
| 当前 `main`（未发布） | `0.1.23-SNAPSHOT`（`pom.xml:16`） | `v1.28.0`（两工作流一致） |
| 宿主 `KeelBase-Vue-Pro` | pin `0.1.22`，4 处声明（`yudao-server` ×2、`yudao-module-ai1-springai`、`keelbase-codegen`） | 声明 `v1.24.0`（README「Host pin and capability」行）；宿主配置文件中无独立的契约 pin |

一行版：**已发布运行时 0.1.22 → 期望契约 v1.24.0；当前 main pin v1.28.0；宿主 pin 0.1.22 / 声明 v1.24.0。**
这是**已声明的差距**（开发线领先四个契约版本、宿主停在发布档），**不是阻断**：宿主只消费 0.1.22 的应答范围，
`claim_settle`（v1.25.0 引入）在宿主无生产路径命中。

附注：GitHub Releases 列表止于 `v0.1.20`，但 tag `v0.1.21`/`v0.1.22` 已在远端、其 Release 工作流均 success、
Central 已有 `0.1.22`。原因是 `release.yml` 只发 Central、不创建 GitHub Release —— 是**口径差**，不是缺发布。

## 3. 最新 CI 逐 job（run 49103653962，枚举自 `--json jobs`，共 12 个）

| # | job | 结论 |
|---|---|---|
| 1 | Vendored snapshot matches its sources | success |
| 2 | main has moved past the latest release and the line is a SNAPSHOT | success |
| 3 | The publish set builds the way a release would build it (JDK 25) | success |
| 4 | Protocol conformance (JDK 25) | success |
| 5 | Comment blocks read English then Chinese | success |
| 6 | Protocol conformance (JDK 17) | success |
| 7 | No local coordinate claims a release it was not built from | success |
| 8 | Commit messages keep the bilingual order | success |
| 9 | Both workflows pin one contract version | success |
| 10 | Both object-key gates agree with themselves | success |
| 11 | No declared dependency is a known-vulnerable version | success |
| 12 | The publish set builds the way a release would build it (JDK 17) | success |

非 success：**0**，无需归因。另见 §1：本地领先的两个提交尚无 run，不能算进这次绿。

## 4. 推送收口清单

| 仓 | 与远端差距 | 是否已推 | 结论 |
|---|---|---|---|
| `KeelBase4J` | 领先 2、落后 0 | 否 | **未获点名 ⇒ 不推** |
| `KeelBase-Vue-Pro`（宿主） | 领先 7、落后 0；另有未跟踪 `handoff/w53-w13-dryrun-2026-12-14.md` | 否 | **未获点名 ⇒ 不推**；其余会话在办，仅只读 |
| `KeelBase`（主仓） | 领先 2、落后 0；另有未跟踪 handoff 文件 | 否 | **未获点名 ⇒ 不推** |
| `keelbase-contract` | 0/0（`main`，与 `origin/main` 一致） | — | 无需推 |

本次没有执行 `git push`、`git commit`、`git tag`。4J 工作树除本文件外干净。

## 5. 未覆盖 / 提请注意

- `check-pin-lag.sh` 的「最新 tag 落后」这一半没被本次命令读取（脚本自述）；本台账只证明两工作流 pin 一致且为 `v1.28.0`。
- 本地 `sync-vectors --check` 读的是工作树（主仓检出比 `v1.5.2` 领先 32 个提交），与 CI 按 pin 检出的语义不完全相同；CI 侧已绿。
- GitHub Release 列表与 Central 发布版本的口径差（§2 附注）若要让外部读者看明白，需要一次显式的发布说明动作，不在 W67 范围内。
