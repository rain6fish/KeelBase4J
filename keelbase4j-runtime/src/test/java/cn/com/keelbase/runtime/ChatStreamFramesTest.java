// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.com.keelbase.protocol.Json;
import cn.com.keelbase.protocol.WireSchemas;
import cn.com.keelbase.runtime.engine.ExecutionOutcome;
import cn.com.keelbase.runtime.pipeline.ChatReplier;
import cn.com.keelbase.runtime.pipeline.ChatReply;
import cn.com.keelbase.runtime.pipeline.ChatTurn;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;

/**
 * The reply's grain on the stream: one frame per piece the replier wrote.
 *
 * <p>Before this, the stream sent the finished reply as exactly one {@code text} frame, however long
 * it took to write — a stream in shape and a replay in fact. The frozen {@code sse-event} set never
 * said a turn carries one such frame: its {@code text} branch validates a frame, and every console
 * appends each one it receives. So what this test pins is the runtime catching up with the shape the
 * contract and the readers already had.
 *
 * <p>The pieces are deliberately <b>deltas</b>. A replier that sent the text so far would pass a test
 * that only counted frames while the console showed every word again — which is why the assertion is
 * on the concatenation rather than on the pieces.
 *
 * 回复在流上的**颗粒**：replier 写了几片，就发几帧。
 *
 * <p>在此之前，流把写完的回复作为**恰好一帧** {@code text} 发出，不论写它花了多久 —— 形状上是流，
 * 事实上是一次回放。冻结的 {@code sse-event} 集**从来没说过**一个回合只带一帧：它的 {@code text} 分支
 * 校验的是**一帧**，而每个控制台都是**收到一帧追加一帧**。所以这个测试钉的，是运行时**追上**契约与读者
 * 本来就有的形状。
 *
 * <p>片段刻意是**增量**。一个发「到目前为止的全文」的 replier，能通过只数帧数的测试，而控制台上每个词
 * 都会再显示一遍 —— 所以断言落在**拼接结果**上，而不是落在片段上。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ChatStreamFramesTest {

    /** A replier that writes in three pieces, the way a provider streaming under it would. */
    @TestConfiguration
    static class AReplierThatWritesInPieces {

        @Bean
        ChatReplier piecewiseReplier() {
            return new ChatReplier() {
                @Override
                public ChatReply reply(String message, List<ChatTurn> history, ExecutionOutcome outcome) {
                    throw new AssertionError("the streaming path must use the reporting overload");
                }

                @Override
                public ChatReply reply(String message, List<ChatTurn> history, ExecutionOutcome outcome,
                                       Consumer<String> onDelta) {
                    List.of("Done", " — the turn", " ran.").forEach(onDelta);
                    return new ChatReply("Done — the turn ran.", "piecewise", "none");
                }
            };
        }
    }

    @LocalServerPort
    int port;

    @Value("${keelbase.delegation.secret}")
    String delegationSecret;

    @Test
    @Timeout(20)
    void theReplyArrivesOneFramePerPiece() throws Exception {
        List<Map<String, Object>> events = new ArrayList<>();
        try (BufferedReader reader = openStream("alice", "你好")) {
            String line;
            while ((line = reader.readLine()) != null) {
                Map<String, Object> event = readEvent(line);
                if (event != null) {
                    events.add(event);
                }
            }
        }

        assertEquals(List.of("text", "text", "text", "done"), types(events),
                "three pieces, three frames, and the turn closes: " + events);
        assertEquals("Done — the turn ran.", textOf(events),
                "the frames are deltas: their concatenation is the reply, not three copies of it");
        // Every frame is held to the frozen event set, exactly as the single-frame turn was: the grain
        // changed, the shape did not.
        //
        // 每一帧都拿冻结的事件集来量，与单帧那个回合**完全一样**：变的是颗粒，不是形状。
        events.forEach(event -> WireSchemas.assertConformsTo(event, "sse-event"));
    }

    private BufferedReader openStream(String user, String message) throws Exception {
        String bearer = TestTokens.forUser(user, delegationSecret);
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + "/api/v1/ai/chat/stream"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + bearer)
                .timeout(Duration.ofSeconds(15))
                .POST(HttpRequest.BodyPublishers.ofString("{\"message\":\"" + message + "\"}",
                        StandardCharsets.UTF_8))
                .build();
        HttpResponse<InputStream> response =
                HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofInputStream());
        assertEquals(200, response.statusCode(), "the stream must open");
        assertTrue(response.headers().firstValue("content-type").orElse("").contains("text/event-stream"),
                "and be a stream, not a body");
        return new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8));
    }

    private static Map<String, Object> readEvent(String line) {
        if (!line.startsWith("data:")) {
            return null;
        }
        return asMap(Json.parse(line.substring(5).trim()));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return (Map<String, Object>) value;
    }

    private static List<String> types(List<Map<String, Object>> events) {
        return events.stream().map(event -> String.valueOf(event.get("type"))).toList();
    }

    private static String textOf(List<Map<String, Object>> events) {
        return events.stream()
                .filter(event -> "text".equals(event.get("type")))
                .map(event -> String.valueOf(event.get("content")))
                .reduce("", String::concat);
    }
}
