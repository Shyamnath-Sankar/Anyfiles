package com.example.engine

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Formats Excel / OOXML numeric values according to built-in and custom `styles.xml` number formats,
 * accurately decoding 1900 (including the Lotus 1-2-3 leap-year serial 60 quirk) and 1904 serial dates,
 * times, percentages, currencies, and general floating-point numbers.
 */
object ExcelNumberFormatter {

    private val BUILTIN_FORMATS: Map<Int, String> = mapOf(
        0 to "General",
        1 to "0",
        2 to "0.00",
        3 to "#,##0",
        4 to "#,##0.00",
        9 to "0%",
        10 to "0.00%",
        11 to "0.00E+00",
        14 to "m/d/yyyy",
        15 to "d-mmm-yy",
        16 to "d-mmm",
        17 to "mmm-yy",
        18 to "h:mm AM/PM",
        19 to "h:mm:ss AM/PM",
        20 to "h:mm",
        21 to "h:mm:ss",
        22 to "m/d/yyyy h:mm",
        37 to "#,##0 ;(#,##0)",
        38 to "#,##0 ;[Red](#,##0)",
        39 to "#,##0.00;(#,##0.00)",
        40 to "#,##0.00;[Red](#,##0.00)",
        44 to "$#,##0.00",
        45 to "mm:ss",
        46 to "[h]:mm:ss",
        47 to "mm:ss.0"
    )

    private val MONTH_SHORT = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )
    private val MONTH_FULL = arrayOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )
    private val DAY_SHORT = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    private val DAY_FULL = arrayOf(
        "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"
    )

    private val ISO_DATE_REGEX = Regex(
        """^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2})(?::(\d{2}))?.*)?$"""
    )

    private val DATE_LIKE_REGEX = Regex(
        """^(\d{4}[-/]\d{1,2}[-/]\d{1,2}|\d{1,2}[-/.]\d{1,2}[-/.]\d{2,4}|\d{1,2}[- ][A-Za-z]{3,9}(?:[- ,]+\d{2,4})?|[A-Za-z]{3,9}\s+\d{1,2},?\s+\d{2,4})(?:\s+\d{1,2}:\d{2}(?::\d{2})?(?:\s*[AaPp][Mm])?)?$"""
    )
    private val TIME_LIKE_REGEX = Regex(
        """^\d{1,2}:\d{2}(?::\d{2}(?:\.\d+)?)?(?:\s*[AaPp][Mm])?$"""
    )

    fun formatIsoDateCell(raw: String, numFmtId: Int, customFormats: Map<Int, String>): String {
        val trimmed = raw.trim()
        val match = ISO_DATE_REGEX.matchEntire(trimmed) ?: return trimmed
        val year = match.groupValues[1].toIntOrNull() ?: return trimmed
        val month = match.groupValues[2].toIntOrNull() ?: return trimmed
        val day = match.groupValues[3].toIntOrNull() ?: return trimmed
        val hour = match.groupValues[4].toIntOrNull() ?: 0
        val minute = match.groupValues[5].toIntOrNull() ?: 0
        val second = match.groupValues[6].toIntOrNull() ?: 0
        val hasTime = match.groupValues[4].isNotEmpty() && (hour != 0 || minute != 0 || second != 0)

        val fmtCode = resolveFormatCode(numFmtId, customFormats)
        if (fmtCode != null && !fmtCode.equals("General", ignoreCase = true) && isDateOrTimeFormat(numFmtId, fmtCode)) {
            val cal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(year, (month - 1).coerceIn(0, 11), day, hour, minute, second)
            }
            return applyDateTimePattern(
                pattern = extractPrimarySection(fmtCode),
                year = year,
                month = month,
                day = day,
                dayOfWeek = cal.get(Calendar.DAY_OF_WEEK),
                hour = hour,
                minute = minute,
                second = second,
                totalElapsedHours = hour
            )
        }
        return if (hasTime) {
            String.format(Locale.US, "%04d-%02d-%02d %02d:%02d", year, month, day, hour, minute)
        } else {
            String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
        }
    }

    fun formatNumericCell(
        rawValue: String,
        numFmtId: Int,
        customFormats: Map<Int, String>,
        use1904: Boolean
    ): String {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) return ""
        val number = trimmed.toDoubleOrNull() ?: return trimmed

        val formatCode = resolveFormatCode(numFmtId, customFormats)
        if (formatCode == null || formatCode.equals("General", ignoreCase = true) || formatCode == "@") {
            return formatGeneralNumber(number, trimmed)
        }

        val section = pickSection(formatCode, number)

        if (isDateOrTimeFormat(numFmtId, section)) {
            return formatExcelSerial(number, section, use1904)
        }

        val cleanedSection = stripFormatNoise(section)
        if (cleanedSection.contains('%')) {
            return formatPercent(number, cleanedSection)
        }

        return formatNumberWithPattern(number, section, cleanedSection)
    }

    fun isDateOrTimeFormat(numFmtId: Int, formatCode: String?): Boolean {
        if (numFmtId in 14..22 || numFmtId in 27..36 || numFmtId in 45..47 || numFmtId in 50..58) {
            return true
        }
        if (formatCode.isNullOrBlank()) return false
        val stripped = stripFormatNoise(extractPrimarySection(formatCode)).lowercase(Locale.US)
        if (stripped.isEmpty() || stripped == "general" || stripped == "@") return false
        // Elapsed time brackets like [h]:mm:ss or [mm]:ss
        if (stripped.contains("[h]") || stripped.contains("[m]") || stripped.contains("[s]")) return true
        // Must NOT contain numeric placeholders (#, 0, ?) unless purely fractional seconds (.0 / .000 after s)
        val withoutFractionalSeconds = stripped.replace(Regex("""s\.0+"""), "s")
        if (withoutFractionalSeconds.contains('#') || withoutFractionalSeconds.contains('0') || withoutFractionalSeconds.contains('?')) {
            return false
        }
        val hasYearOrDay = stripped.contains('y') || stripped.contains('d')
        val hasHourOrSecond = stripped.contains('h') || stripped.contains('s') ||
            stripped.contains("am/pm") || stripped.contains("a/p")
        val hasDateMonth = Regex("""(^|[^a-z])m{1,5}([^a-z]|$)""").containsMatchIn(stripped) &&
            (stripped.contains('/') || stripped.contains('-') || stripped.contains(':'))
        return hasYearOrDay || hasHourOrSecond || hasDateMonth
    }

    fun formatExcelSerial(serial: Double, rawFormatCode: String, use1904: Boolean): String {
        if (serial.isNaN() || serial.isInfinite()) return ""
        val nonNegative = serial.coerceAtLeast(0.0)
        var wholeDays = floor(nonNegative).toInt()
        val fraction = nonNegative - wholeDays
        var totalSeconds = (fraction * 86400.0).roundToInt()
        if (totalSeconds >= 86400) {
            wholeDays += 1
            totalSeconds -= 86400
        }

        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        val totalElapsedHours = wholeDays * 24 + hours

        val year: Int
        val month: Int
        val day: Int
        val dayOfWeek: Int

        if (!use1904 && wholeDays == 60) {
            // Excel's historical 1900 leap-year compatibility serial (1900-02-29)
            year = 1900
            month = 2
            day = 29
            dayOfWeek = Calendar.WEDNESDAY
        } else {
            val cal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
                clear()
                if (use1904) {
                    set(1904, Calendar.JANUARY, 1, 0, 0, 0)
                    add(Calendar.DAY_OF_YEAR, wholeDays)
                } else if (wholeDays > 60) {
                    set(1899, Calendar.DECEMBER, 30, 0, 0, 0)
                    add(Calendar.DAY_OF_YEAR, wholeDays)
                } else {
                    set(1899, Calendar.DECEMBER, 31, 0, 0, 0)
                    add(Calendar.DAY_OF_YEAR, wholeDays)
                }
            }
            year = cal.get(Calendar.YEAR)
            month = cal.get(Calendar.MONTH) + 1
            day = cal.get(Calendar.DAY_OF_MONTH)
            dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        }

        val pattern = extractPrimarySection(rawFormatCode)
        return applyDateTimePattern(
            pattern = pattern,
            year = year,
            month = month,
            day = day,
            dayOfWeek = dayOfWeek,
            hour = hours,
            minute = minutes,
            second = seconds,
            totalElapsedHours = totalElapsedHours
        )
    }

    /**
     * Returns true for numbers, currencies, percentages, dates, and times so spreadsheet cells
     * right-align consistently like Google Sheets / Excel.
     */
    fun shouldRightAlignByContent(value: String): Boolean {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return false
        if (looksNumeric(trimmed)) return true
        if (DATE_LIKE_REGEX.matches(trimmed)) return true
        if (TIME_LIKE_REGEX.matches(trimmed)) return true
        return false
    }

    fun looksBoolean(value: String): Boolean {
        val t = value.trim()
        return t.equals("TRUE", ignoreCase = true) || t.equals("FALSE", ignoreCase = true)
    }

    fun looksNumeric(value: String): Boolean {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return false
        val isAccountingNeg = trimmed.startsWith("(") && trimmed.endsWith(")")
        val unwrapped = if (isAccountingNeg) trimmed.substring(1, trimmed.length - 1).trim() else trimmed
        val stripped = unwrapped
            .removePrefix("+")
            .removePrefix("-")
            .removePrefix("$")
            .removePrefix("€")
            .removePrefix("£")
            .removePrefix("₹")
            .removePrefix("¥")
            .removePrefix("USD")
            .removePrefix("INR")
            .removeSuffix("%")
            .trim()
            .replace(",", "")
        return stripped.isNotEmpty() && stripped.toDoubleOrNull() != null
    }

    private fun resolveFormatCode(numFmtId: Int, customFormats: Map<Int, String>): String? {
        return customFormats[numFmtId] ?: BUILTIN_FORMATS[numFmtId]
    }

    private fun extractPrimarySection(formatCode: String): String {
        val sections = splitFormatSections(formatCode)
        return sections.firstOrNull().orEmpty()
    }

    private fun pickSection(formatCode: String, number: Double): String {
        val sections = splitFormatSections(formatCode)
        return when {
            number < 0.0 && sections.size >= 2 -> sections[1]
            number == 0.0 && sections.size >= 3 -> sections[2]
            else -> sections.firstOrNull().orEmpty()
        }
    }

    private fun splitFormatSections(formatCode: String): List<String> {
        val sections = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var escape = false
        for (ch in formatCode) {
            if (escape) {
                cur.append(ch)
                escape = false
            } else if (ch == '\\') {
                cur.append(ch)
                escape = true
            } else if (ch == '"') {
                inQuotes = !inQuotes
                cur.append(ch)
            } else if (ch == ';' && !inQuotes) {
                sections.add(cur.toString())
                cur.setLength(0)
            } else {
                cur.append(ch)
            }
        }
        sections.add(cur.toString())
        return sections
    }

    private fun stripFormatNoise(section: String): String {
        val out = StringBuilder(section.length)
        var i = 0
        val n = section.length
        while (i < n) {
            val ch = section[i]
            when {
                ch == '"' -> {
                    i++
                    while (i < n && section[i] != '"') i++
                    if (i < n) i++
                }
                ch == '\\' -> {
                    i += 2
                }
                ch == '_' || ch == '*' -> {
                    i += 2
                }
                ch == '[' -> {
                    val close = section.indexOf(']', i + 1)
                    if (close > i) {
                        val content = section.substring(i + 1, close).lowercase(Locale.US)
                        if (content == "h" || content == "hh" || content == "m" || content == "mm" || content == "s" || content == "ss") {
                            out.append('[').append(content).append(']')
                        }
                        i = close + 1
                    } else {
                        i++
                    }
                }
                else -> {
                    out.append(ch)
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun applyDateTimePattern(
        pattern: String,
        year: Int,
        month: Int,
        day: Int,
        dayOfWeek: Int,
        hour: Int,
        minute: Int,
        second: Int,
        totalElapsedHours: Int
    ): String {
        // Tokenize pattern preserving literals, brackets, and Excel date/time symbols
        val lower = stripFormatNoise(pattern).lowercase(Locale.US)
        val hasAmPm = lower.contains("am/pm") || lower.contains("a/p")

        val tokens = mutableListOf<Pair<Boolean, String>>() // isToken to text
        var i = 0
        val n = pattern.length
        while (i < n) {
            val ch = pattern[i]
            when {
                ch == '"' -> {
                    i++
                    val lit = StringBuilder()
                    while (i < n && pattern[i] != '"') {
                        lit.append(pattern[i])
                        i++
                    }
                    if (i < n) i++
                    tokens.add(false to lit.toString())
                }
                ch == '\\' && i + 1 < n -> {
                    tokens.add(false to pattern[i + 1].toString())
                    i += 2
                }
                (ch == '_' || ch == '*') && i + 1 < n -> {
                    i += 2
                }
                ch == '[' -> {
                    val close = pattern.indexOf(']', i + 1)
                    if (close > i) {
                        val content = pattern.substring(i + 1, close)
                        val lc = content.lowercase(Locale.US)
                        if (lc == "h" || lc == "hh" || lc == "m" || lc == "mm" || lc == "s" || lc == "ss") {
                            tokens.add(true to "[$lc]")
                        }
                        i = close + 1
                    } else {
                        i++
                    }
                }
                pattern.regionMatches(i, "am/pm", 0, 5, ignoreCase = true) -> {
                    tokens.add(true to "am/pm")
                    i += 5
                }
                pattern.regionMatches(i, "a/p", 0, 3, ignoreCase = true) -> {
                    tokens.add(true to "a/p")
                    i += 3
                }
                ch.lowercaseChar() in charArrayOf('y', 'm', 'd', 'h', 's') -> {
                    val lc = ch.lowercaseChar()
                    val start = i
                    while (i < n && pattern[i].lowercaseChar() == lc) i++
                    tokens.add(true to pattern.substring(start, i).lowercase(Locale.US))
                }
                else -> {
                    tokens.add(false to ch.toString())
                    i++
                }
            }
        }

        // Disambiguate 'm'/'mm' as minute vs month based on neighboring h or s tokens
        val isMinuteToken = BooleanArray(tokens.size)
        for (idx in tokens.indices) {
            val (isTok, txt) = tokens[idx]
            if (!isTok || (txt != "m" && txt != "mm")) continue
            val prevTok = (idx - 1 downTo 0).firstOrNull { tokens[it].first }?.let { tokens[it].second }
            val nextTok = (idx + 1 until tokens.size).firstOrNull { tokens[it].first }?.let { tokens[it].second }
            if (prevTok?.contains('h') == true || nextTok?.contains('s') == true) {
                isMinuteToken[idx] = true
            }
        }

        val sb = StringBuilder()
        val displayHour12 = when (val h12 = hour % 12) {
            0 -> 12
            else -> h12
        }
        val amPm = if (hour < 12) "AM" else "PM"

        tokens.forEachIndexed { idx, (isTok, txt) ->
            if (!isTok) {
                sb.append(txt)
            } else {
                when {
                    txt == "yyyy" || txt == "yyy" -> sb.append(String.format(Locale.US, "%04d", year))
                    txt == "yy" || txt == "y" -> sb.append(String.format(Locale.US, "%02d", year % 100))
                    txt == "mmmm" -> sb.append(MONTH_FULL.getOrElse(month - 1) { month.toString() })
                    txt == "mmm" -> sb.append(MONTH_SHORT.getOrElse(month - 1) { month.toString() })
                    txt == "mmmmm" -> sb.append(MONTH_SHORT.getOrElse(month - 1) { "M" }.first())
                    txt == "mm" && isMinuteToken[idx] -> sb.append(String.format(Locale.US, "%02d", minute))
                    txt == "m" && isMinuteToken[idx] -> sb.append(minute)
                    txt == "mm" -> sb.append(String.format(Locale.US, "%02d", month))
                    txt == "m" -> sb.append(month)
                    txt == "dddd" -> sb.append(DAY_FULL.getOrElse(dayOfWeek - 1) { "" })
                    txt == "ddd" -> sb.append(DAY_SHORT.getOrElse(dayOfWeek - 1) { "" })
                    txt == "dd" -> sb.append(String.format(Locale.US, "%02d", day))
                    txt == "d" -> sb.append(day)
                    txt == "[h]" -> sb.append(totalElapsedHours)
                    txt == "[hh]" -> sb.append(String.format(Locale.US, "%02d", totalElapsedHours))
                    txt == "hh" -> sb.append(String.format(Locale.US, "%02d", if (hasAmPm) displayHour12 else hour))
                    txt == "h" -> sb.append(if (hasAmPm) displayHour12 else hour)
                    txt == "ss" -> sb.append(String.format(Locale.US, "%02d", second))
                    txt == "s" -> sb.append(second)
                    txt == "am/pm" -> sb.append(amPm)
                    txt == "a/p" -> sb.append(amPm.first())
                    else -> sb.append(txt)
                }
            }
        }
        return sb.toString().trim()
    }

    private fun formatPercent(value: Double, cleanedSection: String): String {
        val pct = value * 100.0
        val decimals = countDecimalPlaces(cleanedSection)
        val pattern = if (decimals > 0) "0.${"0".repeat(decimals)}" else "0"
        val df = DecimalFormat(pattern, DecimalFormatSymbols(Locale.US))
        return "${df.format(pct)}%"
    }

    private fun formatNumberWithPattern(value: Double, rawSection: String, cleanedSection: String): String {
        // Detect currency symbol (either literal or [$₹-4009] style)
        val currency = extractCurrencySymbol(rawSection)
        val hasCommas = cleanedSection.contains(',')
        val decimals = countDecimalPlaces(cleanedSection)
        val isParenNeg = value < 0.0 && rawSection.contains('(') && rawSection.contains(')')
        val absVal = abs(value)

        val pattern = buildString {
            append(if (hasCommas) "#,##0" else "0")
            if (decimals > 0) {
                append('.')
                append("0".repeat(decimals))
            }
        }
        val df = DecimalFormat(pattern, DecimalFormatSymbols(Locale.US))
        val formatted = df.format(absVal)

        return when {
            isParenNeg -> "(${currency}${formatted})"
            value < 0.0 -> "-${currency}${formatted}"
            else -> "${currency}${formatted}"
        }
    }

    private fun extractCurrencySymbol(rawSection: String): String {
        // Check [$₹-4009] or [$€-2] style currency token first
        val bracketMatch = Regex("""\[\$([^-\]]+)""").find(rawSection)
        if (bracketMatch != null && bracketMatch.groupValues[1].isNotBlank()) {
            return bracketMatch.groupValues[1]
        }
        for (sym in listOf("₹", "$", "€", "£", "¥")) {
            if (rawSection.contains(sym)) return sym
        }
        return ""
    }

    private fun countDecimalPlaces(cleanedSection: String): Int {
        val dotIdx = cleanedSection.indexOf('.')
        if (dotIdx < 0) return 0
        var count = 0
        for (i in dotIdx + 1 until cleanedSection.length) {
            val c = cleanedSection[i]
            if (c == '0' || c == '#') count++ else break
        }
        return count.coerceIn(0, 6)
    }

    private fun formatGeneralNumber(value: Double, originalRaw: String): String {
        if (value.isNaN() || value.isInfinite()) return originalRaw
        if (abs(value) < 1e15 && value == floor(value)) {
            return value.toLong().toString()
        }
        // Clean IEEE-754 noise such as 12.340000000000002 -> 12.34
        return runCatching {
            val bd = BigDecimal.valueOf(value)
                .setScale(10, RoundingMode.HALF_UP)
                .stripTrailingZeros()
            bd.toPlainString()
        }.getOrElse { originalRaw }
    }
}
