package com.teacher.gradebook.ocr

/**
 * Turns the text read from a photo of a class list into student names.
 *
 * Class lists (e.g. printed from Massar) are tables: number, student code, family name, first name, date of birth.
 * Row numbers, codes and dates contain digits, so they are dropped word by word; header lines (ministry, school,
 * column titles) are dropped by their key words.
 */
object NameExtractor {
    private val headerWords = setOf(
        // Arabic
        "المملكة", "المغربية", "وزارة", "الأكاديمية", "الاكاديمية", "الجهوية", "المديرية", "الإقليمية", "المؤسسة", "لائحة",
        "القسم", "السنة", "الدراسية", "رقم", "التلميذ", "التلاميذ", "النسب", "الاسم", "الإسم", "تاريخ", "الازدياد", "الإزدياد",
        "الجنس", "المستوى", "الأستاذ", "الاستاذ", "المادة", "مسار", "مكان", "النقطة", "الملاحظات", "التربية", "الوطنية", "ثانوية",
        "إعدادية", "اعدادية", "مدرسة", "الدورة", "الفرض", "الأسدس", "المجموع",
        // French
        "royaume", "maroc", "ministère", "ministere", "académie", "academie", "direction", "établissement", "etablissement",
        "liste", "élèves", "eleves", "classe", "nom", "prénom", "prenom", "code", "date", "naissance", "massar", "sexe",
        "niveau", "année", "annee", "scolaire", "lycée", "lycee", "collège", "college", "professeur", "matière", "matiere", "note",
        "n°", "observations",
    )

    private val invisible = Regex("[​-‏‪-‮⁦-⁩ـ]") // bidi marks and tatweel
    private val separators = Regex("[|!\"“”«»()\\[\\]{}<>_=+*#,;.؛،]")

    private fun isArabicLetter(c: Char) = c in 'ء'..'ي' || c in 'ٱ'..'ۓ' || c in 'ً'..'ْ'
    private fun isLatinLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in 'À'..'ÿ'

    private fun isArabicWord(w: String) = w.length >= 2 && w.all(::isArabicLetter)
    private fun isLatinWord(w: String) = w.length >= 2 && w.all { isLatinLetter(it) || it == '\'' || it == '-' } && w.any(::isLatinLetter)

    private data class Line(val words: List<String>, val hasDigits: Boolean, val arabic: Boolean)

    fun extract(text: String): List<String> {
        val lines = text.lines().mapNotNull { raw ->
            val line = raw.replace(invisible, "")
            if (line.contains(':')) return@mapNotNull null // "القسم: 2BAC SH 1", "Classe : …"
            val tokens = line.replace(separators, " ").split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (tokens.any { it.lowercase() in headerWords }) return@mapNotNull null
            val arabicWords = tokens.filter(::isArabicWord)
            val latinWords = tokens.filter(::isLatinWord)
            val arabic = arabicWords.isNotEmpty()
            // On an Arabic line, Latin "words" are misread codes or noise.
            val words = if (arabic) arabicWords else latinWords
            if (words.isEmpty() || words.none { it.length >= 3 }) return@mapNotNull null
            Line(words.take(6), line.any { it.isDigit() }, arabic)
        }
        // A table: names are on the numbered rows, so drop loose lines (titles, signatures…).
        val numbered = lines.count { it.hasDigits }
        val rows = if (numbered >= 3 && numbered * 2 >= lines.size) lines.filter { it.hasDigits } else lines
        return rows.map { l -> l.words.joinToString(" ") { if (l.arabic) it else it.capitalized() } }.distinct()
    }

    private fun String.capitalized() = lowercase().split('-').joinToString("-") { p -> p.replaceFirstChar { it.uppercase() } }
}
