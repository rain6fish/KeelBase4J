# R4 · 4J postgres-dialect 推送后逐 job 复核 — 2026-12-19

## 对象

- 仓：`D:/Rain6fish/KeelBase4J`（origin: github.com/rain6fish/KeelBase4J）
- origin/main 尖端：`7ba1ea4635c8f5827bdd7df417e4946dd1df69df`（`7ba1ea4 chore(conformance): sync the v1.29.0 schema corpus`）
- 最近一次 CI：run `50283841874`，event=push，branch=main，2026-12-18T11:15:42Z，conclusion=failure

## 全部 job（13 个，逐 job 枚举）

`gh run view 50283841874 --json jobs`

- 成功 11 个：Both object-key gates / publish set JDK17 / bilingual commit messages / publish set JDK25 / Protocol conformance JDK17 / one contract version / Protocol conformance JDK25 / 第三方言真 PostgreSQL / main past latest release / no known-vulnerable dependency / no false release coordinate
- 失败 2 个：**Vendored snapshot matches its sources**（`155096611135`）、**Comment blocks read English then Chinese**（`155096611427`）

## postgres-dialect job（`155096611247`，success）

三步逐项：

1. **PostgreSQL accepts connections before the test connects**（step 5，success）
   - `pg_isready -U keelbase -d keelbase` 轮询；`5432/tcp -> 0.0.0.0:5432`；服务端 `PostgreSQL 17.12`、`database system is ready to accept connections`。
   - 失败分支文字：`the PostgreSQL service never accepted connections`（`.github/workflows/ci.yml:317`）。
2. **The third dialect applies and validates on a real PostgreSQL**（step 6，success）
   - 命令：`mvn -B -ntp -pl keelbase4j-core -am test -Dtest=PostgresMigrationTest -Dsurefire.failIfNoSpecifiedTests=false`（`ci.yml:328`）。
   - 读数：`Flyway … Successfully validated 19 migrations`；`Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 11.86 s -- in cn.com.keelbase.coretest.PostgresMigrationTest`；`BUILD SUCCESS`。
3. **The test ran instead of being skipped**（step 7，success，surefire 守卫）
   - 读 `keelbase4j-core/target/surefire-reports/TEST-cn.com.keelbase.coretest.PostgresMigrationTest.xml`（`ci.yml:339`）。
   - 读数：`tests=1`、`skipped=0`、`failures=0`、`errors=0`；未触发 `was skipped or did not pass`（`ci.yml:364`）。
   - 结论：测试类确实执行，非跳过。

## 两个失败 job 归因

1. **Vendored snapshot matches its sources**（`155096611135`）
   - `##[error]vendored snapshot drifted from its sources (6 file(s)) — run scripts/sync-vectors.sh to refresh`，exit 1。
   - 与 W69 的 4J 红因一致：v1.29 快照与源不同步。
2. **Comment blocks read English then Chinese**（`155096611427`）
   - `keelbase4j-core/src/main/java/cn/com/keelbase/runtime/effect/CrossCheckSpecRegistry.java:27: an English line follows a Chinese one`，exit 1。
   - 与 W69 的 4J 红因一致：双语注释顺序。

## 结论

- R4 判据满足：postgres-dialect 两步（就绪 + 迁移/校验）与 surefire 守卫均有读数，守卫拦截条件未触发。
- 该 run 整体红由两个与本 job 无关的 job 导致；无跨 job 连带失败。
- 未核：Gitee 侧 CI；未重跑、未轮询、未改任何产品文件。
