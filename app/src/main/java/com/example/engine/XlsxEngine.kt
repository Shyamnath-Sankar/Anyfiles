package com.example.engine

import android.util.Xml
import com.example.data.model.SheetData
import com.example.data.model.SpreadsheetDocModel
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object XlsxEngine {

    fun parse(inputStream: InputStream): SpreadsheetDocModel {
        val entries = readZipEntries(inputStream)
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val relMap = entries["xl/_rels/workbook.xml.rels"]?.let { parseRelationships(it) } ?: emptyMap()
        val sheetDefs = entries["xl/workbook.xml"]?.let { parseWorkbookSheets(it, relMap) } ?: emptyList()

        val sheets = if (sheetDefs.isNotEmpty()) {
            sheetDefs.mapIndexed { idx, (name, targetPath) ->
                val xmlBytes = entries[targetPath]
                    ?: entries["xl/worksheets/sheet${idx + 1}.xml"]
                val rows = xmlBytes?.let { parseWorksheet(it, sharedStrings) } ?: listOf(listOf("", "", ""))
                SheetData(name = name, rows = padRows(rows))
            }
        } else {
            val fallbackSheets = entries.keys
                .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
                .sorted()
            if (fallbackSheets.isEmpty()) {
                listOf(SheetData(name = "Sheet1", rows = listOf(listOf("Column A", "Column B"), listOf("", ""))))
            } else {
                fallbackSheets.mapIndexed { idx, path ->
                    val rows = parseWorksheet(entries.getValue(path), sharedStrings)
                    SheetData(name = "Sheet${idx + 1}", rows = padRows(rows))
                }
            }
        }

        return SpreadsheetDocModel(
            isCsv = false,
            sheets = sheets,
            activeSheetIndex = 0
        )
    }

    fun write(model: SpreadsheetDocModel, outputStream: OutputStream) {
        val sheets = model.sheets.ifEmpty { listOf(SheetData(name = "Sheet1", rows = listOf(listOf("")))) }
        val sharedStrings = mutableListOf<String>()
        val sharedIndex = mutableMapOf<String, Int>()

        fun registerSharedString(value: String): Int {
            return sharedIndex.getOrPut(value) {
                val idx = sharedStrings.size
                sharedStrings.add(value)
                idx
            }
        }

        val sheetXmlList = sheets.map { sheet ->
            buildWorksheetXml(sheet, ::registerSharedString)
        }

        ZipOutputStream(outputStream).use { zip ->
            writeZipText(zip, "[Content_Types].xml", buildContentTypesXml(sheets.size))
            writeZipText(zip, "_rels/.rels", ROOT_RELS_XML)
            writeZipText(zip, "xl/workbook.xml", buildWorkbookXml(sheets))
            writeZipText(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml(sheets.size))
            writeZipText(zip, "xl/styles.xml", MINIMAL_STYLES_XML)
            writeZipText(zip, "xl/sharedStrings.xml", buildSharedStringsXml(sharedStrings))
            sheetXmlList.forEachIndexed { idx, xml ->
                writeZipText(zip, "xl/worksheets/sheet${idx + 1}.xml", xml)
            }
        }
    }

    private fun padRows(rows: List<List<String>>): List<List<String>> {
        if (rows.isEmpty()) return listOf(listOf("", "", ""), listOf("", "", ""))
        val maxCols = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
        return rows.map { row ->
            if (row.size < maxCols) row + List(maxCols - row.size) { "" } else row
        }
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser().apply {
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
        var inSi = false
        var inT = false
        val current = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "si" -> {
                        inSi = true
                        current.setLength(0)
                    }
                    "t" -> if (inSi) inT = true
                }
                XmlPullParser.TEXT -> if (inSi && inT) current.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inT = false
                    "si" -> {
                        inSi = false
                        list.add(current.toString())
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseRelationships(bytes: ByteArray): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val parser = Xml.newPullParser().apply {
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                val id = parser.getAttributeValue(null, "Id")
                val target = parser.getAttributeValue(null, "Target")
                if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                    val normalized = target.removePrefix("/")
                    map[id] = if (normalized.startsWith("xl/")) normalized else "xl/$normalized"
                }
            }
            event = parser.next()
        }
        return map
    }

    private fun parseWorkbookSheets(bytes: ByteArray, rels: Map<String, String>): List<Pair<String, String>> {
        val list = mutableListOf<Pair<String, String>>()
        val parser = Xml.newPullParser().apply {
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                val name = parser.getAttributeValue(null, "name") ?: "Sheet${list.size + 1}"
                var relId: String? = null
                for (i in 0 until parser.attributeCount) {
                    if (parser.getAttributeName(i).endsWith("id")) {
                        relId = parser.getAttributeValue(i)
                        break
                    }
                }
                val target = relId?.let { rels[it] } ?: "xl/worksheets/sheet${list.size + 1}.xml"
                list.add(name to target)
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorksheet(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val grid = mutableMapOf<Int, MutableMap<Int, String>>()
        var maxRow = -1
        var maxCol = -1
        var currentRowIdx = 0
        var currentColIdx = 0
        var cellType: String? = null
        var inV = false
        var inF = false
        var inT = false
        val valueBuf = StringBuilder()
        val formulaBuf = StringBuilder()
        val inlineBuf = StringBuilder()

        val parser = Xml.newPullParser().apply {
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> {
                        val rAttr = parser.getAttributeValue(null, "r")?.toIntOrNull()
                        currentRowIdx = if (rAttr != null) rAttr - 1 else currentRowIdx
                        currentColIdx = 0
                    }
                    "c" -> {
                        val ref = parser.getAttributeValue(null, "r")
                        val parsed = ref?.let { FormulaEvaluator.parseCellReference(it) }
                        if (parsed != null) {
                            currentRowIdx = parsed.first
                            currentColIdx = parsed.second
                        }
                        cellType = parser.getAttributeValue(null, "t")
                        valueBuf.setLength(0)
                        formulaBuf.setLength(0)
                        inlineBuf.setLength(0)
                    }
                    "v" -> inV = true
                    "f" -> inF = true
                    "t" -> inT = true
                }
                XmlPullParser.TEXT -> {
                    val txt = parser.text.orEmpty()
                    if (inV) valueBuf.append(txt)
                    if (inF) formulaBuf.append(txt)
                    if (inT) inlineBuf.append(txt)
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "v" -> inV = false
                    "f" -> inF = false
                    "t" -> inT = false
                    "c" -> {
                        val finalText = when {
                            formulaBuf.isNotEmpty() -> {
                                val f = formulaBuf.toString().trim()
                                if (f.startsWith("=")) f else "=$f"
                            }
                            cellType == "s" -> {
                                val idx = valueBuf.toString().trim().toIntOrNull()
                                if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                            }
                            cellType == "inlineStr" -> inlineBuf.toString()
                            cellType == "b" -> if (valueBuf.toString().trim() == "1") "TRUE" else "FALSE"
                            else -> valueBuf.toString()
                        }
                        if (finalText.isNotEmpty()) {
                            grid.getOrPut(currentRowIdx) { mutableMapOf() }[currentColIdx] = finalText
                            if (currentRowIdx > maxRow) maxRow = currentRowIdx
                            if (currentColIdx > maxCol) maxCol = currentColIdx
                        }
                        currentColIdx++
                    }
                    "row" -> currentRowIdx++
                }
            }
            event = parser.next()
        }

        if (maxRow < 0 || maxCol < 0) return emptyList()
        return List(maxRow + 1) { r ->
            val rowMap = grid[r]
            List(maxCol + 1) { c -> rowMap?.get(c).orEmpty() }
        }
    }

    private fun buildWorksheetXml(
        sheet: SheetData,
        registerSharedString: (String) -> Int
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        sheet.rows.forEachIndexed { rIdx, row ->
            val rNum = rIdx + 1
            sb.append("""<row r="$rNum">""")
            row.forEachIndexed { cIdx, raw ->
                if (raw.isNotEmpty()) {
                    val addr = FormulaEvaluator.cellAddress(rIdx, cIdx)
                    val trimmed = raw.trim()
                    when {
                        trimmed.startsWith("=") -> {
                            val formula = xmlEscape(trimmed.substring(1))
                            val evaluated = FormulaEvaluator.evaluateDisplayValue(trimmed, sheet.rows)
                            sb.append("""<c r="$addr"><f>$formula</f>""")
                            evaluated.replace(",", "").toDoubleOrNull()?.let { num ->
                                sb.append("<v>$num</v>")
                            }
                            sb.append("</c>")
                        }
                        trimmed.toDoubleOrNull() != null -> {
                            sb.append("""<c r="$addr"><v>$trimmed</v></c>""")
                        }
                        else -> {
                            val sIdx = registerSharedString(raw)
                            sb.append("""<c r="$addr" t="s"><v>$sIdx</v></c>""")
                        }
                    }
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun buildSharedStringsXml(strings: List<String>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${strings.size}" uniqueCount="${strings.size}">""")
        for (s in strings) {
            sb.append("""<si><t xml:space="preserve">${xmlEscape(s)}</t></si>""")
        }
        sb.append("</sst>")
        return sb.toString()
    }

    private fun buildWorkbookXml(sheets: List<SheetData>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
        sheets.forEachIndexed { idx, sheet ->
            val cleanName = xmlEscape(sheet.name.ifBlank { "Sheet${idx + 1}" }.take(31))
            sb.append("""<sheet name="$cleanName" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>""")
        }
        sb.append("</sheets></workbook>")
        return sb.toString()
    }

    private fun buildWorkbookRelsXml(sheetCount: Int): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            sb.append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        sb.append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        sb.append("""<Relationship Id="rId${sheetCount + 2}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>""")
        sb.append("</Relationships>")
        return sb.toString()
    }

    private fun buildContentTypesXml(sheetCount: Int): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        sb.append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        sb.append("""<Default Extension="xml" ContentType="application/xml"/>""")
        sb.append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        sb.append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        sb.append("""<Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>""")
        for (i in 1..sheetCount) {
            sb.append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        sb.append("</Types>")
        return sb.toString()
    }

    private const val ROOT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""

    private const val MINIMAL_STYLES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts><fills count="1"><fill><patternFill patternType="none"/></fill></fills><borders count="1"><border/></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/></cellXfs></styleSheet>"""
}

internal fun readZipEntries(inputStream: InputStream): Map<String, ByteArray> {
    val map = mutableMapOf<String, ByteArray>()
    ZipInputStream(inputStream).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
            if (!entry.isDirectory) {
                map[entry.name] = zis.readBytes()
            }
            zis.closeEntry()
            entry = zis.nextEntry
        }
    }
    return map
}

internal fun writeZipText(zip: ZipOutputStream, name: String, content: String) {
    zip.putNextEntry(ZipEntry(name))
    zip.write(content.toByteArray(Charsets.UTF_8))
    zip.closeEntry()
}

internal fun xmlEscape(text: String): String {
    val sb = StringBuilder(text.length + 16)
    for (ch in text) {
        when (ch) {
            '&' -> sb.append("&amp;")
            '<' -> sb.append("&lt;")
            '>' -> sb.append("&gt;")
            '"' -> sb.append("&quot;")
            '\'' -> sb.append("&apos;")
            else -> if (ch == '\t' || ch == '\n' || ch == '\r' || ch.code >= 0x20) sb.append(ch)
        }
    }
    return sb.toString()
}
