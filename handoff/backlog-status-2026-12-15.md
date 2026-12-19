# W68 · 4J backlog 状态回填（2026-12-15）

对象：`handoff/w68-4j-backlog-2026-12-14.md` 的 P0-05 与 P1-02–P1-09。
口径：读代码 + `git log` + 各交接件；外部读数用只读 `gh`。P2 与已完成项未重排、未改判据。
本文件与 backlog 的改动均**未提交、未推送**。

## 1. 逐项状态

| 编号 | 状态 | 证据 | 未闭合部分 |
|---|---|---|---|
| P0-05 | 部分（每日在办） | `handoff/p0-05-daily-ci-2026-12-15.md`（`7f07629`）：4J 最近 10 笔 10/10 success；主仓 2 红同一根因（README Java 矩阵缺 `v0.1.23 \| v1.28.0`，属记录漂移，修复 `9b81b65a` 在本地未推）；非 success run 均以 `--json jobs` 枚举 | 按日续做到 2026-12-20；后续每日读数尚未发生 |
| P1-02 | ✅ | `gh release list` 含 v0.1.21/22/23；`v0.1.22` tag → `8e6591f`；GitHub 无需新建，缺口在 Gitee，三版发行版已建（id `1455409`/`1455411`/`1455412`，target 为 tag peel），v0.1.22 正文已更正。交接件 `p1-02-release-pages-2026-12-15.md`（正文更正 `6d480d1`）、`gitee-v0123-verify-2026-12-15.md` | 无 |
| P1-03 | 部分 | 本周一（2026-12-14）读数：`--strict` exit 0，pin `v1.28.0` = newest tag，lag 0；交接件 `p1-03-pinlag-reading-2026-12-14.md` | 周账本 `handoff/pinlag-weekly-log.md` 未建（方案 A/B 未定）；「连续两周无记录」尚无法证伪 |
| P1-04 | ✅ | `aef43f6`：`sync-vectors.sh --check` 头行打印工作树与 CI pin 两个来源的 `git describe`，并标注是否同一提交；`conformance/vectors/README.md` 增节说明。交接件 `p1-04-syncvectors-semantics-2026-12-14.md` | 无（未改 pin、未动 CI） |
| P1-05 | ✅ | 缺口由私库 `7c1e1665`（2026-11-22）补入；今日复读 `KeelBase-Private/KeelBase4TS/KeelBase-execution-log.md`，`grep "2026-11-19"` 命中 `:401` / `:409`。交接件 `p1-05-execution-log-backfill-2026-12-14.md` | 无（条目内测试读数为当月记录，按转述对待） |
| P1-06 | ✅ | `00a58b2` 在 `osv-scanner.toml` 头注、`CLAUDE.md`、`docs/ARCHITECTURE.md` 三处成文声明覆盖边界：`--no-resolve` 只扫直接依赖，传递依赖不在覆盖内。判据允许「成文声明」。交接件 `p1-06-transitive-scan-2026-12-14.md` | resolve 未开启；若以后要求覆盖传递依赖，另立项 |
| P1-07 | ❌ | 判决 `VIOLATION`：v0.1.23 的 pin `v1.28.0`，契约 tag 12-11 19:19:03 推、bump 21:33:35，消费方 12-12 07:55:18 才推，违反同日规则；另两次抬 pin（v1.26.0/v1.27.0）重现「tag 晚于 bump」方向。提交 `b3cc129`，交接件 `p1-07-pushorder-2026-12-15.md` | 待下一次发版的 `check-push-order` 判决；本窗口不重开 |
| P1-08 | 待核 | job `postgres-dialect` 已落地本地 main：`23a3c1a` + `cb2fcb6`，merge `ba9cc18`；`ci.yml:221` 起为 `postgres:17` service + 报告断言。交接件 `p1-08-ci-postgres-2026-12-15.md` | **未推送**，CI 无 `postgres-dialect` 日志；判据要求「测试实际执行（非 skip）且 exit 0」，须下次 push 后用 `gh run view <id> --json jobs` 核对 |
| P1-09 | ✅ | `0537a90` 在 `scripts/release-gate.sh` 头注加英/中两段：本地 install 遮蔽 Central、用隔离仓库、空仓库 `dependency:get` 核对；`bash -n` 通过。交接件 `p1-09-install-shadow-2026-12-15.md` | 无（README 未改，按「一处落点」处理） |

## 2. 未回填项与理由

- **P0-05 / P1-03**：均为持续项，本次只记当日/当周读数，不标 ✅；判据要求的是连续记录。
- **P1-08**：代码已合入但无 CI 读数，按反向判据不能凭本地形状标 ✅。
- **P1-07**：保持 ❌，行内补记提交 `b3cc129`；下一次发版前不重开。
- 其余 P0/P1 行（P0-01/P0-03/P0-04/P0-06/P0-07/P1-01）不在本次回填范围，原样保留；其中 P1-01 早前已 ✅。

## 3. 变更边界

- 只改 `handoff/w68-4j-backlog-2026-12-14.md` 的上述行，并新增本文件。
- 未改代码、脚本、workflow、pom、pin、CHANGELOG。
- **未提交、未推送。**
