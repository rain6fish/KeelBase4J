// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Every evidence sample the vendored snapshot carries, run through the verifier.
 *
 * <p>{@link EvidenceVerifier} says it takes package formats {@code /1}–{@code /10} and evidence-root
 * formats {@code /3}, {@code /4}, {@code /6}, {@code /7}. Until this test, only two branches had ever
 * been fed a real sample — {@code /9} and {@code /10} — so the rest were accepted on the strength of
 * the code reading correctly. This walks the whole {@code schemas/*&#47;samples/} tree and holds each
 * sample to what must be true of it.
 *
 * <p>Two things separate packages from roots here, and both are properties of the fixtures rather
 * than of the verifier:
 *
 * <ul>
 *   <li>The root samples carry <em>placeholder</em> hashes ({@code abcdabcd…}). The root branch
 *       recomputes digests from content, so {@code root.digest} and {@code root.sideAnchor} cannot
 *       pass on them. That is asserted below, so the day a sample carries real digests this test says
 *       so instead of quietly continuing.
 *   <li>{@code root.action} used to fail on a numeric {@code resultId} — a defect in the verifier,
 *       not a fixture property. It is fixed: {@link #aNumericResultIdVerifiesAsTheContractAllows()}
 *       holds the positive direction and {@link #aWrongResultIdStillFails()} the negative one.
 * </ul>
 *
 * <p>快照里每一份证据样例都过一遍验证器。
 *
 * <p>{@link EvidenceVerifier} 自称接受包格式 {@code /1}–{@code /10} 与证据根格式 {@code /3}、
 * {@code /4}、{@code /6}、{@code /7}。在本测试之前，这些分支里只有 {@code /9} 与 {@code /10} 真被
 * 喂过样例 —— 其余是靠「代码读起来是对的」被接受的。这里走遍 {@code schemas/*&#47;samples/} 整棵树。
 *
 * <p>包与根在这里有两处不同，两处都是样例件自身的性质、不是验证器的：
 *
 * <ul>
 *   <li>根样例带的是**占位**哈希（{@code abcdabcd…}）。根的校验会从内容重算摘要，故
 *       {@code root.digest} 与 {@code root.sideAnchor} 在它们上面**不可能**通过。这一点被断言下来：
 *       哪天样例换成真摘要，本测试会报出来，而不是悄悄照旧。
 *   <li>{@code root.action} 曾因数字 {@code resultId} 被误判 —— 那是验证器的**缺陷**、不是样例性质。
 *       已修：{@link #aNumericResultIdVerifiesAsTheContractAllows()} 守住正向，
 *       {@link #aWrongResultIdStillFails()} 守住反向。
 * </ul>
 */
class EvidenceSamplesTest {

    private static final String PREFIX = "keelbase-audit-evidence/";

    /** Mirrors {@code EvidenceVerifier}:97-98. Both sets are private there, so they are restated here. */
    private static final Set<String> PACKAGE_FORMATS = Set.of("/1", "/2", "/5", "/8", "/9", "/10");
    private static final Set<String> ROOT_FORMATS = Set.of("/3", "/4", "/6", "/7");

    private static final String ROOT_SAMPLE = "schemas/v3/samples/evidence-package.json";

    @Test
    void everyPackageSampleIsRecognisedAndStructurallySound() {
        List<String> problems = new ArrayList<>();
        Map<String, List<Path>> byFormat = samplesByFormat();
        assertFalse(byFormat.isEmpty(), "no evidence sample found under " + Vectors.dir().resolve("schemas"));

        for (Map.Entry<String, List<Path>> entry : byFormat.entrySet()) {
            if (!PACKAGE_FORMATS.contains(entry.getKey())) {
                continue;
            }
            for (Path file : entry.getValue()) {
                EvidenceVerifier.Report report = EvidenceVerifier.verify(parse(file), List.of());
                if (!report.valid()) {
                    problems.add(file + " → " + report.failures());
                }
                if (report.fullyChecked()) {
                    problems.add(file + " → a run with no keys and no SM2 public key claimed every "
                            + "assertion was checked");
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void eachSampleCarriesTheAssertionsItsFormatRequires() {
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, List<Path>> entry : samplesByFormat().entrySet()) {
            String suffix = entry.getKey();
            boolean root = ROOT_FORMATS.contains(suffix);
            for (Path file : entry.getValue()) {
                Set<String> names = names(verify(file));
                require(names, file, problems, "format");
                if (root) {
                    require(names, file, problems, "root.action");
                    require(names, file, problems, "root.anchors");
                    require(names, file, problems, "root.digest");
                } else {
                    require(names, file, problems, "chain.structure");
                    if (names.stream().noneMatch(name -> name.startsWith("signature"))) {
                        problems.add(file + " → no `signature` finding at all, so the signature section "
                                + "was never looked at");
                    }
                }
                // /9 与 /10 才发 rowRoles.*；/10 才发 coverage —— 两者都是格式条件，不是全局。
                if ("/9".equals(suffix) || "/10".equals(suffix)) {
                    require(names, file, problems, "rowRoles.section");
                    require(names, file, problems, "rowRoles.order");
                }
                if ("/10".equals(suffix)) {
                    require(names, file, problems, "coverage");
                }
                // Four sections that are signed but once had no assertion (W5): every sample must prove
                // the assertion ran, so a new format that skips one turns this red.
                // 四段入签却原本无断言（W5）：每份样例都必须被证明产生过对应断言，新格式漏了就会在这里红。
                if (Set.of("/5", "/8", "/9", "/10").contains(suffix)) {
                    require(names, file, problems, "releaseReadings");
                }
                if (root && Set.of("/4", "/6", "/7").contains(suffix)) {
                    require(names, file, problems, "root.coverage");
                }
                if (root && Set.of("/6", "/7").contains(suffix)) {
                    require(names, file, problems, "root.targetStatusReadings");
                }
                if (root && "/7".equals(suffix)) {
                    require(names, file, problems, "root.revokeState");
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    /**
     * The root fixtures carry placeholder hashes, so the two digest assertions cannot reproduce. This
     * asserts that as a fact about the fixtures: if a sample is ever given real digests, this fails
     * and someone must look rather than assume.
     *
     * <p>根样例带的是占位哈希，两条摘要断言复现不出来。这里把它作为**样例的性质**断言下来：哪天样例
     * 换成了真摘要，这条就会红，逼人去看，而不是想当然。
     */
    @Test
    void rootFixturesCarryPlaceholderHashesThatCannotReproduce() {
        EvidenceVerifier.Report report = verifyPath(ROOT_SAMPLE);
        assertFalse(report.valid(), "the root fixture unexpectedly verifies end to end — its hashes are no "
                + "longer placeholders, so update this test and re-read what it was pinning");
        assertTrue(statuses(report, "root.digest").contains(EvidenceVerifier.Status.FAIL),
                "expected the placeholder anchors not to reproduce their digest: " + report.findings());
        assertTrue(statuses(report, "root.sideAnchor").contains(EvidenceVerifier.Status.FAIL),
                "expected the placeholder side-effect anchor not to reproduce: " + report.findings());
    }

    /**
     * A numeric {@code resultId} is what the contract allows, so it must verify.
     *
     * <p>The {@code action} schema types {@code resultId} as {@code ["number","string"]}
     * ({@code keelbase-contract/schemas/v1/audit-action-report.schema.json:93}) and the vendored
     * roots carry a number ({@code 42}). Reading it with {@link String} only turned
     * {@code crm_task:42} into {@code crm_task:null} and reported a mismatch; the expected id is now
     * built with a scalar reader that keeps a number as its digits, so the sample verifies.
     *
     * <p>This test used to pin the defect — it asserted {@code FAIL} and said that a {@code PASS}
     * meant the defect was gone and the test had to be rewritten. That is what happened: the fix
     * landed in {@code EvidenceVerifier.scalar}, and the assertion is now the requirement itself.
     *
     * <p>数字 {@code resultId} 是契约允许的写法，必须能验过。{@code action} schema 把
     * {@code resultId} 定为 {@code ["number","string"]}，vendored 的证据根用的正是数字（{@code 42}）。
     * 只按 {@link String} 取值会把 {@code crm_task:42} 读成 {@code crm_task:null} 并判不一致；
     * 现在期望 id 由标量取值拼出、数字保留为它的数字形式，样例因此验过。
     *
     * <p>本条原先钉的是缺陷 —— 断言 {@code FAIL}，并写明「哪天翻成 {@code PASS}，就是缺陷消失、
     * 该重写这条测试」。现在就是这样：修法落在 {@code EvidenceVerifier.scalar}，断言换成了要求本身。
     */
    @Test
    void aNumericResultIdVerifiesAsTheContractAllows() {
        EvidenceVerifier.Report report = verifyPath(ROOT_SAMPLE);
        List<EvidenceVerifier.Status> action = statuses(report, "root.action");
        assertEquals(List.of(EvidenceVerifier.Status.PASS), action,
                "the contract types `resultId` as [\"number\",\"string\"] (schema:93); a numeric id must "
                        + "build the same expected id as its digits, not `null`: " + report.findings());
    }

    /**
     * The widened lookup did not turn the check into a rubber stamp: an id that really disagrees with
     * {@code resultType:resultId} still fails. Without this, asserting {@code PASS} above would also
     * be satisfied by a verifier that never checks anything.
     *
     * <p>取值放宽没有把这条检查变成橡皮图章：真正与 {@code resultType:resultId} 不符的 id 仍然判失败。
     * 少了这一条，上面那条断言 {@code PASS} 也可能被一个什么都不检查的验证器满足。
     */
    @Test
    void aWrongResultIdStillFails() {
        @SuppressWarnings("unchecked")
        Map<String, Object> root = (Map<String, Object>) parse(Vectors.dir().resolve(ROOT_SAMPLE));
        @SuppressWarnings("unchecked")
        Map<String, Object> action = (Map<String, Object>) root.get("action");
        action.put("id", "crm_task:43");

        List<EvidenceVerifier.Status> statuses =
                statuses(EvidenceVerifier.verify(root, List.of()), "root.action");
        assertEquals(List.of(EvidenceVerifier.Status.FAIL), statuses,
                "an id that disagrees with resultType:resultId must still fail");
    }

    @Test
    void theAcceptedFormatsWithoutAVendoredSampleAreExactlyOne() {
        Set<String> accepted = new TreeSet<>(PACKAGE_FORMATS);
        accepted.addAll(ROOT_FORMATS);

        Set<String> missing = new TreeSet<>(accepted);
        missing.removeAll(samplesByFormat().keySet());

        assertEquals(Set.of("/1"), missing, "a format the verifier accepts has no vendored sample: " + missing);
    }

    @Test
    void noSampleCarriesAFormatTheVerifierDoesNotAccept() {
        Set<String> accepted = new TreeSet<>(PACKAGE_FORMATS);
        accepted.addAll(ROOT_FORMATS);

        Set<String> unexpected = new TreeSet<>(samplesByFormat().keySet());
        unexpected.removeAll(accepted);

        assertTrue(unexpected.isEmpty(), "the snapshot carries formats the verifier does not accept: "
                + unexpected);
    }

    private static void require(Set<String> names, Path file, List<String> problems, String name) {
        if (!names.contains(name)) {
            problems.add(file + " → expected a `" + name + "` finding, got " + names);
        }
    }

    private static Set<String> names(EvidenceVerifier.Report report) {
        Set<String> names = new TreeSet<>();
        for (EvidenceVerifier.Finding finding : report.findings()) {
            names.add(finding.name());
        }
        return names;
    }

    private static List<EvidenceVerifier.Status> statuses(EvidenceVerifier.Report report, String name) {
        List<EvidenceVerifier.Status> statuses = new ArrayList<>();
        for (EvidenceVerifier.Finding finding : report.findings()) {
            if (finding.name().equals(name)) {
                statuses.add(finding.status());
            }
        }
        return statuses;
    }

    private static EvidenceVerifier.Report verifyPath(String relative) {
        return EvidenceVerifier.verify(Vectors.read(relative), List.of());
    }

    private static EvidenceVerifier.Report verify(Path file) {
        return EvidenceVerifier.verify(parse(file), List.of());
    }

    /**
     * Every JSON file under {@code schemas/*&#47;samples/}, keyed by the suffix of its {@code format}.
     * A sample without a {@code format} is not an evidence document and is skipped.
     */
    private static Map<String, List<Path>> samplesByFormat() {
        Path schemas = Vectors.dir().resolve("schemas");
        Map<String, List<Path>> byFormat = new TreeMap<>();
        try (Stream<Path> files = Files.walk(schemas)) {
            for (Path file : files.filter(EvidenceSamplesTest::isSample).sorted().toList()) {
                String suffix = suffixOf(parse(file));
                if (suffix != null) {
                    byFormat.computeIfAbsent(suffix, key -> new ArrayList<>()).add(file);
                }
            }
        } catch (IOException unwalkable) {
            throw new UncheckedIOException("cannot walk " + schemas, unwalkable);
        }
        return byFormat;
    }

    private static boolean isSample(Path file) {
        Path parent = file.getParent();
        return Files.isRegularFile(file)
                && file.getFileName().toString().endsWith(".json")
                && parent != null
                && "samples".equals(parent.getFileName().toString());
    }

    private static String suffixOf(Object parsed) {
        Object format = Vectors.map(parsed).get("format");
        if (!(format instanceof String text) || !text.startsWith(PREFIX)) {
            return null;
        }
        return "/" + text.substring(PREFIX.length());
    }

    private static Object parse(Path file) {
        try {
            return Json.parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException unreadable) {
            throw new UncheckedIOException("cannot read " + file, unreadable);
        }
    }
}
