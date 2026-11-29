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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class PdfEngine(private val context: Context) {

    data class PdfDraftPage(
        val kicker: String,
        val title: String,
        val paragraphs: List<String>,
        val footer: String = "AnyFiles Document Studio"
    )

    private data class Affine2D(
        val a: Float,
        val b: Float,
        val c: Float,
        val d: Float,
        val e: Float,
        val f: Float
    ) {
        fun multiply(other: Affine2D): Affine2D = Affine2D(
            a = a * other.a + b * other.c,
            b = a * other.b + b * other.d,
            c = c * other.a + d * other.c,
            d = c * other.b + d * other.d,
            e = e * other.a + f * other.c + other.e,
            f = e * other.b + f * other.d + other.f
        )

        companion object {
            val IDENTITY = Affine2D(1f, 0f, 0f, 1f, 0f, 0f)
            fun translate(tx: Float, ty: Float) = Affine2D(1f, 0f, 0f, 1f, tx, ty)
        }
    }

    private sealed interface PdfStreamToken {
        data class Num(val value: Float) : PdfStreamToken
        data class Name(val value: String) : PdfStreamToken
        data class Str(val text: String) : PdfStreamToken
        data class Arr(val items: List<PdfStreamToken>) : PdfStreamToken
        data class Op(val name: String) : PdfStreamToken
    }

    private data class RawTextRun(
        val text: String,
        val xRatio: Float,
        val yRatio: Float,
        val widthRatio: Float,
        val heightRatio: Float,
        val fontSizeRatio: Float,
        val isBold: Boolean
    )

    fun loadModel(uriString: String): PdfDocModel {
        val localFile = materializeToReadableFile(uriString)
        val pageSizes = mutableListOf<Pair<Float, Float>>()
        ParcelFileDescriptor.open(localFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        pageSizes.add(page.width.toFloat().coerceAtLeast(100f) to page.height.toFloat().coerceAtLeast(100f))
                    }
                }
            }
        }
        val pageCount = pageSizes.size.coerceAtLeast(1)
        val positionedBlocksPerPage = extractPositionedTextPerPage(localFile, pageSizes)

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
            val x = (block.xRatio * pageWidth).coerceIn(4f, pageWidth - 16f)
            val y = (block.yRatio * pageHeight).coerceIn(4f, pageHeight - 16f)
            val origW = (block.widthRatio * pageWidth).coerceAtLeast(24f)
            val origH = (block.heightRatio * pageHeight).coerceAtLeast(12f)
            val fontSize = (block.fontSizeRatio * pageWidth).coerceIn(7f, 44f)

            // Mask original PDF text region cleanly before writing updated vector text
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
                val availW = (pageWidth - x - 12f).toInt().coerceAtLeast(48)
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
     * Extracts positioned editable text blocks per page by interpreting PDF graphics & text matrices
     * (q/Q, cm, BT/ET, Tf, Tm, Td, TD, TL, T*, Tj, TJ) + /ToUnicode CMaps.
     * Scanned / image-only pages have no text operators and cleanly return an empty list.
     */
    private fun extractPositionedTextPerPage(
        file: File,
        pageSizes: List<Pair<Float, Float>>
    ): List<List<PdfTextBlock>> {
        return runCatching {
            val bytes = file.readBytes()
            val latin = String(bytes, Charsets.ISO_8859_1)
            val decodedStreams = mutableListOf<String>()
            val cmap = mutableMapOf<Int, String>()

            var pos = 0
            while (true) {
                val streamIdx = latin.indexOf("stream", pos)
                if (streamIdx < 0) break
                var dataStart = streamIdx + 6
                if (dataStart < bytes.size && bytes[dataStart] == '\r'.code.toByte()) dataStart++
                if (dataStart < bytes.size && bytes[dataStart] == '\n'.code.toByte()) dataStart++
                val endIdx = latin.indexOf("endstream", dataStart)
                if (endIdx < 0) break
                val rawSlice = bytes.copyOfRange(dataStart, endIdx)
                val headerSlice = latin.substring((streamIdx - 240).coerceAtLeast(0), streamIdx)
                val decoded = if (headerSlice.contains("FlateDecode")) {
                    inflateBestEffort(rawSlice)
                } else {
                    String(rawSlice, Charsets.ISO_8859_1)
                }
                if (decoded.contains("beginbfchar") || decoded.contains("beginbfrange")) {
                    parseToUnicodeCMap(decoded, cmap)
                } else if (decoded.contains("BT") && (decoded.contains("Tj") || decoded.contains("TJ"))) {
                    decodedStreams.add(decoded)
                }
                pos = endIdx + 9
            }

            decodedStreams.mapIndexedNotNull { streamIdx, stream ->
                val (pageW, pageH) = pageSizes.getOrElse(streamIdx) { 595f to 842f }
                val runs = parsePositionedRuns(stream, cmap, pageW, pageH)
                if (runs.isEmpty()) null else groupRunsIntoEditableBlocks(runs)
            }
        }.getOrDefault(emptyList())
    }

    private fun parsePositionedRuns(
        streamText: String,
        cmap: Map<Int, String>,
        pageWidthPt: Float,
        pageHeightPt: Float
    ): List<RawTextRun> {
        val tokens = tokenizeContentStream(streamText, cmap)
        val runs = mutableListOf<RawTextRun>()
        val ctmStack = ArrayDeque<Affine2D>()
        var ctm = Affine2D.IDENTITY
        var tm = Affine2D.IDENTITY
        var tlm = Affine2D.IDENTITY
        var fontSize = 12f
        var leading = 14f
        var isBold = false
        val operands = mutableListOf<PdfStreamToken>()

        fun emitRun(rawStr: String, extraKerningWidth: Float = 0f) {
            val cleaned = rawStr.replace('\u0000', ' ')
            if (cleaned.isBlank()) return
            val m = tm.multiply(ctm)
            val effFontY = hypot(m.c * fontSize, m.d * fontSize)
            val effFontX = hypot(m.a * fontSize, m.b * fontSize)
            val effFontPt = (if (effFontY > 1f) effFontY else effFontX).coerceIn(6f, 68f)

            val baselineX = m.e
            val topBaselineY = pageHeightPt - m.f
            val rawXRatio = baselineX / pageWidthPt
            val rawTopYRatio = (topBaselineY - effFontPt * 0.90f) / pageHeightPt

            // Skip wildly out-of-bounds hidden clipping text
            if (rawXRatio < -0.25f || rawXRatio > 1.25f || rawTopYRatio < -0.2f || rawTopYRatio > 1.2f) {
                return
            }

            val estWidthPt = (cleaned.length * effFontPt * 0.53f + extraKerningWidth).coerceAtLeast(effFontPt * 0.8f)
            val xRatio = rawXRatio.coerceIn(0.01f, 0.94f)
            val yRatio = rawTopYRatio.coerceIn(0.01f, 0.96f)
            val heightRatio = ((effFontPt * 1.32f) / pageHeightPt).coerceIn(0.018f, 0.14f)
            val widthRatio = (estWidthPt / pageWidthPt).coerceIn(0.025f, (0.98f - xRatio).coerceAtLeast(0.04f))
            val fontSizeRatio = (effFontPt / pageWidthPt).coerceIn(0.013f, 0.085f)

            runs.add(
                RawTextRun(
                    text = cleaned,
                    xRatio = xRatio,
                    yRatio = yRatio,
                    widthRatio = widthRatio,
                    heightRatio = heightRatio,
                    fontSizeRatio = fontSizeRatio,
                    isBold = isBold
                )
            )
            // Advance text matrix cursor horizontally for consecutive Tj operators
            val localAdvance = (cleaned.length * fontSize * 0.53f)
            tm = Affine2D.translate(localAdvance, 0f).multiply(tm)
        }

        fun popNumbers(count: Int): FloatArray? {
            if (operands.size < count) return null
            val out = FloatArray(count)
            val start = operands.size - count
            for (k in 0 until count) {
                val tok = operands[start + k]
                if (tok !is PdfStreamToken.Num) return null
                out[k] = tok.value
            }
            return out
        }

        for (token in tokens) {
            if (token !is PdfStreamToken.Op) {
                operands.add(token)
                continue
            }
            when (token.name) {
                "q" -> ctmStack.addLast(ctm)
                "Q" -> if (ctmStack.isNotEmpty()) ctm = ctmStack.removeLast()
                "cm" -> {
                    popNumbers(6)?.let { n ->
                        ctm = Affine2D(n[0], n[1], n[2], n[3], n[4], n[5]).multiply(ctm)
                    }
                }
                "BT" -> {
                    tm = Affine2D.IDENTITY
                    tlm = Affine2D.IDENTITY
                }
                "ET" -> Unit
                "Tf" -> {
                    val sz = (operands.lastOrNull() as? PdfStreamToken.Num)?.value
                    val fontName = (operands.getOrNull(operands.size - 2) as? PdfStreamToken.Name)?.value.orEmpty()
                    if (sz != null && abs(sz) > 0.1f) fontSize = abs(sz)
                    isBold = fontName.contains("bold", ignoreCase = true) || fontName.contains("heavy", ignoreCase = true)
                }
                "TL" -> {
                    (operands.lastOrNull() as? PdfStreamToken.Num)?.value?.let { leading = it }
                }
                "Tm" -> {
                    popNumbers(6)?.let { n ->
                        tm = Affine2D(n[0], n[1], n[2], n[3], n[4], n[5])
                        tlm = tm
                    }
                }
                "Td" -> {
                    popNumbers(2)?.let { n ->
                        tlm = Affine2D.translate(n[0], n[1]).multiply(tlm)
                        tm = tlm
                    }
                }
                "TD" -> {
                    popNumbers(2)?.let { n ->
                        leading = -n[1]
                        tlm = Affine2D.translate(n[0], n[1]).multiply(tlm)
                        tm = tlm
                    }
                }
                "T*" -> {
                    tlm = Affine2D.translate(0f, -leading).multiply(tlm)
                    tm = tlm
                }
                "Tj" -> {
                    val str = (operands.lastOrNull() as? PdfStreamToken.Str)?.text
                    if (str != null) emitRun(str)
                }
                "'" -> {
                    tlm = Affine2D.translate(0f, -leading).multiply(tlm)
                    tm = tlm
                    val str = (operands.lastOrNull() as? PdfStreamToken.Str)?.text
                    if (str != null) emitRun(str)
                }
                "\"" -> {
                    tlm = Affine2D.translate(0f, -leading).multiply(tlm)
                    tm = tlm
                    val str = (operands.lastOrNull() as? PdfStreamToken.Str)?.text
                    if (str != null) emitRun(str)
                }
                "TJ" -> {
                    val arr = operands.lastOrNull() as? PdfStreamToken.Arr
                    if (arr != null) {
                        val sb = StringBuilder()
                        var extraKerning = 0f
                        for (item in arr.items) {
                            when (item) {
                                is PdfStreamToken.Str -> sb.append(item.text)
                                is PdfStreamToken.Num -> {
                                    // Negative adjustment in TJ shifts right; large negative values indicate spaces
                                    if (item.value <= -175f && sb.isNotEmpty() && !sb.last().isWhitespace()) {
                                        sb.append(' ')
                                    }
                                    extraKerning += (-item.value / 1000f) * fontSize
                                }
                                else -> Unit
                            }
                        }
                        if (sb.isNotEmpty()) emitRun(sb.toString(), extraKerning.coerceAtLeast(0f))
                    }
                }
            }
            operands.clear()
        }
        return runs
    }

    private fun groupRunsIntoEditableBlocks(runs: List<RawTextRun>): List<PdfTextBlock> {
        if (runs.isEmpty()) return emptyList()
        // Sort by visual row top-to-bottom, then left-to-right
        val sorted = runs.sortedWith(
            Comparator { a, b ->
                val yTol = min(a.heightRatio, b.heightRatio) * 0.55f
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
        var curHeight = sorted.first().heightRatio
        var curFontRatio = sorted.first().fontSizeRatio
        var curBold = sorted.first().isBold

        fun flush() {
            val finalStr = curText.toString().replace(Regex("[ \\t]+"), " ").trim()
            if (finalStr.isNotEmpty()) {
                val widthR = (curRight - curX).coerceIn(0.05f, (0.98f - curX).coerceAtLeast(0.06f))
                blocks.add(
                    PdfTextBlock(
                        originalText = finalStr,
                        text = finalStr,
                        xRatio = curX,
                        yRatio = curY,
                        widthRatio = widthR,
                        heightRatio = curHeight,
                        fontSizeRatio = curFontRatio,
                        isBold = curBold
                    )
                )
            }
        }

        for (idx in 1 until sorted.size) {
            val r = sorted[idx]
            val sameLine = abs(r.yRatio - curY) <= max(curHeight, r.heightRatio) * 0.55f
            val gap = r.xRatio - curRight
            val similarSize = abs(r.fontSizeRatio - curFontRatio) <= curFontRatio * 0.45f
            if (sameLine && similarSize && gap > -0.04f && gap < 0.14f) {
                val needsSpace = gap > curFontRatio * 0.18f &&
                    curText.isNotEmpty() && !curText.last().isWhitespace() &&
                    r.text.isNotEmpty() && !r.text.first().isWhitespace()
                if (needsSpace) curText.append(' ')
                curText.append(r.text)
                curRight = max(curRight, r.xRatio + r.widthRatio)
                curHeight = max(curHeight, r.heightRatio)
                curY = min(curY, r.yRatio)
            } else {
                flush()
                curText = StringBuilder(r.text)
                curX = r.xRatio
                curY = r.yRatio
                curRight = r.xRatio + r.widthRatio
                curHeight = r.heightRatio
                curFontRatio = r.fontSizeRatio
                curBold = r.isBold
            }
        }
        flush()
        return blocks
    }

    private fun tokenizeContentStream(stream: String, cmap: Map<Int, String>): List<PdfStreamToken> {
        val out = mutableListOf<PdfStreamToken>()
        val n = stream.length
        var i = 0

        fun readLiteralString(): String {
            i++ // skip '('
            var depth = 1
            val sb = StringBuilder()
            while (i < n && depth > 0) {
                val c = stream[i]
                if (c == '\\' && i + 1 < n) {
                    val next = stream[i + 1]
                    when (next) {
                        'n' -> sb.append('\n')
                        'r' -> sb.append(' ')
                        't' -> sb.append(' ')
                        '(', ')', '\\' -> sb.append(next)
                        in '0'..'7' -> {
                            val octEnd = (i + 4).coerceAtMost(n)
                            val oct = stream.substring(i + 1, octEnd).takeWhile { it in '0'..'7' }
                            val code = oct.toIntOrNull(8)
                            if (code != null && code in 32..126) sb.append(code.toChar())
                            i += 1 + oct.length
                            continue
                        }
                        else -> sb.append(next)
                    }
                    i += 2
                    continue
                } else if (c == '(') {
                    depth++
                    sb.append(c)
                } else if (c == ')') {
                    depth--
                    if (depth > 0) sb.append(c)
                } else if (c.code in 32..255) {
                    sb.append(c)
                }
                i++
            }
            return sb.toString()
        }

        fun readHexString(): String {
            val end = stream.indexOf('>', i + 1)
            return if (end > i) {
                val hex = stream.substring(i + 1, end).filter { !it.isWhitespace() }
                i = end + 1
                decodePdfHexString(hex, cmap)
            } else {
                i++
                ""
            }
        }

        fun readSingleToken(): PdfStreamToken? {
            while (i < n) {
                val c = stream[i]
                if (c.isWhitespace()) {
                    i++
                } else if (c == '%') {
                    while (i < n && stream[i] != '\n' && stream[i] != '\r') i++
                } else {
                    break
                }
            }
            if (i >= n) return null
            val ch = stream[i]
            return when {
                ch == '(' -> PdfStreamToken.Str(readLiteralString())
                ch == '<' && i + 1 < n && stream[i + 1] == '<' -> {
                    // Skip dictionary << ... >>
                    i += 2
                    var depth = 1
                    while (i + 1 < n && depth > 0) {
                        if (stream[i] == '<' && stream[i + 1] == '<') {
                            depth++; i += 2
                        } else if (stream[i] == '>' && stream[i + 1] == '>') {
                            depth--; i += 2
                        } else {
                            i++
                        }
                    }
                    PdfStreamToken.Name("dict")
                }
                ch == '<' -> PdfStreamToken.Str(readHexString())
                ch == '[' -> {
                    i++
                    val items = mutableListOf<PdfStreamToken>()
                    while (i < n) {
                        while (i < n && stream[i].isWhitespace()) i++
                        if (i >= n) break
                        if (stream[i] == ']') {
                            i++
                            break
                        }
                        readSingleToken()?.let { items.add(it) }
                    }
                    PdfStreamToken.Arr(items)
                }
                ch == ']' -> {
                    i++
                    null
                }
                ch == '/' -> {
                    i++
                    val start = i
                    while (i < n && !isPdfDelimiter(stream[i])) i++
                    PdfStreamToken.Name(stream.substring(start, i))
                }
                else -> {
                    val start = i
                    while (i < n && !isPdfDelimiter(stream[i])) i++
                    val word = stream.substring(start, i)
                    if (word.isEmpty()) {
                        i++
                        null
                    } else {
                        word.toFloatOrNull()?.let { PdfStreamToken.Num(it) } ?: PdfStreamToken.Op(word)
                    }
                }
            }
        }

        while (i < n) {
            readSingleToken()?.let { out.add(it) }
        }
        return out
    }

    private fun isPdfDelimiter(c: Char): Boolean {
        return c.isWhitespace() || c == '(' || c == ')' || c == '<' || c == '>' ||
            c == '[' || c == ']' || c == '{' || c == '}' || c == '/' || c == '%'
    }

    private fun parseToUnicodeCMap(cmapText: String, target: MutableMap<Int, String>) {
        val bfCharRegex = Regex("beginbfchar(.*?)endbfchar", RegexOption.DOT_MATCHES_ALL)
        val hexPairRegex = Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>")
        bfCharRegex.findAll(cmapText).forEach { block ->
            hexPairRegex.findAll(block.groupValues[1]).forEach { pair ->
                val src = pair.groupValues[1].toIntOrNull(16) ?: return@forEach
                val dst = hexToUnicodeString(pair.groupValues[2])
                if (dst.isNotEmpty()) target[src] = dst
            }
        }
        val bfRangeRegex = Regex("beginbfrange(.*?)endbfrange", RegexOption.DOT_MATCHES_ALL)
        val rangeTripleRegex = Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>")
        bfRangeRegex.findAll(cmapText).forEach { block ->
            rangeTripleRegex.findAll(block.groupValues[1]).forEach { triple ->
                val start = triple.groupValues[1].toIntOrNull(16) ?: return@forEach
                val end = triple.groupValues[2].toIntOrNull(16) ?: return@forEach
                val dstStart = triple.groupValues[3].toIntOrNull(16) ?: return@forEach
                val count = (end - start).coerceIn(0, 512)
                for (offset in 0..count) {
                    val codePoint = dstStart + offset
                    if (codePoint in 32..0xFFFF) {
                        target[start + offset] = codePoint.toChar().toString()
                    }
                }
            }
        }
    }

    private fun hexToUnicodeString(hex: String): String {
        val clean = hex.trim()
        if (clean.length < 2) return ""
        return if (clean.length >= 4 && clean.length % 4 == 0) {
            val sb = StringBuilder()
            var i = 0
            while (i + 3 < clean.length) {
                val cp = clean.substring(i, i + 4).toIntOrNull(16)
                if (cp != null && cp in 32..0xFFFD) sb.append(cp.toChar())
                i += 4
            }
            sb.toString()
        } else {
            val cp = clean.toIntOrNull(16)
            if (cp != null && cp in 32..0xFFFD) cp.toChar().toString() else ""
        }
    }

    private fun inflateBestEffort(compressed: ByteArray): String {
        return runCatching {
            val inflater = Inflater()
            inflater.setInput(compressed)
            val baos = ByteArrayOutputStream()
            val buffer = ByteArray(2048)
            var guard = 0
            while (!inflater.finished() && guard < 250) {
                val count = inflater.inflate(buffer)
                if (count <= 0) break
                baos.write(buffer, 0, count)
                guard++
            }
            inflater.end()
            String(baos.toByteArray(), Charsets.ISO_8859_1)
        }.getOrDefault("")
    }

    private fun decodePdfHexString(hex: String, cmap: Map<Int, String>): String {
        if (hex.length < 2 || hex.length % 2 != 0) return ""
        if (cmap.isNotEmpty() && hex.length % 4 == 0) {
            val mapped = StringBuilder()
            var hits = 0
            var j = 0
            while (j + 3 < hex.length) {
                val gid = hex.substring(j, j + 4).toIntOrNull(16)
                val resolved = gid?.let { cmap[it] }
                if (resolved != null) {
                    mapped.append(resolved)
                    hits++
                }
                j += 4
            }
            if (hits > 0) return mapped.toString()
        }
        if (cmap.isNotEmpty()) {
            val mapped1 = StringBuilder()
            var hits = 0
            var j = 0
            while (j + 1 < hex.length) {
                val gid = hex.substring(j, j + 2).toIntOrNull(16)
                val resolved = gid?.let { cmap[it] }
                if (resolved != null) {
                    mapped1.append(resolved)
                    hits++
                }
                j += 2
            }
            if (hits > 0) return mapped1.toString()
        }

        val bytes = ByteArray(hex.length / 2)
        for (idx in bytes.indices) {
            val byteVal = hex.substring(idx * 2, idx * 2 + 2).toIntOrNull(16) ?: return ""
            bytes[idx] = byteVal.toByte()
        }
        val sb = StringBuilder()
        if (bytes.size >= 4 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            var j = 2
            while (j + 1 < bytes.size) {
                val code = ((bytes[j].toInt() and 0xFF) shl 8) or (bytes[j + 1].toInt() and 0xFF)
                if (code in 32..126 || code == 10) sb.append(code.toChar())
                j += 2
            }
        } else {
            val zeroEvenCount = (0 until bytes.size step 2).count { bytes[it] == 0.toByte() }
            if (bytes.size >= 4 && zeroEvenCount >= bytes.size / 3) {
                var j = 0
                while (j + 1 < bytes.size) {
                    val code = ((bytes[j].toInt() and 0xFF) shl 8) or (bytes[j + 1].toInt() and 0xFF)
                    if (code in 32..126) sb.append(code.toChar())
                    j += 2
                }
            } else {
                for (b in bytes) {
                    val v = b.toInt() and 0xFF
                    if (v in 32..126) sb.append(v.toChar())
                }
            }
        }
        return sb.toString()
    }
}
