# P1-09 本地 install 遮蔽 Central 的提示（2026-12-15）

来源：W68 backlog P1-09；roadmap 2026-10-26「仍开」。4J main = `00a58b2`，起始工作树干净（仅三份未跟踪交接件）。

## 落点

`scripts/release-gate.sh` 头注：英文块末尾（`Output:` 行之后）一段，中文块对应位置（`输出：` 行之后）一段。

选择理由：

- 执行发布彩排的人必读、必跑的就是这个脚本；README 的「30 seconds」服务的是新读者，不是发版人。
- 脚本第 233 行自己就跑 `mvn -B -ntp -DskipTests install -pl keelbase4j-runtime -am`，`-am` 把
  `keelbase4j-core` / `keelbase4j-protocol` 一并按本树版本装进 `~/.m2` —— 遮蔽正是这个动作产生的，
  提示贴在动作旁边。
- `check-jar-contract-version.sh` 的头注只讲清单自述契约版本，读者面窄于发布门禁。

## 新文（原文无对应段落；其余头注未动）

英文段（插在 `# Output: one PASS/FAIL ...` 之后）：

```
# A local install shadows Maven Central for every coordinate it touches. The `mvn install` below
# (`-pl keelbase4j-runtime -am`) writes this tree's `keelbase4j-core`, `keelbase4j-protocol` and the
# rest into `~/.m2` under this tree's version — the very version a release is about to publish — and
# that copy wins over Central for the same group:artifact:version. A consumer can then pass on local
# bytes while a clean machine fails, or run bytes Central never received. Run release checks against
# an isolated repository (`mvn -Dmaven.repo.local="$dir" ...`), not `~/.m2`. To ask whether Central
# actually holds one coordinate, resolve it into an empty repository:
#   mvn -Dmaven.repo.local="$(mktemp -d)" dependency:get -Dartifact=cn.com.keelbase:keelbase4j-core:<version>
# which fails when only a local copy exists. Do not edit or delete `~/.m2`; isolate it.
```

中文段（插在 `# 输出：每维一行 PASS/FAIL ...` 之后）：

```
# 本地 install 会遮蔽 Maven Central。下面那条 `mvn install`（`-pl keelbase4j-runtime -am`）把本树的
# `keelbase4j-core`、`keelbase4j-protocol` 等以本树的版本装进 `~/.m2` —— 正是这次发布即将发出的那个版本 ——
# 而同一 group:artifact:version 之下，这份副本胜过 Central。于是消费者可能在本机拿本地字节判绿、在干净机器
# 上判红，或跑着 Central 从未收到的字节。发布相关的核验请用隔离的本地仓库
# （`mvn -Dmaven.repo.local="$dir" ...`），不要用 `~/.m2`。要问 Central 对某个坐标到底有没有内容，就把它
# 解析进一个空仓库：
#   mvn -Dmaven.repo.local="$(mktemp -d)" dependency:get -Dartifact=cn.com.keelbase:keelbase4j-core:<version>
# 只有本地副本时它失败。不要改动或删除 `~/.m2`，隔离它。
```

## 核对命令（本次实跑）

```bash
# 中央有这一版 ⇒ BUILD SUCCESS（2026-12-15 实跑 core:0.1.23，2:21，exit 0）
mvn -B -ntp -Dmaven.repo.local="$(mktemp -d)" \
  dependency:get -Dartifact=cn.com.keelbase:keelbase4j-core:0.1.23

# 不存在的版本（或中央没有）⇒ Could not find artifact，exit 1（实跑 0.1.99，离线，exit 1）
```

## 本地遮蔽的实证

`~/.m2/repository/cn/com/keelbase/keelbase4j-core/0.1.23/_remote.repositories` 内容为
`keelbase4j-core-0.1.23.pom>=` / `...jar>=`（空仓库 id = 本地 install 写入），而 0.1.23 是已发布版本
⇒ 该坐标当前确实被本地字节遮蔽。同目录还有 `0.1.20.shadowed` / `0.1.22.shadowed` 两份历史处理痕迹。
本次未动 `~/.m2`。

## 未改项

- 未改 `README.md`（README 未被本次要求覆盖，落点只选一处）。
- 未改脚本逻辑：`mvn install` 仍用默认 `~/.m2`（彩排需要它，见 CLAUDE.md 发布集合一节），
  提示只给核对方法与隔离建议。
- 未改 CLAUDE.md / CHANGELOG / 版本 / pin。
- 未提交、未推送。
- `bash -n scripts/release-gate.sh` 通过；双语注释闸只扫 `*.java`，本次是 shell 头注。
