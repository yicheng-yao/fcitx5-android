/*
 * SPDX-FileCopyrightText: 2026 yicheng-yao
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
#ifndef FCITX5_ANDROID_IMEHANDOFF_H
#define FCITX5_ANDROID_IMEHANDOFF_H

#include <fcitx/inputcontext.h>
#include <fcitx/inputcontextproperty.h>
#include <string>

namespace fcitx {

// Shared between the Android frontend and input method engines during a single
// InputContextSwitchInputMethod event. The outgoing engine stores its raw,
// uncommitted preedit here, and the incoming engine consumes it to rebuild its
// own preedit instead of dropping the typed characters.
struct ImeHandoffState : public InputContextProperty {
    std::string text;
    bool pending = false;

    void clear() {
        text.clear();
        pending = false;
    }
};

inline constexpr const char *ImeHandoffPropertyName = "imeHandoffState";

inline ImeHandoffState *imeHandoffState(InputContext *inputContext) {
    return inputContext ? static_cast<ImeHandoffState *>(
                              inputContext->property(ImeHandoffPropertyName))
                        : nullptr;
}

} // namespace fcitx

#endif // FCITX5_ANDROID_IMEHANDOFF_H