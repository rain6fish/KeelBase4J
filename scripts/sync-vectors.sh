#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Refresh, verify, or move the pin of the vendored contract snapshot.
#
# conformance/vectors/ is a READ-ONLY snapshot of
#   <contract-repo>/                              → conformance/vectors/
#   <main-repo>/Server-NestJS/specs/scenarios/    → conformance/vectors/scenarios/
# The protocol half comes from the contract repository — that is where the contract lives, and it is
# what this repository is a consumer of. The scenario half comes from the main repository: scenario
# packs are not part of the contract, so they are still taken from where they live.
# Never hand-edit the vendored copies — run this instead.
#
#   scripts/sync-vectors.sh [--check] [--contract DIR] [--main DIR]     # refresh (copy)
#   scripts/sync-vectors.sh --check [--contract DIR] [--main DIR]       # verify only; exit 1 on drift
#   scripts/sync-vectors.sh --bump <tag> [--contract DIR] [--main DIR]  # move the pin, in one step
#   CONTRACT_DIR=/path/to/keelbase-contract MAIN_REPO_DIR=/path/to/KeelBase scripts/sync-vectors.sh
#
# --bump <tag> changes four things, all inside this repository:
#   1. the contract `ref:` in `.github/workflows/ci.yml`;
#   2. the contract `ref:` in `.github/workflows/release.yml` — the release gate refuses to run when
#      the two disagree, so they always move together;
#   3. the pin statement in `conformance/vectors/README.md`;
#   4. the vendored snapshot, re-copied from <tag> — exported from the contract clone with
#      `git archive`, so the clone's checkout and working tree are left alone, and the snapshot comes
#      from the tagged commit even if the clone sits on something newer.
# It then runs `--check` over the result: a bump that does not verify exits 1 instead of reporting
# success. It does not commit, push, or create tags, and it never modifies the contract repository.
# Bumping to the tag already pinned is not an error: the snapshot is still re-synced and re-verified,
# and the script says it was already pinned.
# <tag> must look like a contract release tag (vX.Y.Z) and must exist as a tag in the contract clone.
#
# The vendored set is the contract the Java tests read, not just the vectors:
#   *-vector.json                    the language-neutral conformance vectors
#   wire-schema-registry*.json       the wire-object registry family (id → schema file); the Java
#                                    tests read v2 (ADR-0007 §3 Q10), and the family is picked up
#                                    whole so a future vN needs no change here either
#   schemas/**/*.json                the schemas the registry points at
#   scenarios/*.json                 the behaviour-level scenario packs (their `replay` is the
#                                    Extended-layer neutral-replay corpus the runtime replays)
# Every file is picked up dynamically (a new vector, schema or scenario pack in the main repo needs
# no change here); anything present here but absent upstream is reported as "extra". Content is
# compared and written normalised to LF, so the snapshot stays byte-stable. CI runs this with
# --check to gate drift.
#
# A local --check compares against the sibling clones' working trees, while CI checks both sources out
# at the pinned refs — different comparison objects, so the two verdicts can disagree while nothing in
# this repository moves. --check therefore prints, on its first lines, which commit each source sits
# on and which pin CI uses for it; the pin is printed, never applied. See
# conformance/vectors/README.md, "What a local `--check` compares".
#
# ── 中文 ──
# 刷新、校验，或一步移动 vendored 契约快照的 pin。
#
# conformance/vectors/ 是下列来源的**只读**快照：
#   <契约仓>/                                     → conformance/vectors/
#   <主仓>/Server-NestJS/specs/scenarios/         → conformance/vectors/scenarios/
# 协议那一半来自契约仓——契约就在那里，而本仓是它的消费方。场景那一半来自主仓：场景包不属于契约，
# 所以仍从它们所在的地方取。**永远不要手改** vendored 副本——跑这个脚本。
#
#   scripts/sync-vectors.sh [--check] [--contract DIR] [--main DIR]     # 刷新（复制）
#   scripts/sync-vectors.sh --check [--contract DIR] [--main DIR]       # 只校验；漂移时退出 1
#   scripts/sync-vectors.sh --bump <tag> [--contract DIR] [--main DIR]  # 一步移动 pin
#   CONTRACT_DIR=/path/to/keelbase-contract MAIN_REPO_DIR=/path/to/KeelBase scripts/sync-vectors.sh
#
# `--bump <tag>` 改四样东西，全在本仓内：
#   1. `.github/workflows/ci.yml` 里的契约 `ref:`；
#   2. `.github/workflows/release.yml` 里同一个 `ref:`——发布门禁拒绝两者不一致，所以必须一起动；
#   3. `conformance/vectors/README.md` 里陈述 pin 的那句话；
#   4. vendored 快照本身，从 <tag> 重新复制——用 `git archive` 从契约克隆导出，故克隆的检出与
#      工作树都不会被碰到；即使克隆停在更新的提交上，快照也仍取自该 tag 的提交。
# 随后对结果跑 `--check`：校验不通过的一次 bump 会退出 1，而不是报成功。它不提交、不推送、不打
# tag，也从不修改契约仓。bump 到已经钉着的 tag 不算错：快照照样重新同步并重新校验，脚本会说明
# 「pin 本来就在该 tag 上」。
# `<tag>` 必须形如契约发布 tag（vX.Y.Z），且在契约克隆里确实存在。
#
# vendored 集合是 Java 测试所读的那份契约，不只是向量：
#   *-vector.json                    语言无关的一致性向量
#   wire-schema-registry*.json       wire 对象注册表家族（id → schema 文件）；Java 测试读 v2
#                                    （ADR-0007 §3 Q10），整个家族一并收进来，将来的 vN 也无需改这里
#   schemas/**/*.json                注册表指向的 schema
#   scenarios/*.json                 行为级场景包（其 `replay` 就是运行时回放的 Extended 层中性重放语料）
# 每个文件都动态收录（主仓新增向量、schema 或场景包，这里无需改动）；本仓有而上游没有的报为
# "extra"。内容按 LF 归一化后比较与写入，快照因此保持字节稳定。CI 以 --check 跑它来拦漂移。
#
# 本地 `--check` 比的是兄弟克隆的工作树，而 CI 按钉住的 ref 检出两个来源——比对对象不同，所以本仓什么都
# 没动，两边判决也可能不一致。故 `--check` 在头几行打印每个来源停在哪一个提交、以及 CI 会用它哪个 pin；
# pin 只打印、从不施加。见 conformance/vectors/README.md 的「What a local `--check` compares」。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SELF="$(cd "$(dirname "$0")" && pwd)/$(basename "$0")"
DEST="$ROOT/conformance/vectors"
CI_WF="$ROOT/.github/workflows/ci.yml"
REL_WF="$ROOT/.github/workflows/release.yml"
VECTORS_README="$DEST/README.md"

CLEANUP_PATHS=()
# Subshells inherit this EXIT trap. Only the shell that installed it may clean up: a command or
# process substitution that exits mid-run must not delete the work files (or, under --bump, the
# exported tag directory) out from under the caller.
#
# 子 shell 会继承这个 EXIT trap。只有安装它的那个 shell 可以清理：中途退出的命令替换或进程替换
# 绝不能把工作文件（`--bump` 下还有导出的 tag 目录）从调用者脚下删掉。
MAIN_PID=$BASHPID
cleanup() {
  [ "$BASHPID" = "$MAIN_PID" ] || return 0
  local p
  for p in "${CLEANUP_PATHS[@]+"${CLEANUP_PATHS[@]}"}"; do rm -rf "$p"; done
}
trap cleanup EXIT

usage() {
  cat <<'EOF'
usage:
  scripts/sync-vectors.sh [--check] [--contract DIR] [--main DIR]     refresh (copy)
  scripts/sync-vectors.sh --check [--contract DIR] [--main DIR]       verify only; exit 1 on drift
  scripts/sync-vectors.sh --bump <tag> [--contract DIR] [--main DIR]  move the pin in one step

--bump updates the contract `ref:` in .github/workflows/ci.yml and .github/workflows/release.yml, the
pin statement in conformance/vectors/README.md, and the vendored snapshot (exported from <tag> with
`git archive`), then runs --check and exits 1 if the result does not verify. It does not commit, push,
tag, or modify the contract repository. Bumping to the already-pinned tag re-syncs and re-verifies.

--bump 会改 ci.yml 与 release.yml 的契约 ref、conformance/vectors/README.md 的 pin 陈述，并从 <tag>
重新导出快照；随后跑 --check，校验不过即退出 1。不提交、不推送、不打 tag、不改契约仓；
bump 到已钉的 tag 也会重新同步并校验。
EOF
}

CHECK=0
BUMP_TAG=""
CONTRACT_DIR="${CONTRACT_DIR:-}"
MAIN_REPO_DIR="${MAIN_REPO_DIR:-}"
while [ $# -gt 0 ]; do
  case "$1" in
    --check) CHECK=1 ;;
    --contract)
      [ $# -ge 2 ] || { echo "--contract needs a directory" >&2; exit 2; }
      CONTRACT_DIR="$2"; shift ;;
    --main)
      [ $# -ge 2 ] || { echo "--main needs a directory" >&2; exit 2; }
      MAIN_REPO_DIR="$2"; shift ;;
    --bump)
      [ $# -ge 2 ] || { echo "--bump needs a tag such as v1.14.0" >&2; exit 2; }
      BUMP_TAG="$2"; shift ;;
    -h | --help) usage; exit 0 ;;
    *) echo "unknown argument: $1" >&2; exit 2 ;;
  esac
  shift
done
if [ "$CHECK" -eq 1 ] && [ -n "$BUMP_TAG" ]; then
  echo "--check only reads; --bump writes and then verifies. Run one at a time." >&2
  exit 2
fi
[ -n "$CONTRACT_DIR" ] || CONTRACT_DIR="$(cd "$ROOT/../keelbase-contract" 2>/dev/null && pwd || true)"
[ -n "$MAIN_REPO_DIR" ] || MAIN_REPO_DIR="$(cd "$ROOT/../KeelBase" 2>/dev/null && pwd || true)"

# Where each vendored set comes from. `protocol` is the contract repository itself — it is the
# authority this repository consumes. `scenarios` are behaviour-level replay packs which are NOT part
# of the contract, so they still come from the main repository; whether they belong in the contract is
# an open question, and this script deliberately does not answer it by pretending they do.
src_dir_for() { # $1 = spec subdir
  case "$1" in
    protocol) printf '%s' "$CONTRACT_DIR" ;;
    *) printf '%s/%s' "$MAIN_REPO_DIR/Server-NestJS/specs" "$1" ;;
  esac
}

if [ -z "$CONTRACT_DIR" ] || [ ! -d "$CONTRACT_DIR/schemas" ]; then
  echo "cannot locate the contract repository (expected its root, containing schemas/)." >&2
  echo "pass --contract DIR or set CONTRACT_DIR" >&2
  exit 2
fi
if [ -z "$MAIN_REPO_DIR" ] || [ ! -d "$MAIN_REPO_DIR/Server-NestJS/specs/scenarios" ]; then
  echo "cannot locate the main repo's scenarios directory." >&2
  echo "pass --main DIR or set MAIN_REPO_DIR; expected: <main-repo>/Server-NestJS/specs/scenarios" >&2
  exit 2
fi
for d in "$CONTRACT_DIR" "$MAIN_REPO_DIR/Server-NestJS/specs"; do
  if [ "$d" = "$(dirname "$DEST")" ]; then
    echo "refusing to operate on the same directory: $d" >&2
    exit 2
  fi
done

# The pin, read the same way `scripts/release-gate.sh` reads it: the first `ref:` under
# `repository: rain6fish/keelbase-contract`. Everything after that line belongs to a different
# checkout (the main repo's scenario packs), so the match is scoped rather than positional.
pin_of() { # workflow-file
  awk '/^[[:space:]]*repository:[[:space:]]*rain6fish\/keelbase-contract[[:space:]]*$/ { f = 1 }
       f && /^[[:space:]]*ref:[[:space:]]*/ { sub(/^[[:space:]]*ref:[[:space:]]*/, ""); print; exit }' "$1"
}

# The scenario source's pin, read the same scoped way: the first `ref:` under
# `repository: rain6fish/KeelBase` in ci.yml. Both checkout blocks sit in the `vector-drift` job.
#
# 场景来源的 pin，同样按作用域读：ci.yml 里 `repository: rain6fish/KeelBase` 下第一个 `ref:`。
# 两个检出块都在 `vector-drift` job 里。
main_pin_of() { # workflow-file
  awk '/^[[:space:]]*repository:[[:space:]]*rain6fish\/KeelBase[[:space:]]*$/ { f = 1 }
       f && /^[[:space:]]*ref:[[:space:]]*/ { sub(/^[[:space:]]*ref:[[:space:]]*/, ""); print; exit }' "$1"
}

# Rewrite that one scoped `ref:` line, keeping its indentation and every other line as-is.
set_pin() { # workflow-file, tag
  local file="$1" tag="$2" tmp
  tmp="$(mktemp "${TMPDIR:-/tmp}/keelbase-workflow.XXXXXX")"
  CLEANUP_PATHS+=("$tmp")
  awk -v tag="$tag" '
    /^[[:space:]]*repository:[[:space:]]*rain6fish\/keelbase-contract[[:space:]]*$/ { in_contract = 1 }
    in_contract && /^[[:space:]]*ref:[[:space:]]*/ {
      match($0, /^[[:space:]]*/)
      printf "%sref: %s\n", substr($0, 1, RLENGTH), tag
      in_contract = 0
      next
    }
    { print }
  ' "$file" >"$tmp"
  mv "$tmp" "$file"
}

# Replace the pin wherever it is stated in the vendored snapshot's README (two lines).
replace_pin() { # file, old, new
  local file="$1" old="$2" new="$3" tmp
  tmp="$(mktemp "${TMPDIR:-/tmp}/keelbase-readme.XXXXXX")"
  CLEANUP_PATHS+=("$tmp")
  awk -v old="$old" -v new="$new" '{
    while ((i = index($0, old)) > 0) { $0 = substr($0, 1, i - 1) new substr($0, i + length(old)) }
    print
  }' "$file" >"$tmp"
  mv "$tmp" "$file"
}

if [ -n "$BUMP_TAG" ]; then
  if ! [[ "$BUMP_TAG" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "not a contract release tag: $BUMP_TAG (expected vX.Y.Z, e.g. v1.14.0)" >&2
    exit 2
  fi
  if ! git -C "$CONTRACT_DIR" rev-parse --git-dir >/dev/null 2>&1; then
    echo "--bump exports <tag> from the contract clone, so it needs a git checkout: $CONTRACT_DIR" >&2
    exit 2
  fi
  if ! git -C "$CONTRACT_DIR" rev-parse --verify --quiet "refs/tags/$BUMP_TAG^{commit}" >/dev/null; then
    echo "tag $BUMP_TAG not found in $CONTRACT_DIR — fetch tags first:" >&2
    echo "  git -C \"$CONTRACT_DIR\" fetch --tags" >&2
    exit 2
  fi
  for f in "$CI_WF" "$REL_WF"; do
    if [ ! -f "$f" ]; then echo "missing workflow file: $f" >&2; exit 2; fi
  done
  OLD_CI=$(pin_of "$CI_WF")
  OLD_REL=$(pin_of "$REL_WF")
  if [ -z "$OLD_CI" ] || [ -z "$OLD_REL" ]; then
    echo "cannot read the current contract pin from ci.yml / release.yml" >&2
    exit 2
  fi

  # Export the tagged commit rather than syncing the clone's working tree: that is what makes the
  # snapshot belong to <tag> even when the clone has moved on, and it leaves the clone untouched.
  CONTRACT_CLONE="$CONTRACT_DIR"
  EXPORT_DIR="$(mktemp -d "${TMPDIR:-/tmp}/keelbase-contract-${BUMP_TAG}.XXXXXX")"
  CLEANUP_PATHS+=("$EXPORT_DIR")
  git -C "$CONTRACT_CLONE" archive --format=tar "$BUMP_TAG" | tar -x -C "$EXPORT_DIR"
  CONTRACT_DIR="$EXPORT_DIR"

  if [ "$OLD_CI" = "$BUMP_TAG" ] && [ "$OLD_REL" = "$BUMP_TAG" ]; then
    echo "bump: pin already at $BUMP_TAG in both workflows — re-syncing and re-verifying (no ref change)."
  else
    [ "$OLD_CI" = "$BUMP_TAG" ] || set_pin "$CI_WF" "$BUMP_TAG"
    [ "$OLD_REL" = "$BUMP_TAG" ] || set_pin "$REL_WF" "$BUMP_TAG"
    if [ -f "$VECTORS_README" ]; then
      [ "$OLD_CI" = "$BUMP_TAG" ] || replace_pin "$VECTORS_README" "$OLD_CI" "$BUMP_TAG"
      if [ "$OLD_REL" != "$OLD_CI" ] && [ "$OLD_REL" != "$BUMP_TAG" ]; then
        replace_pin "$VECTORS_README" "$OLD_REL" "$BUMP_TAG"
      fi
    fi
    echo "bump: pin $OLD_CI -> $BUMP_TAG (ci.yml, release.yml$([ -f "$VECTORS_README" ] && echo ', conformance/vectors/README.md'))"
  fi
  NEW_CI=$(pin_of "$CI_WF")
  NEW_REL=$(pin_of "$REL_WF")
  if [ "$NEW_CI" != "$BUMP_TAG" ] || [ "$NEW_REL" != "$BUMP_TAG" ]; then
    echo "bump: failed to update the workflows (ci.yml=$NEW_CI, release.yml=$NEW_REL)" >&2
    exit 1
  fi
  echo "bump: snapshot source = $BUMP_TAG, exported from $CONTRACT_CLONE"
fi

# The vendored spec subdirectories, and where each lands. `protocol` keeps the snapshot root (the
# layout readers and the schemas' relative $refs already depend on); anything else gets its own
# directory so the two sets never collide.
SUBS="protocol scenarios"
dest_for() { # $1 = spec subdir, $2 = path relative to it
  case "$1" in
    protocol) printf '%s/%s' "$DEST" "$2" ;;
    *) printf '%s/%s/%s' "$DEST" "$1" "$2" ;;
  esac
}

# The check header names its comparison objects. A bare `--check` reads the two sibling checkouts'
# working trees; CI checks both out at the pinned refs, so the local and CI verdicts answer different
# questions and can disagree while nothing in this repository moves. Printing what each source sits
# on — and which pin CI would use for it — gives such a disagreement a name instead of leaving it
# unexplained. The pin is read from ci.yml and deliberately NOT applied here. The same header is what
# a bump's final self-verification prints: the contract side is then a tag export, not a checkout.
#
# check 头行写明比对对象。裸 `--check` 读的是两个兄弟检出的工作树；CI 按钉住的 ref 检出这两者，
# 故本地与 CI 的判决回答的是不同问题，本仓什么都没动也可能不一致。打印每个来源停在哪、以及 CI
# 会用它哪个 pin，能把这种不一致说清楚，而不是留着无从解释。pin 从 ci.yml 读出，这里**有意不施加**。
# bump 末尾的自校验打印的是同一份头行：那时契约一侧是 tag 导出目录，不是检出。
print_source() { # label, dir, pin
  local label="$1" dir="$2" pin="$3" at note
  at="$(git -C "$dir" describe --tags --always --dirty 2>/dev/null || true)"
  if [ -z "$at" ]; then
    printf '       %-10s %s — not a git checkout%s\n' "$label" "$dir" "${pin:+ (CI pin $pin)}"
    return
  fi
  if [ -z "$pin" ]; then
    note="no pin read from ci.yml"
  elif [ "$at" = "$pin" ]; then
    note="pin $pin — same commit"
  else
    note="not pin $pin — local check reads this tree, CI checks out the tag"
  fi
  printf '       %-10s %s @ %s — %s\n' "$label" "$dir" "$at" "$note"
}

if [ "$CHECK" -eq 1 ]; then
  CI_PIN="$( [ -f "$CI_WF" ] && pin_of "$CI_WF" || true)"
  MAIN_PIN="$( [ -f "$CI_WF" ] && main_pin_of "$CI_WF" || true)"
  echo "check: vendored snapshot vs its two sources (the pin is printed, not applied)"
  print_source contract "$CONTRACT_DIR" "$CI_PIN"
  print_source scenarios "$MAIN_REPO_DIR/Server-NestJS/specs" "$MAIN_PIN"
else
  if [ -z "$BUMP_TAG" ]; then
    echo "source: contract $CONTRACT_DIR"
    echo "        scenarios $MAIN_REPO_DIR/Server-NestJS/specs"
    if git -C "$MAIN_REPO_DIR" rev-parse --short HEAD >/dev/null 2>&1; then
      echo "        contract @ $(git -C "$CONTRACT_DIR" rev-parse --short HEAD 2>/dev/null || echo '?')"
      echo "        main     @ $(git -C "$MAIN_REPO_DIR" rev-parse --short HEAD 2>/dev/null || echo '?')"
    fi
  else
    echo "        scenarios $MAIN_REPO_DIR/Server-NestJS/specs"
  fi
  echo "dest:   $DEST"
fi
mkdir -p "$DEST"

# Work files for the comparison pass. The per-file comparison itself runs on builtins (see sync_one),
# because on MSYS/Git Bash forking is what makes this script crawl; these two files only carry the
# listing and the left side of a `diff`. On Linux the behaviour is identical.
#
# 比较阶段的工作文件。逐文件比较本身走内建命令（见 sync_one）——让脚本爬行的是 MSYS/Git Bash 的 fork；
# 这两个文件只承载文件清单与 `diff` 的左半边。在 Linux 上行为相同。
LIST_TMP="$(mktemp "${TMPDIR:-/tmp}/keelbase-list.XXXXXX")"
NORM_TMP="$(mktemp "${TMPDIR:-/tmp}/keelbase-norm.XXXXXX")"
CLEANUP_PATHS+=("$LIST_TMP" "$NORM_TMP")

# The vendored set of one spec subdirectory, as paths relative to that subdirectory.
list_files() { # $1 = spec subdir
  local sub="$1"
  (
    cd "$(src_dir_for "$sub")" 2>/dev/null || return 0
    case "$sub" in
      protocol)
        # Prune hidden/generated trees: a checkout can carry another worktree under .claude/, and
        # node_modules/ can hold same-named fixtures. Only the contract's own files are vendored.
        # 剪掉隐藏/生成目录：检出里可能带 .claude/ 下的另一份 worktree，node_modules/ 也可能有同名夹具；
        # 只 vendor 契约自身的内容。
        find . \( -name .git -o -name .claude -o -name node_modules \) -prune -o \
          -type f \( -name '*-vector.json' -o -name 'wire-schema-registry*.json' \) -print
        find ./schemas \( -name .git -o -name .claude -o -name node_modules \) -prune -o \
          -type f -name '*.json' -print 2>/dev/null
        ;;
      *)
        find . \( -name .git -o -name .claude -o -name node_modules \) -prune -o \
          -type f -name '*.json' -print
        ;;
    esac
  ) | sed 's|^\./||' | sort -u
}

shopt -s nullglob
same=0 changed=0 missing=0 extra=0

# Read a whole file into a variable, bytes preserved apart from NUL (which JSON cannot carry). `read`
# is a builtin, so this costs no process — and on MSYS/Git Bash forking, not I/O, is the expensive part.
#
# 把整个文件读进变量，除 NUL 外字节原样保留（JSON 不含裸 NUL）。`read` 是内建命令，不产生进程——
# 而在 MSYS/Git Bash 上，昂贵的是 fork 而不是 I/O。
read_file() { printf -v "$1" '%s' ''; IFS= read -r -d '' "$1" < "$2" || true; }

sync_one() { # $1 = spec subdir
  local sub="$1" rel src dst src_root dest_root src_data dst_data

  # Resolve the two roots once per subdirectory rather than once per file: the per-file `$( … )` would
  # fork twice for every file.
  #
  # 两个根目录按子目录解析一次，而不是每个文件解析一次：原来的逐文件 `$( … )` 会为每个文件 fork 两次。
  src_root="$(src_dir_for "$sub")"
  case "$sub" in
    protocol) dest_root="$DEST" ;;
    *) dest_root="$DEST/$sub" ;;
  esac

  # 1) everything upstream must be present here, byte-identical (after LF normalisation).
  list_files "$sub" >"$LIST_TMP"
  while IFS= read -r rel; do
    [ -n "$rel" ] || continue
    src="$src_root/$rel"
    dst="$dest_root/$rel"
    if [ ! -e "$dst" ]; then
      missing=$((missing + 1))
      echo "  missing  $sub/$rel"
      if [ "$CHECK" -eq 0 ]; then
        mkdir -p "${dst%/*}"
        read_file src_data "$src"
        printf '%s' "${src_data//$'\r'/}" >"$dst"
      fi
    else
      read_file src_data "$src"
      read_file dst_data "$dst"
      if [ "${src_data//$'\r'/}" = "$dst_data" ]; then
        same=$((same + 1))
        # Top-level files are named individually (they are the ones a reader looks for); the schema —
        # and scenario — trees are counted only, so the log stays readable as they grow.
        case "$rel" in
          */*) ;;
          *) echo "  ok       $sub/$rel" ;;
        esac
      else
        changed=$((changed + 1))
        echo "  changed  $sub/$rel"
        if [ "$CHECK" -eq 1 ]; then
          printf '%s' "${src_data//$'\r'/}" >"$NORM_TMP"
          diff -u "$NORM_TMP" "$dst" | sed 's/^/      /' || true
        else
          printf '%s' "${src_data//$'\r'/}" >"$dst"
        fi
      fi
    fi
  done <"$LIST_TMP"

  # 2) nothing here may be absent upstream (a stale or renamed vector/schema/pack).
  list_vendored "$sub" >"$LIST_TMP"
  while IFS= read -r rel; do
    [ -n "$rel" ] || continue
    if [ ! -e "$src_root/$rel" ]; then
      extra=$((extra + 1))
      echo "  extra    $sub/$rel (not in its source)"
    fi
  done <"$LIST_TMP"
}

# The same set, read from the snapshot instead of upstream (for the "extra" half). `protocol` sits at
# the snapshot root alongside the other subdirectories, so it is read shallow — a deep walk would
# report every other set as "extra".
list_vendored() { # $1 = spec subdir
  local sub="$1" root
  root="$(dirname "$(dest_for "$sub" 'x')")"
  (
    cd "$root" 2>/dev/null || return 0
    case "$sub" in
      protocol)
        find . -maxdepth 1 -type f \( -name '*-vector.json' -o -name 'wire-schema-registry*.json' \) -print
        find ./schemas -type f -name '*.json' -print 2>/dev/null
        ;;
      *)
        find . -type f -name '*.json' -print
        ;;
    esac
  ) | sed 's|^\./||' | sort -u
}

for sub in $SUBS; do
  sync_one "$sub"
done

drift=$((missing + changed + extra))
if [ "$CHECK" -eq 1 ]; then
  if [ "$drift" -ne 0 ]; then
    echo "::error::vendored snapshot drifted from its sources ($drift file(s)) — run scripts/sync-vectors.sh to refresh" >&2
    exit 1
  fi
  echo "vendored snapshot matches its sources ($same files, no drift)."
else
  echo "synced: $same unchanged, $changed changed, $missing missing, $extra extra."
  if [ "$drift" -eq 0 ]; then echo "snapshot already up to date."; fi
  if [ -n "$BUMP_TAG" ]; then
    echo ""
    echo "verify: pin $BUMP_TAG and the snapshot must agree — re-reading through --check"
    if ! "$SELF" --check --contract "$CONTRACT_DIR" --main "$MAIN_REPO_DIR"; then
      echo "bump failed verification: pin $BUMP_TAG is set but the snapshot does not match it; nothing was committed or pushed." >&2
      exit 1
    fi
    echo "bump complete: pin $BUMP_TAG, snapshot re-synced and verified. Nothing was committed, pushed, or tagged."
  fi
fi
