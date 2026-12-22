package org.faufil.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import org.faufil.classify.Category

/**
 * Le trait propre à chaque rayon : une couleur et un pointillé, comme les tracés superposés
 * d'une planche de patrons.
 */
class StitchView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private companion object {
        val DASHES = arrayOf(floatArrayOf(9f, 6f), floatArrayOf(14f, 5f, 2f, 5f), floatArrayOf(3f, 5f))
    }

    private val density = resources.displayMetrics.density
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        strokeCap = Paint.Cap.ROUND
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    var category: Category? = null
        set(value) {
            field = value
            if (value != null) paint.color = value.thread
            if (value != null && value != Category.A_TRIER) {
                paint.pathEffect = DashPathEffect(DASHES[value.ordinal / THREADS.size].map { it * density }.toFloatArray(), 0f)
            } else {
                paint.pathEffect = null
            }
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        if (category == null) return
        path.rewind()
        if (width > height) {
            path.moveTo(paint.strokeWidth, height / 2f)
            path.lineTo(width - paint.strokeWidth, height / 2f)
        } else {
            path.moveTo(width / 2f, paint.strokeWidth)
            path.lineTo(width / 2f, height - paint.strokeWidth)
        }
        canvas.drawPath(path, paint)
    }
}
