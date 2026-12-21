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

    @Test
    void theDefaultRegistryLoadsTheTwoVerifiedToolsAndNotThePhantomOne() {
        CrossCheckSpecRegistry registry = CrossCheckSpecRegistry.loadDefault();

        assertEquals(2, registry.size());
        assertTrue(registry.find("rename_demo01_contact").isPresent());
        assertTrue(registry.find("update_crm_customer").isPresent());
        assertTrue(registry.find("update_crm_user").isEmpty());
    }
}
