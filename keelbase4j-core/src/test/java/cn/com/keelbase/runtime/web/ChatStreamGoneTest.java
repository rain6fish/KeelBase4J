// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * A caller who has hung up stops the frames, not the turn.
 *
 * <p>The reply reaches the transcript after the replier returns, so an exception raised by a send
 * would take an already-produced reply with it — and for a write, a result nobody would ever see.
 * This pins the guard that keeps that from happening: the first refused write marks the stream gone,
 * later writes are not attempted at all, and neither escapes. The end-to-end path is the same
 * mechanism, so what is asserted here is the whole of it.
 *
 * 挂断的调用方**停下的是帧，不是回合**。
 *
 * <p>回复是在 replier 返回**之后**才写进会话记录的，所以一个发送抛出的异常会带走一次**已经产出**的回复 ——
 * 对一次写来说，就是结果到了无人处。这里钉住的正是防这件事的那道闸：第一次被拒的写把流标记为已断，之后的写
 * **不再尝试**，两者都不外抛。端到端走的是同一个机制，故这里断言的就是它的全部。
 */
class ChatStreamGoneTest {

    @Test
    void theFirstRefusedWriteMarksTheStreamGoneAndTheRestAreNotAttempted() {
        // Only the send guard is exercised here; the controller's other collaborators are not
        // reachable from it, which is why they are absent rather than faked.
        //
        // 这里只走发送那道闸；控制器的其余协作者从它那里够不到，所以不给假件、直接留空。
        ChatStreamController controller = new ChatStreamController(null, null, null, null, null, null, 0);
        AtomicBoolean gone = new AtomicBoolean();
        AtomicInteger attempts = new AtomicInteger();
        SseEmitter hungUp = new SseEmitter() {
            @Override
            public void send(SseEventBuilder builder) throws IOException {
                attempts.incrementAndGet();
                throw new IOException("the caller hung up");
            }
        };

        controller.sendUnlessGone(hungUp, gone, "text", Map.of("content", "first"));

        assertTrue(gone.get(), "a refused write marks the stream gone");

        controller.sendUnlessGone(hungUp, gone, "text", Map.of("content", "second"));

        assertTrue(gone.get(), "and it stays gone");
        assertEquals(1, attempts.get(), "the write after it is not attempted at all");
    }
}
