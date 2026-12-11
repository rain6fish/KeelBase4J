// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.engine;

import cn.com.keelbase.protocol.CanonicalJson;
import cn.com.keelbase.protocol.ConfirmationLifecycle;
import cn.com.keelbase.runtime.audit.AuditService;
import cn.com.keelbase.runtime.audit.AuditTerminalOutbox;
import cn.com.keelbase.runtime.audit.AuditTerminalOutboxService;
import cn.com.keelbase.runtime.authz.RuleDeniedException;
import cn.com.keelbase.runtime.effect.ResultIds;
import cn.com.keelbase.runtime.effect.SideEffect;
import cn.com.keelbase.runtime.effect.SideEffectService;
import cn.com.keelbase.runtime.effect.WriteClaim;
import cn.com.keelbase.runtime.effect.WriteClaimService;
import cn.com.keelbase.runtime.governance.ConfirmationMode;
import cn.com.keelbase.runtime.governance.ConfirmationRequest;
import cn.com.keelbase.runtime.governance.ConfirmationStore;
import cn.com.keelbase.runtime.governance.ConfirmationWatchers;
import cn.com.keelbase.runtime.governance.ExecutionAxis;
import cn.com.keelbase.runtime.governance.GateDecision;
import cn.com.keelbase.runtime.governance.GovernanceService;
import cn.com.keelbase.runtime.identity.OperatorIdentity;
import cn.com.keelbase.runtime.identity.Principal;
import cn.com.keelbase.runtime.tool.AiTool;
import cn.com.keelbase.runtime.tool.ToolParameter;
import cn.com.keelbase.runtime.tool.ToolRegistry;
import cn.com.keelbase.runtime.tool.ToolResult;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.NoUniqueBeanDefinitionException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The trust loop. Every AI tool call goes through here — there is no path that executes a tool
 * while bypassing the gate, the audit, or the side-effect ledger.
 *
 * <pre>
 *   gate(risk) ─┬─ BLOCK             → audit, never execute
 *               ├─ REQUIRE_APPROVAL  → issue a token, wait for a *second person* (R4)
 *               ├─ CONFIRM           → issue a token, wait for the operator (R3)
 *               └─ ALLOW             → audit, execute, record side effect
 * </pre>
 *
 * <p>**信任闭环**。每一次 AI 工具调用都从这里过——没有哪条路径能绕过门控、审计或副作用账本去执行工具。
 *
 * <p>门控的四个出口：BLOCK 只审计、永不执行；**REQUIRE_APPROVAL 发一个 token 等第二个人**（R4）；
 * CONFIRM 发一个 token 等操作者本人（R3）；ALLOW 审计后执行并登记副作用。前两者的区别**只在于谁可以
 * 回答那张 token**——而这一点由行的 mode 记住，不由这条分支临时判断。
 */
@Service
public class GovernedExecutionEngine {

    // The reader for the snapshots this class writes. The mapper is thread-safe, so one instance
    // serves every caller.
    //
    // 本类写下的快照，用这一个读取器读回。mapper 线程安全，故一个实例够所有调用方用。
    private static final JsonMapper SNAPSHOTS = JsonMapper.builder().build();
    private static final Logger LOG = LoggerFactory.getLogger(GovernedExecutionEngine.class);

    private final ToolRegistry registry;
    private final GovernanceService governance;
    private final ConfirmationStore confirmations;
    private final SideEffectService sideEffects;
    private final WriteClaimService claims;
    private final AuditService audit;
    private final ConfirmationWatchers watchers;
    /**
     * The level-2 outbox, and the transaction that makes the business write, its effect and the
     * outbox row one commit. Both are optional: a hand-built engine keeps the published constructor's
     * behaviour, and a tool that writes remotely is routed around the transaction (see
     * {@link AiTool#writesWithinTransaction()}).
     *
     * <p>{@code keelbase.audit.terminal.mode=inline} disables both the transaction and the enqueue,
     * restoring the pre-outbox boundaries without a code change; the default is {@code outbox}.
     *
     * 第 2 档的 outbox，以及让业务写、副作用与 outbox 行成为一次提交的那个事务。两者都是可选的：
     * 手工构造的引擎保持已发布构造器的行为，而写远端的工具会绕开事务（见
     * {@link AiTool#writesWithinTransaction()}）。
     *
     * <p>`keelbase.audit.terminal.mode=inline` 同时关掉事务与入队，无需改代码即恢复 outbox 之前的边界；
     * 默认是 `outbox`。
     */
    private final AuditTerminalOutboxService outbox;
    private final TransactionTemplate businessTransaction;
    private final boolean outboxEnabled;

    public GovernedExecutionEngine(
            ToolRegistry registry,
            GovernanceService governance,
            ConfirmationStore confirmations,
            SideEffectService sideEffects,
            WriteClaimService claims,
            AuditService audit,
            ConfirmationWatchers watchers) {
        this(registry, governance, confirmations, sideEffects, claims, audit, watchers, null, null,
                "outbox");
    }

    @Autowired
    public GovernedExecutionEngine(
            ToolRegistry registry,
            GovernanceService governance,
            ConfirmationStore confirmations,
            SideEffectService sideEffects,
            WriteClaimService claims,
            AuditService audit,
            ConfirmationWatchers watchers,
            ObjectProvider<AuditTerminalOutboxService> outbox,
            ObjectProvider<PlatformTransactionManager> transactions,
            @Value("${keelbase.audit.terminal.mode:outbox}") String terminalMode) {
        this.registry = registry;
        this.governance = governance;
        this.confirmations = confirmations;
        this.sideEffects = sideEffects;
        this.claims = claims;
        this.audit = audit;
        this.watchers = watchers;
        this.outbox = outbox == null ? null : outbox.getIfUnique();
        String mode = terminalMode == null ? "outbox" : terminalMode.trim();
        if (!"outbox".equalsIgnoreCase(mode) && !"inline".equalsIgnoreCase(mode)) {
            throw new IllegalArgumentException("keelbase.audit.terminal.mode must be 'outbox' or"
                    + " 'inline', got '" + terminalMode + "'");
        }
        this.outboxEnabled = "outbox".equalsIgnoreCase(mode);
        PlatformTransactionManager manager;
        try {
            manager = transactions == null ? null : transactions.getIfAvailable();
        } catch (NoUniqueBeanDefinitionException ambiguous) {
            throw new IllegalStateException("the governed write needs one transaction manager; several"
                    + " are registered and none is primary — mark the governed datasource's manager"
                    + " primary or bind it explicitly", ambiguous);
        }
        if (manager == null && this.outbox != null && this.outboxEnabled) {
            LOG.warn("the level-2 outbox is present but no transaction manager resolved; local writes"
                    + " keep the pre-outbox boundaries");
        }
        this.businessTransaction = manager == null ? null : new TransactionTemplate(manager);
    }

    /** Gate and (if allowed) execute a tool call. */
    public ExecutionOutcome execute(String toolName, Map<String, Object> args, Principal principal) {
        return execute(toolName, args, principal, null);
    }

    /**
     * The same, recording which conversation proposed the call — the link a decision trace is built
     * on. A caller with no conversation (a task run, an MCP caller) uses the shorter call and leaves
     * every row it writes unlinked, which is what "no conversation" honestly is.
     *
     * 同上，并记下**哪条会话**提议了这次调用 —— 决策轨迹正是搭在这条链上。没有会话的调用方（任务运行、MCP 调用方）
     * 走短签名，写下的每一行都不带链 —— 而「没有会话」本来就该如此。
     */
    public ExecutionOutcome execute(String toolName, Map<String, Object> args, Principal principal,
                                    String conversationId) {
        AiTool tool = registry.require(toolName);
        GateDecision decision = governance.decide(tool, principal);
        if (decision != GateDecision.BLOCK) {
            // The arguments are checked here, on the one path every planner's proposal travels, and
            // after the block check rather than before it: telling a model its arguments are wrong
            // invites it to try again, and a blocked tool is one that retrying cannot fix.
            //
            // 参数就在**所有规划器的提议都会走的那一条路**上校验，且排在 block 检查**之后**而不是之前：
            // 告诉模型「你的参数不对」等于请它再来一次，而被策略挡住的工具是**再试也修不好**的。
            Optional<ExecutionOutcome> malformed =
                    refuseInvalidArguments(tool, args, principal, conversationId);
            if (malformed.isPresent()) {
                return malformed.get();
            }
        }
        switch (decision) {
            case BLOCK: {
                // Whether a row is an error is whether the call went the way the caller asked — the
                // rule the reference uses (`!approved`, `!result.success`). A refusal, a block and a
                // decline are all "no"; a call merely waiting on a person is not.
                //
                // The cause is read off the checks rather than named "risk policy" by hand: a tool can
                // now be blocked by the governance policy (disabled, or a role it excludes) as well as by
                // its risk level, and an audit row that said "risk policy" for a policy block would be
                // the sort of thing a reader only finds out is wrong later.
                //
                // 一行是不是「错误」，看的是这次调用**有没有按调用方所求发生** —— 参照实现用的就是这条规则
                // （`!approved`、`!result.success`）。拒绝、拦截、否决都是「没有」；而只是在等人的调用不是。
                //
                // 成因从检查里读出、而不是手写一句「risk policy」：一个工具现在既可能**按风险级**被拦，也可能被
                // **治理策略**拦下（被禁用、或角色被排除），而一行把策略拦的写成功「risk policy」的审计，属于
                // 读的人**事后才发现写错**的那种。
                var reasons = governance.reasons(tool, principal);
                String cause = reasons.checks().stream()
                        .filter(check -> !check.ok())
                        .map(cn.com.keelbase.protocol.AuthorizationReasons.Check::name)
                        .findFirst().orElse(cn.com.keelbase.protocol.GovernanceBinding.DENY_RISK_POLICY);
                // The cause word goes into the sentence a person reads; the reasons go onto the row,
                // which is where a reader asks "why was this refused" and could previously only be
                // answered by a word. Same frozen shape the caller is handed back.
                //
                // The object the call meant to touch rides in the same sentence. A blocked call writes
                // no ledger row and raises no confirmation, so without this the row said what was
                // refused and never what it was about — and no read face could recover that, because
                // the arguments left with the request. It goes on the row for the same reason the
                // reasons do: the row is what a reader asks, and a later reader cannot ask the caller.
                // The suffix is read back mechanically (the console's six-question projection), so its
                // spelling is part of this line's contract: ` · intended object #<key>`.
                //
                // 成因词进**人读的那句话**；依据进**行上** —— 读者问「凭什么拒它」的地方，而那里此前只有一个词
                // 可答。用的是**与交回调用方同一份**冻结形状。
                //
                // 这次调用**本来要动**的那条记录，就写在同一句里。被拦下的调用既不写台账、也不发确认，故没有
                // 这一段时，那一行只说得出「拒了什么」、说 **不出它是冲着什么去的** —— 而任何读面都补不回来：
                // 实参随请求一起走了。它落在行上的理由与依据相同：**行**才是读者发问的地方，而后来的人问不到
                // 调用方。这个后缀会被**机械地**读回（控制台的六问投影），故它的拼写是这一行契约的一部分：
                // ` · intended object #<key>`。
                audit.append("tool_call", principal.userId(),
                        toolName + " blocked (" + cause + ")" + intendedObject(args), true,
                        "blocked", toolName, conversationId,
                        CanonicalJson.json(reasons.toWire()));
                return new ExecutionOutcome("blocked", reasons.toWire(), null, null,
                        "blocked by " + cause);
            }
            case REQUIRE_APPROVAL: {
                // A high-impact action waits for a second person, so the row is written and its token
                // returned; nothing runs until somebody else answers it (ADR-0018). Until this branch
                // wrote a row it stopped at an audit line, and a token nobody held could not be
                // answered by anyone.
                //
                // 高影响动作要等**第二个人**，所以这里写下那一行、把 token 交回去；在别人回答它之前什么都
                // 不跑（ADR-0018）。在此之前这条分支只留一行审计就返回，没有人持有 token，也就没有人能回答它。
                ConfirmationRequest req = confirmations.create(
                        principal, toolName, CanonicalJson.json(args), tool.riskLevel(),
                        ConfirmationMode.APPROVAL, conversationId);
                audit.append("tool_call", principal.userId(), toolName + " awaiting a second person",
                        false, "pending", toolName, conversationId);
                return new ExecutionOutcome("requires_approval", null, req.getToken(), null, null);
            }
            case CONFIRM: {
                ConfirmationRequest req = confirmations.create(
                        principal, toolName, CanonicalJson.json(args), tool.riskLevel(),
                        ConfirmationMode.IMMEDIATE, conversationId);
                audit.append("tool_call", principal.userId(), toolName + " pending confirmation",
                        false, "pending", toolName, conversationId);
                return new ExecutionOutcome("pending_confirmation", null, req.getToken(), null, null);
            }
            default:
                // Allowed: the row that records the outcome carries the same frozen reasons the gate
                // decided on, so "why was this allowed" is answered from the row rather than inferred
                // from the absence of a refusal.
                //
                // 放行：记结果的那一行带着闸门**据以裁决的同一份**冻结依据，于是「凭什么放它」由行回答，
                // 而不是靠「没有拒绝」去推断。
                return run(tool, args, principal, conversationId,
                        CanonicalJson.json(governance.reasons(tool, principal).toWire()));
        }
    }

    /**
     * Refuse a proposal that names arguments its tool does not read, or omits ones it requires.
     *
     * <p><b>Why here, and not inside the tool.</b> A tool can only report the arguments it happened to
     * read: the one it was handed under a name it does not use looks to it like an argument that was
     * never sent, and the first is indistinguishable from a caller who simply left it out. Checked
     * against the tool's own declaration, both are visible at once, and they are visible <em>before</em>
     * a confirmation row exists — so a malformed proposal reaches no approver and no reviewer has to
     * work out why an approved write did nothing.
     *
     * <p>What it writes is an audit line and a status, not an exception: a refusal the model cannot see
     * is a refusal it cannot act on, and the native tool-calling loop hands this outcome straight back
     * to the model, which is what lets it correct the name and propose again.
     *
     * <p><b>A tool that declares nothing is not checked</b> — see {@link AiTool#parameters()}. That is
     * what keeps this additive; a tool opts in by declaring.
     *
     * 拒掉一份写了工具不读的参数、或漏了它必填参数的提议。
     *
     * <p><b>为什么在这里、而不是在工具里。</b>工具只能报告**它恰好读到的**那些参数：以它不用的名字塞给它的
     * 那个键，在它看来和**一个从没被送来的参数**没有区别 —— 而这两者与「调用方只是漏了它」也分不开。拿工具的
     * **自己的声明**来比，两者**一次同时可见**，而且是在**确认行存在之前**就可见 —— 于是坏提议见不到任何审批人，
     * 也没有复核者需要去琢磨「为什么一条被批准的写什么都没做」。
     *
     * <p>它留下的是**一行审计 + 一个状态**，不是异常：模型**看不见**的拒绝，它也**无法据此改正**；而原生的
     * 工具调用循环会把这个 outcome 原样交回模型 —— 这正是它能改对名字、再来一次的原因。
     *
     * <p><b>什么都没声明的工具不校验</b> —— 见 {@link AiTool#parameters()}。那正是本次改动**只是加性**的原因：
     * 工具靠**声明**来加入校验。
     */
    private Optional<ExecutionOutcome> refuseInvalidArguments(AiTool tool, Map<String, Object> args,
                                                              Principal principal,
                                                              String conversationId) {
        List<ToolParameter> declared = tool.parameters();
        if (declared.isEmpty()) {
            return Optional.empty();
        }
        Set<String> known = ToolParameter.namesOf(declared);
        List<String> problems = new ArrayList<>();
        for (String required : ToolParameter.requiredOf(declared)) {
            if (args.get(required) == null) {
                problems.add("`" + required + "` is required");
            }
        }
        for (String sent : args.keySet()) {
            if (!known.contains(sent)) {
                problems.add("`" + sent + "` is not an argument of " + tool.name());
            }
        }
        if (problems.isEmpty()) {
            return Optional.empty();
        }
        String detail = String.join("; ", problems)
                + " (expected: " + ToolParameter.describe(declared) + ")";
        audit.append("tool_call", principal.userId(), tool.name() + " refused: " + detail, true,
                "refused", tool.name(), conversationId);
        return Optional.of(new ExecutionOutcome("invalid_arguments", null, null, null, detail));
    }

    /**
     * Approve a pending confirmation and perform the write.
     *
     * <p><b>The claim comes first, and it is what makes the write single.</b> Claiming takes the row
     * out of {@code pending} atomically, so a second approval arriving at the same instant loses the
     * claim and never reaches the tool. The order that reads more naturally — check it is pending,
     * execute, then record — is the order that lets two winners through, because both check before
     * either records.
     */
    public ExecutionOutcome approve(String token, Principal principal) {
        return performApproval(confirmations.claim(token, principal, ConfirmationLifecycle.APPROVED),
                principal, ConfirmationLifecycle.IN_BAND);
    }

    /** Decline a pending confirmation — nothing is written. */
    public ExecutionOutcome decline(String token, Principal principal) {
        return performDecline(confirmations.claim(token, principal, ConfirmationLifecycle.DECLINED),
                principal, ConfirmationLifecycle.IN_BAND);
    }

    /**
     * Decide this operator's confirmation from outside the conversation — the Action Center, after the
     * dialogue has been left (ADR-0015).
     *
     * <p>Same transitions as the in-band path and the same single execution, because the claim still
     * comes first; what differs is the guards, which are the frozen lifecycle's out-of-band ones, and
     * the fact that a lost claim is reported as a no-op instead of raised as a conflict.
     */
    public OutOfBandDecision decideOutOfBand(String token, Principal principal, String decision) {
        ConfirmationStore.OutOfBandResult result = confirmations.decideOutOfBand(token, principal, decision,
                Instant.now(), ConfirmationLifecycle.DEFAULT_OFFLINE_TTL_MILLIS);
        return switch (result.outcome()) {
            case NOT_FOUND -> new OutOfBandDecision(false, null, null, "not found");
            case NOT_THIS_PATHS_ROW -> new OutOfBandDecision(false, null, null,
                    "only the operator's own immediate confirmations can be decided here");
            case ALREADY_DECIDED -> new OutOfBandDecision(false, null, null, "already decided");
            case EXPIRED -> new OutOfBandDecision(false, null, null, "the offline window has closed");
            case DECIDED -> {
                ExecutionOutcome outcome = ConfirmationLifecycle.APPROVE.equals(decision)
                        ? performApproval(result.request(), principal, ConfirmationLifecycle.OUT_OF_BAND)
                        : performDecline(result.request(), principal, ConfirmationLifecycle.OUT_OF_BAND);
                yield new OutOfBandDecision(true, "executed".equals(outcome.status()), outcome.effectId(),
                        outcome.error());
            }
        };
    }

    /**
     * Answer an approval-mode confirmation — a <em>second person</em> deciding a high-impact action
     * (ADR-0018).
     *
     * <p>Both guards live in the store, next to the conditional update that makes an answer single:
     * the row has to be an approval row, and the caller may not be its initiator. The write then runs
     * as the initiator, not as the approver.
     *
     * <p>**回答一条审批确认**——由**第二个人**裁决高影响动作（ADR-0018）。
     *
     * <p>两道守卫都在 store 里，就挨着那条让「回答只有一次」的条件更新：这一行必须是审批行，且调用者不能
     * 是它的发起人。随后这次写以**发起人**身份执行，而不是以审批人身份。
     */
    public ExecutionOutcome decideApproval(String token, Principal approver, String decision) {
        String toStatus = ConfirmationLifecycle.APPROVE.equals(decision)
                ? ConfirmationLifecycle.APPROVED
                : ConfirmationLifecycle.DECLINED;
        ConfirmationRequest req = confirmations.claimApproval(token, approver, toStatus);
        return ConfirmationLifecycle.APPROVED.equals(toStatus)
                ? performApproval(req, approver, ConfirmationLifecycle.OUT_OF_BAND)
                : performDecline(req, approver, ConfirmationLifecycle.OUT_OF_BAND);
    }

    /**
     * Run an approved-but-not-succeeded confirmation again (ADR-0018).
     *
     * <p>What it is for: an attempt that died without recording a result — the process was killed, the
     * container restarted, an external call hung. The row is left {@code approved} with a stale claim
     * and the tool never ran, and until now there was no way to ask for it a second time at all.
     *
     * <p>Refused when the token is unknown or is not an approval row, when the row is not
     * {@code approved}, when it already succeeded, and when its claim is still fresh — that last one
     * is what keeps a retry from racing a live attempt. Running it twice over is safe because the
     * write pipeline is idempotent: a retry does not produce a second side effect.
     *
     * <p>**把一条「已批准但未成功」的确认再跑一次**（ADR-0018）。
     *
     * <p>它为什么存在：一次**没记下结果就死了**的尝试——进程被杀、容器重启、外部调用挂起。那一行会停在
     * {@code approved}、带着一个过期的认领，而工具从未跑过；在此之前，根本没有任何办法再问它一次。
     *
     * <p>以下情形拒绝：token 未知或不是审批行、行不是 {@code approved}、它已经成功、以及它的认领**仍新鲜**
     * ——最后这一条正是**不让重试与在途尝试撞车**的那一条。重跑本身是安全的，因为写管道幂等：重试不会产出
     * 第二个副作用。
     */
    public ExecutionOutcome retryExecution(String token, Principal retriedBy) {
        ConfirmationRequest req = confirmations.find(token);
        if (req == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown confirmation token");
        }
        if (!ConfirmationMode.APPROVAL.equals(req.getMode())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "only an approval confirmation has an execution that can be retried");
        }
        if (req.getExecutedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "this confirmation already executed");
        }
        if (!ConfirmationLifecycle.APPROVED.equals(req.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "cannot retry a " + req.getStatus() + " confirmation");
        }
        if (!ExecutionAxis.isClaimable(req, Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "an execution attempt is still running");
        }
        // C-3: this row is an attempt, not an outcome — the same shape as an intent row, whose result
        // is the row after it (see the tail of `executeApproved`). Hence `attempted`, rather than an
        // eleventh value invented for a retry.
        //
        // C-3：这是**一次尝试**、不是一次结局 —— 与 intent 行同形（结局在它后面那一行，见
        // `executeApproved` 尾部那条）。故用 `attempted`，而不是为「重试」另造一个值。
        String executionId = newExecutionId();
        audit.append("tool_confirmation", retriedBy.userId(), req.getToolName() + " execution retried",
                false, "attempted", req.getToolName(), req.getConversationId(), null, executionId);
        return executeApproved(req, initiator(req, retriedBy), executionId);
    }

    /**
     * The approval tail, shared by every decision path: audit, execute, record the effect, then tell
     * whoever is watching.
     *
     * <p>{@code via} is recorded in the audit because the frozen lifecycle says a decision carries
     * where it was taken; the state machine does not fork on it, and neither does the wire. The frozen
     * vocabulary is {@code in_band} / {@code out_of_band} and its transitions are all taken by the
     * owner, so a second person's decision reuses {@code out_of_band} rather than inventing a word: it
     * genuinely is a decision taken outside the dialogue, and who took it is recorded as the audit's
     * subject and the row's {@code approver_id}.
     *
     * <p>**审批的尾段**，每条裁决路径共用：审计、执行、登记 effect，然后告诉正在看的人。
     *
     * <p>{@code via} 进审计，因为冻结的生命周期说一次裁决要携带**它在哪里被作出**；状态机不为它分叉，
     * 线缆也不分。冻结的词汇是 {@code in_band} / {@code out_of_band}，且它的转移**全部由 owner 做**，所以
     * 第二个人这次的裁决复用 {@code out_of_band} 而不是自己造一个词：它**确实**是在对话之外作出的裁决，
     * 而**是谁**作出的，记在审计行的人身上和该行的 {@code approver_id} 里。
     */
    private ExecutionOutcome performApproval(ConfirmationRequest req, Principal decider, String via) {
        AiTool tool = registry.require(req.getToolName());
        // The conversation is read off the row, not off this request: a confirmation is answered later
        // than it was raised, and this request has no conversation of its own.
        //
        // The approval row carries the execution it authorizes, and that is what lets the object read
        // face find it: the execution's effect names the object, the effect names its execution id, and
        // the rows of that execution now include the decision. Without it the row was invisible to
        // `objectType` + `objectId` — the write was found and the person who approved it was not.
        //
        // 会话从**行**里读、不从这次请求读：确认被回答的时刻晚于它被签发，而这次请求本身没有会话。
        //
        // 批准行带上**它所授权的那次执行**，对象读面正是凭这一点找到它：执行的 effect 点名对象、
        // effect 带执行 id，而那次执行的行如今包括这次裁决。没有它，这一行对 `objectType` + `objectId`
        // 不可见 —— 写找得到，批准它的人找不到。
        String executionId = newExecutionId();
        audit.append("tool_confirmation", decider.userId(), tool.name() + " approved (" + via + ")",
                false, "approved", tool.name(), req.getConversationId(), null, executionId);
        return executeApproved(req, initiator(req, decider), executionId);
    }

    /**
     * The execution tail: claim the attempt, run the tool, settle the row, then tell whoever is
     * watching.
     *
     * <p><b>The claim is a conditional update</b> (ADR-0018). On the ordinary approval path only one
     * caller can be here — the row was already taken out of {@code pending} — but a retry is a second
     * entry into this tail, and a claim that is read and then written lets a retry and a live attempt
     * both pass. The condition is what makes "at most one attempt" hold, and it is also what refuses
     * a row that has already succeeded.
     *
     * <p>**执行的尾段**：认领这次尝试、跑工具、落这一行的结果，然后告诉正在看的人。
     *
     * <p>**认领是条件更新**（ADR-0018）。在普通的审批路径上这里只可能有一个调用方——行早就被移出
     * {@code pending} 了——但**重试是这段尾巴的第二个入口**，而「先读后写」的认领会让重试与在途尝试
     * **都通过**。条件才是让「至多一次尝试」成立的东西，也是拒绝一条**已成功**的行的东西。
     */
    private ExecutionOutcome executeApproved(ConfirmationRequest req, Principal initiator) {
        return executeApproved(req, initiator, newExecutionId());
    }

    /**
     * The same, with the execution id the decision's own row already carries — so the approval row and
     * the attempt it started name one execution rather than two.
     *
     * 同上，并带上**裁决自己那行已经写着**的执行 id —— 好让批准行与它开启的那次尝试指同一次执行，
     * 而不是各指一次。
     */
    private ExecutionOutcome executeApproved(ConfirmationRequest req, Principal initiator,
                                             String executionId) {
        AiTool tool = registry.require(req.getToolName());
        // The row then records that an attempt took it, so an attempt that never reports back reads as
        // such instead of as "approved, nothing happened". The claim is the lease — an attempt the
        // lease has run out on derives `failed`, and may be taken again.
        Instant claimedAt = Instant.now();
        if (!confirmations.claimExecution(req.getToken(), claimedAt, ExecutionAxis.LEASE_MILLIS)) {
            return new ExecutionOutcome("error", null, null, null,
                    "execution already in progress or already completed");
        }
        // The row now carries the claim; this copy has to as well, or the save below writes the
        // pre-claim null back over it and an attempt in flight becomes invisible.
        //
        // 数据库那一行现在已经带上认领了；手上这份也必须带上，否则下面的 save 会把「认领之前」的 null
        // 写回去，一次正在进行的尝试就此变得不可见。
        req.setExecutionClaimedAt(claimedAt);
        ExecutionOutcome outcome;
        try {
            // The executed row carries the gate's structured verdict, the same snapshot the ALLOW path
            // records: the gate's stance was "ask a person", and what let the write run was that
            // person's answer — which stays on the confirmation row and the `approved` row beside this
            // one. Leaving the basis empty made "why was this allowed" unanswerable from the row that
            // actually wrote something; the two facts together, not the approval alone, are the basis.
            //
            // 执行落下的那一行带着闸门的结构化裁决，与 ALLOW 路径记下的**同一份**快照：闸门的姿态是「请人来问」，
            // 而让这次写跑起来的是**那个人的回答** —— 它留在确认行与旁边那条 `approved` 行上。依据留空，让「凭什么
            // 放它」在**真正写了东西的那一行**上答不出来；依据是**两件事合起来**，不只是那次批准本身。
            outcome = run(tool, parseArgs(req.getArgsJson()), initiator, req.getConversationId(),
                    CanonicalJson.json(governance.reasons(tool, initiator).toWire()), executionId);
        } catch (RuntimeException failed) {
            // The tool threw instead of answering. The attempt is recorded as failed and keeps its
            // claim on purpose: clearing it would say the attempt never happened, and a claim with no
            // result is exactly what the lease turns into `failed`.
            req.setExecutionError(message(failed));
            confirmations.save(req);
            throw failed;
        }
        if ("executed".equals(outcome.status())) {
            req.setExecutedAt(Instant.now());
            req.setExecutionError(null);
        } else {
            req.setExecutionError(outcome.error() == null ? "execution failed" : outcome.error());
        }
        req.setResultId(outcome.effectId());
        confirmations.save(req);
        // Last, and after the row is durable: whoever is watching the stream is told once the decision
        // is a fact, not before. An out-of-band decision reaches an open stream the same way — the
        // stream reports events, it does not execute, so telling it cannot run the tool twice.
        watchers.decided(req.getToken(), decision(ConfirmationLifecycle.APPROVE, req.getToolName(), outcome));
        return outcome;
    }

    /**
     * Who the write belongs to: the identity the row was raised under, falling back to the decider for
     * a row written before the column existed.
     *
     * <p>Reading it off the row is what lets a second person approve at all — the approver is not the
     * person whose business action this is. It also means the write runs under the identity the request
     * was raised with, rather than whatever role that person happens to hold by the time it is answered
     * (ADR-0018).
     *
     * <p>**这次写归谁**：行签发时所带的那个身份；行写在这列存在之前时，回落到裁决者。
     *
     * <p>从行里读出来，正是「第二个人可以批准」得以成立的原因——审批人不是这桩业务动作的主人。它同时
     * 意味着写跑在**请求签发时**的身份下，而不是那个人在**被回答时**恰好持有的角色下（ADR-0018）。
     */
    private static Principal initiator(ConfirmationRequest req, Principal fallback) {
        Principal stored = OperatorIdentity.fromWireJson(req.getOperatorIdentity());
        return stored != null ? stored : fallback;
    }

    private static String message(RuntimeException failed) {
        return failed.getMessage() == null ? failed.getClass().getSimpleName() : failed.getMessage();
    }

    /** The decline tail. Nothing is written, and whoever is watching is told the same way. */
    private ExecutionOutcome performDecline(ConfirmationRequest req, Principal principal, String via) {
        audit.append("tool_confirmation", principal.userId(), req.getToolName() + " declined (" + via + ")",
                true, "declined", req.getToolName(), req.getConversationId());
        ExecutionOutcome outcome =
                new ExecutionOutcome(ConfirmationLifecycle.DECLINED, null, null, null, null);
        watchers.decided(req.getToken(), decision(ConfirmationLifecycle.DECLINE, req.getToolName(), outcome));
        return outcome;
    }

    /**
     * What to tell a waiting stream. Shaped like the reference's {@code AiConfirmationDecision}: the
     * decision word, whether it approved, whether the tool ran, and the result if it did.
     */
    private Map<String, Object> decision(String decision, String toolName, ExecutionOutcome outcome) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("toolName", toolName);
        d.put("decision", decision);
        d.put("approved", "approve".equals(decision));
        d.put("success", "executed".equals(outcome.status()));
        if (outcome.effectId() != null) {
            d.put("resultId", outcome.effectId());
        }
        if (outcome.error() != null) {
            d.put("error", outcome.error());
        }
        return d;
    }

    /**
     * Execute an allowed tool, and audit it — including the case where it refuses.
     *
     * <p><b>An attempt gets its own line, written before the tool runs.</b> "Who tried" then never
     * depends on the result line, which is written after the tool's write and is best-effort: a host
     * write that lands and a bookkeeping step that does not would otherwise leave the attempt
     * unrecorded. It is not an outcome — the vocabulary says so — and the line after it is.
     *
     * <p><b>The refusal is an event, so it gets a line.</b> The audit below is composed from the
     * outcome, which means it can only be written once an outcome exists. A refusal arrives as an
     * exception — the row scope rejecting a row that is not the caller's, for instance — and control
     * leaves before that line is reached. The effect is that the audit reports what succeeded and
     * never what was attempted and refused, which is the half an operator asks about first: not "what
     * did the AI do" but "did anything reach for what it should not". Measured before it was reasoned
     * about: an out-of-scope read left no audit row at all.
     *
     * <p>The catch is deliberately narrow in what it changes and broad in what it catches. It adds a
     * line and rethrows — the call is still refused, it is only no longer silent — and it catches
     * every {@code RuntimeException} rather than filtering for the type that happens to be thrown
     * today, because a filter would leave the next kind of refusal silently unrecorded, which is the
     * defect it exists to fix. A crash inside a tool is also an attempt worth seeing.
     *
     * <p>Nothing here can roll the line back: no transaction surrounds the engine call, so the audit
     * service's own transaction commits on its own.
     *
     * <p><b>Every attempt gets one execution id, and the three rows it leaves carry it.</b> The intent
     * row, the result row and the side-effect row of one execution share the value, so a reader pairs
     * them without guessing from the conversation, the tool name and the timestamps — which cannot
     * separate two executions in one conversation, two calls to the same tool, or a call with no
     * conversation at all. The id names the <em>attempt</em>: two identical calls get two ids, and the
     * reuse branch below writes its own intent row under its own id (see that method for why it adds
     * no effect row).
     *
     * 执行一个被允许的工具，并审计它——**包括它拒绝的时候**。
     *
     * <p><b>每一次尝试有一个执行 id，它留下的三行都带着它。</b>同一次执行的 intent 行、结果行与副作用行共享
     * 这个值，于是读的人不必从会话、工具名与时间戳去猜 —— 那三样分不开同一条会话里的两次执行、同一个工具的两
     * 次调用、或一次根本没有会话的调用。这个 id 指**这次尝试**：两次相同的调用拿到两个 id，而下面的复用分支
     * 用**它自己的 id** 写下它自己的 intent 行（它为什么不新增 effect 行，见那个方法）。
     *
     * <p><b>一次尝试有自己的一行，写在工具跑之前。</b>「谁试过」于是**不**取决于结果行——那一行写在工具
     * 的写**之后**、且是 best-effort：一次落了地的宿主写、加上一步没落地的记账，本来会让这次尝试**无人
     * 记录**。它**不是结局**（词表自己这么写），**它后面那一行**才是。
     *
     * <p><b>拒绝本身就是一个事件，所以它要有一行。</b>下面那次审计是**由结果拼出来的**，也就是说只有
     * 结果存在时才写得出来。拒绝以异常到来——比如行范围驳回了一行不属于调用方的数据——控制流在到达那
     * 一行之前就离开了。后果是：审计报告「**做成了什么**」，而不报告「**尝试了什么、被拒了**」，而后者
     * 恰恰是运维第一个会问的那一半：不是「AI 做了什么」，而是「**有没有什么东西伸手去够了它不该够的**」。
     * **先测到、后推理**：一次越界读没有留下任何审计行。
     *
     * <p>这个 catch 在「改什么」上有意收窄、在「捕什么」上有意放宽。它**只加一行、再原样抛出**——调用
     * 仍然被拒，只是不再无声——并且捕**所有** {@code RuntimeException}，而不是按今天恰好抛出的那个类型
     * 过滤；因为过滤会让**下一种**拒绝继续被静默漏记，而那正是它要修的缺陷。工具内部的崩溃同样是一次
     * 值得被看见的尝试。
     *
     * <p>这里写下的行**不可能被回滚**：引擎调用外面没有事务，审计服务自己的事务独立提交。
     */
    private ExecutionOutcome run(AiTool tool, Map<String, Object> args, Principal principal,
                                 String conversationId, String authorization) {
        return run(tool, args, principal, conversationId, authorization, newExecutionId());
    }

    /**
     * The same, with the id supplied rather than minted — the approval path has already put it on the
     * decision's row, and one attempt must not answer to two names.
     *
     * 同上，id 由调用方给、不在这里生成 —— 审批路径已经把它写在裁决行上，而一次尝试不该有两个名字。
     */
    private ExecutionOutcome run(AiTool tool, Map<String, Object> args, Principal principal,
                                 String conversationId, String authorization, String executionId) {
        String argsJson = CanonicalJson.json(args);
        // One id per attempt, settled before anything is written: the intent row needs it first, and
        // every later row of this execution reads it off here. It is deliberately not derived from the
        // call's content — two identical calls are two attempts, and each must be separable. The
        // approval path supplies it because its own row was written before this method ran.
        //
        // 每次尝试一个 id，在任何行写下之前定下：intent 行最先要它，而这次执行后面的每一行都从这里取。
        // 它刻意**不**从调用的内容推导 —— 两次相同的调用就是两次尝试，必须能分开。审批路径由调用方传入，
        // 因为它自己那一行在本方法运行之前就已写下。
        boolean claimed = false;
        try {
            ExecutionOutcome reused = reuseIfAlreadyExecuted(tool, args, principal, conversationId,
                    executionId, authorization);
            if (reused != null) {
                return reused;
            }
            claimed = claimForExecution(tool, argsJson, principal, conversationId);
            // The intent row (D36 ②): written before the tool runs, so "who tried" never goes missing
            // even when the tool's own write lands and the bookkeeping after it does not. Same shape
            // as the refusal row in the catch below; its outcome is the line after it.
            //
            // Carry the basis on the intent row too: the result row is best-effort, and the intent
            // row exists so that a later append failure cannot erase the attempt's record.
            //
            // intent 行（D36 ②）：写在工具跑**之前**，好让「谁试过」**永不缺行** —— 即便工具自己那一笔
            // 落了地、而它后面的记账没有。与下面 catch 里那条拒绝行**同形**；它的结局在**它后面那一行**。
            //
            // 授权依据也带上 intent 行：结果行是尽力而为，而 intent 行存在的意义正是让后续写入失败
            // 也擦不掉这次尝试的记录。
            audit.append("tool_call", principal.userId(), tool.name() + " attempted", false, "attempted",
                    tool.name(), conversationId, authorization, executionId);
        } catch (RuntimeException refused) {
            // The catch stays broad; the **release** is the half that narrows, and the two want
            // different things. Broad is right for the audit: filtering it down to the exception types
            // raised today would silently drop the next kind, and that is the defect the line after
            // this one exists to fix. Narrow is right for the release, because freeing the key tells
            // the next attempt it may write — true only when the failure proves nothing landed. See
            // `provesNothingLanded`.
            //
            // 这个 catch 照旧放宽；**收窄的是「释放」那一半**，而两者要的东西不同。放宽对**审计**是对的：把它
            // 过滤成「今天恰好抛的那些类型」，会让**下一种**被静默漏掉——而它下面那一行正是为修这个而加的。收窄对
            // **释放**是对的：放走键等于告诉下一次尝试「你可以写」，那只在失败**证明**没落地时成立。见
            // `provesNothingLanded`。
            if (claimed && provesNothingLanded(refused)) {
                claims.release(principal, tool.name(), argsJson);
            }
            audit.append("tool_call", principal.userId(),
                    tool.name() + " refused: " + refused.getMessage(), true, "refused", tool.name(),
                    conversationId, null, executionId);
            throw refused;
        }
        // The claim and the intent row keep their own transactions: an attempt must be recorded even
        // when the business transaction below rolls back. A write that lands in this datasource then
        // runs inside one transaction with its effect and the outbox row; a remote write and a read
        // keep the pre-outbox path.
        //
        // 占位与 intent 行保持各自的事务：即便下面的业务事务回滚，这次尝试也必须已经记下。落在这个数据源里
        // 的写，随后与它的副作用和 outbox 行在同一个事务里执行；远端写与读保持 outbox 之前的路径。
        if (outboxEnabled && claimed && tool.writesWithinTransaction()
                && businessTransaction != null && outbox != null) {
            return runInBusinessTransaction(tool, args, argsJson, principal, conversationId,
                    authorization, executionId);
        }
        return runAfterCommitlessExecution(tool, args, argsJson, principal, conversationId,
                authorization, executionId, claimed);
    }

    /**
     * The pre-outbox execution path: the tool, the effect, the settle and the terminal append each
     * commit on their own. Kept for a hand-built engine, for a read, and for a write whose effect
     * lands on a remote system — the transaction that opens around the tool would buy no atomicity
     * there and would hold a connection for the whole call.
     *
     * 没接 outbox 的执行路径：工具、副作用、落定与终局追加各自提交。留给手工构造的引擎、读、以及副作用落在
     * 远端系统上的写 —— 在那里把工具包进事务既不换来原子性，又会在整个调用期间占着一个连接。
     */
    private ExecutionOutcome runAfterCommitlessExecution(AiTool tool, Map<String, Object> args,
                                                         String argsJson, Principal principal,
                                                         String conversationId, String authorization,
                                                         String executionId, boolean claimed) {
        ToolResult result;
        try {
            // A throw from here is **not** evidence that nothing was written: the tool is where the
            // write happens, so it can write and then fail. What the catch does with that is split
            // below — audited either way, released only when the failure proves it.
            // 从这里抛出**不是**「什么都没写」的证据：工具正是写发生的地方，所以它可以写了才失败。catch 拿它做什么
            // 在下面分成两半 —— 两边都审、只在失败**证明**了没落地时才释放。
            result = tool.execute(args, principal);
        } catch (RuntimeException refused) {
            // A write that failed outside a wrapping transaction cannot be classified: a remote call
            // left this process, and an inline-mode local write was never rolled back, so either may
            // have landed. Recording `refused` (a governance decision) or `failed` (an execution that
            // broke) would both claim knowledge the runtime does not have. The terminal outcome is
            // `unknown`: an operator decides, and the same call is not retried on the assumption that
            // the first attempt did nothing.
            //
            // 没有被事务包住的写失败时无法归类：远端调用已经离开本进程，而 inline 模式的本地写从未回滚，
            // 两者都可能已经落地。记成 `refused`（治理裁决）或 `failed`（跑过、坏了）都等于声称运行时
            // 并不掌握的知识。终局结局是 `unknown`：由运维决定，同一次调用不得按「第一次什么都没做」的
            // 假设重试。
            boolean ambiguousWrite = tool.resultType() != null && !provesNothingLanded(refused);
            if (claimed && provesNothingLanded(refused)) {
                claims.release(principal, tool.name(), argsJson);
            }
            audit.append("tool_call", principal.userId(),
                    tool.name() + (ambiguousWrite ? " -> unknown: " : " refused: ")
                            + refused.getMessage(),
                    true,
                    ambiguousWrite ? AuditTerminalOutbox.OUTCOME_UNKNOWN : "refused",
                    tool.name(), conversationId, null, executionId);
            throw refused;
        }
        Long effectId = null;
        if (result.success() && tool.resultType() != null) {
            String resultId = resultId(result.data());
            if (resultId == null) {
                // A write that does not say *what* it produced cannot be recorded: the contract's effect
                // object requires a `resultId`, and the ledger's column will not take null. By the time
                // that is knowable the tool has already run, so the honest end is a **recorded** failure
                // — a line saying why, and an error the caller can act on — rather than an insert that
                // throws a constraint violation past both the settle and the audit line. That is what
                // used to happen, and it left a landed write, no effect, no outcome on the trail, and a
                // 500 that said nothing.
                //
                // The claim is deliberately neither settled nor released: the tool ran, so the write may
                // have landed, and the key has to stay taken until the lease runs out (see the release
                // rule above).
                //
                // 一次**不说清自己产出了什么**的写，记不下来：契约的 effect 对象**要求** `resultId`，而账本
                // 那一列不收 null。等这件事可知时，工具**已经跑完**了，故诚实的结局是一次**记下来的**失败 —— 一条
                // 说明理由的行、加一个调用方能据以行动的错误 —— 而不是一条把约束违例抛过 settle 与审计行的插入；
                // 那正是从前的样子：写落了、没有 effect、轨上没有结局、调用方拿到一个什么都不说的 500。
                //
                // 领取**刻意既不 settle 也不 release**：工具跑过了，写就可能已落地，而键必须留到租约跑完
                //（见上面那条释放规则）。
                audit.append("tool_call", principal.userId(), noResultIdDetail(tool),
                        true, "failed", tool.name(), conversationId, null, executionId);
                return new ExecutionOutcome("error", null, null, null,
                        "no result id: the tool returned no id, so the effect could not be recorded");
            }
            // What the tool produced, captured here — this is the only moment it is still what the
            // decision produced rather than whatever the row has since become. The frozen
            // `traceItem` reads it as `afterSnapshot`.
            //
            // 工具**产出了什么**，就在这一刻捕获 —— 这是它**仍然是这次决策产出的那个样子**的唯一时刻，
            // 再往后读到的就是这一行后来变成的样子了。冻结的 `traceItem` 把它读作 `afterSnapshot`。
            SideEffect effect = sideEffects.record(principal, tool.name(), tool.resultType(), resultId,
                    argsJson, tool.revokeClass(), result.beforeSnapshot(),
                    result.data() == null ? null : CanonicalJson.json(result.data()), conversationId,
                    executionId);
            effectId = effect.getId();
        }
        if (claimed) {
            claims.settle(principal, tool.name(), argsJson, effectId);
        }
        audit.append("tool_call", principal.userId(),
                tool.name() + " -> " + (result.success() ? "ok" : "fail: " + result.error()),
                !result.success(),
                result.success() ? "executed" : "failed", tool.name(), conversationId, authorization,
                executionId);
        return result.success()
                ? ExecutionOutcome.executed(result.data(), effectId)
                : new ExecutionOutcome("error", null, null, null, result.error());
    }

    /**
     * Level 2 of W17: the business write, its effect and the terminal row's outbox record commit in
     * one transaction; the terminal row itself is still appended inline afterwards.
     *
     * <p><b>Why the terminal append stays outside.</b> Appending it inside would put the single global
     * `audit_chain_head` lock at the tail of every business transaction — the cost option A of the W44
     * ADR names. The outbox row is the durable correlation; the append remains best-effort, and a
     * crash between the commit and the append leaves a row a recovery worker can drain.
     *
     * <p><b>Failure split.</b> A tool failure rolls the whole transaction back and is handled exactly
     * as the pre-outbox path handles it: a `refused` row outside the transaction, and a claim released
     * only when the failure proves nothing landed. A bookkeeping failure (effect, outbox, settle)
     * propagates without a `refused` row, as it did before — but now it also rolls the business write
     * back, which is the cost of making the record atomic with it.
     *
     * W17 的第 2 档：业务写、它的副作用与终局行的 outbox 记录在同一个事务里提交；终局行本身仍在其后内联追加。
     *
     * <p>**为什么终局追加留在事务外。** 把它放进去，等于把全局唯一的 `audit_chain_head` 锁放在每一笔业务事务
     * 的尾部 —— 正是 W44 ADR 里方案 A 的代价。outbox 行才是持久关联；追加仍是尽力而为，而提交与追加之间崩溃时
     * 留下一行可供恢复端排空的记录。
     *
     * <p>**失败的分野。** 工具失败会回滚整个事务，并与 outbox 之前的路径完全一样地处理：事务外一条 `refused`
     * 行，且只在失败**证明**没落地时释放占位。记账失败（副作用、outbox、落定）照旧不写 `refused` 行、直接抛给
     * 调用方 —— 但它现在还会回滚业务写，这正是「让记录与写原子」的代价。
     */
    private ExecutionOutcome runInBusinessTransaction(AiTool tool, Map<String, Object> args,
                                                      String argsJson, Principal principal,
                                                      String conversationId, String authorization,
                                                      String executionId) {
        WriteOutcome write;
        try {
            write = businessTransaction.execute(status -> {
                ToolResult result;
                try {
                    result = tool.execute(args, principal);
                } catch (RuntimeException failed) {
                    throw new ToolExecutionFailed(failed);
                }
                if (result.success() && tool.resultType() != null) {
                    String resultId = resultId(result.data());
                    if (resultId == null) {
                        String detail = noResultIdDetail(tool);
                        // The inline terminal row for this case carries no authorization basis; the
                        // outbox payload mirrors it, so a later drainer writes the same row.
                        //
                        // 这一情形的内联终局行不带授权依据；outbox 载荷照抄它，好让后续排空端写下同一行。
                        enqueue(executionId, principal, tool, conversationId, null,
                                detail, true, "failed");
                        // The claim is deliberately neither settled nor released: the tool ran, so
                        // the write may have landed; see the long note in the pre-outbox path.
                        //
                        // 领取刻意既不 settle 也不 release：工具跑过了，写就可能已落地；见 outbox 之前
                        // 那条路径上的长注。
                        return new WriteOutcome(result, null, true, detail, true, "failed");
                    }
                    SideEffect effect = sideEffects.record(principal, tool.name(), tool.resultType(),
                            resultId, argsJson, tool.revokeClass(), result.beforeSnapshot(),
                            result.data() == null ? null : CanonicalJson.json(result.data()),
                            conversationId, executionId);
                    String detail = tool.name() + " -> ok";
                    enqueue(executionId, principal, tool, conversationId, authorization,
                            detail, false, "executed");
                    claims.settle(principal, tool.name(), argsJson, effect.getId());
                    return new WriteOutcome(result, effect.getId(), false, detail, false, "executed");
                }
                String detail = tool.name() + " -> "
                        + (result.success() ? "ok" : "fail: " + result.error());
                boolean error = !result.success();
                String outcome = result.success() ? "executed" : "failed";
                enqueue(executionId, principal, tool, conversationId, authorization,
                        detail, error, outcome);
                claims.settle(principal, tool.name(), argsJson, null);
                return new WriteOutcome(result, null, false, detail, error, outcome);
            });
        } catch (ToolExecutionFailed failed) {
            RuntimeException cause = failed.cause();
            if (provesNothingLanded(cause)) {
                claims.release(principal, tool.name(), argsJson);
            }
            audit.append("tool_call", principal.userId(),
                    tool.name() + " refused: " + cause.getMessage(), true, "refused", tool.name(),
                    conversationId, null, executionId);
            throw cause;
        }
        if (outboxEnabled && outbox != null) {
            // The inline terminal append takes the outbox row's lock, so the drainer's pre-flight
            // cannot read "no terminal row yet" while this append is in flight (review O2). A live
            // drainer lease leaves the append to the drainer instead of duplicating it.
            //
            // 内联终局追加取 outbox 行的锁，故排空端的前置检查不会在追加进行中读到「还没有终局行」
            // （复核 O2）。排空端持有活租约时，这次追加交给它，而不是补出重复。
            outbox.appendTerminalInline(executionId,
                    () -> audit.append("tool_call", principal.userId(), write.detail(), write.error(),
                            write.outcome(), tool.name(), conversationId,
                            write.noResultId() ? null : authorization, executionId));
        } else {
            audit.append("tool_call", principal.userId(), write.detail(), write.error(),
                    write.outcome(), tool.name(), conversationId,
                    write.noResultId() ? null : authorization, executionId);
        }
        if (write.noResultId()) {
            return new ExecutionOutcome("error", null, null, null,
                    "no result id: the tool returned no id, so the effect could not be recorded");
        }
        return write.result().success()
                ? ExecutionOutcome.executed(write.result().data(), write.effectId())
                : new ExecutionOutcome("error", null, null, null, write.result().error());
    }

    private void enqueue(String executionId, Principal principal, AiTool tool, String conversationId,
                         String authorization, String detail, boolean error, String outcome) {
        outbox.enqueue(executionId, "tool_call", principal.userId(), detail, error, outcome,
                tool.name(), conversationId, authorization);
    }

    private static String noResultIdDetail(AiTool tool) {
        return tool.name() + " -> fail: the tool declared result type '" + tool.resultType()
                + "' but returned no result id, so the effect cannot be recorded — the"
                + " contract requires one and the ledger will not store null";
    }

    /**
     * What the business transaction produced, carried out of the lambda to the terminal append.
     *
     * 业务事务的产物，从 lambda 里带出来交给终局追加。
     */
    private record WriteOutcome(ToolResult result, Long effectId, boolean noResultId,
                                String detail, boolean error, String outcome) {
    }

    /**
     * Tells the outer catch that the transaction rolled back because the tool threw, not because a
     * bookkeeping write failed. The two have different audit shapes: the tool's failure gets a
     * `refused` row, the bookkeeping failure does not.
     *
     * 告诉外层 catch：事务回滚是因为**工具**抛了，而不是某笔记账写失败。两者审计形状不同：工具失败写一条
     * `refused` 行，记账失败不写。
     */
    private static final class ToolExecutionFailed extends RuntimeException {

        private final RuntimeException cause;

        private ToolExecutionFailed(RuntimeException cause) {
            super(cause.getMessage(), cause, false, false);
            this.cause = cause;
        }

        private RuntimeException cause() {
            return cause;
        }
    }

    /**
     * Take the pre-execution claim, or refuse the call — the half of S11 that a sequential repeat cannot
     * show.
     *
     * <p>Asking the ledger first (see {@link #reuseIfAlreadyExecuted}) settles every repeat that arrives
     * after the first one finished. It settles nothing about two calls that arrive together: both ask,
     * both find nothing, both write. The claim is the row whose unique key is taken <em>before</em> the
     * write, so exactly one of them owns the execution and the other is refused — which is the honest
     * answer, since from here an execution in flight and one that died silently look the same (see
     * {@code WriteClaimService}).
     *
     * <p>Not to be confused with the confirmation row's own claim ({@code executionClaimedAt},
     * ADR-0016): that one arbitrates <em>attempts at one confirmation</em>, this one arbitrates
     * <em>the same call arriving twice</em>. Two different questions, and a call can be the only attempt
     * at its confirmation and still be the second one of its kind.
     *
     * <p>Reads are not claimed: they write nothing, so there is nothing to arbitrate, and a row per read
     * would be a ledger of nothing.
     *
     * <p>领取执行前的占位，否则拒绝这次调用——S11 中**顺序重复显不出来**的那一半。
     *
     * <p>先问账本（见 {@link #reuseIfAlreadyExecuted}）能解决**第一次已经完成之后**到达的每一次重复；它对
     * **同时到达**的两次调用一无所用：两边都问、都没查到、都写。本方法取的那一行，唯一键是在写**之前**拿的，
     * 于是其中之一拥有这次执行、另一个被拒——这是诚实的答案，因为从这里看，**在飞的执行**与**死得无声无息的
     * 执行**长得一样（见 `WriteClaimService`）。
     *
     * <p>不要与确认行自己的认领（`executionClaimedAt`，ADR-0016）混为一谈：那个仲裁的是**针对同一条确认的
     * 多次尝试**，这个仲裁的是**同一次调用到了两遍**。两个不同的问题，而一次调用完全可以是它那条确认的唯一
     * 一次尝试、同时又是同类中的第二次。
     *
     * <p>读不占位：它什么都不写，也就没什么可仲裁；而每次读留一行，等于给「什么都没有」记账。
     */
    private boolean claimForExecution(AiTool tool, String argsJson, Principal principal,
                                      String conversationId) {
        if (tool.resultType() == null) {
            return false;
        }
        WriteClaimService.Outcome claim = claims.claim(principal, tool.name(), argsJson, conversationId);
        if (!claim.won()) {
            // The two refusals mean different things to the caller and to an operator. "In flight" is
            // a wait; "closed unknown" is a person's decision that the outcome will never be known,
            // and naming the claim is what lets that person be the one to move it.
            //
            // 这两种拒绝对调用方与运维含义不同。「在飞」是等一下；「已按未知关闭」是一个人作出的决定 ——
            // 那次写的结局永远不会有人知道 —— 而点名那份占位，正是让那个人能推进它的方式。
            String why = WriteClaim.CLOSED_UNKNOWN.equals(claim.status())
                    ? "this call's outcome was closed unknown by an operator (write claim "
                            + claim.claimId() + ") — releasing a hold does not allow a silent retry"
                    : "this call is already being executed (claim: " + claim.status()
                            + (claim.claimId() == null ? "" : ", #" + claim.claimId())
                            + ") — the same call is not run twice";
            throw new ResponseStatusException(HttpStatus.CONFLICT, why);
        }
        return true;
    }

    /**
     * The effect this exact call already produced, if it did — asked <b>before</b> the tool runs.
     *
     * <p><b>Why before, and why it is a fix rather than an optimisation.</b> The ledger's idempotency
     * key is content-derived, and its javadoc promises that "re-running the same call reuses the
     * existing effect instead of writing twice". The write did not honour that: the tool wrote a new
     * row every time and the ledger then deduped, so the second identical call left a row <em>named by
     * no effect</em> — a write with no revocation path, invisible to the ledger and unreachable by
     * {@code revoke}. Measured on a host (seam S11), and only by a rerun: a single pass writes each
     * distinct call once. Asking first is what makes the promise true instead of merely stated.
     *
     * <p>A revoked effect keeps its key, and the call is refused rather than quietly remade under it —
     * the same answer the reference implementation gives (its write pipeline probes by key and returns
     * early, and a revoked effect still occupies the key). Making the same thing again is a different
     * request and needs different arguments; pretending otherwise would either write an untracked row
     * or silently do nothing.
     *
     * <p><b>What this does not cover, and the reference does:</b> two identical calls <em>at the same
     * instant</em> can both probe and miss and both write, leaving the loser's row untracked again.
     * The reference arbitrates that with a write claim taken before execution; this runtime has no such
     * row, so the concurrent case remains open and is recorded as such rather than claimed.
     *
     * <p><b>The reuse branch is an execution too, so it writes an intent row.</b> It used to write only
     * the result, which made "a successful execution leaves an intent row and a result row" false on
     * this path and left the attempt recorded only after the fact. Both rows now carry the attempt's
     * own {@code executionId}. <b>No effect row is added, and that is not an omission:</b> nothing was
     * written on this path — the ledger row belongs to the earlier execution that produced it, and it
     * keeps that execution's id. Stamping the old row with this attempt's id would relabel a write that
     * already happened, and inserting a second row would fork the ledger for a call that ran nothing.
     * So this attempt's id selects its intent and result rows, and the effect it points at answers by
     * its own id — which is exactly the shape of the two executions involved.
     *
     * <p><b>⚠ Corrected 2026-10-12:</b> that last sentence went stale the same day it was written —
     * {@code ffc5a0e} ("a write is claimed before it runs") landed the row this paragraph says is
     * absent ({@code WriteClaimService}, {@code write_claims}), and {@link #claimForExecution} is what
     * takes it. The concurrent case <em>is</em> arbitrated; what a lost claim gets is a 409 rather than
     * a second write. The paragraph is kept as written, so the correction has something to point at.
     *
     * <p><b>⚠ 2026-10-12 更正：</b>最后那句**写下当天就陈旧了**——`ffc5a0e`（「写在执行前被领取」）落地了本段
     * 说「没有」的那张表（`WriteClaimService`、`write_claims`），而 {@link #claimForExecution} 正是取它的地方。
     * 并发那一档**是被仲裁的**；输掉领取的一方拿到的是 409、不是第二次写。原段**保留**，好让这条更正有东西可指。
     *
     * <p><b>复用分支也是一次执行，故它也写 intent 行。</b>它过去只写结果行，于是「一次成功的执行留下 intent 行
     * 与结果行」在这条路上不成立，这次尝试只在事后被记下。两行现在都带这次尝试**自己的** `executionId`。
     * <b>不新增 effect 行，这不是遗漏：</b>这条路上什么都没写 —— 账本那一行属于此前**产出**它的那次执行，
     * 并保留那次执行的 id。把旧行盖上这次尝试的 id，等于给一次**已经发生**的写重新贴标签；而插第二行，等于
     * 为一次**什么都没跑**的调用分裂账本。于是这次尝试的 id 选出它的 intent 与结果行，它指向的 effect 用自己的
     * id 作答 —— 这正是所涉两次执行各自的形状。
     */
    private ExecutionOutcome reuseIfAlreadyExecuted(AiTool tool, Map<String, Object> args,
                                                   Principal principal, String conversationId,
                                                   String executionId, String authorization) {
        SideEffect existing = sideEffects
                .existingFor(principal, tool.name(), CanonicalJson.json(args))
                .orElse(null);
        if (existing == null) {
            return null;
        }
        if ("revoked".equals(existing.getRevokeStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "this call was revoked (effect " + existing.getId() + ") and its key stays occupied"
                            + " — change the arguments to make it again");
        }
        // The intent row comes first here exactly as it does on the executing path: every execution
        // that writes a result writes an attempt before it, and this branch used to be the exception.
        // Both rows carry the authorization basis for the same reason the executing path does: this is
        // a row that says a call succeeded, and "why was it allowed" must have an answer on it too.
        //
        // intent 行在这里与在执行路径上一样先写：每一次写下结果的执行，都先写下尝试；这条分支过去正是那个例外。
        // 两行都带着授权依据，理由与执行路径相同：这是一行「调用成功了」的记录，「凭什么放它」在上面也必须答得出。
        audit.append("tool_call", principal.userId(), tool.name() + " attempted", false, "attempted",
                tool.name(), conversationId, authorization, executionId);
        audit.append("tool_call", principal.userId(),
                tool.name() + " -> ok (effect " + existing.getId() + " reused: the same call)",
                false, "executed", tool.name(), conversationId, authorization, executionId);
        return ExecutionOutcome.executed(reusedData(existing), existing.getId());
    }

    /**
     * What a retry is told the write produced: the snapshot captured at the moment it was produced,
     * read back as the payload it was — not an id-only summary of that payload. The summary was the
     * old answer, and it cost the caller every field the tool returned except the id.
     *
     * <p>The snapshot is the only copy of the tool's own result, and it is the right copy: it was
     * taken while the result was still what this decision produced. A row written before that column
     * existed ({@code V5}) has none, and for those the id is all there is to answer with.
     *
     * <p>重发被告知这次写产出了什么：**产出那一刻**捕获的快照，按它原本的载荷读回 —— 不是那份载荷的
     * 「只有 id」摘要。摘要就是旧的答案，它让调用方丢掉了工具返回的、除 id 之外的每一个字段。
     *
     * <p>快照是工具自己那份结果的唯一副本，而它正是该用的那份：它是在结果**仍然是这次决策产出的样子**
     * 时取的。快照列（`V5`）之前写下的行没有它，那些行能回的就只有 id。
     */
    private static Object reusedData(SideEffect existing) {
        if (existing.getAfterSnapshot() != null) {
            try {
                return SNAPSHOTS.readValue(existing.getAfterSnapshot(), Object.class);
            } catch (JacksonException unreadable) {
                // The snapshot column is free-form text a host may have filled with something this
                // reader cannot parse. The retry has already been recorded as "ok" on the trail, so
                // failing here would answer 500 for a write that landed — and would keep doing so for
                // every later retry of the same call.
                //
                // 快照列是自由文本，宿主可能写进读不回来的东西；这一行已经按 "ok" 记在轨上，在这里抛出去
                // 等于给一次已落地的写永远答 500，且同一调用的每次重发都会如此。
                return existing.getResultId() == null
                        ? null : Map.of("id", ResultIds.wire(existing.getResultId()));
            }
        }
        return existing.getResultId() == null
                ? null : Map.of("id", ResultIds.wire(existing.getResultId()));
    }

    /**
     * Whether a failure <b>proves the tool did not write</b> — the precondition {@code
     * WriteClaimService#release} states for freeing a key ("an attempt that failed in a way that
     * proves nothing landed").
     *
     * <p>Two kinds of exception meet it, and both are refusals raised <em>before</em> the tool does
     * anything: the authorization rule's {@link RuleDeniedException}, and the row scope's
     * {@link AccessDeniedException} — the runtime's own denial is the first, a host adapter's is the
     * second. The host type is named rather than the generic {@code ResponseStatusException} on
     * purpose: a tool that wraps a remote call's failure in one of those may well have written first,
     * and a key freed on that guess is how a write happens twice.
     *
     * <p><b>Everything else holds the key until the lease runs out</b>, which is the safe direction: a
     * five-minute wait is recoverable, a second write is not.
     *
     * 一次失败**是否证明工具没有写** —— 即 {@code WriteClaimService#release} 为「放走一个键」写下的前提
     * （「以一种**证明**什么都没落地的方式失败」）。
     *
     * <p>两类异常满足它，且两者都是**在工具做任何事之前**抛出的拒绝：授权规则的
     * {@link RuleDeniedException}，与行范围的 {@link AccessDeniedException} —— 前者是本运行时自己的拒绝，
     * 后者是宿主适配器的。这里点**宿主那个类型**、而不是泛用 `ResponseStatusException`，是**刻意**的：一个把远端
     * 调用的失败包进后者的工具，很可能**写了之后才失败**，而按那个猜测放走的键，正是「写两次」的来路。
     *
     * <p>**其余一切把键留到租约跑完**，那是安全的方向：**等五分钟可恢复，写第二次不可恢复**。
     */
    private static boolean provesNothingLanded(RuntimeException refused) {
        return refused instanceof RuleDeniedException
                || refused instanceof AccessDeniedException;
    }

    /**
     * The row a write produced, out of the tool's own result — a number or a text id, as text.
     *
     * <p>What a tool can name is what its own object's key is, and not every business object is
     * numbered. A UUID is as good an answer as {@code 42} is; refusing it left a write that had
     * already landed with nothing to point at, which is the one thing the ledger exists to prevent.
     * The id travels as text, and the wire gives integer ids back as numbers (see
     * {@code ResultIds#wire}), so no existing effect changes shape.
     *
     * 一次写**产出的那一行**，从工具自己的结果里取 —— 数字或文本 id，都以文本取。
     *
     * <p>工具能点名的就是它自己那个对象的键，而**不是每个业务对象都有编号**。UUID 与 {@code 42} 一样是
     * 个好答案；拒掉它，会让一次**已经落地**的写没有任何东西可指 —— 而那正是账本存在的唯一理由。id 以文本
     * 传递，而 wire 上数字 id 仍写成数字（见 `ResultIds#wire`），故没有一个既有 effect 改变形状。
     */
    private static String resultId(Object data) {
        if (!(data instanceof Map<?, ?> m)) {
            return null;
        }
        Object id = m.get("id");
        if (id instanceof Number number) {
            return number.toString();
        }
        if (id instanceof CharSequence text) {
            String value = text.toString().trim();
            return value.isEmpty() ? null : value;
        }
        return null;
    }

    /**
     * The business key a blocked proposal named, as the suffix the row carries — ` · intended object #12`
     * — or an empty string when the arguments do not name exactly one.
     *
     * <p>Narrow on purpose. A blocked call leaves nothing behind but its arguments, and a key read out of
     * an ambiguous map would point a reader at the wrong record — worse than pointing at none, because
     * it would then be printed as a fact. So: the value under `id` when there is one; else the value
     * under the single name ending in `Id` (a tool that declares `projectId`, say); else the single
     * numeric value; and nothing when two candidates tie.
     *
     * 被拦下的提议**点名的那条记录**的键，作为行上的后缀 —— ` · intended object #12` —— 实参说不出
     * **恰好一个**时回空串。
     *
     * <p>**故意收窄。** 一个被拦下的调用留下的只有它的实参，而从一张含糊的 map 里读出来的键会把读者指向
     * **错的**那条记录 —— 比指不出更糟，因为那会被当成事实印出来。故：有 `id` 就用它；否则用**唯一那个**
     * 以 `Id` 结尾的键（例如声明了 `projectId` 的工具）；否则用**唯一那个**数值；两个候选并列时什么都不写。
     */
    static String intendedObject(Map<String, Object> args) {
        if (args == null || args.isEmpty()) {
            return "";
        }
        Long key = wholeNumber(args.get("id"));
        if (key == null) {
            List<Long> byName = args.entrySet().stream()
                    .filter(entry -> entry.getKey() != null && entry.getKey().endsWith("Id"))
                    .map(entry -> wholeNumber(entry.getValue()))
                    .filter(value -> value != null)
                    .toList();
            if (byName.size() == 1) {
                key = byName.get(0);
            }
        }
        if (key == null) {
            List<Long> numbers = args.values().stream()
                    .map(GovernedExecutionEngine::wholeNumber)
                    .filter(value -> value != null)
                    .toList();
            if (numbers.size() == 1) {
                key = numbers.get(0);
            }
        }
        return key == null ? "" : " · intended object #" + key;
    }

    /**
     * A whole, non-negative number — a key — or null. A JSON number arrives as a `Double` as often as a
     * `Long`, so a value that is not whole is refused rather than truncated into some other record's key.
     *
     * 一个整数、非负的数（一个键），或者 null。JSON 数值读进来常常是 `Double` 而不是 `Long`，故**不是整数**
     * 的值一律拒掉，而不是截断成另一条记录的键。
     */
    private static Long wholeNumber(Object value) {
        if (value instanceof Number number) {
            double asDouble = number.doubleValue();
            if (asDouble < 0 || asDouble != Math.floor(asDouble) || asDouble > Long.MAX_VALUE) {
                return null;
            }
            return number.longValue();
        }
        if (value instanceof CharSequence text) {
            String trimmed = text.toString().trim();
            if (trimmed.isEmpty() || trimmed.length() > 19) {
                return null;
            }
            try {
                long parsed = Long.parseLong(trimmed);
                return parsed < 0 ? null : parsed;
            } catch (NumberFormatException notANumber) {
                return null;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseArgs(String argsJson) {
        return (Map<String, Object>) cn.com.keelbase.protocol.Json.parse(argsJson);
    }

    /**
     * One id per attempt, minted before any row is written. Not derived from the call's content: two
     * identical calls are two attempts and each must be separable.
     *
     * 每次尝试一个 id，在任何行写下之前生成。它刻意**不**从调用的内容推导：两次相同的调用就是两次尝试，
     * 必须能分开。
     */
    private static String newExecutionId() {
        return UUID.randomUUID().toString();
    }
}
