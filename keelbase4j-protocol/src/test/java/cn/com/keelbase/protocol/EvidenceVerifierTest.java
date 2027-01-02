// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * Behaviour of {@link EvidenceVerifier} on the vendored {@code /9} sample and on the four mutations
 * the JV-75 acceptance names: a missing row, a duplicate, an extra row, and a reorder.
 *
 * <p>The point of the {@code rowRoles} correspondence check is that the per-entry checks cannot see
 * these: one entry dropped plus one entry duplicated still passes "every entry is well-formed", and
 * the signature only proves the projection was signed — not that it covers each chain row once. So
 * each mutation must produce a named failure, not a quiet pass.
 *
 * <p>{@link EvidenceVerifier} 在仓内 {@code /9} 样例与 JV-75 验收点名的四种变形上的行为：缺行、重复、
 * 多行、换序。{@code rowRoles} 一一对应的意义正是逐项检查看不见这四种：少一条再加一条重复仍能通过
 * 「每条都合规」，而签名只证明「这份投影被签过」、不证明它恰好覆盖每条链行一次。故每种变形都必须产出
 * 具名的失败，而不是悄悄通过。
 */
class EvidenceVerifierTest {

    private static final String SAMPLE = "schemas/v9/samples/evidence-package-v9.json";
    private static final String TEST_KEY = "conformance-test-key-0123456789abcdef";

    @Test
    void vendoredSamplePassesStructureWithoutKeys() {
        EvidenceVerifier.Report report = EvidenceVerifier.verify(sample(), List.of());
        assertTrue(report.valid(), () -> report.describe());
        assertEquals("keelbase-audit-evidence/9", report.format());
        assertTrue(
                report.findings().stream().anyMatch(f -> f.name().startsWith("rowRoles")),
                "the /9 sample must have exercised the rowRoles correspondence");
    }

    @Test
    void hmacStringSignatureRoundTripsAndTamperFails() {
        Map<String, Object> pkg = signedPackage();
        assertTrue(EvidenceVerifier.verify(pkg, List.of(TEST_KEY)).valid(), "matching HMAC must pass");

        Map<String, Object> tampered = copy(pkg);
        tampered.put("exportedAt", "2026-12-31T00:00:00Z");
        EvidenceVerifier.Report report = EvidenceVerifier.verify(tampered, List.of(TEST_KEY));
        assertFalse(report.valid(), "an edited export must break the signature");
        assertTrue(report.failures().stream().anyMatch(f -> f.name().startsWith("signature")));
    }

    @Test
    void wrongKeyFailsTheChainRecompute() {
        Map<String, Object> pkg = signedPackage();
        EvidenceVerifier.Report report = EvidenceVerifier.verify(pkg, List.of("another-key"));
        assertFalse(report.valid());
        assertTrue(report.failures().stream().anyMatch(f -> f.name().equals("chain.recompute")));
    }

    /** A package whose chain hashes and signature are real, so the keyed path can be exercised. */
    private static Map<String, Object> signedPackage() {
        Map<String, Object> firstPayload = new LinkedHashMap<>();
        firstPayload.put("action", "chat");
        firstPayload.put("detail", "第一条");
        String firstHash = AuditChain.hash(TEST_KEY, null, firstPayload);

        Map<String, Object> secondPayload = new LinkedHashMap<>();
        secondPayload.put("action", "tool_call");
        String secondHash = AuditChain.hash(TEST_KEY, firstHash, secondPayload);

        List<Object> chain = new ArrayList<>();
        chain.add(row(1, 1, null, firstHash, firstPayload));
        chain.add(row(2, 2, firstHash, secondHash, secondPayload));

        List<Object> rowRoles = new ArrayList<>();
        rowRoles.add(role(1, null, "person"));
        rowRoles.add(role(2, "42", null));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("executed", 2);
        Map<String, Object> hashChain = new LinkedHashMap<>();
        hashChain.put("valid", true);
        hashChain.put("checked", 2);
        hashChain.put("brokenIndex", null);
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("summary", summary);
        report.put("hashChain", hashChain);
        report.put("effectDiffs", List.of());

        Map<String, Object> pkg = new LinkedHashMap<>();
        pkg.put("exportedAt", "2026-12-28T00:00:00.000Z");
        pkg.put("generator", "keelbase4j-test");
        pkg.put("format", "keelbase-audit-evidence/9");
        pkg.put("report", report);
        pkg.put("compliance", List.of());
        pkg.put("chain", chain);
        pkg.put("releaseReadings", List.of());
        pkg.put("rowRoles", rowRoles);
        pkg.put("signature", AuditChain.hmacHex(TEST_KEY, EvidenceVerifier.packageCanonical(pkg)));
        return pkg;
    }

    private static Map<String, Object> row(int seq, int id, String prevHash, String hash, Map<String, Object> payload) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("seq", seq);
        row.put("id", id);
        row.put("prevHash", prevHash);
        row.put("hash", hash);
        row.put("payload", payload);
        return row;
    }

    private static Map<String, Object> role(int auditRowId, String triggerUserId, String executorKind) {
        Map<String, Object> role = new LinkedHashMap<>();
        role.put("auditRowId", auditRowId);
        role.put("triggerUserId", triggerUserId);
        role.put("approverUserId", null);
        role.put("executorKind", executorKind);
        return role;
    }

    @Test
    void missingRowRoleFails() {
        assertRowRolesFail(mutatedRoles(roles -> roles.remove(0)), "missing row",
                "rowRoles.count", "rowRoles.order");
    }

    @Test
    void duplicateRowRoleFails() {
        assertRowRolesFail(
                mutatedRoles(roles -> {
                    roles.set(1, copy(Vectors.map(roles.get(0))));
                }),
                "duplicate", "rowRoles.unique", "rowRoles.order");
    }

    @Test
    void extraRowRoleFails() {
        assertRowRolesFail(mutatedRoles(roles -> roles.add(copy(Vectors.map(roles.get(0))))), "extra row",
                "rowRoles.count", "rowRoles.unique", "rowRoles.order");
    }

    @Test
    void reorderedRowRolesFails() {
        assertRowRolesFail(
                mutatedRoles(roles -> {
                    Object first = roles.get(0);
                    roles.set(0, roles.get(1));
                    roles.set(1, first);
                }),
                "reorder", "rowRoles.order");
    }

    @Test
    void brokenPrevHashFailsTheChainStructure() {
        Map<String, Object> pkg = sample();
        @SuppressWarnings("unchecked")
        List<Object> chain = (List<Object>) pkg.get("chain");
        Map<String, Object> second = Vectors.map(chain.get(1));
        second.put("prevHash", "ff".repeat(32));

        EvidenceVerifier.Report report = EvidenceVerifier.verify(pkg, List.of());
        assertFalse(report.valid());
        assertTrue(report.failures().stream().anyMatch(f -> f.name().startsWith("chain")));
    }

    @Test
    void v10SamplePassesAndItsCoverageSectionIsRequired() {
        Map<String, Object> pkg = Vectors.map(
                Vectors.read("schemas/v10/samples/evidence-package-v10.json"));
        assertTrue(EvidenceVerifier.verify(pkg, List.of()).valid(), () -> EvidenceVerifier.verify(pkg, List.of()).describe());

        Map<String, Object> stripped = copy(pkg);
        stripped.remove("coverage");
        EvidenceVerifier.Report report = EvidenceVerifier.verify(stripped, List.of());
        assertFalse(report.valid(), "a /10 package that lost its coverage declaration must fail");
        assertTrue(report.failures().stream().anyMatch(f -> f.name().equals("coverage")));
    }

    /**
     * A structure-only run stays {@code valid} — but it must never be reported as fully verified.
     * 只做结构校验仍然 valid，但绝不能被当成「全部验过」。
     */
    @Test
    void structureOnlyIsValidButNotFullyChecked() {
        EvidenceVerifier.Report report = EvidenceVerifier.verify(sample(), List.of());
        assertTrue(report.valid(), () -> report.describe());
        assertFalse(report.fullyChecked(), "no key was given, so nothing was verified / 没给密钥，什么都没验");
        assertFalse(report.unchecked().isEmpty(), "the skipped assertions must be named / 被跳过的断言要列出来");
    }

    /**
     * With a key, every assertion the package needs runs: the historical string signature is checked and
     * nothing is skipped.
     * 给了密钥，包里需要的断言都跑了：历史字符串签名验了，没有遗留项。
     */
    @Test
    void keyedRunChecksTheSignatureAndLeavesNothingUnchecked() {
        EvidenceVerifier.Report report = EvidenceVerifier.verify(signedPackage(), List.of(TEST_KEY));
        assertTrue(report.valid(), () -> report.describe());
        assertTrue(report.fullyChecked(), "nothing was skipped / 没有跳过的断言: " + report.describe());
        assertTrue(report.unchecked().isEmpty());
    }

    /**
     * The asymmetric half is the one that can be silently skipped: an SM2 signature is present, but
     * without the verifier's own public key it is only structure-checked. That must not read as verified.
     * 真正会被静默跳过的是非对称那一半：包里带着 SM2 签名，但验证方没持公钥时只做了结构校验。这不得算验证过。
     */
    @Test
    void sm2WithoutAVerifierKeyIsNotFullyChecked() {
        Map<String, Object> pkg = signedPackage();
        Map<String, Object> sm2 = new LinkedHashMap<>();
        sm2.put("alg", "SM2-with-SM3");
        sm2.put("encoding", "raw");
        sm2.put("userId", "1234567812345678");
        sm2.put("publicKey", "04" + "11".repeat(64));
        sm2.put("value", "22".repeat(64));

        String canonical = EvidenceVerifier.packageCanonical(pkg);
        Map<String, Object> signature = new LinkedHashMap<>();
        signature.put("hmac", AuditChain.hmacHex(TEST_KEY, canonical));
        signature.put("sm2", sm2);
        pkg.put("signature", signature);

        EvidenceVerifier.Report report =
                EvidenceVerifier.verify(pkg, List.of(TEST_KEY), null);
        assertTrue(report.valid(), () -> "structure and HMAC still hold / 结构与 HMAC 仍成立\n" + report.describe());
        assertFalse(report.fullyChecked(), "an unverified SM2 signature must not read as verified / 未验的 SM2 不算验证过");
        assertTrue(
                report.unchecked().stream().anyMatch(f -> f.name().equals("signature.sm2")),
                "the skipped SM2 assertion must be named: " + report.describe());
    }

    /**
     * The positive half of the correspondence check: on the untouched {@code /9} sample the projection
     * is reported as <em>passing</em>, not merely as present.
     *
     * <p>Without this, the four mutations below could all be failing for a reason that has nothing to
     * do with alignment — a sample that fails every time proves nothing about the check that is meant
     * to pass on a good one.
     *
     * <p>一一对应的正向半边：在没动过的 {@code /9} 样例上，投影应被报**通过**，而不只是「存在」。
     * 少了这一条，下面四种变形可能因为与对齐无关的原因一起失败——一份每次都失败的样例，说明不了
     * 那道本该在好数据上通过的检查。
     */
    @Test
    void anAlignedRowRolesIsReportedAsPassNotMerelyPresent() {
        EvidenceVerifier.Report report = EvidenceVerifier.verify(sample(), List.of());
        assertEquals(List.of(EvidenceVerifier.Status.PASS), statuses(report, "rowRoles.section"),
                () -> "the /9 sample carries rowRoles: " + report.describe());
        assertEquals(List.of(EvidenceVerifier.Status.PASS), statuses(report, "rowRoles.order"),
                () -> "the /9 sample's projection is aligned with its chain: " + report.describe());
        assertEquals(List.of(EvidenceVerifier.Status.PASS), statuses(report, "rowRoles.count"),
                () -> "the /9 sample's projection covers each row once: " + report.describe());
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

    /**
     * Each mutation must break the correspondence <em>and</em> exactly the assertions it should.
     *
     * <p>Pinning the exact set, rather than "something failed", is what keeps a mutation honest: a
     * missing row trips {@code count} and {@code order}; a duplicate trips {@code unique} and
     * {@code order}; an extra row trips all three; a reorder trips only {@code order}. If a later
     * change made one of these silently pass an assertion it used to break, this fails.
     *
     * <p>每种变形都要既破坏对应关系、又破坏**恰好该破坏的那几条**。钉住确切集合而不是「有东西失败了」，
     * 才守得住变形本身：缺行破坏 {@code count} 与 {@code order}；重复破坏 {@code unique} 与
     * {@code order}；多行三条全破坏；换序只破坏 {@code order}。将来若有一条本该红的断言悄悄变绿，这里会红。
     */
    private static void assertRowRolesFail(Map<String, Object> pkg, String what, String... expected) {
        EvidenceVerifier.Report report = EvidenceVerifier.verify(pkg, List.of());
        assertFalse(report.valid(), what + " must fail");
        Set<String> failed = report.failures().stream()
                .map(EvidenceVerifier.Finding::name)
                .filter(name -> name.startsWith("rowRoles"))
                .collect(Collectors.toCollection(TreeSet::new));
        assertTrue(failed.contains("rowRoles.order"),
                what + " must break the correspondence itself: " + report.describe());
        assertEquals(new TreeSet<>(List.of(expected)), failed,
                what + " broke a different set of rowRoles assertions than it should: " + report.describe());
    }

    private interface RolesMutation {
        void apply(List<Object> roles);
    }

    private static Map<String, Object> mutatedRoles(RolesMutation mutation) {
        Map<String, Object> pkg = sample();
        @SuppressWarnings("unchecked")
        List<Object> roles = (List<Object>) pkg.get("rowRoles");
        List<Object> mutated = new ArrayList<>(roles);
        mutation.apply(mutated);
        pkg.put("rowRoles", mutated);
        return pkg;
    }

    private static Map<String, Object> sample() {
        return Vectors.map(Vectors.read(SAMPLE));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> copy(Map<String, Object> value) {
        return (Map<String, Object>) Json.parse(CanonicalJson.json(value));
    }
}
