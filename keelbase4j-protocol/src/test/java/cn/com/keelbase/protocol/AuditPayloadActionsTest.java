// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Conformance: reproduce {@code audit-payload-actions-v1-vector.json} — the closed {@code action}
 * vocabulary is versioned, so {@code claim_settle} is legal under v5 and refused under v4.
 *
 * <p>The vector is the cross-side artefact: the contract runner checks it, and this class makes the
 * Java side check the same five cases rather than relying on the word merely appearing in
 * {@code AuditAction}. Each case names the schema it is judged by, so the check follows the vector
 * instead of a hand-copied version. The refusal is asserted to be a refusal <em>of that word</em> —
 * "value outside the frozen enum: claim_settle" — because a silent pass on the v4 case would turn the
 * version boundary into no boundary at all.
 *
 * <p>The second test pins the shape of the change itself: v5's enum is v4's plus exactly
 * {@code claim_settle}. "v4 rejects it" alone would stay true if v5 had also grown a word the vector
 * never opened.
 *
 * Conformance：复现 {@code audit-payload-actions-v1-vector.json} —— 闭的 {@code action} 词表是**带版本**的，
 * 故 `claim_settle` 在 v5 下合法、在 v4 下被拒。
 *
 * <p>这份向量就是**跨侧**的判据：契约仓的 runner 查它，本类让 Java 侧查同样的五条 case，而不是只靠
 * `AuditAction` 里出现过这个词。每条 case 自己声明由哪份 schema 判，于是检查跟着向量走，而不是跟着一份
 * 手抄的版本。拒绝断言要落在**拒绝的是这个词**上 ——「value outside the frozen enum: claim_settle」——
 * 因为 v4 那条若悄悄通过，版本边界就等于不存在。
 *
 * <p>第二条测试钉的是这次改动本身的形状：v5 的枚举 = v4 的枚举 + 恰好 `claim_settle`。只断言「v4 拒它」
 * 在 v5 同时多开了别的词时仍然成立，而那正是向量没有开的门。
 */
class AuditPayloadActionsTest {

    private static final String VECTOR = "audit-payload-actions-v1-vector.json";

    @TestFactory
    List<DynamicTest> everyCaseAgreesWithTheSchemaItNames() {
        Map<String, Object> vector = Vectors.map(Vectors.read(VECTOR));
        List<Object> cases = Vectors.list(vector, "cases");
        assertTrue(cases.size() >= 5, "the vector pins the five cases it names");

        return Vectors.dynamic(cases, raw -> {
            Map<String, Object> testCase = Vectors.map(raw);
            String name = Vectors.str(testCase, "name");
            Map<String, Object> schema = Vectors.map(Vectors.read(Vectors.str(testCase, "schema")));
            Map<String, Object> payload = Vectors.map(testCase.get("in"));
            boolean expected = Boolean.TRUE.equals(Vectors.map(testCase.get("expect")).get("legal"));

            if (expected) {
                WireSchemas.assertConforms(payload, schema);
            } else {
                AssertionError refusal = assertThrows(AssertionError.class,
                        () -> WireSchemas.assertConforms(payload, schema), name);
                String action = String.valueOf(payload.get("action"));
                assertTrue(refusal.getMessage().contains(action),
                        name + ": the refusal names the action it refused, got: "
                                + refusal.getMessage());
                assertTrue(refusal.getMessage().contains("frozen enum"),
                        name + ": the refusal is the closed-enum refusal, got: "
                                + refusal.getMessage());
            }
        });
    }

    /**
     * The two named directions, each its own runnable reading. The vector loop above proves the five
     * cases hold together; these two name the outcome a reader asks about — v5 accepts, v4 refuses —
     * so a report answers it without opening the XML.
     *
     * 两个**具名方向**，各自一条可跑的读数。上面的向量循环证明五条 case 合在一起成立；这两条把读者真正
     * 要问的结论点了名 —— v5 接受、v4 拒绝 —— 于是报告无需翻 XML 就能回答。
     */
    @Test
    void v5AcceptsClaimSettle() {
        Map<String, Object> testCase = caseById("v5-claim-settle");
        assertTrue(Boolean.TRUE.equals(Vectors.map(testCase.get("expect")).get("legal")),
                "the vector says v5 accepts claim_settle");
        WireSchemas.assertConforms(Vectors.map(testCase.get("in")),
                Vectors.map(Vectors.read(Vectors.str(testCase, "schema"))));
    }

    @Test
    void v4RefusesClaimSettle() {
        Map<String, Object> testCase = caseById("v4-claim-settle");
        assertFalse(Boolean.TRUE.equals(Vectors.map(testCase.get("expect")).get("legal")),
                "the vector says v4 refuses claim_settle");

        AssertionError refusal = assertThrows(AssertionError.class,
                () -> WireSchemas.assertConforms(Vectors.map(testCase.get("in")),
                        Vectors.map(Vectors.read(Vectors.str(testCase, "schema")))));
        assertTrue(refusal.getMessage().contains("claim_settle"),
                "the refusal names the word: " + refusal.getMessage());
        assertTrue(refusal.getMessage().contains("frozen enum"),
                "the refusal is the closed-enum refusal: " + refusal.getMessage());
    }

    @Test
    void v5OpensExactlyClaimSettleBeyondV4() {
        Set<String> v4 = actionEnum("schemas/v4/audit-payload.schema.json");
        Set<String> v5 = actionEnum("schemas/v5/audit-payload.schema.json");

        assertFalse(v4.contains("claim_settle"),
                "v4's closed enum rejects claim_settle, which is why a v4 consumer must follow the version");
        assertTrue(v5.contains("claim_settle"), "v5 accepts claim_settle");

        Set<String> added = new LinkedHashSet<>(v5);
        added.removeAll(v4);
        assertTrue(added.equals(Set.of("claim_settle")),
                "v5 adds exactly claim_settle over v4, not another word the vector never opened: "
                        + added);

        Set<String> dropped = new LinkedHashSet<>(v4);
        dropped.removeAll(v5);
        assertTrue(dropped.isEmpty(), "every v4 action stays legal under v5; dropped: " + dropped);
    }

    @Test
    void theRuntimeVocabularyCarriesTheWordEvenThoughNoProducerWritesIt() {
        assertTrue(AuditAction.isKnown("claim_settle"),
                "AuditAction accepts the word; the absence of a producer is the declared boundary");
        assertEquals("claim_settle", AuditAction.require("claim_settle"),
                "a known word comes back unchanged");
    }

    private static Map<String, Object> caseById(String id) {
        Map<String, Object> vector = Vectors.map(Vectors.read(VECTOR));
        for (Object raw : Vectors.list(vector, "cases")) {
            Map<String, Object> testCase = Vectors.map(raw);
            if (id.equals(testCase.get("id"))) {
                return testCase;
            }
        }
        throw new AssertionError("the vector has no case " + id);
    }

    private static Set<String> actionEnum(String schemaPath) {
        Map<String, Object> schema = Vectors.map(Vectors.read(schemaPath));
        Map<String, Object> properties = Vectors.map(schema.get("properties"));
        Map<String, Object> action = Vectors.map(properties.get("action"));
        Set<String> words = new LinkedHashSet<>();
        for (Object word : Vectors.list(action, "enum")) {
            words.add(String.valueOf(word));
        }
        return words;
    }
}
