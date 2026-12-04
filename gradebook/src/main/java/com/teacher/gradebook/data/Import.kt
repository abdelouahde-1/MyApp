package com.teacher.gradebook.data

import java.io.ByteArrayInputStream
import java.text.Normalizer
import java.util.zip.ZipInputStream

/** A test found in the file: semester and name, e.g. (1, "Test 2"). */
data class ExamRef(val semester: Int, val name: String) {
    val label get() = "S$semester · $name"
    fun matches(e: Exam) = e.semester == semester && Import.key(e.name) == Import.key(name)
}

data class ImportedStudent(val name: String, val marks: Map<ExamRef, Double>)

data class ImportResult(
    val students: List<ImportedStudent>,
    val exams: List<ExamRef>,
    /** Cells under a test column that weren't a mark from 0 to 20 (e.g. "abs"). */
    val skipped: Int,
)

class ImportException(message: String) : Exception(message)

/**
 * Reads students and marks from an Excel file (.xlsx) or a text file (.csv / .txt): files exported by this app
 * (Excel, or the CSV of the first version) and ordinary class lists. Columns are recognised by their headings.
 */
object Import {

    /** [defaultExam] receives marks from a column that is just "Mark" / "Note" (a one-test file). */
    fun read(bytes: ByteArray, defaultExam: Exam): ImportResult {
        val rows = when {
            bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() -> readXlsx(bytes)
            bytes.size >= 4 && (bytes[0].toInt() and 0xFF) == 0xD0 && (bytes[1].toInt() and 0xFF) == 0xCF ->
                throw ImportException("This is an old Excel file (.xls). Open it in Excel or Google Sheets and save it as .xlsx, then import it.")
            else -> readCsv(decodeText(bytes))
        }
        return fromTable(rows, defaultExam)
    }

    // ---------------------------------------------------------------- text files

    private fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xFF) == 0xFE)
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        if (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFE && (bytes[1].toInt() and 0xFF) == 0xFF)
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        val utf8 = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        // Not UTF-8 (e.g. saved by Excel on Windows as Arabic / Western code page).
        if ('\uFFFD' in utf8) {
            val arabic = String(bytes, charset("windows-1256"))
            return if (arabic.count { it in '\u0600'..'\u06FF' } > 0) arabic else String(bytes, charset("windows-1252"))
        }
        return utf8
    }

    /** CSV with "," ";" or tab between cells (the one used most in the first lines), with "quoted" cells. */
    fun readCsv(text: String): List<List<String>> {
        val sample = text.lineSequence().take(10).joinToString("\n")
        val sep = listOf(',', ';', '\t').maxBy { c -> sample.count { it == c } }
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { cell.append('"'); i++ }
                c == '"' && (quoted || cell.isEmpty()) -> quoted = !quoted
                quoted -> cell.append(c)
                c == sep -> { row += cell.toString(); cell.clear() }
                c == '\r' -> {}
                c == '\n' -> { row += cell.toString(); cell.clear(); rows += row; row = mutableListOf() }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); rows += row }
        return rows
    }

    // ---------------------------------------------------------------- Excel files

    /** The first sheet of an .xlsx file as rows of text. */
    fun readXlsx(bytes: ByteArray): List<List<String>> {
        val files = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.name.endsWith(".xml") || e.name.endsWith(".rels")) files[e.name.removePrefix("/")] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        val workbook = files["xl/workbook.xml"] ?: throw ImportException("This file isn't an Excel workbook.")
        val firstSheetId = Regex("<(?:\\w+:)?sheet\\b[^>]*?\\br:id=\"([^\"]+)\"").find(workbook)?.groupValues?.get(1)
            ?: Regex("<(?:\\w+:)?sheet\\b[^>]*?\\bid=\"([^\"]+)\"").find(workbook)?.groupValues?.get(1)
        val rels = files["xl/_rels/workbook.xml.rels"].orEmpty()
        val target = firstSheetId?.let { id ->
            Regex("<Relationship\\b[^>]*>").findAll(rels).map { it.value }
                .firstOrNull { attr(it, "Id") == id }?.let { attr(it, "Target") }
        }
        val sheetPath = when {
            target == null -> files.keys.filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }.minOrNull()
            target.startsWith("/") -> target.removePrefix("/")
            else -> "xl/" + target
        }
        val sheet = sheetPath?.let { files[it] } ?: throw ImportException("This Excel file has no sheet.")

        val shared = files["xl/sharedStrings.xml"]?.let { xml ->
            Regex("<(?:\\w+:)?si\\b[^>]*>(.*?)</(?:\\w+:)?si>", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { si ->
                texts(si.groupValues[1].replace(Regex("<(?:\\w+:)?rPh\\b.*?</(?:\\w+:)?rPh>", RegexOption.DOT_MATCHES_ALL), ""))
            }.toList()
        }.orEmpty()

        val rows = sortedMapOf<Int, MutableMap<Int, String>>()
        var lastRow = 0
        val rowRe = Regex("<(?:\\w+:)?row\\b([^>]*?)(?:/>|>(.*?)</(?:\\w+:)?row>)", RegexOption.DOT_MATCHES_ALL)
        val cellRe = Regex("<(?:\\w+:)?c\\b([^>]*?)(?:/>|>(.*?)</(?:\\w+:)?c>)", RegexOption.DOT_MATCHES_ALL)
        for (rm in rowRe.findAll(sheet)) {
            val r = attr(rm.groupValues[1], "r")?.toIntOrNull() ?: (lastRow + 1)
            lastRow = r
            var lastCol = -1
            for (cm in cellRe.findAll(rm.groupValues[2])) {
                val a = cm.groupValues[1]
                val col = attr(a, "r")?.let { colIndex(it) } ?: (lastCol + 1)
                lastCol = col
                val body = cm.groupValues[2]
                val v = Regex("<(?:\\w+:)?v>(.*?)</(?:\\w+:)?v>", RegexOption.DOT_MATCHES_ALL).find(body)?.groupValues?.get(1)?.let(::unescape)
                val value = when (attr(a, "t")) {
                    "s" -> v?.toIntOrNull()?.let { shared.getOrNull(it) }
                    "inlineStr" -> texts(body)
                    "b" -> if (v == "1") "TRUE" else "FALSE"
                    else -> v?.let { cleanNumber(it) }
                } ?: continue
                rows.getOrPut(r) { mutableMapOf() }[col] = value
            }
        }
        if (rows.isEmpty()) return emptyList()
        return (1..rows.lastKey()).map { r ->
            val cells = rows[r] ?: return@map emptyList()
            List((cells.keys.maxOrNull() ?: -1) + 1) { cells[it].orEmpty() }
        }
    }

    private fun attr(tag: String, name: String) =
        Regex("(?:^|\\s)(?:\\w+:)?$name=\"([^\"]*)\"").find(tag)?.groupValues?.get(1)

    private fun texts(xml: String) = Regex("<(?:\\w+:)?t\\b[^>]*>(.*?)</(?:\\w+:)?t>", RegexOption.DOT_MATCHES_ALL)
        .findAll(xml).joinToString("") { unescape(it.groupValues[1]) }

    private fun unescape(s: String) = s
        .replace(Regex("&#x([0-9a-fA-F]+);")) { it.groupValues[1].toInt(16).toChar().toString() }
        .replace(Regex("&#(\\d+);")) { it.groupValues[1].toInt().toChar().toString() }
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    /** "15.500000000000002" → "15.5". */
    private fun cleanNumber(v: String): String {
        val d = v.toDoubleOrNull() ?: return v
        return formatMark(d).ifEmpty { v }
    }

    private fun colIndex(ref: String): Int {
        var n = 0
        for (c in ref) { if (!c.isLetter()) break; n = n * 26 + (c.uppercaseChar() - 'A' + 1) }
        return n - 1
    }

    // ---------------------------------------------------------------- columns

    /** For comparing names and headings: lower case, no accents, same Arabic letter forms, single spaces. */
    fun key(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}"), "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ى', 'ي').replace('ة', 'ه').replace("ـ", "")
        .replace(Regex("[\\s\u00A0]+"), " ").trim()

    private enum class Kind { FULL_NAME, FAMILY_NAME, FIRST_NAME, MARK, SKIP }
    private data class Column(val index: Int, val kind: Kind, val exam: ExamRef? = null)

    private val fullName = setOf("student", "students", "name", "full name", "student name", "nom complet", "nom et prenom",
        "eleve", "nom de l'eleve", "التلميذ", "اسم التلميذ", "الاسم الكامل", "الاسم و النسب", "الاسم والنسب", "النسب و الاسم", "النسب والاسم")
    private val familyName = setOf("nom", "last name", "family name", "surname", "النسب", "الاسم العائلي")
    private val firstName = setOf("prenom", "first name", "الاسم", "اسم", "الاسم الشخصي")
    private val skipWords = listOf("average", "moyenne", "moy", "avg", "معدل", "المعدل", "rank", "rang", "code", "massar", "مسار",
        "date", "naissance", "ازدياد", "رقم", "n°", "no", "num", "numero", "observation", "ملاحظ", "sexe", "الجنس", "total", "المجموع")
    private val testWords = "test|t|devoir|dev|ds|controle|cc|exam|examen|evaluation|interro|فرض|الفرض|اختبار|امتحان|مراقبه"
    private val markWords = setOf("mark", "marks", "note", "notes", "score", "النقطه", "النقط", "العلامه")

    private fun classify(index: Int, header: String, defaultExam: Exam): Column {
        val h = key(header.replace('\n', ' ')).replace(Regex("\\(?/ ?20\\)?"), "").replace(Regex("\\s*sur 20"), "").trim()
        if (h.isEmpty()) return Column(index, Kind.SKIP)
        if (h in fullName) return Column(index, Kind.FULL_NAME)
        if (h in familyName) return Column(index, Kind.FAMILY_NAME)
        if (h in firstName) return Column(index, Kind.FIRST_NAME)
        if (h in markWords) return Column(index, Kind.MARK, ExamRef(defaultExam.semester, defaultExam.name))
        if (skipWords.any { w -> h == w || h.startsWith("$w ") || h.endsWith(" $w") || (w.length > 3 && w in h) })
            return Column(index, Kind.SKIP)
        examRef(h, defaultExam.semester)?.let { return Column(index, Kind.MARK, it) }
        return Column(index, Kind.SKIP)
    }

    /** "s1 t2", "s1 test 2", "semester 1 · project", "semestre 2 - devoir 1", "devoir 3", "فرض 2"… */
    private fun examRef(h: String, defaultSemester: Int): ExamRef? {
        val sem = Regex("^(?:s|sem|semester|semestre|الاسدس|الدوره)\\s*([12])\\s*[·.:\\-–—]?\\s*(.*)$").find(h)
        val (semester, rest) = if (sem != null) sem.groupValues[1].toInt() to sem.groupValues[2].trim() else defaultSemester to h
        if (rest.isEmpty()) return null
        Regex("^(?:$testWords)\\s*(?:n°|no|n)?\\s*(\\d{1,2})$").find(rest)?.let { return ExamRef(semester, "Test ${it.groupValues[1].toInt()}") }
        // Any other heading after "S1" / "Semester 1" is a test of that name (e.g. "S1 Project").
        return if (sem != null) ExamRef(semester, rest.replaceFirstChar { it.uppercase() }) else null
    }

    /** In a one-test file exported by this app, the title says which test it is: "2BAC SH 1 — Semester 1 · Test 2". */
    private fun examFromTitle(rows: List<List<String>>): ExamRef? = rows.asSequence().flatten().firstNotNullOfOrNull { cell ->
        Regex("Semester ([12]) · (.+)$").find(cell.trim())?.let { ExamRef(it.groupValues[1].toInt(), it.groupValues[2].trim()) }
    }

    fun fromTable(rows: List<List<String>>, defaultExam: Exam): ImportResult {
        val table = rows.map { r -> r.map { it.trim() } }.filter { r -> r.any { it.isNotEmpty() } }
        if (table.isEmpty()) throw ImportException("The file is empty.")

        // The heading row: the first of the first 15 rows with a name column.
        val headerAt = table.take(15).indexOfFirst { row ->
            row.withIndex().any { (i, c) -> classify(i, c, defaultExam).kind in setOf(Kind.FULL_NAME, Kind.FAMILY_NAME, Kind.FIRST_NAME) }
        }
        val titleExam = if (headerAt > 0) examFromTitle(table.take(headerAt)) else null
        val defaultForColumns = titleExam?.let { Exam(semester = it.semester, name = it.name) } ?: defaultExam

        val columns: List<Column>
        val body: List<List<String>>
        if (headerAt >= 0) {
            columns = table[headerAt].mapIndexed { i, h -> classify(i, h, defaultForColumns) }
            body = table.drop(headerAt + 1)
        } else {
            // No headings: a plain list. Names are in the column with the most text.
            val width = table.maxOf { it.size }
            val nameCol = (0 until width).maxBy { c -> table.count { r -> r.getOrNull(c).orEmpty().any { it.isLetter() } } }
            columns = listOf(Column(nameCol, Kind.FULL_NAME))
            body = table
        }

        val full = columns.firstOrNull { it.kind == Kind.FULL_NAME }
        val family = columns.firstOrNull { it.kind == Kind.FAMILY_NAME }
        val first = columns.firstOrNull { it.kind == Kind.FIRST_NAME }
        val markCols = columns.filter { it.kind == Kind.MARK }.distinctBy { it.exam }
        var skipped = 0

        val students = body.mapNotNull { row ->
            fun at(c: Column?) = c?.let { row.getOrNull(it.index) }.orEmpty()
            val name = (if (full != null) at(full) else listOf(at(family), at(first)).filter { it.isNotEmpty() }.joinToString(" "))
                .replace(Regex("\\s+"), " ").trim()
            // Totals and other rows without a real name.
            if (name.isEmpty() || name.none { it.isLetter() } || key(name) in setOf("class average", "average", "moyenne", "highest",
                    "lowest", "passed (10 or more)", "معدل القسم", "total")) return@mapNotNull null
            val marks = markCols.mapNotNull { c ->
                val text = at(c)
                when (val m = parseMark(text)) {
                    is MarkInput.Valid -> c.exam!! to Math.round(m.value * 100) / 100.0
                    MarkInput.Blank -> null
                    MarkInput.Invalid -> { skipped++; null }
                }
            }.toMap()
            ImportedStudent(name, marks)
        }
        if (students.isEmpty()) throw ImportException("No student names found. The file needs a column of names (e.g. \"Student\", \"Nom\" or \"الاسم\").")
        return ImportResult(students, markCols.mapNotNull { it.exam }, skipped)
    }
}
