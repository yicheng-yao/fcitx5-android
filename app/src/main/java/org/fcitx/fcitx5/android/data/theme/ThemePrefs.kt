/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2023 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.data.theme

import android.content.SharedPreferences
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.content.edit
import org.fcitx.fcitx5.android.BuildConfig
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.ManagedPreference
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceCategory
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceEnum
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceUi

class ThemePrefs(sharedPreferences: SharedPreferences) :
    ManagedPreferenceCategory(R.string.theme, sharedPreferences) {

    private fun themePreference(
        @StringRes
        title: Int,
        key: String,
        defaultValue: Theme,
        @StringRes
        summary: Int? = null,
        enableUiOn: (() -> Boolean)? = null
    ): ManagedThemePreference {
        val pref = ManagedThemePreference(sharedPreferences, key, defaultValue)
        val ui = ManagedThemePreferenceUi(title, key, defaultValue, summary, enableUiOn)
        pref.register()
        ui.registerUi()
        return pref
    }

    val keyBorder = switch(R.string.key_border, "key_border", false)

    val keyBorderStroke = switch(
        R.string.key_border_stroke, "key_border_stroke", false,
        enableUiOn = { keyBorder.getValue() }
    )

    val keyRippleEffect = switch(R.string.key_ripple_effect, "key_ripple_effect", false)

    val keyHorizontalMargin: ManagedPreference.PInt
    val keyHorizontalMarginLandscape: ManagedPreference.PInt

    init {
        val (primary, secondary) = twinInt(
            R.string.key_horizontal_margin,
            R.string.portrait,
            "key_horizontal_margin",
            3,
            R.string.landscape,
            "key_horizontal_margin_landscape",
            3,
            0,
            24,
            "dp"
        )
        keyHorizontalMargin = primary
        keyHorizontalMarginLandscape = secondary
    }

    val keyVerticalMargin: ManagedPreference.PInt
    val keyVerticalMarginLandscape: ManagedPreference.PInt

    init {
        val (primary, secondary) = twinInt(
            R.string.key_vertical_margin,
            R.string.portrait,
            "key_vertical_margin",
            7,
            R.string.landscape,
            "key_vertical_margin_landscape",
            4,
            0,
            24,
            "dp"
        )
        keyVerticalMargin = primary
        keyVerticalMarginLandscape = secondary
    }

    val keyRadius = int(R.string.key_radius, "key_radius", 4, 0, 48, "dp")

    val textEditingButtonRadius =
        int(R.string.text_editing_button_radius, "text_editing_button_radius", 8, 0, 48, "dp")

    val clipboardEntryRadius =
        int(R.string.clipboard_entry_radius, "clipboard_entry_radius", 2, 0, 48, "dp")

    enum class PunctuationPosition(override val stringRes: Int) : ManagedPreferenceEnum {
        None(R.string.punctuation_pos_none),
        Bottom(R.string.punctuation_pos_bottom),
        TopRight(R.string.punctuation_pos_top_right);
    }

    val punctuationPosition = enumList(
        R.string.punctuation_position,
        "punctuation_position",
        PunctuationPosition.Bottom
    )

    enum class SpaceLabelFont(override val stringRes: Int) : ManagedPreferenceEnum {
        Default(R.string.space_label_font_default),
        SansSerif(R.string.space_label_font_sans_serif),
        Light(R.string.space_label_font_light),
        Medium(R.string.space_label_font_medium),
        Black(R.string.space_label_font_black),
        Serif(R.string.space_label_font_serif),
        Monospace(R.string.space_label_font_monospace),
        Cursive(R.string.space_label_font_cursive);
    }

    val spaceLabelFont = enumList(
        R.string.space_label_font,
        "space_label_font",
        SpaceLabelFont.Default
    )

    val keyTextWeight = int(
        R.string.key_text_weight,
        "key_text_weight",
        100,
        50,
        150,
        "%"
    )

    val keyTextColor = ManagedPreference.PInt(sharedPreferences, "key_text_color", -1).apply {
        register()
    }

    init {
        ManagedPreferenceUi.KeyTextColor(
            R.string.key_text_color,
            "key_text_color",
            -1
        ).registerUi()
    }

    val keyTextSizeScale = int(
        R.string.key_text_size,
        "key_text_size_scale",
        100,
        60,
        150,
        "%"
    )

    val showKeyboardNumberRow = switch(
        R.string.show_keyboard_number_row,
        "show_keyboard_number_row",
        false
    )

    enum class CandidateDividerStyle(override val stringRes: Int) : ManagedPreferenceEnum {
        Line(R.string.candidate_divider_style_line),
        Dot(R.string.candidate_divider_style_dot),
        None(R.string.candidate_divider_style_none);
    }

    val candidateDividerStyle = enumList(
        R.string.candidate_divider_style,
        "candidate_divider_style",
        CandidateDividerStyle.Line
    )

    enum class CandidateDividerColor(override val stringRes: Int) : ManagedPreferenceEnum {
        ThemeDivider(R.string.candidate_divider_color_theme),
        CandidateText(R.string.candidate_divider_color_text),
        Accent(R.string.candidate_divider_color_accent);
    }

    val candidateDividerColor = enumList(
        R.string.candidate_divider_color,
        "candidate_divider_color",
        CandidateDividerColor.ThemeDivider
    ) { candidateDividerStyle.getValue() != CandidateDividerStyle.None }

    val candidateDividerOpacity = int(
        R.string.candidate_divider_opacity,
        "candidate_divider_opacity",
        100,
        0,
        100,
        "%"
    ) { candidateDividerStyle.getValue() != CandidateDividerStyle.None }

    val candidateDividerThickness = int(
        R.string.candidate_divider_thickness,
        "candidate_divider_thickness",
        1,
        1,
        6,
        "dp"
    ) { candidateDividerStyle.getValue() == CandidateDividerStyle.Line }

    val candidateDividerDotSize = int(
        R.string.candidate_divider_dot_size,
        "candidate_divider_dot_size",
        4,
        2,
        12,
        "dp"
    ) { candidateDividerStyle.getValue() == CandidateDividerStyle.Dot }

    val candidateDividerInset = int(
        R.string.candidate_divider_inset,
        "candidate_divider_inset",
        8,
        0,
        24,
        "dp"
    ) { candidateDividerStyle.getValue() != CandidateDividerStyle.None }

    val candidateItemSpacing = int(
        R.string.candidate_item_spacing,
        "candidate_item_spacing",
        10,
        2,
        24,
        "dp"
    )

    enum class NavbarBackground(override val stringRes: Int) : ManagedPreferenceEnum {
        None(R.string.navbar_bkg_none),
        ColorOnly(R.string.navbar_bkg_color_only),
        Full(R.string.navbar_bkg_full);
    }

    val navbarBackground = enumList(
        R.string.navbar_background,
        "navbar_background",
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) NavbarBackground.Full else NavbarBackground.ColorOnly,
        // 35+ forces edge to edge
        enableUiOn = { Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM }
    ).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            sharedPreferences.edit {
                remove(this@apply.key)
            }
        }
    }

    /**
     * When [followSystemDayNightTheme] is disabled, this theme is used.
     * This is effectively an internal preference which does not need UI.
     */
    val normalModeTheme = ManagedThemePreference(
        sharedPreferences, "normal_mode_theme", ThemeManager.DefaultTheme
    ).also {
        it.register()
    }

    val followSystemDayNightTheme = switch(
        R.string.follow_system_day_night_theme,
        "follow_system_dark_mode",
        true,
        summary = R.string.follow_system_day_night_theme_summary
    )

    val lightModeTheme = themePreference(
        R.string.light_mode_theme,
        "light_mode_theme",
        if (BuildConfig.DEBUG) ThemePreset.MaterialLight else ThemePreset.PixelLight,
        enableUiOn = {
            followSystemDayNightTheme.getValue()
        })

    val darkModeTheme = themePreference(
        R.string.dark_mode_theme,
        "dark_mode_theme",
        if (BuildConfig.DEBUG) ThemePreset.MaterialDark else ThemePreset.PixelDark,
        enableUiOn = {
            followSystemDayNightTheme.getValue()
        })

    val dayNightModePrefNames = setOf(
        followSystemDayNightTheme.key,
        lightModeTheme.key,
        darkModeTheme.key
    )
}
