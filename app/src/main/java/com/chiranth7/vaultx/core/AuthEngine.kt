package com.chiranth7.vaultx.core

import org.json.JSONArray
import org.json.JSONObject

data class VaultMeta(
    val email: String? = null,
    val phone: String? = null,
    val passwordHash: String,
    val passwordSaltHex: String? = null
)

sealed interface AuthVerificationResult {
    data class Success(val vaultKey: String) : AuthVerificationResult
    data class Failed(
        val lockout: LockoutState,
        val lockedOutNow: Boolean,
        val message: String
    ) : AuthVerificationResult
    data class LockedOut(
        val lockout: LockoutState,
        val message: String
    ) : AuthVerificationResult
}

class AuthEngine(
    private val store: KeyValueStore,
    private val monotonicClockMs: () -> Long? = {
        runCatching { android.os.SystemClock.elapsedRealtime() }.getOrNull()
    },
    private val bootCountProvider: () -> Int? = { null }
) {
    private val lockoutLock = Any()

    fun generateVaultKey(): String = VaultCrypto.getRandomHex(32)

    fun generateRecoveryKey(): String {
        val bytes = VaultCrypto.getRandomBytes(24)
        return try {
            val sb = StringBuilder(29)
            for (i in bytes.indices) {
                if (i > 0 && i % 4 == 0) sb.append('-')
                sb.append(RECOVERY_ALPHABET[bytes[i].toInt() and 0x1F])
            }
            sb.toString()
        } finally {
            bytes.fill(0)
        }
    }

    fun saveMeta(meta: VaultMeta) {
        val obj = JSONObject().apply {
            meta.email?.let { put("email", it) }
            meta.phone?.let { put("phone", it) }
            put("passwordHash", meta.passwordHash)
            meta.passwordSaltHex?.let { put("passwordSaltHex", it) }
        }
        store.setItemCommitted(KEY_META, obj.toString())
    }

    fun loadMeta(): VaultMeta? {
        val raw = store.getItem(KEY_META) ?: return null
        return try {
            val obj = JSONObject(raw)
            val hash = obj.optString("passwordHash", "")
            if (hash.isEmpty()) return null
            VaultMeta(
                email = obj.optString("email", "").takeIf { it.isNotEmpty() && !obj.isNull("email") },
                phone = obj.optString("phone", "").takeIf { it.isNotEmpty() && !obj.isNull("phone") },
                passwordHash = hash,
                passwordSaltHex = obj.optString("passwordSaltHex", "").takeIf { it.isNotEmpty() && !obj.isNull("passwordSaltHex") }
            )
        } catch (_: Exception) {
            null
        }
    }

    fun hasPasswordUnlock(): Boolean = store.getItem(KEY_WRAP_PASSWORD) != null

    fun hasRecovery(): Boolean = store.getItem(KEY_WRAP_RECOVERY) != null

    fun savePasswordWrap(
        vaultKey: String,
        password: String,
        preserveWhitespace: Boolean = true
    ) {
        val saltHex = VaultCrypto.getRandomHex(16)
        val derived = VaultCrypto.pbkdf2(password, saltHex, VaultCrypto.DEFAULT_PBKDF2_ITERATIONS)
        val wrapped = VaultCrypto.aesWrap(vaultKey, derived)
        val obj = JSONObject()
            .put("saltHex", saltHex)
            .put("wrappedKey", wrapped)
            .put("iterations", VaultCrypto.DEFAULT_PBKDF2_ITERATIONS)
            .put("preserveWhitespace", preserveWhitespace)
        store.setItemCommitted(KEY_WRAP_PASSWORD, obj.toString())
    }

    fun verifyAndUnwrapWithPassword(
        password: String,
        maxAttempts: Int = 5,
        lockoutDurationMs: Long = DEFAULT_LOCKOUT_MS
    ): AuthVerificationResult {
        val lockout = getLockoutState()
        if (lockout.lockedUntil > System.currentTimeMillis()) {
            return AuthVerificationResult.LockedOut(
                lockout = lockout,
                message = "Account locked due to too many failed attempts"
            )
        }

        val raw = store.getItem(KEY_WRAP_PASSWORD)
            ?: throw IllegalStateException("Password unlock not configured")
        val obj = JSONObject(raw)
        val saltHex = obj.getString("saltHex")
        val wrappedKey = obj.getString("wrappedKey")
        val storedIterations = if (obj.has("iterations") && !obj.isNull("iterations")) obj.optInt("iterations", 0) else 0
        val iterations = if (storedIterations > 0) storedIterations else VaultCrypto.LEGACY_PBKDF2_ITERATIONS
        val preserveWhitespace = obj.optBoolean("preserveWhitespace", false)

        val candidates = if (preserveWhitespace) {
            listOf(password)
        } else {
            val trimmed = password.trim()
            if (trimmed == password) listOf(password) else listOf(password, trimmed)
        }

        var vaultKey: String? = null
        var matchedCandidate: String? = null
        for (candidate in candidates) {
            val derived = VaultCrypto.pbkdf2(candidate, saltHex, iterations)
            vaultKey = runCatching { VaultCrypto.aesUnwrap(wrappedKey, derived) }.getOrNull()
            if (vaultKey == null && storedIterations == 0) {
                val modernDerived = VaultCrypto.pbkdf2(candidate, saltHex, VaultCrypto.DEFAULT_PBKDF2_ITERATIONS)
                vaultKey = runCatching { VaultCrypto.aesUnwrap(wrappedKey, modernDerived) }.getOrNull()
            }
            if (vaultKey != null) {
                matchedCandidate = candidate
                break
            }
        }

        val resolved = vaultKey ?: run {
            val next = recordFailedAttempt(maxAttempts, lockoutDurationMs)
            val nowLocked = next.lockedUntil > System.currentTimeMillis()
            return AuthVerificationResult.Failed(
                lockout = next,
                lockedOutNow = nowLocked,
                message = if (nowLocked) {
                    "Too many failed attempts. Try again in ${((next.lockedUntil - System.currentTimeMillis()) / 1000L).coerceAtLeast(1)}s."
                } else {
                    "Incorrect password"
                }
            )
        }

        clearLockoutState()
        if (storedIterations < VaultCrypto.DEFAULT_PBKDF2_ITERATIONS || !VaultCrypto.isAesGcmPayload(wrappedKey)) {
            runCatching {
                savePasswordWrap(
                    vaultKey = resolved,
                    password = matchedCandidate ?: password,
                    preserveWhitespace = preserveWhitespace
                )
            }
        }
        return AuthVerificationResult.Success(resolved)
    }

    fun unwrapWithPassword(password: String): String {
        return when (val res = verifyAndUnwrapWithPassword(password)) {
            is AuthVerificationResult.Success -> res.vaultKey
            is AuthVerificationResult.LockedOut -> throw IllegalStateException(res.message)
            is AuthVerificationResult.Failed -> throw IllegalStateException("Incorrect password")
        }
    }

    private fun normalizeAnswers(answers: List<String>): String =
        answers.joinToString("|") { it.trim().lowercase().replace(Regex("\\s+"), "") }

    private fun normalizeAnswersLegacy(answers: List<String>): String =
        answers.joinToString("|") { it.trim().lowercase() }

    fun saveRecoveryWrap(vaultKey: String, questions: List<String>, answers: List<String>) {
        require(questions.size == answers.size) { "Invalid recovery setup" }
        val saltHex = VaultCrypto.getRandomHex(16)
        val secret = if (questions.firstOrNull() == RECOVERY_KEY_PROMPT) {
            normalizeRecoveryKeyInput(answers.firstOrNull().orEmpty())
        } else {
            normalizeAnswers(answers)
        }
        val derived = VaultCrypto.pbkdf2(secret, saltHex, VaultCrypto.DEFAULT_PBKDF2_ITERATIONS)
        val wrapped = VaultCrypto.aesWrap(vaultKey, derived)
        val obj = JSONObject()
            .put("questions", JSONArray().apply { questions.forEach { put(it) } })
            .put("saltHex", saltHex)
            .put("wrappedKey", wrapped)
            .put("iterations", VaultCrypto.DEFAULT_PBKDF2_ITERATIONS)
        store.setItemCommitted(KEY_WRAP_RECOVERY, obj.toString())
    }

    fun loadRecoveryQuestions(): List<String>? {
        val raw = store.getItem(KEY_WRAP_RECOVERY) ?: return null
        return try {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("questions") ?: return null
            buildList {
                for (i in 0 until arr.length()) {
                    add(arr.optString(i, ""))
                }
            }.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    fun verifyAndUnwrapWithRecovery(
        answers: List<String>,
        maxAttempts: Int = 5,
        lockoutDurationMs: Long = DEFAULT_LOCKOUT_MS
    ): AuthVerificationResult {
        val lockout = getLockoutState()
        if (lockout.lockedUntil > System.currentTimeMillis()) {
            return AuthVerificationResult.LockedOut(
                lockout = lockout,
                message = "Account locked due to too many failed attempts"
            )
        }

        val raw = store.getItem(KEY_WRAP_RECOVERY)
            ?: throw IllegalStateException("Recovery not configured")
        val obj = JSONObject(raw)
        val arr = obj.optJSONArray("questions")
        val questions = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) add(arr.optString(i, ""))
            }
        }
        val saltHex = obj.getString("saltHex")
        val wrappedKey = obj.getString("wrappedKey")
        val storedIterations = if (obj.has("iterations") && !obj.isNull("iterations")) obj.optInt("iterations", 0) else 0
        val iterations = if (storedIterations > 0) storedIterations else VaultCrypto.LEGACY_PBKDF2_ITERATIONS

        fun tryUnwrapWithSecret(secret: String): String? {
            val d1 = VaultCrypto.pbkdf2(secret, saltHex, iterations)
            val r1 = runCatching { VaultCrypto.aesUnwrap(wrappedKey, d1) }.getOrNull()
            if (r1 != null) return r1
            if (storedIterations == 0) {
                val d2 = VaultCrypto.pbkdf2(secret, saltHex, VaultCrypto.DEFAULT_PBKDF2_ITERATIONS)
                return runCatching { VaultCrypto.aesUnwrap(wrappedKey, d2) }.getOrNull()
            }
            return null
        }

        val isRecoveryKey = questions.firstOrNull() == RECOVERY_KEY_PROMPT
        val candidates = if (isRecoveryKey) {
            listOf(normalizeRecoveryKeyInput(answers.firstOrNull().orEmpty()))
        } else {
            listOf(normalizeAnswers(answers), normalizeAnswersLegacy(answers)).distinct()
        }
        val vaultKey = candidates.firstNotNullOfOrNull { tryUnwrapWithSecret(it) }
            ?: run {
                val next = recordFailedAttempt(maxAttempts, lockoutDurationMs)
                val nowLocked = next.lockedUntil > System.currentTimeMillis()
                return AuthVerificationResult.Failed(
                    lockout = next,
                    lockedOutNow = nowLocked,
                    message = if (nowLocked) {
                        "Too many failed attempts. Try again in ${((next.lockedUntil - System.currentTimeMillis()) / 1000L).coerceAtLeast(1)}s."
                    } else if (isRecoveryKey) {
                        "Incorrect recovery key"
                    } else {
                        "Incorrect answer"
                    }
                )
            }

        clearLockoutState()
        if (storedIterations < VaultCrypto.DEFAULT_PBKDF2_ITERATIONS || !VaultCrypto.isAesGcmPayload(wrappedKey)) {
            runCatching { saveRecoveryWrap(vaultKey, questions, answers) }
        }
        return AuthVerificationResult.Success(vaultKey)
    }

    fun unwrapWithRecovery(answers: List<String>): String {
        val raw = store.getItem(KEY_WRAP_RECOVERY)
        val isRecoveryKey = runCatching {
            raw?.let { JSONObject(it).optJSONArray("questions")?.optString(0) == RECOVERY_KEY_PROMPT } == true
        }.getOrDefault(false)
        return when (val res = verifyAndUnwrapWithRecovery(answers)) {
            is AuthVerificationResult.Success -> res.vaultKey
            is AuthVerificationResult.LockedOut -> throw IllegalStateException(res.message)
            is AuthVerificationResult.Failed -> throw IllegalStateException(
                if (isRecoveryKey) "Incorrect recovery key" else "Incorrect answer"
            )
        }
    }

    private fun normalizeRecoveryKeyInput(raw: String): String =
        raw.trim().lowercase().replace("-", "").replace(Regex("\\s+"), "")

    fun isBiometricEnabled(): Boolean = store.getItem(KEY_BIO_ENABLED) == "1"

    fun setBiometricEnabled(enabled: Boolean) {
        store.setItemCommitted(KEY_BIO_ENABLED, if (enabled) "1" else "0")
    }

    fun disableBiometric() {
        setBiometricEnabled(false)
        runCatching { store.deleteItemCommitted(KEY_BIO_KEY) }
    }

    fun clearAllSecure() {
        store.clearVaultAuthItems()
    }

    private fun writeLockoutRecord(
        failedAttempts: Int,
        lockedUntil: Long,
        lockedElapsedUntil: Long,
        lockoutDurationMs: Long,
        bootCount: Int,
        rearmedForBoot: Boolean
    ) {
        store.setItemCommitted(
            KEY_LOCKOUT,
            JSONObject()
                .put("failedAttempts", failedAttempts)
                .put("lockedUntil", lockedUntil)
                .put("lockedElapsedUntil", lockedElapsedUntil)
                .put("lockoutDurationMs", lockoutDurationMs)
                .put("bootCount", bootCount)
                .put("rearmedForBoot", rearmedForBoot)
                .toString()
        )
    }

    private fun persistRecoveredLockout(nowWall: Long): LockoutState {
        val currentBoot = bootCountProvider() ?: UNKNOWN_BOOT_COUNT
        val nowElapsed = monotonicClockMs()
        val lockedUntil = nowWall + DEFAULT_LOCKOUT_MS
        val lockedElapsedUntil = nowElapsed?.let { it + DEFAULT_LOCKOUT_MS } ?: 0L
        runCatching {
            writeLockoutRecord(
                failedAttempts = 0,
                lockedUntil = lockedUntil,
                lockedElapsedUntil = lockedElapsedUntil,
                lockoutDurationMs = DEFAULT_LOCKOUT_MS,
                bootCount = currentBoot,
                rearmedForBoot = true
            )
        }
        return LockoutState(failedAttempts = 0, lockedUntil = lockedUntil)
    }

    fun getLockoutState(): LockoutState = synchronized(lockoutLock) {
        val raw = store.getItem(KEY_LOCKOUT)
        val nowWall = System.currentTimeMillis()
        if (raw == null) {
            return@synchronized if (store.hasStoredItem(KEY_LOCKOUT)) {
                persistRecoveredLockout(nowWall)
            } else {
                LockoutState()
            }
        }
        return@synchronized try {
            val obj = JSONObject(raw)
            val failed = obj.optInt("failedAttempts", 0).coerceAtLeast(0)
            val wallLockedUntil = obj.optLong("lockedUntil", 0L)
            val elapsedLockedUntil = obj.optLong("lockedElapsedUntil", 0L)
            val maxDuration = obj.optLong("lockoutDurationMs", DEFAULT_LOCKOUT_MS)
                .coerceIn(1_000L, MAX_LOCKOUT_DURATION_MS)
            val storedBoot = obj.optInt("bootCount", UNKNOWN_BOOT_COUNT)
            val rearmedForBoot = obj.optBoolean("rearmedForBoot", false)
            val currentBoot = bootCountProvider()
            val nowElapsed = monotonicClockMs()

            val effectiveLockedUntil = when {
                nowElapsed != null && elapsedLockedUntil > 0L -> {
                    val bootMismatch = when {
                        currentBoot != null && currentBoot > 0 -> storedBoot != currentBoot
                        else -> storedBoot > 0 || !rearmedForBoot && (elapsedLockedUntil - nowElapsed) > maxDuration
                    }
                    if (bootMismatch) {
                        val rearmedUntilWall = nowWall + maxDuration
                        val rearmedUntilElapsed = nowElapsed + maxDuration
                        runCatching {
                            writeLockoutRecord(
                                failedAttempts = failed,
                                lockedUntil = rearmedUntilWall,
                                lockedElapsedUntil = rearmedUntilElapsed,
                                lockoutDurationMs = maxDuration,
                                bootCount = currentBoot ?: UNKNOWN_BOOT_COUNT,
                                rearmedForBoot = true
                            )
                        }
                        rearmedUntilWall
                    } else {
                        val remaining = elapsedLockedUntil - nowElapsed
                        when {
                            remaining in 1L..maxDuration -> nowWall + remaining
                            remaining > maxDuration -> {
                                val rearmedUntilWall = nowWall + maxDuration
                                val rearmedUntilElapsed = nowElapsed + maxDuration
                                runCatching {
                                    writeLockoutRecord(
                                        failedAttempts = failed,
                                        lockedUntil = rearmedUntilWall,
                                        lockedElapsedUntil = rearmedUntilElapsed,
                                        lockoutDurationMs = maxDuration,
                                        bootCount = currentBoot ?: UNKNOWN_BOOT_COUNT,
                                        rearmedForBoot = true
                                    )
                                }
                                rearmedUntilWall
                            }
                            else -> 0L
                        }
                    }
                }
                else -> wallLockedUntil.coerceAtMost(nowWall + maxDuration).takeIf { it > nowWall } ?: 0L
            }
            LockoutState(
                failedAttempts = failed,
                lockedUntil = effectiveLockedUntil
            )
        } catch (_: Exception) {
            persistRecoveredLockout(nowWall)
        }
    }

    fun recordFailedAttempt(maxAttempts: Int = 5, lockoutDurationMs: Long = DEFAULT_LOCKOUT_MS): LockoutState =
        synchronized(lockoutLock) {
            val current = getLockoutState()
            val nowWall = System.currentTimeMillis()
            if (current.lockedUntil > nowWall) {
                return@synchronized current
            }
            val boundedDuration = lockoutDurationMs.coerceIn(1_000L, MAX_LOCKOUT_DURATION_MS)
            var attempts = current.failedAttempts + 1
            var lockedUntil = 0L
            var lockedElapsedUntil = 0L
            val currentBoot = bootCountProvider() ?: UNKNOWN_BOOT_COUNT
            if (attempts >= maxAttempts) {
                lockedUntil = nowWall + boundedDuration
                lockedElapsedUntil = monotonicClockMs()?.let { it + boundedDuration } ?: 0L
                attempts = 0
            }
            val next = LockoutState(failedAttempts = attempts, lockedUntil = lockedUntil)
            runCatching {
                writeLockoutRecord(
                    failedAttempts = next.failedAttempts,
                    lockedUntil = next.lockedUntil,
                    lockedElapsedUntil = lockedElapsedUntil,
                    lockoutDurationMs = boundedDuration,
                    bootCount = currentBoot,
                    rearmedForBoot = false
                )
            }
            next
        }

    fun clearLockoutState() = synchronized(lockoutLock) {
        runCatching { store.deleteItemCommitted(KEY_LOCKOUT) }
        Unit
    }

    fun isLockOnBackgroundEnabled(): Boolean {
        val v = store.getItem(KEY_LOCK_ON_BACKGROUND)
        return if (v == null) true else (v == "1" || v == "true")
    }

    fun setLockOnBackgroundEnabled(enabled: Boolean) {
        runCatching { store.setItem(KEY_LOCK_ON_BACKGROUND, if (enabled) "1" else "0") }
    }

    fun isSelectWorkspaceOnLoginEnabled(): Boolean {
        val v = store.getItem(KEY_SELECT_WORKSPACE_ON_LOGIN)
        return v == "1" || v == "true"
    }

    fun setSelectWorkspaceOnLoginEnabled(enabled: Boolean) {
        runCatching { store.setItem(KEY_SELECT_WORKSPACE_ON_LOGIN, if (enabled) "1" else "0") }
    }

    companion object {
        private const val DEFAULT_LOCKOUT_MS = 30_000L
        private const val MAX_LOCKOUT_DURATION_MS = 24L * 60L * 60L * 1000L
        private const val UNKNOWN_BOOT_COUNT = -1
        private const val RECOVERY_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
        const val RECOVERY_KEY_PROMPT = "VaultX Recovery Key"
        const val KEY_META = "vault_meta_v1"
        const val KEY_WRAP_PASSWORD = "vault_wrap_password_v1"
        const val KEY_WRAP_PIN = "vault_wrap_pin_v1"
        const val KEY_WRAP_RECOVERY = "vault_wrap_recovery_v1"
        const val KEY_BIO_KEY = "vault_key_bio_v1"
        const val KEY_BIO_ENABLED = "vault_bio_enabled_v1"
        const val KEY_LOCKOUT = "vaultx_lockout_state_v1"
        const val KEY_SELECT_WORKSPACE_ON_LOGIN = "vaultx_select_workspace_on_login"
        const val KEY_LOCK_ON_BACKGROUND = "vaultx_lock_on_background"
    }
}
