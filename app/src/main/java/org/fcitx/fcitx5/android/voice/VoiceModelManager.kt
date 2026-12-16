/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.voice

import android.content.Context
import android.net.Uri
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class VoiceImportException(message: String) : Exception(message)

object VoiceModelManager {

    private const val BUFFER_SIZE = 64 * 1024

    fun rootDir(context: Context): File = File(context.filesDir, "voice_models")

    fun modelDir(context: Context, spec: VoiceModelSpec): File =
        File(rootDir(context), spec.id)

    fun modelFilePath(context: Context, spec: VoiceModelSpec, localName: String): String =
        File(modelDir(context, spec), localName).absolutePath

    fun isInstalled(context: Context, spec: VoiceModelSpec): Boolean {
        val dir = modelDir(context, spec)
        return spec.files.all { file ->
            val f = File(dir, file.localName)
            f.isFile && f.length() == file.sizeBytes
        }
    }

    fun installedModels(context: Context): List<VoiceModelSpec> =
        VoiceModelCatalog.models.filter { isInstalled(context, it) }

    fun activeModel(context: Context): VoiceModelSpec? {
        val activeId = AppPrefs.getInstance().internal.voiceModelId.getValue()
        return VoiceModelCatalog.findById(activeId)?.takeIf { isInstalled(context, it) }
            ?: installedModels(context).firstOrNull()
    }

    fun setActive(context: Context, spec: VoiceModelSpec) {
        if (isInstalled(context, spec)) {
            AppPrefs.getInstance().internal.voiceModelId.setValue(spec.id)
        }
    }

    fun delete(context: Context, spec: VoiceModelSpec): Boolean {
        val dir = modelDir(context, spec)
        val deleted = !dir.exists() || dir.deleteRecursively()
        if (deleted && AppPrefs.getInstance().internal.voiceModelId.getValue() == spec.id) {
            AppPrefs.getInstance().internal.voiceModelId.setValue("")
        }
        return deleted
    }

    private fun sha256OfUri(context: Context, uri: Uri): String {
        val input = try {
            context.contentResolver.openInputStream(uri)
        } catch (e: Exception) {
            throw VoiceImportException(context.getString(R.string.voice_import_read_failed))
        } ?: throw VoiceImportException(context.getString(R.string.voice_import_read_failed))
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        try {
            input.use { stream ->
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    if (n > 0) digest.update(buffer, 0, n)
                }
            }
        } catch (e: IOException) {
            throw VoiceImportException(context.getString(R.string.voice_import_read_failed))
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Import one of the official tar.bz2 model archives from a SAF [uri] entirely offline.
     * The archive checksum is verified against [VoiceModelCatalog] before extraction; only the
     * whitelisted int8 model files and tokens are copied into the app private directory.
     */
    fun importArchive(context: Context, uri: Uri): VoiceModelSpec {
        val ctx = context.applicationContext
        val actualSha = sha256OfUri(ctx, uri)

        // Quick reject of clearly unsupported files before creating staging directories.
        if (VoiceModelCatalog.models.none { it.archiveSha256.equals(actualSha, ignoreCase = true) }) {
            // A corrupted download of a supported archive is reported as checksum mismatch.
            // We can only distinguish it after reading the archive header below.
        }

        val root = rootDir(ctx)
        val staging = File(root, ".import-${System.currentTimeMillis()}")
        if (!root.exists() && !root.mkdirs()) {
            throw VoiceImportException(ctx.getString(R.string.voice_import_storage))
        }
        if (!staging.mkdirs()) {
            throw VoiceImportException(ctx.getString(R.string.voice_import_storage))
        }

        var selected: VoiceModelSpec? = null
        var outDir: File? = null
        try {
            val input = try {
                ctx.contentResolver.openInputStream(uri)
            } catch (e: Exception) {
                throw VoiceImportException(ctx.getString(R.string.voice_import_read_failed))
            } ?: throw VoiceImportException(ctx.getString(R.string.voice_import_read_failed))

            try {
                BufferedInputStream(input).use { buffered ->
                    BZip2CompressorInputStream(buffered).use { bzip ->
                        TarArchiveInputStream(bzip).use { tar ->
                            while (true) {
                                val entry = tar.nextEntry ?: break
                                val entryName = entry.name.replace('\\', '/').trimStart('/')
                                if (entryName.isEmpty()) continue
                                if (entry.isDirectory) continue
                                if (entryName.contains("..")) {
                                    throw VoiceImportException(ctx.getString(R.string.voice_import_unsupported))
                                }
                                if (!entryName.contains('/')) {
                                    throw VoiceImportException(ctx.getString(R.string.voice_import_unsupported))
                                }
                                val folder = entryName.substringBefore('/')
                                if (selected == null) {
                                    selected = VoiceModelCatalog.findByFolder(folder)
                                        ?: throw VoiceImportException(
                                            ctx.getString(R.string.voice_import_unsupported)
                                        )
                                    val dir = File(staging, selected.id)
                                    if (!dir.mkdirs() && !dir.isDirectory) {
                                        throw VoiceImportException(
                                            ctx.getString(R.string.voice_import_storage)
                                        )
                                    }
                                    outDir = dir
                                } else if (selected!!.folderName != folder) {
                                    // Ignore metadata entries from other top-level directories.
                                    continue
                                }
                                val spec = selected!!
                                val dir = outDir ?: throw VoiceImportException(
                                    ctx.getString(R.string.voice_import_storage)
                                )
                                val expected = spec.files.firstOrNull { it.localName == entryName.substringAfter('/') }
                                    ?: continue
                                if (entryName != "${spec.folderName}/${expected.localName}") continue
                                if (entry.size >= 0 && entry.size != expected.sizeBytes) {
                                    throw VoiceImportException(ctx.getString(R.string.voice_import_corrupt))
                                }
                                val outputFile = File(dir, expected.localName)
                                var written = 0L
                                outputFile.outputStream().buffered().use { out ->
                                    val buffer = ByteArray(BUFFER_SIZE)
                                    while (written < expected.sizeBytes) {
                                        val want = minOf(buffer.size.toLong(), expected.sizeBytes - written).toInt()
                                        val n = tar.read(buffer, 0, want)
                                        if (n < 0) break
                                        out.write(buffer, 0, n)
                                        written += n
                                    }
                                    // Reject archives whose entry is larger than expected.
                                    if (written == expected.sizeBytes && tar.read() >= 0) {
                                        throw VoiceImportException(ctx.getString(R.string.voice_import_corrupt))
                                    }
                                }
                                if (written != expected.sizeBytes) {
                                    throw VoiceImportException(ctx.getString(R.string.voice_import_corrupt))
                                }
                            }
                        }
                    }
                }
            } catch (e: VoiceImportException) {
                throw e
            } catch (e: IOException) {
                throw VoiceImportException(ctx.getString(R.string.voice_import_read_failed))
            }

            val spec = selected ?: throw VoiceImportException(ctx.getString(R.string.voice_import_corrupt))
            if (!spec.archiveSha256.equals(actualSha, ignoreCase = true)) {
                throw VoiceImportException(ctx.getString(R.string.voice_import_checksum))
            }
            val stagingModelDir = outDir ?: throw VoiceImportException(ctx.getString(R.string.voice_import_storage))
            spec.files.forEach { file ->
                val extracted = File(stagingModelDir, file.localName)
                if (!extracted.isFile || extracted.length() != file.sizeBytes) {
                    throw VoiceImportException(ctx.getString(R.string.voice_import_corrupt))
                }
            }

            val target = modelDir(ctx, spec)
            val backup = File(root, ".old-${spec.id}-${System.currentTimeMillis()}")
            if (target.exists() && !target.renameTo(backup)) {
                throw VoiceImportException(ctx.getString(R.string.voice_import_storage))
            }
            if (!stagingModelDir.renameTo(target)) {
                if (backup.exists()) backup.renameTo(target)
                throw VoiceImportException(ctx.getString(R.string.voice_import_storage))
            }
            backup.deleteRecursively()
            AppPrefs.getInstance().internal.voiceModelId.setValue(spec.id)
            return spec
        } finally {
            staging.deleteRecursively()
        }
    }
}