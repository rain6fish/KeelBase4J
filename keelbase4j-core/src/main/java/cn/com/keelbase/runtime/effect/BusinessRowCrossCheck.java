// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.effect;

import cn.com.keelbase.protocol.CanonicalJson;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A read-only second source for "this write really happened": rebuild the call's arguments from the
 * business row, recompute the idempotency key, and compare it with the key the pre-write claim
 * carried. It reads neither {@code audit_logs} conclusions nor {@code side_effects} to derive the
 * data side, so the two sources are different tables and different derivations.
 *
 * <p>The evaluator is pure: the caller supplies the record side, the business row and the number of
 * matching rows. A database adapter can be added later without changing these verdicts. Every
 * verdict names its source so a caller cannot read "multi-source" as "cross-checked".
 *
 * <p>这是「这次写真的发生了」的只读第二来源：从业务行重建参数、重算幂等键，再与写前 claim 携带的
 * 键比对。数据侧不读 {@code audit_logs} 的结论，也不读 {@code side_effects} 推导，故两源是两张表、
 * 两种推导。判定器是纯函数：记录侧、业务行、命中行数由调用方给入；数据库适配可后加，判定不变。
 * 每个结论都标明来源，调用方不能把「多源」读成「交叉」。
 */
public final class BusinessRowCrossCheck {

    /**
     * How the two sources line up. {@code UNVERIFIABLE} is an explicit refusal to call a single
     * source "cross-checked" — the AW-13 criterion requires that label, not a silent pass.
     *
     * <p>两源的对齐结论。{@code UNVERIFIABLE} 是明确拒绝把单源说成「交叉」—— AW-13 的判据要求这个
     * 标注，而不是悄悄放过。
     */
    public enum Verdict {
        CROSS_CHECKED,
        SOURCE_MISMATCH,
        MISSING_IN_DATA,
        LANDED_UNRECORDED,
        AMBIGUOUS,
        UNVERIFIABLE,
        UNKNOWN
    }

    /**
     * One tool's reconstruction recipe: business table, the column carrying the result id, and the
     * mapping from argument name to column plus its JSON value type. {@code argColumnByArgName} keeps
     * insertion order so the rebuilt JSON is deterministic.
     *
     * <p>一个工具的重建配方：业务表、承载 result id 的列、参数名到列的映射，以及它的 JSON 值类型。
     * {@code argColumnByArgName} 保留插入序，于是重建出的 JSON 是确定的。
     */
    public record Spec(String tool, String table, String resultIdColumn,
                       Map<String, String> argColumnByArgName,
                       Map<String, String> valueTypeByArgName,
                       boolean reconstructible, String unreconstructibleReason) {

        public Spec(String tool, String table, String resultIdColumn,
                    Map<String, String> argColumnByArgName,
                    Map<String, String> valueTypeByArgName) {
            this(tool, table, resultIdColumn, argColumnByArgName, valueTypeByArgName, true, null);
        }

        public Spec {
            Objects.requireNonNull(tool, "tool");
            Objects.requireNonNull(table, "table");
            Objects.requireNonNull(resultIdColumn, "resultIdColumn");
            if (!identifier(tool) || !identifier(table) || !identifier(resultIdColumn)) {
                throw new IllegalArgumentException("spec table and column names must be plain SQL identifiers");
            }
            argColumnByArgName = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(argColumnByArgName));
            valueTypeByArgName = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(valueTypeByArgName));
            for (String column : argColumnByArgName.values()) {
                if (!identifier(column)) {
                    throw new IllegalArgumentException("argument column must be a plain SQL identifier: " + column);
                }
            }
        }
    }

    private static boolean identifier(String value) {
        return value != null && value.matches("[A-Za-z_][A-Za-z0-9_]*");
    }

    /**
     * What the record side says: whether an execution row exists, whether a side-effect row exists,
     * the result id it points at, and the key the claim carried. {@code executed} is the audit
     * conclusion, not the data conclusion.
     *
     * <p>记录侧的说法：执行行是否存在、副作用行是否存在、它指向的 result id、以及 claim 携带的键。
     * {@code executed} 是审计结论，不是数据结论。
     */
    public record RecordSide(String tool, String userId, boolean executed, boolean sideEffectPresent,
                             String resultId, String claimKey) {
    }

    /**
     * The verdict plus the two keys that were compared and the columns that fed the rebuild. On a
     * mismatch the column list is the whole reconstruction recipe: the claim carries a key, not its
     * arguments, so the exact differing column cannot be recovered from the key alone — naming the
     * participating columns is the honest boundary.
     *
     * <p>结论、参与比对的两个键、以及参与重建的列。不一致时列出的是整份重建配方：claim 只带键、不带
     * 参数，故单凭键无法还原出具体哪一列不同 —— 列出参与列就是诚实的边界。
     */
    public record Outcome(Verdict verdict, String recomputedKey, String claimKey,
                          List<String> participatingArgs, String note) {

        public Outcome(Verdict verdict, String recomputedKey, String claimKey,
                       List<String> participatingArgs) {
            this(verdict, recomputedKey, claimKey, participatingArgs, null);
        }
    }

    private BusinessRowCrossCheck() {
    }

    public static Outcome evaluate(Spec spec, RecordSide record, Map<String, Object> row,
                                   int matchingRows) {
        Objects.requireNonNull(record, "record");
        List<String> args = spec == null ? List.of() : new ArrayList<>(spec.argColumnByArgName().keySet());

        if (spec != null && !spec.reconstructible()) {
            return new Outcome(Verdict.UNVERIFIABLE, null, record.claimKey(), List.of(),
                    spec.unreconstructibleReason());
        }
        if (spec == null || record.tool() == null || !record.tool().equals(spec.tool())
                || spec.argColumnByArgName().isEmpty() || isBlank(record.userId())
                || isBlank(record.claimKey())) {
            return new Outcome(Verdict.UNVERIFIABLE, null, record.claimKey(), List.of(),
                    "no spec, mismatched tool, missing user or missing claim key");
        }
        if (matchingRows > 1) {
            return new Outcome(Verdict.AMBIGUOUS, null, record.claimKey(), List.of());
        }

        Map<String, Object> rebuilt = row == null ? null : rebuild(spec, row);
        String recomputed = rebuilt == null ? null
                : SideEffectService.idempotencyKey(record.userId(), record.tool(),
                        CanonicalJson.json(rebuilt));

        if (!record.sideEffectPresent()) {
            boolean landed = recomputed != null && recomputed.equals(record.claimKey());
            return new Outcome(landed ? Verdict.LANDED_UNRECORDED : Verdict.UNKNOWN,
                    recomputed, record.claimKey(), landed ? args : List.of());
        }
        if (!record.executed()) {
            return new Outcome(Verdict.SOURCE_MISMATCH, recomputed, record.claimKey(), args);
        }
        if (row == null) {
            return new Outcome(Verdict.MISSING_IN_DATA, recomputed, record.claimKey(), args);
        }
        if (recomputed == null) {
            return new Outcome(Verdict.UNVERIFIABLE, null, record.claimKey(), List.of());
        }
        return new Outcome(recomputed.equals(record.claimKey()) ? Verdict.CROSS_CHECKED
                : Verdict.SOURCE_MISMATCH, recomputed, record.claimKey(),
                recomputed.equals(record.claimKey()) ? List.of() : args);
    }

    /**
     * Rebuild arguments from the row, or null when a mapped column is absent — an absent column is
     * not an absent value, and treating it as null would invent a key that never existed.
     *
     * <p>从行重建参数；映射列缺失时返回 null —— 列缺失不是值为 null，当成 null 会造出一个从未存在
     * 过的键。
     */
    private static Map<String, Object> rebuild(Spec spec, Map<String, Object> row) {
        Map<String, Object> args = new LinkedHashMap<>();
        for (Map.Entry<String, String> mapping : spec.argColumnByArgName().entrySet()) {
            if (!row.containsKey(mapping.getValue())) {
                return null;
            }
            args.put(mapping.getKey(), typed(spec.valueTypeByArgName().get(mapping.getKey()),
                    row.get(mapping.getValue())));
        }
        return args;
    }

    private static Object typed(String type, Object value) {
        if (value == null) {
            return null;
        }
        if (type == null) {
            return String.valueOf(value);
        }
        return switch (type) {
            case "int", "long" -> value instanceof Number number ? number.longValue()
                    : Long.parseLong(String.valueOf(value));
            case "bool", "boolean" -> value instanceof Boolean bool ? bool
                    : Boolean.parseBoolean(String.valueOf(value));
            case "double", "number" -> value instanceof Number number ? number.doubleValue()
                    : Double.parseDouble(String.valueOf(value));
            default -> String.valueOf(value);
        };
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
