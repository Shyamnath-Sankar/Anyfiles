package com.example.engine

import android.util.Xml
import com.example.data.model.PptxDocModel
import com.example.data.model.SlideItem
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipOutputStream

object PptxEngine {

    private val defaultAccents = listOf("#234B6E", "#C45E2A", "#2A7250", "#8B3A3A", "#2E6F73")

    fun parse(inputStream: InputStream): PptxDocModel {
        val entries = readZipEntries(inputStream)
        val slidePaths = resolveSlidePaths(entries)

        val slides = slidePaths.mapIndexed { index, path ->
            val slideBytes = entries[path]
            val parsed = slideBytes?.let { parseSlideXml(it) } ?: ParsedSlide("Slide ${index + 1}", "", emptyList())
            val notesPath = resolveNotesPath(path, entries)
            val notes = notesPath?.let { entries[it] }?.let { parseNotesXml(it) }.orEmpty()
            SlideItem(
                title = parsed.title.ifBlank { "Slide ${index + 1}" },
                subtitle = parsed.subtitle,
                bullets = parsed.bullets,
                notes = notes,
                accentHex = defaultAccents[index % defaultAccents.size]
            )
        }

        return PptxDocModel(
            slides = slides.ifEmpty {
                listOf(SlideItem(title = "Slide 1", subtitle = "Tap Edit to add content"))
            }
        )
    }

    fun write(model: PptxDocModel, outputStream: OutputStream) {
        val slides = model.slides.ifEmpty { listOf(SlideItem(title = "Untitled Slide")) }
        ZipOutputStream(outputStream).use { zip ->
            writeZipText(zip, "[Content_Types].xml", buildContentTypesXml(slides.size))
            writeZipText(zip, "_rels/.rels", ROOT_RELS_XML)
            writeZipText(zip, "ppt/presentation.xml", buildPresentationXml(slides.size))
            writeZipText(zip, "ppt/_rels/presentation.xml.rels", buildPresentationRelsXml(slides.size))
            writeZipText(zip, "ppt/slideMasters/slideMaster1.xml", SLIDE_MASTER_XML)
            writeZipText(zip, "ppt/slideMasters/_rels/slideMaster1.xml.rels", SLIDE_MASTER_RELS_XML)
            writeZipText(zip, "ppt/slideLayouts/slideLayout1.xml", SLIDE_LAYOUT_XML)
            writeZipText(zip, "ppt/slideLayouts/_rels/slideLayout1.xml.rels", SLIDE_LAYOUT_RELS_XML)

            slides.forEachIndexed { idx, slide ->
                val num = idx + 1
                writeZipText(zip, "ppt/slides/slide$num.xml", buildSlideXml(slide))
                writeZipText(zip, "ppt/slides/_rels/slide$num.xml.rels", buildSlideRelsXml(num))
                writeZipText(zip, "ppt/notesSlides/notesSlide$num.xml", buildNotesSlideXml(slide.notes))
                writeZipText(zip, "ppt/notesSlides/_rels/notesSlide$num.xml.rels", buildNotesSlideRelsXml(num))
            }
        }
    }

    private fun resolveSlidePaths(entries: Map<String, ByteArray>): List<String> {
        val relBytes = entries["ppt/_rels/presentation.xml.rels"]
        val presBytes = entries["ppt/presentation.xml"]
        if (relBytes != null && presBytes != null) {
            val relMap = mutableMapOf<String, String>()
            val relParser = Xml.newPullParser().apply {
                setInput(ByteArrayInputStream(relBytes), "UTF-8")
            }
            var ev = relParser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && relParser.name == "Relationship") {
                    val id = relParser.getAttributeValue(null, "Id")
                    val target = relParser.getAttributeValue(null, "Target")
                    if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                        val norm = target.removePrefix("/")
                        relMap[id] = if (norm.startsWith("ppt/")) norm else "ppt/$norm"
                    }
                }
                ev = relParser.next()
            }

            val ordered = mutableListOf<String>()
            val presParser = Xml.newPullParser().apply {
                setInput(ByteArrayInputStream(presBytes), "UTF-8")
            }
            ev = presParser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && presParser.name.endsWith("sldId")) {
                    for (i in 0 until presParser.attributeCount) {
                        if (presParser.getAttributeName(i).endsWith("id")) {
                            val rId = presParser.getAttributeValue(i)
                            relMap[rId]?.let { if (entries.containsKey(it)) ordered.add(it) }
                        }
                    }
                }
                ev = presParser.next()
            }
            if (ordered.isNotEmpty()) return ordered
        }

        return entries.keys
            .filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
            .sortedBy { path ->
                Regex("slide(\\d+)\\.xml$").find(path)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE
            }
    }

    private fun resolveNotesPath(slidePath: String, entries: Map<String, ByteArray>): String? {
        val fileName = slidePath.substringAfterLast('/')
        val relPath = "ppt/slides/_rels/$fileName.rels"
        val relBytes = entries[relPath] ?: return null
        val parser = Xml.newPullParser().apply {
            setInput(ByteArrayInputStream(relBytes), "UTF-8")
        }
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && parser.name == "Relationship") {
                val type = parser.getAttributeValue(null, "Type").orEmpty()
                val target = parser.getAttributeValue(null, "Target").orEmpty()
                if (type.contains("notesSlide") && target.isNotBlank()) {
                    val clean = target.replace("../", "ppt/").removePrefix("/")
                    val full = if (clean.startsWith("ppt/")) clean else "ppt/slides/$clean"
                    if (entries.containsKey(full)) return full
                }
            }
            ev = parser.next()
        }
        return null
    }

    private data class ParsedSlide(val title: String, val subtitle: String, val bullets: List<String>)

    private fun parseSlideXml(bytes: ByteArray): ParsedSlide {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }

        var inSp = false
        var phType: String? = null
        var inParagraph = false
        var inText = false
        val pBuf = StringBuilder()
        val shapeLines = mutableListOf<String>()

        var title = ""
        var subtitle = ""
        val bullets = mutableListOf<String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "sp" -> {
                        inSp = true
                        phType = null
                        shapeLines.clear()
                    }
                    "ph" -> if (inSp) {
                        for (i in 0 until parser.attributeCount) {
                            if (parser.getAttributeName(i) == "type") {
                                phType = parser.getAttributeValue(i)
                            }
                        }
                    }
                    "p" -> if (inSp) {
                        inParagraph = true
                        pBuf.setLength(0)
                    }
                    "t" -> if (inParagraph) inText = true
                }
                XmlPullParser.TEXT -> if (inText) pBuf.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inText = false
                    "p" -> if (inParagraph) {
                        inParagraph = false
                        val line = pBuf.toString().trim()
                        if (line.isNotEmpty()) shapeLines.add(line)
                    }
                    "sp" -> if (inSp) {
                        inSp = false
                        if (shapeLines.isNotEmpty()) {
                            when {
                                phType == "title" || phType == "ctrTitle" -> {
                                    title = shapeLines.joinToString(" ")
                                }
                                phType == "subTitle" -> {
                                    subtitle = shapeLines.joinToString(" ")
                                }
                                title.isEmpty() -> {
                                    title = shapeLines.first()
                                    bullets.addAll(shapeLines.drop(1))
                                }
                                else -> {
                                    bullets.addAll(shapeLines)
                                }
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }

        return ParsedSlide(title, subtitle, bullets)
    }

    private fun parseNotesXml(bytes: ByteArray): String {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
        val lines = mutableListOf<String>()
        var inParagraph = false
        var inText = false
        val buf = StringBuilder()
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "p" -> {
                        inParagraph = true
                        buf.setLength(0)
                    }
                    "t" -> if (inParagraph) inText = true
                }
                XmlPullParser.TEXT -> if (inText) buf.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inText = false
                    "p" -> if (inParagraph) {
                        inParagraph = false
                        val line = buf.toString().trim()
                        if (line.isNotEmpty() && line.toIntOrNull() == null) {
                            lines.add(line)
                        }
                    }
                }
            }
            ev = parser.next()
        }
        return lines.joinToString("\n")
    }

    private fun buildSlideXml(slide: SlideItem): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>""")
        // Title shape
        sb.append("""<p:sp><p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr/><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr><p:spPr><a:xfrm><a:off x="457200" y="365760"/><a:ext cx="8229600" cy="1143000"/></a:xfrm></p:spPr><p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang="en-US" sz="3200" b="1"/><a:t>${xmlEscape(slide.title)}</a:t></a:r></a:p></p:txBody></p:sp>""")
        // Subtitle shape if present
        if (slide.subtitle.isNotBlank()) {
            sb.append("""<p:sp><p:nvSpPr><p:cNvPr id="3" name="Subtitle"/><p:cNvSpPr/><p:nvPr><p:ph type="subTitle"/></p:nvPr></p:nvSpPr><p:spPr><a:xfrm><a:off x="457200" y="1508760"/><a:ext cx="8229600" cy="600000"/></a:xfrm></p:spPr><p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang="en-US" sz="1800"/><a:t>${xmlEscape(slide.subtitle)}</a:t></a:r></a:p></p:txBody></p:sp>""")
        }
        // Body bullets shape
        sb.append("""<p:sp><p:nvSpPr><p:cNvPr id="4" name="Content"/><p:cNvSpPr/><p:nvPr><p:ph type="body"/></p:nvPr></p:nvSpPr><p:spPr><a:xfrm><a:off x="457200" y="2194560"/><a:ext cx="8229600" cy="4000000"/></a:xfrm></p:spPr><p:txBody><a:bodyPr/><a:lstStyle/>""")
        val lines = slide.bullets.ifEmpty { listOf("") }
        for (bullet in lines) {
            sb.append("""<a:p><a:r><a:rPr lang="en-US" sz="1800"/><a:t>${xmlEscape(bullet)}</a:t></a:r></a:p>""")
        }
        sb.append("</p:txBody></p:sp></p:spTree></p:cSld></p:sld>")
        return sb.toString()
    }

    private fun buildNotesSlideXml(notes: String): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<p:notes xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/><p:sp><p:nvSpPr><p:cNvPr id="2" name="Notes"/><p:cNvSpPr/><p:nvPr><p:ph type="body" idx="1"/></p:nvPr></p:nvSpPr><p:spPr/><p:txBody><a:bodyPr/><a:lstStyle/>""")
        val lines = notes.split("\n")
        for (line in lines) {
            sb.append("""<a:p><a:r><a:t>${xmlEscape(line)}</a:t></a:r></a:p>""")
        }
        sb.append("</p:txBody></p:sp></p:spTree></p:cSld></p:notes>")
        return sb.toString()
    }

    private fun buildPresentationXml(slideCount: Int): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"><p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst><p:sldIdLst>""")
        for (i in 1..slideCount) {
            sb.append("""<p:sldId id="${255 + i}" r:id="rId${i + 1}"/>""")
        }
        sb.append("""</p:sldIdLst><p:sldSz cx="9144000" cy="5143500"/><p:notesSz cx="6858000" cy="9144000"/></p:presentation>""")
        return sb.toString()
    }

    private fun buildPresentationRelsXml(slideCount: Int): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        sb.append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>""")
        for (i in 1..slideCount) {
            sb.append("""<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide$i.xml"/>""")
        }
        sb.append("</Relationships>")
        return sb.toString()
    }

    private fun buildSlideRelsXml(num: Int): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/notesSlide" Target="../notesSlides/notesSlide$num.xml"/></Relationships>"""

    private fun buildNotesSlideRelsXml(num: Int): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="../slides/slide$num.xml"/></Relationships>"""

    private fun buildContentTypesXml(slideCount: Int): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        sb.append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        sb.append("""<Default Extension="xml" ContentType="application/xml"/>""")
        sb.append("""<Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>""")
        sb.append("""<Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>""")
        sb.append("""<Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>""")
        for (i in 1..slideCount) {
            sb.append("""<Override PartName="/ppt/slides/slide$i.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""")
            sb.append("""<Override PartName="/ppt/notesSlides/notesSlide$i.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.notesSlide+xml"/>""")
        }
        sb.append("</Types>")
        return sb.toString()
    }

    private const val ROOT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/></Relationships>"""

    private const val SLIDE_MASTER_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld><p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst></p:sldMaster>"""

    private const val SLIDE_MASTER_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/></Relationships>"""

    private const val SLIDE_LAYOUT_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="obj"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld></p:sldLayout>"""

    private const val SLIDE_LAYOUT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/></Relationships>"""
}
