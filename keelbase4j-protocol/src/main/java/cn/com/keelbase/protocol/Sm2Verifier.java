// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.protocol;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * SM2-with-SM3 verification of an evidence signature, delegated to the host {@code openssl}.
 *
 * <p>The runtime must stay JDK-only (hard rule 5), and the reference implementation also avoids a
 * third-party crypto library: it shells out to {@code openssl dgst -sm3 -verify}. This class does the
 * same and keeps the same honesty rule — when {@code openssl} is absent the outcome is
 * {@link EvidenceVerifier.Status#NOT_CHECKED}, never a pass. A run that outlives
 * {@link #DEFAULT_TIMEOUT} is destroyed and reported the same way. The signature covers
 * {@code canonical}, which never includes the signature section itself, so the in-package
 * {@code publicKey} is only compared for consistency; the decisive key is the one the verifier holds.
 *
 * <p>Since 2026-12-30 it also serves the audit-chain anchor's detached record: the signed message is
 * the record's {@code rootDigest} string (the 64 ASCII hex characters, not the 32 digest bytes), and
 * {@link #verifyDetached} is the entry point for a consumer that is handed the record and its own
 * trusted key. The same honesty rules apply.
 *
 * <p>SM2-with-SM3 验签委托宿主 {@code openssl}（协议模块零第三方依赖，参照实现也如此）。缺
 * {@code openssl} 时结论是「未核」，绝不判通过。运行超过 {@link #DEFAULT_TIMEOUT} 则销毁子进程，
 * 同样判「未核」。验签对象是 {@code canonical}（不含签名段自身），
 * 故包内 {@code publicKey} 只用于一致性比对，决定性的是验证方自持的公钥。
 *
 * <p>自 2026-12-30 起，它也为审计链尾锚的 detached 记录服务：被签的消息是记录的 `rootDigest`
 * 字符串（64 个 ASCII 十六进制字符，不是 32 字节摘要），`verifyDetached` 是消费方拿着记录与自持
 * 公钥时的入口。同一条诚实规则适用。
 */
public final class Sm2Verifier {

    /** Upper bound on one {@code openssl} run; a verifier that hangs must not hang its caller.
     * A run past it is destroyed and reported {@link EvidenceVerifier.Status#NOT_CHECKED} — a timeout
     * is neither a pass nor a signature failure.
     *
     * <p>单次 {@code openssl} 运行的上界；验签进程卡住不许把调用方一起卡住。超时即销毁子进程并报
     * 「未核」——超时既不是通过，也不是签名错误。
     */
    static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(10);

    /** id-ecPublicKey + SM2 OID, BIT STRING carrying an uncompressed point (65 bytes). */
    private static final String SPKI_UNCOMPRESSED_PREFIX = "3059301306072a8648ce3d020106082a811ccf5501822d034200";
    /** Same SPKI with a compressed point (33 bytes). */
    private static final String SPKI_COMPRESSED_PREFIX = "3059301306072a8648ce3d020106082a811ccf5501822d032200";

    private static final Pattern UNCOMPRESSED = Pattern.compile("^04[0-9a-fA-F]{128}$");
    private static final Pattern COMPRESSED = Pattern.compile("^0[23][0-9a-fA-F]{64}$");
    private static final Pattern HEX = Pattern.compile("^[0-9a-fA-F]+$");

    private Sm2Verifier() {
    }

    /**
     * Verify an SM2-with-SM3 signature over an arbitrary detached message with the caller's own
     * trusted key — the audit-chain anchor's entry point. The message is fed as-is (UTF-8 bytes); for
     * an anchor that is the {@code rootDigest} string, not its 32 digest bytes. The record's embedded
     * {@code publicKey} is compared for consistency only; the decisive key is {@code trustedPublicKey}.
     *
     * <p>校验一个任意 detached 消息上的 SM2-with-SM3 签名，公钥由调用方自持 —— 审计链尾锚的入口。
     * 消息原样按 UTF-8 字节送入；对锚而言那是 `rootDigest` 字符串，不是它的 32 字节摘要。记录内嵌的
     * `publicKey` 只作一致性比对，决定性的是 `trustedPublicKey`。
     */
    public static EvidenceVerifier.Finding verifyDetached(
            String message, String trustedPublicKey, Map<String, Object> sm2) {
        return verify(message, trustedPublicKey, sm2, DEFAULT_TIMEOUT, List.of("openssl"));
    }

    static EvidenceVerifier.Finding verify(String canonical, String trustedPublicKey, Map<String, Object> sm2) {
        return verify(canonical, trustedPublicKey, sm2, DEFAULT_TIMEOUT, List.of("openssl"));
    }

    /** Same verification with an explicit wait bound and verifier command — the timeout is a parameter
     * so a caller (or a test) can shorten it without touching the default.
     *
     * <p>同一套验签，但等待上界与验签命令可传参——超时是可覆盖的参数，调用方（或测试）不必改默认值。
     */
    static EvidenceVerifier.Finding verify(String canonical, String trustedPublicKey, Map<String, Object> sm2,
            Duration timeout, List<String> opensslCommand) {
        List<String> issues = structureIssues(sm2);
        if (!issues.isEmpty()) {
            return new EvidenceVerifier.Finding("signature.sm2", EvidenceVerifier.Status.FAIL,
                    "结构不合规：" + String.join("；", issues));
        }
        String userId = String.valueOf(sm2.get("userId"));
        String encoding = sm2.get("encoding") == null ? "raw" : String.valueOf(sm2.get("encoding"));
        String embeddedKey = String.valueOf(sm2.get("publicKey"));

        if (trustedPublicKey == null || trustedPublicKey.isBlank()) {
            return new EvidenceVerifier.Finding("signature.sm2", EvidenceVerifier.Status.NOT_CHECKED,
                    "仅结构校验、未验签（验证方未持公钥）· userId=" + userId);
        }
        if (!normalized(embeddedKey).equals(normalized(trustedPublicKey))) {
            return new EvidenceVerifier.Finding("signature.sm2", EvidenceVerifier.Status.FAIL,
                    "包内公钥与验证方公钥不一致（canonical 不覆盖该字段，可能被替换）");
        }

        Path dir = null;
        Process process = null;
        try {
            dir = Files.createTempDirectory("kb-evidence-sm2");
            Path pub = dir.resolve("pub.der");
            Path sig = dir.resolve("sig.der");
            Path message = dir.resolve("canonical.bin");
            Files.write(pub, hexToBytes(spkiHex(trustedPublicKey)));
            Files.write(sig, hexToBytes(signatureDerHex(String.valueOf(sm2.get("value")), encoding)));
            Files.write(message, canonical.getBytes(StandardCharsets.UTF_8));

            List<String> command = new ArrayList<>(opensslCommand);
            command.addAll(List.of(
                    "dgst", "-sm3", "-verify", pub.toString(), "-keyform", "DER",
                    "-signature", sig.toString(), "-sigopt", "distid:" + userId));
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectInput(message.toFile());
            pb.redirectErrorStream(true);
            process = pb.start();
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                destroy(process);
                return new EvidenceVerifier.Finding("signature.sm2", EvidenceVerifier.Status.NOT_CHECKED,
                        "openssl 超过 " + timeout.toMillis() + " ms 未返回（超时），已终止子进程；SM2 验签未核，"
                                + "既非通过也不算签名错误 · userId=" + userId);
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int exit = process.exitValue();
            return exit == 0
                    ? new EvidenceVerifier.Finding("signature.sm2", EvidenceVerifier.Status.PASS,
                            "SM2-with-SM3 验签通过 · userId=" + userId)
                    : new EvidenceVerifier.Finding("signature.sm2", EvidenceVerifier.Status.FAIL,
                            "验签不通过（内容被改 / 公钥或 userId 不符）：" + output.strip());
        } catch (IOException e) {
            return new EvidenceVerifier.Finding("signature.sm2", EvidenceVerifier.Status.NOT_CHECKED,
                    "宿主无 openssl，SM2 验签无法进行（不判通过）：" + e.getMessage());
        } catch (InterruptedException e) {
            destroy(process);
            Thread.currentThread().interrupt();
            return new EvidenceVerifier.Finding("signature.sm2", EvidenceVerifier.Status.NOT_CHECKED,
                    "SM2 验签被中断");
        } finally {
            deleteQuietly(dir);
        }
    }

    private static void destroy(Process process) {
        if (process == null) {
            return;
        }
        process.destroyForcibly();
        try {
            process.waitFor(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static List<String> structureIssues(Map<String, Object> sm2) {
        List<String> issues = new ArrayList<>();
        if (!"SM2-with-SM3".equals(sm2.get("alg"))) {
            issues.add("alg 须为 SM2-with-SM3");
        }
        String encoding = sm2.get("encoding") == null ? "raw" : String.valueOf(sm2.get("encoding"));
        if (!encoding.equals("raw") && !encoding.equals("der")) {
            issues.add("encoding 须为 raw 或 der");
        }
        if (!(sm2.get("userId") instanceof String)) {
            issues.add("userId 缺失");
        }
        String key = sm2.get("publicKey") instanceof String s ? s : null;
        if (key == null || !(UNCOMPRESSED.matcher(key).matches() || COMPRESSED.matcher(key).matches())) {
            issues.add("publicKey 须为 04||x||y 或 02/03||x");
        }
        String value = sm2.get("value") instanceof String s ? s : null;
        if (value == null || !HEX.matcher(value).matches()) {
            issues.add("value 须为 hex");
        }
        return issues;
    }

    private static String spkiHex(String publicKeyHex) {
        String key = normalized(publicKeyHex);
        if (UNCOMPRESSED.matcher(key).matches()) {
            return SPKI_UNCOMPRESSED_PREFIX + key;
        }
        if (COMPRESSED.matcher(key).matches()) {
            return SPKI_COMPRESSED_PREFIX + key;
        }
        throw new IllegalArgumentException("不是 SM2 公钥点：" + publicKeyHex);
    }

    /** Raw {@code r||s} (128 hex) becomes an ASN.1 {@code SEQUENCE{INTEGER r, INTEGER s}}. */
    private static String signatureDerHex(String value, String encoding) {
        if ("der".equals(encoding)) {
            return value;
        }
        String raw = normalized(value);
        if (raw.length() != 128) {
            throw new IllegalArgumentException("raw 签名须为 128 hex（r||s 各 32 字节）");
        }
        byte[] r = integer(hexToBytes(raw.substring(0, 64)));
        byte[] s = integer(hexToBytes(raw.substring(64)));
        byte[] content = concat(r, s);
        return toHex(concat(new byte[] {0x30}, concat(length(content.length), content)));
    }

    private static byte[] integer(byte[] magnitude) {
        int start = 0;
        while (start < magnitude.length - 1 && magnitude[start] == 0) {
            start++;
        }
        byte[] trimmed = java.util.Arrays.copyOfRange(magnitude, start, magnitude.length);
        byte[] value = trimmed[0] < 0 ? concat(new byte[] {0}, trimmed) : trimmed;
        return concat(new byte[] {0x02}, concat(length(value.length), value));
    }

    private static byte[] length(int length) {
        if (length < 0x80) {
            return new byte[] {(byte) length};
        }
        byte[] raw = BigInteger.valueOf(length).toByteArray();
        byte[] out = new byte[raw.length + 1];
        out[0] = (byte) (0x80 | raw.length);
        System.arraycopy(raw, 0, out, 1, raw.length);
        return out;
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static byte[] hexToBytes(String hex) {
        String h = normalized(hex);
        if (h.length() % 2 != 0) {
            h = "0" + h;
        }
        byte[] out = new byte[h.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static String normalized(String hex) {
        return hex.strip().toLowerCase();
    }

    private static void deleteQuietly(Path dir) {
        if (dir == null) {
            return;
        }
        try (var stream = Files.walk(dir)) {
            stream.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // best effort: temp files only
                }
            });
        } catch (IOException ignored) {
            // best effort
        }
    }
}
