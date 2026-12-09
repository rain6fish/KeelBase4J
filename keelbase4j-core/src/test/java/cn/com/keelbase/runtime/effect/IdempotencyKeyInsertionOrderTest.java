// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import cn.com.keelbase.protocol.CanonicalJson;
import cn.com.keelbase.protocol.Json;
import cn.com.keelbase.runtime.identity.Principal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The write key must be a function of what the call means, not of how its map happened to iterate.
 * It used to be the latter: the engine folded {@code CanonicalJson.json(args)} — insertion order —
 * into the key, so one logical call reached two keys and a retry after a restart could write twice.
 * The key is now derived from the order-free {@code CanonicalJson.stable} form.
 *
 * <p>Why these four cases:
 * <ul>
 *   <li>two insertion orders stand in for two JVMs, deterministically — no reliance on
 *       {@code Map.of}'s per-JVM salt;</li>
 *   <li>two spellings of one model reply stand in for the live ingress: both Spring AI adapters
 *       parse the model's JSON with {@code Json.parse}, which keeps the document's key order;</li>
 *   <li>one case pins that the claim and the effect agree on the key for one argument string;</li>
 *   <li>one case keeps the trap that motivated dropping {@code CanonicalJson.canonical()}: it is
 *       the protocol form, whose top-level key list is a whitelist at every level, so it drops
 *       nested keys and would collide calls that differ only inside a nested object.</li>
 * </ul>
 *
 * <p>写键必须是「这次调用是什么意思」的函数，而不是「它的 map 恰好怎么迭代」的函数。它曾经是后者：
 * 引擎把 {@code CanonicalJson.json(args)}（插入序）折进键，于是一次逻辑调用会得到两个键，重启后的
 * 重试因此可能写两次。现在键改由与顺序无关的 {@code CanonicalJson.stable} 形态推导。
 *
 * <p>为什么是这四例：两种插入序确定性地代表两个 JVM，不依赖 {@code Map.of} 每 JVM 随机的盐；
 * 同一份模型回复的两种拼写代表真实入口 —— 两个 Spring AI 适配器都用 {@code Json.parse} 解模型 JSON，
 * 而它保留文档里的键序；一例钉住写声明与副作用行对同一个参数串给出同一个键；最后一例保留促使我们
 * 放弃 {@code CanonicalJson.canonical()} 的那个陷阱：它是协议形态，顶层键表在每一层都作白名单，
 * 因此会丢掉嵌套键，让只在嵌套对象里不同的两次调用撞成同一个键。
 */
class IdempotencyKeyInsertionOrderTest {

    private static final String USER = "operator-1";
    private static final String TOOL = "create_follow_up";

    private static Map<String, Object> args(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parsed(String text) {
        return (Map<String, Object>) Json.parse(text);
    }

    private static String keyOf(Map<String, Object> args) {
        return SideEffectService.idempotencyKey(USER, TOOL, CanonicalJson.json(args));
    }

    @Test
    void twoInsertionOrdersOfOneLogicalCallShareOneKey() {
        Map<String, Object> customerFirst = args(
                "customerId", 7L, "note", "call back", "dueDate", "2026-12-10");
        Map<String, Object> noteFirst = args(
                "note", "call back", "dueDate", "2026-12-10", "customerId", 7L);

        assertNotEquals(CanonicalJson.json(customerFirst), CanonicalJson.json(noteFirst),
                "the engine's stored form is still insertion order, so the two texts differ");
        assertEquals(keyOf(customerFirst), keyOf(noteFirst),
                "one logical call, one key: either spelling reaches the same claim and effect");
    }

    @Test
    void twoSpellingsOfOneModelReplyShareOneKey() {
        String replyA = "{\"customerId\": 7, \"note\": \"call back\"}";
        String replyB = "{\"note\": \"call back\", \"customerId\": 7}";

        assertEquals(keyOf(parsed(replyA)), keyOf(parsed(replyB)),
                "both Spring AI adapters keep the model's key order, so the key must not follow it");
    }

    @Test
    void theClaimAndTheEffectShareTheKeyOfOneArgumentString() {
        String argsJson = CanonicalJson.json(args("customerId", 7L, "note", "call back"));

        assertEquals(SideEffectService.idempotencyKey(USER, TOOL, argsJson),
                WriteClaimService.keyFor(new Principal(USER, "user"), TOOL, argsJson),
                "the claim arbitrates the write and the effect records it; one key or neither knows the other");
    }

    @Test
    void theProtocolCanonicalFormIsNotADropInFixForNestedArguments() {
        Map<String, Object> first = args("id", 1L,
                "filter", args("status", "open", "owner", 7L));
        Map<String, Object> second = args("id", 1L,
                "filter", args("status", "closed", "owner", 9L));

        // Flat keys: the protocol form does sort them, which is why it looks like a fix.
        // 平铺键：协议形态确实会排序，这正是它看起来像修法的原因。
        assertEquals(CanonicalJson.canonical(args("a", 1L, "b", 2L)),
                CanonicalJson.canonical(args("b", 2L, "a", 1L)));

        // Nested keys: K (the top-level key list) is a whitelist at every level, so the filter's
        // fields fall out and two different calls share one string. A key built from this would
        // answer "already executed" for a write that was never made. The stable form keeps them
        // apart, which is why it is the one the key uses.
        // 嵌套键：K（顶层键表）在每一层都作白名单，于是 filter 的字段被丢掉，两次不同的调用共用一个
        // 字符串。用它算键，会对一次从未发生的写回答「已经执行过」。稳定形态保住了它们的区别 ——
        // 键用的正是后者。
        assertEquals(CanonicalJson.canonical(first), CanonicalJson.canonical(second));
        assertNotEquals(CanonicalJson.stable(first), CanonicalJson.stable(second));
        assertNotEquals(keyOf(first), keyOf(second));
    }
}
