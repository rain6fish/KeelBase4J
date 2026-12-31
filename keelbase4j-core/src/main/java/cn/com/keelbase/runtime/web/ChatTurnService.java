// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.web;

import cn.com.keelbase.runtime.conversation.ConversationMessage;
import cn.com.keelbase.runtime.conversation.ConversationStore;
import cn.com.keelbase.runtime.engine.ExecutionOutcome;
import cn.com.keelbase.runtime.engine.GovernedExecutionEngine;
import cn.com.keelbase.runtime.identity.Principal;
import cn.com.keelbase.runtime.pipeline.ChatReplier;
import cn.com.keelbase.runtime.pipeline.ChatReply;
import cn.com.keelbase.runtime.pipeline.ChatTurn;
import cn.com.keelbase.runtime.pipeline.IntentPlan;
import cn.com.keelbase.runtime.pipeline.ToolCallPlanner;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * One turn of a conversation, from the caller's words to what to say back.
 *
 * <p>Extracted because two endpoints run the same turn and differ only in how they report it: the
 * plain one answers with a body, the streaming one reports the steps as they happen. Leaving the
 * sequence in both would mean two places to keep in step, and this repository has already paid for
 * that lesson twice — a second implementation of the same thing drifts (JV-21, JV-22).
 *
 * <p>The sequence itself is the load-bearing part and it does not change between the two: the planner
 * proposes, the engine disposes, and the reply is written afterwards from what the engine actually
 * answered.
 */
@Service
public class ChatTurnService {

    /**
     * The key a navigation tool names its target with, in the result it returns.
     *
     * <p>Declared once, here, because three places have to agree on it: the tool that writes it, the
     * body the non-streaming endpoint answers with, and the event the stream carries it on. A second
     * spelling would be a route that reaches one surface and not the other.
     *
     * 导航工具在自己的结果里点名目标时用的那个键。
     *
     * <p>只在这里声明一次，因为有三处要对它一致：写下它的工具、非流式端点作答的那个 body、以及流承载它的那个事件。
     * 第二种拼法 = 一条只到得了两个面之一的路由。
     */
    public static final String NAVIGATE_TO = "navigateTo";

    /**
     * What the turn produced, in the order a caller wants to report it.
     *
     * @param plan    what the planner proposed, or {@code null} when nothing was routed
     * @param outcome what the engine did about it, or {@code null} when there was nothing to gate
     */
    public record Turn(String conversationId, IntentPlan plan, ExecutionOutcome outcome, ChatReply reply) {

        /**
         * The route this turn points at, when the tool it ran named one.
         *
         * <p>Read out of the tool's result rather than off the tool's name: a tool that failed may
         * still have named a route, and only the result says whether it did. Both endpoints report the
         * same turn and neither re-reads it — this is the one extraction, so the console and the
         * non-streaming caller cannot be told two different places.
         *
         * 本回合指向的路径 —— 当它跑的那个工具点过名时。
         *
         * <p>从工具的**结果**里读、不是从工具名猜：一个失败的工具**仍然可能**点过名，而只有结果说得清它点没点。
         * 两条端点报的是**同一个回合**，谁也不重读一次 —— 提取只有这一处，所以控制台与非流式调用方**不可能**
         * 被告知两个不同的去处。
         */
        public String navigateTo() {
            if (outcome == null || !(outcome.data() instanceof Map<?, ?> data)) {
                return null;
            }
            Object route = data.get(NAVIGATE_TO);
            return route instanceof String text && !text.isBlank() ? text : null;
        }
    }

    /**
     * <p>One reader for this, here rather than in the planner: the reference is conversation state, and this is
     * where the transcript is. A planner receives the resolved id in its context and routes on it.
     *
     * The customer the console is looking at, as it writes it into the message: 「Acme」（ID 1）.
     */
    private static final Pattern CUSTOMER_MARKER =
            Pattern.compile("[（(]\\s*ID\\s*(\\d+)\\s*[）)]", Pattern.CASE_INSENSITIVE);

    private final ToolCallPlanner planner;
    private final ChatReplier replier;
    private final ConversationStore conversations;
    private final GovernedExecutionEngine engine;

    public ChatTurnService(ToolCallPlanner planner, ChatReplier replier,
                           ConversationStore conversations, GovernedExecutionEngine engine) {
        this.planner = planner;
        this.replier = replier;
        this.conversations = conversations;
        this.engine = engine;
    }

    /**
     * The same, for a caller that holds the id as the number it used to be.
     *
     * <p>Kept because a host written against the {@code Long} slot exists, and the slot now carries
     * text. It is the same turn with the number written out, not a second path.
     *
     * 同上，给手上那个 id 仍是它从前那个数字的调用方。
     *
     * <p>留着是因为确实有照 `Long` 槽位写的宿主，而槽位现在携带文本。它就是同一轮、把数字写出来，
     * 不是第二条路。
     */
    public Turn run(String message, Long targetId, String conversationId, Principal principal) {
        return run(message, targetId == null ? null : targetId.toString(), conversationId, principal);
    }

    public Turn run(String message, String targetId, String conversationId, Principal principal) {
        return turn(message, targetId, conversationId, principal, plan -> { }, null);
    }

    /**
     * The same turn, reporting it as it happens instead of only when it is over.
     *
     * <p>The sequence does not change and neither does the turn: the planner proposes, the engine
     * disposes, and the words come afterwards from the outcome. Two things are reported earlier than
     * the finished {@link Turn} could report them, and no earlier than they are true:
     *
     * <ul>
     *   <li>{@code onPlan} fires once the proposal is settled and the engine has disposed of it, before
     *       the first word is written. That is what a caller needs to say "this turn is calling this
     *       tool" ahead of the reply rather than after it — the console draws that step first, and the
     *       frozen order puts {@code tool_start} before {@code text}.
     *   <li>{@code onDelta} receives the reply piece by piece as the replier writes it.
     * </ul>
     *
     * <p>The transcript is still written from the finished reply and only after it is finished, so a
     * stream that dies mid-answer leaves the conversation without a half-written reply. The overload
     * without these two sinks reports nothing, which is what the non-streaming caller wants.
     *
     * 同一个回合，只是**边跑边报**，而不是等它结束才报。
     *
     * <p>次序不变、回合也不变：规划器提议、引擎裁决、文字**事后**照着结局写。有两件事比「写完的 {@link Turn}」
     * 报得早，但**都不早于它们成立的那一刻**：
     *
     * <ul>
     *   <li>{@code onPlan} 在提议定下、且引擎已裁决之后触发，**早于第一个字**。调用方正是靠它在回复**之前**
     *       说出「这个回合在调哪个工具」—— 控制台先画这一步，而冻结的次序是 {@code tool_start} 在 {@code text}
     *       之前。
     *   <li>{@code onDelta} 随着 replier 落笔**逐片**收到回复。
     * </ul>
     *
     * <p>会话记录仍由**写完的**回复、且**在它写完之后**落盘，故答到一半流断掉时，会话里不会留下半句回复。
     * 不接这两个回调的那个重载什么都不报，而那正是非流式调用方要的。
     */
    public Turn run(String message, String targetId, String conversationId, Principal principal,
                    Consumer<IntentPlan> onPlan, Consumer<String> onDelta) {
        return turn(message, targetId, conversationId, principal, onPlan, onDelta);
    }

    /**
     * The one body both overloads run. {@code onDelta == null} is the non-streaming caller, and it is
     * not the same thing as a sink that ignores what it is given: the one-shot method of the replier is
     * what gets called, so a caller that did not ask for pieces never opens the streaming path of a
     * provider at all.
     *
     * 两个重载共用的一份实现。{@code onDelta == null} 是**非流式**调用方，而它与「一个收下就丢的出口」**不是
     * 一回事**：这里调的是 replier 的**一次性**方法，于是没要片段的调用方**根本不进**供应商的流式路径。
     */
    private Turn turn(String message, String targetId, String conversationId, Principal principal,
                      Consumer<IntentPlan> onPlan, Consumer<String> onDelta) {
        String id = conversations.openFor(conversationId, principal);
        conversations.append(id, principal, ConversationMessage.USER, message);

        Map<String, Object> context = new LinkedHashMap<>();
        // The generic slot first; when the caller named nothing, the conversation's own transcript is
        // asked instead. That fallback is the sample module's own notion, and a route that has none
        // simply sees this key absent — which is the point of the slot being generic.
        //
        // 通用槽位优先；调用方什么都没点名时，改去问这条会话自己的记录。那个回落是**样例模块自己的**概念，而
        // 没有这种概念的路由看到的只是这个键不存在 —— 这正是这个槽位通用化的意义。
        context.put("targetId",
                targetId == null || targetId.isBlank() ? mentionedCustomer(id) : slotValue(targetId));

        IntentPlan plan = planner.plan(message, context).orElse(null);
        ExecutionOutcome outcome = plan == null
                ? null
                : engine.execute(plan.tool(), plan.args(), principal, id);
        if (plan != null) {
            onPlan.accept(plan);
        }

        ChatReply reply = onDelta == null
                ? replier.reply(message, turns(id), outcome)
                : replier.reply(message, turns(id), outcome, onDelta);
        conversations.append(id, principal, ConversationMessage.ASSISTANT, reply.text());
        return new Turn(id, plan, outcome, reply);
    }

    /**
     * The recent turns, oldest first. The caller's own message is already among them by the time a
     * replier is asked, so a model reads the same conversation the runtime does.
     */
    public List<ChatTurn> turns(String conversationId) {
        return conversations.history(conversationId).stream()
                .map(m -> new ChatTurn(m.getRole(), m.getContent()))
                .toList();
    }

    /**
     * Which customer this conversation is about, as named in its own transcript.
     *
     * <p>Reading the transcript is what the store is for: this is not embeddings, not retrieval and not a memory
     * policy (ADR-0009 D3 — a transcript, not memory).
     *
     * <p>The console names it once — in the <em>first</em> message ("当前客户「Acme」（ID 1）。给客户建一条
     * 跟进记录"), because no frontend sends a customer id as a field. A model reads that reference wherever it
     * appears; a runtime without one has to as well, or the second write in a conversation — "再建一条" — goes
     * to a tool with nobody to act on. So the most recent mention wins, and the caller's explicit id (handled by
     * the caller of this method) beats everything.
     */
    /**
     * The slot's value in the shape routes have always received: a number when the caller's id is the
     * canonical decimal form of one, the text otherwise.
     *
     * <p>This is not a guess about which object the id names. A caller that posted {@code 7} posted a
     * number and is handed one back, exactly as before the slot carried text; a caller that posted a
     * UUID is handed the UUID. Canonical form is the rule so that nothing is rewritten — an id with a
     * leading zero is text, because turning it into {@code 123} would be this method inventing a value
     * the caller did not send.
     *
     * 槽位的值，按路由一直收到的那个形状：调用方的 id 是某个数字的规范十进制写法时给数字，否则给文本。
     *
     * <p>这不是对「这个 id 指哪个对象」做猜测。发 `7` 的调用方发的是数字，拿回的也是数字 —— 与槽位携带文本
     * 之前完全一样；发 UUID 的调用方拿到 UUID。**规范写法**是这里定的规则，为的是一处也不改写 —— 带前导零的
     * id 是文本，因为把它变成 `123` 等于本方法**造了一个调用方没发过的值**。
     */
    private static Object slotValue(String targetId) {
        try {
            long number = Long.parseLong(targetId);
            return Long.toString(number).equals(targetId) ? number : targetId;
        } catch (NumberFormatException notANumber) {
            return targetId;
        }
    }

    private Long mentionedCustomer(String conversationId) {
        List<ConversationMessage> history = conversations.history(conversationId);
        for (int i = history.size() - 1; i >= 0; i--) {
            Matcher marker = CUSTOMER_MARKER.matcher(history.get(i).getContent());
            if (marker.find()) {
                return Long.valueOf(marker.group(1));
            }
        }
        return null;
    }
}
