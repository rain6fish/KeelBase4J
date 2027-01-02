// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The command's three answers, and the difference between them.
 *
 * <p>A verifier is easy to get wrong in the direction of being encouraging: "no assertion failed"
 * slides into "the evidence verified", and a structure-only run starts reading as a signed one. These
 * tests hold the command to the three-state rule — a pass, a failure, and an environment problem are
 * three different exit codes — and to printing {@code fullyChecked} and {@code unchecked} on every
 * run, so a caller that only reads {@code ok} is missing something the output says plainly.
 *
 * <p>命令的三种答复，以及三者之间的差别。
 *
 * <p>验证器最容易错在「太鼓励人」的方向上：「没有断言失败」滑成「证据已验证」，只做结构校验的一次运行被
 * 读成验过签的一次。以下测试把它按在三态规则上 —— 通过、失败、环境问题三个不同退出码 —— 并要求每次
 * 运行都打印 {@code fullyChecked} 与 {@code unchecked}，好让只看 {@code ok} 的调用方漏掉的东西，输出里
 * 其实写得很清楚。
 */
class EvidenceVerifyCommandTest {

    private static final String HASH = "a".repeat(64);

    @TempDir
    Path dir;

    @Test
    void structureOnlyRunPassesButSaysWhatItDidNotCheck() throws IOException {
        Path file = write("package.json", packageJson("[{\"auditRowId\":7,\"triggerUserId\":\"42\","
                + "\"approverUserId\":null,\"executorKind\":\"agent\"}]"));

        EvidenceVerifyCommand.Verdict verdict = command(file, List.of(), null, false);

        assertEquals(0, verdict.code(), "structure-only is a legitimate pass, not an environment problem");
        assertEquals("valid", verdict.body().get("verdict"));
        assertEquals(false, verdict.body().get("fullyChecked"),
                "a run with no keys and no SM2 public key did not check the signature");
        assertFalse(((List<?>) verdict.body().get("unchecked")).isEmpty(),
                "an unchecked assertion must be named, not left to be inferred");
    }

    @Test
    void aRowRoleThatDoesNotMatchTheChainFails() throws IOException {
        Path file = write("package.json", packageJson("[]"));

        EvidenceVerifyCommand.Verdict verdict = command(file, List.of(), null, false);

        assertEquals(1, verdict.code(), "a package whose rowRoles do not line up with chain is a failure");
        assertEquals(false, verdict.body().get("ok"));
        assertTrue(verdict.body().get("reasons").toString().contains("rowRoles.count"),
                "the reason must name the assertion that failed: " + verdict.body().get("reasons"));
    }

    @Test
    void requiringASignatureTurnsAnUncheckedOneIntoAnEnvironmentProblem() throws IOException {
        Path file = write("package.json", packageJson("[{\"auditRowId\":7,\"triggerUserId\":\"42\","
                + "\"approverUserId\":null,\"executorKind\":\"agent\"}]"));

        EvidenceVerifyCommand.Verdict verdict = command(file, List.of(), null, true);

        assertEquals(2, verdict.code(),
                "`require-signature` was asked for and could not be honoured — that is exit 2, not a pass");
    }

    @Test
    void anUnreadableFileIsAnEnvironmentProblemNotAVerdict() {
        EvidenceVerifyCommand.Verdict verdict =
                command(dir.resolve("absent.json"), List.of(), null, false);

        assertEquals(2, verdict.code(), "a file that is not there says nothing about the evidence");
    }

    @Test
    void noPathIsAUsageError() {
        EvidenceVerifyCommand.Verdict verdict = command(null, List.of(), null, false);

        assertEquals(2, verdict.code());
        assertEquals("usage", verdict.body().get("verdict"));
    }

    @Test
    void theOutputNamesTheSectionsEstablishedByShapeAlone() throws IOException {
        Path file = write("package.json", packageJson("[{\"auditRowId\":7,\"triggerUserId\":\"42\","
                + "\"approverUserId\":null,\"executorKind\":\"agent\"}]"));

        EvidenceVerifyCommand.Verdict verdict = command(file, List.of(), null, false);

        assertTrue(verdict.body().containsKey("structureOnly"),
                "每次运行都要说出哪些段只是形状过关 / every run must say which sections were established by shape alone");
        assertEquals(
                List.of("releaseReadings"),
                verdict.body().get("structureOnly"),
                "releaseReadings 在且形状对，这次运行能说的到此为止 / present and well-shaped is all this run established");
    }

    private EvidenceVerifyCommand.Verdict command(Path file, List<String> keys, String sm2, boolean require) {
        EvidenceVerifyCommand command = new EvidenceVerifyCommand(
                file == null ? "" : file.toString(),
                String.join(",", keys),
                sm2,
                require,
                false);
        return command.verify();
    }

    private Path write(String name, String json) throws IOException {
        Path file = dir.resolve(name);
        Files.writeString(file, json, StandardCharsets.UTF_8);
        return file;
    }

    private static String packageJson(String rowRoles) {
        return "{\"format\":\"keelbase-audit-evidence/9\","
                + "\"report\":{\"summary\":{\"executed\":1},\"hashChain\":{\"valid\":true},"
                + "\"effectDiffs\":[]},"
                + "\"chain\":[{\"seq\":1,\"id\":7,\"prevHash\":null,\"hash\":\"" + HASH + "\","
                + "\"payload\":{\"action\":\"tool_call\"}}],"
                + "\"releaseReadings\":[],"
                + "\"rowRoles\":" + rowRoles + ","
                + "\"signature\":null,"
                + "\"exportedAt\":\"2027-01-01T00:00:00.000Z\"}";
    }
}
