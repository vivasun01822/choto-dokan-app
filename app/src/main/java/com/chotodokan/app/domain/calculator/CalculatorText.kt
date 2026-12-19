package com.chotodokan.app.domain.calculator

import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.money.MoneyFormatter

/**
 * Display text for হিসাব (M9): Bengali digits and South Asian grouping, as for money
 * (ADR-07). The history keeps ASCII digits; only the screen shows Bengali ones.
 * "12345 × 35" → "১২,৩৪৫ × ৩৫", "-1234.5" → "-১,২৩৪.৫", "3." → "৩.".
 */
object CalculatorText {

    private val NUMBER = Regex("\\d+")

    /** Any text with ASCII numbers in it (an expression, a number, an answer). */
    fun display(ascii: String): String {
        // Group only the digits before a point; the digits after it stay as they are.
        val grouped = StringBuilder(ascii.length + 8)
        var last = 0
        for (match in NUMBER.findAll(ascii)) {
            grouped.append(ascii, last, match.range.first)
            val afterPoint = match.range.first > 0 && ascii[match.range.first - 1] == '.'
            grouped.append(if (afterPoint) match.value else MoneyFormatter.groupSouthAsian(match.value))
            last = match.range.last + 1
        }
        grouped.append(ascii, last, ascii.length)
        return BanglaDigits.toBangla(grouped.toString())
    }

    /** The calculation being typed, "১২ × ৩৫ +", or "০" when nothing is typed yet. */
    fun typing(state: CalculatorState): String =
        if (state.numbers.isEmpty() && state.operators.isEmpty()) {
            BanglaDigits.toBangla("0")
        } else {
            display(CalculatorEngine.expressionText(state.numbers, state.operators))
        }

    /** A history row or the line above an answer: "১২ × ৩৫ = ৪২০". */
    fun withResult(expression: String, result: String): String = display("$expression = $result")
}
