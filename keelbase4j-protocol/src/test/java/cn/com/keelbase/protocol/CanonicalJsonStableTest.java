// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * {@link CanonicalJson#stable} is the order-free form the write key rests on: two spellings of one
 * logical value must give one string, every key must survive, and array order must still mean
 * something. Each case below is a property the key depends on.
 *
 * <p>{@link CanonicalJson#stable} 是写键所依赖的、与顺序无关的形态：同一个逻辑值的两种拼写必须
 * 给出同一个字符串、每个键都必须存活、而数组顺序仍要有意义。下面每一例都是键所依赖的一条性质。
 */
class CanonicalJsonStableTest {

    private static Map<String, Object> args(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return map;
    }

    @Test
    void insertionOrderAtEveryLevelDoesNotChangeTheBytes() {
        Map<String, Object> one = args("b", 2L, "a", args("y", 1L, "x", 2L));
        Map<String, Object> another = args("a", args("x", 2L, "y", 1L), "b", 2L);

        assertEquals(CanonicalJson.stable(one), CanonicalJson.stable(another));
    }

    @Test
    void nestedKeysThatTheProtocolFormWouldDropAreKept() {
        Map<String, Object> value = args("filter", args("status", "open", "owner", 7L), "id", 1L);

        assertEquals("{\"filter\":{\"owner\":7,\"status\":\"open\"},\"id\":1}",
                CanonicalJson.stable(value));
        assertEquals("{\"filter\":{},\"id\":1}", CanonicalJson.canonical(value),
                "the protocol form is lossy here, which is why the key does not use it");
    }

    @Test
    void arrayOrderIsStillSignificant() {
        assertNotEquals(CanonicalJson.stable(List.of(1L, 2L)),
                CanonicalJson.stable(List.of(2L, 1L)));
        assertEquals(CanonicalJson.stable(List.of(args("a", 1L, "b", 2L))),
                CanonicalJson.stable(List.of(args("b", 2L, "a", 1L))));
    }

    @Test
    void scalarsMatchThePlainForm() {
        for (Object scalar : new Object[] {null, "text", true, 7L, 1.5}) {
            assertEquals(CanonicalJson.json(scalar), CanonicalJson.stable(scalar));
        }
    }
}
