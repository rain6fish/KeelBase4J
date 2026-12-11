// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.audit;

import cn.com.keelbase.runtime.governance.GovernancePolicyStore;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the terminal audit row's intent inside the business transaction (W44, option B, level 2),
 * and carries the guards the level-3 drainer needs before it may append (W44 stage 3).
 *
 * <p>{@link #enqueue} is deliberately not {@code @Transactional}: it joins the transaction the engine
 * opens around the tool call, the side effect and the claim settlement. That joint commit is the
 * point — a committed business write carries a row a reader can join, except under a granularity of
 * {@code off}, where the deployment has opted out of audit rows altogether. Draining the row into
 * the chain is level 3 and is not implemented here; what is implemented is the drain's pre-flight:
 *
 * <ul>
 *   <li><b>No duplicate terminal row.</b> Level 2 appends the terminal sentence inline, best-effort,
 *       after the commit. A row that still says {@code pending} may therefore already be on the
 *       chain. {@link #markAlreadyTerminalAsDispatched()} and {@link #markDispatchedIfTerminal} find
 *       the existing row by {@code execution_id} and mark the outbox row dispatched instead of
 *       appending a second one; {@link #drainable} never hands back such a row.</li>
 *   <li><b>Granularity {@code off}.</b> The audit policy may suppress rows entirely. Under
 *       {@code off} no intent is written and no row is handed to a drainer — a terminal row the
 *       configuration is meant to suppress must never be produced by the recovery path.</li>
 *   <li><b>Retention.</b> {@link #purgeDispatchedBefore(Instant)} bounds the transport table without
 *       touching pending, sending or dead rows. The audit record remains {@code ai_audit_logs}.</li>
 * </ul>
 *
 * 在业务事务里写下终局审计行的意图（W44，方案 B，第 2 档），并带上第 3 档排空端在追加之前所需的守卫。
 *
 * <p>`enqueue` 刻意**不是** `@Transactional`：它加入引擎围绕工具调用、副作用与写占位落定所开的那个事务。
 * **一起提交**正是要点 —— 一笔已提交的业务写带着一行读者能连接的记录；粒度为 `off` 时例外，那意味着部署
 * 已整体放弃审计行。把本行排空进链是第 3 档，不在这里实现；这里实现的是排空的**前置检查**：
 *
 * <ul>
 *   <li>**不重复终局行。** 第 2 档在提交之后以尽力而为的方式内联追加终局句，故一行仍写着 `pending` 的记录
 *       可能**已经在链上**。`markAlreadyTerminalAsDispatched()` 与 `markDispatchedIfTerminal` 按
 *       `execution_id` 找到既有行、把 outbox 行标成已派发，而不是补第二条；`drainable` 绝不把这样的行
 *       交出去。</li>
 *   <li>**粒度 `off`。** 审计策略可以整体抑制行。`off` 下不写意图、也不向排空端交出任何行 —— 配置本应
 *       抑制的终局行，绝不能由恢复路径产出。</li>
 *   <li>**保留期。** `purgeDispatchedBefore(Instant)` 给传输表封顶，且不碰 pending、sending 与 dead 行。
 *       审计记录仍是 `ai_audit_logs`。</li>
 * </ul>
 */
@Service
public class AuditTerminalOutboxService {

    /**
     * How long a dispatched outbox row is kept before an operator cleanup may delete it. The outbox is
     * a transport table, not the audit record; seven days is the default the runbook documents, and a
     * deployment may pass its own cutoff to {@link #purgeDispatchedBefore(Instant)}.
     *
     * 已派发的 outbox 行在运维清理可以删除之前保留多久。outbox 是传输表、不是审计记录；七天是运行手册
     * 写下的默认值，部署方可以把自有截止时刻传给 `purgeDispatchedBefore(Instant)`。
     */
    public static final Duration DEFAULT_RETENTION = Duration.ofDays(7);

    /**
     * Outcomes that end an execution. A row carrying one of these is the terminal row; every other row
     * of the same execution ({@code attempted}, {@code pending}) is not.
     *
     * 一次执行的终局结局。带着其中之一的行就是终局行；同一次执行的其它行（`attempted`、`pending`）不是。
     */
    private static final Set<String> TERMINAL_OUTCOMES = Set.of(
            "executed", "failed", "blocked", "refused", "declined", "not_executed",
            AuditTerminalOutbox.OUTCOME_UNKNOWN);

    private final AuditTerminalOutboxRepository repository;
    private final AuditLogRepository auditLogs;
    private final GovernancePolicyStore policy;

    public AuditTerminalOutboxService(AuditTerminalOutboxRepository repository,
                                      AuditLogRepository auditLogs,
                                      GovernancePolicyStore policy) {
        this.repository = repository;
        this.auditLogs = auditLogs;
        this.policy = policy;
    }

    /**
     * Enqueue the exact payload the terminal append would use, so the later drainer can append it
     * without rebuilding the sentence from the result.
     *
     * <p>Returns {@code null} when the governance policy's granularity is {@code off}: the terminal
     * sentence is one the configuration suppresses, so writing an intent for it would leave a row no
     * drainer may ever deliver. The engine ignores the return value; the business transaction still
     * commits.
     *
     * 把终局追加**本来会用**的那份载荷入队，好让后续的排空端不必从结果重新拼那句话就能追加它。
     *
     * <p>治理策略粒度为 `off` 时返回 `null`：那句话本就是配置要抑制的，为它写意图只会留下一行任何排空端
     * 都不得投递的记录。引擎不读这个返回值；业务事务照常提交。
     */
    public AuditTerminalOutbox enqueue(String executionId, String action, String userId, String detail,
                                       boolean error, String outcome, String tool,
                                       String conversationId, String authorizationBasis) {
        if (suppressedByGranularity()) {
            return null;
        }
        return repository.save(new AuditTerminalOutbox(executionId, action, userId, detail, error,
                outcome, tool, conversationId, authorizationBasis, Instant.now()));
    }

    /**
     * The row one execution enqueued, if it has one.
     *
     * 一次执行入队的那一行，若有。
     */
    public Optional<AuditTerminalOutbox> findByExecutionId(String executionId) {
        return repository.findByExecutionId(executionId);
    }

    /**
     * Whether the policy in force suppresses audit rows entirely ({@code granularity = off}).
     *
     * 生效中的策略是否整体抑制审计行（`granularity = off`）。
     */
    public boolean suppressedByGranularity() {
        return policy != null && "off".equals(policy.granularity());
    }

    /**
     * Mark this row dispatched when its terminal sentence is already on the chain, naming the row
     * that carries it. Returns whether it did.
     *
     * <p>This is the duplicate guard the drainer's rollout needs. Level 2 writes the terminal row
     * inline, so the first drain would otherwise append every pre-existing {@code pending} row a
     * second time. The lookup is by {@code execution_id}, which no other execution shares.
     *
     * 终局句已在链上时，把本行标成已派发，并点名承载它的那一行。返回是否标了。
     *
     * <p>这正是排空端上线时需要的防重守卫。第 2 档会内联写下终局行，故没有这一步时，第一次排空会给每一条
     * 既有的 `pending` 行补上第二条。查找按 `execution_id` 进行，没有别的执行会共享它。
     */
    @Transactional
    public boolean markDispatchedIfTerminal(AuditTerminalOutbox row) {
        Optional<AuditLog> terminal = terminalRow(row.getExecutionId());
        if (terminal.isEmpty()) {
            return false;
        }
        row.markDispatched(terminal.get().getId(), Instant.now());
        repository.save(row);
        return true;
    }

    /**
     * Walk every {@code pending} row and mark the ones whose terminal row already exists. Run once
     * when a drainer is enabled, before it appends anything.
     *
     * <p>Returns how many rows were marked. A row whose inline append failed stays {@code pending}
     * and is handed to the drainer, which is exactly the row the outbox exists for.
     *
     * 巡检每一条 `pending` 行，把终局行已存在的那些标成已派发。排空端启用时、在追加任何东西之前跑一次。
     *
     * <p>返回标记了多少行。内联追加失败的行保持 `pending`、会被交给排空端 —— 那正是 outbox 存在的理由。
     */
    @Transactional
    public int markAlreadyTerminalAsDispatched() {
        int marked = 0;
        for (AuditTerminalOutbox row : repository.findByStatusOrderByIdAsc(
                AuditTerminalOutbox.STATUS_PENDING)) {
            if (markDispatchedIfTerminal(row)) {
                marked++;
            }
        }
        return marked;
    }

    /**
     * The due rows a drainer may append, oldest first and at most {@code limit} of them.
     *
     * <p>Empty when the policy granularity is {@code off}, and empty when there is nothing due. Rows
     * whose terminal row is already on the chain are filtered out as a second guard: a drainer that
     * forgets the pre-flight still cannot duplicate a sentence, though it should call {@link
     * #markAlreadyTerminalAsDispatched()} so those rows stop being read.
     *
     * 排空端可以追加的到期行，最早的在前，最多 `limit` 条。
     *
     * <p>策略粒度为 `off` 时为空，没有到期行时也为空。终局行已在链上的行会被滤掉，作为**第二道**守卫：
     * 忘了前置检查的排空端仍补不出重复的句子，不过它应当调用 `markAlreadyTerminalAsDispatched()`，
     * 好让那些行不再被读到。
     */
    public List<AuditTerminalOutbox> drainable(Instant now, int limit) {
        if (limit <= 0 || suppressedByGranularity()) {
            return List.of();
        }
        List<AuditTerminalOutbox> due =
                repository.findByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(
                        AuditTerminalOutbox.STATUS_PENDING, now, PageRequest.of(0, limit));
        if (due.isEmpty()) {
            return due;
        }
        Set<String> onTheChain = auditLogs
                .findByExecutionIdIn(due.stream().map(AuditTerminalOutbox::getExecutionId).toList())
                .stream()
                .filter(row -> TERMINAL_OUTCOMES.contains(row.getOutcome()))
                .map(AuditLog::getExecutionId)
                .collect(Collectors.toSet());
        return due.stream()
                .filter(row -> !onTheChain.contains(row.getExecutionId()))
                .toList();
    }

    /**
     * Delete dispatched rows older than the cutoff. Returns how many were deleted. Pending, sending
     * and dead rows are never touched: a dead row is a counted incident, not garbage.
     *
     * 删除早于截止时刻的已派发行，返回删了多少条。pending、sending 与 dead 行一律不碰：死信是被计数的
     * 事件，不是垃圾。
     */
    @Transactional
    public int purgeDispatchedBefore(Instant cutoff) {
        return repository.deleteDispatchedBefore(AuditTerminalOutbox.STATUS_DISPATCHED, cutoff);
    }

    /**
     * The same, with the retention expressed as a duration from now — the form an operator runbook
     * uses.
     *
     * 同上，保留期以「从现在起的一段时长」表达 —— 运维运行手册用的正是这种写法。
     */
    @Transactional
    public int purgeDispatched(Duration retention) {
        return purgeDispatchedBefore(Instant.now().minus(retention));
    }

    /**
     * The same, using {@link #DEFAULT_RETENTION} — the runbook's default.
     *
     * 同上，使用 `DEFAULT_RETENTION` —— 运行手册的默认值。
     */
    @Transactional
    public int purgeDispatched() {
        return purgeDispatched(DEFAULT_RETENTION);
    }

    private Optional<AuditLog> terminalRow(String executionId) {
        return auditLogs.findByExecutionIdOrderByIdAsc(executionId).stream()
                .filter(row -> TERMINAL_OUTCOMES.contains(row.getOutcome()))
                .reduce((earlier, later) -> later);
    }
}
