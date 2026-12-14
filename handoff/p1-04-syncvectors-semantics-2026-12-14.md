# P1-04 · `sync-vectors.sh --check` 的比对对象语义（2026-12-14）

状态：**只读分析完成；追加：方案 B 已实现（未提交、未推送）。未改脚本以外的东西，未跑构建。**
来源：W68 backlog P1-04 ← W67 §5（本地 `--check` 读工作树、CI `vector-drift` 按 pin 检出）。
停止条件（事先约定）：需改契约仓或主仓 ⇒ 只登记，不实施。

---

## 1. 现状与证据

### 1.1 本地 `scripts/sync-vectors.sh --check`

| 事项 | 证据（`scripts/sync-vectors.sh`） |
|---|---|
| 比对右侧（上游） | `CONTRACT_DIR` 默认 `$ROOT/../keelbase-contract`（`:146`）；`MAIN_REPO_DIR` 默认 `$ROOT/../KeelBase`（`:147`）；`src_dir_for` 在 `:153-158` 把 `protocol` 指向契约**检出目录本身**，`scenarios` 指向主仓 `Server-NestJS/specs/scenarios` |
| 比对左侧（快照） | `conformance/vectors/`（`:83`、`:273-278`） |
| 实际比对 | `sync_one`（`:341-401`）：上游 `list_files` 遍历**文件系统**（`:308-329`），逐个文件与快照比字节（去掉 CR 后）；反向再查快照里的 `extra` |
| `--check` 是否读 pin | **不读**。`pin_of`（`:180-183`）只在 `--bump` 分支（`:232-266`）使用；`--check` 路径（`:280-294`）从头到尾没有读 `ci.yml` |
| 输出是否说明比对了谁 | 只打印路径：`check: vendored snapshot vs the contract ($CONTRACT_DIR) + scenarios (...)`（`:281`）——没有 commit、没有 tag、没有 pin 值 |

⇒ 本地裸跑 `--check` 的语义是：**快照 == 我本机两个兄弟检出的工作树**。它默认这两个检出停在「当前有人放着的那棵树」。

### 1.2 CI `vector-drift`

证据：`.github/workflows/ci.yml` `vector-drift` job（`:212-297`）。

- `actions/checkout` 本仓（`:216`）；
- 检契约：`repository: rain6fish/keelbase-contract`，`ref: v1.28.0`，`path: contract-repo`（`:220-271`）；
- 检主仓场景包：`repository: rain6fish/KeelBase`，`ref: v1.5.2`，`path: main-repo`（`:290-295`）；
- 运行：`scripts/sync-vectors.sh --check --contract contract-repo --main main-repo`（`:297`）。

⇒ CI 的语义是：**快照 == 两个固定 tag 的内容**。与 pin 一致（契约 pin 由 `scripts/check-pin-lag.sh --print-pin` 从 ci.yml 读出）。

### 1.3 已被忽略的第三种口径：`release-gate.sh`

`scripts/release-gate.sh:170-199`：把契约半边 `git archive "$PIN_CI"` 导出到临时目录再传给 `--check`（`:190-191`），**场景半边仍传主仓工作树** `--main "$MAIN_REPO_DIR"`（`:191`）。

⇒ 本机 `release-gate.sh` 的漂移判据 = 「契约按 pin + 场景按工作树」，既不是裸 `--check`，也不完全等于 CI。三种口径共存，是本项真正的现状。

### 1.4 本机今天的读数（内容一致，但对象不同）

- 契约 clone：`main`，`describe` = `v1.28.0`，干净 ⇒ 与 pin 是**同一个对象**。
- 主仓 clone：`main` = `v1.5.2-36-ge5ee26ce`，比 CI 的 `v1.5.2` 领先 36 个提交；但 `git diff v1.5.2..HEAD -- Server-NestJS/specs/scenarios` **为空** ⇒ 场景内容与 tag 相同。
- 快照 263 个文件（18 个根级 vector/registry + 237 个 schema + 7 个场景 + 1 个 README），W67 实测 262 JSON 无漂移。
- 结论：**今天本地绿 / CI 绿，是「内容恰好没动」的巧合，不是「同一个比对对象」。** 主仓这 36 个提交里只要有任何一个碰过 `scenarios/`，两者立刻分叉。

---

## 2. 差异矩阵

记 L = 本地裸跑 `--check` 的判决，C = CI `vector-drift` 的判决；Wc/Wm = 两个兄弟检出工作树，Tc=v1.28.0、Tm=v1.5.2 = 两个 tag。判据是 vendored 文件集合上的内容相等。

| 组合 | 成立条件 | 说明 |
|---|---|---|
| **L 绿 / C 绿** | 快照同时等于 (Wc,Wm) 与 (Tc,Tm) ⇒ Wc 与 Tc 在 vendored 集合上内容相同，且 Wm 与 Tm 在 `scenarios/` 上内容相同 | 今天就是这一格：契约 clone 恰在 tag 上；主仓领先 36 个提交但场景未动。属于脆弱的一致 |
| **L 绿 / C 红** | 有人从工作树重新同步过快照，而 pin 没抬：Wc 或 Wm 带着 tag 没有的文件（额外文件 → CI 报 `extra`），或 tag 有而快照已删的文件（→ CI 报 `missing`/`changed`） | **有真实历史实例**：`ci.yml:253-260` 记录 2026-11-24 前，快照已 vendor v8 三个文件 + 两份 registry，pin 仍写 v1.22.0，CI 把它们读成漂移；本地对工作树（契约 main 已含 v8）是绿的。2026-11-28 抬 v1.24.0 那次形状相同（`:262-269`） |
| **L 红 / C 绿** | 快照与两个 tag 一致，但本地某个检出不在 tag 上/有未提交改动：契约 clone 停在 `main` 且 main 已越过 pin；或主仓有人改了 `scenarios/*.json`；或检出里多出未跟踪的 `*-vector.json` | **最容易复现**：本机主仓已在 v1.5.2 之后 36 个提交，只要下一次有任一提交碰场景目录，本地立刻红、CI 仍绿。另见 `ci.yml:272-282` 记录的旧行为——场景曾按兄弟仓 `main` 的 tip 读，同一 SHA 随 main 移动而红/绿翻转 |
| **L 红 / C 红** | 快照自身与两边都不同：被手改（违反硬规则 2），或从第三个状态（如旧 tag）同步过 | 两边都红，但明细清单不同（一边报的是相对 tag A 的差异，一边是相对 worktree 的差异），排查时容易误判哪边是真相 |

**非漂移型本地红（独立一格）**：兄弟仓不在、或缺 `schemas/`、`Server-NestJS/specs/scenarios` 时，脚本在 `:160-169` 以 exit 2 退出——CI 不可能出现这种红（它自己检出），本地却常见（换机器、没 clone 兄弟仓）。这种红是「跑不了」，不是「漂移」，但退出码同样非 0，容易被读成 CI 的同一类失败。

**可复现性小结**：
- L 绿/C 红：可复现（任一「重新同步但未抬 pin」的提交），且历史已发生两次；
- L 红/C 绿：可复现（改主仓 clone 里任一场景文件，或把契约 clone 切到 main 之后的新提交）；
- L 红/C 红：可复现（手改一个快照文件）；
- 不可复现的只有「同一状态同时两绿」的稳定性——它依赖兄弟仓恰停在 tag 上，不由脚本保证。

---

## 3. 两种方案与代价（不预设）

### 方案 A：本地 `--check` 与 CI 同为 pin 的 ref

做法：`--check` 里读 `ci.yml` 两处 `ref:`（`pin_of` 扩一个对 `rain6fish/KeelBase` 的 scoped 读），契约半边用 `git archive <契约pin>`（`release-gate.sh:190` 已有现成写法），场景半边用 `git archive <主仓pin>` 或临时 `git worktree`；`--bump` 末尾的自校验自然复用。`release-gate.sh` 可删掉自己的 export 逻辑。

代价：
- 需要两个 tag 在本地 clone 中可得；缺失时新增一类红（「tag 不可用，先 fetch --tags」）——比「内容分叉」这种红更难判断是否真问题。本机当前两个 tag 都在，且两个 clone 都非浅克隆；但换机器/浅克隆会踩（家族里已有 shallow 克隆的先例）。
- `--check` 的语义从「快照 == 我手上的树」变成「快照 == pin」，于是**不再验证「我马上要 sync 的来源」**。刷新（非 `--check`）仍读工作树，refresh 与 check 判定对象不对称——这是正确的方向，但需要文档讲清，否则下一轮又会问「为什么同步完还是红的」。
- 改动面：脚本 + `release-gate.sh` 复用 + `conformance/vectors/README.md` / `CLAUDE.md` 的说明，至少三处；属于本项范围（只改本仓脚本与文档）。
- 对 `--bump` 的影响：目前 bump 的契约半边本来就是按 tag 校验的，场景半边按工作树；改成 A 后场景也按 pin，要求 bump 前主仓 pin tag 已 fetch——这是一条新的前置条件，需写进脚本 usage。

### 方案 B：显式打印「比对对象 = X」并在文档写明差异

做法：`--check` 的头行在路径之外打印每个源的 `git describe --tags --always --dirty`（或 `rev-parse --short HEAD`）以及 `ci.yml` 里两处 pin 的值，并明确标注「pin **未**施加」；文档（`conformance/vectors/README.md` 的校验段或 `CLAUDE.md` 构建段）写一张与 §2 相同的对照表。

代价：
- 判决不变，L 绿/C 红仍然可能发生，只是**可解释**；P1-04 的验收原文允许这条（「或差异被显式打印」）。
- 依赖人真的去读那行输出——如果 CI 红了、本地绿了，仍然要有人把两行放在一起看。
- 零新增红类、不需要 tag、不需要 fetch；改动只有脚本输出 + 一两段文档，`release-gate.sh` 不受影响。
- 从「防止假绿」的角度看强度弱于 A：它不阻止 L 绿/C 红，只让它不再「无解释」。

### 推荐（仅推荐，未实施）

**先做 B，把 A 留作后续可选项。** 理由：P1-04 的反向判据是「本地绿 / CI 红可同时发生**且无解释**」；B 用最小改动消掉「无解释」，不引入「tag 不可用」这一新红类，也不会改变 `--bump` 的前置条件。只有在 B 落地后仍实际出现过「本地绿 / CI 红且没人看输出」的情形，再评估 A。若直接选 A，需先确认两个 pin tag 在 `--bump` 的使用场景里都可得（含浅克隆）。

---

## 4. 停止条件与越界登记

- 要让本地校验**真正**与 CI 同对象，不需要改契约仓或主仓——两个 pin 都已存在（契约 v1.28.0、主仓 v1.5.2），A 只动本仓脚本。**本项不触发「需改契约仓/主仓 ⇒ 停」那条。**
- 但以下事项**不在本项范围**，只登记：
  1. 把 `scenarios/` 收进契约仓（脚本头注释 `:149-152` 明确把它列为开放问题）——需改契约仓，停。
  2. 给主仓的 v1.5.2 之后补发新 tag 以让 pin 前移——属发版流程，且 W2 正在发版，不碰。
  3. CI `vector-drift` 的 ref 值、`release.yml` 的 pin——属发布相关文件，本项不动。
- 若选 A 且需要新增 CI job / 改工作流（而不是只改本地脚本），则超出「只读 + 写交接件」的范围，另立条目。

---

## 5. 与 P1-04 验收判据的对照

| 判据 | 现状 |
|---|---|
| 本地 `--check` 的比较对象与 CI 同为 pin 的 ref，**或**差异被显式打印 | 两者都不是：本地比工作树，输出只打路径 |
| 反向：本地绿 / CI 红可同时发生且无解释 ⇒ 未达 | **今天即成立**：矩阵第 2 行有两次历史实例；当前脚本不为这种分叉提供任何说明 ⇒ 现状未达 |

---

## 6. 证据索引

- `scripts/sync-vectors.sh:83,146-147,153-158,180-183,232-266,273-294,308-329,341-401`
- `.github/workflows/ci.yml:212-297`（`ref: v1.28.0` 在 `:270`，`ref: v1.5.2` 在 `:294`）
- `scripts/release-gate.sh:170-199`
- 本机读数：契约 clone `main`@v1.28.0 干净；主仓 clone `main`@v1.5.2+38（开工时 +36，期间又前进两次），`v1.5.2..HEAD` 对 `scenarios/` diff 为空；快照 263 文件（262 JSON + README）。

---

## 7. 方案 B 的实现（2026-12-14，用户选定 B）

改动两处，均未提交、未推送：

1. `scripts/sync-vectors.sh`
   - 新增 `main_pin_of`（`:180` 之后）：按 `repository: rain6fish/KeelBase` 作用域从 `ci.yml` 读出场景来源的 pin，与已有的 `pin_of` 同一读法。
   - 新增 `print_source`（check 分支之前）：用 `git describe --tags --always --dirty` 打印来源停在哪个提交；与 pin 字符串相等时标 `same commit`，否则标 `not pin <tag> — local check reads this tree, CI checks out the tag`；非 git 目录（`--bump` 的 tag 导出）标 `not a git checkout (CI pin <tag>)`。
   - `--check` 头行改为三行：第一行说明「pin 只打印、不施加」，后两行分别是契约与场景来源。**判决与最终一行不变**——`release-gate.sh:192` 仍按 `vendored snapshot matches its sources` 取绿。
   - 脚本头注释补一段双语说明（为什么本地与 CI 比对对象不同、为什么不在本地施加 pin）。
2. `conformance/vectors/README.md`
   - 新增「What a `local --check` compares」小节（英中两块）：写明本地读工作树、CI 读 pin 的 tag；两绿含义不同；头行会打印来源与 pin；并说明为什么裸 `--check` 不钉 pin（它同时验证「刷新即将产生的来源」，且不得要求 fetch tag），`release-gate.sh` 已对协议半边施加 pin。

本机实测（`bash scripts/sync-vectors.sh --check`，exit 0，262 files）：

```
check: vendored snapshot vs its two sources (the pin is printed, not applied)
       contract   /d/Rain6fish/keelbase-contract @ v1.28.0 — pin v1.28.0 — same commit
       scenarios  /d/Rain6fish/KeelBase/Server-NestJS/specs @ v1.5.2-38-g2259841a — not pin v1.5.2 — local check reads this tree, CI checks out the tag
...
vendored snapshot matches its sources (262 files, no drift).
```

按 CI 方式（两个 tag 用 `git archive` 导出到临时目录）复跑同样 exit 0，头行显示 `not a git checkout (CI pin v1.28.0 / v1.5.2)`——`release-gate.sh` 与 `--bump` 末尾自校验走的正是这条路径。

未做：未改 pin、未碰 `ci.yml` / `release.yml`、未改 CI、未提交、未推送。认领表无 P1-04 行（父会话单独派发），未替该批次补登记。
