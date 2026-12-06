package com.chiranth7.vaultx.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.biometric.BiometricManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chiranth7.vaultx.MainActivity
import com.chiranth7.vaultx.VaultXApplication
import com.chiranth7.vaultx.core.VaultPreferences
import com.chiranth7.vaultx.core.VaultRepository
import com.chiranth7.vaultx.qrscanner.QrScannerActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher

private const val MAX_IMPORT_FILE_BYTES = VaultRepository.MAX_BACKUP_FILE_BYTES

sealed interface PendingLauncherRequest {
    val requestId: Long
    val sessionEpoch: Long

    data class QrScan(
        override val requestId: Long,
        override val sessionEpoch: Long,
        val targetTag: String
    ) : PendingLauncherRequest

    data class ImportDocument(
        override val requestId: Long,
        override val sessionEpoch: Long,
        val purposeTag: String
    ) : PendingLauncherRequest

    data class BackupDirectory(
        override val requestId: Long,
        override val sessionEpoch: Long,
        val purposeTag: String
    ) : PendingLauncherRequest

    data class ExportBackup(
        override val requestId: Long,
        override val sessionEpoch: Long,
        val content: String
    ) : PendingLauncherRequest
}

class VaultAppViewModel(application: Application) : AndroidViewModel(application) {

    private val app: VaultXApplication = application as VaultXApplication
    private var activityRef: WeakReference<MainActivity>? = null
    private var pendingRequest: PendingLauncherRequest? = null

    var isInitializing by mutableStateOf(true)
        private set

    var controller by mutableStateOf<VaultAppController?>(null)
        private set

    private val hostBridge = object : PlatformHostActions {
        override fun hasBiometricHardware(): Boolean =
            BiometricManager.from(app).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
                BiometricManager.BIOMETRIC_SUCCESS

        override fun authenticateWithBiometrics(
            title: String,
            subtitle: String,
            cipher: Cipher,
            onSuccess: (Cipher) -> Unit,
            onError: (message: String, cancelledOrBusy: Boolean) -> Unit
        ) {
            val activity = activityRef?.get()
            if (activity == null || activity.isFinishing || activity.isDestroyed) {
                onError("Unable to start biometric authentication", false)
                return
            }
            val ctrl = controller
            ctrl?.setBiometricPromptActive(true)
            activity.showBiometricPromptInternal(
                title = title,
                subtitle = subtitle,
                cipher = cipher,
                onSuccess = { unlockedCipher ->
                    ctrl?.setBiometricPromptActive(false)
                    onSuccess(unlockedCipher)
                },
                onError = { msg, cancelled ->
                    ctrl?.setBiometricPromptActive(false)
                    onError(msg, cancelled)
                }
            )
        }

        override fun launchQrScanner(
            requestId: Long,
            targetTag: String,
            sessionEpoch: Long,
            blockScreenshots: Boolean
        ) {
            val ctrl = controller ?: return
            val activity = activityRef?.get()
            if (activity == null || activity.isFinishing || activity.isDestroyed) {
                ctrl.postQrResult(
                    QrResultEvent.Error(requestId, targetTag, sessionEpoch, "Unable to open QR scanner.")
                )
                return
            }
            pendingRequest = PendingLauncherRequest.QrScan(requestId, sessionEpoch, targetTag)
            val intent = Intent(activity, QrScannerActivity::class.java).apply {
                putExtra(QrScannerActivity.EXTRA_FLAG_SECURE, blockScreenshots)
            }
            val ok = activity.launchQrIntentSafely(intent)
            if (!ok) {
                pendingRequest = null
                ctrl.postQrResult(
                    QrResultEvent.Error(requestId, targetTag, sessionEpoch, "Unable to start camera QR scanner.")
                )
            }
        }

        override fun launchOpenDocument(requestId: Long, purposeTag: String, sessionEpoch: Long) {
            val ctrl = controller ?: return
            val activity = activityRef?.get()
            if (activity == null || activity.isFinishing || activity.isDestroyed) {
                ctrl.postDocumentResult(
                    DocumentPickResultEvent.Error(requestId, purposeTag, sessionEpoch, "Unable to open document picker.")
                )
                return
            }
            pendingRequest = PendingLauncherRequest.ImportDocument(requestId, sessionEpoch, purposeTag)
            val ok = activity.launchOpenDocSafely(arrayOf("*/*"))
            if (!ok) {
                pendingRequest = null
                ctrl.postDocumentResult(
                    DocumentPickResultEvent.Error(
                        requestId,
                        purposeTag,
                        sessionEpoch,
                        "No document picker app is available on this device."
                    )
                )
            }
        }

        override fun launchOpenDocumentTree(requestId: Long, purposeTag: String, sessionEpoch: Long) {
            val ctrl = controller ?: return
            val activity = activityRef?.get()
            if (activity == null || activity.isFinishing || activity.isDestroyed) {
                ctrl.postDirectoryResult(DirectoryPickResultEvent.Cancelled(requestId, purposeTag, sessionEpoch))
                return
            }
            pendingRequest = PendingLauncherRequest.BackupDirectory(requestId, sessionEpoch, purposeTag)
            val ok = activity.launchOpenTreeSafely()
            if (!ok) {
                pendingRequest = null
                ctrl.postDirectoryResult(DirectoryPickResultEvent.Cancelled(requestId, purposeTag, sessionEpoch))
                ctrl.showAlert("Folder Picker Unavailable", "No folder picker app is available on this device.")
            }
        }

        override fun launchShareText(requestId: Long, sessionEpoch: Long, text: String): Boolean {
            val activity = activityRef?.get()
            if (activity == null || activity.isFinishing || activity.isDestroyed) return false
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            return runCatching {
                activity.startActivity(Intent.createChooser(intent, "Share Card Details"))
                true
            }.getOrDefault(false)
        }

        override fun launchCreateBackupDocument(
            requestId: Long,
            sessionEpoch: Long,
            fileName: String,
            content: String
        ) {
            val ctrl = controller ?: return
            val activity = activityRef?.get()
            if (activity == null || activity.isFinishing || activity.isDestroyed) {
                ctrl.postExportResult(ExportResultEvent.Error(requestId, sessionEpoch, "Unable to open save dialog."))
                return
            }
            pendingRequest = PendingLauncherRequest.ExportBackup(requestId, sessionEpoch, content)
            app.setPendingInterruptedExport(true)
            val ok = activity.launchCreateDocSafely(fileName)
            if (!ok) {
                pendingRequest = null
                app.setPendingInterruptedExport(false)
                ctrl.postExportResult(
                    ExportResultEvent.Error(
                        requestId,
                        sessionEpoch,
                        "No file save provider is available on this device."
                    )
                )
            }
        }

        override fun openExternalUrl(url: String): Boolean {
            val activity = activityRef?.get() ?: return false
            val trimmed = url.trim()
            val allowed = trimmed.startsWith("https://", true) ||
                trimmed.startsWith("http://", true) ||
                trimmed.startsWith("mailto:", true)
            if (!allowed) return false
            return runCatching {
                activity.startActivity(Intent(Intent.ACTION_VIEW, trimmed.toUri()))
                true
            }.getOrDefault(false)
        }

        override fun openAppSettings(): Boolean {
            val activity = activityRef?.get() ?: return false
            val intent = Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", app.packageName, null)
            )
            return runCatching {
                activity.startActivity(intent)
                true
            }.getOrDefault(false)
        }

        override fun applyScreenshotSecurity(block: Boolean) {
            activityRef?.get()?.applyScreenshotFlag(block)
        }

        override fun copyWithAutoClear(text: String) {
            val seconds = controller?.clipboardClearSeconds ?: VaultPreferences.DEFAULT_CLIPBOARD_CLEAR_SECONDS
            app.clipboardHelper.copySensitive(text, seconds)
        }

        override fun onWindowFocusGained() {
            app.clipboardHelper.onWindowFocusGained()
        }

        override fun clearExportCacheAndPermissions() {
            app.clipboardHelper.clearPendingMarker()
            app.setPendingInterruptedExport(false)
            runCatching {
                app.cacheDir.listFiles()?.forEach { file ->
                    if (file.isFile && (file.name.endsWith(".vxb", ignoreCase = true) || file.name.startsWith("vaultx-backup-"))) {
                        file.delete()
                    }
                }
            }
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                app.contentResolver.persistedUriPermissions.forEach { perm ->
                    runCatching { app.contentResolver.releasePersistableUriPermission(perm.uri, flags) }
                }
            }
        }
    }

    init {
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                val auth = app.auth
                val repo = app.repo
                val prefs = app.prefs
                val hasAuth = auth.hasPasswordUnlock() ||
                    auth.hasRecovery() ||
                    auth.loadMeta() != null ||
                    auth.isBiometricEnabled()
                if (!hasAuth) {
                    repo.cleanupIncompleteSetupTmp()
                }
                val interrupted = app.hasPendingInterruptedExport()
                if (interrupted) {
                    app.setPendingInterruptedExport(false)
                }
                StartupSnapshot(
                    hasAuthKeys = hasAuth,
                    vaultExists = repo.vaultExists(),
                    themeMode = prefs.getThemeMode(),
                    showSolidBorders = prefs.getShowSolidBorders(),
                    favoriteIconStyle = prefs.getFavoriteIconStyle(),
                    favoriteAccentColor = prefs.getFavoriteAccentColor(),
                    autoLockMinutes = prefs.getAutoLockMinutes(),
                    lockOnBackground = auth.isLockOnBackgroundEnabled(),
                    activeWorkspace = prefs.getActiveWorkspace(),
                    clipboardClearSeconds = prefs.getClipboardClearSeconds(),
                    blockScreenshots = prefs.isBlockScreenshotsEnabled(),
                    defaultDeleteCategory = prefs.getDefaultDeleteCategory(),
                    interruptedExport = interrupted
                )
            }
            val ctrl = VaultAppController(
                secureStore = app.secureStore,
                auth = app.auth,
                repo = app.repo,
                prefs = app.prefs,
                autoBackup = app.autoBackup,
                scope = viewModelScope,
                host = hostBridge,
                initialSnapshot = snapshot,
                elapsedClockMs = { SystemClock.elapsedRealtime() },
                scheduleStagedPublish = { delayMs -> app.scheduleStagedBackupPublish(delayMs) },
                cancelStagedPublish = { app.cancelScheduledBackupPublish() }
            )
            controller = ctrl
            app.attachController(ctrl)
            activityRef?.get()?.applyScreenshotFlag(ctrl.shouldEnforceScreenshotFlag())
            ctrl.refreshSettingsSummariesAsync()
            isInitializing = false
        }
    }

    fun attachActivity(activity: MainActivity) {
        activityRef = WeakReference(activity)
        controller?.let { ctrl ->
            app.attachController(ctrl)
            activity.applyScreenshotFlag(ctrl.shouldEnforceScreenshotFlag())
        }
    }

    fun detachActivity(activity: MainActivity) {
        if (activityRef?.get() === activity) {
            activityRef = null
        }
    }

    fun onQrActivityResult(resultCode: Int, data: Intent?) {
        val pending = pendingRequest as? PendingLauncherRequest.QrScan ?: return
        pendingRequest = null
        val ctrl = controller ?: return
        if (!ctrl.unlocked || pending.sessionEpoch != ctrl.sessionEpoch) return

        if (resultCode == Activity.RESULT_OK) {
            val qrValue = data?.getStringExtra(QrScannerActivity.EXTRA_QR_RESULT)
            if (qrValue != null) {
                ctrl.postQrResult(
                    QrResultEvent.Success(pending.requestId, pending.targetTag, pending.sessionEpoch, qrValue)
                )
            } else {
                ctrl.postQrResult(
                    QrResultEvent.Cancelled(pending.requestId, pending.targetTag, pending.sessionEpoch)
                )
            }
        } else {
            val err = data?.getStringExtra(QrScannerActivity.EXTRA_QR_ERROR)
            if (err.isNullOrEmpty()) {
                ctrl.postQrResult(
                    QrResultEvent.Cancelled(pending.requestId, pending.targetTag, pending.sessionEpoch)
                )
            } else {
                val permDenied = err == QrScannerActivity.ERROR_CAMERA_PERMANENTLY_DENIED
                ctrl.postQrResult(
                    QrResultEvent.Error(
                        requestId = pending.requestId,
                        targetTag = pending.targetTag,
                        sessionEpoch = pending.sessionEpoch,
                        message = err,
                        permanentlyDenied = permDenied
                    )
                )
            }
        }
    }

    fun onOpenDocumentResult(uri: Uri?) {
        val pending = pendingRequest as? PendingLauncherRequest.ImportDocument ?: return
        pendingRequest = null
        val ctrl = controller ?: return
        if (!ctrl.unlocked || pending.sessionEpoch != ctrl.sessionEpoch) {
            ctrl.clearExternalException(pending.requestId)
            return
        }
        if (uri == null) {
            ctrl.postDocumentResult(
                DocumentPickResultEvent.Cancelled(pending.requestId, pending.purposeTag, pending.sessionEpoch)
            )
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val name = resolveDisplayName(uri) ?: "selected-file"
                    val reportedSize = resolveDocumentSize(uri)
                    if (reportedSize != null && reportedSize > MAX_IMPORT_FILE_BYTES) {
                        throw IllegalStateException("Selected file exceeds the 16 MB import limit.")
                    }
                    val content = app.contentResolver.openInputStream(uri)?.use { stream ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val read = stream.read(buf)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_IMPORT_FILE_BYTES) {
                                throw IllegalStateException("Selected file exceeds the 16 MB import limit.")
                            }
                            out.write(buf, 0, read)
                        }
                        out.toString(StandardCharsets.UTF_8.name())
                    } ?: ""
                    name to content
                }
            }
            if (!ctrl.unlocked || pending.sessionEpoch != ctrl.sessionEpoch) {
                ctrl.clearExternalException(pending.requestId)
                return@launch
            }
            res.onSuccess { (name, content) ->
                ctrl.postDocumentResult(
                    DocumentPickResultEvent.Success(
                        requestId = pending.requestId,
                        purposeTag = pending.purposeTag,
                        sessionEpoch = pending.sessionEpoch,
                        fileName = name,
                        content = content
                    )
                )
            }.onFailure { e ->
                ctrl.postDocumentResult(
                    DocumentPickResultEvent.Error(
                        requestId = pending.requestId,
                        purposeTag = pending.purposeTag,
                        sessionEpoch = pending.sessionEpoch,
                        message = e.message ?: "Unable to read selected file."
                    )
                )
            }
        }
    }

    fun onOpenDocumentTreeResult(uri: Uri?) {
        val pending = pendingRequest as? PendingLauncherRequest.BackupDirectory ?: return
        pendingRequest = null
        val ctrl = controller ?: return
        if (!ctrl.unlocked || pending.sessionEpoch != ctrl.sessionEpoch) {
            // Session expired or locked while picker was open; discard without persisting grant.
            ctrl.clearExternalException(pending.requestId)
            return
        }
        if (uri == null) {
            ctrl.postDirectoryResult(
                DirectoryPickResultEvent.Cancelled(pending.requestId, pending.purposeTag, pending.sessionEpoch)
            )
            return
        }
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            app.contentResolver.takePersistableUriPermission(uri, flags)
            ctrl.postDirectoryResult(
                DirectoryPickResultEvent.Selected(
                    requestId = pending.requestId,
                    purposeTag = pending.purposeTag,
                    sessionEpoch = pending.sessionEpoch,
                    treeUri = uri.toString()
                )
            )
        } catch (_: Exception) {
            ctrl.postDirectoryResult(
                DirectoryPickResultEvent.Cancelled(pending.requestId, pending.purposeTag, pending.sessionEpoch)
            )
            ctrl.showAlert(
                "Folder Permission Unavailable",
                "Please select a folder that allows persistent read and write access for automatic backups."
            )
        }
    }

    fun onCreateDocumentResult(uri: Uri?) {
        val pending = pendingRequest as? PendingLauncherRequest.ExportBackup
        pendingRequest = null
        val ctrl = controller

        if (pending == null || ctrl == null || !ctrl.unlocked || pending.sessionEpoch != ctrl.sessionEpoch) {
            app.setPendingInterruptedExport(false)
            pending?.let { ctrl?.clearExternalException(it.requestId) }
            if (uri != null) {
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) }
                }
                ctrl?.showAlert(
                    "Export Interrupted",
                    "The backup save was interrupted before writing. Please export again."
                )
            }
            return
        }

        if (uri == null) {
            app.setPendingInterruptedExport(false)
            ctrl.postExportResult(ExportResultEvent.Cancelled(pending.requestId, pending.sessionEpoch))
            return
        }

        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = pending.content.toByteArray(StandardCharsets.UTF_8)
                    try {
                        val stream = runCatching { app.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                            ?: app.contentResolver.openOutputStream(uri)
                            ?: throw IllegalStateException("Unable to open destination file for writing.")
                        stream.use { out ->
                            out.write(bytes)
                            out.flush()
                        }
                    } finally {
                        bytes.fill(0)
                    }
                }
            }
            res.onSuccess {
                app.setPendingInterruptedExport(false)
                ctrl.postExportResult(ExportResultEvent.Saved(pending.requestId, pending.sessionEpoch))
            }.onFailure { e ->
                val cleanedUp = withContext(Dispatchers.IO) {
                    runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) }
                        .getOrDefault(false)
                }
                app.setPendingInterruptedExport(false)
                val baseMsg = e.message ?: "Unable to save backup file."
                val fullMsg = if (cleanedUp) {
                    baseMsg
                } else {
                    "$baseMsg An incomplete file may remain in the destination folder."
                }
                ctrl.postExportResult(ExportResultEvent.Error(pending.requestId, pending.sessionEpoch, fullMsg))
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        var cursor: Cursor? = null
        return try {
            cursor = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { cursor?.close() }
        }
    }

    private fun resolveDocumentSize(uri: Uri): Long? {
        var cursor: Cursor? = null
        return try {
            cursor = app.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { cursor?.close() }
        }
    }

    override fun onCleared() {
        controller?.let { app.detachController(it) }
        super.onCleared()
    }
}
