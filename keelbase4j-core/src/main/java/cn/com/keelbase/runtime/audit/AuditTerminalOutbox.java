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

    /** Due, or due again after its lease ran out. The state a drainer picks rows in. */
    public static final String STATUS_PENDING = "pending";

    /** The chain row exists and {@link #chainRowId} names it; the terminal sentence is on the chain. */
    public static final String STATUS_DISPATCHED = "dispatched";

    /**
     * The terminal outcome of an execution whose write may or may not have landed. It is the honest
     * answer for a remote write that failed after the call was made: the runtime cannot classify it as
     * success or failure, so it records that it does not know. An operator decides what to do with it;
     * the same call must not be retried on the assumption that the first attempt failed.
     *
     * <p><b>Contract dependency.</b> The value is not yet in the vendored outcome vocabulary
     * ({@code ai-audit-log-outcome-v3-vector.json}); adding it to the frozen contract is a separate
     * deliverable in the contract repository. Until that lands, a consumer that validates rows
     * against v3 will treat it as outside the vocabulary.
     *
     * 一次执行的终局结局，其写可能落地、也可能没有。它是远端写「调用已经发出之后才失败」时诚实的答案：
     * 运行时无法把它归为成功或失败，于是记下**它不知道**。怎么处理由运维决定；同一次调用不得按「第一次
     * 失败了」的假设重试。
     *
     * <p>**契约依赖。** 这个值还不在 vendored 的结局词表（`ai-audit-log-outcome-v3-vector.json`）里；
     * 把它加进冻结契约是契约仓里另一项交付。在那之前，按 v3 校验行的消费方会把它视为词表之外的值。
     */
    public static final String OUTCOME_UNKNOWN = "unknown";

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
        this.status = STATUS_PENDING;
        this.attempts = 0;
        this.nextAttemptAt = createdAt;
        this.createdAt = createdAt;
    }

    /**
     * Mark the row as already on the chain, naming the row that carries the sentence. Used by the
     * drainer's pre-flight: an execution whose terminal row was already appended inline (level 2
     * writes it best-effort after the commit) must not get a second one.
     *
     * 把本行标成**已经在链上**，并点名承载那句话的那一行。供排空端的前置检查使用：终局行已在第 2 档
     * 提交之后内联追加过的执行，不得再补第二条。
     */
    public void markDispatched(Long chainRowId, Instant dispatchedAt) {
        this.status = STATUS_DISPATCHED;
        this.chainRowId = chainRowId;
        this.dispatchedAt = dispatchedAt;
        this.claimedUntil = null;
        this.lastError = null;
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
