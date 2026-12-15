# P1-03 · 契约 pin 落后的每周读数（2026-12-14）

范围：只读脚本与 workflow，跑三次脚本读数，写本交接件。
**未改 workflow、未改脚本、未跑构建、未提交、未推送。** 本文件是未跟踪文件。

## 1. 现状（有 grep 证据）

- `scripts/check-pin-lag.sh` 头注自述：「**有意**不加 `schedule:`」，lag 从不判红；给出的替代是
  crontab 示例 `0 3 * * 1 … check-pin-lag.sh --strict`（头注第 36–39、72–74 行）。
- `.github/workflows/ci.yml` 的触发只有 `on: push: branches [main]` 与 `on: pull_request: branches [main]`
  （第 108–112 行）；`release.yml` 只有 `on: push: tags: v*`（第 23–26 行）。两个文件都没有 `schedule:`；
  全 workflow 目录里 `cron` 只出现在注释中。
- 现有 CI 只做两件事：`contract-pin` job 先跑 `--pins-only --strict`（ci.yml:350，release.yml:93），
  再跑不带 `--strict` 的落后报告、阈值 `--lag 2`，结果转成 `::warning::`，且 `continue-on-error`
  （ci.yml:357–372）。也就是说：**落后只有在有人推送时才会被看一眼，且永不变红。**
- 现状与 W67 §5 一致：W67 只证明了两个 workflow 的 pin 一致且为 `v1.28.0`，未读最新 tag 落后。
- 本仓当前状态（读数时）：parent pom `0.1.23-SNAPSHOT`，pin `v1.28.0`。

## 2. 本次读数（本机，2026-12-14）

| 命令 | 退出码 | 输出 |
|---|---|---|
| `bash scripts/check-pin-lag.sh --print-pin` | 0 | `v1.28.0` |
| `bash scripts/check-pin-lag.sh --pins-only --strict` | 0 | `contract pin: ci.yml=v1.28.0 release.yml=v1.28.0` / `pins-only: compared the two workflow pins and their shape; the newest-tag lag was not read.` |
| `bash scripts/check-pin-lag.sh --strict` | 0 | `contract pin: ci.yml=v1.28.0 release.yml=v1.28.0` / `newest tag:   v1.28.0 (from remote https://github.com/rain6fish/keelbase-contract.git)` / `pin is within the allowed window: 0 released tag(s) behind (allowed 1).` |

结论：截至 2026-12-14，差距为 0 个已发布 tag（允许 1），无提醒。

退出码口径（脚本头注 + 实现）：`0` 只报告；`1` = `--strict` 且提醒成立（落后超过阈值、两处 pin
不一致、pin 不是发布 tag、或 pin 不在来源 tag 列表里）；`2` = 用法/环境问题（读不到 pin、没有 tag、
远端不可达）。

## 3. 每周读数的最小方案（两种，代价并列，不替决定）

共同部分：记录格式固定为**一行**——`日期 | 命令 | 退出码 | pin | newest tag | 备注`。周一跑，日期即周一日期。

### 方案 A：不加 `schedule:`，人工/AI 每周读一次并落盘

- **记录位置**：仓内追加型账本，建议 `handoff/pinlag-weekly-log.md`（一张表，只追加、不改旧行；随
  正常提交进入 git，因而「可引用」且不会过期）。备选：私库执行日志，但那要跨仓才看得到。
- **谁跑**：P1-03 的责任人（当前标 AI）。每周一由会话按本条跑三条命令、追加一行；用户也可用一条命令自查。
- **升级路径**：`exit 0` → 记一行；`exit 1` → 记一行并在备注写「已触发提醒（落后 N）」与下一次
  bump 计划（`scripts/sync-vectors.sh --bump <tag>`，CT-4 顺序），两周内未 bump 则升级给用户；
  `exit 2` → 记为「未核」（不是发现），次日重试一次，连续两周 `exit 2` 才升级。
- **代价**：零基础设施、不改 workflow、记录在 git 里、发布窗口期间也安全。弱点是**依赖人记得**：
  没有自动触发，漏掉时无人报警；P1-03 的验收判据「连续两周无记录 ⇒ 未达」本身也要有人去查账本。
  可以靠日历/会话提醒补，但那仍是人。

### 方案 B：加 `schedule:`（必须是**新建的独立 workflow**，不加进 ci.yml）

- **形态**：新增 `.github/workflows/pin-lag-weekly.yml`，只含 `on: schedule: cron "0 3 * * 1"` 与
  一个 job：checkout → `bash scripts/check-pin-lag.sh --strict`。**不能**把 `schedule:` 加到 ci.yml：
  那会连几条 Maven 腿一起每周跑（脚本头注与 ci.yml:325 都点明这一点）。
- **记录位置**：Actions 运行日志 / step summary。要变成「可引用的账本」，还得要么让 bot 提交一行
  （需要写权限 token）、要么自动开 issue——两者都扩大权限面；否则运行记录会随日志过期。
- **谁跑**：GitHub 定时任务；失败时 GitHub 通知最近改动者。
- **升级路径**：脚本 `exit 1` 让 job 红（这正是 `--strict` 的语义），`exit 2` 建议 `continue-on-error`
  并记「未核」，避免远端抖动变红；红了两周没人 bump，再由人升级。
- **代价**：真正自动、不依赖记忆；但多一个 workflow 文件与一条定时链路，需要有人 review；契约远端
  可达性成了每周任务的前提（公开仓，无需 secret）；GitHub 对长期无活动的公开仓会**自动停用 schedule**，
  安静仓恰好最需要这条读数时它可能已被停；且「红在常态」的风险仍在——CT-4 说落后一个窗口是常态，
  所以定时任务要么用 `--lag 2` 或只警告，要么接受一次计划内的红。另：本次任务明确不预设改 workflow，
  方案 B 的落地需单独授权。

**两种方案的差别一句话**：A 把可靠性押在「有人每周记得」，B 把可靠性押在「定时链路还在且有人看红」；
两者都还需要一条「两周无读数/无动作就升级」的规则。

## 4. 推荐（建议，不代替决定）

先走 **A**：当前 W2 正在发版，不动 workflow 最稳；账本进 git，读数可引用，成本近零。若连续两个周一
漏记（即 P1-03 已判未达），再评估 B 的独立 workflow——届时应取 `--lag 2` 或「警告 + 自动开 issue」，
避免常态红。是否改 workflow 由用户/backlog 责任人决定。

## 5. 停止条件

- 契约远端不可达 ⇒ **记「未核」**，不当成落后、不当成失败；不为此改阈值或加 `--contract` 的假绿。
- 需要改 workflow / 加 token / 动发布相关文件 ⇒ 停，只登记方案。
- 读数与账本冲突时，以当次命令输出为准，并在备注写明重跑时间。

## 6. 边界

- 本次读数是单点快照；`--strict` 用的是脚本默认阈值 1，CI 的警告步用的是 `--lag 2`，两者口径不同，
  账本备注需写明用的是哪个阈值。
- 本文件未提交、未推送；账本文件尚未创建（方案未定）。
- 未运行 `release-gate.sh`，不声称任何门禁全绿。
