// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.effect;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Read-only SQL adapter for {@link BusinessRowCrossCheck}: given an {@code execution_id}, it reads
 * the side-effect row, the audit outcome, the pre-write claim and the business row, then hands them to
 * the pure evaluator. It issues SELECT statements only — no insert, update or delete — and never
 * touches the runtime write path or the contract.
 *
 * <p>The business table and its columns come from the spec registry, so they are validated as plain
 * SQL identifiers before being interpolated; the values themselves always travel as parameters.
 *
 * <p>{@link BusinessRowCrossCheck} 的只读 SQL 适配层：给定 {@code execution_id}，读出副作用行、审计
 * 结论、写前 claim 与业务行，再交给纯判定器。只发 SELECT，不 insert/update/delete，不碰运行时写路径
 * 与契约。业务表与列来自 spec 登记，拼进 SQL 前按普通标识符校验；值一律走参数。
 */
@Component
public class BusinessRowCrossCheckReader {

    /** Physical table names, injectable so a test can point at its own fixture schema. */
    public record Tables(String audit, String effects, String claims) {

        public static final Tables DEFAULT = new Tables("ai_audit_logs", "side_effects", "write_claims");

        public Tables {
            identifier(audit);
            identifier(effects);
            identifier(claims);
        }

        private static void identifier(String value) {
            if (value == null || !value.matches("[A-Za-z_][A-Za-z0-9_]*")) {
                throw new IllegalArgumentException("table name must be a plain SQL identifier: " + value);
            }
        }
    }

    private final DataSource dataSource;
    private final CrossCheckSpecRegistry registry;
    private final Tables tables;

    /**
     * The bean constructor. Spring cannot choose between two constructors on its own, so the
     * DataSource one is marked explicitly; the three-argument one stays for direct construction.
     *
     * <p>bean 构造器。Spring 无法在两个构造器之间自行选择，故显式标注 DataSource 这一个；三参构造器
     * 留给直接构造。
     */
    @Autowired
    public BusinessRowCrossCheckReader(DataSource dataSource) {
        this(dataSource, CrossCheckSpecRegistry.loadDefault(), Tables.DEFAULT);
    }

    public BusinessRowCrossCheckReader(DataSource dataSource, CrossCheckSpecRegistry registry, Tables tables) {
        this.dataSource = dataSource;
        this.registry = registry;
        this.tables = tables;
    }

    public BusinessRowCrossCheck.Outcome check(String executionId) {
        if (executionId == null || executionId.isBlank()) {
            return new BusinessRowCrossCheck.Outcome(BusinessRowCrossCheck.Verdict.UNKNOWN,
                    null, null, List.of(), "execution id is blank");
        }
        try (Connection connection = dataSource.getConnection()) {
            List<Map<String, Object>> effects = query(connection,
                    "select tool_name, user_id, result_id, idempotency_key from " + tables.effects()
                            + " where execution_id = ?", executionId);
            if (effects.isEmpty()) {
                return new BusinessRowCrossCheck.Outcome(BusinessRowCrossCheck.Verdict.UNKNOWN,
                        null, null, List.of(), "no side-effect row carries this execution id");
            }
            if (effects.size() > 1) {
                return new BusinessRowCrossCheck.Outcome(BusinessRowCrossCheck.Verdict.AMBIGUOUS,
                        null, null, List.of(), "more than one side-effect row carries this execution id");
            }
            Map<String, Object> effect = effects.get(0);
            String tool = text(effect.get("tool_name"));
            String userId = text(effect.get("user_id"));
            String resultId = text(effect.get("result_id"));
            String effectKey = text(effect.get("idempotency_key"));

            // The predicate belongs in the SQL: one execution leaves several audit rows (an R4 leaves
            // approval, attempt and terminal), and the two-row read cap would hide the terminal one —
            // a false "not executed" while both keys agree.
            // 谓词属于 SQL：一次执行留下数行审计（R4 有批准、尝试、终局），两行读上限会把终局行藏掉 ——
            // 那会是一个假的「未执行」，在两个键其实相同时被读成不一致。
            boolean executed = !query(connection,
                    "select outcome from " + tables.audit()
                            + " where execution_id = ? and outcome = 'executed'", executionId).isEmpty();
            String claimKey = claimKey(connection, effectKey);

            Optional<BusinessRowCrossCheck.Spec> spec = registry.find(tool);
            Map<String, Object> businessRow = null;
            int matchingRows = 0;
            if (spec.isPresent() && spec.get().reconstructible() && resultId != null) {
                List<Map<String, Object>> rows = query(connection,
                        "select * from " + spec.get().table() + " where " + spec.get().resultIdColumn()
                                + " = ?", resultId);
                matchingRows = rows.size();
                businessRow = rows.isEmpty() ? null : rows.get(0);
            }

            BusinessRowCrossCheck.RecordSide record = new BusinessRowCrossCheck.RecordSide(
                    tool, userId, executed, true, resultId, claimKey);
            return BusinessRowCrossCheck.evaluate(spec.orElse(null), record, businessRow, matchingRows);
        } catch (SQLException e) {
            return new BusinessRowCrossCheck.Outcome(BusinessRowCrossCheck.Verdict.UNKNOWN,
                    null, null, List.of(), "read failed: " + e.getMessage());
        }
    }

    private String claimKey(Connection connection, String effectKey) throws SQLException {
        if (effectKey == null) {
            return null;
        }
        List<Map<String, Object>> claims = query(connection,
                "select idempotency_key from " + tables.claims() + " where idempotency_key = ?", effectKey);
        // No claim row means there is no pre-write key to compare against. Falling back to the effect's
        // own key would compare the record side with itself and report a cross-check that never happened.
        // 没有 claim 行就没有写前键可比。回落到副作用行自己的键，等于拿记录侧与它自己比，
        // 会报出一次从未发生的交叉。
        return claims.isEmpty() ? null : text(claims.get(0).get("idempotency_key"));
    }

    private static List<Map<String, Object>> query(Connection connection, String sql, String parameter)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setMaxRows(2);
            statement.setString(1, parameter);
            try (ResultSet result = statement.executeQuery()) {
                ResultSetMetaData meta = result.getMetaData();
                List<Map<String, Object>> rows = new ArrayList<>();
                while (result.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= meta.getColumnCount(); i++) {
                        row.put(meta.getColumnLabel(i).toLowerCase(), result.getObject(i));
                    }
                    rows.add(row);
                }
                return rows;
            }
        }
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
