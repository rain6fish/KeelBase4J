// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.protocol;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The other half of a shape change: every sample the registry lists under {@code negativeSamples}
 * must be <em>legal under the shape it was taken from</em> and <em>rejected by the shape that
 * replaced it</em>.
 *
 * <p>A positive sample only proves the new form is accepted. A schema that grew permissive enough to
 * accept both the old and the new form would still look green against positives alone. This test
 * carries the registry's own claim — {@code {path, validUnder}} — into the Java conformance gate: the
 * baseline half proves the fixture really is an <em>old</em> shape (not garbage rejected for an
 * unrelated reason), and the target half proves the new schema refuses it. A fixture that cannot be
 * read, or a {@code validUnder} that does not resolve, fails the run rather than being skipped — a
 * negative sample that silently stops being exercised is the very failure this test exists to
 * prevent.
 *
 * <p>The contract repository's runner ({@code runner/verify-full-profile.mjs}) consumes the same
 * entries with the same two halves. This test is the Java-side half, so the claim is asserted on
 * every build here too, not only in the contract repository. Nothing about which entries exist is
 * written here: the registry is read each run, so an added or removed sample moves this test without
 * anyone editing it.
 *
 * 形状变更的**另一半**：registry 在 {@code negativeSamples} 里登记的每一份样例，都必须**在它取自的那份
 * 形状下合法**、且**被取代它的那份形状拒绝**。
 *
 * <p>正样例只能证明新形态被接受。一个松到新旧都收的 schema，仅凭正样例照样显示绿灯。本测试把 registry
 * 自己的主张 —— {@code {path, validUnder}} —— 带进 Java 一致性门：基准那一半证明样例**确实是旧形态**
 * （而不是因无关原因被拒的垃圾），目标那一半证明新 schema 真的拒绝它。读不出来的样例、解不开的
 * {@code validUnder}，都让这一遍**失败**而不是被跳过 —— 一份负样例悄悄不再被执行，正是本测试要防的事。
 *
 * <p>契约仓的 runner（{@code runner/verify-full-profile.mjs}）用同样的两半消费同样的条目。本测试是
 * Java 这一侧的那一半，好让该主张在**每次本仓构建**时也被断言，而不只在契约仓里。哪些条目存在，这里
 * **一条也不写死**：registry 每次运行现读，增删一份样例，这个测试自己跟着动，无需改它。
 */
class NegativeSampleConformanceTest {

    /**
     * One dynamic test per registered negative sample, named {@code <contract> :: <path>} so a
     * failure says which sample and which contract in one line.
     *
     * 每份登记的负样例一个动态测试，命名为 {@code <契约> :: <路径>}，失败时一行就能看出是哪份、哪个契约。
     */
    @TestFactory
    List<DynamicTest> everyNegativeSampleIsValidUnderItsOwnShapeAndRejectedByTheTarget() {
        List<DynamicTest> tests = new ArrayList<>();
        for (Object raw : Vectors.list(WireSchemas.registry(), "objects")) {
            Map<String, Object> object = Vectors.map(raw);
            if (!(object.get("negativeSamples") instanceof List<?> samples) || samples.isEmpty()) {
                continue;
            }
            String contractId = String.valueOf(object.get("id"));
            for (Object sample : samples) {
                tests.add(DynamicTest.dynamicTest(contractId + " :: " + pathOf(sample),
                        () -> check(contractId, sample)));
            }
        }
        assertTrue(!tests.isEmpty(),
                "the registry carries no negativeSamples — a vacuous pass proves nothing");
        return tests;
    }

    private static void check(String contractId, Object rawEntry) {
        Map<String, Object> entry = requireEntry(rawEntry);
        String path = requireText(entry, "path");
        String validUnder = requireText(entry, "validUnder");
        Object sample = readSample(path);

        // Half one: the fixture is genuinely the old shape. Without this half, a drifted fixture the
        // target rejects for an unrelated reason would count as a passing rejection.
        // 第一半：样例确实是旧形态。缺了这一半，一份漂移的样例即使因无关原因被目标拒绝，也会被算作一次
        // 通过的拒绝。
        try {
            WireSchemas.assertConforms(sample, WireSchemas.schemaById(validUnder));
        } catch (AssertionError notValidUnderBaseline) {
            fail("negative sample is not valid under its own `validUnder` (" + validUnder + "): "
                    + path + " — " + notValidUnderBaseline.getMessage(), notValidUnderBaseline);
        }

        // Half two: the target shape refuses it. Being accepted is the failure.
        // 第二半：目标形状拒绝它。被接受才是失败。
        try {
            WireSchemas.assertConforms(sample, WireSchemas.schemaFor(contractId));
        } catch (AssertionError rejectedAsExpected) {
            return;
        }
        fail("the target schema accepted a negative sample that should be rejected: "
                + contractId + " — " + path);
    }

    private static Map<String, Object> requireEntry(Object raw) {
        if (raw instanceof Map<?, ?> entry) {
            return Vectors.map(entry);
        }
        return fail("a negative sample must be {path, validUnder}, not " + raw);
    }

    private static String requireText(Map<String, Object> entry, String key) {
        if (entry.get(key) instanceof String text && !text.isBlank()) {
            return text;
        }
        return fail("a negative sample must carry a non-blank `" + key + "`: " + entry);
    }

    private static String pathOf(Object sample) {
        if (sample instanceof Map<?, ?> entry && entry.get("path") instanceof String path) {
            return path;
        }
        return String.valueOf(sample);
    }

    /**
     * Read the fixture from the vendored tree, failing on a missing file rather than skipping it: an
     * absent sample is a broken claim, not an absent test.
     *
     * 从 vendored 树里读样例；文件缺失**失败**而不是跳过 —— 样例不在，是一条坏掉的主张，不是一条不存在的
     * 测试。
     */
    private static Object readSample(String path) {
        Path file = Vectors.dir().resolve(path);
        if (!Files.isRegularFile(file)) {
            fail("negative sample file is missing: " + path + " (looked under " + Vectors.dir() + ")");
        }
        return Vectors.read(path);
    }
}
