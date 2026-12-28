// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Replays {@code evidence-signature-v1-vector.json} against this runtime's own canonical writers.
 *
 * <p>The vector is a cross-language pin, not an oracle for the algorithm: it records the bytes in
 * use. This test asserts byte equality on every case the 4J verifier is responsible for — the
 * package canonical ({@code /1 /8 /10} in the vector), the evidence-root canonical, and the two
 * {@code JSON.stringify}-based digests — then re-derives each HMAC from the pinned key material.
 * A language whose JSON reader loses object order must rebuild the order from {@code keyOrders};
 * this reader preserves it, so no reconstruction is needed.
 *
 * <p>用 {@code evidence-signature-v1-vector.json} 重放本运行时自己的 canonical 写出器。向量是跨语言
 * 钉住点、不是算法 oracle：它记录正在使用的字节。本测试对 4J 验证器负责的每个用例断言逐字节相等 ——
 * 包 canonical（向量里的 {@code /1 /8 /10}）、证据根 canonical、以及两个基于
 * {@code JSON.stringify} 的摘要 —— 再用钉住的密钥材料重算每个 HMAC。读取器不保留对象顺序的语言须按
 * {@code keyOrders} 重建；本读取器保留顺序，故无需重建。
 */
class EvidenceSignatureVectorTest {

    private static final String VECTOR = "evidence-signature-v1-vector.json";

    @Test
    void canonicalBytesAndHmacReplayForEveryPackageAndRootCase() {
        Map<String, Object> vector = Vectors.map(Vectors.read(VECTOR));
        Map<String, Object> keys = Vectors.map(vector.get("keyMaterial"));
        String packageKey = Vectors.str(keys, "packageKey");
        String rootKey = Vectors.str(keys, "rootKey");

        int packages = 0;
        int roots = 0;
        for (Object raw : Vectors.list(vector, "cases")) {
            Map<String, Object> testCase = Vectors.map(raw);
            String id = Vectors.str(testCase, "id");
            String kind = Vectors.str(testCase, "kind");
            if ("package".equals(kind)) {
                String canonical = EvidenceVerifier.packageCanonical(Vectors.map(testCase.get("input")));
                assertEquals(Vectors.str(testCase, "canonicalBytes"), canonical, "canonical bytes @ " + id);
                assertEquals(
                        Vectors.str(testCase, "hmac"),
                        AuditChain.hmacHex(packageKey, canonical),
                        "hmac @ " + id);
                packages++;
            } else if ("root".equals(kind)) {
                String canonical = EvidenceVerifier.rootCanonical(Vectors.map(testCase.get("input")));
                assertEquals(Vectors.str(testCase, "canonicalBytes"), canonical, "canonical bytes @ " + id);
                assertEquals(
                        Vectors.str(testCase, "hmac"),
                        AuditChain.hmacHex(rootKey, canonical),
                        "hmac @ " + id);
                roots++;
            }
        }
        assertTrue(packages >= 3, "the vector pins three package cases");
        assertTrue(roots >= 2, "the vector pins two evidence-root cases");
    }

    @Test
    void stringifyDigestsReplay() {
        Map<String, Object> vector = Vectors.map(Vectors.read(VECTOR));
        int replayed = 0;
        for (Object raw : Vectors.list(vector, "cases")) {
            Map<String, Object> testCase = Vectors.map(raw);
            String kind = Vectors.str(testCase, "kind");
            if ("digest".equals(kind)) {
                @SuppressWarnings("unchecked")
                List<Object> anchors = (List<Object>) testCase.get("anchors");
                assertEquals(Vectors.str(testCase, "sha256"), EvidenceVerifier.rootDigest(anchors), "root digest");
                replayed++;
            } else if ("side-anchor".equals(kind)) {
                Map<String, Object> effect = Vectors.map(testCase.get("effect"));
                assertEquals(Vectors.str(testCase, "sha256"), EvidenceVerifier.sideAnchorHash(effect), "side anchor");
                replayed++;
            }
        }
        assertEquals(2, replayed, "the vector pins one root-digest and one side-anchor case");
    }
}
