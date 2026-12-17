// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.pipeline;

/**
 * What a {@link ChatReplier} decided to say, and who said it.
 *
 * <p>{@code provider} and {@code model} are not decoration: a caller has to be able to tell a
 * deterministic fallback from a model's answer, and a runtime that left them blank would make the two
 * indistinguishable on the wire. {@link DeterministicReplier} names itself.
 *
 * <p>{@code usage} is the provider's own reading for the call, or {@code null} when there was none —
 * the deterministic seams have no provider, and a provider may omit the counters. It stays off the
 * hash chain and out of any new table; the contract's chat-response schema already declares it as an
 * optional object.
 *
 * <p>{@code provider} 与 {@code model} 不是装饰：调用方必须能分辨确定性回退与模型的回答，而把它们留空的
 * 运行时会令两者在线上**无法区分**。{@link DeterministicReplier} 会给自己命名。
 *
 * <p>{@code usage} 是供应商对本次调用自己给出的读数，没有时为 {@code null} —— 确定性接缝没有供应商，供应商
 * 也可能不报这两个计数。它**不进**哈希链、**不进**任何新表；契约的 chat-response schema 已把它声明为可选
 * 对象。
 */
public record ChatReply(String text, String provider, String model, ChatUsage usage) {

    public ChatReply {
        if (text == null) {
            throw new IllegalArgumentException("a reply has text");
        }
    }

    /**
     * A reply without a usage reading: the deterministic seams, and any provider that reported none.
     *
     * <p>没有用量读数的回复：确定性接缝，以及不报计数的供应商。
     */
    public ChatReply(String text, String provider, String model) {
        this(text, provider, model, null);
    }
}
