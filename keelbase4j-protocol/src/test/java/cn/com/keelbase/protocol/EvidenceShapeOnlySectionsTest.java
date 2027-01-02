// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.protocol;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The four sections that enter the signed bytes but had no assertion at all (registered as W5).
 *
 * <p>Each of them can disappear from a document and a keyless run used to say nothing: the section is
 * not covered by the signature check (there is no key), and there was no structural assertion either.
 * These tests hold each one to the shape the contract requires, per format, and pin that a PASS on
 * them is reported as shape-only rather than as "the readings are right".
 *
 * <p>入签却一条断言都没有的四段（登记为 W5）。每一段都可以从文档里整段消失，而一次不带密钥的运行原本
 * 什么也不会说：签名没验，结构也没查。这里按契约对各格式要求的形状逐一设卡，并钉住「这几段的 PASS 只
 * 证明形状」这件事。
 */
class EvidenceShapeOnlySectionsTest {

    private static final String PACKAGE_5 = "schemas/v7/samples/evidence-package-v5.json";
    private static final String PACKAGE_8 = "schemas/v8/samples/evidence-package-v8.json";
    private static final String PACKAGE_9 = "schemas/v9/samples/evidence-package-v9.json";
    private static final String PACKAGE_10 = "schemas/v10/samples/evidence-package-v10.json";
    private static final String ROOT_6 = "schemas/v7/samples/evidence-package-v6.json";
    private static final String ROOT_7 = "schemas/v8/samples/evidence-package-v7.json";

    @Test
    void everyPackageThatSignsReleaseReadingsFailsWhenTheSectionIsGone() {
        for (String path : List.of(PACKAGE_5, PACKAGE_8, PACKAGE_9, PACKAGE_10)) {
            Map<String, Object> pkg = read(path);
            pkg.remove("releaseReadings");
            EvidenceVerifier.Report report = EvidenceVerifier.verify(pkg, List.of());
            assertFalse(report.valid(), path + " 丢了 releaseReadings 必须失败\n" + report.describe());
            assertTrue(
                    report.failures().stream().anyMatch(f -> f.name().equals("releaseReadings")),
                    path + " 必须报 releaseReadings：" + report.describe());
        }
    }

    @Test
    void theNewerEntryShapeRequiresItsNineKeysAndTheOlderOneItsSix() {
        Map<String, Object> newer = read(PACKAGE_9);
        stripEntryKeys(newer, "warrant", "applicability", "resolvedAt");
        EvidenceVerifier.Report broken = EvidenceVerifier.verify(newer, List.of());
        assertFalse(broken.valid(), "/9 的条目缺 R-15 三键必须失败\n" + broken.describe());
        assertTrue(broken.failures().stream().anyMatch(f -> f.name().equals("releaseReadings")));

        Map<String, Object> older = read(PACKAGE_5);
        EvidenceVerifier.Report kept = EvidenceVerifier.verify(older, List.of());
        assertTrue(kept.valid(), "/5 的六键条目是契约允许的形状，不许被判红\n" + kept.describe());
        assertTrue(
                kept.findings().stream().anyMatch(
                        f -> f.name().equals("releaseReadings") && f.status() == EvidenceVerifier.Status.PASS),
                "/5 的 releaseReadings 仍要产生一条断言：" + kept.describe());
    }

    @Test
    void rootCoverageIsRequiredOnEveryRootThatSignsIt() {
        for (String path : List.of(ROOT_6, ROOT_7)) {
            Map<String, Object> root = read(path);
            root.remove("coverage");
            EvidenceVerifier.Report report = EvidenceVerifier.verify(root, List.of());
            assertFalse(report.valid(), path + " 丢了 coverage 必须失败");
            assertTrue(
                    report.failures().stream().anyMatch(f -> f.name().equals("root.coverage")),
                    path + " 必须报 root.coverage：" + report.describe());
        }
    }

    @Test
    void targetStatusReadingsIsRequiredOnTheFormatsThatSignIt() {
        for (String path : List.of(ROOT_6, ROOT_7)) {
            Map<String, Object> root = read(path);
            root.remove("targetStatusReadings");
            EvidenceVerifier.Report report = EvidenceVerifier.verify(root, List.of());
            assertFalse(report.valid(), path + " 丢了 targetStatusReadings 必须失败");
            assertTrue(
                    report.failures().stream().anyMatch(f -> f.name().equals("root.targetStatusReadings")),
                    path + " 必须报 root.targetStatusReadings：" + report.describe());
        }
    }

    @Test
    void revokeStateIsRequiredOnV7() {
        Map<String, Object> root = read(ROOT_7);
        root.remove("revokeState");
        EvidenceVerifier.Report report = EvidenceVerifier.verify(root, List.of());
        assertFalse(report.valid(), "/7 丢了 revokeState 必须失败");
        assertTrue(
                report.failures().stream().anyMatch(f -> f.name().equals("root.revokeState")),
                report.describe());
    }

    @Test
    void revokeStateFieldsAreCheckedNotMerelyPresented() {
        assertRevokeStateFails("revokeStatus", "garbage", "未知的 revokeStatus 必须失败");
        assertRevokeStateFails("targetSoftDeleted", "yes", "非布尔的 targetSoftDeleted 必须失败");
        assertRevokeStateFails("observedAt", "not-a-time", "解析不出的 observedAt 必须失败");
    }

    @Test
    void aShapeOnlyPassIsReportedAsShapeOnly() {
        EvidenceVerifier.Report pkg = EvidenceVerifier.verify(read(PACKAGE_9), List.of());
        assertTrue(pkg.valid(), pkg.describe());
        assertTrue(
                pkg.structureOnly().stream().anyMatch(f -> f.name().equals("releaseReadings")),
                "releaseReadings 的 PASS 必须在 structureOnly 里露面，不能被读成「读数是对的」\n"
                        + pkg.describe());

        EvidenceVerifier.Report root = EvidenceVerifier.verify(read(ROOT_7), List.of());
        List<String> names = new ArrayList<>();
        for (EvidenceVerifier.Finding finding : root.structureOnly()) {
            names.add(finding.name());
        }
        assertTrue(
                names.containsAll(List.of("root.coverage", "root.targetStatusReadings", "root.revokeState")),
                "/7 的三段都要出现在 structureOnly 里，实际：" + names);
    }

    private static void assertRevokeStateFails(String field, Object value, String why) {
        Map<String, Object> root = read(ROOT_7);
        Vectors.map(root.get("revokeState")).put(field, value);
        EvidenceVerifier.Report report = EvidenceVerifier.verify(root, List.of());
        assertFalse(report.valid(), why + "\n" + report.describe());
        assertTrue(
                report.failures().stream().anyMatch(f -> f.name().equals("root.revokeState")),
                why + "：" + report.describe());
    }

    private static void stripEntryKeys(Map<String, Object> pkg, String... keys) {
        for (Object raw : Vectors.list(pkg, "releaseReadings")) {
            Map<String, Object> entry = Vectors.map(raw);
            for (String key : keys) {
                entry.remove(key);
            }
        }
    }

    private static Map<String, Object> read(String path) {
        return Vectors.map(Vectors.read(path));
    }
}
