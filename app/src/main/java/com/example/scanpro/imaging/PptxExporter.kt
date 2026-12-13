package com.example.scanpro.imaging

import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Writes recognised text as an editable PowerPoint presentation (.pptx): one slide per page, a title and the page's
 * text as one paragraph per line. A page with more text than fits is continued on further slides. A .pptx is a zip of
 * XML parts, so no library is needed; PowerPoint, Google Slides, Keynote, WPS and LibreOffice all open it.
 */
object PptxExporter {
    /** One slide: a [title] and the [lines] under it. */
    data class Slide(val title: String, val lines: List<String>)

    /** Rough room for one slide's text: wrapped lines at 18 pt on a 16:9 slide. */
    internal const val MAX_LINES_PER_SLIDE = 16
    internal const val CHARS_PER_LINE = 85

    fun export(slides: List<Slide>, destination: File) {
        destination.parentFile?.mkdirs()
        destination.outputStream().use { write(slides, it) }
    }

    fun write(slides: List<Slide>, output: OutputStream) {
        val all = slides.ifEmpty { listOf(Slide("", emptyList())) }
        ZipOutputStream(output).use { zip ->
            zip.part("[Content_Types].xml", contentTypes(all.size))
            zip.part("_rels/.rels", ROOT_RELS)
            zip.part("ppt/presentation.xml", presentationXml(all.size))
            zip.part("ppt/_rels/presentation.xml.rels", presentationRels(all.size))
            zip.part("ppt/slideMasters/slideMaster1.xml", MASTER)
            zip.part("ppt/slideMasters/_rels/slideMaster1.xml.rels", MASTER_RELS)
            zip.part("ppt/slideLayouts/slideLayout1.xml", LAYOUT)
            zip.part("ppt/slideLayouts/_rels/slideLayout1.xml.rels", LAYOUT_RELS)
            zip.part("ppt/theme/theme1.xml", THEME)
            all.forEachIndexed { i, slide ->
                zip.part("ppt/slides/slide${i + 1}.xml", slideXml(slide))
                zip.part("ppt/slides/_rels/slide${i + 1}.xml.rels", SLIDE_RELS)
            }
        }
    }

    /**
     * Cuts [title] and [text] into slides of at most [MAX_LINES_PER_SLIDE] wrapped lines. The first slide keeps [title];
     * later ones add " (2)", " (3)" and so on. Blank lines are dropped; no text gives one slide with [emptyNote].
     */
    fun paginate(title: String, text: String, emptyNote: String): List<Slide> {
        val lines = text.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return listOf(Slide(title, listOf(emptyNote)))
        val groups = mutableListOf<MutableList<String>>(mutableListOf())
        var used = 0
        for (line in lines) {
            val cost = maxOf(1, (line.length + CHARS_PER_LINE - 1) / CHARS_PER_LINE)
            if (used + cost > MAX_LINES_PER_SLIDE && groups.last().isNotEmpty()) {
                groups += mutableListOf<String>()
                used = 0
            }
            groups.last() += line
            used += cost
        }
        return groups.mapIndexed { i, g -> Slide(if (i == 0) title else "$title (${i + 1})", g) }
    }

    internal fun slideXml(slide: Slide): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<p:sld xmlns:a="$NS_A" xmlns:r="$NS_R" xmlns:p="$NS_P"><p:cSld><p:spTree>""")
        append("""<p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>""")
        append("""<p:sp><p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr><p:spPr/>""")
        append("""<p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang="en-GB"/><a:t>""").append(DocxExporter.escape(slide.title)).append("</a:t></a:r></a:p></p:txBody></p:sp>")
        append("""<p:sp><p:nvSpPr><p:cNvPr id="3" name="Text"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr><p:nvPr><p:ph idx="1"/></p:nvPr></p:nvSpPr><p:spPr/>""")
        append("""<p:txBody><a:bodyPr><a:normAutofit/></a:bodyPr><a:lstStyle/>""")
        if (slide.lines.isEmpty()) append("<a:p><a:endParaRPr lang=\"en-GB\"/></a:p>")
        slide.lines.forEach { append("""<a:p><a:r><a:rPr lang="en-GB"/><a:t>""").append(DocxExporter.escape(it)).append("</a:t></a:r></a:p>") }
        append("</p:txBody></p:sp>")
        append("</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>")
    }

    private fun presentationXml(count: Int) = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<p:presentation xmlns:a="$NS_A" xmlns:r="$NS_R" xmlns:p="$NS_P"><p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst><p:sldIdLst>""")
        for (i in 1..count) append("""<p:sldId id="${255 + i}" r:id="rId${i + 1}"/>""")
        append("""</p:sldIdLst><p:sldSz cx="12192000" cy="6858000"/><p:notesSz cx="6858000" cy="9144000"/></p:presentation>""")
    }

    private fun presentationRels(count: Int) = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="$NS_REL">""")
        append("""<Relationship Id="rId1" Type="$T_REL/slideMaster" Target="slideMasters/slideMaster1.xml"/>""")
        for (i in 1..count) append("""<Relationship Id="rId${i + 1}" Type="$T_REL/slide" Target="slides/slide$i.xml"/>""")
        append("""<Relationship Id="rId${count + 2}" Type="$T_REL/theme" Target="theme/theme1.xml"/></Relationships>""")
    }

    private fun contentTypes(count: Int) = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>""")
        append("""<Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>""")
        append("""<Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>""")
        append("""<Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>""")
        for (i in 1..count) append("""<Override PartName="/ppt/slides/slide$i.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""")
        append("</Types>")
    }

    private fun ZipOutputStream.part(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private const val NS_A = "http://schemas.openxmlformats.org/drawingml/2006/main"
    private const val NS_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val NS_P = "http://schemas.openxmlformats.org/presentationml/2006/main"
    private const val NS_REL = "http://schemas.openxmlformats.org/package/2006/relationships"
    private const val T_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""

    private const val ROOT_RELS = """$XML<Relationships xmlns="$NS_REL"><Relationship Id="rId1" Type="$T_REL/officeDocument" Target="ppt/presentation.xml"/></Relationships>"""
    private const val SLIDE_RELS = """$XML<Relationships xmlns="$NS_REL"><Relationship Id="rId1" Type="$T_REL/slideLayout" Target="../slideLayouts/slideLayout1.xml"/></Relationships>"""
    private const val LAYOUT_RELS = """$XML<Relationships xmlns="$NS_REL"><Relationship Id="rId1" Type="$T_REL/slideMaster" Target="../slideMasters/slideMaster1.xml"/></Relationships>"""
    private const val MASTER_RELS = """$XML<Relationships xmlns="$NS_REL"><Relationship Id="rId1" Type="$T_REL/slideLayout" Target="../slideLayouts/slideLayout1.xml"/><Relationship Id="rId2" Type="$T_REL/theme" Target="../theme/theme1.xml"/></Relationships>"""

    private const val GROUP = """<p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>"""
    private const val TITLE_BOX = """<a:xfrm><a:off x="609600" y="365760"/><a:ext cx="10972800" cy="914400"/></a:xfrm>"""
    private const val BODY_BOX = """<a:xfrm><a:off x="609600" y="1417320"/><a:ext cx="10972800" cy="4846320"/></a:xfrm>"""

    private const val MASTER = """$XML<p:sldMaster xmlns:a="$NS_A" xmlns:r="$NS_R" xmlns:p="$NS_P"><p:cSld><p:spTree>$GROUP<p:sp><p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr><p:spPr>$TITLE_BOX</p:spPr><p:txBody><a:bodyPr anchor="ctr"/><a:lstStyle/><a:p><a:endParaRPr lang="en-GB"/></a:p></p:txBody></p:sp><p:sp><p:nvSpPr><p:cNvPr id="3" name="Text"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr><p:nvPr><p:ph type="body" idx="1"/></p:nvPr></p:nvSpPr><p:spPr>$BODY_BOX</p:spPr><p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:endParaRPr lang="en-GB"/></a:p></p:txBody></p:sp></p:spTree></p:cSld><p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/><p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst><p:txStyles><p:titleStyle><a:lvl1pPr algn="l"><a:defRPr sz="3200" b="1"><a:solidFill><a:schemeClr val="tx1"/></a:solidFill><a:latin typeface="+mj-lt"/></a:defRPr></a:lvl1pPr></p:titleStyle><p:bodyStyle><a:lvl1pPr marL="0" indent="0"><a:spcBef><a:spcPts val="600"/></a:spcBef><a:buNone/><a:defRPr sz="1800"><a:solidFill><a:schemeClr val="tx1"/></a:solidFill><a:latin typeface="+mn-lt"/></a:defRPr></a:lvl1pPr></p:bodyStyle><p:otherStyle><a:lvl1pPr><a:defRPr sz="1800"/></a:lvl1pPr></p:otherStyle></p:txStyles></p:sldMaster>"""

    private const val LAYOUT = """$XML<p:sldLayout xmlns:a="$NS_A" xmlns:r="$NS_R" xmlns:p="$NS_P" type="obj" preserve="1"><p:cSld name="Title and Content"><p:spTree>$GROUP<p:sp><p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr><p:spPr/><p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:endParaRPr lang="en-GB"/></a:p></p:txBody></p:sp><p:sp><p:nvSpPr><p:cNvPr id="3" name="Text"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr><p:nvPr><p:ph idx="1"/></p:nvPr></p:nvSpPr><p:spPr/><p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:endParaRPr lang="en-GB"/></a:p></p:txBody></p:sp></p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>"""

    private const val THEME = """$XML<a:theme xmlns:a="$NS_A" name="ScanPro"><a:themeElements><a:clrScheme name="ScanPro"><a:dk1><a:srgbClr val="000000"/></a:dk1><a:lt1><a:srgbClr val="FFFFFF"/></a:lt1><a:dk2><a:srgbClr val="1F2937"/></a:dk2><a:lt2><a:srgbClr val="F3F4F6"/></a:lt2><a:accent1><a:srgbClr val="2F6FEB"/></a:accent1><a:accent2><a:srgbClr val="B7472A"/></a:accent2><a:accent3><a:srgbClr val="217346"/></a:accent3><a:accent4><a:srgbClr val="F2A900"/></a:accent4><a:accent5><a:srgbClr val="7C3AED"/></a:accent5><a:accent6><a:srgbClr val="0891B2"/></a:accent6><a:hlink><a:srgbClr val="2F6FEB"/></a:hlink><a:folHlink><a:srgbClr val="7C3AED"/></a:folHlink></a:clrScheme><a:fontScheme name="ScanPro"><a:majorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:majorFont><a:minorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:minorFont></a:fontScheme><a:fmtScheme name="ScanPro"><a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst><a:lnStyleLst><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="19050"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="28575"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst><a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst><a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>"""
}
