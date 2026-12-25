// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.com.keelbase.runtime.domain.Customer;
import cn.com.keelbase.runtime.domain.CustomerRepository;
import cn.com.keelbase.runtime.engine.ExecutionOutcome;
import cn.com.keelbase.runtime.engine.GovernedExecutionEngine;
import cn.com.keelbase.runtime.identity.Principal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * The positive path on the rows the runtime actually writes: run a real R4 tool through the engine,
 * let its two-person gate settle, then hand the reader the execution id and require it to reconstruct
 * the key from the business row. The fixture-based test proves the adapter's branches; this one proves
 * the branches meet the write path — the claim, the effect and the business row are the engine's own,
 * not hand-built.
 *
 * <p>Only {@code escalate_customer} is used: it is the registered tool whose whole argument list is one
 * required number, so the row can rebuild the call without guessing whether an optional argument was
 * omitted. A tool with an optional argument would make the positive case pass or fail depending on how
 * the caller filled it, which is exactly why those two recipes stay {@code reconstructible:false}.
 *
 * <p>正例跑在**运行时真正写出**的那些行上：让引擎真实执行一个 R4 工具、走完双人门，再把执行 id 交给
 * 读取器，要求它从业务行重建出键。夹具测试证的是适配层的各条分支；这一条证的是分支与写路径**接得上** ——
 * claim、effect 与业务行都是引擎自己写的，不是手工搭的。
 *
 * <p>只用 {@code escalate_customer}：它是已登记工具里唯一「整份参数表就是一个必填数字」的那个，业务行
 * 能无损重建那次调用，不用猜某个可选参数是不是被省略了。带可选参数的工具会让正例取决于调用方怎么填，
 * 这正是另外两条配方保持 {@code reconstructible:false} 的原因。
 */
@SpringBootTest
@ActiveProfiles("test")
class BusinessRowCrossCheckWritePathTest {

    private static final Principal OPERATOR = new Principal("alice", "user");
    private static final Principal APPROVER = new Principal("carol", "admin");

    @Autowired
    private GovernedExecutionEngine engine;

    @Autowired
    private CustomerRepository customers;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private BusinessRowCrossCheckReader reader;

    /**
     * A real approved write leaves a claim, an effect and a follow-up row that agree on the key.
     *
     * <p>一次真实的已批准写，留下的 claim、effect 与跟进行在键上彼此一致。
     */
    @Test
    void aRealApprovedWriteCrossChecksAgainstTheRowsItLeft() throws Exception {
        Execution execution = approvedEscalation("Cross-check Co");

        BusinessRowCrossCheck.Outcome outcome = reader.check(execution.executionId());

        assertEquals(BusinessRowCrossCheck.Verdict.CROSS_CHECKED, outcome.verdict(),
                "the engine's own rows must cross-check: " + outcome);
        assertNotNull(outcome.recomputedKey());
        assertEquals(outcome.claimKey(), outcome.recomputedKey(),
                "the key rebuilt from the follow-up row is the key the pre-write claim carried");
        assertEquals("settled", claimStatus(outcome.claimKey()),
                "guard: the claim the reader compared against is the settled one, not a leftover");
    }

    /**
     * Changing the business column breaks the cross-check; restoring it heals it. This is the data
     * side disagreeing with a record side that still says "executed" — the exact drift the checker
     * exists to name.
     *
     * <p>改掉业务列则交叉不成立；改回去又成立。这是数据侧与仍写着 executed 的记录侧不一致 —— 正是校验器
     * 存在的意义所在。
     */
    @Test
    void changingTheBusinessColumnBreaksTheCrossCheckAndRestoringItHeals() throws Exception {
        Execution execution = approvedEscalation("Changed Co");

        try (Connection connection = dataSource.getConnection();
             PreparedStatement update = connection.prepareStatement(
                     "update follow_ups set customer_id = customer_id + 1000 where id = ?")) {
            update.setLong(1, execution.followUpId());
            assertEquals(1, update.executeUpdate());
        }

        BusinessRowCrossCheck.Outcome changed = reader.check(execution.executionId());
        assertEquals(BusinessRowCrossCheck.Verdict.SOURCE_MISMATCH, changed.verdict(),
                "a row that no longer rebuilds the claimed arguments is a mismatch, not a pass: " + changed);

        try (Connection connection = dataSource.getConnection();
             PreparedStatement restore = connection.prepareStatement(
                     "update follow_ups set customer_id = customer_id - 1000 where id = ?")) {
            restore.setLong(1, execution.followUpId());
            assertEquals(1, restore.executeUpdate());
        }

        BusinessRowCrossCheck.Outcome healed = reader.check(execution.executionId());
        assertEquals(BusinessRowCrossCheck.Verdict.CROSS_CHECKED, healed.verdict(),
                "restoring the column restores the cross-check: " + healed);
    }

    private record Execution(String executionId, long followUpId) {
    }

    private Execution approvedEscalation(String customerName) throws SQLException {
        Long customerId = customers.save(new Customer(customerName, "low", OPERATOR.userId())).getId();
        ExecutionOutcome asked = engine.execute("escalate_customer",
                Map.of("customerId", customerId), OPERATOR);
        assertEquals("requires_approval", asked.status(), "R4 waits for a second person");

        ExecutionOutcome approved = engine.decideApproval(asked.token(), APPROVER, "approve");
        assertEquals("executed", approved.status(), "the second person's answer runs the write");

        assertNotNull(approved.effectId(), "an executed write records its effect");
        return new Execution(
                scalar("select execution_id from side_effects where id = ?", approved.effectId()),
                Long.parseLong(scalar("select result_id from side_effects where id = ?", approved.effectId())));
    }

    private String claimStatus(String key) throws SQLException {
        return scalar("select status from write_claims where idempotency_key = ?", key);
    }

    private String scalar(String sql, Object parameter) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, parameter);
            try (ResultSet result = statement.executeQuery()) {
                assertTrue(result.next(), "expected one row for: " + sql);
                return result.getString(1);
            }
        }
    }
}
