package com.example

import com.example.data.model.DocumentFormat
import com.example.data.model.SheetData
import com.example.data.model.SpreadsheetDocModel
import com.example.engine.CsvEngine
import com.example.engine.FormulaEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class ExampleUnitTest {

    @Test
    fun formatDetectionCoversAllFiveCoreFormats() {
        assertEquals(DocumentFormat.PDF, DocumentFormat.detect("report.pdf", null))
        assertEquals(DocumentFormat.DOCX, DocumentFormat.detect("brief.docx", null))
        assertEquals(DocumentFormat.PPTX, DocumentFormat.detect("deck.pptx", null))
        assertEquals(DocumentFormat.XLSX, DocumentFormat.detect("budget.xlsx", null))
        assertEquals(DocumentFormat.CSV, DocumentFormat.detect("catalog.csv", null))
        assertNull(DocumentFormat.detect("archive.zip", "application/zip"))
    }

    @Test
    fun formulaEvaluatorComputesRangeAndArithmeticFormulas() {
        val rows = listOf(
            listOf("Item", "Planned", "Actual", "Diff"),
            listOf("A", "100", "80", "=B2-C2"),
            listOf("B", "200", "220", "=B3-C3"),
            listOf("Total", "=SUM(B2:B3)", "=SUM(C2:C3)", "=AVG(B2:B3)")
        )
        assertEquals("20", FormulaEvaluator.evaluateDisplayValue("=B2-C2", rows))
        assertEquals("-20", FormulaEvaluator.evaluateDisplayValue("=B3-C3", rows))
        assertEquals("300", FormulaEvaluator.evaluateDisplayValue("=SUM(B2:B3)", rows))
        assertEquals("150", FormulaEvaluator.evaluateDisplayValue("=AVG(B2:B3)", rows))
        assertEquals("200", FormulaEvaluator.evaluateDisplayValue("=MAX(B2:B3)", rows))
        assertEquals("100", FormulaEvaluator.evaluateDisplayValue("=MIN(B2:B3)", rows))
        assertEquals("2", FormulaEvaluator.evaluateDisplayValue("=COUNT(B2:B3)", rows))
    }

    @Test
    fun csvRoundTripHandlesQuotedCommasAndEscapedQuotes() {
        val model = SpreadsheetDocModel(
            isCsv = true,
            sheets = listOf(
                SheetData(
                    name = "Catalog",
                    rows = listOf(
                        listOf("Title", "Author", "Notes"),
                        listOf("Type, Grid & Ink", "Bringhurst", "Edition \"First\"")
                    )
                )
            )
        )
        val out = ByteArrayOutputStream()
        CsvEngine.write(model, out)
        val parsed = CsvEngine.parse(ByteArrayInputStream(out.toByteArray()))
        assertEquals(2, parsed.activeSheet.rowCount)
        assertEquals("Type, Grid & Ink", parsed.activeSheet.rows[1][0])
        assertEquals("Edition \"First\"", parsed.activeSheet.rows[1][2])
    }
}
