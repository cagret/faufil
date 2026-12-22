package org.faufil.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File

/** Vignettes de première page, gardées en mémoire et dans le cache (recalculables). */
class Covers(context: Context, private val library: Library) {
    companion object {
        private const val IMAGE = "image:"
        fun imageKey(name: String) = IMAGE + name
        fun isImage(key: String) = key.startsWith(IMAGE)
    }

    private val dir = File(context.cacheDir, "covers").apply { mkdirs() }
    private val memory = object : LruCache<String, Bitmap>(16 shl 20) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun cached(sha: String): Bitmap? = memory.get(sha)

    /** [key] est l'empreinte d'un PDF, ou [imageKey] pour une photo. */
    fun load(key: String): Bitmap? = cached(key) ?: (
        if (key.startsWith(IMAGE)) Images.decode(library.imageOf(key.removePrefix(IMAGE)), 480)
        else pngFor(key)?.let { BitmapFactory.decodeFile(it.path) }
    )?.also { memory.put(key, it) }

    /** Pour la fiche, où l'image occupe tout l'écran. Trop lourde pour rester en mémoire. */
    fun loadBig(key: String): Bitmap? =
        if (key.startsWith(IMAGE)) Images.decode(library.imageOf(key.removePrefix(IMAGE)), 1200)
        else Pdf.cover(library.fileOf(key), 1000)

    @Synchronized
    fun pngFor(sha: String): File? {
        val png = File(dir, "$sha.png")
        if (png.exists()) return png
        val bitmap = Pdf.cover(library.fileOf(sha), 480) ?: return null
        dir.mkdirs()
        val part = File(dir, "$sha.part")
        part.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return png.takeIf { part.renameTo(png) }
    }
}
