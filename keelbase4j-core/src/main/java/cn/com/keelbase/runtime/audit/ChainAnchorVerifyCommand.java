// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.audit;

import cn.com.keelbase.protocol.CanonicalJson;
import cn.com.keelbase.protocol.EvidenceVerifier;
import cn.com.keelbase.protocol.Json;
import cn.com.keelbase.protocol.Sm2Verifier;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Offline verification of a published {@code audit-chain-anchor} record, activated by
 * {@code -Dkeelbase.anchor.verify=<path>}. It answers the third party's question — "was this record
 * signed, and does its digest reproduce?" — and nothing else: it does not sign, does not publish,
 * does not read the database, and adds no route. Comparison against the live chain stays with
 * {@code -Dkeelbase.anchor.command=compare}.
 *
 * <p>The trust anchor is the verifier's own key ({@code -Dkeelbase.anchor.public-key=<hex>}), never
 * the one embedded in the record: the embedded key sits outside the signature and can be swapped with
 * it, so using it would verify only that a record agrees with itself. Without a trusted key, without
 * {@code openssl}, or without an {@code sm2} block the verdict is {@code not-checked} — never a pass.
 *
 * <p>Exit codes follow the reference CLI: {@code 0} valid, {@code 1} a negative verdict (a digest that
 * does not reproduce, a signature that does not verify, a malformed record), {@code 2} usage or
 * environment (no trusted key, no {@code openssl}, an unreadable file). They become process exit
 * codes only when {@code keelbase.anchor.exit=true}.
 *
 * <p>离线校验一条已发布的 {@code audit-chain-anchor} 记录，由 {@code -Dkeelbase.anchor.verify=<path>}
 * 激活。它只回答第三方的那一问 —— 「这份记录被签过吗、它的摘要能复现吗？」—— 不签名、不发布、不读库、
 * 不加路由。与实时链的对照仍归 {@code -Dkeelbase.anchor.command=compare}。
 *
 * <p>信任锚是验证方自持的公钥（{@code -Dkeelbase.anchor.public-key=<hex>}），绝不是记录内嵌的那把：
 * 内嵌公钥在签名覆盖之外、可与签名一起被换，拿它验只会证明「记录与自己相符」。没有信任公钥、没有
 * {@code openssl}、或没有 {@code sm2} 段时，结论是 {@code not-checked} —— 绝不判通过。
 *
 * <p>退出码沿用参照 CLI：{@code 0} 有效、{@code 1} 否定结论（摘要复现不出、验签不过、记录畸形）、
 * {@code 2} 用法或环境问题（无信任公钥、无 {@code openssl}、文件读不出）。只有设了
 * {@code keelbase.anchor.exit=true} 时它们才变成进程退出码。
 */
@Component
@ConditionalOnProperty(prefix = "keelbase.anchor", name = "verify")
public class ChainAnchorVerifyCommand implements ApplicationRunner {

    static final String VERIFY = "keelbase.anchor.verify";
    static final String PUBLIC_KEY = "keelbase.anchor.public-key";
    static final String EXIT = "keelbase.anchor.exit";

    private static final Pattern KEY = Pattern.compile("^(04[0-9a-fA-F]{128}|0[23][0-9a-fA-F]{64})$");
    private static final Pattern DIGEST = Pattern.compile("^[0-9a-f]{64}$");
    private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    private final String path;
    private final String trustedKey;
    private final boolean exit;

    public ChainAnchorVerifyCommand(
            @Value("${" + VERIFY + ":}") String path,
            @Value("${" + PUBLIC_KEY + ":}") String trustedKey,
            @Value("${" + EXIT + ":false}") boolean exit) {
        this.path = path;
        this.trustedKey = trustedKey;
        this.exit = exit;
    }

    @Override
    public void run(ApplicationArguments args) {
        Verdict verdict = verify();
        System.out.println(CanonicalJson.json(verdict.body()));
        if ("usage".equals(verdict.body().get("verdict"))) {
            System.err.println(usage());
        }
        note("this command checks the record on its own: the digest reproduces and the SM2 signature "
                + "verifies under the key you supplied. It does not compare the chain, and it does not "
                + "say the anchor is current — `-D" + ChainAnchorCommand.COMMAND + "=compare` does that.");
        note("本命令只校验记录的自身属性：摘要能复现、SM2 签名在你给的公钥下验得过。它不做链尾对照，也不说锚"
                + "是否还是当前状态 —— 那是 `-D" + ChainAnchorCommand.COMMAND + "=compare` 的事。");
        if (exit) {
            System.exit(verdict.code());
        }
    }

    /** One run's outcome; separated from printing so a test can assert without capturing streams. */
    record Verdict(int code, Map<String, Object> body) {
    }

    Verdict verify() {
        List<String> reasons = new ArrayList<>();
        if (path == null || path.isBlank()) {
            return verdict(2, "usage", null, null, reasons);
        }
        Object parsed;
        try {
            parsed = Json.parse(Files.readString(Path.of(path), StandardCharsets.UTF_8));
        } catch (IOException unreadable) {
            reasons.add("cannot read `" + path + "`: " + unreadable.getMessage());
            return verdict(2, "not-checked", null, null, reasons);
        } catch (RuntimeException malformed) {
            reasons.add("the file is not JSON: " + malformed.getMessage());
            return verdict(1, "invalid", null, null, reasons);
        }
        if (!(parsed instanceof Map<?, ?> rawRecord)) {
            reasons.add("the record must be a JSON object");
            return verdict(1, "invalid", null, null, reasons);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> record = (Map<String, Object>) rawRecord;

        Instant observedAt = observedAtOf(record, reasons);
        String date = text(record, "date");
        if (date == null || !DATE.matcher(date).matches()) {
            reasons.add("`date` must be YYYY-MM-DD");
        } else if (observedAt != null && !date.equals(observedAt.atZone(ZoneOffset.UTC).toLocalDate().toString())) {
            reasons.add("`date` must be the UTC date of `observedAt`");
        }
        if (!"daily".equals(text(record, "period"))) {
            reasons.add("`period` must be `daily` — the only value the contract defines");
        }
        String publishedAt = text(record, "publishedAt");
        try {
            Instant.parse(publishedAt);
        } catch (DateTimeParseException | NullPointerException malformed) {
            reasons.add("`publishedAt` must be an RFC3339 instant");
        }
        ChainAnchorService.Tails tails = null;
        try {
            tails = ChainAnchorCommand.tailsOf(record);
        } catch (IllegalArgumentException damaged) {
            reasons.add(damaged.getMessage());
        }
        String recorded = text(record, "rootDigest");
        if (recorded == null || !DIGEST.matcher(recorded).matches()) {
            reasons.add("`rootDigest` must be 64 lowercase hex characters");
        }
        if (!reasons.isEmpty() || tails == null || recorded == null || observedAt == null) {
            return verdict(1, "invalid", null, null, reasons);
        }

        String recomputed = (String) ChainAnchorService.payloadOf(tails, observedAt).get("rootDigest");
        Map<String, Object> digest = new LinkedHashMap<>();
        digest.put("matches", recomputed.equals(recorded));
        digest.put("recorded", recorded);
        digest.put("recomputed", recomputed);
        if (!recomputed.equals(recorded)) {
            reasons.add("`rootDigest` does not reproduce from the record's own payload; the record was "
                    + "changed after it was signed");
            return verdict(1, "invalid", digest, null, reasons);
        }

        Object sm2Node = record.get("sm2");
        if (!(sm2Node instanceof Map<?, ?> rawSm2)) {
            reasons.add("no `sm2` block — the schema requires one, so there is nothing to verify");
            return verdict(2, "not-checked", digest, null, reasons);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> sm2 = (Map<String, Object>) rawSm2;
        if (trustedKey == null || trustedKey.isBlank()) {
            reasons.add("no trusted public key (`-D" + PUBLIC_KEY + "=<hex>`); the record's own key is "
                    + "outside the signature and is not trust");
            return verdict(2, "not-checked", digest, null, reasons);
        }
        if (!KEY.matcher(trustedKey).matches()) {
            reasons.add("the trusted public key must be `04||x||y` or `02/03||x` hex");
            return verdict(2, "usage", digest, null, reasons);
        }

        EvidenceVerifier.Finding finding = Sm2Verifier.verifyDetached(recorded, trustedKey, sm2);
        Map<String, Object> sm2Facts = new LinkedHashMap<>();
        sm2Facts.put("status", finding.status().name());
        sm2Facts.put("detail", finding.detail());
        return switch (finding.status()) {
            case PASS -> verdict(0, "valid", digest, sm2Facts, reasons);
            case FAIL -> {
                reasons.add(finding.detail());
                yield verdict(1, "invalid", digest, sm2Facts, reasons);
            }
            case NOT_CHECKED -> {
                reasons.add(finding.detail());
                yield verdict(2, "not-checked", digest, sm2Facts, reasons);
            }
        };
    }

    private static Instant observedAtOf(Map<String, Object> record, List<String> reasons) {
        String observedAt = text(record, "observedAt");
        if (observedAt == null) {
            reasons.add("`observedAt` is missing");
            return null;
        }
        try {
            return Instant.parse(observedAt);
        } catch (DateTimeParseException malformed) {
            reasons.add("`observedAt` must be an RFC3339 instant");
            return null;
        }
    }

    private static String text(Map<String, Object> record, String key) {
        return record.get(key) instanceof String value ? value : null;
    }

    private Verdict verdict(int code, String verdict, Map<String, Object> digest,
                            Map<String, Object> sm2, List<String> reasons) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("verdict", verdict);
        body.put("ok", "valid".equals(verdict));
        body.put("record", path);
        if (digest != null) {
            body.put("digest", digest);
        }
        if (sm2 != null) {
            body.put("sm2", sm2);
        }
        body.put("reasons", List.copyOf(reasons));
        return new Verdict(code, body);
    }

    private static String usage() {
        return "usage: -D" + VERIFY + "=<path to a published anchor record>"
                + " [-D" + PUBLIC_KEY + "=<hex>] [-D" + EXIT + "=true]";
    }

    private static void note(String line) {
        System.err.println(line);
    }
}
