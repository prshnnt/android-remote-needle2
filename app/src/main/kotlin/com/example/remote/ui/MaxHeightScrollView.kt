package com.example.remote.ui

import android.content.Context
import android.util.AttributeSet
import android.widget.ScrollView

/** Grows with its content up to 40% of the screen, then scrolls. */
class MaxHeightScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ScrollView(context, attrs) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val limit = (resources.displayMetrics.heightPixels * 0.4f).toInt()
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST))
    }
}
