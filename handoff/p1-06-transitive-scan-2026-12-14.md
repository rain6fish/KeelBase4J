# P1-06 · 传递依赖扫描的覆盖边界（2026-12-14）

> **性质**：W68 backlog P1-06 的评估交付件。只读与实测，**未改代码、未改 CI、未提交、未推送**。
> **单源**：`.github/workflows/ci.yml` 的 `dependency-scan` job、仓根 `osv-scanner.toml`、8 个 `pom.xml`、
> osv-scanner 官方文档与 osv-scalibr 源码，以及 2026-12-14 用 CI 同一镜像摘要做的本地实测。
> **实测环境**：Windows + Docker 29.10.1；镜像 `ghcr.io/google/osv-scanner@sha256:4f3b7e2c…fcd0`（与 CI 同一摘要）。
> 本地仓库另有 14 份 `.claude/worktrees`，CI 的干净检出没有它们；下面「新鲜检出」口径一律用只含 8 个 pom 的临时副本。

---

## 0. 结论摘要

1. **当前 job 的真实覆盖面比 CLAUDE.md 写的还窄。** 工作流注释说「只扫每个 `pom.xml` 自己声明的依赖」，
   但实测在新鲜检出上：**扫描器提取到 34 条依赖，其中只有 2 条带版本**（`mcp-core` / `mcp-json-jackson2` 0.18.0），
   其余 32 条被扫描器以「local/unscannable」过滤，**从未查询过 OSV**（内部 `cn.com.keelbase` 坐标另被提取器略去，未计入 34）。
   原因不是 `--no-resolve` 本身，而是这些依赖的版本来自仓库外的 `spring-boot-starter-parent` / BOM，
   而 `--no-resolve` 模式下提取器不联网、不读远端 parent，版本解析为空。
2. **被忽略的两条 GHSA 恰好就是那两条唯一被扫到的依赖**（MCP SDK）。也就是说，这道闸今天事实上只等价于
   「MCP SDK 版本钉住检查」。job 名 *No declared dependency is a known-vulnerable version* 比它实际做到的强。
3. **开启 resolve 不是加一个 flag 的事。** 三种失败/退化模式均已实测（见 §3）：默认 deps.dev 直接 exit 127；
   native 数据源下 7 个模块里 6 个仍静默不解析；补一个显式版本后才真出图，而一真出图就带出
   **11 条真实公告**（Tomcat 11.0.24、Jackson 2.21.5 / 3.1.5），闸立刻变红。
4. **推荐：现在走「成文声明边界」，把 resolve 作为一次独立、有前置条件的改造。**
   声明必须写出实测的 2/34 事实，而不是「只扫直接依赖」——否则下一个读者会把绿灯当成全 classpath 的结论。

---

## 1. 现状：工作流与配置证据

### 1.1 CI 实际执行的命令

`.github/workflows/ci.yml:634-681`：

```yaml
dependency-scan:
  name: No declared dependency is a known-vulnerable version
  ...
  - name: Scan every dependency manifest against the OSV database
    run: |
      set -euo pipefail
      docker run --rm -v "$PWD:/src" \
        ghcr.io/google/osv-scanner@sha256:4f3b7e2c64b9d38a5febc5a7e4a3dfef1d1362f726dea7a2ef4762b46469fcd0 \
        scan source --config /src/osv-scanner.toml --no-resolve -r /src
```

- 镜像按摘要钉死（工作流注释给了换法：重新拉取、对本仓跑、从 `docker inspect` 取新摘要，不手改）。
- `--no-resolve` 的**动机**写在 `ci.yml:645-652`：不加它时扫描器会去注册表解析本仓自己的坐标，
  而发布集合排除的模块在 Central 上不存在，导致「零漏洞却 exit 127」——工作流自己说这是
  「一道红得说不出自己名字的闸」。同一个注释也承认：传递扫描需要把填过的 Maven 仓库挂进容器，
  **而这一步没人验过**。

### 1.2 忽略清单

`osv-scanner.toml:21-39`：两条，按 ID + 书面理由，不按严重级阈值：

| ID | 依赖 | 修复版本 | 理由 |
|---|---|---|---|
| `GHSA-hv2w-8mjj-jw22` | `mcp-core` 0.18.0（`keelbase4j-mcp/pom.xml:33-36`） | 0.18.3 | 与下一条同一次 MCP SDK 大版本升级一起清 |
| `GHSA-8jxr-pr72-r468` | 同上 | 1.0.0 | 只有 1.0.0 修，属依赖大版本变更，单独判断 |

配置的形状是对的（新增项照样红）。问题不在忽略清单，而在**能进入「新增项」比较的包只有 2 个**。

### 1.3 `--no-resolve` 的官方语义（不是本仓的猜测）

osv-scanner 官方文档 `docs/supported_languages_and_lockfiles.md`（main 分支）：

> OSV-Scanner supports transitive dependency scanning for Maven pom.xml. This feature is enabled by
> default when scanning, but it can be disabled using the `--no-resolve` flag. It is also disabled in
> the offline mode.
>
> OSV-Scanner uses deps.dev's resolver library to compute the dependency graph of a project. …
> By default, deps.dev API is queried for package versions and requirements.
>
> Test dependencies are not supported yet in the computed dependency graph for Maven pom.xml.

`--data-source native` 改为从 Maven Central 取元数据；`--maven-registry` 只接受 URL（实测 `file://` 被拒，
见 §3.3）。

### 1.4 为什么 32/34 没有版本：提取器源码证据

`osv-scalibr/extractor/filesystem/language/java/pomxml/pomxml.go`：

- `mavenutil.MergeParents(..., AllowLocal: true, ...)` —— 只合并**本地** parent；
  `spring-boot-starter-parent:4.1.1` 声明为 `<relativePath/>`，不在仓库里，故合并不了。
- `project.ProcessDependencies(func(...) { // There is no network access so return an empty list of
  dependency management. return maven.DependencyManagement{}, nil })` —— 导入的 BOM
  （仓根 `<spring-ai-bom>`、以及远端 parent 的 dependencyManagement）在 `--no-resolve` 下为空。
- `parseResolvedVersion` 对空版本返回 `""`。

`osv-scanner/internal/scalibrannotator/filter/filter.go`：

```go
case !parsedPkg.Ecosystem.IsEmpty() && parsedPkg.Name != "" && parsedPkg.Version != "":
    isScannable = true
...
if !isScannable { unscannableCount++; ... continue }
```

即：**名字在、版本空 ⇒ 过滤，不查询**。这就是「34 条里只有 2 条真正被扫」的机制。

---

## 2. 实测读数（新鲜检出等价口径）

把 8 个 `pom.xml` 复制到临时目录（保持父子相对路径），用 CI 同一镜像、同一参数跑。

### 2.1 `--no-resolve`（现状）

```text
End status: 8 dirs visited, 17 inodes visited, 8 Extract calls, 1.47s elapsed
Filtered 32 local/unscannable package/s from the scan.
（两条忽略命中：GHSA-8jxr… / GHSA-hv2w…）
exit=0，wall 39.0s（大部分是容器启动 + OSV API 往返；提取本身 1.5s）
```

逐 pom 的提取条数（`--all-packages`）：

| pom | 提取条数 | 其中有版本 |
|---|---|---|
| `keelbase4j-core` | 9 | 0 |
| `keelbase4j-runtime` | 7 | 0 |
| `keelbase4j-springai` | 5 | 0 |
| `keelbase4j-generator` | 4 | 0 |
| `keelbase4j-demo` | 2 | 0 |
| `keelbase4j-mcp` | 6 | 2（MCP SDK） |
| `keelbase4j-protocol` | 1 | 0 |
| 仓根 `pom.xml` | 0 | 0 |
| **合计** | **34** | **2** |

（本地整仓跑时因 14 份 worktree 复制，读数是 104 次提取 / 414 条过滤；CI 干净检出不会这样。）

### 2.2 `--no-resolve` 之外的三次对照实验

均使用临时副本，**未触碰仓库文件**。

| 实验 | 参数 | 结果 | 耗时 |
|---|---|---|---|
| A. 默认数据源 + resolve | 去掉 `--no-resolve` | `failed resolution for src/keelbase4j-mcp/pom.xml: … cn.com.keelbase:keelbase4j-core[Concrete:0.1.23]: not found`，**exit 127** | 45s |
| B. native（Central）+ resolve，不补版本 | `--data-source native` | **exit 0，但只有 mcp 出图**：mcp 133 条（129 带版本）；core / runtime / springai / demo / generator / protocol 仍是原样空版本。内部坐标被记为 `0.1.23`，而 Central 上 `keelbase4j-core-0.1.23.pom` 实测 **404** | 80s |
| C. native + resolve + 在 core 临时副本给一条依赖补显式 `4.1.1` | 同上 + 种子 | **exit 1**：core 出图 121 条（全部带版本），并与 mcp 图一起带出 11 条公告（§2.3） | 84s |

**B 的意义**：开启 resolve 并不保证「每个 pom 都出图」。只有自带显式版本（mcp）的模块被解析；
其余模块**静默保持原样**，既不出图也不报错——这比 exit 127 更难发现，因为 CI 会是绿的。
补一个版本种子后行为突变（C），说明解析器在「根项目没有任何具体版本」时实际上跳过了工作。
**B 里内部坐标的来源不可信**：Central 上没有 0.1.23 的 pom，它仍写成 0.1.23，说明拿到的不是本树/已发布物，
不能把它当作「扫的是本仓构建」的证据。

### 2.3 C 实验带出的 11 条公告（均经 OSV API 核实版本区间）

| 包 | 版本 | GHSA | 修复线 |
|---|---|---|---|
| `org.apache.tomcat.embed:tomcat-embed-core` | 11.0.24 | `GHSA-9xv2-5v5q-p794`（CVE-2026-65905，DIGEST 认证重放绕过）、`GHSA-f525-44xv-f2qj`、`GHSA-gcx9-497g-6cp6`、`GHSA-h3x4-894j-xpx5` | 11.0.25 |
| `com.fasterxml.jackson.core:jackson-core` / `tools.jackson.core:jackson-core` | 2.21.5 / 3.1.5 | `GHSA-7hhh-6rmp-j9qf`、`GHSA-p6pp-m3f8-5c89` | 2.21.7 / 3.1.7 |
| `…:jackson-databind`（同上两个坐标） | 2.21.5 / 3.1.5 | `GHSA-cxp5-3px4-pw24`、`GHSA-gx83-3vf8-gh7j`、`GHSA-q4xh-88c3-wmh7`、`GHSA-wjgm-6hv5-3cvf`、`GHSA-wv8q-qhhj-9h54` | 同上 |

这些公告是**真实且当前版本确实落在受影响区间**的（OSV API 的 `ranges.events` 已逐条核对）。
它们今天**不在扫描面内**——不是被忽略，是根本没被查询。若直接开启 resolve，闸会立刻变红，
需要一次 Spring Boot / BOM 版本决策（`spring-boot-starter-parent:4.1.1` 当前带的正是 11.0.24 / 2.21.5）。
这属于依赖变更，不在 P1-06 范围内。

> ⚠️ 实验 C 的方法是「给临时副本的一条依赖补显式版本」作为种子，仅用于探测解析器行为；
> **不是**建议在仓库里硬写版本（那会绕开 BOM 管理）。

---

## 3. 两条路的代价

### 3.1 路 A：在 CI 开启 resolve

不是 `--no-resolve` 改一行，而是下面四件事全要做：

1. **解析失败面**：默认 deps.dev 对本仓内部坐标直接 exit 127（实测 A，45s）。这是工作流注释已经写下的坑。
2. **解析需要「可读的 Maven 仓库」**：
   - 干净 runner 先要 `mvn -DskipTests install` 把 reactor 装进 `~/.m2`（本仓发布流程已有这一步的先例，
     `ci.yml` 的 `version-coordinate` job 就这么做；约分钟级 + Central 流量）。
   - 扫描器不认 `file://`（实测 `unsupported protocol scheme "file"`），所以还得把 `~/.m2`
     **以 HTTP 静态服务暴露**，再传 `--data-source native --maven-registry http://…`。
     这等于给 CI 增加一个常驻服务步骤和一套新的失败模式（端口、启动顺序、路径）。
3. **静默退化必须被断言拦住**：实验 B 证明「开着 resolve 也照样有模块不出图」。
   如果上这条路，验收里必须加一条硬断言：**每个模块解析出的包数 ≥ 某个下限，且带版本包数 > 0，
   否则 job 失败**。没有这条，开了 resolve 也只是把绿灯做得更贵。
4. **新增读数要处置**：一真出图就出现 11 条真实公告（§2.3）。要么升 Boot/BOM（依赖变更，另立决策），
   要么新增忽略条目（必须逐条写理由——但今天它们连扫描面都不在，先加忽略反而是把真实问题钉成静音）。
   此外：
   - 官方文档明确 **Maven 的测试依赖不进计算图**，但实测该镜像的 mcp 图**含** JUnit / Mockito / AssertJ /
     JSONPath / XMLUnit——即这份行为与文档不一致、随镜像版本变化。测试范围的覆盖因此不可预期，
     不能作为开启 resolve 的稳定收益。
   - 解析结果可能与「本树构建」不一致（实验 B 的内部坐标来源可疑）；需要额外断言扫描对象是工作树而非 Central。
5. **时间/网络**：实测单次 45–85s（本地，含容器启动与 API 往返），CI 上预计分钟级；
   每次 push 都会重复解析 8 个 pom，且要访问 deps.dev 或 Central。不是不可接受，但已不是「轻量闸」。

**路 A 一句话**：可行，但它是「给 CI 加一个本地 Maven 镜像服务 + 预安装 + 解析断言 + 一次依赖升级决策」，
不是 P1-06 一周内能安全落地的改动。

### 3.2 路 B：成文声明覆盖边界

要写清的不是「只扫直接依赖」（不准确），而是：

- `--no-resolve` 只读 `pom.xml` 的**带字面版本**声明；版本来自仓库外 parent/BOM 的依赖，
  提取器给出空版本，随后被当作 local/unscannable 过滤，**不查询**；
- 本仓当前的实际覆盖：提取到的 34 条依赖中 2 条可扫（MCP SDK 0.18.0），即忽略清单覆盖的就是全部扫描面；
- 传递依赖（Tomcat / Jackson / Spring / Netty / Flyway …）**均不在覆盖内**；
- 因此「dependency-scan 绿」不等于「classpath 无已知漏洞」。它的实际用途是：MCP SDK 的版本钉住检查 +
  将来任何在 pom 里写死版本的依赖会自动进入扫描面。

**放哪（建议三处，按就近原则）**：

| 位置 | 写什么 | 现状 |
|---|---|---|
| `osv-scanner.toml` 头注 | 覆盖边界与「为什么忽略清单恰好等于全部扫描面」 | 现在只解释忽略条目 |
| `CLAUDE.md:73-74` | 把「只扫直接依赖」改成「只扫带字面版本的声明；BOM 管理的版本不解析」 | 现有表述过强 |
| `docs/ARCHITECTURE.md` §6（`:360-367`） | CI 门禁列表目前**完全没提** dependency-scan；补一行并附边界 | 缺口 |

**谁复核**：仓库所有者（用户）签字；发布窗口内由 W2 决定是否随版本说明一并更新（避免与发版抢同一批文件）。
**复审触发**（任一成立就重开 P1-06）：

1. Spring Boot parent / Spring AI BOM / 任何 BOM 升版；
2. 任一新依赖在 `pom.xml` 里写了显式版本（它会自动进入扫描面）；
3. 新增模块或发布集合变化；
4. MCP SDK 大版本升级（清空忽略清单，扫描面归零）；
5. Tomcat / Jackson / Spring 等**传递依赖**发布新公告（今天不可见，必须人工巡检或另设通道）；
6. osv-scanner 镜像摘要升级，或上游支持离线/本地仓库解析；
7. CI 若因其它原因获得可用的已填充 Maven 仓库（届时应重估路 A 的成本）。

### 3.3 补充：第三条路（只登记，不预设）

扫描器支持 SBOM/lockfile 输入。若将来在构建期生成一份本树解析结果的 SBOM（如 CycloneDX），
再拿它做 `scan source`，可以绕开「内部坐标不在注册表」的坑，也天然覆盖传递依赖。
代价是要给构建加插件/依赖（与当前 job「不构建、只读清单」的定位冲突），且 SBOM 与 pom 之间有漂移问题。
**本次不评估、不推荐**，仅作为复审时的候选。

---

## 4. 推荐与停止条件

- **推荐现在走路 B**：先把边界写实（三处），并把 §2.3 的 11 条公告登记为「当前不可见的已知风险」。
  理由：路 A 的三次实测已经证明它不是 flag 级改动；在没有任何解析断言的情况下开启，会把「看不见」
  变成「以为看见了」。
- **路 A 的再启动条件**：用户/负责人接受「CI 增加 Maven 镜像服务 + 预安装 + 解析下限断言 + 一次
  Boot/BOM 升级决策」这四项成本后，再单独立项。届时按 §3.1 的 1–4 作为验收清单。
- **P1-06 的停止条件（W68 表原文）**：「扫描时间/网络不可接受 ⇒ 声明边界」。
  实测时间/网络尚可接受，但**解析可靠性与语义正确性不可接受**（实验 B 的静默退化 + 内部坐标来源不可信），
  按同一精神先声明边界，而非带着已知退化开启 resolve。

---

## 5. 证据清单（可复跑）

| # | 命令/文件 | 产出 |
|---|---|---|
| 1 | `.github/workflows/ci.yml:634-681` | 现状命令、镜像摘要、`--no-resolve` 动机注释 |
| 2 | `osv-scanner.toml:21-39` | 两条忽略 ID / 理由 / 修复线 |
| 3 | `pom.xml` + 7 个模块 `pom.xml` | 34 条声明、仅 MCP SDK 自带版本 |
| 4 | 8-pom 临时副本 + `scan source --no-resolve -r` | 34 提取 / 32 过滤 / 2 带版本 / exit 0 / 39s |
| 5 | 同副本去掉 `--no-resolve` | 内部坐标 not found ⇒ exit 127 / 45s |
| 6 | `--data-source native`（不补版本） | 仅 mcp 出图（133），其余静默不变；exit 0 / 80s |
| 7 | 临时副本补显式版本种子 + native | core 121 全带版本；11 条公告；exit 1 / 84s |
| 8 | `--maven-registry file:///m2` | `unsupported protocol scheme "file"` |
| 9 | OSV API `/v1/vulns/<ID>` | Tomcat 修复 11.0.25；jackson-core 修复 2.21.7 / 3.1.7 |
| 10 | osv-scalibr `pomxml.go` / osv-scanner `filter.go` | 空版本成因与过滤判据 |

实测原始输出在系统临时目录（`$TEMP/osv-*.json|time`），未放进仓库；临时目录可随时清理。

## 6. 未做 / 未验证

- 未在 GitHub runner 上实跑（本地 Docker 与 runner 的差异主要在容器启动耗时与网络延迟；语义一致）。
- 未验证「HTTP 静态服务 `~/.m2` + native」能否让 8 个模块全部出图（这属于路 A 的可行性试验，未做）。
- 未核实实验 B 中内部坐标 `0.1.23` 的确切来源（只确认 Central 上无该 pom，故其结果不可信）。
- 未改任何 `pom.xml` / `ci.yml`；三处文档声明见 §7。§2.3 的公告未做可利用性判断，也未查是否已有修复版 Boot。

## 7. 落地记录（2026-12-14）

用户选定**路 B**。三处声明已改（**均未提交**）：

| 文件 | 改动 |
|---|---|
| `osv-scanner.toml` 头注 | 英文块与中文块各增一段「Coverage boundary / 覆盖边界」：空版本成因、传递依赖不在面内、34/2 实测读数、复审触发 |
| `CLAUDE.md:73-74` | 把「只扫直接依赖」改为「只扫写了字面版本的声明；BOM 管理的版本不解析；传递依赖不在覆盖内；绿灯不等于 classpath 无已知漏洞」 |
| `docs/ARCHITECTURE.md` §6 | CI 列表补 `dependency-scan` 一项，附同一覆盖边界 |

未改 `ci.yml`、未改任何 `pom.xml`、未引依赖。§2.3 的 11 条公告仍只是登记：不在扫描面内，
**没有**、也不应现在加进 `osv-scanner.toml` 的忽略清单（那会把「没看」伪装成「看过并接受」）。

## 8. 状态

- **未提交、未推送**；共享检出中其它会话的在途改动未触碰。
- 本文件即 P1-06 的评估交付；若采纳路 B，三处文档改动应另开提交（注意 W2 发版窗口）。
