package com.example.engine

import com.example.data.model.SheetData
import com.example.data.model.SpreadsheetDocModel
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.Charset

object CsvEngine {

    fun parse(inputStream: InputStream, sheetName: String = "CSV Data"): SpreadsheetDocModel {
        val bytes = inputStream.readBytes()
        val rawText = decodeTextWithBom(bytes)

        val delimiter = detectDelimiter(rawText)
        val rawRows = parseRfc4180(rawText, delimiter)
        val rows = trimTrailingBlankRows(rawRows)
        val maxCols = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
        val normalizedRows = if (rows.isEmpty()) {
            listOf(listOf("Column 1", "Column 2", "Column 3"), listOf("", "", ""))
        } else {
            rows.map { row ->
                if (row.size < maxCols) row + List(maxCols - row.size) { "" } else row
            }
        }

        return SpreadsheetDocModel(
            isCsv = true,
            sheets = listOf(SheetData(name = sheetName, rows = normalizedRows)),
            activeSheetIndex = 0,
            delimiter = delimiter
        )
    }

    fun write(model: SpreadsheetDocModel, outputStream: OutputStream) {
        val delimiter = model.delimiter
        val rows = model.activeSheet.rows
        OutputStreamWriter(outputStream, Charsets.UTF_8).use { writer ->
            rows.forEachIndexed { rowIndex, row ->
                val line = row.joinToString(separator = delimiter.toString()) { field ->
                    escapeField(field, delimiter)
                }
                writer.write(line)
                if (rowIndex < rows.lastIndex) {
                    writer.write("\r\n")
                }
            }
            writer.flush()
        }
    }

    private fun decodeTextWithBom(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val charset: Charset = when {
            bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte() -> Charsets.UTF_8
            bytes.size >= 2 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xFE.toByte() -> Charsets.UTF_16LE
            bytes.size >= 2 &&
                bytes[0] == 0xFE.toByte() &&
                bytes[1] == 0xFF.toByte() -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        return String(bytes, charset).removePrefix("\uFEFF")
    }

    private fun trimTrailingBlankRows(rows: List<List<String>>): List<List<String>> {
        if (rows.isEmpty()) return emptyList()
        var end = rows.lastIndex
        while (end > 0 && rows[end].all { it.isBlank() }) {
            end--
        }
        return rows.subList(0, end + 1)
    }

    private fun escapeField(value: String, delimiter: Char): String {
        val needsQuoting = value.contains(delimiter) ||
            value.contains('"') ||
            value.contains('\n') ||
            value.contains('\r')
        if (!needsQuoting) return value
        return "\"${value.replace("\"", "\"\"")}\""
    }

    /**
     * Evaluates up to 12 non-blank lines for delimiter consistency rather than only line 1,
     * preventing commas inside a single title row from mis-detecting semicolon or tab CSVs.
     */
    internal fun detectDelimiter(text: String): Char {
        val sampleLines = text.lineSequence().filter { it.isNotBlank() }.take(12).toList()
        if (sampleLines.isEmpty()) return ','
        val candidates = listOf(',', ';', '\t', '|')

        var bestDelim = ','
        var bestScore = -1.0

        for (delim in candidates) {
            val counts = sampleLines.map { line -> countUnquotedDelimiter(line, delim) }
            val positive = counts.filter { it > 0 }
            if (positive.isEmpty()) continue
            val mode = positive.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: 0
            val consistentLines = counts.count { it == mode }
            val consistencyRatio = consistentLines.toDouble() / sampleLines.size.toDouble()
            // Reward consistent multi-column delimiters strongly
            val score = mode * 2.0 + consistencyRatio * 10.0
            if (score > bestScore) {
                bestScore = score
                bestDelim = delim
            }
        }
        return bestDelim
    }

    private fun countUnquotedDelimiter(line: String, delim: Char): Int {
        var inQuotes = false
        var count = 0
        for (ch in line) {
            if (ch == '"') inQuotes = !inQuotes
            else if (!inQuotes && ch == delim) count++
        }
        return count
    }

    private fun parseRfc4180(text: String, delimiter: Char): List<List<String>> {
        if (text.isEmpty()) return emptyList()
        val result = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val n = text.length

        while (i < n) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < n && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> {
                        if (field.isEmpty()) {
                            inQuotes = true
                        } else {
                            field.append(ch)
                        }
                    }
                    delimiter -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        result.add(currentRow.toList())
                        currentRow.clear()
                        if (i + 1 < n && text[i + 1] == '\n') i++
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        result.add(currentRow.toList())
                        currentRow.clear()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            result.add(currentRow.toList())
        }
        return result
    }
}
