// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * What a 403's guidance names, and what it refuses to claim.
 *
 * <p>The rule this pins: an {@code explanation} is emitted whenever there is something to name — a
 * claimed basis, or the subject and action that were refused — and {@code deniedBy} appears only when
 * a basis is genuinely claimed. A row denial has no basis in the frozen {@code permission-decision}, so
 * it must carry the subject and the action without inventing one. The bug this replaces emitted no
 * explanation at all in that case, which is how {@code subject} and {@code action} were computed and
 * then dropped.
 *
 * 一次 403 的指引点名什么、又拒绝声称什么。
 *
 * <p>这里钉住的规则是：只要有可点的东西就发 `explanation` —— 声称了的依据，或拒掉的 subject 与 action ——
 * 而 `deniedBy` 只在**确实声称了**依据时才出现。行拒绝在冻结的 `permission-decision` 里没有依据，故它必须
 * 带上 subject 与 action、而**不编造**一个依据。被替换掉的缺陷正是：那种情形下一条 `explanation` 都不发，
 * `subject` 与 `action` 算出来之后就被丢掉。
 */
class WireFailureTest {

    private static final String REFUSED = "该行不在你的数据范围内";

    @Test
    void aRuleDenialNamesItsBasisAndWhatWasRefused() {
        Map<String, Object> extra = WireFailure.ruleDeniedGuidance(REFUSED, "casl", "Customer",
                "update", "ask an administrator");

        assertEquals("FORBIDDEN_RULE", extra.get("errorCode"));
        assertEquals(REFUSED, extra.get("reason"));
        assertEquals("ask an administrator", extra.get("nextStep"));

        Map<?, ?> explanation = (Map<?, ?>) extra.get("explanation");
        assertEquals("casl", explanation.get("deniedBy"));
        assertEquals(REFUSED, explanation.get("reason"));
        assertEquals("Customer", explanation.get("subject"));
        assertEquals("update", explanation.get("action"));
    }

    @Test
    void aRowDenialNamesWhatWasRefusedAndClaimsNoBasis() {
        Map<String, Object> extra = WireFailure.ruleDeniedGuidance(REFUSED, null, "Customer",
                "update", "ask an administrator");

        assertEquals("ROW_OUT_OF_SCOPE", extra.get("errorCode"));

        Map<?, ?> explanation = (Map<?, ?>) extra.get("explanation");
        assertEquals(REFUSED, explanation.get("reason"));
        assertEquals("Customer", explanation.get("subject"));
        assertEquals("update", explanation.get("action"));
        // The whole point: the key is absent, not filled with a word the frozen set does not have.
        // 要点就在这里：那个键是**缺席**的，不是拿一个冻结集合里没有的词填上的。
        assertFalse(explanation.containsKey("deniedBy"));
    }

    @Test
    void aRefusalWithNothingToNameCarriesNoExplanationAtAll() {
        Map<String, Object> extra = WireFailure.ruleDeniedGuidance(REFUSED, null, null, null,
                "ask an administrator");

        assertEquals("ROW_OUT_OF_SCOPE", extra.get("errorCode"));
        assertEquals(REFUSED, extra.get("reason"));
        // Nothing to name is not the same as naming nothing: an empty object would read as a
        // deliberate "no basis claimed" statement rather than as an absence.
        // 「无话可点」不等于「点了一堆空」：一个空对象会被读成刻意声明「不声称依据」，而不是缺席。
        assertFalse(extra.containsKey("explanation"));
    }

    @Test
    void aBasisWithoutSubjectOrActionKeepsTheShapeItHasAlwaysHad() {
        Map<String, Object> extra = WireFailure.ruleDeniedGuidance(REFUSED, "casl", null, null, null);

        Map<?, ?> explanation = (Map<?, ?>) extra.get("explanation");
        assertEquals("casl", explanation.get("deniedBy"));
        assertEquals(REFUSED, explanation.get("reason"));
        assertFalse(explanation.containsKey("subject"));
        assertFalse(explanation.containsKey("action"));
    }

    @Test
    void aMissingNextStepFallsBackToTheGenericForbiddenGuidance() {
        Map<String, Object> extra = WireFailure.ruleDeniedGuidance(REFUSED, null, "Customer",
                "update", null);

        Object nextStep = extra.get("nextStep");
        assertTrue(nextStep instanceof String text && !text.isBlank(),
                "a 403 must not reach the caller without a next step");
        assertEquals(WireFailure.guidanceFor(org.springframework.http.HttpStatus.FORBIDDEN)
                .get("nextStep"), nextStep);
        assertNull(extra.get("retryAfter"), "a refusal is not something to retry after a delay");
    }
}
