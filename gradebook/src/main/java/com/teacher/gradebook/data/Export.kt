package com.teacher.gradebook.data

import com.teacher.gradebook.data.Xlsx.Cell
import com.teacher.gradebook.data.Xlsx.Empty
import com.teacher.gradebook.data.Xlsx.Formula
import com.teacher.gradebook.data.Xlsx.Num
import com.teacher.gradebook.data.Xlsx.Style
import com.teacher.gradebook.data.Xlsx.Text
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Builds the Excel files of a class. */
object Export {
    const val MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    fun fileName(cls: Classroom, exam: Exam?) =
        (cls.name + " - " + (exam?.let { "Semester ${it.semester} ${it.name}" } ?: "All tests"))
            .replace(Regex("[\\\\/:*?\"<>|]"), "-") + ".xlsx"

    /** One test: the class list with the marks and the test's statistics. */
    fun oneTest(cls: Classroom, exam: Exam): ByteArray = Xlsx.write(listOf(testSheet(cls, exam, emptySet())))

    /** All tests of the class: a summary sheet (every test, semester and year averages) and one sheet per test. */
    fun allTests(cls: Classroom, exams: List<Exam>): ByteArray {
        val sheets = mutableListOf(summarySheet(cls, exams))
        for (e in exams) sheets += testSheet(cls, e, sheets.map { it.name }.toSet())
        return Xlsx.write(sheets)
    }

    private fun today() = LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))

    private fun isArabic(cls: Classroom) =
        cls.students.count { s -> s.name.any { it in '؀'..'ۿ' } } * 2 > cls.students.size

    private fun markCell(v: Double?): Cell =
        if (v == null) Empty(Style.MARK) else Num(v, if (v < PASS_MARK) Style.MARK_FAIL else Style.MARK)

    private fun avgCell(formula: String, v: Double?): Cell =
        Formula(formula, v, if (v != null && v < PASS_MARK) Style.AVERAGE_FAIL else Style.AVERAGE)

    private fun testSheet(cls: Classroom, exam: Exam, taken: Set<String>) = Xlsx.Sheet(Xlsx.sheetName(exam.short.replace(" · ", " "), taken)).apply {
        rightToLeft = isArabic(cls)
        widths += mapOf(0 to 6.0, 1 to 34.0, 2 to 12.0)
        row(Text("${cls.name} — ${exam.label}", Style.TITLE))
        merges += "A1:C1"
        row(Text("${cls.students.size} students · exported ${today()} · marks out of 20", Style.SUBTLE))
        merges += "A2:C2"
        row(Text("N°", Style.HEADER), Text("Student", Style.HEADER), Text("Mark /20", Style.HEADER))
        frozenRows = 3
        val first = nextRow
        cls.students.forEachIndexed { i, s -> row(Num((i + 1).toDouble(), Style.MARK), Text(s.name), markCell(s.mark(exam.id))) }
        val last = maxOf(first, nextRow - 1)
        val range = "C$first:C$last"
        val marks = cls.marksFor(exam.id)
        row(listOf())
        row(Empty(Style.TOTAL_LABEL), Text("Average", Style.TOTAL_LABEL), avgCell("IFERROR(AVERAGE($range),\"\")", cls.average(exam.id)))
        row(Empty(Style.TOTAL_LABEL), Text("Highest", Style.TOTAL_LABEL), avgCell("IF(COUNT($range)=0,\"\",MAX($range))", marks.maxOrNull()))
        row(Empty(Style.TOTAL_LABEL), Text("Lowest", Style.TOTAL_LABEL), avgCell("IF(COUNT($range)=0,\"\",MIN($range))", marks.minOrNull()))
        row(
            Empty(Style.TOTAL_LABEL), Text("Passed (10 or more)", Style.TOTAL_LABEL),
            Formula("COUNTIF($range,\">=10\")&\"/\"&COUNT($range)", "${marks.count { it >= PASS_MARK }}/${marks.size}", Style.AVERAGE),
        )
    }

    private fun summarySheet(cls: Classroom, exams: List<Exam>) = Xlsx.Sheet("All tests").apply {
        rightToLeft = isArabic(cls)
        // Columns: N°, Student, then for each semester its tests and its average, then the year average.
        data class Column(val header: String, val value: (Student, Int) -> Cell, val total: (String) -> Cell)
        val columns = mutableListOf<Column>()
        val semesterAvgCols = mutableListOf<Int>()
        for (sem in 1..2) {
            val tests = exams.filter { it.semester == sem }
            if (tests.isEmpty()) continue
            val firstCol = 2 + columns.size
            tests.forEach { e ->
                columns += Column("S$sem\n${e.name}", { s, _ -> markCell(s.mark(e.id)) }, { r -> avgCell("IFERROR(AVERAGE($r),\"\")", cls.average(e.id)) })
            }
            val from = Xlsx.col(firstCol); val to = Xlsx.col(firstCol + tests.size - 1)
            semesterAvgCols += 2 + columns.size
            columns += Column(
                "Semester $sem\naverage",
                { s, row -> avgCell("IFERROR(AVERAGE($from$row:$to$row),\"\")", s.semesterAverage(exams, sem)) },
                { r -> avgCell("IFERROR(AVERAGE($r),\"\")", cls.semesterAverage(exams, sem)) },
            )
        }
        val semRefs = semesterAvgCols.map { Xlsx.col(it) }
        columns += Column(
            "Year\naverage",
            { s, row -> avgCell("IFERROR(AVERAGE(${semRefs.joinToString(",") { "$it$row" }}),\"\")", s.yearAverage(exams)) },
            { r -> avgCell("IFERROR(AVERAGE($r),\"\")", average(cls.students.map { it.yearAverage(exams) })) },
        )

        val lastCol = Xlsx.col(1 + columns.size)
        widths += mapOf(0 to 6.0, 1 to 30.0)
        columns.indices.forEach { widths[2 + it] = 11.0 }
        row(Text("${cls.name} — all tests", Style.TITLE))
        merges += "A1:${lastCol}1"
        row(Text("${cls.students.size} students · exported ${today()} · marks out of 20", Style.SUBTLE))
        merges += "A2:${lastCol}2"
        heights[nextRow] = 32.0
        row(listOf(Text("N°", Style.HEADER), Text("Student", Style.HEADER)) + columns.map { Text(it.header, Style.HEADER) })
        frozenRows = 3
        frozenCols = 2
        val first = nextRow
        cls.students.forEachIndexed { i, s ->
            val r = nextRow
            row(listOf(Num((i + 1).toDouble(), Style.MARK), Text(s.name)) + columns.map { it.value(s, r) })
        }
        val last = maxOf(first, nextRow - 1)
        row(listOf())
        row(listOf(Empty(Style.TOTAL_LABEL), Text("Class average", Style.TOTAL_LABEL)) +
            columns.mapIndexed { i, c -> Xlsx.col(2 + i).let { col -> c.total("$col$first:$col$last") } })
    }
}
