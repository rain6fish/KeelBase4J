#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# S5 demo — changeability: a change request flows semantic -> code -> app, regeneration preserves
# hand-written code, and the new rule is enforced at runtime.
#
#   1. install the modules (protocol + runtime + generator)
#   2. generate v1, then simulate a developer hand-edit OUTSIDE the user-code region
#   3. apply the change request and regenerate into the SAME directory
#   4. assert the new field is present AND the hand edit survived
#   5. build + run; assert the new rule: a regular user is denied, a manager is allowed
#
# The edit is placed outside the marker block deliberately: that is the edit the old
# marker-splicing mechanism silently discarded, so the assertion only passes if regeneration
# really merges.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

if [ -n "${JAVA_HOME:-}" ]; then
  # Accept Windows-style JAVA_HOME (C:\x or C:/x) under Git Bash: normalize to a POSIX path.
  JH="${JAVA_HOME//\\//}"
  if [[ "$JH" =~ ^([A-Za-z]):/ ]]; then JH="/${BASH_REMATCH[1],,}${JH:2}"; fi
  PATH="$JH/bin:$PATH"; export PATH
fi

GEN_DIR="target/s5-demo"
# An explicit PORT wins; without one, take the first free port in a small range. Several sessions share
# this workstation and the gate can run twice at once, so a fixed default let a second run fight the
# first for the port — the same collision the generated-app demo hit on 2027-01-01.
# 显式 PORT 优先；没给就取小区间里第一个空闲端口。这台机器有多个会话共用、门禁可能同时跑两份，
# 固定的默认端口会让第二份去抢第一份的 —— 与生成物 demo 在 2027-01-01 撞的是同一类。
if [ -z "${PORT:-}" ]; then
  for _port in $(seq 18081 18099); do
    netstat -ano 2>/dev/null | grep -q ":$_port .*LISTENING" || { PORT="$_port"; break; }
  done
  PORT="${PORT:-18081}"
fi
# One run of this demo per checkout at a time: `target/s5-demo` is a fixed directory inside the work
# tree, so a second concurrent run in the same checkout cannot clear it ("Device or resource busy") and
# dies on a tree where nothing is wrong. The lock waits; it never becomes a failed assertion.
# 同一检出同一时刻只跑一份：`target/s5-demo` 是工作树里的固定目录，同检出并发时第二份清不掉它
# （Device or resource busy），会在完好的树上直接死。锁只等待，不会把它变成断言失败。
LOCK_DIR="target/.s5-demo.lock"
# `target/` need not exist in a clean checkout (the release rehearsal cleans it): without the parent,
# `mkdir` fails with ENOENT and the loop below spins for five minutes before the demo even starts.
# 干净检出里 `target/` 可能不存在（发布彩排会清掉）：父目录缺失时 `mkdir` 报 ENOENT，下面的循环会
# 空转五分钟才开始干活。
mkdir -p "$(dirname "$LOCK_DIR")" 2>/dev/null || true
for _lock_try in $(seq 1 150); do
  mkdir "$LOCK_DIR" 2>/dev/null && break
  sleep 2
done
# Released from here on, not only from the final trap: a failure before the app is started would leave
# the lock behind and make the next run wait five minutes for nothing.
# 从这一刻起就挂上释放，而不只在最后那道 trap：应用还没起就失败的话，锁会被留下，让下一次白等五分钟。
trap 'rmdir "$LOCK_DIR" 2>/dev/null || true' EXIT
BASE="http://localhost:$PORT/api/v1"

SECRET="${DELEGATION_SECRET:-cdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcd}"
mint() {
  mvn -q -B -pl keelbase4j-demo exec:java \
    -Dexec.mainClass=cn.com.keelbase.demo.DevToken \
    -Dexec.args="$1 $SECRET" 2>/dev/null | tail -1
}
ENTITY="$GEN_DIR/src/main/java/com/example/crm/domain/Customer.java"

echo "== 1/5 install the modules =="
mvn -q -B -DskipTests install

echo "== 2/5 generate v1 + developer hand-edit =="
rm -rf "$GEN_DIR"
mvn -q -B -DskipTests -pl keelbase4j-generator compile exec:java \
  -Dexec.mainClass=cn.com.keelbase.gen.GeneratorMain -Dexec.args="$GEN_DIR"
sed -i 's#^public class Customer {#public class Customer {\n\n    /** Hand-written, deliberately outside the user-code block. */\n    public String displayName() { return getName(); }#' "$ENTITY"

echo "== 3/5 apply the change request and regenerate =="
mvn -q -B -DskipTests -pl keelbase4j-generator compile exec:java \
  -Dexec.mainClass=cn.com.keelbase.gen.GeneratorMain -Dexec.args="$GEN_DIR changed"

fail=0
check() { # name expected actual — literal match: the expected strings contain JSON punctuation
  if printf '%s' "$3" | grep -qF "$2"; then echo "  ok   $1"; else echo "  FAIL $1 -- expected '$2' in: $3"; fail=1; fi; }

echo "== 4/5 regeneration outcome =="
check "new field 'tier' present" "tier" "$(cat "$ENTITY")"
check "hand-written code outside the marker block survives" "displayName" "$(cat "$ENTITY")"
check "and it is still outside the marker block" "Hand-written, deliberately outside" "$(cat "$ENTITY")"

echo "== 5/5 build, run, enforce the new rule =="
mvn -q -B -f "$GEN_DIR/pom.xml" clean package -DskipTests
JAR="$(ls "$ROOT/$GEN_DIR"/target/*.jar | head -1)"
# Stop the app *and make sure it is gone*: Git Bash's `kill` cannot signal a native Windows process,
# so it would outlive the script holding the port and the database. Ask Windows which pid owns the
# port and terminate that.
stop_app() {
  kill "${APP_PID:-}" 2>/dev/null || true
  # No `| head -1` here on purpose: under `set -o pipefail` the SIGPIPE it causes can make the whole
  # pipeline report failure, which would exit the script in the middle of cleanup.
  local owner=""
  owner="$(netstat -ano 2>/dev/null | awk -v p=":$PORT " 'index($0,p) && /LISTENING/ {print $NF; exit}')" || owner=""
  if [ -n "$owner" ] && command -v taskkill >/dev/null 2>&1; then
    taskkill //PID "$owner" //F >/dev/null 2>&1 || true
  fi
  wait "${APP_PID:-}" 2>/dev/null || true
  local attempt
  for attempt in $(seq 1 20); do
    if netstat -ano 2>/dev/null | grep -q ":$PORT .*LISTENING"; then
      sleep 1
    else
      break
    fi
  done
}
stop_app
# Run from inside the generated project: its database is file-backed and belongs to the project.
( cd "$ROOT/$GEN_DIR" && exec java -jar "$JAR" --server.port="$PORT" ) > "$ROOT/$GEN_DIR/app.log" 2>&1 &
APP_PID=$!
trap 'stop_app; rmdir "$LOCK_DIR" 2>/dev/null || true' EXIT
# Probing the self-description, not the tool catalogue: the catalogue is an admin surface now (a plain
# caller is refused), and a readiness probe should ask a question any caller may ask.
#
# 探的是**自述面**、不是工具名录：名录现在是管理面（普通调用者会被拒），而就绪探针该问的是**任何调用者都可以问**的问题。
for _ in $(seq 1 60); do sleep 1; curl -s -o /dev/null "$BASE/app/capabilities" && break; done

# The generated app verifies the frozen delegation token; carol is a manager because its directory says so.
ALICE="$(mint alice)"
BOB="$(mint bob)"
CAROL="$(mint carol)"
if [ -z "$ALICE" ] || [ -z "$BOB" ] || [ -z "$CAROL" ]; then
  echo "  FAIL could not mint tokens" >&2
  exit 1
fi

ID=$(curl -s -X POST "$BASE/customers" -H 'Content-Type: application/json' -H "Authorization: Bearer $ALICE" \
  -d '{"name":"Acme","level":"low"}' | sed -n 's/.*"id":\([0-9]*\).*/\1/p' | head -1)
echo "   created customer id=$ID"

USER_PATCH=$(curl -s -o /dev/null -w '%{http_code}' -X PATCH "$BASE/customers/$ID" \
  -H 'Content-Type: application/json' -H "Authorization: Bearer $BOB" \
  -d '{"tier":"gold"}')
check "regular user is denied (403)" "403" "$USER_PATCH"

MGR_PATCH=$(curl -s -X PATCH "$BASE/customers/$ID" -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $CAROL" -d '{"tier":"gold"}')
check "manager is allowed and the field changes" '"tier":"gold"' "$MGR_PATCH"

# Why the 403 above happened is now observable rather than inferred: the spec's policy reaches the
# caller as contract data. A hardcoded role check could not produce either of these answers.
BOB_PERMS=$(curl -s "$BASE/auth/me/permissions" -H "Authorization: Bearer $BOB")
check "the user's Customer capability excludes update" \
  '"subject":"Customer","scope":"own","actions":["create","read","delete"]' "$BOB_PERMS"
CAROL_PERMS=$(curl -s "$BASE/auth/me/permissions" -H "Authorization: Bearer $CAROL")
check "the manager's capability is unrestricted" '"subject":"all","scope":"all"' "$CAROL_PERMS"

if grep -qE "Exception" "$GEN_DIR/app.log"; then echo "  FAIL runtime exception in app.log"; fail=1; fi

echo
if [ "$fail" -eq 0 ]; then echo "PASS — change applied, hand edit preserved, rule enforced"; else echo "FAIL"; fi
exit "$fail"
