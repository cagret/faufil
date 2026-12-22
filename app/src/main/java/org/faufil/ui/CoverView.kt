package org.faufil.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View.MeasureSpec
import android.widget.ImageView

/** Une image qui épouse la hauteur de sa carte au lieu de lui imposer celle de la photo. */
class CoverView(context: Context, attrs: AttributeSet?) : ImageView(context, attrs) {
    override fun onMeasure(width: Int, height: Int) {
        val fixed = MeasureSpec.getMode(height) == MeasureSpec.EXACTLY
        super.onMeasure(width, if (fixed) height else MeasureSpec.makeMeasureSpec(suggestedMinimumHeight, MeasureSpec.EXACTLY))
    }
}
