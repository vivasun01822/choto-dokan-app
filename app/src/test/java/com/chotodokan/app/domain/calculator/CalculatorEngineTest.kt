package com.chotodokan.app.domain.calculator

import com.chotodokan.app.domain.calculator.CalcOperator.DIVIDE
import com.chotodokan.app.domain.calculator.CalcOperator.MINUS
import com.chotodokan.app.domain.calculator.CalcOperator.PLUS
import com.chotodokan.app.domain.calculator.CalcOperator.TIMES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** হিসাব (M9): the calculator's keys, order of operations, decimals and errors. */
class CalculatorEngineTest {

    /**
     * Presses one key per character: digits, `.`, `+ − × ÷` (also `- * /`), `=`, `C` (মুছুন),
     * `<` (⌫) and `Z` for the "০০" key.
     */
    private fun keys(text: String): List<CalcKey> = text.filterNot { it == ' ' }.map { ch ->
        when (ch) {
            in '0'..'9' -> CalcKey.Digit(ch - '0')
            '.' -> CalcKey.Point
            '+' -> CalcKey.Operator(PLUS)
            '−', '-' -> CalcKey.Operator(MINUS)
            '×', '*' -> CalcKey.Operator(TIMES)
            '÷', '/' -> CalcKey.Operator(DIVIDE)
            '=' -> CalcKey.Equals
            'C' -> CalcKey.Clear
            '<' -> CalcKey.Backspace
            'Z' -> CalcKey.DoubleZero
            else -> error("No key for $ch")
        }
    }

    private fun press(text: String, start: CalculatorState = CalculatorState()) =
        CalculatorEngine.pressAll(keys(text), start)

    /** The answer after pressing [text] (which ends with "="). */
    private fun answer(text: String): CalcAnswer = requireNotNull(press(text).answer) { "No answer for $text" }

    private fun result(text: String): String = (answer(text) as CalcAnswer.Value).result

    private fun typing(text: String) = CalculatorText.typing(press(text))

    // --- Order of operations ---

    @Test
    fun table_ofResults() {
        val cases = listOf(
            "12 × 35 =" to "420",
            "2 + 3 × 4 =" to "14",
            "2 × 3 + 4 =" to "10",
            "10 − 4 − 3 =" to "3",
            "100 ÷ 4 ÷ 5 =" to "5",
            "12 ÷ 4 × 3 =" to "9",
            "2 + 3 × 4 − 6 ÷ 2 =" to "11",
            "1 + 2 + 3 + 4 =" to "10",
            "5 − 8 =" to "-3",
            "0 × 999 =" to "0",
            "7 ÷ 2 =" to "3.5",
            "10 ÷ 3 =" to "3.33",
            "20 ÷ 3 =" to "6.67",
            "2 ÷ 3 =" to "0.67",
            "10 ÷ 3 × 3 =" to "10",
            "1 ÷ 8 =" to "0.13",
            "0.1 + 0.2 =" to "0.3",
            "2.5 × 60 =" to "150",
            "1.25 × 4 =" to "5",
            "120.50 × 2 =" to "241",
            "99.99 + 0.01 =" to "100",
            "0.5 − 0.75 =" to "-0.25",
            "1000 × 1000 =" to "1000000",
            "999999999999 + 1 =" to "1000000000000",
            "3 − 3 =" to "0",
            "0.01 ÷ 2 =" to "0.01",
            "0.01 ÷ 3 =" to "0",
            "0 − 0.004 × 1 =" to "0",
        )
        for ((keys, expected) in cases) assertEquals(keys, expected, result(keys))
    }

    @Test
    fun negativeHalfRoundsAwayFromZero() {
        // −0.005 rounds to −0.01 (half up), never to "-0".
        assertEquals("-0.01", result("0 − 0.01 ÷ 2 ="))
    }

    @Test
    fun answer_keepsTheExpressionAsTyped() {
        assertEquals(CalcAnswer.Value("12 × 35", "420"), answer("12 × 35 ="))
        assertEquals(CalcAnswer.Value("2.5 + 3", "5.5"), answer("2.5 + 3 ="))
    }

    // --- Divide by zero and too large ---

    @Test
    fun divideByZero_isAnErrorNotAnAnswer() {
        assertEquals(CalcAnswer.Failed("5 ÷ 0", CalcError.DIVIDE_BY_ZERO), answer("5 ÷ 0 ="))
        assertEquals(CalcError.DIVIDE_BY_ZERO, (answer("1 + 6 ÷ 0.0 × 2 =") as CalcAnswer.Failed).error)
        assertEquals(CalcError.DIVIDE_BY_ZERO, (answer("0 ÷ 0 =") as CalcAnswer.Failed).error)
    }

    @Test
    fun hugeAnswers_areTooLarge() {
        assertEquals(CalcError.TOO_LARGE, (answer("999999999999 × 999999999999 =") as CalcAnswer.Failed).error)
        // 15 digits still fit.
        assertEquals("999999999999000", result("999999999999 × 1000 ="))
        assertEquals(CalcError.TOO_LARGE, (answer("999999999999 × 10000 =") as CalcAnswer.Failed).error)
        // A long chain of × stops early instead of building a giant number.
        val chain = (1..20).joinToString(" × ") { "999999999999" } + " ="
        assertEquals(CalcError.TOO_LARGE, (answer(chain) as CalcAnswer.Failed).error)
    }

    @Test
    fun afterAnError_anOperatorStartsFromZero_andADigitStartsAgain() {
        val failed = press("5 ÷ 0 =")
        assertEquals(CalculatorState(listOf("0"), listOf(PLUS)), press("+", failed))
        assertEquals(CalculatorState(listOf("7")), press("7", failed))
        assertTrue(press("<", failed).isEmpty)
    }

    // --- Typing numbers ---

    @Test
    fun leadingZeros_areDropped() {
        assertEquals("৫", typing("005"))
        assertEquals("০", typing("000"))
        assertEquals("০", typing("ZZ"))
        assertEquals("৫০,০০০", typing("5ZZ"))
        assertEquals("৫০০", typing("5Z"))
        assertEquals("০.৫", typing("0.5"))
        assertEquals("০.০৫", typing("0.05"))
    }

    @Test
    fun point_startsWithZero_andOnlyOnce() {
        assertEquals("০.", typing("."))
        assertEquals("১২ + ০.", typing("12 + ."))
        assertEquals("১.৫", typing("1..5."))
        assertEquals(CalculatorState(listOf("0.")), press(".", press("2 × 3 =")))
    }

    @Test
    fun twoDecimalsAtMost() {
        assertEquals("১.২৫", typing("1.257"))
        assertEquals("১.৫০", typing("1.5Z"))
        assertEquals("১.০০", typing("1.ZZ"))
    }

    @Test
    fun twelveDigitsAtMost() {
        assertEquals(listOf("123456789012"), press("1234567890123").numbers)
        assertEquals(listOf("123456789012"), press("123456789012Z").numbers)
        assertEquals(listOf("12345678901.5"), press("12345678901.5").numbers)
    }

    @Test
    fun twentyNumbersAtMost() {
        val twenty = (1..20).joinToString(" + ") { "1" }
        val state = press("$twenty + 5")
        assertEquals(20, state.numbers.size)
        assertEquals(19, state.operators.size)
        assertEquals("20", result("$twenty ="))
    }

    // --- Operators ---

    @Test
    fun secondOperator_replacesTheFirst() {
        assertEquals("১২ ×", typing("12 + ×"))
        assertEquals("9", result("12 + − 3 ="))
    }

    @Test
    fun operatorFirst_startsFromZero() {
        assertEquals("০ −", typing("−"))
        assertEquals("-5", result("− 5 ="))
    }

    @Test
    fun operator_afterATrailingPoint_dropsThePoint() {
        assertEquals(CalculatorState(listOf("3"), listOf(TIMES)), press("3. ×"))
        assertEquals(CalcAnswer.Value("3 × 2", "6"), answer("3. × 2 ="))
        assertEquals(CalcAnswer.Value("3 + 0", "3"), answer("3 + . ="))
    }

    // --- Equals ---

    @Test
    fun equals_withoutAWholeCalculation_doesNothing() {
        for (keys in listOf("", "5", "5 +", "5 + 3 −")) {
            val before = press(keys)
            assertSame(keys, before, CalculatorEngine.press(before, CalcKey.Equals))
        }
    }

    @Test
    fun equalsAgain_changesNothing() {
        val done = press("2 + 2 =")
        assertSame(done, CalculatorEngine.press(done, CalcKey.Equals))
    }

    @Test
    fun afterAnAnswer_operatorContinues_digitStartsNew() {
        val done = press("10 ÷ 3 =")
        assertEquals(CalculatorState(listOf("3.33"), listOf(TIMES)), press("×", done))
        // Continues from the answer as shown (3.33), not from 3.333…
        assertEquals("9.99", result("× 3 =", done))
        assertEquals(CalculatorState(listOf("7")), press("7", done))
        assertEquals("৫", typing("2 + 2 = 5"))
    }

    private fun result(text: String, start: CalculatorState): String =
        (press(text, start).answer as CalcAnswer.Value).result

    @Test
    fun negativeAnswer_canBeContinued_andEdited() {
        val done = press("5 − 8 =")
        assertEquals("-6", result("× 2 =", done))
        val typing = press("+", done)
        assertEquals("-৩ +", CalculatorText.typing(typing))
        assertEquals("-৩", CalculatorText.typing(press("<", typing)))
        assertTrue(press("<<", typing).isEmpty)
    }

    // --- Clear and backspace ---

    @Test
    fun backspace_removesOneThingAtATime() {
        assertEquals("১২ + ৩", typing("12 + 34 <"))
        assertEquals("১২ +", typing("12 + 3 <"))
        assertEquals("১২", typing("12 + <"))
        assertEquals("১", typing("12 + <<"))
        assertEquals("০", typing("12 + <<<"))
        assertEquals("০", typing("<<"))
        assertEquals("১.", typing("1.5<"))
        assertEquals("১", typing("1.5<<"))
    }

    @Test
    fun backspace_afterAnAnswer_clears() {
        assertTrue(press("2 × 3 = <").isEmpty)
    }

    @Test
    fun clear_emptiesEverything() {
        assertTrue(press("12 + 3 C").isEmpty)
        assertTrue(press("12 + 3 = C").isEmpty)
        assertEquals("৮", typing("12 + 3 C 8"))
    }

    // --- Process death ---

    @Test
    fun saveAndRestore_giveTheSameState() {
        val states = listOf(
            "", "5", "12 +", "12 + 3.", "12 + 0.5 × ", "5 − 8 = +", "5 − 8 = + 1", "2 × 3 =", "10 ÷ 0 =",
            "999999999999 × 999999999999 =", ".", "1 + 2 − 3 × 4 ÷ 5",
        ).map { press(it) }
        for (state in states) {
            assertEquals(CalculatorEngine.save(state), state, CalculatorEngine.restore(CalculatorEngine.save(state)))
        }
    }

    @Test
    fun restore_ofAnythingUnreadable_isEmpty() {
        for (bad in listOf(null, "", "X|1", "E|1 ? 2", "E|abc", "V|1 + 1", "V|1 + 1|two", "F|1 ÷ 0|NOPE", "E|1 + + 2")) {
            assertTrue(bad.toString(), CalculatorEngine.restore(bad).isEmpty)
        }
    }

    // --- Evaluate directly ---

    @Test
    fun evaluate_needsAWholeCalculation() {
        assertEquals(CalculatorEngine.Outcome.Value("7"), CalculatorEngine.evaluate(listOf("7"), emptyList()))
        try {
            CalculatorEngine.evaluate(listOf("7"), listOf(PLUS))
            throw AssertionError("expected a failure")
        } catch (expected: IllegalArgumentException) {
            // An operator without its number is never evaluated.
        }
    }
}
