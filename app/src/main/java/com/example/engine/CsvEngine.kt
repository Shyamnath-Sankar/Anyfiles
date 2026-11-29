package com.example.engine

import com.example.data.model.SheetData
import com.example.data.model.SpreadsheetDocModel
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter

object CsvEngine {

    fun parse(inputStream: InputStream, sheetName: String = "CSV Data"): SpreadsheetDocModel {
        val rawText = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { it.readText() }
            .removePrefix("\uFEFF")

        val delimiter = detectDelimiter(rawText)
        val rows = parseRfc4180(rawText, delimiter)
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

    private fun escapeField(value: String, delimiter: Char): String {
        val needsQuoting = value.contains(delimiter) ||
            value.contains('"') ||
            value.contains('\n') ||
            value.contains('\r')
        if (!needsQuoting) return value
        return "\"${value.replace("\"", "\"\"")}\""
    }

    private fun detectDelimiter(text: String): Char {
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return ','
        val candidates = listOf(',', ';', '\t')
        return candidates.maxByOrNull { delim ->
            var inQuotes = false
            var count = 0
            for (ch in firstLine) {
                if (ch == '"') inQuotes = !inQuotes
                else if (!inQuotes && ch == delim) count++
            }
            count
        }?.takeIf { delim -> firstLine.contains(delim) } ?: ','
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
                    '"' -> inQuotes = true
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
