/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.data.prefs

import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.annotation.CallSuper
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceScreen
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.ui.common.PaddingPreferenceFragment
import org.fcitx.fcitx5.android.ui.main.settings.SettingsSearchState

abstract class ManagedPreferenceFragment(private val preferenceProvider: ManagedPreferenceProvider) :
    PaddingPreferenceFragment() {

    private val evaluator = ManagedPreferenceVisibilityEvaluator(preferenceProvider) {
        lifecycleScope.launch {
            it.forEach { (key, enable) ->
                findPreference<Preference>(key)?.isEnabled = enable
            }
        }
    }

    open fun onPreferenceUiCreated(screen: PreferenceScreen) {}

    @CallSuper
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        evaluator.evaluateVisibility()
        preferenceScreen =
            preferenceManager.createPreferenceScreen(preferenceManager.context).also { screen ->
                preferenceProvider.createUi(screen)
                onPreferenceUiCreated(screen)
            }
    }

    private var pendingSearchScrollKey: String? = null
    private var searchScrollToken = 0

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        tryConsumeSearchTarget()
    }

    override fun onResume() {
        super.onResume()
        if (pendingSearchScrollKey != null) scheduleSearchScroll()
    }

    private fun tryConsumeSearchTarget() {
        if (pendingSearchScrollKey != null) return
        val target = SettingsSearchState.pending ?: return
        if (findPreference<Preference>(target.preferenceKey) == null) return
        pendingSearchScrollKey = target.preferenceKey
        SettingsSearchState.pending = null
        scheduleSearchScroll()
    }

    private fun scheduleSearchScroll() {
        val key = pendingSearchScrollKey ?: return
        val token = ++searchScrollToken
        view?.postDelayed({
            if (!isAdded || token != searchScrollToken || pendingSearchScrollKey != key) return@postDelayed
            if (findPreference<Preference>(key) == null) return@postDelayed
            scrollToPreference(key)
            highlightSearchPreference(key)
            pendingSearchScrollKey = null
        }, 300)
    }

    private fun highlightSearchPreference(key: String) {
        val preference = findPreference<Preference>(key) ?: return
        val recyclerView = view?.findViewById<RecyclerView>(androidx.preference.R.id.recycler_view) ?: return
        val title = preference.title?.toString() ?: return
        recyclerView.postDelayed({
            if (!isAdded) return@postDelayed
            val tv = TypedValue()
            requireContext().theme.resolveAttribute(android.R.attr.colorAccent, tv, true)
            val accent = if (tv.resourceId != 0) {
                ContextCompat.getColor(requireContext(), tv.resourceId)
            } else {
                tv.data
            }
            for (i in 0 until recyclerView.childCount) {
                val titleView = recyclerView.getChildAt(i)
                    .findViewById<TextView>(android.R.id.title) ?: continue
                if (titleView.text?.toString() != title) continue
                val original = titleView.currentTextColor
                titleView.setTextColor(accent)
                titleView.postDelayed({
                    if (titleView.isAttachedToWindow) titleView.setTextColor(original)
                }, 1400)
                break
            }
        }, 350)
    }

    override fun onStop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            AppPrefs.getInstance().syncToDeviceEncryptedStorage()
        }
        super.onStop()
    }

    override fun onDestroy() {
        evaluator.destroy()
        super.onDestroy()
    }
}
