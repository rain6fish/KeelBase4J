#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# End-to-end demo: a change must carry the data already in the database, as one recorded migration.
#
#   1. install the modules (protocol + runtime + generator)
#   2. generate v1, build it, run it, insert a row, stop
#   3. apply the change → a NEW migration appears; the applied one is left untouched
#   4. rebuild, run again on the SAME database, and look for the row
#
# The assertions are chosen so that a schema-mutating setup cannot pass them: an applied migration
# that stays byte-identical is an artifact `ddl-auto=update` never produces, and a second run that
# rolls forward exactly one version — without re-running the baseline — is a recorded history, not
# a schema that was quietly re-derived.
#
# Exits non-zero if any expected outcome is missing.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

if [ -n "${JAVA_HOME:-}" ]; then PATH="$JAVA_HOME/bin:$PATH"; export PATH; fi

GEN_DIR="target/migration-demo"
MIGRATIONS="$GEN_DIR/src/main/resources/db/migration"
# An explicit PORT wins; without one, take the first free port in a small range. Several sessions share
# this workstation and the gate can run twice at once, so a fixed default let a second run fight the
# first for the port — the same collision the generated-app demo hit on 2027-01-01.
# 显式 PORT 优先；没给就取小区间里第一个空闲端口。这台机器有多个会话共用、门禁可能同时跑两份，
# 固定的默认端口会让第二份去抢第一份的 —— 与生成物 demo 在 2027-01-01 撞的是同一类。
if [ -z "${PORT:-}" ]; then
  for _port in $(seq 18082 18099); do
    netstat -ano 2>/dev/null | grep -q ":$_port .*LISTENING" || { PORT="$_port"; break; }
  done
  PORT="${PORT:-18082}"
fi
# One run of this demo per checkout at a time: `target/migration-demo` is a fixed directory inside the
# work tree, so a second concurrent run in the same checkout cannot clear it ("Device or resource
# busy") and dies on a tree where nothing is wrong. The lock waits; it never becomes a failed assertion.
# 同一检出同一时刻只跑一份：`target/migration-demo` 是工作树里的固定目录，同检出并发时第二份清不掉它
# （Device or resource busy），会在完好的树上直接死。锁只等待，不会把它变成断言失败。
LOCK_DIR="target/.migration-demo.lock"
# `target/` need not exist in a clean checkout (the release rehearsal cleans it): without the parent,
# `mkdir` fails with ENOENT and the loop below spins for five minutes before the demo even starts.
# 干净检出里 `target/` 可能不存在（发布彩排会清掉）：父目录缺失时 `mkdir` 报 ENOENT，下面的循环会
# 空转五分钟才开始干活。
mkdir -p "$(dirname "$LOCK_DIR")" 2>/dev/null || true
for _lock_try in $(seq 1 150); do
  mkdir "$LOCK_DIR" 2>/dev/null && break
  sleep 2
done
trap 'rmdir "$LOCK_DIR" 2>/dev/null || true' EXIT
BASE="http://localhost:$PORT/api/v1"

SECRET="${DELEGATION_SECRET:-cdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcd}"
mint() {
  mvn -q -B -pl keelbase4j-demo exec:java     -Dexec.mainClass=cn.com.keelbase.demo.DevToken     -Dexec.args="$1 $SECRET" 2>/dev/null | tail -1
}

fail=0
check() { # name expected actual — literal match: the expected strings contain JSON punctuation
  if printf '%s' "$3" | grep -qF "$2"; then echo "  ok   $1"; else echo "  FAIL $1 -- expected '$2' in: $3"; fail=1; fi
}
check_absent() { # name unexpected actual
  if printf '%s' "$3" | grep -qF "$2"; then echo "  FAIL $1 -- '$2' must not appear in: $3"; fail=1; else echo "  ok   $1"; fi
}

# Run the app from *inside* the generated project, so its file-backed database lands under that
# project's own data/ directory rather than in this repository.
start_app() { # log-file
  stop_app
  ( cd "$ROOT/$GEN_DIR" && exec java -jar "$(ls "$ROOT/$GEN_DIR"/target/*.jar | head -1)" \
      --server.port="$PORT" ) > "$1" 2>&1 &
  APP_PID=$!
  # The self-description, not the tool catalogue: the catalogue is an admin surface now, and a
  # readiness probe should ask a question any caller may ask.
  #
  # 探自述面、不是工具名录：名录现在是管理面，而就绪探针该问任何调用者都能问的问题。
  for _ in $(seq 1 60); do
    sleep 1
    curl -s -o /dev/null "$BASE/app/capabilities" && return 0
  done
  echo "  FAIL the generated app did not start"
  fail=1
  return 1
}

# Stop the app *and make sure it is gone*. Git Bash's `kill` cannot signal a native Windows process —
# it reports "no such process" and does nothing — so the app would keep running, holding the database
# and the port, and the next run's readiness probe would be answered by the stale process instead of
# the new one. Ask Windows which pid owns the port and terminate that.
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

echo "== 1/4 install the modules =="
mvn -q -B -DskipTests install

echo "== 2/4 generate v1, run it, put a row in =="
rm -rf "$GEN_DIR"
mvn -q -B -DskipTests -pl keelbase4j-generator compile exec:java \
  -Dexec.mainClass=cn.com.keelbase.gen.GeneratorMain -Dexec.args="$GEN_DIR"
mvn -q -B -f "$GEN_DIR/pom.xml" clean package -DskipTests
start_app "$ROOT/$GEN_DIR/run1.log" || exit 1

# This app verifies the frozen delegation token — the default identity adapter is the token one.
ALICE="$(mint alice)"
[ -n "$ALICE" ] || { echo "  FAIL could not mint a token" >&2; exit 1; }

LEGACY=$(curl -s -X POST "$BASE/customers" -H 'Content-Type: application/json' -H "Authorization: Bearer $ALICE" \
  -d '{"name":"Legacy Co","level":"low"}')
check "a row is in the database before the change" '"name":"Legacy Co"' "$LEGACY"
check_absent "and the column the change will add does not exist yet" '"tier"' "$LEGACY"
stop_app
cp "$MIGRATIONS/V1__crm_baseline.sql" "$GEN_DIR/v1.before"
# The conversation transcript (ADR-0013 D4) is pinned at V2 and written once, and the operations chain at
# V3 the same way. The change below must take the next version after *both* rather than collide with
# either — the numbering is part of what this checks.
cp "$MIGRATIONS/V2__add_conversations.sql" "$GEN_DIR/v2.before"
cp "$MIGRATIONS/V3__operation_audit_log.sql" "$GEN_DIR/v3.before"
cp "$MIGRATIONS/V4__governance_policy.sql" "$GEN_DIR/v4.before"

echo "== 3/4 apply the change =="
mvn -q -B -DskipTests -pl keelbase4j-generator compile exec:java \
  -Dexec.mainClass=cn.com.keelbase.gen.GeneratorMain -Dexec.args="$GEN_DIR changed"

if cmp -s "$GEN_DIR/v1.before" "$MIGRATIONS/V1__crm_baseline.sql"; then
  echo "  ok   the applied migration is byte-identical after the change"
else
  echo "  FAIL the change rewrote an applied migration"; fail=1
fi
if cmp -s "$GEN_DIR/v2.before" "$MIGRATIONS/V2__add_conversations.sql"; then
  echo "  ok   and the conversation migration pinned at V2 is untouched"
else
  echo "  FAIL the change rewrote the conversation migration"; fail=1
fi
if cmp -s "$GEN_DIR/v3.before" "$MIGRATIONS/V3__operation_audit_log.sql"; then
  echo "  ok   and the operations-chain migration pinned at V3 is untouched"
else
  echo "  FAIL the change rewrote the operations-chain migration"; fail=1
fi
if cmp -s "$GEN_DIR/v4.before" "$MIGRATIONS/V4__governance_policy.sql"; then
  echo "  ok   and the governance-policy migration pinned at V4 is untouched"
else
  echo "  FAIL the change rewrote the governance-policy migration"; fail=1
fi

# The baseline is V1, the transcript V2, the operations chain V3 and the policy V4, so the change is the
# next version after all four.
CHANGED="$(ls "$MIGRATIONS"/V5__*.sql 2>/dev/null | head -1 || true)"
if [ -n "$CHANGED" ]; then
  echo "  ok   the change generated a new migration ($(basename "$CHANGED"))"
else
  echo "  FAIL the change generated no migration"; fail=1
fi
ADDED="$(cat "$CHANGED" 2>/dev/null || true)"
check "it adds the new column" "ADD COLUMN tier" "$ADDED"
check_absent "and drops nothing" "DROP" "$ADDED"
check_absent "and re-creates nothing" "CREATE TABLE" "$ADDED"

echo "== 4/4 rebuild on the same database and look for the row =="
mvn -q -B -f "$GEN_DIR/pom.xml" clean package -DskipTests
start_app "$ROOT/$GEN_DIR/run2.log" || { stop_app; exit 1; }

AFTER=$(curl -s "$BASE/customers" -H "Authorization: Bearer $ALICE")
check "the row written before the change is still there" '"name":"Legacy Co"' "$AFTER"
check "and it now carries the added column" '"tier":null' "$AFTER"

RUN2_LOG="$(cat "$ROOT/$GEN_DIR/run2.log")"
check "the second run rolled forward one version" 'to version "5' "$RUN2_LOG"
check_absent "without re-running the baseline" '1 - crm baseline' "$RUN2_LOG"
stop_app

echo
if [ "$fail" -eq 0 ]; then echo "PASS — the change carried the data, as one recorded migration"; else echo "FAIL"; fi
exit "$fail"
