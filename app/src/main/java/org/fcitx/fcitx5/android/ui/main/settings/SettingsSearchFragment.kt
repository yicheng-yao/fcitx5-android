/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings

import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.utils.navigateWithAnim

class SettingsSearchFragment : Fragment() {

    private lateinit var adapter: SearchAdapter
    private lateinit var entries: List<SettingsSearchEntry>

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_settings_search, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        entries = SettingsSearchIndex.build(requireContext())
        val input = view.findViewById<EditText>(R.id.settings_search_input)
        val empty = view.findViewById<TextView>(R.id.settings_search_empty)
        val list = view.findViewById<ListView>(R.id.settings_search_results)

        adapter = SearchAdapter(requireContext())
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ ->
            openResult(adapter.getItem(position))
        }
        list.clipToPadding = false
        ViewCompat.setOnApplyWindowInsetsListener(list) { v, insets ->
            val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = bottom)
            insets
        }

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                submitQuery(s?.toString().orEmpty(), empty)
            }
        })
        submitQuery("", empty)

        input.requestFocus()
        input.post {
            val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun submitQuery(raw: String, empty: TextView) {
        val query = raw.trim()
        if (query.isEmpty()) {
            adapter.items = emptyList()
            empty.setText(R.string.search_settings_empty)
            empty.visibility = View.VISIBLE
            return
        }
        val tokens = query.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val matches = entries.mapNotNull { entry ->
            if (tokens.all { entry.searchText.contains(it, ignoreCase = true) }) {
                entry to score(entry, query)
            } else {
                null
            }
        }.sortedWith(compareBy({ it.second }, { it.first.title })).map { it.first }
        adapter.items = matches
        if (matches.isEmpty()) {
            empty.setText(R.string.search_settings_no_results)
            empty.visibility = View.VISIBLE
        } else {
            empty.text = ""
            empty.visibility = View.GONE
        }
    }

    private fun score(entry: SettingsSearchEntry, query: String): Int = when {
        entry.title.equals(query, ignoreCase = true) -> 0
        entry.title.startsWith(query, ignoreCase = true) -> 1
        entry.title.contains(query, ignoreCase = true) -> 2
        entry.category.contains(query, ignoreCase = true) -> 3
        else -> 4
    }

    private fun openResult(entry: SettingsSearchEntry) {
        val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view?.windowToken, 0)
        SettingsSearchState.prepare(entry)
        findNavController().navigateWithAnim(entry.route)
    }

    private class SearchAdapter(context: Context) : BaseAdapter() {

        private val inflater = LayoutInflater.from(context)

        var items: List<SettingsSearchEntry> = emptyList()
            set(value) {
                field = value
                notifyDataSetChanged()
            }

        override fun getCount(): Int = items.size

        override fun getItem(position: Int): SettingsSearchEntry = items[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView ?: inflater.inflate(R.layout.item_settings_search, parent, false)
            val entry = items[position]
            view.findViewById<TextView>(R.id.settings_search_item_title).text = entry.title
            view.findViewById<TextView>(R.id.settings_search_item_category).text = entry.category
            return view
        }
    }
}
