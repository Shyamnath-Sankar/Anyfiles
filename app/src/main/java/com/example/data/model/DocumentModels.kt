package com.example.data.model

import java.util.UUID

enum class DocumentFormat(
    val label: String,
    val extension: String,
    val primaryMimeType: String,
    val acceptedMimeTypes: List<String>,
    val unitSingular: String,
    val unitPlural: String,
    val isPrimary: Boolean = true
) {
    PDF(
        label = "PDF",
        extension = "pdf",
        primaryMimeType = "application/pdf",
        acceptedMimeTypes = listOf("application/pdf"),
        unitSingular = "page",
        unitPlural = "pages",
        isPrimary = true
    ),
    DOCX(
        label = "DOCX",
        extension = "docx",
        primaryMimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        acceptedMimeTypes = listOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
        unitSingular = "block",
        unitPlural = "blocks",
        isPrimary = true
    ),
    PPTX(
        label = "PPTX",
        extension = "pptx",
        primaryMimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        acceptedMimeTypes = listOf("application/vnd.openxmlformats-officedocument.presentationml.presentation"),
        unitSingular = "slide",
        unitPlural = "slides",
        isPrimary = true
    ),
    XLSX(
        label = "XLSX",
        extension = "xlsx",
        primaryMimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        acceptedMimeTypes = listOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
        unitSingular = "sheet",
        unitPlural = "sheets",
        isPrimary = true
    ),
    CSV(
        label = "CSV",
        extension = "csv",
        primaryMimeType = "text/csv",
        acceptedMimeTypes = listOf("text/csv", "text/comma-separated-values", "application/csv"),
        unitSingular = "row",
        unitPlural = "rows",
        isPrimary = true
    ),
    HTML(
        label = "HTML",
        extension = "html",
        primaryMimeType = "text/html",
        acceptedMimeTypes = listOf("text/html", "application/xhtml+xml"),
        unitSingular = "line",
        unitPlural = "lines",
        isPrimary = false
    ),
    MARKDOWN(
        label = "MD",
        extension = "md",
        primaryMimeType = "text/markdown",
        acceptedMimeTypes = listOf("text/markdown", "text/x-markdown"),
        unitSingular = "line",
        unitPlural = "lines",
        isPrimary = false
    ),
    TEXT(
        label = "FILE",
        extension = "txt",
        primaryMimeType = "text/plain",
        acceptedMimeTypes = listOf("text/plain", "application/json", "application/xml", "text/xml"),
        unitSingular = "line",
        unitPlural = "lines",
        isPrimary = false
    );

    companion object {
        val primaryFormats: List<DocumentFormat> = entries.filter { it.isPrimary }
        val secondaryFormats: List<DocumentFormat> = entries.filterNot { it.isPrimary }

        // Allow opening ANY file via Android SAF picker while highlighting primary formats in UI
        val allSupportedMimeTypes: Array<String> = arrayOf("*/*")

        private val htmlExtensions = setOf("html", "htm", "xhtml")
        private val markdownExtensions = setOf("md", "markdown", "mdx", "mdown")
        private val knownTextExtensions = setOf(
            "txt", "json", "xml", "yaml", "yml", "ini", "cfg", "conf", "log", "rtf",
            "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "css", "scss", "sql",
            "sh", "bash", "c", "cpp", "h", "hpp", "cs", "go", "rs", "rb", "php", "swift",
            "gradle", "properties", "toml", "env", "svg", "tsv"
        )

        fun detect(fileName: String?, mimeType: String?): DocumentFormat? {
            val ext = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
            when {
                ext == "pdf" -> return PDF
                ext == "docx" -> return DOCX
                ext == "pptx" -> return PPTX
                ext == "xlsx" -> return XLSX
                ext == "csv" -> return CSV
                ext in htmlExtensions -> return HTML
                ext in markdownExtensions -> return MARKDOWN
                ext in knownTextExtensions -> return TEXT
            }
            val normalizedMime = mimeType?.lowercase().orEmpty()
            entries.firstOrNull { fmt ->
                fmt.acceptedMimeTypes.any { it.equals(normalizedMime, ignoreCase = true) }
            }?.let { return it }
            return when {
                normalizedMime.contains("pdf") -> PDF
                normalizedMime.contains("wordprocessingml") -> DOCX
                normalizedMime.contains("presentationml") -> PPTX
                normalizedMime.contains("spreadsheetml") -> XLSX
                normalizedMime.contains("csv") -> CSV
                normalizedMime.contains("html") -> HTML
                normalizedMime.contains("markdown") -> MARKDOWN
                normalizedMime.startsWith("text/") ||
                    normalizedMime.contains("json") ||
                    normalizedMime.contains("xml") ||
                    normalizedMime.contains("javascript") -> TEXT
                else -> null
            }
        }

        /**
         * Always resolves any file so AnyFiles can open arbitrary device files gracefully.
         */
        fun detectOrFallback(fileName: String?, mimeType: String?): DocumentFormat {
            return detect(fileName, mimeType) ?: TEXT
        }
    }
}

enum class AppThemeMode { SYSTEM, LIGHT, DARK }

enum class ReaderPaperMode(val label: String) {
    PAPER("Paper"),
    SEPIA("Sepia"),
    NIGHT("Night");

    fun next(): ReaderPaperMode = when (this) {
        PAPER -> SEPIA
        SEPIA -> NIGHT
        NIGHT -> PAPER
    }
}

enum class SortDirection { NONE, ASCENDING, DESCENDING }

// ---------------------------------------------------------------------------
// Editable In-Memory Document Models
// ---------------------------------------------------------------------------

sealed interface EditableDocument {
    val unitCount: Int
}

// --- PDF ---

data class NormalizedPoint(val x: Float, val y: Float)

data class InkStroke(
    val id: String = UUID.randomUUID().toString(),
    val points: List<NormalizedPoint>,
    val colorArgb: Long,
    val widthRatio: Float, // relative to page width
    val isHighlighter: Boolean
)

data class PdfTextNote(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val xRatio: Float,
    val yRatio: Float,
    val colorArgb: Long = 0xFF0F172AL
)

data class PdfTextBlock(
    val id: String = UUID.randomUUID().toString(),
    val originalText: String,
    val text: String,
    val xRatio: Float,        // 0f..1f from left edge
    val yRatio: Float,        // 0f..1f from top edge
    val widthRatio: Float,    // 0f..1f visual width of original span
    val heightRatio: Float,   // 0f..1f visual height
    val fontSizeRatio: Float, // font size relative to page width
    val isBold: Boolean = false,
    val isModified: Boolean = false,
    val isNewBlock: Boolean = false
)

data class PdfPageSpec(
    val id: String = UUID.randomUUID().toString(),
    val originalPageIndex: Int?, // null for newly inserted blank note page
    val rotationDegrees: Int = 0,
    val strokes: List<InkStroke> = emptyList(),
    val notes: List<PdfTextNote> = emptyList(),
    val textBlocks: List<PdfTextBlock> = emptyList(),
    val extractedText: String = ""
) {
    val activeText: String
        get() = if (textBlocks.isNotEmpty()) {
            textBlocks.mapNotNull { it.text.takeIf { t -> t.isNotBlank() } }.joinToString("\n")
        } else {
            extractedText
        }

    val isEditableTextPage: Boolean
        get() = originalPageIndex == null || textBlocks.isNotEmpty() || extractedText.isNotBlank()

    val hasInlineTextEdits: Boolean
        get() = textBlocks.any { it.isModified || it.isNewBlock }
}

data class PdfDocModel(
    val pages: List<PdfPageSpec>,
    val sourceUriString: String
) : EditableDocument {
    override val unitCount: Int get() = pages.size.coerceAtLeast(1)
}

// --- DOCX ---

enum class DocTextAlign { START, CENTER, END, JUSTIFY }

data class DocTextRun(
    val text: String,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val colorHex: String? = null
)

sealed interface DocBlock {
    val id: String

    data class Heading(
        override val id: String = UUID.randomUUID().toString(),
        val level: Int = 1, // 1, 2, 3
        val text: String = "",
        val alignment: DocTextAlign = DocTextAlign.START
    ) : DocBlock

    data class Paragraph(
        override val id: String = UUID.randomUUID().toString(),
        val text: String = "",
        val isBold: Boolean = false,
        val isItalic: Boolean = false,
        val isUnderline: Boolean = false,
        val runs: List<DocTextRun> = emptyList(),
        val alignment: DocTextAlign = DocTextAlign.START
    ) : DocBlock

    data class BulletItem(
        override val id: String = UUID.randomUUID().toString(),
        val text: String = "",
        val isBold: Boolean = false,
        val runs: List<DocTextRun> = emptyList(),
        val indentLevel: Int = 0,
        val listMarker: String = "•"
    ) : DocBlock

    data class TableBlock(
        override val id: String = UUID.randomUUID().toString(),
        val rows: List<List<String>> = listOf(listOf("Column A", "Column B"), listOf("", "")),
        val hasHeaderRow: Boolean = true
    ) : DocBlock
}

data class DocxDocModel(
    val blocks: List<DocBlock>
) : EditableDocument {
    override val unitCount: Int get() = blocks.size.coerceAtLeast(1)
}

// --- PPTX ---

data class SlideItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Untitled Slide",
    val subtitle: String = "",
    val bullets: List<String> = emptyList(),
    val notes: String = "",
    val accentHex: String = "#2563EB"
)

data class PptxDocModel(
    val slides: List<SlideItem>
) : EditableDocument {
    override val unitCount: Int get() = slides.size.coerceAtLeast(1)
}

// --- XLSX & CSV ---

enum class CellTextAlign { AUTO, START, CENTER, END }

data class SheetData(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Sheet1",
    val rows: List<List<String>> = emptyList(),
    val sortColumn: Int? = null,
    val sortDirection: SortDirection = SortDirection.NONE,
    val treatFirstRowAsHeader: Boolean = true,
    val cachedFormulaValues: Map<Pair<Int, Int>, String> = emptyMap(),
    val cellAlignments: Map<Pair<Int, Int>, CellTextAlign> = emptyMap(),
    val boldCells: Set<Pair<Int, Int>> = emptySet(),
    val columnWidthHints: Map<Int, Float> = emptyMap()
) {
    val columnCount: Int
        get() = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1

    val rowCount: Int
        get() = rows.size
}

data class SpreadsheetDocModel(
    val isCsv: Boolean,
    val sheets: List<SheetData>,
    val activeSheetIndex: Int = 0,
    val delimiter: Char = ','
) : EditableDocument {
    val activeSheet: SheetData
        get() = sheets.getOrElse(activeSheetIndex) { sheets.firstOrNull() ?: SheetData() }

    override val unitCount: Int
        get() = if (isCsv) activeSheet.rowCount.coerceAtLeast(1) else sheets.size.coerceAtLeast(1)
}

// --- HTML, Markdown & Universal Text / Any File ---

data class TextCodeDocModel(
    val content: String,
    val format: DocumentFormat,
    val fileName: String = "",
    val isBinaryPreview: Boolean = false
) : EditableDocument {
    override val unitCount: Int
        get() = content.lines().size.coerceAtLeast(1)
}
