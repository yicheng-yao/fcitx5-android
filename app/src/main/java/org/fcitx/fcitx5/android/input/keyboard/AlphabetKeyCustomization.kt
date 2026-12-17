/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.keyboard

import org.fcitx.fcitx5.android.data.prefs.ManagedPreference
import org.json.JSONArray
import org.json.JSONObject

data class AlphabetKeyConfig(
    val secondary: String = "",
    val longPress: List<String> = emptyList()
) {
    fun sanitized(): AlphabetKeyConfig = AlphabetKeyConfig(
        secondary = secondary.trim().take(2),
        longPress = longPress.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            .take(AlphabetKeyCustomization.MAX_EXTRA_SYMBOLS)
    )
}

data class AlphabetKeyCustomization(
    val keys: Map<String, AlphabetKeyConfig>
) {
    operator fun get(letter: String): AlphabetKeyConfig =
        keys[letter.uppercase()] ?: AlphabetKeyConfig()

    fun update(letter: String, config: AlphabetKeyConfig): AlphabetKeyCustomization =
        copy(keys = keys + (letter.uppercase() to config.sanitized()))

    companion object {
        const val MAX_EXTRA_SYMBOLS = 5
        const val PREF_KEY = "alphabet_key_customization"

        val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ".map { it.toString() }
        val ROWS: List<List<String>> = listOf(
            "QWERTYUIOP".map { it.toString() },
            "ASDFGHJKL".map { it.toString() },
            "ZXCVBNM".map { it.toString() }
        )

        private val DEFAULT_SECONDARY = mapOf(
            "Q" to "1", "W" to "2", "E" to "3", "R" to "4", "T" to "5",
            "Y" to "6", "U" to "7", "I" to "8", "O" to "9", "P" to "0",
            "A" to "@", "S" to "*", "D" to "+", "F" to "-", "G" to "=",
            "H" to "/", "J" to "#", "K" to "(", "L" to ")",
            "Z" to "'", "X" to ":", "C" to "\"", "V" to "?", "B" to "!",
            "N" to "~", "M" to "\\"
        )

        private val CURATED_EXTRA = mapOf(
            "A" to listOf("α", "β", "γ", "δ", "θ"),
            "B" to listOf("±", "∓", "×", "÷", "√"),
            "C" to listOf("℃", "°", "Δ", "⇌", "↑"),
            "D" to listOf("∂", "∇", "∫", "∬", "∮"),
            "G" to listOf("°", "′", "″", "∠", "⊥"),
            "H" to listOf("ℏ", "ℓ", "Å", "Ω", "Φ"),
            "U" to listOf("∈", "∉", "∪", "∩", "∅"),
            "Y" to listOf("¥", "€", "$", "£", "₽")
        )

        private val LITE_EXTRA = mapOf(
            "A" to listOf("α", "β", "γ", "θ"),
            "B" to listOf("±", "×", "÷", "√"),
            "D" to listOf("∂", "∇", "∫", "∮"),
            "H" to listOf("ℏ", "Ω", "Φ"),
            "U" to listOf("∈", "∪", "∩", "∅")
        )

        private fun build(extras: Map<String, List<String>>) =
            AlphabetKeyCustomization(LETTERS.associateWith { letter ->
                AlphabetKeyConfig(
                    secondary = DEFAULT_SECONDARY[letter].orEmpty(),
                    longPress = extras[letter].orEmpty()
                )
            })

        // Default matches the stock keyboard: secondary symbols only, no extra long-press symbols.
        fun defaults(): AlphabetKeyCustomization = build(emptyMap())

        fun curated(): AlphabetKeyCustomization = build(CURATED_EXTRA)

        fun lite(): AlphabetKeyCustomization = build(LITE_EXTRA)

        val CODEC = object : ManagedPreference.StringLikeCodec<AlphabetKeyCustomization> {
            override fun encode(x: AlphabetKeyCustomization): String = encodeCustomization(x)
            override fun decode(raw: String): AlphabetKeyCustomization = decodeCustomization(raw)
        }
    }
}

private fun encodeCustomization(value: AlphabetKeyCustomization): String {
    val root = JSONObject()
    AlphabetKeyCustomization.LETTERS.forEach { letter ->
        val config = value[letter]
        val obj = JSONObject()
        obj.put("secondary", config.secondary)
        val array = JSONArray()
        config.longPress.forEach { array.put(it) }
        obj.put("longPress", array)
        root.put(letter, obj)
    }
    return root.toString()
}

private fun decodeCustomization(raw: String): AlphabetKeyCustomization {
    return try {
        val root = JSONObject(raw)
        val defaultCustomization = AlphabetKeyCustomization.defaults()
        val keys = AlphabetKeyCustomization.LETTERS.associateWith { letter ->
            val default = defaultCustomization[letter]
            val obj = root.optJSONObject(letter) ?: return@associateWith default
            val secondary = if (obj.has("secondary")) {
                obj.optString("secondary", default.secondary)
            } else default.secondary
            val extras = mutableListOf<String>()
            obj.optJSONArray("longPress")?.let { array: JSONArray ->
                for (i in 0 until array.length()) {
                    val symbol = array.optString(i, "")
                    if (symbol.isNotEmpty()) extras.add(symbol)
                }
            }
            AlphabetKeyConfig(secondary, extras).sanitized()
        }
        AlphabetKeyCustomization(keys)
    } catch (_: Exception) {
        AlphabetKeyCustomization.defaults()
    }
}