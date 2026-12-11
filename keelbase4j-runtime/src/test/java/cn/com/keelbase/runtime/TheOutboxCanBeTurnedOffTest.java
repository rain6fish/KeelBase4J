// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.com.keelbase.runtime.audit.AuditLog;
import cn.com.keelbase.runtime.audit.AuditLogRepository;
import cn.com.keelbase.runtime.audit.AuditTerminalOutboxRepository;
import cn.com.keelbase.runtime.domain.FollowUp;
import cn.com.keelbase.runtime.domain.FollowUpRepository;
import cn.com.keelbase.runtime.engine.GovernedExecutionEngine;
import cn.com.keelbase.runtime.identity.Principal;
import cn.com.keelbase.runtime.tool.AiTool;
import cn.com.keelbase.runtime.tool.ToolParameter;
import cn.com.keelbase.runtime.tool.ToolResult;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;

/**
 * `keelbase.audit.terminal.mode=inline` restores the pre-outbox boundaries: a tool that writes and
 * then throws keeps its write, and no outbox row is written.
 *
 * <p>This is the rollback path the ADR requires to be exercised. The same probe runs in the default
 * mode in {@link TheOutboxRowCommitsWithTheBusinessWriteTest}, where the write rolls back; the two
 * tests together prove the switch changes the boundary rather than merely changing a flag.
 *
 * `keelbase.audit.terminal.mode=inline` 恢复 outbox 之前的边界：写完再抛的工具保留它的写，且不写 outbox 行。
 *
 * <p>这是 ADR 要求实际走一遍的回滚路径。同一个探针在默认模式下由
 * {@link TheOutboxRowCommitsWithTheBusinessWriteTest} 运行，那里的写会回滚；两个测试一起证明这个开关改变的是
 * 边界，而不只是改了一个标记。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "keelbase.audit.terminal.mode=inline")
@ActiveProfiles("test")
class TheOutboxCanBeTurnedOffTest {

    private static final String TOOL = "probe_inline_write";
    private static final String RESULT_TYPE = "probe_inline_write_result";
    private static final long CUSTOMER = 9002L;

    private static final AtomicBoolean DIE_AFTER_WRITE = new AtomicBoolean();

    @Autowired
    GovernedExecutionEngine engine;

    @Autowired
    FollowUpRepository followUps;

    @Autowired
    AuditTerminalOutboxRepository outbox;

    @Autowired
    AuditLogRepository auditLogs;

    @AfterEach
    void resetSwitches() {
        DIE_AFTER_WRITE.set(false);
    }

    @TestConfiguration
    static class Probe {

        @Bean
        AiTool probeInlineWriteTool(FollowUpRepository followUps) {
            return new AiTool() {
                @Override
                public String name() {
                    return TOOL;
                }

                @Override
                public String description() {
                    return "test double: a local write under the inline terminal mode";
                }

                @Override
                public String riskLevel() {
                    return "R1";
                }

                @Override
                public String resultType() {
                    return RESULT_TYPE;
                }

                @Override
                public List<ToolParameter> parameters() {
                    return List.of(ToolParameter.optional("note", ToolParameter.STRING,
                            "a value that makes two calls distinct"));
                }

                @Override
                public ToolResult execute(Map<String, Object> args, Principal principal) {
                    FollowUp row = followUps.saveAndFlush(new FollowUp(CUSTOMER,
                            "inline probe for " + principal.userId(), null, principal.userId()));
                    if (DIE_AFTER_WRITE.get()) {
                        throw new IllegalStateException("drill: died after the write in inline mode");
                    }
                    return ToolResult.ok(Map.of("id", row.getId()));
                }
            };
        }
    }

    /**
     * In inline mode the write is not wrapped, so a throw after it cannot roll it back, and nothing
     * is enqueued. The outcome is {@code unknown}, not {@code refused}: the write may have landed,
     * exactly as for a remote-declared tool (W44 stage 3, decision 3).
     *
     * inline 模式下写不被事务包住，故写完之后再抛也回滚不了它，同时不入队。结局是 `unknown`、不是
     * `refused`：写可能已经落地，与声明远端的工具同理（W44 第 3 档，裁决 3）。
     */
    @Test
    void inlineModeRestoresThePreOutboxBoundaries() {
        DIE_AFTER_WRITE.set(true);
        String caller = "inline-mode-write";

        assertThrows(IllegalStateException.class,
                () -> engine.execute(TOOL, Map.of("note", "inline"),
                        new Principal(caller, "user"), "conv-inline"));

        assertEquals(1, followUps.findByOwnerUserIdAndDeletedAtIsNull(caller).size(),
                "without the business transaction the write commits on its own");
        assertTrue(outbox.findAll().stream().noneMatch(row -> caller.equals(row.getUserId())),
                "inline mode enqueues nothing");

        List<AuditLog> mine = auditLogs.findAllByOrderByIdAsc().stream()
                .filter(row -> caller.equals(row.getUserId()))
                .toList();
        assertEquals(List.of("attempted", "unknown"),
                mine.stream().map(AuditLog::getOutcome).toList());
    }
}
