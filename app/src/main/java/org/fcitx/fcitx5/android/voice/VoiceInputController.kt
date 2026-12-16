/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.input.FcitxInputMethodService
import org.fcitx.fcitx5.android.utils.toast

enum class VoiceInputIndicator {
    Hidden, Preparing, Listening, Recognizing
}

class VoiceInputController(
    private val service: FcitxInputMethodService,
    private val setIndicator: (VoiceInputIndicator) -> Unit
) {
    private class SessionState(val id: Long) {
        @Volatile
        var cancelRequested = false

        @Volatile
        var stopRequested = false

        @Volatile
        var listening = false

        @Volatile
        var releaseHandled = false
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: SessionState? = null
    private var job: Job? = null
    private var stopJob: Job? = null
    private var nextId = 0L
    private val cancelThresholdPx =
        64f * service.resources.displayMetrics.density

    private fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(service, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

    fun start() {
        if (session != null) return
        if (!AppPrefs.getInstance().internal.voiceInputEnabled.getValue()) {
            service.toast(R.string.voice_input_disabled)
            return
        }
        val model = VoiceModelManager.activeModel(service)
        if (model == null) {
            service.toast(R.string.voice_input_need_model)
            return
        }
        if (!hasPermission()) {
            runCatching {
                service.startActivity(
                    Intent(service, VoicePermissionActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }.onFailure {
                service.toast(R.string.voice_input_need_permission)
            }
            return
        }
        val state = SessionState(++nextId)
        session = state
        setIndicator(VoiceInputIndicator.Preparing)
        job = scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    recordAndRecognize(model, state)
                }
                if (session !== state) return@launch
                if (state.cancelRequested) {
                    service.clearVoiceComposing()
                    finishSession(state)
                    return@launch
                }
                if (text.isBlank()) {
                    service.clearVoiceComposing()
                    if (state.listening) service.toast(R.string.voice_input_no_speech)
                } else {
                    service.commitVoiceComposing(text)
                }
                finishSession(state)
            } catch (e: CancellationException) {
                if (session === state) {
                    service.clearVoiceComposing()
                    finishSession(state)
                }
            } catch (e: Exception) {
                if (session === state) {
                    service.clearVoiceComposing()
                    service.toast(e.message ?: service.getString(R.string.voice_input_error))
                    finishSession(state)
                }
            }
        }
    }

    /** Vertical finger movement while the voice long-press is active; negative means upward. */
    fun onGestureMove(distanceY: Int) {
        if (session != null && distanceY <= -cancelThresholdPx) {
            cancelSession()
        }
    }

    /** Finger released (or gesture cancelled by the system). */
    fun onGestureEnd(cancelled: Boolean) {
        val state = session ?: return
        if (cancelled) {
            cancelSession()
            return
        }
        if (!state.listening) {
            // Lifted before the model and recorder became ready: cancel without committing.
            cancelSession()
            return
        }
        if (state.releaseHandled) return
        state.releaseHandled = true
        // Leave the candidate-bar animation immediately; any trailing delay records silently.
        setIndicator(VoiceInputIndicator.Recognizing)
        val delayMs = AppPrefs.getInstance().internal.voiceInputEndDelayMs.getValue()
            .coerceIn(0, 5000)
        if (delayMs <= 0) {
            state.stopRequested = true
        } else {
            stopJob?.cancel()
            stopJob = scope.launch {
                delay(delayMs.toLong())
                if (session === state && !state.cancelRequested) {
                    state.stopRequested = true
                }
                stopJob = null
            }
        }
    }

    fun cancel() {
        cancelSession()
    }

    fun release() {
        cancelSession()
        scope.cancel()
    }

    private fun cancelSession() {
        val state = session
        if (state != null) {
            state.cancelRequested = true
            state.stopRequested = true
        }
        job?.cancel()
        job = null
        stopJob?.cancel()
        stopJob = null
        session = null
        service.clearVoiceComposing()
        setIndicator(VoiceInputIndicator.Hidden)
    }

    private fun finishSession(state: SessionState) {
        if (session !== state) return
        state.cancelRequested = true
        job = null
        stopJob?.cancel()
        stopJob = null
        session = null
        setIndicator(VoiceInputIndicator.Hidden)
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

    private fun vibrateVoiceReady() {
        val vibrator = service.getSystemService(Vibrator::class.java) ?: return
        if (!vibrator.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(35L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(35L)
            }
        }
    }

    private fun stopRecord(record: AudioRecord) {
        runCatching {
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                record.stop()
            }
        }
        runCatching { record.release() }
    }

    private suspend fun recordAndRecognize(
        model: VoiceModelSpec,
        state: SessionState
    ): String {
        var lease: VoiceEngineLease? = null
        var record: AudioRecord? = null
        var completed = false
        try {
            // This can take a moment for larger models; the space bar shows a waiting state.
            val voiceLease = VoiceModelPreloader.acquire(service, model)
            lease = voiceLease
            val voiceEngine = voiceLease.engine
            if (state.cancelRequested || state.stopRequested) return ""

            val audioRecord = try {
                createAudioRecord()
            } catch (e: Exception) {
                throw IllegalStateException(
                    service.getString(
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
                    service.getString(
                        R.string.voice_input_start_failed,
                        e.message ?: e.javaClass.simpleName
                    )
                )
            }
            if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw IllegalStateException(
                    service.getString(R.string.voice_input_start_failed, "recording state")
                )
            }

            withContext(Dispatchers.Main.immediate) {
                if (state.cancelRequested || state.stopRequested || session !== state) {
                    state.cancelRequested = true
                } else {
                    state.listening = true
                    setIndicator(VoiceInputIndicator.Listening)
                    vibrateVoiceReady()
                    service.prepareVoiceInput()
                }
            }
            if (state.cancelRequested || state.stopRequested) return ""

            val maxSamples = VOICE_SAMPLE_RATE * MAX_RECORD_SECONDS
            val all = FloatArray(maxSamples)
            var total = 0
            val pcm = ShortArray(800)
            var lastPartial = ""
            var lastPartialAt = 0L

            while (!state.stopRequested && !state.cancelRequested && total < maxSamples) {
                val n = audioRecord.read(pcm, 0, minOf(pcm.size, maxSamples - total))
                if (n < 0) break
                if (n == 0) continue
                val chunk = FloatArray(n) { i -> pcm[i] / 32768.0f }
                System.arraycopy(chunk, 0, all, total, n)
                total += n
                val partial = voiceEngine.acceptChunk(chunk)?.trim()
                if (!partial.isNullOrEmpty() && partial != lastPartial) {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastPartialAt >= 90L) {
                        lastPartial = partial
                        lastPartialAt = now
                        withContext(Dispatchers.Main.immediate) {
                            if (!state.cancelRequested && !state.stopRequested &&
                                session === state && state.listening
                            ) {
                                service.updateVoiceComposing(partial)
                            }
                        }
                    }
                }
            }

            stopRecord(audioRecord)
            record = null
            if (state.cancelRequested) return ""
            if (total < VOICE_SAMPLE_RATE / 5) {
                throw IllegalStateException(service.getString(R.string.voice_input_too_short))
            }
            withContext(Dispatchers.Main.immediate) {
                if (!state.cancelRequested && session === state) {
                    setIndicator(VoiceInputIndicator.Recognizing)
                }
            }
            val samples = all.copyOf(total)
            val result = voiceEngine.finish(samples).trim()
            completed = true
            return result
        } finally {
            record?.let(::stopRecord)
            lease?.let { current ->
                if (completed) VoiceModelPreloader.release(current)
                else VoiceModelPreloader.discard(current)
            }
        }
    }

    companion object {
        private const val MAX_RECORD_SECONDS = 60
    }
}
