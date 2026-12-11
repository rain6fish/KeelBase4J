// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * The terminal audit row's durable intent, written in the same transaction as the business write
 * (W44, option B, level 2).
 *
 * <p>One row per execution, keyed by {@code execution_id}. The payload is exactly what
 * {@link AuditService#append} needs, so a later recovery worker can append the terminal row without
 * consulting the caller. Until that worker exists, the engine keeps its inline best-effort append and
 * this row is the durable correlation record that survives a crash between the business commit and
 * that append.
 *
 * <p><b>Status is a transport protocol, not a business state.</b> {@code pending} is due;
 * {@code sending} is leased by one worker and becomes due again when the lease expires;
 * {@code dispatched} means the chain row exists and {@code chain_row_id} names it; {@code dead} is a
 * row that exhausted its attempts and is counted rather than dropped.
 *
 * 终局审计行的持久意图，与业务写写在同一个事务里（W44，方案 B，第 2 档）。
 *
 * <p>一次执行一行，以 `execution_id` 为键。载荷正是 {@link AuditService#append} 需要的东西，故后续的恢复端
 * 不必再问调用方就能补写终局行。在恢复端出现之前，引擎保持内联的尽力而为追加，而本行是「业务提交之后、那次
 * 追加之前」崩溃时仍然留存的关联记录。
 *
 * <p>**`status` 是传输协议，不是业务状态。** `pending` 到期；`sending` 被某个 worker 租用，租约到期后重新
 * 到期；`dispatched` 表示链行已存在、`chain_row_id` 点名它；`dead` 是尝试耗尽的死信，被计数而不是被丢弃。
 */
@Entity
@Table(name = "audit_terminal_outbox")
public class AuditTerminalOutbox {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "execution_id", nullable = false, length = 64, unique = true)
    private String executionId;

    @Column(nullable = false)
    private String action;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(nullable = false, length = 2000)
    private String detail;

    @Column(name = "is_error", nullable = false)
    private boolean error;

    @Column(nullable = false, length = 32)
    private String outcome;

    @Column(length = 64)
    private String tool;

    @Column(name = "conversation_id", length = 64)
    private String conversationId;

    @Column(name = "authorization_basis")
    private String authorizationBasis;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "claimed_until")
    private Instant claimedUntil;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "chain_row_id")
    private Long chainRowId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "dispatched_at")
    private Instant dispatchedAt;

    protected AuditTerminalOutbox() {
    }

    public AuditTerminalOutbox(String executionId, String action, String userId, String detail,
                               boolean error, String outcome, String tool, String conversationId,
                               String authorizationBasis, Instant createdAt) {
        this.executionId = executionId;
        this.action = action;
        this.userId = userId;
        this.detail = detail;
        this.error = error;
        this.outcome = outcome;
        this.tool = tool;
        this.conversationId = conversationId;
        this.authorizationBasis = authorizationBasis;
        this.status = "pending";
        this.attempts = 0;
        this.nextAttemptAt = createdAt;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getExecutionId() {
        return executionId;
    }

    public String getAction() {
        return action;
    }

    public String getUserId() {
        return userId;
    }

    public String getDetail() {
        return detail;
    }

    public boolean isError() {
        return error;
    }

    public String getOutcome() {
        return outcome;
    }

    public String getTool() {
        return tool;
    }

    public String getConversationId() {
        return conversationId;
    }

    public String getAuthorizationBasis() {
        return authorizationBasis;
    }

    public String getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public Instant getClaimedUntil() {
        return claimedUntil;
    }

    public String getLastError() {
        return lastError;
    }

    public Long getChainRowId() {
        return chainRowId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getDispatchedAt() {
        return dispatchedAt;
    }
}
