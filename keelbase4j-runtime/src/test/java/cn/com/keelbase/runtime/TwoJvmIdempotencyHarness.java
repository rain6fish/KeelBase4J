// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime;

import cn.com.keelbase.protocol.CanonicalJson;
import cn.com.keelbase.runtime.audit.AuditService;
import cn.com.keelbase.runtime.effect.WriteClaimService;
import cn.com.keelbase.runtime.engine.ExecutionOutcome;
import cn.com.keelbase.runtime.engine.GovernedExecutionEngine;
import cn.com.keelbase.runtime.identity.Principal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * One JVM of the idempotency drill: boot the real runtime against the shared database, spell one
 * logical call in the requested insertion order, print the key this JVM derives, then run it.
 *
 * <p>The process boundary is the point. {@code Map.of} iteration order is salted per JVM, and the
 * two Spring AI ingresses preserve the model document's key order, so the same logical call can be
 * spelled differently in two processes. Printing {@code KEY} before executing lets the parent see
 * whether the two JVMs derived one key; the database assertions after both exit see whether that one
 * key produced one claim and one effect.
 *
 * <p>Arguments: {@code order customerId note conversationId dbUrl dbUser dbPassword}. The order is
 * {@code forward} or {@code reverse}; the database is the one the parent started.
 *
 * <p>巡检的一方：对共享库引导真实运行时，按要求的插入序拼出同一次逻辑调用，先打印本 JVM 算出的键，再执行。
 *
 * <p>进程边界正是要点。{@code Map.of} 的迭代序每个 JVM 各自加盐，两个 Spring AI 入口又保留模型 JSON
 * 的文档序，故同一次逻辑调用在两个进程里可以被拼成不同顺序。执行前打印 {@code KEY}，让父测试看见两个
 * JVM 是否算出了同一个键；两者退出后，数据库断言再看这个键是否只落下一份写声明与一条副作用。
 */
public final class TwoJvmIdempotencyHarness {

    private TwoJvmIdempotencyHarness() {
    }

    public static void main(String[] args) {
        if (args.length < 7) {
            throw new IllegalArgumentException("usage: <order> <customerId> <note> <conversationId>"
                    + " <dbUrl> <dbUser> <dbPassword>");
        }
        String order = args[0];
        long customerId = Long.parseLong(args[1]);
        String note = args[2];
        String conversationId = args[3];
        String dbUrl = args[4];
        String dbUser = args[5];
        String dbPassword = args[6];

        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(
                KeelBase4JApplication.class)
                .sources(TwoJvmIdempotencyConfig.class)
                .web(WebApplicationType.SERVLET)
                .run("--server.port=0",
                        "--spring.datasource.url=" + dbUrl,
                        "--spring.datasource.driver-class-name=" + driverOf(dbUrl),
                        "--spring.datasource.username=" + dbUser,
                        "--spring.datasource.password=" + dbPassword)) {
            GovernedExecutionEngine engine = context.getBean(GovernedExecutionEngine.class);
            AuditService audit = context.getBean(AuditService.class);
            Principal alice = new Principal("alice", Principal.ROLE_USER);

            Map<String, Object> call = new LinkedHashMap<>();
            if ("reverse".equals(order)) {
                call.put("note", note);
                call.put("customerId", customerId);
            } else {
                call.put("customerId", customerId);
                call.put("note", note);
            }

            // The key is derived exactly where production derives it, from this JVM's spelling.
            // 键就在生产代码推导它的同一处算，用的是本 JVM 的拼写。
            String key = WriteClaimService.keyFor(alice, TwoJvmIdempotencyConfig.TOOL,
                    CanonicalJson.json(call));
            System.out.println("KEY order=" + order + " key=" + key);

            ExecutionOutcome outcome = engine.execute(TwoJvmIdempotencyConfig.TOOL, call, alice,
                    conversationId);
            System.out.println("RESULT order=" + order + " status=" + outcome.status()
                    + " effectId=" + outcome.effectId());
            System.out.println("CHAIN valid=" + audit.verify().valid());
        }
    }

    /**
     * The driver for the database the parent points this JVM at. {@code application.properties} pins H2,
     * so a PostgreSQL run must override it or the DataSource keeps the H2 driver and rejects the URL.
     *
     * <p>{@code application.properties} 把驱动钉成 H2，故 PostgreSQL 那一腿必须显式覆盖，否则数据源仍是
     * H2 驱动、会拒绝这个 URL。
     */
    private static String driverOf(String dbUrl) {
        return dbUrl.startsWith("jdbc:postgresql:") ? "org.postgresql.Driver" : "org.h2.Driver";
    }
}
