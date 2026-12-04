package com.teacher.gradebook.data

import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * A small .xlsx (Excel) writer: inline text, numbers and formulas with their computed values (so phone viewers that
 * don't calculate still show them), a few styles, column widths, frozen headers and right-to-left sheets.
 */
object Xlsx {
    enum class Style(val id: Int) {
        NORMAL(0), TITLE(1), HEADER(2), TEXT(3), MARK(4), MARK_FAIL(5), AVERAGE(6), AVERAGE_FAIL(7), SUBTLE(8), TOTAL_LABEL(9)
    }

    sealed interface Cell { val style: Style }
    data class Text(val text: String, override val style: Style = Style.TEXT) : Cell
    data class Num(val value: Double, override val style: Style = Style.MARK) : Cell
    /** [cached] is what the formula gives now: a Double, a String or null (empty). */
    data class Formula(val formula: String, val cached: Any?, override val style: Style) : Cell
    data class Empty(override val style: Style = Style.TEXT) : Cell

    class Sheet(val name: String) {
        val rows = mutableListOf<List<Cell>>()
        val widths = mutableMapOf<Int, Double>()
        val merges = mutableListOf<String>()
        var frozenRows = 0
        var frozenCols = 0
        var rightToLeft = false
        /** Row number (1-based) → height in points. */
        val heights = mutableMapOf<Int, Double>()
        fun row(vararg cells: Cell) = row(cells.toList())
        fun row(cells: List<Cell>) { rows += cells }
        /** Excel row number (1-based) of the next row to be added. */
        val nextRow get() = rows.size + 1
    }

    fun col(index: Int): String {
        var i = index; var s = ""
        do { s = ('A' + i % 26) + s; i = i / 26 - 1 } while (i >= 0)
        return s
    }

    fun sheetName(name: String, taken: Set<String>): String {
        val base = name.replace(Regex("[\\[\\]:*?/\\\\]"), "-").take(31).ifBlank { "Sheet" }
        var n = 2; var s = base
        while (s.lowercase() in taken.map { it.lowercase() }) s = base.take(28) + " " + n++
        return s
    }

    fun write(sheets: List<Sheet>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(path: String, xml: String) {
                zip.putNextEntry(ZipEntry(path)); zip.write(xml.toByteArray(Charsets.UTF_8)); zip.closeEntry()
            }
            val head = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" + "\n"
            put("[Content_Types].xml", head +
                """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
                """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
                """<Default Extension="xml" ContentType="application/xml"/>""" +
                """<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
                """<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
                sheets.indices.joinToString("") {
                    """<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
                } + "</Types>")
            put("_rels/.rels", head +
                """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
                "</Relationships>")
            put("xl/workbook.xml", head +
                """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
                "<sheets>" + sheets.withIndex().joinToString("") { (i, s) ->
                    """<sheet name="${esc(s.name)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>"""
                } + "</sheets><calcPr fullCalcOnLoad=\"1\"/></workbook>")
            put("xl/_rels/workbook.xml.rels", head +
                """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                sheets.indices.joinToString("") {
                    """<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>"""
                } +
                """<Relationship Id="rId${sheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""" +
                "</Relationships>")
            put("xl/styles.xml", head + STYLES)
            sheets.forEachIndexed { i, s -> put("xl/worksheets/sheet${i + 1}.xml", head + sheetXml(s)) }
        }
        return out.toByteArray()
    }

    private fun sheetXml(s: Sheet): String = buildString {
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        // Printing: as wide as the page.
        append("<sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr>")
        append("<sheetViews><sheetView workbookViewId=\"0\"")
        if (s.rightToLeft) append(" rightToLeft=\"1\"")
        append(">")
        if (s.frozenRows > 0 || s.frozenCols > 0) {
            val cell = col(s.frozenCols) + (s.frozenRows + 1)
            val pane = when {
                s.frozenRows > 0 && s.frozenCols > 0 -> "bottomRight"
                s.frozenRows > 0 -> "bottomLeft"
                else -> "topRight"
            }
            append("<pane")
            if (s.frozenCols > 0) append(" xSplit=\"${s.frozenCols}\"")
            if (s.frozenRows > 0) append(" ySplit=\"${s.frozenRows}\"")
            append(" topLeftCell=\"$cell\" activePane=\"$pane\" state=\"frozen\"/>")
            append("<selection pane=\"$pane\" activeCell=\"$cell\" sqref=\"$cell\"/>")
        }
        append("</sheetView></sheetViews>")
        append("<sheetFormatPr defaultRowHeight=\"18\"/>")
        if (s.widths.isNotEmpty()) {
            append("<cols>")
            s.widths.toSortedMap().forEach { (c, w) ->
                append("<col min=\"${c + 1}\" max=\"${c + 1}\" width=\"${num(w)}\" customWidth=\"1\"/>")
            }
            append("</cols>")
        }
        append("<sheetData>")
        s.rows.forEachIndexed { r, cells ->
            val rowNo = r + 1
            val height = s.heights[rowNo] ?: if (cells.any { it.style == Style.TITLE }) 28.0 else null
            append("<row r=\"$rowNo\"")
            if (height != null) append(" ht=\"${num(height)}\" customHeight=\"1\"")
            append(">")
            cells.forEachIndexed { c, cell ->
                val ref = col(c) + rowNo
                val st = cell.style.id
                when (cell) {
                    is Text -> append("<c r=\"$ref\" s=\"$st\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(cell.text)}</t></is></c>")
                    is Num -> append("<c r=\"$ref\" s=\"$st\"><v>${num(cell.value)}</v></c>")
                    is Formula -> when (val v = cell.cached) {
                        is Double -> append("<c r=\"$ref\" s=\"$st\"><f>${esc(cell.formula)}</f><v>${num(v)}</v></c>")
                        else -> append("<c r=\"$ref\" s=\"$st\" t=\"str\"><f>${esc(cell.formula)}</f><v>${esc(v?.toString() ?: "")}</v></c>")
                    }
                    is Empty -> append("<c r=\"$ref\" s=\"$st\"/>")
                }
            }
            append("</row>")
        }
        append("</sheetData>")
        if (s.merges.isNotEmpty()) {
            append("<mergeCells count=\"${s.merges.size}\">")
            s.merges.forEach { append("<mergeCell ref=\"$it\"/>") }
            append("</mergeCells>")
        }
        append("<pageMargins left=\"0.5\" right=\"0.5\" top=\"0.6\" bottom=\"0.6\" header=\"0.3\" footer=\"0.3\"/>")
        val wide = (s.rows.maxOfOrNull { it.size } ?: 0) > 4
        append("<pageSetup paperSize=\"9\" orientation=\"${if (wide) "landscape" else "portrait"}\" fitToWidth=\"1\" fitToHeight=\"0\"/>")
        append("</worksheet>")
    }

    private fun num(v: Double) =
        if (v % 1.0 == 0.0 && kotlin.math.abs(v) < 1e15) v.toLong().toString() else String.format(Locale.US, "%.10g", v).trimEnd('0').trimEnd('.')

    private fun esc(s: String) = s.filter { it == '\t' || it == '\n' || it >= ' ' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    // Fonts: 0 normal, 1 title, 2 header (bold white), 3 bold, 4 red, 5 bold red, 6 grey.
    // Fills: 0 none, 1 gray125 (required), 2 indigo, 3 light indigo.
    // Borders: 0 none, 1 thin grey.
    private const val STYLES =
        """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<numFmts count="1"><numFmt numFmtId="164" formatCode="0.00"/></numFmts>""" +
            """<fonts count="7">""" +
            """<font><sz val="11"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="15"/><color rgb="FF312E81"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><name val="Calibri"/></font>""" +
            """<font><sz val="11"/><color rgb="FFDC2626"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FFDC2626"/><name val="Calibri"/></font>""" +
            """<font><sz val="10"/><color rgb="FF6B7280"/><name val="Calibri"/></font>""" +
            """</fonts>""" +
            """<fills count="4"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FF4F46E5"/><bgColor indexed="64"/></patternFill></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FFE0E7FF"/><bgColor indexed="64"/></patternFill></fill></fills>""" +
            """<borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border>""" +
            """<border><left style="thin"><color rgb="FFD1D5DB"/></left><right style="thin"><color rgb="FFD1D5DB"/></right>""" +
            """<top style="thin"><color rgb="FFD1D5DB"/></top><bottom style="thin"><color rgb="FFD1D5DB"/></bottom><diagonal/></border></borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="10">""" +
            // 0 normal
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            // 1 title
            """<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"><alignment vertical="center"/></xf>""" +
            // 2 header
            """<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
            // 3 text
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>""" +
            // 4 mark
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center"/></xf>""" +
            // 5 mark below 10
            """<xf numFmtId="0" fontId="4" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center"/></xf>""" +
            // 6 average
            """<xf numFmtId="164" fontId="3" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center"/></xf>""" +
            // 7 average below 10
            """<xf numFmtId="164" fontId="5" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center"/></xf>""" +
            // 8 subtle
            """<xf numFmtId="0" fontId="6" fillId="0" borderId="0" xfId="0" applyFont="1"/>""" +
            // 9 total label
            """<xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
            """</cellXfs>""" +
            """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>""" +
            """</styleSheet>"""
}
