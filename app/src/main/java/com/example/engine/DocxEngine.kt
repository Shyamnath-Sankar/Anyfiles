package com.example.engine

import android.util.Xml
import com.example.data.model.DocBlock
import com.example.data.model.DocxDocModel
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipOutputStream

object DocxEngine {

    fun parse(inputStream: InputStream): DocxDocModel {
        val entries = readZipEntries(inputStream)
        val docBytes = entries["word/document.xml"]
            ?: return DocxDocModel(blocks = listOf(DocBlock.Paragraph(text = "")))

        val blocks = parseDocumentXml(docBytes)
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

    private fun parseDocumentXml(bytes: ByteArray): List<DocBlock> {
        val blocks = mutableListOf<DocBlock>()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }

        var inTable = false
        val tableRows = mutableListOf<List<String>>()
        var currentTableRow = mutableListOf<String>()
        var inTableCell = false
        val cellText = StringBuilder()

        var inParagraph = false
        var pStyle: String? = null
        var isBullet = false
        var hasBold = false
        var hasItalic = false
        var hasUnderline = false
        var inRunText = false
        val paragraphText = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "tbl" -> {
                        inTable = true
                        tableRows.clear()
                    }
                    "tr" -> if (inTable) currentTableRow = mutableListOf()
                    "tc" -> if (inTable) {
                        inTableCell = true
                        cellText.setLength(0)
                    }
                    "p" -> {
                        if (!inTable) {
                            inParagraph = true
                            pStyle = null
                            isBullet = false
                            hasBold = false
                            hasItalic = false
                            hasUnderline = false
                            paragraphText.setLength(0)
                        } else if (inTableCell && cellText.isNotEmpty()) {
                            cellText.append("\n")
                        }
                    }
                    "pStyle" -> if (inParagraph) {
                        pStyle = attrVal(parser, "val")
                    }
                    "numPr" -> if (inParagraph) isBullet = true
                    "b" -> if (inParagraph) {
                        val v = attrVal(parser, "val")
                        if (v == null || v != "0" && v != "false") hasBold = true
                    }
                    "i" -> if (inParagraph) {
                        val v = attrVal(parser, "val")
                        if (v == null || v != "0" && v != "false") hasItalic = true
                    }
                    "u" -> if (inParagraph) {
                        val v = attrVal(parser, "val")
                        if (v == null || v != "none") hasUnderline = true
                    }
                    "t" -> inRunText = true
                    "tab" -> {
                        if (inTableCell) cellText.append("  ")
                        else if (inParagraph) paragraphText.append("  ")
                    }
                    "br" -> {
                        if (inTableCell) cellText.append("\n")
                        else if (inParagraph) paragraphText.append("\n")
                    }
                }
                XmlPullParser.TEXT -> if (inRunText) {
                    val txt = parser.text.orEmpty()
                    if (inTableCell) cellText.append(txt)
                    else if (inParagraph) paragraphText.append(txt)
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inRunText = false
                    "p" -> if (inParagraph && !inTable) {
                        inParagraph = false
                        val text = paragraphText.toString()
                        if (text.isNotBlank()) {
                            val styleLower = pStyle?.lowercase().orEmpty()
                            val block: DocBlock = when {
                                styleLower.contains("title") || styleLower == "heading1" || styleLower == "1" ->
                                    DocBlock.Heading(level = 1, text = text)
                                styleLower == "heading2" || styleLower == "2" ->
                                    DocBlock.Heading(level = 2, text = text)
                                styleLower.startsWith("heading") || styleLower == "3" ->
                                    DocBlock.Heading(level = 3, text = text)
                                isBullet || styleLower.contains("list") ->
                                    DocBlock.BulletItem(text = text, isBold = hasBold)
                                else -> DocBlock.Paragraph(
                                    text = text,
                                    isBold = hasBold,
                                    isItalic = hasItalic,
                                    isUnderline = hasUnderline
                                )
                            }
                            blocks.add(block)
                        }
                    }
                    "tc" -> if (inTableCell) {
                        inTableCell = false
                        currentTableRow.add(cellText.toString().trim())
                    }
                    "tr" -> if (inTable && currentTableRow.isNotEmpty()) {
                        tableRows.add(currentTableRow.toList())
                    }
                    "tbl" -> if (inTable) {
                        inTable = false
                        if (tableRows.isNotEmpty()) {
                            val maxCols = tableRows.maxOf { it.size }.coerceAtLeast(1)
                            val padded = tableRows.map { r ->
                                if (r.size < maxCols) r + List(maxCols - r.size) { "" } else r
                            }
                            blocks.add(DocBlock.TableBlock(rows = padded))
                        }
                    }
                }
            }
            event = parser.next()
        }
        return blocks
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
                    sb.append("""<w:p><w:pPr><w:pStyle w:val="$styleId"/></w:pPr>""")
                    sb.append("""<w:r><w:rPr><w:b/></w:rPr><w:t xml:space="preserve">${xmlEscape(block.text)}</w:t></w:r></w:p>""")
                }
                is DocBlock.Paragraph -> {
                    sb.append("<w:p><w:r>")
                    if (block.isBold || block.isItalic || block.isUnderline) {
                        sb.append("<w:rPr>")
                        if (block.isBold) sb.append("<w:b/>")
                        if (block.isItalic) sb.append("<w:i/>")
                        if (block.isUnderline) sb.append("""<w:u w:val="single"/>""")
                        sb.append("</w:rPr>")
                    }
                    appendTextWithBreaks(sb, block.text)
                    sb.append("</w:r></w:p>")
                }
                is DocBlock.BulletItem -> {
                    sb.append("""<w:p><w:pPr><w:pStyle w:val="ListParagraph"/><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr><w:r>""")
                    if (block.isBold) sb.append("<w:rPr><w:b/></w:rPr>")
                    appendTextWithBreaks(sb, block.text)
                    sb.append("</w:r></w:p>")
                }
                is DocBlock.TableBlock -> {
                    sb.append("""<w:tbl><w:tblPr><w:tblBorders><w:top w:val="single" w:sz="4" w:color="CCCCCC"/><w:bottom w:val="single" w:sz="4" w:color="CCCCCC"/><w:left w:val="single" w:sz="4" w:color="CCCCCC"/><w:right w:val="single" w:sz="4" w:color="CCCCCC"/><w:insideH w:val="single" w:sz="4" w:color="DDDDDD"/><w:insideV w:val="single" w:sz="4" w:color="DDDDDD"/></w:tblBorders></w:tblPr>""")
                    block.rows.forEachIndexed { rIdx, row ->
                        sb.append("<w:tr>")
                        for (cell in row) {
                            sb.append("<w:tc><w:p><w:r>")
                            if (rIdx == 0) sb.append("<w:rPr><w:b/></w:rPr>")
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
