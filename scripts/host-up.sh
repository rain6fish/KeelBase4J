#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# One command: from a clean checkout to a Java host that answers `/app/capabilities` 200, and then the
# four real-stack gates that W12 moved onto the product surface.
#
# The host is the KeelBase-Vue-Pro checkout (the yudao application that embeds this runtime), not the
# demo application inside this repository. The wrapper only sequences the host's own scripts:
# `bootstrap-gates-datastore.sh` (upstream schema + every `load` line of `seed-manifest.txt` + the bpm
# and fms DDL the gates need) and `run-server.sh` (JDK 25, Flyway baseline, the runtime pin check),
# then adds the health wait, the four gate runs, a pid file and a readings file. It changes no product
# code in either repository, does not touch `~/.m2`, does not push, and does not build the console UI.
#
#   bash scripts/host-up.sh                    # datastore + jar + host, wait for 200
#   bash scripts/host-up.sh --gates            # the same, then the four W12 gates
#   bash scripts/host-up.sh --rebuild --gates  # rebuild the jar from the current checkout first
#   bash scripts/host-up.sh status
#   bash scripts/host-up.sh down               # stop the host this script started
#   bash scripts/host-up.sh down --datastore   # also remove the gates datastore containers it created
#
# The host checkout is resolved from `KEELBASE_VUEPRO_DIR`, then from this repository's sibling
# `../KeelBase-Vue-Pro`. All ports, container names and the database name are inputs with defaults
# chosen to avoid this machine's reserved ranges (see the variables below).
#
# Logs and readings: `target/host-up/` (or `HOST_UP_STATE`); nothing here is tracked by git.
#
# —— 中文 ——
#
# 一条命令：从干净检出到 Java 宿主答 `/app/capabilities` 200，再跑 W12 改走产品面的四道真栈门禁。
#
# 宿主是 KeelBase-Vue-Pro 检出（嵌入本运行时的 yudao 应用），不是本仓里的 demo 应用。包装只串起宿主
# 自己的脚本：`bootstrap-gates-datastore.sh`（上游 schema + `seed-manifest.txt` 的全部 `load` 行 +
# 门禁需要的 bpm 与 fms 建表）与 `run-server.sh`（JDK 25、Flyway baseline、运行时 pin 核对），再加健康
# 等待、四道门、pid 文件与读数文件。它不改任何一仓的产品代码、不碰 `~/.m2`、不推送、不构建控制台界面。
#
#   bash scripts/host-up.sh                    # 数据存储 + jar + 宿主，等 200
#   bash scripts/host-up.sh --gates            # 同上，再跑 W12 的四道门
#   bash scripts/host-up.sh --rebuild --gates  # 先从当前检出重建 jar，再起栈跑门
#   bash scripts/host-up.sh status
#   bash scripts/host-up.sh down               # 只停本脚本起的宿主
#   bash scripts/host-up.sh down --datastore   # 连同本脚本建的 gates 数据存储容器一起删
#
# 宿主检出先取 `KEELBASE_VUEPRO_DIR`，再取本仓旁的 `../KeelBase-Vue-Pro`。所有端口、容器名与库名都是输入，
# 默认值避开本机保留段（见下面各变量）。
#
# 日志与读数在 `target/host-up/`（或 `HOST_UP_STATE`）；这里没有东西进版本控制。
set -uo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"

HOST_REPO="${KEELBASE_VUEPRO_DIR:-$ROOT/../KeelBase-Vue-Pro}"
STATE="${HOST_UP_STATE:-$ROOT/target/host-up}"

# The host port and the gates datastore's ports. 48191 is what the host's own `dev-up.sh` uses, and
# 39871/39872 are `bootstrap-gates-datastore.sh`'s defaults; neither sits in this machine's excluded
# ranges. Override them rather than editing this file.
# 宿主端口与 gates 数据存储的端口。48191 是宿主自己 `dev-up.sh` 的默认，39871/39872 是
# `bootstrap-gates-datastore.sh` 的默认；都不在本机排除段里。要换就在环境里换，不要改本文件。
HOST_PORT="${HOST_PORT:-48191}"
GATES_PG_CONTAINER="${GATES_PG_CONTAINER:-gates-pg}"
GATES_REDIS_CONTAINER="${GATES_REDIS_CONTAINER:-gates-redis}"
GATES_PG_PORT="${GATES_PG_PORT:-39871}"
GATES_REDIS_PORT="${GATES_REDIS_PORT:-39872}"
GATES_DB="${GATES_DB:-gates}"
GATES_PG_USER="${GATES_PG_USER:-root}"
GATES_PG_PASSWORD="${GATES_PG_PASSWORD:-password}"
WAIT_SECONDS="${WAIT_SECONDS:-420}"

JAR="$HOST_REPO/yudao-server/target/yudao-server.jar"
PID_FILE="$STATE/server.pid"
UP_LOG="$STATE/up.log"
READINGS="$STATE/readings.txt"
HEALTH_PATH="/app/capabilities"

GATES=(
  run-generated-module-scenarios.mjs
  run-crm-customer-scenarios.mjs
  run-bpm-oa-leave-scenarios.mjs
  run-fms-voucher-scenarios.mjs
)

CMD=up
if [ $# -gt 0 ]; then
  case "$1" in
    up|status|down) CMD="$1"; shift ;;
    --*) : ;;
    *)
      echo "unknown command: $1 (accepts up / status / down)" >&2
      exit 2
      ;;
  esac
fi
REBUILD=0
RUN_GATES=0
DATASTORE_DOWN=0
for arg in "$@"; do
  case "$arg" in
    --rebuild) REBUILD=1 ;;
    --gates) RUN_GATES=1 ;;
    --datastore) DATASTORE_DOWN=1 ;;
    -h|--help) sed -n '2,/^set -uo/{/^set -uo/!p}' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "unknown argument: $arg (accepts --rebuild / --gates / --datastore / --help)" >&2; exit 2 ;;
  esac
done

mkdir -p "$STATE"

log() { printf '%s %s\n' "$(date '+%H:%M:%S')" "$*" | tee -a "$UP_LOG"; }
record() {
  if [ $# -eq 1 ]; then printf '%s\n' "$1" >> "$READINGS"
  else printf '%s=%s\n' "$1" "$2" >> "$READINGS"; fi
}
http_code() { curl -s -m 2 -o /dev/null -w '%{http_code}' "http://127.0.0.1:$HOST_PORT$HEALTH_PATH" 2>/dev/null; }
pid_alive() { [ -f "$PID_FILE" ] && kill -0 "$(cat "$PID_FILE")" 2>/dev/null; }
process_command() { # pid
  if [ -r "/proc/$1/cmdline" ]; then tr '\000' ' ' < "/proc/$1/cmdline"; return 0; fi
  ps -p "$1" -o args= 2>/dev/null
}
pid_owned() { # the recorded pid is alive and its command line is this stack's
  local pid cmd
  pid="$(cat "$PID_FILE" 2>/dev/null)" || return 1
  kill -0 "$pid" 2>/dev/null || return 1
  cmd="$(process_command "$pid")"
  # An unreadable command line keeps the conservative behaviour: treat it as ours.
  # 命令行读不到时沿用保守行为：当作本栈。
  [ -z "$cmd" ] && return 0
  case "$cmd" in
    *yudao-server.jar*|*run-server.sh*) return 0 ;;
    *) return 1 ;;
  esac
}
port_busy() { # port
  netstat -ano 2>/dev/null | awk -v p=":$1 " 'index($0, p) && /LISTENING/ { found=1 } END { exit !found }'
}

header() {
  {
    echo "== $(date -u +%Y-%m-%dT%H:%M:%SZ) $1 =="
    echo "keelbase4j=$(git -C "$ROOT" rev-parse HEAD 2>/dev/null)"
    echo "host-repo=$(git -C "$HOST_REPO" rev-parse HEAD 2>/dev/null)"
    echo "host-dirty=$(git -C "$HOST_REPO" status --porcelain 2>/dev/null | wc -l | tr -d ' ')"
    echo "host-port=$HOST_PORT"
  } >> "$READINGS"
}

preflight() {
  local missing="" c
  for c in docker curl node unzip; do
    command -v "$c" >/dev/null 2>&1 || missing="$missing $c"
  done
  if [ -n "$missing" ]; then
    log "missing prerequisite(s):$missing"
    record preflight=missing
    return 1
  fi
  if [ ! -f "$HOST_REPO/scripts/run-server.sh" ] || [ ! -f "$HOST_REPO/scripts/bootstrap-gates-datastore.sh" ]; then
    log "host checkout not found at $HOST_REPO — set KEELBASE_VUEPRO_DIR"
    record preflight=no-host-repo
    return 1
  fi
  if ! docker info >/dev/null 2>&1; then
    log "docker is not answering — start Docker Desktop first"
    record preflight=docker-down
    return 1
  fi
  if ! bash "$HOST_REPO/scripts/jdk25.sh" java -version >/dev/null 2>&1; then
    log "JDK 25 could not be resolved (host scripts/jdk25.sh)"
    record preflight=no-jdk25
    return 1
  fi
  # The local ~/.m2 can hold an identically-numbered jar written by `mvn install`, which Maven never
  # re-fetches: the host then runs bytes that are not the published ones. The check is red for "bytes
  # differ" and for "cannot decide". This script does not move anything in ~/.m2; it records the
  # reading and, when the check is not green, starts the host with the host's own loud skip switch.
  # 本机 `~/.m2` 可能存着 `mvn install` 写入的同号 jar，而 Maven 不会重新取：宿主于是跑的不是发布字节。
  # 该检查对「字节不同」与「判不了」都报红。本脚本不移动 `~/.m2` 里的任何东西：它记下读数，并在检查非绿时
  # 用宿主自己的、会大声声明的跳过开关起栈。
  export NODE_USE_ENV_PROXY=1
  SKIP_RUNTIME_BYTES=0
  if node "$HOST_REPO/scripts/check-runtime-pin-bytes.mjs" > "$STATE/runtime-bytes.log" 2>&1; then
    record runtime-bytes=published
  else
    local rc=$?
    SKIP_RUNTIME_BYTES=1
    record runtime-bytes=skipped
    record runtime-bytes-exit="$rc"
    log "WARN runtime bytes are not the published copy (exit $rc) — starting with the loud skip switch; this run does NOT claim it ran the published runtime"
    tail -n 5 "$STATE/runtime-bytes.log" | sed 's/^/  /'
  fi
  if port_busy "$HOST_PORT" && [ -z "$(cat "$PID_FILE" 2>/dev/null)" ]; then
    log "port $HOST_PORT is already listening and is not this script's pid — set HOST_PORT to another free port"
    record preflight=port-busy
    return 1
  fi
  record preflight=ok
}

ensure_datastore() {
  log "datastore: bootstrap-gates-datastore.sh (idempotent; --reset reloads)"
  PG_CONTAINER="$GATES_PG_CONTAINER" REDIS_CONTAINER="$GATES_REDIS_CONTAINER" \
  PG_PORT="$GATES_PG_PORT" REDIS_PORT="$GATES_REDIS_PORT" HOST_PORT="$HOST_PORT" \
  PG_DB="$GATES_DB" PG_USER="$GATES_PG_USER" PG_PASSWORD="$GATES_PG_PASSWORD" \
    bash "$HOST_REPO/scripts/bootstrap-gates-datastore.sh" >> "$STATE/datastore.log" 2>&1
  local rc=$?
  record datastore="$rc"
  if [ "$rc" != 0 ]; then
    log "datastore failed (exit $rc) — last lines:"
    tail -n 20 "$STATE/datastore.log" | sed 's/^/  /'
    return "$rc"
  fi
  log "datastore ready ($GATES_PG_CONTAINER:$GATES_PG_PORT/$GATES_DB)"
}

build_jar() {
  if [ -f "$JAR" ] && [ "$REBUILD" = 0 ]; then
    log "jar present — skipping the Maven build (use --rebuild to build from the current checkout)"
    record jar=present
    return 0
  fi
  log "jar: mvn -pl yudao-server -am package on JDK 25 (tests skipped)"
  ( cd "$HOST_REPO" && bash scripts/jdk25.sh mvn -B -ntp -pl yudao-server -am -DskipTests -Dmaven.test.skip=true package ) \
    >> "$STATE/jar.log" 2>&1
  local rc=$?
  record jar-build="$rc"
  if [ "$rc" != 0 ] || [ ! -f "$JAR" ]; then
    log "jar build failed (exit $rc) — last lines:"
    tail -n 20 "$STATE/jar.log" | sed 's/^/  /'
    return 1
  fi
  log "jar built: $(wc -c < "$JAR") bytes"
}

start_host() {
  if [ "$(http_code)" = 200 ]; then
    log "host already answers 200 at http://127.0.0.1:$HOST_PORT$HEALTH_PATH"
    record health=200
    return 0
  fi
  if pid_alive && ! pid_owned; then
    log "pid $(cat "$PID_FILE") is alive but does not look like this stack — ignoring the stale pid file"
    rm -f "$PID_FILE"
  fi
  if pid_alive; then
    log "host pid $(cat "$PID_FILE") is alive but not answering yet — waiting"
  else
    log "starting run-server.sh on port $HOST_PORT (log: $STATE/server.log)"
    (
      cd "$HOST_REPO" || exit 1
      PORT="$HOST_PORT" PG_HOST=127.0.0.1 PG_PORT="$GATES_PG_PORT" PG_DB="$GATES_DB" \
      PG_USER="$GATES_PG_USER" PG_PASSWORD="$GATES_PG_PASSWORD" \
      REDIS_HOST=127.0.0.1 REDIS_PORT="$GATES_REDIS_PORT" \
      KEELBASE_SKIP_RUNTIME_BYTES="$SKIP_RUNTIME_BYTES" \
        nohup bash scripts/run-server.sh > "$STATE/server.log" 2>&1 &
      echo $! > "$PID_FILE"
    )
  fi
  local i=0 t0=$SECONDS deadline=$((SECONDS + WAIT_SECONDS))
  while :; do
    i=$((i + 1))
    if [ "$(http_code)" = 200 ]; then
      record health=200
      record wait-seconds=$((SECONDS - t0))
      record wait-checks="$i"
      log "health 200 after $((SECONDS - t0))s (${i} checks)"
      return 0
    fi
    if ! pid_alive; then
      log "host exited before answering — last lines:"
      tail -n 30 "$STATE/server.log" | sed 's/^/  /'
      record health=dead
      return 1
    fi
    [ "$SECONDS" -ge "$deadline" ] && break
    sleep 1
  done
  log "no 200 after ${WAIT_SECONDS}s — last lines:"
  tail -n 30 "$STATE/server.log" | sed 's/^/  /'
  record health=timeout
  return 1
}

run_gates() {
  local failed=0 f name rc summary
  for f in "${GATES[@]}"; do
    name="${f%.mjs}"
    log "gate: $f"
    HOST_URL="http://127.0.0.1:$HOST_PORT" PG_CONTAINER="$GATES_PG_CONTAINER" PG_DB="$GATES_DB" \
      node "$HOST_REPO/scripts/$f" > "$STATE/$name.log" 2>&1
    rc=$?
    summary="$(grep -E '^[0-9]+ ok / [0-9]+ failed$' "$STATE/$name.log" | tail -1)"
    [ -n "$summary" ] || summary="no summary line"
    record "gate:$name" "$summary exit=$rc"
    if [ "$rc" = 0 ]; then
      log "  ok   $name: $summary"
    else
      failed=$((failed + 1))
      log "  FAIL $name: $summary (exit $rc) — log: $STATE/$name.log"
    fi
  done
  return "$failed"
}

status() {
  local code pid
  code="$(http_code)"
  pid="none"
  if [ -f "$PID_FILE" ]; then
    pid="$(cat "$PID_FILE")"
    kill -0 "$pid" 2>/dev/null && ! pid_owned && pid="$pid (not this stack)"
  fi
  echo "health: ${code:-000} http://127.0.0.1:$HOST_PORT$HEALTH_PATH"
  echo "pid:    $pid"
  echo "jar:    $([ -f "$JAR" ] && echo present || echo absent) ($JAR)"
  echo "state:  $STATE"
  docker ps --format '{{.Names}} {{.Status}}' 2>/dev/null | grep -E "($GATES_PG_CONTAINER|$GATES_REDIS_CONTAINER)" | sed 's/^/container: /'
  return 0
}

stop_host() {
  if [ ! -f "$PID_FILE" ]; then
    log "no pid file — nothing this script started is known to be running"
    record down=no-pid
    return 0
  fi
  local pid outcome=stopped
  pid="$(cat "$PID_FILE")"
  if kill -0 "$pid" 2>/dev/null; then
    if ! pid_owned; then
      log "pid $pid is alive but does not look like this stack — not killing it"
      outcome=foreign-pid
    else
      log "stopping host pid $pid"
      kill "$pid" 2>/dev/null
      local i
      for i in $(seq 1 20); do kill -0 "$pid" 2>/dev/null || break; sleep 1; done
      if kill -0 "$pid" 2>/dev/null; then
        log "pid $pid still alive — kill -9"
        kill -9 "$pid" 2>/dev/null
        sleep 1
      fi
    fi
  else
    log "pid $pid is already gone"
  fi
  rm -f "$PID_FILE"
  record down="$outcome"
  if [ "$(http_code)" = 200 ]; then
    log "note: something still answers 200 on port $HOST_PORT — it was not started by this pid file"
    record down=port-still-open
  fi
}

down_datastore() {
  local c label
  for c in "$GATES_PG_CONTAINER" "$GATES_REDIS_CONTAINER"; do
    if ! docker container inspect "$c" >/dev/null 2>&1; then
      log "container $c absent — nothing to remove"
      continue
    fi
    label="$(docker container inspect -f '{{ index .Config.Labels "keelbase.gates-datastore" }}' "$c" 2>/dev/null)"
    if [ "$label" != "1" ]; then
      log "container $c exists but was not created by bootstrap-gates-datastore.sh — leaving it alone"
      continue
    fi
    log "removing container $c"
    docker rm -f "$c" >/dev/null 2>&1 || log "could not remove $c"
  done
  record datastore-down=done
}

case "$CMD" in
  -h|--help)
    sed -n '2,/^set -uo/{/^set -uo/!p}' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
    exit 0
    ;;
  up)
    header up
    preflight || exit 1
    if [ "$(http_code)" = 200 ] && [ "$REBUILD" = 0 ]; then
      log "already up — reusing the host on port $HOST_PORT (use --rebuild to rebuild and restart)"
      record health=200
      record reuse=own
      status
    else
      if [ "$REBUILD" = 1 ]; then stop_host; fi
      ensure_datastore || exit $?
      build_jar || exit $?
      start_host || exit $?
      status
    fi
    if [ "$RUN_GATES" = 1 ]; then
      if run_gates; then
        echo "PASS host-up: /app/capabilities 200 and all four gates green"
        exit 0
      fi
      echo "FAIL host-up: /app/capabilities 200 but at least one gate failed; the host is left running for inspection (stop it with: bash scripts/host-up.sh down)"
      exit 1
    fi
    echo "PASS host-up: /app/capabilities 200 (gates not run; add --gates)"
    exit 0
    ;;
  status)
    status
    ;;
  down)
    header down
    stop_host
    [ "$DATASTORE_DOWN" = 1 ] && down_datastore
    exit 0
    ;;
  *)
    echo "unknown command: $CMD (accepts up / status / down)" >&2
    exit 2
    ;;
esac
