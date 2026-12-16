# W54 closeout: claim_settle redo verification — W54 收口：claim_settle 重做核实

Worktree `vigilant-chatterjee-f9e5c5`, branch `claude/unruffled-torvalds-3e5941`, `HEAD 38fe0d9`,
`origin/main 01cbc6b`. Read-only verification: no business change, no commit, no push, no branch switch.
本次只做只读核实：未改业务代码、未提交、未推送、未切分支。

## English

### 1. Rescue tag is queryable and points at `ace5341`

```text
$ git cat-file -t rescue/w32-ace5341-20261214
commit                                                        # exit 0 (lightweight tag)
$ git rev-parse rescue/w32-ace5341-20261214^{commit}
ace5341427830ed5bd620c057ed1d8e9ee15ba2a
$ git show --stat --oneline rescue/w32-ace5341-20261214
ace5341 test(protocol): reproduce the claim_settle action-closure vector — 复现 claim_settle 动作闭集向量
 .../keelbase/protocol/AuditPayloadActionsTest.java | 157 +++++++++++++++++++++
 1 file changed, 157 insertions(+)                              # exit 0
```

The tag is lightweight and dereferences directly to `ace5341`; the commit's parent is `57dd64b`,
author/committer timestamp `1796792004 +0800`. The dangling commit is therefore reachable again via
the tag, and the tag contains exactly the one test file.

### 2. `4cb1a0c` is an equivalent redo of `51b0c5f`

```text
$ git diff 51b0c5f^..51b0c5f | sha256sum
3e508014101748a7ecd2afbe609c9f63a728bd64128071c34ac2cf037d4cfc6a *-   # exit 0
$ git show 4cb1a0c --format="" | sha256sum
3e508014101748a7ecd2afbe609c9f63a728bd64128071c34ac2cf037d4cfc6a *-   # exit 0
$ git rev-parse 51b0c5f:<test file>   -> 86bfd03cc756d671b4a43f3120ce59a2350edf69
$ git rev-parse 4cb1a0c:<test file>   -> 86bfd03cc756d671b4a43f3120ce59a2350edf69
$ git rev-parse ace5341:<test file>   -> 86bfd03cc756d671b4a43f3120ce59a2350edf69
$ git diff --name-status 51b0c5f^ 51b0c5f
A  keelbase4j-protocol/src/test/java/cn/com/keelbase/protocol/AuditPayloadActionsTest.java
$ git diff --name-status 4cb1a0c^ 4cb1a0c
A  keelbase4j-protocol/src/test/java/cn/com/keelbase/protocol/AuditPayloadActionsTest.java
$ git show --stat --oneline 4cb1a0c
4cb1a0c test(protocol): reproduce the claim_settle action-closure vector — 复现 claim_settle 动作闭集向量
 .../keelbase/protocol/AuditPayloadActionsTest.java | 157 +++++++++++++++++++++
 1 file changed, 157 insertions(+)                              # exit 0
```

The two commit patches hash identically and the resulting file blobs are byte-identical across
`ace5341`, `51b0c5f` and `4cb1a0c`. Each commit adds exactly one file, under
`keelbase4j-protocol/src/test/java/`; there is no production-code, contract or vocabulary change.

Caveat, recorded rather than smoothed over: `git diff --stat 51b0c5f 4cb1a0c` reports 39 files,
because the two commits sit on different bases (`51b0c5f^` = `57dd64b`, `4cb1a0c^` = `01cbc6b`).
That tree-to-tree reading measures the bases' divergence, not the change; the per-commit patch and
the resulting blob are the equivalence measure, and both match.

### 3. Targeted test really covers v4-refuse / v5-accept

Test class FQCN: `cn.com.keelbase.protocol.AuditPayloadActionsTest`.

```text
$ mvn -B -ntp -pl keelbase4j-protocol -am test -Dtest=AuditPayloadActionsTest
[INFO] Tests run: 9, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 1.222 s
       -- in cn.com.keelbase.protocol.AuditPayloadActionsTest
[INFO] BUILD SUCCESS
# mvn exit 0
```

Coverage is real, not name-only. The vector (`conformance/vectors/audit-payload-actions-v1-vector.json`)
carries five cases — `v5-claim-settle` (legal), `v4-claim-settle` (illegal), `v5-claim-release`
(legal), `v4-claim-release` (legal), `v5-undeclared-action` (illegal) — and each is judged against
the schema the case itself names. Two named tests state the boundary directly:
`v5AcceptsClaimSettle()` asserts conformance under `schemas/v5/audit-payload.schema.json`, while
`v4RefusesClaimSettle()` asserts a thrown `AssertionError` whose message contains both `claim_settle`
and `frozen enum`. `v5OpensExactlyClaimSettleBeyondV4()` pins that the v5 enum minus the v4 enum is
exactly `{claim_settle}` and that nothing was dropped. Nine tests = five dynamic cases + four
`@Test` methods.

### 4. Ancestry: the redo is not yet an ancestor of `origin/main`

```text
$ git merge-base --is-ancestor 4cb1a0c origin/main
# exit 1 (false)
$ git log --oneline origin/main..HEAD
38fe0d9 docs(contract): follow the snapshot statement to v1.28.0 — 快照陈述跟进到 v1.28.0
4cb1a0c test(protocol): reproduce the claim_settle action-closure vector — 复现 claim_settle 动作闭集向量
$ git merge-base --is-ancestor 01cbc6b 4cb1a0c
# exit 0 (true)
```

`4cb1a0c` is a direct child of `origin/main` (`01cbc6b`); `HEAD` adds one docs commit on top. The
acceptance condition "reachable and an ancestor of `origin/main`" holds only after these two commits
are pushed to `main`. **No push was performed** — that requires the user to name the push explicitly.

### 5. Conclusion and push recommendation

- Rescue tag: queryable, lightweight, points at `ace5341`; the test file inside it is byte-identical
  to the one in `4cb1a0c`.
- Redo: equivalent — identical patch, identical blob, one test file only, no business change.
- Test: genuinely asserts v4 refusal (closed-enum, naming `claim_settle`) and v5 acceptance; 9/9 pass,
  exit 0.
- Ancestry: not yet satisfied (`is-ancestor` exit 1). Pushing `main` (fast-forward, two commits:
  `4cb1a0c` and `38fe0d9`) would satisfy it. Recommendation: after the user names the push, push
  local `main` to `origin/main`; do not rewrite the redo. No other work is needed for W54.

## 中文

### 1. 救援 tag 可查，且确实指向 `ace5341`

```text
$ git cat-file -t rescue/w32-ace5341-20261214
commit                                                        # 退出码 0（轻量 tag）
$ git rev-parse rescue/w32-ace5341-20261214^{commit}
ace5341427830ed5bd620c057ed1d8e9ee15ba2a
$ git show --stat --oneline rescue/w32-ace5341-20261214
ace5341 test(protocol): reproduce the claim_settle action-closure vector — 复现 claim_settle 动作闭集向量
 .../keelbase/protocol/AuditPayloadActionsTest.java | 157 +++++++++++++++++++++
 1 file changed, 157 insertions(+)                              # 退出码 0
```

该 tag 是轻量 tag，直接解引用到 `ace5341`；该提交父提交为 `57dd64b`，作者/提交时刻为
`1796792004 +0800`。原先悬空的提交由此重新可达，tag 内容恰为一个测试文件。

### 2. `4cb1a0c` 与 `51b0c5f` 等价

```text
$ git diff 51b0c5f^..51b0c5f | sha256sum
3e508014101748a7ecd2afbe609c9f63a728bd64128071c34ac2cf037d4cfc6a *-   # 退出码 0
$ git show 4cb1a0c --format="" | sha256sum
3e508014101748a7ecd2afbe609c9f63a728bd64128071c34ac2cf037d4cfc6a *-   # 退出码 0
$ git rev-parse 51b0c5f:<测试文件>   -> 86bfd03cc756d671b4a43f3120ce59a2350edf69
$ git rev-parse 4cb1a0c:<测试文件>   -> 86bfd03cc756d671b4a43f3120ce59a2350edf69
$ git rev-parse ace5341:<测试文件>   -> 86bfd03cc756d671b4a43f3120ce59a2350edf69
$ git diff --name-status 51b0c5f^ 51b0c5f
A  keelbase4j-protocol/src/test/java/cn/com/keelbase/protocol/AuditPayloadActionsTest.java
$ git diff --name-status 4cb1a0c^ 4cb1a0c
A  keelbase4j-protocol/src/test/java/cn/com/keelbase/protocol/AuditPayloadActionsTest.java
$ git show --stat --oneline 4cb1a0c
4cb1a0c test(protocol): reproduce the claim_settle action-closure vector — 复现 claim_settle 动作闭集向量
 .../keelbase/protocol/AuditPayloadActionsTest.java | 157 +++++++++++++++++++++
 1 file changed, 157 insertions(+)                              # 退出码 0
```

两笔提交的补丁哈希完全相同，且 `ace5341`、`51b0c5f`、`4cb1a0c` 三处的测试文件 blob 逐字节一致。
两笔各自只新增一个文件，位于 `keelbase4j-protocol/src/test/java/` 下；没有生产代码、契约或词表改动。

需要如实记下的一点：`git diff --stat 51b0c5f 4cb1a0c` 会报 39 个文件，因为两笔提交的基底不同
（`51b0c5f^` = `57dd64b`，`4cb1a0c^` = `01cbc6b`）。那是两份基底之间的差异，不是这次改动的内容；
等价的判据是逐提交补丁与结果 blob，两者都一致。

### 3. 定向测试真实覆盖「v4 拒绝、v5 接受」

测试类全限定名：`cn.com.keelbase.protocol.AuditPayloadActionsTest`。

```text
$ mvn -B -ntp -pl keelbase4j-protocol -am test -Dtest=AuditPayloadActionsTest
[INFO] Tests run: 9, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 1.222 s
       -- in cn.com.keelbase.protocol.AuditPayloadActionsTest
[INFO] BUILD SUCCESS
# mvn 退出码 0
```

覆盖是真的，不只是名字像。向量 `conformance/vectors/audit-payload-actions-v1-vector.json` 带五条 case
—— `v5-claim-settle`（合法）、`v4-claim-settle`（非法）、`v5-claim-release`（合法）、
`v4-claim-release`（合法）、`v5-undeclared-action`（非法）—— 每条按它自己声明的 schema 判定。两条具名
测试直接写出边界：`v5AcceptsClaimSettle()` 断言在 `schemas/v5/audit-payload.schema.json` 下符合；
`v4RefusesClaimSettle()` 断言抛出 `AssertionError`，且消息同时含 `claim_settle` 与 `frozen enum`。
`v5OpensExactlyClaimSettleBeyondV4()` 钉住 v5 枚举减去 v4 枚举恰为 `{claim_settle}`、且没有丢词。
九条测试 = 五条动态 case + 四个 `@Test` 方法。

### 4. 祖先关系：重做提交尚不是 `origin/main` 的祖先

```text
$ git merge-base --is-ancestor 4cb1a0c origin/main
# 退出码 1（假）
$ git log --oneline origin/main..HEAD
38fe0d9 docs(contract): follow the snapshot statement to v1.28.0 — 快照陈述跟进到 v1.28.0
4cb1a0c test(protocol): reproduce the claim_settle action-closure vector — 复现 claim_settle 动作闭集向量
$ git merge-base --is-ancestor 01cbc6b 4cb1a0c
# 退出码 0（真）
```

`4cb1a0c` 是 `origin/main`（`01cbc6b`）的直接子提交；`HEAD` 在其上多一笔 docs 提交。验收条件「提交可达
且是 `origin/main` 的祖先」只有在把这两笔推到 `main` 之后才成立。**本次没有推送** —— 推送须由用户点名。

### 5. 结论与推送建议

- 救援 tag：可查，轻量 tag，指向 `ace5341`；其中测试文件与 `4cb1a0c` 中的逐字节一致。
- 重做：等价 —— 补丁一致、blob 一致、只新增一个测试文件、无业务改动。
- 测试：真实断言 v4 拒绝（闭枚举、点名 `claim_settle`）与 v5 接受；9/9 通过，退出码 0。
- 祖先关系：尚未满足（`is-ancestor` 退出码 1）。把本地 `main` 快进推送（两笔：`4cb1a0c` 与 `38fe0d9`）
  即可满足。建议：用户点名推送后，将本地 `main` 推到 `origin/main`；不要重写这笔重做。W54 没有其它待办。
