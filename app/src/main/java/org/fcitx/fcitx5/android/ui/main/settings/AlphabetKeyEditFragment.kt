/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.ui.main.settings

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.input.keyboard.AlphabetKeyConfig
import org.fcitx.fcitx5.android.input.keyboard.AlphabetKeyCustomization
import org.fcitx.fcitx5.android.utils.lazyRoute
import org.fcitx.fcitx5.android.utils.toast
import kotlin.math.roundToInt

class AlphabetKeyEditFragment : Fragment() {

    private val args by lazyRoute<SettingsRoute.AlphabetKeyEdit>()

    private lateinit var letter: String
    private lateinit var previewMain: TextView
    private lateinit var previewSecondary: TextView
    private lateinit var previewExtras: TextView
    private lateinit var fixedHint: TextView
    private lateinit var secondarySummary: TextView
    private lateinit var longPressDesc: TextView
    private lateinit var longPressList: RecyclerView
    private lateinit var longPressEmpty: TextView
    private lateinit var adapter: SymbolAdapter
    private lateinit var touchHelper: ItemTouchHelper

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_alphabet_key_edit, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        letter = args.letter.uppercase()

        view.findViewById<LinearLayout>(R.id.alphabet_edit_preview_card).background =
            GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0x22888888)
            }
        previewMain = view.findViewById(R.id.alphabet_edit_preview_main)
        previewSecondary = view.findViewById(R.id.alphabet_edit_preview_secondary)
        previewExtras = view.findViewById(R.id.alphabet_edit_preview_extras)
        fixedHint = view.findViewById(R.id.alphabet_edit_fixed_hint)
        secondarySummary = view.findViewById(R.id.alphabet_edit_secondary_summary)
        longPressDesc = view.findViewById(R.id.alphabet_edit_longpress_desc)
        longPressList = view.findViewById(R.id.alphabet_edit_longpress_list)
        longPressEmpty = view.findViewById(R.id.alphabet_edit_longpress_empty)

        view.findViewById<TextView>(R.id.alphabet_edit_title).text =
            getString(R.string.alphabet_key_edit_title, letter)
        longPressDesc.text = getString(
            R.string.alphabet_key_long_press_desc,
            AlphabetKeyCustomization.MAX_EXTRA_SYMBOLS
        )

        adapter = SymbolAdapter()
        longPressList.layoutManager = LinearLayoutManager(requireContext())
        longPressList.adapter = adapter
        longPressList.isNestedScrollingEnabled = false
        longPressList.itemAnimator = null
        touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0
        ) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false
                adapter.move(from, to)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun isLongPressDragEnabled(): Boolean = false
        })
        touchHelper.attachToRecyclerView(longPressList)

        view.findViewById<View>(R.id.alphabet_edit_choose_secondary).setOnClickListener {
            SymbolPickerDialog.show(
                requireContext(),
                getString(R.string.alphabet_key_choose_secondary),
                allowNone = true
            ) { symbol ->
                val config = currentConfig().copy(secondary = symbol)
                saveConfig(config)
                true
            }
        }

        view.findViewById<View>(R.id.alphabet_edit_add_symbol).setOnClickListener {
            val config = currentConfig()
            if (config.longPress.size >= AlphabetKeyCustomization.MAX_EXTRA_SYMBOLS) {
                requireContext().toast(
                    requireContext().getString(
                        R.string.alphabet_key_limit_reached,
                        AlphabetKeyCustomization.MAX_EXTRA_SYMBOLS
                    )
                )
                return@setOnClickListener
            }
            SymbolPickerDialog.show(
                requireContext(),
                getString(R.string.alphabet_key_choose_symbol),
                allowNone = false
            ) picker@{ symbol ->
                val latest = currentConfig()
                if (symbol == latest.secondary || symbol in latest.longPress) {
                    requireContext().toast(R.string.alphabet_key_duplicate)
                    return@picker false
                }
                if (latest.longPress.size >= AlphabetKeyCustomization.MAX_EXTRA_SYMBOLS) {
                    requireContext().toast(
                        requireContext().getString(
                            R.string.alphabet_key_limit_reached,
                            AlphabetKeyCustomization.MAX_EXTRA_SYMBOLS
                        )
                    )
                    return@picker false
                }
                saveConfig(latest.copy(longPress = latest.longPress + symbol))
                true
            }
        }

        view.findViewById<View>(R.id.alphabet_edit_reset_key).setOnClickListener {
            saveConfig(AlphabetKeyCustomization.defaults()[letter])
            requireContext().toast(R.string.alphabet_key_reset_done)
        }

        refreshAll()
    }

    private fun currentConfig(): AlphabetKeyConfig =
        AppPrefs.getInstance().keyboard.alphabetKeyCustomization.getValue()[letter]

    private fun saveConfig(config: AlphabetKeyConfig) {
        val pref = AppPrefs.getInstance().keyboard.alphabetKeyCustomization
        pref.setValue(pref.getValue().update(letter, config))
        refreshAll()
    }

    private fun persistOrder(order: List<String>) {
        val pref = AppPrefs.getInstance().keyboard.alphabetKeyCustomization
        pref.setValue(pref.getValue().update(letter, currentConfig().copy(longPress = order)))
        updatePreviewAndHints()
        updateEmptyView()
    }

    private fun refreshAll() {
        val config = currentConfig()
        adapter.submit(config.longPress)
        updateEmptyView()
        updatePreviewAndHints()
    }

    private fun updateEmptyView() {
        longPressEmpty.visibility = if (adapter.items.isEmpty()) View.VISIBLE else View.GONE
        longPressList.visibility = if (adapter.items.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun updatePreviewAndHints() {
        val config = currentConfig()
        previewMain.text = letter
        previewSecondary.text = config.secondary.ifEmpty { " " }
        previewExtras.text = if (config.longPress.isEmpty()) {
            " "
        } else {
            config.longPress.joinToString("  ")
        }
        val fixedItems = buildList {
            if (config.secondary.isNotEmpty()) add(config.secondary)
            add(getString(R.string.alphabet_key_case_candidate))
        }
        val customItems = if (config.longPress.isEmpty()) {
            getString(R.string.alphabet_key_none)
        } else {
            config.longPress.joinToString("  ")
        }
        fixedHint.text = getString(
            R.string.alphabet_key_fixed_hint,
            fixedItems.joinToString("  "),
            customItems
        )
        secondarySummary.text = if (config.secondary.isEmpty()) {
            getString(R.string.alphabet_key_secondary_empty)
        } else {
            getString(R.string.alphabet_key_secondary_current, config.secondary)
        }
    }

    private inner class SymbolAdapter : RecyclerView.Adapter<SymbolAdapter.Holder>() {

        val items = mutableListOf<String>()

        inner class Holder(
            view: View,
            val handle: TextView,
            val symbol: TextView,
            val remove: TextView
        ) : RecyclerView.ViewHolder(view)

        @SuppressLint("ClickableViewAccessibility")
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val ctx = parent.context
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), dp(2), dp(4), dp(2))
            }
            val handle = TextView(ctx).apply {
                text = "≡"
                textSize = 21f
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(8), dp(10), dp(8))
                alpha = 0.7f
            }
            val symbol = TextView(ctx).apply {
                textSize = 21f
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPadding(dp(6), dp(6), dp(6), dp(6))
            }
            val remove = TextView(ctx).apply {
                text = "×"
                textSize = 21f
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), dp(8))
                alpha = 0.75f
            }
            row.addView(handle, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            row.addView(symbol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(remove, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            return Holder(row, handle, symbol, remove)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.symbol.text = items[position]
            holder.handle.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    touchHelper.startDrag(holder)
                }
                false
            }
            holder.remove.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) removeAt(pos)
            }
        }

        override fun getItemCount(): Int = items.size

        fun submit(newItems: List<String>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        fun removeAt(position: Int) {
            items.removeAt(position)
            notifyItemRemoved(position)
            persistOrder(items.toList())
        }

        fun move(from: Int, to: Int) {
            val item = items.removeAt(from)
            items.add(to, item)
            notifyItemMoved(from, to)
            persistOrder(items.toList())
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()
}