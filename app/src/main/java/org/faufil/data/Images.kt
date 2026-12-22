package org.faufil.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File
import java.io.IOException

object Images {
    private const val MAX = 1200

    /** Réduit une photo, la remet à l'endroit et l'enregistre sans ses métadonnées (lieu, appareil). */
    fun shrink(source: File, dest: File) {
        val bitmap = decode(source, MAX) ?: throw IOException("Image illisible")
        val scale = minOf(1f, MAX.toFloat() / maxOf(bitmap.width, bitmap.height))
        val matrix = Matrix().apply { postScale(scale, scale); postRotate(rotation(source)) }
        val upright = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        dest.outputStream().use { if (!upright.compress(Bitmap.CompressFormat.JPEG, 85, it)) throw IOException("Écriture impossible") }
    }

    /** Décode à une taille voisine de [size], sans jamais charger la photo entière en mémoire. */
    fun decode(file: File, size: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        if (options.outWidth <= 0) return null
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= size) options.inSampleSize *= 2
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(file.path, options)
    }

    // Android redresse lui-même les HEIC ; seuls les JPEG dépendent de l'étiquette EXIF.
    private fun rotation(file: File): Float {
        if (file.inputStream().use { it.read() } != 0xFF) return 0f
        return when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }
}
