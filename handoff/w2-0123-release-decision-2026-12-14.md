# W2 · 0.1.23 发布决策单（2026-12-14）

> **性质**：只读核查 + 决策件。**未发布、未提交、未推送、未改 `pom.xml`**；`pom.xml:16` 仍为
> `0.1.23-SNAPSHOT`，契约 pin 仍为 `v1.28.0`。本单回答「0.1.23 发不发、由什么命名」，不执行发布。

## 0. 结论

**发 `0.1.23`，按「具名缺陷」列车发，不按消费方列车发。**

- 列车名：**跨 JVM 写键稳定性** —— `fix(core): derive the write key from stable arguments`（`b74a7f5`）。
  已发布的 `0.1.22` 里，副作用幂等键由**插入序**的实参 JSON 推导；两个 JVM / 重启后的重试若实参顺序不同，
  会推出两个键，同一次逻辑调用可能写两遍。`main` 已改为 `CanonicalJson.stable`（递归排序、无损序列化）。
- 依据发布节奏规则（roadmap 2026-10-31 / 2026-11-07）：**「下一版须点名消费方或修复项」**
  「一次发布列车 = 一个具名消费方或一个具名缺陷；无消费者的**纯抬号**不发」。本列车不是纯抬号：
  它承载一个已发布产物里的具名缺陷修复。
- **宿主不是本列车的消费方**：宿主仍 pin `0.1.22`，README 明示不消费 `v1.25.0` 之后的对象；本列车
  不要求、也不执行宿主抬 pin。宿主抬 pin 是另一项决定（W67 口径：无消费方需求只记录）。
- 本单是「决定」，不是「发布」：下列前置未满足前**不得打 tag**（见 §4.2）。

## 1. 消费方核对

### 1.1 宿主 `D:/Rain6fish/KeelBase-Vue-Pro`

| 读数 | 值 | 位置 |
|---|---|---|
| 运行时 / 协议 pin | `0.1.22`，四处声明 | `keelbase-codegen/pom.xml:41`、`yudao-module-ai1-springai/pom.xml:44`、`yudao-server/pom.xml:39`、`yudao-server/pom.xml:55` |
| 声明的契约版本 | `v1.24.0`（`0.1.22` 那一行兼容矩阵） | `README.md:144-155` |
| 对 `claim_settle` 的立场 | 「appears on no production path here」，不声称 v1.25 能力 | `README.md:150-154` |
| 对 `0.1.23` 的请求 | 无：宿主仓 `0.1.23` 零命中，无 pom / README / handoff 升级项 | 全仓 grep |
| 宿主内置的 outbox 代码 | 无：`audit_terminal_outbox` 只出现在三份 handoff ADR，无生产类 | 全仓 grep |

结论：**没有具名消费方点名 `0.1.23`**。宿主的 W17 L2 是「落在 4J 引擎」的设计与实跑
（`handoff/w52-l2-landing-adr-2026-12-14.md`、`handoff/w52-w17-l2-2026-12-14.md`），宿主仓自身未改
写路径、未抬 pin；L2 要进入宿主，仍需一次宿主侧抬 pin 决定，但那不是本列车的前提。

### 1.2 `main` 相对 `v0.1.22` 的修复项（`git log --oneline v0.1.22..HEAD`，只读）

`v0.1.22` tag 指向 `8e6591f`（2026-11-30）；`main` 之后有 48 笔提交（`git rev-list --count v0.1.22..HEAD`）。其中 `fix(...)` 类：

| 提交 | 修复 | 是否触及已发布 `0.1.22` 的行为 |
|---|---|---|
| `b74a7f5` | 写键改由稳定参数形态推导 | **是** —— `v0.1.22` 的 `SideEffectService.idempotencyKey(...)` 直接折入插入序 `argsJson`；`main` 改为 `CanonicalJson.stable(Json.parse(argsJson))` |
| `b56fa66` | 让运行时认识「带理由豁免」事实 | 是（覆盖/读面口径） |
| `c56ade8` | 策略抑制追加时保持 outbox 行原状 | 否 —— 修的是 `v0.1.22` 之后才落地的 L2/L3 outbox |
| `fefbddb` / `ab3066f` / `a1ce344` / `7fbd98d` | L2/L3 outbox 与其回滚、解析、门禁、守卫收口 | 否 —— 修的是未发布的新代码 |
| `cf4e299` / `30ff065` | Java 快照镜像 / vendored 快照忽略嵌套 worktree | 门禁与快照，不是运行时行为 |

写键缺陷的可核证据：

- `v0.1.22` 的 `SideEffectService.java`：`idempotencyKey(principal.userId(), toolName, argsJson)`；
- `main` 的同一处：`CanonicalJson.stable(Json.parse(argsJson))`（`SideEffectService.java:477`）；
- 回归测试在 `main`：`IdempotencyKeyInsertionOrderTest`、`CanonicalJsonStableTest`；
- 跨 JVM 实跑（W52，2026-12-14）：同一逻辑调用、相反实参顺序、杀掉并重启 JVM 后
  `business=1 effects=1`、一条 `settled` claim 与同键 effect（`w52-w17-l2-2026-12-14.md` §1 第 3 行）。

**判定：有具名修复项；没有具名消费方。** 按 2026-11-07 的发布节奏措辞，前者足以命名一次列车；
后者决定宿主 pin 不动。

## 2. JDK 25 腿（Q4）

### 2.1 工作流里的断言

- `conformance` 与 `release-rehearsal` 都是 `matrix.java: ['17', '25']`（`ci.yml:135-136`、
  `ci.yml:489-490`）；两条腿都直接断言修复线，**不挂** `--tolerate-below`
  （该旗 2026-11-28 撤回，`ci.yml:166-178`）。
- 修复线：JDK 17 = `17.0.21+9`，JDK 25 = `25.0.5+8`（`ci.yml:183-189`）。
- 比较器 `scripts/check-jdk-build.sh` 在失败/通过时都打印一行机器可读读数：

  ```text
  jdk-build-gate: {"major":25,"running":"25.0.5.1+2","fix_line":"25.0.5+8",
                   "state":"at_or_above","jdk_below_fix_line":false,"verdict":"pass"}
  ```

  `verdict` ∈ `pass` / `below_fix_line` / `unverified` / `unreadable` / `major_mismatch`；
  `jdk_below_fix_line` ∈ `true` / `false` / `null`。低于修复线时**退出 1**，且该行同时在
  `GITHUB_STEP_SUMMARY` 里落成 JSON 代码块（`ci.yml:197-210`）。

- 判定：**Q4 已满足** —— 「环境低于修复线」是机器可读的命名状态（`verdict":"below_fix_line"` +
  `jdk_below_fix_line":true` + 步骤失败），不会被计为代码绿；`--tolerate-below` 不在调用方，故不存在
  「低于修复线仍绿」的路径。

### 2.2 最新一次运行的逐 job 读数

`gh run list` 最新 run = **`49103653962`**（sha `01cbc6b`，2026-12-13T11:25:20Z，completed/success）。
按 `gh run view 49103653962 --json jobs` 枚举，共 **12 个 job**（不是只看网页前 12 行，恰好 12 个）：

| # | job | 结论 |
|---|---|---|
| 1 | Protocol conformance (JDK 17) | success |
| 2 | Protocol conformance (JDK 25) | success |
| 3 | The publish set builds the way a release would build it (JDK 17) | success |
| 4 | The publish set builds the way a release would build it (JDK 25) | success |
| 5 | Vendored snapshot matches its sources | success |
| 6 | main has moved past the latest release and the line is a SNAPSHOT | success |
| 7 | Comment blocks read English then Chinese | success |
| 8 | Commit messages keep the bilingual order | success |
| 9 | Both workflows pin one contract version | success |
| 10 | Both object-key gates agree with themselves | success |
| 11 | No local coordinate claims a release it was not built from | success |
| 12 | No declared dependency is a known-vulnerable version | success |

非 success = **0**。JDK 25 两条腿的读数行（从 `--log` 提取）：

```text
Protocol conformance (JDK 25):
  jdk-build-gate: {"major":25,"running":"25.0.5.1+2","fix_line":"25.0.5+8",
                   "state":"at_or_above","jdk_below_fix_line":false,"verdict":"pass"}
The publish set builds the way a release would build it (JDK 25):
  jdk-build-gate: {"major":25,"running":"25.0.5.1+2","fix_line":"25.0.5+8",
                   "state":"at_or_above","jdk_below_fix_line":false,"verdict":"pass"}
```

JDK 17 两条腿同为 `17.0.21.1+2` ≥ `17.0.21+9`，`verdict":"pass"`。

**覆盖边界（必须写明）**：该 run 只覆盖 `01cbc6b`。本地 `main` 在其后还有三笔未推提交
（`4cb1a0c`、`38fe0d9`、`0e6a8e2`），**没有 CI 读数**。打 tag 前必须让 CI 在**将被打 tag 的那个提交**上
逐 job 跑过（发布规则：tag 提交必须在 `main` 且已被 CI 跑过）。

## 3. v1.28 消费清单

四项在 4J 的状态（「有消费者 / 有测试 / 仅声明边界 / 无生产者」四类）：

| 项 | 消费者 | 测试 | 生产者 | 边界 / 备注 |
|---|---|---|---|---|
| `audit-payload` v4（结局词表） | 有：`AuditLog`、`AuditTerminalOutboxService`、`GovernedExecutionEngine`（`unknown` 归类） | 有：`AuditLogReadTest`、`ClaimReleaseTest`、`FailureSemanticsTest` 读 `ai-audit-log-outcome-v4-vector.json` | 有：`GovernedExecutionEngine.java:802` 写 `OUTCOME_UNKNOWN`；`AuditTerminalOutboxService.java:82` | v4 新增 `unknown` 是加性词；旧向量消费方会把它判为词表外 |
| `audit-payload` v5（动作词表） | 有：`AuditAction.VOCABULARY` / `require` | 有：`AuditPayloadActionsTest`（9/9；v4 拒 `claim_settle`、v5 接受、v5 = v4 + 恰好这一词） | **无**：`claim_settle` 没有生产写路径 | 仅词表与守卫消费；见下一行 |
| `failure-semantics` v2 | 有：`FailureSemanticsTest` 逐 outcome 驱动运行时 | 有：同一测试（9 个 outcome，动态用例；每个 id 必须被处理） | 部分：timeout / unavailable / unknown_empty 等有 wire 面；`confirmation_audience_mismatch_rejected`（v2 新增，AUTHZ-1 / FP-11）**无面** | 诚实边界写在测试 javadoc：无 per-tool destination / audience，故只断言 artifact 的绑定那一半 |
| `typed-object-key` | 有：`AuditService.typedObjectKeySuffix`（读面匹配器）、`JavaGenerator`（写方生成） | 有：`TypedObjectKeyTest`（期望值来自 `conformance/typed-object-key.json`），另有两道门禁 | 有：生成器产出写入方；宿主写入方 / 控制台读取方在另一仓 | `check-object-key-contract.mjs --strict` 比定义与两侧；CI 无宿主检出时只自证形状（`ci.yml:405-417`） |
| `claim_settle` 边界 | 有：`AuditAction`（词）+ `require` | 有：`AuditPayloadActionsTest` | **无**：`README.md:365-376` 明示「accepted as a word, not produced as a row」 | **仅声明边界**：运行时落定写的是账上行 `settled`，不写 `claim_settle` 行；跨侧一致性闸门仍无（W68 P0-07 / P2-05） |

归类汇总：

- **有消费者 + 有测试 + 有生产者**：`audit-payload` v4、`typed-object-key`。
- **有消费者 + 有测试 + 部分生产者（声明边界）**：`failure-semantics` v2。
- **有消费者（仅词表）+ 有测试 + 仅声明边界 + 无生产者**：`audit-payload` v5 / `claim_settle`。

## 4. 决策与前置

### 4.1 为什么是「发」

1. 发布节奏规则允许「具名缺陷」单独命名列车；本列车有 `b74a7f5`，且缺陷在**已发布**的 `0.1.22` 里，
   不是只在未发布代码里。
2. 不是纯抬号：`0.1.23` 还承载契约 `v1.28.0`（outcome v4 `unknown`）、W17 L2 outbox 与 V19 迁移、
   `claim_settle` 词表接纳（无生产者）。发布说明必须按 tag **实际内容**写，不能只写规划项。
3. 不依赖宿主抬 pin：宿主仍 `0.1.22` / 声明 `v1.24.0`，本列车不改变这一事实；宿主消费 `0.1.23` 是
   下一次决定。

### 4.2 发布前置（今日未满足，故本单只决策、不执行）

1. **用户授权**：0.1.23 不在 2026-12-13 周计划内；2026-12-13 纪要红线是「计划外发布须用户授权 +
   书面记录」。本单可作为书面记录，但授权仍是用户的。
2. **推送 + CI**：本地 `main` 领先 `origin/main` 三笔（`4cb1a0c`、`38fe0d9`、`0e6a8e2`），均无 CI；
   当前唯一绿 run（`49103653962`）只覆盖 `01cbc6b`。tag 只能打在已推、且该提交 CI 逐 job 绿的
   `main` 提交上。
3. **P0-03 两 JVM 测试**：跨 JVM 幂等测试当前只在 worktree `claude/w52-twojvm-1214`（`e333185`），
   未入 `main`。要么先合入，要么在发布记录里明示「验收依据是 W52 实跑（E3），测试未入 main」。
4. **发布说明**：必须点名 L2 的行为变更 —— `keelbase.audit.terminal.mode` 默认从 `inline` 变为
   `outbox`，升级的 embedder 不设该属性就会拿到新边界；`unknown` 是 outcome v4 新词，按旧向量校验的
   消费方会判它词表外。
5. **发布集合**：仍按 `-pl 'keelbase4j-springai,!keelbase4j-runtime' -am`，并先
   `mvn -DskipTests install -pl keelbase4j-runtime -am`（`CLAUDE.md` 的发布集合坑）。

### 4.3 口径说明（若主席不认「缺陷」单独触发）

若把规则读成「必须有消费方才发」，则结论翻为 **不发**：保留 `0.1.23-SNAPSHOT` 与全部记录，等宿主
点名或登记一个具名缺陷再评估。本单推荐前者（发），因为 2026-11-07 的原文明确写了「或一个具名缺陷」，
且 `0.1.22` 的写键缺陷是已发布产物里的真实缺陷。

### 4.4 触发再评估

- 宿主提出 `0.1.23` 需求（W17 L2 进宿主、或两 JVM 幂等修复要进宿主产物）⇒ 立即具备消费方列车资格。
- CI 在将打 tag 的提交上出现红 ⇒ 先逐 job 归因，不 tag。
- 用户书面否决本单 ⇒ 维持 SNAPSHOT，不改 `pom.xml`。

## 5. 本次未做

- 未发布、未打 tag、未提交、未推送。
- 未改 `pom.xml`、未改宿主 pin、未改 CI。
- 未把 W52 两 JVM 测试合入 `main`（属 P0-03，不在本单范围）。

## 6. 发布执行记录（2026-12-14，用户授权后）

> §0–§5 是决策时的读数；本节记录决策被执行后的实际落点。

- **用户裁决**：本会话直接授权「继续发版」；父会话曾要求停止，用户在被明确告知冲突后再次选择「继续发版」。
- **tag**：`v0.1.23` → 提交 `dba3a56`，推 origin + gitee。tag 提交的 CI run **`49277928831`** = 12/12 success。
- **Release run**：**`49280250595`** = success；`Deploy to Maven Central Portal` 成功（`autoPublish=true`）。
- **main**：`233c870` 开 `0.1.24-SNAPSHOT`，双远端同步。bump CI 首次在 `version-coordinate` 的 `mvn install` 失败（与发布并发），本地 `mvn -DskipTests install` 25 s BUILD SUCCESS，重跑失败 job 后 12/12 success——判为瞬时，不是代码或版本问题。
- **发布门禁**：`release-gate.sh` **17/17 PASS**。首次为假红：`target/` 里遗留的 `0.1.22*` / `0.1.23-SNAPSHOT` jar 被 `check-jar-contract-version.sh` 读成发布集合；清掉旧产物后三件 0.1.23 jar 全部自述 `v1.28.0`，重跑 PASS。
- **本列车实际随车**：写键修复（`b74a7f5`）、L2 outbox + V19、终局 `unknown`、`claim_settle` 词表（无生产者）、契约 v1.28.0 快照、failure-semantics v2 测试、两条覆盖缺口镜像、`host-up.sh`、`sync-vectors --check` 头行、发布后 bump 门修复。
- **已核**：Central 四个坐标（`keelbase4j` / `-protocol` / `-core` / `-springai` @ `0.1.23`）全部 **200**（2026-12-14 20:09）；tag 对象 `9f47dec0…` → 提交 `dba3a56`，origin 与 gitee 同点；`origin/main` = `gitee/main` = `233c870`。
- **GitHub Release**：`v0.1.23` 已建并标 **Latest**（2026-12-14 20:10）。正文按英中两块 + `Highlights`/`亮点` + `Full details`/`完整详情`。`v0.1.22` 与 `v0.1.21` 的 Release 页也已补齐（2026-12-14 20:19，`--latest=false`，`v0.1.23` 仍为 Latest）；两页正文同样英中两块，内容取自各自 CHANGELOG 条目。


