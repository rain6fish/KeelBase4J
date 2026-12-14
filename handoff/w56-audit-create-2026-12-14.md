# W56 — create audit rows record the fields they wrote: 4J-side reading / W56——新建审计行记下写入字段值：4J 侧读数

**Nature / 性质**: independent verification and readings, plus one follow-up generator change. **No 4J runtime change.** The host fix is in `KeelBase-Vue-Pro` at `d91ab36325` (local `main`, not pushed). Evidence level **E1** for the source and tests, **E3** for the generated-app demo (a scripted run of the generated artifact). **No E3 for the host two-case gate**, **no E4**.

**性质**：独立复核与读数，另加一处生成器补记。**4J 运行时未改。** 宿主修复在 `KeelBase-Vue-Pro` 的 `d91ab36325`（本地 `main`，未推送）。源码与测试为 **E1**，生成应用演示为 **E3**（脚本跑真实生成物）。**宿主两例门无 E3**，**无 E4**。

**Baseline / 基线**: 4J worktree `claude/zealous-booth-7b6c65` at `732e3b3` (main `0e6a8e2` plus the W67 handoff commit); `KeelBase-Vue-Pro` local `main` `47f5eeb96e`, which contains `d91ab36325`, 11 commits ahead of `origin/main`.

---

# English

## 1. Where the gap was

W56's two findings are the same row read three ways:

- **F-1** — an executed `create_*` row answered the fourth question ("what did it become") with "no before was recorded, and this write itself recorded no field values".
- **F-2** — on that same executed row the object and change cells contradicted the result cell: the object was named (or the write was otherwise visible), the change cell said nothing was recorded, and the result cell said "executed".

The six-question composition lives in the host console (`KeelBase-Vue-Pro:keelbase-ui/host-overlay/src/keelbase/sixQuestions.mjs`). Its fourth cell (`changeLine`) reads `beforeSnapshot` and `afterSnapshot` from the ledger row; both are the runtime's columns, not fields the console derives.

## 2. What the 4J runtime already does

The 4J runtime has no gap on this path. It stores the tool's own result map as `afterSnapshot` at write time:

- `keelbase4j-core/src/main/java/cn/com/keelbase/runtime/engine/GovernedExecutionEngine.java:840-842` — `CanonicalJson.json(result.data())` is handed to `sideEffects.record(...)` as the after snapshot (the outbox path does the same at `:914-916`).
- `keelbase4j-core/src/main/java/cn/com/keelbase/runtime/web/EffectController.java:345` — `m.put("afterSnapshot", e.getAfterSnapshot())` projects it on the read face.
- The runtime's own sample create tools already return their written values: `CreateFollowUpTool.java:82-86` and `CreatePmTaskTool.java:95-99` return the saved row's id and business fields.

So the fourth cell is empty only when the **tool** returned no fields. That is what the host's `create_crm_customer` did: it returned `{"id": …}` and nothing else. The gap was in the host write layer, not in `keelbase4j-core`.

## 3. The fix (host, already landed)

`KeelBase-Vue-Pro` commit `d91ab36325` (2026-12-14, local only) makes `CrmCustomerTools.CreateTool` re-read the row it just wrote, under the same identity and tenant window the update tool already uses, and return `{id, name, level, source}` beside the id. The projection is the read tool's, so contact fields still do not leave. Three files, +122/−0: the tool, its unit test, and two composition tests in `scripts/yd42-six-questions.test.mjs`.

## 4. The two readings

| Reading | Before W56 (E3, W22/W47) | After `d91ab36325` (E1, composition test) |
|---|---|---|
| ③ object | `Customer · #…` (named) | `Customer · #7 · still there` |
| ④ change (create, no before) | `no before was recorded, and this write itself recorded no field values` | `Create a customer · After: Customer name 新**** · Level 2 · Source 3` |
| ⑥ result | `Executed — it really happened` | `Executed — it really happened` |
| Cells answered | 5/6 | **6/6**, and ③/④/⑥ tell one story |

The W56 tests pin both: `scripts/yd42-six-questions.test.mjs:441` (the fourth cell text) and `:473` (full `composeSix`, 6/6). This session re-ran the suite independently: **47 tests, 47 pass, 0 fail, exit 0**.

## 5. Commands and exit codes

| Command | Result |
|---|---|
| `node --test scripts/yd42-six-questions.test.mjs` (in `KeelBase-Vue-Pro`) | **47 / 47 pass, 0 fail, exit 0** |
| `mvn -q -pl keelbase4j-runtime -am -Dtest=AuditLogReadTest,TheBasisAndTheBeforeSnapshotAreRecordedTest -Dsurefire.failIfNoSpecifiedTests=false test` (in this 4J worktree) | **exit 0**; `AuditLogReadTest` **15 tests / 0 failures**, `TheBasisAndTheBeforeSnapshotAreRecordedTest` **4 tests / 0 failures** |
| `scripts/run-audit-two-cases-scenarios.mjs` | **not executed.** No host at `127.0.0.1:48080` or `:48230`; Docker 29.10.1 is present, but 2026-12-14 13:15 is inside the weekday 05:00–19:00 guard that denies container start. No bypass attempted. |

## 6. Why 4J is not changed

The stop condition in the W56 row is "needs a host write-layer change without product confirmation". The host layer **did** need the change, and the change was already authorised and landed by the W56 sibling session (`d91ab36325`); the pattern is the one accepted for the update row in W22. The 4J runtime already stores and projects the tool's result map, so changing it would either invent values the tool never returned or duplicate a rule that has one home.

**No 4J runtime was modified in this session.** The runtime already stores and projects the tool's result map; its tests are unchanged. After the host fix was verified, the user asked for the parallel generator gap to be closed too — that change is in section 9. The only other change in this worktree is this handoff file.

## 7. Not verified / boundaries

1. **No real stack, no live page, no two-case gate.** The create fix is read at the composition level, not in a browser or on a live host. No E3 for W56.
2. **Only `create_crm_customer`.** Other host create tools still return an id alone; their fourth cells are unchanged.
3. **The 4J generated app's create tool now records the fields it wrote** (section 9). `JavaGenerator` emits `customerId` and `note` into the result map, so a generated app's create row no longer answers the fourth question with no field values. Pinned by `GeneratorTest`; the live generated-app demo was not run in this turn.
4. **Old rows are not backfilled.** Create rows written before `d91ab36325` keep `after_snapshot={"id": …}` and the old wording.
5. **Local only.** The host fix is an ancestor of local `main`, not pushed.

## 8. Duplicate dispatch and claim status

The claim table (`KeelBase-Private/notes/会话认领约定.md:489`) records W56 as **closed on 2026-12-14** by the `w56-audit-create` sibling, with this same commit and the same "two-case gate not executed" boundary. This session was dispatched separately into a 4J worktree; it did not edit `KeelBase-Vue-Pro`, the claim table, or any shared checkout.

## 9. Follow-up: the 4J generator's create tool

The user asked for the generator's create tool to record its written fields too (2026-12-14: "生成器的新建工具也补上字段值"). The emitted write tool's result map now carries the fields it wrote, not only the id:

- `keelbase4j-generator/src/main/java/cn/com/keelbase/gen/JavaGenerator.java:2025-2035` — after `result.put("resultId", saved.getId())`, it puts `customerId` and `note` from the saved entity. Both generated execution paths store this map as `afterSnapshot`, so a generated app's create row answers the fourth question with the note it wrote.
- `keelbase4j-generator/src/test/java/cn/com/keelbase/gen/GeneratorTest.java` — new test `s2_the_create_tool_result_carries_the_fields_it_wrote` generates the project and asserts the three puts on the emitted source.
- `scripts/demo-generated-app.sh:438` — the effects-list check now asserts the escaped `"note":` key inside `afterSnapshot`, so a snapshot carrying only `resultId` fails the demo instead of passing on a non-empty string.

Readings: `GeneratorTest` **3 tests / 0 failures**, exit 0; the emitted source at `target/gen-tool-result-test/src/main/java/com/example/crm/ai/CreateFollowupTool.java` carries `result.put("customerId", …)` and `result.put("note", …)`. The full generator module suite is **18 tests / 0 failures** (Changeability 1, Generator 3, RegenerationMerge 5, ThreeWayMerge 8, ToolDescription 1), exit 0. The generated-app demo `scripts/demo-generated-app.sh` then ran end to end: **PASS**, exit 0, **122 `ok` checks and 0 `FAIL`**, including the new check *and the snapshot carries the fields the create wrote*; the app was stopped and port 18080 has no listener. Output: `handoff/w56-demo-generated-2026-12-14.txt`.

---

# 中文

## 一、缺口在哪里

W56 的两条发现是同一行的三种读法：

- **F-1** —— 一条已执行的 `create_*` 行对第四问（「改成了什么」）答「没有改前，而这次写本身也没有记下字段值」。
- **F-2** —— 同一已执行行上，对象格与改动格和结果格互相矛盾：对象已点名（或写本身可见），改动格说没有记下，结果格说「已执行」。

六问组合在宿主控制台（`KeelBase-Vue-Pro:keelbase-ui/host-overlay/src/keelbase/sixQuestions.mjs`）。第四格（`changeLine`）读台账行的 `beforeSnapshot` 与 `afterSnapshot`；两者都是运行时列，不是控制台推出来的字段。

## 二、4J 运行时本来做什么

这条路上 4J 运行时没有缺口。它在写跑成时把工具自己的结果 map 存成 `afterSnapshot`：

- `keelbase4j-core/src/main/java/cn/com/keelbase/runtime/engine/GovernedExecutionEngine.java:840-842` —— `CanonicalJson.json(result.data())` 交给 `sideEffects.record(...)` 当改后快照（outbox 路径同样在 `:914-916`）。
- `keelbase4j-core/src/main/java/cn/com/keelbase/runtime/web/EffectController.java:345` —— `m.put("afterSnapshot", e.getAfterSnapshot())` 在读面投影它。
- 运行时自带的样例新建工具本就交回写入值：`CreateFollowUpTool.java:82-86`、`CreatePmTaskTool.java:93-99`。

故第四格为空只有一个原因：**工具**没有交回字段。宿主 `create_crm_customer` 此前只交 `{"id": …}`。缺口在宿主写层，不在 `keelbase4j-core`。

## 三、修法（宿主侧，已落地）

`KeelBase-Vue-Pro` 的 `d91ab36325`（2026-12-14，仅本地）让 `CrmCustomerTools.CreateTool` 在写完之后，按更新工具已经在用的同一身份与租户窗口重读刚建出的那一行，把 `{id, name, level, source}` 连同 id 一并交回。投影取读工具那一份，联系方式仍不外流。3 个文件，+122/−0：工具、它的单测，以及 `scripts/yd42-six-questions.test.mjs` 里的两条组合测试。

## 四、两例读数

| 读数 | W56 之前（E3，W22/W47） | `d91ab36325` 之后（E1，组合测试） |
|---|---|---|
| ③ 对象 | `Customer · #…`（已点名） | `Customer · #7 · still there` |
| ④ 改动（新建，无改前） | `没有改前，而这次写本身也没有记下字段值` | `Create a customer · After: Customer name 新**** · Level 2 · Source 3` |
| ⑥ 结果 | `已执行 —— 它真的发生了` | `已执行 —— 它真的发生了` |
| 有答案格数 | 5/6 | **6/6**，且 ③/④/⑥ 讲同一件事 |

W56 的两条测试分别钉住：`scripts/yd42-six-questions.test.mjs:441`（第四格文字）与 `:473`（完整 `composeSix`，6/6）。本会话独立复跑：**47 条 / 47 过 / 0 失败，exit 0**。

## 五、命令与退出码

| 命令 | 结果 |
|---|---|
| `node --test scripts/yd42-six-questions.test.mjs`（在 `KeelBase-Vue-Pro`） | **47 / 47 过，0 失败，exit 0** |
| `mvn -q -pl keelbase4j-runtime -am -Dtest=AuditLogReadTest,TheBasisAndTheBeforeSnapshotAreRecordedTest -Dsurefire.failIfNoSpecifiedTests=false test`（在本 4J worktree） | **exit 0**；`AuditLogReadTest` **15 条 / 0 失败**，`TheBasisAndTheBeforeSnapshotAreRecordedTest` **4 条 / 0 失败** |
| `scripts/run-audit-two-cases-scenarios.mjs` | **未执行。** `127.0.0.1:48080`、`:48230` 均无宿主；Docker 29.10.1 在，但 2026-12-14 13:15 处于工作日 05:00–19:00 的守卫时段，容器启动会被拒。未尝试绕过。 |

## 六、为什么不改 4J

W56 行的停止条件是「需改宿主写层而产品未确认」。宿主写层**确实**需要这次改动，而改动已由 W56 兄弟会话获准并落地（`d91ab36325`）；形状与 W22 已接受的更新行一致。4J 运行时本就把工具的结果 map 存下并投影，改它要么编出工具从未交回的值，要么给一条只有一个家的规则再安一个家。

**本会话未改 4J 运行时。** 它本就把工具的结果 map 存下并投影，测试也未改。宿主修复复核之后，用户要求把生成器的平行缺口也补上 —— 那处改动见第九节。本 worktree 的唯一其它改动是这份交接件。

## 七、未验证与边界

1. **无真栈、无实页、无两例门。** 新建修复只在组合层读过，未在宿主或浏览器读过；W56 无 E3。
2. **只限 `create_crm_customer`。** 宿主其它新建工具仍只交 id，第四格不变。
3. **4J 生成应用的新建工具现在记下它写下的字段**（第九节）。`JavaGenerator` 把 `customerId` 与 `note` 放进了结果 map，故生成应用的新建行不再对第四问答「没有记下字段值」。由 `GeneratorTest` 钉住；本轮未跑生成应用实栈。
4. **旧行不回填。** `d91ab36325` 之前写下的新建行仍是 `after_snapshot={"id": …}` 与旧文字。
5. **仅本地。** 宿主修复是本地 `main` 的祖先，未推送。

## 八、重复派发与认领状态

认领表（`KeelBase-Private/notes/会话认领约定.md:489`）已把 W56 记为 **2026-12-14 关闭**，由 `w56-audit-create` 兄弟会话完成，提交即 `d91ab36325`，边界同为「两例门未执行」。本会话是被另行派发到 4J worktree 的；未改 `KeelBase-Vue-Pro`、未改认领表、未碰任何共享检出。

## 九、补记：4J 生成器的新建工具

用户要求把生成器的新建工具也补上写入字段（2026-12-14「生成器的新建工具也补上字段值」）。生成的新建工具结果 map 现在带着它写下的字段，而不只是 id：

- `keelbase4j-generator/src/main/java/cn/com/keelbase/gen/JavaGenerator.java:2025-2035` —— 在 `result.put("resultId", saved.getId())` 之后，从保存后的实体取 `customerId` 与 `note`。生成物的两条执行路径都把这个 map 存成 `afterSnapshot`，故生成应用的新建行按它写下的 note 回答第四问。
- `keelbase4j-generator/src/test/java/cn/com/keelbase/gen/GeneratorTest.java` —— 新增 `s2_the_create_tool_result_carries_the_fields_it_wrote`，生成项目并断言发出的源码里有这三条 put。
- `scripts/demo-generated-app.sh:438` —— 效果清单的检查现在断言 `afterSnapshot` 里转义后的 `"note":` 键；只带 `resultId` 的快照会让演示失败，而不是靠「非空字符串」通过。

读数：`GeneratorTest` **3 条 / 0 失败**，exit 0；生成源码 `target/gen-tool-result-test/src/main/java/com/example/crm/ai/CreateFollowupTool.java` 带 `result.put("customerId", …)` 与 `result.put("note", …)`。生成器全模块套件 **18 条 / 0 失败**（Changeability 1、Generator 3、RegenerationMerge 5、ThreeWayMerge 8、ToolDescription 1），exit 0。生成应用演示 `scripts/demo-generated-app.sh` 随后端到端跑通：**PASS**，exit 0，**122 条 `ok`、0 条 `FAIL`**，其中包含新增的「and the snapshot carries the fields the create wrote」；应用已停止，18080 无监听。输出见 `handoff/w56-demo-generated-2026-12-14.txt`。

---

## Evidence / 证据

| Path | Content |
|---|---|
| `D:/Rain6fish/handoff/w56-audit-create-row-1214.md` | sibling session's W56 handoff (fix, readings, boundaries) |
| `D:/Rain6fish/handoff/w56-evidence-1214/` | sibling's commit patch, Java and Node test outputs, guard denial |
| `KeelBase-Vue-Pro/scripts/yd42-six-questions.test.mjs:441,473` | the two W56 composition tests |
| `KeelBase-Vue-Pro/yudao-server/src/main/java/cn/iocoder/yudao/server/keelbase/CrmCustomerTools.java` | `CreateTool.execute` re-read and result map |
| `keelbase4j-core/.../GovernedExecutionEngine.java:840-842` | after snapshot from the tool's result map |
| `keelbase4j-core/.../web/EffectController.java:345` | after snapshot on the read face |
| `keelbase4j-generator/.../JavaGenerator.java:2025-2035` | the emitted create tool records `customerId` and `note` |
| `keelbase4j-generator/.../GeneratorTest.java` | `s2_the_create_tool_result_carries_the_fields_it_wrote` |
| `keelbase4j-generator/target/gen-tool-result-test/.../CreateFollowupTool.java` | emitted source carrying the three result-map puts |
| `scripts/demo-generated-app.sh:438` | the effects check requires the escaped `"note":` in `afterSnapshot` |
| `handoff/w56-demo-generated-2026-12-14.txt` | the full generated-app demo run: PASS, exit 0, 122 ok / 0 FAIL |
