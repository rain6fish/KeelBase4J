# KeelBase4J

**KeelBase AI 治理协议的 Java/Spring 载体**——让 Java 与 Spring 应用能与其他 KeelBase 实现运行在同一套治理边界内，并且用「复现同一批冻结的、语言无关的向量」来证明这一点。

<p align="center">
  <a href="https://github.com/rain6fish/KeelBase4J/actions/workflows/ci.yml"><img src="https://github.com/rain6fish/KeelBase4J/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache_2.0-blue.svg" alt="License: Apache-2.0"></a>
  <img src="https://img.shields.io/badge/Java-17-informational" alt="Java 17">
  <img src="https://img.shields.io/badge/Spring_Boot-4.1.1-informational" alt="Spring Boot 4.1.1">
</p>

**设计规则——实现冻结的契约，不翻译参照实现。**
KeelBase 协议才是唯一真源，而不是恰好最先实现它的那份 TypeScript 代码。兼容性由「复现契约里那批语言无关的向量」来证明——那是任何别的实现都该用的同一批文件。

---

**系列长文** —— 这些决定背后的长文，分「AI 执行治理」「AI 审计证据」两条线：[知乎文集](https://www.zhihu.com/people/56-10-10-68)。

<!-- BEGIN keelbase-family:zh sha256:9ea51d5f3c30ce76bd094ed6c2497f8fc108d1a297732ef948e6ca08fe06a9a9 -->
## 🧬 KeelBase 家族

<p align="center">
  <img src="https://raw.githubusercontent.com/rain6fish/KeelBase/main/docs/branding/keelbase-family-zh.svg" alt="KeelBase 家族架构图——交付工具链、宿主适配、两个互为平行的 runtime、桥接，以及它们共同消费的契约" width="880">
</p>

> KeelBase 是**一套协议、多个实现与多种宿主**——不是几个互相竞争的产品。契约是唯一真源，
> 各 runtime 与各宿主消费它，**谁也不拥有它**。在这之上是私有交付工具链，把同一套协议带进
> 客户项目。这里每个公开仓都是 **Apache-2.0**。

```text
  交付工具链 KeelBase-Delivery-Kit（KDK，私有）
             └ AI Agent 主导的研发与交付工具链——从 Business Spec 到受门禁约束的工程骨架

  宿主适配   KeelBase-Vue-Pro
             └ 在成熟企业平台上补治理层（芋道）

  runtime    KeelBase（TypeScript）  ·  KeelBase4J（Java / Spring）
             └ 同一协议的两个载体——互为平行，不是翻译关系

  桥接       KeelBase-java-starter
             └ 把存量 Java/Spring 系统接成受治理的 AI 工具

  契约       keelbase-contract
             └ 线缆 schema + 一致性向量 + 两者共用的版本线
```

| 仓 | 角色 | 技术栈 | 状态 |
|---|---|---|---|
| [`KeelBase`](https://github.com/rain6fish/KeelBase) | 参考实现 · 产品文档 · 演示 | TypeScript · NestJS · Vue · Flutter | 活跃 |
| [`KeelBase4J`](https://github.com/rain6fish/KeelBase4J) | 同一协议的 Java 载体 | Java 17 · Spring Boot | 活跃 |
| [`KeelBase-java-starter`](https://github.com/rain6fish/KeelBase-java-starter) | 把存量 Java/Spring 系统接成受治理的 AI 工具 | Maven · Gradle | v0.2.0 |
| [`KeelBase-Vue-Pro`](https://github.com/rain6fish/KeelBase-Vue-Pro) | 宿主适配——芋道平台上的治理层 | Java · Vue 3 | 活跃 |
| [`keelbase-contract`](https://github.com/rain6fish/keelbase-contract) | 协议本体——schema、向量、版本线 | JSON Schema | v1.x |
| `KeelBase-Delivery-Kit`（KDK） | AI Agent 主导的研发与交付工具链——私有仓 | Node.js · Vue 3 · Electron | v0.1（私有） |

**从哪里开始** —— 想看它跑起来：[`KeelBase`](https://github.com/rain6fish/KeelBase)（60 秒
Docker）· 想让存量 Java 系统具备 AI 能力：
[`KeelBase-java-starter`](https://github.com/rain6fish/KeelBase-java-starter) · 你已经在用芋道：
[`KeelBase-Vue-Pro`](https://github.com/rain6fish/KeelBase-Vue-Pro) · 想实现这个协议：
[`keelbase-contract`](https://github.com/rain6fish/keelbase-contract)。

**系列长文** —— 这些决定背后的长文，分「AI 执行治理」「AI 审计证据」两条线：
[知乎文集](https://www.zhihu.com/people/56-10-10-68/posts)。

每个 runtime 对着哪一版契约应答，**只在主仓维护一处**——见
[兼容矩阵](https://github.com/rain6fish/KeelBase/blob/main/README.zh-CN.md#-兼容矩阵)。此处不重复。
<!-- END keelbase-family:zh -->

## 这是什么

KeelBase（参照实现是 TypeScript，位于 `rain6fish/KeelBase`）定义了一套语言无关的 AI 治理协议：审计哈希链、委托令牌、工具风险级、确认生命周期，以及权限/授权线缆契约。

本仓是这套协议的 **Java 侧**，装着两样东西：

- **一个运行时**——一个 Spring Boot 应用，它的 AI 操作只在信任闭环内运行（身份 → 权限 → 治理 → 确认 → 审计 → 撤销）；
- **一个生成器**——业务描述 → Business Spec → 真实、可独立运行、可手改的 Spring Boot 源码。

KeelBase4J 是**载体**，不是第二个产品：它的存在，是让 Java/Spring 团队能拿到同一套治理语义，也是让「协议是语言中立的」这句话背后站得住第二个实现。

---

## 30 秒

需要 JDK 17+ 与 Maven。

```bash
mvn test
```

**测试全绿**——`mvn test` 覆盖协议库、运行时、生成器与适配器；实时状态看上方 CI 徽章，而不是写在这里的一个数字。下面每个主张都能真跑出来——七个脚本，前五个不需要模型：

```bash
bash scripts/demo-generated-app.sh    # 生成 → 构建 → 运行 → 走一遍信任闭环
bash scripts/demo-changeability.sh    # 变更 → 再生成 → 手改存活 → 新规则生效
bash scripts/demo-migration.sh        # 变更 → 加性迁移 → 存量数据跟着走
bash scripts/demo-pm-reference.sh     # PM 参考项目的完整治理闭环
bash scripts/demo-local-debug.sh      # 带 provider 的部署离线跑：无 key，同一条闭环

export DEEPSEEK_API_KEY=...           # demo 模块也可用 -Popenai 或 -Pollama 构建
bash scripts/demo-springai.sh         # 真模型接在规划器接缝上
bash scripts/demo-springai-task.sh    # 真模型驱动框架自己的多步循环
```

任一预期结果缺失，脚本即非零退出。它们没有一个是冒烟测试——每个脚本都是下面某一条主张的证据。

`demo-local-debug.sh` 启动**带 provider** 的部署、且不配 key：`keelbase.local-debug.enabled=true`
关掉所有 Spring AI chat 自动配置并接管确定性接缝，故可以在本地走确认门控与审计链。自由问答会被
**明确回「不支持」**，绝不编造内容作答。该开关默认关；关着时，那个部署依旧要求它 provider 的 key。

---

## 信任闭环

```text
请求（身份） ─► 选定工具 ─► 门控（风险级）
        │                                   │
        │            ALLOW ────────────────►├─► 执行 ─► 副作用 ─► 审计
        │            CONFIRM ──► 令牌 ──► 待确认（什么都没写）
        │                                   │        └─ 批准 ─► 执行 ─► 副作用 ─► 审计
        │            BLOCK ────────────────►└─► 拒绝（从不执行）
        ▼
   撤销 ─► 本地补偿（软删除） ─► 副作用状态 revoked
   校验 ─► 重算审计哈希链
```

每一步都是**运行时**施加的，不是提示词里描述的。有三点要明说，因为这正是它区别于「给模型套一层指令」的地方：

- **认证发生在请求入口，且只在那里。** Spring Security 回答*这是谁的请求*；KeelBase 回答*这个 AI 行为许不许发生*。那套配置里刻意没有 `hasRole`、没有 `@PreAuthorize`、没有任何 URL 到角色的规则——对同一个问题给出第二个答案，就是一个会悄悄分叉的答案。
- **委托令牌只证明一个主体，仅此而已。** 它不带角色，因为委托从不提权。运行时把验过的主体映射到本地用户与角色。此前那个从请求里读 `X-User-Id` / `X-User-Role` 的适配器已经删掉——这些头被忽略，只带它们的请求是 401。
- **规划器提议，运行时分派。** 「调什么」是一个可替换的接缝（`ToolCallPlanner`）。它的输出是工具名加参数——仅此而已。风险级、是否确认、审计与撤销，都来自工具自己的声明，由下游无条件施加。治理元数据从不发给模型。

对一行的访问是两个分开的问题：能力门（*这个动作作用在这个主体上许不许发生*）与数据范围（*哪些行*——`own`、`org`、`own_dept`、`own_dept_and_below`、`custom_dept`、`all`）。行由**类型化谓词**划定，从不拼 SQL 字符串；事实缺失时范围**收紧**而不是放宽。

设计理由与完整组件地图：[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

---

## 哪些是已验证的

下表每一条都由本仓自带的测试或脚本检查。中列是去哪儿看，末列是该主张诚实的边界。

| 主张 | 证据 | 边界 |
|---|---|---|
| 冻结协议向量被复现 | 8 个随仓向量 → `CanonicalJsonTest` · `AuditChainTest` · `DelegationTokenTest` · `RiskLevelTest` · `GovernanceBindingTest` · `ConfirmationLifecycleTest` | 快照必须与主仓一致，由 CI 的 `vector-drift` 拦 |
| 失败语义按向量处置 | `FailureSemanticsTest` | 每个结局都有复现或声明；目的地绑定为声明边界，未实现 |
| 调用方不能自称身份或权限 | `AuthenticationTest` | 身份是薄 SPI；默认适配器把主体映射到已声明的本地事实 |
| 能力决策与数据范围彼此分离 | `PermissionWireTest` · `AuthorizationMappingTest` · `ScopeFilterTest` | 规则是代码里声明的（交付档 A） |
| 没有人批准，写操作不执行 | `TrustLoopTest` | — |
| 同一条信任闭环能跑在第二个域（PM）上 | `PmReferenceLoopTest` · `demo-pm-reference.sh` | R1 自动 / R3 确认 / R4 双人审批 / R5 阻断 / 本地撤销；本参考项目尚未包含里程碑与成员 |
| 一个确认令牌恰好执行一次工具 | `ConfirmationConcurrencyTest`（先写会红的测试）· `demo-generated-app.sh` 里的八并发检查 | — |
| 审计链防篡改，且串行追加在行锁上 | `AuditChainConcurrencyTest` · `GET /audit/verify` | spike 的存储是内存库，故为进程内 |
| 生成物可独立运行 | `demo-generated-app.sh` | 生成器处理的是它所针对的 CRM 形状请求 |
| 变更携带库中已有的数据 | `demo-migration.sh` | Flyway 拥有 schema；`ddl-auto=validate` |
| 再生成会合并开发者的手改 | `demo-changeability.sh` | **行级**合并：合并的是文本，不是语义 |
| 真模型能路由，且运行时照样扣住写操作 | `demo-springai.sh`（DeepSeek 真 key） | 需要 key；是人跑的 demo，不是 CI 门禁 |
| 真模型能驱动**多个**受治理步骤，且它提议的写照样在等 | `demo-springai-task.sh`（DeepSeek 真 key） | 模型调工具、**框架自己的循环**排步骤，而每一步都过闸；人跑的，不是 CI 门禁 |
| 前端自己的模块能驱动本运行时 | `demo-golden-path.sh` | 控制台的 API 模块打真实例；浏览器界面本身属主仓 |

以上每一条都在本检出上实测——一次 `mvn test` 加几个无需 key 的 demo，每个 demo 跑的时候会把自己检查的项打出来。

### CI 徽章是绿的，意味着什么、不意味着什么

绿说的是**本检出上的构建与门禁**，不是运行时在真栈上的行为。
[`.github/workflows/ci.yml`](.github/workflows/ci.yml) 里的作业在 JDK 17 与 25 上构建并测试整棵树、复现冻结
向量、把快照与它被钉住的那个版本比对、检查注释与提交的形状、按发布集合构建、扫描已声明的依赖。唯一有作业
起外部服务的，是一个 PostgreSQL 17 容器，两个作业在用它：`postgres-dialect` 在里面应用并校验核心的迁移；
`postgres-guarded` 跑另外两个受守卫的类 —— 其中一个把运行时起在两个共享同一数据库的子 JVM 里，直接调用
释放服务。

运行时自己的测试确实会在随机端口上把它起起来、经测试客户端调用它的端点，但没有作业把它当部署来跑：没有东西
活得比测试 JVM 更久，不接真模型或真身份提供方，也不部署生成物。`postgres-guarded` 更进一步，让它在两个独立的
操作系统进程里跑，不过那里的调用是直接的、不经 HTTP。这些路径有覆盖时，靠的是上表里**人跑的** demo —— 而需要
模型 key 的 demo 是有意留在 CI 之外的。两点值得直说：绿灯从不表示某个运行时行为已在真栈上验证过；而一个作业
只量到它自己的断言点了名的那部分 —— 一个自己跳过的测试同样让构建保持绿色，所以 `postgres-dialect` 与
`postgres-guarded` 断言的是**测试跑了**，不只是构建通过。

### 怎么读 `Tests run … / Skipped …` 与「道门未验」

绿的发布门禁照样可能写着 `Skipped 9` 或 `6 道门未验`。它们既不是通过、也不是失败 —— 是这次运行**没有量**的
维度。[docs/verification-and-skipped-tests.md](docs/verification-and-skipped-tests.md) 说清每个数里装的是
什么：哪些门因缺凭据跳过、哪些因条件不满足跳过，哪些测试类在没有 PostgreSQL 或没有 `openssl` 时跳过，以及
怎么在本机把它们跑起来。

真栈腿是一份设计、不是一项主张，这里没有：一个活得比单次作业更久的 runner（或每次跑一套 compose 栈）、
一个已播种的数据库、一套起来的生成物监听端口，以及落在**观察到的运行时事实**上的判据 —— 写操作在人工批准
前被扣住、一个确认令牌恰好执行一次、审计链在经 HTTP 写入的行上通过校验、拒绝路径不写任何行。在这样的作业
存在并跑起来之前，本仓只声称「构建与门禁是绿的」，不多一个字。

---

## 这不是什么

引用上面任何内容之前，先读这一节。

1. **不是产品。** 没有 Docker 镜像、没有在线演示、也没有自带界面。KeelBase 的前端在主仓，那套前端**自己的**
   API 模块可以直接打本运行时（`scripts/demo-golden-path.sh`），但本仓没有面向浏览器的打包。
2. **不是完整的生成器。** `BusinessSpecParser` 是「它识别的那几种请求形状」上的确定性路由——CRM 形状的初始请求，以及编辑该 spec 的增量变更请求。它不会把任意自然语言变成模块，也不调用模型。
3. **不是智能体框架。** 没有 RAG、没有向量化、没有记忆、没有子智能体、没有主动式 AI。这些是 ADR-0004 里的显式非目标；要解冻其中任何一项，都得另开 ADR。
4. **不是存量系统的桥。** 这里没有 MCP 或 OpenAPI 接入。给存量系统加治理的那个 Java 侧桥在另一个仓（`rain6fish/KeelBase-java-starter`）。
5. **不替代主仓。** 本仓只**消费**协议。协议变更先在**契约仓**落地（向量 → 实现）；两仓漂移由 CI 拦下，不容忍。
6. **不是生产级的数据与身份。** 运行时用的是内存 H2，授权规则在代码里声明，没有 IdP、没有 `roles`/`permissions` 表、没有多租户。真实目录或 IdP 是同一个接缝背后的适配器——不在这里实现。
7. **定位不在这里裁定。** 这条线是否、如何成为产品，由内部决策记录裁定，不在本仓。本仓持有的是 Java 载体，以及「它复现了协议」这件事的证据。
8. **不是证据包导出方。** 运行时持有一条防篡改审计链，并对外提供 `GET /audit/verify`——它重算并校验这条链在**它自己的行**上的完整性。它**不**导出证据包或证据根：这里没有这样的端点，本线当前也**没有**计划加。在 Java 宿主部署下，证据包要从 TypeScript 治理控制台取得，**不是**从本运行时取得。随这类证据包给出的覆盖声明还必须带上另一件事（`D28 ④`）：当运行时被嵌入一个**自己持有业务写**的宿主时，那次写与它的审计行**不在同一个事务里**写，两者之间崩溃会留下一条**已执行、未审计**的写。
9. **不对自己的覆盖面保持沉默。** `GET /audit/coverage` 答出一个时间窗是从什么读来的、以及这么读**看不了**什么，形状与 TypeScript 控制台渲染的一致。每一条缺口都来自 vendored 的登记表，故在那里加一条就会出现在这里、代码一字不改。部署方在 `keelbase.coverage.*` 下声明自己的事实——独立运行时答「无宿主」，而一个**自己持有业务写**（或有自己的一条 AI 路径）的嵌入宿主会得到对应缺口。这份声明与审计链其余读面一样，是管理员与审计读者的读。
10. **不是审计链尾锚的产出方或发布方 —— 但它说得出自己的链尾在哪里，也能校验一份别人发布的记录。** 契约的 `audit-chain-anchor`（v1.22.0）随仓 vendor，而本运行时**不签名、不发布**：只有 AI 审计链是一条哈希链（操作审计是一张表、不是第二条链），故 `operationAudit` 只能永远是 `null`；本线构建所用的两个 JDK 都不带 SM2/SM3；按裁定，私钥不进处理请求的容器。它提供的是**不需要这两样**的两半 —— `ChainAnchorService` 读已入链的链尾（`rows` / `lastId` / `lastHash`），并把链与一份从别处读来的链尾对照（`ok` / `grew` / `tail-missing` / `last-row-changed` / `tail-replaced`）；`-Dkeelbase.anchor.command=payload` 打印**可签名子集**的记录（`publishedAt` 与 `sm2` 仍要在发布时按 schema 补上），供部署方签名并发布。自 2026-12-30 起，它还**离线校验**一份已发布记录：`-Dkeelbase.anchor.verify=<path>` 从记录自身的载荷重算 `rootDigest`，并用验证方自持的公钥（`-Dkeelbase.anchor.public-key=<hex>`）复核 SM2 签名 —— 绝不用记录内嵌的那把，它在签名之外、可与签名一起被换；没有信任公钥、没有 `openssl`、或没有 `sm2` 段时结论是 `not-checked`，绝不判通过。这是 CLI 步骤，不是路由，也不发布任何东西。未签名载荷不是证据：`GET /audit/coverage` 继续报 `chain-tail-deletion` 缺口，直到部署方在信任域之外发布了签名过的锚、并在 `keelbase.coverage.package-has-external-anchor` 下声明，该缺口才不再适用 —— 声明只被记录，不被核实。

---

## 模块

七个 Maven 模块，依赖**单向**，且每一条都指向 core 或 protocol：`core` → `protocol`、`runtime` → `core`、
`generator` → `protocol`、`springai` → `core`、`mcp` → `core`、`demo` → `runtime` + `springai`。没有反向的。

| 模块 | 内容 | 依赖 |
|---|---|---|
| `keelbase4j-protocol` | 冻结的协议——规范 JSON、审计哈希链、委托令牌、风险级、治理绑定、确认生命周期，以及权限/授权线缆契约 | **无**（仅 JDK） |
| `keelbase4j-core` | 可嵌入的 core——信任闭环、治理面与安全链，由一个自动配置装配，好让宿主带得走 | `protocol` |
| `keelbase4j-runtime` | 受治理的运行时——AI 操作在信任闭环内运行 | `core`、Spring Boot |
| `keelbase4j-generator` | 业务描述 → Business Spec → 可独立运行的 Spring Boot 源码 | `protocol` |
| `keelbase4j-springai` | 适配器——用 Spring AI 实现运行时的**两条** AI 接缝（`ToolCallPlanner`：一条消息一个计划；`TaskRunner`：框架自己的多步循环）；未配模型时完全惰性 | `core` |
| `keelbase4j-mcp` | 适配器——一个 MCP 服务端宣称的工具，受治理的方式与编译进来的那些**完全一致** | `core` |
| `keelbase4j-demo` | 可运行部署——运行时 + 适配器 + **一个** provider，由 Maven profile 选（默认 `deepseek`，另有 `openai`、`ollama`） | `runtime`、`springai` |

`keelbase4j-protocol` 正是**生成物所依赖**的那个 artifact，所以它保持零第三方依赖：当它与运行时共用一份 jar 时，那个库悄悄带上了 Spring Security，而继承了其自动配置的生成应用把所有端点都锁死了。适配器——模型 provider、身份 provider——属于运行时**之外**，依赖它，而不是反过来。

运行时服务十六条路由，全部挂在参照实现的 `/api/v1` 前缀下（`server.servlet.context-path`），这样一套 runtime-neutral 前端只保留一个 base URL，不需要按 runtime 分支：

| 方法 | 路径 | 用途 |
|---|---|---|
| POST | `/ai/chat` | 规划器 → 受治理的工具调用 |
| POST | `/ai/chat/stream` · `/admin/ai/chat/stream` | 同一回合的 SSE 形态；`/admin` 那条要求管理角色 |
| POST | `/ai/task` | 同一句话，当作**框架可以走若干受治理步骤**去完成的任务；没部署编排适配器时答 `available: false` |
| POST | `/ai/confirmations/{token}` | `approve`（执行）或 `decline`（什么都不写） |
| GET | `/ai/tool-effects` | 已记录的副作用 |
| DELETE | `/ai/tool-effects/{id}` | 撤销 → 本地补偿（软删除） |
| POST | `/ai/tool-effects/claims/{id}/release` | 把滞留的写占位关闭为未知，并在链上留下一行 `claim_release`；键仍被占住 —— **管理员或任何在 `ToolEffect` 上持有 `update` 者**，且只限其行范围内的占位 |
| GET | `/audit/verify` | 重算并校验审计哈希链 |
| GET | `/auth/me` | 调用方是谁——按本部署所知道的 |
| GET | `/auth/me/permissions` | 调用方的能力清单，按冻结契约形状返回 |
| GET | `/auth/oauth/providers` | 本部署提供哪些联邦登录——没有，这就是答案 |
| POST | `/auth/login-stats` | 登录页的访问上报，故意答 `ok:false`：没有落点可记 |
| GET | `/customers` | 按调用方的数据范围收窄 |
| GET | `/app/capabilities` · `/app/provenance` | 这个部署对自己声明了什么 |
| GET | `/keelbase/status` | 四维接入健康度——已注册工具、生效的 R3/R4 门控、审计行、委托——**管理员或只读审计读者**（`IntegrationStatus` 上的 `read`）；测不到的维度报 `unknown` / `not_applicable`，而不是绿色 |

逐组件细节：[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

---

## 生成器

```text
业务描述
   → BusinessSpecParser → BusinessSpec        （实体、字段、归属规则、AI 工具及其风险）
   → JavaGenerator      → Spring Boot 工程     （真实 .java 源码 + pom.xml + README）
```

产物是**普通、可手改的源码**——一个能自己构建的 Maven 工程，自带治理接线，只依赖冻结协议那个**库**，从不依赖 KeelBase4J 的运行时服务。生成的应用自带身份接缝、契约派生的授权（`GET /auth/me/permissions`，与运行时同路径同形状）、Flyway 拥有的 schema 和确认存储——所以它做出的治理决策就是协议定义的决策，而且全程不需要本仓在场。

再生成是相对「上一次生成的内容」（`.keelbase/baseline/`）做**三方合并**，所以手改写在文件任何位置都能存活；生成器从未产出过的文件原样保留并上报，真正的冲突也是上报而不是猜着解决。

```bash
bash scripts/demo-generated-app.sh    # 在产物上：生成 → 构建 → 运行 → 信任闭环
bash scripts/demo-migration.sh        # 变更携带存量行
bash scripts/demo-changeability.sh    # 手改在变更后存活
```

本节主张的边界见[「这不是什么」](#这不是什么)第 2、3 条。

---

## 可移植性：第二载体

本仓是「一个 KeelBase 实现可以用另一种语言写出来、并且仍是**同一个**协议、而不是长得像的协议」的第一份证明：

- **8 个冻结向量**随仓放在 `conformance/vectors/`，被逐条断言复现——规范 JSON（字节级忠实于 `JSON.stringify` 的键排序语义，含 UTF-16 键序与 JavaScript 数字格式）、审计哈希链、委托令牌、风险级、治理绑定、确认生命周期与失败语义。
- **线缆契约是复现的，不是重新发明的。** `permission-decision`、`permission-capability-list`、`org-membership-scope`、`authorization` 都承载在 `cn.com.keelbase.protocol` 里，并按冻结形状对外提供。
- **向量是只读快照。** CI 的 `vector-drift` 作业在每次推送时把它们与**它们刷新的来源**比对，所以快照无法悄悄漂移。这里从不手改它们；契约仓才是它们内容的所有者。

---

## 协议真源

权威协议住在它自己的仓——[`rain6fish/keelbase-contract`](https://github.com/rain6fish/keelbase-contract)：
语言中立的向量、线缆对象 schema，以及两者共用的那一条版本线。两个 runtime 都消费它，**谁也不拥有它**。

- 契约仓——决定一致性判定的向量与 schema；
- 主仓的 `docs/protocols/ai-governance-protocol.md`——协议的散文表述（§2 链 · §3 令牌 · §4 风险级）；
- §5.1——一个实现如何对着这些向量自证。

`conformance/vectors/` 下是快照；刷新方式见 [conformance/vectors/README.md](conformance/vectors/README.md)。

## 仓库

家族各仓（角色 · 技术栈 · 状态）见本文开头的 **「KeelBase 家族」** 段。

## 兼容矩阵

版本线本身**只在主仓维护一处**——见其
[兼容矩阵](https://github.com/rain6fish/KeelBase/blob/main/README.zh-CN.md#-兼容矩阵)。以下讲的是
一致性快照，不是版本线。

`conformance/vectors/` 下的快照有**两个来源**，CI 两个都查：**协议那一半**直接来自契约仓——是**本仓应答的
那一版**，而不是经由某个消费方仓转发——**场景包**来自主仓，它们本就住在那里。所以那个曾让它成为
**「副本的副本」**的链条，在协议这一半上**已经不存在**：漂移门拿快照对契约本身比，于是主仓落后于契约
这件事也没法再藏在这里。

该快照的闭合动作词表里有一个词在本仓**没有生产者**：`claim_settle` 被接纳为词，但本运行时从不写它。
这条边界与「什么情况下会改变」写在 `README.md` 的 **「契约覆盖」** 一节。

## 文档

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)——子系统、组件版本、信任闭环，以及授权/身份层的决策
- [CLAUDE.md](CLAUDE.md)——本仓据以建立的红线（依赖方向、协议为唯一真源、生成物必须是真实源码）
- [conformance/vectors/README.md](conformance/vectors/README.md)——随仓快照

## 许可

Apache-2.0。
