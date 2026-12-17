// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.com.keelbase.protocol.CanonicalJson;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The cross-check's four verdicts, plus the two boundary verdicts, each pinned by a state that
 * would otherwise be read as agreement. The negative cases are the point: a checker that only
 * passes on a matching row has not shown it can tell a mismatch from a match.
 *
 * <p>交叉校验的四态与两个边界态，各由一个「否则会被读成一致」的状态钉住。反向用例才是重点：只在
 * 匹配行上通过的校验器，证明不了它分得清「不一致」与「一致」。
 */
class BusinessRowCrossCheckTest {

    private static final String USER = "alice";
    private static final String TOOL = "update_demo_contact";

    private static final BusinessRowCrossCheck.Spec SPEC = new BusinessRowCrossCheck.Spec(
            TOOL, "demo_contact", "id",
            ordered("name", "name", "phone", "phone"),
            ordered("name", "string", "phone", "string"));

    private static Map<String, String> ordered(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static Map<String, Object> row(String name, String phone) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", 42);
        map.put("name", name);
        map.put("phone", phone);
        return map;
    }

    private static String keyFor(String name, String phone) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("name", name);
        args.put("phone", phone);
        return SideEffectService.idempotencyKey(USER, TOOL, CanonicalJson.json(args));
    }

    private static BusinessRowCrossCheck.RecordSide recorded(String claimKey) {
        return new BusinessRowCrossCheck.RecordSide(TOOL, USER, true, true, "42", claimKey);
    }

    @Test
    void aRowThatRebuildsToTheClaimKeyIsCrossChecked() {
        String key = keyFor("Alice", "123");
        BusinessRowCrossCheck.Outcome outcome =
                BusinessRowCrossCheck.evaluate(SPEC, recorded(key), row("Alice", "123"), 1);

        assertEquals(BusinessRowCrossCheck.Verdict.CROSS_CHECKED, outcome.verdict());
        assertEquals(key, outcome.recomputedKey());
        assertTrue(outcome.participatingArgs().isEmpty(),
                "a match names no differing argument");
    }

    @Test
    void aChangedBusinessColumnIsSourceMismatchAndNamesTheRecipe() {
        String key = keyFor("Alice", "123");
        BusinessRowCrossCheck.Outcome outcome =
                BusinessRowCrossCheck.evaluate(SPEC, recorded(key), row("Alice", "999"), 1);

        assertEquals(BusinessRowCrossCheck.Verdict.SOURCE_MISMATCH, outcome.verdict());
        assertNotEquals(key, outcome.recomputedKey());
        assertEquals(List.of("name", "phone"), outcome.participatingArgs());
    }

    @Test
    void aRecordWithoutItsRowIsMissingInData() {
        BusinessRowCrossCheck.Outcome outcome =
                BusinessRowCrossCheck.evaluate(SPEC, recorded(keyFor("Alice", "123")), null, 0);

        assertEquals(BusinessRowCrossCheck.Verdict.MISSING_IN_DATA, outcome.verdict());
    }

    @Test
    void aToolWithoutASpecIsUnverifiableRatherThanCrossChecked() {
        BusinessRowCrossCheck.Outcome outcome =
                BusinessRowCrossCheck.evaluate(null, recorded(keyFor("Alice", "123")), row("Alice", "123"), 1);

        assertEquals(BusinessRowCrossCheck.Verdict.UNVERIFIABLE, outcome.verdict());
        assertNull(outcome.recomputedKey());
    }

    @Test
    void twoMatchingRowsAreAmbiguousAndNeverCrossChecked() {
        BusinessRowCrossCheck.Outcome outcome =
                BusinessRowCrossCheck.evaluate(SPEC, recorded(keyFor("Alice", "123")), row("Alice", "123"), 2);

        assertEquals(BusinessRowCrossCheck.Verdict.AMBIGUOUS, outcome.verdict());
    }

    @Test
    void aRowWithNoRecordIsLandedUnrecorded() {
        BusinessRowCrossCheck.RecordSide unrecorded = new BusinessRowCrossCheck.RecordSide(
                TOOL, USER, false, false, null, keyFor("Alice", "123"));
        BusinessRowCrossCheck.Outcome outcome =
                BusinessRowCrossCheck.evaluate(SPEC, unrecorded, row("Alice", "123"), 1);

        assertEquals(BusinessRowCrossCheck.Verdict.LANDED_UNRECORDED, outcome.verdict());
    }

    @Test
    void absenceOnBothSidesStaysUnknown() {
        BusinessRowCrossCheck.RecordSide unrecorded = new BusinessRowCrossCheck.RecordSide(
                TOOL, USER, false, false, null, keyFor("Alice", "123"));
        BusinessRowCrossCheck.Outcome outcome =
                BusinessRowCrossCheck.evaluate(SPEC, unrecorded, null, 0);

        assertEquals(BusinessRowCrossCheck.Verdict.UNKNOWN, outcome.verdict());
    }

    @Test
    void aMissingMappedColumnIsUnverifiableNotAnInventedKey() {
        Map<String, Object> partial = new LinkedHashMap<>();
        partial.put("id", 42);
        partial.put("name", "Alice");

        BusinessRowCrossCheck.Outcome outcome =
                BusinessRowCrossCheck.evaluate(SPEC, recorded(keyFor("Alice", "123")), partial, 1);

        assertEquals(BusinessRowCrossCheck.Verdict.UNVERIFIABLE, outcome.verdict());
        assertNull(outcome.recomputedKey());
    }
}
