/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.voice

/**
 * Native helper for asking the kernel to read a whole model file into the reclaimable page cache.
 * Implemented in native-lib.cpp with posix_fadvise(POSIX_FADV_WILLNEED).
 */
internal object VoicePageCache {
    init {
        System.loadLibrary("native-lib")
    }

    external fun fadviseWillNeed(path: String): Boolean
}