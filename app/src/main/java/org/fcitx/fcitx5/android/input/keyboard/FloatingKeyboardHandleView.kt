/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.View
import androidx.annotation.ColorInt
import splitties.dimensions.dp

/**
 * Small handle shown above the floating keyboard.
 *
 * One handle is used to drag the keyboard around, the other to resize it.
 */
class FloatingKeyboardHandleView(
    context: Context,
    private val resize: Boolean,
    @ColorInt backgroundColor: Int,
    @ColorInt iconColor: Int
) : View(context) {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = iconColor
        style = Paint.Style.FILL
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = iconColor
        style = Paint.Style.STROKE
        strokeWidth = context.dp(2).toFloat()
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    init {
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = context.dp(if (resize) 8 else 14).toFloat()
            setColor(backgroundColor)
            setStroke(context.dp(1), iconColor and 0x33FFFFFF)
        }
        elevation = context.dp(3).toFloat()
        isClickable = true
        isFocusable = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (resize) {
            val left = w * 0.32f
            val top = h * 0.68f
            val right = w * 0.68f
            val bottom = h * 0.32f
            canvas.drawLine(left, top, right, bottom, strokePaint)
            val arrow = w * 0.17f
            val arrowY = h * 0.17f
            // top-right arrow head
            canvas.drawLine(right, bottom, right - arrow, bottom, strokePaint)
            canvas.drawLine(right, bottom, right, bottom + arrowY, strokePaint)
            // bottom-left arrow head
            canvas.drawLine(left, top, left + arrow, top, strokePaint)
            canvas.drawLine(left, top, left, top - arrowY, strokePaint)
        } else {
            val dotRadius = context.dp(1.6f).toFloat()
            val gapX = context.dp(5).toFloat()
            val gapY = context.dp(5).toFloat()
            val cx = w / 2f
            val cy = h / 2f
            for (row in -1..0) {
                for (col in -1..1) {
                    canvas.drawCircle(
                        cx + col * gapX,
                        cy + (row + 0.5f) * gapY,
                        dotRadius,
                        fillPaint
                    )
                }
            }
        }
    }
}
