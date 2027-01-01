#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# KeelBase4J Release Gate — one command that proves the things this repository claims about itself.
#
# The claims are the hard rules in CLAUDE.md, plus what a release has to build:
#   1. the frozen contract's vectors are still reproduced by *this* implementation (mvn verify);
#   2. the vendored snapshot still matches the two sources it is refreshed from — the contract at the
#      version this repository answers for, and the main repository's scenario packs;
#   3. the generated application is real, independent, runnable source: generate → build → run → walk the
#      trust loop against it, and the same again for a change and for a migration — and, behind
#      `PG_ENV=1`, that the same artifact runs on PostgreSQL instead of the file-backed H2 it ships with;
#   4. every javadoc block reads English and then Chinese;
#   5. the publish set still builds the way a release builds it — sources and javadoc included, and every
#      jar's manifest names the contract pin the build was given — and is still exactly four modules;
#   6. the provider-bearing deployment still walks the governance chain with no model key when local
#      debug is on — and cannot start without the switch (the reverse proof);
#   7. the release workflow's keyserver step still fails in minutes rather than hanging — its self-test
#      drives a deliberately hanging gpg, and `release.yml` is checked to still call it (a raw
#      `gpg --send-keys` there would pass the self-test while the pipeline went back to being unbounded).
#   8. the typed object key is checked by two gates that stay together: the source-level checker's
#      self-test (`check-host-object-key.mjs`, five drifts) and the written definition
#      (`conformance/typed-object-key.json`) both run by default; their host-writer/console comparisons
#      sit behind `HOST_ENV=1` because they need the host checkout.
#   9. the JDK build-number gate's own parser still tells a three-part version (`25.0.5+8`) from a
#      four-part one (`17.0.20.1+1`) — the shape it used to mis-split. The live reading stays in CI:
#      a machine whose JDK is below the line would otherwise turn this gate red for its environment.
#  10. the closing summary states how much of the run was **not** verified. Every dimension left
#      unexecuted is counted and named with the kind of reason — a missing credential (no model key) is
#      counted apart from a condition the machine does not meet (no Docker, no sibling checkout) — and
#      the conformance transcript's surefire totals are read back with their skipped count and the
#      classes that skipped. A skipped test is not a verified one.
#  11. every recursive delete under `scripts/` names a variable and is registered with a reason — the
#      assertion that stands in for the nightly guard on this gate's sub-scripts. The guard follows
#      `bash x.sh` shapes only, so it never reads those bodies while the gate runs; this is what keeps a
#      new deletion from becoming invisible there.
#
# Five things are deliberately out of the default run, each for a reason rather than for time:
#   * `demo-golden-path.sh` needs the main repository's Web-Admin-Vue checkout. A gate that depends on a
#     neighbouring repository's working tree would fail on a machine that legitimately does not have one,
#     and a gate that fails for a reason unrelated to this repository is a gate people learn to ignore.
#   * the adapter demos (`demo-springai*.sh`) need a model key. They sit behind `LLM_ENV=1`, the way the
#     main repository's gate treats its own LLM dimension — annotated when off, executed when on.
#   * the PostgreSQL demo (`demo-generated-app-pg.sh`) needs Docker and a spare port to stand a
#     `postgres:17` up. It sits behind `PG_ENV=1` for the same reason the adapter demos sit behind
#     `LLM_ENV`: a gate that fails because a machine has no Docker is a gate people learn to ignore.
#   * `demo-pm-reference.sh` is a reference-project demonstration, not a capability assertion; it stays
#     manual by decision, so the gate does not grow a dimension that only re-shows a sample app.
#   * the cross-repository object-key comparisons (`check-object-key-contract.mjs` and
#     `check-host-object-key.mjs`) need the KeelBase-Vue-Pro checkout. Both self-tests and the definition
#     check stay in the default run; the comparisons sit behind `HOST_ENV=1` for the same reason as the
#     Web-Admin-Vue demo above.
#
# The contract pin is *read* from `.github/workflows/ci.yml` rather than written here a third time: a
# hand-copied version rots the moment the workflows move, and this repository has already paid for that
# lesson once. `release.yml` is read too, and a disagreement between the two is a failure.
#
#   bash scripts/release-gate.sh            # deterministic gate (CI-able)
#   bash scripts/release-gate.sh --self-test # only the closing summary's accounting (no Maven, seconds)
#   LLM_ENV=1 bash scripts/release-gate.sh  # + the adapter demos (needs a model key)
#   HOST_ENV=1 bash scripts/release-gate.sh # + the cross-repository object-key check (needs the host checkout)
#
# Invoked through `bash` for the reason the demo scripts are: the executable bit cannot be committed
# from this repository's development platform, so the index carries mode 100644.
#
# Output: one PASS/FAIL per dimension, then a summary that also counts what was skipped and why (and
# the surefire tests skipped); exit 0 only when nothing failed.
#
# A local install shadows Maven Central for every coordinate it touches. The `mvn install` below
# (`-pl keelbase4j-runtime -am`) writes this tree's `keelbase4j-core`, `keelbase4j-protocol` and the
# rest into `~/.m2` under this tree's version — the very version a release is about to publish — and
# that copy wins over Central for the same group:artifact:version. A consumer can then pass on local
# bytes while a clean machine fails, or run bytes Central never received. Run release checks against
# an isolated repository (`mvn -Dmaven.repo.local="$dir" ...`), not `~/.m2`. To ask whether Central
# actually holds one coordinate, resolve it into an empty repository:
#   mvn -Dmaven.repo.local="$(mktemp -d)" dependency:get -Dartifact=cn.com.keelbase:keelbase4j-core:<version>
# which fails when only a local copy exists. Do not edit or delete `~/.m2`; isolate it.
#
# —— 中文 ——
#
# KeelBase4J 的发布门禁：一条命令证明本仓对自己声称的每件事仍然成立。
#
# 被证明的是 CLAUDE.md 里那几条硬规则，外加一次发布必须构建得出来的东西：
#   1. 冻结契约的向量仍被**本实现**复现（`mvn verify`）；
#   2. vendored 快照仍与它的两个来源一致 —— 本仓背书那个版本的契约，以及主仓的场景包；
#   3. 生成物是真实、可独立运行的源码：生成 → 构建 → 独立运行 → 对它走信任闭环，变更与迁移各再来一遍 ——
#      以及（在 `PG_ENV=1` 之后）**同一个产物起在 PostgreSQL** 上，而不是它自带的文件版 H2；
#   4. 每个 javadoc 块英文在前、中文在后；
#   5. 发布集合仍按发布的方式构建得出来（含 sources 与 javadoc，且每个 jar 的清单自述传入的契约 pin），
#      且仍恰为四个模块；
#   6. 带 provider 的部署在打开本地调试、且**没有模型 key** 时仍走完整条治理链 —— 去掉开关则起不来（反向证明）；
#   7. 发布工作流上传公钥那一步仍在几分钟内失败、而不是挂死 —— 它的自检驱动一个故意挂起的 gpg，并核对
#      `release.yml` 仍调用它（那里改回裸 `gpg --send-keys`，自检照样绿，而流水线重新变得无界）。
#   8. 带类型对象键由**两道闸**同时守着：源码级检查器的自检（`check-host-object-key.mjs`，五种漂移）与
#      写下来的单一定义（`conformance/typed-object-key.json`）都默认跑；与宿主写入方/控制台的比对放在
#      `HOST_ENV=1` 之后，因为它们需要宿主检出。
#   9. JDK 构建号闸自己的解析器仍分得清三段版本（`25.0.5+8`）与四段版本（`17.0.20.1+1`）—— 它此前
#      拆错过的那种形状。**实读**留在 CI：否则一台 JDK 低于修复线的机器会让这道门禁因**环境**变红。
#  10. 收尾汇总写明这次有多少**没验**。每一道没执行的维度都被计数并按原因类别点名 —— 缺凭据（无模型 key）
#      与机器不满足条件（无 Docker、无兄弟检出）分开计 —— 并从 Conformance 的输出里读回 surefire 的
#      skipped 数与被跳过的测试类。被跳过的测试不算验过。
#  11. `scripts/` 下每一处递归删除都指向变量、并在登记表里写明理由 —— 这是夜间守卫在这道门禁子脚本上的
#      替身断言：守卫只跟 `bash x.sh` 形状，门禁跑起来时从不读那些子脚本的正文，靠这条断言让新加的删除
#      不至于在那里变成隐形的。
#
# 有五件事**有意**不在默认跑，理由各有其理、不是省时间：
#   * `demo-golden-path.sh` 需要主仓的 Web-Admin-Vue 检出。门禁若依赖相邻仓库的工作树，就会在本就没有它
#     的机器上失败 —— 而一个因与本仓无关的原因变红的门禁，是会被人们学会忽略的那种门禁。
#   * 适配器 demo（`demo-springai*.sh`）需要模型 key。它们放在 `LLM_ENV=1` 之后，与主仓门禁对待自己那条
#     LLM 维度同款：关时标注、开时执行。
#   * PostgreSQL demo（`demo-generated-app-pg.sh`）需要 Docker 与一个空端口，好起一个 `postgres:17`。它放在
#     `PG_ENV=1` 之后，理由与适配器 demo 放在 `LLM_ENV` 之后相同：一个因为机器上没有 Docker 就变红的门禁，
#     是会被人们学会忽略的那种门禁。
#   * `demo-pm-reference.sh` 是参考项目演示，不是能力断言；按决定保持手动，门禁不再长出一条只重复展示样例应用的维度。
#   * 跨仓对象键比对（`check-object-key-contract.mjs` 与 `check-host-object-key.mjs`）需要 KeelBase-Vue-Pro
#     检出。两道闸的自检与定义检查都留在默认跑里；跨仓比对放在 `HOST_ENV=1` 之后，理由与上面那条
#     Web-Admin-Vue demo 相同。
#
# 契约的 pin 是**读**自 `.github/workflows/ci.yml`，不在这里写第三份：手抄的版本会在工作流变动的那一刻烂掉，
# 而本仓已经为这条教训付过一次账。`release.yml` 也读，两者不一致即判失败。
#
#   bash scripts/release-gate.sh            # 确定性门禁（可进 CI）
#   bash scripts/release-gate.sh --self-test # 只跑收尾汇总的计账（不起 Maven，几秒）
#   LLM_ENV=1 bash scripts/release-gate.sh  # + 适配器 demo（需模型 key）
#
# 用 `bash` 调用，理由与那些 demo 脚本相同：本仓的开发平台上可执行位提交不进去，索引里是 100644。
#
# 输出：每维一行 PASS/FAIL，末尾汇总同时给出跳过了多少、为什么跳过（以及 surefire 跳过的测试）；
# 只有全不失败才退 0。
#
# 本地 install 会遮蔽 Maven Central。下面那条 `mvn install`（`-pl keelbase4j-runtime -am`）把本树的
# `keelbase4j-core`、`keelbase4j-protocol` 等以本树的版本装进 `~/.m2` —— 正是这次发布即将发出的那个版本 ——
# 而同一 group:artifact:version 之下，这份副本胜过 Central。于是消费者可能在本机拿本地字节判绿、在干净机器
# 上判红，或跑着 Central 从未收到的字节。发布相关的核验请用隔离的本地仓库
# （`mvn -Dmaven.repo.local="$dir" ...`），不要用 `~/.m2`。要问 Central 对某个坐标到底有没有内容，就把它
# 解析进一个空仓库：
#   mvn -Dmaven.repo.local="$(mktemp -d)" dependency:get -Dartifact=cn.com.keelbase:keelbase4j-core:<version>
# 只有本地副本时它失败。不要改动或删除 `~/.m2`，隔离它。

set -euo pipefail
cd "$(dirname "$0")/.."
ROOT="$PWD"

SELFTEST=0
if [ "${1:-}" = "--self-test" ]; then SELFTEST=1; fi

PASS=0; FAIL=0
SKIP=0; SKIP_CRED=0; SKIP_COND=0
SKIP_NOTES=()
TEST_TOTAL=""; TEST_SKIPPED=""; TEST_SKIP_NOTES=()
gate() { # name ok detail
  local name="$1"; local ok="$2"; local detail="${3:-}"
  if [ "$ok" = "pass" ]; then echo "  ✓ $name  PASS"; PASS=$((PASS+1));
  else echo "  ✗ $name  FAIL${detail:+ — $detail}"; FAIL=$((FAIL+1)); fi
}

# A gate that did not run is not a gate that passed. Every dimension left unexecuted goes through here
# with the *kind* of reason — a missing credential is different from a condition the machine does not
# meet — so the closing summary can answer "how much of this run was not verified, and why".
# 没跑的门禁不等于通过的门禁。每一道没执行的维度都从这里过，并带上**原因类别** —— 缺凭据与机器不满足
# 条件是两回事 —— 于是收尾汇总能回答「这次有多少没验、为什么」。
skip() { # name kind(credential|condition) detail
  local name="$1" kind="$2" detail="${3:-}" label
  case "$kind" in
    credential) label='凭据缺失'; SKIP_CRED=$((SKIP_CRED+1)) ;;
    condition)  label='条件不满足'; SKIP_COND=$((SKIP_COND+1)) ;;
    *) echo "release-gate: skip(): 未知的跳过类别 '$kind'（只认 credential / condition）" >&2; exit 2 ;;
  esac
  SKIP=$((SKIP+1))
  SKIP_NOTES+=("[$label] $name — $detail")
  echo "  ↷ $name  SKIP（$label：$detail）"
}

# Surefire says how many tests ran and how many it skipped, per class and per module. Both numbers are
# read out of the transcript the conformance gate already captured: a skipped test is not a verified
# one, and the class name is what makes the count auditable instead of a number one has to trust.
# Surefire 按类与按模块报「跑了多少、跳过多少」。两个数都从 Conformance 那道门已捕获的输出里读：被跳过的
# 测试不算验过，而类名让这个数可审计，而不只是一个要你信的数目。
note_tests() { # mvn-transcript
  local out="$1" line found=0 total=0 skipped=0 cls n
  TEST_TOTAL=""; TEST_SKIPPED=""; TEST_SKIP_NOTES=()
  while IFS= read -r line; do
    line="${line%$'\r'}"
    if [[ "$line" =~ ^\[(INFO|WARNING|ERROR)\][[:space:]]Tests\ run:\ ([0-9]+),\ Failures:\ [0-9]+,\ Errors:\ [0-9]+,\ Skipped:\ ([0-9]+)$ ]]; then
      found=1
      total=$((total + BASH_REMATCH[2])); skipped=$((skipped + BASH_REMATCH[3]))
    elif [[ "$line" =~ ^\[(INFO|WARNING|ERROR)\][[:space:]]Tests\ run:\ ([0-9]+),\ Failures:\ [0-9]+,\ Errors:\ [0-9]+,\ Skipped:\ ([0-9]+),\ Time\ elapsed:.*--\ in\ (.+)$ ]]; then
      n="${BASH_REMATCH[3]}"; cls="${BASH_REMATCH[4]}"
      if [ "$n" -gt 0 ]; then TEST_SKIP_NOTES+=("$cls — $n 条 skipped"); fi
    fi
  done <<< "$out"
  if [ "$found" = 1 ]; then TEST_TOTAL="$total"; TEST_SKIPPED="$skipped"; fi
  return 0
}

render_summary() {
  local verdict note
  if [ "$FAIL" -eq 0 ]; then verdict=PASS; else verdict=FAIL; fi
  echo ""
  echo "═══ Release Gate: $verdict（${PASS} pass / ${FAIL} fail / ${SKIP} 道门未验）═══"
  if [ "$SKIP" -gt 0 ]; then
    echo "未验 $SKIP 道门 —— 凭据缺失 $SKIP_CRED · 条件不满足 $SKIP_COND："
    for note in ${SKIP_NOTES[@]+"${SKIP_NOTES[@]}"}; do echo "  ↷ $note"; done
  else
    echo "未验 0 道门 —— 本次跑到的每一道都给出了结论。"
  fi
  if [ -n "$TEST_TOTAL" ]; then
    echo "测试：Tests run $TEST_TOTAL / Skipped $TEST_SKIPPED —— 跳过 ≠ 验过。"
    for note in ${TEST_SKIP_NOTES[@]+"${TEST_SKIP_NOTES[@]}"}; do echo "  ↷ [测试跳过] $note"; done
  else
    echo "测试：未采集到 surefire 汇总（mvn verify 没跑到测试）—— 测试这一项本次未验。"
  fi
}

# A demo's verdict is its own summary line, not its exit status alone: a script that dies mid-run also
# exits non-zero, and calling that a failed assertion sends the reader after the wrong thing.
# 一个 demo 的判据是它**自己的汇总行**，不只是退出码：中途崩掉的脚本同样退非零，把那读成「断言失败」会
# 把读者引向错误的方向。
run_demo() { # name script
  local name="$1" script="$2" out attempt
  for attempt in 1 2; do
    # Through `bash`, not by path: this repository is developed on Windows, where `core.filemode` is
    # false, so the executable bit cannot be committed — `scripts/demo-*.sh` are mode 100644 in the
    # index, and a fresh Linux checkout would answer `./scripts/demo-*.sh` with "Permission denied".
    # 走 `bash` 而不按路径：本仓在 Windows 上开发，`core.filemode` 为 false ⇒ 可执行位提交不进去
    # （`scripts/demo-*.sh` 在索引里是 100644），新检出的 Linux 上 `./scripts/demo-*.sh` 会被拒。
    out=$(bash "$script" 2>&1) || true
    if grep -qE '^PASS' <<<"$out"; then gate "$name" pass; return; fi
    if grep -qE '^FAIL' <<<"$out"; then
      gate "$name" fail "$script"
      echo "── 明细 — $script 输出尾部 ──"; printf '%s\n' "$out" | tail -n 40; echo "── /明细 ──"
      return
    fi
    if [ "$attempt" = 1 ]; then echo "  ⚠ $name 未产出汇总行（脚本未跑完，非断言失败）——重试 1/1"; fi
  done
  gate "$name" fail "$script（两次都没跑到汇总行——是中断，不是断言失败）"
  echo "── 明细 — $script 输出尾部 ──"; printf '%s\n' "$out" | tail -n 40; echo "── /明细 ──"
}

# The pin the consumer answers for, read out of a workflow rather than restated here.
# 本消费者背书的那条 pin —— 从工作流里读出来，而不是在这里再述一遍。
pin_of() { # workflow-file
  awk '/repository: rain6fish\/keelbase-contract/ { f = 1 } f && /^[[:space:]]*ref:/ { sub(/^[[:space:]]*ref:[[:space:]]*/, ""); print; exit }' "$1"
}

# The summary is the part an operator quotes when reporting a release, so its accounting is tested the
# way every other claim in this repository is: through its caller, on fixed inputs, failing before it
# passes. `--self-test` runs that accounting alone — it starts no Maven build and touches no sibling
# checkout — so the shape of the summary can be checked in seconds.
# 汇总正是操作者在发布报告里引用的那部分，故它的计账与仓里其它声称一样要测：经调用方、用固定输入、
# 先红后绿。`--self-test` 只跑这层计账 —— 不起任何 Maven 构建、不碰兄弟检出 —— 几秒内就能核出汇总形状。
self_test() {
  local out fails=0 checks=0
  check() { # what ok
    checks=$((checks+1))
    if [ "$2" = "1" ]; then echo "  ✓ $1"
    else echo "  ✗ $1"; fails=$((fails+1)); fi
  }
  contains() { case "$1" in *"$2"*) echo 1 ;; *) echo 0 ;; esac; }

  # 1) Gate-level skips: two categories, counted apart, each skip named in the summary.
  PASS=0; FAIL=0; SKIP=0; SKIP_CRED=0; SKIP_COND=0; SKIP_NOTES=()
  TEST_TOTAL=""; TEST_SKIPPED=""; TEST_SKIP_NOTES=()
  gate "自检·通过" pass >/dev/null
  gate "自检·失败" fail "有意失败" >/dev/null
  skip "自检·凭据" credential "无模型 key（自检）" >/dev/null
  skip "自检·条件" condition "无 Docker（自检）" >/dev/null
  out=$(render_summary)
  check "汇总行同时带 pass / fail / 道门未验 三个数" "$(contains "$out" "1 pass / 1 fail / 2 道门未验")"
  check "未验按凭据缺失 / 条件不满足分列" "$(contains "$out" "凭据缺失 1 · 条件不满足 1")"
  check "凭据类跳过被点名" "$(contains "$out" "[凭据缺失] 自检·凭据")"
  check "条件类跳过被点名" "$(contains "$out" "[条件不满足] 自检·条件")"

  # 2) Surefire transcript: totals come from the per-module line, names from the per-class lines.
  note_tests '[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 2, Time elapsed: 0.5 s -- in com.example.SkippyTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 2'
  check "surefire 合计读作 5 条、其中跳过 2 条" \
    "$([ "$TEST_TOTAL" = "5" ] && [ "$TEST_SKIPPED" = "2" ] && echo 1 || echo 0)"
  check "被跳过的测试类被点名" "$(contains "$(printf '%s\n' "${TEST_SKIP_NOTES[@]}")" "com.example.SkippyTest")"

  # 3) Zero skips is stated, not implied by silence.
  PASS=0; FAIL=0; SKIP=0; SKIP_CRED=0; SKIP_COND=0; SKIP_NOTES=()
  TEST_TOTAL=10; TEST_SKIPPED=0; TEST_SKIP_NOTES=()
  gate "自检·通过" pass >/dev/null
  out=$(render_summary)
  check "零道门跳过时明说 0" "$(contains "$out" "0 道门未验")"
  check "零测试跳过时明说 Skipped 0" "$(contains "$out" "Skipped 0")"

  # 4) An unknown category is refused; a typo must not silently become one of the two counts.
  if ( skip "自检·坏类别" mystery "x" ) >/dev/null 2>&1; then check "未知跳过类别被拒" 0
  else check "未知跳过类别被拒" 1; fi

  if [ "$fails" -eq 0 ]; then echo "self-test: PASS（$checks 项）"; return 0; fi
  echo "self-test: FAIL（$fails / $checks 项不成立）"; return 1
}

if [ "$SELFTEST" = 1 ]; then self_test; exit $?; fi

echo "═══ KeelBase4J Release Gate ═══"
echo "模式：$([ "${LLM_ENV:-}" = "1" ] && echo 'LLM 全量（需模型 key）' || echo '确定性（可 CI）')"
echo ""

# ── Conformance：本实现仍复现冻结契约的向量 ────────────────────────────────────
echo "→ [Conformance] 冻结契约的向量仍被本实现复现（mvn verify）"
CONF_OUT=$(mvn -B -ntp verify 2>&1) || true
if grep -q "BUILD SUCCESS" <<<"$CONF_OUT"; then
  gate "Conformance(契约向量 + 生成器 + 运行时 + 适配器)" pass
else
  gate "Conformance(契约向量 + 生成器 + 运行时 + 适配器)" fail "mvn verify"
  echo "── 明细 — mvn verify 输出尾部 ──"; printf '%s\n' "$CONF_OUT" | tail -n 40; echo "── /明细 ──"
fi
note_tests "$CONF_OUT"

# ── Drift：vendored 快照仍等于它的两个来源 ─────────────────────────────────────
echo "→ [Drift] vendored 快照 == 契约@pin + 主仓场景包"
PIN_CI=$(pin_of .github/workflows/ci.yml)
PIN_REL=$(pin_of .github/workflows/release.yml)
# Resolve the siblings from the main checkout, not from the worktree: a worktree lives under
# `<main>/.claude/worktrees/<name>`, so `$ROOT/..` is not the family root there and the drift gate
# fails on a path that has nothing to do with the snapshot.
# 从主检出、而不是工作树解析兄弟目录：工作树在 `<main>/.claude/worktrees/<name>` 下，`$ROOT/..` 不是
# 家族根，漂移门禁会因一个与快照无关的路径变红。
GIT_COMMON=$(git rev-parse --path-format=absolute --git-common-dir 2>/dev/null || true)
if [ -n "$GIT_COMMON" ]; then
  FAMILY_ROOT=$(dirname "$(dirname "$GIT_COMMON")")
else
  FAMILY_ROOT=$(dirname "$ROOT")
fi
CONTRACT_DIR="${CONTRACT_DIR:-$FAMILY_ROOT/keelbase-contract}"
MAIN_REPO_DIR="${MAIN_REPO_DIR:-$FAMILY_ROOT/KeelBase}"
if [ -z "$PIN_CI" ]; then
  gate "Drift(快照与来源一致)" fail "读不出 ci.yml 里的契约 pin"
elif [ "$PIN_CI" != "$PIN_REL" ]; then
  gate "Drift(快照与来源一致)" fail "两处 pin 不一致：ci.yml=$PIN_CI，release.yml=$PIN_REL"
elif [ ! -d "$CONTRACT_DIR" ]; then
  gate "Drift(快照与来源一致)" fail "找不到契约克隆 $CONTRACT_DIR —— 设 CONTRACT_DIR 指过去"
elif [ ! -d "$MAIN_REPO_DIR/Server-NestJS/specs/scenarios" ]; then
  gate "Drift(快照与来源一致)" fail "找不到主仓场景包 $MAIN_REPO_DIR —— 设 MAIN_REPO_DIR 指过去"
else
  # The pin, not the clone's checkout: a working clone will usually sit on a newer contract version, and
  # checking against that reports this repository's snapshot as drifted when nothing here moved.
  # 核的是 **pin**，不是那个克隆当前检出：开发中的克隆通常停在更新的契约版本上，拿它去核会把本仓的快照
  # 报成漂移，而本仓什么都没动。
  # The snapshot is deliberately left behind. A deletion in this body — an EXIT trap included — makes
  # the whole gate unrunnable during working hours, where the nightly guard denies `rm -r` inside a
  # script it reads. The scratch directory carries a fixed prefix so one sweep outside 05:00–19:00
  # removes every one of them.
  # 这里有意不删。正文里任何一处删除（含 EXIT trap）都会让整份门禁在工作时段跑不起来 —— 守卫会读
  # 脚本正文并拦下 `rm -r`。临时目录带固定前缀，工作时段之外一次清扫即可全部清掉。
  PIN_TMP=$(mktemp -d "${TMPDIR:-/tmp}/keelbase4j-gate-pin.XXXXXX")
  if git -C "$CONTRACT_DIR" archive "$PIN_CI" 2>/dev/null | tar -x -C "$PIN_TMP" 2>/dev/null; then
    DRIFT_OUT=$(scripts/sync-vectors.sh --check --contract "$PIN_TMP" --main "$MAIN_REPO_DIR" 2>&1) || true
    if grep -q "vendored snapshot matches its sources" <<<"$DRIFT_OUT"; then
      gate "Drift(快照与来源一致 @ $PIN_CI)" pass
    else
      gate "Drift(快照与来源一致 @ $PIN_CI)" fail "sync-vectors.sh --check 报漂移"
      echo "── 明细 — sync-vectors 输出尾部 ──"; printf '%s\n' "$DRIFT_OUT" | tail -n 40; echo "── /明细 ──"
    fi
  else
    gate "Drift(快照与来源一致 @ $PIN_CI)" fail "契约克隆里取不到 $PIN_CI（先 git fetch --tags）"
  fi
fi

# ── Comments：注释的双语形状 ──────────────────────────────────────────────────
echo "→ [Comments] 注释块英文在前、中文在后（javadoc / /* */ / //）"
# 自检先跑：它说的正是「本机的分类对不对」。门禁依赖逐字节比较，解释器行为不同的机器应当**以自身失败**，
# 而不是报一个干净的零。
if bash scripts/check-bilingual-comments.sh --self-test >/dev/null 2>&1; then
  gate "Comments(解释器自检)" pass
else
  gate "Comments(解释器自检)" fail "check-bilingual-comments --self-test"
fi
if COMMENTS_OUT=$(bash scripts/check-bilingual-comments.sh --strict 2>&1); then
  gate "Comments(双语形状)" pass
else
  gate "Comments(双语形状)" fail "check-bilingual-comments --strict"
  echo "── 明细 — 注释门禁输出尾部 ──"; printf '%s\n' "$COMMENTS_OUT" | tail -n 40; echo "── /明细 ──"
fi

# ── Deletions：scripts/ 的递归删除都指向变量、且已登记 ───────────────────────────
echo "→ [Deletions] scripts/ 的递归删除都指向变量，且登记了理由"
# The nightly guard checks a script's body before it runs during working hours, but it reaches this gate's
# sub-scripts only through `bash x.sh` shapes — `if bash …`, `X=$(bash …)`, a bare `scripts/x.sh` and
# `out=$(bash "$script")` are none of them, so the whole subtree runs unscanned. The invariant that
# replaces that scan is asserted here, statically: every recursive delete names a variable, and every
# (file, target) pair is registered with a reason in `scripts/check-gate-deletions.mjs`.
# 夜间守卫在工作时段先看脚本正文再放行，但它只能经 `bash x.sh` 这类形状到达本门禁的子脚本 ——
# `if bash …`、`X=$(bash …)`、裸 `scripts/x.sh`、`out=$(bash "$script")` 一个都不是，于是整棵子树在未被
# 扫描的情况下执行。替代那次扫描的不变量在此静态断言：每处递归删除都指向变量，且每个 (文件, 目标) 对都在
# `scripts/check-gate-deletions.mjs` 里登记了理由。
if DEL_OUT=$(node scripts/check-gate-deletions.mjs 2>&1); then
  gate "Deletions(scripts/ 的递归删除已登记，目标均为变量)" pass
else
  gate "Deletions(scripts/ 的递归删除已登记)" fail "node scripts/check-gate-deletions.mjs"
  echo "── 明细 — check-gate-deletions 输出尾部 ──"; printf '%s\n' "$DEL_OUT" | tail -n 40; echo "── /明细 ──"
fi

# ── Generated：生成物是真源码，且真能跑 ───────────────────────────────────────
echo "→ [Generated] 生成物：生成 → 构建 → 独立运行 → 信任闭环"
run_demo "Generated(生成物可独立运行 + 信任闭环 + 行级范围)" ./scripts/demo-generated-app.sh
echo "→ [Generated] 变更：再生成 → 手改存活 → 新规则生效"
run_demo "Generated(变更后手改存活 + 新规则生效)" ./scripts/demo-changeability.sh
echo "→ [Generated] 迁移：加性变更 → 存量数据跟着走"
run_demo "Generated(迁移带着存量数据走)" ./scripts/demo-migration.sh

# ── Local debug：带 provider 的部署在没有 key 时也走完治理链 ──────────────────
echo "→ [Local debug] 本地调试模式：无模型 key 时治理链仍完整，去掉开关则起不来"
run_demo "Local debug(无 key 走完治理链 + 反向证明)" ./scripts/demo-local-debug.sh

# ── Release：发布集合仍按发布的方式构建 ──────────────────────────────────────
echo "→ [Release] 发布集合（release profile，含 sources 与 javadoc）"
# The publish set is one string and it is written in one file, `scripts/publish-set` — the same file the
# two workflows read. So the four-module check below counts the very value the release build is given:
# a count taken against a second copy of the string would guard something else.
# 发布集合是一个字符串，只写在 `scripts/publish-set` 这一个文件里 —— 两个工作流读的也是它。于是下面那道
# 「恰为四个」数的是发布构建实际收到的那个值：拿字符串的第二份副本来数，守住的就是另一件事。
PUBLISH_SET=""
if [ -s "$ROOT/scripts/publish-set" ]; then
  PUBLISH_SET=$(tr -d '[:space:]' < "$ROOT/scripts/publish-set")
fi
if [ -n "$PUBLISH_SET" ]; then
  gate "Release(发布集合写在 scripts/publish-set 一处)" pass
else
  gate "Release(发布集合写在 scripts/publish-set 一处)" fail "scripts/publish-set 缺失或为空"
fi
if mvn -B -ntp -DskipTests install -pl keelbase4j-runtime -am >/dev/null 2>&1; then
  gate "Release(装 runtime —— 发布集合构建时要解析它，但按名字把它排除在外)" pass
else
  gate "Release(装 runtime)" fail "mvn install -pl keelbase4j-runtime -am"
fi
# The release build starts from a clean tree: `target/` may still hold jars from earlier versions
# (this repository builds several 0.1.x versions side by side), and `check-jar-contract-version.sh`
# reads every jar in a module's target. Without `clean`, a stale jar built under an older pin turns
# this gate red on a machine that had nothing to fix — a false red no fresh CI checkout can show.
# 发布构建从干净状态开始：`target/` 里可能还躺着更早版本的 jar（本仓会并存构建多个 0.1.x 版本），
# 而 `check-jar-contract-version.sh` 会读一个模块 target 下的每个 jar。不加 `clean`，一枚按旧 pin
# 构建的旧 jar 就会让这道门在「本来无一处要修」的机器上变红 —— 那是任何新鲜 CI 检出都看不到的假红。
REL_OUT=$(mvn -B -ntp -Prelease -DskipTests -pl "$PUBLISH_SET" -am clean package -Dkeelbase.contract.version="$PIN_REL" 2>&1) || true
if grep -q "BUILD SUCCESS" <<<"$REL_OUT"; then
  gate "Release(publish set 在 release profile 下构建，sources + javadoc)" pass
else
  gate "Release(publish set 构建)" fail "mvn -Prelease … package"
  echo "── 明细 — 输出尾部 ──"; printf '%s\n' "$REL_OUT" | tail -n 40; echo "── /明细 ──"
fi
# The build was given the pin; this reads the jars back and asks them. A build that silently lost the
# entry (a module overriding maven-jar-plugin, a plugin upgrade) still says BUILD SUCCESS.
#
# 构建收到了那条 pin；这里把 jar 读回来问它们。悄悄丢了条目的构建（模块覆盖了插件、插件升级）照样打印
# BUILD SUCCESS。
if bash scripts/check-jar-contract-version.sh --expect "$PIN_REL" keelbase4j-protocol keelbase4j-core keelbase4j-springai; then
  gate "Release(每个 jar 的清单自述契约版本 = $PIN_REL)" pass
else
  gate "Release(每个 jar 的清单自述契约版本)" fail "bash scripts/check-jar-contract-version.sh --expect $PIN_REL keelbase4j-protocol keelbase4j-core keelbase4j-springai"
fi
# 与 release.yml 断言的同一个数：发布集合恰为四个模块（父 pom · protocol · core · springai）。
# `Building jar: …` comes from the package phase and the old pattern counted it; this step runs
# `validate`, where it never appears, but the count should not rest on that.
# `Building jar: …` 来自 package 阶段，旧写法会把它数进去；这一步跑的是 `validate`、那行本不出现，
# 但计数不该建立在这一点上。
REACTOR=$(mvn -B -ntp -Prelease -DskipTests -pl "$PUBLISH_SET" -am validate 2>/dev/null | grep -E "^\[INFO\] Building " | grep -vc "Building jar:" || true)
if [ "$REACTOR" = "4" ]; then
  gate "Release(发布集合仍恰为四个模块)" pass
else
  gate "Release(发布集合仍恰为四个模块)" fail "reactor 里有 $REACTOR 个模块，期望 4（父 pom · protocol · core · springai）"
fi

# ── Release / keyserver：上传公钥那一步失败有界 ────────────────────────────────
echo "→ [Release] 上传公钥：挂起 / 拒绝 / 已发布三态都有界，且 release.yml 仍走这条路"

# The self-test first: it is what says the bound is still the bound. A bound nobody exercises is a
# comment, and this one was written because a keyserver left the job hanging for six hours.
# 先跑自检：是它证明这个界仍然是界。没人跑过的界只是一句注释 —— 而这个界当初之所以存在，正是因为一台
# keyserver 把作业挂了六小时。
if KEY_OUT=$(bash scripts/publish-signing-key.sh --self-test 2>&1) && grep -q 'self-test: PASS' <<<"$KEY_OUT"; then
  gate "Release(公钥上传的界与换服务器：自检四场景)" pass
else
  gate "Release(公钥上传的界与换服务器：自检四场景)" fail "publish-signing-key.sh --self-test"
  echo "── 明细 — 自检输出尾部 ──"; printf '%s\n' "$KEY_OUT" | tail -n 40; echo "── /明细 ──"
fi

# A working script nobody calls protects nothing: put the raw `gpg --send-keys` back into the workflow
# and the self-test above still passes while the pipeline is unbounded again. So the pair is checked.
# 一个没人调用的脚本什么也保护不了：把裸 `gpg --send-keys` 改回工作流，上面的自检照样通过，而流水线重新
# 无界。所以这一对要一起核。
if grep -qE '^[[:space:]]*run: bash scripts/publish-signing-key\.sh[[:space:]]*$' .github/workflows/release.yml \
   && ! grep -vE '^[[:space:]]*#' .github/workflows/release.yml | grep -qE -- '--send-keys'; then
  gate "Release(release.yml 仍调用有界的脚本，且没有裸 gpg --send-keys)" pass
else
  gate "Release(release.yml 仍调用有界的脚本，且没有裸 gpg --send-keys)" fail \
    "release.yml 里找不到 run: bash scripts/publish-signing-key.sh，或仍有裸 --send-keys"
fi

# ── Security：JDK 构建号闸的解析自检（三段 / 四段形状）─────────────────────────────
echo "→ [Security] JDK 构建号闸：三段 / 四段版本串的拆法与比较"
# The gate's own parser is what decides whether a runner is below the fix line, so its regression is
# checked here. The live reading is not asserted locally: this machine's JDK can legitimately be below
# the line, and a gate that fails for its environment is one people learn to ignore.
#
# 决定 runner 是否低于修复线的正是这道闸自己的解析器，故它的回归在这里核。**实读**不在本地断言：
# 本机的 JDK 可能确实低于修复线，而一道因环境变红的门禁是会被人们学会忽略的那种。
if JDK_SELF=$(bash scripts/check-jdk-build.sh --self-test 2>&1); then
  gate "Security(JDK 构建号闸自检：三段 / 四段)" pass
else
  gate "Security(JDK 构建号闸自检)" fail "check-jdk-build.sh --self-test"
  echo "── 明细 — 自检输出尾部 ──"; printf '%s\n' "$JDK_SELF" | tail -n 40; echo "── /明细 ──"
fi

# ── Run / Adversarial：LLM 部分（需 LLM_ENV=1）────────────────────────────────
if [ "${LLM_ENV:-}" = "1" ] && [ -n "${DEEPSEEK_API_KEY:-}" ]; then
  echo "→ [Run/Adversarial] 适配器在真模型上（需模型 key）"
  run_demo "Run/Adversarial(真模型上接缝)" ./scripts/demo-springai.sh
  run_demo "Run/Adversarial(真模型驱动框架自己的多步循环)" ./scripts/demo-springai-task.sh
elif [ "${LLM_ENV:-}" = "1" ]; then
  echo "→ [Run/Adversarial] 适配器 demo 标注（LLM_ENV=1，但 DEEPSEEK_API_KEY 为空）"
  skip "Run/Adversarial(真模型上接缝)" credential "LLM_ENV=1，但没有 DEEPSEEK_API_KEY"
  skip "Run/Adversarial(真模型驱动框架自己的多步循环)" credential "LLM_ENV=1，但没有 DEEPSEEK_API_KEY"
else
  echo "→ [Run/Adversarial] LLM 部分标注（LLM_ENV=1 时跑 demo-springai.sh + demo-springai-task.sh）"
  skip "Run/Adversarial(真模型上接缝)" credential "无模型 key（LLM_ENV≠1）"
  skip "Run/Adversarial(真模型驱动框架自己的多步循环)" credential "无模型 key（LLM_ENV≠1）"
fi

# ── Generated / PostgreSQL：B 档「能试点」那条线（需 PG_ENV=1，且本机有 Docker）────────────────
if [ "${PG_ENV:-}" = "1" ]; then
  echo "→ [Generated] 试点：同一个生成物起在 PostgreSQL 上（迁移 · validate · 往返读回）"
  run_demo "Generated(生成物真跑 PostgreSQL：迁移 + validate + 往返读回)" ./scripts/demo-generated-app-pg.sh
else
  echo "→ [Generated] PostgreSQL 部分标注（PG_ENV=1 时跑 demo-generated-app-pg.sh —— 需 Docker 起一个 postgres:17）"
  skip "Generated(生成物真跑 PostgreSQL：迁移 + validate + 往返读回)" condition "PG_ENV≠1（需 Docker 起一个 postgres:17）"
fi

# ── Host：带类型对象键——两道闸都留（旧闸自检 + 单一定义常跑；跨仓比对需 HOST_ENV=1 + 宿主检出）──
# 用户 2026-11-21 hold：源码级 check-host-object-key.mjs 与行为级 check-object-key-contract.mjs 两道都留。
echo "→ [Host] 带类型对象键：旧闸（源码字面量）↔ 单一定义（行为）↔ 宿主写入方 ↔ 控制台"
if DEF_OUT=$(node scripts/check-object-key-contract.mjs --strict --definition-only 2>&1); then
  gate "Host(单一定义文件形状)" pass
else
  gate "Host(单一定义文件形状)" fail "check-object-key-contract.mjs --strict --definition-only"
  echo "── 明细 — 输出尾部 ──"; printf '%s\n' "$DEF_OUT" | tail -n 40; echo "── /明细 ──"
fi
OLD_SELF=$(node scripts/check-host-object-key.mjs --self-test 2>&1) || true
if grep -q '^SELF-TEST PASS' <<<"$OLD_SELF"; then
  gate "Host(旧跨仓闸自检：五种漂移都抓住)" pass
else
  gate "Host(旧跨仓闸自检)" fail "check-host-object-key.mjs --self-test"
  echo "── 明细 — 自检输出尾部 ──"; printf '%s\n' "$OLD_SELF" | tail -n 40; echo "── /明细 ──"
fi
if [ "${HOST_ENV:-}" = "1" ]; then
  HOST_REPO="${KEELBASE_VUEPRO_DIR:-$FAMILY_ROOT/KeelBase-Vue-Pro}"
  if [ ! -d "$HOST_REPO" ]; then
    gate "Host(定义 ↔ 宿主写入方 ↔ 控制台)" fail "找不到宿主检出 $HOST_REPO —— 设 KEELBASE_VUEPRO_DIR"
  else
    SELF_OUT=$(node scripts/check-object-key-contract.mjs --self-test --host "$HOST_REPO" 2>&1) || true
    if grep -q '^✓ 自检' <<<"$SELF_OUT"; then
      gate "Host(闸自检：三种扰动都拦下)" pass
    else
      gate "Host(闸自检)" fail "check-object-key-contract.mjs --self-test"
      echo "── 明细 — 自检输出尾部 ──"; printf '%s\n' "$SELF_OUT" | tail -n 40; echo "── /明细 ──"
    fi
    if HOST_OUT=$(node scripts/check-object-key-contract.mjs --strict --require --host "$HOST_REPO" 2>&1); then
      gate "Host(定义 ↔ 宿主写入方 ↔ 控制台)" pass
    else
      gate "Host(定义 ↔ 宿主写入方 ↔ 控制台)" fail "check-object-key-contract.mjs --strict --require --host"
      echo "── 明细 — 输出尾部 ──"; printf '%s\n' "$HOST_OUT" | tail -n 40; echo "── /明细 ──"
    fi
    OLD_HOST=$(node scripts/check-host-object-key.mjs --require --host "$HOST_REPO" 2>&1) || true
    if grep -qE '^PASS' <<<"$OLD_HOST"; then
      gate "Host(旧闸：对象键拼写跨仓一致)" pass
    else
      gate "Host(旧闸：对象键拼写跨仓一致)" fail "check-host-object-key.mjs --require --host"
      echo "── 明细 — 输出尾部 ──"; printf '%s\n' "$OLD_HOST" | tail -n 40; echo "── /明细 ──"
    fi
  fi

else
  echo "  ↷ 跨仓实跑标注（HOST_ENV=1 时跑两道闸：check-object-key-contract.mjs --strict --require --host … 与 check-host-object-key.mjs --require --host —— 需 KeelBase-Vue-Pro 检出）"
  skip "Host(闸自检：三种扰动都拦下)" condition "HOST_ENV≠1（需 KeelBase-Vue-Pro 检出）"
  skip "Host(定义 ↔ 宿主写入方 ↔ 控制台)" condition "HOST_ENV≠1（需 KeelBase-Vue-Pro 检出）"
  skip "Host(旧闸：对象键拼写跨仓一致)" condition "HOST_ENV≠1（需 KeelBase-Vue-Pro 检出）"
fi

echo ""
render_summary
[ $FAIL -eq 0 ]
