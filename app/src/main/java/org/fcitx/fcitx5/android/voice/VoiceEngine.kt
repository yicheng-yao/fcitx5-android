/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.voice

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.Closeable
import java.io.File

private const val VOICE_ENGINE_TAG = "VoiceEngine"
const val VOICE_SAMPLE_RATE = 16000

interface VoiceEngine : Closeable {
    /**
     * Feed a chunk of 16 kHz mono float samples. Returns a partial transcript for streaming
     * engines, or null for offline engines.
     */
    fun acceptChunk(samples: FloatArray): String?

    /**
     * Finish recognition and return the final transcript. For offline engines [allSamples]
     * contains the whole utterance; streaming engines have already received chunks.
     */
    fun finish(allSamples: FloatArray): String
}

private class OfflineVoiceEngine(
    private val recognizer: OfflineRecognizer
) : VoiceEngine {
    private var released = false

    override fun acceptChunk(samples: FloatArray): String? = null

    override fun finish(allSamples: FloatArray): String {
        if (allSamples.isEmpty()) return ""
        val stream = recognizer.createStream()
        return try {
            stream.acceptWaveform(allSamples, VOICE_SAMPLE_RATE)
            recognizer.decode(stream)
            recognizer.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    override fun close() {
        if (released) return
        released = true
        runCatching { recognizer.release() }
            .onFailure { Log.w(VOICE_ENGINE_TAG, "Failed to release offline recognizer", it) }
    }
}

private class StreamingVoiceEngine(
    private val recognizer: OnlineRecognizer
) : VoiceEngine {
    private var stream: OnlineStream? = recognizer.createStream()
    private var released = false

    private fun currentStream(): OnlineStream {
        return stream ?: recognizer.createStream().also { stream = it }
    }

    override fun acceptChunk(samples: FloatArray): String? {
        if (samples.isEmpty()) return null
        val s = currentStream()
        s.acceptWaveform(samples, VOICE_SAMPLE_RATE)
        while (recognizer.isReady(s)) {
            recognizer.decode(s)
        }
        return recognizer.getResult(s).text.trim()
    }

    override fun finish(allSamples: FloatArray): String {
        val s = currentStream()
        return try {
            // Add a little trailing silence so the last word is flushed.
            s.acceptWaveform(FloatArray(VOICE_SAMPLE_RATE / 2), VOICE_SAMPLE_RATE)
            s.inputFinished()
            while (recognizer.isReady(s)) {
                recognizer.decode(s)
            }
            recognizer.getResult(s).text.trim()
        } finally {
            runCatching { s.release() }
                .onFailure { Log.w(VOICE_ENGINE_TAG, "Failed to release online stream", it) }
            if (stream === s) stream = null
        }
    }

    override fun close() {
        if (released) return
        released = true
        stream?.let { s ->
            runCatching { s.release() }
                .onFailure { Log.w(VOICE_ENGINE_TAG, "Failed to release online stream", it) }
        }
        stream = null
        runCatching { recognizer.release() }
            .onFailure { Log.w(VOICE_ENGINE_TAG, "Failed to release online recognizer", it) }
    }
}

object VoiceEngineFactory {
    private val nativeLibraryLoaded = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Load the sherpa-onnx JNI library early so the first long-press does not pay for it. */
    fun preloadNativeLibrary() {
        if (!nativeLibraryLoaded.compareAndSet(false, true)) return
        try {
            System.loadLibrary("sherpa-onnx-jni")
        } catch (t: Throwable) {
            nativeLibraryLoaded.set(false)
            Log.w(VOICE_ENGINE_TAG, "Failed to preload sherpa-onnx JNI library", t)
        }
    }

    fun create(context: Context, spec: VoiceModelSpec): VoiceEngine {
        val dir = VoiceModelManager.modelDir(context, spec)
        val tokens = File(dir, "tokens.txt").absolutePath
        require(File(tokens).isFile) { "Missing tokens.txt" }
        val featConfig = FeatureConfig(sampleRate = VOICE_SAMPLE_RATE, featureDim = 80)
        val numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

        return when (spec.engine) {
            VoiceEngineKind.Paraformer -> {
                val model = File(dir, spec.modelFile ?: "model.int8.onnx").absolutePath
                require(File(model).isFile) { "Missing paraformer model" }
                val config = OfflineRecognizerConfig(
                    featConfig = featConfig,
                    modelConfig = OfflineModelConfig(
                        paraformer = OfflineParaformerModelConfig(model = model),
                        tokens = tokens,
                        numThreads = numThreads,
                        debug = false,
                        provider = "cpu",
                        modelType = "paraformer"
                    ),
                    decodingMethod = "greedy_search"
                )
                OfflineVoiceEngine(OfflineRecognizer(config = config))
            }

            VoiceEngineKind.OfflineTransducer -> {
                val encoder = File(dir, spec.encoderFile ?: error("Missing encoder file name")).absolutePath
                val decoder = File(dir, spec.decoderFile ?: error("Missing decoder file name")).absolutePath
                val joiner = File(dir, spec.joinerFile ?: error("Missing joiner file name")).absolutePath
                require(File(encoder).isFile && File(decoder).isFile && File(joiner).isFile) {
                    "Missing transducer model files"
                }
                val config = OfflineRecognizerConfig(
                    featConfig = featConfig,
                    modelConfig = OfflineModelConfig(
                        transducer = OfflineTransducerModelConfig(
                            encoder = encoder,
                            decoder = decoder,
                            joiner = joiner
                        ),
                        tokens = tokens,
                        numThreads = numThreads,
                        debug = false,
                        provider = "cpu",
                        modelType = "transducer"
                    ),
                    decodingMethod = "greedy_search"
                )
                OfflineVoiceEngine(OfflineRecognizer(config = config))
            }

            VoiceEngineKind.SenseVoice -> {
                val model = File(dir, spec.modelFile ?: "model.int8.onnx").absolutePath
                require(File(model).isFile) { "Missing SenseVoice model" }
                val config = OfflineRecognizerConfig(
                    featConfig = featConfig,
                    modelConfig = OfflineModelConfig(
                        senseVoice = OfflineSenseVoiceModelConfig(
                            model = model,
                            language = "auto",
                            useInverseTextNormalization = true
                        ),
                        tokens = tokens,
                        numThreads = numThreads,
                        debug = false,
                        provider = "cpu"
                    ),
                    decodingMethod = "greedy_search"
                )
                OfflineVoiceEngine(OfflineRecognizer(config = config))
            }

            VoiceEngineKind.StreamingZipformer -> {
                val encoder = File(dir, spec.encoderFile ?: error("Missing encoder file name")).absolutePath
                val decoder = File(dir, spec.decoderFile ?: error("Missing decoder file name")).absolutePath
                val joiner = File(dir, spec.joinerFile ?: error("Missing joiner file name")).absolutePath
                require(File(encoder).isFile && File(decoder).isFile && File(joiner).isFile) {
                    "Missing streaming model files"
                }
                val config = OnlineRecognizerConfig(
                    featConfig = featConfig,
                    modelConfig = OnlineModelConfig(
                        transducer = OnlineTransducerModelConfig(
                            encoder = encoder,
                            decoder = decoder,
                            joiner = joiner
                        ),
                        tokens = tokens,
                        numThreads = numThreads,
                        debug = false,
                        provider = "cpu",
                        modelType = spec.modelType ?: "zipformer"
                    ),
                    enableEndpoint = false,
                    decodingMethod = "greedy_search"
                )
                val recognizer = OnlineRecognizer(config = config)
                StreamingVoiceEngine(recognizer)
            }
        }
    }
}