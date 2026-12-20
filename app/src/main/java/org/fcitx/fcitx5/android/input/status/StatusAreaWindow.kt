/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2025 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.status

import android.os.Build
import android.view.View
import android.widget.PopupMenu
import androidx.annotation.Keep
import androidx.core.text.buildSpannedString
import androidx.core.text.color
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.Action
import org.fcitx.fcitx5.android.daemon.FcitxConnection
import org.fcitx.fcitx5.android.daemon.launchOnReady
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreference
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.input.FcitxInputMethodService
import org.fcitx.fcitx5.android.input.bar.ui.ToolButton
import org.fcitx.fcitx5.android.input.candidates.floating.FloatingCandidatesMode
import org.fcitx.fcitx5.android.input.broadcast.InputBroadcastReceiver
import org.fcitx.fcitx5.android.input.dependency.fcitx
import org.fcitx.fcitx5.android.input.dependency.inputMethodService
import org.fcitx.fcitx5.android.input.dependency.theme
import org.fcitx.fcitx5.android.input.wm.InputWindow
import org.fcitx.fcitx5.android.utils.AppUtil
import org.fcitx.fcitx5.android.utils.DeviceUtil
import org.fcitx.fcitx5.android.utils.alpha
import splitties.dimensions.dp
import splitties.resources.styledColor
import splitties.views.backgroundColor
import splitties.views.dsl.core.add
import splitties.views.dsl.core.horizontalLayout
import splitties.views.dsl.core.lParams
import splitties.views.dsl.recyclerview.recyclerView
import splitties.views.recyclerview.gridLayoutManager

class StatusAreaWindow : InputWindow.ExtendedInputWindow<StatusAreaWindow>(),
    InputBroadcastReceiver {

    private val service: FcitxInputMethodService by manager.inputMethodService()
    private val fcitx: FcitxConnection by manager.fcitx()
    private val theme by manager.theme()
    private val floatingKeyboardPref = AppPrefs.getInstance().keyboard.floatingKeyboard
    private val candidatesModePref = AppPrefs.getInstance().candidates.mode
    private var statusAreaActions: Array<Action> = emptyArray()

    @Keep
    private val onFloatingKeyboardChangeListener =
        ManagedPreference.OnChangeListener<Boolean> { _, _ -> updateEntries() }

    @Keep
    private val onCandidatesModeChangeListener =
        ManagedPreference.OnChangeListener<FloatingCandidatesMode> { _, _ -> updateEntries() }

    private fun activateAction(action: Action) {
        fcitx.launchOnReady {
            it.activateAction(action.id)
        }
    }

    var popupMenu: PopupMenu? = null

    private val adapter: StatusAreaAdapter by lazy {
        object : StatusAreaAdapter() {
            override fun onItemClick(view: View, entry: StatusAreaEntry) {
                when (entry) {
                    is StatusAreaEntry.KeyboardMode -> {
                        floatingKeyboardPref.setValue(!floatingKeyboardPref.getValue())
                    }
                    is StatusAreaEntry.CandidatesMode -> {
                        val modes = FloatingCandidatesMode.values()
                        val next = modes[(candidatesModePref.getValue().ordinal + 1) % modes.size]
                        candidatesModePref.setValue(next)
                    }
                    is StatusAreaEntry.Fcitx -> {
                        val actions = entry.action.menu
                        if (actions.isNullOrEmpty()) {
                            activateAction(entry.action)
                            return
                        }
                        val popup = PopupMenu(context, view)
                        val menu = popup.menu
                        val hasDivider =
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !DeviceUtil.isHMOS && !DeviceUtil.isHonorMagicOS) {
                                menu.setGroupDividerEnabled(true)
                                true
                            } else {
                                false
                            }
                        var groupId = 0 // Menu.NONE; ungrouped
                        actions.forEach {
                            if (it.isSeparator) {
                                if (hasDivider) {
                                    groupId++
                                } else {
                                    val dividerString = buildSpannedString {
                                        color(context.styledColor(android.R.attr.colorForeground).alpha(0.4f)) {
                                            append("──────────")
                                        }
                                    }
                                    menu.add(groupId, 0, 0, dividerString).apply {
                                        isEnabled = false
                                    }
                                }
                            } else {
                                menu.add(groupId, 0, 0, it.shortText).apply {
                                    setOnMenuItemClickListener { _ ->
                                        activateAction(it)
                                        true
                                    }
                                }
                            }
                        }
                        popupMenu?.dismiss()
                        popupMenu = popup
                        popup.show()
                    }
                }
            }

            override val theme = this@StatusAreaWindow.theme
        }
    }

    private val keyBorder by ThemeManager.prefs.keyBorder

    val view by lazy {
        context.recyclerView {
            if (!keyBorder) {
                backgroundColor = theme.barColor
            }
            layoutManager = gridLayoutManager(4)
            adapter = this@StatusAreaWindow.adapter
        }
    }

    private fun updateEntries() {
        val floating = floatingKeyboardPref.getValue()
        val keyboardModeEntry = StatusAreaEntry.KeyboardMode(
            context.getString(
                if (floating) R.string.keyboard_mode_floating
                else R.string.keyboard_mode_fullscreen
            ),
            R.drawable.ic_baseline_keyboard_24,
            floating
        )
        val candidatesMode = candidatesModePref.getValue()
        val candidatesModeEntry = StatusAreaEntry.CandidatesMode(
            context.getString(
                when (candidatesMode) {
                    FloatingCandidatesMode.SystemDefault -> R.string.candidate_mode_system
                    FloatingCandidatesMode.InputDevice -> R.string.candidate_mode_auto
                    FloatingCandidatesMode.Disabled -> R.string.candidate_mode_disabled
                }
            ),
            R.drawable.ic_baseline_list_alt_24,
            candidatesMode != FloatingCandidatesMode.Disabled
        )
        adapter.entries = Array<StatusAreaEntry>(statusAreaActions.size) {
            StatusAreaEntry.fromAction(statusAreaActions[it])
        } + arrayOf<StatusAreaEntry>(keyboardModeEntry, candidatesModeEntry)
    }

    override fun onStatusAreaUpdate(actions: Array<Action>) {
        statusAreaActions = actions
        updateEntries()
    }

    override fun onCreateView() = view

    private val settingsButton by lazy {
        ToolButton(context, R.drawable.ic_baseline_settings_24, theme).apply {
            contentDescription = context.getString(R.string.open_input_method_settings)
            setOnClickListener { AppUtil.launchMain(context) }
        }
    }

    private val barExtension by lazy {
        context.horizontalLayout {
            add(settingsButton, lParams(dp(40), dp(40)))
        }
    }

    override fun onCreateBarExtension() = barExtension

    override fun onAttached() {
        floatingKeyboardPref.registerOnChangeListener(onFloatingKeyboardChangeListener)
        candidatesModePref.registerOnChangeListener(onCandidatesModeChangeListener)
        fcitx.launchOnReady {
            val data = it.statusArea()
            service.lifecycleScope.launch {
                onStatusAreaUpdate(data)
            }
        }
    }

    override fun onDetached() {
        floatingKeyboardPref.unregisterOnChangeListener(onFloatingKeyboardChangeListener)
        candidatesModePref.unregisterOnChangeListener(onCandidatesModeChangeListener)
        popupMenu?.dismiss()
        popupMenu = null
    }
}
