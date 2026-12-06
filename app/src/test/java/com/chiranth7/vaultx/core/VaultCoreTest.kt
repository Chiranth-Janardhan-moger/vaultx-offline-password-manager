package com.chiranth7.vaultx.core

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class VaultCoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class InMemoryStore : KeyValueStore {
        val map = linkedMapOf<String, String>()
        val rawStoredKeys = linkedSetOf<String>()
        override fun getItem(key: String): String? = map[key]
        override fun hasStoredItem(key: String): Boolean = key in map || key in rawStoredKeys
        override fun setItem(key: String, value: String) {
            map[key] = value
            rawStoredKeys.add(key)
        }
        override fun deleteItem(key: String) {
            map.remove(key)
            rawStoredKeys.remove(key)
        }
        override fun clearVaultAuthItems() {
            listOf(
                AuthEngine.KEY_META,
                AuthEngine.KEY_WRAP_PASSWORD,
                AuthEngine.KEY_WRAP_PIN,
                AuthEngine.KEY_WRAP_RECOVERY,
                AuthEngine.KEY_BIO_KEY,
                AuthEngine.KEY_BIO_ENABLED,
                AuthEngine.KEY_LOCKOUT,
                AuthEngine.KEY_LOCK_ON_BACKGROUND,
                AuthEngine.KEY_SELECT_WORKSPACE_ON_LOGIN
            ).forEach {
                map.remove(it)
                rawStoredKeys.remove(it)
            }
        }
    }

    @Test
    fun aesCbcModernAndLegacyOpenSslDecrypt() {
        val keyHex = VaultCrypto.getRandomHex(32)
        val encrypted = VaultCrypto.encryptAesCbcWithKeyHex("""{"hello":"world"}""", keyHex)
        assertTrue(encrypted.contains(":"))
        assertEquals("""{"hello":"world"}""", VaultCrypto.decryptAesCbcWithSecretOrKeyHex(encrypted, keyHex))

        // Construct OpenSSL EVP_BytesToKey ciphertext matching CryptoJS.AES.encrypt(text, passphrase)
        val salt = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val passphrase = "legacy-passphrase-or-key"
        val passBytes = passphrase.toByteArray(StandardCharsets.UTF_8)
        val md5 = MessageDigest.getInstance("MD5")
        val d1 = md5.apply { reset(); update(passBytes); update(salt) }.digest()
        val d2 = md5.apply { reset(); update(d1); update(passBytes); update(salt) }.digest()
        val d3 = md5.apply { reset(); update(d2); update(passBytes); update(salt) }.digest()
        val keyBytes = d1 + d2
        val ivBytes = d3
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
        val ct = cipher.doFinal("legacy_vault_secret".toByteArray(StandardCharsets.UTF_8))
        val payload = "Salted__".toByteArray(StandardCharsets.US_ASCII) + salt + ct
        val encoded = java.util.Base64.getEncoder().encodeToString(payload)

        assertEquals("legacy_vault_secret", VaultCrypto.decryptAesCbcWithSecretOrKeyHex(encoded, passphrase))
    }

    @Test
    fun vaultRepositoryRoundtripAndVxbBackup() {
        val repo = VaultRepository(tempFolder.newFolder("vault"))
        assertFalse(repo.vaultExists())

        val engine = AuthEngine(InMemoryStore())
        val vaultKey = engine.generateVaultKey()
        val created = repo.createNewVault("MyMaster#123", vaultKey, email = "user@example.com")
        assertTrue(repo.vaultExists())

        val updated = created.copy(
            passwords = listOf(
                PasswordItem(
                    service = "GitHub",
                    username = "octocat",
                    password = "=cmd|'/C calc'!A0",
                    notes = "Line1\nLine2",
                    category = "work",
                    totpSecret = "JBSWY3DPEHPK3PXP",
                    workspace = "Work",
                    createdAt = 1700000000000L,
                    modifiedAt = 1700000000000L
                )
            ),
            cards = listOf(
                CardItem(
                    id = "c1",
                    type = "custom",
                    title = "Visa Travel",
                    holderName = "Chiranth",
                    number = "4532000011112222",
                    fields = listOf(CardField("CVV", "999", isSensitive = true)),
                    gradient = "#141e30" to "#243b55",
                    createdAt = 1700000000000L,
                    workspace = "Personal"
                )
            ),
            customSpaces = listOf("Startup")
        )
        repo.saveVault(updated, vaultKey)
        val loaded = repo.decryptVaultWithKey(vaultKey)
        assertEquals("user@example.com", loaded.user.email)
        assertEquals(1, loaded.passwords.size)
        assertEquals("GitHub", loaded.passwords[0].service)
        assertEquals("Work", loaded.passwords[0].workspace)
        assertEquals(1, loaded.cards.size)
        assertEquals("#243b55", loaded.cards[0].gradient.second)
        assertEquals(listOf("Personal", "Work", "Startup"), loaded.getEffectiveWorkspaces())
        assertFalse(repo.migrateToGcmIfLegacy(loaded, vaultKey))

        // Verify AES-GCM tamper detection fails authentication
        val vaultDir = repo.javaClass.getDeclaredField("filesDir").apply { isAccessible = true }.get(repo) as java.io.File
        val encFile = java.io.File(vaultDir, VaultRepository.VAULT_FILENAME)
        val rawGcm = encFile.readText(StandardCharsets.UTF_8)
        assertTrue(VaultCrypto.isAesGcmPayload(rawGcm))
        val tampered = rawGcm.dropLast(2) + if (rawGcm.endsWith("AA")) "BB" else "AA"
        encFile.writeText(tampered, StandardCharsets.UTF_8)
        var tamperRejected = false
        try {
            repo.decryptVaultWithKey(vaultKey)
        } catch (_: IllegalStateException) {
            tamperRejected = true
        }
        assertTrue(tamperRejected)

        // Legacy CBC vault decrypts seamlessly and auto-migrates to AES-GCM
        val legacyCbc = VaultCrypto.encryptAesCbcWithKeyHex(loaded.toJson().toString(), vaultKey)
        encFile.writeText(legacyCbc, StandardCharsets.UTF_8)
        val legacyLoaded = repo.decryptVaultWithKey(vaultKey)
        assertEquals(1, legacyLoaded.passwords.size)
        assertTrue(repo.migrateToGcmIfLegacy(legacyLoaded, vaultKey))
        assertTrue(VaultCrypto.isAesGcmPayload(encFile.readText(StandardCharsets.UTF_8)))
        assertEquals(1, repo.decryptVaultWithKey(vaultKey).passwords.size)

        // Pre-restore snapshot saved, peeked non-destructively, restores back, and clears snapshot cleanly
        repo.savePreRestoreSnapshot(loaded, vaultKey)
        assertTrue(repo.preRestoreSnapshotExists())
        val peeked = repo.peekPreRestoreSnapshot(vaultKey)
        assertEquals(1, peeked.passwords.size)
        assertTrue(repo.preRestoreSnapshotExists())
        val replaced = loaded.copy(passwords = emptyList(), cards = emptyList())
        repo.saveVault(replaced, vaultKey)
        assertEquals(0, repo.decryptVaultWithKey(vaultKey).passwords.size)
        val reverted = repo.restorePreRestoreSnapshot(vaultKey)
        assertEquals(1, reverted.passwords.size)
        assertFalse(repo.preRestoreSnapshotExists())

        // Workspace hiding & case-insensitive Title Case deduplication ("collage" + "Collage" -> "Collage")
        val wsCheck = VaultData(
            user = created.user,
            passwords = listOf(PasswordItem(service = "Flight", username = "u", password = "p", workspace = "collage")),
            cards = listOf(CardItem(id = "c2", title = "Pass", holderName = "u", number = "1", workspace = "Collage")),
            customSpaces = listOf("collage", "travel"),
            hideWorkSpace = true
        )
        assertEquals(listOf("Personal", "Collage", "Travel"), wsCheck.getEffectiveWorkspaces())
        assertEquals("Collage", wsCheck.passwords[0].effectiveWorkspace)

        // .vxb v2.2 backup encrypt & decrypt + workspace metadata + single-PBKDF2 600k subkeys
        val vxbJson = VaultRepository.encryptBackupData(
            passwords = loaded.passwords,
            cards = loaded.cards,
            passphrase = "BackupPw123",
            customSpaces = loaded.customSpaces,
            hideWorkSpace = true,
            workspaceCustomTags = mapOf("Startup" to listOf("Infra"))
        )
        val vxbObj = JSONObject(vxbJson)
        assertEquals("2.2", vxbObj.getString("version"))
        assertEquals(600_000, vxbObj.getInt("iterations"))
        assertEquals(600_000, vxbObj.getInt("hmacIterations"))
        val restored = VaultRepository.decryptBackupData(vxbJson, "BackupPw123")
        assertEquals(1, restored.passwords.size)
        assertEquals("Visa Travel", restored.cards[0].title)
        assertEquals(listOf("Startup"), restored.customSpaces)
        assertEquals(true, restored.hideWorkSpace)
        assertEquals(listOf("Infra"), restored.workspaceCustomTags?.get("Startup"))

        var rejected = false
        try {
            VaultRepository.decryptBackupData(vxbJson, "WrongPassword")
        } catch (_: IllegalStateException) {
            rejected = true
        }
        assertTrue(rejected)

        val tamperedHmac = JSONObject(vxbJson).put("hmac", "0".repeat(64)).toString()
        var rejectedTamper = false
        try {
            VaultRepository.decryptBackupData(tamperedHmac, "BackupPw123")
        } catch (_: IllegalStateException) {
            rejectedTamper = true
        }
        assertTrue(rejectedTamper)

        val badIters = JSONObject(vxbJson).put("iterations", 999_999_999).toString()
        var rejectedIters = false
        try {
            VaultRepository.decryptBackupData(badIters, "BackupPw123")
        } catch (_: IllegalStateException) {
            rejectedIters = true
        }
        assertTrue(rejectedIters)

        // Legacy v2.1 (100k encryption / 10k HMAC) still restores cleanly
        val legacySaltHex = VaultCrypto.getRandomHex(16)
        val legacyIvBytes = VaultCrypto.getRandomBytes(16)
        val legacyIvHex = VaultCrypto.bytesToHex(legacyIvBytes)
        val legacyEncKey = VaultCrypto.pbkdf2("LegacyPw123", legacySaltHex, 100_000)
        val legacyMacKey = VaultCrypto.pbkdf2("LegacyPw123", legacySaltHex, 10_000)
        val legacyCipher = Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(VaultCrypto.hexToBytes(legacyEncKey), "AES"), IvParameterSpec(legacyIvBytes))
        }
        val legacyCt = java.util.Base64.getEncoder().encodeToString(
            legacyCipher.doFinal("""{"passwords":[],"cards":[{"id":"c-old","type":"custom","title":"Legacy Card","holderName":"","number":"","gradient":["#141e30","#243b55"]}]}""".toByteArray(StandardCharsets.UTF_8))
        )
        val legacyMac = VaultCrypto.hmacSha256Hex("2.1:$legacySaltHex:100000:$legacyIvHex:$legacyCt", legacyMacKey)
        val legacyV21Json = JSONObject()
            .put("version", "2.1")
            .put("timestamp", 1700000000000L)
            .put("salt", legacySaltHex)
            .put("iv", legacyIvHex)
            .put("iterations", 100_000)
            .put("ciphertext", legacyCt)
            .put("hmac", legacyMac)
            .toString()
        val legacyRestored = VaultRepository.decryptBackupData(legacyV21Json, "LegacyPw123")
        assertEquals(1, legacyRestored.cards.size)
        assertEquals("Legacy Card", legacyRestored.cards[0].title)
    }

    @Test
    fun authEnginePasswordRecoveryAndLockout() {
        val store = InMemoryStore()
        val auth = AuthEngine(store)
        val vaultKey = auth.generateVaultKey()

        auth.savePasswordWrap(vaultKey, "Master#Pass1")
        assertTrue(auth.hasPasswordUnlock())
        assertEquals(vaultKey, auth.unwrapWithPassword("Master#Pass1"))

        auth.saveRecoveryWrap(vaultKey, listOf("What is your pet's name?"), listOf("  Fluffy  Cat "))
        assertTrue(auth.hasRecovery())
        // Space-stripped & case-insensitive match
        assertEquals(vaultKey, auth.unwrapWithRecovery(listOf("fluffycat")))

        // Random recovery key format & dash/case-insensitive unwrap
        val genKey = auth.generateRecoveryKey()
        assertEquals(29, genKey.length)
        auth.saveRecoveryWrap(vaultKey, listOf(AuthEngine.RECOVERY_KEY_PROMPT), listOf(genKey))
        assertEquals(vaultKey, auth.unwrapWithRecovery(listOf(genKey.lowercase().replace("-", " "))))

        // Legacy 1000-iteration SHA1 wrap compatibility
        val legacySalt = VaultCrypto.getRandomHex(16)
        val legacyDerived = VaultCrypto.pbkdf2("OldPw!", legacySalt, VaultCrypto.LEGACY_PBKDF2_ITERATIONS)
        val legacyWrap = VaultCrypto.aesWrap(vaultKey, legacyDerived)
        store.setItem(
            AuthEngine.KEY_WRAP_PASSWORD,
            JSONObject().put("saltHex", legacySalt).put("wrappedKey", legacyWrap).toString()
        )
        assertEquals(vaultKey, auth.unwrapWithPassword("OldPw!"))
        // Should auto-upgrade wrap iterations to 600_000
        val upgradedObj = JSONObject(store.getItem(AuthEngine.KEY_WRAP_PASSWORD)!!)
        assertEquals(VaultCrypto.DEFAULT_PBKDF2_ITERATIONS, upgradedObj.getInt("iterations"))

        // Lockout after 5 failed attempts enforces rejection on unwrapWithPassword
        repeat(4) { auth.recordFailedAttempt(5, 30_000L) }
        assertEquals(0L, auth.getLockoutState().lockedUntil)
        val locked = auth.recordFailedAttempt(5, 30_000L)
        assertTrue(locked.lockedUntil > System.currentTimeMillis())
        var lockThrew = false
        try {
            auth.unwrapWithPassword("OldPw!")
        } catch (e: IllegalStateException) {
            lockThrew = e.message?.contains("locked", ignoreCase = true) == true
        }
        assertTrue(lockThrew)
        auth.clearLockoutState()
        assertEquals(0L, auth.getLockoutState().lockedUntil)
        assertEquals(vaultKey, auth.unwrapWithPassword("OldPw!"))

        store.deleteItem(AuthEngine.KEY_WRAP_PASSWORD)
        assertFalse(auth.hasPasswordUnlock())
        assertTrue(auth.hasRecovery())
        assertEquals(vaultKey, auth.unwrapWithRecovery(listOf(genKey)))
    }

    @Test
    fun totpRfc6238AndParsers() {
        // RFC 6238 SHA1 test secret "12345678901234567890" -> GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ
        val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        assertEquals("287082", TotpEngine.getTOTPCode(secret, 59L))
        assertEquals("081804", TotpEngine.getTOTPCode(secret, 1111111109L))

        val parsed = TotpEngine.parseOtpAuthUri("otpauth://totp/GitHub:octo%40github.com?secret=jbswy3dp%20ehpk3pxp&issuer=GitHub")
        assertTrue(parsed is OtpAuthParseResult.Ok)
        parsed as OtpAuthParseResult.Ok
        assertEquals("JBSWY3DPEHPK3PXP", parsed.secret)
        assertEquals("GitHub", parsed.issuer)
        assertEquals("octo@github.com", parsed.account)

        val hotp = TotpEngine.parseOtpAuthUri("otpauth://hotp/Test?secret=JBSWY3DPEHPK3PXP")
        assertTrue(hotp is OtpAuthParseResult.Error)
        val sha256 = TotpEngine.parseOtpAuthUri("otpauth://totp/Test?secret=JBSWY3DPEHPK3PXP&algorithm=SHA256&digits=8&period=60")
        assertTrue(sha256 is OtpAuthParseResult.Ok)
        sha256 as OtpAuthParseResult.Ok
        assertEquals("SHA256", sha256.algorithm)
        assertEquals(8, sha256.digits)
        assertEquals(60, sha256.period)
        assertTrue(TotpEngine.parseOtpAuthUri("otpauth://totp/Test?secret=JBSWY3DPEHPK3PXP&algorithm=MD5") is OtpAuthParseResult.Error)
        assertTrue(TotpEngine.parseOtpAuthUri("otpauth://totp/Test?secret=JBSWY3DPEHPK3PXP&digits=5") is OtpAuthParseResult.Error)
        assertTrue(TotpEngine.parseOtpAuthUri("otpauth://totp/Test?secret=JBSWY3DPEHPK3PXP&period=0") is OtpAuthParseResult.Error)

        // Google Authenticator offline migration proto parsing:
        // field 1 (OtpParameters): secret="Hello!\xDE\xAD\xBE\xEF", name="user@gh", issuer="GitHub", type=2(TOTP)
        val secretBytes = "Hello!".toByteArray(StandardCharsets.US_ASCII)
        val inner = byteArrayOf(
            0x0A, secretBytes.size.toByte(), *secretBytes,
            0x12, 7, *("user@gh".toByteArray(StandardCharsets.US_ASCII)),
            0x1A, 6, *("GitHub".toByteArray(StandardCharsets.US_ASCII)),
            0x30, 2
        )
        val outer = byteArrayOf(0x0A, inner.size.toByte(), *inner, 0x18, 1, 0x20, 0)
        val b64 = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(outer)
        val mig = TotpEngine.parseGoogleAuthMigrationUri("otpauth-migration://offline?data=$b64")
        assertTrue(mig is GoogleAuthMigrationResult.Ok)
        mig as GoogleAuthMigrationResult.Ok
        assertEquals(1, mig.accounts.size)
        assertEquals("GitHub", mig.accounts[0].service)
        assertEquals("user@gh", mig.accounts[0].username)
        assertEquals("JBSWY3DPEE", mig.accounts[0].secret)

        // Aegis JSON supports SHA256/digits=8 while skipping unsupported algorithms (MD5) and HOTP cleanly
        val aegisJson = """{"db":{"entries":[{"type":"totp","name":"alice","issuer":"Proton","info":{"secret":"JBSWY3DPEHPK3PXP"}},{"type":"totp","name":"sha256","info":{"secret":"JBSWY3DPEHPK3PXP","algo":"SHA256","digits":8}},{"type":"totp","name":"badalgo","info":{"secret":"JBSWY3DPEHPK3PXP","algo":"MD5","digits":5}},{"type":"hotp","name":"skip","info":{"secret":"JBSWY3DPEHPK3PXP"}}]}}"""
        val aegisRes = TotpEngine.parseAuthenticatorExportFile(aegisJson)
        assertTrue(aegisRes is AuthenticatorFileParseResult.Ok)
        aegisRes as AuthenticatorFileParseResult.Ok
        assertEquals(AuthenticatorFileFormat.AEGIS, aegisRes.format)
        assertEquals(2, aegisRes.accounts.size)
        assertEquals("SHA256", aegisRes.accounts[1].algorithm)
        assertEquals(8, aegisRes.accounts[1].digits)
        assertEquals(1, aegisRes.skippedHotp)
        assertEquals(1, aegisRes.skippedUnsupported)

        // Valid TOTP timing boundary math
        val detEnd = TotpEngine.getTOTPDetails(secret, 59L)
        assertTrue(detEnd.isValid)
        assertEquals("287082", detEnd.code)
        assertEquals(1, detEnd.remainingSeconds)
        val detStart = TotpEngine.getTOTPDetails(secret, 60L)
        assertTrue(detStart.isValid)
        assertEquals(30, detStart.remainingSeconds)

        // 2FAS JSON parsing & Ente Auth otpauth:// list & encrypted Aegis rejection
        val twoFasJson = """{"services":[{"name":"Cloudflare","secret":"JBSWY3DPEHPK3PXP","otp":{"tokenType":"TOTP","algorithm":"SHA1","digits":6,"period":30,"account":"ops@cf.io","issuer":"Cloudflare"}}]}"""
        val twoFasRes = TotpEngine.parseAuthenticatorExportFile(twoFasJson)
        assertTrue(twoFasRes is AuthenticatorFileParseResult.Ok)
        twoFasRes as AuthenticatorFileParseResult.Ok
        assertEquals(AuthenticatorFileFormat.TWO_FAS, twoFasRes.format)
        assertEquals("Cloudflare", twoFasRes.accounts.single().service)

        val enteText = "otpauth://totp/Ente:user%40ente.io?secret=JBSWY3DPEHPK3PXP&issuer=Ente\n"
        val enteRes = TotpEngine.parseAuthenticatorExportFile(enteText)
        assertTrue(enteRes is AuthenticatorFileParseResult.Ok)
        enteRes as AuthenticatorFileParseResult.Ok
        assertEquals(AuthenticatorFileFormat.OTPAUTH_LIST, enteRes.format)
        assertEquals("Ente", enteRes.accounts.single().service)

        val encAegis = """{"header":{"slots":[{}]},"db":"encryptedBase64Payload"}"""
        assertTrue(TotpEngine.parseAuthenticatorExportFile(encAegis) is AuthenticatorFileParseResult.Error)
    }

    @Test
    fun csvImporterStrengthAndHealth() {
        val chromeCsv = "name,url,username,password,note\n\"GitHub\",\"https://github.com\",\"me@x.com\",\"Abc!123456\",\"line1\nline2\"\n"
        val res = CsvImporter.parsePasswordCsv(chromeCsv, "Work", now = 1000L)
        assertTrue(res is CsvPasswordImportResult.Ok)
        res as CsvPasswordImportResult.Ok
        assertEquals(CsvImportFormat.CHROME, res.format)
        assertEquals("line1\nline2", res.items[0].notes)
        assertEquals("work", res.items[0].category)

        val bitwardenCsv = "\uFEFFname,login_uri,login_username,login_password,login_totp,notes\n\"Linear\",\"https://linear.app\",\"dev@app.io\",\"Pass\"\"Word!\",\"JBSWY3DPEHPK3PXP\",\"team\"\n"
        val bwRes = CsvImporter.parsePasswordCsv(bitwardenCsv, "Work", now = 2000L)
        assertTrue(bwRes is CsvPasswordImportResult.Ok)
        bwRes as CsvPasswordImportResult.Ok
        assertEquals(CsvImportFormat.BITWARDEN, bwRes.format)
        assertEquals("Pass\"Word!", bwRes.items[0].password)
        assertEquals("JBSWY3DPEHPK3PXP", bwRes.items[0].totpSecret)

        val generated = PasswordStrength.generateSecurePassword(24)
        assertEquals(24, generated.length)
        assertTrue(generated.any(Char::isUpperCase))
        assertTrue(generated.any(Char::isLowerCase))
        assertTrue(generated.any(Char::isDigit))
        assertTrue(generated.any { !it.isLetterOrDigit() })

        val items = listOf(
            PasswordItem(service = "A", username = "u1", password = "123", workspace = "Personal"),
            PasswordItem(service = "B", username = "u2", password = "Strong!Password#2026", workspace = "Personal"),
            PasswordItem(service = "C", username = "u3", password = "Strong!Password#2026", workspace = "Personal"),
            PasswordItem(itemType = "note", service = "Note", notes = "secret", workspace = "Personal")
        )
        val report = PasswordHealthAnalyzer.analyze(items, "Personal")
        assertEquals(3, report.totalChecked)
        assertEquals(1, report.weakItems.size)
        assertEquals(1, report.reusedGroups.size)
        assertEquals(2, report.reusedAccountCount)
    }

    @Test
    fun autoBackupConfigAndFormatting() = runBlocking {
        assertEquals("Documents/Backups", AutoBackupManager.formatSafDirectoryName("content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FBackups"))
        assertEquals("Internal Storage", AutoBackupManager.formatSafDirectoryName("content://com.android.externalstorage.documents/tree/primary%3A"))
        assertNull(TotpEngine.normalizeAndValidateSecret("SHORT"))
        assertNull(TotpEngine.normalizeAndValidateSecret("00000000"))
        assertEquals("------", TotpEngine.getTOTPCode("00000000", 59L))
        val invalidDetails = TotpEngine.getTOTPDetails("00000000", 59L)
        assertFalse(invalidDetails.isValid)
        assertEquals("------", invalidDetails.code)
        assertEquals(0, invalidDetails.remainingSeconds)
        assertNotNull(TotpEngine.normalizeAndValidateSecret("jbsw y3dp ehpk 3pxp"))

        val fakeFiles = linkedMapOf<String, String>()
        val fakeSaf = object : SafStorageAdapter {
            override fun writeSingleBackupFile(
                treeUri: String,
                existingFileUri: String?,
                fileName: String,
                mimeType: String,
                contents: String
            ): String {
                val uri = existingFileUri ?: "$treeUri/$fileName"
                fakeFiles[uri] = contents
                return uri
            }

            override fun deleteFile(fileUri: String) {
                fakeFiles.remove(fileUri)
            }
        }
        val store = InMemoryStore()
        val mgr = AutoBackupManager(store, fakeSaf)
        mgr.setDirectoryUri("content://tree/Backups")
        mgr.setPassword("orchard-frost-nectar")
        mgr.setEnabled(true)

        val r1 = mgr.runBackup(
            listOf(PasswordItem(service = "One", username = "u1", password = "p1")),
            emptyList(),
            trigger = AutoBackupTrigger.MANUAL,
            now = 1000L
        )
        assertTrue(r1 is AutoBackupResult.Written)
        assertEquals(1, fakeFiles.size)

        val r2 = mgr.runBackup(
            listOf(
                PasswordItem(service = "One", username = "u1", password = "p1"),
                PasswordItem(service = "Two", username = "u2", password = "p2")
            ),
            emptyList(),
            trigger = AutoBackupTrigger.MANUAL,
            now = 2000L
        )
        assertTrue(r2 is AutoBackupResult.Written)
        assertEquals(1, fakeFiles.size)
        val restored = VaultRepository.decryptBackupData(fakeFiles.values.single(), "orchard-frost-nectar")
        assertEquals(2, restored.passwords.size)

        val prefs = VaultPreferences(store)
        assertEquals(ThemeMode.SYSTEM, prefs.getThemeMode())
        assertTrue(prefs.shouldShowWhatsNew(256))
        prefs.setLastSeenVersionCode(256)
        assertFalse(prefs.shouldShowWhatsNew(256))
        assertEquals(FavoriteIconStyle.STAR, prefs.getFavoriteIconStyle())
        assertEquals(FavoriteAccentColor.AMBER, prefs.getFavoriteAccentColor())
        prefs.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, prefs.getThemeMode())
        prefs.setThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, prefs.getThemeMode())
        prefs.setShowSolidBorders(true)
        prefs.setFavoriteIconStyle(FavoriteIconStyle.HEART)
        prefs.setFavoriteAccentColor(FavoriteAccentColor.RED)
        assertEquals(FavoriteIconStyle.HEART, prefs.getFavoriteIconStyle())
        assertEquals(FavoriteAccentColor.RED, prefs.getFavoriteAccentColor())
        prefs.clearAllPreferencesAndSearch()
        assertEquals(ThemeMode.SYSTEM, prefs.getThemeMode())
        assertEquals(false, prefs.getShowSolidBorders())
        assertEquals(FavoriteIconStyle.STAR, prefs.getFavoriteIconStyle())
        assertEquals(FavoriteAccentColor.AMBER, prefs.getFavoriteAccentColor())
        mgr.clearConfig()
        assertFalse(mgr.getConfig().enabled)
        assertNull(mgr.getConfig().directoryUri)
        assertEquals(listOf("1.4.6", "1.4.0", "1.0.0", "2.0.0"), VaultChangelog.LOGIN_VERSION_SEQUENCE)
        assertEquals(listOf("2.0.0"), VaultChangelog.RELEASES.map { it.versionName })
    }

    @Test
    fun safNoRenameFallbackPreservesValidBackupAndStagingOnFailure() {
        class FakeDoc(
            override val uri: String,
            override var name: String?,
            var data: ByteArray = byteArrayOf(),
            private val allowRename: Boolean,
            private val allowDelete: Boolean,
            private val shouldFailWrite: (String?) -> Boolean,
            private val onRemove: (FakeDoc) -> Unit
        ) : SafDocHandle {
            var deleted = false
            override fun exists(): Boolean = !deleted
            override fun canWrite(): Boolean = !deleted
            override fun renameTo(newName: String): Boolean {
                if (!allowRename || deleted) return false
                name = newName
                return true
            }
            override fun delete(): Boolean {
                if (!allowDelete || deleted) return false
                deleted = true
                onRemove(this)
                return true
            }
            override fun readBytes(): ByteArray = data.copyOf()
            override fun writeBytes(bytes: ByteArray, overwritingExisting: Boolean) {
                if (overwritingExisting) {
                    // Simulate "wt" truncation before write failure
                    data = byteArrayOf()
                }
                if (shouldFailWrite(name)) {
                    throw java.io.IOException("Simulated write failure on $name")
                }
                data = bytes.copyOf()
            }
        }

        class FakeDir(
            var allowRename: Boolean = false,
            var allowDelete: Boolean = true,
            var failOnWriteName: String? = null
        ) : SafDirOps {
            val docs = mutableListOf<FakeDoc>()
            var nextId = 1
            var createTargetCount = 0

            fun seed(name: String, content: String): FakeDoc {
                val doc = FakeDoc("uri://${nextId++}", name, content.toByteArray(StandardCharsets.UTF_8), allowRename, allowDelete, { it == failOnWriteName }) {
                    docs.remove(it)
                }
                docs.add(doc)
                return doc
            }

            override fun listFiles(): List<SafDocHandle> = docs.toList()
            override fun findFile(name: String): SafDocHandle? = docs.firstOrNull { it.name == name }
            override fun findSingleUri(uri: String): SafDocHandle? = docs.firstOrNull { it.uri == uri }
            override fun createFile(mimeType: String, name: String): SafDocHandle? {
                if (name == AutoBackupManager.AUTO_BACKUP_FILENAME) {
                    createTargetCount++
                    if (failOnWriteName == "__FIRST_TARGET__" && createTargetCount == 1) {
                        val failingDoc = FakeDoc("uri://${nextId++}", name, byteArrayOf(), allowRename, allowDelete, { true }) {
                            docs.remove(it)
                        }
                        docs.add(failingDoc)
                        return failingDoc
                    }
                }
                val doc = FakeDoc("uri://${nextId++}", name, byteArrayOf(), allowRename, allowDelete, { it == failOnWriteName }) {
                    docs.remove(it)
                }
                docs.add(doc)
                return doc
            }
        }

        // Case 1: rename forbidden AND delete forbidden AND in-place overwrite throws after "wt" truncation
        val dir1 = FakeDir(allowRename = false, allowDelete = false, failOnWriteName = AutoBackupManager.AUTO_BACKUP_FILENAME)
        val prevDoc = dir1.seed(AutoBackupManager.AUTO_BACKUP_FILENAME, "PREVIOUS_VALID_BACKUP")
        var threw1 = false
        try {
            writeSingleBackupSafely(
                dir = dir1,
                existingFileUri = prevDoc.uri,
                fileName = AutoBackupManager.AUTO_BACKUP_FILENAME,
                mimeType = "application/vnd.vaultx.backup",
                contents = "NEW_STAGED_BACKUP"
            )
        } catch (_: java.io.IOException) {
            threw1 = true
        }
        assertTrue(threw1)
        val survivingBak = dir1.docs.firstOrNull { it.name == "${AutoBackupManager.AUTO_BACKUP_FILENAME}.bak" }
        val survivingTmp = dir1.docs.firstOrNull { it.name == "${AutoBackupManager.AUTO_BACKUP_FILENAME}.tmp" }
        assertNotNull(survivingBak)
        assertNotNull(survivingTmp)
        assertEquals("PREVIOUS_VALID_BACKUP", survivingBak!!.data.toString(StandardCharsets.UTF_8))
        assertEquals("NEW_STAGED_BACKUP", survivingTmp!!.data.toString(StandardCharsets.UTF_8))

        // Retrying while prevDoc is still truncated and write fails again must NOT overwrite `.bak` with empty bytes
        var threwRetry = false
        try {
            writeSingleBackupSafely(
                dir = dir1,
                existingFileUri = prevDoc.uri,
                fileName = AutoBackupManager.AUTO_BACKUP_FILENAME,
                mimeType = "application/vnd.vaultx.backup",
                contents = "NEW_STAGED_BACKUP"
            )
        } catch (_: java.io.IOException) {
            threwRetry = true
        }
        assertTrue(threwRetry)
        assertEquals("PREVIOUS_VALID_BACKUP", survivingBak.data.toString(StandardCharsets.UTF_8))

        // Once the transient write error clears, retry succeeds and `prevDoc` has the new backup
        dir1.failOnWriteName = null
        writeSingleBackupSafely(
            dir = dir1,
            existingFileUri = prevDoc.uri,
            fileName = AutoBackupManager.AUTO_BACKUP_FILENAME,
            mimeType = "application/vnd.vaultx.backup",
            contents = "NEW_STAGED_BACKUP"
        )
        assertEquals("NEW_STAGED_BACKUP", prevDoc.data.toString(StandardCharsets.UTF_8))

        // Case 2: rename forbidden, delete allowed, first replacement write fails, then succeeds on retry
        val dir2 = FakeDir(allowRename = false, allowDelete = true, failOnWriteName = "__FIRST_TARGET__")
        val initialDoc = dir2.seed(AutoBackupManager.AUTO_BACKUP_FILENAME, "GOOD_BACKUP_V1")
        dir2.seed("vaultx-auto-backup (1).vxb", "DUP1")
        dir2.seed("vaultx-auto-backup.vxb (1)", "DUP2")
        var threw2 = false
        try {
            writeSingleBackupSafely(
                dir = dir2,
                existingFileUri = initialDoc.uri,
                fileName = AutoBackupManager.AUTO_BACKUP_FILENAME,
                mimeType = "application/vnd.vaultx.backup",
                contents = "GOOD_BACKUP_V2"
            )
        } catch (_: java.io.IOException) {
            threw2 = true
        }
        assertTrue(threw2)
        // Both previous valid backup (.bak and restored file) and staged new backup (.tmp) remain preserved
        assertEquals("GOOD_BACKUP_V1", dir2.docs.first { it.name == "${AutoBackupManager.AUTO_BACKUP_FILENAME}.bak" }.data.toString(StandardCharsets.UTF_8))
        assertEquals("GOOD_BACKUP_V2", dir2.docs.first { it.name == "${AutoBackupManager.AUTO_BACKUP_FILENAME}.tmp" }.data.toString(StandardCharsets.UTF_8))

        // Retry succeeds cleanly and removes .bak, .tmp, and both `(1)` duplicate variants
        dir2.failOnWriteName = null
        val savedUri = writeSingleBackupSafely(
            dir = dir2,
            existingFileUri = initialDoc.uri,
            fileName = AutoBackupManager.AUTO_BACKUP_FILENAME,
            mimeType = "application/vnd.vaultx.backup",
            contents = "GOOD_BACKUP_V2"
        )
        assertEquals(1, dir2.docs.size)
        assertEquals(AutoBackupManager.AUTO_BACKUP_FILENAME, dir2.docs.single().name)
        assertEquals(savedUri, dir2.docs.single().uri)
        assertEquals("GOOD_BACKUP_V2", dir2.docs.single().data.toString(StandardCharsets.UTF_8))
    }

    @Test
    fun onChangeBackupPendingRetriesOnUnlockAndPreservesConcurrentEdit() = runBlocking {
        val fakeFiles = linkedMapOf<String, String>()
        var onWriteHook: (() -> Unit)? = null
        val fakeSaf = object : SafStorageAdapter {
            override fun writeSingleBackupFile(
                treeUri: String,
                existingFileUri: String?,
                fileName: String,
                mimeType: String,
                contents: String
            ): String {
                onWriteHook?.invoke()
                val uri = existingFileUri ?: "$treeUri/$fileName"
                fakeFiles[uri] = contents
                return uri
            }
            override fun deleteFile(fileUri: String) {
                fakeFiles.remove(fileUri)
            }
        }
        val store = InMemoryStore()
        val mgr = AutoBackupManager(store, fakeSaf)
        mgr.setDirectoryUri("content://tree/Backups")
        mgr.setPassword("orchard-frost-nectar")
        mgr.setFrequency(AutoBackupFrequency.ON_CHANGE)
        mgr.setEnabled(true)

        val initial = mgr.runBackup(
            listOf(PasswordItem(service = "Initial", username = "u", password = "p1")),
            emptyList(),
            trigger = AutoBackupTrigger.MANUAL,
            now = 1000L
        )
        assertTrue(initial is AutoBackupResult.Written)
        assertFalse(mgr.getConfig().pendingChange)

        val skippedUnlock = mgr.runBackup(
            listOf(PasswordItem(service = "Initial", username = "u", password = "p1")),
            emptyList(),
            trigger = AutoBackupTrigger.UNLOCK,
            now = 2000L
        )
        assertEquals(AutoBackupResult.Skipped("not_due"), skippedUnlock)

        // Simulate cancelled 1.5s debounce before lock after an edit
        mgr.markPendingChange()
        assertTrue(mgr.getConfig().pendingChange)
        assertTrue(mgr.isDue(mgr.getConfig(), AutoBackupTrigger.UNLOCK, now = 2000L))

        val retriedUnlock = mgr.runBackup(
            listOf(PasswordItem(service = "Edited", username = "u", password = "p2")),
            emptyList(),
            trigger = AutoBackupTrigger.UNLOCK,
            now = 2500L
        )
        assertTrue(retriedUnlock is AutoBackupResult.Written)
        assertFalse(mgr.getConfig().pendingChange)
        val restored = VaultRepository.decryptBackupData(fakeFiles.values.single(), "orchard-frost-nectar")
        assertEquals("Edited", restored.passwords.single().service)

        // Subsequent unlock with no new edits skips again
        val afterClear = mgr.runBackup(
            listOf(PasswordItem(service = "Edited", username = "u", password = "p2")),
            emptyList(),
            trigger = AutoBackupTrigger.UNLOCK,
            now = 3000L
        )
        assertEquals(AutoBackupResult.Skipped("not_due"), afterClear)

        // Concurrent edit during in-flight write must keep pendingChange set
        mgr.markPendingChange()
        var triggeredOnce = false
        onWriteHook = {
            if (!triggeredOnce) {
                triggeredOnce = true
                mgr.markPendingChange()
            }
        }
        val duringConcurrent = mgr.runBackup(
            listOf(PasswordItem(service = "Edited2", username = "u", password = "p3")),
            emptyList(),
            trigger = AutoBackupTrigger.CHANGE,
            now = 3500L
        )
        assertTrue(duringConcurrent is AutoBackupResult.Written)
        assertTrue(mgr.getConfig().pendingChange)

        // A backup scheduled before the next edit must leave that edit pending even if it starts later.
        onWriteHook = null
        val staleSequence = mgr.captureChangeSequence()
        mgr.markPendingChange()
        val staleWrite = mgr.runBackup(
            listOf(PasswordItem(service = "Old snapshot", username = "u", password = "p3")),
            emptyList(),
            trigger = AutoBackupTrigger.MANUAL,
            now = 4000L,
            snapshotSequence = staleSequence
        )
        assertEquals(AutoBackupResult.Skipped("stale_snapshot"), staleWrite)
        assertTrue(mgr.getConfig().pendingChange)

        val latest = listOf(PasswordItem(service = "Newest edit", username = "u", password = "p4"))
        val retry = mgr.runBackup(latest, emptyList(), trigger = AutoBackupTrigger.UNLOCK, now = 4500L)
        assertTrue(retry is AutoBackupResult.Written)
        assertEquals(latest, VaultRepository.decryptBackupData(fakeFiles.values.single(), "orchard-frost-nectar").passwords)
        assertFalse(mgr.getConfig().pendingChange)
    }

    @Test
    fun totpElapsedWholeSecondsDoesNotRollOverEarly() {
        val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        assertEquals(29L, TotpEngine.currentEpochSeconds(29_999L))
        assertEquals(29L, TotpEngine.currentEpochSeconds(29_500L))
        assertEquals(30L, TotpEngine.currentEpochSeconds(30_000L))

        val beforeBoundary = TotpEngine.getTOTPDetails(secret, TotpEngine.currentEpochSeconds(29_999L))
        val atWindowStart = TotpEngine.getTOTPDetails(secret, 0L)
        val atBoundary = TotpEngine.getTOTPDetails(secret, TotpEngine.currentEpochSeconds(30_000L))

        assertEquals(atWindowStart.code, beforeBoundary.code)
        assertEquals(1, beforeBoundary.remainingSeconds)
        assertNotEquals(atWindowStart.code, atBoundary.code)
        assertEquals(30, atBoundary.remainingSeconds)
    }

    @Test
    fun deleteVaultFileDeletesArtifactsAndThrowsOnUndeletableTarget() {
        val dir = tempFolder.newFolder("vault_erase")
        val repo = VaultRepository(dir)
        val vk = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val initialData = repo.createNewVault("Master#1234", vk)
        repo.savePreRestoreSnapshot(initialData, vk)
        assertTrue(repo.vaultExists())
        assertTrue(repo.preRestoreSnapshotExists())

        repo.deleteVaultFile()
        assertFalse(repo.vaultExists())
        assertFalse(repo.preRestoreSnapshotExists())

        // A non-empty directory named vault_v1.enc causes File.delete() to return false
        val blockedDir = java.io.File(dir, VaultRepository.VAULT_FILENAME).apply { mkdirs() }
        java.io.File(blockedDir, "lock.marker").writeText("locked")
        var threw = false
        try {
            repo.deleteVaultFile()
        } catch (e: java.io.IOException) {
            threw = e.message?.contains(VaultRepository.VAULT_FILENAME) == true
        }
        assertTrue(threw)
        assertTrue(blockedDir.exists())
    }

    @Test
    fun totpMigrationVarintBoundsProtoDefaultsAndJsonNullSafety() {
        // Large 32-bit unsigned varint length must fail cleanly without Int overflow or crash
        val overflowPayload = byteArrayOf(
            0x0A,
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x0F
        )
        val overflowB64 = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(overflowPayload)
        val overflowRes = TotpEngine.parseGoogleAuthMigrationUri("otpauth-migration://offline?data=$overflowB64")
        assertTrue(overflowRes is GoogleAuthMigrationResult.Error)

        // Proto3 UNSPECIFIED enum defaults (algorithm=0, digits=0, type=0) should parse cleanly as SHA1/6/TOTP
        val secretBytes = "Hello!".toByteArray(StandardCharsets.US_ASCII)
        val inner = byteArrayOf(
            0x0A, secretBytes.size.toByte(), *secretBytes,
            0x12, 7, *("user@gh".toByteArray(StandardCharsets.US_ASCII)),
            0x1A, 6, *("GitHub".toByteArray(StandardCharsets.US_ASCII)),
            0x20, 0, // algorithm = UNSPECIFIED
            0x28, 0, // digits = UNSPECIFIED
            0x30, 0  // type = UNSPECIFIED
        )
        val outer = byteArrayOf(0x0A, inner.size.toByte(), *inner)
        val defaultB64 = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(outer)
        val defaultRes = TotpEngine.parseGoogleAuthMigrationUri("otpauth-migration://offline?data=$defaultB64")
        assertTrue(defaultRes is GoogleAuthMigrationResult.Ok)
        assertEquals(1, (defaultRes as GoogleAuthMigrationResult.Ok).accounts.size)

        // Root JSON arrays and JSON null values must not coerce into "null" strings
        assertTrue(TotpEngine.parseAuthenticatorExportFile("""[{"secret":"JBSWY3DPEHPK3PXP"}]""") is AuthenticatorFileParseResult.Error)
        val aegisNulls = """{"db":{"entries":[{"type":"totp","name":null,"issuer":null,"note":null,"info":{"secret":"JBSWY3DPEHPK3PXP","algo":null,"digits":null,"period":null}}]}}"""
        val parsedNulls = TotpEngine.parseAuthenticatorExportFile(aegisNulls) as AuthenticatorFileParseResult.Ok
        val acct = parsedNulls.accounts.single()
        assertEquals("Imported 2FA", acct.service)
        assertEquals("Imported 2FA", acct.username)
    }

    @Test
    fun authEngineMonotonicLockoutFailClosedAndCbcAutoUpgrade() {
        var elapsedMs = 10_000L
        val store = InMemoryStore()
        val auth = AuthEngine(store, monotonicClockMs = { elapsedMs })
        val vaultKey = auth.generateVaultKey()

        // Modern save uses AES-GCM
        auth.savePasswordWrap(vaultKey, "Master#Pass1")
        val modernWrapped = JSONObject(store.getItem(AuthEngine.KEY_WRAP_PASSWORD)!!).getString("wrappedKey")
        assertTrue(VaultCrypto.isAesGcmPayload(modernWrapped))

        // Legacy AES-CBC + 1000-iteration wrap auto-upgrades both iterations and cipher to GCM
        val legacySalt = VaultCrypto.getRandomHex(16)
        val legacyDerived = VaultCrypto.pbkdf2("OldPw!", legacySalt, VaultCrypto.LEGACY_PBKDF2_ITERATIONS)
        val legacyCbcWrap = VaultCrypto.encryptAesCbcWithKeyHex(vaultKey, legacyDerived)
        assertFalse(VaultCrypto.isAesGcmPayload(legacyCbcWrap))
        store.setItem(
            AuthEngine.KEY_WRAP_PASSWORD,
            JSONObject().put("saltHex", legacySalt).put("wrappedKey", legacyCbcWrap).toString()
        )
        assertEquals(vaultKey, auth.unwrapWithPassword("OldPw!"))
        val upgradedObj = JSONObject(store.getItem(AuthEngine.KEY_WRAP_PASSWORD)!!)
        assertEquals(VaultCrypto.DEFAULT_PBKDF2_ITERATIONS, upgradedObj.getInt("iterations"))
        assertTrue(VaultCrypto.isAesGcmPayload(upgradedObj.getString("wrappedKey")))

        // Monotonic lockout resists unelapsed monotonic time and does not mutate state while locked
        repeat(4) { auth.recordFailedAttempt(5, 30_000L) }
        val firstLocked = auth.recordFailedAttempt(5, 30_000L)
        assertEquals(0, firstLocked.failedAttempts)
        assertTrue(firstLocked.lockedUntil > 0L)
        val rawBefore = store.getItem(AuthEngine.KEY_LOCKOUT)
        val lockedAgain = auth.recordFailedAttempt(5, 30_000L)
        assertEquals(0, lockedAgain.failedAttempts)
        assertTrue(lockedAgain.lockedUntil > 0L)
        assertEquals(rawBefore, store.getItem(AuthEngine.KEY_LOCKOUT))
        elapsedMs += 15_000L
        var blocked = false
        try {
            auth.unwrapWithPassword("OldPw!")
        } catch (_: IllegalStateException) {
            blocked = true
        }
        assertTrue(blocked)

        // Advance monotonic clock past lockout duration -> unlocks
        elapsedMs += 20_000L
        assertEquals(vaultKey, auth.unwrapWithPassword("OldPw!"))

        // Corrupt / unreadable on-disk lockout must fail closed
        store.rawStoredKeys.add(AuthEngine.KEY_LOCKOUT)
        store.map.remove(AuthEngine.KEY_LOCKOUT)
        val failClosed = auth.getLockoutState()
        assertTrue(failClosed.lockedUntil > 0L)
    }

    @Test
    fun safWriteKeepsFallbackCopyWhenPrimaryTargetIsReadOnly() {
        class ReadOnlyPrimaryDoc(
            override val uri: String,
            override var name: String?,
            private val writable: Boolean,
            var data: ByteArray = byteArrayOf(),
            private val onRemove: (ReadOnlyPrimaryDoc) -> Unit
        ) : SafDocHandle {
            override fun exists(): Boolean = true
            override fun canWrite(): Boolean = writable
            override fun renameTo(newName: String): Boolean = false
            override fun delete(): Boolean {
                if (!writable) return false
                onRemove(this)
                return true
            }
            override fun readBytes(): ByteArray = data.copyOf()
            override fun writeBytes(bytes: ByteArray, overwritingExisting: Boolean) {
                if (!writable) throw java.io.IOException("Read-only primary")
                data = bytes.copyOf()
            }
        }

        val docs = mutableListOf<ReadOnlyPrimaryDoc>()
        var nextId = 1
        lateinit var primaryDoc: ReadOnlyPrimaryDoc
        primaryDoc = ReadOnlyPrimaryDoc("uri://${nextId++}", AutoBackupManager.AUTO_BACKUP_FILENAME, writable = false, data = "OLD".toByteArray()) {
            docs.remove(it)
        }
        docs.add(primaryDoc)

        val dir = object : SafDirOps {
            override fun listFiles(): List<SafDocHandle> = docs.toList()
            override fun findFile(name: String): SafDocHandle? = docs.firstOrNull { it.name == name }
            override fun findSingleUri(uri: String): SafDocHandle? = docs.firstOrNull { it.uri == uri }
            override fun createFile(mimeType: String, name: String): SafDocHandle? {
                val createdName = if (name == AutoBackupManager.AUTO_BACKUP_FILENAME) "vaultx-auto-backup (1).vxb" else name
                val doc = ReadOnlyPrimaryDoc("uri://${nextId++}", createdName, writable = true) { docs.remove(it) }
                docs.add(doc)
                return doc
            }
        }

        val savedUri = writeSingleBackupSafely(
            dir = dir,
            existingFileUri = primaryDoc.uri,
            fileName = AutoBackupManager.AUTO_BACKUP_FILENAME,
            mimeType = "application/vnd.vaultx.backup",
            contents = "NEW_BACKUP_DATA"
        )
        val kept = docs.firstOrNull { it.uri == savedUri }
        assertNotNull(kept)
        assertEquals("vaultx-auto-backup (1).vxb", kept!!.name)
        assertEquals("NEW_BACKUP_DATA", kept.data.toString(StandardCharsets.UTF_8))
    }

    @Test
    fun tagDeletionTargetProtectsActiveTargetAndAllowsDeletingGoogle() {
        val store = InMemoryStore()
        val prefs = VaultPreferences(store)
        val allCats = Categories.getEffectiveCategories()

        // Default target is "google": google is protected, general can be deleted.
        val defaultTarget = Categories.resolveDeletionTarget(prefs.getDefaultDeleteCategory(), allCats)
        assertEquals("google", defaultTarget.id)
        assertFalse(Categories.canDeleteCategory("google", defaultTarget.id, allCats))
        assertTrue(Categories.canDeleteCategory("general", defaultTarget.id, allCats))

        // Switch Tag Deletion Target to "general": google becomes deletable, general becomes protected.
        prefs.setDefaultDeleteCategory("general")
        val updatedTarget = Categories.resolveDeletionTarget(prefs.getDefaultDeleteCategory(), allCats)
        assertEquals("general", updatedTarget.id)
        assertTrue(Categories.canDeleteCategory("google", updatedTarget.id, allCats))
        assertFalse(Categories.canDeleteCategory("general", updatedTarget.id, allCats))

        // After deleting "google" in that workspace, general remains protected; deleting down to 1 tag protects the last tag too.
        val withoutGoogle = Categories.getEffectiveCategories(deletedCategories = listOf("google"))
        val afterGoogleDeletedTarget = Categories.resolveDeletionTarget(prefs.getDefaultDeleteCategory(), withoutGoogle)
        assertEquals("general", afterGoogleDeletedTarget.id)
        assertFalse(Categories.canDeleteCategory("general", afterGoogleDeletedTarget.id, withoutGoogle))
        assertTrue(Categories.canDeleteCategory("banking", afterGoogleDeletedTarget.id, withoutGoogle))

        val singleLeft = Categories.getEffectiveCategories(
            deletedCategories = Categories.list.map { it.id }.filter { it != "general" }
        )
        assertEquals(1, singleLeft.size)
        assertFalse(Categories.canDeleteCategory("general", "general", singleLeft))
    }

    @Test
    fun multiQuestionRecoveryRequiresAllAnswersInOrder() {
        val engine = AuthEngine(InMemoryStore())
        val vk = engine.generateVaultKey()
        val questions = listOf("First school?", "Favorite city?", "First pet?")
        val answers = listOf("Oakridge", "Kyoto", "Pixel")
        engine.saveRecoveryWrap(vk, questions, answers)

        assertEquals(questions, engine.loadRecoveryQuestions())
        assertEquals(vk, engine.unwrapWithRecovery(listOf(" oakridge ", "KYOTO", " pixel ")))
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            engine.unwrapWithRecovery(listOf("Oakridge"))
        }
    }

    @Test
    fun biometricEntryRequiresHardwareAuthAndKeystoreSuffix() {
        val valid = JSONObject()
            .put("scheme", "aes")
            .put("keystoreAlias", "key_v1")
            .put("usesKeystoreSuffix", true)
            .put("requireAuthentication", true)
            .put("ct", "AAAA")
            .put("iv", "BBBB")
            .put("tlen", 128)
            .toString()
        assertNotNull(SecureKeyValueStore.parseAuthenticatedBiometricEntry(valid))

        val unauthenticatedLegacy = JSONObject(valid).put("requireAuthentication", false).toString()
        assertNull(SecureKeyValueStore.parseAuthenticatedBiometricEntry(unauthenticatedLegacy))

        val missingAuthFlag = JSONObject(valid).apply { remove("requireAuthentication") }.toString()
        assertNull(SecureKeyValueStore.parseAuthenticatedBiometricEntry(missingAuthFlag))

        val noKeystoreSuffix = JSONObject(valid).put("usesKeystoreSuffix", false).toString()
        assertNull(SecureKeyValueStore.parseAuthenticatedBiometricEntry(noKeystoreSuffix))

        assertNull(SecureKeyValueStore.parseAuthenticatedBiometricEntry("not-json"))
    }

    @Test
    fun autoBackupSkipsStaleConfigWhenFolderChangesDuringBackup() = runBlocking {
        val store = InMemoryStore()
        lateinit var mgr: AutoBackupManager
        val saf = object : SafStorageAdapter {
            override fun writeSingleBackupFile(
                treeUri: String,
                existingFileUri: String?,
                fileName: String,
                mimeType: String,
                contents: String
            ): String {
                mgr.setDirectoryUri("content://tree/FolderB")
                return "$treeUri/$fileName"
            }

            override fun deleteFile(fileUri: String) = Unit
        }
        mgr = AutoBackupManager(store, saf)
        mgr.setDirectoryUri("content://tree/FolderA")
        mgr.setPassword("orchard-frost-nectar")
        mgr.setEnabled(true)
        mgr.markPendingChange()

        val result = mgr.runBackup(
            passwordsSnapshot = listOf(PasswordItem(service = "One", username = "u", password = "p")),
            cardsSnapshot = emptyList(),
            trigger = AutoBackupTrigger.CHANGE,
            now = 5_000L
        )

        assertEquals(AutoBackupResult.Skipped("stale_config"), result)
        assertNull(store.getItem("vaultx_auto_backup_single_file_uri"))
        assertEquals(0L, mgr.getConfig().lastBackupAt)
        assertTrue(mgr.getConfig().pendingChange)
    }

    @Test
    fun writeSingleBackupSafelyDoesNotDeleteForeignFolderUri() {
        var foreignDeleted = false
        val foreignDoc = object : SafDocHandle {
            override val uri: String = "content://tree/ForeignFolder/document/old-backup (1).vxb"
            override val name: String = "old-backup (1).vxb"
            override fun exists(): Boolean = true
            override fun canWrite(): Boolean = true
            override fun renameTo(newName: String): Boolean = false
            override fun delete(): Boolean {
                foreignDeleted = true
                return true
            }
            override fun readBytes(): ByteArray = ByteArray(0)
            override fun writeBytes(bytes: ByteArray, overwritingExisting: Boolean) = Unit
        }

        val currentDocs = mutableListOf<SafDocHandle>()
        fun makeDoc(uri: String, initName: String): SafDocHandle = object : SafDocHandle {
            private var currentName = initName
            private var bytes = ByteArray(0)
            override val uri: String = uri
            override val name: String get() = currentName
            override fun exists(): Boolean = currentDocs.any { it.uri == uri }
            override fun canWrite(): Boolean = true
            override fun renameTo(newName: String): Boolean {
                currentName = newName
                return true
            }
            override fun delete(): Boolean = currentDocs.removeAll { it.uri == uri }
            override fun readBytes(): ByteArray = bytes.copyOf()
            override fun writeBytes(bytes: ByteArray, overwritingExisting: Boolean) {
                this.bytes = bytes.copyOf()
            }
        }
        var nextId = 1
        val dir = object : SafDirOps {
            override fun listFiles(): List<SafDocHandle> = currentDocs.toList()
            override fun findFile(name: String): SafDocHandle? = currentDocs.firstOrNull { it.name == name }
            override fun findSingleUri(uri: String): SafDocHandle? =
                currentDocs.firstOrNull { it.uri == uri } ?: if (uri == foreignDoc.uri) foreignDoc else null
            override fun createFile(mimeType: String, name: String): SafDocHandle {
                val doc = makeDoc("content://tree/CurrentFolder/document/${nextId++}", name)
                currentDocs.add(doc)
                return doc
            }
        }

        val writtenUri = writeSingleBackupSafely(
            dir = dir,
            existingFileUri = foreignDoc.uri,
            fileName = AutoBackupManager.AUTO_BACKUP_FILENAME,
            mimeType = "application/vnd.vaultx.backup",
            contents = "CURRENT_BACKUP"
        )
        assertFalse(foreignDeleted)
        assertTrue(writtenUri.startsWith("content://tree/CurrentFolder/"))
    }
}
