package com.cognara.app.engine

import com.cognara.app.data.Course
import com.cognara.app.data.Scene
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Course package export/import: a zip holding course.json + course.md. */
object ZipExporter {

    fun export(course: Course): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("course.json"))
            zip.write(Exporter.toJson(course).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("course.md"))
            zip.write(Exporter.toMarkdown(course).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    /** Import a course zip; also tolerates raw course JSON bytes. */
    fun import(bytes: ByteArray): Course? {
        runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name.endsWith("course.json", ignoreCase = true)) {
                        val text = zip.readBytes().toString(Charsets.UTF_8)
                        return Exporter.fromJson(text)
                    }
                    entry = zip.nextEntry
                }
            }
        }
        return Exporter.fromJson(bytes.toString(Charsets.UTF_8))
    }
}

/**
 * Hand-written minimal OOXML (.pptx) exporter: one slide per scene with a
 * title placeholder and a body placeholder. Produces the standard part set
 * ([Content_Types].xml, package rels, presentation, one slide master, one
 * blank layout, one theme, slides + their rels) so PowerPoint / WPS /
 * LibreOffice can open it. No external library involved.
 */
object PptxExporter {

    private const val NS_P = "http://schemas.openxmlformats.org/presentationml/2006/main"
    private const val NS_A = "http://schemas.openxmlformats.org/drawingml/2006/main"
    private const val NS_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val REL_BASE = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    fun export(course: Course): ByteArray {
        val scenes = course.scenes.ifEmpty {
            listOf(Scene(title = course.title.ifBlank { "COGNARA 课堂" }, body = course.summary))
        }
        val parts = linkedMapOf<String, String>()
        parts["[Content_Types].xml"] = contentTypes(scenes.size)
        parts["_rels/.rels"] = packageRels()
        parts["ppt/presentation.xml"] = presentation(scenes.size)
        parts["ppt/_rels/presentation.xml.rels"] = presentationRels(scenes.size)
        parts["ppt/slideMasters/slideMaster1.xml"] = slideMaster()
        parts["ppt/slideMasters/_rels/slideMaster1.xml.rels"] = slideMasterRels()
        parts["ppt/slideLayouts/slideLayout1.xml"] = slideLayout()
        parts["ppt/slideLayouts/_rels/slideLayout1.xml.rels"] = slideLayoutRels()
        parts["ppt/theme/theme1.xml"] = theme()
        scenes.forEachIndexed { index, scene ->
            val n = index + 1
            parts["ppt/slides/slide$n.xml"] = slide(scene, index)
            parts["ppt/slides/_rels/slide$n.xml.rels"] = slideRels()
        }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            parts.forEach { (name, xml) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun xmlHeader(body: String): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" + "\n" + body

    private fun esc(text: String): String = buildString(text.length) {
        for (c in text) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                '\n', '\r', '\t' -> append(' ')
                else -> if (c.code >= 0x20) append(c)
            }
        }
    }

    private fun contentTypes(slideCount: Int): String {
        val overrides = StringBuilder()
        overrides.append(
            """<Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>""",
        )
        overrides.append(
            """<Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>""",
        )
        overrides.append(
            """<Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>""",
        )
        overrides.append(
            """<Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>""",
        )
        for (n in 1..slideCount) {
            overrides.append(
                """<Override PartName="/ppt/slides/slide$n.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""",
            )
        }
        return xmlHeader(
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
                """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
                """<Default Extension="xml" ContentType="application/xml"/>""" +
                overrides.toString() + "</Types>",
        )
    }

    private fun packageRels(): String = xmlHeader(
        """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="$REL_BASE/officeDocument" Target="ppt/presentation.xml"/>""" +
            "</Relationships>",
    )

    private fun presentation(slideCount: Int): String {
        val ids = StringBuilder()
        for (n in 1..slideCount) {
            // rId1 is the master; slides start at rId2.
            ids.append("""<p:sldId id="${255 + n}" r:id="rId${n + 1}"/>""")
        }
        return xmlHeader(
            """<p:presentation xmlns:a="$NS_A" xmlns:r="$NS_R" xmlns:p="$NS_P">""" +
                """<p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst>""" +
                "<p:sldIdLst>$ids</p:sldIdLst>" +
                """<p:sldSz cx="12192000" cy="6858000" type="screen16x9"/>""" +
                """<p:notesSz cx="6858000" cy="9144000"/>""" +
                "</p:presentation>",
        )
    }

    private fun presentationRels(slideCount: Int): String {
        val rels = StringBuilder()
        rels.append(
            """<Relationship Id="rId1" Type="$REL_BASE/slideMaster" Target="slideMasters/slideMaster1.xml"/>""",
        )
        for (n in 1..slideCount) {
            rels.append(
                """<Relationship Id="rId${n + 1}" Type="$REL_BASE/slide" Target="slides/slide$n.xml"/>""",
            )
        }
        rels.append(
            """<Relationship Id="rId${slideCount + 2}" Type="$REL_BASE/theme" Target="theme/theme1.xml"/>""",
        )
        return xmlHeader(
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$rels</Relationships>""",
        )
    }

    private fun groupShapeProps(): String =
        "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>" +
            "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/>" +
            "<a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>"

    private fun slideMaster(): String = xmlHeader(
        """<p:sldMaster xmlns:a="$NS_A" xmlns:r="$NS_R" xmlns:p="$NS_P">""" +
            "<p:cSld><p:spTree>" + groupShapeProps() + "</p:spTree></p:cSld>" +
            """<p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" """ +
            """accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>""" +
            """<p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>""" +
            "<p:txStyles>" +
            """<p:titleStyle><a:lvl1pPr algn="l"><a:defRPr sz="3200" b="1"/></a:lvl1pPr></p:titleStyle>""" +
            """<p:bodyStyle><a:lvl1pPr algn="l"><a:defRPr sz="1800"/></a:lvl1pPr></p:bodyStyle>""" +
            """<p:otherStyle><a:lvl1pPr algn="l"><a:defRPr sz="1800"/></a:lvl1pPr></p:otherStyle>""" +
            "</p:txStyles></p:sldMaster>",
    )

    private fun slideMasterRels(): String = xmlHeader(
        """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="$REL_BASE/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>""" +
            """<Relationship Id="rId2" Type="$REL_BASE/theme" Target="../theme/theme1.xml"/>""" +
            "</Relationships>",
    )

    private fun slideLayout(): String = xmlHeader(
        """<p:sldLayout xmlns:a="$NS_A" xmlns:r="$NS_R" xmlns:p="$NS_P" type="blank" preserve="1">""" +
            """<p:cSld name="Blank"><p:spTree>""" + groupShapeProps() + "</p:spTree></p:cSld>" +
            "<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>",
    )

    private fun slideLayoutRels(): String = xmlHeader(
        """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="$REL_BASE/slideMaster" Target="../slideMasters/slideMaster1.xml"/>""" +
            "</Relationships>",
    )

    private fun slideRels(): String = xmlHeader(
        """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="$REL_BASE/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>""" +
            "</Relationships>",
    )

    private fun theme(): String = xmlHeader(
        """<a:theme xmlns:a="$NS_A" name="COGNARA"><a:themeElements>""" +
            """<a:clrScheme name="COGNARA">""" +
            """<a:dk1><a:sysClr val="windowText" lastClr="000000"/></a:dk1>""" +
            """<a:lt1><a:sysClr val="window" lastClr="FFFFFF"/></a:lt1>""" +
            """<a:dk2><a:srgbClr val="1F3864"/></a:dk2>""" +
            """<a:lt2><a:srgbClr val="E7E6E6"/></a:lt2>""" +
            """<a:accent1><a:srgbClr val="4472C4"/></a:accent1>""" +
            """<a:accent2><a:srgbClr val="ED7D31"/></a:accent2>""" +
            """<a:accent3><a:srgbClr val="A5A5A5"/></a:accent3>""" +
            """<a:accent4><a:srgbClr val="FFC000"/></a:accent4>""" +
            """<a:accent5><a:srgbClr val="5B9BD5"/></a:accent5>""" +
            """<a:accent6><a:srgbClr val="70AD47"/></a:accent6>""" +
            """<a:hlink><a:srgbClr val="0563C1"/></a:hlink>""" +
            """<a:folHlink><a:srgbClr val="954F72"/></a:folHlink>""" +
            "</a:clrScheme>" +
            """<a:fontScheme name="COGNARA">""" +
            """<a:majorFont><a:latin typeface="Calibri"/><a:ea typeface="Microsoft YaHei"/><a:cs typeface=""/></a:majorFont>""" +
            """<a:minorFont><a:latin typeface="Calibri"/><a:ea typeface="Microsoft YaHei"/><a:cs typeface=""/></a:minorFont>""" +
            "</a:fontScheme>" +
            """<a:fmtScheme name="COGNARA">""" +
            "<a:fillStyleLst>" +
            """<a:solidFill><a:schemeClr val="phClr"/></a:solidFill>""" +
            """<a:gradFill rotWithShape="1"><a:gsLst>""" +
            """<a:gs pos="0"><a:schemeClr val="phClr"><a:tint val="50000"/><a:satMod val="300000"/></a:schemeClr></a:gs>""" +
            """<a:gs pos="100000"><a:schemeClr val="phClr"><a:shade val="30000"/><a:satMod val="200000"/></a:schemeClr></a:gs>""" +
            """</a:gsLst><a:lin ang="16200000" scaled="1"/></a:gradFill>""" +
            """<a:gradFill rotWithShape="1"><a:gsLst>""" +
            """<a:gs pos="0"><a:schemeClr val="phClr"><a:shade val="51000"/><a:satMod val="130000"/></a:schemeClr></a:gs>""" +
            """<a:gs pos="100000"><a:schemeClr val="phClr"><a:shade val="94000"/><a:satMod val="135000"/></a:schemeClr></a:gs>""" +
            """</a:gsLst><a:lin ang="16200000" scaled="0"/></a:gradFill>""" +
            "</a:fillStyleLst>" +
            "<a:lnStyleLst>" +
            """<a:ln w="6350" cap="flat" cmpd="sng" algn="ctr"><a:solidFill><a:schemeClr val="phClr"><a:shade val="95000"/><a:satMod val="103000"/></a:schemeClr></a:solidFill><a:prstDash val="solid"/></a:ln>""" +
            """<a:ln w="12700" cap="flat" cmpd="sng" algn="ctr"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:prstDash val="solid"/></a:ln>""" +
            """<a:ln w="19050" cap="flat" cmpd="sng" algn="ctr"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:prstDash val="solid"/></a:ln>""" +
            "</a:lnStyleLst>" +
            "<a:effectStyleLst>" +
            "<a:effectStyle><a:effectLst/></a:effectStyle>" +
            "<a:effectStyle><a:effectLst/></a:effectStyle>" +
            """<a:effectStyle><a:effectLst><a:outerShdw blurRad="57150" dist="19050" dir="5400000" algn="ctr" rotWithShape="0"><a:srgbClr val="000000"><a:alpha val="63000"/></a:srgbClr></a:outerShdw></a:effectLst></a:effectStyle>""" +
            "</a:effectStyleLst>" +
            "<a:bgFillStyleLst>" +
            """<a:solidFill><a:schemeClr val="phClr"/></a:solidFill>""" +
            """<a:solidFill><a:schemeClr val="phClr"><a:tint val="95000"/><a:satMod val="170000"/></a:schemeClr></a:solidFill>""" +
            """<a:gradFill rotWithShape="1"><a:gsLst>""" +
            """<a:gs pos="0"><a:schemeClr val="phClr"><a:tint val="93000"/><a:satMod val="150000"/></a:schemeClr></a:gs>""" +
            """<a:gs pos="100000"><a:schemeClr val="phClr"><a:shade val="63000"/><a:satMod val="120000"/></a:schemeClr></a:gs>""" +
            """</a:gsLst><a:lin ang="5400000" scaled="0"/></a:gradFill>""" +
            "</a:bgFillStyleLst>" +
            "</a:fmtScheme></a:themeElements></a:theme>",
    )

    private fun textShape(
        id: Int,
        name: String,
        placeholderType: String,
        placeholderIdx: Int?,
        offX: Long,
        offY: Long,
        extCx: Long,
        extCy: Long,
        lines: List<String>,
        fontSize: Int,
        bold: Boolean,
    ): String {
        val idxAttr = placeholderIdx?.let { " idx=\"$it\"" } ?: ""
        val paragraphs = lines.joinToString("") { line ->
            """<a:p><a:r><a:rPr lang="zh-CN" sz="$fontSize"${if (bold) " b=\"1\"" else ""}/>""" +
                "<a:t>${esc(line)}</a:t></a:r>" +
                """<a:endParaRPr lang="zh-CN" sz="$fontSize"/></a:p>"""
        }
        return "<p:sp>" +
            "<p:nvSpPr><p:cNvPr id=\"$id\" name=\"${esc(name)}\"/>" +
            """<p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr>""" +
            """<p:nvPr><p:ph type="$placeholderType"$idxAttr/></p:nvPr></p:nvSpPr>""" +
            "<p:spPr><a:xfrm><a:off x=\"$offX\" y=\"$offY\"/><a:ext cx=\"$extCx\" cy=\"$extCy\"/></a:xfrm></p:spPr>" +
            "<p:txBody><a:bodyPr wrap=\"square\"><a:normAutofit/></a:bodyPr><a:lstStyle/>" +
            paragraphs +
            "</p:txBody></p:sp>"
    }

    private fun slide(scene: Scene, index: Int): String {
        val lines = mutableListOf<String>()
        if (scene.body.isNotBlank()) lines.add(scene.body.take(300))
        scene.bullets.forEach { lines.add("• $it") }
        if (scene.formula.isNotBlank()) lines.add("公式：${scene.formula}")
        scene.questions.forEachIndexed { qi, q -> lines.add("测验 ${qi + 1}：${q.prompt}") }
        scene.milestones.forEach { lines.add("里程碑：${it.title}") }
        scene.gamePairs.forEach { lines.add("配对：$it") }
        if (scene.mindNodes.isNotEmpty()) lines.add(scene.mindNodes.joinToString(" · "))
        if (lines.isEmpty()) lines.add(scene.narration.take(300))
        val title = scene.title.ifBlank { "场景 ${index + 1}" }
        return xmlHeader(
            """<p:sld xmlns:a="$NS_A" xmlns:r="$NS_R" xmlns:p="$NS_P">""" +
                "<p:cSld><p:spTree>" + groupShapeProps() +
                textShape(
                    id = 2, name = "Title 1", placeholderType = "title", placeholderIdx = null,
                    offX = 457200, offY = 274638, extCx = 11277600, extCy = 1143000,
                    lines = listOf(title), fontSize = 3200, bold = true,
                ) +
                textShape(
                    id = 3, name = "Content 1", placeholderType = "body", placeholderIdx = 1,
                    offX = 457200, offY = 1600200, extCx = 11277600, extCy = 4572000,
                    lines = lines.take(14).map { it.take(220) }, fontSize = 1800, bold = false,
                ) +
                "</p:spTree></p:cSld>" +
                "<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>",
        )
    }
}
