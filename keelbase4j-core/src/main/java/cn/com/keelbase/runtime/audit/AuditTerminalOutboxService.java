// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.audit;

import cn.com.keelbase.runtime.governance.GovernancePolicyStore;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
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
 * {@code off}, where the deployment has opted out of audit rows altogether. No scheduler is added
 * here; what is implemented is the pre-flight and the atomic dispatch step a drainer will call:
 *
 * <ul>
 *   <li><b>No duplicate terminal row.</b> The inline terminal append takes the outbox row's lock and
 *       marks the row dispatched. A row a crash left {@code pending} may still already be on the
 *       chain; {@link #markAlreadyTerminalAsDispatched()} and {@link #markDispatchedIfTerminal} find
 *       that row by {@code execution_id} and mark the outbox row dispatched instead of appending a
 *       second one. {@link #drainable} excludes such rows in SQL.</li>
 *   <li><b>One drainer per row.</b> {@link #claimForDispatch} leases due rows into {@code sending};
 *       a live lease is not taken twice and an expired one becomes due again.</li>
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
 * 已整体放弃审计行。这里不新增调度器；这里实现的是排空端将要调用的**前置检查**与**原子派发步骤**：
 *
 * <ul>
 *   <li>**不重复终局行。** 内联终局追加取 outbox 行的锁，并把该行标成已派发。崩溃留下的 `pending` 行仍
 *       可能已经在链上；`markAlreadyTerminalAsDispatched()` 与 `markDispatchedIfTerminal` 按
 *       `execution_id` 找到既有行、把 outbox 行标成已派发，而不是补第二条。`drainable` 在 SQL 里排除
 *       这些行。</li>
 *   <li>**一行只给一个排空端。** `claimForDispatch` 把到期行租成 `sending`；活租约不会被第二次取走，
 *       过期租约重新到期。</li>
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
        // Re-read under the row lock: the inline append and the drainer take the same lock, so the
        // chain check and the append cannot interleave (review O2).
        //
        // 在行锁下重读：内联追加与排空端取同一把锁，故链检查与追加不会交错（复核 O2）。
        AuditTerminalOutbox locked =
                repository.findByExecutionIdForUpdate(row.getExecutionId()).orElse(null);
        if (locked == null || !AuditTerminalOutbox.STATUS_PENDING.equals(locked.getStatus())) {
            return false;
        }
        Optional<AuditLog> terminal = terminalRow(locked.getExecutionId());
        if (terminal.isEmpty()) {
            return false;
        }
        locked.markDispatched(terminal.get().getId(), Instant.now());
        repository.save(locked);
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
     * The due rows a drainer may append: {@code pending} rows whose next attempt arrived, and
     * {@code sending} rows whose lease ran out, oldest first and at most {@code limit} of them.
     *
     * <p>Empty when the policy granularity is {@code off}. Rows whose execution already has a
     * terminal row are excluded <b>in SQL</b>, so a page full of already-on-chain rows cannot starve
     * the drainable rows behind it (review O1). This is the read a drainer uses to plan; {@link
     * #claimForDispatch} is the atomic take.
     *
     * 排空端可以追加的到期行：下一次尝试已到的 `pending` 行，以及租约已过的 `sending` 行，最早的在前，
     * 最多 `limit` 条。
     *
     * <p>策略粒度为 `off` 时为空。执行已有终局行的记录**在 SQL 里**就被排除，故一页全是已在链上的行时，
     * 不会把这一页后面的可排空行饿死（复核 O1）。这是排空端用来计划的一次读；{@link #claimForDispatch}
     * 才是原子的取走。
     */
    public List<AuditTerminalOutbox> drainable(Instant now, int limit) {
        if (limit <= 0 || suppressedByGranularity()) {
            return List.of();
        }
        List<Long> ids = repository.findDispatchableIds(AuditTerminalOutbox.STATUS_PENDING,
                AuditTerminalOutbox.STATUS_SENDING, now, TERMINAL_OUTCOMES,
                PageRequest.of(0, limit));
        if (ids.isEmpty()) {
            return List.of();
        }
        List<AuditTerminalOutbox> rows = new ArrayList<>(repository.findAllById(ids));
        rows.sort(Comparator.comparing(AuditTerminalOutbox::getId));
        return rows;
    }

    /**
     * Take up to {@code limit} due rows for one drainer by leasing them into {@code sending}. Each row
     * is re-read under its lock, so two drainers never take the same row and a row that became
     * terminal after the id query is marked dispatched instead of handed out.
     *
     * <p>The lease is the fence: every take advances {@code attempts}, and {@link #dispatchLeased}
     * refuses a row whose attempt count has moved on. An expired lease is due again, so a worker that
     * died before dispatching does not strand the row.
     *
     * 为一个排空端取走到期的行，最多 `limit` 条，并把它们租成 `sending`。每一行都在自己的锁下重读，故两个
     * 排空端不会取到同一行，而在 id 查询之后才变成终局的行会被标成已派发、而不是交出去。
     *
     * <p>租约就是围栏：每次取走都推进 `attempts`，而 {@link #dispatchLeased} 会拒绝尝试计数已经变化的行。
     * 过期租约重新到期，故在派发前死掉的 worker 不会把行搁死。
     */
    @Transactional
    public List<AuditTerminalOutbox> claimForDispatch(Duration lease, int limit) {
        if (limit <= 0 || suppressedByGranularity()) {
            return List.of();
        }
        Instant now = Instant.now();
        Instant leaseUntil = now.plus(lease);
        List<Long> ids = repository.findDispatchableIds(AuditTerminalOutbox.STATUS_PENDING,
                AuditTerminalOutbox.STATUS_SENDING, now, TERMINAL_OUTCOMES,
                PageRequest.of(0, limit));
        List<AuditTerminalOutbox> taken = new ArrayList<>();
        for (Long id : ids) {
            AuditTerminalOutbox row = repository.findByIdForUpdate(id).orElse(null);
            if (row == null || !isDue(row, now)) {
                continue;
            }
            Optional<AuditLog> terminal = terminalRow(row.getExecutionId());
            if (terminal.isPresent()) {
                row.markDispatched(terminal.get().getId(), now);
                continue;
            }
            row.markSending(leaseUntil);
            taken.add(row);
        }
        return taken;
    }

    /**
     * Append the leased row's terminal sentence once, under the row lock, and mark it dispatched. A
     * row whose attempt count has moved on (its lease was taken over) or that is no longer
     * {@code sending} is left alone. Returns whether a sentence was appended; a row that already has
     * a terminal row is marked dispatched and answers false.
     *
     * 在一次行锁下把租来的行的终局句追加一次，并标成已派发。尝试计数已经变化（租约被接管）或不再是
     * `sending` 的行不碰。返回是否追加了句子；链上已有终局行的行会被标成已派发并返回 false。
     */
    @Transactional
    public boolean dispatchLeased(AuditTerminalOutbox leased, Supplier<AuditLog> append) {
        AuditTerminalOutbox row =
                repository.findByExecutionIdForUpdate(leased.getExecutionId()).orElse(null);
        if (row == null || !AuditTerminalOutbox.STATUS_SENDING.equals(row.getStatus())
                || row.getAttempts() != leased.getAttempts()) {
            return false;
        }
        Optional<AuditLog> terminal = terminalRow(row.getExecutionId());
        if (terminal.isPresent()) {
            row.markDispatched(terminal.get().getId(), Instant.now());
            return false;
        }
        AuditLog appended = append.get();
        if (appended == null) {
            // The audit policy flipped to `off` after this row was leased, so the append wrote
            // nothing. Leave the row `sending` to come due again instead of dereferencing null.
            //
            // 审计策略在这行被租出之后切到了 `off`，故追加什么都没写。让该行留在 `sending` 等待重新
            // 到期，而不是解引用 null。
            return false;
        }
        row.markDispatched(appended.getId(), Instant.now());
        return true;
    }

    /**
     * Append the terminal sentence inline, but only if this outbox row is not already on the chain
     * and no drainer holds a live lease. Runs under the row lock so it cannot interleave with the
     * pre-flight or a drainer (review O2). Returns whether it appended; a row with no outbox record
     * is appended directly (the read and remote paths have none).
     *
     * 内联追加终局句，但仅当这条 outbox 行还不在链上、且没有排空端持有活租约时。运行在行锁下，故不会与
     * 前置检查或排空端交错（复核 O2）。返回是否追加；没有 outbox 记录的行（读路径与远端路径没有）直接追加。
     */
    @Transactional
    public boolean appendTerminalInline(String executionId, Supplier<AuditLog> append) {
        AuditTerminalOutbox row =
                repository.findByExecutionIdForUpdate(executionId).orElse(null);
        if (row == null) {
            append.get();
            return true;
        }
        if (AuditTerminalOutbox.STATUS_DISPATCHED.equals(row.getStatus())) {
            return false;
        }
        if (AuditTerminalOutbox.STATUS_SENDING.equals(row.getStatus())
                && row.getClaimedUntil() != null && row.getClaimedUntil().isAfter(Instant.now())) {
            // A drainer owns the row right now; it appends, so appending here would duplicate.
            // 排空端此刻持有这一行；由它追加，这里再追加就是重复。
            return false;
        }
        AuditLog appended = append.get();
        if (appended == null) {
            // The audit policy flipped to `off` after the intent row was written, so the append
            // wrote nothing. Leave the row pending for a later drain instead of dereferencing null.
            //
            // 审计策略在意图行写下之后切到了 `off`，故追加什么都没写。让该行留在 pending 供后续排空，
            // 而不是解引用 null。
            return false;
        }
        row.markDispatched(appended.getId(), Instant.now());
        return true;
    }

    private static boolean isDue(AuditTerminalOutbox row, Instant now) {
        if (AuditTerminalOutbox.STATUS_PENDING.equals(row.getStatus())) {
            return !row.getNextAttemptAt().isAfter(now);
        }
        return AuditTerminalOutbox.STATUS_SENDING.equals(row.getStatus())
                && (row.getClaimedUntil() == null || !row.getClaimedUntil().isAfter(now));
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
