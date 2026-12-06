package com.chiranth7.vaultx

import android.content.Context
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import com.chiranth7.vaultx.core.AuthEngine
import com.chiranth7.vaultx.core.AuthVerificationResult
import com.chiranth7.vaultx.core.AutoBackupFrequency
import com.chiranth7.vaultx.core.AutoBackupManager
import com.chiranth7.vaultx.core.AutoBackupResult
import com.chiranth7.vaultx.core.AutoBackupStageResult
import com.chiranth7.vaultx.core.AutoBackupTrigger
import com.chiranth7.vaultx.core.CardItem
import com.chiranth7.vaultx.core.CsvImporter
import com.chiranth7.vaultx.core.KeyValueStore
import com.chiranth7.vaultx.core.OtpAuthParseResult
import com.chiranth7.vaultx.core.PasswordItem
import com.chiranth7.vaultx.core.PasswordStrength
import com.chiranth7.vaultx.core.RepositoryStagedBackupStore
import com.chiranth7.vaultx.core.SafStorageAdapter
import com.chiranth7.vaultx.core.SecureKeyValueStore
import com.chiranth7.vaultx.core.StagedBackupStore
import com.chiranth7.vaultx.core.TotpEngine
import com.chiranth7.vaultx.core.VaultData
import com.chiranth7.vaultx.core.VaultMeta
import com.chiranth7.vaultx.core.VaultPreferences
import com.chiranth7.vaultx.core.VaultRepository
import com.chiranth7.vaultx.core.VaultUser
import com.chiranth7.vaultx.ui.DocumentPickResultEvent
import com.chiranth7.vaultx.ui.PlatformHostActions
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultAppController.ChangePasswordOutcome
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.applyNoPersonalizedLearningImeOptions
import com.chiranth7.vaultx.ui.components.isObscuredFlags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher

class SecurityRemediationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class InMemoryStore : KeyValueStore {
        val map = linkedMapOf<String, String>()
        override fun getItem(key: String): String? = synchronized(map) { map[key] }
        override fun setItem(key: String, value: String) {
            synchronized(map) { map[key] = value }
        }
        override fun deleteItem(key: String) {
            synchronized(map) { map.remove(key) }
        }
        override fun clearVaultAuthItems() {
            synchronized(map) {
                listOf(
                    AuthEngine.KEY_META,
                    AuthEngine.KEY_WRAP_PASSWORD,
                    AuthEngine.KEY_WRAP_PIN,
                    AuthEngine.KEY_WRAP_RECOVERY,
                    AuthEngine.KEY_BIO_KEY,
                    AuthEngine.KEY_BIO_ENABLED,
                    AuthEngine.KEY_LOCKOUT,
                    "vaultx_auto_backup_password",
                    "vaultx_auto_backup_has_password"
                ).forEach { map.remove(it) }
            }
        }
    }

    private class FakeSafStorage : SafStorageAdapter {
        val files = linkedMapOf<String, String>()
        var failNextWrite = false
        var failDeletes = false

        override fun writeSingleBackupFile(
            treeUri: String,
            existingFileUri: String?,
            fileName: String,
            mimeType: String,
            contents: String
        ): String {
            if (failNextWrite) {
                failNextWrite = false
                throw java.io.IOException("Simulated SAF failure")
            }
            val uri = existingFileUri ?: "$treeUri/$fileName"
            synchronized(files) { files[uri] = contents }
            return uri
        }

        override fun deleteFile(fileUri: String) {
            if (!failDeletes) {
                synchronized(files) { files.remove(fileUri) }
            }
        }
    }

    private fun stubSecureStore(): SecureKeyValueStore {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val field = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = field.get(null)
        val allocate = unsafeClass.getMethod("allocateInstance", Class::class.java)
        return allocate.invoke(unsafe, SecureKeyValueStore::class.java) as SecureKeyValueStore
    }

    private fun noOpHost(): PlatformHostActions = object : PlatformHostActions {
        override fun hasBiometricHardware(): Boolean = true
        override fun authenticateWithBiometrics(
            title: String,
            subtitle: String,
            cipher: Cipher,
            onSuccess: (Cipher) -> Unit,
            onError: (message: String, cancelledOrBusy: Boolean) -> Unit
        ) = Unit
        override fun launchQrScanner(requestId: Long, targetTag: String, sessionEpoch: Long, blockScreenshots: Boolean) = Unit
        override fun launchOpenDocument(requestId: Long, purposeTag: String, sessionEpoch: Long) = Unit
        override fun launchOpenDocumentTree(requestId: Long, purposeTag: String, sessionEpoch: Long) = Unit
        override fun launchShareText(requestId: Long, sessionEpoch: Long, text: String): Boolean = true
        override fun launchCreateBackupDocument(requestId: Long, sessionEpoch: Long, fileName: String, content: String) = Unit
        override fun openExternalUrl(url: String): Boolean = true
        override fun openAppSettings(): Boolean = true
        override fun applyScreenshotSecurity(block: Boolean) = Unit
        override fun copyWithAutoClear(text: String) = Unit
        override fun onWindowFocusGained() = Unit
        override fun clearExportCacheAndPermissions() = Unit
    }

    @Test
    fun passphraseMinimumIs15AndWhitespacePreservationRespectsVersion() {
        assertFalse(PasswordStrength.isValidNewMasterPassword("14-char-pass!!"))
        assertFalse(PasswordStrength.isValidNewBackupPassphrase("14-char-pass!!"))
        assertTrue(PasswordStrength.isValidNewMasterPassword("orchard-amber-15"))
        assertTrue(PasswordStrength.isValidNewBackupPassphrase("orchard-amber-15"))

        val store = InMemoryStore()
        val auth = AuthEngine(store)
        val vk = auth.generateVaultKey()

        // New-style wrap preserves trailing/leading whitespace strictly
        auth.savePasswordWrap(vk, "orchard-amber-15 ", preserveWhitespace = true)
        assertTrue(auth.verifyAndUnwrapWithPassword("orchard-amber-15 ") is AuthVerificationResult.Success)
        assertTrue(auth.verifyAndUnwrapWithPassword("orchard-amber-15") is AuthVerificationResult.Failed)

        // Legacy wrap still unlocks when extra spaces are trimmed
        auth.clearLockoutState()
        auth.savePasswordWrap(vk, "orchard-amber-15", preserveWhitespace = false)
        assertEquals(vk, auth.unwrapWithPassword(" orchard-amber-15 "))
    }

    @Test
    fun authEnginePersistsBootCountAndRearmsCooldownOnceAfterReboot() {
        val store = InMemoryStore()
        val elapsedMs = AtomicLong(10_000L)
        val bootCount = AtomicInteger(42)
        val auth = AuthEngine(
            store = store,
            monotonicClockMs = { elapsedMs.get() },
            bootCountProvider = { bootCount.get() }
        )
        val vk = auth.generateVaultKey()
        auth.saveMeta(VaultMeta(email = "user@vaultx.test", passwordHash = "h", passwordSaltHex = "s"))
        auth.savePasswordWrap(vk, "correct-master-15", preserveWhitespace = true)

        repeat(4) {
            val r = auth.verifyAndUnwrapWithPassword("wrong-password-15")
            assertTrue(r is AuthVerificationResult.Failed && !r.lockedOutNow)
        }
        val fifth = auth.verifyAndUnwrapWithPassword("wrong-password-15")
        assertTrue(fifth is AuthVerificationResult.Failed && fifth.lockedOutNow)
        assertTrue(auth.getLockoutState().lockedUntil > 0L)

        // Simulate device reboot: boot count increments and elapsedRealtime resets near zero
        bootCount.set(43)
        elapsedMs.set(500L)
        val rearmed = auth.getLockoutState()
        assertTrue(rearmed.lockedUntil > 0L)

        // Subsequent polls on boot 43 must NOT keep extending the deadline
        elapsedMs.addAndGet(10_000L)
        val stillLocked = auth.getLockoutState()
        assertTrue(stillLocked.lockedUntil > 0L)

        // Once cooldown elapses on boot 43, lockout clears cleanly
        elapsedMs.addAndGet(25_000L)
        val unlockedNow = auth.getLockoutState()
        assertEquals(0L, unlockedNow.lockedUntil)
        assertEquals(0, unlockedNow.failedAttempts)
    }

    @Test
    fun backupExportOmitsAutoBackupPassphraseAndMigratesOnFirstUnlock() {
        val dir = tempFolder.newFolder()
        val repo = VaultRepository(dir)
        val store = InMemoryStore()
        val saf = FakeSafStorage()
        val mgr = AutoBackupManager(store, saf, RepositoryStagedBackupStore(repo))
        val auth = AuthEngine(store)
        val prefs = VaultPreferences(store)
        val vk = auth.generateVaultKey()

        // Seed legacy plaintext auto-backup passphrase in store
        store.setItem("vaultx_auto_backup_enabled", "1")
        store.setItem("vaultx_auto_backup_dir_uri", "content://tree/Backups")
        store.setItem("vaultx_auto_backup_password", "legacy-backup-passphrase")

        val initialVault = VaultData(
            user = VaultUser(email = "owner@vaultx.test", passwordHash = "h", passwordSaltHex = "s"),
            passwords = listOf(PasswordItem(service = "GitHub", username = "octo", password = "secret"))
        )
        repo.saveVault(initialVault, vk)

        // Verify local VaultData preserves vault-only autoBackupPassphrase while .vxb export omits it
        val withSecret = initialVault.copy(autoBackupPassphrase = "vault-only-passphrase")
        val exported = VaultRepository.encryptBackupData(
            passwords = withSecret.passwords,
            cards = withSecret.cards,
            passphrase = "export-passphrase-15"
        )
        val restored = VaultRepository.decryptBackupData(exported, "export-passphrase-15")
        val reserialized = VaultData(
            user = VaultUser(email = "", passwordHash = "", passwordSaltHex = ""),
            passwords = restored.passwords,
            cards = restored.cards
        ).toJson()
        assertFalse(reserialized.has("autoBackupPassphrase"))

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = VaultAppController(
                secureStore = stubSecureStore(),
                auth = auth,
                repo = repo,
                prefs = prefs,
                autoBackup = mgr,
                scope = scope,
                host = noOpHost(),
                scheduleStagedPublish = {},
                mainDispatcher = Dispatchers.Unconfined
            )
            controller.unlock(initialVault, vk)

            // Wait briefly for IO migration coroutine
            val deadline = System.currentTimeMillis() + 3_000L
            while (mgr.getLegacyPassphrase() != null && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            assertNull(mgr.getLegacyPassphrase())
            assertTrue(mgr.getConfig().hasPassword)
            assertEquals("legacy-backup-passphrase", controller.vault?.autoBackupPassphrase)

            val reloaded = repo.decryptVaultWithKey(vk)
            assertEquals("legacy-backup-passphrase", reloaded.autoBackupPassphrase)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun stagedAutoBackupPublishesAfterImmediateLockAndRetainsOnSafFailure() = runBlocking {
        val dir = tempFolder.newFolder()
        val repo = VaultRepository(dir)
        val store = InMemoryStore()
        val saf = FakeSafStorage()
        val mgr = AutoBackupManager(store, saf, RepositoryStagedBackupStore(repo))
        val auth = AuthEngine(store)
        val prefs = VaultPreferences(store)
        val vk = auth.generateVaultKey()
        val scheduledDelays = mutableListOf<Long>()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = VaultAppController(
                secureStore = stubSecureStore(),
                auth = auth,
                repo = repo,
                prefs = prefs,
                autoBackup = mgr,
                scope = scope,
                host = noOpHost(),
                scheduleStagedPublish = { d -> scheduledDelays += d },
                mainDispatcher = Dispatchers.Unconfined
            )

            mgr.setDirectoryUri("content://tree/Sync")
            mgr.updatePassphraseConfiguredStatus(true)
            mgr.setFrequency(AutoBackupFrequency.ON_CHANGE)
            mgr.setEnabled(true)

            val startVault = VaultData(
                user = VaultUser(email = "u@vaultx.test", passwordHash = "h", passwordSaltHex = "s"),
                autoBackupPassphrase = "backup-passphrase-15"
            )
            repo.saveVault(startVault, vk)
            controller.unlock(startVault, vk)

            val mutated = controller.mutateVault { v ->
                v.copy(passwords = listOf(PasswordItem(service = "Proton", username = "u", password = "pw")))
            }
            assertTrue(mutated.isSuccess)
            // Ciphertext was already encrypted and staged before mutateVault returned!
            assertTrue(mgr.getConfig().hasStagedBackup)
            assertEquals(listOf(0L, 1_500L), scheduledDelays)

            // User immediately locks the vault before SAF publish runs
            controller.lock(navigateToLogin = true)
            assertFalse(controller.unlocked)

            // Simulate SAF transient failure: staged ciphertext must remain retained
            saf.failNextWrite = true
            val failedPublish = mgr.publishStagedBackup()
            assertTrue(failedPublish is AutoBackupResult.Failed)
            assertTrue(mgr.getConfig().hasStagedBackup)

            // Retry publish without unlocking vault: succeeds and decrypts cleanly
            val okPublish = mgr.publishStagedBackup()
            assertTrue(okPublish is AutoBackupResult.Written)
            assertFalse(mgr.getConfig().hasStagedBackup)
            val decrypted = VaultRepository.decryptBackupData(saf.files.values.single(), "backup-passphrase-15")
            assertEquals("Proton", decrypted.passwords.single().service)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun autoBackupStateLockConcurrentStressHasNoDeadlock() = runBlocking {
        val dir = tempFolder.newFolder()
        val repo = VaultRepository(dir)
        val mgr = AutoBackupManager(InMemoryStore(), FakeSafStorage(), RepositoryStagedBackupStore(repo))
        mgr.setDirectoryUri("content://tree/Stress")
        mgr.setPassword("stress-test-pass-15")
        mgr.setFrequency(AutoBackupFrequency.ON_CHANGE)
        mgr.setEnabled(true)

        val latch = CountDownLatch(2)
        val t1 = Thread {
            repeat(50) {
                mgr.markPendingChange()
                mgr.getConfig()
            }
            latch.countDown()
        }
        val t2 = Thread {
            runBlocking {
                repeat(10) { i ->
                    val res = mgr.stageBackup(
                        passwordsSnapshot = listOf(PasswordItem(service = "S$i", username = "u", password = "p")),
                        cardsSnapshot = emptyList(),
                        trigger = AutoBackupTrigger.MANUAL,
                        passphrase = "stress-test-pass-15"
                    )
                    if (res is AutoBackupStageResult.Staged) {
                        mgr.publishStagedBackup()
                    }
                }
            }
            latch.countDown()
        }
        t1.start()
        t2.start()
        assertTrue("Concurrent backup operations deadlocked", latch.await(15, TimeUnit.SECONDS))
    }

    @Test
    fun idleDeadlineScreenOffScopedExceptionsSplitScreenCurtainAndChangePasswordLock() = runBlocking {
        val dir = tempFolder.newFolder()
        val repo = VaultRepository(dir)
        val store = InMemoryStore()
        val auth = AuthEngine(store)
        val prefs = VaultPreferences(store).apply { setAutoLockMinutes(2) }
        val mgr = AutoBackupManager(store, FakeSafStorage(), RepositoryStagedBackupStore(repo))
        val vk = auth.generateVaultKey()
        auth.saveMeta(VaultMeta(email = "u@vaultx.test", passwordHash = "h", passwordSaltHex = "s"))
        auth.savePasswordWrap(vk, "master-password-15", preserveWhitespace = true)
        val vault = VaultData(
            user = VaultUser(email = "u@vaultx.test", passwordHash = "h", passwordSaltHex = "s"),
            passwords = listOf(
                PasswordItem(id = "id-a", service = "A", username = "u1", password = "p1"),
                PasswordItem(id = "id-b", service = "B", username = "u2", password = "p2")
            )
        )
        repo.saveVault(vault, vk)

        val elapsed = AtomicLong(1_000L)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = VaultAppController(
                secureStore = stubSecureStore(),
                auth = auth,
                repo = repo,
                prefs = prefs,
                autoBackup = mgr,
                scope = scope,
                host = noOpHost(),
                elapsedClockMs = { elapsed.get() },
                mainDispatcher = Dispatchers.Unconfined
            )
            controller.refreshPreferencesFromStore()
            controller.unlock(vault, vk)
            assertTrue(controller.unlocked)

            // Scoped external exception is tied to session & cleared on lock
            controller.requestImportDocument("import")
            assertTrue(controller.hasValidExternalException())
            controller.onScreenOff()
            assertFalse(controller.unlocked)
            assertFalse(controller.hasValidExternalException())

            // Unlock again and verify monotonic idle deadline survives background without reset
            controller.refreshPreferencesFromStore()
            controller.unlock(vault, vk)
            controller.updateLockOnBackground(false)
            elapsed.addAndGet(60_000L)
            controller.onAppBackground()
            elapsed.addAndGet(65_000L) // Total 125s > 2 min (120s)
            controller.onAppForeground()
            assertFalse(controller.unlocked)

            // Multi-window focus curtain honors dialogs & biometric prompts
            controller.refreshPreferencesFromStore()
            controller.unlock(vault, vk)
            controller.onWindowFocusStateChanged(focused = false, multiWindow = true)
            assertTrue(controller.showMultiWindowPrivacyCurtain)
            controller.onAppDialogVisibilityChanged(1)
            controller.onAppDialogVisibilityChanged(-1)
            assertTrue(controller.showMultiWindowPrivacyCurtain)
            controller.setBiometricPromptActive(true)
            assertFalse(controller.showMultiWindowPrivacyCurtain)
            controller.setBiometricPromptActive(false)
            assertTrue(controller.showMultiWindowPrivacyCurtain)
            controller.onWindowFocusStateChanged(focused = true, multiWindow = true)
            assertFalse(controller.showMultiWindowPrivacyCurtain)

            // ID-based selection & CardItem unique UUIDs
            assertNotEquals(
                CardItem(title = "Card 1", holderName = "", number = "").id,
                CardItem(title = "Card 2", holderName = "", number = "").id
            )
            controller.startMultiSelect("id-a")
            controller.toggleSelectAllMultiSelect(listOf("id-a", "id-b"))
            assertEquals(listOf("id-a", "id-b"), controller.selectedPasswordIds.toList())

            // Change password lockout locks open vault cleanly
            repeat(4) {
                val res = controller.updateMasterPassword("wrong-pass-15", "new-master-pass-15")
                assertTrue(res is ChangePasswordOutcome.VerificationFailed)
                assertTrue(controller.unlocked)
            }
            val fifth = controller.updateMasterPassword("wrong-pass-15", "new-master-pass-15")
            assertEquals(ChangePasswordOutcome.VaultLocked, fifth)
            assertFalse(controller.unlocked)
            assertEquals(VaultRoute.Login, controller.currentRoute)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun biometricPermanentInvalidationResetsKeyAndPromptsAfterPasswordUnlock() {
        val dir = tempFolder.newFolder()
        val repo = VaultRepository(dir)
        val store = InMemoryStore()
        val auth = AuthEngine(store)
        val prefs = VaultPreferences(store)
        val mgr = AutoBackupManager(store, FakeSafStorage(), RepositoryStagedBackupStore(repo))
        val vk = auth.generateVaultKey()
        auth.setBiometricEnabled(true)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = VaultAppController(
                secureStore = stubSecureStore(),
                auth = auth,
                repo = repo,
                prefs = prefs,
                autoBackup = mgr,
                scope = scope,
                host = noOpHost(),
                scheduleStagedPublish = {},
                mainDispatcher = Dispatchers.Unconfined
            )
            controller.onBiometricKeyInvalidated("Biometrics changed on device.")
            assertFalse(auth.isBiometricEnabled())
            assertFalse(controller.showBiometricReenrollPrompt)

            controller.unlock(
                VaultData(user = VaultUser(email = "u@vaultx.test", passwordHash = "h", passwordSaltHex = "s")),
                vk
            )
            assertTrue(controller.showBiometricReenrollPrompt)
            controller.dismissBiometricReenrollPrompt()
            assertFalse(controller.showBiometricReenrollPrompt)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun clipboardManagerPreservesNewerUserCopyAndRetriesWhenOsDeniesBackgroundRead() {
        val elapsed = AtomicLong(1_000L)
        val clipCleared = AtomicBoolean(false)
        val currentClip = AtomicReference<String?>(null)
        val activeMarkerStored = AtomicReference<String?>(null)
        val probeMode = AtomicReference(ClipboardMarkerProbeResult.MATCHED)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val mgr = ClipboardAutoClearManager(
                scope = scope,
                elapsedClockMs = { elapsed.get() },
                backend = object : ClipboardBackend {
                    override fun writeMarkedClip(text: String, marker: String) {
                        currentClip.set(text)
                        activeMarkerStored.set(marker)
                        clipCleared.set(false)
                    }

                    override fun probeClipMarker(expectedMarker: String): ClipboardMarkerProbeResult =
                        when (probeMode.get()) {
                            ClipboardMarkerProbeResult.DENIED -> ClipboardMarkerProbeResult.DENIED
                            ClipboardMarkerProbeResult.MISMATCH -> ClipboardMarkerProbeResult.MISMATCH
                            ClipboardMarkerProbeResult.MATCHED ->
                                if (activeMarkerStored.get() == expectedMarker) ClipboardMarkerProbeResult.MATCHED
                                else ClipboardMarkerProbeResult.MISMATCH
                        }

                    override fun clearSystemClipboard(): Boolean {
                        currentClip.set(null)
                        clipCleared.set(true)
                        return true
                    }
                }
            )

            // 1. OS denies background read at deadline -> preserved until focus returns
            mgr.copySensitive("secret-1", clearAfterSeconds = 30)
            elapsed.addAndGet(31_000L)
            probeMode.set(ClipboardMarkerProbeResult.DENIED)
            mgr.tryClearIfExpiredAndMarkerMatches()
            assertFalse(clipCleared.get())

            probeMode.set(ClipboardMarkerProbeResult.MATCHED)
            mgr.onWindowFocusGained()
            assertTrue(clipCleared.get())

            // 2. User copies something else in another app -> marker mismatch -> must NOT erase newer clip
            mgr.copySensitive("secret-2", clearAfterSeconds = 30)
            currentClip.set("user-copied-note")
            activeMarkerStored.set(null)
            probeMode.set(ClipboardMarkerProbeResult.MISMATCH)
            elapsed.addAndGet(31_000L)
            mgr.tryClearIfExpiredAndMarkerMatches()
            assertFalse(clipCleared.get())
            assertEquals("user-copied-note", currentClip.get())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun incognitoImeFlagsAndTapjackingObscuredChecksAreEnforced() {
        val flags = applyNoPersonalizedLearningImeOptions(EditorInfo.IME_ACTION_DONE)
        assertTrue((flags and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0)
        assertTrue((flags and EditorInfo.IME_FLAG_NO_EXTRACT_UI) != 0)

        assertTrue(isObscuredFlags(MotionEvent.FLAG_WINDOW_IS_OBSCURED, sdkInt = 28))
        assertTrue(isObscuredFlags(MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED, sdkInt = 29))
        assertFalse(isObscuredFlags(0, sdkInt = 35))
    }

    @Test
    fun totpRfc6238Sha1Sha256Sha512HyphenatedBase32AndBackupRoundTrip() {
        // RFC 6238 Appendix B test vectors (T=59s, 8 digits)
        val sha1Secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ" // 20 bytes
        val sha256Secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZA" // 32 bytes
        val sha512Secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNA" // 64 bytes
        assertEquals("94287082", TotpEngine.getTOTPCode(sha1Secret, 59L, "SHA1", 8, 30))
        assertEquals("46119246", TotpEngine.getTOTPCode(sha256Secret, 59L, "SHA256", 8, 30))
        assertEquals("90693936", TotpEngine.getTOTPCode(sha512Secret, 59L, "SHA512", 8, 30))

        // Hyphenated Base32 normalizes seamlessly
        val parsed = TotpEngine.parseOtpAuthUri(
            "otpauth://totp/Acorn:alice?secret=gezd-gnbv-gy3t-qojq-gezd-gnbv-gy3t-qojq&algorithm=SHA512&digits=7&period=45"
        ) as OtpAuthParseResult.Ok
        assertEquals("SHA512", parsed.algorithm)
        assertEquals(7, parsed.digits)
        assertEquals(45, parsed.period)

        assertEquals(1L, TotpEngine.millisUntilNextSecondBoundary(1_999L))
        assertEquals(1000L, TotpEngine.millisUntilNextSecondBoundary(2_000L))

        // Persist TOTP parameters through VaultData save/load and .vxb backup export/import
        val item = PasswordItem(
            service = "Acorn",
            username = "alice",
            password = "pw",
            totpSecret = sha1Secret,
            totpAlgorithm = "SHA256",
            totpDigits = 8,
            totpPeriod = 60
        )
        val dir = tempFolder.newFolder()
        val repo = VaultRepository(dir)
        val vk = "0".repeat(64)
        repo.saveVault(
            VaultData(user = VaultUser(email = "u@vaultx.test", passwordHash = "h", passwordSaltHex = "s"), passwords = listOf(item)),
            vk
        )
        val loadedItem = repo.decryptVaultWithKey(vk).passwords.single()
        assertEquals("SHA256", loadedItem.totpAlgorithm)
        assertEquals(8, loadedItem.totpDigits)
        assertEquals(60, loadedItem.totpPeriod)

        val backup = VaultRepository.encryptBackupData(listOf(item), emptyList(), "backup-passphrase-15")
        val restored = VaultRepository.decryptBackupData(backup, "backup-passphrase-15").passwords.single()
        assertEquals("SHA256", restored.totpAlgorithm)
        assertEquals(8, restored.totpDigits)
        assertEquals(60, restored.totpPeriod)
    }

    @Test
    fun undoRestorePreservesAutoBackupPassphraseAndRestagesOnChangeBackup() = runBlocking {
        val dir = tempFolder.newFolder()
        val repo = VaultRepository(dir)
        val store = InMemoryStore()
        val saf = FakeSafStorage()
        val mgr = AutoBackupManager(store, saf, RepositoryStagedBackupStore(repo))
        val auth = AuthEngine(store)
        val prefs = VaultPreferences(store)
        val vk = auth.generateVaultKey()
        val scheduledDelays = mutableListOf<Long>()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = VaultAppController(
                secureStore = stubSecureStore(),
                auth = auth,
                repo = repo,
                prefs = prefs,
                autoBackup = mgr,
                scope = scope,
                host = noOpHost(),
                scheduleStagedPublish = { d -> scheduledDelays += d },
                mainDispatcher = Dispatchers.Unconfined
            )

            mgr.setDirectoryUri("content://tree/UndoSync")
            mgr.updatePassphraseConfiguredStatus(true)
            mgr.setFrequency(AutoBackupFrequency.ON_CHANGE)
            mgr.setEnabled(true)

            val preRestoreVault = VaultData(
                user = VaultUser(email = "u@vaultx.test", passwordHash = "h", passwordSaltHex = "s"),
                passwords = listOf(PasswordItem(service = "OriginalService", username = "u", password = "p1")),
                autoBackupPassphrase = "old-backup-pass-15"
            )
            repo.saveVault(preRestoreVault, vk)
            controller.unlock(preRestoreVault, vk)

            val importedPayload = VaultRepository.decryptBackupData(
                VaultRepository.encryptBackupData(
                    passwords = listOf(PasswordItem(service = "ImportedService", username = "u2", password = "p2")),
                    cards = emptyList(),
                    passphrase = "import-passphrase-15"
                ),
                "import-passphrase-15"
            )
            assertTrue(controller.restoreBackup(importedPayload).isSuccess)
            assertEquals("ImportedService", controller.vault?.passwords?.single()?.service)

            // User changes auto-backup passphrase after restore
            assertTrue(
                controller.mutateVault { it.copy(autoBackupPassphrase = "new-backup-pass-15") }.isSuccess
            )
            assertTrue(mgr.publishStagedBackup() is AutoBackupResult.Written)

            // Undo restore must revert entries, keep new-backup-pass-15, and stage pre-restore entries!
            val undoRes = controller.undoLastRestore()
            assertTrue(undoRes.isSuccess)
            assertEquals("OriginalService", controller.vault?.passwords?.single()?.service)
            assertEquals("new-backup-pass-15", controller.vault?.autoBackupPassphrase)
            assertTrue(mgr.getConfig().hasStagedBackup)

            val published = mgr.publishStagedBackup()
            assertTrue(published is AutoBackupResult.Written)
            val decryptedAfterUndo = VaultRepository.decryptBackupData(saf.files.values.single(), "new-backup-pass-15")
            assertEquals("OriginalService", decryptedAfterUndo.passwords.single().service)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun setupAndEntryDraftsSurviveAccessAndClearOnLock() {
        val dir = tempFolder.newFolder()
        val repo = VaultRepository(dir)
        val store = InMemoryStore()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = VaultAppController(
                secureStore = stubSecureStore(),
                auth = AuthEngine(store),
                repo = repo,
                prefs = VaultPreferences(store),
                autoBackup = AutoBackupManager(store, FakeSafStorage(), RepositoryStagedBackupStore(repo)),
                scope = scope,
                host = noOpHost(),
                mainDispatcher = Dispatchers.Unconfined
            )
            controller.setupDraft.enableRecoveryKey = false
            controller.setupDraft.step = 2
            assertFalse(controller.setupDraft.enableRecoveryKey)
            controller.setupDraft.reset()
            assertTrue(controller.setupDraft.enableRecoveryKey)

            controller.unlock(
                VaultData(user = VaultUser(email = "u@vaultx.test", passwordHash = "h", passwordSaltHex = "s")),
                "0".repeat(64)
            )
            val d1 = controller.obtainEntryDraft("new::Personal") { it.service = "DraftSvc" }
            assertEquals("DraftSvc", d1.service)
            val d2 = controller.obtainEntryDraft("new::Personal") { it.service = "ShouldNotOverwrite" }
            assertEquals("DraftSvc", d2.service)
            controller.lock(navigateToLogin = false)
            val d3 = controller.obtainEntryDraft("new::Personal") { it.service = "FreshAfterLock" }
            assertEquals("FreshAfterLock", d3.service)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun backupEnforces16MiBLimitPreservesLastGoodBackupAndGetConfigAvoidsFullStagedRead() = runBlocking {
        val dir = tempFolder.newFolder()
        val repo = VaultRepository(dir)
        val store = InMemoryStore()
        val saf = FakeSafStorage()
        var stagedReads = 0
        val countingStagedStore = object : StagedBackupStore {
            private val delegate = RepositoryStagedBackupStore(repo)
            override fun exists(): Boolean = delegate.exists()
            override fun write(contents: String) = delegate.write(contents)
            override fun read(): String? {
                stagedReads++
                return delegate.read()
            }
            override fun delete() = delegate.delete()
        }
        val mgr = AutoBackupManager(store, saf, countingStagedStore)
        mgr.setDirectoryUri("content://tree/LimitTest")
        mgr.setPassword("limit-test-passphrase-15")
        mgr.setFrequency(AutoBackupFrequency.ON_CHANGE)
        mgr.setEnabled(true)

        // Stage a valid small backup first
        val smallOk = mgr.stageBackup(
            passwordsSnapshot = listOf(PasswordItem(service = "SmallGood", username = "u", password = "pw")),
            cardsSnapshot = emptyList(),
            trigger = AutoBackupTrigger.MANUAL,
            passphrase = "limit-test-passphrase-15"
        )
        assertTrue(smallOk is AutoBackupStageResult.Staged)
        assertTrue(repo.hasStagedAutoBackup())

        // getConfig() must NOT call stagedStore.read()
        val readsBeforeConfig = stagedReads
        val cfg = mgr.getConfig()
        assertTrue(cfg.hasStagedBackup)
        assertEquals(readsBeforeConfig, stagedReads)

        // Boundary payload just under 16 MiB succeeds round-trip
        val nearLimitNote = "A".repeat(10 * 1024 * 1024)
        val nearLimitEncrypted = VaultRepository.encryptBackupData(
            passwords = listOf(PasswordItem(service = "NearLimit", username = "u", password = "pw", notes = nearLimitNote)),
            cards = emptyList(),
            passphrase = "limit-test-passphrase-15"
        )
        assertTrue(nearLimitEncrypted.toByteArray(Charsets.UTF_8).size.toLong() <= VaultRepository.MAX_BACKUP_FILE_BYTES)
        assertEquals("NearLimit", VaultRepository.decryptBackupData(nearLimitEncrypted, "limit-test-passphrase-15").passwords.single().service)

        // Oversized payload (> 16 MiB) fails cleanly and preserves the previous staged backup
        val oversizedNote = "B".repeat(13 * 1024 * 1024)
        val oversizedRes = mgr.stageBackup(
            passwordsSnapshot = listOf(PasswordItem(service = "TooBig", username = "u", password = "pw", notes = oversizedNote)),
            cardsSnapshot = emptyList(),
            trigger = AutoBackupTrigger.MANUAL,
            passphrase = "limit-test-passphrase-15"
        )
        assertTrue(oversizedRes is AutoBackupStageResult.Failed)
        val publishPrevious = mgr.publishStagedBackup()
        assertTrue(publishPrevious is AutoBackupResult.Written)
        assertEquals("SmallGood", VaultRepository.decryptBackupData(saf.files.values.single(), "limit-test-passphrase-15").passwords.single().service)
    }

    @Test
    fun csvDuplicateCheckDistinguishesDifferentTotpPeriods() {
        val base = PasswordItem(
            service = "Portal",
            username = "alice",
            password = "pw",
            totpSecret = "JBSWY3DPEHPK3PXP",
            totpAlgorithm = "SHA1",
            totpDigits = 6,
            totpPeriod = 30
        )
        assertTrue(CsvImporter.isDuplicate(base, base.copy(id = "copy")))
        assertFalse(CsvImporter.isDuplicate(base, base.copy(totpPeriod = 60)))
        assertFalse(CsvImporter.isDuplicate(base, base.copy(totpDigits = 8)))
        assertFalse(CsvImporter.isDuplicate(base, base.copy(totpAlgorithm = "SHA256")))
        assertEquals(CsvImporter.duplicateKey(base), CsvImporter.duplicateKey(base.copy(id = "copy")))
        assertNotEquals(CsvImporter.duplicateKey(base), CsvImporter.duplicateKey(base.copy(totpPeriod = 60)))
    }

    @Test
    fun publishingOlderStagedBackupPreservesNewerStagingError() = runBlocking {
        val dir = tempFolder.newFolder()
        val repo = VaultRepository(dir)
        val store = InMemoryStore()
        val saf = FakeSafStorage()
        val mgr = AutoBackupManager(store, saf, RepositoryStagedBackupStore(repo))
        mgr.setDirectoryUri("content://tree/ErrorPreserve")
        mgr.setPassword("error-preserve-pass-15")
        mgr.setFrequency(AutoBackupFrequency.ON_CHANGE)
        mgr.setEnabled(true)

        // Revision 1 succeeds staging
        mgr.markPendingChange()
        val stage1 = mgr.stageBackup(
            passwordsSnapshot = listOf(PasswordItem(service = "Rev1", username = "u", password = "pw")),
            cardsSnapshot = emptyList(),
            trigger = AutoBackupTrigger.CHANGE,
            now = 1_000L,
            passphrase = "error-preserve-pass-15"
        )
        assertTrue(stage1 is AutoBackupStageResult.Staged)

        // Revision 2 exceeds 16 MiB and fails staging, recording lastError
        mgr.markPendingChange()
        val oversizedNote = "Z".repeat(13 * 1024 * 1024)
        val stage2 = mgr.stageBackup(
            passwordsSnapshot = listOf(PasswordItem(service = "Rev2", username = "u", password = "pw", notes = oversizedNote)),
            cardsSnapshot = emptyList(),
            trigger = AutoBackupTrigger.CHANGE,
            now = 2_000L,
            passphrase = "error-preserve-pass-15"
        )
        assertTrue(stage2 is AutoBackupStageResult.Failed)
        val errBeforePublish = mgr.getConfig().lastError
        assertTrue(!errBeforePublish.isNullOrEmpty())

        // Publishing the older staged revision 1 must NOT erase revision 2's staging error
        val pub1 = mgr.publishStagedBackup()
        assertTrue(pub1 is AutoBackupResult.Written)
        val afterCfg = mgr.getConfig()
        assertEquals(1_000L, afterCfg.lastBackupAt)
        assertEquals(errBeforePublish, afterCfg.lastError)
        assertTrue(afterCfg.pendingChange)
    }

    @Test
    fun favoriteShowsImmediatelyKeepsLastTapAndRollsBackFailedSave() = runBlocking {
        val directory = tempFolder.newFolder()
        val repo = VaultRepository(directory)
        val store = InMemoryStore()
        val auth = AuthEngine(store)
        val key = auth.generateVaultKey()
        val item = PasswordItem(service = "Example", username = "user", password = "pw")
        val start = VaultData(user = VaultUser(email = "test", passwordHash = "h", passwordSaltHex = "s"), passwords = listOf(item))
        repo.saveVault(start, key)
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val controller = VaultAppController(
                secureStore = stubSecureStore(), auth = auth, repo = repo, prefs = VaultPreferences(store),
                autoBackup = AutoBackupManager(store, FakeSafStorage(), RepositoryStagedBackupStore(repo)),
                scope = scope, host = noOpHost(), mainDispatcher = Dispatchers.Unconfined
            )
            suspend fun awaitSave() = withTimeout(5_000) {
                while (controller.pendingFavorites.isNotEmpty()) delay(5)
            }
            controller.unlock(start, key)
            controller.toggleFavorite(item.id)
            assertTrue(controller.isFavorite(item))
            assertNull(controller.vault!!.passwords.single().isFavorite)
            yield()
            controller.toggleFavorite(item.id)
            assertFalse(controller.isFavorite(item))
            awaitSave()
            assertFalse(repo.decryptVaultWithKey(key).passwords.single().isFavorite == true)

            controller.toggleFavorite(item.id)
            awaitSave()
            assertEquals(true, repo.decryptVaultWithKey(key).passwords.single().isFavorite)

            // Block the atomic replacement to exercise the real save failure path.
            val tmp = directory.resolve(VaultRepository.VAULT_FILENAME + ".tmp")
            assertTrue(tmp.mkdir())
            tmp.resolve("occupied").writeText("test")
            controller.toggleFavorite(item.id)
            assertFalse(controller.isFavorite(controller.vault!!.passwords.single()))
            awaitSave()
            assertTrue(controller.isFavorite(controller.vault!!.passwords.single()))
            assertEquals(true, repo.decryptVaultWithKey(key).passwords.single().isFavorite)
            assertEquals("Favorite update failed", controller.currentAlert?.title)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun csvDuplicateKeyDoesNotCollideOnNulBytesAndControllerImportSurvivesUiLoss() = runBlocking {
        val a = PasswordItem(service = "A\u0000B", username = "C", password = "pw")
        val b = PasswordItem(service = "A", username = "B\u0000C", password = "pw")
        assertNotEquals(CsvImporter.duplicateKey(a), CsvImporter.duplicateKey(b))
        assertFalse(CsvImporter.isDuplicate(a, b))

        val dir = tempFolder.newFolder()
        val repo = VaultRepository(dir)
        val store = InMemoryStore()
        val saf = FakeSafStorage()
        val mgr = AutoBackupManager(store, saf, RepositoryStagedBackupStore(repo))
        val auth = AuthEngine(store)
        val prefs = VaultPreferences(store)
        val vk = auth.generateVaultKey()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = VaultAppController(
                secureStore = stubSecureStore(),
                auth = auth,
                repo = repo,
                prefs = prefs,
                autoBackup = mgr,
                scope = scope,
                host = noOpHost(),
                scheduleStagedPublish = {},
                mainDispatcher = Dispatchers.Unconfined
            )
            val startVault = VaultData(user = VaultUser(email = "u@vaultx.test", passwordHash = "h", passwordSaltHex = "s"))
            repo.saveVault(startVault, vk)
            controller.unlock(startVault, vk)

            val reqId = controller.requestImportDocument("csv")
            val csvEvent = DocumentPickResultEvent.Success(
                requestId = reqId,
                purposeTag = "csv",
                sessionEpoch = controller.sessionEpoch,
                fileName = "import.csv",
                content = "name,username,password\nGitHub,octo,pass1\nGitLab,fox,pass2\n"
            )
            controller.postDocumentResult(csvEvent)
            controller.submitBackupDocumentImport(csvEvent, "Personal")

            val deadline = System.currentTimeMillis() + 3_000L
            while (controller.isBackupImportRunning && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            assertNull(controller.docResultEvent)
            assertEquals(2, controller.vault?.passwords?.size)

            // Background publish error updates observable settingsAutoBackupConfig
            mgr.setDirectoryUri("content://tree/RefreshCheck")
            mgr.setPassword("refresh-passphrase-15")
            mgr.setEnabled(true)
            saf.failNextWrite = true
            mgr.stageBackup(controller.vault!!.passwords, emptyList(), AutoBackupTrigger.MANUAL, passphrase = "refresh-passphrase-15")
            val failed = mgr.publishStagedBackup()
            controller.onStagedBackupPublishResult(failed)
            val refreshDeadline = System.currentTimeMillis() + 3_000L
            while (controller.settingsAutoBackupConfig.lastError == null && System.currentTimeMillis() < refreshDeadline) {
                Thread.sleep(20)
            }
            assertTrue(!controller.settingsAutoBackupConfig.lastError.isNullOrEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun manualBackupRejectsStaleSnapshotAndLegacyDeleteFailureRetriesOnNextUnlock() = runBlocking {
        // 1. Stale snapshot check when a mutation lands during folder-setup backup
        val dir = tempFolder.newFolder()
        val repo = VaultRepository(dir)
        val store = InMemoryStore()
        val saf = object : SafStorageAdapter {
            var onWrite: (() -> Unit)? = null
            override fun writeSingleBackupFile(
                treeUri: String,
                existingFileUri: String?,
                fileName: String,
                mimeType: String,
                contents: String
            ): String {
                onWrite?.invoke()
                return existingFileUri ?: "$treeUri/$fileName"
            }
            override fun deleteFile(fileUri: String) = Unit
        }
        val mgr = AutoBackupManager(store, saf, RepositoryStagedBackupStore(repo))
        mgr.setDirectoryUri("content://tree/RaceCheck")
        mgr.setPassword("race-check-pass-15")
        mgr.setEnabled(true)

        val auth = AuthEngine(store)
        val prefs = VaultPreferences(store)
        val vk = auth.generateVaultKey()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = VaultAppController(
                secureStore = stubSecureStore(),
                auth = auth,
                repo = repo,
                prefs = prefs,
                autoBackup = mgr,
                scope = scope,
                host = noOpHost(),
                scheduleStagedPublish = {},
                mainDispatcher = Dispatchers.Unconfined
            )
            val startVault = VaultData(
                user = VaultUser(email = "u@vaultx.test", passwordHash = "h", passwordSaltHex = "s"),
                passwords = listOf(PasswordItem(service = "Old", username = "u", password = "pw")),
                autoBackupPassphrase = "race-check-pass-15"
            )
            repo.saveVault(startVault, vk)
            controller.unlock(startVault, vk)

            saf.onWrite = { mgr.markPendingChange() }
            val res = controller.runManualAutoBackupNow()
            assertTrue(res is AutoBackupResult.Written)
            // Because a change landed during write, pendingChange MUST remain true
            assertTrue(mgr.getConfig().pendingChange)
        } finally {
            scope.cancel()
        }

        // 2. Legacy delete failure on second store keeps cleanup pending across unlocks until both succeed
        val dir2 = tempFolder.newFolder()
        val repo2 = VaultRepository(dir2)
        var failSecondFileRemaining = 2
        val twoFileStore = object : KeyValueStore {
            private val primary = InMemoryStore()
            private val secondary = linkedMapOf<String, String>()
            init {
                primary.setItem("vaultx_auto_backup_password", "legacy-retry-pass-15")
                secondary["vaultx_auto_backup_password"] = "legacy-retry-pass-15"
            }
            override fun getItem(key: String): String? = primary.getItem(key)
            override fun hasStoredItem(key: String): Boolean =
                primary.hasStoredItem(key) || secondary.containsKey(key)
            override fun setItem(key: String, value: String) = primary.setItem(key, value)
            override fun deleteItem(key: String) {
                primary.deleteItem(key)
                secondary.remove(key)
            }
            override fun deleteItemCommitted(key: String) {
                primary.deleteItemCommitted(key)
                if (key == "vaultx_auto_backup_password" && secondary.containsKey(key)) {
                    if (failSecondFileRemaining > 0) {
                        failSecondFileRemaining--
                        throw IllegalStateException("Simulated secondary file commit failure")
                    }
                    secondary.remove(key)
                }
            }
            override fun clearVaultAuthItems() {
                primary.clearVaultAuthItems()
                secondary.clear()
            }
        }
        val mgr2 = AutoBackupManager(twoFileStore, FakeSafStorage(), RepositoryStagedBackupStore(repo2))
        val auth2 = AuthEngine(twoFileStore)
        val vk2 = auth2.generateVaultKey()
        val v2 = VaultData(user = VaultUser(email = "u@vaultx.test", passwordHash = "h", passwordSaltHex = "s"))
        repo2.saveVault(v2, vk2)

        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val ctrl2 = VaultAppController(
                secureStore = stubSecureStore(),
                auth = auth2,
                repo = repo2,
                prefs = VaultPreferences(twoFileStore),
                autoBackup = mgr2,
                scope = scope2,
                host = noOpHost(),
                mainDispatcher = Dispatchers.Unconfined
            )
            // Unlock 1: primary deleted, secondary fails -> cleanup MUST remain pending
            ctrl2.unlock(v2, vk2)
            val d1 = System.currentTimeMillis() + 3_000L
            while (ctrl2.vault?.autoBackupPassphrase == null && System.currentTimeMillis() < d1) {
                Thread.sleep(20)
            }
            assertEquals("legacy-retry-pass-15", ctrl2.vault?.autoBackupPassphrase)
            assertNull(mgr2.getLegacyPassphrase())
            assertTrue(mgr2.getConfig().legacyPassphraseCleanupPending)
            assertTrue(ctrl2.legacyPassphraseCleanupPending)
            assertEquals("Legacy Passphrase Cleanup Pending", ctrl2.currentAlert?.title)

            // Unlock 2: secondary fails again -> cleanup MUST still remain pending and alert again
            val reloaded1 = repo2.decryptVaultWithKey(vk2)
            ctrl2.unlock(reloaded1, vk2)
            val d2 = System.currentTimeMillis() + 3_000L
            while (!ctrl2.legacyPassphraseCleanupPending && System.currentTimeMillis() < d2) {
                Thread.sleep(20)
            }
            assertTrue(mgr2.getConfig().legacyPassphraseCleanupPending)
            assertTrue(ctrl2.legacyPassphraseCleanupPending)
            assertEquals("Legacy Passphrase Cleanup Pending", ctrl2.currentAlert?.title)

            // Unlock 3: secondary deletion succeeds -> cleanup-pending clears cleanly
            val reloaded2 = repo2.decryptVaultWithKey(vk2)
            ctrl2.unlock(reloaded2, vk2)
            val d3 = System.currentTimeMillis() + 3_000L
            while (ctrl2.legacyPassphraseCleanupPending && System.currentTimeMillis() < d3) {
                Thread.sleep(20)
            }
            assertFalse(mgr2.getConfig().legacyPassphraseCleanupPending)
            assertFalse(ctrl2.legacyPassphraseCleanupPending)
        } finally {
            scope2.cancel()
        }
    }
}
