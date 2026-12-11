package dev.oneform.launcher.core.search

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

/**
 * The calculator in search (Settings > Search > Calculator): `12*7`, `(3+4)/2`, `2^10`, `15% * 80`... Plain Kotlin,
 * a small recursive-descent parser (no scripting engine). Only text that is clearly a sum is evaluated: digits and
 * at least one operator, nothing else but spaces, brackets and a decimal point, so app names never turn into sums.
 *
 * Grammar: expr = term (("+" | "-") term)*; term = power (("*" | "/" | "%") power)*; power = unary ("^" power)?;
 * unary = ("-" | "+") unary | number | "(" expr ")". `x`, `×` and `·` multiply; `÷` and `:` divide; a comma is a
 * decimal point when there is no dot.
 */
object Calculator {
    fun evaluate(input: String): Double? {
        var text = input.trim()
        if (text.isEmpty() || text.length > 120) return null
        text = text.replace('×', '*').replace('·', '*').replace('÷', '/').replace(':', '/').replace('−', '-')
            .replace(Regex("(?<=[\\d)\\s])[xX](?=[\\d(\\s])"), "*")
        if (!text.contains('.')) text = text.replace(',', '.')
        if (text.any { !(it.isDigit() || it in "+-*/%^().  ") }) return null
        if (text.none { it.isDigit() }) return null
        // At least one binary operator after a number: "12" alone is not a sum, "-5" neither.
        if (!Regex("[\\d)]\\s*[+\\-*/%^]").containsMatchIn(text)) return null
        return runCatching {
            val p = Parser(text)
            val v = p.expr()
            p.end()
            v
        }.getOrNull()?.takeIf { it.isFinite() }
    }

    /** "84", "3.5", "0.3333333333", "1.2e21". */
    fun format(v: Double): String {
        if (v == floor(v) && abs(v) < 1e15) return v.toLong().toString()
        if (abs(v) >= 1e15 || abs(v) < 1e-9) return "%.6e".format(java.util.Locale.ROOT, v).replace(Regex("\\.?0+e"), "e")
        return "%.10f".format(java.util.Locale.ROOT, v).trimEnd('0').trimEnd('.')
    }

    private class Parser(private val s: String) {
        private var i = 0

        private fun skip() { while (i < s.length && s[i] == ' ') i++ }
        private fun peek(): Char? { skip(); return s.getOrNull(i) }
        fun end() { if (peek() != null) throw IllegalArgumentException("trailing ${s.substring(i)}") }

        fun expr(): Double {
            var v = term()
            while (true) when (peek()) {
                '+' -> { i++; v += term() }
                '-' -> { i++; v -= term() }
                else -> return v
            }
        }

        private fun term(): Double {
            var v = power()
            while (true) when (peek()) {
                '*' -> { i++; v *= power() }
                '/' -> { i++; val d = power(); require(d != 0.0) { "division by zero" }; v /= d }
                '%' -> {
                    i++
                    // "15% * 80" (percent of) when nothing that can start a number follows; otherwise remainder.
                    if (peek().let { it == null || it in "+-*/)^" }) v /= 100.0
                    else { val d = power(); require(d != 0.0) { "division by zero" }; v %= d }
                }
                else -> return v
            }
        }

        private fun power(): Double {
            val base = unary()
            return if (peek() == '^') { i++; base.pow(power()) } else base
        }

        private fun unary(): Double = when (peek()) {
            '-' -> { i++; -unary() }
            '+' -> { i++; unary() }
            '(' -> {
                i++
                val v = expr()
                require(peek() == ')') { "missing )" }
                i++
                v
            }
            else -> number()
        }

        private fun number(): Double {
            skip()
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            require(i > start) { "number expected at $start" }
            return s.substring(start, i).toDouble()
        }
    }
}
