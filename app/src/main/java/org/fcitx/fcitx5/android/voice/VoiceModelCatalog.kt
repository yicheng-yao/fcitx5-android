/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.voice

import androidx.annotation.StringRes
import org.fcitx.fcitx5.android.R

enum class VoiceEngineKind {
    Paraformer,
    OfflineTransducer,
    StreamingZipformer,
    SenseVoice
}

data class VoiceModelFile(
    val localName: String,
    val sizeBytes: Long
)

data class VoiceModelSpec(
    val id: String,
    val folderName: String,
    @StringRes val nameRes: Int,
    @StringRes val descriptionRes: Int,
    @StringRes val accuracyRes: Int,
    @StringRes val accuracyDetailRes: Int,
    val downloadUrl: String,
    val archiveFileName: String,
    val archiveSizeBytes: Long,
    val archiveSha256: String,
    val files: List<VoiceModelFile>,
    val engine: VoiceEngineKind,
    val modelFile: String? = null,
    val encoderFile: String? = null,
    val decoderFile: String? = null,
    val joinerFile: String? = null,
    val modelType: String? = null
) {
    val installedSizeBytes: Long
        get() = files.sumOf { it.sizeBytes }

    val isStreaming: Boolean
        get() = engine == VoiceEngineKind.StreamingZipformer
}

object VoiceModelCatalog {
    private const val RELEASE_BASE =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models"

    val models: List<VoiceModelSpec> = listOf(
        VoiceModelSpec(
            id = "sense-voice-zh-en-ja-ko-yue-int8-2025-09-09",
            folderName = "sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09",
            nameRes = R.string.voice_model_sense_voice_name,
            descriptionRes = R.string.voice_model_sense_voice_desc,
            accuracyRes = R.string.voice_model_sense_voice_accuracy,
            accuracyDetailRes = R.string.voice_model_sense_voice_accuracy_detail,
            downloadUrl = "$RELEASE_BASE/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09.tar.bz2",
            archiveFileName = "sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09.tar.bz2",
            archiveSizeBytes = 165_783_878L,
            archiveSha256 = "7305f7905bfcf77fa0b39388a313f3da35c68d971661a65475b56fb2162c8e63",
            files = listOf(
                VoiceModelFile("model.int8.onnx", 237_115_547L),
                VoiceModelFile("tokens.txt", 315_894L)
            ),
            engine = VoiceEngineKind.SenseVoice,
            modelFile = "model.int8.onnx"
        ),
        VoiceModelSpec(
            id = "x-asr-160ms-streaming-zipformer-zh-en-int8-2026-06-05",
            folderName = "sherpa-onnx-x-asr-160ms-streaming-zipformer-transducer-zh-en-int8-2026-06-05",
            nameRes = R.string.voice_model_x_asr_160ms_name,
            descriptionRes = R.string.voice_model_x_asr_160ms_desc,
            accuracyRes = R.string.voice_model_x_asr_160ms_accuracy,
            accuracyDetailRes = R.string.voice_model_x_asr_160ms_accuracy_detail,
            downloadUrl = "$RELEASE_BASE/sherpa-onnx-x-asr-160ms-streaming-zipformer-transducer-zh-en-int8-2026-06-05.tar.bz2",
            archiveFileName = "sherpa-onnx-x-asr-160ms-streaming-zipformer-transducer-zh-en-int8-2026-06-05.tar.bz2",
            archiveSizeBytes = 134_370_008L,
            archiveSha256 = "bdf2c0f2474d34bf479871b0f298c74a6f6bf15f24a492dc5401aa3041811915",
            files = listOf(
                VoiceModelFile("encoder.int8.onnx", 155_278_641L),
                VoiceModelFile("decoder.onnx", 11_309_084L),
                VoiceModelFile("joiner.int8.onnx", 2_581_422L),
                VoiceModelFile("tokens.txt", 59_240L)
            ),
            engine = VoiceEngineKind.StreamingZipformer,
            encoderFile = "encoder.int8.onnx",
            decoderFile = "decoder.onnx",
            joinerFile = "joiner.int8.onnx",
            modelType = "zipformer2"
        ),
        VoiceModelSpec(
            id = "paraformer-zh-small-2024-03-09",
            folderName = "sherpa-onnx-paraformer-zh-small-2024-03-09",
            nameRes = R.string.voice_model_paraformer_name,
            descriptionRes = R.string.voice_model_paraformer_desc,
            accuracyRes = R.string.voice_model_paraformer_accuracy,
            accuracyDetailRes = R.string.voice_model_paraformer_accuracy_detail,
            downloadUrl = "$RELEASE_BASE/sherpa-onnx-paraformer-zh-small-2024-03-09.tar.bz2",
            archiveFileName = "sherpa-onnx-paraformer-zh-small-2024-03-09.tar.bz2",
            archiveSizeBytes = 77_920_048L,
            archiveSha256 = "da92b3db5218c5be53aad53e57d1b6e63e7fc98a0e054fbdd6dbe18e9c6b1450",
            files = listOf(
                VoiceModelFile("model.int8.onnx", 81_828_675L),
                VoiceModelFile("tokens.txt", 75_352L),
                VoiceModelFile("am.mvn", 11_203L)
            ),
            engine = VoiceEngineKind.Paraformer,
            modelFile = "model.int8.onnx"
        ),
        VoiceModelSpec(
            id = "zipformer-zh-en-2023-11-22",
            folderName = "sherpa-onnx-zipformer-zh-en-2023-11-22",
            nameRes = R.string.voice_model_offline_zipformer_name,
            descriptionRes = R.string.voice_model_offline_zipformer_desc,
            accuracyRes = R.string.voice_model_offline_zipformer_accuracy,
            accuracyDetailRes = R.string.voice_model_offline_zipformer_accuracy_detail,
            downloadUrl = "$RELEASE_BASE/sherpa-onnx-zipformer-zh-en-2023-11-22.tar.bz2",
            archiveFileName = "sherpa-onnx-zipformer-zh-en-2023-11-22.tar.bz2",
            archiveSizeBytes = 312_398_028L,
            archiveSha256 = "0c3f2b9c884335a6931b8ccee6ede30e8dd3f89efc289ff64cd79d530a3bcf91",
            files = listOf(
                VoiceModelFile("encoder-epoch-34-avg-19.int8.onnx", 69_037_476L),
                VoiceModelFile("decoder-epoch-34-avg-19.onnx", 5_165_101L),
                VoiceModelFile("joiner-epoch-34-avg-19.int8.onnx", 1_033_479L),
                VoiceModelFile("tokens.txt", 25_645L)
            ),
            engine = VoiceEngineKind.OfflineTransducer,
            encoderFile = "encoder-epoch-34-avg-19.int8.onnx",
            decoderFile = "decoder-epoch-34-avg-19.onnx",
            joinerFile = "joiner-epoch-34-avg-19.int8.onnx"
        ),
        VoiceModelSpec(
            id = "streaming-zipformer-small-bilingual-zh-en-2023-02-16",
            folderName = "sherpa-onnx-streaming-zipformer-small-bilingual-zh-en-2023-02-16",
            nameRes = R.string.voice_model_streaming_zipformer_name,
            descriptionRes = R.string.voice_model_streaming_zipformer_desc,
            accuracyRes = R.string.voice_model_streaming_zipformer_accuracy,
            accuracyDetailRes = R.string.voice_model_streaming_zipformer_accuracy_detail,
            downloadUrl = "$RELEASE_BASE/sherpa-onnx-streaming-zipformer-small-bilingual-zh-en-2023-02-16.tar.bz2",
            archiveFileName = "sherpa-onnx-streaming-zipformer-small-bilingual-zh-en-2023-02-16.tar.bz2",
            archiveSizeBytes = 458_187_351L,
            archiveSha256 = "2b7c63322b32e5e0f2526043a1103366119ca58dd615cd7105a37c01db9553d7",
            files = listOf(
                VoiceModelFile("encoder-epoch-99-avg-1.int8.onnx", 42_980_793L),
                VoiceModelFile("decoder-epoch-99-avg-1.int8.onnx", 3_486_740L),
                VoiceModelFile("joiner-epoch-99-avg-1.int8.onnx", 3_228_485L),
                VoiceModelFile("tokens.txt", 56_317L)
            ),
            engine = VoiceEngineKind.StreamingZipformer,
            encoderFile = "encoder-epoch-99-avg-1.int8.onnx",
            decoderFile = "decoder-epoch-99-avg-1.int8.onnx",
            joinerFile = "joiner-epoch-99-avg-1.int8.onnx"
        )
    )

    fun findById(id: String): VoiceModelSpec? = models.firstOrNull { it.id == id }

    fun findByFolder(folderName: String): VoiceModelSpec? =
        models.firstOrNull { it.folderName == folderName }
}
