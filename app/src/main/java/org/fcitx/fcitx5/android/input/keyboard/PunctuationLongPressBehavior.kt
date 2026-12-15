/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceEnum

enum class CommaLongPressBehavior(override val stringRes: Int) : ManagedPreferenceEnum {
    QuickPunctuation(R.string.punct_long_press_quick_panel),
    EmojiMenu(R.string.punct_long_press_emoji_menu),
    None(R.string.punct_long_press_none);
}

enum class PeriodLongPressBehavior(override val stringRes: Int) : ManagedPreferenceEnum {
    QuickPunctuation(R.string.punct_long_press_quick_panel),
    None(R.string.punct_long_press_none);
}
