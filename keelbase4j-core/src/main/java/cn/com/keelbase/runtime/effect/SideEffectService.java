// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.effect;

import cn.com.keelbase.protocol.CanonicalJson;
import cn.com.keelbase.protocol.Json;
import cn.com.keelbase.runtime.audit.AuditService;
import cn.com.keelbase.runtime.domain.FollowUp;
import cn.com.keelbase.runtime.domain.FollowUpRepository;
import cn.com.keelbase.runtime.identity.Principal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

/**
 * Records and revokes AI write side effects.
 *
 * <p>Idempotency is content-derived (user + tool + args), so re-running the same call reuses the
 * existing effect instead of writing twice. A <em>concurrent</em> duplicate — two calls that both
 * miss the lookup — is resolved the same way: the unique key rejects the loser, which then re-reads
 * and returns the row the winner wrote. That is the frozen {@code unique_conflict_idempotent}
 * disposition: skip, never fork, and never surface a spurious failure. Only a conflict on this key
 * is treated that way; any other integrity failure is still a real failure.
 *
 * <p>Revocation is class-aware: a {@code local_compensate} effect is undone in place — by the
 * compensator its type registers ({@link SideEffectCompensator}), or, for the sample module's own
 * entity, by the built-in soft delete; an external one is never claimed to be "reverted".
 *
 * <p><b>A revocation is audited, and that is not decoration.</b> It used to write the ledger row and
 * the soft delete and nothing else, so the chain went on describing a write and never that somebody
 * undid it — and "who undid what" is the one question the operation exists to answer. Every other
 * governance transition already writes a line; this one was an omission. The row carries the acting
 * user, so the trace answers it without a second table.
 *
 * <p>记录与撤销 AI 的写副作用。
 *
 * <p>幂等由内容推导（user + tool + args），故重复同一次调用会**复用**已有 effect、而不是写两次。**并发**
 * 重复——两次调用都没查到时——用同一条路解决：唯一键拒绝输家，输家再读回赢家写的行、把它返回。这就是冻结的
 * `unique_conflict_idempotent` 处置：**跳过、绝不分裂、绝不冒出假失败**。只有这个键上的冲突才这样处理；
 * 其它完整性失败仍然是真失败。
 *
 * <p>撤销是**分档**的：{@code local_compensate} 的 effect **就地**撤销 —— 由它的类型注册的补偿器
 * （{@link SideEffectCompensator}）执行，或者是样例模块自己那个实体走内置的软删；而外部那种**绝不**宣称
 * 「已还原」。
 *
 * <p>**撤销是要进审计的，这不是装饰。** 它过去只写账本行与软删、别的什么都不写，于是链继续描述着一次写、
 * **从不描述有人把它撤了**——而「谁撤了什么」正是这个操作存在的唯一理由。其它每一次治理状态迁移都写了行；
 * 这一处是**遗漏**。行里带着执行者，所以轨迹不需要第二张表就能回答它。
 */
@Service
public class SideEffectService {

    private static final Logger LOG = LoggerFactory.getLogger(SideEffectService.class);

    private final SideEffectRepository repository;
    private final FollowUpRepository followUps;
    private final AuditService audit;
    /**
     * The local compensators a deployment registered, by {@code resultType}. An empty map means "the
     * runtime's own sample entity is the only locally revocable type" — exactly what this class did
     * before the seam.
     *
     * 部署注册的本地补偿器，按 {@code resultType} 索引。空表意味着「本运行时自己那个样例实体是唯一可本地撤销
     * 的类型」—— 正是这条缝出现之前这个类的行为。
     */
    private final Map<String, SideEffectCompensator> compensators;

    /**
     * Records a failed attempt after the failed transaction has rolled back. Optional for the same
     * reason the short constructors are kept: this class lives in a published artifact and a caller
     * that builds it by hand has nothing to inject.
     *
     * 在失败的事务回滚之后记下这次尝试。做成可选，理由与保留短构造器相同：这个类住在一个**已发布**的
     * artifact 里，而手工构造它的调用方没有东西可注入。
     */
    private RevocationTransactions transactions;

    /**
     * The pre-seam shape, kept because a published artifact carries it: no compensators, so only the
     * runtime's own sample entity is locally revocable.
     *
     * 缝出现之前的形状，因**已发布的 artifact 带着它**而保留：没有补偿器，故只有运行时自己那个样例实体可本地撤销。
     */
    public SideEffectService(SideEffectRepository repository, FollowUpRepository followUps,
                            AuditService audit) {
        this(repository, followUps, audit, List.of());
    }

    /**
     * The same, with the deployment's compensators. Two beans may not claim one {@code resultType}:
     * that fails here, at startup, rather than being silently resolved at revoke time.
     *
     * 同上，另带部署的补偿器。两个 bean **不得**认领同一个 {@code resultType}：在这里、也就是启动时失败，
     * 而不是等到撤销那一刻才悄悄定夺。
     */
    @Autowired
    public SideEffectService(SideEffectRepository repository, FollowUpRepository followUps,
                            AuditService audit, List<SideEffectCompensator> compensators) {
        this.repository = repository;
        this.followUps = followUps;
        this.audit = audit;
        Map<String, SideEffectCompensator> byType = new LinkedHashMap<>();
        for (SideEffectCompensator compensator : compensators) {
            SideEffectCompensator clash = byType.putIfAbsent(compensator.resultType(), compensator);
            if (clash != null) {
                throw new IllegalStateException("two compensators claim resultType="
                        + compensator.resultType() + ": " + clash.getClass().getName() + " and "
                        + compensator.getClass().getName());
            }
        }
        this.compensators = Map.copyOf(byType);
    }

    /**
     * Record the effect for this call, or reuse the one this content already produced.
     *
     * <p>Deliberately not {@code @Transactional}: the insert must be able to fail and roll back
     * <em>on its own</em>, so the retry below reads from a fresh persistence context. Wrapping both
     * in one transaction would poison it on the first conflict (the persistence context is unusable
     * after a constraint violation), and would keep working on H2 only by accident.
     */
    /**
     * Records the effect, with what the tool produced left uncaptured.
     *
     * <p>Kept as the shorter call for a caller that has no result to hand over; the runtime's own path
     * uses {@link #record(Principal, String, String, String, String, String, String)} and passes one.
     *
     * 记下这次副作用，**不捕获**工具产出了什么。留给手上没有结果的调用方；运行时自己那条路走下面那个
     * 重载、并把结果交进来。
     */
    public SideEffect record(Principal principal, String toolName, String resultType, String resultId,
                             String argsJson, String revokeClass) {
        return record(principal, toolName, resultType, resultId, argsJson, revokeClass, null);
    }

    /**
     * The same, carrying the tool's own result — the frozen {@code traceItem}'s {@code afterSnapshot}.
     *
     * <p>An overload rather than a change to the method above it: this class lives in a published
     * artifact, and a signature that gains a parameter breaks a caller that has none to pass.
     *
     * 同上，另外带着工具**自己的结果** —— 也就是冻结 `traceItem` 的 `afterSnapshot`。
     *
     * <p>做成**重载**、而不去改上面那个方法：这个类住在一个**已发布**的 artifact 里，而签名多一个参数会让
     * 手上没有这个值的调用方编译不过。
     */
    public SideEffect record(Principal principal, String toolName, String resultType, String resultId,
                             String argsJson, String revokeClass, String afterSnapshot) {
        return record(principal, toolName, resultType, resultId, argsJson, revokeClass, afterSnapshot,
                null);
    }

    /**
     * The same, plus the conversation whose call produced this effect — the half a decision trace
     * needs to show the write a conversation proposed.
     *
     * <p>An overload, for the reason the shorter one above it is an overload: this class lives in a
     * published artifact. The idempotency key is unchanged — it folds in the user, the tool and the
     * arguments, and a conversation is none of those — so the same call still reuses its effect
     * whichever conversation it arrived in.
     *
     * 同上，另加产出这一副作用的那次调用所属的**会话** —— 决策轨迹要显示某条会话提议的那次写，靠的正是这一半。
     *
     * <p>做成**重载**，理由与上面那个短重载相同：这个类住在一个**已发布**的 artifact 里。幂等键**不变** —— 它折进的是
     * 用户、工具与参数，会话不在这三者之中 —— 所以同一次调用无论从哪条会话来，都仍复用它自己的 effect。
     */
    public SideEffect record(Principal principal, String toolName, String resultType, String resultId,
                             String argsJson, String revokeClass, String afterSnapshot,
                             String conversationId) {
        return record(principal, toolName, resultType, resultId, argsJson, revokeClass, null,
                afterSnapshot, conversationId);
    }

    /**
     * The same, plus the row as it was before this call changed it — the frozen {@code traceItem}'s
     * {@code beforeSnapshot}, which the tool supplies because the runtime cannot read a host table it
     * was never told about.
     *
     * <p>An overload, for the reason the one above it is an overload: this class lives in a published
     * artifact. A create passes null — there was no row — and the shorter call above does exactly that.
     *
     * 同上，另加这一行在被这次调用改**之前**的样子 —— 冻结 `traceItem` 的 `beforeSnapshot`，由**工具**提供，
     * 因为运行时读不到一张**从未被告知过**的宿主表。
     *
     * <p>做成**重载**，理由与上面那个相同：这个类住在一个**已发布**的 artifact 里。**新建**传 null —— 那时没有行
     * —— 上面那个短调用做的正是这件事。
     */
    public SideEffect record(Principal principal, String toolName, String resultType, String resultId,
                             String argsJson, String revokeClass, String beforeSnapshot,
                             String afterSnapshot, String conversationId) {
        return record(principal, toolName, resultType, resultId, argsJson, revokeClass,
                beforeSnapshot, afterSnapshot, conversationId, null);
    }

    /**
     * The same, plus the execution that wrote this effect — the key that pairs the row with that
     * attempt's intent and result rows.
     *
     * <p>An overload, for the reason the shorter one above it is an overload: this class lives in a
     * published artifact. When the content-derived lookup finds an existing row, the row is returned
     * as it stands — <b>its execution id is not overwritten</b>. The id belongs to the execution that
     * actually wrote the effect; the attempt now asking is a reuse, and its own id lives on its own
     * audit rows. Rewriting it here would relabel a write that already happened, on a path that wrote
     * nothing.
     *
     * <p><b>Inside the engine's business transaction</b> (W44 level 2), the lookup below and the
     * claim taken before the call make a conflict on this key unreachable: only the claim holder
     * reaches here, and a prior effect would have been reused before the claim. If a conflict still
     * occurs, the violation is rethrown and the transaction rolls back, rather than re-reading a
     * poisoned persistence context — the price of making the effect atomic with the business write.
     *
     * 同上，另加写下这个 effect 的**执行** —— 正是它把本行与那次尝试的 intent 行、结果行配到一起。
     *
     * <p>做成**重载**，理由与上面那个短重载相同：这个类住在一个**已发布**的 artifact 里。内容推导的查找若找到
     * 既有行，就**原样**返回 —— **不覆盖它的执行 id**。id 属于**真正写下**这个 effect 的那次执行；此刻来问的
     * 是一次**复用**，它自己的 id 记在它自己的审计行上。在这里改写它，等于在一条什么都没写的路径上，给一次
     * **已经发生**的写重新贴标签。
     *
     * <p>**在引擎的业务事务里**（W44 第 2 档），下面的查找与调用前取得的占位让这个键上的冲突不可达：
     * 只有占位持有者会走到这里，而既有的 effect 会在占位之前被复用。若冲突仍然发生，违例会被重新抛出、
     * 事务回滚，而不是在被毒化的持久化上下文里重读 —— 这是让 effect 与业务写原子的代价。
     */
    public SideEffect record(Principal principal, String toolName, String resultType, String resultId,
                             String argsJson, String revokeClass, String beforeSnapshot,
                             String afterSnapshot, String conversationId, String executionId) {
        String key = idempotencyKey(principal.userId(), toolName, argsJson);
        Optional<SideEffect> existing = repository.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            return existing.get();
        }
        try {
            return repository.saveAndFlush(new SideEffect(
                    key, principal.userId(), toolName, resultType, resultId, revokeClass,
                    argsHash(argsJson), beforeSnapshot, afterSnapshot, conversationId, executionId));
        } catch (DataIntegrityViolationException race) {
            // Inside the engine's business transaction the re-read below would run on a persistence
            // context the failed flush already poisoned, and the transaction is effectively
            // rollback-only; the honest answer there is the violation itself, so the business write
            // rolls back with the effect (the cost stated for level 2). Outside a transaction the
            // re-read is still safe and is what makes a concurrent same-key call a skip, not a
            // failure.
            //
            // 在引擎的业务事务里，下面那次重读会跑在失败 flush 已经毒化的持久化上下文上，事务实际已是
            // rollback-only；那里诚实的答案是把这个违例原样抛出，让业务写随 effect 一起回滚（第 2 档写明的
            // 代价）。不在事务里时，重读仍然安全，也正是它把一次并发的同键调用变成「跳过」而不是「失败」。
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                throw race;
            }
            return repository.findByIdempotencyKey(key).orElseThrow(() -> race);
        }
    }

    /**
     * The seam Spring uses to record a failed attempt outside this method's transaction. Package
     * visible and optional: a hand-built instance keeps the published constructors' behaviour.
     *
     * Spring 记录失败尝试的那条缝，独立于本方法的事务。包内可见且可选：手工构造的实例保持已发布构造器的行为。
     */
    @Autowired(required = false)
    void setRevocationTransactions(RevocationTransactions transactions) {
        this.transactions = transactions;
    }

    @Transactional
    public SideEffect revoke(Long effectId, Principal principal) {
        try {
            return revokeInTransaction(effectId, principal);
        } catch (RevokeAttemptFailed failed) {
            recordFailedAttempt(failed.effectId, principal.userId(), failed.compensationFailure);
            throw failed.compensationFailure;
        }
    }

    private SideEffect revokeInTransaction(Long effectId, Principal principal) {
        SideEffect effect = repository.findById(effectId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown side effect"));
        if (!principal.isManager() && !principal.userId().equals(effect.getUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "not your side effect");
        }
        if ("none".equals(effect.getRevokeClass())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "effect is not revocable");
        }
        if ("revoked".equals(effect.getRevokeStatus())) {
            return effect; // idempotent revoke
        }
        if ("local_compensate".equals(effect.getRevokeClass())) {
            try {
                compensateLocally(effect);
            } catch (RuntimeException compensationFailure) {
                // Wrapped so the outer catch knows this is a failed attempt, not a refusal before the
                // attempt (an unknown effect, somebody else's, or a non-revocable one). Those stay
                // unmarked: a stranger must not be able to write a failure onto another caller's row.
                //
                // 包起来，好让外层知道这是**尝试之后**的失败，而不是尝试之前的拒绝（effect 不存在、不是你的、
                // 不可撤销）。那些不标记：陌生人不该能往别人的行上写一笔失败。
                throw new RevokeAttemptFailed(effectId, compensationFailure);
            }
            effect.setRevokeStatus("revoked");
        } else {
            // governed_external etc. are out of scope for G1 — honest "compensating", never "revoked".
            effect.setRevokeStatus("compensating");
        }
        SideEffect saved = repository.save(effect);
        // The actor, not the effect's owner: an operator revoking somebody else's effect is exactly
        // the case the trace has to be able to name. Written after the row moves, so a revoke that
        // throws on the way (an unreachable target, say) leaves no line claiming it happened. Such an
        // attempt is not silent either: once this transaction rolls back, RevocationTransactions marks
        // the effect `revoke_failed` and appends an `effect_revoke + failed` row on the chain, each in
        // a transaction of its own. What stays absent is the success-shaped line, not the fact that
        // somebody tried.
        //
        // The action is the contract's own `effect_revoke`, not `tool_call`: v2 added that value to
        // the frozen vocabulary for this exact act — a revocation of a real AI side effect leaves a
        // line, where before the status moved with no AI audit trail at all (the escape this closed).
        // Writing `tool_call` for it kept the row inside the vocabulary but flattened a revocation
        // into an ordinary call, which is what a reader of the audit — or a rate computed from it —
        // could no longer tell apart.
        //
        // 动作取契约自己的 `effect_revoke`、不是 `tool_call`：v2 正是**为了这一动作**把该值加进冻结词表
        // ——对**真实** AI 副作用的撤销要留一行，而在此之前状态变了却没有 AI 审计留痕（正是它堵上的那个
        // 逃逸口）。写成 `tool_call` 虽然仍在词表内，却把一次撤销抹平成了普通调用——读审计的人、以及从审计
        // 里算出来的率，从此分不出这一行是什么。
        //
        // 失败的尝试也不是无声的：本事务回滚之后，`RevocationTransactions` 用各自独立的事务把 effect 标成
        // `revoke_failed`、并在链上追加一行 `effect_revoke + failed`。缺席的是**成功形状**的那一行，不是
        // 「有人试过」这个事实。
        audit.append("effect_revoke", principal.userId(),
                saved.getToolName() + " revoked (effect " + saved.getId() + ", "
                        + saved.getRevokeClass() + " -> " + saved.getRevokeStatus() + ")",
                false, "revoked", saved.getToolName());
        return saved;
    }

    /**
     * Leave the failed attempt where a reader can find it: on the effect row
     * ({@code revoke_status = revoke_failed}) and on the audit chain
     * ({@code effect_revoke + failed}). Both are written in transactions of their own, because the
     * attempt's transaction is about to roll back. They are separate writes so one failing cannot
     * cost the other; the original compensation failure is what the caller must see either way. A
     * retry is allowed — {@link #revoke} only short-circuits on {@code revoked}.
     *
     * 把这次失败尝试留在读的人找得到的地方：effect 行上（{@code revoke_status = revoke_failed}）与审计链上
     * （{@code effect_revoke + failed}）。两者都用**各自的事务**写，因为那次尝试的事务即将回滚。分开写是为了
     * 一个失败不让另一个也丢；无论哪种情况，调用方必须看到的是原来的补偿失败。重试是允许的 ——
     * {@link #revoke} 只在 {@code revoked} 上短路。
     */
    private void recordFailedAttempt(Long effectId, String actor, RuntimeException compensationFailure) {
        if (transactions == null) {
            LOG.warn("a failed revocation of effect {} was not recorded: no transaction helper", effectId);
            return;
        }
        try {
            transactions.markFailed(effectId);
        } catch (RuntimeException notRecorded) {
            // The original failure is what the caller must see; a failed record is reported and lost.
            // 调用方必须看到的是原失败；记录失败只报告、不掩盖。
            LOG.warn("a failed revocation of effect {} was not marked: {}", effectId,
                    notRecorded.toString());
        }
        try {
            transactions.appendFailed(effectId, actor, compensationFailure.getMessage());
        } catch (RuntimeException notRecorded) {
            LOG.warn("a failed revocation of effect {} was not put on the chain: {}", effectId,
                    notRecorded.toString());
        }
    }

    /**
     * The compensation threw after the checks passed. It carries the original exception so the web
     * layer still answers with the status the compensator chose (404, 409, ...).
     *
     * 检查通过之后补偿抛了异常。它带着原异常，好让 web 层仍按补偿器选的状态作答（404、409……）。
     */
    private static final class RevokeAttemptFailed extends RuntimeException {

        private final Long effectId;
        private final RuntimeException compensationFailure;

        private RevokeAttemptFailed(Long effectId, RuntimeException compensationFailure) {
            super(compensationFailure.getMessage(), null, false, false);
            this.effectId = effectId;
            this.compensationFailure = compensationFailure;
        }
    }

    /**
     * The effect this content already produced, if any — the same key {@link #record} would compute,
     * asked <em>before</em> a tool runs rather than after. See
     * {@code GovernedExecutionEngine#reuseIfAlreadyExecuted} for why the asking has to come first: the
     * key describes a write only if there can be at most one write under it, and a probe after the
     * fact cannot make that true.
     *
     * <p>Returns the row whatever its revoke status — the caller decides what a revoked key means. A
     * probe that filtered revoked rows out would report "this call is new" about a call that is not.
     *
     * <p>某个内容的 effect 是否已经存在——与 {@link #record} 会算出的**同一个键**，但问的时机是**工具执行
     * 之前**而非之后。为何必须先问，见 `GovernedExecutionEngine#reuseIfAlreadyExecuted`：**只有当同一个键下
     * 至多只有一次写时，这个键才真的在描述一次写**，而事后探测做不到这一点。
     *
     * <p>无论撤销状态如何都返回该行——**撤销过的键意味着什么，由调用方决定**。把已撤销的行过滤掉，会让探测
     * 对一次并非新调用的事情报告「这是新调用」。
     */
    public Optional<SideEffect> existingFor(Principal principal, String toolName, String argsJson) {
        return repository.findByIdempotencyKey(idempotencyKey(principal.userId(), toolName, argsJson));
    }

    /**
     * Perform the local undo this effect's type declares. A registered compensator wins — including
     * for the runtime's own sample entity, so a deployment can replace that path rather than live
     * beside it. With nothing registered for the type, only {@code follow_up} has a path, which is
     * what this class knew before the seam existed; any other type is refused with a conflict that
     * names what is missing, because whoever reads it should be able to tell what to register.
     *
     * 执行这个 effect 的类型自己声明的就地撤销。**注册的补偿器优先** —— 对运行时自己那个样例实体也一样，于是
     * 部署可以**替换**那条路，而不是与它并存。类型上什么都没注册时，只有 {@code follow_up} 有条路 —— 那正是
     * 这条缝出现之前这个类知道的事；别的类型以一句**点名缺什么**的冲突被拒，因为读到它的人应当能看出该注册什么。
     */
    private void compensateLocally(SideEffect effect) {
        SideEffectCompensator registered = compensators.get(effect.getResultType());
        if (registered != null) {
            registered.compensate(effect);
            return;
        }
        if (!"follow_up".equals(effect.getResultType())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "no local compensation registered for resultType=" + effect.getResultType()
                            + " — register a SideEffectCompensator for it");
        }
        FollowUp target = followUps.findById(ResultIds.asLong(effect.getResultId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "target not found"));
        target.setDeletedAt(Instant.now());
        followUps.save(target);
    }

    /**
     * The key a claim and its effect share. The arguments are put in their order-free form first:
     * the key must describe the call, not the iteration order of the map that carried it — otherwise
     * two spellings of one logical call take two keys, and a retry after a restart writes again.
     *
     * <p>This is the single point every key derivation passes through ({@code WriteClaimService.keyFor}
     * delegates here, and claim, settle, release, reuse and record all use one of the two), so a host
     * calling {@link #record} or {@link #existingFor} directly cannot bypass the normalisation.
     *
     * <p>写声明与副作用共用的键。求哈希前先把参数换成**与顺序无关**的形态：键要描述这次调用，而不是
     * 承载它的 map 的迭代序 —— 否则同一次逻辑调用的两种拼写会拿到两个键，重启后的重试会再写一次。
     *
     * <p>**每一条键推导都经过这里**（{@code WriteClaimService.keyFor} 委托本方法，claim、settle、
     * release、复用与 record 用的都是这两者之一），故宿主直接调 {@link #record} 或 {@link #existingFor}
     * 也绕不过这次规范化。
     */
    static String idempotencyKey(String userId, String toolName, String argsJson) {
        return sha256Hex(userId + ":" + toolName + ":" + stableArgs(argsJson));
    }

    /**
     * The arguments in their order-free form. A string that is not JSON is kept as it is: this
     * method is also reached from host-facing entry points that handed in text, and an input that
     * could be hashed before must not start throwing here.
     *
     * <p>参数的与顺序无关形态。不是 JSON 的串原样保留：本方法也会被宿主入口以文本到达，过去能求哈希的
     * 输入不该从此在这里抛异常。
     */
    private static String stableArgs(String argsJson) {
        try {
            return CanonicalJson.stable(Json.parse(argsJson));
        } catch (RuntimeException notJson) {
            return argsJson;
        }
    }

    /** The arguments' own hash — what the console reads as {@code argsHash}. See {@link SideEffect}. */
    static String argsHash(String argsJson) {
        return sha256Hex(stableArgs(argsJson));
    }

    private static String sha256Hex(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
