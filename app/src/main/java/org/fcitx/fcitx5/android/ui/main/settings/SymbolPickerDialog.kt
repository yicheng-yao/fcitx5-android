/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.ui.main.settings

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.keyboard.AlphabetSymbolLibrary
import kotlin.math.roundToInt

object SymbolPickerDialog {

    private fun resolveColor(ctx: Context, attr: Int, fallback: Int): Int {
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

    fun show(
        ctx: Context,
        title: String,
        allowNone: Boolean,
        onPick: (String) -> Boolean
    ) {
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).roundToInt()
        val textColor = resolveColor(ctx, android.R.attr.textColorPrimary, Color.DKGRAY)
        val secondaryColor = resolveColor(ctx, android.R.attr.textColorSecondary, Color.GRAY)
        val accentColor = resolveColor(ctx, android.R.attr.colorAccent, Color.BLUE)

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }

        lateinit var dialog: AlertDialog

        if (allowNone) {
            val none = TextView(ctx).apply {
                text = ctx.getString(R.string.alphabet_key_none)
                textSize = 16f
                setTextColor(textColor)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
                setBackgroundResource(selectableItemBackground(ctx))
                setOnClickListener {
                    if (onPick("")) dialog.dismiss()
                }
            }
            root.addView(none, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
        }

        val categoryRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val categoryScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            addView(categoryRow)
        }
        root.addView(categoryScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val grid = GridLayout(ctx).apply {
            columnCount = 5
        }
        val gridScroll = ScrollView(ctx).apply {
            addView(grid, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        root.addView(gridScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(300)
        ).apply { topMargin = dp(6) })

        var selectedCategory = 0
        val chipViews = mutableListOf<TextView>()

        fun updateChips() {
            chipViews.forEachIndexed { index, view ->
                val selected = index == selectedCategory
                view.background = if (selected) {
                    GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(accentColor)
                    }
                } else {
                    ColorDrawable(Color.TRANSPARENT)
                }
                view.setTextColor(if (selected) Color.WHITE else secondaryColor)
            }
        }

        fun rebuildGrid() {
            grid.removeAllViews()
            val category = AlphabetSymbolLibrary.categories[selectedCategory]
            category.symbols.forEach { symbol ->
                val cell = TextView(ctx).apply {
                    text = symbol
                    textSize = 22f
                    gravity = Gravity.CENTER
                    setTextColor(textColor)
                    setBackgroundResource(selectableItemBackground(ctx))
                    setOnClickListener {
                        if (onPick(symbol)) dialog.dismiss()
                    }
                }
                val params = GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(48)
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                }
                grid.addView(cell, params)
            }
        }

        AlphabetSymbolLibrary.categories.forEachIndexed { index, category ->
            val chip = TextView(ctx).apply {
                text = ctx.getString(category.nameRes)
                textSize = 14f
                setPadding(dp(12), dp(7), dp(12), dp(7))
                setOnClickListener {
                    selectedCategory = index
                    updateChips()
                    rebuildGrid()
                    gridScroll.scrollTo(0, 0)
                }
            }
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(4) }
            categoryRow.addView(chip, params)
            chipViews.add(chip)
        }

        updateChips()
        rebuildGrid()

        dialog = AlertDialog.Builder(ctx)
            .setTitle(title)
            .setView(root)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.show()
    }

    private fun selectableItemBackground(ctx: Context): Int {
        val tv = TypedValue()
        ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        return tv.resourceId
    }
}