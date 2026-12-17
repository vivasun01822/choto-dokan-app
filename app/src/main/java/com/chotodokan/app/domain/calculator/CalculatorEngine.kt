package com.chotodokan.app.domain.calculator

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** The four operators, with the symbols shown on the keys and saved in the history. */
enum class CalcOperator(val symbol: Char) {
    PLUS('+'),
    MINUS('−'), // U+2212, so it is never confused with the minus sign of a negative number.
    TIMES('×'),
    DIVIDE('÷'),
    ;

    val isProduct: Boolean get() = this == TIMES || this == DIVIDE

    companion object {
        fun fromSymbol(symbol: Char): CalcOperator? = entries.firstOrNull { it.symbol == symbol }
    }
}

/** A key on the হিসাব screen (M9). */
sealed interface CalcKey {
    /** One digit, 0 to 9. */
    data class Digit(val value: Int) : CalcKey {
        init {
            require(value in 0..9) { "Not a digit: $value" }
        }
    }

    /** "০০": two zeros, common on shop calculators. */
    data object DoubleZero : CalcKey

    /** The decimal point. */
    data object Point : CalcKey

    data class Operator(val operator: CalcOperator) : CalcKey

    /** "মুছুন": clears the whole calculation. */
    data object Clear : CalcKey

    /** "⌫ কাটুন": removes the last digit, point or operator. */
    data object Backspace : CalcKey

    data object Equals : CalcKey
}

/** Why a calculation has no answer. Nothing is saved to the history for these. */
enum class CalcError {
    /** Something was divided by zero. */
    DIVIDE_BY_ZERO,

    /** The answer has more than [CalculatorEngine.MAX_INTEGER_DIGITS] + 3 digits before the point. */
    TOO_LARGE,
}

/** The answer shown after "=". [expression] uses ASCII digits, e.g. "12 × 35". */
sealed interface CalcAnswer {
    val expression: String

    /** [result] with ASCII digits, at most two decimals, e.g. "420" or "-3.33". */
    data class Value(override val expression: String, val result: String) : CalcAnswer

    data class Failed(override val expression: String, val error: CalcError) : CalcAnswer
}

/**
 * Everything on the calculator's display. While typing, [numbers] and [operators] hold the
 * calculation (ASCII digits as typed, e.g. ["12", "3.5"]); `operators.size` is either
 * `numbers.size - 1`, or equal to it when an operator waits for its number. After "=",
 * [answer] is set and both lists are empty.
 */
data class CalculatorState(
    val numbers: List<String> = emptyList(),
    val operators: List<CalcOperator> = emptyList(),
    val answer: CalcAnswer? = null,
) {
    val isEmpty: Boolean get() = numbers.isEmpty() && operators.isEmpty() && answer == null

    /** An operator was pressed last and waits for its number. */
    internal val waitsForNumber: Boolean get() = numbers.size == operators.size
}

/**
 * The calculator behind হিসাব (Milestone 9). Plain Kotlin with no Android imports (ADR-04).
 *
 * - × and ÷ are worked out before + and −; otherwise from left to right: 2 + 3 × 4 = 14,
 *   12 ÷ 4 × 3 = 9, 10 − 4 − 3 = 3.
 * - Numbers are exact decimals ([BigDecimal]), never `Double`: 0.1 + 0.2 = 0.3.
 * - The answer is rounded to two decimals (paisa), half up, and shown without trailing zeros:
 *   10 ÷ 3 = 3.33, 2.50 × 2 = 5. Inside one calculation nothing is rounded: 10 ÷ 3 × 3 = 10.
 * - An operator after "=" continues from the answer as shown; a digit starts a new calculation.
 * - Dividing by zero gives [CalcError.DIVIDE_BY_ZERO] instead of an answer.
 * - A typed number has at most [MAX_INTEGER_DIGITS] digits before the point and
 *   [MAX_DECIMALS] after it; a calculation has at most [MAX_NUMBERS] numbers. Keys beyond those
 *   limits are ignored.
 *
 * [press] never throws and never changes the state it is given.
 */
object CalculatorEngine {

    const val MAX_INTEGER_DIGITS = 12
    const val MAX_DECIMALS = 2
    const val MAX_NUMBERS = 20

    /** Answers are shown with at most this many digits before the point. */
    private val LIMIT = BigDecimal.TEN.pow(MAX_INTEGER_DIGITS + 3)

    fun press(state: CalculatorState, key: CalcKey): CalculatorState = when (key) {
        is CalcKey.Digit -> typeDigits(state, key.value.toString())
        CalcKey.DoubleZero -> typeDigits(state, "00")
        CalcKey.Point -> typePoint(state)
        is CalcKey.Operator -> typeOperator(state, key.operator)
        CalcKey.Clear -> CalculatorState()
        CalcKey.Backspace -> backspace(state)
        CalcKey.Equals -> equals(state)
    }

    /** Presses each key in turn (for tests and restoring). */
    fun pressAll(keys: Iterable<CalcKey>, start: CalculatorState = CalculatorState()): CalculatorState =
        keys.fold(start, ::press)

    private fun typeDigits(state: CalculatorState, digits: String): CalculatorState {
        if (state.answer != null || state.waitsForNumber) {
            // A new number: after "=" it starts a new calculation.
            val base = if (state.answer != null) CalculatorState() else state
            if (base.numbers.size >= MAX_NUMBERS) return state
            val first = if (digits.all { it == '0' }) "0" else digits.trimStart('0')
            return base.copy(numbers = base.numbers + first)
        }
        var number = state.numbers.last()
        for (digit in digits) number = appendDigit(number, digit) ?: break
        return if (number == state.numbers.last()) state else state.withLast(number)
    }

    /** [number] with [digit] added, or null when that would pass a limit. */
    private fun appendDigit(number: String, digit: Char): String? {
        val unsigned = number.removePrefix("-")
        val sign = number.substring(0, number.length - unsigned.length)
        val point = unsigned.indexOf('.')
        if (point >= 0) {
            return if (unsigned.length - point - 1 >= MAX_DECIMALS) null else number + digit
        }
        if (unsigned == "0") return sign + digit // no leading zeros: "0" then "5" is "5"
        if (unsigned.length >= MAX_INTEGER_DIGITS) return null
        return number + digit
    }

    private fun typePoint(state: CalculatorState): CalculatorState {
        if (state.answer != null) return CalculatorState(numbers = listOf("0."))
        if (state.waitsForNumber) {
            if (state.numbers.size >= MAX_NUMBERS) return state
            return state.copy(numbers = state.numbers + "0.")
        }
        val number = state.numbers.last()
        if ('.' in number) return state
        return state.withLast("$number.")
    }

    private fun typeOperator(state: CalculatorState, operator: CalcOperator): CalculatorState {
        when (val answer = state.answer) {
            is CalcAnswer.Value -> return CalculatorState(numbers = listOf(answer.result), operators = listOf(operator))
            is CalcAnswer.Failed -> return CalculatorState(numbers = listOf("0"), operators = listOf(operator))
            null -> Unit
        }
        if (state.numbers.isEmpty()) return CalculatorState(numbers = listOf("0"), operators = listOf(operator))
        if (state.waitsForNumber) return state.copy(operators = state.operators.dropLast(1) + operator)
        if (state.numbers.size >= MAX_NUMBERS) return state
        return state.copy(
            numbers = state.numbers.dropLast(1) + tidy(state.numbers.last()),
            operators = state.operators + operator,
        )
    }

    private fun backspace(state: CalculatorState): CalculatorState {
        if (state.answer != null) return CalculatorState()
        if (state.isEmpty) return state
        if (state.waitsForNumber) return state.copy(operators = state.operators.dropLast(1))
        val shorter = state.numbers.last().dropLast(1)
        return if (shorter.isEmpty() || shorter == "-") {
            state.copy(numbers = state.numbers.dropLast(1))
        } else {
            state.withLast(shorter)
        }
    }

    /** "=" with a whole calculation (at least one operator and its number); otherwise nothing happens. */
    private fun equals(state: CalculatorState): CalculatorState {
        if (state.answer != null || state.operators.isEmpty() || state.waitsForNumber) return state
        val numbers = state.numbers.map(::tidy)
        val expression = expressionText(numbers, state.operators)
        val answer = when (val outcome = evaluate(numbers, state.operators)) {
            is Outcome.Value -> CalcAnswer.Value(expression, outcome.text)
            is Outcome.Error -> CalcAnswer.Failed(expression, outcome.error)
        }
        return CalculatorState(answer = answer)
    }

    /** The result of [evaluate]. */
    sealed interface Outcome {
        data class Value(val text: String) : Outcome
        data class Error(val error: CalcError) : Outcome
    }

    /**
     * Works out `numbers[0] op[0] numbers[1] …` with × ÷ before + −, otherwise left to right.
     * Needs `operators.size == numbers.size - 1` and plain decimal number texts.
     */
    fun evaluate(numbers: List<String>, operators: List<CalcOperator>): Outcome {
        require(numbers.isNotEmpty() && operators.size == numbers.size - 1) { "Incomplete calculation" }
        val values = numbers.map(::BigDecimal)
        var total = BigDecimal.ZERO
        var sign = 1
        var term = values[0]
        for (i in operators.indices) {
            val next = values[i + 1]
            when (val op = operators[i]) {
                CalcOperator.TIMES -> term = term.multiply(next)
                CalcOperator.DIVIDE -> {
                    if (next.signum() == 0) return Outcome.Error(CalcError.DIVIDE_BY_ZERO)
                    term = term.divide(next, MathContext.DECIMAL128)
                }
                CalcOperator.PLUS, CalcOperator.MINUS -> {
                    total = if (sign > 0) total.add(term) else total.subtract(term)
                    sign = if (op == CalcOperator.PLUS) 1 else -1
                    term = next
                }
            }
            if (term.abs() >= OVERFLOW_GUARD) return Outcome.Error(CalcError.TOO_LARGE)
        }
        total = if (sign > 0) total.add(term) else total.subtract(term)
        val rounded = total.setScale(MAX_DECIMALS, RoundingMode.HALF_UP)
        if (rounded.abs() >= LIMIT) return Outcome.Error(CalcError.TOO_LARGE)
        return Outcome.Value(plain(rounded))
    }

    /** "-0.00" → "0", "5.50" → "5.5", "420.00" → "420". */
    private fun plain(value: BigDecimal): String {
        if (value.signum() == 0) return "0"
        return value.stripTrailingZeros().toPlainString()
    }

    /** A typed number as saved: "3." → "3", "-0." → "0". */
    private fun tidy(number: String): String {
        val trimmed = number.removeSuffix(".")
        return if (trimmed == "-0" || trimmed == "-") "0" else trimmed
    }

    /** "12 × 35 + 4", ASCII digits, the text saved in the history. */
    fun expressionText(numbers: List<String>, operators: List<CalcOperator>): String = buildString {
        numbers.forEachIndexed { i, number ->
            if (i > 0) append(' ').append(operators[i - 1].symbol).append(' ')
            append(number)
        }
        if (operators.size == numbers.size && operators.isNotEmpty()) append(' ').append(operators.last().symbol)
    }

    private fun CalculatorState.withLast(number: String) = copy(numbers = numbers.dropLast(1) + number)

    /** Stops a long chain of × before the numbers get huge; far above anything shown. */
    private val OVERFLOW_GUARD = BigDecimal.TEN.pow(200)

    // --- Keeping the display across process death (SavedStateHandle holds only simple values) ---

    /** One line of text that [restore] reads back. */
    fun save(state: CalculatorState): String = when (val answer = state.answer) {
        is CalcAnswer.Value -> "V|${answer.expression}|${answer.result}"
        is CalcAnswer.Failed -> "F|${answer.expression}|${answer.error.name}"
        null -> "E|" + expressionText(state.numbers, state.operators)
    }

    /** The state [save] wrote; an empty calculator for anything it cannot read. */
    fun restore(saved: String?): CalculatorState {
        if (saved == null) return CalculatorState()
        val parts = saved.split('|')
        return try {
            when (parts.firstOrNull()) {
                "V" -> CalculatorState(answer = CalcAnswer.Value(parts[1], parts[2].also { BigDecimal(it) }))
                "F" -> CalculatorState(answer = CalcAnswer.Failed(parts[1], CalcError.valueOf(parts[2])))
                "E" -> restoreTyping(parts[1])
                else -> CalculatorState()
            }
        } catch (bad: RuntimeException) {
            CalculatorState()
        }
    }

    private fun restoreTyping(text: String): CalculatorState {
        if (text.isBlank()) return CalculatorState()
        val numbers = ArrayList<String>()
        val operators = ArrayList<CalcOperator>()
        text.split(' ').forEachIndexed { i, token ->
            if (i % 2 == 0) {
                require(NUMBER.matches(token)) { "Not a number: $token" }
                numbers += token
            } else {
                operators += requireNotNull(CalcOperator.fromSymbol(token.single()))
            }
        }
        return CalculatorState(numbers, operators)
    }

    private val NUMBER = Regex("-?\\d+(\\.\\d*)?")
}
