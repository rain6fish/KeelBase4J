// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime;

import cn.com.keelbase.runtime.domain.FollowUp;
import cn.com.keelbase.runtime.domain.FollowUpRepository;
import cn.com.keelbase.runtime.identity.Principal;
import cn.com.keelbase.runtime.tool.AiTool;
import cn.com.keelbase.runtime.tool.ToolResult;
import java.util.Map;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * The only bean the two-JVM idempotency drill adds: an auto-approved local write tool.
 *
 * <p>It exists so two real processes can each run one governed call through the production engine.
 * The tool is deliberately small — save one follow-up and return its id — because the reading is
 * about the claim and the effect, not about tool behaviour. Risk R1 keeps the call on the auto path,
 * and the default {@code writesWithinTransaction()} keeps it on the local JPA transaction boundary.
 *
 * <p>两 JVM 幂等演练唯一新增的 bean：一个自动放行的本地写工具。
 *
 * <p>它存在的目的，是让两个真实进程各自经生产引擎跑一次受治理调用。工具刻意做小 —— 写一条跟进、
 * 返回 id —— 因为读数关心的是写声明与副作用，不是工具本身的行为。R1 让调用走自动放行路径，
 * 默认的 {@code writesWithinTransaction()} 让它留在本地 JPA 事务边界上。
 */
@TestConfiguration
public class TwoJvmIdempotencyConfig {

    static final String TOOL = "two_jvm_write";

    @Bean
    AiTool twoJvmWriteTool(FollowUpRepository followUps) {
        return new AiTool() {
            @Override
            public String name() {
                return TOOL;
            }

            @Override
            public String description() {
                return "drill: writes one follow-up so two JVMs can exercise one logical call";
            }

            @Override
            public String riskLevel() {
                return "R1";
            }

            @Override
            public String resultType() {
                return "follow_up";
            }

            @Override
            public ToolResult execute(Map<String, Object> args, Principal principal) {
                Long customerId = ((Number) args.get("customerId")).longValue();
                FollowUp saved = followUps.save(new FollowUp(customerId,
                        String.valueOf(args.get("note")), null, principal.userId()));
                return ToolResult.ok(Map.of("id", saved.getId()));
            }
        };
    }
}
