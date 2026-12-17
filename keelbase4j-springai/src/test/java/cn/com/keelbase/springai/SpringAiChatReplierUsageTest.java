// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.springai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import cn.com.keelbase.runtime.pipeline.ChatReply;
import cn.com.keelbase.runtime.pipeline.ChatUsage;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

/**
 * The provider's token counters reach the reply, and only when it reported both.
 *
 * <p>Three cases, because "absent" has two shapes that must not collapse into a zero reading: a
 * provider that reported nothing, and a provider that reported only half. The contract's
 * {@code usage} object requires both counters, so a half reading is no reading; emitting
 * {@code {promptTokens: 3, completionTokens: 0}} would claim a completion that was not measured.
 *
 * <p>供应商的 token 计数到达回复，且只在两个都报了时到达。
 *
 * <p>三个用例，因为「缺席」有两种形状，都不能塌成零读数：什么都不报的供应商，与只报一半的供应商。契约的
 * {@code usage} 要求两个计数，故半份读数等于没有读数；发出
 * {@code {promptTokens: 3, completionTokens: 0}} 等于宣称一次**没测过**的 completion。
 */
class SpringAiChatReplierUsageTest {

    @Test
    void theProvidersCountersReachTheReply() {
        ChatReply reply = replier(3, 5).reply("hello", List.of(), null);

        assertEquals("hi", reply.text());
        assertEquals(new ChatUsage(3, 5), reply.usage());
    }

    @Test
    void aProviderThatReportsNothingLeavesUsageAbsent() {
        ChatReply reply = replier(null, null).reply("hello", List.of(), null);

        assertEquals("hi", reply.text());
        assertNull(reply.usage(), "nothing reported is not a zero reading");
    }

    @Test
    void halfAReadingIsNotAReading() {
        assertNull(replier(3, null).reply("hello", List.of(), null).usage());
        assertNull(replier(null, 5).reply("hello", List.of(), null).usage());
    }

    /** A model that answers "hi" and reports the counters it was given. */
    private static SpringAiChatReplier replier(Integer promptTokens, Integer completionTokens) {
        ChatModel model = prompt -> new ChatResponse(
                List.of(new Generation(new AssistantMessage("hi"))),
                ChatResponseMetadata.builder().usage(new Usage() {
                    @Override
                    public Integer getPromptTokens() {
                        return promptTokens;
                    }

                    @Override
                    public Integer getCompletionTokens() {
                        return completionTokens;
                    }

                    @Override
                    public Object getNativeUsage() {
                        return null;
                    }
                }).build());
        return new SpringAiChatReplier(ChatClient.create(model), "test-model", "");
    }
}
