/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.keyboard

import androidx.annotation.StringRes
import org.fcitx.fcitx5.android.R

object AlphabetSymbolLibrary {

    data class Category(
        @StringRes val nameRes: Int,
        val symbols: List<String>
    )

    val categories: List<Category> = listOf(
        Category(
            R.string.alphabet_symbol_greek,
            listOf(
                "α", "β", "γ", "δ", "ε", "ζ", "η", "θ", "ι", "κ", "λ", "μ",
                "ν", "ξ", "ο", "π", "ρ", "σ", "τ", "υ", "φ", "χ", "ψ", "ω",
                "Γ", "Δ", "Θ", "Λ", "Ξ", "Π", "Σ", "Φ", "Ψ", "Ω"
            )
        ),
        Category(
            R.string.alphabet_symbol_math,
            listOf(
                "±", "∓", "×", "÷", "√", "∛", "∞", "∝", "≈", "≠", "≤", "≥",
                "≡", "≪", "≫", "≃", "∑", "∏", "∂", "∇", "∫", "∬", "∭", "∮", "∆"
            )
        ),
        Category(
            R.string.alphabet_symbol_logic,
            listOf(
                "∈", "∉", "∪", "∩", "∅", "⊆", "⊂", "⊇", "⊃", "∀", "∃", "∄",
                "⇒", "⇔", "∵", "∴", "⊢", "⊨", "∎"
            )
        ),
        Category(
            R.string.alphabet_symbol_geometry,
            listOf("°", "′", "″", "∠", "⊥", "∥", "△", "○", "□", "⊙", "⌒", "⌊", "⌋", "⌈", "⌉")
        ),
        Category(
            R.string.alphabet_symbol_physics,
            listOf("℃", "°", "Δ", "⇌", "↑", "↓", "→", "←", "↔", "ℏ", "ℓ", "Å", "Ω", "Φ")
        ),
        Category(
            R.string.alphabet_symbol_numbers,
            listOf(
                "1", "2", "3", "4", "5", "6", "7", "8", "9", "0",
                "@", "*", "+", "-", "=", "/", "#", "(", ")", "'", ":", "\"",
                "?", "!", "~", "\\", ".", ",", ";", "_", "%", "&", "$", "^"
            )
        ),
        Category(
            R.string.alphabet_symbol_scripts,
            listOf(
                "㎡", "㎥", "㎝", "㎜", "㎏",
                "⁰", "¹", "²", "³", "⁴", "₀", "₁", "₂", "₃", "₄",
                "½", "⅓", "¼", "⅔", "¾", "⅕", "⅙", "⅛", "⅞"
            )
        ),
        Category(
            R.string.alphabet_symbol_arrows_currency,
            listOf(
                "→", "←", "↑", "↓", "↔", "⇒", "⇔", "⟶", "⟹", "⟸", "⟺", "↦",
                "¥", "€", "$", "£", "₽", "₹", "₩", "₿", "¢"
            )
        ),
        Category(
            R.string.alphabet_symbol_latin,
            listOf(
                "á", "à", "â", "ä", "ā", "ǎ", "é", "è", "ê", "ë", "ē", "ě",
                "í", "ì", "î", "ï", "ī", "ǐ", "ó", "ò", "ô", "ö", "ō", "ǒ",
                "ú", "ù", "û", "ü", "ū", "ǔ", "ñ", "ç", "ß"
            )
        )
    )

    fun contains(symbol: String): Boolean = categories.any { symbol in it.symbols }
}