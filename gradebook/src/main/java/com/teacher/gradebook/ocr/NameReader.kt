package com.teacher.gradebook.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class ListLanguage(val label: String, val tesseract: String) {
    ARABIC("Arabic", "ara"),
    FRENCH("French / English", "fra"),
}

/** Reads student names from photos of class lists, on the phone (no internet). */
class NameReader(private val context: Context) {

    suspend fun read(uris: List<Uri>, language: ListLanguage, onPhoto: (Int) -> Unit = {}): List<String> =
        withContext(Dispatchers.Default) {
            val dataDir = installLanguageData()
            val api = TessBaseAPI()
            try {
                check(api.init(dataDir.absolutePath, language.tesseract)) { "Could not start text recognition" }
                api.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
                api.setVariable("user_defined_dpi", "300")
                uris.flatMapIndexed { i, uri ->
                    withContext(Dispatchers.Main) { onPhoto(i) }
                    val bitmap = cleanBitmap(loadBitmap(uri))
                    api.setImage(bitmap)
                    val text = api.utF8Text.orEmpty()
                    api.clear()
                    bitmap.recycle()
                    NameExtractor.extract(text)
                }.distinct()
            } finally {
                api.recycle()
            }
        }

    /** Copies the language files from the APK to storage the first time (Tesseract needs real files). */
    private fun installLanguageData(): File {
        val root = File(context.filesDir, "ocr")
        val dir = File(root, "tessdata").apply { mkdirs() }
        for (name in context.assets.list("tessdata").orEmpty()) {
            val target = File(dir, name)
            val size = context.assets.openFd("tessdata/$name").use { it.length }
            if (target.length() == size) continue
            val tmp = File(dir, "$name.tmp")
            context.assets.open("tessdata/$name").use { input -> tmp.outputStream().use { input.copyTo(it) } }
            tmp.renameTo(target)
        }
        return root
    }

    /** Opens the photo upright, at most about 2600 pixels long. */
    private fun loadBitmap(uri: Uri): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        val longSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (longSide / (sample * 2) >= 2000) sample *= 2
        val decoded = resolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Could not open the photo")
        val rotation = runCatching {
            resolver.openInputStream(uri).use { ExifInterface(it!!).rotationDegrees }
        }.getOrDefault(0)
        val scale = minOf(1f, 2600f / maxOf(decoded.width, decoded.height))
        if (rotation == 0 && scale == 1f) return decoded
        val m = Matrix().apply { postScale(scale, scale); postRotate(rotation.toFloat()) }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true).also {
            if (it !== decoded) decoded.recycle()
        }
    }

    private fun cleanBitmap(src: Bitmap): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        src.recycle()
        for (i in px.indices) {
            val c = px[i]
            px[i] = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
        }
        val cleaned = ImageCleaner.clean(px, w, h)
        for (i in px.indices) px[i] = if (cleaned.ink[i]) Color.BLACK else Color.WHITE
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}
