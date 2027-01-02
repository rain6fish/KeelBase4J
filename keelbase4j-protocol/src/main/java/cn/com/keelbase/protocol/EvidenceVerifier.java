// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.protocol;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Read-only verification of an audit evidence package or evidence root (JV-75).
 *
 * <p>Accepts the package formats {@code keelbase-audit-evidence/1}–{@code /9} (and {@code /10},
 * whose bytes rule is identical plus the signed {@code coverage} section) and the evidence-root
 * formats {@code /3}, {@code /4}, {@code /6} and {@code /7}. It never produces an evidence package —
 * that is a separate ruling. Everything here mirrors {@code scripts/verify-evidence.mjs} in the main
 * repository, which stays the reference for the prose rules; this class exists so the Java runtime
 * can reach the same conclusion from the same bytes as any other implementation.
 *
 * <p>Three outcomes, never two: a finding is {@link Status#PASS}, {@link Status#FAIL} or
 * {@link Status#NOT_CHECKED}. A missing key is {@code NOT_CHECKED}, never a pass — a signature that
 * was not verified must not read as one that was.
 *
 * <p>只读验证审计证据包或证据根（JV-75）。接受包格式 {@code /1}–{@code /9}（以及 {@code /10}：字节规则
 * 相同，只是多一个入签的 {@code coverage} 段）与证据根格式 {@code /3}、{@code /4}、{@code /6}、
 * {@code /7}；**不产出**证据包（另裁）。规则以主仓 {@code scripts/verify-evidence.mjs} 为参照，本类让
 * Java 运行时对同一份字节得出与其他实现相同的结论。结论三态，绝不两态：缺密钥是「未核」，不是「通过」。
 */
public final class EvidenceVerifier {

    /** Outcome of one assertion. / 单条断言的结论。 */
    public enum Status {
        PASS,
        FAIL,
        NOT_CHECKED
    }

    /** One named assertion. / 一条具名断言。 */
    public record Finding(String name, Status status, String detail) {
        @Override
        public String toString() {
            return name + " [" + status + "]" + (detail == null || detail.isEmpty() ? "" : " — " + detail);
        }
    }

    /** The whole verification.
     *
     * <p>{@code valid} answers only "did any assertion fail?". A structure-only run — no HMAC keys, no
     * SM2 key, or a host without {@code openssl} — is valid and still says nothing about the
     * signatures. A caller that reports "the evidence verified" must ask {@link #fullyChecked()} or
     * print {@link #unchecked()} next to the verdict.
     *
     * <p>整体结论：{@code valid} 只回答「有没有断言失败」。只做结构校验的一次运行——没给 HMAC 密钥、
     * 没给 SM2 公钥、或宿主没有 {@code openssl}——也是 valid，却对签名什么也没说。对外声称「证据已
     * 验证」的调用方必须问 {@link #fullyChecked()}，或把 {@link #unchecked()} 与结论一并打出。
     */
    public record Report(String format, List<Finding> findings, Integer brokenSeq) {

        public boolean valid() {
            return findings.stream().noneMatch(f -> f.status() == Status.FAIL);
        }

        /**
         * True only when every assertion ran and passed — no failure <em>and</em> nothing left
         * unchecked. Use this, not {@link #valid()}, for any "the evidence verified" statement.
         *
         * 仅当每个断言都真的跑过且通过时为真：既无失败，也没有「未核」。对外声称「证据已验证」时用这个。
         */
        public boolean fullyChecked() {
            return findings.stream()
                    .noneMatch(f -> f.status() == Status.FAIL || f.status() == Status.NOT_CHECKED);
        }

        public List<Finding> failures() {
            return findings.stream().filter(f -> f.status() == Status.FAIL).toList();
        }

        /** What was not checked — the assertions that were skipped rather than passed. / 未核项：被跳过而非通过的断言。 */
        public List<Finding> unchecked() {
            return findings.stream().filter(f -> f.status() == Status.NOT_CHECKED).toList();
        }

        /**
         * The sections this run established the shape of, and nothing more: present, entries carrying
         * the contract's required keys. A caller printing a verdict must print these names beside it —
         * "these sections were looked at" is not "these sections say what they claim to say".
         *
         * 本次只落实了形状的段：段在、条目带齐契约必填键。打出结论的调用方必须把这些名字一并打出——
         * 「这些段被看过」不等于「这些段说的就是它声称的东西」。
         */
        public List<Finding> structureOnly() {
            return findings.stream()
                    .filter(f -> f.status() == Status.PASS && SHAPE_ONLY.contains(f.name()))
                    .toList();
        }

        public String describe() {
            StringBuilder sb = new StringBuilder(format == null ? "(no format)" : format);
            for (Finding f : findings) {
                sb.append("\n  ").append(f);
            }
            return sb.toString();
        }
    }

    // Package-visible on purpose: the sample test asks these two sets which formats a sample tree must
    // cover. It used to keep its own copy, so widening the verifier's set left the test agreeing with
    // the old one and nothing went red. One set, read from here.
    // 有意设为包内可见：样例测试要问这两个集合「一棵样例树该覆盖哪些格式」。它原先自己抄了一份，
    // 于是验证器放宽后测试仍对着旧的那份点头，谁都不会红。只留这一份，从这里读。
    static final Set<String> PACKAGE_FORMATS = Set.of("/1", "/2", "/5", "/8", "/9", "/10");
    static final Set<String> ROOT_FORMATS = Set.of("/3", "/4", "/6", "/7");
    private static final Set<String> RELEASE_READING_FORMATS = Set.of("/5", "/8", "/9", "/10");

    // ─────── required-field sets, read from the contract, not guessed ───────
    // The contract keeps two entry shapes: `/5` uses `releaseReadingEntry` (six keys), and `/8`–`/10`
    // use `releaseReadingEntryV8` (the same six plus the frozen R-15 statements). Using one set for
    // both would either fail an older package the contract accepts, or pass a newer one missing a
    // field the contract requires.
    // 契约里有两种条目形状：`/5` 用 `releaseReadingEntry`（六个键），`/8`–`/10` 用
    // `releaseReadingEntryV8`（那六个再加冻结的 R-15 陈述）。两档混用会出错：要么把契约接受的旧包判红，
    // 要么放过缺了必填字段的新包。
    private static final Set<String> RELEASE_READING_ENTRY = Set.of(
            "auditRowId", "count", "askable", "askUnrecorded", "latest", "readings");
    private static final Set<String> RELEASE_READING_ENTRY_V8 = Set.of(
            "auditRowId", "count", "askable", "askUnrecorded", "latest", "readings",
            "warrant", "applicability", "resolvedAt");
    private static final Set<String> RELEASE_READING_ENTRIES_V8_FORMATS = Set.of("/8", "/9", "/10");
    private static final Set<String> TARGET_STATUS_READING_KEYS = Set.of(
            "id", "at", "conclusion", "reason", "basis", "lookedUpBy");
    private static final Set<String> REVOKE_STATUSES = Set.of("revoked", "compensating", "revoke_failed");

    /**
     * Assertions that establish shape only. Their PASS says the section is present and its entries
     * carry the required keys; it says nothing about what the entries mean. Callers that print a
     * verdict must print these names next to it, so a pass cannot be read as "the readings are right".
     *
     * 只证明形状的断言。它们 PASS 的意思是：段在、条目带齐必填键；对条目**含义**什么也没说。
     * 打出结论的调用方必须把这些名字一并打出，免得「通过」被读成「这些读数是对的」。
     */
    private static final Set<String> SHAPE_ONLY = Set.of(
            "releaseReadings", "root.coverage", "root.targetStatusReadings", "root.revokeState");
    private static final Set<String> EXECUTOR_KINDS = Set.of("person", "agent", "service", "scheduler");
    private static final Pattern HEX64 = Pattern.compile("^[0-9a-f]{64}$");
    private static final String FORMAT_PREFIX = "keelbase-audit-evidence/";

    private EvidenceVerifier() {
    }

    /** Verify a parsed package or evidence root with no trusted SM2 public key.
     *
     * @param parsed the parsed JSON document
     * @param auditHmacKeys candidate HMAC keys; empty means "structure only"
     * @return the verification report
     */
    public static Report verify(Object parsed, List<String> auditHmacKeys) {
        return verify(parsed, auditHmacKeys, null);
    }

    /**
     * Verify a parsed package or evidence root.
     *
     * @param parsed the parsed JSON document (see {@link Json#parse})
     * @param auditHmacKeys candidate HMAC keys (rotation-aware); empty means "structure only"
     * @param trustedSm2PublicKey {@code 04||x||y} hex held by the verifier itself; null means SM2 is
     *     structure-checked only and reported as NOT_CHECKED
     * @return the verification report; {@link Report#valid()} is false when any finding failed
     */
    public static Report verify(Object parsed, List<String> auditHmacKeys, String trustedSm2PublicKey) {
        Map<String, Object> doc = asMap(parsed);
        String format = doc == null ? null : str(doc, "format");
        String suffix = format == null || !format.startsWith(FORMAT_PREFIX)
                ? null
                : "/" + format.substring(FORMAT_PREFIX.length());

        List<Finding> findings = new ArrayList<>();
        if (suffix == null) {
            findings.add(new Finding("format", Status.FAIL, "未识别的格式：" + format));
            return new Report(format, findings, null);
        }
        findings.add(new Finding("format", Status.PASS, format));

        Report structural;
        if (PACKAGE_FORMATS.contains(suffix)) {
            structural = verifyPackage(doc, suffix, auditHmacKeys == null ? List.of() : auditHmacKeys,
                    trustedSm2PublicKey);
        } else if (ROOT_FORMATS.contains(suffix)) {
            structural = verifyRoot(doc, suffix, auditHmacKeys == null ? List.of() : auditHmacKeys,
                    trustedSm2PublicKey);
        } else {
            findings.add(new Finding("format", Status.FAIL, "契约未定义此格式：" + format));
            return new Report(format, findings, null);
        }
        findings.addAll(structural.findings());
        return new Report(format, findings, structural.brokenSeq());
    }

    // ─────────────────────────── signatures / 签名 ───────────────────────────

    /**
     * The signed bytes of a package: a fixed key order, <em>not</em> canonicalJSON.
     *
     * <p>Mirrors {@code evidence-package-canonical.mjs} byte for byte. The order is frozen — sorting
     * the keys would change every stored signature. {@code rowRoles} sits at the same frozen position
     * for every format; it is only emitted when the package carries it, which is exactly what
     * {@code JSON.stringify} does with {@code undefined}.
     *
     * <p>包的入签字节：**固定键序**，不是 canonicalJSON。与 {@code evidence-package-canonical.mjs}
     * 逐字节一致；键序已冻结，排序会改掉每一份已存签名。{@code rowRoles} 在所有格式里占同一位置，
     * 只有包携带它时才写出 —— 这正是 {@code JSON.stringify} 对 {@code undefined} 的行为。
     *
     * @param pkg the parsed package
     * @return the exact bytes the signature covers
     */
    public static String packageCanonical(Map<String, Object> pkg) {
        String format = str(pkg, "format");
        Map<String, Object> report = asMap(pkg.get("report"));
        Map<String, Object> out = new LinkedHashMap<>();
        copyInto(out, "summary", report, "summary");
        copyInto(out, "hashChain", report, "hashChain");
        copyInto(out, "effectDiffs", report, "effectDiffs");
        if (!(FORMAT_PREFIX + "1").equals(format)) {
            copyInto(out, "compliance", pkg, "compliance");
        }
        copyInto(out, "chain", pkg, "chain");
        if (RELEASE_READING_FORMATS.contains(suffixOf(format))) {
            copyInto(out, "releaseReadings", pkg, "releaseReadings");
        }
        copyInto(out, "rowRoles", pkg, "rowRoles");
        if ((FORMAT_PREFIX + "10").equals(format)) {
            copyInto(out, "coverage", pkg, "coverage");
        }
        copyInto(out, "exportedAt", pkg, "exportedAt");
        return CanonicalJson.json(out);
    }

    /**
     * The signed bytes of an evidence root: a fixed key order, plain {@code JSON.stringify}.
     *
     * <p>{@code authorization} is always present (null when the root carries none); {@code summary}
     * and {@code replay} are emitted only when truthy, matching the reference.
     *
     * <p>证据根的入签字节：固定键序的普通 {@code JSON.stringify}。{@code authorization} 恒在（无则
     * null）；{@code summary} 与 {@code replay} 仅在意时为真时写出，与参照实现一致。
     *
     * @param root the parsed evidence root
     * @return the exact bytes the signature covers
     */
    public static String rootCanonical(Map<String, Object> root) {
        String suffix = suffixOf(str(root, "format"));
        Map<String, Object> out = new LinkedHashMap<>();
        copyInto(out, "action", root, "action");
        out.put("authorization", root.get("authorization"));
        copyInto(out, "decision", root, "decision");
        copyInto(out, "effect", root, "effect");
        copyInto(out, "chains", root, "chains");
        copyInto(out, "root", root, "root");
        if (suffix != null && Set.of("/4", "/6", "/7").contains(suffix)) {
            copyInto(out, "coverage", root, "coverage");
        }
        if (suffix != null && Set.of("/6", "/7").contains(suffix)) {
            copyInto(out, "targetStatusReadings", root, "targetStatusReadings");
        }
        if ("/7".equals(suffix)) {
            copyInto(out, "revokeState", root, "revokeState");
        }
        copyInto(out, "exportedAt", root, "exportedAt");
        if (isTruthy(root.get("summary"))) {
            out.put("summary", root.get("summary"));
        }
        if (isTruthy(root.get("replay"))) {
            out.put("replay", root.get("replay"));
        }
        return CanonicalJson.json(out);
    }

    /**
     * {@code sha256(JSON.stringify(anchors))} — the evidence root's digest.
     *
     * <p>证据根摘要。{@code sha256(JSON.stringify(anchors))}。
     *
     * @param anchors the root's anchors, in order
     * @return the lowercase hex digest
     */
    public static String rootDigest(List<Object> anchors) {
        return sha256Hex(CanonicalJson.json(anchors));
    }

    /**
     * {@code sha256(JSON.stringify(effect))} — the side-effect anchor, not canonicalJSON.
     *
     * <p>副作用锚摘要：{@code sha256(JSON.stringify(effect))}，不是 canonicalJSON。
     *
     * @param effect the effect projection
     * @return the lowercase hex digest
     */
    public static String sideAnchorHash(Map<String, Object> effect) {
        return sha256Hex(CanonicalJson.json(effect));
    }

    // ─────────────────────────── package / 证据包 ───────────────────────────

    private static Report verifyPackage(
            Map<String, Object> pkg, String suffix, List<String> keys, String trustedSm2PublicKey) {
        List<Finding> findings = new ArrayList<>();
        Integer brokenSeq = null;

        List<Object> rows = asList(pkg.get("chain"));
        if (rows == null || rows.isEmpty()) {
            findings.add(new Finding("chain.structure", Status.FAIL, "chain 缺失或为空"));
            rows = List.of();
        } else {
            Integer broken = chainStructure(rows, findings);
            if (broken != null) {
                brokenSeq = broken;
            }
        }

        if (!keys.isEmpty() && !rows.isEmpty()) {
            int mismatch = -1;
            for (Object raw : rows) {
                Map<String, Object> row = asMap(raw);
                boolean matched = keys.stream().anyMatch(k -> AuditChain
                        .hash(k, str(row, "prevHash"), row.get("payload"))
                        .equals(str(row, "hash")));
                if (!matched) {
                    mismatch = seqOf(row);
                    break;
                }
            }
            if (mismatch < 0) {
                findings.add(new Finding("chain.recompute", Status.PASS,
                        rows.size() + " 条 payload 重算全部匹配（密钥数=" + keys.size() + "）"));
            } else {
                findings.add(new Finding("chain.recompute", Status.FAIL,
                        "seq " + mismatch + " 重算不匹配（内容被篡改或密钥不符）"));
                if (brokenSeq == null) {
                    brokenSeq = mismatch;
                }
            }
        } else {
            findings.add(new Finding("chain.recompute", Status.NOT_CHECKED,
                    keys.isEmpty() ? "未提供 HMAC 密钥，只验了结构" : "无链行可重算"));
        }

        if ("/9".equals(suffix) || "/10".equals(suffix)) {
            checkRowRoles(pkg, rows, findings);
        }
        if ("/10".equals(suffix)) {
            checkCoverage(pkg, findings);
        }
        if (RELEASE_READING_FORMATS.contains(suffix)) {
            checkReleaseReadings(pkg, suffix, findings);
        }

        findings.addAll(signatureFindings(pkg.get("signature"), packageCanonical(pkg), keys, trustedSm2PublicKey));
        return new Report(str(pkg, "format"), findings, brokenSeq);
    }

    private static void checkRowRoles(Map<String, Object> pkg, List<Object> rows, List<Finding> findings) {
        List<Object> roles = asList(pkg.get("rowRoles"));
        if (roles == null) {
            findings.add(new Finding("rowRoles.section", Status.FAIL, "rowRoles 段（/9 必填）缺失或不是数组"));
            return;
        }
        findings.add(new Finding("rowRoles.section", Status.PASS, roles.size() + " 条"));

        boolean entriesOk = true;
        for (Object raw : roles) {
            Map<String, Object> entry = asMap(raw);
            if (entry == null
                    || !(entry.get("auditRowId") instanceof Number)
                    || (entry.get("executorKind") != null && !EXECUTOR_KINDS.contains(entry.get("executorKind")))) {
                entriesOk = false;
                break;
            }
        }
        findings.add(new Finding("rowRoles.entries", entriesOk ? Status.PASS : Status.FAIL,
                entriesOk ? "auditRowId + executorKind 闭集" : "条目结构不合规"));

        List<Object> chainIds = new ArrayList<>();
        for (Object raw : rows) {
            chainIds.add(asMap(raw).get("id"));
        }
        List<Object> roleIds = new ArrayList<>();
        for (Object raw : roles) {
            Map<String, Object> entry = asMap(raw);
            roleIds.add(entry == null ? null : entry.get("auditRowId"));
        }

        boolean countsMatch = chainIds.size() == roleIds.size();
        findings.add(new Finding("rowRoles.count", countsMatch ? Status.PASS : Status.FAIL,
                "rowRoles " + roleIds.size() + " · chain " + chainIds.size()));

        boolean unique = roleIds.stream().distinct().count() == roleIds.size();
        findings.add(new Finding("rowRoles.unique", unique ? Status.PASS : Status.FAIL,
                unique ? "auditRowId 唯一" : "存在重复"));

        boolean inOrder = countsMatch && unique && Objects.equals(chainIds, roleIds);
        findings.add(new Finding("rowRoles.order", inOrder ? Status.PASS : Status.FAIL,
                inOrder ? "与 chain 逐行对应（同序、同集合）" : "缺行 / 重复 / 多行 / 换序"));
    }

    // ─────────────────────────── evidence root / 证据根 ───────────────────────────

    private static Report verifyRoot(
            Map<String, Object> root, String suffix, List<String> keys, String trustedSm2PublicKey) {
        List<Finding> findings = new ArrayList<>();
        Integer brokenSeq = null;

        Map<String, Object> action = asMap(root.get("action"));
        String actionId = action == null ? null : str(action, "id");
        boolean actionOk = action != null
                && action.get("effectId") != null
                && Objects.equals(actionId, str(action, "resultType") + ":" + scalar(action, "resultId"));
        findings.add(new Finding("root.action", actionOk ? Status.PASS : Status.FAIL,
                actionOk ? actionId : "缺 action / effectId，或 id 与 resultType:resultId 不一致"));

        Map<String, Object> rootBlock = asMap(root.get("root"));
        List<Object> anchors = rootBlock == null ? null : asList(rootBlock.get("anchors"));
        if (anchors == null || anchors.isEmpty()) {
            findings.add(new Finding("root.anchors", Status.FAIL, "无 anchors"));
            anchors = List.of();
        } else {
            boolean anchorsOk = anchors.stream()
                    .allMatch(a -> HEX64.matcher(str(asMap(a), "hash")).matches());
            findings.add(new Finding("root.anchors", anchorsOk ? Status.PASS : Status.FAIL,
                    anchorsOk ? anchors.size() + " 个锚，hash 均为 64 hex" : "含非法锚 hash"));
        }

        String expectedDigest = rootDigest(anchors);
        boolean digestOk = expectedDigest.equals(str(rootBlock, "digest"));
        findings.add(new Finding("root.digest", digestOk ? Status.PASS : Status.FAIL,
                digestOk ? "sha256(JSON.stringify(anchors)) 可复现" : "digest 不匹配（anchors 被改动）"));

        Map<String, Object> effect = asMap(root.get("effect"));
        Map<String, Object> sideAnchor = anchors.stream()
                .map(EvidenceVerifier::asMap)
                .filter(a -> a != null && "side-effect".equals(a.get("kind")))
                .findFirst()
                .orElse(null);
        if (sideAnchor != null && effect != null) {
            boolean sideOk = sideAnchorHash(effect).equals(str(sideAnchor, "hash"));
            findings.add(new Finding("root.sideAnchor", sideOk ? Status.PASS : Status.FAIL,
                    sideOk ? "sha256(effect) 复现" : "effect 内容被改动"));
        } else {
            findings.add(new Finding("root.sideAnchor", Status.NOT_CHECKED, "无 side-effect 锚"));
        }

        Map<String, Object> chains = asMap(root.get("chains"));
        List<Object> allRows = new ArrayList<>();
        if (chains != null) {
            for (String chain : List.of("aiAudit", "operationAudit")) {
                List<Object> rows = asList(chains.get(chain));
                if (rows != null) {
                    allRows.addAll(rows);
                }
            }
        }
        boolean hashesOk = allRows.stream()
                .allMatch(r -> HEX64.matcher(str(asMap(r), "hash")).matches());
        if (!hashesOk) {
            findings.add(new Finding("root.subchains", Status.FAIL, "子链含非法 hash"));
        }

        if (keys.isEmpty()) {
            findings.add(new Finding("root.recompute", Status.NOT_CHECKED, "未提供 HMAC 密钥"));
        } else {
            int mismatch = -1;
            for (Object raw : allRows) {
                Map<String, Object> row = asMap(raw);
                boolean matched = keys.stream().anyMatch(k -> AuditChain
                        .hash(k, str(row, "prevHash"), row.get("payload"))
                        .equals(str(row, "hash")));
                if (!matched) {
                    mismatch = seqOf(row);
                    break;
                }
            }
            if (mismatch < 0) {
                findings.add(new Finding("root.recompute", Status.PASS,
                        allRows.size() + " 行 payload 全部匹配"));
            } else {
                findings.add(new Finding("root.recompute", Status.FAIL, "行 " + mismatch + " 重算不匹配"));
                brokenSeq = mismatch;
            }
        }

        findings.addAll(signatureFindings(root.get("signature"), rootCanonical(root), keys, trustedSm2PublicKey));

        if (suffix != null && Set.of("/4", "/6", "/7").contains(suffix)) {
            checkRootCoverage(root, findings);
        }
        if (suffix != null && Set.of("/6", "/7").contains(suffix)) {
            checkTargetStatusReadings(root, findings);
        }
        if ("/7".equals(suffix)) {
            checkRevokeState(root, findings);
        }
        return new Report(str(root, "format"), findings, brokenSeq);
    }

    // ─────────────────────────── coverage / 覆盖声明 ───────────────────────────

    /** {@code /10} carries its own "what this reading cannot show"; losing it must fail here. */
    private static void checkCoverage(Map<String, Object> pkg, List<Finding> findings) {
        checkCoverageSection(pkg, "coverage", "/10", findings);
    }

    /** Root {@code /4 /6 /7} carry the same statement; the criteria are shared, the label differs. */
    private static void checkRootCoverage(Map<String, Object> root, List<Finding> findings) {
        checkCoverageSection(root, "root.coverage", "/4 /6 /7", findings);
    }

    private static void checkCoverageSection(
            Map<String, Object> owner, String name, String label, List<Finding> findings) {
        Map<String, Object> coverage = asMap(owner.get("coverage"));
        if (coverage == null) {
            findings.add(new Finding(name, Status.FAIL, "coverage 段（" + label + " 必填）缺失或不是对象"));
            return;
        }
        List<Object> gaps = asList(coverage.get("gaps"));
        boolean requiredPresent = coverage.containsKey("registryRevision")
                && coverage.containsKey("scope")
                && coverage.containsKey("sources")
                && coverage.containsKey("verdict");
        if (!requiredPresent || gaps == null) {
            findings.add(new Finding(name, Status.FAIL, "coverage 段缺必填字段或 gaps 不是数组"));
            return;
        }
        boolean consistent = "complete".equals(str(coverage, "verdict")) == gaps.isEmpty();
        findings.add(new Finding(name, consistent ? Status.PASS : Status.FAIL,
                consistent
                        ? "verdict=" + str(coverage, "verdict") + " · " + gaps.size() + " 条缺口"
                        : "结论与缺口条数不一致（complete ⇔ 无缺口）"));
    }

    /**
     * The package's {@code releaseReadings} enters the signed bytes for {@code /5 /8 /9 /10} but had
     * no assertion at all: a package that lost the whole section passed a keyless run silently.
     *
     * <p>形状校验：段必填且为数组，每条带齐契约该版本的必填键。条目**含义**不在这里验。
     */
    private static void checkReleaseReadings(
            Map<String, Object> pkg, String suffix, List<Finding> findings) {
        List<Object> entries = asList(pkg.get("releaseReadings"));
        if (entries == null) {
            findings.add(new Finding("releaseReadings", Status.FAIL,
                    "releaseReadings 段（/5 /8 /9 /10 必填）缺失或不是数组"));
            return;
        }
        Set<String> required = RELEASE_READING_ENTRIES_V8_FORMATS.contains(suffix)
                ? RELEASE_READING_ENTRY_V8
                : RELEASE_READING_ENTRY;
        String problem = missingKeys(entries, required, "releaseReadings");
        if (problem != null) {
            findings.add(new Finding("releaseReadings", Status.FAIL, problem));
            return;
        }
        findings.add(new Finding("releaseReadings", Status.PASS,
                entries.size() + " 条，必填键齐（" + required.size() + " 个）；只校验形状，条目语义未核"));
    }

    /**
     * The root's {@code targetStatusReadings} enters the signed bytes for {@code /6 /7}; it had no
     * assertion, so a root that lost it — or carried objects of any shape — still verified.
     *
     * <p>形状校验：段必填且为数组，每条带齐契约的六个必填键。条目**含义**不在这里验。
     */
    private static void checkTargetStatusReadings(Map<String, Object> root, List<Finding> findings) {
        List<Object> entries = asList(root.get("targetStatusReadings"));
        if (entries == null) {
            findings.add(new Finding("root.targetStatusReadings", Status.FAIL,
                    "targetStatusReadings 段（/6 /7 必填）缺失或不是数组"));
            return;
        }
        String problem = missingKeys(entries, TARGET_STATUS_READING_KEYS, "root.targetStatusReadings");
        if (problem != null) {
            findings.add(new Finding("root.targetStatusReadings", Status.FAIL, problem));
            return;
        }
        findings.add(new Finding("root.targetStatusReadings", Status.PASS,
                entries.size() + " 条，必填键齐（6 个）；只校验形状，条目语义未核"));
    }

    /**
     * {@code /7} exists to carry the revoke state; without it the root is not that format. The three
     * fields are checked as the reference checks them — an enum, a three-valued flag and an ISO time
     * — not merely for presence.
     *
     * <p>{@code /7} 的存在理由就是携带撤销态，缺了它就不是那一档。三个字段照参照实现的强度查：
     * 枚举、三值布尔、ISO 时间，而不只是「在不在」。
     */
    private static void checkRevokeState(Map<String, Object> root, List<Finding> findings) {
        Map<String, Object> revokeState = asMap(root.get("revokeState"));
        if (revokeState == null) {
            findings.add(new Finding("root.revokeState", Status.FAIL,
                    "revokeState 段（/7 必填）缺失或不是对象"));
            return;
        }
        Object status = revokeState.get("revokeStatus");
        if (status != null && !REVOKE_STATUSES.contains(String.valueOf(status))) {
            findings.add(new Finding("root.revokeState", Status.FAIL,
                    "revokeStatus 取值非法：" + status));
            return;
        }
        Object softDeleted = revokeState.get("targetSoftDeleted");
        if (softDeleted != null && !(softDeleted instanceof Boolean)) {
            findings.add(new Finding("root.revokeState", Status.FAIL,
                    "targetSoftDeleted 须为 true/false/null：" + softDeleted));
            return;
        }
        Object observedAt = revokeState.get("observedAt");
        if (!(observedAt instanceof String text) || text.isBlank() || !isIsoInstant(text)) {
            findings.add(new Finding("root.revokeState", Status.FAIL,
                    "observedAt 须为 ISO 时间串：" + observedAt));
            return;
        }
        findings.add(new Finding("root.revokeState", Status.PASS,
                "revokeStatus=" + status + " · targetSoftDeleted=" + softDeleted + " · observedAt=" + text));
    }

    /**
     * Returns the first entry problem, or null when every entry is an object carrying {@code required}.
     * 返回第一条问题；每条都是对象且带齐 {@code required} 时返回 null。
     */
    private static String missingKeys(List<Object> entries, Set<String> required, String name) {
        for (int i = 0; i < entries.size(); i++) {
            Map<String, Object> entry = asMap(entries.get(i));
            if (entry == null) {
                return name + " 第 " + (i + 1) + " 条不是对象";
            }
            List<String> missing = new ArrayList<>();
            for (String key : required) {
                if (!entry.containsKey(key)) {
                    missing.add(key);
                }
            }
            if (!missing.isEmpty()) {
                missing.sort(null);
                return name + " 第 " + (i + 1) + " 条缺必填键 " + missing;
            }
        }
        return null;
    }

    private static boolean isIsoInstant(String text) {
        try {
            Instant.parse(text);
            return true;
        } catch (DateTimeParseException notInstant) {
            try {
                OffsetDateTime.parse(text);
                return true;
            } catch (DateTimeParseException notOffset) {
                return false;
            }
        }
    }

    // ─────────────────────────── chain structure / 链结构 ───────────────────────────

    /** Returns the broken {@code seq}, or null when the structural checks pass. */
    private static Integer chainStructure(List<Object> rows, List<Finding> findings) {
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> row = asMap(rows.get(i));
            if (seqOf(row) != i + 1) {
                findings.add(new Finding("chain.structure", Status.FAIL, "seq 须从 1 起连续（断裂于第 " + (i + 1) + " 行）"));
                return seqOf(row) == 0 ? i + 1 : seqOf(row);
            }
            if (!HEX64.matcher(str(row, "hash")).matches()) {
                findings.add(new Finding("chain.structure", Status.FAIL, "seq " + seqOf(row) + " 的 hash 不是 64 hex"));
                return seqOf(row);
            }
            if (i > 0) {
                String expectedPrev = str(asMap(rows.get(i - 1)), "hash");
                if (!Objects.equals(str(row, "prevHash"), expectedPrev)) {
                    findings.add(new Finding("chain.structure", Status.FAIL,
                            "prevHash 不连续于 seq " + seqOf(row)));
                    return seqOf(row);
                }
            }
        }
        if (!rows.isEmpty() && asMap(rows.get(0)).get("prevHash") != null) {
            findings.add(new Finding("chain.genesis", Status.FAIL, "首行 genesis 须为 null"));
        } else if (!rows.isEmpty()) {
            findings.add(new Finding("chain.genesis", Status.PASS, "prevHash 为 null"));
        }
        findings.add(new Finding("chain.structure", Status.PASS,
                "seq 连续 + hash 64 hex + prevHash 连续（" + rows.size() + " 行）"));
        return null;
    }

    // ─────────────────────────── signature dispatch / 签名分派 ───────────────────────────

    private static List<Finding> signatureFindings(
            Object signature, String canonical, List<String> keys, String trustedSm2PublicKey) {
        List<Finding> findings = new ArrayList<>();
        if (signature == null) {
            findings.add(new Finding("signature", Status.NOT_CHECKED, "签名段为 null（导出时未配任何密钥）"));
            return findings;
        }
        if (signature instanceof String hmac) {
            findings.add(hmacFinding("signature", hmac, canonical, keys, "历史字符串形态"));
            return findings;
        }
        Map<String, Object> sig = asMap(signature);
        if (sig == null) {
            findings.add(new Finding("signature", Status.FAIL, "签名段形态非法（既非 null、字符串或对象）"));
            return findings;
        }

        if (!sig.containsKey("hmac")) {
            findings.add(new Finding("signature", Status.FAIL, "对象形态缺 hmac 字段"));
        } else if (sig.get("hmac") == null) {
            findings.add(new Finding("signature.hmac", Status.NOT_CHECKED, "signature.hmac 为 null（导出时未配对称密钥）"));
        } else {
            findings.add(hmacFinding("signature.hmac", str(sig, "hmac"), canonical, keys, "对称分支"));
        }

        Map<String, Object> sm2 = asMap(sig.get("sm2"));
        if (sm2 == null) {
            findings.add(new Finding("signature.sm2", Status.NOT_CHECKED, "无 signature.sm2（本包仅对称可验）"));
        } else {
            findings.add(Sm2Verifier.verify(canonical, trustedSm2PublicKey, sm2));
        }
        return findings;
    }

    private static Finding hmacFinding(
            String name, String expected, String canonical, List<String> keys, String form) {
        if (keys.isEmpty()) {
            return new Finding(name, Status.NOT_CHECKED, form + "：未提供 HMAC 密钥，未验签");
        }
        boolean matched = keys.stream().anyMatch(k -> AuditChain.hmacHex(k, canonical).equals(expected));
        return matched
                ? new Finding(name, Status.PASS, form + "：HMAC-SHA256 验签通过")
                : new Finding(name, Status.FAIL, form + "：签名不匹配（导出后被改动或密钥不符）");
    }

    // ─────────────────────────── helpers / 工具 ───────────────────────────

    private static void copyInto(Map<String, Object> out, String outKey, Map<String, Object> source, String key) {
        if (source != null && source.containsKey(key)) {
            out.put(outKey, source.get(key));
        }
    }

    private static boolean isTruthy(Object value) {
        if (value == null || Boolean.FALSE.equals(value)) {
            return false;
        }
        if (value instanceof String s) {
            return !s.isEmpty();
        }
        if (value instanceof Number n) {
            return n.doubleValue() != 0;
        }
        return true;
    }

    private static String suffixOf(String format) {
        return format == null || !format.startsWith(FORMAT_PREFIX)
                ? null
                : "/" + format.substring(FORMAT_PREFIX.length());
    }

    private static int seqOf(Map<String, Object> row) {
        if (row == null || !(row.get("seq") instanceof Number n)) {
            return 0;
        }
        return n.intValue();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> asList(Object value) {
        return value instanceof List<?> list ? (List<Object>) list : null;
    }

    private static String str(Map<String, Object> map, String key) {
        Object value = map == null ? null : map.get(key);
        return value instanceof String s ? s : null;
    }

    /**
     * Reads a value the contract types as {@code ["number","string"]}. {@link #str} answers
     * {@code null} for a number, so building the expected id from a numeric {@code resultId} gave
     * {@code "crm_task:null"} and every root the contract allows was reported as a mismatch.
     * Integral values drop a trailing {@code .0}: {@code 42} and {@code 42.0} both read {@code 42}.
     *
     * <p>读取契约里定为 {@code ["number","string"]} 的值。{@link #str} 对数字返回 {@code null}，
     * 于是用数字 {@code resultId} 拼期望 id 会得到 {@code "crm_task:null"}，凡契约允许的根都被判不一致。
     * 整数值去掉多余的 {@code .0}：{@code 42} 与 {@code 42.0} 都读作 {@code 42}。
     */
    private static String scalar(Map<String, Object> map, String key) {
        Object value = map == null ? null : map.get(key);
        if (value instanceof String s) {
            return s;
        }
        if (value instanceof Number n) {
            return new BigDecimal(n.toString()).stripTrailingZeros().toPlainString();
        }
        return null;
    }

    private static String sha256Hex(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return AuditChain.toHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
