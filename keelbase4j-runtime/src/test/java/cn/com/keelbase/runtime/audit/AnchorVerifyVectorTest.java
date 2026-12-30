// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.com.keelbase.protocol.CanonicalJson;
import cn.com.keelbase.protocol.Vectors;
import cn.com.keelbase.runtime.audit.ChainAnchorVerifyCommand.Verdict;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * Replays the anchor vector's {@code record} and {@code signature} cases through the CLI verifier,
 * and pins its honesty rules: no trusted key, no {@code openssl}, or no {@code sm2} block is
 * {@code not-checked}; a digest that does not reproduce or a signature that does not verify is
 * {@code invalid}; only a reproducing digest under the trusted key is {@code valid}.
 *
 * <p>The vector marks these cases for a consumer that holds a verifier; this class is that consumer.
 * When a case needs the host {@code openssl} and the host has none, the expected verdict is
 * {@code not-checked}, not a failure — the same rule the runtime's SM2 verifier already follows.
 *
 * <p>用 CLI 校验器重放锚向量的 `record` 与 `signature` 用例，并钉住它的诚实规则：无信任公钥、无
 * `openssl`、或无 `sm2` 段时是 `not-checked`；摘要复现不出或验签不过是 `invalid`；只有摘要复现且
 * 签名在信任公钥下验过才是 `valid`。宿主缺 `openssl` 时，需要它的用例应得 `not-checked` 而不是失败。
 */
class AnchorVerifyVectorTest {

    private static final String VECTOR = "audit-chain-anchor-v1-vector.json";

    @TempDir
    Path temp;

    @TestFactory
    List<DynamicTest> recordAndSignatureCasesReplayTheVerdict() {
        Map<String, Object> vector = Vectors.map(Vectors.read(VECTOR));
        String trusted = Vectors.str(Vectors.map(vector.get("keyMaterial")), "publicKey");
        Map<String, Object> validRecord = recordOf(vector, "record-valid");
        boolean openssl = opensslPresent();

        List<Object> selected = new ArrayList<>();
        for (Object raw : Vectors.list(vector, "cases")) {
            String kind = Vectors.str(Vectors.map(raw), "kind");
            if ("record".equals(kind) || "signature".equals(kind)) {
                selected.add(raw);
            }
        }
        return Vectors.dynamic(selected, raw -> {
            Map<String, Object> testCase = Vectors.map(raw);
            String id = Vectors.str(testCase, "id");
            String kind = Vectors.str(testCase, "kind");
            Map<String, Object> expect = Vectors.map(testCase.get("expect"));
            Map<String, Object> input = Vectors.map(testCase.get("input"));

            Map<String, Object> record;
            if ("record".equals(kind)) {
                record = Vectors.map(input.get("record"));
            } else {
                record = deepCopy(validRecord);
                record.put("rootDigest", input.get("rootDigest"));
                record.put("sm2", input.get("sm2"));
            }

            Verdict verdict = run(write("verify-" + id, record), trusted);
            String expected = Vectors.str(expect, "verdict");
            if (!openssl && needsOpenssl(id)) {
                assertVerdict("not-checked", verdict, id + " (no openssl on this host)");
                assertEquals(2, verdict.code(), "environment code @ " + id);
                return;
            }
            assertVerdict(expected, verdict, id);
        });
    }

    @Test
    void withoutATrustedKeyTheVerdictIsNotChecked() {
        String trusted = Vectors.str(Vectors.map(
                Vectors.map(Vectors.read(VECTOR)).get("keyMaterial")), "publicKey");
        Map<String, Object> record = recordOf(Vectors.map(Vectors.read(VECTOR)), "record-valid");

        Verdict verdict = run(write("no-key", record), "");

        assertVerdict("not-checked", verdict, "no trusted key");
        assertEquals(2, verdict.code(), "using the record's own key as trust is refused as not-checked");
        assertTrue(String.valueOf(verdict.body().get("reasons")).contains("trusted public key"),
                String.valueOf(verdict.body().get("reasons")));
        assertTrue(trusted.startsWith("04"), "the fixture key is an uncompressed point");
    }

    @Test
    void aMissingPathIsUsage() {
        Verdict verdict = new ChainAnchorVerifyCommand("", "", false).verify();
        assertVerdict("usage", verdict, "blank path");
        assertEquals(2, verdict.code());
    }

    @Test
    void anUnreadableFileIsAnEnvironmentProblem() {
        Verdict verdict = run(temp.resolve("does-not-exist.json").toString(), "");
        assertVerdict("not-checked", verdict, "unreadable file");
        assertEquals(2, verdict.code());
    }

    @Test
    void aRecordWhoseDateIsNotTheUtcDateOfObservedAtIsInvalid() {
        Map<String, Object> record = recordOf(Vectors.map(Vectors.read(VECTOR)), "record-valid");
        record.put("date", "2026-11-09");

        Verdict verdict = run(write("date-mismatch", record), "");

        assertVerdict("invalid", verdict, "date mismatch");
        assertEquals(1, verdict.code());
        assertTrue(String.valueOf(verdict.body().get("reasons")).contains("UTC date"),
                String.valueOf(verdict.body().get("reasons")));
    }

    @Test
    void aFileThatIsNotARecordIsInvalidNotAVerifiedAnchor() {
        Path file = temp.resolve("not-a-record.json");
        try {
            Files.writeString(file, "[1,2,3]", StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }

        Verdict verdict = run(file.toString(), "04" + "ab".repeat(64));

        assertVerdict("invalid", verdict, "array is not a record");
        assertEquals(1, verdict.code());
    }

    @Test
    void theCommandBeanIsWiredByItsOwnProperty() {
        new ApplicationContextRunner()
                .withUserConfiguration(ChainAnchorVerifyCommand.class)
                .withPropertyValues("keelbase.anchor.verify=" + temp.resolve("any.json"))
                .run(context -> assertTrue(context.containsBean("chainAnchorVerifyCommand"),
                        "`keelbase.anchor.verify` must activate the command bean"));

        new ApplicationContextRunner()
                .withUserConfiguration(ChainAnchorVerifyCommand.class)
                .run(context -> assertFalse(context.containsBean("chainAnchorVerifyCommand"),
                        "without the property the command must not be registered"));
    }

    /**
     * The vector's valid fixture, parsed once and reused: signature cases replace only the
     * {@code sm2} block (and the digest they sign), so the record around it stays the one the vector
     * published.
     *
     * 向量的有效夹具：签名用例只替换 `sm2` 段（和它签的摘要），外围记录仍是向量发布的那一条。
     */
    private static Map<String, Object> recordOf(Map<String, Object> vector, String caseId) {
        for (Object raw : Vectors.list(vector, "cases")) {
            Map<String, Object> testCase = Vectors.map(raw);
            if (caseId.equals(Vectors.str(testCase, "id"))) {
                return deepCopy(Vectors.map(Vectors.map(testCase.get("input")).get("record")));
            }
        }
        throw new IllegalStateException("the vector has no case `" + caseId + "`");
    }

    private Path write(String name, Map<String, Object> record) {
        Path file = temp.resolve(name + ".json");
        try {
            Files.writeString(file, CanonicalJson.json(record), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return file;
    }

    private static Verdict run(Path file, String trustedKey) {
        return run(file.toString(), trustedKey);
    }

    private static Verdict run(String path, String trustedKey) {
        return new ChainAnchorVerifyCommand(path, trustedKey, false).verify();
    }

    private static void assertVerdict(String expected, Verdict verdict, String where) {
        assertEquals(expected, verdict.body().get("verdict"), "verdict @ " + where);
        assertEquals("valid".equals(expected), verdict.body().get("ok"), "ok @ " + where);
    }

    /**
     * Which signatures need the host tool: a wrong signature value or a wrong {@code distid} can only
     * be told apart by running {@code openssl}. A swapped public key and a tampered digest fail
     * before the tool is reached, so those run everywhere.
     *
     * 哪些验签需要宿主工具：签名值错、`distid` 错，只有真跑 `openssl` 才分得出。公钥被换与摘要被篡改
     * 在到达工具之前就失败，故任何机器上都能跑。
     */
    private static boolean needsOpenssl(String id) {
        return "record-valid".equals(id) || "sig-wrong-value".equals(id) || "sig-wrong-userid".equals(id);
    }

    private static boolean opensslPresent() {
        try {
            Process process = new ProcessBuilder("openssl", "version").redirectErrorStream(true).start();
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return false;
            }
            return process.exitValue() == 0;
        } catch (IOException | InterruptedException absent) {
            if (absent instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> deepCopy(Map<String, Object> value) {
        return (Map<String, Object>) copy(value);
    }

    private static Object copy(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                out.put((String) entry.getKey(), copy(entry.getValue()));
            }
            return out;
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>();
            for (Object element : list) {
                out.add(copy(element));
            }
            return out;
        }
        return value;
    }
}
