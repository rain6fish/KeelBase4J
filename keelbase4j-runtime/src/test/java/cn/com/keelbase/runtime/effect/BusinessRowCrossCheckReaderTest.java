// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.com.keelbase.protocol.CanonicalJson;
import java.sql.Connection;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The read-only adapter's four paths, against a fixture schema: a matching row, a changed business
 * column, a missing row and a tool with no reconstructible spec. The fixture uses its own table names
 * so the test does not depend on, or disturb, the runtime schema.
 *
 * <p>只读适配层的四条路径，跑在夹具库上：匹配行、改过的业务列、行缺失、无可重建 spec 的工具。
 * 夹具用独立表名，不依赖也不改动运行时库。
 */
class BusinessRowCrossCheckReaderTest {

    private static final String USER = "alice";
    private static final String TOOL = "xcheck_tool";
    private static final String EXECUTION = "exec-1";
    private static final String ESCALATION_EXECUTION = "exec-escalate";

    private static final BusinessRowCrossCheckReader.Tables TABLES =
            new BusinessRowCrossCheckReader.Tables("xcheck_audit", "xcheck_effect", "xcheck_claim");

    private static final BusinessRowCrossCheck.Spec SPEC = new BusinessRowCrossCheck.Spec(
            TOOL, "xcheck_contact", "id",
            ordered("id", "id", "phone", "phone"),
            ordered("id", "long", "phone", "string"));

    private JdbcDataSource dataSource;
    private String key;

    private static Map<String, String> ordered(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static String keyFor(long id, String phone) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("id", id);
        args.put("phone", phone);
        return SideEffectService.idempotencyKey(USER, TOOL, CanonicalJson.json(args));
    }

    @BeforeEach
    void fixture() throws Exception {
        dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:xcheck-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        key = keyFor(42L, "123");
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("create table xcheck_effect (execution_id varchar(64), tool_name varchar(64),"
                    + " user_id varchar(64), result_id varchar(64), idempotency_key varchar(128))");
            statement.execute("create table xcheck_audit (execution_id varchar(64), outcome varchar(32))");
            statement.execute("create table xcheck_claim (idempotency_key varchar(128))");
            statement.execute("create table xcheck_contact (id bigint primary key, phone varchar(64))");
            statement.execute("create table follow_ups (id bigint primary key, customer_id bigint)");
            statement.execute("insert into xcheck_effect values ('" + EXECUTION + "', '" + TOOL + "', '"
                    + USER + "', '42', '" + key + "')");
            statement.execute("insert into xcheck_audit values ('" + EXECUTION + "', 'executed')");
            statement.execute("insert into xcheck_claim values ('" + key + "')");
            statement.execute("insert into xcheck_contact values (42, '123')");
        }
    }

    private BusinessRowCrossCheck.Outcome check(CrossCheckSpecRegistry registry) {
        return new BusinessRowCrossCheckReader(dataSource, registry, TABLES).check(EXECUTION);
    }

    @Test
    void aMatchingRowIsCrossChecked() {
        BusinessRowCrossCheck.Outcome outcome = check(CrossCheckSpecRegistry.of(List.of(SPEC)));

        assertEquals(BusinessRowCrossCheck.Verdict.CROSS_CHECKED, outcome.verdict());
        assertEquals(key, outcome.recomputedKey());
    }

    /**
     * The registered demo tool reconstructs its one required argument; a changed column breaks it.
     *
     * <p>已登记的演示工具能重建它那一个必填参数；改掉一列则交叉不成立。
     */
    @Test
    void theRegisteredEscalationSpecCrossChecksAndAChangedColumnBreaksIt() throws Exception {
        CrossCheckSpecRegistry registry = CrossCheckSpecRegistry.loadDefault();
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("customerId", 17L);
        String claim = SideEffectService.idempotencyKey(USER, "escalate_customer",
                CanonicalJson.json(args));
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("insert into xcheck_effect values ('" + ESCALATION_EXECUTION
                    + "', 'escalate_customer', '" + USER + "', '7', '" + claim + "')");
            statement.execute("insert into xcheck_audit values ('" + ESCALATION_EXECUTION + "', 'executed')");
            statement.execute("insert into xcheck_claim values ('" + claim + "')");
            statement.execute("insert into follow_ups values (7, 17)");
        }

        BusinessRowCrossCheck.Outcome outcome =
                new BusinessRowCrossCheckReader(dataSource, registry, TABLES).check(ESCALATION_EXECUTION);
        assertEquals(BusinessRowCrossCheck.Verdict.CROSS_CHECKED, outcome.verdict());
        assertEquals(claim, outcome.recomputedKey());

        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("update follow_ups set customer_id = 18 where id = 7");
        }
        BusinessRowCrossCheck.Outcome changed =
                new BusinessRowCrossCheckReader(dataSource, registry, TABLES).check(ESCALATION_EXECUTION);
        assertEquals(BusinessRowCrossCheck.Verdict.SOURCE_MISMATCH, changed.verdict());

        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("update follow_ups set customer_id = 17 where id = 7");
        }
        BusinessRowCrossCheck.Outcome restored =
                new BusinessRowCrossCheckReader(dataSource, registry, TABLES).check(ESCALATION_EXECUTION);
        assertEquals(BusinessRowCrossCheck.Verdict.CROSS_CHECKED, restored.verdict());
    }

    @Test
    void aChangedBusinessColumnIsSourceMismatch() throws Exception {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("update xcheck_contact set phone = '999' where id = 42");
        }

        BusinessRowCrossCheck.Outcome outcome = check(CrossCheckSpecRegistry.of(List.of(SPEC)));

        assertEquals(BusinessRowCrossCheck.Verdict.SOURCE_MISMATCH, outcome.verdict());
        assertNotEquals(key, outcome.recomputedKey());
    }

    @Test
    void aMissingRowIsMissingInData() throws Exception {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("delete from xcheck_contact where id = 42");
        }

        BusinessRowCrossCheck.Outcome outcome = check(CrossCheckSpecRegistry.of(List.of(SPEC)));

        assertEquals(BusinessRowCrossCheck.Verdict.MISSING_IN_DATA, outcome.verdict());
    }

    @Test
    void aToolWithoutASpecIsUnverifiable() {
        BusinessRowCrossCheck.Outcome outcome = check(CrossCheckSpecRegistry.of(List.of()));

        assertEquals(BusinessRowCrossCheck.Verdict.UNVERIFIABLE, outcome.verdict());
    }

    @Test
    void anUnreconstructibleSpecIsUnverifiableAndNeverQueriesTheTable() {
        BusinessRowCrossCheck.Spec optional = new BusinessRowCrossCheck.Spec(
                TOOL, "no_such_table", "id",
                ordered("id", "id", "phone", "phone"),
                ordered("id", "long", "phone", "string"),
                false, "phone is optional");

        BusinessRowCrossCheck.Outcome outcome = check(CrossCheckSpecRegistry.of(List.of(optional)));

        assertEquals(BusinessRowCrossCheck.Verdict.UNVERIFIABLE, outcome.verdict());
        assertEquals("phone is optional", outcome.note());
    }

    @Test
    void aMissingClaimRowIsUnverifiableAndNeverFallsBackToTheEffectKey() throws Exception {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("delete from xcheck_claim");
        }

        BusinessRowCrossCheck.Outcome outcome = check(CrossCheckSpecRegistry.of(List.of(SPEC)));

        assertEquals(BusinessRowCrossCheck.Verdict.UNVERIFIABLE, outcome.verdict());
    }

    /**
     * One execution leaves several audit rows, and the terminal one is not always among the first the
     * database hands back. A two-row read used to decide "executed" from whatever arrived first, so an
     * approved write (approval row, attempt row, terminal row) could read as mismatch while both keys
     * agreed.
     *
     * <p>一次执行留下数条审计行，而终局那行不总是数据库先交回的那几条之一。过去用「先读两行再判」，
     * 于是一笔已批准的写（批准行、尝试行、终局行）会在两个键相同时被读成不一致。
     */
    @Test
    void theTerminalRowIsFoundEvenWhenOtherRowsForTheExecutionComeFirst() throws Exception {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("delete from xcheck_audit");
            statement.execute("insert into xcheck_audit values ('" + EXECUTION + "', 'approved')");
            statement.execute("insert into xcheck_audit values ('" + EXECUTION + "', 'attempted')");
            statement.execute("insert into xcheck_audit values ('" + EXECUTION + "', 'executed')");
        }

        BusinessRowCrossCheck.Outcome outcome = check(CrossCheckSpecRegistry.of(List.of(SPEC)));

        assertEquals(BusinessRowCrossCheck.Verdict.CROSS_CHECKED, outcome.verdict(),
                "the terminal row decides `executed`, wherever it sits among the execution's rows: " + outcome);
    }

    @Test
    void theDefaultRegistryLoadsTheRegisteredToolsAndNotThePhantomOne() {
        CrossCheckSpecRegistry registry = CrossCheckSpecRegistry.loadDefault();

        assertEquals(3, registry.size());
        assertTrue(registry.find("rename_demo01_contact").isPresent());
        assertTrue(registry.find("update_crm_customer").isPresent());
        assertTrue(registry.find("escalate_customer").orElseThrow().reconstructible());
        assertTrue(registry.find("update_crm_user").isEmpty());
    }
}
