/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.ui.main.settings

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.input.keyboard.AlphabetKeyConfig
import org.fcitx.fcitx5.android.input.keyboard.AlphabetKeyCustomization
import org.fcitx.fcitx5.android.utils.navigateWithAnim
import org.fcitx.fcitx5.android.utils.toast
import kotlin.math.roundToInt

class AlphabetKeysFragment : Fragment() {

    private lateinit var grid: LinearLayout
    private lateinit var summary: TextView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_alphabet_keys, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        grid = view.findViewById(R.id.alphabet_keys_grid)
        summary = view.findViewById(R.id.alphabet_keys_summary)

        view.findViewById<View>(R.id.alphabet_key_template_curated).setOnClickListener {
            confirmApply(
                getString(R.string.alphabet_key_template_curated),
                AlphabetKeyCustomization.defaults(),
                R.string.alphabet_key_template_applied
            )
        }
        view.findViewById<View>(R.id.alphabet_key_template_lite).setOnClickListener {
            confirmApply(
                getString(R.string.alphabet_key_template_lite),
                AlphabetKeyCustomization.lite(),
                R.string.alphabet_key_template_applied
            )
        }
        view.findViewById<View>(R.id.alphabet_key_template_classic).setOnClickListener {
            confirmApply(
                getString(R.string.alphabet_key_template_classic),
                AlphabetKeyCustomization.classic(),
                R.string.alphabet_key_template_applied
            )
        }
        view.findViewById<View>(R.id.alphabet_key_reset_all).setOnClickListener {
            confirmApply(
                getString(R.string.alphabet_key_reset_all),
                AlphabetKeyCustomization.defaults(),
                R.string.alphabet_key_reset_done
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (::grid.isInitialized) refreshGrid()
    }

    private fun confirmApply(title: String, customization: AlphabetKeyCustomization, toastRes: Int) {
        val ctx = context ?: return
        AlertDialog.Builder(ctx)
            .setTitle(title)
            .setMessage(R.string.alphabet_key_template_confirm)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                AppPrefs.getInstance().keyboard.alphabetKeyCustomization.setValue(customization)
                refreshGrid()
                ctx.toast(toastRes)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun refreshGrid() {
        val ctx = context ?: return
        val customization = AppPrefs.getInstance().keyboard.alphabetKeyCustomization.getValue()
        val density = resources.displayMetrics.density
        val dp: (Int) -> Int = { (it * density).roundToInt() }

        summary.text = getString(
            R.string.alphabet_keys_summary,
            AlphabetKeyCustomization.LETTERS.count { customization[it].longPress.isNotEmpty() }
        )

        grid.removeAllViews()
        AlphabetKeyCustomization.ROWS.forEachIndexed { rowIndex, row ->
            val rowView = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val spacerWeight = when (rowIndex) {
                0 -> 0f
                1 -> 0.5f
                else -> 1.5f
            }
            if (spacerWeight > 0f) {
                rowView.addView(View(ctx), LinearLayout.LayoutParams(0, 1, spacerWeight))
            }
            row.forEach { letter ->
                rowView.addView(
                    createKeyView(letter, customization[letter], dp),
                    LinearLayout.LayoutParams(0, dp(72), 1f).apply {
                        setMargins(dp(2), dp(2), dp(2), dp(2))
                    }
                )
            }
            if (spacerWeight > 0f) {
                rowView.addView(View(ctx), LinearLayout.LayoutParams(0, 1, spacerWeight))
            }
            grid.addView(rowView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    private fun createKeyView(
        letter: String,
        config: AlphabetKeyConfig,
        dp: (Int) -> Int
    ): View {
        val ctx = context ?: return View(requireContext())
        val highlight = themeColor(android.R.attr.colorControlHighlight, 0x22888888)
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(4), dp(2), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(highlight)
            }
            isClickable = true
            setOnClickListener {
                this@AlphabetKeysFragment.navigateWithAnim(SettingsRoute.AlphabetKeyEdit(letter))
            }
        }
        val main = TextView(ctx).apply {
            text = letter
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 1
        }
        val secondary = TextView(ctx).apply {
            text = config.secondary.ifEmpty { " " }
            textSize = 10f
            gravity = Gravity.CENTER
            maxLines = 1
            alpha = 0.75f
        }
        val extras = TextView(ctx).apply {
            text = config.longPress.joinToString("").ifEmpty { " " }
            textSize = 9f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            alpha = 0.9f
        }
        card.addView(main)
        card.addView(secondary)
        card.addView(extras)
        return card
    }

    private fun themeColor(attr: Int, fallback: Int): Int {
        val ctx = context ?: return fallback
        val tv = TypedValue()
        if (!ctx.theme.resolveAttribute(attr, tv, true)) return fallback
        return when {
            tv.resourceId != 0 -> ContextCompat.getColorStateList(ctx, tv.resourceId)?.defaultColor
                ?: fallback
            tv.type >= TypedValue.TYPE_FIRST_COLOR_INT &&
                    tv.type <= TypedValue.TYPE_LAST_COLOR_INT -> tv.data
            else -> fallback
        }
    }
}