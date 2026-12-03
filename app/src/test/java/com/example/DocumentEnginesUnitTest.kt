package com.example

import com.example.engine.CsvEngine
import com.example.engine.ExcelNumberFormatter
import com.example.engine.FormulaEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class DocumentEnginesUnitTest {

    @Test
    fun excelSerialDatesDecodeAccurately() {
        // 45627 in 1900 date system = 2024-12-01
        assertEquals("12/1/2024", ExcelNumberFormatter.formatNumericCell("45627", 14, emptyMap(), false))
        assertEquals(
            "01/12/2024",
            ExcelNumberFormatter.formatNumericCell("45627", 164, mapOf(164 to "dd/mm/yyyy"), false)
        )
        assertEquals(
            "2024-12-01",
            ExcelNumberFormatter.formatNumericCell("45627", 165, mapOf(165 to "yyyy-mm-dd"), false)
        )
        assertEquals(
            "1-Dec-24",
            ExcelNumberFormatter.formatNumericCell("45627", 15, emptyMap(), false)
        )
        // Excel Lotus 1-2-3 phantom leap day serial 60
        assertEquals(
            "1900-02-29",
            ExcelNumberFormatter.formatNumericCell("60", 165, mapOf(165 to "yyyy-mm-dd"), false)
        )
        // Time fraction 0.5625 = 13:30 = 1:30 PM
        assertEquals("1:30 PM", ExcelNumberFormatter.formatNumericCell("0.5625", 18, emptyMap(), false))
        assertEquals("13:30", ExcelNumberFormatter.formatNumericCell("0.5625", 20, emptyMap(), false))
        // 1904 Mac Excel date system: serial 0 = 1904-01-01
        assertEquals(
            "1904-01-02",
            ExcelNumberFormatter.formatNumericCell("1", 165, mapOf(165 to "yyyy-mm-dd"), true)
        )
    }

    @Test
    fun excelPercentCurrencyAndGeneralNumbersFormatCleanly() {
        assertEquals("25%", ExcelNumberFormatter.formatNumericCell("0.25", 9, emptyMap(), false))
        assertEquals("25.50%", ExcelNumberFormatter.formatNumericCell("0.255", 10, emptyMap(), false))
        assertEquals("$1,250.50", ExcelNumberFormatter.formatNumericCell("1250.5", 44, emptyMap(), false))
        assertEquals("42", ExcelNumberFormatter.formatNumericCell("42.0", 0, emptyMap(), false))
        assertEquals("12.34", ExcelNumberFormatter.formatNumericCell("12.340000000000002", 0, emptyMap(), false))
    }

    @Test
    fun contentAlignmentMatchesGoogleSheets() {
        assertTrue(ExcelNumberFormatter.shouldRightAlignByContent("1,250.00"))
        assertTrue(ExcelNumberFormatter.shouldRightAlignByContent("$49.99"))
        assertTrue(ExcelNumberFormatter.shouldRightAlignByContent("18.5%"))
        assertTrue(ExcelNumberFormatter.shouldRightAlignByContent("2026-12-01"))
        assertTrue(ExcelNumberFormatter.shouldRightAlignByContent("12/01/2026"))
        assertTrue(ExcelNumberFormatter.shouldRightAlignByContent("01-Dec-2026"))
        assertTrue(ExcelNumberFormatter.shouldRightAlignByContent("14:30"))
        assertFalse(ExcelNumberFormatter.shouldRightAlignByContent("Invoice #A12"))
        assertFalse(ExcelNumberFormatter.shouldRightAlignByContent("Marketing Team"))
        assertTrue(ExcelNumberFormatter.looksBoolean("TRUE"))
    }

    @Test
    fun formulaEvaluatorSupportsAbsoluteRefsAndCachedFallbacks() {
        val rows = listOf(
            listOf("Item", "Amount"),
            listOf("A", "100"),
            listOf("B", "250"),
            listOf("Total", "=SUM(\$B\$2:\$B\$3)"),
            listOf("Lookup", "=VLOOKUP(A2,Sheet2!A:B,2,FALSE)")
        )
        assertEquals("350", FormulaEvaluator.evaluateDisplayValue(rows[3][1], rows, 3, 1))
        assertEquals(
            "Approved",
            FormulaEvaluator.evaluateDisplayValue(
                rawValue = rows[4][1],
                rows = rows,
                rowIndex = 4,
                colIndex = 1,
                cachedValues = mapOf((4 to 1) to "Approved")
            )
        )
    }

    @Test
    fun csvEngineDetectsConsistentDelimiterAndTrimsBlankRows() {
        val csv = "\uFEFF\"Name, Full\";Date;Amount\r\n\"Doe, Jane\";2026-12-01;420.50\r\n\"Smith, Bob\";2026-12-02;180.00\r\n\r\n"
        val model = CsvEngine.parse(ByteArrayInputStream(csv.toByteArray(Charsets.UTF_8)), "Report")
        assertEquals(';', model.delimiter)
        assertEquals(3, model.activeSheet.rowCount)
        assertEquals("Name, Full", model.activeSheet.rows[0][0])
        assertEquals("2026-12-01", model.activeSheet.rows[1][1])
        assertEquals("420.50", model.activeSheet.rows[1][2])
    }
}
