// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.com.keelbase.protocol.CanonicalJson;
import cn.com.keelbase.protocol.Vectors;
import cn.com.keelbase.runtime.audit.ChainAnchorService.ChainComparison;
import cn.com.keelbase.runtime.audit.ChainAnchorService.Tail;
import cn.com.keelbase.runtime.audit.ChainAnchorService.Tails;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Replays {@code audit-chain-anchor-v1-vector.json} against this runtime's own half of the anchor:
 * the signed subset it prints, the digest it derives, the six-state comparison, and the closed
 * status vocabulary.
 *
 * <p>What this runtime does not do is sign or verify, so the {@code signature} fixtures and the
 * {@code verdict} of each {@code record} case are not executed here — the vector marks them for a
 * consumer with a verifier, and B-1's CLI verification path is where they run. The digest fact each
 * record carries ({@code digestMatches}) is executed in full, because recomputing the digest is
 * exactly this runtime's half.
 *
 * <p>用 {@code audit-chain-anchor-v1-vector.json} 重放本运行时在锚上的那一半：它打印的可签名子集、它
 * 派生的摘要、六状态对照，以及封闭的状态词表。
 *
 * <p>本运行时不签、也不验签，故 {@code signature} 夹具与每个 {@code record} 用例的 {@code verdict}
 * 不在这里执行 —— 向量把它们标给持有验证器的消费方，落点是 B-1 的 CLI 校验路径。每条记录携带的摘要
 * 事实（{@code digestMatches}）在这里全量执行，因为重算摘要正是本运行时的那一半。
 */
class AnchorVectorTest {

    private static final String VECTOR = "audit-chain-anchor-v1-vector.json";
    private static final Set<String> VOCABULARY = Set.of(
            ChainAnchorService.EMPTY,
            ChainAnchorService.OK,
            ChainAnchorService.GREW,
            ChainAnchorService.TAIL_MISSING,
            ChainAnchorService.LAST_ROW_CHANGED,
            ChainAnchorService.TAIL_REPLACED);

    @Test
    void theSixConstantsAreTheVectorsClosedVocabulary() {
        Map<String, Object> vector = Vectors.map(Vectors.read(VECTOR));
        assertEquals(
                new TreeSet<>(VOCABULARY),
                new TreeSet<>(Vectors.map(vector.get("statuses")).keySet()),
                "the statuses map names exactly the six constants");
        assertEquals(
                new TreeSet<>(VOCABULARY),
                new TreeSet<>(Vectors.map(vector.get("statusesZh")).keySet()),
                "statusesZh names the same keys");

        Set<String> exercised = new TreeSet<>();
        for (Object raw : Vectors.list(vector, "cases")) {
            Map<String, Object> testCase = Vectors.map(raw);
            Object status = expectOf(testCase).get("status");
            if (status != null) {
                assertTrue(VOCABULARY.contains(status),
                        "a case outside the vocabulary: " + Vectors.str(testCase, "id"));
                exercised.add((String) status);
            }
        }
        assertEquals(new TreeSet<>(VOCABULARY), exercised, "every status has at least one case");
    }

    @TestFactory
    List<DynamicTest> payloadCasesReproduceTheSignedBytes() {
        Map<String, Object> vector = Vectors.map(Vectors.read(VECTOR));
        return Vectors.dynamic(casesOf(vector, "payload"), raw -> {
            Map<String, Object> testCase = Vectors.map(raw);
            String id = Vectors.str(testCase, "id");
            Map<String, Object> input = Vectors.map(testCase.get("input"));
            Map<String, Object> expect = Vectors.map(testCase.get("expect"));
            Map<String, Object> expectedPayload = Vectors.map(expect.get("payload"));

            Map<String, Object> payload = ChainAnchorService.payloadOf(
                    tailsOf(input.get("chains")), Instant.parse(Vectors.str(input, "observedAt")));

            assertEquals(
                    Set.of("chains", "date", "observedAt", "period", "rootDigest"),
                    payload.keySet(),
                    "five keys @ " + id);
            assertEquals(expectedPayload.get("date"), payload.get("date"), "date derived from observedAt @ " + id);
            assertEquals(expect.get("rootDigest"), payload.get("rootDigest"), "rootDigest @ " + id);
            Map<String, Object> unsigned = new LinkedHashMap<>(payload);
            unsigned.remove("rootDigest");
            assertEquals(expect.get("signedBytes"), CanonicalJson.json(unsigned), "signed bytes @ " + id);
        });
    }

    @TestFactory
    List<DynamicTest> compareCasesReproduceTheSixStates() {
        Map<String, Object> vector = Vectors.map(Vectors.read(VECTOR));
        return Vectors.dynamic(casesOf(vector, "compare"), raw -> {
            Map<String, Object> testCase = Vectors.map(raw);
            String id = Vectors.str(testCase, "id");
            Map<String, Object> input = Vectors.map(testCase.get("input"));
            Map<String, Object> expect = Vectors.map(testCase.get("expect"));

            ChainComparison got = ChainAnchorService.compareOne(
                    "aiAudit",
                    tailOf(input.get("anchored")),
                    tailOf(input.get("current")),
                    (String) input.get("anchoredLastHashAtId"));

            assertEquals(expect.get("ok"), got.ok(), "ok @ " + id);
            assertEquals(expect.get("status"), got.status(), "status @ " + id);
        });
    }

    @TestFactory
    List<DynamicTest> recordCasesReproduceTheDigestFact() {
        Map<String, Object> vector = Vectors.map(Vectors.read(VECTOR));
        return Vectors.dynamic(casesOf(vector, "record"), raw -> {
            Map<String, Object> testCase = Vectors.map(raw);
            String id = Vectors.str(testCase, "id");
            Map<String, Object> record = Vectors.map(Vectors.map(testCase.get("input")).get("record"));
            Map<String, Object> expect = Vectors.map(testCase.get("expect"));

            String observedAt = Vectors.str(record, "observedAt");
            assertEquals(
                    observedAt.substring(0, 10),
                    Vectors.str(record, "date"),
                    "date is the UTC date of observedAt @ " + id);

            Map<String, Object> claim = new LinkedHashMap<>();
            claim.put("chains", record.get("chains"));
            claim.put("date", record.get("date"));
            claim.put("observedAt", observedAt);
            claim.put("period", record.get("period"));
            String digest = sha256Hex(CanonicalJson.stable(claim));

            assertEquals(
                    expect.get("digestMatches"),
                    digest.equals(Vectors.str(record, "rootDigest")),
                    "recomputed digest vs recorded @ " + id);
            if (Boolean.TRUE.equals(expect.get("schemaReject"))) {
                assertFalse(record.containsKey("sm2"), "the schema-reject case carries no sm2 @ " + id);
            }
        });
    }

    private static List<Object> casesOf(Map<String, Object> vector, String kind) {
        List<Object> out = new ArrayList<>();
        for (Object raw : Vectors.list(vector, "cases")) {
            if (kind.equals(Vectors.str(Vectors.map(raw), "kind"))) {
                out.add(raw);
            }
        }
        return out;
    }

    private static Map<String, Object> expectOf(Map<String, Object> testCase) {
        Object expect = testCase.get("expect");
        return expect == null ? Map.of() : Vectors.map(expect);
    }

    private static Tails tailsOf(Object chainsValue) {
        Map<String, Object> chains = Vectors.map(chainsValue);
        return new Tails(tailOf(chains.get("aiAudit")), tailOf(chains.get("operationAudit")));
    }

    private static Tail tailOf(Object value) {
        if (value == null) {
            return null;
        }
        Map<String, Object> tail = Vectors.map(value);
        return new Tail(number(tail, "rows"), number(tail, "lastId"), Vectors.str(tail, "lastHash"));
    }

    private static long number(Map<String, Object> map, String key) {
        return ((Number) map.get(key)).longValue();
    }

    private static String sha256Hex(String text) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by the JDK", impossible);
        }
    }
}
