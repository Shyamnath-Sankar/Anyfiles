package com.example.engine

import android.util.Xml
import com.example.data.model.DocBlock
import com.example.data.model.DocTextAlign
import com.example.data.model.DocTextRun
import com.example.data.model.DocxDocModel
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipOutputStream

object DocxEngine {

    private data class StyleDef(
        val id: String,
        val name: String = "",
        val basedOn: String? = null,
        val outlineLevel: Int? = null, // 0 = H1, 1 = H2, 2 = H3
        val alignment: DocTextAlign? = null,
        val isBold: Boolean? = null,
        val isItalic: Boolean? = null,
        val isUnderline: Boolean? = null,
        val colorHex: String? = null,
        val fontSizeHalfPt: Int? = null
    )

    private data class ResolvedStyle(
        val headingLevel: Int? = null,
        val isListStyle: Boolean = false,
        val alignment: DocTextAlign = DocTextAlign.START,
        val isBold: Boolean = false,
        val isItalic: Boolean = false,
        val isUnderline: Boolean = false,
        val colorHex: String? = null
    )

    private data class NumberingInfo(
        val numIdToAbstract: Map<String, String> = emptyMap(),
        val abstractLevelFmt: Map<Pair<String, Int>, String> = emptyMap()
    ) {
        fun formatFor(numId: String?, ilvl: Int): String? {
            if (numId == null) return null
            val absId = numIdToAbstract[numId] ?: return null
            return abstractLevelFmt[absId to ilvl]
        }
    }

    private val SKIP_SUBTREE_TAGS = setOf(
        "del", "delText", "moveFrom", "instrText", "fldChar", "Fallback", "pict"
    )

    fun parse(inputStream: InputStream): DocxDocModel {
        val entries = readZipEntries(inputStream)
        val docBytes = entries["word/document.xml"]
            ?: return DocxDocModel(blocks = listOf(DocBlock.Paragraph(text = "")))

        val rawStyles = entries["word/styles.xml"]?.let { parseStylesXml(it) } ?: emptyMap()
        val numbering = entries["word/numbering.xml"]?.let { parseNumberingXml(it) } ?: NumberingInfo()
        val blocks = parseDocumentXml(docBytes, rawStyles, numbering)
        return DocxDocModel(
            blocks = blocks.ifEmpty { listOf(DocBlock.Paragraph(text = "")) }
        )
    }

    fun write(model: DocxDocModel, outputStream: OutputStream) {
        val blocks = model.blocks.ifEmpty { listOf(DocBlock.Paragraph(text = "")) }
        ZipOutputStream(outputStream).use { zip ->
            writeZipText(zip, "[Content_Types].xml", CONTENT_TYPES_XML)
            writeZipText(zip, "_rels/.rels", ROOT_RELS_XML)
            writeZipText(zip, "word/_rels/document.xml.rels", DOC_RELS_XML)
            writeZipText(zip, "word/styles.xml", STYLES_XML)
            writeZipText(zip, "word/numbering.xml", NUMBERING_XML)
            writeZipText(zip, "word/document.xml", buildDocumentXml(blocks))
        }
    }

    private fun parseStylesXml(bytes: ByteArray): Map<String, StyleDef> {
        val map = mutableMapOf<String, StyleDef>()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }

        var currentId: String? = null
        var currentName = ""
        var currentBasedOn: String? = null
        var currentOutline: Int? = null
        var currentAlign: DocTextAlign? = null
        var currentBold: Boolean? = null
        var currentItalic: Boolean? = null
        var currentUnderline: Boolean? = null
        var currentColor: String? = null
        var currentSz: Int? = null
        var inRPr = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "style" -> {
                        val type = attrVal(parser, "type")
                        if (type == null || type == "paragraph") {
                            currentId = attrVal(parser, "styleId")
                            currentName = ""
                            currentBasedOn = null
                            currentOutline = null
                            currentAlign = null
                            currentBold = null
                            currentItalic = null
                            currentUnderline = null
                            currentColor = null
                            currentSz = null
                        } else {
                            currentId = null
                        }
                    }
                    "name" -> if (currentId != null) currentName = attrVal(parser, "val").orEmpty()
                    "basedOn" -> if (currentId != null) currentBasedOn = attrVal(parser, "val")
                    "outlineLvl" -> if (currentId != null) currentOutline = attrVal(parser, "val")?.toIntOrNull()
                    "jc" -> if (currentId != null) currentAlign = parseAlignment(attrVal(parser, "val"))
                    "rPr" -> if (currentId != null) inRPr = true
                    "b" -> if (currentId != null && inRPr) currentBold = parseToggleVal(attrVal(parser, "val"))
                    "i" -> if (currentId != null && inRPr) currentItalic = parseToggleVal(attrVal(parser, "val"))
                    "u" -> if (currentId != null && inRPr) {
                        val v = attrVal(parser, "val")
                        currentUnderline = v == null || !v.equals("none", ignoreCase = true)
                    }
                    "color" -> if (currentId != null && inRPr) currentColor = parseHexColor(attrVal(parser, "val"))
                    "sz" -> if (currentId != null && inRPr) currentSz = attrVal(parser, "val")?.toIntOrNull()
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "rPr" -> inRPr = false
                    "style" -> {
                        currentId?.let { id ->
                            map[id] = StyleDef(
                                id = id,
                                name = currentName,
                                basedOn = currentBasedOn,
                                outlineLevel = currentOutline,
                                alignment = currentAlign,
                                isBold = currentBold,
                                isItalic = currentItalic,
                                isUnderline = currentUnderline,
                                colorHex = currentColor,
                                fontSizeHalfPt = currentSz
                            )
                        }
                        currentId = null
                        inRPr = false
                    }
                }
            }
            event = parser.next()
        }
        return map
    }

    private fun resolveStyle(styleId: String?, styles: Map<String, StyleDef>): ResolvedStyle {
        if (styleId.isNullOrBlank()) return ResolvedStyle()
        val chain = mutableListOf<StyleDef>()
        val visited = mutableSetOf<String>()
        var cursor: String? = styleId
        while (cursor != null && visited.add(cursor) && chain.size < 10) {
            val def = styles[cursor] ?: break
            chain.add(def)
            cursor = def.basedOn
        }

        // Check outline level first (most reliable across localized Word & Google Docs!)
        val outlineLvl = chain.firstNotNullOfOrNull { it.outlineLevel }
        var headingLevel = when {
            outlineLvl != null && outlineLvl in 0..2 -> outlineLvl + 1
            outlineLvl != null && outlineLvl in 3..5 -> 3
            else -> null
        }

        val combinedNames = (listOf(styleId) + chain.flatMap { listOf(it.id, it.name) })
            .map { it.lowercase(Locale.US).trim() }

        if (headingLevel == null) {
            headingLevel = when {
                combinedNames.any { it == "title" || it == "heading 1" || it == "heading1" || it == "1" } -> 1
                combinedNames.any { it == "subtitle" || it == "heading 2" || it == "heading2" || it == "2" } -> 2
                combinedNames.any { it.startsWith("heading") || it == "3" } -> 3
                else -> null
            }
        }

        val isList = combinedNames.any { it.contains("list") || it.contains("bullet") }
        val alignment = chain.firstNotNullOfOrNull { it.alignment } ?: DocTextAlign.START
        val isBold = chain.firstNotNullOfOrNull { it.isBold } ?: false
        val isItalic = chain.firstNotNullOfOrNull { it.isItalic } ?: false
        val isUnderline = chain.firstNotNullOfOrNull { it.isUnderline } ?: false
        val colorHex = chain.firstNotNullOfOrNull { it.colorHex }

        return ResolvedStyle(
            headingLevel = headingLevel,
            isListStyle = isList,
            alignment = alignment,
            isBold = isBold,
            isItalic = isItalic,
            isUnderline = isUnderline,
            colorHex = colorHex
        )
    }

    private fun parseNumberingXml(bytes: ByteArray): NumberingInfo {
        val numIdToAbstract = mutableMapOf<String, String>()
        val abstractLevelFmt = mutableMapOf<Pair<String, Int>, String>()

        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }

        var currentAbstractId: String? = null
        var currentIlvl: Int? = null
        var currentNumId: String? = null

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "abstractNum" -> currentAbstractId = attrVal(parser, "abstractNumId")
                    "lvl" -> if (currentAbstractId != null) {
                        currentIlvl = attrVal(parser, "ilvl")?.toIntOrNull()
                    }
                    "numFmt" -> {
                        val absId = currentAbstractId
                        val lvl = currentIlvl
                        val fmt = attrVal(parser, "val")
                        if (absId != null && lvl != null && !fmt.isNullOrBlank()) {
                            abstractLevelFmt[absId to lvl] = fmt
                        }
                    }
                    "num" -> currentNumId = attrVal(parser, "numId")
                    "abstractNumId" -> {
                        val nId = currentNumId
                        val absVal = attrVal(parser, "val")
                        if (nId != null && !absVal.isNullOrBlank()) {
                            numIdToAbstract[nId] = absVal
                        }
                    }
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "lvl" -> currentIlvl = null
                    "abstractNum" -> currentAbstractId = null
                    "num" -> currentNumId = null
                }
            }
            event = parser.next()
        }
        return NumberingInfo(numIdToAbstract, abstractLevelFmt)
    }

    private fun parseDocumentXml(
        bytes: ByteArray,
        styles: Map<String, StyleDef>,
        numbering: NumberingInfo
    ): List<DocBlock> {
        val blocks = mutableListOf<DocBlock>()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }

        var skipDepth = 0

        // Table tracking (supports arbitrarily nested tables cleanly without breaking outer table!)
        var tableDepth = 0
        val tableRows = mutableListOf<List<String>>()
        var currentTableRow = mutableListOf<String>()
        var inOuterCell = false
        var cellGridSpan = 1
        var tableHasHeader = false
        var cellParagraphStarted = false
        val cellText = StringBuilder()

        // Paragraph & Run tracking (strictly per-run formatting so 1 bold word never bleeds!)
        var inParagraph = false
        var inPPr = false
        var inNumPr = false
        var pStyle: String? = null
        var pAlign: DocTextAlign? = null
        var hasNumPr = false
        var numId: String? = null
        var ilvl = 0

        var inRun = false
        var inRunPr = false
        var inRunText = false
        var runBold: Boolean? = null
        var runItalic: Boolean? = null
        var runUnderline: Boolean? = null
        var runColor: String? = null
        val runTextBuf = StringBuilder()
        val paragraphRuns = mutableListOf<DocTextRun>()

        // List numbering counters per (numId, ilvl)
        val listCounters = mutableMapOf<Pair<String, Int>, Int>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name
                    if (skipDepth > 0) {
                        skipDepth++
                    } else if (tag in SKIP_SUBTREE_TAGS) {
                        skipDepth = 1
                    } else {
                        when (tag) {
                            "tbl" -> {
                                tableDepth++
                                if (tableDepth == 1) {
                                    tableRows.clear()
                                    tableHasHeader = false
                                }
                            }
                            "tr" -> if (tableDepth == 1) {
                                currentTableRow = mutableListOf()
                            } else if (tableDepth > 1 && inOuterCell && cellText.isNotEmpty() && !cellText.endsWith("\n")) {
                                cellText.append("\n")
                            }
                            "tblHeader" -> if (tableDepth == 1) {
                                tableHasHeader = true
                            }
                            "tc" -> if (tableDepth == 1) {
                                inOuterCell = true
                                cellGridSpan = 1
                                cellParagraphStarted = false
                                cellText.setLength(0)
                            } else if (tableDepth > 1 && inOuterCell && cellText.isNotEmpty() && !cellText.endsWith("\n")) {
                                cellText.append(" | ")
                            }
                            "gridSpan" -> if (tableDepth == 1 && inOuterCell) {
                                cellGridSpan = attrVal(parser, "val")?.toIntOrNull()?.coerceIn(1, 20) ?: 1
                            }
                            "p" -> {
                                if (tableDepth == 0) {
                                    inParagraph = true
                                    inPPr = false
                                    inNumPr = false
                                    pStyle = null
                                    pAlign = null
                                    hasNumPr = false
                                    numId = null
                                    ilvl = 0
                                    paragraphRuns.clear()
                                } else if (inOuterCell) {
                                    if (cellParagraphStarted && cellText.isNotEmpty() && !cellText.endsWith("\n")) {
                                        cellText.append("\n")
                                    }
                                    cellParagraphStarted = true
                                }
                            }
                            "pPr" -> if (inParagraph && tableDepth == 0) inPPr = true
                            "pStyle" -> if (inPPr) pStyle = attrVal(parser, "val")
                            "jc" -> if (inPPr) pAlign = parseAlignment(attrVal(parser, "val"))
                            "numPr" -> if (inPPr) {
                                hasNumPr = true
                                inNumPr = true
                            }
                            "numId" -> if (inNumPr) numId = attrVal(parser, "val")
                            "ilvl" -> if (inNumPr) ilvl = attrVal(parser, "val")?.toIntOrNull()?.coerceIn(0, 4) ?: 0
                            "r" -> {
                                inRun = true
                                inRunPr = false
                                runBold = null
                                runItalic = null
                                runUnderline = null
                                runColor = null
                                runTextBuf.setLength(0)
                            }
                            "rPr" -> if (inRun && !inPPr) inRunPr = true
                            "b" -> if (inRunPr) runBold = parseToggleVal(attrVal(parser, "val"))
                            "i" -> if (inRunPr) runItalic = parseToggleVal(attrVal(parser, "val"))
                            "u" -> if (inRunPr) {
                                val v = attrVal(parser, "val")
                                runUnderline = v == null || !v.equals("none", ignoreCase = true)
                            }
                            "color" -> if (inRunPr) runColor = parseHexColor(attrVal(parser, "val"))
                            "t" -> if (inRun) inRunText = true
                            "tab" -> if (inRun) {
                                if (tableDepth > 0 && inOuterCell) cellText.append("  ")
                                else if (inParagraph) runTextBuf.append("  ")
                            }
                            "br", "cr" -> if (inRun) {
                                if (tableDepth > 0 && inOuterCell) cellText.append("\n")
                                else if (inParagraph) runTextBuf.append("\n")
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (skipDepth == 0 && inRun && inRunText) {
                        val txt = parser.text.orEmpty()
                        if (tableDepth > 0 && inOuterCell) {
                            cellText.append(txt)
                        } else if (inParagraph && tableDepth == 0) {
                            runTextBuf.append(txt)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name
                    if (skipDepth > 0) {
                        skipDepth--
                    } else {
                        when (tag) {
                            "t" -> inRunText = false
                            "rPr" -> inRunPr = false
                            "numPr" -> inNumPr = false
                            "pPr" -> inPPr = false
                            "r" -> {
                                if (inRun && inParagraph && tableDepth == 0 && runTextBuf.isNotEmpty()) {
                                    val resolvedStyle = resolveStyle(pStyle, styles)
                                    val b = runBold ?: resolvedStyle.isBold
                                    val it = runItalic ?: resolvedStyle.isItalic
                                    val u = runUnderline ?: resolvedStyle.isUnderline
                                    val col = runColor ?: resolvedStyle.colorHex
                                    appendMergedRun(
                                        paragraphRuns,
                                        DocTextRun(
                                            text = runTextBuf.toString(),
                                            isBold = b,
                                            isItalic = it,
                                            isUnderline = u,
                                            colorHex = col
                                        )
                                    )
                                }
                                inRun = false
                                inRunPr = false
                                inRunText = false
                                runTextBuf.setLength(0)
                            }
                            "p" -> if (inParagraph && tableDepth == 0) {
                                inParagraph = false
                                val fullText = paragraphRuns.joinToString("") { it.text }
                                if (fullText.isNotBlank()) {
                                    val resolved = resolveStyle(pStyle, styles)
                                    val alignment = pAlign ?: resolved.alignment
                                    val nonBlankRuns = paragraphRuns.filter { it.text.isNotBlank() }
                                    val allBold = nonBlankRuns.isNotEmpty() && nonBlankRuns.all { it.isBold }
                                    val allItalic = nonBlankRuns.isNotEmpty() && nonBlankRuns.all { it.isItalic }
                                    val allUnderline = nonBlankRuns.isNotEmpty() && nonBlankRuns.all { it.isUnderline }

                                    val block: DocBlock = when {
                                        resolved.headingLevel != null -> {
                                            DocBlock.Heading(
                                                level = resolved.headingLevel,
                                                text = fullText.trim(),
                                                alignment = alignment
                                            )
                                        }
                                        (hasNumPr && numId != "0") || resolved.isListStyle -> {
                                            val marker = computeListMarker(numId, ilvl, numbering, listCounters)
                                            DocBlock.BulletItem(
                                                text = fullText.trim(),
                                                isBold = allBold,
                                                runs = trimEdgeRuns(paragraphRuns),
                                                indentLevel = ilvl,
                                                listMarker = marker
                                            )
                                        }
                                        else -> {
                                            DocBlock.Paragraph(
                                                text = fullText,
                                                isBold = allBold,
                                                isItalic = allItalic,
                                                isUnderline = allUnderline,
                                                runs = paragraphRuns.toList(),
                                                alignment = alignment
                                            )
                                        }
                                    }
                                    blocks.add(block)
                                }
                            }
                            "tc" -> if (tableDepth == 1 && inOuterCell) {
                                inOuterCell = false
                                currentTableRow.add(cellText.toString().trim())
                                // Preserve horizontal merge column offsets cleanly so subsequent columns never shift left
                                if (cellGridSpan > 1) {
                                    repeat(cellGridSpan - 1) { currentTableRow.add("") }
                                }
                            }
                            "tr" -> if (tableDepth == 1 && currentTableRow.isNotEmpty()) {
                                tableRows.add(currentTableRow.toList())
                            }
                            "tbl" -> {
                                if (tableDepth == 1 && tableRows.isNotEmpty()) {
                                    val maxCols = tableRows.maxOf { it.size }.coerceAtLeast(1)
                                    val padded = tableRows.map { r ->
                                        if (r.size < maxCols) r + List(maxCols - r.size) { "" } else r
                                    }
                                    blocks.add(
                                        DocBlock.TableBlock(
                                            rows = padded,
                                            hasHeaderRow = tableHasHeader || padded.size > 1
                                        )
                                    )
                                }
                                tableDepth = (tableDepth - 1).coerceAtLeast(0)
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return blocks
    }

    private fun appendMergedRun(target: MutableList<DocTextRun>, next: DocTextRun) {
        val last = target.lastOrNull()
        if (last != null &&
            last.isBold == next.isBold &&
            last.isItalic == next.isItalic &&
            last.isUnderline == next.isUnderline &&
            last.colorHex == next.colorHex
        ) {
            target[target.lastIndex] = last.copy(text = last.text + next.text)
        } else {
            target.add(next)
        }
    }

    private fun trimEdgeRuns(runs: List<DocTextRun>): List<DocTextRun> {
        if (runs.isEmpty()) return emptyList()
        val list = runs.toMutableList()
        val firstTrimmed = list.first().text.trimStart()
        list[0] = list.first().copy(text = firstTrimmed)
        val lastTrimmed = list.last().text.trimEnd()
        list[list.lastIndex] = list.last().copy(text = lastTrimmed)
        return list.filter { it.text.isNotEmpty() }
    }

    private fun computeListMarker(
        numId: String?,
        ilvl: Int,
        numbering: NumberingInfo,
        counters: MutableMap<Pair<String, Int>, Int>
    ): String {
        val fmt = numbering.formatFor(numId, ilvl)?.lowercase(Locale.US) ?: "bullet"
        if (fmt == "bullet" || fmt == "none" || numId == null) {
            return when (ilvl) {
                0 -> "•"
                1 -> "◦"
                else -> "▪"
            }
        }
        // Reset deeper nesting counters for this numId
        for (deeper in (ilvl + 1)..4) {
            counters.remove(numId to deeper)
        }
        val nextNum = (counters[numId to ilvl] ?: 0) + 1
        counters[numId to ilvl] = nextNum
        return when (fmt) {
            "lowerletter" -> "${('a'.code + ((nextNum - 1) % 26)).toChar()}."
            "upperletter" -> "${('A'.code + ((nextNum - 1) % 26)).toChar()}."
            "lowerroman" -> "${toRoman(nextNum).lowercase(Locale.US)}."
            "upperroman" -> "${toRoman(nextNum)}."
            else -> "$nextNum."
        }
    }

    private fun toRoman(n: Int): String {
        val table = listOf(
            1000 to "M", 900 to "CM", 500 to "D", 400 to "CD",
            100 to "C", 90 to "XC", 50 to "L", 40 to "XL",
            10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I"
        )
        var rem = n.coerceIn(1, 3999)
        val sb = StringBuilder()
        for ((v, s) in table) {
            while (rem >= v) {
                sb.append(s)
                rem -= v
            }
        }
        return sb.toString()
    }

    private fun parseAlignment(raw: String?): DocTextAlign? = when (raw?.lowercase(Locale.US)) {
        "center" -> DocTextAlign.CENTER
        "right", "end" -> DocTextAlign.END
        "both", "distribute" -> DocTextAlign.JUSTIFY
        "left", "start" -> DocTextAlign.START
        else -> null
    }

    private fun parseToggleVal(raw: String?): Boolean {
        return raw == null || (raw != "0" && !raw.equals("false", ignoreCase = true))
    }

    private fun parseHexColor(raw: String?): String? {
        if (raw.isNullOrBlank() || raw.equals("auto", ignoreCase = true)) return null
        val clean = raw.removePrefix("#").trim()
        return if (clean.length == 6 && clean.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
            "#$clean"
        } else {
            null
        }
    }

    private fun attrVal(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) {
            if (parser.getAttributeName(i) == localName) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun buildDocumentXml(blocks: List<DocBlock>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")
        for (block in blocks) {
            when (block) {
                is DocBlock.Heading -> {
                    val styleId = "Heading${block.level.coerceIn(1, 3)}"
                    sb.append("""<w:p><w:pPr><w:pStyle w:val="$styleId"/>""")
                    appendJcXml(sb, block.alignment)
                    sb.append("""</w:pPr><w:r><w:rPr><w:b/></w:rPr><w:t xml:space="preserve">${xmlEscape(block.text)}</w:t></w:r></w:p>""")
                }
                is DocBlock.Paragraph -> {
                    sb.append("<w:p>")
                    if (block.alignment != DocTextAlign.START) {
                        sb.append("<w:pPr>")
                        appendJcXml(sb, block.alignment)
                        sb.append("</w:pPr>")
                    }
                    val runsToWrite = if (block.runs.isNotEmpty() && block.runs.joinToString("") { it.text } == block.text) {
                        block.runs
                    } else {
                        listOf(
                            DocTextRun(
                                text = block.text,
                                isBold = block.isBold,
                                isItalic = block.isItalic,
                                isUnderline = block.isUnderline
                            )
                        )
                    }
                    for (run in runsToWrite) {
                        appendRunXml(sb, run)
                    }
                    sb.append("</w:p>")
                }
                is DocBlock.BulletItem -> {
                    sb.append("""<w:p><w:pPr><w:pStyle w:val="ListParagraph"/><w:numPr><w:ilvl w:val="${block.indentLevel.coerceIn(0, 4)}"/><w:numId w:val="1"/></w:numPr></w:pPr>""")
                    val runsToWrite = if (block.runs.isNotEmpty() && block.runs.joinToString("") { it.text } == block.text) {
                        block.runs
                    } else {
                        listOf(DocTextRun(text = block.text, isBold = block.isBold))
                    }
                    for (run in runsToWrite) {
                        appendRunXml(sb, run)
                    }
                    sb.append("</w:p>")
                }
                is DocBlock.TableBlock -> {
                    sb.append("""<w:tbl><w:tblPr><w:tblBorders><w:top w:val="single" w:sz="4" w:color="CCCCCC"/><w:bottom w:val="single" w:sz="4" w:color="CCCCCC"/><w:left w:val="single" w:sz="4" w:color="CCCCCC"/><w:right w:val="single" w:sz="4" w:color="CCCCCC"/><w:insideH w:val="single" w:sz="4" w:color="DDDDDD"/><w:insideV w:val="single" w:sz="4" w:color="DDDDDD"/></w:tblBorders></w:tblPr>""")
                    block.rows.forEachIndexed { rIdx, row ->
                        sb.append("<w:tr>")
                        if (rIdx == 0 && block.hasHeaderRow) {
                            sb.append("<w:trPr><w:tblHeader/></w:trPr>")
                        }
                        for (cell in row) {
                            sb.append("<w:tc><w:p><w:r>")
                            if (rIdx == 0 && block.hasHeaderRow) sb.append("<w:rPr><w:b/></w:rPr>")
                            appendTextWithBreaks(sb, cell)
                            sb.append("</w:r></w:p></w:tc>")
                        }
                        sb.append("</w:tr>")
                    }
                    sb.append("</w:tbl>")
                }
            }
        }
        sb.append("<w:sectPr/></w:body></w:document>")
        return sb.toString()
    }

    private fun appendJcXml(sb: StringBuilder, alignment: DocTextAlign) {
        val jcVal = when (alignment) {
            DocTextAlign.CENTER -> "center"
            DocTextAlign.END -> "right"
            DocTextAlign.JUSTIFY -> "both"
            DocTextAlign.START -> null
        }
        if (jcVal != null) {
            sb.append("""<w:jc w:val="$jcVal"/>""")
        }
    }

    private fun appendRunXml(sb: StringBuilder, run: DocTextRun) {
        sb.append("<w:r>")
        if (run.isBold || run.isItalic || run.isUnderline || run.colorHex != null) {
            sb.append("<w:rPr>")
            if (run.isBold) sb.append("<w:b/>")
            if (run.isItalic) sb.append("<w:i/>")
            if (run.isUnderline) sb.append("""<w:u w:val="single"/>""")
            run.colorHex?.removePrefix("#")?.let { hex ->
                sb.append("""<w:color w:val="$hex"/>""")
            }
            sb.append("</w:rPr>")
        }
        appendTextWithBreaks(sb, run.text)
        sb.append("</w:r>")
    }

    private fun appendTextWithBreaks(sb: StringBuilder, text: String) {
        val lines = text.split("\n")
        lines.forEachIndexed { idx, line ->
            sb.append("""<w:t xml:space="preserve">${xmlEscape(line)}</w:t>""")
            if (idx < lines.lastIndex) sb.append("<w:br/>")
        }
    }

    private const val CONTENT_TYPES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/><Override PartName="/word/numbering.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"/></Types>"""

    private const val ROOT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>"""

    private const val DOC_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering" Target="numbering.xml"/></Relationships>"""

    private const val STYLES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style><w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:rPr><w:b/><w:sz w:val="40"/></w:rPr></w:style><w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:rPr><w:b/><w:sz w:val="32"/></w:rPr></w:style><w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="heading 3"/><w:rPr><w:b/><w:sz w:val="26"/></w:rPr></w:style><w:style w:type="paragraph" w:styleId="ListParagraph"><w:name w:val="List Paragraph"/></w:style></w:styles>"""

    private const val NUMBERING_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:abstractNum w:abstractNumId="0"><w:lvl w:ilvl="0"><w:start w:val="1"/><w:numFmt w:val="bullet"/><w:lvlText w:val="•"/></w:lvl></w:abstractNum><w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num></w:numbering>"""
}
