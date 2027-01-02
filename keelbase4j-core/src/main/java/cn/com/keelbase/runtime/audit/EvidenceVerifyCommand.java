// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.audit;

import cn.com.keelbase.protocol.CanonicalJson;
import cn.com.keelbase.protocol.EvidenceVerifier;
import cn.com.keelbase.protocol.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Offline verification of a published audit evidence package or evidence root, activated by
 * {@code -Dkeelbase.evidence.verify=<path>}. It answers one question — "does this document hold up
 * on its own?" — and nothing else: it does not produce a package, does not sign, does not read the
 * database, and adds no route.
 *
 * <p>Three outcomes, never two. {@code valid} means no assertion failed; it does not mean everything
 * was checked. A run with no HMAC keys and no trusted SM2 public key checks structure only, and says
 * so by printing {@code fullyChecked:false} and listing the assertions it left alone. A caller that
 * reports "the evidence verified" must read those two fields, not just {@code ok}. The body also
 * carries {@code structureOnly}: the sections that were established by shape alone — present, entries
 * carrying the contract's required keys — about which nothing further is claimed. Pass
 * {@code -Dkeelbase.evidence.require-signature=true} to make an unchecked signature an error instead
 * of a note.
 *
 * <p>Exit codes follow the anchor command: {@code 0} nothing failed, {@code 1} at least one assertion
 * failed (or the file is not JSON), {@code 2} usage or environment (no path, an unreadable file, or
 * {@code require-signature} with something left unchecked). They become process exit codes only when
 * {@code keelbase.evidence.exit=true}.
 *
 * <p>离线校验一份已发布的审计证据包或证据根，由 {@code -Dkeelbase.evidence.verify=<path>} 激活。它只
 * 回答一个问题 —— 「这份文档自己站得住吗？」—— 不产出证据包、不签名、不读库、不加路由。
 *
 * <p>三态结论，绝不两态。{@code valid} 只表示没有断言失败，**不**表示全都查过。既没给 HMAC 密钥、
 * 也没给信任的 SM2 公钥时，只做结构校验，并靠 {@code fullyChecked:false} 与未被检查的断言清单把这件事
 * 说出来。输出另带 {@code structureOnly}：本次只落实了形状的段（段在、条目带齐契约必填键），对它们不再
 * 多说什么。对外声称「证据已验证」的调用方必须读这些字段，而不是只看 {@code ok}。加
 * {@code -Dkeelbase.evidence.require-signature=true} 可把「签名未验」从提示升为错误。
 *
 * <p>退出码沿用锚那个命令：{@code 0} 无断言失败、{@code 1} 至少一条断言失败（或文件不是 JSON）、
 * {@code 2} 用法或环境问题（没给路径、文件读不出、要求验签却仍有未检查项）。只有设了
 * {@code keelbase.evidence.exit=true} 时它们才变成进程退出码。
 */
@Component
@ConditionalOnProperty(prefix = "keelbase.evidence", name = "verify")
public class EvidenceVerifyCommand implements ApplicationRunner {

    static final String VERIFY = "keelbase.evidence.verify";
    static final String KEYS = "keelbase.evidence.keys";
    static final String SM2_KEY = "keelbase.evidence.sm2-public-key";
    static final String REQUIRE_SIGNATURE = "keelbase.evidence.require-signature";
    static final String EXIT = "keelbase.evidence.exit";

    private final String path;
    private final List<String> keys;
    private final String trustedKey;
    private final boolean requireSignature;
    private final boolean exit;

    public EvidenceVerifyCommand(
            @Value("${" + VERIFY + ":}") String path,
            @Value("${" + KEYS + ":}") String keys,
            @Value("${" + SM2_KEY + ":}") String trustedKey,
            @Value("${" + REQUIRE_SIGNATURE + ":false}") boolean requireSignature,
            @Value("${" + EXIT + ":false}") boolean exit) {
        this.path = path;
        this.keys = splitKeys(keys);
        this.trustedKey = trustedKey;
        this.requireSignature = requireSignature;
        this.exit = exit;
    }

    @Override
    public void run(ApplicationArguments args) {
        Verdict verdict = verify();
        System.out.println(CanonicalJson.json(verdict.body()));
        if ("usage".equals(verdict.body().get("verdict"))) {
            System.err.println(usage());
        }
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
            reasons.add("no `-D" + VERIFY + "=<path>`; there is nothing to check");
            return verdict(2, "usage", null, reasons);
        }

        Object parsed;
        try {
            parsed = Json.parse(Files.readString(Path.of(path), StandardCharsets.UTF_8));
        } catch (IOException unreadable) {
            reasons.add("cannot read `" + path + "`: " + unreadable.getMessage());
            return verdict(2, "not-checked", null, reasons);
        } catch (RuntimeException malformed) {
            reasons.add("the file is not JSON: " + malformed.getMessage());
            return verdict(1, "invalid", null, reasons);
        }

        EvidenceVerifier.Report report;
        try {
            report = EvidenceVerifier.verify(parsed, keys, blankToNull(trustedKey));
        } catch (RuntimeException malformed) {
            reasons.add("the document could not be read as an evidence package or an evidence root: "
                    + malformed.getMessage());
            return verdict(1, "invalid", null, reasons);
        }

        for (EvidenceVerifier.Finding failure : report.failures()) {
            reasons.add(failure.toString());
        }
        if (!report.valid()) {
            return verdict(1, "invalid", report, reasons);
        }
        if (!report.fullyChecked() && requireSignature) {
            reasons.add("`-D" + REQUIRE_SIGNATURE + "=true`, but these assertions were left unchecked: "
                    + names(report.unchecked()));
            return verdict(2, "not-checked", report, reasons);
        }
        return verdict(0, "valid", report, reasons);
    }

    private Verdict verdict(int code, String verdict, EvidenceVerifier.Report report, List<String> reasons) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("verdict", verdict);
        body.put("ok", "valid".equals(verdict));
        body.put("file", path);
        body.put("fullyChecked", report != null && report.fullyChecked());
        if (report != null) {
            body.put("format", report.format());
            if (report.brokenSeq() != null) {
                body.put("brokenSeq", report.brokenSeq());
            }
            List<Map<String, Object>> findings = new ArrayList<>();
            for (EvidenceVerifier.Finding finding : report.findings()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("name", finding.name());
                row.put("status", finding.status().name());
                row.put("detail", finding.detail());
                findings.add(row);
            }
            body.put("findings", findings);
            body.put("unchecked", names(report.unchecked()));
            body.put("structureOnly", names(report.structureOnly()));
        } else {
            body.put("unchecked", List.of());
            body.put("structureOnly", List.of());
        }
        body.put("reasons", List.copyOf(reasons));
        return new Verdict(code, body);
    }

    private static List<String> names(List<EvidenceVerifier.Finding> findings) {
        List<String> names = new ArrayList<>();
        for (EvidenceVerifier.Finding finding : findings) {
            names.add(finding.name());
        }
        return names;
    }

    private static List<String> splitKeys(String keys) {
        if (keys == null || keys.isBlank()) {
            return List.of();
        }
        List<String> split = new ArrayList<>();
        for (String key : keys.split(",")) {
            if (!key.isBlank()) {
                split.add(key.trim());
            }
        }
        return List.copyOf(split);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static String usage() {
        return "usage: -D" + VERIFY + "=<path to an evidence package or evidence root>"
                + " [-D" + KEYS + "=<k1[,k2...]>]"
                + " [-D" + SM2_KEY + "=<hex>]"
                + " [-D" + REQUIRE_SIGNATURE + "=true]"
                + " [-D" + EXIT + "=true]";
    }
}
