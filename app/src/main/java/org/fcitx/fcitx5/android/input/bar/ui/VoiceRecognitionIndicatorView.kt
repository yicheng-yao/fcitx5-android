/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.bar.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import android.view.animation.LinearInterpolator
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.theme.Theme
import kotlin.math.PI
import kotlin.math.sin

/** Simple bouncing-dots indicator shown in the candidate bar while voice is being captured. */
class VoiceRecognitionIndicatorView(
    context: Context,
    theme: Theme
) : View(context) {

    private val density = resources.displayMetrics.density
    private var label = context.getString(R.string.voice_bar_recognizing)

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = theme.candidateTextColor
        textSize = 14f * density
        typeface = Typeface.DEFAULT_BOLD
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = theme.candidateTextColor
    }

    private var phase = 0f
    private var animating = false
    private var animator: ValueAnimator? = null

    init {
        contentDescription = label
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        setBackgroundColor(Color.TRANSPARENT)
        visibility = GONE
    }

    fun setLabel(text: String) {
        if (label == text) return
        label = text
        contentDescription = text
        invalidate()
    }

    fun startAnimating() {
        animating = true
        visibility = VISIBLE
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stopAnimating() {
        animating = false
        animator?.cancel()
        animator = null
        phase = 0f
        invalidate()
    }

    override fun onDetachedFromWindow() {
        stopAnimating()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!animating) return
        val cy = height / 2f
        val textWidth = textPaint.measureText(label)
        val dotRadius = 3f * density
        val maxRadius = dotRadius * 1.25f
        val dotGap = 9f * density
        val textGap = 10f * density
        val dotsVisualWidth = 2f * dotGap + 2f * maxRadius
        val totalWidth = dotsVisualWidth + textGap + textWidth
        val firstDotX = ((width - totalWidth) / 2f).coerceAtLeast(maxRadius) + maxRadius

        for (i in 0..2) {
            val wave = 0.5f + 0.5f * sin(
                2.0 * PI * (phase + i * 0.16f).toDouble()
            ).toFloat()
            val radius = dotRadius * (0.65f + 0.55f * wave)
            dotPaint.alpha = (130 + 125 * wave).toInt().coerceIn(0, 255)
            canvas.drawCircle(firstDotX + i * dotGap, cy, radius, dotPaint)
        }

        val fm = textPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        val textX = (firstDotX + 2f * dotGap + maxRadius + textGap)
            .coerceAtMost((width - textWidth).coerceAtLeast(0f))
        canvas.drawText(label, textX, baseline, textPaint)
    }
}
