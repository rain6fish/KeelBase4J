// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.gen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.com.keelbase.gen.BusinessSpec.ToolSpec;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;

/**
 * G2 · S1 + S2 acceptance.
 *
 * <p>S1 — a business description yields an explicit, reviewable spec with the required elements.
 * S2 — the spec yields a real Spring Boot project that a developer can open and that actually
 * <b>compiles</b> (checked with the JDK compiler against the current classpath).
 */
class GeneratorTest {

    private static final String REQUEST = """
            帮我做一个客户管理系统：有客户和跟进记录。销售只能看到自己负责的客户，经理能看到全部。
            AI 要能每天分析哪些客户风险高（只读）；AI 想给客户建跟进记录时，必须先让我确认；
            所有 AI 的操作都要能追溯。""";

    @Test
    void s1_business_intent_is_complete() {
        BusinessSpec spec = new BusinessSpecParser().parse(REQUEST);

        assertEquals("crm", spec.module());
        // The module carries the name the request gave it, which is what the capability surface reports.
        // It is deliberately not the first entity's name: a module label that names one of its entities
        // is wrong the moment the module has a second one.
        assertEquals("客户管理", spec.moduleLabel());
        assertEquals(2, spec.entities().size(), "two entities");
        assertTrue(spec.entities().stream().anyMatch(e -> e.name().equals("Customer")));
        assertTrue(spec.entities().stream().anyMatch(e -> e.name().equals("FollowUp")));
        assertTrue(spec.entities().stream().allMatch(e -> !e.fields().isEmpty()), "entities have fields");

        assertNotNull(spec.roleRule());
        assertEquals("ownerUserId", spec.roleRule().ownerField());
        assertTrue(spec.roleRule().description().contains("经理"), "manager rule captured");

        assertEquals(2, spec.tools().size(), "two AI tools");
        ToolSpec read = spec.tools().stream().filter(t -> t.name().equals("analyze_customer_risk")).findFirst().orElseThrow();
        ToolSpec write = spec.tools().stream().filter(t -> t.name().equals("create_followup")).findFirst().orElseThrow();
        assertEquals("R1", read.riskLevel());
        assertFalse(read.requiresConfirmation(), "read tool needs no confirmation");
        assertEquals("R3", write.riskLevel());
        assertTrue(write.requiresConfirmation(), "write tool requires confirmation");
    }

    @Test
    void s2_generates_a_real_project_that_compiles() throws IOException {
        BusinessSpec spec = new BusinessSpecParser().parse(REQUEST);
        Path out = Path.of("target", "gen-test");
        deleteRecursively(out);

        List<Path> written = new JavaGenerator().generate(spec, out).files();

        // The generator produced ordinary source files.
        List<String> paths = written.stream().map(p -> p.toString().replace('\\', '/')).toList();
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("pom.xml")), "pom.xml");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("domain/Customer.java")), "Customer.java");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("domain/FollowUp.java")), "FollowUp.java");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("ai/AnalyzeCustomerRiskTool.java")), "read tool");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("ai/CreateFollowupTool.java")), "write tool");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("ai/GovernanceEngine.java")), "engine");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("ai/ConfirmationStore.java")), "confirmations");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("ai/AuditChainStore.java")), "audit");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("web/AiController.java")), "ai controller");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("web/GovernanceController.java")), "governance controller");
        // Every entity gets its own REST surface, not just the first one. A two-entity spec used to
        // generate a table, a repository and an authorization rule for both, and a controller for one —
        // so the rest of the model was reachable only by hand.
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("web/CustomerController.java")),
                "a controller for the first entity");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("web/FollowUpController.java")),
                "and one for the second");
        // The identity seam and the contract-derived authorization, not a bespoke role check.
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("identity/IdentityResolver.java")), "identity SPI");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("identity/HeaderIdentityResolver.java")), "adapter");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("authz/AuthorizationRules.java")), "rule source");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("authz/PermissionAuthorizer.java")), "decision");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("authz/OwnershipGuard.java")), "row guard");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("web/AuthController.java")), "identity surface");
        // The schema is migrated, not re-created.
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("db/migration/V1__crm_baseline.sql")),
                "baseline migration");
        String baseline = Files.readString(out.resolve("src/main/resources/db/migration/V1__crm_baseline.sql"));
        assertTrue(baseline.contains("CREATE TABLE customers"), "the baseline creates the table");
        assertTrue(baseline.contains("owner_user_id VARCHAR(255)"), "with the ownership column");
        // `deleted_at` is an `Instant`, and Hibernate maps that to a zoned type. A bare `TIMESTAMP`
        // passes `validate` all the same: it starts clean and then rounds every instant through the
        // JVM's zone on the way in and out (see the note in core's V1__governance_state.sql). That is
        // exactly the kind of difference no other assertion in this file would catch.
        //
        // `deleted_at` 是 `Instant`，Hibernate 把它映射成带时区的类型。写成裸 `TIMESTAMP` 照样能过
        // `validate`：它会干净地启动，然后按 JVM 时区把每个时刻在进出时换算一遍（见 core 的
        // `V1__governance_state.sql` 那段注释）。而这正是本文件其他断言都抓不到的那类差别。
        assertTrue(baseline.contains("deleted_at TIMESTAMP(6) WITH TIME ZONE"),
                "deleted_at is an Instant, so the column carries the zone");
        String properties = Files.readString(out.resolve("src/main/resources/application.properties"));
        assertTrue(properties.contains("jdbc:h2:file:"), "a database that outlives the process");
        assertTrue(properties.contains("ddl-auto=validate"), "Flyway owns the schema; Hibernate checks it");

        // The conversation transcript is a migration of its own (ADR-0013 D4) — additive, so it lands
        // as a new version rather than rewriting the baseline.
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("db/migration/V2__add_conversations.sql")),
                "the additive conversation migration");
        String conversation = Files.readString(
                out.resolve("src/main/resources/db/migration/V2__add_conversations.sql"));
        assertTrue(conversation.contains("CREATE TABLE conversation_messages"),
                "it creates the transcript table the chat's conversationId names");
        // Same reason as `deleted_at` above: the entity declares `Instant createdAt`.
        //
        // 与上面的 `deleted_at` 同理：实体把 `createdAt` 声明为 `Instant`。
        assertTrue(conversation.contains("created_at TIMESTAMP(6) WITH TIME ZONE"),
                "created_at is an Instant, so the column carries the zone");
        assertFalse(conversation.contains("ALTER") || conversation.contains("DROP"),
                "and it is additive: it alters and drops nothing");

        String customer = Files.readString(out.resolve("src/main/java/com/example/crm/domain/Customer.java"));
        assertTrue(customer.contains("@Entity"), "a real JPA entity");
        assertTrue(customer.contains("class Customer"), "a real class");

        // The F5 capability surface reports the module's label. It used to report the first entity's
        // name, which a console would show as the module's name.
        String appInfo = Files.readString(out.resolve("src/main/java/com/example/crm/web/AppInfoController.java"));
        assertTrue(appInfo.contains("MODULE_LABEL = \"客户管理\""),
                "the module is labelled as the module, not as one of its entities");

        // Who the caller is comes from a verified delegation token, and the role from the app's own
        // directory. Reading either off the request would let a caller grant itself one — the adapter the
        // runtime removed for that reason (JV-9) — so the header adapter ships, but not as the default.
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("identity/DelegationTokenIdentityResolver.java")),
                "the default adapter verifies the frozen delegation token");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("identity/LocalIdentities.java")),
                "and the role comes from a declared directory");
        String headerResolver = Files.readString(
                out.resolve("src/main/java/com/example/crm/identity/HeaderIdentityResolver.java"));
        assertFalse(headerResolver.contains("@Component"),
                "the header adapter must not be the default: a role from a request is a role the caller grants itself");

        // JV-43: the generated application can be signed into, which is what lets the runtime-neutral
        // console get past its own login page against it. The session it mints is the token it already
        // verifies — same secret, same audience — so there stays one verification path rather than a
        // second token format to keep in step. The passphrase is read from the environment and has no
        // default, so an application nobody told to have a login does not get one.
        //
        // JV-43：生成的应用可以被登录进去——这正是「运行时中立的控制台能在这个产物上越过它自己的登录页」
        // 的原因。它铸出的会话就是它已经在验的那枚令牌——同一 secret、同一 audience——于是始终只有一条验证
        // 路径，而不是多出第二种要同步保持一致的令牌格式。口令从环境读入且没有默认值，所以一个没人交代要有
        // 登录的应用，就不会有登录。
        String authController = Files.readString(
                out.resolve("src/main/java/com/example/crm/web/AuthController.java"));
        assertTrue(authController.contains("@PostMapping(\"/auth/login\")"), "the console can sign in");
        assertTrue(authController.contains("@GetMapping(\"/auth/me\")"), "and ask who it is");
        assertTrue(authController.contains("DelegationToken.sign("),
                "the session is the token the app already verifies, not a second format");
        assertTrue(authController.contains("${keelbase.demo.password:}"),
                "the passphrase arrives from the environment, with no default in the source");
        // The console's login page makes two calls before anyone signs in, and the page swallows a
        // failure from either — so an endpoint that is absent and one that answers nothing look alike
        // from inside the page. They are not alike from outside, and the runtime answers both for that
        // reason. This is the other half of the login surface JV-43 built.
        //
        // 控制台的登录页在**没人登录前**发两个请求，而页面会吞掉两者任何一个的失败——于是「端点不存在」与
        // 「端点答空」从页面里看长得一样。从外面看它们**不一样**，运行时同样作答正是为此。这是 JV-43 建的
        // 那个登录面的**另一半**。
        assertTrue(authController.contains("@GetMapping(\"/auth/oauth/providers\")"),
                "the provider list answers — empty, not absent");
        assertTrue(authController.contains("@PostMapping(\"/auth/login-stats\")"),
                "and so does the visit ping");
        assertTrue(Files.readString(out.resolve("src/main/java/com/example/crm/identity/LocalIdentities.java"))
                        .contains("subjectOf("),
                "the login path resolves a typed user id to the subject the rest of the chain uses");
        assertTrue(properties.contains("keelbase.demo.password=${KEELBASE_DEMO_PASSWORD:}"),
                "and application.properties ships the key with no value");

        // The two AI seams and the transcript behind conversationId (ADR-0013). All of it is generated
        // source, so the app answers a message with no model and still depends only on the protocol
        // library — and it converges on the runtime's conversation shape rather than inventing one.
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("ai/ToolCallPlanner.java")), "planner seam");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("ai/Proposal.java")), "a proposal type");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("ai/RuleBasedPlanner.java")), "the default planner");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("ai/ChatReplier.java")), "replier seam");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("ai/Reply.java")), "a reply type");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("ai/ChatTurn.java")), "a turn type");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("ai/DeterministicReplier.java")),
                "the deterministic default replier");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("ai/ChatPipelineConfiguration.java")),
                "one configuration registering both defaults, each conditional");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("conversation/ConversationMessage.java")),
                "the transcript entity");
        assertTrue(paths.stream().anyMatch(p -> p.endsWith("conversation/ConversationStore.java")),
                "the conversation store");

        // The default planner routes on the words the spec carries — the request's own — one branch per
        // tool; and the deterministic replier identifies itself instead of implying a model wrote it.
        String planner = Files.readString(out.resolve("src/main/java/com/example/crm/ai/RuleBasedPlanner.java"));
        assertTrue(planner.contains("text.contains(\"风险\")") && planner.contains("text.contains(\"分析\")"),
                "the read tool is routed on the spec's trigger words");
        assertTrue(planner.contains("new Proposal(\"create_followup\""),
                "and the write tool likewise, from the same spec");
        String replier = Files.readString(
                out.resolve("src/main/java/com/example/crm/ai/DeterministicReplier.java"));
        assertTrue(replier.contains("PROVIDER = \"deterministic\""), "the default reply declares no model");
        assertTrue(replier.contains("MODEL = \"none\""), "and names itself deterministic/none");

        // `/ai/chat` takes a message and answers the conversation shape the runtime answers, field for
        // field. The tool-name-in path it replaced must be gone — this is a convergence, not a second
        // endpoint, and an entry that still took a tool name would be the old shape living on.
        String ai = Files.readString(out.resolve("src/main/java/com/example/crm/web/AiController.java"));
        assertTrue(ai.contains("body.get(\"message\")"), "the chat takes a message");
        for (String field : List.of("conversationId", "reply", "provider", "model", "toolCalls")) {
            assertTrue(ai.contains("answer.put(\"" + field + "\""),
                    "/ai/chat must answer the reference field '" + field + "'");
        }
        // And **only** those: the governance facts are not fields of the frozen `chat-response`, which
        // declares `additionalProperties: false` — the answer they used to ride on was the shape both
        // runtimes had to stop answering (JV-52 片 2). A write's token is asked for on the stream.
        //
        // 而且**只有**那些：治理事实**不是**冻结 `chat-response` 的字段 —— 那个对象写着
        // `additionalProperties: false`；它们过去搭的那趟车，正是两个运行时都不得不停止作答的形状
        // （JV-52 片 2）。写的 token 在**流式**那条上要。
        for (String field : List.of("status", "data", "token", "effectId", "error")) {
            assertFalse(ai.contains("answer.put(\"" + field + "\""),
                    "/ai/chat must not answer a field the object does not declare: '" + field + "'");
        }
        // The turn is one implementation shared by both endpoints (ADR-0014 D7): the plain controller
        // delegates to it, and no second copy of the sequence exists anywhere in the generated sources.
        String turnService = Files.readString(
                out.resolve("src/main/java/com/example/crm/web/ChatTurnService.java"));
        assertTrue(turnService.contains("planner.plan(message, context)"), "a turn goes through the planner");
        assertTrue(turnService.contains("engine.execute(plan.tool(), plan.args()"), "and the engine disposes");
        assertTrue(turnService.contains("replier.reply("), "and the replier answers");
        assertTrue(ai.contains("turns.run("), "the plain endpoint delegates to that one turn");
        int turnImplementations = 0;
        for (File source : javaFiles(out.resolve("src/main/java"))) {
            if (Files.readString(source.toPath()).contains("planner.plan(message, context)")) {
                turnImplementations++;
            }
        }
        assertEquals(1, turnImplementations, "the turn sequence exists once, not once per endpoint");
        assertFalse(ai.contains("getOrDefault(\"tool\""),
                "the tool-name-in shape must be gone, not kept alongside");
        assertTrue(ai.contains("@GetMapping(\"/ai/tools\")"), "the tool list stays");

        // The effects list is the console's, not this application's: the envelope and the fields the
        // console's own model requires. A bare array compiles, runs and looks fine — it is only the
        // console that can neither page nor render it, which is why this is asserted on the emission.
        String governance = Files.readString(
                out.resolve("src/main/java/com/example/crm/web/GovernanceController.java"));
        for (String key : List.of("total", "page", "limit", "items")) {
            assertTrue(governance.contains("body.put(\"" + key + "\""),
                    "the effects list must answer the console's envelope field '" + key + "'");
        }
        for (String field : List.of("id", "toolName", "conversationId", "resultType", "resultId",
                "argsHash", "createdAt", "targetExists", "targetSoftDeleted", "targetTitle",
                "beforeSnapshot", "afterSnapshot", "compensationGroup", "parentEffectId")) {
            assertTrue(governance.contains("view.put(\"" + field + "\""),
                    "a console row requires '" + field + "'");
        }
        // The contract gives `status` and `revokeStatus` different vocabularies, so one stored field
        // cannot be written into both — the row would claim a revoke that was never attempted. A
        // failed attempt is the third reading: `revoke_failed` reaches both fields without pretending
        // the revoke happened.
        //
        // 契约给 `status` 与 `revokeStatus` 的是**两套词表**，所以一条存储字段不能同时写进两者 ——
        // 那样这一行会声称一次**从未试过**的撤销。失败的尝试是**第三种**读数：`revoke_failed` 进两个
        // 字段，同时不假装撤销发生过。
        assertTrue(governance.contains(
                        "\"revoke_failed\".equals(stored) ? \"revoke_failed\" : \"executed\""),
                "the effect's own status is derived rather than the revoke's word copied");
        assertTrue(governance.contains(
                        "view.put(\"revokeStatus\", \"executed\".equals(stored) ? null : stored)"),
                "and the revoke field is null while no revoke was ever attempted");
        assertTrue(governance.contains("\"revoke_failed\".equals(effect.revokeStatus())"),
                "a failed attempt stays retryable, not stranded behind a hidden button");
        assertTrue(Files.readString(out.resolve("src/main/java/com/example/crm/ai/SideEffectStore.java"))
                        .contains("public synchronized void setRevokeFailed(Long id)"),
                "the store carries the failed state the console reads");
        // `afterSnapshot` is only honest if it is captured where the result still is what the decision
        // produced, and only carries a value if the store keeps it.
        //
        // `afterSnapshot` 只有在**结果仍然是这次决策产出的那个样子**的地方捕获才诚实，也只有在**存储留着它**
        // 时才带得出值。
        assertTrue(Files.readString(out.resolve("src/main/java/com/example/crm/ai/SideEffectStore.java"))
                        .contains("String argsHash, String afterSnapshot, Instant createdAt"),
                "an effect carries what the tool produced");
        assertTrue(Files.readString(out.resolve("src/main/java/com/example/crm/ai/GovernanceEngine.java"))
                        .contains("CanonicalJson.json(result)"),
                "captured at the moment the write ran, not re-derived later");
        assertFalse(governance.contains("public List<SideEffectStore.Effect> effects"),
                "the bare array is the shape that was replaced, not kept alongside it");
        // The trailing `;` is the assertion, not decoration: `MAX_PAGE_SIZE = 100` is a substring of
        // `= 1000`, so without it a cap raised to a thousand would still satisfy this check.
        assertTrue(governance.contains("MAX_PAGE_SIZE = 100;"),
                "the console cannot ask for the whole table by asking for a big limit");
        // Revoking has to compensate, or `local_compensate` would be a class this application claims
        // and does not honour — a console button that only flips a flag.
        assertTrue(governance.contains("setDeletedAt(Instant.now())"),
                "revoke soft-deletes the row the effect created");
        // ...and it leaves a line on the chain, or the status would move with no AI audit trail — the
        // escape the contract's `effect_revoke` value exists to close. Every other governance
        // transition in this application already writes one; a revocation writing nothing is the one
        // state change a reader could not find.
        //
        // ……而且它在链上留一行，否则状态动了却没有任何 AI 审计留痕——契约的 `effect_revoke` 正是为堵这个
        // 逃逸口而存在。这个应用里其它每一次治理迁移都已经写行；一次撤销什么都不写，是**唯一一处读的人找不到**
        // 的状态变化。
        assertTrue(governance.contains("audit.append(\"effect_revoke\", principal.userId(),"),
                "a revocation is audited, under the contract's own value for it");
        assertTrue(governance.contains("sideEffects.setRevokeFailed(id)"),
                "a compensation that throws marks the effect `revoke_failed`");
        assertTrue(governance.contains("true, \"failed\", effect.toolName()"),
                "and the chain gets a failed row, not a success-shaped one");
        // The attempt is written before the tool runs, so "who tried" does not depend on the result
        // line — the same row the runtime writes (D36 ②). Ordering is the assertion: a fix that wrote
        // both after the fact would satisfy a presence check and give nothing.
        //
        // 尝试写在工具跑之前，好让「谁试过」不取决于结果行 —— 与运行时写的是同一条（D36 ②）。断的是**顺序**：
        // 一个「两行都写在事后」的修法能过存在性检查，却什么都没给。
        String engineSource = Files.readString(
                out.resolve("src/main/java/com/example/crm/ai/GovernanceEngine.java"));
        int intentAt = engineSource.indexOf(
                "audit.append(\"tool_call\", userId, tool.name() + \" attempted\", false, \"attempted\",");
        int executesAt = engineSource.indexOf("Map<String, Object> result = tool.execute(args, userId);");
        assertTrue(intentAt > 0, "the generated application records the attempt, not only the result");
        assertTrue(executesAt > 0, "the tool call is the line the attempt has to precede");
        assertTrue(intentAt < executesAt, "the attempt is on the chain before the tool runs");
        // The catalogue and the chain's own state are the runtime's admin surfaces, and they are gated
        // here too — a plain caller is refused rather than shown them. Asserted on both files, because
        // "one endpoint per controller" is exactly the shape where one of the two gets forgotten.
        //
        // 名录与链自身的状态是运行时的管理面，这里同样加闸——普通调用者被拒，而不是被告知。两个文件都断言，
        // 因为「每个控制器一条端点」正是二者之一会被漏掉的那种形状。
        assertTrue(ai.contains("if (!principal.isManager()) {"),
                "the tool catalogue is gated at administrator, matching the carrier that serves it");
        // The chain's state is gated the same way, and that is a change: it used to ask who was
        // calling and stop there, on the reasoning that the runtime served it to any authenticated
        // caller and a narrower rule here would be a different surface wearing the same path. The
        // runtime gates it at administrator now, as the object's own implementation always did, so
        // this one follows — resolving the caller answers "is there a caller I know", which is not
        // the same question as "may this caller see the chain's state".
        //
        // 链的状态同样上了闸，而这是**一处改动**：它过去只问「谁在调」就停在那里，理由是运行时把它伺服给
        // **任何已认证**的调用者、而在这里立一条更窄的规则就是**同一个路径上的另一个面**。运行时现在按这个
        // 对象**自己的实现**把它守在管理员上，故这一条跟上来 —— 解析调用方答的是「有没有一个我认识的调用者」，
        // 那与「这个调用方可不可以看到链的状态」**不是同一个问题**。
        int verifyAt = governance.indexOf("public Map<String, Object> verify(");
        assertTrue(verifyAt > 0, "the chain's state is served at all");
        String verifyBody = governance.substring(verifyAt,
                governance.indexOf("return answer;", verifyAt));
        assertTrue(verifyBody.contains("@RequestHeader(value = \"Authorization\""),
                "it asks who is calling before it answers");
        assertTrue(verifyBody.contains("if (!principal.isManager()) {"),
                "and refuses a caller who is not an administrator, as the runtime does");
        // The object requires `chain`, and the rows it walked are what makes a chain checkable by hand:
        // gating the answer while leaving the required field out would be half-conforming to one
        // object, which is worse than not conforming to it at all.
        //
        // 对象**要求** `chain`，而它走过的那些行正是「链能被手工查」的来处：**上了闸却把这个必填字段漏掉**，
        // 是对**同一个**对象**半符合** —— 那比完全不符合更糟。
        assertTrue(verifyBody.contains("node.put(\"prevHash\", row.prevHash())"),
                "the answer carries the rows it walked, in the frozen `chain` shape");
        assertTrue(verifyBody.contains("answer.put(\"chain\", chain)"),
                "and names that field `chain`, which is what the object requires");
        // The chain is readable now, and this endpoint *is* gated at administrator — the difference
        // being that it answers with the rows themselves, which name who acted, while the verdict
        // above names nobody. Its rows answer the frozen `ai-audit-log-row`, and one thing about that
        // is worth pinning on its own: `isError` is recorded *beside* the chain and never inside the
        // hashed payload, or every row already written would stop verifying.
        //
        // 链现在读得回来了，而这条端点**确实**上了管理员的闸 —— 区别在于它回的是**行本身**（点得出谁动的手），
        // 而上面那个结论**不点名任何人**。它的行按冻结的 `ai-audit-log-row` 作答；其中一件事值得单独钉住：
        // `isError` 记在链**旁边**、**从不**进哈希载荷，否则**已经写下的每一行**都会验不过。
        int logsAt = governance.indexOf("@GetMapping(\"/audit/logs\")");
        assertTrue(logsAt > 0, "the chain's rows are readable from the generated application");
        String logsBody = governance.substring(logsAt,
                governance.indexOf("private static Map<String, Object> auditRow("));
        assertTrue(logsBody.contains("if (!principal.isManager()) {"),
                "the rows name who acted, so this one is gated where the bare verdict is not");
        for (String field : List.of("id", "userId", "action", "detail", "isError", "createdAt")) {
            assertTrue(governance.contains("view.put(\"" + field + "\", row."),
                    "the frozen row requires '" + field + "'");
        }
        String auditStore =
                Files.readString(out.resolve("src/main/java/com/example/crm/ai/AuditChainStore.java"));
        assertTrue(auditStore.contains("boolean isError, String prevHash, String hash"),
                "a row carries whether the call went the way the caller asked");
        String hashed = auditStore.substring(
                auditStore.indexOf("private static Map<String, Object> payload("));
        assertFalse(hashed.contains("isError"),
                "and it stays out of the hashed payload, or every existing row stops verifying");
        // F10: the generated read surface answers the same object/period filters the runtime's does.
        // Spring drops an undeclared query parameter silently, so a filter this handler does not
        // declare returns a wider list that looks filtered — the failure this pins shut. `until`
        // closes the period, `objectType` + `objectId` resolve through this application's own ledger
        // (the execution id is the link), and half a pair is refused rather than widened.
        //
        // F10：生成物读面答与运行时相同的对象/区间筛选。Spring 会**静默丢弃**未声明的查询参数，故一个
        // 没被声明的筛选回出的是**看着像筛过、其实更宽**的列表 —— 这正是这里钉死的失败。`until` 闭合区间，
        // `objectType` + `objectId` 经本应用**自己的台账**解析（执行 id 是那条关联），半个对子是**被拒绝**、
        // 不是被放宽。
        for (String declared : List.of("until", "objectType", "objectId")) {
            assertTrue(logsBody.contains("@RequestParam(required = false) String " + declared + ","),
                    "'" + declared + "' is declared, so Spring cannot drop it silently");
        }
        assertTrue(logsBody.contains("if ((objectType == null) != (objectId == null)) {"),
                "half an object filter is a 400, not a wider read");
        assertTrue(logsBody.contains("\"objectType and objectId must be given together\""),
                "and says which pair it needs");
        assertTrue(logsBody.contains("objectRowIds(objectType, objectId, from, to, userId, errorsOnly)"),
                "the object filter is resolved once, before the rows are paged");
        assertTrue(logsBody.contains(
                        ".filter(row -> objectRowIds == null || objectRowIds.contains(row.id()))"),
                "and applied to the rows, never dropped when it selects nothing");
        assertTrue(logsBody.contains("!row.createdAt().isAfter(to)"),
                "`until` closes the period at the row's own time");
        assertTrue(logsBody.contains("instant(\"until\", until)"),
                "and a bad `until` is named as `until`, not answered as a wider range");
        assertTrue(governance.contains("sideEffects.findByResultTypeAndResultId(resultType, resultId)"),
                "the object pair is resolved through this application's own ledger");
        assertTrue(governance.contains("executions.contains(row.executionId())"),
                "the ledger's execution ids select exactly those executions' rows");
        assertTrue(governance.contains(
                        "return new LinkedHashSet<>(sentenceRowIds(resultType, resultId, since, until));"),
                "when the ledger selects nothing, the row's own typed key answers instead");
        assertTrue(governance.contains("return \" · object \" + word + \" #\" + key;"),
                "whose spelling is the contract's single definition");
        assertTrue(governance.contains("word.length() > 120") && governance.contains("[0-9]{1,18}"),
                "including the kind cap and the 1-18 digit key");
        // The execution id is the contract's optional correlation key (v6/v7 `ai-audit-log-row` and
        // `side-effect-revoke`), so both the audit row and the effect row answer it with the same
        // value — that is what lets a console pair them without guessing from tool + user + time.
        // It still must not enter the hashed payload, which is the frozen three-field shape.
        //
        // 执行 id 是契约的可选关联键（v6/v7 的 `ai-audit-log-row` 与 `side-effect-revoke`），故审计行与
        // 副作用行用**同一个值**答它 —— 这正是控制台不必靠 tool + user + 时间去猜就能配对的原因。它仍
        // **不得**进哈希载荷，载荷是冻结的三字段形状。
        assertTrue(governance.contains("view.put(\"executionId\", row.executionId());"),
                "the audit row answers the contract's optional executionId");
        assertTrue(governance.contains("view.put(\"executionId\", effect.executionId());"),
                "and the effect row answers the same value, so the two can be paired");
        assertFalse(hashed.contains("executionId"),
                "the correlation key stays out of the hashed payload, for the same reason `isError` does");
        String effectStore = Files.readString(
                out.resolve("src/main/java/com/example/crm/ai/SideEffectStore.java"));
        assertTrue(effectStore.contains("findByResultTypeAndResultId(String resultType,"),
                "the ledger answers the object filter by the pair it recorded");
        assertTrue(effectStore.contains("String.valueOf(e.resultId()).equals(resultId)"),
                "comparing the business key as text, so leading zeros stay significant");
        assertTrue(engineSource.contains("String executionId = UUID.randomUUID().toString();"),
                "each governed execution gets the id its rows share");
        assertTrue(engineSource.contains("pending.conversationId(), executionId)"),
                "the approval row and the run it authorizes carry one execution id");
        assertTrue(engineSource.contains("conversationId, executionId).id()"),
                "and the effect is recorded with the same id the rows carry");
        // The tool's *declared* result type, not its name: the console groups effects by what they made.
        String writeTool = Files.readString(
                out.resolve("src/main/java/com/example/crm/ai/CreateFollowupTool.java"));
        assertTrue(writeTool.contains("return \"follow_up\";"),
                "the write tool answers the spec's result type here");

        // The streaming channel (ADR-0014): the console's own path — two endpoints, one handler, and the
        // event names it renders in order. A generated app that answered 404 here is the gap this closes.
        String stream = Files.readString(
                out.resolve("src/main/java/com/example/crm/web/ChatStreamController.java"));
        assertTrue(stream.contains("@PostMapping(\"/ai/chat/stream\")"), "the streaming endpoint");
        assertTrue(stream.contains("@PostMapping(\"/admin/ai/chat/stream\")"),
                "and the one an administrator is sent to");
        assertTrue(stream.contains("principal.isManager()"),
                "the management path is gated by the role, not by a second assistant");
        assertTrue(stream.contains("sendUnlessGone(emitter, gone, \"tool_start\""),
                "the console renders 'tool_start', through the send that survives a caller hanging up");
        assertTrue(stream.contains("sendUnlessGone(emitter, gone, \"text\""),
                "and 'text', one frame per piece");
        for (String event : List.of("confirmation_request", "confirmation_decision",
                "tool_end", "done")) {
            assertTrue(stream.contains("send(emitter, \"" + event + "\""),
                    "the console renders '" + event + "'");
        }
        // The reply's grain: one frame per piece the replier wrote, and the step reported before the
        // first piece so the frozen order holds. A generated app that buffered the reply and sent it
        // once would still pass every event-name check above.
        //
        // 回复的颗粒：replier 写几片就发几帧，且**先报步骤、后发第一片**，冻结的次序才成立。一个把回复攒起来
        // 一次发完的生成物，上面那些事件名检查**照样全过**。
        assertTrue(stream.contains(
                        "delta -> sendUnlessGone(emitter, gone, \"text\", Map.of(\"content\", delta))"),
                "the reply is reported piece by piece");
        assertTrue(stream.contains("plan -> sendUnlessGone(emitter, gone, \"tool_start\""),
                "and the step is reported before the first piece");
        // The turn runs on an executor, not on the request thread: Spring initializes the emitter only
        // after the handler returns, and every frame sent before that is held and replayed at the end.
        // The pool is bounded on purpose — an unbounded one turns a slow provider into unbounded
        // threads — and the template has to keep both properties, not just the call.
        //
        // 回合跑在执行器上、不在请求线程：Spring 要等 handler 返回才初始化 emitter，之前发出的帧会被攒住、
        // 在结尾重放。池刻意有界 —— 无界池会把「供应商慢」放大成无界线程数；模板必须同时保住这两点，而不只是那个调用。
        assertTrue(stream.contains("@Qualifier(\"chatStreamTurns\")"),
                "the controller takes the turn executor by name");
        assertTrue(stream.contains("turnExecutor.execute(() -> report("),
                "and the turn itself runs on that executor, not on the request thread");
        String streamConfig = Files.readString(
                out.resolve("src/main/java/com/example/crm/web/ChatStreamConfiguration.java"));
        assertTrue(streamConfig.contains("@Bean(name = \"chatStreamTurns\""),
                "the executor the controller asks for is declared");
        assertTrue(streamConfig.contains("new ThreadPoolExecutor("),
                "as a bounded pool, not a cached one");
        assertTrue(streamConfig.contains("ArrayBlockingQueue"),
                "whose queue bounds how many turns can wait");
        // Frames leave as they are produced only when the turn runs off the request thread: Spring
        // initializes the emitter after the handler returns, so a turn run there would buffer every
        // frame and replay them at the end. The pool is bounded, and a refused turn ends that stream
        // with an error rather than running on the request thread and bringing the replay back.
        //
        // 帧只有**回合跑在请求线程之外**时才会边产生边离开：Spring 要等 handler 返回才初始化 emitter，
        // 跑在请求线程上的回合会把每一帧攒住、在结尾重放。池是有界的，被拒的回合结束那条流并报错，而不是
        // 挪回请求线程、把重放请回来。
        assertTrue(stream.contains("@Qualifier(\"chatStreamTurns\") ExecutorService turnExecutor"),
                "the turn runs on the stream's own executor, not the request thread");
        assertTrue(stream.contains("turnExecutor.execute("),
                "and it is submitted before the emitter can be initialized");
        assertTrue(stream.contains("catch (RejectedExecutionException refused)"),
                "a full pool is not answered by running the turn on the request thread");
        assertTrue(stream.contains("emitter.completeWithError(refused)"),
                "the refused stream ends with an error instead of hanging");
        String streamConfiguration = Files.readString(
                out.resolve("src/main/java/com/example/crm/web/ChatStreamConfiguration.java"));
        assertTrue(streamConfiguration.contains("@Bean(name = \"chatStreamTurns\""),
                "the executor is declared under the name the controller asks for");
        assertTrue(streamConfiguration.contains("new ThreadPoolExecutor(")
                        && streamConfiguration.contains("ArrayBlockingQueue"),
                "and the pool is bounded rather than growing with the provider's slowness");
        // A caller who hung up must stop the frames, not the turn: the reply is written to the
        // transcript after the replier returns, so a send that threw would lose it.
        //
        // 挂断的调用方**停下的是帧，不是回合**：回复在 replier 返回之后才写进会话记录，一个会抛的发送会让它丢掉。
        assertTrue(stream.contains("catch (RuntimeException clientGone)"),
                "a send that fails stops the frames and leaves the turn to finish");
        assertTrue(stream.contains("watchers.watch("), "the stream waits on the token a decision arrives by");
        assertTrue(stream.contains("watchers.expired(token)"),
                "and its wait has a deadline of its own, ahead of the connection's");
        assertTrue(stream.contains("ConfirmationLifecycle.DEFAULT_TTL_MILLIS"),
                "whose length is the contract's, not a number restated here");
        String watchersFile = Files.readString(
                out.resolve("src/main/java/com/example/crm/ai/ConfirmationWatchers.java"));
        assertTrue(watchersFile.contains("waiting.remove(token)"),
                "delivering removes the waiter first, so a decision and an expiry cannot both land");

        // The README has to say what the answer is, or "deterministic fallback" reads as a model the
        // deployment forgot to configure.
        String readme = Files.readString(out.resolve("README.md"));
        assertTrue(readme.contains("## Conversation"), "the README documents the conversation shape");
        assertTrue(readme.contains("`provider` is `deterministic`"),
                "including that the default reply names itself as no model");
        assertTrue(readme.contains("routes on"), "and the words the fallback routes on");
        assertTrue(readme.contains("## Side effects"), "the README documents the effects surface");
        assertTrue(readme.contains("`conversationId` names the conversation"),
                "including where the effect's conversation id comes from, and when it is null");
        assertTrue(readme.contains("## Streaming"), "the README documents the streaming channel");
        assertTrue(readme.contains("Why it stays open"), "including why the stream is long-lived");
        assertTrue(readme.contains("in-process"), "and that the registry behind it is in-process");
        // The operations checklist is what a deployment hands an operator, and its load-bearing half is
        // not the commands: it is which half of the state a restart destroys. Asserted here so the claim
        // cannot quietly leave the README — a deployment told only how to take a backup would believe the
        // backup covers the audit chain too.
        //
        // 运维清单是交给运维的那一页，而它**载重的那半不是命令** —— 是「重启会毁掉哪一半状态」。在这里断言，
        // 是为了让那句话不能悄悄离开 README：一个只被告知「怎么备份」的部署，会以为备份也盖住了审计链。
        assertTrue(readme.contains("## Operations"), "the README carries the operations checklist");
        assertTrue(readme.contains("are held in memory"),
                "including what a restart loses — the governance record is memory, not the database");
        assertTrue(readme.contains("pg_dump"), "and how to back the durable half up");
        assertTrue(readme.contains("demo-grade on purpose"),
                "and that the volatile half is declared as the design rather than read as an oversight");
        assertTrue(readme.contains("`ddl-auto=validate`"), "and that an upgrade is a migration, validated at boot");

        // The generated project consumes a *published* coordinate, so the version in its pom has to be
        // the one this build publishes. It is filtered from the project version for that reason; this
        // pins the emission, because a literal written back into the template would be the silent way
        // to drift — and the failure would land in the generated project's build instead of here.
        String pom = Files.readString(out.resolve("pom.xml"));
        Matcher protocolDependency = Pattern.compile(
                        "<artifactId>keelbase4j-protocol</artifactId>\\s*<version>([^<]+)</version>")
                .matcher(pom);
        assertTrue(protocolDependency.find(), "the generated pom depends on the protocol library");
        String filtered = versionThisBuildPublishes();
        // Both sides read the same file, so a filtering regression would leave the raw placeholder on
        // both and satisfy the equality below. Asserting the value is a version, not a placeholder, is
        // what keeps that from being a passing test of nothing. The generator's own reader has the
        // same guard, which is the end-to-end version of this check.
        assertFalse(filtered.contains("@") || filtered.contains("$"),
                "the build must have filtered the placeholder out: " + filtered);
        assertEquals(filtered, protocolDependency.group(1),
                "and the emitted dependency is on the version this build publishes, not a literal");

        // The generated app runs on H2 out of the box and has to be able to run on PostgreSQL: the
        // deployment a pilot targets is PostgreSQL, and a driver a project does not declare is not
        // something a deployment can add from the outside. Both ride along and the URL decides — the
        // same shape the core takes for its own dialect. Flyway's PostgreSQL module comes with them for
        // the same reason it comes with the core: this app runs Flyway itself, and Flyway refuses a
        // database it has no module for.
        //
        // Asserted on the pom with its comments stripped, so that what is being checked is a dependency
        // and not a sentence about one — the template carries prose about the drivers, and a plain
        // `contains` would be satisfied by that prose alone.
        String dependencies = pom.replaceAll("(?s)<!--.*?-->", "");
        assertTrue(dependencies.contains("<groupId>org.postgresql</groupId>")
                        && dependencies.contains("<artifactId>postgresql</artifactId>"),
                "the generated pom declares the PostgreSQL driver, so the app can be pointed at one");
        assertTrue(dependencies.contains("<artifactId>flyway-database-postgresql</artifactId>"),
                "and Flyway's PostgreSQL module, without which Flyway will not run against one");

        // The generated project compiles as real Java source.
        List<File> sources = javaFiles(out.resolve("src/main/java"));
        assertFalse(sources.isEmpty(), "no sources generated");
        Path classes = out.resolve("target/classes");
        Files.createDirectories(classes);

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "a JDK is required to compile generated sources");
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager manager =
                     compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(sources);
            List<String> options = List.of(
                    "-classpath", System.getProperty("java.class.path"),
                    "-d", classes.toString());
            boolean ok = compiler.getTask(null, manager, diagnostics, options, null, units).call();
            assertTrue(ok, () -> "generated sources failed to compile:\n" + diagnostics.getDiagnostics().stream()
                    .map(Object::toString).collect(Collectors.joining("\n")));
        }
    }

    /**
     * The create tool records what it wrote, not only the id.
     *
     * <p>The runtime stores the tool's result map as the ledger's {@code afterSnapshot}, and the audit
     * console's fourth question ("what did it become") reads the fields from that snapshot. A create
     * result carrying only {@code resultId} leaves the cell saying "no field values were recorded"
     * while the write did record them. The assertion is on the emitted source because that is the
     * artifact a deployment runs; the field names are the ones the generated entity declares.
     *
     * 新建工具记下它**写了什么**，不只是 id。
     *
     * <p>运行时把工具的结果 map 存成台账的 {@code afterSnapshot}，审计控制台的第四问（「改成了什么」）
     * 正从那份快照取字段。只带 {@code resultId} 的新建结果会让那一格说「没有记下字段值」，而这次写其实
     * 记了。断言落在**生成出来的源码**上，因为那才是部署实际运行的产物；字段名取生成实体自己声明的那几个。
     */
    @Test
    void s2_the_create_tool_result_carries_the_fields_it_wrote() throws IOException {
        BusinessSpec spec = new BusinessSpecParser().parse(REQUEST);
        Path out = Path.of("target", "gen-tool-result-test");
        deleteRecursively(out);
        new JavaGenerator().generate(spec, out);

        String tool = Files.readString(
                out.resolve("src/main/java/com/example/crm/ai/CreateFollowupTool.java"));

        assertTrue(tool.contains("result.put(\"resultId\", saved.getId());"),
                "the runtime still needs the id it records the effect against");
        assertTrue(tool.contains("result.put(\"customerId\", saved.getCustomerId());"),
                "the result map carries the customer the follow-up was written for");
        assertTrue(tool.contains("result.put(\"note\", saved.getNote());"),
                "and the note — the field the audit read face's fourth question shows");
    }

    private static List<File> javaFiles(Path root) throws IOException {
        List<File> files = new ArrayList<>();
        try (var stream = Files.walk(root)) {
            stream.filter(p -> p.toString().endsWith(".java")).forEach(p -> files.add(p.toFile()));
        }
        return files;
    }

    /** What the build filtered into the generator's resources — the one source for the version. */
    private static String versionThisBuildPublishes() throws IOException {
        try (InputStream in = GeneratorTest.class.getResourceAsStream("/keelbase4j-generator.properties")) {
            assertNotNull(in, "the filtered resource must be on the test classpath");
            Properties properties = new Properties();
            properties.load(in);
            return properties.getProperty("protocol.version");
        }
    }

    private static void deleteRecursively(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (var stream = Files.walk(path)) {
            for (Path p : stream.sorted((a, b) -> b.getNameCount() - a.getNameCount()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}
