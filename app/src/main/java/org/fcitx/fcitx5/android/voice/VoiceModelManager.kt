/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.voice

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import java.io.BufferedInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.DigestInputStream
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
            VoiceModelPreloader.onVoiceSettingsChanged(context.applicationContext)
        }
    }

    fun delete(context: Context, spec: VoiceModelSpec): Boolean {
        val dir = modelDir(context, spec)
        val deleted = !dir.exists() || dir.deleteRecursively()
        if (deleted && AppPrefs.getInstance().internal.voiceModelId.getValue() == spec.id) {
            AppPrefs.getInstance().internal.voiceModelId.setValue("")
        }
        if (deleted) {
            VoiceModelPreloader.onVoiceSettingsChanged(context.applicationContext)
        }
        return deleted
    }

    private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
        var bytesRead = 0L
            private set

        override fun read(): Int {
            val b = super.read()
            if (b >= 0) bytesRead++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) bytesRead += n
            return n
        }
    }

    private fun queryArchiveSize(context: Context, uri: Uri): Long? {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (index < 0 || cursor.isNull(index)) null
                else cursor.getLong(index).takeIf { it > 0 }
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Import one of the official tar.bz2 model archives from a SAF [uri] entirely offline.
     * The archive is read once while its SHA-256 is calculated and only the whitelisted files
     * are extracted; the checksum is verified before the extracted files are installed.
     *
     * [onProgress] is called on the calling thread with values from 0 to 100 as import advances.
     */
    fun importArchive(
        context: Context,
        uri: Uri,
        onProgress: ((Int) -> Unit)? = null
    ): VoiceModelSpec {
        val ctx = context.applicationContext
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
        var lastPercent = -1
        fun report(percent: Int) {
            val clamped = percent.coerceIn(0, 100)
            if (clamped != lastPercent) {
                lastPercent = clamped
                onProgress?.invoke(clamped)
            }
        }

        report(0)
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = queryArchiveSize(ctx, uri) ?: 0L

        try {
            val rawInput = try {
                ctx.contentResolver.openInputStream(uri)
            } catch (e: Exception) {
                throw VoiceImportException(ctx.getString(R.string.voice_import_read_failed))
            } ?: throw VoiceImportException(ctx.getString(R.string.voice_import_read_failed))

            val counting = CountingInputStream(rawInput)
            val digestInput = DigestInputStream(counting, digest)
            try {
                BufferedInputStream(digestInput, BUFFER_SIZE).use { buffered ->
                    val tar = TarArchiveInputStream(BZip2CompressorInputStream(buffered))
                    var completed = false
                    try {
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
                                val dir = File(staging, selected!!.id)
                                if (!dir.mkdirs() && !dir.isDirectory) {
                                    throw VoiceImportException(
                                        ctx.getString(R.string.voice_import_storage)
                                    )
                                }
                                outDir = dir
                                if (totalBytes <= 0L) {
                                    totalBytes = selected!!.archiveSizeBytes
                                }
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
                                    if (totalBytes > 0L) {
                                        val fraction = counting.bytesRead.coerceAtMost(totalBytes) * 94L / totalBytes
                                        report(fraction.toInt())
                                    }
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
                        completed = true
                    } finally {
                        if (completed) {
                            // Drain any bytes buffered past the bzip2 stream so SHA-256 covers the whole archive.
                            val drain = ByteArray(BUFFER_SIZE)
                            while (buffered.read(drain) >= 0) {
                                // discard; digestInput updates the digest while reading
                            }
                        }
                        runCatching { tar.close() }
                    }
                }
            } catch (e: VoiceImportException) {
                throw e
            } catch (e: IOException) {
                throw VoiceImportException(ctx.getString(R.string.voice_import_read_failed))
            }

            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            val spec = selected ?: throw VoiceImportException(ctx.getString(R.string.voice_import_corrupt))
            if (!spec.archiveSha256.equals(actualSha, ignoreCase = true)) {
                throw VoiceImportException(ctx.getString(R.string.voice_import_checksum))
            }
            report(96)
            val stagingModelDir = outDir ?: throw VoiceImportException(ctx.getString(R.string.voice_import_storage))
            spec.files.forEach { file ->
                val extracted = File(stagingModelDir, file.localName)
                if (!extracted.isFile || extracted.length() != file.sizeBytes) {
                    throw VoiceImportException(ctx.getString(R.string.voice_import_corrupt))
                }
            }
            report(98)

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
            VoiceModelPreloader.onVoiceSettingsChanged(ctx)
            report(100)
            return spec
        } finally {
            staging.deleteRecursively()
        }
    }
}
