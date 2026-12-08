# One command to a working Java host / 一条命令起 Java 宿主

> **W21.** This page is the executable answer to "start the Java host from a clean checkout". The host
> is the `KeelBase-Vue-Pro` checkout (the yudao application that embeds this runtime); the four gates
> are the ones W12 moved onto the product surface. The script lives here because the runtime and its
> preconditions are owned here. It changes no product code, does not push, and does not build the UI.
>
> **W21。** 这一页回答「从干净检出把 Java 宿主起起来」这件事，并且是可以照做的。宿主是
> `KeelBase-Vue-Pro` 检出（嵌入本运行时的 yudao 应用）；四道门是 W12 改走产品面的那四道。脚本放在本仓，
> 因为运行时与它的前置条件归本仓。它不改产品代码、不推送、不构建界面。

## 1. What you need / 前置条件

- Two checkouts side by side: `KeelBase4J` and `KeelBase-Vue-Pro`. If they are not siblings, set
  `KEELBASE_VUEPRO_DIR` to the host checkout.
- JDK 25. The machine default may be 17; the host's `scripts/jdk25.sh` resolves 25 for one command and
  leaves `JAVA_HOME` alone. Override with `KEELBASE_JDK25` when the JDK lives elsewhere.
- Docker Desktop running, with `pgvector/pgvector:pg17` and `redis:7-alpine` available (the script
  pulls them if they are not).
- `node`, `curl`, `unzip`.
- These ports free: `48191` (host), `39871` and `39872` (gates datastore). Override with `HOST_PORT`,
  `GATES_PG_PORT`, `GATES_REDIS_PORT`.

- 两个检出并排：`KeelBase4J` 与 `KeelBase-Vue-Pro`。不并排就给 `KEELBASE_VUEPRO_DIR` 指向宿主检出。
- JDK 25。机器默认可以是 17：宿主的 `scripts/jdk25.sh` 只为一条命令解析出 25，不动 `JAVA_HOME`。
  JDK 在别处时用 `KEELBASE_JDK25` 指定。
- Docker Desktop 在跑，且有 `pgvector/pgvector:pg17` 与 `redis:7-alpine`（没有时脚本会拉）。
- `node`、`curl`、`unzip`。
- 这些端口空着：`48191`（宿主）、`39871` 与 `39872`（gates 数据存储）。用 `HOST_PORT`、
  `GATES_PG_PORT`、`GATES_REDIS_PORT` 可换。

## 2. The command / 那条命令

```bash
cd KeelBase4J
bash scripts/host-up.sh --gates
```

Success is one line: `PASS host-up: /app/capabilities 200 and all four gates green`. The readings are
in `target/host-up/readings.txt`; the logs are next to it (`server.log`, `datastore.log`, one log per
gate).

成功就是一行：`PASS host-up: /app/capabilities 200 and all four gates green`。读数在
`target/host-up/readings.txt`，日志在同目录（`server.log`、`datastore.log`、每道门一份）。

## 3. What it does / 它做了什么

1. **Preflight** — Docker answers, JDK 25 resolves, the runtime-bytes check runs, the host port is
   free. The host checkout's source is read, never modified; only its ignored `target/` may be built.
2. **Datastore** — `bootstrap-gates-datastore.sh`: upstream PostgreSQL schema, every `load` line of
   `deploy/demo-ecs/seed-manifest.txt` in order, then `sql/keelbase-bpm.sql` and
   `sql/keelbase-fms.sql`. It is idempotent; an existing schema is left alone.
3. **Jar** — an existing `yudao-server/target/yudao-server.jar` is reused; `--rebuild` builds it from
   the current checkout on JDK 25 with tests skipped.
4. **Host** — `run-server.sh` on `HOST_PORT`, pointed at the gates datastore. Flyway baselines and
   applies the runtime's own migrations at startup.
5. **Health** — polls `http://127.0.0.1:48191/app/capabilities` for up to 420 s and records the wait.
6. **Four gates** — generated-module, crm-customer, bpm-oa-leave, fms-voucher, each with `HOST_URL`,
   `PG_CONTAINER`, `PG_DB`. Exit code and the `N ok / M failed` line are recorded.
7. **Readings** — repository SHAs, timings, health, gate summaries, skips.

1. **前置** —— Docker 应答、JDK 25 可解析、运行时字节核对、宿主端口空闲。宿主检出的源码只读、不改；
   只在它忽略的 `target/` 里构建。
2. **数据存储** —— `bootstrap-gates-datastore.sh`：上游 PostgreSQL schema、按顺序灌
   `deploy/demo-ecs/seed-manifest.txt` 的全部 `load` 行，再灌 `sql/keelbase-bpm.sql` 与
   `sql/keelbase-fms.sql`。它可重入；已有 schema 就跳过。
3. **jar** —— 已有 `yudao-server/target/yudao-server.jar` 就复用；`--rebuild` 才从当前检出、在 JDK 25
   上、跳过测试重建。
4. **宿主** —— 在 `HOST_PORT` 上跑 `run-server.sh`，指向 gates 数据存储。启动时 Flyway 做 baseline
   并应用运行时自己的迁移。
5. **健康** —— 轮询 `http://127.0.0.1:48191/app/capabilities`，最多 420 秒，并记下等待时长。
6. **四道门** —— 生成模块、CRM 客户、BPM OA 请假、FMS 凭证，各自带 `HOST_URL`、`PG_CONTAINER`、
   `PG_DB`。退出码与 `N ok / M failed` 行都记下。
7. **读数** —— 两仓 SHA、耗时、健康、各门汇总、跳过项。

## 4. What a green run looks like / 跑绿是什么样

On 2026-12-07 the four gates read `27 ok / 0 failed`, `48 ok / 0 failed`, `22 ok / 0 failed`,
`37 ok / 0 failed`. Treat those numbers as the expected shape, not as a permanent constant: the gate
is green when it exits `0` with `0 failed`. A run whose host answered 200 but whose jar predates the
checkout can still be green; the readings record the jar's age so no one has to guess.

2026-12-07 四道门读到 `27 ok / 0 failed`、`48 ok / 0 failed`、`22 ok / 0 failed`、`37 ok / 0 failed`。
把这些数字当作**形状**、不是永久常数：门以 `0` 退出且 `0 failed` 就是绿。宿主答 200、而 jar 早于当前
检出的运行也可能是绿的；读数会记下 jar 的年龄，不让人去猜。

## 5. Everyday commands / 日常命令

```bash
bash scripts/host-up.sh status              # health, pid, jar, gates containers
bash scripts/host-up.sh down                # stop the host this script started
bash scripts/host-up.sh down --datastore    # also remove the gates datastore containers
bash scripts/host-up.sh --rebuild --gates   # rebuild from HEAD, then start and run the gates
```

```bash
bash scripts/host-up.sh status              # 健康、pid、jar、gates 容器
bash scripts/host-up.sh down                # 只停本脚本起的宿主
bash scripts/host-up.sh down --datastore    # 连同 gates 数据存储容器一起删
bash scripts/host-up.sh --rebuild --gates   # 从 HEAD 重建，再起栈跑门
```

## 6. When it does not work / 起不来时

- **JDK.** `java -version` says 17 and nothing else happens: `scripts/jdk25.sh` could not find or
  download 25. Set `KEELBASE_JDK25` to a JDK 25 home.
- **A `-Dtest` build.** If you run Maven yourself with `-am` and `-Dtest`, add
  `-Dsurefire.failIfNoSpecifiedTests=false`. This script does not use `-Dtest`.
- **Shadowed `~/.m2` copies.** The runtime-bytes check is red. The script records
  `runtime-bytes=skipped` and starts with the host's loud skip switch; the run does **not** claim it
  ran the published runtime. Do not edit `~/.m2`; use a clean local repository if published bytes are
  required.
- **Ports.** "port 48191 is already listening": set `HOST_PORT` (and the gates ports if needed).
- **Docker.** "docker is not answering": start Docker Desktop. Missing images are pulled.
- **No 200.** Read `target/host-up/server.log`; the last lines are printed on failure as well.
- **A gate fails.** The host is left running so you can read its log; stop it with
  `bash scripts/host-up.sh down`. `up` is idempotent: running `--gates` while the host is already up
  reuses it and runs the gates.
- **A previous run was interrupted mid-load.** The host's datastore script treats more than five
  tables as "already loaded", so a partial schema left by a stopped run makes the next run skip the
  load and the gates fail on missing tables. Run `bash scripts/host-up.sh down --datastore` first, or
  reset the gates schema with the host's `bootstrap-gates-datastore.sh --reset`.

- **JDK。** `java -version` 是 17、其它什么都没发生：`scripts/jdk25.sh` 找不到也下不到 25。把
  `KEELBASE_JDK25` 指向一个 JDK 25 home。
- **带 `-Dtest` 的构建。** 你自己用 `-am` 与 `-Dtest` 跑 Maven 时，补
  `-Dsurefire.failIfNoSpecifiedTests=false`。本脚本不用 `-Dtest`。
- **`~/.m2` 遮蔽副本。** 运行时字节核对报红。脚本记下 `runtime-bytes=skipped`，用宿主那个会大声声明的
  跳过开关起栈；这次运行**不**声称跑了发布版。不要改 `~/.m2`；确需发布字节就用干净的本地仓库。
- **端口。** 「port 48191 is already listening」：换 `HOST_PORT`（必要时连 gates 端口一起换）。
- **Docker。** 「docker is not answering」：先启动 Docker Desktop。缺镜像会自动拉。
- **没有 200。** 读 `target/host-up/server.log`；失败时最后几行也会打印出来。
- **某道门失败。** 宿主会留着不杀，方便读它的日志；用 `bash scripts/host-up.sh down` 停掉。`up` 可重入：
  宿主已在跑时再带 `--gates`，会复用它并跑门。
- **上一次运行在灌库中途被中断。** 宿主的数据存储脚本把「表数 >5」当作已灌，于是被停下的那轮留下的半灌
  schema 会让下一轮跳过灌库，门因缺表失败。先跑 `bash scripts/host-up.sh down --datastore`，或用宿主的
  `bootstrap-gates-datastore.sh --reset` 重置 gates schema。

## 7. Boundary / 边界

It starts the host and runs four gates. It does not build the console UI, does not run the other
real-stack gates, does not modify either checkout, does not touch `~/.m2`, does not push, does not
change CI or versions, and does not deploy. A 200 on `/app/capabilities` proves the host is serving;
it does not prove a business screen works in a browser.

它起宿主、跑四道门。它不构建控制台界面、不跑其余真栈门、不改任一检出、不碰 `~/.m2`、不推送、不动 CI
与版本、不做部署。`/app/capabilities` 200 只证明宿主在服务，不证明某个业务页面在浏览器里可用。

## 8. Replay checklist for someone who has never run it / 没跑过的人照做清单

- [ ] The two checkouts are siblings, or `KEELBASE_VUEPRO_DIR` points at the host.
- [ ] Docker Desktop is running.
- [ ] `bash scripts/host-up.sh --gates` prints the PASS line.
- [ ] `target/host-up/readings.txt` has `health=200` and four `gate:` lines with `0 failed`.
- [ ] `bash scripts/host-up.sh down --datastore` leaves ports 48191 / 39871 / 39872 free.

- [ ] 两个检出并排，或 `KEELBASE_VUEPRO_DIR` 指向宿主。
- [ ] Docker Desktop 在跑。
- [ ] `bash scripts/host-up.sh --gates` 打出 PASS 行。
- [ ] `target/host-up/readings.txt` 有 `health=200` 与四行 `gate:`，都是 `0 failed`。
- [ ] `bash scripts/host-up.sh down --datastore` 之后，端口 48191 / 39871 / 39872 都空着。
