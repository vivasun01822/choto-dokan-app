package com.chotodokan.app.domain.calculator

import org.junit.Assert.assertEquals
import org.junit.Test

/** Bengali digits and grouping on the হিসাব screen and its history (M9). */
class CalculatorTextTest {

    @Test
    fun display_groupsWholeNumbers_andConvertsDigits() {
        assertEquals("০", CalculatorText.display("0"))
        assertEquals("৪২০", CalculatorText.display("420"))
        assertEquals("১,২৫০", CalculatorText.display("1250"))
        assertEquals("১,২৩,৪৫,৬৭৮", CalculatorText.display("12345678"))
        assertEquals("-১,২৩৪.৫", CalculatorText.display("-1234.5"))
        assertEquals("১২,৩৪,৫৬৭.২৫", CalculatorText.display("1234567.25"))
        assertEquals("৩.", CalculatorText.display("3."))
        assertEquals("০.০৫", CalculatorText.display("0.05"))
        assertEquals("৯৯,৯৯,৯৯,৯৯,৯৯,৯৯,৯০০", CalculatorText.display("999999999999900"))
    }

    @Test
    fun display_ofAnExpression() {
        assertEquals("১২,৩৪৫ × ৩৫", CalculatorText.display("12345 × 35"))
        assertEquals("১,২৩৪.৫ ÷ ১,০০০ − -৩", CalculatorText.display("1234.5 ÷ 1000 − -3"))
    }

    @Test
    fun withResult_isAHistoryLine() {
        assertEquals("১২ × ৩৫ = ৪২০", CalculatorText.withResult("12 × 35", "420"))
        assertEquals("১০ ÷ ৩ = ৩.৩৩", CalculatorText.withResult("10 ÷ 3", "3.33"))
        assertEquals("৫০০ × ১২ = ৬,০০০", CalculatorText.withResult("500 × 12", "6000"))
    }

    @Test
    fun typing_showsZeroWhenEmpty() {
        assertEquals("০", CalculatorText.typing(CalculatorState()))
        assertEquals(
            "১২ × ৩৫ +",
            CalculatorText.typing(CalculatorState(listOf("12", "35"), listOf(CalcOperator.TIMES, CalcOperator.PLUS))),
        )
    }
}
