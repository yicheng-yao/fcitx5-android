/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.voice

import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class VoiceEngineLease internal constructor(
    val engine: VoiceEngine,
    internal val pooled: Boolean
)

/**
 * Speeds up voice preparation without keeping a recognizer resident on every keyboard open:
 * - Asks the kernel to read the active model files into the reclaimable page cache as soon as
 *   the keyboard is shown. No model bytes are kept in the app heap.
 * - Optionally preloads one recognizer immediately while the keyboard is visible (release on
 *   keyboard hide, model/settings change, low memory, or 60 seconds idle).
 * - Without the preload option, an engine created by a voice session is still reused briefly
 *   during the current keyboard session, so only the first session pays the initialization cost.
 */
object VoiceModelPreloader {
    private const val TAG = "VoiceModelPreloader"
    private const val UNUSED_IDLE_RELEASE_MS = 15_000L
    private const val RECENTLY_USED_IDLE_RELEASE_MS = 180_000L
    private const val OFF_IDLE_RELEASE_MS = 60_000L
    private const val KEYBOARD_PRELOAD_DELAY_MS = 400L
    private const val PAGE_BUFFER_SIZE = 64 * 1024
    private const val PRELOAD_THREAD_PRIORITY = Thread.NORM_PRIORITY - 1
    private const val URGENT_THREAD_PRIORITY = Thread.NORM_PRIORITY + 1

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val urgentLoad = AtomicBoolean(false)
    private val loadingListeners = CopyOnWriteArraySet<(Boolean) -> Unit>()
    private var modelLoading = false
    @Volatile
    private var workerThread: Thread? = null
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            workerThread = Thread.currentThread()
            try {
                runnable.run()
            } finally {
                workerThread = null
            }
        }, "voice-model-preload").apply {
            isDaemon = true
            priority = if (urgentLoad.get()) URGENT_THREAD_PRIORITY
            else PRELOAD_THREAD_PRIORITY
        }
    }

    private class CachedEngine(
        val specId: String,
        val engine: VoiceEngine,
        var inUse: Boolean,
        var used: Boolean = false,
        var discardAfterUse: Boolean = false
    )

    private var appContext: Context? = null
    private var keyboardVisible = false
    private var generation = 0L
    private var cached: CachedEngine? = null
    private var preloadPending = false
    private var preloadScheduled = false
    private var preloadSuppressed = false
    private var pageWarmThread: Thread? = null

    private val enginePreloadRunnable = Runnable { startEnginePreload() }
    private val idleReleaseRunnable = Runnable { releaseIdleEngine() }

    fun preloadNativeLibrary() {
        VoiceEngineFactory.preloadNativeLibrary()
    }

    fun addOnLoadingChangedListener(listener: (Boolean) -> Unit) {
        loadingListeners.add(listener)
        val current = synchronized(lock) { modelLoading }
        mainHandler.post {
            if (loadingListeners.contains(listener)) listener(current)
        }
    }

    fun removeOnLoadingChangedListener(listener: (Boolean) -> Unit) {
        loadingListeners.remove(listener)
    }

    fun onServiceStarted(context: Context) {
        val ctx = context.applicationContext
        synchronized(lock) {
            appContext = ctx
            preloadSuppressed = false
        }
        if (isResidentMode() && isVoiceEnabled()) {
            scheduleEnginePreload()
        }
    }

    fun onServiceDestroyed() {
        synchronized(lock) { keyboardVisible = false }
        cancelPendingEnginePreload()
        stopPageCacheWarmup()
        clearEngineCache()
    }

    fun onKeyboardShown(context: Context) {
        val newlyVisible = synchronized(lock) {
            appContext = context.applicationContext
            preloadSuppressed = false
            val wasVisible = keyboardVisible
            keyboardVisible = true
            !wasVisible
        }
        VoiceEngineFactory.preloadNativeLibrary()
        if (newlyVisible) {
            if (isPreloadEnabled()) {
                stopPageCacheWarmup()
            } else {
                startPageCacheWarmup()
            }
        }
        // Let the keyboard finish its first layout and show animation before doing the
        // CPU/memory-heavy recognizer initialization. An early voice long-press cancels
        // this delayed task and loads immediately with urgent priority in acquire().
        if (newlyVisible) {
            scheduleEnginePreload(KEYBOARD_PRELOAD_DELAY_MS)
        } else {
            val alreadyScheduled = synchronized(lock) { preloadScheduled }
            if (!alreadyScheduled) scheduleEnginePreload()
        }
    }

    fun onKeyboardHidden() {
        synchronized(lock) { keyboardVisible = false }
        when (loadMode()) {
            VoiceModelLoadMode.Resident -> {
                // Keep both the cached engine and any pending preload alive in background.
            }
            VoiceModelLoadMode.Smart -> {
                cancelPendingEnginePreload()
                stopPageCacheWarmup()
                // A model that was never used should not linger after the keyboard closes.
                // A recently used model stays cached until its 3-minute idle timer expires.
                releaseUnusedCachedEngine()
            }
            VoiceModelLoadMode.Off -> {
                cancelPendingEnginePreload()
                stopPageCacheWarmup()
                clearEngineCache()
            }
        }
    }

    fun onTrimMemory(level: Int) {
        // UI_HIDDEN is delivered when the UI goes away (e.g. keyboard closes), not because
        // the device is short on memory. Smart/Resident modes keep their cached engine on
        // this signal; real memory pressure still clears it.
        if (level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN &&
            loadMode() != VoiceModelLoadMode.Off
        ) {
            return
        }
        synchronized(lock) { preloadSuppressed = true }
        cancelPendingEnginePreload()
        stopPageCacheWarmup()
        clearEngineCache()
    }

    fun onVoiceSettingsChanged(context: Context) {
        val visible = synchronized(lock) {
            appContext = context.applicationContext
            preloadSuppressed = false
            keyboardVisible
        }
        cancelPendingEnginePreload()
        stopPageCacheWarmup()
        clearEngineCache()
        if (!isVoiceEnabled()) return
        when (loadMode()) {
            VoiceModelLoadMode.Resident -> scheduleEnginePreload()
            VoiceModelLoadMode.Smart -> if (visible) {
                scheduleEnginePreload(KEYBOARD_PRELOAD_DELAY_MS)
            }
            VoiceModelLoadMode.Off -> if (visible) {
                startPageCacheWarmup()
            }
        }
    }

    fun acquire(context: Context, spec: VoiceModelSpec): VoiceEngineLease {
        val ctx = context.applicationContext
        synchronized(lock) { appContext = ctx }
        cancelPendingEnginePreload()
        urgentLoad.set(true)
        boostWorkerThreadForUrgentLoad()
        val future = executor.submit<VoiceEngineLease> {
            try {
                acquireOrCreate(ctx, spec)
            } finally {
                urgentLoad.set(false)
                restoreWorkerThreadPriority()
            }
        }
        return try {
            future.get()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IllegalStateException(
                context.getString(
                    R.string.voice_input_start_failed,
                    e.message ?: "interrupted"
                )
            )
        } catch (e: ExecutionException) {
            val cause = e.cause
            if (cause is Exception) throw cause
            throw IllegalStateException(cause?.message ?: e.message, cause)
        }
    }

    fun release(lease: VoiceEngineLease) {
        if (!lease.pooled) {
            closeQuietly(lease.engine)
            return
        }
        var closeNow = false
        synchronized(lock) {
            val c = cached
            if (c == null || c.engine !== lease.engine) {
                closeNow = true
            } else {
                c.inUse = false
                c.used = true
                val mode = loadMode()
                if (c.discardAfterUse || !isVoiceEnabled() ||
                    (mode == VoiceModelLoadMode.Off && !keyboardVisible)
                ) {
                    cached = null
                    closeNow = true
                } else if (mode == VoiceModelLoadMode.Resident) {
                    mainHandler.removeCallbacks(idleReleaseRunnable)
                } else {
                    val delay = if (mode == VoiceModelLoadMode.Off) {
                        OFF_IDLE_RELEASE_MS
                    } else {
                        RECENTLY_USED_IDLE_RELEASE_MS
                    }
                    scheduleIdleReleaseLocked(delay)
                }
            }
        }
        if (closeNow) closeQuietly(lease.engine)
    }

    fun discard(lease: VoiceEngineLease) {
        synchronized(lock) {
            val c = cached
            if (c != null && c.engine === lease.engine) cached = null
        }
        closeQuietly(lease.engine)
    }

    private fun acquireOrCreate(ctx: Context, spec: VoiceModelSpec): VoiceEngineLease {
        var staleEngine: VoiceEngine? = null
        var conflict = false
        synchronized(lock) {
            val c = cached
            if (c != null && c.specId == spec.id && !c.inUse && !c.discardAfterUse) {
                c.inUse = true
                mainHandler.removeCallbacks(idleReleaseRunnable)
                return VoiceEngineLease(c.engine, pooled = true)
            }
            if (c != null) {
                if (c.inUse) {
                    conflict = true
                } else {
                    cached = null
                    staleEngine = c.engine
                }
            }
        }
        staleEngine?.let(::closeQuietly)
        val startGeneration = synchronized(lock) { generation }
        val engine = try {
            setModelLoading(true)
            VoiceEngineFactory.create(ctx, spec)
        } finally {
            setModelLoading(false)
        }
        if (conflict) return VoiceEngineLease(engine, pooled = false)
        var stored = false
        synchronized(lock) {
            if (startGeneration == generation && keyboardVisible &&
                isVoiceEnabled() && cached == null
            ) {
                cached = CachedEngine(spec.id, engine, inUse = true)
                stored = true
            }
        }
        if (stored) mainHandler.removeCallbacks(idleReleaseRunnable)
        return VoiceEngineLease(engine, pooled = stored)
    }

    private fun cancelPendingEnginePreload() {
        mainHandler.removeCallbacks(enginePreloadRunnable)
        synchronized(lock) { preloadScheduled = false }
    }

    private fun scheduleEnginePreload(delayMs: Long = 0L) {
        if (!isPreloadEnabled()) return
        mainHandler.removeCallbacks(enginePreloadRunnable)
        synchronized(lock) { preloadScheduled = true }
        if (delayMs > 0L) {
            mainHandler.postDelayed(enginePreloadRunnable, delayMs)
        } else {
            mainHandler.post(enginePreloadRunnable)
        }
    }

    private fun releaseUnusedCachedEngine() {
        var engine: VoiceEngine? = null
        synchronized(lock) {
            val c = cached
            if (c != null && !c.inUse && !c.used) {
                cached = null
                engine = c.engine
                mainHandler.removeCallbacks(idleReleaseRunnable)
            }
        }
        engine?.let(::closeQuietly)
    }

    private fun startPageCacheWarmup() {
        val ctx = synchronized(lock) { appContext } ?: return
        val visible = synchronized(lock) { keyboardVisible }
        if (!isVoiceEnabled() || !visible) return
        val spec = VoiceModelManager.activeModel(ctx) ?: return
        val dir = VoiceModelManager.modelDir(ctx, spec)
        val files = spec.files.map { File(dir, it.localName) }.filter { it.isFile }
        if (files.isEmpty()) return
        stopPageCacheWarmup()
        val thread = Thread({
            val buffer = ByteArray(PAGE_BUFFER_SIZE)
            for (file in files) {
                if (Thread.currentThread().isInterrupted) return@Thread
                var advised = false
                try {
                    advised = VoicePageCache.fadviseWillNeed(file.absolutePath)
                } catch (_: Throwable) {
                    // Fall back to regular buffered reads below.
                }
                if (!advised) {
                    try {
                        FileInputStream(file).use { input ->
                            while (!Thread.currentThread().isInterrupted) {
                                if (input.read(buffer) <= 0) break
                            }
                        }
                    } catch (_: Exception) {
                        // Best-effort page-cache warmup only.
                    }
                }
            }
        }, "voice-page-prewarm").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
        synchronized(lock) { pageWarmThread = thread }
        thread.start()
    }

    private fun stopPageCacheWarmup() {
        var thread: Thread? = null
        synchronized(lock) {
            thread = pageWarmThread
            pageWarmThread = null
        }
        thread?.interrupt()
    }

    private fun startEnginePreload() {
        synchronized(lock) { preloadScheduled = false }
        var ctx: Context? = null
        var spec: VoiceModelSpec? = null
        var startGeneration = 0L
        synchronized(lock) {
            val app = appContext ?: return
            if (!canPreloadNowLocked()) return
            if (preloadPending) return
            val model = VoiceModelManager.activeModel(app) ?: return
            val c = cached
            if (c != null && c.specId == model.id) return
            if (c != null && c.inUse) return
            preloadPending = true
            ctx = app
            spec = model
            startGeneration = generation
        }
        val context = ctx ?: return
        val model = spec ?: return
        val expectedGeneration = startGeneration
        executor.execute {
            var abort = false
            var retry = false
            synchronized(lock) {
                val canPreload = canPreloadNowLocked()
                if (expectedGeneration != generation || !canPreload) {
                    preloadPending = false
                    abort = true
                    retry = expectedGeneration != generation && canPreload
                }
            }
            if (abort) {
                if (retry) mainHandler.post { scheduleEnginePreload() }
                return@execute
            }
            var engine: VoiceEngine? = null
            try {
                setModelLoading(true)
                engine = VoiceEngineFactory.create(context, model)
            } catch (t: Throwable) {
                Log.w(TAG, "Voice model preload failed", t)
            } finally {
                setModelLoading(false)
            }
            var oldEngine: VoiceEngine? = null
            var stored = false
            var needRetry = false
            synchronized(lock) {
                preloadPending = false
                val created = engine
                if (created != null) {
                    val c = cached
                    val canPreload = canPreloadNowLocked()
                    if (c != null && c.inUse) {
                        // An active session appeared while loading; discard this extra instance.
                    } else if (expectedGeneration == generation && canPreload) {
                        if (c == null || c.specId != model.id) {
                            oldEngine = c?.engine
                            cached = CachedEngine(model.id, created, inUse = false)
                            stored = true
                        }
                    } else if (canPreload) {
                        needRetry = true
                    }
                }
            }
            if (!stored) engine?.let(::closeQuietly)
            oldEngine?.let(::closeQuietly)
            if (stored) mainHandler.post { scheduleIdleRelease() }
            if (needRetry) mainHandler.post { scheduleEnginePreload() }
        }
    }

    private fun canPreloadNowLocked(): Boolean =
        !preloadSuppressed && isPreloadEnabled() && isVoiceEnabled() &&
            (keyboardVisible || isResidentMode())

    private fun scheduleIdleRelease() {
        synchronized(lock) {
            val c = cached ?: return
            if (c.inUse) return
            val mode = loadMode()
            val delay = when (mode) {
                VoiceModelLoadMode.Resident -> return
                VoiceModelLoadMode.Off -> OFF_IDLE_RELEASE_MS
                VoiceModelLoadMode.Smart -> if (c.used) {
                    RECENTLY_USED_IDLE_RELEASE_MS
                } else {
                    UNUSED_IDLE_RELEASE_MS
                }
            }
            scheduleIdleReleaseLocked(delay)
        }
    }

    private fun scheduleIdleReleaseLocked(delayMs: Long) {
        mainHandler.removeCallbacks(idleReleaseRunnable)
        mainHandler.postDelayed(idleReleaseRunnable, delayMs)
    }

    private fun releaseIdleEngine() {
        var engine: VoiceEngine? = null
        synchronized(lock) {
            val c = cached
            if (c != null && !c.inUse) {
                cached = null
                engine = c.engine
            }
        }
        engine?.let(::closeQuietly)
    }

    private fun clearEngineCache() {
        mainHandler.removeCallbacks(idleReleaseRunnable)
        var engine: VoiceEngine? = null
        synchronized(lock) {
            generation++
            val c = cached
            if (c != null) {
                if (c.inUse) {
                    c.discardAfterUse = true
                } else {
                    cached = null
                    engine = c.engine
                }
            }
        }
        engine?.let(::closeQuietly)
    }

    private fun setModelLoading(loading: Boolean) {
        val changed = synchronized(lock) {
            if (modelLoading == loading) {
                false
            } else {
                modelLoading = loading
                true
            }
        }
        if (changed) {
            mainHandler.post { loadingListeners.forEach { it(loading) } }
        }
    }

    private fun boostWorkerThreadForUrgentLoad() {
        workerThread?.let { thread ->
            runCatching {
                if (thread.priority < URGENT_THREAD_PRIORITY) {
                    thread.priority = URGENT_THREAD_PRIORITY
                }
            }
        }
    }

    private fun restoreWorkerThreadPriority() {
        workerThread?.let { thread ->
            runCatching { thread.priority = PRELOAD_THREAD_PRIORITY }
        }
    }

    private fun closeQuietly(engine: VoiceEngine) {
        runCatching { engine.close() }
            .onFailure { Log.w(TAG, "Failed to close voice engine", it) }
    }

    private fun loadMode(): VoiceModelLoadMode =
        AppPrefs.getInstance().internal.voiceModelLoadMode.getValue()

    private fun isPreloadEnabled(): Boolean = loadMode() != VoiceModelLoadMode.Off

    private fun isResidentMode(): Boolean = loadMode() == VoiceModelLoadMode.Resident

    private fun isVoiceEnabled(): Boolean =
        AppPrefs.getInstance().internal.voiceInputEnabled.getValue()
}