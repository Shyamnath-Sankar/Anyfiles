package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.DocBlock
import com.example.data.model.DocxDocModel
import com.example.data.model.PptxDocModel
import com.example.data.model.SheetData
import com.example.data.model.SlideItem
import com.example.data.model.SpreadsheetDocModel
import com.example.engine.CsvEngine
import com.example.engine.DocxEngine
import com.example.engine.FormulaEvaluator
import com.example.engine.PptxEngine
import com.example.engine.XlsxEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches AnyFiles`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("AnyFiles", context.getString(R.string.app_name))
    }

    @Test
    fun `docx round trip preserves headings bullets and tables`() {
        val original = DocxDocModel(
            blocks = listOf(
                DocBlock.Heading(level = 1, text = "Editorial Spec"),
                DocBlock.Paragraph(text = "Body paragraph with emphasis", isBold = true, isItalic = true),
                DocBlock.BulletItem(text = "First bullet item"),
                DocBlock.TableBlock(rows = listOf(listOf("Item", "Qty"), listOf("Paper", "12")))
            )
        )
        val out = ByteArrayOutputStream()
        DocxEngine.write(original, out)
        val parsed = DocxEngine.parse(ByteArrayInputStream(out.toByteArray()))
        assertEquals(4, parsed.blocks.size)
        assertEquals("Editorial Spec", (parsed.blocks[0] as DocBlock.Heading).text)
        assertTrue((parsed.blocks[1] as DocBlock.Paragraph).isBold)
        assertEquals("First bullet item", (parsed.blocks[2] as DocBlock.BulletItem).text)
        assertEquals("12", (parsed.blocks[3] as DocBlock.TableBlock).rows[1][1])
    }

    @Test
    fun `pptx round trip preserves slides bullets and notes`() {
        val original = PptxDocModel(
            slides = listOf(
                SlideItem(
                    title = "Launch Deck",
                    subtitle = "2026 Plan",
                    bullets = listOf("Point A", "Point B"),
                    notes = "Remember to demo export."
                )
            )
        )
        val out = ByteArrayOutputStream()
        PptxEngine.write(original, out)
        val parsed = PptxEngine.parse(ByteArrayInputStream(out.toByteArray()))
        assertEquals(1, parsed.slides.size)
        assertEquals("Launch Deck", parsed.slides[0].title)
        assertEquals(listOf("Point A", "Point B"), parsed.slides[0].bullets)
        assertEquals("Remember to demo export.", parsed.slides[0].notes)
    }

    @Test
    fun `xlsx and formula evaluator round trip cleanly`() {
        val original = SpreadsheetDocModel(
            isCsv = false,
            sheets = listOf(
                SheetData(
                    name = "Budget",
                    rows = listOf(
                        listOf("Item", "Cost"),
                        listOf("Books", "100"),
                        listOf("Pens", "50"),
                        listOf("Total", "=SUM(B2:B3)")
                    )
                )
            )
        )
        val out = ByteArrayOutputStream()
        XlsxEngine.write(original, out)
        val parsed = XlsxEngine.parse(ByteArrayInputStream(out.toByteArray()))
        assertEquals("Budget", parsed.activeSheet.name)
        assertEquals("=SUM(B2:B3)", parsed.activeSheet.rows[3][1])
        assertEquals("150", FormulaEvaluator.evaluateDisplayValue("=SUM(B2:B3)", parsed.activeSheet.rows))
    }

    @Test
    fun `csv handles quoted fields with embedded commas`() {
        val model = SpreadsheetDocModel(
            isCsv = true,
            sheets = listOf(
                SheetData(
                    name = "Test",
                    rows = listOf(
                        listOf("Title", "Note"),
                        listOf("Type, Grid & Ink", "Quote \"A\"")
                    )
                )
            )
        )
        val out = ByteArrayOutputStream()
        CsvEngine.write(model, out)
        val parsed = CsvEngine.parse(ByteArrayInputStream(out.toByteArray()))
        assertEquals("Type, Grid & Ink", parsed.activeSheet.rows[1][0])
        assertEquals("Quote \"A\"", parsed.activeSheet.rows[1][1])
    }
}
