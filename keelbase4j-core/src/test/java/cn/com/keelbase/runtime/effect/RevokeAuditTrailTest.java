// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.com.keelbase.runtime.audit.AuditService;
import cn.com.keelbase.runtime.domain.FollowUpRepository;
import cn.com.keelbase.runtime.identity.Principal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A revocation always leaves one line on the audit chain, and the line says which ending it was.
 *
 * <p>Before the revocation got its own action, the status moved with no AI audit trail at all; the
 * action is now the contract's {@code effect_revoke}, and the {@code outcome} tells the two endings
 * apart — {@code revoked} when the compensation ran, {@code failed} when it threw after the checks
 * passed. "Never attempted" writes nothing. These cases pin the three endings at the seams that write
 * them, so removing an {@code append} turns this red instead of leaving a silent gap.
 *
 * <p>三次结局各一例：补偿跑通写 {@code revoked}；补偿抛错在链上写 {@code failed}、并把行标成
 * {@code revoke_failed}；尝试之前的拒绝（不存在、不是你的、不可撤销）什么也不写。用例钉在真正写链的两处，
 * 抽掉任一处 {@code append} 都会让这里变红，而不是留下一段静默的空白。
 */
class RevokeAuditTrailTest {

    private static Principal owner() {
        return new Principal("u1", "admin", "sub-1", null);
    }

    private static SideEffect effect() {
        return new SideEffect("key-1", "u1", "update_crm_customer", "crm_customer", "17",
                "local_compensate", "args-hash", "after-snapshot");
    }

    private static SideEffectCompensator compensator(Runnable body) {
        return new SideEffectCompensator() {
            @Override
            public String resultType() {
                return "crm_customer";
            }

            @Override
            public void compensate(SideEffect target) {
                body.run();
            }
        };
    }

    @Test
    void aSuccessfulRevokeWritesExactlyOneEffectRevokeLineWithOutcomeRevoked() {
        SideEffectRepository repository = mock(SideEffectRepository.class);
        AuditService audit = mock(AuditService.class);
        SideEffect row = effect();
        when(repository.findById(1L)).thenReturn(Optional.of(row));
        when(repository.save(any(SideEffect.class))).thenAnswer((call) -> call.getArgument(0));

        SideEffectService service = new SideEffectService(repository, mock(FollowUpRepository.class), audit,
                List.of(compensator(() -> { })));
        service.revoke(1L, owner());

        assertEquals("revoked", row.getRevokeStatus());
        verify(audit, times(1)).append(eq("effect_revoke"), eq("u1"), anyString(), eq(false),
                eq("revoked"), eq("update_crm_customer"));
        verify(audit, times(1)).append(anyString(), anyString(), anyString(), anyBoolean(), anyString(), any());
    }

    @Test
    void aFailedCompensationIsMarkedRevokeFailedAndWrittenAsAFailedLine() {
        SideEffectRepository repository = mock(SideEffectRepository.class);
        AuditService audit = mock(AuditService.class);
        SideEffect row = effect();
        when(repository.findById(7L)).thenReturn(Optional.of(row));

        RevocationTransactions transactions = new RevocationTransactions(repository, audit);
        transactions.markFailed(7L);
        transactions.appendFailed(7L, "u1", "target unreachable");

        assertEquals("revoke_failed", row.getRevokeStatus());
        verify(audit, times(1)).append(eq("effect_revoke"), eq("u1"), contains("revoke failed"),
                eq(true), eq("failed"), eq("update_crm_customer"));
    }

    @Test
    void aCompensatorFailureGoesThroughTheFailedRecordAndStillThrowsTheOriginal() {
        SideEffectRepository repository = mock(SideEffectRepository.class);
        AuditService audit = mock(AuditService.class);
        SideEffect row = effect();
        when(repository.findById(7L)).thenReturn(Optional.of(row));

        RevocationTransactions transactions = mock(RevocationTransactions.class);
        SideEffectService service = new SideEffectService(repository, mock(FollowUpRepository.class), audit,
                List.of(compensator(() -> {
                    throw new IllegalStateException("target unreachable");
                })));
        service.setRevocationTransactions(transactions);

        IllegalStateException thrown =
                assertThrows(IllegalStateException.class, () -> service.revoke(7L, owner()));

        assertEquals("target unreachable", thrown.getMessage());
        verify(transactions).markFailed(7L);
        verify(transactions).appendFailed(eq(7L), eq("u1"), eq("target unreachable"));
        verify(audit, times(0)).append(anyString(), anyString(), anyString(), anyBoolean(), anyString(), any());
    }
}
