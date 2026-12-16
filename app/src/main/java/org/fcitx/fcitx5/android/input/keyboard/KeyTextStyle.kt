/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.graphics.Typeface
import android.os.Build
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import kotlin.math.roundToInt

/**
 * Applies user-configured text style preferences to key labels.
 */
object KeyTextStyle {

    fun sizeScale(): Float =
        ThemeManager.prefs.keyTextSizeScale.getValue().coerceIn(50, 200) / 100f

    fun scaleWeight(baseWeight: Int): Int {
        val scale = ThemeManager.prefs.keyTextWeight.getValue().coerceIn(50, 150)
        return (baseWeight * scale / 100f).roundToInt().coerceIn(100, 900)
    }

    fun weightFor(baseStyle: Int): Int {
        val baseWeight = if ((baseStyle and Typeface.BOLD) != 0) 700 else 400
        return scaleWeight(baseWeight)
    }

    fun typeface(base: Typeface, weight: Int): Typeface {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(base, weight, false)
        } else {
            val style = if (weight >= 600) Typeface.BOLD else Typeface.NORMAL
            Typeface.create(base, style)
        }
    }

    fun color(themeColor: Int): Int {
        val custom = ThemeManager.prefs.keyTextColor.getValue()
        return if (custom == -1) themeColor else custom or 0xFF000000.toInt()
    }
}
