package com.chiranth7.vaultx

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.edit
import com.chiranth7.vaultx.core.AndroidSafStorageAdapter
import com.chiranth7.vaultx.core.AuthEngine
import com.chiranth7.vaultx.core.AutoBackupManager
import com.chiranth7.vaultx.core.AutoBackupResult
import com.chiranth7.vaultx.core.RepositoryStagedBackupStore
import com.chiranth7.vaultx.core.SecureKeyValueStore
import com.chiranth7.vaultx.core.VaultPreferences
import com.chiranth7.vaultx.core.VaultRepository
import com.chiranth7.vaultx.ui.VaultAppController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.util.UUID

class VaultXApplication : Application() {

    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val secureStore: SecureKeyValueStore by lazy { SecureKeyValueStore(this) }
    val auth: AuthEngine by lazy {
        AuthEngine(
            store = secureStore,
            monotonicClockMs = { SystemClock.elapsedRealtime() },
            bootCountProvider = {
                runCatching {
                    Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
                        .takeIf { it > 0 }
                }.getOrNull()
            }
        )
    }
    val repo: VaultRepository by lazy { VaultRepository(filesDir) }
    val prefs: VaultPreferences by lazy { VaultPreferences(secureStore) }
    val autoBackup: AutoBackupManager by lazy {
        AutoBackupManager(
            store = secureStore,
            storageAdapter = AndroidSafStorageAdapter(this),
            stagedStore = RepositoryStagedBackupStore(repo)
        )
    }

    val clipboardHelper: ClipboardAutoClearManager by lazy {
        ClipboardAutoClearManager(this, applicationScope)
    }

    private val uiFlagsPrefs by lazy {
        getSharedPreferences("vaultx_ui_flags", Context.MODE_PRIVATE)
    }

    @Volatile
    private var activeControllerRef: WeakReference<VaultAppController>? = null

    private var startedActivityCount = 0
    private var publishJob: Job? = null

    val isAppForeground: Boolean
        get() = startedActivityCount > 0

    private val activityCallbacks = object : ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

        override fun onActivityStarted(activity: Activity) {
            val prev = startedActivityCount
            startedActivityCount++
            if (prev == 0) {
                activeControllerRef?.get()?.onAppForeground()
            }
        }

        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivityStopped(activity: Activity) {
            startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
            if (startedActivityCount == 0 && !activity.isChangingConfigurations) {
                activeControllerRef?.get()?.onAppBackground()
            }
        }

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                activeControllerRef?.get()?.onScreenOff()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(activityCallbacks)
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenOffReceiver, filter)
        }
    }

    fun attachController(controller: VaultAppController) {
        activeControllerRef = WeakReference(controller)
    }

    fun detachController(controller: VaultAppController) {
        if (activeControllerRef?.get() === controller) {
            activeControllerRef = null
        }
    }

    fun onActiveUserInteraction() {
        activeControllerRef?.get()?.noteUserActivity()
    }

    fun hasPendingInterruptedExport(): Boolean =
        uiFlagsPrefs.getBoolean(KEY_INTERRUPTED_EXPORT, false)

    fun setPendingInterruptedExport(pending: Boolean) {
        uiFlagsPrefs.edit { putBoolean(KEY_INTERRUPTED_EXPORT, pending) }
    }

    fun scheduleStagedBackupPublish(delayMs: Long = 1_500L) {
        publishJob?.cancel()
        publishJob = applicationScope.launch {
            if (delayMs > 0L) delay(delayMs)
            val result = autoBackup.publishStagedBackup()
            activeControllerRef?.get()?.onStagedBackupPublishResult(result)
        }
    }

    fun cancelScheduledBackupPublish() {
        publishJob?.cancel()
        publishJob = null
    }
}

internal enum class ClipboardMarkerProbeResult {
    DENIED,
    MISMATCH,
    MATCHED
}

internal interface ClipboardBackend {
    fun writeMarkedClip(text: String, marker: String)
    fun probeClipMarker(expectedMarker: String): ClipboardMarkerProbeResult
    fun clearSystemClipboard(): Boolean
}

private class AndroidClipboardBackend(context: Context) : ClipboardBackend {
    private val appContext = context.applicationContext

    private fun manager(): ClipboardManager =
        appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    override fun writeMarkedClip(text: String, marker: String) {
        val clip = ClipData.newPlainText("VaultX", text)
        val extras = PersistableBundle().apply {
            putString(ClipboardAutoClearManager.KEY_CLIP_MARKER, marker)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clip.description.extras = extras
        manager().setPrimaryClip(clip)
    }

    override fun probeClipMarker(expectedMarker: String): ClipboardMarkerProbeResult {
        val desc = runCatching { manager().primaryClipDescription }.getOrNull()
            ?: return ClipboardMarkerProbeResult.DENIED
        val currentMarker = desc.extras?.getString(ClipboardAutoClearManager.KEY_CLIP_MARKER)
        return if (currentMarker == expectedMarker) {
            ClipboardMarkerProbeResult.MATCHED
        } else {
            ClipboardMarkerProbeResult.MISMATCH
        }
    }

    override fun clearSystemClipboard(): Boolean = runCatching {
        val cm = manager()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            cm.clearPrimaryClip()
        } else {
            cm.setPrimaryClip(ClipData.newPlainText("", ""))
        }
        true
    }.getOrDefault(false)
}

class ClipboardAutoClearManager internal constructor(
    private val scope: CoroutineScope,
    private val elapsedClockMs: () -> Long,
    private val backend: ClipboardBackend
) {
    constructor(
        context: Context,
        scope: CoroutineScope,
        elapsedClockMs: () -> Long = { SystemClock.elapsedRealtime() }
    ) : this(scope, elapsedClockMs, AndroidClipboardBackend(context))

    private val lock = Any()
    private var clearJob: Job? = null
    private var activeMarker: String? = null
    private var clearDeadlineElapsedMs: Long = 0L

    fun copySensitive(text: String, clearAfterSeconds: Int) {
        val marker = UUID.randomUUID().toString()
        backend.writeMarkedClip(text, marker)

        synchronized(lock) {
            clearJob?.cancel()
            clearJob = null
            if (clearAfterSeconds <= 0) {
                activeMarker = null
                clearDeadlineElapsedMs = 0L
                return
            }
            val deadline = elapsedClockMs() + clearAfterSeconds * 1000L
            activeMarker = marker
            clearDeadlineElapsedMs = deadline
            clearJob = scope.launch {
                delay(clearAfterSeconds * 1000L)
                tryClearIfExpiredAndMarkerMatches()
            }
        }
    }

    fun onWindowFocusGained() {
        tryClearIfExpiredAndMarkerMatches()
    }

    fun tryClearIfExpiredAndMarkerMatches() {
        val expectedMarker: String
        val deadline: Long
        synchronized(lock) {
            expectedMarker = activeMarker ?: return
            deadline = clearDeadlineElapsedMs
        }
        if (elapsedClockMs() < deadline) return

        when (backend.probeClipMarker(expectedMarker)) {
            ClipboardMarkerProbeResult.DENIED -> {
                // Keep marker pending so onWindowFocusGained retries once focus returns.
                return
            }
            ClipboardMarkerProbeResult.MISMATCH -> {
                synchronized(lock) {
                    if (activeMarker == expectedMarker) {
                        activeMarker = null
                        clearDeadlineElapsedMs = 0L
                    }
                }
                return
            }
            ClipboardMarkerProbeResult.MATCHED -> {
                val cleared = backend.clearSystemClipboard()
                if (cleared) {
                    synchronized(lock) {
                        if (activeMarker == expectedMarker) {
                            activeMarker = null
                            clearDeadlineElapsedMs = 0L
                        }
                    }
                }
            }
        }
    }

    fun clearPendingMarker() {
        synchronized(lock) {
            clearJob?.cancel()
            clearJob = null
            activeMarker = null
            clearDeadlineElapsedMs = 0L
        }
    }

    companion object {
        const val KEY_CLIP_MARKER = "vaultx_clip_marker"
    }
}

private const val KEY_INTERRUPTED_EXPORT = "pending_interrupted_export"
