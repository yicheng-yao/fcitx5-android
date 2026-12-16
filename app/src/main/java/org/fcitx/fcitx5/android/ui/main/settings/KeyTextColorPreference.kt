/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings

import android.content.Context
import android.content.res.TypedArray
import android.graphics.Color
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.preference.DialogPreference
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import java.util.Locale

/**
 * Preference for picking an opaque RGB color with three sliders.
 */
class KeyTextColorPreference @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.preference.R.attr.preferenceStyle
) : DialogPreference(context, attrs, defStyleAttr) {

    private var value = DEFAULT_COLOR

    override fun onGetDefaultValue(a: TypedArray, index: Int): Any {
        return a.getInteger(index, DEFAULT_COLOR)
    }

    override fun onSetInitialValue(defaultValue: Any?) {
        value = getPersistedInt(defaultValue as? Int ?: DEFAULT_COLOR)
    }

    override fun onClick() {
        showColorDialog()
    }

    private fun showColorDialog() {
        val ctx = context
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density + 0.5f).toInt()

        val initial = if (value == DEFAULT_COLOR) ThemeManager.activeTheme.keyTextColor else value
        var color = Color.rgb(Color.red(initial), Color.green(initial), Color.blue(initial))

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        val preview = TextView(ctx).apply {
            setText(R.string.key_text_color_preview)
            textSize = 22f
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            setBackgroundColor(Color.rgb(0xEE, 0xEE, 0xEE))
            setPadding(0, dp(16), 0, dp(16))
        }
        val hex = TextView(ctx).apply {
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(8))
        }
        root.addView(preview, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(12)
        })
        root.addView(hex, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val bars = arrayOfNulls<SeekBar>(3)
        fun updateColor() {
            val r = bars[0]?.progress ?: 0
            val g = bars[1]?.progress ?: 0
            val b = bars[2]?.progress ?: 0
            color = Color.rgb(r, g, b)
            preview.setTextColor(color)
            hex.text = String.format(Locale.US, "#%06X", color and 0xFFFFFF)
        }

        val labelRes = intArrayOf(
            R.string.key_text_color_red,
            R.string.key_text_color_green,
            R.string.key_text_color_blue
        )
        val initialChannels = intArrayOf(Color.red(initial), Color.green(initial), Color.blue(initial))
        for (i in 0..2) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val label = TextView(ctx).apply {
                setText(labelRes[i])
                textSize = 14f
            }
            val bar = SeekBar(ctx).apply {
                max = 255
                progress = initialChannels[i]
            }
            val valueText = TextView(ctx).apply {
                text = initialChannels[i].toString()
                textSize = 14f
                gravity = Gravity.END
            }
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    valueText.text = progress.toString()
                    updateColor()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}

                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
            bars[i] = bar
            row.addView(label, LinearLayout.LayoutParams(dp(40), ViewGroup.LayoutParams.WRAP_CONTENT))
            row.addView(bar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(valueText, LinearLayout.LayoutParams(dp(40), ViewGroup.LayoutParams.WRAP_CONTENT))
            root.addView(row)
        }
        updateColor()

        AlertDialog.Builder(ctx)
            .setTitle(dialogTitle)
            .setView(root)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                setColor(color)
            }
            .setNeutralButton(R.string.key_text_color_default) { _, _ ->
                setColor(DEFAULT_COLOR)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun setColor(newColor: Int) {
        val normalized = if (newColor == DEFAULT_COLOR) {
            DEFAULT_COLOR
        } else {
            newColor or OPAQUE
        }
        if (callChangeListener(normalized)) {
            persistInt(normalized)
            value = normalized
            notifyChanged()
        }
    }

    object SimpleSummaryProvider : SummaryProvider<KeyTextColorPreference> {
        override fun provideSummary(preference: KeyTextColorPreference): CharSequence {
            val v = preference.value
            return if (v == DEFAULT_COLOR) {
                preference.context.getString(R.string.key_text_color_follow_theme)
            } else {
                String.format(Locale.US, "#%06X", v and 0xFFFFFF)
            }
        }
    }

    companion object {
        const val DEFAULT_COLOR = -1
        private const val OPAQUE = 0xFF000000.toInt()
    }
}
