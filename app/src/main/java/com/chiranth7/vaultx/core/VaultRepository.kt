package com.chiranth7.vaultx.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

data class BackupPayload(
    val passwords: List<PasswordItem>,
    val cards: List<CardItem>,
    val customSpaces: List<String>? = null,
    val hideWorkSpace: Boolean? = null,
    val workspaceCustomTags: Map<String, List<String>>? = null,
    val workspaceDeletedCategories: Map<String, List<String>>? = null,
    val categoryOverrides: Map<String, String>? = null,
    val workspaceTagOrder: Map<String, List<String>>? = null
) {
    fun restoreInto(vault: VaultData): VaultData {
        val activePasswordIds = passwords.map { it.id }.toSet()
        val activeCardIds = cards.map { it.id }.toSet()
        val dedupedTrash = vault.recentlyDeleted.filterNot { trashed ->
            when (trashed) {
                is DeletedVaultItem.Entry -> trashed.item.id in activePasswordIds
                is DeletedVaultItem.Wallet -> trashed.item.id in activeCardIds
            }
        }
        return vault.copy(
            passwords = passwords,
            cards = cards,
            recentlyDeleted = dedupedTrash,
            restoredTrashIds = emptySet(),
            customSpaces = customSpaces?.map(VaultData::normalizeWorkspaceName)?.distinctBy { it.lowercase() }
                ?: vault.customSpaces,
            hideWorkSpace = hideWorkSpace ?: (vault.hideWorkSpace &&
                passwords.none { it.effectiveWorkspace == "Work" } && cards.none { it.effectiveWorkspace == "Work" }),
            workspaceCustomTags = workspaceCustomTags ?: vault.workspaceCustomTags,
            workspaceDeletedCategories = workspaceDeletedCategories ?: vault.workspaceDeletedCategories,
            categoryOverrides = categoryOverrides ?: vault.categoryOverrides,
            workspaceTagOrder = workspaceTagOrder ?: vault.workspaceTagOrder,
            customTags = if (workspaceCustomTags == null) vault.customTags else emptyList(),
            deletedCategories = if (workspaceDeletedCategories == null) vault.deletedCategories else emptyList()
        )
    }
}

class VaultRepository(private val filesDir: File) {
    private val ioLock = Any()
    private val vaultFile: File get() = File(filesDir, VAULT_FILENAME)
    private val preRestoreFile: File get() = File(filesDir, PRE_RESTORE_SNAPSHOT_FILENAME)

    fun vaultExists(): Boolean = synchronized(ioLock) {
        listOf(vaultFile, preRestoreFile).any { file ->
            file.exists() || File(filesDir, file.name + ".tmp").exists() || File(filesDir, file.name + ".bak").exists()
        }
    }

    fun cleanupIncompleteSetupTmp(): Boolean = synchronized(ioLock) {
        val hasAnyVaultOrSnapshot = vaultFile.exists() ||
            File(filesDir, "$VAULT_FILENAME.bak").exists() ||
            preRestoreFile.exists() ||
            File(filesDir, "$PRE_RESTORE_SNAPSHOT_FILENAME.bak").exists()
        if (hasAnyVaultOrSnapshot) return@synchronized false
        val tmp = File(filesDir, "$VAULT_FILENAME.tmp")
        if (tmp.exists()) tmp.delete() else false
    }

    fun preRestoreSnapshotExists(): Boolean = synchronized(ioLock) {
        preRestoreFile.exists() && preRestoreFile.length() > 0L
    }

    fun hasStagedAutoBackup(): Boolean = synchronized(ioLock) {
        val file = File(filesDir, STAGED_AUTO_BACKUP_FILENAME)
        file.exists() && file.length() > 0L
    }

    fun writeStagedAutoBackup(encryptedJson: String) = synchronized(ioLock) {
        atomicWriteText(File(filesDir, STAGED_AUTO_BACKUP_FILENAME), encryptedJson)
    }

    fun readStagedAutoBackup(): String? = synchronized(ioLock) {
        val file = File(filesDir, STAGED_AUTO_BACKUP_FILENAME)
        if (!file.exists() || file.length() <= 0L) return@synchronized null
        runCatching { file.readText(StandardCharsets.UTF_8) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    fun deleteStagedAutoBackup() = synchronized(ioLock) {
        listOf(
            File(filesDir, STAGED_AUTO_BACKUP_FILENAME),
            File(filesDir, "$STAGED_AUTO_BACKUP_FILENAME.tmp"),
            File(filesDir, "$STAGED_AUTO_BACKUP_FILENAME.bak")
        ).forEach { file ->
            if (file.exists()) {
                runCatching { file.delete() }
            }
        }
    }

    fun deleteVaultFile() = synchronized(ioLock) {
        val failedDeletes = mutableListOf<String>()
        listOf(
            vaultFile,
            File(filesDir, "$VAULT_FILENAME.tmp"),
            File(filesDir, "$VAULT_FILENAME.bak"),
            preRestoreFile,
            File(filesDir, "$PRE_RESTORE_SNAPSHOT_FILENAME.tmp"),
            File(filesDir, "$PRE_RESTORE_SNAPSHOT_FILENAME.bak"),
            File(filesDir, STAGED_AUTO_BACKUP_FILENAME),
            File(filesDir, "$STAGED_AUTO_BACKUP_FILENAME.tmp"),
            File(filesDir, "$STAGED_AUTO_BACKUP_FILENAME.bak")
        ).forEach { file ->
            if (file.exists()) {
                val deleted = file.delete()
                if (!deleted || file.exists()) {
                    failedDeletes += file.name
                }
            }
        }
        if (failedDeletes.isNotEmpty()) {
            throw IOException("Failed to delete vault file(s): ${failedDeletes.joinToString(", ")}")
        }
    }

    fun createNewVault(
        password: String,
        vaultKey: String,
        saltHex: String? = null,
        email: String? = null,
        phone: String? = null,
        precomputedHash: String? = null,
        saveUnlockMethods: () -> Unit = {}
    ): VaultData = synchronized(ioLock) {
        check(!vaultExists()) { "An existing vault was found. Unlock or recover it before setup." }
        val passwordSaltHex = saltHex ?: VaultCrypto.getRandomHex(16)
        val passwordHash = precomputedHash ?: VaultCrypto.hashPassword(password, passwordSaltHex)
        val data = VaultData(
            user = VaultUser(
                email = email,
                phone = phone,
                passwordHash = passwordHash,
                passwordSaltHex = passwordSaltHex
            )
        )
        saveVault(data, vaultKey)
        try {
            saveUnlockMethods()
        } catch (e: Exception) {
            runCatching { deleteVaultFile() }
            throw e
        }
        data
    }

    private fun atomicWriteText(target: File, content: String) {
        val bytes = content.toByteArray(StandardCharsets.UTF_8)
        try {
            atomicWriteBytes(target, bytes)
        } finally {
            bytes.fill(0)
        }
    }

    private fun atomicWriteBytes(target: File, bytes: ByteArray) {
        filesDir.mkdirs()
        val tmpFile = File(filesDir, "${target.name}.tmp")
        val bakFile = File(filesDir, "${target.name}.bak")
        if (tmpFile.exists()) tmpFile.delete()
        try {
            FileOutputStream(tmpFile).use { fos ->
                fos.write(bytes)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (!tmpFile.renameTo(target)) {
                if (bakFile.exists()) bakFile.delete()
                if (target.exists() && !target.renameTo(bakFile)) {
                    throw IOException("Unable to stage replacement for ${target.name}")
                }
                if (!tmpFile.renameTo(target)) {
                    if (bakFile.exists()) bakFile.renameTo(target)
                    throw IOException("Unable to commit ${target.name}")
                }
                bakFile.delete()
            }
        } catch (e: Exception) {
            tmpFile.delete()
            throw e
        }
    }

    fun saveVault(vault: VaultData, vaultKey: String) = synchronized(ioLock) {
        val json = vault.toJson().toString()
        val encrypted = VaultCrypto.encryptAesGcmWithKeyHex(json, vaultKey)
        atomicWriteText(vaultFile, encrypted)
    }

    fun savePreRestoreSnapshot(vault: VaultData, vaultKey: String) = synchronized(ioLock) {
        val json = vault.toJson().toString()
        val encrypted = VaultCrypto.encryptAesGcmWithKeyHex(json, vaultKey)
        atomicWriteText(preRestoreFile, encrypted)
    }

    fun peekPreRestoreSnapshot(vaultKey: String): VaultData = synchronized(ioLock) {
        if (!preRestoreFile.exists() || preRestoreFile.length() == 0L) {
            throw IllegalStateException("No pre-restore snapshot is available.")
        }
        val encrypted = preRestoreFile.readText(StandardCharsets.UTF_8)
        val decrypted = VaultCrypto.decryptAesGcmWithKeyHex(encrypted, vaultKey)
        VaultData.fromJson(JSONObject(decrypted))
    }

    fun restorePreRestoreSnapshot(vaultKey: String): VaultData = synchronized(ioLock) {
        val current = decryptVaultWithKey(vaultKey)
        val deleted = current.recentlyDeleted
        val deletedPasswordIds = deleted.filterIsInstance<DeletedVaultItem.Entry>().map { it.item.id }.toSet()
        val deletedCardIds = deleted.filterIsInstance<DeletedVaultItem.Wallet>().map { it.item.id }.toSet()
        val snapshot = peekPreRestoreSnapshot(vaultKey)

        // Preserve any item that was in trash at snapshot time and was restored to active vault before Undo,
        // while keeping items that were permanently deleted absent.
        val activePwIds = current.passwords.map { it.id }.toSet()
        val activeCardIds = current.cards.map { it.id }.toSet()
        val snapshotPwIds = snapshot.passwords.map { it.id }.toSet()
        val snapshotCardIds = snapshot.cards.map { it.id }.toSet()

        val restoredFromTrashEntries = snapshot.recentlyDeleted
            .filterIsInstance<DeletedVaultItem.Entry>()
            .filter {
                it.item.id !in deletedPasswordIds &&
                    it.item.id in activePwIds &&
                    it.item.id !in snapshotPwIds &&
                    it.trashId in current.restoredTrashIds
            }
            .map { it.item }
        val restoredFromTrashCards = snapshot.recentlyDeleted
            .filterIsInstance<DeletedVaultItem.Wallet>()
            .filter {
                it.item.id !in deletedCardIds &&
                    it.item.id in activeCardIds &&
                    it.item.id !in snapshotCardIds &&
                    it.trashId in current.restoredTrashIds
            }
            .map { it.item }

        val restoredPasswords = snapshot.passwords.filterNot { it.id in deletedPasswordIds } + restoredFromTrashEntries
        val restoredCards = snapshot.cards.filterNot { it.id in deletedCardIds } + restoredFromTrashCards
        val restoredWork = restoredFromTrashEntries.any { it.effectiveWorkspace == "Work" } ||
            restoredFromTrashCards.any { it.effectiveWorkspace == "Work" }

        val snapshotReplacedTrash = snapshot.recentlyDeleted.filter { trashed ->
            when (trashed) {
                is DeletedVaultItem.Entry -> trashed.item.id !in deletedPasswordIds &&
                    trashed.item.id !in snapshotPwIds &&
                    trashed.item.id in activePwIds &&
                    trashed.trashId !in current.restoredTrashIds
                is DeletedVaultItem.Wallet -> trashed.item.id !in deletedCardIds &&
                    trashed.item.id !in snapshotCardIds &&
                    trashed.item.id in activeCardIds &&
                    trashed.trashId !in current.restoredTrashIds
            }
        }

        val restored = snapshot.copy(
            user = current.user,
            autoBackupPassphrase = current.autoBackupPassphrase,
            passwords = restoredPasswords,
            cards = restoredCards,
            recentlyDeleted = deleted + snapshotReplacedTrash,
            restoredTrashIds = emptySet(),
            hideWorkSpace = snapshot.hideWorkSpace && !restoredWork
        )
        val reEncrypted = VaultCrypto.encryptAesGcmWithKeyHex(restored.toJson().toString(), vaultKey)
        atomicWriteText(vaultFile, reEncrypted)
        runCatching { preRestoreFile.delete() }
        runCatching { File(filesDir, "$PRE_RESTORE_SNAPSHOT_FILENAME.tmp").delete() }
        runCatching { File(filesDir, "$PRE_RESTORE_SNAPSHOT_FILENAME.bak").delete() }
        restored
    }

    fun decryptVaultWithKey(vaultKey: String): VaultData = synchronized(ioLock) {
        val bakFile = File(filesDir, "$VAULT_FILENAME.bak")
        val target = when {
            vaultFile.exists() -> vaultFile
            bakFile.exists() -> bakFile
            else -> vaultFile
        }
        val encrypted = target.readText(StandardCharsets.UTF_8)
        val decrypted = if (VaultCrypto.isAesGcmPayload(encrypted)) {
            VaultCrypto.decryptAesGcmWithKeyHex(encrypted, vaultKey)
        } else {
            VaultCrypto.decryptAesCbcWithSecretOrKeyHex(encrypted, vaultKey)
        }
        val obj = JSONObject(decrypted)
        val parsed = VaultData.fromJson(obj)
        if (target === bakFile && !vaultFile.exists()) {
            runCatching { bakFile.renameTo(vaultFile) }
        }
        parsed
    }

    fun migrateToGcmIfLegacy(vault: VaultData, vaultKey: String): Boolean = synchronized(ioLock) {
        if (!vaultFile.exists()) return@synchronized false
        val encrypted = vaultFile.readText(StandardCharsets.UTF_8)
        if (VaultCrypto.isAesGcmPayload(encrypted)) return@synchronized false
        val json = vault.toJson().toString()
        val upgraded = VaultCrypto.encryptAesGcmWithKeyHex(json, vaultKey)
        atomicWriteText(vaultFile, upgraded)
        true
    }

    companion object {
        const val VAULT_FILENAME = "vault_v1.enc"
        const val MAX_BACKUP_FILE_BYTES = 16L * 1024L * 1024L
        private const val PRE_RESTORE_SNAPSHOT_FILENAME = "vault_pre_restore.enc"
        private const val STAGED_AUTO_BACKUP_FILENAME = "auto_backup_staged.vxb"
        private const val BACKUP_VERSION_V22 = "2.2"

        /**
         * Derives distinct 256-bit encryption and HMAC subkeys from a single PBKDF2 pass
         * using domain-separated HMAC-SHA256 labels so both keys share the full 600k work factor.
         */
        private fun deriveBackupV22Keys(
            passphrase: String,
            saltHex: String,
            iterations: Int
        ): Pair<String, String> {
            val masterKeyHex = VaultCrypto.pbkdf2(passphrase, saltHex, iterations)
            val encKeyHex = VaultCrypto.hmacSha256Hex("vaultx-backup-enc-v2.2:$saltHex:$iterations", masterKeyHex)
            val hmacKeyHex = VaultCrypto.hmacSha256Hex("vaultx-backup-mac-v2.2:$saltHex:$iterations", masterKeyHex)
            return encKeyHex to hmacKeyHex
        }

        private fun constantTimeEquals(a: String, b: String): Boolean =
            MessageDigest.isEqual(
                a.toByteArray(StandardCharsets.UTF_8),
                b.toByteArray(StandardCharsets.UTF_8)
            )

        fun encryptBackupData(
            passwords: List<PasswordItem>,
            cards: List<CardItem>,
            passphrase: String,
            now: Long = System.currentTimeMillis(),
            customSpaces: List<String> = emptyList(),
            hideWorkSpace: Boolean = false,
            workspaceCustomTags: Map<String, List<String>> = emptyMap(),
            workspaceDeletedCategories: Map<String, List<String>> = emptyMap(),
            categoryOverrides: Map<String, String> = emptyMap(),
            workspaceTagOrder: Map<String, List<String>> = emptyMap()
        ): String {
            val saltHex = VaultCrypto.getRandomHex(16)
            val ivBytes = VaultCrypto.getRandomBytes(16)
            val ivHex = VaultCrypto.bytesToHex(ivBytes)
            val iterations = VaultCrypto.DEFAULT_PBKDF2_ITERATIONS

            val (derivedKeyHex, hmacKeyHex) = deriveBackupV22Keys(passphrase, saltHex, iterations)

            // Credential isolation: never serialize vault.user credentials into backups
            val sanitized = JSONObject().apply {
                put("passwords", JSONArray().apply { passwords.forEach { put(it.toJson()) } })
                put("cards", JSONArray().apply { cards.forEach { put(it.toJson()) } })
                put("customSpaces", JSONArray(customSpaces))
                put("hideWorkSpace", hideWorkSpace)
                put("workspaceCustomTags", JSONObject(workspaceCustomTags))
                put("workspaceDeletedCategories", JSONObject(workspaceDeletedCategories))
                put("categoryOverrides", JSONObject(categoryOverrides))
                put("workspaceTagOrder", JSONObject(workspaceTagOrder))
            }

            val plaintextBytes = sanitized.toString().toByteArray(StandardCharsets.UTF_8)
            val derivedKeyBytes = VaultCrypto.hexToBytes(derivedKeyHex)
            val ciphertextBase64 = try {
                val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
                cipher.init(
                    javax.crypto.Cipher.ENCRYPT_MODE,
                    javax.crypto.spec.SecretKeySpec(derivedKeyBytes, "AES"),
                    javax.crypto.spec.IvParameterSpec(ivBytes)
                )
                VaultCrypto.base64EncodeNoWrap(cipher.doFinal(plaintextBytes))
            } finally {
                plaintextBytes.fill(0)
                derivedKeyBytes.fill(0)
                ivBytes.fill(0)
            }

            val hmac = VaultCrypto.hmacSha256Hex(
                "$BACKUP_VERSION_V22:$saltHex:$iterations:$ivHex:$ciphertextBase64",
                hmacKeyHex
            )

            val result = JSONObject().apply {
                put("version", BACKUP_VERSION_V22)
                put("timestamp", now)
                put("salt", saltHex)
                put("iv", ivHex)
                put("iterations", iterations)
                put("hmacIterations", VaultCrypto.BACKUP_HMAC_ITERATIONS)
                put("ciphertext", ciphertextBase64)
                put("hmac", hmac)
            }.toString()
            check(result.toByteArray(StandardCharsets.UTF_8).size.toLong() <= MAX_BACKUP_FILE_BYTES) {
                "Backup exceeds the 16 MB size limit and cannot be exported."
            }
            return result
        }

        fun decryptBackupData(
            backupJson: String,
            passphrase: String,
            allowUnverifiedLegacy: Boolean = false
        ): BackupPayload {
            val container = JSONObject(backupJson)
            val version = container.optString("version", "")

            if (version == BACKUP_VERSION_V22) {
                val hmac = container.optString("hmac", "")
                if (hmac.isEmpty()) {
                    throw IllegalStateException("Incorrect backup password")
                }
                val saltHex = container.getString("salt")
                val ivHex = container.getString("iv")
                val ciphertext = container.getString("ciphertext")
                val iterations = container.optInt("iterations", 0)
                if (iterations < VaultCrypto.DEFAULT_PBKDF2_ITERATIONS || iterations > 1_000_000) {
                    throw IllegalStateException("Incorrect backup password")
                }

                val (derivedKeyHex, hmacKeyHex) = deriveBackupV22Keys(passphrase, saltHex, iterations)
                val expectedHmac = VaultCrypto.hmacSha256Hex(
                    "$BACKUP_VERSION_V22:$saltHex:$iterations:$ivHex:$ciphertext",
                    hmacKeyHex
                )
                if (!constantTimeEquals(hmac, expectedHmac)) {
                    throw IllegalStateException("Incorrect backup password")
                }

                val decryptedText = VaultCrypto.decryptAesCbcWithSecretOrKeyHex("$ivHex:$ciphertext", derivedKeyHex)
                return parseBackupPayload(JSONObject(decryptedText))
            }

            if (version == "2.1" || version == "2.0") {
                val hmac = container.optString("hmac", "")
                check(hmac.isNotEmpty() || (version == "2.0" && allowUnverifiedLegacy)) {
                    "This backup has no integrity signature"
                }
                val saltHex = container.getString("salt")
                val ivHex = container.getString("iv")
                val ciphertext = container.getString("ciphertext")
                val parsedIters = container.optInt("iterations", 0)
                val iterations = if (parsedIters > 0) parsedIters else VaultCrypto.LEGACY_BACKUP_PBKDF2_ITERATIONS
                if (iterations < 10_000 || iterations > 1_000_000) {
                    throw IllegalStateException("Incorrect backup password")
                }

                if (hmac.isNotEmpty()) {
                    val parsedHmacIters = container.optInt("hmacIterations", 0)
                    val hmacIterations = when {
                        parsedHmacIters >= VaultCrypto.LEGACY_BACKUP_HMAC_ITERATIONS && parsedHmacIters <= 1_000_000 -> parsedHmacIters
                        iterations >= VaultCrypto.DEFAULT_PBKDF2_ITERATIONS -> VaultCrypto.BACKUP_HMAC_ITERATIONS
                        else -> VaultCrypto.LEGACY_BACKUP_HMAC_ITERATIONS
                    }
                    val hmacKeyHex = VaultCrypto.pbkdf2(passphrase, saltHex, hmacIterations)
                    val boundHmac = VaultCrypto.hmacSha256Hex("$version:$saltHex:$iterations:$ivHex:$ciphertext", hmacKeyHex)
                    val legacyHmac = VaultCrypto.hmacSha256Hex("$ciphertext$ivHex", hmacKeyHex)
                    if (!constantTimeEquals(hmac, boundHmac) && !constantTimeEquals(hmac, legacyHmac)) {
                        throw IllegalStateException("Incorrect backup password")
                    }
                }

                val derivedKeyHex = VaultCrypto.pbkdf2(passphrase, saltHex, iterations)
                val decryptedText = VaultCrypto.decryptAesCbcWithSecretOrKeyHex("$ivHex:$ciphertext", derivedKeyHex)
                return parseBackupPayload(JSONObject(decryptedText))
            }

            throw IllegalStateException("Unrecognized backup format")
        }

        private fun parseBackupPayload(parsed: JSONObject): BackupPayload = BackupPayload(
            passwords = VaultData.parsePasswordArray(parsed.optJSONArray("passwords")),
            cards = VaultData.parseCardArray(parsed.optJSONArray("cards")),
            customSpaces = parsed.optJSONArray("customSpaces")?.let(VaultData::parseStringArray),
            hideWorkSpace = if (parsed.has("hideWorkSpace") && !parsed.isNull("hideWorkSpace")) parsed.optBoolean("hideWorkSpace") else null,
            workspaceCustomTags = parsed.optJSONObject("workspaceCustomTags")?.let(VaultData::parseStringListMap),
            workspaceDeletedCategories = parsed.optJSONObject("workspaceDeletedCategories")?.let(VaultData::parseStringListMap),
            categoryOverrides = parsed.optJSONObject("categoryOverrides")?.let { overrides ->
                buildMap {
                    val keys = overrides.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (!overrides.isNull(k)) {
                            put(k, overrides.optString(k, ""))
                        }
                    }
                }
            },
            workspaceTagOrder = parsed.optJSONObject("workspaceTagOrder")?.let(VaultData::parseStringListMap)
        )
    }
}
