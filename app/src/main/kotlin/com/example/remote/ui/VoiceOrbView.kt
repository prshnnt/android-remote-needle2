package com.example.remote.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.LinearInterpolator
import com.example.remote.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Refined Material-inspired pulsing orb matching the Voice Assistant Overlay design:
 * 1. Expanding outer ripple (ringExpand, 2800ms)
 * 2. Soft tonal halo (gentleBreathe, 2800ms)
 * 3. Organic morphing core (morphCore, 4200ms) with inner equalizer bars
 */
class VoiceOrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var pulsePhase = 0f
    private var morphPhase = 0f
    var isPaused: Boolean = false
        private set

    private val outerFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = context.getColor(R.color.primary)
    }
    private val outerStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 1f
        color = context.getColor(R.color.primary)
    }
    private val midFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = context.getColor(R.color.surface_container_high)
    }
    private val midStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 1f
        color = context.getColor(R.color.outline_variant_40)
    }
    private val coreFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = context.getColor(R.color.surface_container_highest)
    }
    private val coreStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 1.25f
        color = context.getColor(R.color.orb_core_stroke)
    }
    private val innerBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = context.getColor(R.color.primary_container_25)
    }
    private val eqBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = resources.displayMetrics.density * 2.4f
        color = context.getColor(R.color.primary)
    }

    private val morphPath = Path()

    private val pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2800L
        repeatCount = ValueAnimator.INFINITE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener {
            pulsePhase = it.animatedValue as Float
            invalidate()
        }
    }

    private val morphAnimator = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
        duration = 4200L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            morphPhase = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!isPaused) {
            pulseAnimator.start()
            morphAnimator.start()
        }
    }

    override fun onDetachedFromWindow() {
        pulseAnimator.cancel()
        morphAnimator.cancel()
        super.onDetachedFromWindow()
    }

    fun setPaused(paused: Boolean) {
        if (isPaused == paused) return
        isPaused = paused
        if (paused) {
            pulseAnimator.pause()
            morphAnimator.pause()
        } else {
            if (pulseAnimator.isPaused) pulseAnimator.resume() else pulseAnimator.start()
            if (morphAnimator.isPaused) morphAnimator.resume() else morphAnimator.start()
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxRadius = min(width, height) / 2f
        if (maxRadius <= 0f) return

        // 1. Subtle expanding outer ripple (ringExpand)
        val ringScale = 0.72f + (0.28f * pulsePhase)
        val ringAlpha = ((1f - pulsePhase) * 0.35f * 255f).toInt().coerceIn(0, 255)
        outerFillPaint.alpha = (ringAlpha * 0.25f).toInt()
        outerStrokePaint.alpha = ringAlpha
        canvas.drawCircle(cx, cy, maxRadius * ringScale, outerFillPaint)
        canvas.drawCircle(cx, cy, maxRadius * ringScale, outerStrokePaint)

        // 2. Soft tonal halo (gentleBreathe)
        val breathe = sin(pulsePhase * PI).toFloat()
        val midRadius = maxRadius * (0.76f + 0.045f * breathe)
        canvas.drawCircle(cx, cy, midRadius, midFillPaint)
        canvas.drawCircle(cx, cy, midRadius, midStrokePaint)

        // 3. Organic morphing core shape (morphCore)
        val baseCoreRadius = maxRadius * (0.55f + 0.02f * breathe)
        buildOrganicPath(cx, cy, baseCoreRadius, morphPhase)
        canvas.drawPath(morphPath, coreFillPaint)
        canvas.drawPath(morphPath, coreStrokePaint)

        // 4. Inner tinted circle + graphic_eq bars
        val innerRadius = maxRadius * 0.33f
        canvas.drawCircle(cx, cy, innerRadius, innerBadgePaint)
        drawEqualizerBars(canvas, cx, cy, innerRadius * 0.55f, breathe)
    }

    private fun buildOrganicPath(cx: Float, cy: Float, radius: Float, phase: Float) {
        morphPath.reset()
        val steps = 64
        for (i in 0..steps) {
            val theta = (i.toFloat() / steps) * (2.0 * PI).toFloat()
            val wobble = 1f +
                0.045f * sin(2f * theta + phase) +
                0.03f * cos(3f * theta - phase * 1.2f)
            val r = radius * wobble
            val x = cx + r * cos(theta)
            val y = cy + r * sin(theta)
            if (i == 0) morphPath.moveTo(x, y) else morphPath.lineTo(x, y)
        }
        morphPath.close()
    }

    private fun drawEqualizerBars(canvas: Canvas, cx: Float, cy: Float, halfHeight: Float, breathe: Float) {
        val density = resources.displayMetrics.density
        val offsets = floatArrayOf(-6f * density, -2f * density, 2f * density, 6f * density)
        val heights = floatArrayOf(
            halfHeight * (0.45f + 0.25f * breathe),
            halfHeight * (0.85f - 0.20f * breathe),
            halfHeight * (0.65f + 0.30f * breathe),
            halfHeight * (0.40f + 0.20f * breathe)
        )
        for (i in offsets.indices) {
            val h = if (isPaused) halfHeight * 0.25f else heights[i]
            canvas.drawLine(cx + offsets[i], cy - h, cx + offsets[i], cy + h, eqBarPaint)
        }
    }
}
