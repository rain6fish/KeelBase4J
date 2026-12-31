// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.pipeline;

import cn.com.keelbase.runtime.engine.ExecutionOutcome;
import java.util.List;
import java.util.function.Consumer;

/**
 * Where the words come from — the second AI seam, alongside {@link ToolCallPlanner}.
 *
 * <p>{@code ToolCallPlanner} answers "what should be called"; this answers "what should be said".
 * They are separate because a runtime can have one without the other: the rule-based planner routes
 * without a model, and the deterministic replier below describes what happened without one.
 *
 * <p>The runtime binds no provider (ADR-0005, ADR-0009 D2). A model-backed implementation belongs to
 * an adapter outside this module — the Spring AI adapter is one — and the deployment decides whether
 * it is present. What the runtime owns is the seam and a default that works with no model at all.
 */
public interface ChatReplier {

    /**
     * What to say back.
     *
     * @param message the caller's words
     * @param history the conversation so far, oldest first — what a model needs to answer in context
     * @param outcome what the engine did with this turn, or {@code null} when nothing was routed. The
     *                runtime rather than the replier decides what may run, so this is a fact to
     *                describe, never something a replier can influence.
     */
    ChatReply reply(String message, List<ChatTurn> history, ExecutionOutcome outcome);

    /**
     * The same, reporting the words as they are written.
     *
     * <p>A replier that has a provider streaming under it can hand each piece over as it arrives; a
     * replier that does not is not asked to pretend. The default is therefore the honest degradation —
     * call the one-shot method and hand over its whole answer as a single piece — so an implementation
     * written before this method existed keeps working, and a host's own replier keeps compiling.
     *
     * <p>What goes to {@code onDelta} is a <b>delta</b>, never the text so far: the frozen event that
     * carries it is appended to by every reader (the console does {@code content += delta}), so a
     * cumulative piece would appear several times over. Empty pieces are not sent — an empty frame is
     * not a word.
     *
     * 与上面同一个回复，只是把文字**边写边交**出来。
     *
     * <p>底下接着流式供应商的 replier 可以把每一片**到手就交**；没有这个能力的 replier 不被要求假装有。
     * 所以默认实现就是那条诚实的降级 —— 调一次性那个方法，把整段答案作为**一片**交出 —— 于是这个方法出现
     * 之前写的实现**照常工作**，宿主自己的 replier 也**照常编译**。
     *
     * <p>交给 {@code onDelta} 的是**增量**，绝不是「到目前为止的全文」：承载它的那个冻结事件，读者是**逐帧累加**
     * 的（控制台写的是 {@code content += delta}），交一份累积全文会让文字出现好几遍。空的片段**不发** ——
     * 一个空帧不是一个字。
     */
    default ChatReply reply(String message, List<ChatTurn> history, ExecutionOutcome outcome,
                            Consumer<String> onDelta) {
        ChatReply reply = reply(message, history, outcome);
        if (reply != null && reply.text() != null && !reply.text().isEmpty()) {
            onDelta.accept(reply.text());
        }
        return reply;
    }
}
