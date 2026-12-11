// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;

import cn.com.keelbase.protocol.CanonicalJson;
import cn.com.keelbase.runtime.audit.AuditLog;
import cn.com.keelbase.runtime.audit.AuditLogRepository;
import cn.com.keelbase.runtime.audit.AuditTerminalOutbox;
import cn.com.keelbase.runtime.audit.AuditTerminalOutboxRepository;
import cn.com.keelbase.runtime.audit.AuditTerminalOutboxService;
import cn.com.keelbase.runtime.domain.FollowUp;
import cn.com.keelbase.runtime.domain.FollowUpRepository;
import cn.com.keelbase.runtime.effect.SideEffect;
import cn.com.keelbase.runtime.effect.SideEffectRepository;
import cn.com.keelbase.runtime.effect.WriteClaim;
import cn.com.keelbase.runtime.effect.WriteClaimRepository;
import cn.com.keelbase.runtime.effect.WriteClaimService;
import cn.com.keelbase.runtime.engine.ExecutionOutcome;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * W44, option B, level 2: the business write, its effect and the terminal row's outbox record commit
 * together, and a tool failure rolls all three back.
 *
 * <p>The rollback case is the reverse control. If the engine did not wrap the tool in the business
 * transaction, `FollowUpRepository.saveAndFlush` would commit on its own and the write would survive
 * the tool's failure — the test below would read one row and fail. The success case then shows the
 * outbox payload the later drainer will append is the same sentence the inline append writes.
 *
 * <p>The two bypasses are covered too: a tool that declares its write remote keeps the pre-outbox
 * path (no outbox row, and a write that throws after writing survives), and a bookkeeping failure
 * rolls the business write back with its effect.
 *
 * W44，方案 B，第 2 档：业务写、它的副作用与终局行的 outbox 记录一起提交；工具失败时三者一起回滚。
 *
 * <p>回滚那条是反向对照。如果引擎没有把工具包进业务事务，`FollowUpRepository.saveAndFlush` 会自己提交，
 * 于是写会在工具失败后存活 —— 下面的测试会读到一行、然后失败。成功那条则显示：后续排空端将要追加的 outbox
 * 载荷，与内联追加写下的那句话是同一句。
 *
 * <p>两条旁路也覆盖了：声明远端写的工具保持 outbox 之前的路径（不写 outbox 行，写完再抛也照样保留写），
 * 而记账失败会带着 effect 一起回滚业务写。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class TheOutboxRowCommitsWithTheBusinessWriteTest {

    private static final String TOOL = "probe_outbox_write";
    private static final String RESULT_TYPE = "probe_outbox_write_result";
    private static final String REMOTE_TOOL = "probe_remote_write";
    private static final String REMOTE_RESULT_TYPE = "probe_remote_write_result";
    private static final long CUSTOMER = 9001L;

    /** The tool writes and then throws, after the write has been flushed.
     *
     * 工具先写、再在写已 flush 之后抛出。
     */
    private static final AtomicBoolean DIE_AFTER_WRITE = new AtomicBoolean();
    /** The remote-declared tool writes and then throws; without a transaction the write must survive.
     *
     * 声明远端写的工具先写再抛；没有事务时，写必须存活。
     */
    private static final AtomicBoolean REMOTE_DIE_AFTER_WRITE = new AtomicBoolean();
    /** The tool writes and returns a result with no id, so the effect cannot be recorded.
     *
     * 工具写了却返回不带 id 的结果，故副作用无法记录。
     */
    private static final AtomicBoolean RETURN_WITHOUT_ID = new AtomicBoolean();

    @Autowired
    GovernedExecutionEngine engine;

    @Autowired
    AuditLogRepository auditLogs;

    @Autowired
    SideEffectRepository sideEffects;

    @Autowired
    FollowUpRepository followUps;

    @Autowired
    AuditTerminalOutboxRepository outbox;

    @Autowired
    WriteClaimRepository claims;

    @MockitoSpyBean
    AuditTerminalOutboxService outboxRows;

    @AfterEach
    void resetSwitches() {
        DIE_AFTER_WRITE.set(false);
        REMOTE_DIE_AFTER_WRITE.set(false);
        RETURN_WITHOUT_ID.set(false);
    }

    @TestConfiguration
    static class Probe {

        @Bean
        AiTool probeOutboxWriteTool(FollowUpRepository followUps) {
            return new AiTool() {
                @Override
                public String name() {
                    return TOOL;
                }

                @Override
                public String description() {
                    return "test double: a local write that must commit with its outbox row";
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
                            "outbox probe for " + principal.userId(), null, principal.userId()));
                    if (DIE_AFTER_WRITE.get()) {
                        throw new IllegalStateException("drill: died after the write");
                    }
                    if (RETURN_WITHOUT_ID.get()) {
                        return ToolResult.ok(Map.of("note", "no id on purpose"));
                    }
                    return ToolResult.ok(Map.of("id", row.getId()));
                }
            };
        }

        /** Declares its write remote, so the engine must keep the pre-outbox path for it.
         *
         * 声明它的写是远端的，故引擎必须为它保留 outbox 之前的路径。
         */
        @Bean
        AiTool probeRemoteWriteTool(FollowUpRepository followUps) {
            return new AiTool() {
                @Override
                public String name() {
                    return REMOTE_TOOL;
                }

                @Override
                public String description() {
                    return "test double: a write the engine must not wrap in a transaction";
                }

                @Override
                public String riskLevel() {
                    return "R1";
                }

                @Override
                public String resultType() {
                    return REMOTE_RESULT_TYPE;
                }

                @Override
                public List<ToolParameter> parameters() {
                    return List.of(ToolParameter.optional("note", ToolParameter.STRING,
                            "a value that makes two calls distinct"));
                }

                @Override
                public boolean writesWithinTransaction() {
                    return false;
                }

                @Override
                public ToolResult execute(Map<String, Object> args, Principal principal) {
                    FollowUp row = followUps.saveAndFlush(new FollowUp(CUSTOMER,
                            "remote probe for " + principal.userId(), null, principal.userId()));
                    if (REMOTE_DIE_AFTER_WRITE.get()) {
                        throw new IllegalStateException("drill: remote tool died after the write");
                    }
                    return ToolResult.ok(Map.of("id", row.getId()));
                }
            };
        }
    }

    /**
     * The row and the outbox record are one commit, and the inline terminal append is the same
     * sentence the outbox carries.
     *
     * 那一行与 outbox 记录是一次提交，而内联的终局追加与 outbox 带的句子相同。
     */
    @Test
    void theOutboxRowCommitsWithTheBusinessWrite() {
        String caller = "outbox-write-ok";
        String conversation = "conv-outbox-ok";
        Principal principal = new Principal(caller, "user");

        ExecutionOutcome outcome = engine.execute(TOOL, Map.of("note", "ok"), principal, conversation);

        assertEquals("executed", outcome.status());
        assertEquals(1, followUps.findByOwnerUserIdAndDeletedAtIsNull(caller).size(),
                "the business write landed");

        SideEffect effect = sideEffects.findById(outcome.effectId()).orElseThrow();
        String executionId = effect.getExecutionId();
        assertNotNull(executionId, "the effect carries the execution id");

        AuditTerminalOutbox row = outbox.findByExecutionId(executionId).orElseThrow();
        assertEquals("dispatched", row.getStatus(),
                "the inline append marks the outbox row dispatched under its lock");
        assertEquals("executed", row.getOutcome());
        assertFalse(row.isError());
        assertEquals(TOOL, row.getTool());
        assertEquals(caller, row.getUserId());
        assertEquals(conversation, row.getConversationId());
        assertNotNull(row.getCreatedAt());

        List<AuditLog> chain = auditLogs.findByExecutionIdOrderByIdAsc(executionId);
        assertEquals(List.of("attempted", "executed"),
                chain.stream().map(AuditLog::getOutcome).toList(),
                "the inline terminal append still happens");
        AuditLog terminal = chain.get(1);
        assertEquals(terminal.getId(), row.getChainRowId(),
                "the outbox names the chain row the inline append wrote");
        assertEquals(terminal.getDetail(), row.getDetail(),
                "the outbox carries exactly the terminal row's sentence");
        assertEquals(terminal.getOutcome(), row.getOutcome());
    }

    /**
     * The write, the effect and the outbox row all roll back when the tool throws after writing; the
     * attempt and the refusal stay on the chain.
     *
     * 工具在写完抛出时，业务写、副作用与 outbox 行一起回滚；尝试与拒绝留在链上。
     */
    @Test
    void aToolFailureRollsTheWriteAndTheOutboxBack() {
        DIE_AFTER_WRITE.set(true);
        String caller = "outbox-write-die";
        Principal principal = new Principal(caller, "user");

        assertThrows(IllegalStateException.class,
                () -> engine.execute(TOOL, Map.of("note", "die"), principal, "conv-outbox-die"));

        assertEquals(0, followUps.findByOwnerUserIdAndDeletedAtIsNull(caller).size(),
                "the business write rolled back with the transaction");
        assertTrue(sideEffects.findByUserIdOrderByIdDesc(caller).isEmpty(),
                "no effect committed");
        assertTrue(outbox.findAll().stream().noneMatch(row -> caller.equals(row.getUserId())),
                "no outbox row committed");

        List<AuditLog> mine = auditLogs.findAllByOrderByIdAsc().stream()
                .filter(row -> caller.equals(row.getUserId()))
                .toList();
        assertEquals(List.of("attempted", "refused"),
                mine.stream().map(AuditLog::getOutcome).toList(),
                "the attempt and the refusal are recorded outside the rolled-back transaction");
    }

    /**
     * A success result with no id keeps the business write, records no effect, and still enqueues the
     * failed terminal payload — the same shape the pre-outbox path writes inline.
     *
     * 成功结果却没有 id 时，业务写保留、不记副作用，但仍入队那条失败的终局载荷 —— 与 outbox 之前的路径
     * 内联写下的形状相同。
     */
    @Test
    void aWriteWithoutAResultIdKeepsTheWriteAndEnqueuesAFailedRow() {
        RETURN_WITHOUT_ID.set(true);
        String caller = "outbox-write-noid";
        Principal principal = new Principal(caller, "user");

        ExecutionOutcome outcome = engine.execute(TOOL, Map.of("note", "noid"), principal,
                "conv-outbox-noid");

        assertEquals("error", outcome.status());
        assertNull(outcome.effectId());
        assertEquals(1, followUps.findByOwnerUserIdAndDeletedAtIsNull(caller).size(),
                "the write still commits: the tool ran and the result was not recordable");

        AuditLog failed = auditLogs.findAllByOrderByIdAsc().stream()
                .filter(row -> caller.equals(row.getUserId()) && "failed".equals(row.getOutcome()))
                .findFirst().orElseThrow();
        AuditTerminalOutbox row = outbox.findByExecutionId(failed.getExecutionId()).orElseThrow();
        assertEquals("failed", row.getOutcome());
        assertTrue(row.isError());
        assertEquals(failed.getDetail(), row.getDetail(),
                "the outbox carries the same failed sentence the inline append writes");
    }

    /**
     * A tool that declares its write remote keeps the pre-outbox path: the write commits on its own
     * and no outbox row is written.
     *
     * 声明远端写的工具保持 outbox 之前的路径：写自己提交，且不写 outbox 行。
     */
    @Test
    void aRemoteWriteKeepsThePreOutboxPath() {
        String caller = "remote-write-ok";

        ExecutionOutcome outcome = engine.execute(REMOTE_TOOL, Map.of("note", "remote"),
                new Principal(caller, "user"), "conv-remote-ok");

        assertEquals("executed", outcome.status());
        assertEquals(1, followUps.findByOwnerUserIdAndDeletedAtIsNull(caller).size(),
                "the remote-declared write landed");
        assertTrue(outbox.findAll().stream().noneMatch(row -> caller.equals(row.getUserId())),
                "a remote write is routed around the outbox");
    }

    /**
     * A remote-declared tool that throws after writing proves the transaction is not applied: the
     * write survives. The terminal outcome is {@code unknown}, not {@code refused}: the call left
     * the process, so whether the write landed is exactly what the runtime cannot say (W44 stage 3,
     * decision 3).
     *
     * 声明远端写的工具写完再抛，证明事务没有施加：写存活。终局结局是 `unknown`、不是 `refused`：调用
     * 已经离开本进程，写有没有落地正是运行时说不准的那件事（W44 第 3 档，裁决 3）。
     */
    @Test
    void aRemoteToolThatThrowsAfterWritingKeepsTheWrite() {
        REMOTE_DIE_AFTER_WRITE.set(true);
        String caller = "remote-write-die";

        assertThrows(IllegalStateException.class,
                () -> engine.execute(REMOTE_TOOL, Map.of("note", "remote-die"),
                        new Principal(caller, "user"), "conv-remote-die"));

        assertEquals(1, followUps.findByOwnerUserIdAndDeletedAtIsNull(caller).size(),
                "without the business transaction, saveAndFlush commits on its own");
        assertTrue(outbox.findAll().stream().noneMatch(row -> caller.equals(row.getUserId())),
                "no outbox row for a remote write");
        List<AuditLog> mine = auditLogs.findAllByOrderByIdAsc().stream()
                .filter(row -> caller.equals(row.getUserId()))
                .toList();
        assertEquals(List.of("attempted", "unknown"),
                mine.stream().map(AuditLog::getOutcome).toList(),
                "the attempt and the ambiguous outcome are recorded");
        AuditLog ambiguous = mine.get(1);
        assertTrue(ambiguous.getDetail().contains("unknown"),
                "the sentence says the outcome is unknown: " + ambiguous.getDetail());
        assertEquals(List.of("attempted", "unknown"),
                auditLogs.findByExecutionIdOrderByIdAsc(ambiguous.getExecutionId()).stream()
                        .map(AuditLog::getOutcome).toList(),
                "and the row reads back by execution id");

        // The claim stays held: an ambiguous remote failure is not evidence that nothing landed, so
        // releasing the key would invite the same write a second time.
        //
        // 占位继续保持：歧义的远端失败不是「什么都没落地」的证据，释放这个键等于邀请同一笔写再来一次。
        String key = WriteClaimService.keyFor(new Principal(caller, "user"), REMOTE_TOOL,
                CanonicalJson.json(Map.of("note", "remote-die")));
        WriteClaim held = claims.findByIdempotencyKey(key).orElseThrow(
                () -> new AssertionError("the attempt must have taken the claim"));
        assertEquals(WriteClaim.CLAIMED, held.getStatus(),
                "an unknown outcome must keep the claim for the lease window");
    }

    /**
     * A bookkeeping failure (the outbox insert) rolls the business write and its effect back.
     *
     * 记账失败（outbox 插入）会带着业务写与副作用一起回滚。
     */
    @Test
    void aBookkeepingFailureRollsTheWriteBack() {
        doThrow(new IllegalStateException("drill: the outbox is down")).when(outboxRows)
                .enqueue(anyString(), anyString(), anyString(), anyString(), anyBoolean(),
                        anyString(), anyString(), any(), any());
        String caller = "outbox-write-down";

        assertThrows(IllegalStateException.class,
                () -> engine.execute(TOOL, Map.of("note", "down"), new Principal(caller, "user"),
                        "conv-down"));

        assertEquals(0, followUps.findByOwnerUserIdAndDeletedAtIsNull(caller).size(),
                "the bookkeeping failure rolled the business write back");
        assertTrue(sideEffects.findByUserIdOrderByIdDesc(caller).isEmpty(), "no effect committed");
        assertTrue(outbox.findAll().stream().noneMatch(row -> caller.equals(row.getUserId())),
                "no outbox row committed");
    }
}
