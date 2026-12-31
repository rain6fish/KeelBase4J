// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.web;

import cn.com.keelbase.protocol.ConfirmationLifecycle;
import cn.com.keelbase.runtime.engine.ExecutionOutcome;
import cn.com.keelbase.runtime.governance.ConfirmationWatchers;
import cn.com.keelbase.runtime.identity.CurrentPrincipal;
import cn.com.keelbase.runtime.identity.Principal;
import cn.com.keelbase.runtime.pipeline.IntentPlan;
import cn.com.keelbase.runtime.tool.AiTool;
import cn.com.keelbase.runtime.tool.ToolRegistry;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * The streaming entry point, in the shape the web console reads (ADR-0010).
 *
 * <p>It exists because the console's writes need it, not for a typing effect. The confirmation card
 * is built from a {@code confirmation_request} event, and — the reason this stream stays open rather
 * than closing when the turn is done — <b>some decisions are not the client's to make</b>. A
 * confirmation decided on another surface, or one whose wait simply expires, has to reach an open
 * view; the drawer's own approve is settled by its own request and does not need this.
 *
 * <p>The stream therefore ends in one of two ways. A decision arrives — from anywhere — and the
 * stream reports it and closes. Or the wait runs out and nothing decided it, in which case the stream
 * closes <em>without</em> a decision, because under v2 an expired wait does not end a confirmation:
 * the write is still decidable, and saying otherwise here would be a lie the data does not support.
 *
 * <p>Both paths — {@code /ai/chat/stream} and {@code /admin/ai/chat/stream} — land here, because the
 * console picks its endpoint by the caller's role. They are the same handler rather than two
 * assistants: this runtime has one set of tools, and inventing a second set so that an endpoint name
 * looks implemented is exactly the kind of thing not to do. See ADR-0010 D5.
 */
@RestController
public class ChatStreamController {

    /**
     * Slack over the wait, so that the emitter's own timeout does not fire first and cut off the
     * {@code done} event the caller is waiting for.
     */
    private static final long TIMEOUT_SLACK_MILLIS = 5_000L;

    private final CurrentPrincipal principals;
    private final ChatTurnService turns;
    private final ConfirmationWatchers watchers;
    private final ToolRegistry tools;
    private final TaskScheduler scheduler;
    private final long waitMillis;

    public ChatStreamController(CurrentPrincipal principals, ChatTurnService turns,
                                ConfirmationWatchers watchers, ToolRegistry tools,
                                TaskScheduler scheduler,
                                @Value("${keelbase.chat.stream-wait-ms:0}") long configuredWait) {
        this.principals = principals;
        this.turns = turns;
        this.watchers = watchers;
        this.tools = tools;
        this.scheduler = scheduler;
        // How long a stream waits for a decision: the confirmation's own in-conversation window. A
        // deployment may shorten it (a test does); zero means "the contract's".
        this.waitMillis = configuredWait > 0 ? configuredWait : ConfirmationLifecycle.DEFAULT_TTL_MILLIS;
    }

    @PostMapping("/ai/chat/stream")
    public SseEmitter stream(@RequestBody ChatRequest request) {
        return open(request, principals.current());
    }

    /**
     * The console's endpoint when its caller is an administrator. The gate is the whole difference
     * between the two paths — same turn, same tools, same governance — and it is the reference's own
     * arrangement: its admin route carries {@code manage all}, and this runtime answers the same way
     * rather than pretending to have a second assistant behind the name (D5).
     */
    @PostMapping("/admin/ai/chat/stream")
    public SseEmitter adminStream(@RequestBody ChatRequest request) {
        Principal principal = principals.current();
        if (!principal.isManager()) {
            throw new AccessDeniedException(
                    "the management conversation endpoint is for administrators");
        }
        return open(request, principal);
    }

    private SseEmitter open(ChatRequest request, Principal principal) {
        SseEmitter emitter = new SseEmitter(waitMillis + TIMEOUT_SLACK_MILLIS);
        AtomicBoolean gone = new AtomicBoolean();
        try {
            ChatTurnService.Turn turn = turns.run(
                    request.message(), request.targetId(), request.conversationId(), principal,
                    plan -> sendUnlessGone(emitter, gone, "tool_start", Map.of("toolStart", toolStart(plan))),
                    delta -> sendUnlessGone(emitter, gone, "text", Map.of("content", delta)));

            if (gone.get()) {
                // The caller hung up mid-answer. The turn itself finished and the transcript has its
                // reply — that is the whole reason a frame is allowed to fail — but there is nobody left
                // to send the closing events to, so the stream ends here instead of reporting a turn to
                // a reader that is no longer there.
                //
                // 调用方在作答途中挂断了。回合本身已经跑完、会话记录里也有它的回复 —— 这正是**允许帧失败**的
                // 全部理由 —— 但收尾的事件已经无人可发，所以流就在这里结束，而不是对着已经不在的读者报告一个回合。
                emitter.complete();
                return emitter;
            }

            // The reply has already gone out as its own `text` frames, one per piece the replier wrote,
            // and the frozen order is unchanged: `tool_start` was sent before the first piece, and the
            // events below follow the last one — because the turn reports its proposal before it
            // writes, not because anything is buffered.
            //
            // A navigation turn names a route, and the console reads it off an event of its own rather
            // than out of the reply's prose: the reply says "opened" in whatever words the model chose,
            // and the route is the part that has to be acted on. The frozen event set declares this
            // name, and its place is after the text — where the console's own rendering of a turn has
            // already begun.
            //
            // 回复**已经**作为自己的 `text` 帧逐片发出去了，一片一帧；冻结的次序没有变 —— `tool_start`
            // 在第一片**之前**就已发出，下面这些事件跟在**最后一片之后** —— 靠的是回合**先报提议、后落笔**，
            // 不是靠把文字攒起来再发。
            //
            // 导航回合会点名一条路径，控制台从**它自己的事件**里读、不从 reply 的散文里抠：reply 用模型挑的
            // 词说「已打开」，而**要被执行的是那条路径**。冻结的事件集**声明了这个名字**，它的位置在 text
            // **之后** —— 那是控制台自己渲染一个回合**已经开始**的位置。
            String navigateTo = turn.navigateTo();
            if (navigateTo != null) {
                send(emitter, "navigate", Map.of("route", navigateTo));
            }

            ExecutionOutcome outcome = turn.outcome();
            if (outcome != null && "pending_confirmation".equals(outcome.status())) {
                send(emitter, "confirmation_request", Map.of("confirmation", confirmation(turn)));
                awaitDecision(emitter, outcome.token(), turn);
                return emitter;
            }
            finish(emitter, turn);
        } catch (RuntimeException e) {
            emitter.completeWithError(e);
        }
        return emitter;
    }

    /**
     * Hold the stream open until somebody decides, then report and close. Registered against the
     * token, so the decision can arrive on a different request — which is the whole point.
     */
    private void awaitDecision(SseEmitter emitter, String token, ChatTurnService.Turn turn) {
        watchers.watch(token,
                decision -> {
                    send(emitter, "confirmation_decision", Map.of("confirmationDecision", decision));
                    send(emitter, "tool_end", Map.of("toolEnd", Map.of(
                            "name", turn.plan().tool(),
                            "success", Boolean.TRUE.equals(decision.get("success")))));
                    send(emitter, "done", Map.of("conversationId", turn.conversationId()));
                    emitter.complete();
                },
                () -> {
                    send(emitter, "done", Map.of("conversationId", turn.conversationId()));
                    emitter.complete();
                });

        // The wait's own deadline, a step ahead of the emitter's: the container's timeout would end
        // the response where it stands, with no closing event, and a caller reading that cannot tell
        // it from a dropped connection. Firing first is what lets this stream say it is done.
        ScheduledFuture<?> expiry = scheduler.schedule(
                () -> watchers.expired(token), Instant.now().plusMillis(waitMillis));

        Runnable release = () -> {
            watchers.stop(token);
            expiry.cancel(false);
        };
        emitter.onCompletion(release);
        emitter.onError(disconnected -> release.run());
        emitter.onTimeout(release);
    }

    private void finish(SseEmitter emitter, ChatTurnService.Turn turn) {
        if (turn.outcome() != null) {
            send(emitter, "tool_end", Map.of("toolEnd", Map.of(
                    "name", turn.plan().tool(),
                    "success", "executed".equals(turn.outcome().status()))));
        }
        send(emitter, "done", Map.of("conversationId", turn.conversationId()));
        emitter.complete();
    }

    /** A write is a tool that produces a result; a read produces none. */
    private Map<String, Object> toolStart(IntentPlan plan) {
        AiTool tool = tools.require(plan.tool());
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("name", tool.name());
        // The frozen `toolStart` requires `summary`, and it is a `presentationText` — a `key` plus an
        // English `fallback` (and optional `params`) — not a bare string. This runtime has no
        // presentation layer, so the fallback is the tool's own name-keyed description and the key is
        // derived from the tool name in the shape the contract's samples use
        // (`ai.present.write.createFollowupTask`): `ai.present.` + `write`/`read` + the tool name in
        // camel case. No `params`: the runtime does not arrange arguments into prose, and inventing
        // placeholders here would promise a rendering it cannot produce.
        //
        // 冻结的 `toolStart` **要求** `summary`，而它是一行 **`presentationText`** —— `key` 加英文
        // `fallback`（以及可选 `params`），**不是裸字符串**。本运行时没有「呈现」层，故 `fallback` 仍是
        // 工具自己那句**按名字**的描述，`key` 则按契约样例的形状（`ai.present.write.createFollowupTask`）
        // 从**工具名**派生：`ai.present.` + `write`/`read` + 工具名的骆驼写法。**不带 `params`**：运行时
        // 不把参数排成散文，在这里编占位符，等于许诺一个它渲染不出来的东西。
        start.put("summary", presentationText(tool));
        start.put("arguments", plan.args());
        start.put("isWrite", tool.resultType() != null);
        // The risk level does belong on this channel: it goes to the user's own console, not to a
        // model. The rule about withholding it is about prompts.
        start.put("riskLevel", tool.riskLevel());
        return start;
    }

    /**
     * The one line of presentation text a {@code tool_start} carries: a semantic key and the English
     * fallback this runtime can actually fill in.
     *
     * <p>The contract does not fix the key vocabulary; its samples derive it from the action
     * ({@code ai.present.write.createFollowupTask}). This runtime follows that shape, taking the
     * write/read half from the same switch that decides {@code isWrite}:
     * {@code ai.present.<write|read>.<toolNameCamel>}.
     *
     * 一个 `tool_start` 携带的那一行呈现文案：语义 key，以及本运行时**真能**填上的英文 fallback。
     *
     * <p>契约没有定死 key 的词表；它的样例从**动作**派生（`ai.present.write.createFollowupTask`）。
     * 本运行时照这个形状走，write/read 那一半取的是与 `isWrite` 同一条判据：
     * `ai.present.<write|read>.<工具名骆驼写法>`。
     */
    private Map<String, Object> presentationText(AiTool tool) {
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("key", "ai.present." + (tool.resultType() != null ? "write." : "read.")
                + camelCase(tool.name()));
        text.put("fallback", tool.description());
        return text;
    }

    /** {@code create_followup} → {@code createFollowup}, the shape the contract's sample keys use. */
    private static String camelCase(String name) {
        StringBuilder camel = new StringBuilder();
        boolean capitalise = false;
        for (char c : name.toCharArray()) {
            if (c == '_') {
                capitalise = true;
            } else {
                camel.append(capitalise ? Character.toUpperCase(c) : c);
                capitalise = false;
            }
        }
        return camel.toString();
    }

    private Map<String, Object> confirmation(ChatTurnService.Turn turn) {
        Map<String, Object> confirmation = new LinkedHashMap<>();
        confirmation.put("token", turn.outcome().token());
        confirmation.put("toolName", turn.plan().tool());
        confirmation.put("arguments", turn.plan().args());
        // R3 — the operator confirms their own write, which the frozen vocabulary calls `immediate`;
        // the runtime implements neither of the other two, `approval` (an R4 two-person decision) or
        // `run` (one authorisation for a whole batch). It used to say `"confirmation"` — a value that
        // appears in no enum the contract or the reference writes, and that this runtime's own read side
        // never spoke either: `/ai/my/confirmations` has always reported `immediate` for these rows.
        //
        // R3 —— 操作者确认自己的写，而冻结词表管这叫 `immediate`；另外两个本运行时**都不实现** ——
        // `approval`（R4 的双人裁决）与 `run`（对一整批的一次授权）。它此前写的是 `"confirmation"` ——
        // 一个**契约与参照实现都不写的取值**，而本运行时**自己的读侧**也从没说过它：
        // `/ai/my/confirmations` 对这些行一直报的就是 `immediate`。
        confirmation.put("mode", "immediate");
        return confirmation;
    }

    /**
     * One event for a caller who may have hung up since the last one.
     *
     * <p>A refused write must not travel back into the turn. The reply reaches the transcript after the
     * replier returns, so an exception raised here would cost the caller a reply that had already been
     * produced — for a write, a result nobody will ever see. A failed send therefore stops the frames
     * and nothing else: the turn runs to its end, exactly as it did when every event was sent after it.
     *
     * 发给一个可能在上一条之后已经挂断的调用方。
     *
     * <p>被拒的写**不能**顺着调用栈回到回合内部。回复是在 replier 返回**之后**才写进会话记录的，这里抛出的
     * 异常会让一次**已经产出**的回复丢掉 —— 对一次写来说，就是结果到了无人处。所以发送失败只让帧停下、别的
     * 都不变：回合照常跑到结尾，与「所有事件都在它结束之后才发」时完全一样。
     */
    void sendUnlessGone(SseEmitter emitter, AtomicBoolean gone, String type, Map<String, Object> payload) {
        if (gone.get()) {
            return;
        }
        try {
            send(emitter, type, payload);
        } catch (RuntimeException clientGone) {
            gone.set(true);
        }
    }

    /**
     * One event. The {@code type} travels inside the JSON as well as on the {@code event:} line,
     * because that is what the console parses; the name is there for anything reading the stream
     * directly.
     */
    private void send(SseEmitter emitter, String type, Map<String, Object> payload) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", type);
        event.putAll(payload);
        try {
            emitter.send(SseEmitter.event().name(type).data(event, MediaType.APPLICATION_JSON));
        } catch (Exception e) {
            throw new IllegalStateException("could not send the '" + type + "' event", e);
        }
    }
}
