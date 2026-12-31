// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.springai;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cn.com.keelbase.runtime.pipeline.ChatReply;
import cn.com.keelbase.runtime.pipeline.ChatUsage;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

/**
 * The reply as it is written, and what happens to a model that cannot write that way.
 *
 * <p>What reaches the caller is a <b>delta</b> per provider chunk — never the text so far. That is not
 * a style choice: the console appends every piece it receives, so a cumulative piece would show the
 * answer several times over. The joined text is still what the reply carries, because the transcript
 * is written from it.
 *
 * <p>A model implemented against the blocking interface only says so with an
 * {@link UnsupportedOperationException}; the adapter then asks it once, the blocking way, and hands the
 * whole answer over as a single piece. A start-over is safe only while nothing has been said — the
 * fallback is deliberately not applied after the first piece.
 *
 * 回复边写边交的样子，以及一个不会这样写的模型会遇到什么。
 *
 * <p>到调用方手里的是**每个供应商 chunk 一个增量** —— 绝不是「到目前为止的全文」。这不是风格问题：控制台
 * 收到一帧追加一帧，交累积全文会把答案显示好几遍。拼好的全文仍由 reply 携带，因为会话记录是照它写的。
 *
 * <p>只实现了阻塞接口的模型用 {@link UnsupportedOperationException} 说明这一点；适配器随后按**阻塞**方式
 * 问它一次，把整段答案作为**一片**交出。**从头再来**只在**一个字都没说出去**时安全 —— 这个降级刻意不用在
 * 第一片之后。
 */
class SpringAiChatReplierStreamingTest {

    @Test
    void thePiecesReachTheCallerInOrderAndJoinIntoTheReply() {
        List<String> pieces = new ArrayList<>();

        ChatReply reply = streamingReplier("Done", " — the", " turn ran.")
                .reply("hello", List.of(), null, pieces::add);

        assertEquals(List.of("Done", " — the", " turn ran."), pieces,
                "deltas, in the order the provider wrote them");
        assertEquals("Done — the turn ran.", reply.text(), "and the reply carries the joined text");
    }

    @Test
    void theUsageComesFromTheChunkThatReportedIt() {
        ChatReply reply = streamingReplier("hi", " there").reply("hello", List.of(), null, piece -> { });

        assertEquals(new ChatUsage(7, 9), reply.usage(),
                "the last chunk that reported counters is the one the reply carries");
    }

    @Test
    void aModelThatCannotStreamIsAnsweredInOnePiece() {
        List<String> pieces = new ArrayList<>();
        ChatModel blockingOnly = prompt -> response("hi there", null);

        ChatReply reply = new SpringAiChatReplier(ChatClient.create(blockingOnly), "test-model", "")
                .reply("hello", List.of(), null, pieces::add);

        assertEquals("hi there", reply.text(), "the same answer, one-shot");
        assertEquals(List.of("hi there"), pieces, "the fallback says it once rather than not at all");
    }

    /** A model that streams the given pieces; the last one carries counters, as a provider often does. */
    private static SpringAiChatReplier streamingReplier(String... pieces) {
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                throw new AssertionError("the streaming path must not fall back when streaming works");
            }

            @Override
            public Flux<ChatResponse> stream(Prompt prompt) {
                List<ChatResponse> chunks = new ArrayList<>();
                for (int i = 0; i < pieces.length; i++) {
                    boolean last = i == pieces.length - 1;
                    chunks.add(response(pieces[i], last ? usage(7, 9) : null));
                }
                return Flux.fromIterable(chunks);
            }
        };
        return new SpringAiChatReplier(ChatClient.create(model), "test-model", "");
    }

    private static ChatResponse response(String text, Usage usage) {
        ChatResponseMetadata.Builder metadata = ChatResponseMetadata.builder();
        if (usage != null) {
            metadata.usage(usage);
        }
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))), metadata.build());
    }

    private static Usage usage(int promptTokens, int completionTokens) {
        return new Usage() {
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
        };
    }
}
