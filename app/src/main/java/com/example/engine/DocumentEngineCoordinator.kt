package com.example.engine

import android.content.Context
import android.net.Uri
import com.example.data.model.DocBlock
import com.example.data.model.DocumentFormat
import com.example.data.model.DocxDocModel
import com.example.data.model.EditableDocument
import com.example.data.model.PdfDocModel
import com.example.data.model.PptxDocModel
import com.example.data.model.SheetData
import com.example.data.model.SlideItem
import com.example.data.model.SpreadsheetDocModel
import com.example.data.model.TextCodeDocModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

sealed interface SaveResult {
    data class Saved(val sizeBytes: Long, val totalUnits: Int) : SaveResult
    data class RequiresSaveAs(val reason: String) : SaveResult
    data class Error(val message: String) : SaveResult
}

class DocumentEngineCoordinator(private val context: Context) {

    val pdfEngine = PdfEngine(context)

    suspend fun loadDocument(
        uriString: String,
        format: DocumentFormat,
        displayName: String
    ): Result<EditableDocument> = withContext(Dispatchers.IO) {
        runCatching {
            when (format) {
                DocumentFormat.PDF -> pdfEngine.loadModel(uriString)
                DocumentFormat.DOCX -> openInputStream(uriString).use { DocxEngine.parse(it) }
                DocumentFormat.PPTX -> openInputStream(uriString).use { PptxEngine.parse(it) }
                DocumentFormat.XLSX -> openInputStream(uriString).use { XlsxEngine.parse(it) }
                DocumentFormat.CSV -> openInputStream(uriString).use {
                    CsvEngine.parse(it, sheetName = displayName.substringBeforeLast('.'))
                }
                DocumentFormat.HTML,
                DocumentFormat.MARKDOWN,
                DocumentFormat.TEXT -> openInputStream(uriString).use {
                    TextCodeEngine.parse(it, format = format, fileName = displayName)
                }
            }
        }
    }

    suspend fun saveDocumentInPlace(
        uriString: String,
        format: DocumentFormat,
        model: EditableDocument
    ): SaveResult = withContext(Dispatchers.IO) {
        val bytes = runCatching { serializeToBytes(format, model) }.getOrElse { err ->
            return@withContext SaveResult.Error(err.message ?: "Failed to serialize document.")
        }

        val uri = Uri.parse(uriString)
        return@withContext if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) }
                ?: return@withContext SaveResult.Error("Invalid local file path.")
            runCatching {
                FileOutputStream(file, false).use { it.write(bytes) }
                SaveResult.Saved(sizeBytes = file.length(), totalUnits = model.unitCount)
            }.getOrElse { err ->
                SaveResult.Error(err.message ?: "Could not save file.")
            }
        } else {
            try {
                val out: OutputStream? = context.contentResolver.openOutputStream(uri, "wt")
                    ?: context.contentResolver.openOutputStream(uri)
                if (out == null) {
                    SaveResult.RequiresSaveAs("This file is read-only. Choose a folder to save a copy.")
                } else {
                    out.use { it.write(bytes) }
                    SaveResult.Saved(sizeBytes = bytes.size.toLong(), totalUnits = model.unitCount)
                }
            } catch (_: SecurityException) {
                SaveResult.RequiresSaveAs("Original file is read-only. Choose where to save your edited copy.")
            } catch (_: UnsupportedOperationException) {
                SaveResult.RequiresSaveAs("Provider does not allow overwriting. Save as a new file.")
            } catch (e: Exception) {
                SaveResult.RequiresSaveAs(e.message ?: "Cannot overwrite original file. Save as a copy.")
            }
        }
    }

    suspend fun exportToUri(
        targetUri: Uri,
        format: DocumentFormat,
        model: EditableDocument
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = serializeToBytes(format, model)
            val out = context.contentResolver.openOutputStream(targetUri, "wt")
                ?: context.contentResolver.openOutputStream(targetUri)
                ?: throw IllegalStateException("Could not open destination for writing.")
            out.use { it.write(bytes) }
            bytes.size.toLong()
        }
    }

    fun createBlankFile(targetFile: File, title: String, format: DocumentFormat): Int {
        FileOutputStream(targetFile).use { out ->
            when (format) {
                DocumentFormat.PDF -> {
                    pdfEngine.createStyledPdf(
                        outputStream = out,
                        pages = listOf(
                            PdfEngine.PdfDraftPage(
                                kicker = "AnyFiles Note",
                                title = title,
                                paragraphs = listOf(
                                    "Created in AnyFiles. Tap Edit to edit this page text directly, draw annotations, highlight key lines, place sticky notes, or append extra pages.",
                                    "All edits save cleanly into a portable PDF ready to share or archive."
                                )
                            )
                        )
                    )
                    return 1
                }
                DocumentFormat.DOCX -> {
                    val model = DocxDocModel(
                        blocks = listOf(
                            DocBlock.Heading(level = 1, text = title),
                            DocBlock.Paragraph(text = "Start writing your document here. Tap Edit to format headings, bold or italic text, bullet points, and tables."),
                            DocBlock.BulletItem(text = "Key takeaway or action item")
                        )
                    )
                    DocxEngine.write(model, out)
                    return model.unitCount
                }
                DocumentFormat.PPTX -> {
                    val model = PptxDocModel(
                        slides = listOf(
                            SlideItem(
                                title = title,
                                subtitle = "Presentation Draft",
                                bullets = listOf(
                                    "Introduce the core thesis",
                                    "Highlight key supporting points",
                                    "Close with clear next steps"
                                ),
                                notes = "Speaker notes for the opening slide."
                            )
                        )
                    )
                    PptxEngine.write(model, out)
                    return model.unitCount
                }
                DocumentFormat.XLSX -> {
                    val model = SpreadsheetDocModel(
                        isCsv = false,
                        sheets = listOf(
                            SheetData(
                                name = "Sheet1",
                                rows = listOf(
                                    listOf("Item", "Category", "Amount", "Notes"),
                                    listOf("Entry 1", "General", "100", ""),
                                    listOf("Total", "", "=SUM(C2:C2)", "")
                                )
                            )
                        )
                    )
                    XlsxEngine.write(model, out)
                    return model.unitCount
                }
                DocumentFormat.CSV -> {
                    val model = SpreadsheetDocModel(
                        isCsv = true,
                        sheets = listOf(
                            SheetData(
                                name = title,
                                rows = listOf(
                                    listOf("Name", "Category", "Value", "Status"),
                                    listOf("First Record", "General", "42", "Active")
                                )
                            )
                        )
                    )
                    CsvEngine.write(model, out)
                    return model.unitCount
                }
                DocumentFormat.HTML -> {
                    val html = """
                        |<!DOCTYPE html>
                        |<html lang="en">
                        |<head>
                        |  <meta charset="UTF-8" />
                        |  <title>$title</title>
                        |  <style>
                        |    body { font-family: sans-serif; padding: 24px; line-height: 1.6; color: #0F172A; }
                        |    h1 { color: #2563EB; }
                        |  </style>
                        |</head>
                        |<body>
                        |  <h1>$title</h1>
                        |  <p>Edit this HTML file directly in AnyFiles and preview changes live.</p>
                        |</body>
                        |</html>
                    """.trimMargin()
                    val model = TextCodeDocModel(content = html, format = DocumentFormat.HTML, fileName = targetFile.name)
                    TextCodeEngine.write(model, out)
                    return model.unitCount
                }
                DocumentFormat.MARKDOWN -> {
                    val md = """
                        |# $title
                        |
                        |Write **Markdown** notes with live preview.
                        |
                        |## Checklist
                        |- [x] Create document
                        |- [ ] Add sections, `code`, and links
                        |
                        |> Tip: Toggle Edit mode to modify Markdown source directly.
                    """.trimMargin()
                    val model = TextCodeDocModel(content = md, format = DocumentFormat.MARKDOWN, fileName = targetFile.name)
                    TextCodeEngine.write(model, out)
                    return model.unitCount
                }
                DocumentFormat.TEXT -> {
                    val model = TextCodeDocModel(content = "$title\n\n", format = DocumentFormat.TEXT, fileName = targetFile.name)
                    TextCodeEngine.write(model, out)
                    return model.unitCount
                }
            }
        }
    }

    private fun serializeToBytes(format: DocumentFormat, model: EditableDocument): ByteArray {
        val baos = ByteArrayOutputStream()
        when (format) {
            DocumentFormat.PDF -> pdfEngine.writeFlattenedPdf(model as PdfDocModel, baos)
            DocumentFormat.DOCX -> DocxEngine.write(model as DocxDocModel, baos)
            DocumentFormat.PPTX -> PptxEngine.write(model as PptxDocModel, baos)
            DocumentFormat.XLSX -> XlsxEngine.write(model as SpreadsheetDocModel, baos)
            DocumentFormat.CSV -> CsvEngine.write(model as SpreadsheetDocModel, baos)
            DocumentFormat.HTML,
            DocumentFormat.MARKDOWN,
            DocumentFormat.TEXT -> TextCodeEngine.write(model as TextCodeDocModel, baos)
        }
        return baos.toByteArray()
    }

    private fun openInputStream(uriString: String): InputStream {
        val uri = Uri.parse(uriString)
        return if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) }
                ?: throw IllegalStateException("File path is missing.")
            FileInputStream(file)
        } else {
            context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Cannot access document. It may have been moved or permission expired.")
        }
    }
}
