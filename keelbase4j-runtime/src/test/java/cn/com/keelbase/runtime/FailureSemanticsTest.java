// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.com.keelbase.protocol.Vectors;
import cn.com.keelbase.runtime.audit.AuditChainHead;
import cn.com.keelbase.runtime.audit.AuditChainHeadRepository;
import cn.com.keelbase.runtime.audit.AuditLog;
import cn.com.keelbase.runtime.audit.AuditLogRepository;
import cn.com.keelbase.runtime.audit.AuditService;
import cn.com.keelbase.runtime.domain.Customer;
import cn.com.keelbase.runtime.domain.CustomerRepository;
import cn.com.keelbase.runtime.domain.FollowUpRepository;
import cn.com.keelbase.runtime.effect.SideEffect;
import cn.com.keelbase.runtime.effect.SideEffectRepository;
import cn.com.keelbase.runtime.effect.SideEffectService;
import cn.com.keelbase.runtime.engine.ExecutionOutcome;
import cn.com.keelbase.runtime.engine.GovernedExecutionEngine;
import cn.com.keelbase.runtime.governance.GovernancePolicyHistoryRepository;
import cn.com.keelbase.runtime.governance.GovernancePolicyRepository;
import cn.com.keelbase.runtime.governance.GovernancePolicyStore;
import cn.com.keelbase.runtime.identity.Principal;
import cn.com.keelbase.runtime.tool.AiTool;
import cn.com.keelbase.runtime.tool.ToolRegistry;
import cn.com.keelbase.runtime.tool.ToolResult;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

/**
 * Conformance: reproduce {@code failure-semantics-v2-vector.json}.
 *
 * <p>Each outcome in the vector is one failure disposition with a frozen invariant. This class
 * drives the same invariant through the Java runtime, so the runtime's failure behaviour is pinned
 * to the contract instead of to whatever the code happens to do. Every vector id must be handled —
 * a new outcome in the vector fails here rather than passing unnoticed.
 *
 * <p>Honest boundary (not reproduced — the spike has no surface for it):
 * <ul>
 *   <li>{@code timeout} — the spike's tools make no external calls, so the <em>boundedness</em> of a
 *       real upstream timeout is not exercised; what is reproduced is the wire half: a failed call
 *       surfaces as a failure and records no side effect (never a fake success).</li>
 *   <li>{@code confirmation_audience_mismatch_rejected} — the runtime has no per-tool destination
 *       or audience and does not resolve one at the execution point, so the vector's
 *       destination-binding failure has no surface here; what is reproduced is the artifact's
 *       binding to the tool and arguments recorded when it was issued (see
 *       {@link #confirmationIsBoundToItsRecordedTarget()}).</li>
 * </ul>
 * The main repo's gate additionally checks that each {@code wireSchema} is a frozen registry object;
 * the registry is not vendored here, so only the presence of the binding is asserted.
 *
 * <p>诚实边界（不复现 —— 这个运行时没有那个面）：{@code timeout} —— 本运行时的工具不发外部调用，故一次
 * **上游超时的有界性**没有被走到；复现的是 wire 那一半：一次失败的调用表现为失败、且不记副作用（绝不是假成功）。
 * {@code confirmation_audience_mismatch_rejected} —— 本运行时没有按工具声明的 destination / audience，也不在
 * 执行点重新解析一个，故向量里的目的地绑定失败在这里没有面；复现的是 artifact 确实绑住的那一半：签发时写下的
 * 工具与参数。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class FailureSemanticsTest {

    @Autowired
    GovernedExecutionEngine engine;

    @Autowired
    SideEffectService sideEffects;

    @Autowired
    SideEffectRepository sideEffectRepository;

    @Autowired
    CustomerRepository customers;

    @Autowired
    FollowUpRepository followUps;

    @TestConfiguration
    static class Probe {

        /** Stands in for a tool whose result comes from an upstream call (2xx-empty / failure). */
        @Bean
        AiTool probeUpstreamTool() {
            return new AiTool() {
                @Override
                public String name() {
                    return "probe_upstream";
                }

                @Override
                public String description() {
                    return "test double: a tool whose upstream returned an empty body or failed";
                }

                @Override
                public String riskLevel() {
                    return "R1";
                }

                @Override
                public ToolResult execute(Map<String, Object> args, Principal principal) {
                    return switch (String.valueOf(args.get("mode"))) {
                        case "empty" -> ToolResult.ok(null);
                        case "fail" -> ToolResult.fail("upstream timeout after 3000ms");
                        default -> throw new IllegalArgumentException("unknown mode: " + args.get("mode"));
                    };
                }
            };
        }
    }

    @TestFactory
    List<DynamicTest> reproducesFrozenFailureSemantics() {
        Map<String, Object> doc = Vectors.map(Vectors.read("failure-semantics-v2-vector.json"));
        return Vectors.dynamic(Vectors.list(doc, "outcomes"), c -> {
            Map<String, Object> outcome = Vectors.map(c);
            String id = Vectors.str(outcome, "id");
            assertNotNull(Vectors.str(outcome, "invariant"), "every outcome must carry its invariant");
            assertNotNull(Vectors.str(outcome, "wireSchema"), "every outcome must name its wire carrier");
            switch (id) {
                case "timeout" -> timeoutSurfacesAsFailureNotFakeSuccess();
                case "unavailable" -> unavailableIsNeverReportedAsRevoked();
                case "unknown_empty" -> emptyUpstreamIsCarriedAsNullNotFabricated();
                case "duplicate_idempotent" -> repeatedCallReusesTheSameEffect();
                case "unique_conflict_idempotent" -> duplicateEffectKeyCannotFork();
                case "db_error_rethrow" -> dbErrorPropagatesInsteadOfMaskingAsIdempotentHit();
                case "confirmation_replay_rejected" -> replayedConfirmationTokenIsRejected();
                case "confirmation_audience_mismatch_rejected" -> confirmationIsBoundToItsRecordedTarget();
                case "audit_fail_closed" -> auditWriteFailurePropagates();
                default -> fail("unhandled failure-semantics outcome '" + id
                        + "' — add a reproduction case or declare it as a boundary");
            }
        });
    }

    /** FP-3 — a tool-level failure is a failure on the wire, and records nothing. */
    private void timeoutSurfacesAsFailureNotFakeSuccess() {
        ExecutionOutcome out = engine.execute("probe_upstream", Map.of("mode", "fail"),
                new Principal("alice", "user"));
        assertEquals("error", out.status());
        assertNotNull(out.error(), "the failure reason must reach the caller");
        assertNull(out.effectId(), "a failed call must not record a side effect (no fake success)");
    }

    /** FP-7 — a compensator that cannot be reached is never reported as revoked. */
    private void unavailableIsNeverReportedAsRevoked() {
        SideEffect external = sideEffectRepository.save(new SideEffect(
                "failure-semantics:fp7:" + UUID.randomUUID(), "carol", "sync_crm",
                "crm_record", "42", "governed_external", "hash-fp7", null));

        SideEffect after = sideEffects.revoke(external.getId(), new Principal("carol", "user"));

        assertTrue(!"revoked".equals(after.getRevokeStatus()),
                "an unreachable compensation target must not be reported as revoked");
        assertEquals("compensating", after.getRevokeStatus());
    }

    /** FP-8 — an empty upstream body is carried through as null; nothing is invented. */
    private void emptyUpstreamIsCarriedAsNullNotFabricated() {
        ExecutionOutcome out = engine.execute("probe_upstream", Map.of("mode", "empty"),
                new Principal("alice", "user"));
        assertEquals("executed", out.status());
        assertNull(out.data(), "an empty upstream result stays empty on the wire");
        assertNull(out.effectId(), "a read records no side effect");
    }

    /**
     * FP-1 — same user + tool + logical arguments ⇒ the same effect, not a second one. The two calls
     * spell those arguments in different orders, which is what a restart (or a model) does: the key
     * must follow the call, not the spelling.
     *
     * FP-1 —— 同一 user + 同一 tool + 同一组逻辑参数 ⇒ 同一个 effect，不是第二个。两次调用把同一组
     * 参数写成不同顺序 —— 重启（或模型）正是这样：键要跟着调用走，不跟着拼写走。
     */
    private void repeatedCallReusesTheSameEffect() {
        String note = "failure-semantics:fp1:" + UUID.randomUUID();
        String firstArgs = "{\"note\":\"" + note + "\",\"customerId\":1}";
        String secondArgs = "{\"customerId\":1,\"note\":\"" + note + "\"}";
        Principal alice = new Principal("alice", "user");

        SideEffect first = sideEffects.record(alice, "create_followup", "follow_up", "1", firstArgs, "local_compensate");
        SideEffect second = sideEffects.record(alice, "create_followup", "follow_up", "1", secondArgs, "local_compensate");

        assertEquals(first.getId(), second.getId(), "a repeat call must reuse the existing effect");
    }

    /**
     * FP-5 — a duplicate effect key cannot fork: the DB unique constraint is the backstop, and the
     * loser of a concurrent race resolves to the winner's row instead of surfacing an error.
     */
    private void duplicateEffectKeyCannotFork() {
        String key = "failure-semantics:fp5:" + UUID.randomUUID();
        SideEffect winner = sideEffectRepository.saveAndFlush(
                new SideEffect(key, "alice", "create_followup", "follow_up", "1", "local_compensate", "hash-fp5", null));

        assertThrows(DataIntegrityViolationException.class, () -> sideEffectRepository.saveAndFlush(
                new SideEffect(key, "alice", "create_followup", "follow_up", "2", "local_compensate", "hash-fp5", null)));

        // The same race driven through the service: the lookup misses, the insert hits the unique
        // key, and the call is an idempotent skip onto the winner's row — not a failure.
        SideEffectRepository racing = mock(SideEffectRepository.class);
        when(racing.findByIdempotencyKey(anyString()))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        when(racing.saveAndFlush(any(SideEffect.class)))
                .thenThrow(new DataIntegrityViolationException("unique idempotency_key"));
        SideEffectService secondRacer = new SideEffectService(racing, mock(FollowUpRepository.class), mock(AuditService.class));

        SideEffect resolved = secondRacer.record(new Principal("alice", "user"), "create_followup",
                "follow_up", "2", "{}", "local_compensate");
        assertEquals(winner.getId(), resolved.getId(), "the loser must reuse the winner's effect");

        // A conflict that is NOT this key must still fail: the re-read finds nothing, so the original
        // violation stands rather than being swallowed into a fake idempotent hit.
        SideEffectRepository unrelated = mock(SideEffectRepository.class);
        when(unrelated.findByIdempotencyKey(anyString())).thenReturn(Optional.empty());
        when(unrelated.saveAndFlush(any(SideEffect.class)))
                .thenThrow(new DataIntegrityViolationException("unique result_id"));
        SideEffectService otherConflict = new SideEffectService(unrelated, mock(FollowUpRepository.class), mock(AuditService.class));

        assertThrows(DataIntegrityViolationException.class, () -> otherConflict.record(
                new Principal("alice", "user"), "create_followup", "follow_up", "1", "{}", "local_compensate"));
    }

    /** FP-4 — a DB error is rethrown, not swallowed into a fake idempotent hit. */
    private void dbErrorPropagatesInsteadOfMaskingAsIdempotentHit() {
        SideEffectRepository broken = mock(SideEffectRepository.class);
        when(broken.findByIdempotencyKey(anyString()))
                .thenThrow(new DataAccessResourceFailureException("db down"));
        SideEffectService service = new SideEffectService(broken, mock(FollowUpRepository.class), mock(AuditService.class));

        assertThrows(DataAccessResourceFailureException.class, () -> service.record(
                new Principal("alice", "user"), "create_followup", "follow_up", "1", "{}", "local_compensate"));
        verify(broken, never()).save(any());
    }

    /** FP-2 — a confirmation token is one-shot: a replay is rejected and writes nothing. */
    private void replayedConfirmationTokenIsRejected() {
        Long customerId = customers.save(new Customer("Replay Co", "low", "alice")).getId();
        Principal alice = new Principal("alice", "user");

        ExecutionOutcome pending = engine.execute("create_followup",
                Map.of("customerId", customerId, "note", "fp2"), alice);
        assertEquals("pending_confirmation", pending.status());
        assertEquals("executed", engine.approve(pending.token(), alice).status());

        int written = followUps.findByCustomerIdAndDeletedAtIsNull(customerId).size();
        ResponseStatusException replay = assertThrows(ResponseStatusException.class,
                () -> engine.approve(pending.token(), alice));

        assertEquals(HttpStatus.CONFLICT, replay.getStatusCode(), "a resolved token is not resolvable again");
        assertEquals(written, followUps.findByCustomerIdAndDeletedAtIsNull(customerId).size(),
                "a replayed token must not write a second time");
    }

    /**
     * FP-11 — the artifact is bound to the destination it was issued for.
     *
     * <p><b>Honest boundary (not reproduced — this runtime has no surface for it):</b> the vector's
     * case is a <em>destination</em> binding: the tool's target is re-pointed after the artifact was
     * issued, and the execution point is expected to compare the destination the artifact recorded
     * with the one it resolves now. {@link AiTool} declares no destination or audience, and
     * {@link GovernedExecutionEngine} neither stores one on the confirmation row nor resolves one at
     * execution, so that half has no reproduction here. It is a registered gap, not a papered-over
     * one: a host whose tool targets can drift between issue and execution is not protected.
     *
     * <p>What is reproduced is the half the artifact does bind — the <em>thing</em>, not the
     * <em>place</em>: the decision carries a token and nothing else, and the runtime executes exactly
     * the tool name and argument set recorded on the row when the artifact was issued.
     *
     * FP-11 —— artifact 绑在它签发时的目的地之上。
     *
     * <p><b>诚实边界（不复现 —— 本运行时没有这个面）：</b>向量这一条讲的是**目的地**绑定：工具的目标在
     * artifact 签发之后被改指，执行点应把 artifact 记下的目的地与此刻解析出的目的地比对。{@link AiTool}
     * 不声明 destination / audience，{@link GovernedExecutionEngine} 既不在确认行上存一个、也不在执行时
     * 解析一个，故这一半在这里无从复现。它是**登记在案的缺口**，不是糊过去：一个工具目标会在签发与执行之间
     * 漂移的宿主，本运行时保护不了。
     *
     * <p>复现的是 artifact **确实**绑住的那一半 —— **那件事**、不是**那个地方**：裁决只带一个 token、
     * 不带别的；运行时执行的正是签发时写在行上的工具名与那一组参数。
     */
    private void confirmationIsBoundToItsRecordedTarget() {
        Long customerId = customers.save(new Customer("Audience Co", "low", "alice")).getId();
        Principal alice = new Principal("alice", "user");

        ExecutionOutcome pending = engine.execute("create_followup",
                Map.of("customerId", customerId, "note", "fp11-bound"), alice);
        assertEquals("pending_confirmation", pending.status());

        assertEquals("executed", engine.approve(pending.token(), alice).status());

        var written = followUps.findByCustomerIdAndDeletedAtIsNull(customerId);
        assertEquals(1, written.size(), "the artifact executes exactly once");
        assertEquals("fp11-bound", written.get(0).getNote(),
                "execution reads the arguments recorded when the artifact was issued");
    }

    /** FP-6 — the audit trail fails closed: a write failure reaches the caller, never a silent drop. */
    private void auditWriteFailurePropagates() {
        AuditLogRepository broken = mock(AuditLogRepository.class);
        when(broken.findTopByOrderByIdDesc()).thenReturn(Optional.empty());
        when(broken.save(any(AuditLog.class)))
                .thenThrow(new DataAccessResourceFailureException("audit store down"));
        // The chain head is there; it is the audit write that fails. That is the point of the case:
        // appends are serialized first, and the failure still reaches the caller.
        AuditChainHeadRepository heads = mock(AuditChainHeadRepository.class);
        when(heads.lockById(AuditChainHead.SINGLETON))
                .thenReturn(Optional.of(new AuditChainHead(AuditChainHead.SINGLETON)));
        // No policy row, so the granularity answers its default ("all") and the append proceeds to the
        // failure this case is about.
        GovernancePolicyRepository policies = mock(GovernancePolicyRepository.class);
        when(policies.findAll()).thenReturn(List.of());
        AuditService service = new AuditService(broken, heads,
                new GovernancePolicyStore(policies, mock(GovernancePolicyHistoryRepository.class),
                        mock(ToolRegistry.class)),
                "abababababababababababababababababababababababababababababababab");

        assertThrows(DataAccessResourceFailureException.class,
                () -> service.append("tool_call", "alice", "probe"));
    }
}
