/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.candidates

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.data.theme.ThemePrefs.CandidateDividerColor
import org.fcitx.fcitx5.android.data.theme.ThemePrefs.CandidateDividerStyle
import splitties.dimensions.dp
import kotlin.math.max
import kotlin.math.min

/**
 * Separator drawn between candidate words.
 *
 * Style (line / dot / none), color, opacity, thickness, dot size and inset are
 * read from [ThemeManager.prefs], so changing them in settings rebuilds the
 * candidate views and takes effect immediately. The item decorations only
 * reserve space using [intrinsicWidth] / [intrinsicHeight]; the actual inset
 * and shape are handled here.
 */
class CandidateDividerDrawable(context: Context, theme: Theme) : Drawable() {

    private val dividerStyle = ThemeManager.prefs.candidateDividerStyle.getValue()
    private val thickness =
        max(1, context.dp(ThemeManager.prefs.candidateDividerThickness.getValue()))
    private val dotSize = max(1, context.dp(ThemeManager.prefs.candidateDividerDotSize.getValue()))
    private val inset = context.dp(ThemeManager.prefs.candidateDividerInset.getValue())
    private val opacity = ThemeManager.prefs.candidateDividerOpacity.getValue().coerceIn(0, 100)

    private val baseColor: Int = resolveColor(theme)

    private var drawableAlpha: Int = 255

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = baseColor
    }

    private fun resolveColor(theme: Theme): Int {
        val base = when (ThemeManager.prefs.candidateDividerColor.getValue()) {
            CandidateDividerColor.ThemeDivider -> theme.dividerColor
            CandidateDividerColor.CandidateText -> theme.candidateTextColor
            CandidateDividerColor.Accent -> theme.accentKeyBackgroundColor
        }
        val alpha = Color.alpha(base) * opacity / 100
        return ColorUtils.setAlphaComponent(base, alpha)
    }

    override fun getIntrinsicWidth(): Int = when (dividerStyle) {
        CandidateDividerStyle.Line -> thickness
        CandidateDividerStyle.Dot -> dotSize
        CandidateDividerStyle.None -> 0
    }

    override fun getIntrinsicHeight(): Int = when (dividerStyle) {
        CandidateDividerStyle.Line -> thickness
        CandidateDividerStyle.Dot -> dotSize
        CandidateDividerStyle.None -> 0
    }

    override fun draw(canvas: Canvas) {
        if (dividerStyle == CandidateDividerStyle.None) return
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        when (dividerStyle) {
            CandidateDividerStyle.Line -> {
                if (b.height() >= b.width()) {
                    // vertical line: leave space at both ends
                    val l = b.left + (b.width() - thickness) / 2
                    val r = l + thickness
                    val t = b.top + inset
                    val bt = b.bottom - inset
                    if (bt > t) {
                        canvas.drawRect(l.toFloat(), t.toFloat(), r.toFloat(), bt.toFloat(), paint)
                    }
                } else {
                    // horizontal line: leave space at both ends
                    val t = b.top + (b.height() - thickness) / 2
                    val bt = t + thickness
                    val l = b.left + inset
                    val r = b.right - inset
                    if (r > l) {
                        canvas.drawRect(l.toFloat(), t.toFloat(), r.toFloat(), bt.toFloat(), paint)
                    }
                }
            }
            CandidateDividerStyle.Dot -> {
                val size = min(dotSize, min(b.width(), b.height()))
                val cx = (b.left + b.right) / 2f
                val cy = (b.top + b.bottom) / 2f
                val half = size / 2f
                canvas.drawOval(cx - half, cy - half, cx + half, cy + half, paint)
            }
            CandidateDividerStyle.None -> {}
        }
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha.coerceIn(0, 255)
        paint.alpha = Color.alpha(baseColor) * drawableAlpha / 255
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
