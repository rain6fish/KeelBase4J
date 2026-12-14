// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import cn.com.keelbase.runtime.audit.AuditLog;
import cn.com.keelbase.runtime.audit.AuditLogRepository;
import cn.com.keelbase.runtime.audit.AuditService;
import cn.com.keelbase.runtime.audit.AuditTerminalOutbox;
import cn.com.keelbase.runtime.audit.AuditTerminalOutboxRepository;
import cn.com.keelbase.runtime.audit.AuditTerminalOutboxService;
import cn.com.keelbase.runtime.domain.FollowUp;
import cn.com.keelbase.runtime.domain.FollowUpRepository;
import cn.com.keelbase.runtime.engine.ExecutionOutcome;
import cn.com.keelbase.runtime.engine.GovernedExecutionEngine;
import cn.com.keelbase.runtime.governance.GovernancePolicyHistoryRepository;
import cn.com.keelbase.runtime.governance.GovernancePolicyRepository;
import cn.com.keelbase.runtime.governance.GovernancePolicyStore;
import cn.com.keelbase.runtime.identity.Principal;
import cn.com.keelbase.runtime.tool.AiTool;
import cn.com.keelbase.runtime.tool.ToolParameter;
import cn.com.keelbase.runtime.tool.ToolResult;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * W44 stage 3: the guards a level-3 drainer needs, exercised without a scheduler.
 *
 * <p>Four things are pinned here. (1) A write that declares itself remote keeps the pre-outbox path:
 * no transaction is open while the tool runs, and nothing is enqueued — stage 3 deliberately does not
 * add a remote outbox (decision 1). (2) A local write does run inside the business transaction, so the
 * contrast is real. (3) A {@code pending} row whose terminal sentence is already on the chain is
 * marked dispatched instead of being appended twice; a row without one stays drainable (D1). (4) A
 * governance granularity of {@code off} writes no intent and hands no row to a drainer (D6), and the
 * retention purge deletes only old dispatched rows (D2).
 *
 * W44 第 3 档：第 3 档排空端所需的守卫，在没有调度器时逐一执行。
 *
 * <p>这里钉住四件事。(1) 声明自己远端写的工具保持 outbox 之前的路径：工具运行期间没有事务，也不入队 ——
 * 第 3 档刻意不新增远端 outbox（裁决 1）。(2) 本地写**确实**跑在业务事务里，故这个对照是真实的。
 * (3) 终局句已在链上的 `pending` 行会被标成已派发、而不是补写第二条；没有终局行的行仍可被排空（D1）。
 * (4) 治理粒度 `off` 不写意图、也不向排空端交出任何行（D6），而保留期清理只删旧的已派发行（D2）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class TheStageThreeOutboxGuardsTest {

    private static final String LOCAL_TOOL = "probe_stage3_local_write";
    private static final String LOCAL_RESULT_TYPE = "probe_stage3_local_write_result";
    private static final String REMOTE_TOOL = "probe_stage3_remote_write";
    private static final String REMOTE_RESULT_TYPE = "probe_stage3_remote_write_result";
    private static final long CUSTOMER = 9003L;
    private static final String LOCAL_CALLER = "stage3-local-ok";
    private static final String REMOTE_CALLER = "stage3-remote-ok";

    /**
     * Whether the tool saw a transaction while it ran. Reset per test.
     *
     * 工具运行时是否看见了事务。每个测试重置。
     */
    private static final AtomicBoolean SAW_TRANSACTION = new AtomicBoolean();

    @Autowired
    GovernedExecutionEngine engine;

    @Autowired
    FollowUpRepository followUps;

    @Autowired
    AuditLogRepository auditLogs;

    @Autowired
    AuditService audit;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AuditTerminalOutboxRepository outbox;

    @MockitoSpyBean
    AuditTerminalOutboxService outboxRows;

    @Autowired
    GovernancePolicyStore policy;

    @Autowired
    GovernancePolicyRepository policies;

    @Autowired
    GovernancePolicyHistoryRepository policyHistory;

    @BeforeEach
    void clearBefore() {
        reset();
    }

    @AfterEach
    void clearAfter() {
        reset();
    }

    private void reset() {
        SAW_TRANSACTION.set(false);
        // The database is shared, so rows a previous class left behind would otherwise be counted by
        // `markAlreadyTerminalAsDispatched`, and a policy would outlive this class. The effect and
        // claim rows this class's probe tools leave behind are worse: the engine's reuse path reads
        // them on the next run and skips the tool, so the transaction assertion measures nothing.
        // The probe tools also write a follow-up row on every run; the remote test counts that
        // caller's rows, so a second run would see two.
        //
        // 数据库是共用的，否则上一类测试留下的行会被 `markAlreadyTerminalAsDispatched` 数进去，而策略也会
        // 活过本类。更糟的是本类探针工具留下的效果与占位行：下一次运行引擎的复用分支会读到它们、跳过工具，
        // 于是事务断言测不到任何东西。探针工具每次运行还会写一条跟进行；远端测试会数该调用方的行，故第二次
        // 运行会看到两条。
        jdbc.update("delete from side_effects where tool_name in (?, ?)", LOCAL_TOOL, REMOTE_TOOL);
        jdbc.update("delete from write_claims where tool_name in (?, ?)", LOCAL_TOOL, REMOTE_TOOL);
        jdbc.update("delete from follow_ups where owner_user_id in (?, ?)",
                LOCAL_CALLER, REMOTE_CALLER);
        policies.deleteAll();
        policyHistory.deleteAll();
        outbox.deleteAll();
    }

    @TestConfiguration
    static class Probe {

        @Bean
        AiTool probeStage3LocalWriteTool(FollowUpRepository followUps) {
            return new AiTool() {
                @Override
                public String name() {
                    return LOCAL_TOOL;
                }

                @Override
                public String description() {
                    return "test double: a local write that must run inside the business transaction";
                }

                @Override
                public String riskLevel() {
                    return "R1";
                }

                @Override
                public String resultType() {
                    return LOCAL_RESULT_TYPE;
                }

                @Override
                public List<ToolParameter> parameters() {
                    return List.of(ToolParameter.optional("note", ToolParameter.STRING,
                            "a value that makes two calls distinct"));
                }

                @Override
                public ToolResult execute(Map<String, Object> args, Principal principal) {
                    SAW_TRANSACTION.set(TransactionSynchronizationManager.isActualTransactionActive());
                    FollowUp row = followUps.saveAndFlush(new FollowUp(CUSTOMER,
                            "stage3 local probe for " + principal.userId(), null, principal.userId()));
                    return ToolResult.ok(Map.of("id", row.getId()));
                }
            };
        }

        @Bean
        AiTool probeStage3RemoteWriteTool(FollowUpRepository followUps) {
            return new AiTool() {
                @Override
                public String name() {
                    return REMOTE_TOOL;
                }

                @Override
                public String description() {
                    return "test double: a write the engine must keep outside any transaction";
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
                    SAW_TRANSACTION.set(TransactionSynchronizationManager.isActualTransactionActive());
                    FollowUp row = followUps.saveAndFlush(new FollowUp(CUSTOMER,
                            "stage3 remote probe for " + principal.userId(), null, principal.userId()));
                    return ToolResult.ok(Map.of("id", row.getId()));
                }
            };
        }
    }

    /**
     * Decision 1: a remote-declared write is not covered by the outbox. It runs with no transaction
     * around it (decision 2's second half: a remote failure cannot hold the local transaction), and
     * the outbox service is never asked to enqueue.
     *
     * 裁决 1：声明远端的写不被 outbox 覆盖。它运行时外面没有事务（裁决 2 的后半：远端失败占不住本地事务），
     * 而且 outbox 服务从未被要求入队。
     */
    @Test
    void aRemoteWriteRunsOutsideTheBusinessTransactionAndEnqueuesNothing() {
        String caller = REMOTE_CALLER;
        ExecutionOutcome outcome = engine.execute(REMOTE_TOOL, Map.of("note", "remote-ok"),
                new Principal(caller, "user"), "conv-stage3-remote");

        assertEquals("executed", outcome.status());
        assertFalse(SAW_TRANSACTION.get(), "a remote write must not run inside a transaction");
        assertEquals(1, followUps.findByOwnerUserIdAndDeletedAtIsNull(caller).size());
        assertTrue(outbox.findAll().stream().noneMatch(row -> caller.equals(row.getUserId())),
                "stage 3 adds no remote outbox row");
        verify(outboxRows, never()).enqueue(any(), any(), any(), any(), anyBoolean(), any(),
                any(), any(), any());
    }

    /**
     * The contrast: a local write does run inside the business transaction, and its inline terminal
     * append marks the outbox row dispatched under that row's lock.
     *
     * 对照：本地写**确实**跑在业务事务里，而它的内联终局追加会在行锁下把 outbox 行标成已派发。
     */
    @Test
    void aLocalWriteRunsInsideTheBusinessTransaction() {
        String caller = LOCAL_CALLER;
        ExecutionOutcome outcome = engine.execute(LOCAL_TOOL, Map.of("note", "local-ok"),
                new Principal(caller, "user"), "conv-stage3-local");

        assertEquals("executed", outcome.status());
        assertTrue(SAW_TRANSACTION.get(), "a local write runs inside the business transaction");
        AuditTerminalOutbox row = outbox.findAll().stream()
                .filter(candidate -> caller.equals(candidate.getUserId()))
                .findFirst().orElseThrow();
        assertEquals(AuditTerminalOutbox.STATUS_DISPATCHED, row.getStatus());
        assertNotNull(row.getChainRowId(),
                "the inline append names the chain row it wrote");
    }

    /**
     * D1: a pending row whose terminal sentence is already on the chain is marked dispatched and no
     * second sentence is appended. This is the crash window the pre-flight exists for — the append
     * committed but the row was not marked, or the row predates the inline mark.
     *
     * D1：终局句已在链上的 pending 行会被标成已派发，不补第二条句子。这正是前置检查存在的「崩溃窗口」——
     * 追加已提交而该行没被标记，或该行早于内联标记。
     */
    @Test
    void aRowWhoseTerminalRowExistsIsMarkedDispatchedInsteadOfDuplicated() {
        String caller = "stage3-dedupe";
        String executionId = "stage3-dedupe-" + System.nanoTime();
        AuditLog terminal = audit.append("tool_call", caller, LOCAL_TOOL + " -> ok", false,
                "executed", LOCAL_TOOL, null, null, executionId);
        outbox.save(new AuditTerminalOutbox(executionId, "tool_call", caller,
                terminal.getDetail(), false, "executed", LOCAL_TOOL, null, null, Instant.now()));

        assertEquals(1, outboxRows.markAlreadyTerminalAsDispatched());

        AuditTerminalOutbox row = outbox.findByExecutionId(executionId).orElseThrow();
        assertEquals(AuditTerminalOutbox.STATUS_DISPATCHED, row.getStatus());
        assertNotNull(row.getDispatchedAt());
        assertEquals(terminal.getId(), row.getChainRowId(),
                "the outbox names the chain row that already carries the sentence");
        assertEquals(1, auditLogs.findByExecutionIdOrderByIdAsc(executionId).size(),
                "marking dispatched appends nothing");

        assertTrue(outboxRows.drainable(Instant.now().plusSeconds(1), 10).isEmpty(),
                "a dispatched row is not handed to the drainer");
    }

    /**
     * D1: a pending row with no terminal row is exactly what the drainer exists for — it stays
     * pending and is handed out.
     *
     * D1：没有终局行的 pending 行正是排空端存在的理由 —— 它保持 pending、会被交出去。
     */
    @Test
    void aPendingRowWithoutATerminalRowStaysDrainable() {
        String executionId = "stage3-unterminated-" + System.nanoTime();
        outbox.save(new AuditTerminalOutbox(executionId, "tool_call", "stage3-unterminated",
                "probe -> ok", false, "executed", LOCAL_TOOL, null, null, Instant.now()));

        assertEquals(0, outboxRows.markAlreadyTerminalAsDispatched(),
                "nothing to mark: this execution has no terminal row");
        assertEquals(AuditTerminalOutbox.STATUS_PENDING,
                outbox.findByExecutionId(executionId).orElseThrow().getStatus());

        List<AuditTerminalOutbox> due = outboxRows.drainable(Instant.now().plusSeconds(1), 10);
        assertTrue(due.stream().anyMatch(row -> executionId.equals(row.getExecutionId())),
                "the unterminated row is handed to the drainer");
    }

    /**
     * O1: a page full of rows already on the chain must not starve the drainable rows behind it. The
     * exclusion is in SQL, so the page the query returns is already drainable rather than being cut
     * first and filtered afterwards.
     *
     * O1：一页全是已在链上的行时，不得把这一页后面的可排空行饿死。排除发生在 SQL 里，故查询返回的那一页
     * 本来就可排空，而不是先取页再过滤。
     */
    @Test
    void aPageOfAlreadyOnChainRowsDoesNotStarveTheDrainableRowsBehindIt() {
        Instant now = Instant.now();
        for (int i = 0; i < 2; i++) {
            String executionId = "stage3-starve-onchain-" + i + "-" + System.nanoTime();
            audit.append("tool_call", "stage3-starve", "already on the chain", false, "executed",
                    LOCAL_TOOL, null, null, executionId);
            outbox.save(new AuditTerminalOutbox(executionId, "tool_call", "stage3-starve",
                    "probe -> ok", false, "executed", LOCAL_TOOL, null, null, now));
        }
        String drainable = "stage3-starve-drainable-" + System.nanoTime();
        outbox.save(new AuditTerminalOutbox(drainable, "tool_call", "stage3-starve",
                "probe -> ok", false, "executed", LOCAL_TOOL, null, null, now));

        List<AuditTerminalOutbox> page = outboxRows.drainable(now.plusSeconds(1), 2);

        assertEquals(1, page.size(),
                "the two already-on-chain rows must not fill the page");
        assertEquals(drainable, page.get(0).getExecutionId());
    }

    /**
     * O2: a lease belongs to one drainer at a time. A second take finds nothing while the lease is
     * live, and the row becomes due again when the lease runs out — with the attempt counter advanced
     * so the old holder cannot dispatch it.
     *
     * O2：租约同一时刻只属于一个排空端。租约活着时第二次取走什么都拿不到；租约过期后该行重新到期 ——
     * 尝试计数已经推进，故旧持有者派发不了它。
     */
    @Test
    void aLiveLeaseIsNotTakenTwiceAndExpiresBackIntoTheQueue() {
        String executionId = "stage3-lease-" + System.nanoTime();
        outbox.save(new AuditTerminalOutbox(executionId, "tool_call", "stage3-lease",
                "probe -> ok", false, "executed", LOCAL_TOOL, null, null, Instant.now()));

        List<AuditTerminalOutbox> first = outboxRows.claimForDispatch(Duration.ofMinutes(1), 10);
        assertEquals(1, first.size());
        assertEquals(AuditTerminalOutbox.STATUS_SENDING, first.get(0).getStatus());
        assertEquals(1, first.get(0).getAttempts());

        assertTrue(outboxRows.claimForDispatch(Duration.ofMinutes(1), 10).isEmpty(),
                "a live lease is not taken twice");
        assertTrue(outboxRows.drainable(Instant.now(), 10).isEmpty(),
                "a live lease is not due yet");

        jdbc.update("update audit_terminal_outbox set claimed_until = ? where execution_id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(1)), executionId);
        List<AuditTerminalOutbox> second = outboxRows.claimForDispatch(Duration.ofMinutes(1), 10);
        assertEquals(1, second.size(), "an expired lease is due again");
        assertEquals(2, second.get(0).getAttempts(),
                "the attempt counter advances with every lease");
    }

    /**
     * O2: the inline terminal append and a drainer take the same row lock. A live lease makes the
     * inline append yield; dispatching under the lease appends exactly once, and a repeat with the
     * same lease appends nothing.
     *
     * O2：内联终局追加与排空端取同一把行锁。活租约让内联追加让路；在租约下派发只追加一次，用同一份租约
     * 再派发一次则什么都不追加。
     */
    @Test
    void theInlineAppendYieldsToALiveLeaseAndTheLeaseAppendsOnce() {
        String executionId = "stage3-lease-inline-" + System.nanoTime();
        outbox.save(new AuditTerminalOutbox(executionId, "tool_call", "stage3-lease-inline",
                "probe -> ok", false, "executed", LOCAL_TOOL, null, null, Instant.now()));
        AuditTerminalOutbox leased =
                outboxRows.claimForDispatch(Duration.ofMinutes(1), 10).get(0);

        assertFalse(outboxRows.appendTerminalInline(executionId,
                        () -> appendTerminalFor(executionId)),
                "the inline append must yield while a drainer owns the row");
        assertEquals(0, auditLogs.findByExecutionIdOrderByIdAsc(executionId).size(),
                "yielding means nothing was appended");

        assertTrue(outboxRows.dispatchLeased(leased, () -> appendTerminalFor(executionId)));
        assertEquals(1, auditLogs.findByExecutionIdOrderByIdAsc(executionId).size(),
                "the lease appends the sentence exactly once");
        assertEquals(AuditTerminalOutbox.STATUS_DISPATCHED,
                outbox.findByExecutionId(executionId).orElseThrow().getStatus());

        assertFalse(outboxRows.dispatchLeased(leased, () -> appendTerminalFor(executionId)),
                "a dispatched row is not appended again");
        assertEquals(1, auditLogs.findByExecutionIdOrderByIdAsc(executionId).size());
    }

    /**
     * M1: the audit policy may flip to {@code off} after the intent row was written, so the inline
     * append is suppressed and returns null. The path must leave the row pending and must not
     * dereference the suppressed result.
     *
     * M1：审计策略可能在意图行写下之后切到 `off`，此时内联追加被抑制、返回 null。该路径必须让行留在
     * pending，且不得解引用这个被抑制的结果。
     */
    @Test
    void aPolicyFlipToOffBetweenIntentAndInlineAppendWritesNothingAndDoesNotThrow() {
        String executionId = "stage3-off-race-inline-" + System.nanoTime();
        outbox.save(new AuditTerminalOutbox(executionId, "tool_call", "stage3-off-race",
                "probe -> ok", false, "executed", LOCAL_TOOL, null, null, Instant.now()));
        policy.set(Map.of("tools", Map.of(), "audit", Map.of("granularity", "off")));

        assertFalse(outboxRows.appendTerminalInline(executionId,
                        () -> appendTerminalFor(executionId)),
                "a suppressed append is not an appended sentence");

        assertEquals(AuditTerminalOutbox.STATUS_PENDING,
                outbox.findByExecutionId(executionId).orElseThrow().getStatus(),
                "the row stays pending for a later drain");
        assertEquals(0, auditLogs.findByExecutionIdOrderByIdAsc(executionId).size(),
                "off writes no audit row");
    }

    /**
     * M1: the same flip between the lease and the dispatch. The dispatch appends nothing, keeps the
     * row {@code sending} and does not dereference the suppressed result.
     *
     * M1：同一翻转发生在租出与派发之间。派发什么都不追加、让行保持 `sending`，且不得解引用被抑制的
     * 结果。
     */
    @Test
    void aPolicyFlipToOffBetweenLeaseAndDispatchWritesNothingAndDoesNotThrow() {
        String executionId = "stage3-off-race-dispatch-" + System.nanoTime();
        outbox.save(new AuditTerminalOutbox(executionId, "tool_call", "stage3-off-race",
                "probe -> ok", false, "executed", LOCAL_TOOL, null, null, Instant.now()));
        AuditTerminalOutbox leased = outboxRows.claimForDispatch(Duration.ofMinutes(1), 10).get(0);
        policy.set(Map.of("tools", Map.of(), "audit", Map.of("granularity", "off")));

        assertFalse(outboxRows.dispatchLeased(leased, () -> appendTerminalFor(executionId)),
                "a suppressed dispatch appends nothing");

        assertEquals(AuditTerminalOutbox.STATUS_SENDING,
                outbox.findByExecutionId(executionId).orElseThrow().getStatus(),
                "the row keeps its lease and becomes due again when it expires");
        assertEquals(0, auditLogs.findByExecutionIdOrderByIdAsc(executionId).size(),
                "off writes no audit row");
    }

    private AuditLog appendTerminalFor(String executionId) {
        return audit.append("tool_call", "stage3-lease-inline", "probe -> ok", false, "executed",
                LOCAL_TOOL, null, null, executionId);
    }

    /**
     * D1 defence: a {@code blocked} row is terminal too. No current path enqueues a blocked execution
     * (the block happens before the claim), but if one ever does, the pre-flight must not append a
     * second sentence for it.
     *
     * D1 的防御：`blocked` 行同样是终局行。今天没有任何路径会为被拦截的执行入队（拦截发生在占位之前），
     * 但若将来有，前置检查也不得为它补第二条句子。
     */
    @Test
    void aBlockedTerminalRowAlsoMarksThePendingRowDispatched() {
        String caller = "stage3-blocked";
        String executionId = "stage3-blocked-" + System.nanoTime();
        audit.append("tool_call", caller, LOCAL_TOOL + " blocked before the claim", true, "blocked",
                LOCAL_TOOL, null, null, executionId);
        outbox.save(new AuditTerminalOutbox(executionId, "tool_call", caller,
                LOCAL_TOOL + " -> blocked", true, "blocked", LOCAL_TOOL, null, null, Instant.now()));

        assertEquals(1, outboxRows.markAlreadyTerminalAsDispatched(),
                "a blocked terminal row is already on the chain");

        AuditTerminalOutbox row = outbox.findByExecutionId(executionId).orElseThrow();
        assertEquals(AuditTerminalOutbox.STATUS_DISPATCHED, row.getStatus());
        assertEquals(1, auditLogs.findByExecutionIdOrderByIdAsc(executionId).size(),
                "marking dispatched appends nothing");
    }

    /**
     * D6: with {@code audit.granularity=off} the chain writes nothing, so no intent is written and no
     * row — including one left by an earlier policy — is handed to a drainer.
     *
     * D6：`audit.granularity=off` 下链一行都不写，故不写意图，也不向排空端交出任何行 —— 包括早先策略
     * 留下的行。
     */
    @Test
    void granularityOffWritesNoIntentAndHandsNothingToTheDrainer() {
        policy.set(Map.of("tools", Map.of(), "audit", Map.of("granularity", "off")));
        String caller = "stage3-off";
        ExecutionOutcome outcome = engine.execute(LOCAL_TOOL, Map.of("note", "off"),
                new Principal(caller, "user"), "conv-stage3-off");

        assertEquals("executed", outcome.status(), "the business write still commits");
        assertTrue(auditLogs.findAllByOrderByIdAsc().stream()
                        .noneMatch(row -> caller.equals(row.getUserId())),
                "off writes no audit row, inline or otherwise");
        assertTrue(outbox.findAll().stream().noneMatch(row -> caller.equals(row.getUserId())),
                "and no outbox intent is written for a row the policy suppresses");

        String stranded = "stage3-off-stranded-" + System.nanoTime();
        outbox.save(new AuditTerminalOutbox(stranded, "tool_call", caller, "probe -> ok", false,
                "executed", LOCAL_TOOL, null, null, Instant.now()));
        assertTrue(outboxRows.drainable(Instant.now().plusSeconds(1), 10).isEmpty(),
                "a row written before the policy flipped to off is not drained under off");
    }

    /**
     * D2: the purge deletes dispatched rows past the retention and leaves the recent one, the pending
     * row, the sending row and the dead row alone.
     *
     * D2：清理删除超过保留期的已派发行，保留新近那条、pending 行、sending 行与 dead 行。
     */
    @Test
    void thePurgeRemovesOnlyDispatchedRowsPastTheRetention() {
        Instant now = Instant.now();
        String old = saveDispatched("stage3-old", now.minus(Duration.ofDays(8)));
        String recent = saveDispatched("stage3-recent", now.minus(Duration.ofHours(1)));
        String pending = "stage3-pending-" + System.nanoTime();
        outbox.save(new AuditTerminalOutbox(pending, "tool_call", "stage3-keep", "probe -> ok",
                false, "executed", LOCAL_TOOL, null, null, now));
        String sending = saveWithStatus("stage3-sending", now, "sending");
        String dead = saveWithStatus("stage3-dead", now, "dead");

        assertEquals(1, outboxRows.purgeDispatched(Duration.ofDays(7)));

        assertTrue(outbox.findByExecutionId(old).isEmpty(), "the old dispatched row is gone");
        assertTrue(outbox.findByExecutionId(recent).isPresent(), "the recent one is kept");
        assertTrue(outbox.findByExecutionId(pending).isPresent(), "a pending row is never purged");
        assertTrue(outbox.findByExecutionId(sending).isPresent(), "a sending row is never purged");
        assertTrue(outbox.findByExecutionId(dead).isPresent(),
                "a dead row is a counted incident, never purged");
    }

    private String saveWithStatus(String prefix, Instant createdAt, String status) {
        String executionId = prefix + "-" + System.nanoTime();
        outbox.save(new AuditTerminalOutbox(executionId, "tool_call", "stage3-purge",
                "probe -> ok", false, "executed", LOCAL_TOOL, null, null, createdAt));
        // The entity has no transition for these two states yet; a direct update pins that the purge
        // query itself leaves them alone. The guard read below makes a silent no-op impossible.
        //
        // 实体还没有这两种状态的转移方法；直接更新是为了钉住清理查询本身不碰它们。下面的前置读取让
        // 「更新悄悄没生效」不可能蒙混过去。
        jdbc.update("update audit_terminal_outbox set status = ? where execution_id = ?", status,
                executionId);
        assertEquals(status, outbox.findByExecutionId(executionId).orElseThrow().getStatus(),
                "guard: the row really is in the state this test means to protect");
        return executionId;
    }

    private String saveDispatched(String prefix, Instant dispatchedAt) {
        String executionId = prefix + "-" + System.nanoTime();
        AuditTerminalOutbox row = new AuditTerminalOutbox(executionId, "tool_call", "stage3-purge",
                "probe -> ok", false, "executed", LOCAL_TOOL, null, null,
                dispatchedAt.minus(Duration.ofMinutes(1)));
        row.markDispatched(1L, dispatchedAt);
        outbox.save(row);
        return executionId;
    }
}
