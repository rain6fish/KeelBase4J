# P1-01 · 发布 workflow 的测试证明（2026-12-15）

> **性质**：W68 backlog P1-01 的核验交付件。只读 + 写本文件，**未改 `release.yml`、未改任何 CI 配置、未跑发布、未提交、未推送**。
> **单源**：`.github/workflows/release.yml`（HEAD `f723413`）、`scripts/release-gate.sh`、`CLAUDE.md`、
> v0.1.23 的 Release run `49280250595`（job `151620912528`）日志、`handoff/w2-0123-release-decision-2026-12-14.md`。
> **基线**：`main` @ `f723413`；工作树里 `CLAUDE.md` / `docs/ARCHITECTURE.md` / `osv-scanner.toml` 的改动来自 P1-06 会话，本会话未碰。

---

## 0. 结论摘要

1. **P1-01 的前提不成立：`release.yml` 早就有测试步骤，且 v0.1.23 那次真跑了测试。**
   `.github/workflows/release.yml:133-134` 是 `Reproduce the frozen protocol vectors` → `mvn -B -ntp verify`，
   自 `87a9e79`（2026-09-22，0.1.0 首发）起一直在，从未被移除或改名。
2. **v0.1.23 有直接读数**：run `49280250595` / job `151620912528`，该步骤 **success**；
   job 日志里 7 个模块汇总合计 **Tests run: 557，Failures: 0，Errors: 0，Skipped: 9**（2026-12-14 11:54:52–11:58:03 UTC）。
3. **`-DskipTests` 的位置全部有正当理由**（见 §1.2）：它们是 verify **之后**的安装/数模块/打包/部署步骤，
   不是「发布没有测试」。deploy 那处的注释（`release.yml:322-323`）写明了这一点：「the gate is the step, not the phase」。
4. **判据已满足**（「workflow 有测试步骤且 exit 0」这一支）。按原表述要做的 A（加测试步骤）没有必要；
   B（落盘声明）已有雏形（`CLAUDE.md:79`「先复现向量」），但表述不够可核，若选 B 只需把这一行写实。
5. **backlog / roadmap 的证据行需要更正**：P1-01 的依据 `release.yml:263` / `:328` 只看到了 `-DskipTests`，
   漏掉了 `:133-134` 的 `mvn verify`。

---

## 1. 现状

### 1.1 测试步骤

`.github/workflows/release.yml:131-134`：

```yaml
      # The protocol's tests read the vendored vectors from the repository root; they are in the
      # checkout already, so the tag is verified by the same suite a push is.
      - name: Reproduce the frozen protocol vectors
        run: mvn -B -ntp verify
```

- 位置：checkout / tag 校验 / pin 一致性 / JDK / Maven 钉子之后，契约仓与主仓检出之前。
- 它跑的是**整个 reactor 的 `verify`**（8 个模块），不是只跑向量：v0.1.23 日志里 runtime 模块一家就有 308 条测试。
- 测试读的是仓内 vendored 快照；快照与上游的一致性由后面的 `sync-vectors.sh --check`（`:207`）另证。

### 1.2 `-DskipTests` 的四处命令（+ 一处注释）

| 行 | 命令 | 为什么跳过测试 |
|---|---|---|
| `:227` | `mvn -B -ntp -DskipTests install -pl keelbase4j-runtime -am` | 只为让适配器的**测试编译**能解析到 runtime artifact；测试已在 `:134` 跑过。 |
| `:240` | `mvn -B -Prelease -DskipTests … validate` | 只数 reactor 是否恰为 4 个模块。 |
| `:263` | `mvn -B -ntp -Prelease -DskipTests … package` | 只为产出待检查的 jar 字节，读清单里的契约版本。 |
| `:328` | `mvn -B -Prelease deploy -DskipTests …` | 发布本身；`:322-323` 注释：测试套件在同一提交上、往上三步已经跑过。 |

结论：`-DskipTests` 出现在**测试已经跑过之后的重复构建**上，属于有意设计；发布 job 并非「无测试步骤」。

### 1.3 v0.1.23 的可用读数

- **Release run**：`https://github.com/rain6fish/KeelBase4J/actions/runs/49280250595`
  （job `https://github.com/rain6fish/KeelBase4J/actions/runs/49280250595/job/151620912528`）
  - 步骤 `Reproduce the frozen protocol vectors`：**success**。
  - 该步骤日志中 7 条模块汇总（父 pom 无测试）：

    | 模块 | Tests run | Failures | Errors | Skipped |
    |---|---|---|---|---|
    | protocol | 79 | 0 | 0 | 0 |
    | core | 107 | 0 | 0 | 8 |
    | runtime | 308 | 0 | 0 | 1 |
    | generator | 17 | 0 | 0 | 0 |
    | springai | 35 | 0 | 0 | 0 |
    | mcp | 8 | 0 | 0 | 0 |
    | demo | 3 | 0 | 0 | 0 |
    | **合计** | **557** | **0** | **0** | **9** |

  - 同一 job 随后 `Deploy to Maven Central Portal` 成功（`autoPublish=true`），即「测试绿」与「发布成功」在同一次运行、同一提交上。
- **release-gate 读数（本地）**：`handoff/w2-0123-release-decision-2026-12-14.md:189` 记
  `release-gate.sh` **17/17 PASS**（2026-12-14；首次假红是 `target/` 残留旧 jar，清掉后复跑 PASS）。
  这是仓里唯一一处 v0.1.23 的 release-gate 落盘读数。
- **pom 侧无静默跳过**：仓根 `pom.xml` 无 `skipTests` / `maven.test.skip` 配置，release profile 也不跳过测试
  —— `:134` 的 `mvn verify` 不可能「绿而无测试」。

---

## 2. 两条路与代价

> 前提：两者都**不是**为了让 P1-01 达标（判据已满足），而是「若还想加固」时的选项。

### 路 A：在 release workflow 里再加/扩大到显式测试步骤

可能是（A1）再跑一遍 `mvn verify`，或（A2）去掉 deploy 的 `-DskipTests` 让 deploy 生命周期自己跑测试。

- **时间**：verify 实测约 **3 分 10 秒**（11:54:52–11:58:03）。A1 让 job 从约 4.5 分钟翻倍；
  A2 把同一套测试塞进 deploy 的 4 模块构建里，约再加 3 分钟。60 分钟上限不是问题。
- **缓存/网络**：干净 runner 上 surefire provider 在测试时才解析，runner 仓库是冷的；
  这正是 `:32-38` 已经为 Central 429 加退避的原因。A1/A2 会让这段冷解析再发生一次。
- **失败即停**：测试失败会让一次**已打 tag** 的发布停在半路（tag 收不回来）。A2 尤其糟：
  失败点落在 deploy 生命周期内，排障要区分「测试红」与「上传失败」。
- **收益**：A1 近似为零（`mvn verify` 已在同一 job、同一提交上跑过）；A2 只多证明「deploy 重新编译的字节」，
  而 deploy 本就是 `package` 之后的重跑，不改变已验证的源码集合。

### 路 B：落盘声明「测试由哪一步证明」

- **落在哪**：`CLAUDE.md:79` 那一句「先复现向量」写实为「先 `mvn -B -ntp verify`（release.yml:133-134）」；
  若要更强，可在 `release.yml:131-132` 的注释里点名测试总数口径与最近一次读数。
- **代价**：纯文档，零运行成本；风险是**语句会随工作流漂移**（本仓已有「手抄版本烂掉」的教训，
  见 `release-gate.sh:45-47` 的 pin 处理）。缓解：只引用步骤名 + 行号，不复制命令；或参照
  `release-gate.sh:281-287` 对 keyserver 步骤的先例，加一道「release.yml 仍有 `mvn verify` 步骤」的脚本检查。
- **谁复核**：下一次切 tag 的人（release cutter），在复述发布说明时顺带核对。
- **复审触发**：`release.yml` 的 steps 有任何增删/改名；或 `mvn verify` 的 reactor 组成变化。

### 推荐

**不改 workflow（否决 A），B 只做最小化。** 理由：判据已满足；A 的增加不改变任何已证明的东西，
却把「tag 之后才失败」的面积扩大。若要把声明从「够用」提到「可核」，最多把 `CLAUDE.md:79` 的
「先复现向量」写成步骤名 + 行号，并在 backlog 里把 P1-01 记为「已核，前提过时（同 P1-05）」。

---

## 3. 停止条件（本项适用情况）

- 若选 A 且实测发现会让发布超时或引入网络依赖 ⇒ 只出方案、不改 workflow（本会话已按此执行：只读）。
- 本会话边界：**未改 `release.yml`、未跑发布、未推送、未提交**。工作树里其它修改属别的会话。

---

## 4. 对 backlog 的更正与决定记录

- **2026-12-15 决定：按「已核关闭」记。** 不改 workflow；文档写实那一步不做（`CLAUDE.md:79` 维持原句）。
  `handoff/w68-4j-backlog-2026-12-14.md` 的 P1-01 行已就地标 ✅ 并记读数。
- P1-01 依据列的 `release.yml:263` / `:328` 应补上 `:133-134`；结论从「未做」改为
  「✅ 已核（2026-12-15）：`mvn verify` 自 0.1.0 起在发布 job 内，v0.1.23 读数 557/0/0/9」。
- roadmap 2026-10-31 / 11-07 的「release.yml 仍 `-DskipTests`」一句同样只读了部署步骤，建议加限定词
  「部署步骤 `-DskipTests`，测试由同 job 的 `mvn verify` 证明」——roadmap 在私库，本会话不改。
