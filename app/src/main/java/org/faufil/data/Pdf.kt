package org.faufil.data

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import org.faufil.classify.Format
import java.io.File

object Pdf {
    class Info(val pages: Int, val format: Format)

    fun isPdf(file: File): Boolean {
        val head = ByteArray(1024)
        val n = file.inputStream().use { it.read(head) }
        return n > 0 && String(head, 0, n, Charsets.ISO_8859_1).contains("%PDF-")
    }

    /** Nombre de pages, et format papier de la plus grande des premières pages. Null si illisible (mot de passe…). */
    fun info(file: File): Info? = open(file) { pdf ->
        val sizes = (0 until minOf(pdf.pageCount, 5)).map { i ->
            pdf.openPage(i).use { minOf(it.width, it.height) to maxOf(it.width, it.height) }
        }
        Info(pdf.pageCount, sizes.maxByOrNull { it.first.toLong() * it.second }?.let { formatOf(it.first, it.second) } ?: Format.UNKNOWN)
    }

    /** Dimensions en points (1/72 pouce). */
    fun formatOf(short: Int, long: Int): Format {
        fun near(a: Int, b: Int) = short in a - 12..a + 12 && long in b - 12..b + 12
        return when {
            near(595, 842) -> Format.A4
            near(612, 792) -> Format.LETTER
            near(842, 1191) -> Format.A3
            // Les planches « A0 » sont souvent des rouleaux de 84 à 92 cm de large et de longueur libre.
            short >= 1600 && long >= 2300 -> Format.A0
            else -> Format.UNKNOWN
        }
    }

    fun cover(file: File, width: Int): Bitmap? = open(file) { pdf ->
        pdf.openPage(0).use { page ->
            val height = (width.toLong() * page.height / page.width).coerceIn(1, width * 2L).toInt()
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.WHITE)
                page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
    }

    // PdfRenderer n'accepte pas deux fils d'exécution à la fois, même sur des documents différents.
    @Synchronized
    private fun <T> open(file: File, block: (PdfRenderer) -> T): T? = try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use(block) }
    } catch (_: Exception) {
        null
    }
}
