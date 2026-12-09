package com.example.remote.ui

import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.remote.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Renders user prompt pills on the right and elevated assistant execution cards
 * (with circular icon container, tabular mono timestamp, and pill status badge) on the left.
 */
class ChatView(
    private val scroll: ScrollView,
    private val messages: LinearLayout,
    private val emptyState: View
) {

    fun addUser(text: String) {
        val context = messages.context
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val bubble = TextView(context).apply {
            this.text = text
            setTextAppearance(R.style.TextAppearance_App_BodyMd)
            setTextColor(context.getColor(R.color.on_surface))
            setBackgroundResource(R.drawable.bg_bubble_user)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setTextIsSelectable(true)
            maxWidth = (context.resources.displayMetrics.widthPixels * 0.85f).toInt()
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.END
            bottomMargin = dp(12)
        }
        emptyState.visibility = View.GONE
        messages.addView(bubble, params)
        scroll.post { scroll.smoothScrollTo(0, messages.bottom) }
    }

    fun addReply(text: String) {
        addStructuredCard(
            title = "Assistant reply",
            badge = "Done",
            body = text,
            isError = false
        )
    }

    fun addError(text: String) {
        addStructuredCard(
            title = "Action blocked",
            badge = "Error",
            body = text,
            isError = true
        )
    }

    private fun addStructuredCard(title: String, badge: String, body: String, isError: Boolean) {
        val context = messages.context
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(if (isError) R.drawable.bg_bubble_error else R.drawable.bg_bubble_reply)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val iconWrap = ImageView(context).apply {
            setBackgroundResource(R.drawable.bg_circle_icon_high)
            setImageResource(if (isError) R.drawable.ic_close else R.drawable.ic_check_circle)
            imageTintList = ColorStateList.valueOf(
                context.getColor(if (isError) R.color.error else R.color.secondary)
            )
            setPadding(dp(8), dp(8), dp(8), dp(8))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        header.addView(iconWrap, LinearLayout.LayoutParams(dp(36), dp(36)))

        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleCol.addView(TextView(context).apply {
            this.text = title
            setTextAppearance(R.style.TextAppearance_App_TitleMd)
            if (isError) setTextColor(context.getColor(R.color.error))
        })
        val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        titleCol.addView(TextView(context).apply {
            this.text = "Today · $now"
            setTextAppearance(R.style.TextAppearance_App_MonoSm)
        })
        val titleColLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(12)
            marginEnd = dp(8)
        }
        header.addView(titleCol, titleColLp)

        val statusPill = TextView(context).apply {
            this.text = badge
            setTextAppearance(R.style.TextAppearance_App_LabelSm)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            if (isError) {
                setBackgroundResource(R.drawable.bg_badge_error)
                setTextColor(context.getColor(R.color.on_error))
            } else {
                setBackgroundResource(R.drawable.bg_badge_success)
                setTextColor(context.getColor(R.color.on_secondary_container))
            }
        }
        header.addView(statusPill)
        card.addView(header)

        val bodyTv = TextView(context).apply {
            this.text = body
            setTextAppearance(R.style.TextAppearance_App_BodyMd)
            if (isError) setTextColor(context.getColor(R.color.error))
            setTextIsSelectable(true)
        }
        val bodyLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(8)
        }
        card.addView(bodyTv, bodyLp)

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(12)
        }
        emptyState.visibility = View.GONE
        messages.addView(card, params)
        scroll.post { scroll.smoothScrollTo(0, messages.bottom) }
    }

    /** A full-width card, such as a recording in progress or a saved photo. */
    fun addCard(card: View) {
        val margin = (12 * messages.resources.displayMetrics.density).toInt()
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = margin }
        emptyState.visibility = View.GONE
        messages.addView(card, params)
        scroll.post { scroll.smoothScrollTo(0, messages.bottom) }
    }
}
