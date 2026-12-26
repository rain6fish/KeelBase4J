#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Create the release pages for a tag — the GitHub Release and the Gitee 发行版 — from the notes file
# committed with that tag. Nothing here creates, moves or deletes a tag, and nothing pushes anything.
#
#   bash scripts/release-pages.sh check  v0.1.24   # the notes file passes its format checks (run before tagging)
#   bash scripts/release-pages.sh github v0.1.24   # create the GitHub Release, or edit the one that exists
#   bash scripts/release-pages.sh gitee  v0.1.24   # create the Gitee release, or edit the one that exists
#   bash scripts/release-pages.sh verify v0.1.24   # read both pages back and compare them with the file
#   bash scripts/release-pages.sh --self-test      # the checks on synthetic notes files, no network
#
# The body and title come from `docs/releases/<tag>.md` — title on the first line, body between
# `<!-- body -->` and `<!-- /body -->`. The conventions is in `docs/releases/README.md`.
#
# Ordering is the workflow's job, not this script's: the pages are created only after Maven Central
# has accepted the artifacts (`needs: publish`), so a page cannot exist while the package does not.
#
# "Absent" is decided by what each provider actually returns, never by "the call failed":
#   GitHub — `gh api ... /releases/tags/<tag>` exits 1 with `HTTP 404` when there is no release;
#            any other failure is an error, not an absence.
#   Gitee  — `GET /releases/tags/<tag>` answers HTTP 200 with the body `null` when there is no
#            release; a present one is a JSON object. A failure to answer is an error.
#
# A POST is never retried blindly: a timeout leaves the outcome unknown, so the script re-reads the
# tag first and only retries when the page is still absent. GET and PATCH are safe to retry.
#
# Exit codes:
#   0   the step did what it was asked
#   1   a page could not be created, edited or verified
#   2   usage or environment (missing tool, missing repository name, missing notes markers)
#   78  `docs/releases/<tag>.md` is not in this checkout — the page has to be created by hand
#
# ── 中文 ──
# 为某个 tag 创建发布页——GitHub Release 与 Gitee 发行版——正文取自随该 tag 提交的 notes 文件。本脚本
# 不创建、不移动、不删除任何 tag，也不推送任何东西。
#
#   bash scripts/release-pages.sh check  v0.1.24   # notes 文件通过格式检查（打 tag 之前先跑）
#   bash scripts/release-pages.sh github v0.1.24   # 建 GitHub Release，已存在则改
#   bash scripts/release-pages.sh gitee  v0.1.24   # 建 Gitee 发行版，已存在则改
#   bash scripts/release-pages.sh verify v0.1.24   # 回读两页并与文件逐字比对
#   bash scripts/release-pages.sh --self-test      # 用合成的 notes 文件跑各项检查，不联网
#
# 标题与正文取自 `docs/releases/<tag>.md`——首行是标题，正文在 `<!-- body -->` 与 `<!-- /body -->`
# 之间。约定见 `docs/releases/README.md`。
#
# 先后顺序由工作流保证，不归本脚本管：页只在 Maven Central 接受构件之后才建（`needs: publish`），
# 所以页不可能先于包存在。
#
# 「查无」按各家真实返回判定，绝不按「调用失败」判定：
#   GitHub —— `gh api ... /releases/tags/<tag>` 无发行版时退出 1 并打印 `HTTP 404`；其它失败是错误，
#             不是查无。
#   Gitee  —— 无发行版时 `GET /releases/tags/<tag>` 回 HTTP 200 + 正文 `null`；存在时是 JSON 对象。
#             答不上来是错误。
#
# POST 绝不盲目重试：超时意味着结果未知，所以先按 tag 重读，仍查无时才重发。GET 与 PATCH 可放心重试。
#
# 退出码：
#   0   这一步做完了要求它做的事
#   1   某个页建不成、改不成或核不过
#   2   用法或环境有误（缺工具、缺仓库名、notes 标记缺失）
#   78  本次检出里没有 `docs/releases/<tag>.md`——这一页只能手工建
set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NOTES_DIR="${NOTES_DIR:-$ROOT/docs/releases}"
GITEE_REPO="${GITEE_REPO:-rain6fish/KeelBase4J}"
GITEE_API="https://gitee.com/api/v5/repos/$GITEE_REPO"
# A Windows Python writes stdout in the console code page; the pages are UTF-8. Pin it so a captured
# title is compared byte for byte with the notes file on any host.
#
# Windows 上的 Python 按控制台代码页写 stdout，而发布页是 UTF-8。钉住它，让捕获到的标题在任何机器上都
# 与 notes 文件逐字节比对。
export PYTHONIOENCODING="${PYTHONIOENCODING:-utf-8}"

TMP=""
cleanup() { [ -n "$TMP" ] && rm -rf "$TMP"; }
trap cleanup EXIT
new_tmp() { TMP="$(mktemp -d)"; }

error() {
  if [ "${GITHUB_ACTIONS:-}" = "true" ]; then echo "::error::$*"; else echo "error: $*" >&2; fi
}
warn() {
  if [ "${GITHUB_ACTIONS:-}" = "true" ]; then echo "::warning::$*"; else echo "warning: $*" >&2; fi
}

manual_hint() {
  cat <<'EOF'
Central is unaffected; only this page is missing. To create it by hand, use the commands in
handoff/p1-02-release-pages-2026-12-15.md §4 (Gitee) / §4 (GitHub), with the body extracted from
docs/releases/<tag>.md. Do not re-cut the tag.

Central 未受影响，缺的只是这一个页。手工创建的命令见 handoff/p1-02-release-pages-2026-12-15.md
§4（Gitee）与 §4（GitHub），正文取 docs/releases/<tag>.md 里标记之间的内容。不要重打 tag。
EOF
}

usage() {
  awk '/^#   bash scripts\/release-pages\.sh/ { on = 1 }
       on { sub(/^# ?/, ""); print; if (/--self-test/) exit }' "$0"
}

# Trailing blank lines are trimmed on both sides of every comparison: GitHub drops them from a release
# body and Gitee kept two extra ones on v0.1.23. The first difference anywhere else is a real one.
#
# 比对前两边都去掉行尾空行：GitHub 会把发行版正文末尾的空行去掉，而 Gitee 在 v0.1.23 上多留了两个。
# 其余位置上的第一处差异都是真差异。
normalize() {
  awk '{ sub(/\r$/, ""); lines[NR] = $0 }
       END { n = NR; while (n > 0 && lines[n] == "") n--; for (i = 1; i <= n; i++) print lines[i] }' "$1"
}

count_fffd() {
  LC_ALL=C grep -c $'\xef\xbf\xbd' "$1" 2>/dev/null || true
}

# Read the notes file into $TITLE and $TMP/body.md, then run every format check. Returns 78 when the
# file is not there, 2 when it is malformed, 0 when it is ready to publish.
#
# 把 notes 文件读进 $TITLE 与 $TMP/body.md，然后跑完全部格式检查。文件不在回 78，格式不对回 2，
# 可以发布回 0。
extract_notes() {
  local tag="$1" notes="$NOTES_DIR/$1.md" title hl zh fd fdz fffd
  if [ ! -f "$notes" ]; then
    error "docs/releases/$tag.md is not in this checkout — the release page cannot be built from it"
    manual_hint
    return 78
  fi
  title="$(head -n 1 "$notes" | tr -d '\r')"
  awk '/^<!-- body -->$/{f=1;next}/^<!-- \/body -->$/{f=0}f' "$notes" | sed 's/\r$//' > "$TMP/body.md"
  if [ ! -s "$TMP/body.md" ]; then
    error "$notes: no body between <!-- body --> and <!-- /body -->"
    return 2
  fi

  case "$title" in
    "$tag — "*) ;;
    *)
      error "$notes: the first line does not start with \"$tag — \": $title"
      return 2 ;;
  esac
  if ! printf '%s\n' "$title" | grep -Eq '^v[0-9]+\.[0-9]+\.[0-9]+ — .+ / .+$'; then
    error "$notes: the title is not the frozen shape \"vX.Y.Z — <English> / <中文>\": $title"
    return 2
  fi

  hl="$(grep -n -x 'Highlights' "$TMP/body.md" | head -n 1 | cut -d: -f1)"
  zh="$(grep -n -x '亮点' "$TMP/body.md" | head -n 1 | cut -d: -f1)"
  fd="$(grep -n '^Full details: ' "$TMP/body.md" | head -n 1 | cut -d: -f1)"
  fdz="$(grep -n '^完整详情：' "$TMP/body.md" | head -n 1 | cut -d: -f1)"
  if [ -z "$hl" ] || [ -z "$zh" ] || [ -z "$fd" ] || [ -z "$fdz" ]; then
    error "$notes: the body needs Highlights, 亮点, a 'Full details: ' line and a '完整详情：' line"
    return 2
  fi
  if [ "$hl" -ge "$zh" ] || [ "$fd" -ge "$zh" ] || [ "$fdz" -le "$zh" ]; then
    error "$notes: block order is wrong — the English block (Highlights, Full details) comes first, then the Chinese block (亮点, 完整详情)"
    return 2
  fi

  fffd="$(count_fffd "$TMP/body.md")"
  if [ "${fffd:-0}" != "0" ]; then
    error "$notes: the body contains U+FFFD ($fffd line(s)) — the text was decoded with the wrong charset"
    return 2
  fi
  fffd="$(printf '%s\n' "$title" > "$TMP/title.txt"; count_fffd "$TMP/title.txt")"
  if [ "${fffd:-0}" != "0" ]; then
    error "$notes: the title contains U+FFFD — the text was decoded with the wrong charset"
    return 2
  fi

  TITLE="$title"
  return 0
}

# `check` deliberately does not need the tag: it is meant to be run before the tag is cut. The steps
# that create or verify a page do, because the page must follow the tag that was actually pushed.
#
# `check` 有意不要求 tag 存在：它本就该在打 tag 之前跑。建页与核页那几步要求 tag 存在，因为页必须跟随
# 真正推送出去的那个 tag。
require_tag() {
  if ! git -C "$ROOT" rev-parse --verify --quiet "$1^{commit}" >/dev/null; then
    error "tag $1 does not resolve in this checkout (fetch tags: git fetch --tags)"
    return 2
  fi
}

github_repo() {
  if [ -n "${GITHUB_REPOSITORY:-}" ]; then
    printf '%s\n' "$GITHUB_REPOSITORY"
    return 0
  fi
  command -v gh >/dev/null 2>&1 || return 1
  gh repo view --json nameWithOwner --jq .nameWithOwner 2>/dev/null
}

# 0 = present, 44 = absent, 1 = the API did not answer at all. Only a literal 404 is an absence:
# `gh release view` exits non-zero for "not found" and for transport errors alike, and treating any
# non-zero as absent turns a network blip into a duplicate-create attempt.
#
# The sentinel is 44, not 404: a shell exit status is taken modulo 256, so `return 404` arrives in the
# caller as 148 and a `case 404)` never matches — which is exactly how the first v0.1.24 page run
# failed with no message. The HTTP status stays 404 in the log line; only the in-process code is 44.
#
# 0 = 存在，44 = 查无，1 = API 根本没答上来。只有字面 404 才算查无：`gh release view` 对「查无」和
# 「传输错误」都非零退出，把任何非零都当查无，等于把一次网络抖动变成一次重复创建。
#
# 哨兵值是 44 而不是 404：shell 退出码按 256 取模，`return 404` 到调用方手里变成 148，`case 404)`
# 永远匹配不上——v0.1.24 的发布页首次运行就是这样静默失败的。HTTP 状态在日志里仍是 404，只有进程内的
# 代码用 44。
gh_release_state() {
  local repo="$1" tag="$2" attempt=1
  while :; do
    if gh api --silent "repos/$repo/releases/tags/$tag" 2>"$TMP/gh.err"; then
      return 0
    fi
    grep -q 'HTTP 404' "$TMP/gh.err" && return 44
    if [ "$attempt" -ge 3 ]; then
      error "GitHub API did not answer for $tag: $(cat "$TMP/gh.err")"
      return 1
    fi
    attempt=$((attempt + 1))
    sleep 5
  done
}

cmd_github() {
  local tag="$1" repo rc
  repo="$(github_repo)" || { error "cannot tell which GitHub repository this is (set GITHUB_REPOSITORY)"; return 2; }
  extract_notes "$tag" || return $?
  require_tag "$tag" || return $?
  gh_release_state "$repo" "$tag"; rc=$?
  case "$rc" in
    0)
      retry 3 5 gh release edit "$tag" --title "$TITLE" --notes-file "$TMP/body.md" || {
        error "GitHub release $tag exists but could not be edited"; return 1; }
      echo "GitHub release $tag: body edited"
      ;;
    44)
      # `--verify-tag` refuses to invent a tag. No `--target`: the release follows the pushed tag, so
      # the tagged commit is not touched.
      #
      # `--verify-tag` 拒绝凭空造 tag。不传 `--target`：发行版跟随已推送的 tag，tagged 提交不会被碰。
      gh release create "$tag" --verify-tag --title "$TITLE" --notes-file "$TMP/body.md" || {
        error "GitHub release $tag could not be created (if it now exists, re-run this job — the next run edits it)"
        return 1; }
      echo "GitHub release $tag: created"
      ;;
    *) return 1 ;;
  esac
}

gitee_get() {
  curl -fsS --retry 5 --retry-delay 5 --retry-all-errors --max-time 30 \
    -H 'Accept: application/json' "$GITEE_API/releases/tags/$1"
}

# The id of a release object on stdin, empty for `null`. `null` is Gitee's "no release carries this
# tag" answer with HTTP 200 — not an authentication result.
#
# 从 stdin 的发行版对象取 id，`null` 时为空。`null` 是 Gitee「没有发行版带这个 tag」的答案，HTTP
# 仍然是 200——不是认证结果。
gitee_id() {
  "$PY" -c 'import json,sys
d = json.load(sys.stdin)
print("" if d is None else d.get("id", ""))'
}

# `python3` on a Windows checkout can be the Microsoft Store stub, which exists but cannot run. Pick
# the first interpreter that actually executes rather than the first name that resolves.
#
# Windows 检出上的 `python3` 可能是 Microsoft Store 的占位程序：它存在，但跑不起来。这里选第一个真能
# 执行的解释器，而不是第一个能解析到名字的。
have_python() {
  local p
  for p in ${PYTHON:-} python3 python; do
    [ -n "$p" ] || continue
    if command -v "$p" >/dev/null 2>&1 && "$p" -c 'import json' >/dev/null 2>&1; then
      printf '%s\n' "$p"
      return 0
    fi
  done
  return 1
}

cmd_gitee() {
  local tag="$1" id code peeled resp
  PY="$(have_python)" || { error "python3 is required for the Gitee steps"; return 2; }
  if [ -z "${GITEE_TOKEN:-}" ]; then
    error "GITEE_TOKEN is empty: add the repository secret (Gitee personal access token, scope projects) and re-run this job"
    manual_hint
    return 1
  fi
  extract_notes "$tag" || return $?
  require_tag "$tag" || return $?
  # Send the title through a UTF-8 file: curl on Windows encodes inline non-ASCII arguments as ANSI
  # (GBK), which corrupts the page with U+FFFD. The body already goes through a file for the same
  # reason.
  #
  # 标题经 UTF-8 文件发送：Windows 上的 curl 会把内联的非 ASCII 参数按 ANSI（GBK）编码，页面因此出现
  # U+FFFD。正文本来就因为同样的原因走文件。
  printf '%s' "$TITLE" > "$TMP/name.txt"

  resp="$(gitee_get "$tag")" || { error "Gitee API did not answer for $tag"; return 1; }
  id="$(printf '%s' "$resp" | gitee_id | tr -d '\r')" || { error "Gitee answered with something that is not JSON"; return 1; }

  peeled="$(git -C "$ROOT" rev-parse "$tag^{commit}")"
  if [ -n "$id" ]; then
    # Gitee requires tag_name and target_commitish on a PATCH; without them it answers HTTP 400 and an
    # existing page can never be edited. They carry the tag's own peeled commit, so the tag cannot move.
    # PATCH is idempotent, so it is retried.
    #
    # Gitee 的 PATCH 要求带 tag_name 与 target_commitish；缺了会返回 HTTP 400，已有页面就永远改不了。
    # 这两个值取该 tag 自己的 peeled 提交，tag 不会移动。PATCH 幂等，故可重试。
    code="$(curl -sS --retry 5 --retry-delay 5 --retry-all-errors --max-time 30 \
              -o "$TMP/patch.json" -w '%{http_code}' -X PATCH "$GITEE_API/releases/$id" \
              --data-urlencode "access_token=$GITEE_TOKEN" \
              --data-urlencode "tag_name=$tag" \
              --data-urlencode "target_commitish=$peeled" \
              --data-urlencode "name@$TMP/name.txt" \
              --data-urlencode "body@$TMP/body.md")" || true
    case "$code" in
      2*) echo "Gitee release $tag: body edited (id $id)" ;;
      401 | 403)
        error "Gitee rejected the token (HTTP $code) — it has expired or lacks the projects scope"
        manual_hint
        return 1 ;;
      *) error "Gitee PATCH for $tag failed (HTTP ${code:-none})"; return 1 ;;
    esac
    return 0
  fi

  # POST is not retried: a timeout leaves the outcome unknown. Re-read the tag, and only send again
  # when it is still absent — a blind retry is how a duplicate page would be created.
  #
  # POST 不重试：超时意味着结果未知。先按 tag 重读，仍查无时才重发——盲目重试正是造出重复页的路子。
  code="$(curl -sS -o "$TMP/post.json" -w '%{http_code}' --max-time 30 \
            -X POST "$GITEE_API/releases" \
            --data-urlencode "access_token=$GITEE_TOKEN" \
            --data-urlencode "tag_name=$tag" \
            --data-urlencode "name@$TMP/name.txt" \
            --data-urlencode "body@$TMP/body.md" \
            --data-urlencode "target_commitish=$peeled" \
            --data-urlencode "prerelease=false")" || true
  case "$code" in
    2*) echo "Gitee release $tag: created (target $peeled)"; return 0 ;;
    401 | 403)
      error "Gitee rejected the token (HTTP $code) — it has expired or lacks the projects scope"
      manual_hint
      return 1 ;;
  esac
  resp="$(gitee_get "$tag")" || { error "Gitee POST failed (HTTP ${code:-none}) and the page is unreadable"; return 1; }
  id="$(printf '%s' "$resp" | gitee_id | tr -d '\r')" || id=""
  if [ -n "$id" ]; then
    warn "Gitee POST answered HTTP ${code:-none} but the page exists (id $id) — not sending again"
    return 0
  fi
  error "Gitee POST failed (HTTP ${code:-none}) and the page is still absent"
  return 1
}

cmd_verify() {
  local tag="$1" repo peeled remote_type remote_sha local_sha gh_name gitee_out gitee_name gitee_target fffd
  repo="$(github_repo)" || { error "cannot tell which GitHub repository this is (set GITHUB_REPOSITORY)"; return 2; }
  PY="$(have_python)" || { error "python3 is required for the Gitee steps"; return 2; }
  extract_notes "$tag" || return $?
  require_tag "$tag" || return $?
  peeled="$(git -C "$ROOT" rev-parse "$tag^{commit}")"

  retry 3 5 gh api "repos/$repo/releases/tags/$tag" --jq .body > "$TMP/gh-body.md" || {
    error "GitHub release $tag cannot be read back"; return 1; }
  gh_name="$(retry 3 5 gh api "repos/$repo/releases/tags/$tag" --jq .name)" || gh_name=""
  remote_type="$(retry 3 5 gh api "repos/$repo/git/ref/tags/$tag" --jq .object.type)" || remote_type=""
  remote_sha="$(retry 3 5 gh api "repos/$repo/git/ref/tags/$tag" --jq .object.sha)" || remote_sha=""
  if [ "$remote_type" = "tag" ]; then
    remote_sha="$(retry 3 5 gh api "repos/$repo/git/tags/$remote_sha" --jq .object.sha)" || remote_sha=""
  fi

  # Compare the commit each side peels to, not the tag object: actions/checkout@v5 (fetch-tags: false)
  # rewrites the local refs/tags/<tag> to point at the commit, so `git rev-parse <tag>` stops being the
  # annotated tag object the API reports.
  #
  # 比两侧 peel 之后的提交，不比 tag 对象：actions/checkout@v5（fetch-tags: false）会把本地
  # refs/tags/<tag> 改写成指向提交，`git rev-parse <tag>` 于是不再是 API 报出的附注 tag 对象。
  local_sha="$(git -C "$ROOT" rev-parse "$tag^{commit}")"
  if [ -z "$remote_sha" ] || [ "$local_sha" != "$remote_sha" ]; then
    error "GitHub tag $tag does not point at the commit this checkout has — the tag moved"
    return 1
  fi
  if [ "$gh_name" != "$TITLE" ]; then
    error "GitHub page title differs from the notes file: $gh_name"
    return 1
  fi
  normalize "$TMP/gh-body.md" > "$TMP/gh-body.norm"
  normalize "$TMP/body.md" > "$TMP/body.norm"
  if ! cmp -s "$TMP/gh-body.norm" "$TMP/body.norm"; then
    error "GitHub page body differs from docs/releases/$tag.md"
    diff -u "$TMP/body.norm" "$TMP/gh-body.norm" >&2 || true
    return 1
  fi
  fffd="$(count_fffd "$TMP/gh-body.md")"
  [ "${fffd:-0}" = "0" ] || { error "GitHub page body contains U+FFFD"; return 1; }

  gitee_get "$tag" > "$TMP/gitee.json" || { error "Gitee page $tag cannot be read back"; return 1; }
  gitee_out="$("$PY" - "$TMP/gitee.json" "$TMP/gitee-body.md" <<'PY'
import json, sys
with open(sys.argv[1], encoding='utf-8') as f:
    d = json.load(f)
if d is None:
    sys.exit('the Gitee page is absent')
with open(sys.argv[2], 'w', encoding='utf-8', newline='\n') as f:
    f.write(d.get('body') or '')
print(d.get('name') or '')
print(d.get('target_commitish') or '')
PY
)" || { error "Gitee page $tag cannot be read back"; return 1; }
  gitee_name="$(printf '%s\n' "$gitee_out" | sed -n '1p' | tr -d '\r')"
  gitee_target="$(printf '%s\n' "$gitee_out" | sed -n '2p' | tr -d '\r')"

  if [ "$gitee_target" != "$peeled" ]; then
    error "Gitee page target is $gitee_target, expected the tag's commit $peeled"
    return 1
  fi
  if [ "$gitee_name" != "$TITLE" ]; then
    error "Gitee page title differs from the notes file: $gitee_name"
    return 1
  fi
  normalize "$TMP/gitee-body.md" > "$TMP/gitee-body.norm"
  if ! cmp -s "$TMP/gitee-body.norm" "$TMP/body.norm"; then
    error "Gitee page body differs from docs/releases/$tag.md"
    diff -u "$TMP/body.norm" "$TMP/gitee-body.norm" >&2 || true
    return 1
  fi
  fffd="$(count_fffd "$TMP/gitee-body.md")"
  [ "${fffd:-0}" = "0" ] || { error "Gitee page body contains U+FFFD"; return 1; }

  echo "both pages carry docs/releases/$tag.md verbatim; tag $tag still points at commit $(git -C "$ROOT" rev-parse "$tag^{commit}")"
}

retry() { # attempts, delay-seconds, command...
  local attempts="$1" delay="$2" i=1
  shift 2
  while :; do
    "$@" && return 0
    [ "$i" -ge "$attempts" ] && return 1
    i=$((i + 1))
    sleep "$delay"
  done
}

self_test() {
  local failures=0 tmp tag=v0.1.23 status
  tmp="$(mktemp -d)"
  trap "rm -rf '$tmp'" EXIT

  good() {
    cat <<'EOF'
v0.1.23 — English title / 中文标题
<!-- body -->
Highlights

* one

Also

* two

Full details: [CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.23/CHANGELOG.md)

亮点

* 一

其它

* 二

完整详情：[CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.23/CHANGELOG.md)
<!-- /body -->
EOF
  }

  expect_rc() { # label, wanted, actual
    if [ "$3" = "$2" ]; then
      echo "  ok   $1 (exit $3)"
    else
      echo "  FAIL $1 (exit $3, wanted $2)" >&2
      failures=$((failures + 1))
    fi
  }

  run() { # notes-dir, tag
    NOTES_DIR="$tmp/$1" bash "$ROOT/scripts/release-pages.sh" check "$2" >/dev/null 2>&1
  }

  echo "self-test: the notes-file checks, no network"

  mkdir -p "$tmp/good"; good > "$tmp/good/$tag.md"
  run good "$tag"; expect_rc "a well-formed notes file" 0 $?

  mkdir -p "$tmp/missing"
  run missing "$tag"; expect_rc "no notes file" 78 $?

  mkdir -p "$tmp/notitle"; good | tail -n +2 | { echo 'v0.1.23 — no second language'; cat; } > "$tmp/notitle/$tag.md"
  run notitle "$tag"; expect_rc "a title with no Chinese half" 2 $?

  mkdir -p "$tmp/wrongtag"; good | sed '1s/^v0\.1\.23/v0.1.22/' > "$tmp/wrongtag/$tag.md"
  run wrongtag "$tag"; expect_rc "a title naming another version" 2 $?

  mkdir -p "$tmp/nomarker"; good | sed '/^<!-- body -->$/d' > "$tmp/nomarker/$tag.md"
  run nomarker "$tag"; expect_rc "no body markers" 2 $?

  mkdir -p "$tmp/nolight"; good | sed '/^亮点$/d' > "$tmp/nolight/$tag.md"
  run nolight "$tag"; expect_rc "no Chinese block marker" 2 $?

  mkdir -p "$tmp/reversed"
  sed -e '/^Highlights$/d' -e 's/^亮点$/亮点\n\nHighlights/' "$tmp/good/$tag.md" > "$tmp/reversed/$tag.md"
  run reversed "$tag"; expect_rc "the Chinese block before the English one" 2 $?

  mkdir -p "$tmp/fffd"; good | sed 's/English title/English \xef\xbf\xbdtitle/' > "$tmp/fffd/$tag.md"
  run fffd "$tag"; expect_rc "U+FFFD in the title" 2 $?

  mkdir -p "$tmp/nofull"; good | sed '/^完整详情：/d' > "$tmp/nofull/$tag.md"
  run nofull "$tag"; expect_rc "no 完整详情 line" 2 $?

  # `check` is run before the tag exists, so a missing tag is not its business; the github, gitee and
  # verify subcommands are the ones that require it.
  #
  # `check` 在 tag 存在之前就要能跑，所以 tag 缺失不归它管；要求 tag 存在的是 github、gitee、verify
  # 那三个子命令。
  NOTES_DIR="$tmp/good" bash "$ROOT/scripts/release-pages.sh" check "$tag" >/dev/null 2>&1
  expect_rc "check works whether or not the tag is cut yet" 0 $?

  if [ "$failures" -gt 0 ]; then
    echo "self-test: $failures case(s) failed" >&2
    return 1
  fi
  echo "self-test: all cases passed"
}

main() {
  local cmd="${1:-}"
  case "$cmd" in
    --self-test) self_test; return $? ;;
    -h | --help) usage; return 0 ;;
  esac
  if [ $# -lt 2 ]; then
    usage >&2
    return 2
  fi
  local tag="$2"
  case "$tag" in
    v[0-9]*.[0-9]*.[0-9]*) ;;
    *) error "not a release tag: $tag"; return 2 ;;
  esac
  new_tmp
  case "$cmd" in
    check) extract_notes "$tag" && echo "docs/releases/$tag.md passes the format checks" ;;
    github) cmd_github "$tag" ;;
    gitee) cmd_gitee "$tag" ;;
    verify) cmd_verify "$tag" ;;
    *) usage >&2; return 2 ;;
  esac
}

main "$@"
