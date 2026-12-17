/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.view.View
import androidx.annotation.Keep
import androidx.core.view.allViews
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.InputMethodEntry
import org.fcitx.fcitx5.android.core.KeyState
import org.fcitx.fcitx5.android.core.KeyStates
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreference
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.data.theme.ThemePrefs.SpaceLabelFont
import org.fcitx.fcitx5.android.voice.VoiceInputIndicator
import org.fcitx.fcitx5.android.input.popup.PopupAction
import splitties.views.imageResource

private fun textLayout(showNumberRow: Boolean): List<List<KeyDef>> {
    val prefs = AppPrefs.getInstance().keyboard
    val alphabetCustomization = prefs.alphabetKeyCustomization.getValue()
    fun letterKey(letter: String): AlphabetKey {
        val config = alphabetCustomization[letter]
        return AlphabetKey(
            letter,
            config.secondary,
            extraPopupSymbols = config.longPress
        )
    }
    val commaBehavior = prefs.commaLongPressBehavior.getValue()
    val periodBehavior = prefs.periodLongPressBehavior.getValue()
    val periodPopup: Array<KeyDef.Popup> = when (periodBehavior) {
        PeriodLongPressBehavior.QuickPunctuation -> arrayOf<KeyDef.Popup>(
            KeyDef.Popup.Preview("."),
            KeyDef.Popup.Keyboard.Preset(".")
        )
        PeriodLongPressBehavior.None -> arrayOf<KeyDef.Popup>(KeyDef.Popup.Preview("."))
    }
    val baseLayout = listOf(
        listOf(
            letterKey("Q"),
            letterKey("W"),
            letterKey("E"),
            letterKey("R"),
            letterKey("T"),
            letterKey("Y"),
            letterKey("U"),
            letterKey("I"),
            letterKey("O"),
            letterKey("P")
        ),
        listOf(
            letterKey("A"),
            letterKey("S"),
            letterKey("D"),
            letterKey("F"),
            letterKey("G"),
            letterKey("H"),
            letterKey("J"),
            letterKey("K"),
            letterKey("L")
        ),
        listOf(
            CapsKey(),
            letterKey("Z"),
            letterKey("X"),
            letterKey("C"),
            letterKey("V"),
            letterKey("B"),
            letterKey("N"),
            letterKey("M"),
            BackspaceKey()
        ),
        listOf(
            LayoutSwitchKey("?123", ""),
            CommaKey(0.1f, KeyDef.Appearance.Variant.Alternative, commaBehavior),
            LanguageKey(),
            SpaceKey(),
            SymbolKey(".", 0.1f, KeyDef.Appearance.Variant.Alternative, periodPopup),
            ReturnKey()
        )
    )
    if (!showNumberRow) return baseLayout
    val numberRow = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").map { digit ->
        SymbolKey(digit, popup = arrayOf(KeyDef.Popup.Preview(digit)))
    }
    return listOf(numberRow) + baseLayout
}

@SuppressLint("ViewConstructor")
class TextKeyboard(
    context: Context,
    theme: Theme
) : BaseKeyboard(context, theme, textLayout(ThemeManager.prefs.showKeyboardNumberRow.getValue())) {

    enum class CapsState { None, Once, Lock }

    companion object {
        const val Name = "Text"
    }

    val caps: ImageKeyView by lazy { findViewById(R.id.button_caps) }
    val backspace: ImageKeyView by lazy { findViewById(R.id.button_backspace) }
    val quickphrase: ImageKeyView by lazy { findViewById(R.id.button_quickphrase) }
    val lang: ImageKeyView by lazy { findViewById(R.id.button_lang) }
    val space: TextKeyView by lazy { findViewById(R.id.button_space) }
    val `return`: ImageKeyView by lazy { findViewById(R.id.button_return) }

    private val showLangSwitchKey = AppPrefs.getInstance().keyboard.showLangSwitchKey

    @Keep
    private val showLangSwitchKeyListener = ManagedPreference.OnChangeListener<Boolean> { _, v ->
        updateLangSwitchKey(v)
    }

    private val keepLettersUppercase = AppPrefs.getInstance().keyboard.keepLettersUppercase

    @Keep
    private val keepLettersUppercaseListener = ManagedPreference.OnChangeListener<Boolean> { _, _ ->
        updateAlphabetKeys()
    }

    init {
        updateLangSwitchKey(showLangSwitchKey.getValue())
        showLangSwitchKey.registerOnChangeListener(showLangSwitchKeyListener)
        keepLettersUppercase.registerOnChangeListener(keepLettersUppercaseListener)
    }

    private val textKeys: List<TextKeyView> by lazy {
        allViews.filterIsInstance(TextKeyView::class.java).toList()
    }

    private var capsState: CapsState = CapsState.None

    private fun isAsciiLetter(c: Char): Boolean = c in 'A'..'Z' || c in 'a'..'z'

    private fun transformAlphabet(c: String): String {
        return when (capsState) {
            CapsState.None -> c.lowercase()
            else -> c.uppercase()
        }
    }

    private var punctuationMapping: Map<String, String> = mapOf()
    private fun transformPunctuation(p: String) = punctuationMapping.getOrDefault(p, p)

    override fun onAction(action: KeyAction, source: KeyActionListener.Source) {
        var transformed = action
        when (action) {
            is KeyAction.FcitxKeyAction -> when (source) {
                KeyActionListener.Source.Keyboard -> {
                    val isLetter = action.act.length == 1 && isAsciiLetter(action.act[0])
                    when (capsState) {
                        CapsState.None -> {
                            if (isLetter) transformed = action.copy(act = action.act.lowercase())
                        }
                        CapsState.Once -> {
                            if (isLetter) transformed = action.copy(
                                act = action.act.uppercase(),
                                states = KeyStates(KeyState.Virtual, KeyState.Shift)
                            )
                            switchCapsState()
                        }
                        CapsState.Lock -> {
                            if (isLetter) transformed = action.copy(
                                act = action.act.uppercase(),
                                states = KeyStates(KeyState.Virtual, KeyState.CapsLock)
                            )
                        }
                    }
                }
                KeyActionListener.Source.Popup -> {
                    if (capsState == CapsState.Once) {
                        switchCapsState()
                    }
                }
            }
            is KeyAction.CapsAction -> switchCapsState(action.lock)
            else -> {}
        }
        super.onAction(transformed, source)
    }

    override fun onAttach() {
        capsState = CapsState.None
        updateCapsButtonIcon()
        updateAlphabetKeys()
    }

    override fun onReturnDrawableUpdate(returnDrawable: Int) {
        `return`.img.imageResource = returnDrawable
    }

    override fun onPunctuationUpdate(mapping: Map<String, String>) {
        punctuationMapping = mapping
        updatePunctuationKeys()
    }

    private var baseSpaceLabel: CharSequence = ""
    private var voiceIndicator = VoiceInputIndicator.Hidden

    override fun onInputMethodUpdate(ime: InputMethodEntry) {
        baseSpaceLabel = buildString {
            append(spaceLabelName(ime))
            ime.subMode.run { label.ifEmpty { name.ifEmpty { null } } }?.let { append(" ($it)") }
        }
        applySpaceLabel()
        if (capsState != CapsState.None) {
            switchCapsState()
        }
    }

    fun setVoiceIndicator(state: VoiceInputIndicator) {
        if (voiceIndicator == state) return
        voiceIndicator = state
        applySpaceLabel()
    }

    private fun applySpaceLabel() {
        space.mainText.typeface = spaceLabelTypeface()
        space.mainText.text = when (voiceIndicator) {
            VoiceInputIndicator.Hidden -> baseSpaceLabel
            VoiceInputIndicator.Preparing -> context.getString(R.string.voice_space_preparing)
            VoiceInputIndicator.Listening -> context.getString(R.string.voice_space_listening)
            VoiceInputIndicator.Recognizing -> context.getString(R.string.voice_space_recognizing)
        }
    }

    // Show "拼音" on the space bar for the Pinyin input method
    private fun spaceLabelName(ime: InputMethodEntry): String = when {
        ime.uniqueName == "pinyin" || ime.addon == "pinyin" -> "拼音"
        else -> ime.displayName
    }

    private fun spaceLabelTypeface(): Typeface {
        val (base, baseWeight) = when (ThemeManager.prefs.spaceLabelFont.getValue()) {
            SpaceLabelFont.Default -> Typeface.DEFAULT to 400
            SpaceLabelFont.SansSerif -> Typeface.create("sans-serif", Typeface.NORMAL) to 400
            SpaceLabelFont.Light -> Typeface.create("sans-serif-light", Typeface.NORMAL) to 300
            SpaceLabelFont.Medium -> Typeface.create("sans-serif-medium", Typeface.NORMAL) to 500
            SpaceLabelFont.Black -> Typeface.create("sans-serif-black", Typeface.NORMAL) to 900
            SpaceLabelFont.Serif -> Typeface.create("serif", Typeface.NORMAL) to 400
            SpaceLabelFont.Monospace -> Typeface.create("monospace", Typeface.NORMAL) to 400
            SpaceLabelFont.Cursive -> Typeface.create("cursive", Typeface.NORMAL) to 400
        }
        return KeyTextStyle.typeface(base, KeyTextStyle.scaleWeight(baseWeight))
    }

    private fun transformPopupPreview(c: String): String {
        if (c.length != 1) return c
        if (isAsciiLetter(c[0])) return transformAlphabet(c)
        return transformPunctuation(c)
    }

    override fun onPopupAction(action: PopupAction) {
        val newAction = when (action) {
            is PopupAction.PreviewAction -> action.copy(content = transformPopupPreview(action.content))
            is PopupAction.PreviewUpdateAction -> action.copy(content = transformPopupPreview(action.content))
            is PopupAction.ShowKeyboardAction -> {
                when (action.keyboard) {
                    is KeyDef.Popup.Keyboard.Preset -> {
                        val label = action.keyboard.label
                        if (label.length == 1 && label[0].isLetter())
                            action.copy(
                                keyboard = action.keyboard.copy(label = transformAlphabet(label))
                            )
                        else action
                    }
                    is KeyDef.Popup.Keyboard.Explicit -> action
                    is KeyDef.Popup.Keyboard.Alphabet -> {
                        val kb = action.keyboard
                        val items = buildList {
                            // Opposite case of the current letter is always the default
                            // (first, focused) long-press choice. The secondary symbol
                            // stays a swipe-down key only and is not duplicated here.
                            add(
                                if (capsState == CapsState.None) kb.character.uppercase()
                                else kb.character.lowercase()
                            )
                            addAll(kb.extras.map { transformPunctuation(it) })
                        }.distinct().toTypedArray()
                        action.copy(
                            keyboard = KeyDef.Popup.Keyboard.Explicit(items, linear = true)
                        )
                    }
                }
            }
            else -> action
        }
        super.onPopupAction(newAction)
    }

    private fun switchCapsState(lock: Boolean = false) {
        capsState =
            if (lock) {
                when (capsState) {
                    CapsState.Lock -> CapsState.None
                    else -> CapsState.Lock
                }
            } else {
                when (capsState) {
                    CapsState.None -> CapsState.Once
                    else -> CapsState.None
                }
            }
        updateCapsButtonIcon()
        updateAlphabetKeys()
    }

    private fun updateCapsButtonIcon() {
        caps.img.apply {
            imageResource = when (capsState) {
                CapsState.None -> R.drawable.ic_capslock_none
                CapsState.Once -> R.drawable.ic_capslock_once
                CapsState.Lock -> R.drawable.ic_capslock_lock
            }
        }
    }

    private fun updateLangSwitchKey(visible: Boolean) {
        lang.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun updateAlphabetKeys() {
        textKeys.forEach {
            if (it.def !is KeyDef.Appearance.AltText) return@forEach
            it.mainText.text = it.def.displayText.let { str ->
                if (str.length != 1 || !str[0].isLetter()) return@forEach
                if (keepLettersUppercase.getValue()) str.uppercase() else transformAlphabet(str)
            }
        }
    }

    private fun updatePunctuationKeys() {
        textKeys.forEach {
            if (it is AltTextKeyView) {
                it.def as KeyDef.Appearance.AltText
                it.altText.text = transformPunctuation(it.def.altText)
            } else {
                it.def as KeyDef.Appearance.Text
                it.mainText.text = it.def.displayText.let { str ->
                    if (str[0].run { isLetter() || isWhitespace() }) return@forEach
                    transformPunctuation(str)
                }
            }
        }
    }

}
