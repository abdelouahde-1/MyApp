package com.teacher.gradebook

import com.teacher.gradebook.ocr.ImageCleaner
import com.teacher.gradebook.ocr.NameExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OcrTest {
    private fun resource(name: String) = javaClass.classLoader!!.getResource("ocr/$name")!!

    /** Text Tesseract read from a photo of a Massar-style list (28 students), after [ImageCleaner]. */
    @Test fun namesFromMassarList() {
        for (file in listOf("massar-ara.txt", "massar-ara-fra.txt")) {
            val names = NameExtractor.extract(resource(file).readText())
            assertTrue("$file: ${names.size} names\n${names.joinToString("\n")}", names.size in 27..28)
            assertTrue(names.toString(), "العلوي أمين" in names)
            assertTrue(names.toString(), "بنجلون فاطمة الزهراء" in names)
            assertTrue(names.toString(), "الطاهري عبد الرحمان" in names)
            // No headers, codes or dates.
            assertTrue(names.toString(), names.none { n -> n.any { it.isDigit() } || "التلميذ" in n || "المملكة" in n || "وزارة" in n })
        }
    }

    @Test fun plainListsAndFrench() {
        assertEquals(
            listOf("Alaoui Amine", "Bennani Hiba", "Jean-Pierre Dupont"),
            NameExtractor.extract(
                "Liste des élèves\nClasse : 2BAC SH 1\n1  J130000000  ALAOUI Amine\n2 K130007919 BENNANI Hiba 02/02/2008\n" +
                    "3 D13 jean-pierre dupont\nSignature",
            ),
        )
        // A handwritten-style list without numbers: every line is a name.
        assertEquals(listOf("سارة التازي", "عمر الشرايبي"), NameExtractor.extract("سارة التازي\n\nعمر الشرايبي\n"))
    }

    /** Runs the clean-up on a photo and saves the result (build/ocr-cleaned.pgm) for checking with Tesseract. */
    @Test fun cleansPhoto() {
        // Binary PGM: "P5\n<w> <h>\n255\n" then one byte per pixel.
        val bytes = resource("massar-photo.pgm").readBytes()
        var pos = 0
        fun token(): String {
            while (bytes[pos].toInt().toChar().isWhitespace()) pos++
            val start = pos
            while (!bytes[pos].toInt().toChar().isWhitespace()) pos++
            return String(bytes, start, pos - start)
        }
        check(token() == "P5")
        val w = token().toInt(); val h = token().toInt(); token()
        pos++
        val gray = IntArray(w * h) { bytes[pos + it].toInt() and 0xFF }
        val out = ImageCleaner.clean(gray, w, h)
        val ink = out.ink.count { it }.toDouble() / (w * h)
        assertTrue("ink $ink", ink in 0.01..0.15)
        File("build/ocr-cleaned.pgm").outputStream().use { o ->
            o.write("P5\n$w $h\n255\n".toByteArray())
            o.write(ByteArray(w * h) { if (out.ink[it]) 0 else -1 })
        }
    }

    @Test fun findsSkew() {
        // Ink rows drawn with a slope of 3 degrees.
        val w = 600; val h = 400
        val ink = BooleanArray(w * h)
        val t = Math.tan(Math.toRadians(3.0))
        for (row in 40 until 360 step 30) for (x in 0 until w step 3) {
            val y = (row + x * t).toInt()
            if (y in 0 until h) ink[y * w + x] = true
        }
        assertEquals(3.0, ImageCleaner.skewAngle(ink, w, h), 0.25)
    }
}
