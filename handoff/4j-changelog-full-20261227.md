# 4J CHANGELOG Unreleased 全量补齐 · 2026-12-27（第十五波子会话）

## 结果

- 分支 `claude/4j-changelog-full-1227`，worktree `D:/Rain6fish/tmp/4j-changelog2`（基于 main `953e789`）。
- 内容并入前一会话分支 `claude/4j-changelog-1227`（`ef6b7bf` + `e16575e`，只改 `CHANGELOG.md`，+80 行），
  逐条复核事实后原样采用，未重复写同一条。
- `## [Unreleased]` 最终：`Added` 2 条 / `Changed` 2 条 / `Fixed` 4 条（`Changed` 中有 1 条为 tag 后原有条目）。
- 只改 `CHANGELOG.md` 与本文件；未推、未合、未改代码、未动版本号与发布日期。

## 逐提交分类（`git log v0.1.25..HEAD`，共 22 笔）

| 提交 | 标题（简） | 改动 | 判定 | 处置 |
|---|---|---|---|---|
| `aab1af2` | feat(coverage): mirror R-22 never-written gap | `conformance/coverage-gaps.json`、`CoverageGaps.java`、`CoverageService.java`、`CoverageGapRegistryTest.java` | 用户可见：覆盖包新增事实与结论 | **Added**：`action-never-recorded`，缺口数 16→17 |
| `010f8ac` | chore(contract): pin v1.31.0 + re-vendor | 两个 workflow、`conformance/vectors/` 三份内容文件、README | 用户可见：应答的契约版本变化 | **Changed**：vendor 快照升 v1.31.0 |
| `db24b14` | chore(contract): add v10 schema | `schemas/v10/` 两份新增 | 同属 pin 升版产物 | 并入上一条 |
| `82b098c` | docs(readme): state contract version v1.31.0 | `README.md` | 文档 | 并入上一条（README 一句） |
| `236ea4d` | fix(effect): terminal audit row in SQL | `BusinessRowCrossCheckReader.java` + 两测试 | 用户可见：交叉校验误判修复 | **Fixed**：executed 谓词进 SQL |
| `2b0efe1` | chore(release): open 0.1.26-SNAPSHOT | 八个 pom、`CHANGELOG.md`、handoff | 用户可见：开发线版本 | **已有**（Unreleased 原有 Changed 条目） |
| `5bf1b1a` | fix(release): compare peeled commit | `scripts/release-pages.sh` | 用户可见：发版校验不再误报 | **Fixed**：比 peel 提交 |
| `d55de22` | test(protocol): consume negative samples | `NegativeSampleConformanceTest.java`、`WireSchemas.java` | 用户可见：一致性门收紧 | **Added**：负样例门 |
| `583195c` | fix(protocol): higher version wins on `$id` | `WireSchemas.java` | 用户可见：门禁基线解析修复 | **Fixed**：同 `$id` 高版本胜出 |
| `fa57c19` | feat(generator): create tool written fields | `JavaGenerator.java`、`GeneratorTest.java`、`demo-generated-app.sh` | 用户可见：生成应用审计第四问有值 | **Fixed**：结果 map 带 `customerId`/`note` |
| `2f8dd07` | feat(generator): 同题（实为 handoff 补记） | 仅 `handoff/w56-audit-create-2026-12-14.md` | 文档（无代码） | 不记 |
| `953e789` | docs(audit): generated-app demo run | handoff + 演示读数 | 文档 | 不记 |
| `04c7061` | docs(audit): W56 4J-side reading | handoff 新增 | 文档 | 不记 |
| `163b4ad` | docs(handoff): BL-118 PG/two-JVM readings | handoff 新增 | 文档 | 不记 |
| `db7d9be` | docs(releases): v0.1.23 notes | `docs/releases/v0.1.23.md` | 文档 | 不记 |
| `cf8d510` | docs(release): correct v0.1.25 notes | `CHANGELOG.md`（0.1.25 段）、`docs/releases/v0.1.25.md` | 已发布段更正，不动 Unreleased | 不记 |
| `3ca1bc2` | docs(d144): v1.31.0 README handoff | handoff 新增 | 文档 | 不记 |
| `2606e15` | docs(d144): handoff 补记 | handoff | 文档 | 不记 |
| `08311f0` | docs(handoff): red-gate fix merged | handoff | 文档 | 不记 |
| `61f3d4d` | docs(handoff): host pin decision superseded | 两份 handoff | 文档 | 不记 |
| `71cbd84` | merge(d144): README correction | 合并提交（内容即 `82b098c`） | 无独立改动 | 不记 |
| `e3c9093` | docs(handoff): host-pin corrections | 合并提交（无独立改动） | 无独立改动 | 不记 |

**统计**：22 笔中 8 笔驱动 CHANGELOG（`aab1af2` `010f8ac` `236ea4d` `2b0efe1` `5bf1b1a` `d55de22`
`583195c` `fa57c19`），其中 7 条新增、1 条原有；其余 14 笔为文档/交接件/合并，无用户可见行为变化。

## 事实复核

- `fa57c19` 不在 `v0.1.25`（`merge-base --is-ancestor` 为假），归 Unreleased。
- 每条新增条目均对着提交正文与 diff 核过：`JavaGenerator` 的 `customerId`/`note`、`CoverageGaps` 的
  `packageHasIndependentActionCensus` 与 `assertEquals(17, …)`、`BusinessRowCrossCheckReader` 的 SQL 谓词、
  `release-pages.sh` 的 `^{commit}` 与 401/403 分支、`WireSchemas` 的 `vN` 数值排序。
- 生成器两条提交同题，`2f8dd07` 只改 handoff，不重复记。

## 自查

- 中英两整块，小节 `Added/Changed/Fixed` ↔ `新增/变更/修复`，bullets 8/8 parity。
- 无署名尾行；未新增版本号；未改 `[0.1.25] - 2026-12-23` 标题与日期。
- 仓内无 `check-changelog` 门禁（`scripts/` 无相关脚本），未跑代码测试（仅文档改动）。
