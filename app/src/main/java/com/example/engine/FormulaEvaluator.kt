package com.example.engine

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.round

object FormulaEvaluator {

    private val numberFormat = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.US))
    private val cellRefRegex = Regex("""^\$?([A-Za-z]+)\$?([0-9]+)$""")
    private val inlineRefRegex = Regex("""(?<![A-Za-z0-9_])\$?[A-Za-z]+\$?[0-9]+\b""")

    fun columnIndexToName(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.append(('A'.code + (n % 26)).toChar())
            n = (n / 26) - 1
        }
        return sb.reverse().toString()
    }

    fun columnNameToIndex(name: String): Int {
        var result = 0
        for (ch in name.uppercase(Locale.US)) {
            if (ch in 'A'..'Z') {
                result = result * 26 + (ch - 'A' + 1)
            }
        }
        return (result - 1).coerceAtLeast(0)
    }

    fun parseCellReference(ref: String): Pair<Int, Int>? {
        val match = cellRefRegex.matchEntire(ref.trim()) ?: return null
        val col = columnNameToIndex(match.groupValues[1])
        val row = (match.groupValues[2].toIntOrNull() ?: return null) - 1
        return if (row >= 0 && col >= 0) row to col else null
    }

    fun cellAddress(row: Int, col: Int): String = "${columnIndexToName(col)}${row + 1}"

    fun evaluateDisplayValue(
        rawValue: String,
        rows: List<List<String>>,
        rowIndex: Int = -1,
        colIndex: Int = -1,
        cachedValues: Map<Pair<Int, Int>, String> = emptyMap(),
        visited: MutableSet<Pair<Int, Int>> = mutableSetOf()
    ): String {
        val trimmed = rawValue.trim()
        if (!trimmed.startsWith("=")) return rawValue
        val expr = trimmed.substring(1).trim()
        if (expr.isEmpty()) return ""
        val numeric = evaluateExpression(expr, rows, cachedValues, visited)
        if (numeric != null) return formatNumber(numeric)

        // Fallback to cached XLSX formula result when using advanced Excel/Sheets functions (e.g. VLOOKUP, IF, SUMIFS)
        if (rowIndex >= 0 && colIndex >= 0) {
            cachedValues[rowIndex to colIndex]?.let { cached ->
                if (cached.isNotEmpty()) return cached
            }
        }
        return "#ERR"
    }

    private fun evaluateNumericCell(
        row: Int,
        col: Int,
        rows: List<List<String>>,
        cachedValues: Map<Pair<Int, Int>, String>,
        visited: MutableSet<Pair<Int, Int>>
    ): Double? {
        val key = row to col
        if (!visited.add(key)) return null
        val raw = rows.getOrNull(row)?.getOrNull(col)?.trim().orEmpty()
        val result = if (raw.startsWith("=")) {
            evaluateExpression(raw.substring(1).trim(), rows, cachedValues, visited)
                ?: cachedValues[key]?.let { parseNumeric(it) }
        } else {
            parseNumeric(raw)
        }
        visited.remove(key)
        return result
    }

    private fun evaluateExpression(
        expr: String,
        rows: List<List<String>>,
        cachedValues: Map<Pair<Int, Int>, String>,
        visited: MutableSet<Pair<Int, Int>>
    ): Double? {
        val upper = expr.uppercase(Locale.US)
        val funcMatch = Regex("^(SUM|AVG|AVERAGE|MIN|MAX|COUNT|COUNTA|MEDIAN|PRODUCT|ABS|ROUND)\\((.*)\\)$")
            .matchEntire(upper)
        if (funcMatch != null) {
            val fn = funcMatch.groupValues[1]
            val args = funcMatch.groupValues[2].split(",")

            if (fn == "ABS" && args.size == 1) {
                val inner = evaluateExpression(args[0].trim(), rows, cachedValues, visited) ?: return null
                return abs(inner)
            }
            if (fn == "ROUND" && args.size == 2) {
                val inner = evaluateExpression(args[0].trim(), rows, cachedValues, visited) ?: return null
                val digits = evaluateExpression(args[1].trim(), rows, cachedValues, visited)?.toInt() ?: 0
                val factor = 10.0.pow(digits.coerceIn(-6, 8))
                return round(inner * factor) / factor
            }

            val values = mutableListOf<Double>()
            var nonEmptyCount = 0
            for (arg in args) {
                val token = arg.trim()
                if (token.contains(":")) {
                    val parts = token.split(":")
                    if (parts.size == 2) {
                        val start = parseCellReference(parts[0])
                        val end = parseCellReference(parts[1])
                        if (start != null && end != null) {
                            val r1 = minOf(start.first, end.first)
                            val r2 = maxOf(start.first, end.first)
                            val c1 = minOf(start.second, end.second)
                            val c2 = maxOf(start.second, end.second)
                            for (r in r1..r2) {
                                for (c in c1..c2) {
                                    if (rows.getOrNull(r)?.getOrNull(c)?.isNotBlank() == true) {
                                        nonEmptyCount++
                                    }
                                    evaluateNumericCell(r, c, rows, cachedValues, visited)?.let { values.add(it) }
                                }
                            }
                        }
                    }
                } else {
                    val ref = parseCellReference(token)
                    if (ref != null) {
                        if (rows.getOrNull(ref.first)?.getOrNull(ref.second)?.isNotBlank() == true) {
                            nonEmptyCount++
                        }
                        evaluateNumericCell(ref.first, ref.second, rows, cachedValues, visited)?.let { values.add(it) }
                    } else {
                        if (token.isNotBlank()) nonEmptyCount++
                        parseNumeric(token)?.let { values.add(it) }
                    }
                }
            }
            return when (fn) {
                "SUM" -> values.sum()
                "AVG", "AVERAGE" -> if (values.isEmpty()) 0.0 else values.average()
                "MIN" -> values.minOrNull() ?: 0.0
                "MAX" -> values.maxOrNull() ?: 0.0
                "COUNT" -> values.size.toDouble()
                "COUNTA" -> nonEmptyCount.toDouble()
                "PRODUCT" -> if (values.isEmpty()) 0.0 else values.fold(1.0) { acc, v -> acc * v }
                "MEDIAN" -> {
                    if (values.isEmpty()) 0.0 else {
                        val sorted = values.sorted()
                        val mid = sorted.size / 2
                        if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
                    }
                }
                else -> null
            }
        }

        // Cross-sheet references like Sheet2!A1 aren't evaluated inline; let cached value handle them
        if (upper.contains("!")) return null

        // Replace cell references (including $A$1 absolute anchors) with numeric values
        val substituted = inlineRefRegex.replace(upper) { match ->
            val ref = parseCellReference(match.value)
            val v = ref?.let { evaluateNumericCell(it.first, it.second, rows, cachedValues, visited) } ?: 0.0
            v.toString()
        }
        return evalSimpleArithmetic(substituted)
    }

    private fun evalSimpleArithmetic(expr: String): Double? {
        val clean = expr.replace(" ", "")
        if (clean.isEmpty()) return null
        val tokens = mutableListOf<String>()
        var i = 0
        while (i < clean.length) {
            val c = clean[i]
            if (c in "+-*/()" && !(c == '-' && (i == 0 || clean[i - 1] in "+-*/("))) {
                tokens.add(c.toString())
                i++
            } else {
                val start = i
                if (c == '-') i++
                while (i < clean.length && (clean[i].isDigit() || clean[i] == '.')) i++
                if (i == start) return null
                tokens.add(clean.substring(start, i))
            }
        }
        val parser = ArithmeticParser(tokens)
        val res = parser.parseExpr()
        return if (parser.isAtEnd) res else null
    }

    private class ArithmeticParser(private val tokens: List<String>) {
        private var pos = 0
        val isAtEnd: Boolean get() = pos == tokens.size

        fun parseExpr(): Double? {
            var left = parseTerm() ?: return null
            while (pos < tokens.size && (tokens[pos] == "+" || tokens[pos] == "-")) {
                val op = tokens[pos++]
                val right = parseTerm() ?: return null
                left = if (op == "+") left + right else left - right
            }
            return left
        }

        private fun parseTerm(): Double? {
            var left = parseFactor() ?: return null
            while (pos < tokens.size && (tokens[pos] == "*" || tokens[pos] == "/")) {
                val op = tokens[pos++]
                val right = parseFactor() ?: return null
                left = if (op == "*") {
                    left * right
                } else {
                    if (abs(right) < 1e-12) return null
                    left / right
                }
            }
            return left
        }

        private fun parseFactor(): Double? {
            if (pos >= tokens.size) return null
            val tok = tokens[pos++]
            if (tok == "(") {
                val inner = parseExpr() ?: return null
                if (pos < tokens.size && tokens[pos] == ")") pos++
                return inner
            }
            return tok.toDoubleOrNull()
        }
    }

    private fun parseNumeric(raw: String): Double? {
        if (raw.isBlank()) return null
        val cleaned = raw
            .replace("$", "")
            .replace("₹", "")
            .replace("€", "")
            .replace("£", "")
            .replace(",", "")
            .replace("%", "")
            .trim()
        return cleaned.toDoubleOrNull()
    }

    private fun formatNumber(value: Double): String {
        return if (value % 1.0 == 0.0 && abs(value) < 1e12) {
            value.toLong().toString()
        } else {
            numberFormat.format(value)
        }
    }
}
