/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2025 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Point
import android.graphics.Rect
import android.graphics.Region
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestionsResponse
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.annotation.Keep
import androidx.annotation.RequiresApi
import androidx.core.view.updateLayoutParams
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.CapabilityFlags
import org.fcitx.fcitx5.android.core.FcitxEvent
import org.fcitx.fcitx5.android.daemon.FcitxConnection
import org.fcitx.fcitx5.android.daemon.launchOnReady
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceProvider
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.input.bar.KawaiiBarComponent
import org.fcitx.fcitx5.android.input.broadcast.InputBroadcaster
import org.fcitx.fcitx5.android.input.broadcast.PreeditEmptyStateComponent
import org.fcitx.fcitx5.android.input.broadcast.PunctuationComponent
import org.fcitx.fcitx5.android.input.broadcast.ReturnKeyDrawableComponent
import org.fcitx.fcitx5.android.input.candidates.horizontal.HorizontalCandidateComponent
import org.fcitx.fcitx5.android.input.keyboard.CommonKeyActionListener
import org.fcitx.fcitx5.android.input.keyboard.FloatingKeyboardHandleView
import org.fcitx.fcitx5.android.input.keyboard.KeyboardHeightPercentBase.DisplayMetrics
import org.fcitx.fcitx5.android.input.keyboard.KeyboardHeightPercentBase.RealSize
import org.fcitx.fcitx5.android.input.keyboard.KeyboardWindow
import org.fcitx.fcitx5.android.input.picker.emojiPicker
import org.fcitx.fcitx5.android.input.picker.emoticonPicker
import org.fcitx.fcitx5.android.input.picker.punctuationPicker
import org.fcitx.fcitx5.android.input.picker.symbolPicker
import org.fcitx.fcitx5.android.input.popup.PopupComponent
import org.fcitx.fcitx5.android.input.preedit.PreeditComponent
import org.fcitx.fcitx5.android.input.wm.InputWindowManager
import org.fcitx.fcitx5.android.utils.unset
import org.fcitx.fcitx5.android.utils.windowManager
import org.fcitx.fcitx5.android.voice.VoiceInputController
import org.fcitx.fcitx5.android.voice.VoiceInputIndicator
import org.fcitx.fcitx5.android.voice.VoiceModelPreloader
import org.mechdancer.dependency.DynamicScope
import org.mechdancer.dependency.manager.wrapToUniqueComponent
import org.mechdancer.dependency.plusAssign
import splitties.dimensions.dp
import splitties.views.dsl.constraintlayout.above
import splitties.views.dsl.constraintlayout.below
import splitties.views.dsl.constraintlayout.bottomOfParent
import splitties.views.dsl.constraintlayout.centerHorizontally
import splitties.views.dsl.constraintlayout.centerVertically
import splitties.views.dsl.constraintlayout.constraintLayout
import splitties.views.dsl.constraintlayout.endOfParent
import splitties.views.dsl.constraintlayout.endToStartOf
import splitties.views.dsl.constraintlayout.lParams
import splitties.views.dsl.constraintlayout.startOfParent
import splitties.views.dsl.constraintlayout.startToEndOf
import splitties.views.dsl.constraintlayout.topOfParent
import splitties.views.dsl.core.add
import splitties.views.dsl.core.imageView
import splitties.views.dsl.core.matchParent
import splitties.views.dsl.core.view
import splitties.views.dsl.core.wrapContent
import splitties.views.imageDrawable
import timber.log.Timber
import kotlin.math.max
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class InputView(
    service: FcitxInputMethodService,
    fcitx: FcitxConnection,
    theme: Theme
) : BaseInputView(service, fcitx, theme) {

    private val keyBorder by ThemeManager.prefs.keyBorder

    private val customBackground = imageView {
        scaleType = ImageView.ScaleType.CENTER_CROP
    }

    private val placeholderOnClickListener = OnClickListener { }

    // use clickable view as padding, so MotionEvent can be split to padding view and keyboard view
    private val leftPaddingSpace = view(::View) {
        setOnClickListener(placeholderOnClickListener)
    }
    private val rightPaddingSpace = view(::View) {
        setOnClickListener(placeholderOnClickListener)
    }
    private val bottomPaddingSpace = view(::View) {
        // height as keyboardBottomPadding
        // bottomMargin as WindowInsets (Navigation Bar) offset
        setOnClickListener(placeholderOnClickListener)
    }

    private val scope = DynamicScope()
    private val broadcaster = InputBroadcaster()
    private val popup = PopupComponent()
    private val punctuation = PunctuationComponent()
    private val returnKeyDrawable = ReturnKeyDrawableComponent()
    private val preeditEmptyState = PreeditEmptyStateComponent()
    private val preedit = PreeditComponent()
    private val commonKeyActionListener = CommonKeyActionListener()
    private val windowManager = InputWindowManager()
    private val kawaiiBar = KawaiiBarComponent()
    private val horizontalCandidate = HorizontalCandidateComponent()
    private val keyboardWindow = KeyboardWindow()
    private val symbolPicker = symbolPicker()
    private val emojiPicker = emojiPicker()
    private val emoticonPicker = emoticonPicker()
    private val punctuationPicker = punctuationPicker()

    private fun setupScope() {
        scope += this@InputView.wrapToUniqueComponent()
        scope += service.wrapToUniqueComponent()
        scope += fcitx.wrapToUniqueComponent()
        scope += theme.wrapToUniqueComponent()
        scope += themedContext.wrapToUniqueComponent()
        scope += broadcaster
        scope += popup
        scope += punctuation
        scope += returnKeyDrawable
        scope += preeditEmptyState
        scope += preedit
        scope += commonKeyActionListener
        scope += windowManager
        scope += kawaiiBar
        scope += horizontalCandidate
        broadcaster.onScopeSetupFinished(scope)
    }

    private val appPrefs = AppPrefs.getInstance()
    private val keyboardPrefs = appPrefs.keyboard
    private val internalPrefs = appPrefs.internal

    private val focusChangeResetKeyboard by keyboardPrefs.focusChangeResetKeyboard

    private val keyboardHeightPercent = keyboardPrefs.keyboardHeightPercent
    private val keyboardHeightPercentLandscape = keyboardPrefs.keyboardHeightPercentLandscape
    private val keyboardSidePadding = keyboardPrefs.keyboardSidePadding
    private val keyboardSidePaddingLandscape = keyboardPrefs.keyboardSidePaddingLandscape
    private val keyboardBottomPadding = keyboardPrefs.keyboardBottomPadding
    private val keyboardBottomPaddingLandscape = keyboardPrefs.keyboardBottomPaddingLandscape
    private val floatingKeyboardPref = keyboardPrefs.floatingKeyboard

    private val floatingScalePref = internalPrefs.floatingKeyboardScale
    private val floatingWidthScalePref = internalPrefs.floatingKeyboardWidthScale
    private val floatingHeightScalePref = internalPrefs.floatingKeyboardHeightScale
    private val floatingXPref = internalPrefs.floatingKeyboardX
    private val floatingYPref = internalPrefs.floatingKeyboardY

    private val advancedPrefs = AppPrefs.getInstance().advanced
    private val keyboardHeightPercentBase = advancedPrefs.keyboardHeightPercentBase

    private val keyboardSizePrefs = listOf(
        keyboardHeightPercent,
        keyboardHeightPercentLandscape,
        keyboardSidePadding,
        keyboardSidePaddingLandscape,
        keyboardBottomPadding,
        keyboardBottomPaddingLandscape,
        floatingKeyboardPref,
        keyboardHeightPercentBase,
    )

    private val keyboardHeightPx: Int
        get() {
            val baseType = keyboardHeightPercentBase.getValue()
            val base = when (baseType) {
                DisplayMetrics -> resources.displayMetrics.heightPixels
                RealSize -> Point().also {
                    @Suppress("DEPRECATION")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        context.display
                    } else {
                        context.windowManager.defaultDisplay
                    }.getRealSize(it)
                }.y
            }
            val percent = when (resources.configuration.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> keyboardHeightPercentLandscape
                else -> keyboardHeightPercent
            }.getValue()
            Timber.d("keyboardHeightPx get(): baseType=${baseType}, base=${base}, percent=${percent}")
            return base * percent / 100
        }

    private val keyboardSidePaddingPx: Int
        get() {
            val value = when (resources.configuration.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> keyboardSidePaddingLandscape
                else -> keyboardSidePadding
            }.getValue()
            return dp(value)
        }

    private val keyboardBottomPaddingPx: Int
        get() {
            val value = when (resources.configuration.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> keyboardBottomPaddingLandscape
                else -> keyboardBottomPadding
            }.getValue()
            return dp(value)
        }

    val keyboardView: View

    private val floatingMinWidthScale = 0.45f
    private val floatingMaxWidthScale = 1.0f
    private val floatingMinHeightScale = 0.45f
    private val floatingMaxHeightScale = 1.0f
    private val floatingHandleHeight = dp(30)
    private val floatingMoveHandleWidth = dp(64)
    private val floatingResizeHandleWidth = dp(36)

    private var floatingMode = floatingKeyboardPref.getValue()
    private var floatingWidthScale = 0.82f
    private var floatingHeightScale = 0.82f
    private var floatingX = 0f
    private var floatingY = 0f
    private var floatingGeometryApplied = false
    private var navbarBottomInset = 0
    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var dragStartX = 0f
    private var dragStartY = 0f
    private var resizeStartRawX = 0f
    private var resizeStartRawY = 0f
    private var resizeStartWidthScale = 1f
    private var resizeStartHeightScale = 1f
    private var resizeStartBottom = 0f

    private val moveHandle = FloatingKeyboardHandleView(
        context, false, theme.keyBackgroundColor, theme.keyTextColor
    ).apply {
        contentDescription = context.getString(R.string.floating_keyboard_move_handle)
        visibility = GONE
    }

    private val resizeHandle = FloatingKeyboardHandleView(
        context, true, theme.keyBackgroundColor, theme.keyTextColor
    ).apply {
        contentDescription = context.getString(R.string.floating_keyboard_resize_handle)
        visibility = GONE
    }

    private val floatingOverlay = FrameLayout(context).apply {
        isClickable = false
        isFocusable = false
        visibility = GONE
        addView(moveHandle, FrameLayout.LayoutParams(floatingMoveHandleWidth, floatingHandleHeight))
        addView(resizeHandle, FrameLayout.LayoutParams(floatingResizeHandleWidth, floatingHandleHeight))
    }

    private val voiceInput = VoiceInputController(service) { indicator ->
        keyboardWindow.setVoiceIndicator(indicator)
        kawaiiBar.setVoiceAnimating(indicator == VoiceInputIndicator.Listening)
        kawaiiBar.setVoicePreparing(indicator == VoiceInputIndicator.Preparing)
    }

    private val voiceModelLoadingListener: (Boolean) -> Unit = { loading ->
        kawaiiBar.setVoiceModelLoading(loading)
    }

    private val moveHandleTouchListener = OnTouchListener { _, event ->
        if (!floatingMode) return@OnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragStartRawX = event.rawX
                dragStartRawY = event.rawY
                dragStartX = floatingX
                dragStartY = floatingY
                parent?.requestDisallowInterceptTouchEvent(true)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                applyFloatingGeometry(
                    dragStartX + (event.rawX - dragStartRawX),
                    dragStartY + (event.rawY - dragStartRawY),
                    floatingWidthScale,
                    floatingHeightScale
                )
                true
            }
            MotionEvent.ACTION_UP -> {
                saveFloatingGeometry()
                parent?.requestDisallowInterceptTouchEvent(false)
                true
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                true
            }
            else -> false
        }
    }

    private val resizeHandleTouchListener = OnTouchListener { _, event ->
        if (!floatingMode) return@OnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resizeStartRawX = event.rawX
                resizeStartRawY = event.rawY
                resizeStartWidthScale = floatingWidthScale
                resizeStartHeightScale = floatingHeightScale
                resizeStartBottom =
                    floatingY + keyboardView.height * floatingHeightScale
                parent?.requestDisallowInterceptTouchEvent(true)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                val kw = keyboardView.width.toFloat()
                val kh = keyboardView.height.toFloat()
                if (kw <= 0f || kh <= 0f) return@OnTouchListener true
                val newWidthScale =
                    (resizeStartWidthScale + (event.rawX - resizeStartRawX) / kw)
                        .coerceIn(floatingMinWidthScale, floatingMaxWidthScale)
                val newHeightScale =
                    (resizeStartHeightScale - (event.rawY - resizeStartRawY) / kh)
                        .coerceIn(floatingMinHeightScale, floatingMaxHeightScale)
                // Keep the bottom edge fixed while dragging the top-right
                // handle vertically, so the handle stays under the finger.
                val newY = resizeStartBottom - kh * newHeightScale
                applyFloatingGeometry(floatingX, newY, newWidthScale, newHeightScale)
                true
            }
            MotionEvent.ACTION_UP -> {
                saveFloatingGeometry()
                parent?.requestDisallowInterceptTouchEvent(false)
                true
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                true
            }
            else -> false
        }
    }

    @Keep
    private val onKeyboardSizeChangeListener = ManagedPreferenceProvider.OnChangeListener { key ->
        if (keyboardSizePrefs.any { it.key == key }) {
            updateKeyboardSize()
        }
    }

    init {
        // MUST call before any operation
        setupScope()

        // restore punctuation mapping in case of InputView recreation
        fcitx.launchOnReady {
            punctuation.updatePunctuationMapping(it.statusAreaActionsCached)
        }

        // make sure KeyboardWindow's view has been created before it receives any broadcast
        windowManager.addEssentialWindow(keyboardWindow, createView = true)
        windowManager.addEssentialWindow(symbolPicker)
        windowManager.addEssentialWindow(emojiPicker)
        windowManager.addEssentialWindow(emoticonPicker)
        windowManager.addEssentialWindow(punctuationPicker)
        // show KeyboardWindow by default
        windowManager.attachWindow(KeyboardWindow)

        broadcaster.onImeUpdate(fcitx.runImmediately { inputMethodEntryCached })

        customBackground.imageDrawable = theme.backgroundDrawable(keyBorder)

        keyboardView = constraintLayout {
            // allow MotionEvent to be delivered to keyboard while pressing on padding views.
            // although it should be default for apps targeting Honeycomb (3.0, API 11) and higher,
            // but it's not the case on some devices ... just set it here
            isMotionEventSplittingEnabled = true
            add(customBackground, lParams {
                centerVertically()
                centerHorizontally()
            })
            add(kawaiiBar.view, lParams(matchParent, dp(KawaiiBarComponent.HEIGHT)) {
                topOfParent()
                centerHorizontally()
            })
            add(leftPaddingSpace, lParams {
                below(kawaiiBar.view)
                startOfParent()
                bottomOfParent()
            })
            add(rightPaddingSpace, lParams {
                below(kawaiiBar.view)
                endOfParent()
                bottomOfParent()
            })
            add(windowManager.view, lParams {
                below(kawaiiBar.view)
                above(bottomPaddingSpace)
                /**
                 * set start and end constrain in [updateKeyboardSize]
                 */
            })
            add(bottomPaddingSpace, lParams {
                startToEndOf(leftPaddingSpace)
                endToStartOf(rightPaddingSpace)
                bottomOfParent()
            })
        }

        moveHandle.setOnTouchListener(moveHandleTouchListener)
        resizeHandle.setOnTouchListener(resizeHandleTouchListener)
        keyboardView.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or_, ob ->
            if (floatingMode && (l != ol || t != ot || r != or_ || b != ob)) {
                keyboardView.post { if (floatingMode) applyFloatingGeometryFromPrefs() }
            }
        }
        preedit.ui.root.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or_, ob ->
            if (floatingMode && floatingGeometryApplied &&
                (l != ol || t != ot || r != or_ || b != ob)
            ) {
                preedit.ui.root.post {
                    if (floatingMode && floatingGeometryApplied) {
                        applyFloatingGeometry(
                            floatingX, floatingY, floatingWidthScale, floatingHeightScale
                        )
                    }
                }
            }
        }

        updateKeyboardSize()

        add(preedit.ui.root, lParams(matchParent, wrapContent) {
            above(keyboardView)
            centerHorizontally()
        })
        add(keyboardView, lParams(matchParent, wrapContent) {
            centerHorizontally()
            bottomOfParent()
        })
        add(popup.root, lParams(matchParent, matchParent) {
            centerVertically()
            centerHorizontally()
        })
        add(floatingOverlay, lParams(matchParent, matchParent) {
            centerVertically()
            centerHorizontally()
        })
        keyboardPrefs.registerOnChangeListener(onKeyboardSizeChangeListener)
        advancedPrefs.registerOnChangeListener(onKeyboardSizeChangeListener)
        VoiceModelPreloader.addOnLoadingChangedListener(voiceModelLoadingListener)
    }

    private fun updateKeyboardSize() {
        val floating = floatingKeyboardPref.getValue()
        floatingMode = floating
        windowManager.view.updateLayoutParams {
            height = keyboardHeightPx
        }
        bottomPaddingSpace.updateLayoutParams<LayoutParams> {
            height = if (floating) 0 else keyboardBottomPaddingPx
            bottomMargin = if (floating) 0 else navbarBottomInset
        }
        val sidePadding = if (floating) 0 else keyboardSidePaddingPx
        if (sidePadding == 0) {
            // hide side padding space views when unnecessary
            leftPaddingSpace.visibility = GONE
            rightPaddingSpace.visibility = GONE
            windowManager.view.updateLayoutParams<LayoutParams> {
                startToEnd = unset
                endToStart = unset
                startOfParent()
                endOfParent()
            }
        } else {
            leftPaddingSpace.visibility = VISIBLE
            rightPaddingSpace.visibility = VISIBLE
            leftPaddingSpace.updateLayoutParams {
                width = sidePadding
            }
            rightPaddingSpace.updateLayoutParams {
                width = sidePadding
            }
            windowManager.view.updateLayoutParams<LayoutParams> {
                startToStart = unset
                endToEnd = unset
                startToEndOf(leftPaddingSpace)
                endToStartOf(rightPaddingSpace)
            }
        }
        preedit.ui.root.setPadding(sidePadding, 0, sidePadding, 0)
        kawaiiBar.view.setPadding(sidePadding, 0, sidePadding, 0)
        if (floating) {
            floatingOverlay.visibility = VISIBLE
            moveHandle.visibility = VISIBLE
            resizeHandle.visibility = VISIBLE
            keyboardView.pivotX = 0f
            keyboardView.pivotY = 0f
            preedit.ui.root.pivotX = 0f
            preedit.ui.root.pivotY = 0f
            floatingGeometryApplied = false
            keyboardView.post {
                if (floatingMode) applyFloatingGeometryFromPrefs()
            }
        } else {
            resetFloatingKeyboard()
        }
    }

    private fun resetFloatingKeyboard() {
        floatingGeometryApplied = false
        floatingOverlay.visibility = GONE
        moveHandle.visibility = GONE
        resizeHandle.visibility = GONE
        keyboardView.apply {
            scaleX = 1f
            scaleY = 1f
            translationX = 0f
            translationY = 0f
            pivotX = 0f
            pivotY = 0f
        }
        preedit.ui.root.apply {
            scaleX = 1f
            scaleY = 1f
            translationX = 0f
            translationY = 0f
            pivotX = 0f
            pivotY = 0f
        }
        service.requestInputInsetsUpdate()
    }

    private fun applyFloatingGeometryFromPrefs() {
        if (!floatingMode) return
        val pw = width.toFloat()
        val ph = height.toFloat()
        val kw = keyboardView.width.toFloat()
        val kh = keyboardView.height.toFloat()
        if (pw <= 0f || ph <= 0f || kw <= 0f || kh <= 0f) return
        val legacyScale = floatingScalePref.getValue()
        val widthScale =
            floatingWidthScalePref.getValue().takeIf { it > 0f } ?: legacyScale
        val heightScale =
            floatingHeightScalePref.getValue().takeIf { it > 0f } ?: legacyScale
        val sx = widthScale.coerceIn(floatingMinWidthScale, floatingMaxWidthScale)
        val sy = heightScale.coerceIn(floatingMinHeightScale, floatingMaxHeightScale)
        val sw = kw * sx
        val sh = kh * sy
        val minX = 0f
        val maxX = max(0f, pw - sw)
        val minY = (floatingHandleHeight + dp(8)).toFloat()
        val maxY = max(minY, ph - sh - dp(4))
        val xf = floatingXPref.getValue()
        val yf = floatingYPref.getValue()
        val x = if (xf < 0f) (minX + maxX) / 2f else xf.coerceIn(0f, 1f) * maxX
        val y = if (yf < 0f) maxY else minY + yf.coerceIn(0f, 1f) * (maxY - minY)
        applyFloatingGeometry(x, y, sx, sy)
    }

    private fun applyFloatingGeometry(
        x: Float, y: Float, widthScale: Float, heightScale: Float
    ) {
        if (!floatingMode) return
        val pw = width.toFloat()
        val ph = height.toFloat()
        val kw = keyboardView.width.toFloat()
        val kh = keyboardView.height.toFloat()
        if (pw <= 0f || ph <= 0f || kw <= 0f || kh <= 0f) return
        val sx = widthScale.coerceIn(floatingMinWidthScale, floatingMaxWidthScale)
        val sy = heightScale.coerceIn(floatingMinHeightScale, floatingMaxHeightScale)
        val sw = kw * sx
        val sh = kh * sy
        val minX = 0f
        val maxX = max(0f, pw - sw)
        val minY = (floatingHandleHeight + dp(8)).toFloat()
        val maxY = max(minY, ph - sh - dp(4))
        val cx = x.coerceIn(minX, maxX)
        val cy = y.coerceIn(minY, maxY)
        floatingWidthScale = sx
        floatingHeightScale = sy
        floatingX = cx
        floatingY = cy
        floatingGeometryApplied = true

        keyboardView.pivotX = 0f
        keyboardView.pivotY = 0f
        keyboardView.scaleX = sx
        keyboardView.scaleY = sy
        keyboardView.translationX = cx
        keyboardView.translationY = cy - (ph - kh)

        val handleTop = cy - floatingHandleHeight - dp(2)
        moveHandle.translationX = cx + sw / 2f - floatingMoveHandleWidth / 2f
        moveHandle.translationY = handleTop
        resizeHandle.translationX = cx + sw - floatingResizeHandleWidth
        resizeHandle.translationY = handleTop

        updateFloatingPreedit(cx, cy, sx, sy)
        service.requestInputInsetsUpdate()
    }

    private fun updateFloatingPreedit(
        cx: Float, cy: Float, widthScale: Float, heightScale: Float
    ) {
        val root = preedit.ui.root
        val preeditHeight = root.height.toFloat()
        val reserve = floatingHandleHeight + dp(6)
        val targetTop = cy - reserve - preeditHeight * heightScale
        root.pivotX = 0f
        root.pivotY = 0f
        root.scaleX = widthScale
        root.scaleY = heightScale
        root.translationX = cx
        root.translationY = targetTop - root.top
    }

    private fun saveFloatingGeometry() {
        if (!floatingMode) return
        val pw = width.toFloat()
        val ph = height.toFloat()
        val kw = keyboardView.width.toFloat()
        val kh = keyboardView.height.toFloat()
        if (pw <= 0f || ph <= 0f || kw <= 0f || kh <= 0f) return
        val sw = kw * floatingWidthScale
        val sh = kh * floatingHeightScale
        val maxX = max(0f, pw - sw)
        val minY = (floatingHandleHeight + dp(8)).toFloat()
        val maxY = max(minY, ph - sh - dp(4))
        val xf = if (maxX > 0f) floatingX / maxX else 0f
        val yf = if (maxY > minY) (floatingY - minY) / (maxY - minY) else 0f
        floatingScalePref.setValue((floatingWidthScale + floatingHeightScale) / 2f)
        floatingWidthScalePref.setValue(floatingWidthScale)
        floatingHeightScalePref.setValue(floatingHeightScale)
        floatingXPref.setValue(xf.coerceIn(0f, 1f))
        floatingYPref.setValue(yf.coerceIn(0f, 1f))
    }

    /**
     * Fill [region] with the touchable bounds of the floating keyboard and its handles.
     * Returns false when the keyboard is docked.
     */
    fun fillFloatingTouchableRegion(region: Region): Boolean {
        if (!floatingMode) return false
        val loc = IntArray(2)
        keyboardView.getLocationInWindow(loc)
        val left = loc[0].toFloat()
        val top = loc[1].toFloat()
        val right = left + keyboardView.width * keyboardView.scaleX
        val bottom = top + keyboardView.height * keyboardView.scaleY
        region.set(
            left.roundToInt(), top.roundToInt(),
            right.roundToInt(), bottom.roundToInt()
        )
        arrayOf(moveHandle, resizeHandle).forEach { handle ->
            if (handle.visibility == VISIBLE) {
                handle.getLocationInWindow(loc)
                region.union(Rect(
                    loc[0], loc[1],
                    loc[0] + handle.width, loc[1] + handle.height
                ))
            }
        }
        return true
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        navbarBottomInset = getNavBarBottomInset(insets)
        bottomPaddingSpace.updateLayoutParams<LayoutParams> {
            bottomMargin = if (floatingKeyboardPref.getValue()) 0 else navbarBottomInset
        }
        return insets
    }

    /**
     * called when [InputView] is about to show, or restart
     */
    fun startInput(info: EditorInfo, capFlags: CapabilityFlags, restarting: Boolean = false) {
        broadcaster.onStartInput(info, capFlags)
        returnKeyDrawable.updateDrawableOnEditorInfo(info)
        if (focusChangeResetKeyboard || !restarting) {
            windowManager.attachWindow(KeyboardWindow)
        }
    }

    override fun onStartHandleFcitxEvent() {
        val inputPanelData = fcitx.runImmediately { inputPanelCached }
        val inputMethodEntry = fcitx.runImmediately { inputMethodEntryCached }
        val statusAreaActions = fcitx.runImmediately { statusAreaActionsCached }
        arrayOf(
            FcitxEvent.InputPanelEvent(inputPanelData),
            FcitxEvent.IMChangeEvent(inputMethodEntry),
            FcitxEvent.StatusAreaEvent(
                FcitxEvent.StatusAreaEvent.Data(statusAreaActions, inputMethodEntry)
            )
        ).forEach { handleFcitxEvent(it) }
    }

    override fun handleFcitxEvent(it: FcitxEvent<*>) {
        when (it) {
            is FcitxEvent.CandidateListEvent -> {
                broadcaster.onCandidateUpdate(it.data)
            }
            is FcitxEvent.ClientPreeditEvent -> {
                preeditEmptyState.updatePreeditEmptyState(clientPreedit = it.data)
                broadcaster.onClientPreeditUpdate(it.data)
            }
            is FcitxEvent.InputPanelEvent -> {
                preeditEmptyState.updatePreeditEmptyState(preedit = it.data.preedit)
                broadcaster.onInputPanelUpdate(it.data)
            }
            is FcitxEvent.IMChangeEvent -> {
                broadcaster.onImeUpdate(it.data)
            }
            is FcitxEvent.StatusAreaEvent -> {
                punctuation.updatePunctuationMapping(it.data.actions)
                broadcaster.onStatusAreaUpdate(it.data.actions)
            }
            else -> {}
        }
    }

    fun startVoiceInput() {
        voiceInput.start()
    }

    fun cancelVoiceInput() {
        voiceInput.cancel()
    }

    fun voiceGestureMove(distanceY: Int) {
        voiceInput.onGestureMove(distanceY)
    }

    fun voiceGestureEnd(cancelled: Boolean) {
        voiceInput.onGestureEnd(cancelled)
    }

    fun updateSelection(start: Int, end: Int) {
        broadcaster.onSelectionUpdate(start, end)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun handleInlineSuggestions(response: InlineSuggestionsResponse): Boolean {
        return kawaiiBar.handleInlineSuggestions(response)
    }

    override fun onDetachedFromWindow() {
        advancedPrefs.unregisterOnChangeListener(onKeyboardSizeChangeListener)
        keyboardPrefs.unregisterOnChangeListener(onKeyboardSizeChangeListener)
        VoiceModelPreloader.removeOnLoadingChangedListener(voiceModelLoadingListener)
        voiceInput.release()
        // clear DynamicScope, implies that InputView should not be attached again after detached.
        scope.clear()
        super.onDetachedFromWindow()
    }

}
