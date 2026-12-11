// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.audit;

import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Writes the terminal audit row's intent inside the business transaction (W44, option B, level 2).
 *
 * <p>The method is deliberately not {@code @Transactional}: it joins the transaction the engine opens
 * around the tool call, the side effect and the claim settlement. That joint commit is the point — a
 * committed business write always carries a row a reader can join. Draining the row into the chain is
 * level 3 and is not implemented here.
 *
 * 在业务事务里写下终局审计行的意图（W44，方案 B，第 2 档）。
 *
 * <p>本方法刻意**不是** `@Transactional`：它加入引擎围绕工具调用、副作用与写占位落定所开的那个事务。
 * **一起提交**正是要点 —— 一笔已提交的业务写总带着一行读者能连接的记录。把本行排空进链是第 3 档，不在这里
 * 实现。
 */
@Service
public class AuditTerminalOutboxService {

    private final AuditTerminalOutboxRepository repository;

    public AuditTerminalOutboxService(AuditTerminalOutboxRepository repository) {
        this.repository = repository;
    }

    /**
     * Enqueue the exact payload the terminal append would use, so the later drainer can append it
     * without rebuilding the sentence from the result.
     *
     * 把终局追加**本来会用**的那份载荷入队，好让后续的排空端不必从结果重新拼那句话就能追加它。
     */
    public AuditTerminalOutbox enqueue(String executionId, String action, String userId, String detail,
                                       boolean error, String outcome, String tool,
                                       String conversationId, String authorizationBasis) {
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
}
