#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# End-to-end demo: generate an application from a business request, build it, run it, walk the
# KeelBase trust loop against the *generated* artifact (S3 axis A + S4 on generated output), and
# check the row-level scope its generated authorization enforces.
#
#   1. install the modules (protocol + runtime + generator)
#   2. generate the project (dev entry point)
#   3. build the generated project into a runnable jar
#   4. start it and exercise: read auto / write gated / approve / the effects list in the console's
#      own shape / revoke with local compensation / the streaming channel (long-lived, decided from
#      another request, gate on the management path) / audit verify / capability list / no-identity 401 /
#      own-scope row filtering
#
# Exits non-zero if any expected outcome is missing. No network beyond Maven's own resolution.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

if [ -n "${JAVA_HOME:-}" ]; then PATH="$JAVA_HOME/bin:$PATH"; export PATH; fi

GEN_DIR="target/gen-demo"
# One run of this demo per checkout at a time: `target/gen-demo` is a fixed directory inside the work
# tree, so a second concurrent run in the same checkout cannot clear it ("Device or resource busy") and
# dies on a tree where nothing is wrong (2027-01-01: a gate run reddened on exactly that). The lock
# waits; it never becomes a failed assertion.
# 同一检出同一时刻只跑一份：`target/gen-demo` 是工作树里的固定目录，同检出并发时第二份清不掉它
# （Device or resource busy），会在完好的树上直接死（2027-01-01 有一次门禁就是这么红的）。锁只等待，
# 不会把它变成断言失败。
LOCK_DIR="target/.gen-demo.lock"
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
# An explicit PORT wins. Without one, take the first free port in a small range instead of the fixed
# 18080: this workstation runs several sessions at once, so the gate can run twice concurrently, and the
# second run's `stop_app` kills the first one's app by port owner — a red gate that nothing in the code
# caused (2027-01-01: a parallel gate held 18080, and `the decision comes back on the stream that asked`
# went red on a tree that was fine; the same tree passed on a port nobody shared).
# 显式 PORT 优先。没给就取小区间里第一个空闲端口，而不是固定的 18080：这台机器同时跑着多个会话，门禁
# 因此可能同时跑两份，而第二份的 `stop_app` 会按端口 owner 杀掉第一份的 app —— 一道与代码无关的假红
# （2027-01-01：并行的那份门禁占着 18080，于是「裁决经发起那条流回来」在完好的树上红了；同一棵树换到
# 没人共用的端口就过）。全部占满时仍退回 18080，保持旧行为。
if [ -z "${PORT:-}" ]; then
  for _port in $(seq 18080 18099); do
    if ! netstat -ano 2>/dev/null | grep -q ":$_port .*LISTENING"; then PORT="$_port"; break; fi
  done
  PORT="${PORT:-18080}"
  echo "   port: $PORT (PORT not given — first free in 18080–18099)"
fi
BASE="http://localhost:$PORT/api/v1"

SECRET="${DELEGATION_SECRET:-cdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcd}"
mint() {
  mvn -q -B -pl keelbase4j-demo exec:java \
    -Dexec.mainClass=cn.com.keelbase.demo.DevToken \
    -Dexec.args="$1 $SECRET" 2>/dev/null | tail -1
}

echo "== 1/4 install the modules =="
mvn -q -B -DskipTests install

echo "== 2/4 generate the project =="
rm -rf "$GEN_DIR"
mvn -q -B -DskipTests -pl keelbase4j-generator compile exec:java \
  -Dexec.mainClass=cn.com.keelbase.gen.GeneratorMain -Dexec.args="$GEN_DIR"

echo "== 3/4 build the generated project =="
mvn -q -B -f "$GEN_DIR/pom.xml" clean package -DskipTests
JAR="$(ls "$ROOT/$GEN_DIR"/target/*.jar | head -1)"
echo "   jar: $JAR"

# Stop the app *and make sure it is gone*. Git Bash's `kill` cannot signal a native Windows process —
# it reports "no such process" and does nothing — so the app would outlive the script, holding the port
# and the database. Ask Windows which pid owns the port and terminate that.
stop_app() {
  kill "${APP_PID:-}" 2>/dev/null || true
  # No `| head -1` here on purpose: under `set -o pipefail` the SIGPIPE it causes can make the whole
  # pipeline report failure, which would exit the script in the middle of cleanup.
  #
  # `//T` kills the whole tree, not only the listener: on Windows the JVM can exit while a child keeps
  # the port, and the next run then collides with it. The owner is re-read every second, so a listener
  # that reappears (or was replaced) is killed too.
  # `//T` 杀的是**整棵进程树**、不只是监听者：Windows 上 JVM 退出后仍可能有子进程占着端口，下一次跑就会
  # 撞上它。每次循环都重新读一次属主，故重新出现（或被替换）的监听者也会被杀掉。
  local attempt owner=""
  for attempt in $(seq 1 20); do
    owner="$(netstat -ano 2>/dev/null | awk -v p=":$PORT " 'index($0,p) && /LISTENING/ {print $NF; exit}')" || owner=""
    if [ -n "$owner" ] && command -v taskkill >/dev/null 2>&1; then
      taskkill //PID "$owner" //T //F >/dev/null 2>&1 || true
    fi
    if netstat -ano 2>/dev/null | grep -q ":$PORT .*LISTENING"; then
      sleep 1
    else
      break
    fi
  done
  wait "${APP_PID:-}" 2>/dev/null || true
}

echo "== 4/4 run and exercise the trust loop =="
stop_app
# Run from inside the generated project: its database is file-backed and belongs to the project.
# The wait a stream holds for a decision is shortened here from the contract's own window (60s): the demo
# walks the expiry path too, and 60s would make that check slow rather than wrong. It is 10s, not the 3s it
# once was. At 3s the demo had to approve *inside* the window while its own path to an approval — scrape
# the token, then approve — took ~2s, so the shortening raced the demo against itself: green one run and
# red the next, as machine load decided the margin. 10s is slow but not wrong, and gives the approval room.
# (Per-scenario windows were weighed — a short one for the expiry path, a long one here — but the property
# is read once at startup, so splitting them would mean a second JVM; the expiry path costs ~10s instead
# of 3s, which a ~9-minute gate absorbs.)
#
# 在生成项目**内部**运行：它的数据库是文件型、属于该项目。**流**为一次裁决所持有的等待在这里被缩短、不再是
# 契约自己的窗口（60 s）：demo 也走**到期**那条路，60 s 只会让那条检查**慢**、而不是错。现在是 **10 s**、
# 不再是此前的 3 s。3 s 时 demo 必须在窗口**之内**批准，而它自己走到一次批准的路 —— 抠出 token、再批准 ——
# 要 ~2 s；于是那次缩短变成了 demo **与它自己**赛跑：一回绿、一回红，由机器负载决定那个余量。10 s 是**慢，
# 但不错**，也让批准有了余地。（权衡过**按场景各设各的窗口** —— 到期那条用短的、这里用长的 —— 但该属性在
# 启动时只读一次，拆开就得多起一个 JVM；到期那条的代价从 3 s 变成 ~10 s，约 9 分钟的门禁吸收得下。）
( cd "$ROOT/$GEN_DIR" && exec java -jar "$JAR" --server.port="$PORT" --keelbase.chat.stream-wait-ms=10000 ) > "$ROOT/$GEN_DIR/app.log" 2>&1 &
APP_PID=$!
trap 'stop_app; rmdir "$LOCK_DIR" 2>/dev/null || true' EXIT

# The self-description is what a readiness probe asks for: the tool catalogue is an admin surface now
# (a plain caller is refused), and probing it would be asking a question most callers may not ask.
#
# 就绪探针问的是**自述面**：工具名录现在是管理面（普通调用者会被拒），拿它来探活等于问一个大多数调用者
# 都不许问的问题。
for _ in $(seq 1 60); do
  sleep 1
  curl -s -o /dev/null "$BASE/app/capabilities" && break
done

# This app verifies the frozen delegation token, the way the runtime does, so a caller proves who it is
# rather than declaring it. carol is a manager here because this deployment's directory says so.
echo "   minting delegation tokens for alice / bob / carol"
ALICE="$(mint alice)"
BOB="$(mint bob)"
CAROL="$(mint carol)"
if [ -z "$ALICE" ] || [ -z "$BOB" ] || [ -z "$CAROL" ]; then
  echo "  FAIL could not mint tokens" >&2
  exit 1
fi

fail=0
check() { # name expected actual — literal match: the expected strings contain JSON punctuation
  if printf '%s' "$3" | grep -qF "$2"; then echo "  ok   $1"; else echo "  FAIL $1 -- expected '$2' in: $3"; fail=1; fi
}
check_absent() { # name unexpected actual — the negative half of a scope assertion
  if printf '%s' "$3" | grep -qF "$2"; then echo "  FAIL $1 -- '$2' must not appear in: $3"; fail=1; else echo "  ok   $1"; fi
}

# POST a chat message with the body supplied on stdin, not as a curl argument. Git Bash hands an
# argv-supplied payload to the native curl.exe in the machine's ANSI code page, so a UTF-8 Chinese
# message sent with -d arrives as GBK and the server rejects it as malformed JSON ("Invalid UTF-8
# start byte 0xb7") — a 400 that says nothing about the application. Through a pipe the bytes are
# carried verbatim, whatever the console's code page is.
post_chat() { # token body
  printf '%s' "$2" | curl -s -X POST "$BASE/ai/chat" -H 'Content-Type: application/json' \
    -H "Authorization: Bearer $1" --data-binary @-
}

# A write's confirmation token is asked for on the **streaming** channel. The non-streaming answer is the
# frozen `chat-response` and returns none (JV-52 片 2), so the stream is where a caller learns a write is
# waiting and gets the token to answer it — which is the channel the console uses too. Sets STREAM_TOKEN
# and STREAM_TOKEN_LOG, and leaves the stream **open** so the decision can come back on it.
#
# 一次写的确认 token 在**流式**那条上要。非流式答案是冻结的 `chat-response`、不返回它（JV-52 片 2），所以
# **流式**就是调用方得知「有写在等」并拿到 token 去回答它的地方 —— 那也是控制台用的那条通道。它会设好
# STREAM_TOKEN 与 STREAM_TOKEN_LOG，并把流**留着不关**，好让裁决从它上面回来。
stream_token() { # bearer body
  STREAM_TOKEN_LOG="$GEN_DIR/stream-$(date +%s%N).log"
  : > "$STREAM_TOKEN_LOG"
  printf '%s' "$2" | curl -sN -X POST "$BASE/ai/chat/stream" -H 'Content-Type: application/json' \
      -H "Authorization: Bearer $1" --data-binary @- > "$STREAM_TOKEN_LOG" 2>&1 &
  STREAM_TOKEN_PID=$!
  STREAM_TOKEN=""
  for _ in $(seq 1 40); do
    sleep 0.5
    STREAM_TOKEN=$(sed -n 's/.*"token":"\([^"]*\)".*/\1/p' "$STREAM_TOKEN_LOG" | head -1)
    [ -n "$STREAM_TOKEN" ] && break
  done
}

TOOLS=$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/ai/tools")
check "tools exposed (R1/R3)" '"riskLevel":"R3"' "$TOOLS"
# The catalogue is the runtime's admin surface rather than a public one, and it is the same list the
# runtime gates — so it is gated here too: a plain user is refused, not shown it. Asserted as a status
# because the failure mode this guards is silence, not a wrong body.
#
# 这份名录是**运行时的管理面**、不是公开面；运行时把这份列表挡在角色之后，这里同样挡：普通用户被拒，
# 而不是被告知。用**状态码**断言，因为这里要防的失败形态是**静默**、不是一个错的响应体。
check "the tool catalogue is closed to a plain user" '403' \
  "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $ALICE" "$BASE/ai/tools")"

# The catalogue answers the frozen `ai-tool-inventory` field for field — an upgraded shape, not a
# hand-rolled `{name, riskLevel}` — and the governance half is asked of the gate the engine itself runs
# rather than restated: the write tool is listed as the one the gate confirms and the read tool as one
# that runs by itself, each with the strategy its own risk level derives. What a revocation would be is
# read off what the tool writes.
#
# 这份名录按冻结的 `ai-tool-inventory` 逐字段作答 —— 是**升过形的**、不是手搓的 `{name, riskLevel}` ——
# 而治理那一半向**引擎自己用的那道闸**问来、不复述：要确认的工具列成闸会确认的、只读的列成自己就跑的，
# 各自带上它自己的风险级所推导出的策略。撤销会是什么，从**它写什么**读出。
check "the catalogue carries a description" '"name":"create_followup","description":' "$TOOLS"
check "the write tool's gate is the confirmation gate" '"gateMode":"confirm"' "$TOOLS"
check "and its risk level derives the confirmation strategy" '"riskStrategy":"confirmation"' "$TOOLS"
check "it says how its result can be revoked" '"revokeClass":"local_compensate"' "$TOOLS"
check "the read tool runs by itself" '"gateMode":"auto"' "$TOOLS"
check "and there is nothing to revoke" '"revokeClass":"none"' "$TOOLS"
check "the object requires no invented dimension" '"allowedRoles":[],"permissions":null' "$TOOLS"

# ── the governance policy: what the deployment declared, and what saying it does ───────────────────
# A written policy is enforced at the gate the engine runs, not merely stored: disabling a tool makes
# the gate refuse it, and the catalogue — which reads the same policy — shows it switched off, so the
# list and the gate cannot disagree. Refused to a plain caller, and a submission this application
# cannot apply comes back as a 400 with the reason.
#
# 写下的策略在**引擎每次调用都要过的那道闸**上被施加、不是只存着：禁用一个工具会让闸拒绝它，而**读同一份
# 策略**的名录显示它关着 —— 清单与那道闸不可能各执一词。普通调用者被拒；本应用施加不了的提交回 400 并给出理由。
POLICY=$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/ai/governance/policy")
check "the policy answers the frozen object" '"tools":{' "$POLICY"
check "with the frozen default granularity" '"granularity":"all"' "$POLICY"
POLICY_REV=$(printf '%s' "$POLICY" | sed -n 's/.*"revision":"\([^"]*\)".*/\1/p')
check "and a twelve-hex content fingerprint" '12' "$(printf '%s' "$POLICY_REV" | wc -c | tr -d ' ')"
check "the policy is closed to a plain user" '403' \
  "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $ALICE" "$BASE/ai/governance/policy")"

PUT=$(curl -s -X PUT "$BASE/ai/governance/policy" -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $CAROL" \
  -d '{"tools":{"create_followup":{"enabled":false}},"audit":{"granularity":"all"}}')
check "a policy write is accepted and comes back" '"enabled":false' "$PUT"
check "and the catalogue now shows that tool switched off" '"enabled":false' \
  "$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/ai/tools")"
post_chat "$ALICE" '{"message":"给客户建一条跟进记录","customerId":1}' > /dev/null
check "and the disabled tool is refused at the gate" 'create_followup blocked' \
  "$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/audit/logs?userId=alice")"
check "a submission naming what cannot be applied is refused" '400' \
  "$(curl -s -o /dev/null -w '%{http_code}' -X PUT "$BASE/ai/governance/policy" \
     -H 'Content-Type: application/json' -H "Authorization: Bearer $CAROL" \
     -d '{"tools":{"no_such_tool":{}},"audit":{"granularity":"all"}}')"
# Restore the default so the sections below still exercise the write path — the policy takes effect at
# once, which is what the check above proves and the reason this one is needed.
#
# 恢复默认，好让下面的段落还能走写路径 —— 策略**立即**生效，那正是上面那条检查证到的东西，也是这条存在的理由。
curl -s -o /dev/null -X PUT "$BASE/ai/governance/policy" -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $CAROL" -d '{"tools":{},"audit":{"granularity":"all"}}'

# The chat entry takes a *message* and answers the conversation shape the runtime answers — the same
# fields, so one frontend reads either. The reply is not from a model and says so, and conversationId
# names a stored turn rather than an id made up on the spot.
READ=$(post_chat "$ALICE" '{"message":"分析客户风险"}')
check "the answer names its conversation" '"conversationId"' "$READ"
check "and reports the tool it used" '"toolCalls":["analyze_customer_risk"]' "$READ"
check "the reply is honestly attributed to no model" '"provider":"deterministic","model":"none"' "$READ"
# That the read ran is read from the audit trail, not from the answer: the frozen `chat-response` has no
# outcome field to carry it (JV-52 片 2), and the row is where the application says a call happened.
#
# 「读跑了」从**审计轨**读、不从答案读：冻结的 `chat-response` 没有放结果的地方（JV-52 片 2），而那一行
# 才是本应用说「这次调用发生过」的地方。
check "a message routes to the read tool, and it ran" 'analyze_customer_risk -> ok' \
  "$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/audit/logs?userId=alice")"

# A message that names no customer still routes — the write is gated on a human either way. What the
# answer can still say is which tool it routed; the outcome is not its to carry.
GATED=$(post_chat "$ALICE" '{"message":"给客户建一条跟进记录"}')
check "a message naming no customer still reaches the write tool" \
  '"toolCalls":["create_followup"]' "$GATED"

# The write waits, and the waiting is on the stream — which is where its token is.
stream_token "$ALICE" '{"message":"给客户建一条跟进记录","customerId":1}'
TOKEN="$STREAM_TOKEN"
check "write tool is gated" '"confirmation_request"' "$(cat "$STREAM_TOKEN_LOG")"
[ -n "$TOKEN" ] || { echo "  FAIL the stream never handed over a confirmation token"; fail=1; }

APPROVED=$(curl -s -X POST "$BASE/ai/confirmations/$TOKEN" -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $ALICE" -d '{"decision":"approve"}')
check "approve executes and records an effect" '"effectId"' "$APPROVED"
# The row the write produced — the business key an auditor searches by. Read from the tool's own answer
# rather than guessed: `data.resultId` is the id the write returned.
#
# 那笔写产出的那一行 —— 审计员拿来找的业务键。从**工具自己的答案**读、不靠猜：`data.resultId`
# 就是这笔写返回的 id。
FU_ID=$(printf '%s' "$APPROVED" | sed -n 's/.*"resultId":\([0-9][0-9]*\).*/\1/p')
[ -n "$FU_ID" ] || { echo "  FAIL the approval never named the row it wrote"; fail=1; }
wait "$STREAM_TOKEN_PID" 2>/dev/null || true
check "and the decision comes back on the stream that asked" '"confirmation_decision"' \
  "$(cat "$STREAM_TOKEN_LOG")"

VERIFY=$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/audit/verify")
check "audit chain verifies" '"valid":true' "$VERIFY"
# And it reports the rows it walked: the frozen object requires `chain`, and a chain that does not show
# its rows is one nobody can check by hand.
#
# 而且它报出**它走过的那些行**：冻结对象要求 `chain`，而一条**不显示行**的链是没人能手工查的链。
check "and reports the chain it walked" '"chain":[' "$VERIFY"
# The chain's own state is an administrator's, which is the gate the runtime puts on this route and the
# one the object's own implementation carries. Anonymous is what must not get in at all; a caller this
# application knows but does not trust with the chain is the second thing that must not.
#
# 链自身的状态是**管理员的** —— 那是运行时守这条路由的那道闸，也是这个对象自己的实现带的那道。**匿名**是
# 根本不该进来的；而一个**本应用认识、却不足以托付链**的调用者，是**第二件**不该进来的。
check "the chain's state refuses an anonymous caller" '401' \
  "$(curl -s -o /dev/null -w '%{http_code}' "$BASE/audit/verify")"
check "and refuses a caller who is not an administrator" '403' \
  "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $ALICE" "$BASE/audit/verify")"
check "and answers the administrator" '200' \
  "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $CAROL" "$BASE/audit/verify")"

# ── the decision trace: the turns, and the governance half beside them ─────────────────────────────
# A trace is the conversation's own story in order: the caller's message, the tool the turn proposed,
# the reply, and — for a write — the decision a person took and the effect the approval produced. The
# governance half is answerable because the conversation id is recorded beside every row the engine
# writes, carried from the proposal to the decision on the pending record.
#
# 一条追踪是这条会话自己的故事、按序：调用方那句、这回合计要的工具、回复，而写还有 —— 有人作过的裁决与
# 批准产出的副作用。治理那一半答得出来，是因为引擎写下的**每一行旁边**都记着会话 id，且它从提议经待决记录
# 被带到裁决。
CONV=$(printf '%s' "$READ" | sed -n 's/.*"conversationId":"\([^"]*\)".*/\1/p')
TRACE=$(curl -s -H "Authorization: Bearer $ALICE" "$BASE/ai/conversations/$CONV/trace")
check "the trace answers with its conversation and steps" '"steps":[' "$TRACE"
check "the caller's message is an input step" '"type":"input"' "$TRACE"
check "and the reply is an assistant step" '"type":"assistant"' "$TRACE"
check "and the tool it proposed is a tool_call step" '"type":"tool_call","time"' "$TRACE"
check "the conversation is listed among the caller's own" "\"id\":\"$CONV\"" \
  "$(curl -s -H "Authorization: Bearer $ALICE" "$BASE/ai/conversations")"
check "and another caller's trace is refused" '403' \
  "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $BOB" "$BASE/ai/conversations/$CONV/trace")"
check "and an unknown conversation is a 404" '404' \
  "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $ALICE" "$BASE/ai/conversations/nope/trace")"

# The write's own conversation: the effect names it (the link the approval carried), and its trace holds
# both governance steps — the decision and the effect — beside the turns.
#
# 写自己那条会话：副作用点出它的名字（批准带过来的那条链），而它的追踪在回合之外同时装着两步治理 ——
# 裁决与副作用。
EFFECTS=$(curl -s -H "Authorization: Bearer $ALICE" "$BASE/ai/tool-effects")
check "an effect names the conversation that proposed it" '"conversationId":"' "$EFFECTS"
WRITE_CONV=$(printf '%s' "$EFFECTS" | grep -o '"conversationId":"[^"]*"' | head -1 | cut -d'"' -f4)
WRITE_TRACE=$(curl -s -H "Authorization: Bearer $ALICE" "$BASE/ai/conversations/$WRITE_CONV/trace")
check "and its trace shows the decision a person took" '"type":"confirmation"' "$WRITE_TRACE"
check "and the effect the approval produced" '"type":"effect"' "$WRITE_TRACE"

# The rows are readable too, under the same gate — they answer with the rows themselves, which name who
# acted. Asserted three ways, because "it answered" is not the same as "it answered the right subset, to
# the right caller": the filter must narrow to the caller asked about, the row must carry the frozen
# item's fields, and a plain caller must not get it at all.
#
# 行现在读得回来了，而这一条**确实**上了闸、上面的裸结论没有 —— 它回的是**行本身**，点得出谁动的手。三面断言，
# 因为「它答了」不等于「它把**正确的那个子集**答给了**正确的那个人**」：筛选必须收窄到被问的那个调用方、行必须
# 带冻结项的字段、而普通调用者**根本不该拿到**。
LOGS=$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/audit/logs?userId=alice")
check "the audit rows narrow to the caller asked about" '"userId":"alice"' "$LOGS"
check "and carry the frozen row's own fields" '"isError":' "$LOGS"
check_absent "with no other caller's row in them" '"userId":"bob"' "$LOGS"
check "the rows are refused to a plain caller" '403' \
  "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $ALICE" "$BASE/audit/logs")"

# ── the business object and the period's end, on the second read face ─────────────────────────────
# The same query an auditor asks — "what happened to this one business object" — answered on the
# generated application's own read face. Before this, Spring MVC silently ignored the two parameters
# and the face returned a wider list that looked filtered: the failure the runtime's face had already
# been corrected for (F10). The assertions below are the negative control as much as the positive one:
# an object nothing wrote answers no rows (not the chain), and the unrelated tool's rows are absent.
#
# 审计员问的那个同一查询 ——「这一条业务对象身上发生了什么」—— 在**生成物自己的读面**上作答。此前 Spring MVC
# 会静默忽略那两个参数、读面回一份**看着像筛过、其实更宽**的列表：那正是运行时那条读面已经修掉的失效（F10）。
# 下面的断言既是正例也是负向对照：没有写过的对象答没有行（不是整条链），而无关工具的行不出现。
OBJ="objectType=follow_up&objectId=$FU_ID"
# The control for the positive assertions below: the same window **without** the object filter is
# wider, and it carries both rows the filter must leave out. Without this, "the answer had no such
# row" could just mean the chain was empty.
#
# 下面那些正例的**对照**：同一个窗口**不带对象过滤**时更宽，且带着过滤必须排除的那两行。没有这条，
# 「答案里没有那一行」也可能只是**链是空的**。
WINDOW=$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/audit/logs?userId=alice&limit=200")
check "the unfiltered window is wider: the other tool's rows are there" 'analyze_customer_risk' "$WINDOW"
check "and so is the block the object filter must leave out" 'create_followup blocked' "$WINDOW"
OBJ_LOGS=$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/audit/logs?$OBJ")
check "the object filter answers the write's own result row" 'create_followup -> ok' "$OBJ_LOGS"
check "including the attempt written before the tool ran" 'create_followup attempted' "$OBJ_LOGS"
check "and the approval that let it through" 'create_followup approved' "$OBJ_LOGS"
check_absent "without the other tool's rows" 'analyze_customer_risk' "$OBJ_LOGS"
check_absent "and without a block, which is a mention rather than a write" 'create_followup blocked' "$OBJ_LOGS"
check_absent "or the proposal that was still waiting on a person" 'pending confirmation' "$OBJ_LOGS"
OBJ_ROWS=$(printf '%s' "$OBJ_LOGS" | grep -o '"id":' | wc -l | tr -d ' ')
# An exact comparison, not the substring helper: '' and 13/23/30 all contain the substring the
# helper would search for, so a dropped filter or a widened answer would read as ok.
# 用精确比较而非子串助手：'' 与 13/23/30 都含助手要搜的那个子串，故过滤被丢掉或答案被放宽都会读成 ok。
if [ "$OBJ_ROWS" = "3" ]; then
  echo "  ok   with exactly those three rows and nothing else"
else
  echo "  FAIL with exactly those three rows and nothing else -- got '$OBJ_ROWS' in: $OBJ_LOGS"
  fail=1
fi
check "an object nothing wrote answers no rows, not the whole chain" '[]' \
  "$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/audit/logs?objectType=follow_up&objectId=99999999")"
check "half an object filter is refused rather than widened" '400' \
  "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $CAROL" \
     "$BASE/audit/logs?objectType=follow_up")"
check "a period ending before the write excludes it" '[]' \
  "$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/audit/logs?$OBJ&until=2000-01-01")"
check "a period ending after the write includes it" 'create_followup -> ok' \
  "$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/audit/logs?$OBJ&until=2099-01-01")"
check "and the end of the period narrows the chain on its own" '[]' \
  "$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/audit/logs?until=2000-01-01")"

# The identity seam and the contract-derived decision, on the generated artifact.
PERMS=$(curl -s "$BASE/auth/me/permissions" -H "Authorization: Bearer $ALICE")
check "capability list served in the frozen shape" '"subject":"Customer","scope":"own"' "$PERMS"
check "role is the contract's vocabulary" '"role":"user"' "$PERMS"
ANON=$(curl -s -o /dev/null -w '%{http_code}' "$BASE/auth/me/permissions")
check "no token => 401 (nothing runs anonymously)" "401" "$ANON"

# The console's login page calls these two before anyone has signed in, and each answers a fact about
# this deployment rather than a placeholder: it has no federated providers and no sink for a visit's
# address, so it says exactly that. Absent would be a different thing — the page swallows a failure
# here, so from inside the page an absent endpoint and an empty one are indistinguishable, which is
# the whole reason the runtime answers them too.
#
# 控制台的登录页在**没人登录之前**就调这两条，而两条各自答的是这个部署的**事实**、不是占位符：它没有
# 联邦登录、也没有落访客地址的地方，于是就这么说。**缺席**是另一回事——页面在这两处会吞掉失败，于是从
# 页面里看，「端点不存在」与「端点答空」无从分辨；这也正是运行时同样作答的全部理由。
check "the provider list answers, empty rather than absent" '"enabledProviders":[]' \
  "$(curl -s "$BASE/auth/oauth/providers")"
check "and the visit ping answers without claiming a record" '"ok":false' \
  "$(curl -s -X POST -H 'Content-Type: application/json' -d '{}' "$BASE/auth/login-stats")"

# ── the capability surface, as this app actually serves it ───────────────────────────────────────
# F5's own rule is that the shell reads this *before* it holds a token, so it is fetched without one.
# Nothing else checks the served payload: the unit test pins the file that produces it, not the JSON.
CAPS=$(curl -s "$BASE/app/capabilities")
check "capabilities is served without a token (the shell reads it first)" '"preset":"full"' "$CAPS"
check "the module block is the contract's three keys, labelled as the module" \
  '{"id":"crm","label":"客户管理","description":""}' "$CAPS"

# ── the effects list, in the console's own shape ───────────────────────────────────────────────────
# The console pages through this list and renders a row from it: an envelope, and items carrying the
# fields its own model requires. A bare array was the shape here before — it reads fine by eye and is
# unusable in the console, which is why the envelope and the fields are what gets checked.
EFFECTS=$(curl -s "$BASE/ai/tool-effects" -H "Authorization: Bearer $ALICE")
check "the effects list is paginated" '"items":[' "$EFFECTS"
check "and reports the total it paged over" '"total":' "$EFFECTS"
check "and echoes the page it was asked for" '"page":1' "$EFFECTS"
check "and the limit" '"limit":20' "$EFFECTS"
for field in id toolName conversationId resultType resultId argsHash createdAt targetExists \
             targetSoftDeleted targetTitle beforeSnapshot afterSnapshot compensationGroup \
             parentEffectId; do
  check "a row carries '$field' for the console" "\"$field\":" "$EFFECTS"
done
# Two assertions "carries the field" cannot make, because a field that is present but always null
# passes that one. The snapshot must actually hold what the tool produced, and a row nobody has tried
# to revoke must report **no** revoke word rather than the effect's own status copied into it.
#
# 两条「带了这个字段」做不到的断言 —— 因为一个**存在但永远是 null** 的字段能通过那一条。快照必须真的装着
# 工具产出了什么；而一行**没人试过撤销**的记录，必须报**没有**撤销词，而不是把 effect 自己的状态抄进去。
check "and the snapshot holds what the tool produced" '"afterSnapshot":"' "$EFFECTS"
# The create tool now records the fields it wrote, not only the id: the audit read face's fourth
# question reads them from this snapshot. The escaped key is asserted, so a snapshot carrying only
# `resultId` fails here rather than passing on a non-empty string.
#
# 新建工具现在记下它写了什么，不只是 id：审计读面的第四问正从这份快照取字段。断言的是**转义后的键**，
# 故只带 `resultId` 的快照会在这里失败，而不是靠「非空字符串」蒙混过关。
check "and the snapshot carries the fields the create wrote" '\"note\":' "$EFFECTS"
check "and a row nobody revoked reports no revoke word" '"revokeStatus":null' "$EFFECTS"
CAPPED=$(curl -s "$BASE/ai/tool-effects?page=1&limit=100000" -H "Authorization: Bearer $ALICE")
# The trailing comma is load-bearing: `"limit":100` is a substring of `"limit":1000`, so without it a
# cap raised to a thousand would still pass. The envelope's key order puts `items` next.
check "a caller cannot ask for the whole table" '"limit":100,' "$CAPPED"

# Revoking compensates. The row the write created is soft-deleted, which is what makes
# `local_compensate` a class this application honours rather than one it merely claims.
EFF=$(printf '%s' "$EFFECTS" | sed -n 's/.*"id":\([0-9]*\).*/\1/p' | head -1)
check "a live effect reports a target that is not deleted" '"targetSoftDeleted":false' "$EFFECTS"
# ...and the revocation leaves a line of its own, which is why the contract froze `effect_revoke`: a
# status that moves with no AI audit trail was the escape that value closed. Counted rather than
# matched, because the chain's length is what this application exposes — one more line after the
# revoke than before it. (A revocation that wrote nothing would also leave `valid` true, which is
# exactly the kind of silent change this assertion exists to catch.)
#
# ……而且撤销留一行自己的记录——契约冻结 `effect_revoke` 正是为此：状态动了却没有任何 AI 审计留痕，正是
# 那个取值堵上的逃逸口。这里断**计数**而不是匹配文本，因为这个应用暴露出来的就是链的长度：撤销后比撤销前
# 多一行。（一次什么都不写的撤销同样会让 `valid` 保持 true——这正是本断言要抓的那类静默变化。）
CHAIN_BEFORE=$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/audit/verify" | sed -n 's/.*"checked":\([0-9]*\).*/\1/p')
check "the audit chain verifies before the revoke" '"valid":true' "$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/audit/verify")"
REVOKED=$(curl -s -X DELETE "$BASE/ai/tool-effects/$EFF" -H "Authorization: Bearer $ALICE")
check "revoke marks the effect revoked" '"revokeStatus":"revoked"' "$REVOKED"
AFTER_REVOKE=$(curl -s "$BASE/ai/tool-effects" -H "Authorization: Bearer $ALICE")
check "and soft-deletes the row it created" '"targetSoftDeleted":true' "$AFTER_REVOKE"
check "which is still there — deleted, not gone" '"targetExists":true' "$AFTER_REVOKE"
CHAIN_AFTER=$(curl -s -H "Authorization: Bearer $CAROL" "$BASE/audit/verify" | sed -n 's/.*"checked":\([0-9]*\).*/\1/p')
if [ "$CHAIN_AFTER" -eq "$((CHAIN_BEFORE + 1))" ] 2>/dev/null; then
  echo "  ok   the revocation left one line on the audit chain ($CHAIN_BEFORE -> $CHAIN_AFTER)"
else
  echo "  FAIL the revocation left $((CHAIN_AFTER - CHAIN_BEFORE)) line(s), expected 1 ($CHAIN_BEFORE -> $CHAIN_AFTER)"
  fail=1
fi

# ── the streaming channel, which is the console's own path ─────────────────────────────────────────
# The drawer approves *while the stream is open* — that is what the long-lived connection is for, and it
# is why a stream that closed with the turn would not do. So: open the stream in the background, read the
# events as they arrive, approve from this request, and check the decision comes back on that same
# connection. The management endpoint is the one an administrator is sent to; it is the same handler, and
# the gate is the whole difference.
STREAM_LOG="$GEN_DIR/stream.log"
: > "$STREAM_LOG"
printf '%s' '{"message":"当前客户「Golden Path」（ID 1）。给客户建一条跟进记录"}' \
  | curl -sN -X POST "$BASE/admin/ai/chat/stream" -H 'Content-Type: application/json' \
      -H "Authorization: Bearer $CAROL" --data-binary @- > "$STREAM_LOG" 2>&1 &
STREAM_PID=$!
STOKEN=""
for _ in $(seq 1 40); do
  sleep 0.5
  STOKEN=$(sed -n 's/.*"token":"\([^"]*\)".*/\1/p' "$STREAM_LOG" | head -1)
  [ -n "$STOKEN" ] && break
done
[ -n "$STOKEN" ] || { echo "  FAIL the stream never handed over a confirmation token"; fail=1; }
# Approve the moment the token appears, before anything else: the decision has to reach the stream while it
# is still waiting. The three assertions that used to run here read the log, and the log is already on disk
# and only grows, so they run after the stream closes instead (below). Run first, they were ~1s of
# `cat`/`grep` process spawns spent while the window ran down — the demo racing itself. The response body is
# now kept and asserted rather than discarded: a refused approval (403/404/409) used to leave no trace here
# at all, hidden behind the stream's own assertions. That is the failure this makes impossible.
#
# token 一出现就批准、先于任何别的事：裁决必须在**流还在等**的时候到达它。此前跑在这里的三条断言读的是日志，
# 而日志已经落盘、只会变长，所以它们改到流关闭之后再跑（见下）。先跑的话，那是 ~1 s 的 `cat`/`grep` 进程启动、
# 花在窗口一分分收窄的时候 —— demo **与自己赛跑**。响应体现在**留着并断言**、不再丢弃：一次被拒的批准
# （403/404/409）此前在这里**不留下任何痕迹**、藏在流自己的断言后面。这正是现在让它不可能再发生的失败。
APPROVE_BODY="$(curl -s -X POST "$BASE/ai/confirmations/$STOKEN" -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $CAROL" -d '{"decision":"approve"}')"
check "the approval executed, and its own response says so" '"status":"executed"' "$APPROVE_BODY"
check "and it recorded the effect the write produced" '"effectId":' "$APPROVE_BODY"
wait $STREAM_PID 2>/dev/null || true
STREAM=$(cat "$STREAM_LOG")
check "the stream reports the tool it started" '"tool_start"' "$STREAM"
check "and asks for the confirmation the write waits on" '"confirmation_request"' "$STREAM"
# No client sends a customer id — the console names the customer in the message text. The turn reads that
# reference out of the transcript, or the write lands attached to nobody.
check "the write is attached to the customer the message named" '"customerId":1' "$STREAM"
check "the decision arrives on the stream that was still open" '"confirmation_decision"' "$STREAM"
check "and says the write it approved ran" '"success":true' "$STREAM"
check "the stream then closes with the conversation" '"done"' "$STREAM"
ECANARY="tool_start,text,confirmation_request,confirmation_decision,tool_end,done,"
check "the events arrive in the order the console renders" "$ECANARY" \
  "$(printf '%s' "$STREAM" | grep -o '"type":"[a-z_]*"' | sed 's/"type":"//;s/"//' | tr '\n' ',')"

# A wait nothing decides must close on its own terms — `done`, and **no** decision: nothing here expires
# a confirmation, so the write is still decidable out of band, and a stream saying otherwise would be
# claiming something the data does not support.
EXPIRY="$GEN_DIR/expiry.log"
printf '%s' '{"message":"给客户建一条跟进记录","customerId":1}' \
  | curl -sN -X POST "$BASE/ai/chat/stream" -H 'Content-Type: application/json' \
      -H "Authorization: Bearer $CAROL" --data-binary @- > "$EXPIRY" 2>&1 || true
check "an undecided wait closes with done" '"done"' "$(cat "$EXPIRY")"
check_absent "and carries no decision it cannot support" '"confirmation_decision"' "$(cat "$EXPIRY")"

# The gate on the management endpoint, which is the only difference between the two paths.
GATE=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$BASE/admin/ai/chat/stream" \
  -H 'Content-Type: application/json' -H "Authorization: Bearer $ALICE" -d '{"message":"hi"}')
check "the management stream is closed to a plain user (403)" "403" "$GATE"

# ── own scope, on its own ───────────────────────────────────────────────────────────────────────
# The base spec carries no policy, so a plain user holds `update` — whatever produces the 403 below,
# it cannot be a missing action. That leaves the row check, which is the branch under test.
ALICE_CUST=$(curl -s -X POST "$BASE/customers" -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $ALICE" -d '{"name":"alice-co","level":"low"}' \
  | sed -n 's/.*"id":\([0-9]*\).*/\1/p' | head -1)
BOB_CUST=$(curl -s -X POST "$BASE/customers" -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $BOB" -d '{"name":"bob-co","level":"low"}' \
  | sed -n 's/.*"id":\([0-9]*\).*/\1/p' | head -1)

NOT_MINE=$(curl -s -o /dev/null -w '%{http_code}' -X PATCH "$BASE/customers/$ALICE_CUST" \
  -H 'Content-Type: application/json' -H "Authorization: Bearer $BOB" -d '{"level":"high"}')
check "a non-owner is denied by the row check (403)" "403" "$NOT_MINE"

MINE=$(curl -s -X PATCH "$BASE/customers/$BOB_CUST" -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $BOB" -d '{"level":"high"}')
check "an owner may update their own row" '"level":"high"' "$MINE"

BOB_LIST=$(curl -s "$BASE/customers" -H "Authorization: Bearer $BOB")
check "own scope narrows the list to the caller's rows" '"name":"bob-co"' "$BOB_LIST"
check_absent "own scope keeps other owners' rows out" '"name":"alice-co"' "$BOB_LIST"

MGR_LIST=$(curl -s "$BASE/customers" -H "Authorization: Bearer $CAROL")
check "the unrestricted scope sees every row" '"name":"alice-co"' "$MGR_LIST"

# ── the second entity has a surface of its own ────────────────────────────────────────────────────
# It always had a table, a repository and a rule in the authorization source; what it did not have was
# a REST surface, so everything past the first entity was reachable only by hand. These checks fail if
# that comes back — and they also pin that a second entity is governed the same way, not less.
ALICE_FU=$(curl -s -X POST "$BASE/follow_ups" -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $ALICE" -d "{\"customerId\":$ALICE_CUST,\"note\":\"alice-fu\"}")
check "the second entity accepts a write of its own" '"note":"alice-fu"' "$ALICE_FU"
check "and stamps the caller as its owner" '"ownerUserId":"alice"' "$ALICE_FU"

curl -s -o /dev/null -X POST "$BASE/follow_ups" -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $BOB" -d "{\"customerId\":$BOB_CUST,\"note\":\"bob-fu\"}"
BOB_FU_LIST=$(curl -s "$BASE/follow_ups" -H "Authorization: Bearer $BOB")
check "own scope narrows the second entity just the same" '"note":"bob-fu"' "$BOB_FU_LIST"
check_absent "and keeps the other owner's rows out of it" '"note":"alice-fu"' "$BOB_FU_LIST"

# ── the operations chain: what was done to the business ───────────────────────────────────────────
# A second chain beside the AI one, and this is where it is read: the writes above are business
# operations and appear here, the AI turns do not (their calls have the chain next door). Refused to a
# plain caller, since it says what everyone did.
#
# 与 AI 那条并排的第二条链，这里就是读它的地方：上面那些写是**业务操作**、出现在这里；AI 的回合**不出现**
# （它们的调用有隔壁那条链）。普通调用者被拒，因为它说的是**每个人**做了什么。
OPS=$(curl -s "$BASE/audit/operations/logs" -H "Authorization: Bearer $CAROL")
check "the operations chain answers" '"total":' "$OPS"
check "a business write is on it" '"action":"CREATE","method":"POST","path":"/api/v1/customers"' "$OPS"
check "and it records who did it" '"username":"alice"' "$OPS"
check "and a non-numeric identity leaves the numeric id null" '"userId":null' "$OPS"
check "and how it ended" '"statusCode":200' "$OPS"
check_absent "the AI turns are not business operations" '"path":"/api/v1/ai/' "$OPS"
check "the operations chain is closed to a plain user" '403' \
  "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $ALICE" "$BASE/audit/operations/logs")"

# ── one token, two deciders at once ───────────────────────────────────────────────────────────────
# A token is one-shot (failure-semantics FP-2: "token 一次性，不二次执行"). Two approvals fired
# together are the case that gives "one-shot" meaning: if the app reads the token, runs the tool and
# only then forgets it, both calls pass the check and the write lands twice.
# Eight at once rather than two: bash has no barrier, so overlap is a matter of timing, and a wider
# field makes "at least two were in flight together" the likely case rather than the lucky one.
RACE_EXECUTED_TWICE=0
for _ in $(seq 1 3); do
  # The token is asked for on the stream, which is where a write's confirmation is asked for at all.
  #
  # token 在**流式**那条上要 —— 一次写的确认本来就只在那里被问起。
  stream_token "$ALICE" '{"message":"给客户建一条跟进记录","customerId":1}'
  RTOKEN="$STREAM_TOKEN"
  [ -n "$RTOKEN" ] || continue
  BEFORE=$(curl -s "$BASE/ai/tool-effects" -H "Authorization: Bearer $ALICE" | grep -o '"id":' | wc -l)
  # Bare `wait` would also wait for the demo app itself — started with `&` further up and never
  # exiting — so the script would hang there forever. Wait for these eight by pid, nobody else.
  RACE_PIDS=""
  for _ in $(seq 1 8); do
    curl -s -o /dev/null -X POST "$BASE/ai/confirmations/$RTOKEN" \
      -H 'Content-Type: application/json' -H "Authorization: Bearer $ALICE" -d '{"decision":"approve"}' &
    RACE_PIDS="$RACE_PIDS $!"
  done
  wait $RACE_PIDS || true
  AFTER=$(curl -s "$BASE/ai/tool-effects" -H "Authorization: Bearer $ALICE" | grep -o '"id":' | wc -l)
  # Exactly one, whatever the field size: the token is one-shot.
  [ "$AFTER" -eq "$((BEFORE + 1))" ] || RACE_EXECUTED_TWICE=$((RACE_EXECUTED_TWICE + 1))
done
check "a token approved by eight at once writes exactly once" "0" "$RACE_EXECUTED_TWICE"

if grep -qE "Exception" "$GEN_DIR/app.log"; then echo "  FAIL runtime exception in app.log"; fail=1; fi

echo
if [ "$fail" -eq 0 ]; then echo "PASS — generated app runs, the trust loop holds, and row scope is enforced"; else echo "FAIL"; fi
exit "$fail"
