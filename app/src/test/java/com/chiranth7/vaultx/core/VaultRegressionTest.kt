package com.chiranth7.vaultx.core

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VaultRegressionTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val key = "ab".repeat(32)
    private val passphrase = "orchard-frost-nectar"
    private val user = VaultUser(email = "destination@example.test", passwordHash = "local-only")
    private val entry = PasswordItem(service = "Portal", username = "alice", password = "synthetic")

    @Test
    fun setupPreservesLiveVaultAndDoesNotTouchUnlockRecords() {
        val dir = folder.newFolder()
        val repo = VaultRepository(dir)
        repo.saveVault(VaultData(user = user, passwords = listOf(entry)), key)
        val file = File(dir, VaultRepository.VAULT_FILENAME)
        val original = file.readBytes()
        assertThrows(IllegalStateException::class.java) {
            repo.createNewVault(passphrase, "cd".repeat(32)) { fail("Setup tried to replace unlock records") }
        }
        assertArrayEquals(original, file.readBytes())
        assertEquals(entry, repo.decryptVaultWithKey(key).passwords.single())
    }

    @Test
    fun setupPreservesEmptyOrStagedVaultArtifacts() {
        for (name in listOf("vault_v1.enc", "vault_v1.enc.bak", "vault_v1.enc.tmp", "vault_pre_restore.enc")) {
            val dir = folder.newFolder()
            val repo = VaultRepository(dir)
            val file = File(dir, name).apply { writeText("") }
            assertTrue(name, repo.vaultExists())
            assertThrows(IllegalStateException::class.java) {
                repo.createNewVault(passphrase, key) { fail("Setup tried to replace unlock records") }
            }
            assertTrue(file.isFile)
            assertEquals(0L, file.length())
        }
    }

    @Test
    fun editsUseStableIdentityAfterOtherEntriesMove() {
        val sameValues = entry.copy(id = "distinct-entry")
        val vault = VaultData(user = user, passwords = listOf(sameValues, entry))
        val edited = vault.replaceEditedPassword(entry, entry.copy(password = "updated", id = "ignored"))
        assertEquals(sameValues, edited.passwords.first())
        assertEquals(entry.id, edited.passwords.last().id)
        assertEquals("updated", edited.passwords.last().password)
    }

    @Test
    fun staleEditReportsRemovalOrConcurrentModification() {
        val replacement = entry.copy(id = "replacement")
        val changed = entry.copy(password = "changed elsewhere")
        for (existing in listOf(emptyList(), listOf(replacement), listOf(changed))) {
            val vault = VaultData(user = user, passwords = existing)
            assertThrows(IllegalStateException::class.java) {
                vault.replaceEditedPassword(entry, entry.copy(password = "stale edit"))
            }
            assertEquals(existing, vault.passwords)
        }
    }

    @Test
    fun legacyAndDuplicateIdsAreAssignedAndPersistedOnSave() {
        val json = JSONObject().put("user", user.toJson()).put("passwords", org.json.JSONArray()
            .put(entry.toJson().apply { remove("id") })
            .put(entry.toJson())
            .put(entry.toJson()))
        val loaded = VaultData.fromJson(json)
        assertEquals(entry.id, loaded.passwords[1].id)
        assertEquals(3, loaded.passwords.map { it.id }.toSet().size)
        val repo = VaultRepository(folder.newFolder())
        repo.saveVault(loaded, key)
        assertEquals(loaded.passwords.map { it.id }, repo.decryptVaultWithKey(key).passwords.map { it.id })
    }

    @Test
    fun csvRejectsMalformedQuotesBeforeReturningAnyEntries() {
        val header = "name,url,username,password,notes\r\n"
        val valid = "\r\nNext,https://next.test,bob,other,ok"
        for (bad in listOf("First,https://first.test,alice,pw,\"unclosed", "First,https://first.test,alice,pw,un\"expected",
            "First,https://first.test,alice,pw,\"closed\"trailing")) {
            val result = CsvImporter.parsePasswordCsv(header + bad + valid)
            assertTrue(result is CsvPasswordImportResult.Error)
            assertTrue((result as CsvPasswordImportResult.Error).error.contains("line 2"))
        }
    }

    @Test
    fun csvSupportsBomCrLfEscapedQuotesAndPasswordWhitespace() {
        val csv = "\uFEFFname,url,username,password,notes\r\nPortal,https://portal.test,alice,\" pass \"\"quoted\"\" \",\"one\r\ntwo\""
        val result = CsvImporter.parsePasswordCsv(csv, workspace = "Work", now = 123L) as CsvPasswordImportResult.Ok
        val item = result.items.single()
        assertEquals(" pass \"quoted\" ", item.password)
        assertEquals("one\r\ntwo", item.notes)
        assertEquals("Work", item.workspace)
        assertEquals(123L, item.createdAt)
        assertEquals(0, result.skippedTotp)
    }

    @Test
    fun csvReportsUnsupportedAndInvalidTotpButKeepsValidSecrets() {
        val header = "name,username,password,totp\n"
        val otp = "otpauth://totp/Portal?secret=JBSWY3DPEHPK3PXP"
        val csv = header + "Valid,alice,a,$otp\nParam8,eve,e,$otp&digits=8&algorithm=SHA256\nUnsupported,bob,b,$otp&algorithm=MD5\nInvalid,carol,c,000000\nEmpty,dan,d,"
        val result = CsvImporter.parsePasswordCsv(csv) as CsvPasswordImportResult.Ok
        assertEquals(5, result.items.size)
        assertEquals(2, result.skippedTotp)
        assertEquals("JBSWY3DPEHPK3PXP", result.items[0].totpSecret)
        assertEquals("JBSWY3DPEHPK3PXP", result.items[1].totpSecret)
        assertEquals(8, result.items[1].totpDigits)
        assertEquals("SHA256", result.items[1].totpAlgorithm)
        result.items.drop(2).forEach { assertNull(it.totpSecret) }
    }

    @Test
    fun csvDuplicatesKeepDifferentDomainsAndTwoFactorData() {
        val existing = entry.copy(website = "https://first.test", totpSecret = "JBSWY3DPEHPK3PXP")
        assertTrue(CsvImporter.isDuplicate(existing, existing.copy(id = "imported")))
        assertFalse(CsvImporter.isDuplicate(existing, existing.copy(website = "https://second.test")))
        assertFalse(CsvImporter.isDuplicate(existing, existing.copy(workspace = "Work")))
        assertFalse(CsvImporter.isDuplicate(existing, existing.copy(notes = "Different")))
        assertFalse(CsvImporter.isDuplicate(existing, existing.copy(totpSecret = null)))
    }

    @Test
    fun walletNumbersAndSensitiveFieldsRequireOptInEvenForCustomCards() {
        val card = CardItem("custom", title = "Test Wallet", holderName = "Alice", number = "123456789",
            fields = listOf(CardField("CVV", "701"), CardField("ATM PIN", "1010"),
                CardField("Private field", "9001", isSensitive = true), CardField("Issuer", "Test Bank")))
        val fields = card.shareableFields()
        val selected = fields.filterNot { it.sensitive }.map { it.key }.toSet()
        assertEquals(setOf("holderName"), selected)
        fields.filter { it.sensitive }.forEach { assertFalse(it.preview.contains(it.value)) }
        assertEquals("Test Wallet\nHolder Name: Alice\nIssuer: Test Bank\n", card.shareText(selected + "field_3"))
        assertEquals("Test Wallet\nCard / ID Number: 123456789\n", card.shareText(setOf("number")))
        assertEquals("Test Wallet\n", card.shareText(emptySet()))
    }

    @Test
    fun restoreHonorsExplicitFalseAndEmptyMetadata() {
        val destination = VaultData(user = user, customSpaces = listOf("Travel"), hideWorkSpace = true,
            customTags = listOf("Old tag"), deletedCategories = listOf("old"),
            workspaceCustomTags = mapOf("Travel" to listOf("Old")),
            workspaceDeletedCategories = mapOf("Work" to listOf("old")),
            categoryOverrides = mapOf("Old" to "work"))
        val workEntry = entry.copy(workspace = "Work")
        val encoded = VaultRepository.encryptBackupData(listOf(workEntry), emptyList(), passphrase)
        val restored = VaultRepository.decryptBackupData(encoded, passphrase).restoreInto(destination)
        assertEquals(user, restored.user)
        assertEquals(workEntry, restored.passwords.single())
        assertEquals(listOf("Personal", "Work"), restored.getEffectiveWorkspaces())
        assertTrue(restored.customSpaces.isEmpty())
        assertTrue(restored.workspaceCustomTags.isEmpty())
        assertTrue(restored.workspaceDeletedCategories.isEmpty())
        assertTrue(restored.categoryOverrides.isEmpty())
        assertTrue(restored.getWorkspaceCustomTags("Personal").isEmpty())
        assertTrue(restored.getWorkspaceDeletedCategories("Personal").isEmpty())
    }

    @Test
    fun legacyRestoreShowsWorkEntriesAndKeepsMissingMetadata() {
        val destination = VaultData(user = user, customSpaces = listOf("Travel"), hideWorkSpace = true,
            workspaceCustomTags = mapOf("Travel" to listOf("Keep")))
        val card = CardItem("work-id", title = "Work card", holderName = "Alice", number = "1", workspace = "work")
        val emptyLegacy = BackupPayload(emptyList(), emptyList()).restoreInto(destination)
        assertTrue(emptyLegacy.hideWorkSpace)
        val withCard = BackupPayload(emptyList(), listOf(card)).restoreInto(destination)
        assertFalse(withCard.hideWorkSpace)
        assertEquals(listOf("Travel"), withCard.customSpaces)
        assertEquals(listOf("Keep"), withCard.getWorkspaceCustomTags("Travel"))
    }

    @Test
    fun unverifiedV20RequiresExplicitConsentAndUnknownVersionsAlwaysFail() {
        val salt = "a7".repeat(16)
        val iterations = 10_000
        val keyHex = VaultCrypto.pbkdf2(passphrase, salt, iterations)
        val (iv, ciphertext) = VaultCrypto.encryptAesCbcWithKeyHex("""{"passwords":[],"cards":[]}""", keyHex).split(':', limit = 2)
        fun backup(version: String): String = JSONObject().put("version", version).put("salt", salt)
            .put("iv", iv).put("ciphertext", ciphertext).put("iterations", iterations).toString()
        for (unsupported in listOf("", "1.0", "2.3", "99")) {
            assertThrows(IllegalStateException::class.java) {
                VaultRepository.decryptBackupData(backup(unsupported), passphrase, allowUnverifiedLegacy = true)
            }
        }
        assertThrows(IllegalStateException::class.java) { VaultRepository.decryptBackupData(backup("2.0"), passphrase) }
        val accepted = VaultRepository.decryptBackupData(backup("2.0"), passphrase, allowUnverifiedLegacy = true)
        assertNull(accepted.hideWorkSpace)
        assertTrue(accepted.passwords.isEmpty())
        for (version in listOf("2.1", "2.2")) {
            assertThrows(IllegalStateException::class.java) {
                VaultRepository.decryptBackupData(backup(version), passphrase, allowUnverifiedLegacy = true)
            }
        }
    }

    @Test
    fun weakPatternsAreFlaggedAndNewBackupPassphrasesNeedLength() {
        for (weak in listOf("Password123!", "Qwerty12345678!", "1234567890123456", "Correct Horse Battery Staple", "123!123!123!123!", "!!!!!!!!!!!!!!!!")) {
            assertEquals(weak, PasswordStrengthLevel.WEAK, PasswordStrength.checkPasswordStrength(weak).strength)
            assertFalse(weak, PasswordStrength.isValidNewBackupPassphrase(weak))
        }
        assertFalse(PasswordStrength.isValidNewBackupPassphrase("aB9#"))
        assertTrue(PasswordStrength.isValidNewBackupPassphrase(passphrase))
    }

    @Test
    fun generatorHonorsEveryCharacterClassCombinationAtSupportedLengths() {
        for (mask in 1..15) {
            val options = GeneratePasswordOptions(mask and 1 != 0, mask and 2 != 0, mask and 4 != 0, mask and 8 != 0)
            for (length in listOf(8, 14, 24, 64, 128)) {
                val value = PasswordStrength.generateSecurePassword(length, options)
                assertEquals(length, value.length)
                assertEquals(options.uppercase, value.any(Char::isUpperCase))
                assertEquals(options.lowercase, value.any(Char::isLowerCase))
                assertEquals(options.numbers, value.any(Char::isDigit))
                assertEquals(options.symbols, value.any { !it.isLetterOrDigit() })
            }
        }
        assertEquals(24, PasswordStrength.generateBackupPassphrase().length)
    }

    @Test
    fun cardIdsRepairNullBlankAndDuplicatesOnLoad() {
        val nullIdCard = CardItem.fromJson(JSONObject("""{"id":null,"title":"Null Id"}"""))
        val blankIdCard = CardItem.fromJson(JSONObject("""{"id":"   ","title":"Blank Id"}"""))
        assertTrue(nullIdCard.id.isNotBlank())
        assertFalse(nullIdCard.id.equals("null", ignoreCase = true))
        assertTrue(blankIdCard.id.isNotBlank())

        val vaultJson = JSONObject()
            .put("user", user.toJson())
            .put(
                "cards",
                org.json.JSONArray()
                    .put(JSONObject("""{"id":null,"title":"One"}"""))
                    .put(JSONObject("""{"id":"   ","title":"Two"}"""))
                    .put(JSONObject("""{"id":"dup-card","title":"Three"}"""))
                    .put(JSONObject("""{"id":"dup-card","title":"Four"}"""))
            )
        val loaded = VaultData.fromJson(vaultJson)
        assertEquals(4, loaded.cards.size)
        assertEquals(4, loaded.cards.map { it.id }.toSet().size)
    }

    @Test
    fun healthAnalyzerCsvHostAndShortPasswordsBehaveConsistently() {
        val workEntry = entry.copy(password = "1234", workspace = "Work")
        val report = PasswordHealthAnalyzer.analyze(listOf(workEntry), " work ")
        assertEquals(1, report.totalChecked)
        assertEquals(1, report.weakItems.size)

        val csv = "name,url,username,password,totp\n,https://user:secret@sub.example.com:8443/login?a=1#frag,alice,pw,jbsw y3dp ehp k3pxp\n"
        val parsed = CsvImporter.parsePasswordCsv(csv, workspace = " work ") as CsvPasswordImportResult.Ok
        val imported = parsed.items.single()
        assertEquals("Work", imported.workspace)
        assertEquals("sub.example.com", imported.service)
        assertTrue(
            CsvImporter.isDuplicate(
                imported.copy(id = "existing", totpSecret = "JBSWY3DPEHPK3PXP"),
                imported
            )
        )

        assertEquals(1, PasswordStrength.generateSecurePassword(0, GeneratePasswordOptions(true, true, true, true)).length)
        for (len in 1..3) {
            val shortPw = PasswordStrength.generateSecurePassword(len, GeneratePasswordOptions(true, true, true, true))
            assertEquals(len, shortPw.length)
        }
    }

    @Test
    fun decryptVaultFallsBackToBackupFileAndBackupPayloadIgnoresJsonNulls() {
        val dir = folder.newFolder()
        val repo = VaultRepository(dir)
        val first = VaultData(user = user, passwords = listOf(entry))
        val second = VaultData(user = user, passwords = listOf(entry.copy(password = "updated")))
        repo.saveVault(first, key)
        repo.saveVault(second, key)

        val primary = File(dir, VaultRepository.VAULT_FILENAME)
        val backup = File(dir, "${VaultRepository.VAULT_FILENAME}.bak")
        backup.writeBytes(primary.readBytes())
        assertTrue(primary.delete())

        val recovered = repo.decryptVaultWithKey(key)
        assertEquals(listOf(entry.copy(password = "updated")), recovered.passwords)
        assertTrue(primary.isFile)

        val salt = "b8".repeat(16)
        val iterations = 10_000
        val keyHex = VaultCrypto.pbkdf2(passphrase, salt, iterations)
        val (iv, ciphertext) = VaultCrypto.encryptAesCbcWithKeyHex(
            """{"passwords":[],"cards":[],"hideWorkSpace":null,"categoryOverrides":null}""",
            keyHex
        ).split(':', limit = 2)
        val backupJson = JSONObject()
            .put("version", "2.0")
            .put("salt", salt)
            .put("iv", iv)
            .put("ciphertext", ciphertext)
            .put("iterations", iterations)
            .toString()
        val payload = VaultRepository.decryptBackupData(backupJson, passphrase, allowUnverifiedLegacy = true)
        assertNull(payload.hideWorkSpace)
        assertNull(payload.categoryOverrides)
    }

    @Test
    fun createNewVaultRollsBackVaultFileWhenUnlockSetupFails() {
        val dir = folder.newFolder()
        val repo = VaultRepository(dir)
        assertThrows(IllegalStateException::class.java) {
            repo.createNewVault(passphrase, key) {
                throw IllegalStateException("keystore failure")
            }
        }
        assertFalse(repo.vaultExists())
        assertFalse(File(dir, VaultRepository.VAULT_FILENAME).exists())
        assertFalse(File(dir, "${VaultRepository.VAULT_FILENAME}.tmp").exists())
    }

    @Test
    fun undoRestoreDoesNotReactivatePreviouslyTrashedBackupEntries() {
        val dir = folder.newFolder()
        val repo = VaultRepository(dir)
        val trashedPw = entry.copy(id = "pw-1", service = "Old Deleted")
        val keptDeletedPw = entry.copy(id = "pw-2", service = "Kept Trash")
        val trashedCard = CardItem(id = "card-1", title = "Old Card", holderName = "Alice", number = "4111111111111111")
        val before = VaultData(
            user = user,
            recentlyDeleted = listOf(
                DeletedVaultItem.Entry(trashedPw, deletedAt = 100L),
                DeletedVaultItem.Entry(keptDeletedPw, deletedAt = 110L),
                DeletedVaultItem.Wallet(trashedCard, deletedAt = 120L)
            )
        )
        repo.savePreRestoreSnapshot(before, key)

        val payload = BackupPayload(
            passwords = listOf(trashedPw.copy(service = "Backup Active")),
            cards = listOf(trashedCard.copy(title = "Backup Active Card"))
        )
        val afterRestore = payload.restoreInto(before)
        // Backup-restored active items are not duplicated in Recently Deleted
        assertEquals(
            listOf("pw-2"),
            afterRestore.recentlyDeleted.filterIsInstance<DeletedVaultItem.Entry>().map { it.item.id }
        )
        assertTrue(afterRestore.recentlyDeleted.filterIsInstance<DeletedVaultItem.Wallet>().isEmpty())

        // Trashing & permanently deleting the restored active entry keeps it absent after Undo Restore
        val afterTrashPw = afterRestore.trashPasswords(setOf("pw-1"))
        val newTrashPwId = afterTrashPw.recentlyDeleted.first { it is DeletedVaultItem.Entry && it.item.id == "pw-1" }.trashId
        val imported = afterTrashPw.permanentlyDelete(newTrashPwId)
        repo.saveVault(imported, key)

        val reverted = repo.restorePreRestoreSnapshot(key)
        assertTrue(reverted.passwords.isEmpty())
        assertTrue(reverted.cards.isEmpty())
        assertEquals(
            listOf("pw-2"),
            reverted.recentlyDeleted.filterIsInstance<DeletedVaultItem.Entry>().map { it.item.id }
        )
        assertEquals(
            listOf("card-1"),
            reverted.recentlyDeleted.filterIsInstance<DeletedVaultItem.Wallet>().map { it.item.id }
        )
    }

    @Test
    fun restorePreRestoreSnapshotPreservesCurrentUserCredentials() {
        val dir = folder.newFolder()
        val repo = VaultRepository(dir)
        val oldUser = user.copy(passwordHash = "old-hash", passwordSaltHex = "11".repeat(16))
        val newUser = user.copy(passwordHash = "new-hash", passwordSaltHex = "22".repeat(16))
        val snapshotVault = VaultData(user = oldUser, passwords = listOf(entry))
        val currentVault = VaultData(user = newUser, passwords = emptyList())
        repo.savePreRestoreSnapshot(snapshotVault, key)
        repo.saveVault(currentVault, key)

        val restored = repo.restorePreRestoreSnapshot(key)
        assertEquals(newUser, restored.user)
        assertEquals(listOf(entry), restored.passwords)
    }

    @Test
    fun healthAnalyzerSkipsEmptyPasswordEntriesFromTotalChecked() {
        val totpOnly = entry.copy(id = "totp-only", service = "GitHub 2FA", password = "", totpSecret = "JBSWY3DPEHPK3PXP")
        val strongEntry = entry.copy(id = "strong-1", service = "Email", password = "V!9xL#2mQ8pR@4zK")
        val report = PasswordHealthAnalyzer.analyze(listOf(totpOnly, strongEntry), "Personal")
        assertEquals(1, report.totalChecked)
        assertTrue(report.weakItems.isEmpty())
        assertTrue(report.reusedGroups.isEmpty())
    }

    @Test
    fun workspaceTagOrderPersistsAcrossJsonAndVxbBackup() {
        val dir = folder.newFolder()
        val repo = VaultRepository(dir)
        val initial = VaultData(
            user = user,
            workspaceCustomTags = mapOf("Personal" to listOf("Crypto", "Travel")),
            workspaceDeletedCategories = mapOf("Personal" to listOf("shopping")),
            workspaceTagOrder = mapOf(
                "Personal" to listOf("folder:travel", "cat:banking", "folder:crypto", "cat:other")
            )
        )
        repo.saveVault(initial, key)
        val reloaded = repo.decryptVaultWithKey(key)
        val ordered = reloaded.getOrderedWorkspaceTags("Personal")
        assertEquals(
            listOf("folder:travel", "cat:banking", "folder:crypto", "cat:other"),
            ordered.take(4).map { it.token }
        )
        assertFalse(ordered.any { it.token == "cat:shopping" })
        assertTrue(ordered.any { it.token == "cat:google" })

        val encryptedBackup = VaultRepository.encryptBackupData(
            passwords = reloaded.passwords,
            cards = reloaded.cards,
            passphrase = passphrase,
            workspaceCustomTags = reloaded.backupWorkspaceCustomTags(),
            workspaceDeletedCategories = reloaded.backupWorkspaceDeletedCategories(),
            categoryOverrides = reloaded.categoryOverrides,
            workspaceTagOrder = reloaded.workspaceTagOrder
        )
        val restored = VaultRepository.decryptBackupData(encryptedBackup, passphrase)
            .restoreInto(VaultData(user = user))
        assertEquals(initial.workspaceTagOrder, restored.workspaceTagOrder)
        assertEquals("folder:travel", restored.getOrderedWorkspaceTags("Personal").first().token)

        val defaultOrderBackup = VaultRepository.encryptBackupData(
            passwords = emptyList(),
            cards = emptyList(),
            passphrase = passphrase,
            workspaceTagOrder = emptyMap()
        )
        val restoredDefaultOrder = VaultRepository.decryptBackupData(defaultOrderBackup, passphrase)
            .restoreInto(restored)
        assertTrue(restoredDefaultOrder.workspaceTagOrder.isEmpty())
    }

    @Test
    fun existingCustomTagNamedGeneralRemainsVisibleAlongsideBuiltInGeneral() {
        val generalCustomItem = entry.copy(id = "custom-gen-1", folder = "General", category = "other")
        val vaultWithCustomGeneral = VaultData(
            user = user,
            passwords = listOf(generalCustomItem),
            workspaceCustomTags = mapOf("Personal" to listOf("General", "Travel"))
        )
        val ordered = vaultWithCustomGeneral.getOrderedWorkspaceTags(
            "Personal",
            extraCustomFolders = listOf("General")
        )
        val tokens = ordered.map { it.token }
        assertTrue(tokens.contains("cat:general"))
        assertTrue(tokens.contains("folder:general"))
        assertEquals("General", ordered.first { it.token == "cat:general" }.displayLabel(ordered))
        assertEquals("General (Custom)", ordered.first { it.token == "folder:general" }.displayLabel(ordered))
        assertEquals("Travel", ordered.first { it.token == "folder:travel" }.displayLabel(ordered))
    }

    @Test
    fun masterPasswordUpdateReportsRollbackStatusAccurately() {
        val map = mutableMapOf<String, String>()
        var failMetaOnCounts = emptySet<Int>()
        var metaWrites = 0
        var failWrapOnCounts = emptySet<Int>()
        var mutateWrapBeforeThrowCounts = emptySet<Int>()
        var wrapWrites = 0
        val store = object : KeyValueStore {
            override fun getItem(key: String): String? = map[key]
            override fun setItem(key: String, value: String) {
                if (key == AuthEngine.KEY_META) {
                    metaWrites++
                    if (metaWrites in failMetaOnCounts) {
                        throw IllegalStateException("meta write failed ($metaWrites)")
                    }
                }
                if (key == AuthEngine.KEY_WRAP_PASSWORD) {
                    wrapWrites++
                    if (wrapWrites in failWrapOnCounts) {
                        if (wrapWrites in mutateWrapBeforeThrowCounts) {
                            map[key] = value
                        }
                        throw IllegalStateException("wrap write failed ($wrapWrites)")
                    }
                }
                map[key] = value
            }
            override fun deleteItem(key: String) {
                map.remove(key)
            }
            override fun clearVaultAuthItems() {
                map.clear()
            }
        }
        val auth = AuthEngine(store)
        val repo = VaultRepository(folder.newFolder())
        val oldPw = "old-master-pass-1"
        val newPw = "new-master-pass-2"
        val vk = auth.generateVaultKey()
        val oldSalt = "aa".repeat(16)
        val oldHash = VaultCrypto.hashPassword(oldPw, oldSalt)
        val initialVault = repo.createNewVault(oldPw, vk, saltHex = oldSalt, precomputedHash = oldHash) {
            auth.saveMeta(VaultMeta(email = "user@example.com", passwordHash = oldHash, passwordSaltHex = oldSalt))
            auth.savePasswordWrap(vk, oldPw)
        }
        val newSalt = "bb".repeat(16)
        val newHash = VaultCrypto.hashPassword(newPw, newSalt)
        val updatedVault = initialVault.copy(
            user = initialVault.user.copy(passwordHash = newHash, passwordSaltHex = newSalt)
        )

        // Case A: meta write fails, rollback succeeds -> existing password remains active
        failMetaOnCounts = setOf(metaWrites + 1)
        val errA = assertThrows(IllegalStateException::class.java) {
            com.chiranth7.vaultx.ui.executeMasterPasswordUpdate(
                currentVault = initialVault,
                updatedVault = updatedVault,
                vaultKey = vk,
                verifiedVaultKey = vk,
                currentPassword = oldPw,
                newPassword = newPw,
                newHash = newHash,
                newSaltHex = newSalt,
                repo = repo,
                auth = auth,
                onMarkPendingBackup = {}
            )
        }
        assertTrue(errA.message.orEmpty().contains("remains unchanged"))
        assertEquals(vk, auth.unwrapWithPassword(oldPw))
        assertEquals(oldHash, repo.decryptVaultWithKey(vk).user.passwordHash)

        // Case B: meta write fails AND wrap rollback fails -> error names active password
        failMetaOnCounts = setOf(metaWrites + 1)
        failWrapOnCounts = setOf(wrapWrites + 2)
        mutateWrapBeforeThrowCounts = emptySet()
        val errB = assertThrows(IllegalStateException::class.java) {
            com.chiranth7.vaultx.ui.executeMasterPasswordUpdate(
                currentVault = initialVault,
                updatedVault = updatedVault,
                vaultKey = vk,
                verifiedVaultKey = vk,
                currentPassword = oldPw,
                newPassword = newPw,
                newHash = newHash,
                newSaltHex = newSalt,
                repo = repo,
                auth = auth,
                onMarkPendingBackup = {}
            )
        }
        assertTrue(errB.message.orEmpty().contains("rollback could not restore"))
        assertTrue(errB.message.orEmpty().contains("NEW password"))
        assertEquals(vk, auth.unwrapWithPassword(newPw))

        // Restore old wrap before testing post-write wrap failures
        failWrapOnCounts = emptySet()
        failMetaOnCounts = emptySet()
        auth.savePasswordWrap(vk, oldPw)

        // Case C: wrap write mutates stored unlock record before throwing, rollback succeeds
        failWrapOnCounts = setOf(wrapWrites + 1)
        mutateWrapBeforeThrowCounts = setOf(wrapWrites + 1)
        val errC = assertThrows(IllegalStateException::class.java) {
            com.chiranth7.vaultx.ui.executeMasterPasswordUpdate(
                currentVault = initialVault,
                updatedVault = updatedVault,
                vaultKey = vk,
                verifiedVaultKey = vk,
                currentPassword = oldPw,
                newPassword = newPw,
                newHash = newHash,
                newSaltHex = newSalt,
                repo = repo,
                auth = auth,
                onMarkPendingBackup = {}
            )
        }
        assertTrue(errC.message.orEmpty().contains("remains unchanged"))
        assertEquals(vk, auth.unwrapWithPassword(oldPw))
        assertEquals(oldHash, repo.decryptVaultWithKey(vk).user.passwordHash)

        // Case D: wrap write mutates stored unlock record before throwing AND rollback fails -> NEW password flagged
        failWrapOnCounts = setOf(wrapWrites + 1, wrapWrites + 2)
        mutateWrapBeforeThrowCounts = setOf(wrapWrites + 1)
        val errD = assertThrows(IllegalStateException::class.java) {
            com.chiranth7.vaultx.ui.executeMasterPasswordUpdate(
                currentVault = initialVault,
                updatedVault = updatedVault,
                vaultKey = vk,
                verifiedVaultKey = vk,
                currentPassword = oldPw,
                newPassword = newPw,
                newHash = newHash,
                newSaltHex = newSalt,
                repo = repo,
                auth = auth,
                onMarkPendingBackup = {}
            )
        }
        assertTrue(errD.message.orEmpty().contains("rollback could not restore"))
        assertTrue(errD.message.orEmpty().contains("NEW password"))
        assertEquals(vk, auth.unwrapWithPassword(newPw))
    }

    @Test
    fun corruptedLockoutRecoversAfterTimeoutAndVaultExistsIgnoresStrayArtifacts() {
        val map = mutableMapOf<String, String>()
        val store = object : KeyValueStore {
            override fun getItem(key: String): String? = map[key]
            override fun setItem(key: String, value: String) {
                map[key] = value
            }
            override fun deleteItem(key: String) {
                map.remove(key)
            }
            override fun clearVaultAuthItems() {
                map.clear()
            }
        }
        var fakeElapsed = 1_000L
        val auth = AuthEngine(store, monotonicClockMs = { fakeElapsed })

        // Corrupted JSON persists a fixed one-time lockout that expires after DEFAULT_LOCKOUT_MS
        store.setItem(AuthEngine.KEY_LOCKOUT, "not-valid-json")
        val initial = auth.getLockoutState()
        assertTrue(initial.lockedUntil > System.currentTimeMillis())
        fakeElapsed += 35_000L
        val expired = auth.getLockoutState()
        assertEquals(0L, expired.lockedUntil)

        // Orphaned setup .tmp without auth keys is cleaned up without touching pre_restore snapshots
        val dir = folder.newFolder()
        val repo = VaultRepository(dir)
        val tmpFile = File(dir, "${VaultRepository.VAULT_FILENAME}.tmp").apply { writeText("partial") }
        assertTrue(repo.vaultExists())
        assertTrue(repo.cleanupIncompleteSetupTmp())
        assertFalse(tmpFile.exists())
        assertFalse(repo.vaultExists())
        repo.createNewVault(passphrase, key)
        assertTrue(repo.vaultExists())

        // If a pre-restore snapshot exists alongside .tmp, cleanupIncompleteSetupTmp does not wipe anything
        val dirWithSnapshot = folder.newFolder()
        val repoWithSnapshot = VaultRepository(dirWithSnapshot)
        val snapTmp = File(dirWithSnapshot, "${VaultRepository.VAULT_FILENAME}.tmp").apply { writeText("partial") }
        File(dirWithSnapshot, "vault_pre_restore.enc").writeText("snapshot")
        assertFalse(repoWithSnapshot.cleanupIncompleteSetupTmp())
        assertTrue(snapTmp.exists())
    }

    @Test
    fun parsersHandleBomPlusSignBitwardenTypesSymbolStrengthAndGoogleDrive() {
        val enteWithBom = "\uFEFFotpauth://totp/Google:alice+work@gmail.com?secret=JBSWY3DPEHPK3PXP&issuer=Google"
        val enteParsed = TotpEngine.parseAuthenticatorExportFile(enteWithBom) as AuthenticatorFileParseResult.Ok
        assertEquals(1, enteParsed.accounts.size)
        assertEquals("alice+work@gmail.com", enteParsed.accounts.single().username)

        val emptyAegisWithBom = "\uFEFF{\"db\":{\"entries\":[]}}"
        val aegisErr = TotpEngine.parseAuthenticatorExportFile(emptyAegisWithBom) as AuthenticatorFileParseResult.Error
        assertTrue(aegisErr.error.contains("No TOTP", ignoreCase = true) || aegisErr.error.contains("No valid", ignoreCase = true))

        val bitwardenCsv = """
            folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp
            ,0,note,Recovery Codes,"1111-2222",,0,,,,
            ,0,card,My Visa,,,,,,"",
            ,0,login,GitHub,,,0,https://github.com,alice,pw123,
        """.trimIndent()
        val csvRes = CsvImporter.parsePasswordCsv(bitwardenCsv) as CsvPasswordImportResult.Ok
        assertEquals(2, csvRes.items.size)
        assertEquals(1, csvRes.skippedEmpty)
        assertTrue(csvRes.items[0].isNote)
        assertEquals("Recovery Codes", csvRes.items[0].service)
        assertEquals("1111-2222", csvRes.items[0].notes)
        assertFalse(csvRes.items[1].isNote)
        assertEquals("GitHub", csvRes.items[1].service)
        // Re-importing the same Secure Note deduplicates against existing note, while a blank login does not match a note
        assertTrue(CsvImporter.isDuplicate(csvRes.items[0], csvRes.items[0].copy(id = "other-note")))
        assertFalse(CsvImporter.isDuplicate(csvRes.items[0].copy(itemType = null), csvRes.items[0]))

        val symbolsPassphrase = "!@#\$%^&*()_+=-~?"
        assertTrue(PasswordStrength.isValidNewBackupPassphrase(symbolsPassphrase))
        assertTrue(PasswordStrength.checkPasswordStrength(symbolsPassphrase).score >= 55)
        assertFalse(PasswordStrength.isValidNewBackupPassphrase("!!!!!!!!!!!!!!!!"))

        assertEquals("Google Drive", ServiceIcons.normalizeServiceName("Google Drive"))
        assertEquals("cloud", ServiceIcons.getServiceIcon("Google Drive"))
    }
}
