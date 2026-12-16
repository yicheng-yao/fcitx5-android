/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.input.FcitxInputMethodService
import org.fcitx.fcitx5.android.ui.main.MainActivity
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute

class VoiceInputController(
    private val service: FcitxInputMethodService,
    private val theme: Theme
) {
    private enum class Phase { Hidden, Loading, Listening, Recognizing, Result, Error }

    private class SessionState {
        @Volatile
        var stopRequested = false

        @Volatile
        var cancelRequested = false
    }

    private val context: Context = service
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    val view: View = LayoutInflater.from(service).inflate(R.layout.view_voice_input_panel, null)
    private val card = view.findViewById<LinearLayout>(R.id.voice_panel_card)
    private val title = view.findViewById<TextView>(R.id.voice_panel_title)
    private val status = view.findViewById<TextView>(R.id.voice_panel_status)
    private val resultText = view.findViewById<TextView>(R.id.voice_panel_result)
    private val primaryButton = view.findViewById<Button>(R.id.voice_panel_primary)
    private val secondaryButton = view.findViewById<Button>(R.id.voice_panel_secondary)

    private var phase = Phase.Hidden
    private var job: Job? = null
    private var currentModel: VoiceModelSpec? = null
    private var session: SessionState? = null

    init {
        setupColors()
        // Consume touches outside the card so the keyboard below cannot be typed on accidentally.
        view.setOnClickListener { }
        card.setOnClickListener { }
    }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    private fun rounded(color: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(color)
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }

    private fun setupColors() {
        card.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(theme.keyBackgroundColor)
            setStroke(dp(1), theme.dividerColor)
        }
        title.setTextColor(theme.keyTextColor)
        status.setTextColor(theme.candidateCommentColor)
        resultText.setTextColor(theme.keyTextColor)
        resultText.background = rounded(theme.altKeyBackgroundColor)
        styleButton(primaryButton, primary = true)
        styleButton(secondaryButton, primary = false)
    }

    private fun styleButton(button: Button, primary: Boolean) {
        button.background = if (primary) {
            rounded(theme.genericActiveBackgroundColor)
        } else {
            rounded(theme.altKeyBackgroundColor, theme.dividerColor)
        }
        button.setTextColor(
            if (primary) theme.genericActiveForegroundColor else theme.keyTextColor
        )
        button.isAllCaps = false
        button.textSize = 14f
        button.minWidth = 0
        button.minimumWidth = 0
        button.minHeight = 0
        button.minimumHeight = 0
        button.setPadding(dp(14), dp(8), dp(14), dp(8))
        button.stateListAnimator = null
    }

    private fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

    fun start() {
        if (phase != Phase.Hidden) return
        val model = VoiceModelManager.activeModel(context)
        if (model == null) {
            showNeedModel()
            return
        }
        if (!hasPermission()) {
            showNeedPermission()
            return
        }
        currentModel = model
        beginListening(model)
    }

    fun cancel() {
        session?.let {
            it.cancelRequested = true
            it.stopRequested = true
        }
        job?.cancel()
        job = null
        hidePanel()
    }

    fun release() {
        session?.let {
            it.cancelRequested = true
            it.stopRequested = true
        }
        job?.cancel()
        job = null
        session = null
        mainHandler.removeCallbacksAndMessages(null)
        scope.cancel()
        view.visibility = View.GONE
    }

    private fun showPanel() {
        view.visibility = View.VISIBLE
    }

    private fun hidePanel() {
        phase = Phase.Hidden
        session = null
        view.visibility = View.GONE
    }

    private fun setButtons(
        primaryText: Int,
        primaryAction: () -> Unit,
        secondaryText: Int,
        secondaryAction: () -> Unit
    ) {
        primaryButton.isEnabled = true
        primaryButton.alpha = 1f
        primaryButton.setText(primaryText)
        primaryButton.setOnClickListener { primaryAction() }
        secondaryButton.isEnabled = true
        secondaryButton.setText(secondaryText)
        secondaryButton.setOnClickListener { secondaryAction() }
    }

    private fun showNeedModel() {
        phase = Phase.Error
        view.visibility = View.VISIBLE
        title.setText(R.string.voice_input_title)
        status.setText(R.string.voice_input_need_model)
        resultText.visibility = View.GONE
        setButtons(
            R.string.voice_input_open_settings,
            { openVoiceSettings() },
            R.string.voice_input_cancel,
            { hidePanel() }
        )
    }

    private fun showNeedPermission() {
        phase = Phase.Error
        view.visibility = View.VISIBLE
        title.setText(R.string.voice_input_title)
        status.setText(R.string.voice_input_need_permission)
        resultText.visibility = View.GONE
        setButtons(
            R.string.voice_input_grant,
            { launchPermissionActivity() },
            R.string.voice_input_cancel,
            { hidePanel() }
        )
    }

    private fun openVoiceSettings() {
        hidePanel()
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_RUN
            putExtra(
                MainActivity.EXTRA_SETTINGS_ROUTE,
                SettingsRoute.VoiceModels as Parcelable
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    private fun launchPermissionActivity() {
        hidePanel()
        val intent = Intent(context, VoicePermissionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    private fun beginListening(model: VoiceModelSpec) {
        session?.let {
            it.cancelRequested = true
            it.stopRequested = true
        }
        job?.cancel()
        val state = SessionState()
        session = state
        showPanel()
        phase = Phase.Loading
        title.setText(R.string.voice_input_title)
        status.setText(R.string.voice_input_loading)
        resultText.visibility = View.VISIBLE
        resultText.setText(R.string.voice_input_placeholder)
        primaryButton.isEnabled = true
        primaryButton.alpha = 1f
        primaryButton.setText(R.string.voice_input_done)
        primaryButton.setOnClickListener {
            if (phase == Phase.Loading || phase == Phase.Listening) {
                state.stopRequested = true
                showRecognizing()
            }
        }
        secondaryButton.setText(R.string.voice_input_cancel)
        secondaryButton.setOnClickListener { cancel() }

        job = scope.launch {
            val thisJob = coroutineContext[Job]
            try {
                val text = withContext(Dispatchers.IO) { recordAndRecognize(model, state) }
                if (state.cancelRequested || job !== thisJob) return@launch
                if (text.isBlank()) {
                    showNoSpeech()
                } else {
                    showResult(text)
                }
            } catch (e: CancellationException) {
                if (!state.cancelRequested && job === thisJob) showError(e)
            } catch (e: Exception) {
                if (!state.cancelRequested && job === thisJob) showError(e)
            }
        }
    }

    private fun showRecognizing() {
        phase = Phase.Recognizing
        status.setText(R.string.voice_input_recognizing)
        primaryButton.isEnabled = false
        primaryButton.alpha = 0.5f
    }

    private fun showNoSpeech() {
        phase = Phase.Result
        status.setText(R.string.voice_input_no_speech)
        resultText.setText(R.string.voice_input_placeholder)
        setButtons(
            R.string.voice_input_retry,
            { currentModel?.let { beginListening(it) } ?: hidePanel() },
            R.string.voice_input_close,
            { hidePanel() }
        )
    }

    private fun showResult(text: String) {
        phase = Phase.Result
        status.setText(R.string.voice_input_result_ready)
        resultText.text = text
        setButtons(
            R.string.voice_input_commit,
            {
                service.commitText(text)
                hidePanel()
            },
            R.string.voice_input_cancel,
            { hidePanel() }
        )
    }

    private fun showError(e: Throwable) {
        phase = Phase.Error
        val detail = e.message?.takeIf { it.isNotBlank() }
        status.text = if (detail != null) {
            context.getString(R.string.voice_input_error) + ": " + detail
        } else {
            context.getString(R.string.voice_input_error)
        }
        resultText.setText(R.string.voice_input_placeholder)
        setButtons(
            R.string.voice_input_retry,
            { currentModel?.let { beginListening(it) } ?: hidePanel() },
            R.string.voice_input_close,
            { hidePanel() }
        )
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(): AudioRecord {
        val minBuffer = AudioRecord.getMinBufferSize(
            VOICE_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            throw IllegalStateException("AudioRecord is unavailable on this device")
        }
        val bufferSize = maxOf(minBuffer, VOICE_SAMPLE_RATE / 5 * 2 * 2)
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        var lastError: Exception? = null
        for (source in sources) {
            try {
                val record = AudioRecord(
                    source,
                    VOICE_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                if (record.state == AudioRecord.STATE_INITIALIZED) return record
                record.release()
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw IllegalStateException(lastError?.message ?: "AudioRecord initialization failed")
    }

    private fun recordAndRecognize(model: VoiceModelSpec, state: SessionState): String {
        var engine: VoiceEngine? = null
        var record: AudioRecord? = null
        try {
            val voiceEngine = VoiceEngineFactory.create(context, model)
            engine = voiceEngine
            if (state.cancelRequested || state.stopRequested) return ""

            val audioRecord = try {
                createAudioRecord()
            } catch (e: Exception) {
                throw IllegalStateException(
                    context.getString(
                        R.string.voice_input_start_failed,
                        e.message ?: e.javaClass.simpleName
                    )
                )
            }
            record = audioRecord
            try {
                audioRecord.startRecording()
            } catch (e: Exception) {
                throw IllegalStateException(
                    context.getString(
                        R.string.voice_input_start_failed,
                        e.message ?: e.javaClass.simpleName
                    )
                )
            }
            if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw IllegalStateException(
                    context.getString(
                        R.string.voice_input_start_failed,
                        "recording state"
                    )
                )
            }
            mainHandler.post {
                if (!state.cancelRequested && session === state && phase == Phase.Loading) {
                    phase = Phase.Listening
                    status.setText(R.string.voice_input_listening)
                }
            }

            val maxSamples = VOICE_SAMPLE_RATE * MAX_RECORD_SECONDS
            val all = FloatArray(maxSamples)
            var total = 0
            val pcm = ShortArray(1600)
            var lastPartialAt = 0L
            while (!state.stopRequested && !state.cancelRequested && total < maxSamples) {
                val n = audioRecord.read(pcm, 0, minOf(pcm.size, maxSamples - total))
                if (n < 0) break
                if (n == 0) continue
                val chunk = FloatArray(n) { i -> pcm[i] / 32768.0f }
                System.arraycopy(chunk, 0, all, total, n)
                total += n
                val partial = voiceEngine.acceptChunk(chunk)
                if (!partial.isNullOrEmpty()) {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastPartialAt >= 180L) {
                        lastPartialAt = now
                        mainHandler.post {
                            if (!state.cancelRequested && session === state &&
                                (phase == Phase.Listening || phase == Phase.Loading)
                            ) {
                                resultText.text = partial
                            }
                        }
                    }
                }
            }

            runCatching {
                if (audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.stop()
                }
            }
            runCatching { audioRecord.release() }
            record = null
            if (state.cancelRequested) return ""
            if (total < VOICE_SAMPLE_RATE / 5) {
                throw IllegalStateException(context.getString(R.string.voice_input_too_short))
            }
            val samples = all.copyOf(total)
            return voiceEngine.finish(samples).trim()
        } finally {
            record?.let { r ->
                runCatching {
                    if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) r.stop()
                }
                runCatching { r.release() }
            }
            engine?.let { e -> runCatching { e.close() } }
        }
    }

    companion object {
        private const val MAX_RECORD_SECONDS = 60
    }
}