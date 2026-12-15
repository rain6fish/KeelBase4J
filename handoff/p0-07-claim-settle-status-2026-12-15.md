# P0-07 · claim_settle 状态更正（2026-12-15）

来源：W68 4J backlog P0-07。只改文档并落交接件；**未提交、未推送**。

## 一、事实（命令读数）

1. 测试文件在 main 上：

   ```
   $ git log --oneline HEAD -- keelbase4j-protocol/src/test/java/cn/com/keelbase/protocol/AuditPayloadActionsTest.java
   4cb1a0c test(protocol): reproduce the claim_settle action-closure vector — 复现 claim_settle 动作闭集向量
   ```

2. 该提交是 `origin/main` 的祖先：

   ```
   $ git merge-base --is-ancestor 4cb1a0c origin/main ; echo $?
   0
   ```

   （同时确认 `4cb1a0c` 在 HEAD：`00a58b2`；`origin/main` 当时为 `233c870`。）

3. 测试实跑 9/9：

   ```
   $ mvn -B -ntp -pl keelbase4j-protocol -am -Dtest=AuditPayloadActionsTest \
       -Dsurefire.failIfNoSpecifiedTests=false test
   [INFO] Tests run: 9, Failures: 0, Errors: 0, Skipped: 0
   [INFO] BUILD SUCCESS
   exit 0
   ```

   覆盖内容（与 CHANGELOG 一致）：v4 拒 `claim_settle`、v5 接受、v5 = v4 + 恰好这一词。

4. 生产者仍无：全树没有 `audit.append("claim_settle", …)`；落定只把账上行移到 `settled`
   （`GovernedExecutionEngine` → `WriteClaimService.settle`），`claim_release` 只在释放时写。

5. 跨侧一致性闸仍无：两侧 CI 不比较 4J 与 TS 的 `claim_settle` 语义。

## 二、改了哪些文件、哪几行

### `D:/Rain6fish/KeelBase-Private/KeelBase4J/roadmap.md`

`## 2026-12-08 W14 · claim_settle 边界声明与跨侧测试缺口` 条：

- 第 522 行（English 段）：
  - 原：`current state = TS has the write path and behaviour tests, 4J has neither, and neither CI compares the two sides.`
  - 新：`current state = TS has the write path and behaviour tests; 4J now has the action-closure test (AuditPayloadActionsTest, 9/9 on origin/main at 4cb1a0c) but still has no producer, and neither CI compares the two sides. (Corrected 2026-12-15: this entry previously said "4J has neither"; the closure-vector test has since landed.)`
- 第 524 行（中文段）：
  - 原：`现态 = TS 有写路径与行为测试，4J 两者皆无，且两侧 CI 不比较两边。`
  - 新：`现态 = TS 有写路径与行为测试；4J 已有动作闭集测试（AuditPayloadActionsTest，origin/main 上 4cb1a0c，9/9），但仍无生产者，且两侧 CI 不比较两边。（2026-12-15 更正：本条此前写「4J 两者皆无」；动作闭集测试已落地。）`

原句以「此前写……」括注保留，可追溯。其余段落、版本号、pin、矩阵未动。

### 4J `README.md` / `README.zh-CN.md`：核对后**未改**

- `README.md:365-377` 与 `README.zh-CN.md:275-276` 只声明「`claim_settle` 是已接纳的词、不是本仓产出的行 /
  没有生产者」，并引用 `AuditActionTest`（该测试确实存在）。**全文没有「无测试 / no test」的说法**，
  与现状不冲突，故按「只改这几处」不动。
- `README.md:441-443` 同样只声明「no producer」，准确。

## 三、仍缺什么

- **生产者**：本仓仍不写 `claim_settle` 行（落定与拒绝两行）。需触发条件：首个项目要求该动作，或本仓
  承接外部写。属 backlog P2-05。
- **跨侧一致性闸**：4J ↔ TS 语义比较仍无（P2-13）。
- 两者均**未**因本次文档更正而改变。

## 四、未改项 / 边界

- 未提交、未推送任何仓库。
- 未动 `README.md` / `README.zh-CN.md`（核对为准确）。
- 未动版本、pin、三方版本矩阵、`CHANGELOG.md`（其 0.1.24 条目已写 `AuditPayloadActionsTest`）。
- `KeelBase-Private` 检出里其他会话的在途改动（`KeelBase-execution-log.md`、`notes/backlog.md` 等）
  未触碰。
