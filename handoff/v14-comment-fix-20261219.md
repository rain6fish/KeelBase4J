# V14 迁移注释空格修复 — 2026-12-19

## 结果

- 修复提交：`7b95d91`（分支 `claude/v14-comment-fix`，worktree `D:/Rain6fish/KeelBase4J-wt-v14`）。
- 修改：H2 与 PostgreSQL 的 `V14__execution_link.sql` 第 33 行，`--（` 改为 `-- （`。
- MySQL 版同位置早在 `d30a5f4f`（2026-12-12）已是 `-- （`，未再改动。
- 迁移目录内已无 `--(` / `--（` 无空格注释（grep 0 命中）。

## 验证

- 全新 MySQL 8.4（容器 `v14b-mysql`，端口 33407）：Flyway 启用，完整迁移链 19 个版本，`success=true executed=19`，exit 0；`V14__execution_link.sql` 已应用。
- 全新 PostgreSQL 17（`pgvector/pgvector:pg17`，容器 `v14b-pg`，端口 55447）：Flyway 完整迁移链 19 个版本，exit 0，`flyway_schema_history` 19 行。
- `mvn -q -pl keelbase4j-core -am -Dtest=MigrationDialectsTest -Dsurefire.failIfNoSpecifiedTests=false test` exit 0。
- 两个验证容器已移除；另有 `v14-mysql` 为其它会话遗留，未动。
- 未推送、未合并；主检出不改。

## 说明

W53 MySQL 现场报的 1064 指向 MySQL 版 V14，但主分支该行已有空格，疑似来自旧 jar/旧资源快照；本次把 H2/PostgreSQL 两种方言的同类写法一并对齐，便于后续按统一形状扫描。
