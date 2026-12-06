package com.chiranth7.vaultx.core

import android.content.Context
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.nio.charset.StandardCharsets

enum class AutoBackupFrequency(val storageValue: String, val label: String, val sub: String) {
    ON_CHANGE("on_change", "On every change", "Back up automatically after saving items"),
    DAILY("daily", "Daily", "Back up automatically once a day when unlocked"),
    WEEKLY("weekly", "Weekly", "Back up automatically once a week when unlocked");

    companion object {
        fun fromStorage(raw: String?): AutoBackupFrequency = when (raw) {
            "daily" -> DAILY
            "weekly" -> WEEKLY
            else -> ON_CHANGE
        }
    }
}

enum class AutoBackupTrigger {
    CHANGE, UNLOCK, MANUAL
}

data class AutoBackupConfig(
    val enabled: Boolean = false,
    val directoryUri: String? = null,
    val hasPassword: Boolean = false,
    val frequency: AutoBackupFrequency = AutoBackupFrequency.ON_CHANGE,
    val lastBackupAt: Long = 0L,
    val lastError: String? = null,
    val pendingChange: Boolean = false,
    val hasStagedBackup: Boolean = false,
    val unstagedChanges: Boolean = false,
    val legacyPassphraseCleanupPending: Boolean = false
)

sealed interface AutoBackupResult {
    data class Written(val fileUri: String, val timestamp: Long) : AutoBackupResult
    data class Skipped(val reason: String) : AutoBackupResult
    data class Failed(val error: String) : AutoBackupResult
}

sealed interface AutoBackupStageResult {
    data class Staged(val revision: Long, val timestamp: Long, val durationMs: Long) : AutoBackupStageResult
    data class Skipped(val reason: String) : AutoBackupStageResult
    data class Failed(val error: String) : AutoBackupStageResult
}

interface StagedBackupStore {
    fun exists(): Boolean
    fun write(contents: String)
    fun read(): String?
    fun delete()
}

class InMemoryStagedBackupStore : StagedBackupStore {
    @Volatile
    private var payload: String? = null
    override fun exists(): Boolean = !payload.isNullOrEmpty()
    override fun write(contents: String) {
        payload = contents
    }
    override fun read(): String? = payload
    override fun delete() {
        payload = null
    }
}

class RepositoryStagedBackupStore(private val repo: VaultRepository) : StagedBackupStore {
    override fun exists(): Boolean = repo.hasStagedAutoBackup()
    override fun write(contents: String) = repo.writeStagedAutoBackup(contents)
    override fun read(): String? = repo.readStagedAutoBackup()
    override fun delete() = repo.deleteStagedAutoBackup()
}

interface SafStorageAdapter {
    fun writeSingleBackupFile(
        treeUri: String,
        existingFileUri: String?,
        fileName: String,
        mimeType: String,
        contents: String
    ): String

    fun deleteFile(fileUri: String)
}

internal interface SafDocHandle {
    val uri: String
    val name: String?
    fun exists(): Boolean
    fun canWrite(): Boolean
    fun renameTo(newName: String): Boolean
    fun delete(): Boolean
    fun readBytes(): ByteArray
    fun writeBytes(bytes: ByteArray, overwritingExisting: Boolean)
}

internal interface SafDirOps {
    fun listFiles(): List<SafDocHandle>
    fun findFile(name: String): SafDocHandle?
    fun findSingleUri(uri: String): SafDocHandle?
    fun createFile(mimeType: String, name: String): SafDocHandle?
}

internal fun writeSingleBackupSafely(
    dir: SafDirOps,
    existingFileUri: String?,
    fileName: String,
    mimeType: String,
    contents: String
): String {
    val payloadBytes = contents.toByteArray(StandardCharsets.UTF_8)
    val rawByName = dir.findFile(fileName)
    val existingByName = rawByName?.takeIf { it.exists() && it.canWrite() }
    val existingFromUri = existingFileUri
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { dir.findSingleUri(it) }.getOrNull() }
        ?.takeIf { it.exists() && it.canWrite() }

    val baseName = fileName.substringBeforeLast('.', fileName)
    val extSuffix = if (fileName.contains('.')) ".${fileName.substringAfterLast('.')}" else ""
    val dupAfterExt = Regex("""^${Regex.escape(fileName)}\s*\(\d+\)$""")
    val dupBeforeExt = Regex("""^${Regex.escape(baseName)}\s*\(\d+\)${Regex.escape(extSuffix)}$""")

    val existingDoc = existingByName ?: existingFromUri?.takeIf { doc ->
        val name = doc.name.orEmpty()
        (name == fileName || (rawByName != null && !rawByName.canWrite() &&
            (dupAfterExt.matches(name) || dupBeforeExt.matches(name)))) &&
            dir.listFiles().any { it.uri == doc.uri }
    }

    fun cleanupDuplicateFiles(keepUri: String) {
        val children = dir.listFiles()
        children.forEach { child ->
            val childName = child.name.orEmpty()
            if (child.uri != keepUri &&
                childName != fileName &&
                (childName == "$fileName.tmp" ||
                    childName == "$fileName.bak" ||
                    childName == "$fileName.json" ||
                    childName == "$fileName.bin" ||
                    dupAfterExt.matches(childName) ||
                    dupBeforeExt.matches(childName))
            ) {
                runCatching { child.delete() }
            }
        }
        val inCurrentDir = existingFromUri != null && children.any { it.uri == existingFromUri.uri }
        if (inCurrentDir &&
            existingFromUri.uri != keepUri &&
            existingFromUri.uri != existingDoc?.uri &&
            existingFromUri.name != fileName
        ) {
            runCatching { existingFromUri.delete() }
        }
    }

    val stagingName = "$fileName.tmp"
    val backupName = "$fileName.bak"
    // Replace any leftover staging file, but preserve any `.bak` until the replacement succeeds.
    dir.findFile(stagingName)?.let { runCatching { it.delete() } }

    val stagingDoc = dir.createFile(mimeType, stagingName)
        ?: throw IllegalStateException("Could not create staging backup file in selected folder.")
    try {
        stagingDoc.writeBytes(payloadBytes, false)
    } catch (e: Exception) {
        runCatching { stagingDoc.delete() }
        throw e
    }

    if (existingDoc == null) {
        val renamed = runCatching { stagingDoc.renameTo(fileName) }.getOrDefault(false) &&
            stagingDoc.name == fileName
        if (renamed) {
            cleanupDuplicateFiles(stagingDoc.uri)
            return stagingDoc.uri
        }
        val directDoc = dir.createFile(mimeType, fileName)
            ?: throw IllegalStateException("Could not create backup file in selected folder.")
        return try {
            directDoc.writeBytes(payloadBytes, false)
            runCatching { stagingDoc.delete() }
            cleanupDuplicateFiles(directDoc.uri)
            directDoc.uri
        } catch (e: Exception) {
            runCatching { directDoc.delete() }
            throw e
        }
    }

    val targetFileName = existingDoc.name?.takeIf { it.isNotBlank() } ?: fileName
    val movedPrevToBak = runCatching { existingDoc.renameTo(backupName) }.getOrDefault(false)
    if (movedPrevToBak) {
        val promotedStaging = runCatching { stagingDoc.renameTo(targetFileName) }.getOrDefault(false) &&
            stagingDoc.name == targetFileName
        if (promotedStaging) {
            runCatching { existingDoc.delete() }
            cleanupDuplicateFiles(stagingDoc.uri)
            return stagingDoc.uri
        }
        // Slot `targetFileName` is free while previous backup is safely `.bak`; create exact `targetFileName`.
        val freshDoc = dir.createFile(mimeType, targetFileName)
        if (freshDoc != null) {
            try {
                freshDoc.writeBytes(payloadBytes, false)
                runCatching { existingDoc.delete() }
                runCatching { stagingDoc.delete() }
                cleanupDuplicateFiles(freshDoc.uri)
                return freshDoc.uri
            } catch (e: Exception) {
                runCatching { freshDoc.delete() }
                val restored = runCatching { existingDoc.renameTo(targetFileName) }.getOrDefault(false)
                if (restored) {
                    runCatching { stagingDoc.delete() }
                }
                throw e
            }
        }
        val restored = runCatching { existingDoc.renameTo(targetFileName) }.getOrDefault(false)
        if (!restored) {
            throw IllegalStateException("Could not create replacement backup file in selected folder.")
        }
    }

    // Provider forbids renameTo: copy the valid previous backup to `.bak` before replacing `fileName`
    // so both the previous valid copy and `stagingDoc` survive if replacement fails.
    val previousBytes = existingDoc.readBytes()
    val existingBak = dir.findFile(backupName)
    val backupDoc = if (previousBytes.isEmpty() && existingBak != null && existingBak.exists()) {
        existingBak
    } else {
        existingBak?.let { runCatching { it.delete() } }
        val freshBak = dir.createFile(mimeType, backupName)
            ?: throw IllegalStateException("Could not preserve previous backup before replacing file.")
        try {
            freshBak.writeBytes(previousBytes, false)
        } catch (e: Exception) {
            runCatching { freshBak.delete() }
            throw e
        }
        freshBak
    }

    val deletedExisting = runCatching { existingDoc.delete() }.getOrDefault(false)
    if (deletedExisting) {
        val replacementDoc = dir.createFile(mimeType, targetFileName)
            ?: throw IllegalStateException("Could not create replacement backup file in selected folder.")
        return try {
            replacementDoc.writeBytes(payloadBytes, false)
            runCatching { backupDoc.delete() }
            runCatching { stagingDoc.delete() }
            cleanupDuplicateFiles(replacementDoc.uri)
            replacementDoc.uri
        } catch (e: Exception) {
            runCatching { replacementDoc.delete() }
            runCatching {
                dir.createFile(mimeType, targetFileName)?.writeBytes(previousBytes, false)
            }
            throw e
        }
    }

    existingDoc.writeBytes(payloadBytes, true)
    runCatching { backupDoc.delete() }
    runCatching { stagingDoc.delete() }
    cleanupDuplicateFiles(existingDoc.uri)
    return existingDoc.uri
}

class AndroidSafStorageAdapter(private val context: Context) : SafStorageAdapter {
    private fun wrap(doc: DocumentFile): SafDocHandle = object : SafDocHandle {
        override val uri: String get() = doc.uri.toString()
        override val name: String? get() = doc.name
        override fun exists(): Boolean = doc.exists()
        override fun canWrite(): Boolean = doc.canWrite()
        override fun renameTo(newName: String): Boolean = doc.renameTo(newName)
        override fun delete(): Boolean = doc.delete()
        override fun readBytes(): ByteArray {
            val stream = context.contentResolver.openInputStream(doc.uri)
                ?: throw IllegalStateException("Unable to read existing backup file.")
            return stream.use { it.readBytes() }
        }
        override fun writeBytes(bytes: ByteArray, overwritingExisting: Boolean) {
            val stream = if (overwritingExisting) {
                runCatching { context.contentResolver.openOutputStream(doc.uri, "wt") }.getOrNull()
                    ?: context.contentResolver.openOutputStream(doc.uri, "rwt")
            } else {
                runCatching { context.contentResolver.openOutputStream(doc.uri) }.getOrNull()
                    ?: context.contentResolver.openOutputStream(doc.uri, "wt")
            } ?: throw IllegalStateException("Unable to open truncating output stream for backup file.")

            stream.use { out ->
                out.write(bytes)
                out.flush()
            }
        }
    }

    override fun writeSingleBackupFile(
        treeUri: String,
        existingFileUri: String?,
        fileName: String,
        mimeType: String,
        contents: String
    ): String {
        val dir = DocumentFile.fromTreeUri(context, treeUri.toUri())
            ?: throw IllegalStateException("Selected backup folder is no longer accessible.")
        val ops = object : SafDirOps {
            override fun listFiles(): List<SafDocHandle> = dir.listFiles().map(::wrap)
            override fun findFile(name: String): SafDocHandle? = dir.findFile(name)?.let(::wrap)
            override fun findSingleUri(uri: String): SafDocHandle? =
                DocumentFile.fromSingleUri(context, uri.toUri())?.let(::wrap)
            override fun createFile(mimeType: String, name: String): SafDocHandle? =
                dir.createFile(mimeType, name)?.let(::wrap)
        }
        return writeSingleBackupSafely(ops, existingFileUri, fileName, mimeType, contents)
    }

    override fun deleteFile(fileUri: String) {
        runCatching {
            DocumentFile.fromSingleUri(context, fileUri.toUri())?.delete()
        }
    }
}

class AutoBackupManager(
    private val store: KeyValueStore,
    private val storageAdapter: SafStorageAdapter,
    private val stagedStore: StagedBackupStore = InMemoryStagedBackupStore()
) {
    private val mutex = Mutex()
    private val stateLock = Any()
    private var changeSeq = 0L
    private var configSeq = 0L

    internal fun captureChangeSequence(): Long = synchronized(stateLock) { changeSeq }

    fun getLegacyPassphrase(): String? = synchronized(stateLock) {
        store.getItem(KEY_PASSWORD)?.takeIf { it.isNotEmpty() }
    }

    fun isLegacyPassphraseCleanupPending(): Boolean = synchronized(stateLock) {
        val pwFlag = store.getItem(KEY_HAS_PASSWORD)
        store.getItem(KEY_LEGACY_CLEANUP_PENDING) == "1" ||
            (pwFlag == "1" && (store.hasStoredItem(KEY_PASSWORD) || !store.getItem(KEY_PASSWORD).isNullOrEmpty()))
    }

    fun markLegacyPassphraseMigrated() = synchronized(stateLock) {
        configSeq++
        store.setItemCommitted(KEY_HAS_PASSWORD, "1")
        store.setItemCommitted(KEY_LEGACY_CLEANUP_PENDING, "1")
        store.deleteItemCommitted(KEY_PASSWORD)
        store.deleteItemCommitted(KEY_LEGACY_CLEANUP_PENDING)
    }

    fun updatePassphraseConfiguredStatus(configured: Boolean) = synchronized(stateLock) {
        configSeq++
        if (configured) {
            store.setItemCommitted(KEY_HAS_PASSWORD, "1")
        } else {
            runCatching { store.deleteItemCommitted(KEY_HAS_PASSWORD) }
        }
        if (store.hasStoredItem(KEY_PASSWORD) || store.getItem(KEY_LEGACY_CLEANUP_PENDING) == "1") {
            store.setItemCommitted(KEY_LEGACY_CLEANUP_PENDING, "1")
            runCatching {
                store.deleteItemCommitted(KEY_PASSWORD)
                store.deleteItemCommitted(KEY_LEGACY_CLEANUP_PENDING)
            }
        }
    }

    fun getConfig(): AutoBackupConfig = synchronized(stateLock) {
        getConfigLocked()
    }

    private fun readSavedRevisionLocked(): Long =
        store.getItem(KEY_SAVED_REVISION)?.toLongOrNull() ?: 0L

    private fun readStagedRevisionLocked(): Long =
        store.getItem(KEY_STAGED_REVISION)?.toLongOrNull() ?: 0L

    private fun getConfigLocked(): AutoBackupConfig {
        return try {
            val enabledRaw = store.getItem(KEY_ENABLED)
            val dirUri = store.getItem(KEY_DIR_URI)
            val pwFlag = store.getItem(KEY_HAS_PASSWORD)
            val legacyPw = store.getItem(KEY_PASSWORD)
            val freqRaw = store.getItem(KEY_FREQUENCY)
            val lastAtRaw = store.getItem(KEY_LAST_AT)
            val lastError = store.getItem(KEY_LAST_ERROR)
            val pendingRaw = store.getItem(KEY_PENDING_CHANGE)
            val parsedLastAt = lastAtRaw?.toLongOrNull()?.takeIf { it > 0L } ?: 0L
            val savedRev = readSavedRevisionLocked()
            val stagedRev = readStagedRevisionLocked()
            val hasStaged = stagedRev > 0L && stagedStore.exists()
            val hasPassword = pwFlag == "1" || (!legacyPw.isNullOrEmpty() && legacyPw.length >= 6)
            val cleanupPending = store.getItem(KEY_LEGACY_CLEANUP_PENDING) == "1" ||
                (pwFlag == "1" && (!legacyPw.isNullOrEmpty() || store.hasStoredItem(KEY_PASSWORD)))
            AutoBackupConfig(
                enabled = enabledRaw == "1" || enabledRaw == "true",
                directoryUri = dirUri?.takeIf { it.isNotEmpty() },
                hasPassword = hasPassword,
                frequency = AutoBackupFrequency.fromStorage(freqRaw),
                lastBackupAt = parsedLastAt,
                lastError = lastError?.takeIf { it.isNotEmpty() },
                pendingChange = pendingRaw == "1" || pendingRaw == "true",
                hasStagedBackup = hasStaged,
                unstagedChanges = savedRev > stagedRev,
                legacyPassphraseCleanupPending = cleanupPending
            )
        } catch (_: Exception) {
            AutoBackupConfig()
        }
    }

    fun setEnabled(enabled: Boolean) = synchronized(stateLock) {
        configSeq++
        store.setItemCommitted(KEY_ENABLED, if (enabled) "1" else "0")
        if (!enabled) {
            runCatching { store.deleteItemCommitted(KEY_PENDING_CHANGE) }
            runCatching { store.deleteItemCommitted(KEY_SAVED_REVISION) }
            runCatching { store.deleteItemCommitted(KEY_STAGED_REVISION) }
            runCatching { store.deleteItemCommitted(KEY_STAGED_AT) }
            runCatching { store.deleteItemCommitted(KEY_STAGED_DIR_URI) }
            runCatching { stagedStore.delete() }
        }
    }

    fun markPendingChange() = synchronized(stateLock) {
        changeSeq++
        runCatching {
            val enabledRaw = store.getItem(KEY_ENABLED)
            if (enabledRaw == "1" || enabledRaw == "true") {
                val nextRev = readSavedRevisionLocked() + 1L
                store.setItemCommitted(KEY_SAVED_REVISION, nextRev.toString())
                store.setItemCommitted(KEY_PENDING_CHANGE, "1")
            }
        }
        Unit
    }

    fun setDirectoryUri(directoryUri: String) = synchronized(stateLock) {
        configSeq++
        val prevDir = store.getItem(KEY_DIR_URI)
        store.setItemCommitted(KEY_DIR_URI, directoryUri)
        if (prevDir != directoryUri) {
            runCatching { store.deleteItemCommitted(KEY_SINGLE_FILE_URI) }
            runCatching { store.deleteItemCommitted(KEY_SAVED_REVISION) }
            runCatching { store.deleteItemCommitted(KEY_STAGED_REVISION) }
            runCatching { store.deleteItemCommitted(KEY_STAGED_AT) }
            runCatching { store.deleteItemCommitted(KEY_STAGED_DIR_URI) }
            runCatching { stagedStore.delete() }
        }
        runCatching { store.deleteItemCommitted(KEY_LAST_ERROR) }
    }

    fun setPassword(password: String) {
        require(PasswordStrength.isValidNewBackupPassphrase(password)) { PasswordStrength.BACKUP_PASSPHRASE_GUIDANCE }
        synchronized(stateLock) {
            configSeq++
            store.setItemCommitted(KEY_PASSWORD, password)
            store.setItemCommitted(KEY_HAS_PASSWORD, "1")
        }
    }

    fun setFrequency(frequency: AutoBackupFrequency) = synchronized(stateLock) {
        configSeq++
        store.setItemCommitted(KEY_FREQUENCY, frequency.storageValue)
    }

    suspend fun clearConfig() = withContext(Dispatchers.IO) {
        mutex.withLock {
            synchronized(stateLock) {
                configSeq++
                listOf(
                    KEY_ENABLED, KEY_DIR_URI, KEY_PASSWORD, KEY_HAS_PASSWORD, KEY_FREQUENCY,
                    KEY_LAST_AT, KEY_LAST_ERROR, KEY_RECENT_FILES, KEY_SINGLE_FILE_URI,
                    KEY_PENDING_CHANGE, KEY_SAVED_REVISION, KEY_STAGED_REVISION,
                    KEY_STAGED_AT, KEY_STAGED_DIR_URI
                ).forEach { runCatching { store.deleteItemCommitted(it) } }
                runCatching { stagedStore.delete() }
            }
        }
    }

    fun isDue(config: AutoBackupConfig, trigger: AutoBackupTrigger, now: Long = System.currentTimeMillis()): Boolean {
        if (!config.enabled || config.directoryUri.isNullOrEmpty() || !config.hasPassword) return false
        if (trigger == AutoBackupTrigger.MANUAL) return true
        if (config.frequency == AutoBackupFrequency.ON_CHANGE) {
            if (trigger == AutoBackupTrigger.CHANGE) return true
            return config.lastBackupAt == 0L ||
                !config.lastError.isNullOrEmpty() ||
                config.pendingChange ||
                config.unstagedChanges ||
                config.hasStagedBackup
        }
        val intervalMs = if (config.frequency == AutoBackupFrequency.DAILY) 86_400_000L else 7 * 86_400_000L
        return config.lastBackupAt == 0L || (now - config.lastBackupAt) >= intervalMs
    }

    private fun readRecentFiles(): List<String> {
        val raw = store.getItem(KEY_RECENT_FILES) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "")
                    if (s.isNotEmpty()) add(s)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Encrypts and durably stages the latest `.vxb` ciphertext while the vault is unlocked,
     * measuring staging latency. No SAF I/O happens here so callers can publish asynchronously
     * even after the vault is immediately locked.
     */
    suspend fun stageBackup(
        passwordsSnapshot: List<PasswordItem>,
        cardsSnapshot: List<CardItem>,
        trigger: AutoBackupTrigger = AutoBackupTrigger.CHANGE,
        now: Long = System.currentTimeMillis(),
        vaultMetadata: VaultData? = null,
        snapshotSequence: Long = captureChangeSequence(),
        passphrase: String? = vaultMetadata?.autoBackupPassphrase
    ): AutoBackupStageResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val cfg: AutoBackupConfig
            val pw: String?
            val capturedConfigEpoch: Long
            val capturedSavedRev: Long
            val capturedChangeSeq: Long
            synchronized(stateLock) {
                capturedChangeSeq = changeSeq
                cfg = getConfigLocked()
                pw = passphrase?.takeIf { it.isNotEmpty() } ?: store.getItem(KEY_PASSWORD)?.takeIf { it.isNotEmpty() }
                capturedConfigEpoch = configSeq
                capturedSavedRev = readSavedRevisionLocked()
            }
            if (snapshotSequence != capturedChangeSeq) {
                return@withContext AutoBackupStageResult.Skipped("stale_snapshot")
            }
            if (!cfg.enabled) return@withContext AutoBackupStageResult.Skipped("disabled")
            if (cfg.directoryUri.isNullOrEmpty() || pw.isNullOrEmpty()) {
                return@withContext AutoBackupStageResult.Skipped("incomplete_config")
            }
            if (!isDue(cfg, trigger, now)) {
                return@withContext AutoBackupStageResult.Skipped("not_due")
            }

            try {
                val startNs = System.nanoTime()
                val backupJson = VaultRepository.encryptBackupData(
                    passwords = passwordsSnapshot,
                    cards = cardsSnapshot,
                    passphrase = pw,
                    now = now,
                    customSpaces = vaultMetadata?.customSpaces.orEmpty(),
                    hideWorkSpace = vaultMetadata?.hideWorkSpace ?: false,
                    workspaceCustomTags = vaultMetadata?.backupWorkspaceCustomTags().orEmpty(),
                    workspaceDeletedCategories = vaultMetadata?.backupWorkspaceDeletedCategories().orEmpty(),
                    categoryOverrides = vaultMetadata?.categoryOverrides.orEmpty(),
                    workspaceTagOrder = vaultMetadata?.workspaceTagOrder.orEmpty()
                )
                ensureActive()

                val targetRevision = maxOf(capturedSavedRev, 1L)
                stagedStore.write(backupJson)
                ensureActive()
                val durationMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)

                val committed = synchronized(stateLock) {
                    if (configSeq != capturedConfigEpoch) {
                        runCatching { stagedStore.delete() }
                        false
                    } else {
                        if (readSavedRevisionLocked() < targetRevision) {
                            store.setItemCommitted(KEY_SAVED_REVISION, targetRevision.toString())
                        }
                        store.setItemCommitted(KEY_STAGED_REVISION, targetRevision.toString())
                        store.setItemCommitted(KEY_STAGED_AT, now.toString())
                        store.setItemCommitted(KEY_STAGED_DIR_URI, cfg.directoryUri)
                        store.setItemCommitted(KEY_PENDING_CHANGE, "1")
                        true
                    }
                }
                if (!committed) {
                    return@withContext AutoBackupStageResult.Skipped("stale_config")
                }
                AutoBackupStageResult.Staged(
                    revision = targetRevision,
                    timestamp = now,
                    durationMs = durationMs
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Unable to stage encrypted backup."
                synchronized(stateLock) {
                    if (configSeq == capturedConfigEpoch) {
                        runCatching { store.setItemCommitted(KEY_LAST_ERROR, msg) }
                    }
                }
                AutoBackupStageResult.Failed(msg)
            }
        }
    }

    /**
     * Publishes an already-staged encrypted `.vxb` payload to SAF storage without needing
     * access to `vaultKey` or the backup passphrase (safe to invoke after immediate vault lock).
     */
    suspend fun publishStagedBackup(): AutoBackupResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val cfg: AutoBackupConfig
            val capturedConfigEpoch: Long
            val initialFileUri: String?
            val stagedRev: Long
            val stagedAt: Long
            val stagedDir: String?
            val stagedPayload: String?
            val legacyFiles: List<String>
            synchronized(stateLock) {
                cfg = getConfigLocked()
                capturedConfigEpoch = configSeq
                initialFileUri = store.getItem(KEY_SINGLE_FILE_URI)
                stagedRev = readStagedRevisionLocked()
                stagedAt = store.getItem(KEY_STAGED_AT)?.toLongOrNull()?.takeIf { it > 0L } ?: System.currentTimeMillis()
                stagedDir = store.getItem(KEY_STAGED_DIR_URI)
                stagedPayload = stagedStore.read()
                legacyFiles = readRecentFiles()
            }

            if (!cfg.enabled) return@withContext AutoBackupResult.Skipped("disabled")
            if (cfg.directoryUri.isNullOrEmpty()) {
                return@withContext AutoBackupResult.Skipped("incomplete_config")
            }
            if (stagedPayload.isNullOrEmpty()) {
                return@withContext AutoBackupResult.Skipped("no_staged_backup")
            }
            if (stagedDir != null && stagedDir != cfg.directoryUri) {
                return@withContext AutoBackupResult.Skipped("stale_config")
            }

            try {
                val fileUri = storageAdapter.writeSingleBackupFile(
                    treeUri = cfg.directoryUri,
                    existingFileUri = initialFileUri,
                    fileName = AUTO_BACKUP_FILENAME,
                    mimeType = MIME_TYPE,
                    contents = stagedPayload
                )
                ensureActive()

                var stillCurrent = false
                var cleanupStagedNow = false
                synchronized(stateLock) {
                    if (configSeq == capturedConfigEpoch) {
                        stillCurrent = true
                        store.setItemCommitted(KEY_SINGLE_FILE_URI, fileUri)
                        store.setItemCommitted(KEY_LAST_AT, stagedAt.toString())
                        store.setItemCommitted(KEY_LAST_BACKUP_DATE, stagedAt.toString())
                        if (readStagedRevisionLocked() == stagedRev) {
                            runCatching { stagedStore.delete() }
                            runCatching { store.deleteItemCommitted(KEY_STAGED_AT) }
                            runCatching { store.deleteItemCommitted(KEY_STAGED_DIR_URI) }
                            cleanupStagedNow = true
                            if (readSavedRevisionLocked() <= stagedRev) {
                                runCatching { store.deleteItemCommitted(KEY_PENDING_CHANGE) }
                                runCatching { store.deleteItemCommitted(KEY_LAST_ERROR) }
                            }
                        }
                    }
                }
                if (!stillCurrent) {
                    return@withContext AutoBackupResult.Skipped("stale_config")
                }

                // Clean up any legacy multi-file backups from earlier versions
                if (cleanupStagedNow && legacyFiles.isNotEmpty()) {
                    legacyFiles.filter { it != fileUri }.forEach { storageAdapter.deleteFile(it) }
                    synchronized(stateLock) {
                        if (configSeq == capturedConfigEpoch) {
                            runCatching { store.deleteItemCommitted(KEY_RECENT_FILES) }
                        }
                    }
                }

                AutoBackupResult.Written(fileUri = fileUri, timestamp = stagedAt)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Unable to write backup to the selected folder."
                synchronized(stateLock) {
                    if (configSeq == capturedConfigEpoch) {
                        runCatching { store.setItemCommitted(KEY_LAST_ERROR, msg) }
                    }
                }
                AutoBackupResult.Failed(msg)
            }
        }
    }

    suspend fun runBackup(
        passwordsSnapshot: List<PasswordItem>,
        cardsSnapshot: List<CardItem>,
        trigger: AutoBackupTrigger = AutoBackupTrigger.CHANGE,
        now: Long = System.currentTimeMillis(),
        vaultMetadata: VaultData? = null,
        snapshotSequence: Long = captureChangeSequence(),
        passphrase: String? = vaultMetadata?.autoBackupPassphrase
    ): AutoBackupResult {
        return when (
            val stage = stageBackup(
                passwordsSnapshot = passwordsSnapshot,
                cardsSnapshot = cardsSnapshot,
                trigger = trigger,
                now = now,
                vaultMetadata = vaultMetadata,
                snapshotSequence = snapshotSequence,
                passphrase = passphrase
            )
        ) {
            is AutoBackupStageResult.Skipped -> AutoBackupResult.Skipped(stage.reason)
            is AutoBackupStageResult.Failed -> AutoBackupResult.Failed(stage.error)
            is AutoBackupStageResult.Staged -> publishStagedBackup()
        }
    }

    companion object {
        private const val KEY_ENABLED = "vaultx_auto_backup_enabled"
        private const val KEY_DIR_URI = "vaultx_auto_backup_dir_uri"
        private const val KEY_PASSWORD = "vaultx_auto_backup_password"
        private const val KEY_HAS_PASSWORD = "vaultx_auto_backup_has_password"
        private const val KEY_LEGACY_CLEANUP_PENDING = "vaultx_auto_backup_legacy_cleanup_pending"
        private const val KEY_FREQUENCY = "vaultx_auto_backup_frequency"
        private const val KEY_LAST_AT = "vaultx_auto_backup_last_at"
        private const val KEY_LAST_ERROR = "vaultx_auto_backup_last_error"
        private const val KEY_RECENT_FILES = "vaultx_auto_backup_recent_files"
        private const val KEY_SINGLE_FILE_URI = "vaultx_auto_backup_single_file_uri"
        private const val KEY_PENDING_CHANGE = "vaultx_auto_backup_pending_change"
        private const val KEY_SAVED_REVISION = "vaultx_auto_backup_saved_rev"
        private const val KEY_STAGED_REVISION = "vaultx_auto_backup_staged_rev"
        private const val KEY_STAGED_AT = "vaultx_auto_backup_staged_at"
        private const val KEY_STAGED_DIR_URI = "vaultx_auto_backup_staged_dir"
        const val KEY_LAST_BACKUP_DATE = "last_backup_date"
        const val AUTO_BACKUP_FILENAME = "vaultx-auto-backup.vxb"
        private const val MIME_TYPE = "application/vnd.vaultx.backup"

        fun formatSafDirectoryName(uri: String?): String {
            if (uri.isNullOrBlank()) return "Not selected"
            return try {
                val decoded = java.net.URLDecoder.decode(uri, "UTF-8")
                val treeIdx = decoded.indexOf("/tree/")
                val rawTree = if (treeIdx != -1) decoded.substring(treeIdx + "/tree/".length) else decoded
                val colonIdx = rawTree.indexOf(':')
                if (colonIdx != -1) {
                    val volume = rawTree.substring(0, colonIdx)
                    val relPath = rawTree.substring(colonIdx + 1).trimStart('/')
                    if (volume == "primary") relPath.ifEmpty { "Internal Storage" }
                    else if (relPath.isNotEmpty()) "$volume/$relPath" else volume
                } else {
                    rawTree.ifEmpty { "Selected Folder" }
                }
            } catch (_: Exception) {
                "Selected Folder"
            }
        }
    }
}
