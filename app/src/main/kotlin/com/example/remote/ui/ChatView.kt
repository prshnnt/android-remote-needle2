package com.example.remote.ui

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.remote.R

/** The message list: user bubbles on the right, replies and errors on the left. */
class ChatView(
    private val scroll: ScrollView,
    private val messages: LinearLayout,
    private val emptyState: View
) {

    fun addUser(text: String) = add(text, R.drawable.bg_bubble_user, R.color.text_primary, Gravity.END)

    fun addReply(text: String) = add(text, R.drawable.bg_bubble_reply, R.color.text_primary, Gravity.START)

    fun addError(text: String) = add(text, R.drawable.bg_bubble_error, R.color.error_text, Gravity.START)

    /** A full-width card, such as a recording in progress or a saved photo. */
    fun addCard(card: View) {
        val margin = (10 * messages.resources.displayMetrics.density).toInt()
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = margin }
        emptyState.visibility = View.GONE
        messages.addView(card, params)
        scroll.post { scroll.smoothScrollTo(0, messages.bottom) }
    }

    private fun add(text: String, background: Int, textColor: Int, side: Int) {
        val context = messages.context
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val bubble = TextView(context).apply {
            this.text = text
            textSize = 15f
            setTextColor(context.getColor(textColor))
            setBackgroundResource(background)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setTextIsSelectable(true)
            maxWidth = (context.resources.displayMetrics.widthPixels * 0.82f).toInt()
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = side
            bottomMargin = dp(10)
        }
        emptyState.visibility = View.GONE
        messages.addView(bubble, params)
        scroll.post { scroll.smoothScrollTo(0, messages.bottom) }
    }
}
