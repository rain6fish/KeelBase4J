# P0-03 PostgreSQL re-run on the merged main tip: GREEN — P0-03 在合入后的 main 尖端复跑 PostgreSQL：绿

Read-only verification. No source file was changed; nothing was committed or pushed. The one
pre-existing dirty file (`handoff/w68-4j-backlog-2026-12-14.md`) belongs to another session and was
left untouched. The container was removed after the run.

只读核验。未改动任何源码；没有提交、没有推送。工作树里那个既有的脏文件
（`handoff/w68-4j-backlog-2026-12-14.md`）属于其它会话，未触碰。跑完容器已删除。

## English

### Why this run exists

P0-03 merged into `main` at `90f14e5`, but after the merge only H2 had been re-run on `main`; the
PostgreSQL 17.12 green run and its ledger read-back lived on the P0-03 branch. This run puts the same
evidence on the merged tip: `TwoJvmIdempotencyTest` against a real PostgreSQL 17 container, using the
fixture fix that now passes `--spring.datasource.driver-class-name` derived from the URL.

### Tip and files

- `git rev-parse --short HEAD` → `00a58b2` (unchanged before and after the run)
- Present on the tree: `keelbase4j-runtime/src/test/java/cn/com/keelbase/runtime/TwoJvmIdempotencyTest.java`,
  `.../TwoJvmIdempotencyHarness.java`, `.../TwoJvmIdempotencyConfig.java`

### Container

- name `kb4j-pg-main-55499`, image `postgres:17`, server `PostgreSQL 17.12 (Debian 17.12-1.pgdg13+1)`
- `-e POSTGRES_USER=keelbase -e POSTGRES_PASSWORD=keelbase -e POSTGRES_DB=keelbase -p 55499:5432`
- `pg_isready` reported ready after 2 s

### Command and result

```
KEELBASE_PG_URL='jdbc:postgresql://localhost:55499/keelbase' \
mvn -B -ntp -pl keelbase4j-runtime -am \
  -Dtest=TwoJvmIdempotencyTest -Dsurefire.failIfNoSpecifiedTests=false test
```

- exit code `0`; `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0` (37.01 s); `BUILD SUCCESS`
- No extra driver flag was needed on the command line: `TwoJvmIdempotencyHarness` derives
  `org.postgresql.Driver` from the URL itself (the fixture fix carried into `main`).
- Reading line:

```
TWO-JVM IDEMPOTENCY READING engine=postgresql key=276728565aa3524fe1b0b5bd1768af5292cfb3f3bef62beaccefc36095464ec7 claim=1 effect=1 business=1 effectId=1
```

### Ledger read-back (psql inside the container)

- `write_claims`: 1 row — `id=1`, key above, `status=settled`, `effect_id=1`
- `side_effects`: 1 row — `id=1`, same key
- `follow_ups`: 1 row — `id=1`, `customer_id=1871552`, `note=w52-twojvm-94ea5a9f-72da-4f3d-8c36-ac76c8f01bd5`
- `ai_audit_logs` for `two_jvm_write`: `attempted=2`, `executed=2` (matches the test's own assertion)

### Cleanup

`docker stop` + `docker rm kb4j-pg-main-55499`; `docker ps -a` filtered on `kb4j-pg-main` → 0 rows.

## 中文

### 为什么要补这一跑

P0-03 在 `90f14e5` 合入 `main`，但合入后只在 `main` 上重跑过 H2；PostgreSQL 17.12 的绿跑与账本回读
留在 P0-03 分支上。本跑把同一份证据落到合并后的尖端：用已经带上夹具修复的 `TwoJvmIdempotencyTest`
对真实 PostgreSQL 17 容器跑一遍 —— 该修复让它按 URL 传 `--spring.datasource.driver-class-name`。

### 尖端与文件

- `git rev-parse --short HEAD` → `00a58b2`（跑前跑后一致）
- 树上存在三个测试文件：`TwoJvmIdempotencyTest.java`、`TwoJvmIdempotencyHarness.java`、
  `TwoJvmIdempotencyConfig.java`（路径同英文段）

### 容器

- 名 `kb4j-pg-main-55499`，镜像 `postgres:17`，服务端 `PostgreSQL 17.12 (Debian 17.12-1.pgdg13+1)`
- 环境与端口见英文段；`pg_isready` 2 秒后就绪

### 命令与结果

- 命令同上；退出码 `0`，`Tests run: 1, Failures: 0, Errors: 0`（37.01 秒），`BUILD SUCCESS`
- 命令行无需额外驱动参数：Harness 自己按 URL 选 `org.postgresql.Driver`（夹具修复已在 `main` 上）
- 读数行：`engine=postgresql`，`claim=1 effect=1 business=1 effectId=1`，键见英文段

### 账本回读（容器内 psql）

- `write_claims` 1 行：`id=1`，状态 `settled`，指向 `effect_id=1`
- `side_effects` 1 行：`id=1`，同一幂等键
- `follow_ups` 1 行：`id=1`，`customer_id=1871552`
- `ai_audit_logs` 中 `two_jvm_write`：`attempted=2`、`executed=2`，与测试断言一致

### 清理

`docker stop` 与 `docker rm` 均已执行；按 `kb4j-pg-main` 过滤 `docker ps -a` 结果为 0。
