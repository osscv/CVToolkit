package cv.toolkit.screens

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** [unfinished] means the expression only needs more input, so there is nothing to complain about yet. */
internal class CalcException(message: String, val unfinished: Boolean = false) : Exception(message)

private val functionNames = listOf("sin", "cos", "tan", "ln", "log", "√")

// ─── Evaluating ─────────────────────────────────────────────────────────────

/**
 * Works out [expression] with the usual precedence: `!` and `%` first, then `^` from right to left,
 * then the sign, then × and ÷, then + and -. Missing closing brackets are added at the end, and
 * neighbours without a sign between them are multiplied: 2π, 3(4+5).
 * After + and - a percentage is taken from the left side, so 200+10% is 220.
 */
internal fun evaluate(expression: String, degrees: Boolean): Double {
    val parser = CalcParser(expression, degrees)
    val value = parser.sum()
    parser.expectEnd()
    return checked(value)
}

private fun checked(value: Double): Double = when {
    value.isNaN() -> throw CalcException("This has no real result")
    value.isInfinite() -> throw CalcException("The result is too large")
    else -> value
}

private class CalcParser(private val text: String, private val degrees: Boolean) {
    private var at = 0

    private fun peek(): Char? = text.getOrNull(at)

    private fun take(vararg symbols: Char): Boolean {
        val next = peek()
        if (next == null || next !in symbols) return false
        at++
        return true
    }

    fun expectEnd() {
        if (at < text.length) throw CalcException(if (peek() == ')') "There is a ) without a (" else "Check the expression")
    }

    fun sum(): Double {
        var left = product().value
        while (true) {
            val sign = if (take('+')) 1 else if (take('-', '−')) -1 else return left
            val right = product()
            left += sign * if (right.percent) left * right.value else right.value
        }
    }

    private class Part(val value: Double, val percent: Boolean)

    private fun product(): Part {
        val first = signed()
        var value = first.value
        var alone = true
        while (true) {
            when {
                take('×', '*') -> value *= signed().value
                take('÷', '/') -> {
                    val divisor = signed().value
                    if (divisor == 0.0) throw CalcException("Can't divide by zero")
                    value /= divisor
                }
                startsValue() -> value *= power().value
                else -> return Part(value, alone && first.percent)
            }
            alone = false
        }
    }

    private fun startsValue(): Boolean {
        val next = peek() ?: return false
        return next in '0'..'9' || next == '.' || next == '(' || next == 'π' || next == 'e' || functionNames.any { text.startsWith(it, at) }
    }

    private fun signed(): Part {
        if (take('-', '−')) return signed().let { Part(-it.value, it.percent) }
        if (take('+')) return signed()
        return power()
    }

    private fun power(): Part {
        val base = postfix()
        if (!take('^')) return base
        val exponent = signed().value
        if (base.value == 0.0 && exponent < 0) throw CalcException("Can't divide by zero")
        return Part(checked(base.value.pow(exponent)), false)
    }

    private fun postfix(): Part {
        var value = primary()
        var percent = false
        while (true) {
            if (take('!')) {
                value = factorial(value)
                percent = false
            } else if (take('%')) {
                value /= 100
                percent = true
            } else {
                return Part(value, percent)
            }
        }
    }

    private fun primary(): Double {
        val next = peek() ?: throw CalcException("The expression isn't finished", unfinished = true)
        if (next in '0'..'9' || next == '.') return number()
        if (take('π')) return Math.PI
        if (take('e')) return Math.E
        if (take('(')) return inBrackets()
        val name = functionNames.firstOrNull { text.startsWith(it, at) } ?: throw CalcException("Check the expression")
        at += name.length
        if (!take('(')) throw CalcException("Check the expression")
        return apply(name, inBrackets())
    }

    private fun inBrackets(): Double {
        val value = sum()
        if (peek() != null && !take(')')) throw CalcException("Check the expression")
        return value
    }

    private fun number(): Double {
        val start = at
        while (peek().let { it != null && (it in '0'..'9' || it == '.') }) at++
        // A capital E is an exponent from an earlier result; the small one is Euler's number.
        val exponent = Regex("E[+-]?[0-9]+").matchAt(text, at)
        if (exponent != null) at += exponent.value.length
        val value = text.substring(start, at).toDoubleOrNull() ?: throw CalcException("Check the decimal point")
        return checked(value)
    }

    private fun apply(name: String, value: Double): Double = when (name) {
        "sin" -> if (degrees) sinDegrees(value) else clean(sin(value))
        "cos" -> if (degrees) sinDegrees(value + 90) else clean(cos(value))
        "tan" -> tangent(value)
        "√" -> if (value < 0) throw CalcException("A negative number has no real square root") else sqrt(value)
        else -> {
            if (value <= 0) throw CalcException("Logarithms need a number above 0")
            if (name == "ln") ln(value) else log10(value)
        }
    }

    private fun tangent(value: Double): Double {
        val undefined = if (degrees) sinDegrees(value + 90) == 0.0 else clean(cos(value)) == 0.0
        if (undefined) throw CalcException("The tangent isn't defined here")
        return if (degrees) sinDegrees(value) / sinDegrees(value + 90) else clean(tan(value))
    }
}

/** π can't be written exactly, so sin(π) comes out as 0.00000000000000012 without this. */
private fun clean(value: Double): Double = if (abs(value) < 1e-15) 0.0 else value

/** Exact at the angles people know by heart. */
private fun sinDegrees(angle: Double): Double {
    val turn = ((angle % 360) + 360) % 360
    return when (turn) {
        0.0, 180.0 -> 0.0
        30.0, 150.0 -> 0.5
        90.0 -> 1.0
        210.0, 330.0 -> -0.5
        270.0 -> -1.0
        else -> sin(Math.toRadians(turn))
    }
}

private fun factorial(value: Double): Double {
    if (value < 0 || value != round(value)) throw CalcException("Factorials need a whole number from 0 up")
    if (value > 170) throw CalcException("The result is too large")
    var result = 1.0
    for (factor in 2..value.toInt()) result *= factor
    return result
}

// ─── Editing ────────────────────────────────────────────────────────────────

private const val OPERATORS = "+-×÷^"

/** Adds a key to the expression and keeps it sensible: one point per number, no two operators in a row. */
internal fun appendKey(expression: String, key: String): String {
    val last = expression.lastOrNull()
    return when {
        key == "." -> {
            val number = expression.takeLastWhile { it in '0'..'9' || it == '.' }
            when {
                '.' in number -> expression
                number.isEmpty() -> "${expression}0."
                else -> "$expression."
            }
        }
        key.length == 1 && key[0] in OPERATORS -> when {
            // A minus may also start a number.
            key == "-" -> if (last == '-' || last == '+') expression.dropLast(1) + key else expression + key
            last == null || last == '(' -> expression
            last in OPERATORS -> {
                val kept = expression.trimEnd { it in OPERATORS }
                if (kept.isEmpty() || kept.endsWith('(')) expression else kept + key
            }
            else -> expression + key
        }
        key == ")" && expression.count { it == ')' } >= expression.count { it == '(' } -> expression
        key == "!" || key == "%" || key == ")" -> if (last == null || last == '(' || last in OPERATORS) expression else expression + key
        else -> expression + key
    }
}

/** Removes the last key, which is a whole "sin(" when that was one key. */
internal fun dropLastKey(expression: String): String {
    val function = functionNames.firstOrNull { expression.endsWith("$it(") } ?: return expression.dropLast(1)
    return expression.dropLast(function.length + 1)
}

private val lastNumber = Regex("[0-9.]+(E[+-]?[0-9]+)?$")
private val lastNegative = Regex("\\(-([0-9.]+(E[+-]?[0-9]+)?)\\)$")

/** Removes the last number, or the last key when there is no number at the end. */
internal fun dropLastEntry(expression: String): String {
    val entry = lastNegative.find(expression) ?: lastNumber.find(expression) ?: return dropLastKey(expression)
    return expression.removeRange(entry.range)
}

/** Turns the last number into its negative and back. */
internal fun toggleSign(expression: String): String {
    if (expression.isEmpty()) return "-"
    if (expression == "-") return ""
    lastNegative.find(expression)?.let { return expression.removeRange(it.range) + it.groupValues[1] }
    val number = lastNumber.find(expression) ?: return expression
    val before = expression.substring(0, number.range.first)
    return when (before) {
        "" -> "-${number.value}"
        "-" -> number.value
        else -> "$before(-${number.value})"
    }
}

/** A value as it can be typed back into an expression, without the noise of the last binary digits. */
internal fun asInput(value: Double): String {
    if (value == 0.0) return "0"
    val rounded = BigDecimal(abs(value)).round(MathContext(15)).stripTrailingZeros()
    val text = if (abs(value) in 1e-6..1e15) rounded.toPlainString() else rounded.toString()
    return if (value < 0) "(-$text)" else text
}
