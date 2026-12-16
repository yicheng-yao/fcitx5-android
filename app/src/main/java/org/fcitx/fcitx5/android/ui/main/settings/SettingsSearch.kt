/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings

import android.content.Context
import androidx.annotation.StringRes
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceProvider
import org.fcitx.fcitx5.android.data.theme.ThemeManager

data class SettingsSearchEntry(
    val title: String,
    val category: String,
    val route: SettingsRoute,
    val preferenceKey: String? = null,
    val openThemeConfigure: Boolean = false
) {
    val searchText: String = "$title $category".lowercase()
}

object SettingsSearchIndex {

    fun build(context: Context): List<SettingsSearchEntry> {
        val entries = mutableListOf<SettingsSearchEntry>()
        val rootCategory = context.getString(R.string.search_settings_root_category)

        fun addScreen(@StringRes title: Int, route: SettingsRoute) {
            entries += SettingsSearchEntry(
                title = context.getString(title),
                category = rootCategory,
                route = route
            )
        }

        fun addProvider(
            provider: ManagedPreferenceProvider,
            route: SettingsRoute,
            @StringRes categoryRes: Int,
            openThemeConfigure: Boolean = false
        ) {
            val baseCategory = context.getString(categoryRes)
            val category = if (openThemeConfigure) {
                "$baseCategory · ${context.getString(R.string.configure)}"
            } else {
                baseCategory
            }
            provider.managedPreferencesUi.forEach { ui ->
                entries += SettingsSearchEntry(
                    title = context.getString(ui.titleRes),
                    category = category,
                    route = route,
                    preferenceKey = ui.key,
                    openThemeConfigure = openThemeConfigure
                )
            }
        }

        addScreen(R.string.global_options, SettingsRoute.GlobalConfig)
        addScreen(R.string.input_methods, SettingsRoute.InputMethodList)
        addScreen(R.string.addons, SettingsRoute.AddonList)

        addScreen(R.string.theme, SettingsRoute.Theme)
        addScreen(R.string.virtual_keyboard, SettingsRoute.VirtualKeyboard)
        addScreen(R.string.voice_models, SettingsRoute.VoiceModels)
        entries += SettingsSearchEntry(
            title = context.getString(R.string.voice_long_press_search_title),
            category = context.getString(R.string.virtual_keyboard),
            route = SettingsRoute.VirtualKeyboard,
            preferenceKey = "space_long_press_behavior"
        )
        addScreen(R.string.candidates_window, SettingsRoute.CandidatesWindow)
        addScreen(R.string.clipboard, SettingsRoute.Clipboard)
        addScreen(R.string.emoji_and_symbols, SettingsRoute.Symbol)
        addScreen(R.string.plugins, SettingsRoute.Plugin)
        addScreen(R.string.advanced, SettingsRoute.Advanced)
        addScreen(R.string.developer, SettingsRoute.Developer)
        addScreen(R.string.about, SettingsRoute.About)

        val prefs = AppPrefs.getInstance()
        addProvider(prefs.keyboard, SettingsRoute.VirtualKeyboard, R.string.virtual_keyboard)
        addProvider(prefs.candidates, SettingsRoute.CandidatesWindow, R.string.candidates_window)
        addProvider(prefs.clipboard, SettingsRoute.Clipboard, R.string.clipboard)
        addProvider(prefs.symbols, SettingsRoute.Symbol, R.string.emoji_and_symbols)
        addProvider(prefs.advanced, SettingsRoute.Advanced, R.string.advanced)
        addProvider(
            ThemeManager.prefs,
            SettingsRoute.Theme,
            R.string.theme,
            openThemeConfigure = true
        )

        return entries
    }
}

object SettingsSearchState {

    data class Target(val preferenceKey: String, val openThemeConfigure: Boolean)

    @Volatile
    var pending: Target? = null

    fun prepare(entry: SettingsSearchEntry) {
        pending = entry.preferenceKey?.let {
            Target(it, entry.openThemeConfigure)
        }
    }
}
