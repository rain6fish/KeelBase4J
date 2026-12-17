// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.effect;

import cn.com.keelbase.protocol.Json;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The tool recipes the read-only cross-check may use, loaded from
 * {@code cross-check-specs.json}. A tool absent from the registry is reported as
 * {@code unverifiable(single-source)} — never as cross-checked.
 *
 * <p>A recipe is marked {@code reconstructible: false} when at least one argument is optional and the
 * business row cannot tell "omitted" from "explicitly set to a value that already matched". For those
 * tools the checker still reports the single-source verdict instead of inventing a key.
 *
 * <p>只读交叉校验可用的工具配方，来自 {@code cross-check-specs.json}。未登记的工具一律报
 * {@code unverifiable(single-source)}，绝不算作已交叉。至少一个参数可选、且业务行分不清「省略」与
 * 「显式设成恰好相同的值」时，配方标 {@code reconstructible: false}；这类工具仍报单源结论，不编造键。
 *
 * <p>{@code update_crm_user} is deliberately not registered: no such tool exists in the 4J, Vue-Pro
 * or private repositories as of 2026-12-17. Registering a name that no tool answers to would turn a
 * silent typo into a false "unverifiable" reading.
 *
 * <p>`update_crm_user` 有意未登记：截至 2026-12-17，4J、Vue-Pro 与私库都没有这个工具。给一个没有
 * 实现的名字登记配方，会让一次拼写错误变成一条假的「不可验证」读数。
 */
public final class CrossCheckSpecRegistry {

    private static final String RESOURCE = "/cross-check-specs.json";

    private final Map<String, BusinessRowCrossCheck.Spec> byTool;

    private CrossCheckSpecRegistry(Map<String, BusinessRowCrossCheck.Spec> byTool) {
        this.byTool = Map.copyOf(byTool);
    }

    public static CrossCheckSpecRegistry of(List<BusinessRowCrossCheck.Spec> specs) {
        Map<String, BusinessRowCrossCheck.Spec> map = new LinkedHashMap<>();
        for (BusinessRowCrossCheck.Spec spec : specs) {
            map.put(spec.tool(), spec);
        }
        return new CrossCheckSpecRegistry(map);
    }

    public Optional<BusinessRowCrossCheck.Spec> find(String tool) {
        return tool == null ? Optional.empty() : Optional.ofNullable(byTool.get(tool));
    }

    public int size() {
        return byTool.size();
    }

    @SuppressWarnings("unchecked")
    public static CrossCheckSpecRegistry loadDefault() {
        try (InputStream in = CrossCheckSpecRegistry.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("cross-check spec registry not found: " + RESOURCE);
            }
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            Map<String, Object> root = (Map<String, Object>) Json.parse(text);
            List<BusinessRowCrossCheck.Spec> specs = new ArrayList<>();
            for (Object entry : (List<Object>) root.get("specs")) {
                Map<String, Object> spec = (Map<String, Object>) entry;
                specs.add(new BusinessRowCrossCheck.Spec(
                        (String) spec.get("tool"),
                        (String) spec.get("table"),
                        (String) spec.get("resultIdColumn"),
                        stringMap((Map<String, Object>) spec.get("argColumns")),
                        stringMap((Map<String, Object>) spec.get("valueTypes")),
                        !Boolean.FALSE.equals(spec.get("reconstructible")),
                        (String) spec.get("reason")));
            }
            return of(specs);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read cross-check spec registry", e);
        }
    }

    private static Map<String, String> stringMap(Map<String, Object> source) {
        Map<String, String> map = new LinkedHashMap<>();
        if (source != null) {
            source.forEach((key, value) -> map.put(key, String.valueOf(value)));
        }
        return map;
    }
}
