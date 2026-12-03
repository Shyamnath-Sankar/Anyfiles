package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.model.InkStroke
import com.example.data.model.PdfDocModel
import com.example.data.model.PdfPageSpec
import com.example.data.model.PdfTextBlock
import com.example.data.model.PdfTextNote
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class PdfEngine(private val context: Context) {

    companion object {
        private val pdfBoxInitialized = AtomicBoolean(false)

        fun ensurePdfBoxInitialized(context: Context) {
            if (pdfBoxInitialized.compareAndSet(false, true)) {
                runCatching {
                    PDFBoxResourceLoader.init(context.applicationContext)
                }
            }
        }
    }

    data class PdfDraftPage(
        val kicker: String,
        val title: String,
        val paragraphs: List<String>,
        val footer: String = "AnyFiles Document Studio"
    )

    private data class RawSpan(
        val text: String,
        val xRatio: Float,
        val yRatio: Float,
        val widthRatio: Float,
        val heightRatio: Float,
        val fontSizeRatio: Float,
        val isBold: Boolean
    )

    fun loadModel(uriString: String): PdfDocModel {
        ensurePdfBoxInitialized(context)
        val localFile = materializeToReadableFile(uriString)
        val pageCount = ParcelFileDescriptor.open(localFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer -> renderer.pageCount.coerceAtLeast(1) }
        }
        val positionedBlocksPerPage = extractPositionedTextPerPage(localFile, pageCount)

        val specs = List(pageCount) { idx ->
            val blocks = positionedBlocksPerPage.getOrElse(idx) { emptyList() }
            val fullText = blocks.joinToString("\n") { it.text }
            PdfPageSpec(
                originalPageIndex = idx,
                textBlocks = blocks,
                extractedText = fullText
            )
        }
        return PdfDocModel(pages = specs, sourceUriString = localFile.toURI().toString())
    }

    fun renderPageBitmap(
        sourceUriString: String,
        pageSpec: PdfPageSpec,
        targetWidthPx: Int = 1080
    ): Bitmap {
        val rawBitmap = if (pageSpec.originalPageIndex == null) {
            renderBlankNoteBitmap(targetWidthPx)
        } else {
            val file = resolveLocalFile(sourceUriString)
            if (file == null) {
                renderBlankNoteBitmap(targetWidthPx)
            } else {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val safeIndex = pageSpec.originalPageIndex.coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0))
                        renderer.openPage(safeIndex).use { page ->
                            val scale = targetWidthPx.toFloat() / page.width.coerceAtLeast(1)
                            val w = targetWidthPx.coerceAtLeast(240)
                            val h = (page.height * scale).toInt().coerceAtLeast(320)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(bmp)
                            canvas.drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp
                        }
                    }
                }
            }
        }

        val rot = ((pageSpec.rotationDegrees % 360) + 360) % 360
        if (rot == 0) return rawBitmap

        val matrix = Matrix().apply { postRotate(rot.toFloat()) }
        val rotated = Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
        if (rotated !== rawBitmap) rawBitmap.recycle()
        return rotated
    }

    fun writeFlattenedPdf(model: PdfDocModel, outputStream: OutputStream) {
        val pdfDoc = PdfDocument()
        try {
            model.pages.forEachIndexed { idx, spec ->
                val bmp = renderPageBitmap(model.sourceUriString, spec, targetWidthPx = 1190)
                val pageWidth = 595
                val pageHeight = ((bmp.height.toFloat() / bmp.width.coerceAtLeast(1)) * pageWidth)
                    .toInt()
                    .coerceIn(420, 1200)

                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, idx + 1).create()
                val page = pdfDoc.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                val destRect = RectF(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat())
                canvas.drawBitmap(bmp, null, destRect, Paint(Paint.FILTER_BITMAP_FLAG))

                // Bake inline text edits directly onto the original PDF layout as crisp selectable vector text
                drawModifiedTextBlocks(canvas, spec.textBlocks, pageWidth.toFloat(), pageHeight.toFloat())
                drawInkStrokes(canvas, spec.strokes, pageWidth.toFloat(), pageHeight.toFloat())
                drawTextNotes(canvas, spec.notes, pageWidth.toFloat(), pageHeight.toFloat())

                pdfDoc.finishPage(page)
                bmp.recycle()
            }
            pdfDoc.writeTo(outputStream)
            outputStream.flush()
        } finally {
            pdfDoc.close()
        }
    }

    private fun drawModifiedTextBlocks(
        canvas: Canvas,
        blocks: List<PdfTextBlock>,
        pageWidth: Float,
        pageHeight: Float
    ) {
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        for (block in blocks) {
            if (!block.isModified && !block.isNewBlock) continue
            val x = (block.xRatio * pageWidth).coerceIn(2f, pageWidth - 12f)
            val y = (block.yRatio * pageHeight).coerceIn(2f, pageHeight - 12f)
            val origW = (block.widthRatio * pageWidth).coerceAtLeast(18f)
            val origH = (block.heightRatio * pageHeight).coerceAtLeast(10f)
            val fontSize = (block.fontSizeRatio * pageWidth).coerceIn(6f, 52f)

            // Mask original PDF text bounds cleanly before writing updated selectable vector text
            if (!block.isNewBlock) {
                val padX = 2.5f
                val padY = 2.0f
                val maskRect = RectF(
                    (x - padX).coerceAtLeast(0f),
                    (y - padY).coerceAtLeast(0f),
                    (x + origW + padX * 2f).coerceAtMost(pageWidth),
                    (y + origH + padY * 2f).coerceAtMost(pageHeight)
                )
                canvas.drawRect(maskRect, maskPaint)
            }

            if (block.text.isNotBlank()) {
                val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#0F172A")
                    textSize = fontSize
                    typeface = Typeface.create(
                        Typeface.SANS_SERIF,
                        if (block.isBold) Typeface.BOLD else Typeface.NORMAL
                    )
                }
                val availW = (pageWidth - x - 10f).toInt().coerceAtLeast(48)
                val layout = StaticLayout.Builder
                    .obtain(block.text, 0, block.text.length, textPaint, availW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setIncludePad(false)
                    .build()
                canvas.save()
                canvas.translate(x, y)
                layout.draw(canvas)
                canvas.restore()
            }
        }
    }

    fun createStyledPdf(outputStream: OutputStream, pages: List<PdfDraftPage>) {
        val pdfDoc = PdfDocument()
        try {
            val pageW = 595
            val pageH = 842
            val marginX = 52f

            val bgPaint = Paint().apply { color = Color.WHITE }
            val rulePaint = Paint().apply {
                color = Color.parseColor("#E2E8F0")
                strokeWidth = 1.2f
            }
            val accentBarPaint = Paint().apply { color = Color.parseColor("#2563EB") }
            val kickerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#2563EB")
                textSize = 10f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 24f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = 12.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#64748B")
                textSize = 9.5f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            }

            pages.forEachIndexed { idx, content ->
                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                val page = pdfDoc.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawRect(0f, 0f, pageW.toFloat(), pageH.toFloat(), bgPaint)
                canvas.drawRect(0f, 0f, pageW.toFloat(), 6f, accentBarPaint)

                var y = 62f
                canvas.drawText(content.kicker.uppercase(), marginX, y, kickerPaint)
                y += 14f

                val contentWidth = (pageW - marginX * 2).toInt()
                val titleLayout = StaticLayout.Builder
                    .obtain(content.title, 0, content.title.length, titlePaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(4f, 1f)
                    .build()
                canvas.save()
                canvas.translate(marginX, y)
                titleLayout.draw(canvas)
                canvas.restore()
                y += titleLayout.height + 14f

                canvas.drawLine(marginX, y, pageW - marginX, y, rulePaint)
                y += 22f

                for (paragraph in content.paragraphs) {
                    val pLayout = StaticLayout.Builder
                        .obtain(paragraph, 0, paragraph.length, bodyPaint, contentWidth)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(6f, 1.15f)
                        .build()
                    if (y + pLayout.height > pageH - 64f) break
                    canvas.save()
                    canvas.translate(marginX, y)
                    pLayout.draw(canvas)
                    canvas.restore()
                    y += pLayout.height + 16f
                }

                canvas.drawLine(marginX, pageH - 48f, pageW - marginX, pageH - 48f, rulePaint)
                canvas.drawText(content.footer, marginX, pageH - 30f, footerPaint)
                val pageNumStr = "Page ${idx + 1} of ${pages.size}"
                val numW = footerPaint.measureText(pageNumStr)
                canvas.drawText(pageNumStr, pageW - marginX - numW, pageH - 30f, footerPaint)

                pdfDoc.finishPage(page)
            }

            pdfDoc.writeTo(outputStream)
            outputStream.flush()
        } finally {
            pdfDoc.close()
        }
    }

    private fun renderBlankNoteBitmap(targetWidthPx: Int): Bitmap {
        val w = targetWidthPx.coerceAtLeast(360)
        val h = (w * 1.414f).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val rulePaint = Paint().apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = (w / 595f).coerceAtLeast(1f)
        }
        val marginPaint = Paint().apply {
            color = Color.parseColor("#BFDBFE")
            strokeWidth = (w / 480f).coerceAtLeast(1f)
        }
        val step = h / 28f
        var y = step * 3
        while (y < h - step * 2) {
            canvas.drawLine(w * 0.08f, y, w * 0.92f, y, rulePaint)
            y += step
        }
        canvas.drawLine(w * 0.14f, step * 2, w * 0.14f, h - step * 2, marginPaint)
        return bmp
    }

    private fun drawInkStrokes(canvas: Canvas, strokes: List<InkStroke>, width: Float, height: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (stroke in strokes) {
            if (stroke.points.isEmpty()) continue
            paint.color = stroke.colorArgb.toInt()
            if (stroke.isHighlighter) {
                paint.alpha = 115
            }
            paint.strokeWidth = (stroke.widthRatio * width).coerceAtLeast(2f)
            if (stroke.points.size == 1) {
                val p = stroke.points.first()
                canvas.drawPoint(p.x * width, p.y * height, paint)
            } else {
                val path = Path()
                val first = stroke.points.first()
                path.moveTo(first.x * width, first.y * height)
                for (i in 1 until stroke.points.size) {
                    val pt = stroke.points[i]
                    path.lineTo(pt.x * width, pt.y * height)
                }
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun drawTextNotes(canvas: Canvas, notes: List<PdfTextNote>, width: Float, height: Float) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FBF3D5")
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C7A758")
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
        }
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        for (note in notes) {
            if (note.text.isBlank()) continue
            textPaint.color = note.colorArgb.toInt()
            val maxW = (width * 0.42f).toInt().coerceAtLeast(100)
            val layout = StaticLayout.Builder
                .obtain(note.text, 0, note.text.length, textPaint, maxW)
                .build()
            val textW = (0 until layout.lineCount).maxOfOrNull { layout.getLineWidth(it) } ?: 40f
            val pad = 8f
            val x = (note.xRatio * width).coerceIn(12f, (width - textW - pad * 2 - 12f).coerceAtLeast(12f))
            val y = (note.yRatio * height).coerceIn(12f, (height - layout.height - pad * 2 - 12f).coerceAtLeast(12f))
            val rect = RectF(x, y, x + textW + pad * 2, y + layout.height + pad * 2)
            canvas.drawRoundRect(rect, 6f, 6f, bgPaint)
            canvas.drawRoundRect(rect, 6f, 6f, borderPaint)
            canvas.save()
            canvas.translate(x + pad, y + pad)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    private fun materializeToReadableFile(uriString: String): File {
        resolveLocalFile(uriString)?.let { return it }
        val cacheDir = File(context.cacheDir, "pdf_work").apply { mkdirs() }
        val tempFile = File(cacheDir, "pdf_${uriString.hashCode().toUInt()}.pdf")
        val uri = Uri.parse(uriString)
        val input: InputStream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to open PDF file stream.")
        input.use { ins ->
            FileOutputStream(tempFile).use { outs ->
                ins.copyTo(outs)
            }
        }
        return tempFile
    }

    private fun resolveLocalFile(uriString: String): File? {
        val uri = Uri.parse(uriString)
        if (uri.scheme == "file") {
            val f = uri.path?.let { File(it) }
            if (f != null && f.exists()) return f
        }
        return null
    }

    /**
     * Uses Apache PDFBox-Android to accurately resolve the PDF Page Tree, Form XObjects,
     * per-font ToUnicode CMaps, CIDFonts, CropBox offsets, page rotation, and exact glyph
     * bounding boxes so inline PDF text overlays align pixel-for-pixel with PdfRenderer output.
     * Scanned / image-only pages contain no text glyphs and cleanly return an empty list.
     */
    private fun extractPositionedTextPerPage(
        file: File,
        expectedPageCount: Int
    ): List<List<PdfTextBlock>> {
        return runCatching {
            PDDocument.load(file).use { doc ->
                val count = min(expectedPageCount, doc.numberOfPages)
                List(count) { zeroIdx ->
                    val pdPage = doc.getPage(zeroIdx)
                    val cropBox = pdPage.cropBox ?: pdPage.mediaBox
                    val mediaBox = pdPage.mediaBox ?: cropBox
                    val rotation = ((pdPage.rotation % 360) + 360) % 360

                    val cropOffsetX = if (rotation == 0 && cropBox != null && mediaBox != null) {
                        cropBox.lowerLeftX - mediaBox.lowerLeftX
                    } else 0f
                    val cropOffsetY = if (rotation == 0 && cropBox != null && mediaBox != null) {
                        mediaBox.upperRightY - cropBox.upperRightY
                    } else 0f
                    val visibleW = if (cropBox != null) {
                        if (rotation == 90 || rotation == 270) cropBox.height else cropBox.width
                    } else 595f
                    val visibleH = if (cropBox != null) {
                        if (rotation == 90 || rotation == 270) cropBox.width else cropBox.height
                    } else 842f

                    val spans = mutableListOf<RawSpan>()
                    val stripper = object : PDFTextStripper() {
                        init {
                            sortByPosition = true
                            startPage = zeroIdx + 1
                            endPage = zeroIdx + 1
                        }

                        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                            if (textPositions.isNullOrEmpty()) return
                            val filtered = textPositions.filter { tp ->
                                val u = tp.unicode
                                !u.isNullOrEmpty() && u.any { ch -> ch.code >= 32 && ch != '\uFFFD' }
                            }
                            if (filtered.isEmpty()) return

                            val effW = visibleW.takeIf { it > 10f } ?: filtered.first().pageWidth.coerceAtLeast(100f)
                            val effH = visibleH.takeIf { it > 10f } ?: filtered.first().pageHeight.coerceAtLeast(100f)

                            // Segment glyphs cleanly by line breaks, column gaps, or big font-size jumps
                            val currentSegment = mutableListOf<TextPosition>()
                            fun flushSegment() {
                                if (currentSegment.isEmpty()) return
                                buildSpanFromGlyphs(currentSegment, effW, effH, cropOffsetX, cropOffsetY)?.let {
                                    spans.add(it)
                                }
                                currentSegment.clear()
                            }

                            for (tp in filtered) {
                                if (currentSegment.isEmpty()) {
                                    currentSegment.add(tp)
                                    continue
                                }
                                val prev = currentSegment.last()
                                val prevFont = effectiveFontSizePt(prev)
                                val curFont = effectiveFontSizePt(tp)
                                val sameLine = abs(tp.yDirAdj - prev.yDirAdj) <= max(prevFont, curFont) * 0.55f
                                val gapPt = tp.xDirAdj - (prev.xDirAdj + prev.widthDirAdj)
                                val columnBreak = gapPt > max(prevFont * 1.65f, 15f) || gapPt < -prevFont * 1.2f
                                val sizeJump = abs(curFont - prevFont) > max(prevFont, curFont) * 0.35f

                                if (sameLine && !columnBreak && !sizeJump) {
                                    currentSegment.add(tp)
                                } else {
                                    flushSegment()
                                    currentSegment.add(tp)
                                }
                            }
                            flushSegment()
                        }
                    }

                    stripper.getText(doc)
                    mergeAdjacentSpansToBlocks(spans)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun effectiveFontSizePt(tp: TextPosition): Float {
        val pt = tp.fontSizeInPt
        if (pt in 3.5f..96f) return pt
        val h = tp.heightDir
        if (h > 2f) return (h * 1.28f).coerceIn(5f, 72f)
        return 11f
    }

    private fun buildSpanFromGlyphs(
        glyphs: List<TextPosition>,
        pageW: Float,
        pageH: Float,
        cropOffsetX: Float,
        cropOffsetY: Float
    ): RawSpan? {
        // Trim leading/trailing pure whitespace glyphs so bounding boxes hug actual ink tightly
        val firstInk = glyphs.indexOfFirst { !it.unicode.isNullOrBlank() }
        val lastInk = glyphs.indexOfLast { !it.unicode.isNullOrBlank() }
        if (firstInk < 0 || lastInk < firstInk) return null
        val trimmedGlyphs = glyphs.subList(firstInk, lastInk + 1)

        val sb = StringBuilder()
        var prevRight = Float.NaN
        for (tp in trimmedGlyphs) {
            val u = tp.unicode.orEmpty().replace('\u0000', ' ')
            if (u.isEmpty()) continue
            val fontPt = effectiveFontSizePt(tp)
            if (!prevRight.isNaN()) {
                val gap = tp.xDirAdj - prevRight
                if (gap > fontPt * 0.22f && sb.isNotEmpty() && !sb.last().isWhitespace() && !u.first().isWhitespace()) {
                    sb.append(' ')
                }
            }
            sb.append(u)
            prevRight = tp.xDirAdj + tp.widthDirAdj
        }

        val cleanedText = sb.toString().replace(Regex("[ \\t]+"), " ").trim()
        if (cleanedText.isEmpty()) return null

        val minX = trimmedGlyphs.minOf { it.xDirAdj } - cropOffsetX
        val maxX = trimmedGlyphs.maxOf { it.xDirAdj + it.widthDirAdj.coerceAtLeast(1f) } - cropOffsetX
        val baselineY = trimmedGlyphs.map { it.yDirAdj }.average().toFloat() - cropOffsetY
        val fontPt = trimmedGlyphs.map { effectiveFontSizePt(it) }.average().toFloat().coerceIn(5.5f, 72f)
        val maxGlyphH = trimmedGlyphs.maxOf { it.heightDir }.coerceAtLeast(fontPt * 0.68f)

        val ascent = max(maxGlyphH * 1.06f, fontPt * 0.84f)
        val descent = fontPt * 0.24f
        val topY = baselineY - ascent
        val bottomY = baselineY + descent

        // Skip text completely outside visible CropBox
        if (maxX <= 0f || minX >= pageW || bottomY <= 0f || topY >= pageH) return null

        val xRatio = (minX / pageW).coerceIn(0f, 0.96f)
        val yRatio = (topY / pageH).coerceIn(0f, 0.96f)
        val widthRatio = ((maxX - minX) / pageW).coerceIn(0.014f, (0.99f - xRatio).coerceAtLeast(0.02f))
        val heightRatio = ((bottomY - topY) / pageH).coerceIn(0.012f, 0.16f)
        val fontSizeRatio = (fontPt / pageW).coerceIn(0.010f, 0.095f)

        val boldVotes = trimmedGlyphs.count { tp ->
            val fname = tp.font?.name.orEmpty()
            val desc = tp.font?.fontDescriptor
            fname.contains("bold", ignoreCase = true) ||
                fname.contains("black", ignoreCase = true) ||
                fname.contains("heavy", ignoreCase = true) ||
                fname.contains("demi", ignoreCase = true) ||
                fname.contains("semibold", ignoreCase = true) ||
                desc?.isForceBold == true ||
                (desc?.fontWeight ?: 0f) >= 600f
        }
        val isBold = boldVotes > trimmedGlyphs.size / 2

        return RawSpan(
            text = cleanedText,
            xRatio = xRatio,
            yRatio = yRatio,
            widthRatio = widthRatio,
            heightRatio = heightRatio,
            fontSizeRatio = fontSizeRatio,
            isBold = isBold
        )
    }

    private fun mergeAdjacentSpansToBlocks(spans: List<RawSpan>): List<PdfTextBlock> {
        if (spans.isEmpty()) return emptyList()
        val sorted = spans.sortedWith(
            Comparator { a, b ->
                val yTol = min(a.heightRatio, b.heightRatio) * 0.50f
                if (abs(a.yRatio - b.yRatio) <= yTol) {
                    a.xRatio.compareTo(b.xRatio)
                } else {
                    a.yRatio.compareTo(b.yRatio)
                }
            }
        )

        val blocks = mutableListOf<PdfTextBlock>()
        var curText = StringBuilder(sorted.first().text)
        var curX = sorted.first().xRatio
        var curY = sorted.first().yRatio
        var curRight = sorted.first().xRatio + sorted.first().widthRatio
        var curBottom = sorted.first().yRatio + sorted.first().heightRatio
        var curFont = sorted.first().fontSizeRatio
        var curBold = sorted.first().isBold

        fun flush() {
            val str = curText.toString().replace(Regex("[ \\t]+"), " ").trim()
            if (str.isNotEmpty()) {
                blocks.add(
                    PdfTextBlock(
                        originalText = str,
                        text = str,
                        xRatio = curX,
                        yRatio = curY,
                        widthRatio = (curRight - curX).coerceIn(0.02f, (0.99f - curX).coerceAtLeast(0.02f)),
                        heightRatio = (curBottom - curY).coerceIn(0.012f, 0.18f),
                        fontSizeRatio = curFont,
                        isBold = curBold
                    )
                )
            }
        }

        for (i in 1 until sorted.size) {
            val s = sorted[i]
            val curH = curBottom - curY
            val sameLine = abs(s.yRatio - curY) <= max(curH, s.heightRatio) * 0.48f
            val gap = s.xRatio - curRight
            val similarSize = abs(s.fontSizeRatio - curFont) <= curFont * 0.30f
            // Merge words on the same line, but keep table columns (wider gap) separate
            if (sameLine && similarSize && gap > -0.012f && gap < max(curFont * 1.45f, 0.022f)) {
                val needsSpace = gap > curFont * 0.14f &&
                    curText.isNotEmpty() && !curText.last().isWhitespace() &&
                    s.text.isNotEmpty() && !s.text.first().isWhitespace()
                if (needsSpace) curText.append(' ')
                curText.append(s.text)
                curRight = max(curRight, s.xRatio + s.widthRatio)
                curY = min(curY, s.yRatio)
                curBottom = max(curBottom, s.yRatio + s.heightRatio)
            } else {
                flush()
                curText = StringBuilder(s.text)
                curX = s.xRatio
                curY = s.yRatio
                curRight = s.xRatio + s.widthRatio
                curBottom = s.yRatio + s.heightRatio
                curFont = s.fontSizeRatio
                curBold = s.isBold
            }
        }
        flush()
        return blocks
    }
}
