// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.pipeline;

/**
 * The token counters a provider reported for one model call.
 *
 * <p>Both fields are what the contract's chat-response {@code usage} object declares
 * ({@code promptTokens}, {@code completionTokens}); there is no total, because the contract does not
 * declare one. A call whose provider reported neither token has no usage reading at all, which is
 * {@code null} on {@link ChatReply} rather than a pair of zeros — zero would be a claim.
 *
 * <p>两个字段就是契约 chat-response 的 {@code usage} 所声明的（{@code promptTokens}、
 * {@code completionTokens}）；没有 total，因为契约没有声明它。供应商两个都未报的调用**没有**读数，
 * 在 {@link ChatReply} 上是 {@code null} 而不是一对零 —— 零会变成一句声明。
 */
public record ChatUsage(int promptTokens, int completionTokens) {
}
