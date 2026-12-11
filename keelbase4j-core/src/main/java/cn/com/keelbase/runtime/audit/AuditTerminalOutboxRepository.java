// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.audit;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * The outbox rows a recovery worker will drain; level 2 writes them and does not drain them yet.
 *
 * <p>The queries below are what the drainer and the operator cleanup will call: the due rows, the
 * rows in one status, and a bounded delete of dispatched rows past their retention. They exist now so
 * the guards are testable without a scheduler — see {@code AuditTerminalOutboxService}.
 *
 * 后续恢复端要排空的 outbox 行；第 2 档只写、不排。
 *
 * <p>下面这些查询正是排空端与运维清理将要调用的：到期的行、某一状态的行，以及按保留期删除已派发行的
 * 有界删除。它们现在就存在，是为了让这些守卫在没有调度器时也能被测到 —— 见 `AuditTerminalOutboxService`。
 */
public interface AuditTerminalOutboxRepository extends JpaRepository<AuditTerminalOutbox, Long> {

    Optional<AuditTerminalOutbox> findByExecutionId(String executionId);

    /**
     * Every row in one transport state, oldest first — the drainer's pre-flight walk.
     *
     * 某一传输状态的全部行，最早的在前 —— 排空端的前置巡检。
     */
    List<AuditTerminalOutbox> findByStatusOrderByIdAsc(String status);

    /**
     * The ids a drainer may take, oldest first and bounded by the caller's page. A row is due when it
     * is {@code pending} and its next attempt has arrived, or when it is {@code sending} and its lease
     * ran out. Rows whose execution already has a terminal row are excluded <b>in SQL</b>: filtering
     * after the page would let a page full of already-on-chain rows starve the drainable rows behind
     * it (review O1).
     *
     * 排空端可以取走的 id，最早的在前、由调用方的页界封顶。行到期有两种：`pending` 且下一次尝试已到，
     * 或 `sending` 且租约已过。执行已有终局行的记录**在 SQL 里**就被排除：若先取页再过滤，一页全是
     * 已在链上的行时，会把这一页后面的可排空行饿死（复核 O1）。
     */
    @Query("select o.id from AuditTerminalOutbox o"
            + " where ((o.status = :pending and o.nextAttemptAt <= :now)"
            + " or (o.status = :sending and o.claimedUntil <= :now))"
            + " and not exists (select l.id from AuditLog l"
            + "   where l.executionId = o.executionId and l.outcome in :terminalOutcomes)"
            + " order by o.id asc")
    List<Long> findDispatchableIds(@Param("pending") String pending, @Param("sending") String sending,
            @Param("now") Instant now, @Param("terminalOutcomes") Collection<String> terminalOutcomes,
            Pageable page);

    /**
     * The row, locked for the rest of the transaction. The drainer, the pre-flight and the inline
     * terminal append all take this lock, so "is there a terminal row yet?" and "append one" cannot
     * interleave (review O2).
     *
     * 本行，在事务剩余时间里被锁住。排空端、前置检查与内联终局追加都取这把锁，故「链上已有终局行吗？」
     * 与「追加一行」不会交错（复核 O2）。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from AuditTerminalOutbox o where o.id = :id")
    Optional<AuditTerminalOutbox> findByIdForUpdate(@Param("id") Long id);

    /**
     * The same lock, found by the execution the row belongs to.
     *
     * 同一把锁，按行所属的执行查找。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from AuditTerminalOutbox o where o.executionId = :executionId")
    Optional<AuditTerminalOutbox> findByExecutionIdForUpdate(
            @Param("executionId") String executionId);

    /**
     * Delete dispatched rows older than the cutoff. Dispatched rows are a transport record, not the
     * audit record — the audit record is {@code ai_audit_logs} — so they may be bounded. Pending,
     * sending and dead rows are deliberately left alone: a dead row is a counted incident, never
     * deleted silently.
     *
     * 删除早于截止时刻的已派发行。已派发行是**传输记录**、不是审计记录 —— 审计记录是 `ai_audit_logs`
     * —— 故可以被封顶。pending、sending 与 dead 行刻意不动：死信是被计数的事件，绝不静默删除。
     */
    @Modifying
    @Query("delete from AuditTerminalOutbox o where o.status = :status"
            + " and o.dispatchedAt is not null and o.dispatchedAt < :cutoff")
    int deleteDispatchedBefore(@Param("status") String status, @Param("cutoff") Instant cutoff);
}
