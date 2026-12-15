// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.h2.tools.Server;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Two real JVMs spell one logical call differently; the database must hold one claim and one effect.
 *
 * <p>This is the live half of W17's R2: the deterministic {@code IdempotencyKeyInsertionOrderTest}
 * covers the derivation in one process, and this drill crosses the process boundary that the defect
 * needed — two child JVMs boot the production runtime against one shared database, one inserts the
 * arguments forward and the other reverse, and both execute the same governed call. The parent reads
 * the key each JVM printed, asserts they are equal, and then asserts the durable ledger: one
 * {@code write_claims} row, one {@code side_effects} row, one business row, and a settled claim
 * pointing at the effect. The second call must reuse the first effect and write nothing.
 *
 * <p>H2 is used over TCP by default so the run needs no Docker. Setting {@code KEELBASE_PG_URL}
 * points the same drill at PostgreSQL; the assertions are identical.
 *
 * <p>两个真实 JVM 把同一次逻辑调用拼成不同顺序；数据库里必须只有一份写声明与一条副作用。
 *
 * <p>这是 W17 R2 的实跑那一半：确定性的 {@code IdempotencyKeyInsertionOrderTest} 在一个进程内覆盖
 * 推导，本演练跨过缺陷所需要的进程边界 —— 两个子 JVM 对同一个共享库引导生产运行时，一个按正序插入参数、
 * 一个按反序插入，两者执行同一次受治理调用。父测试读两个 JVM 各自打印的键，断言相等，再断言持久账本：
 * 一行 {@code write_claims}、一行 {@code side_effects}、一行业务数据，以及一份指向该副作用的已落定
 * 写声明。第二次调用必须复用第一条副作用、什么都不写。
 *
 * <p>默认用 TCP H2，故不需要 Docker。设 {@code KEELBASE_PG_URL} 可把同一演练指向 PostgreSQL；
 * 断言完全相同。
 */
@Timeout(420)
class TwoJvmIdempotencyTest {

    private static final String TOOL = TwoJvmIdempotencyConfig.TOOL;
    private static final String PG_URL = System.getenv("KEELBASE_PG_URL");
    private static final boolean PG = PG_URL != null && !PG_URL.isBlank();
    private static final Pattern KEY = Pattern.compile("^KEY order=.* key=([0-9a-f]{64})$");
    private static final Pattern CHAIN = Pattern.compile("^CHAIN valid=(true|false)$");

    @Test
    void twoJvmsSpellingOneCallDifferentlyLeaveOneClaimAndOneEffect() throws Exception {
        Server h2 = null;
        String dbUrl;
        if (PG) {
            dbUrl = PG_URL;
        } else {
            int port = freePort();
            h2 = Server.createTcpServer("-tcpPort", String.valueOf(port), "-tcpAllowOthers",
                    "-ifNotExists").start();
            dbUrl = "jdbc:h2:tcp://localhost:" + port
                    + "/mem:w52twojvm;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=60000";
        }
        String user = PG ? envOrDefault("KEELBASE_PG_USER", "keelbase") : "sa";
        String password = PG ? envOrDefault("KEELBASE_PG_PASSWORD", "keelbase") : "";
        long customerId = 952_000L + ThreadLocalRandom.current().nextInt(1_000_000);
        String note = "w52-twojvm-" + UUID.randomUUID();
        String firstConversation = "w52-first-" + UUID.randomUUID();
        String secondConversation = "w52-second-" + UUID.randomUUID();
        try {
            Child forward = run("forward", customerId, note, firstConversation, dbUrl, user, password);
            Child reverse = run("reverse", customerId, note, secondConversation, dbUrl, user, password);
            assertEquals(0, forward.exit(), "the first JVM must exit cleanly; log:\n" + forward.log());
            assertEquals(0, reverse.exit(), "the second JVM must exit cleanly; log:\n" + reverse.log());

            String firstKey = keyOf(forward.log());
            String secondKey = keyOf(reverse.log());
            assertEquals(firstKey, secondKey,
                    "two JVMs spelling one logical call differently must derive one key");
            assertTrue(chainValid(forward.log()), "the chain verifies after the first call:\n"
                    + forward.log());
            assertTrue(chainValid(reverse.log()), "the chain verifies after the reuse:\n"
                    + reverse.log());

            try (Connection connection = DriverManager.getConnection(dbUrl, user, password)) {
                assertEquals(1, count(connection,
                                "select count(*) from follow_ups where customer_id = " + customerId),
                        "the second JVM must reuse the effect, not write a second business row");
                assertEquals(1, count(connection, "select count(*) from side_effects"
                                + " where idempotency_key = '" + firstKey + "'"),
                        "one effect under the shared key");
                assertEquals(1, count(connection, "select count(*) from write_claims"
                                + " where idempotency_key = '" + firstKey + "'"),
                        "one write claim under the shared key");
                assertEquals("settled", string(connection, "select status from write_claims"
                                + " where idempotency_key = '" + firstKey + "'"),
                        "the claim is settled by the first call");
                Long effectId = longOrNull(connection, "select effect_id from write_claims"
                        + " where idempotency_key = '" + firstKey + "'");
                assertNotNull(effectId, "the settled claim points at the effect");
                assertEquals(1, count(connection, "select count(*) from side_effects where id = "
                                + effectId), "the pointed-at effect exists");
                assertEquals(2, count(connection, "select count(*) from ai_audit_logs"
                                + " where tool = '" + TOOL + "' and outcome = 'attempted'"
                                + " and conversation_id in ('" + firstConversation + "','"
                                + secondConversation + "')"),
                        "each execution records its own intent row");
                assertEquals(2, count(connection, "select count(*) from ai_audit_logs"
                                + " where tool = '" + TOOL + "' and outcome = 'executed'"
                                + " and conversation_id in ('" + firstConversation + "','"
                                + secondConversation + "')"),
                        "the first call executed and the second reused");
                System.out.println("TWO-JVM IDEMPOTENCY READING engine=" + (PG ? "postgresql" : "h2")
                        + " key=" + firstKey + " claim=1 effect=1 business=1"
                        + " effectId=" + effectId);
            }
        } finally {
            if (h2 != null) {
                h2.stop();
            }
        }
    }

    private static String keyOf(String log) {
        for (String line : log.split("\\R")) {
            Matcher matcher = KEY.matcher(line.trim());
            if (matcher.matches()) {
                return matcher.group(1);
            }
        }
        throw new AssertionError("no KEY line in the child log:\n" + log);
    }

    private static boolean chainValid(String log) {
        boolean found = false;
        boolean valid = false;
        for (String line : log.split("\\R")) {
            Matcher matcher = CHAIN.matcher(line.trim());
            if (matcher.matches()) {
                found = true;
                valid = Boolean.parseBoolean(matcher.group(1));
            }
        }
        assertTrue(found, "the child must print the chain verdict:\n" + log);
        return valid;
    }

    private record Child(int exit, String log) {
    }

    private Child run(String order, long customerId, String note, String conversationId,
                      String dbUrl, String user, String password) throws Exception {
        Path dir = Files.createTempDirectory("w52-twojvm-");
        Path log = dir.resolve(order + ".log");
        String java = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java")
                .toString();
        List<String> command = List.of(
                java,
                "-cp", System.getProperty("java.class.path"),
                TwoJvmIdempotencyHarness.class.getName(),
                order,
                String.valueOf(customerId),
                note,
                conversationId,
                dbUrl,
                user,
                password);
        Process process = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        boolean finished = process.waitFor(240, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
        }
        String text = Files.readString(log);
        return new Child(finished ? process.exitValue() : -1, text);
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static String envOrDefault(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static int count(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getInt(1);
        }
    }

    private static String string(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            return result.next() ? result.getString(1) : null;
        }
    }

    private static Long longOrNull(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            if (!result.next()) {
                return null;
            }
            long value = result.getLong(1);
            return result.wasNull() ? null : value;
        }
    }
}
