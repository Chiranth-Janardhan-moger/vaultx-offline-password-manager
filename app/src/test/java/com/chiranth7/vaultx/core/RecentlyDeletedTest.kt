package com.chiranth7.vaultx.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecentlyDeletedTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val key = "a7".repeat(32)
    private val password = PasswordItem(service = "Test portal", username = "alice", password = "test password",
        workspace = "Work", totpSecret = "JBSWY3DPEHPK3PXP")
    private val note = PasswordItem(itemType = "note", service = "Test note", notes = "private note", workspace = "Travel")
    private val wallet = CardItem("test-card", title = "Test card", holderName = "Alice", number = "1234",
        fields = listOf(CardField("PIN", "4321", isSensitive = true)), workspace = "Work")
    private val vault = VaultData(user = VaultUser(passwordHash = "test hash"), passwords = listOf(password, note),
        cards = listOf(wallet), hideWorkSpace = true)

    @Test
    fun bulkDeletionMovesOnlyRequestedActiveItemsAndDoesNotDuplicateOnRetry() {
        val deleted = vault.trashPasswords(setOf(password.id, note.id), now = 100L)
        assertTrue(deleted.passwords.isEmpty())
        assertEquals(listOf(wallet), deleted.cards)
        assertEquals(listOf("Password", "Note"), deleted.recentlyDeleted.map { it.typeLabel })
        assertEquals(listOf(100L, 100L), deleted.recentlyDeleted.map { it.deletedAt })
        assertEquals(deleted, deleted.trashPasswords(setOf(password.id, "unknown"), now = 200L))
    }

    @Test
    fun originalsSurviveEncryptedReloadAndRestore() {
        val repo = VaultRepository(folder.newFolder())
        val deleted = vault.trashPasswords(setOf(password.id, note.id)).trashCards(setOf(wallet.id))
        repo.saveVault(deleted, key)

        val loaded = repo.decryptVaultWithKey(key)
        assertEquals(deleted.recentlyDeleted, loaded.recentlyDeleted)
        assertTrue(loaded.passwords.isEmpty())
        assertTrue(loaded.cards.isEmpty())

        val restored = loaded.recentlyDeleted.fold(loaded) { state, item -> state.restoreDeleted(item.trashId) }
        assertEquals(vault.passwords, restored.passwords)
        assertEquals(vault.cards, restored.cards)
        assertTrue(restored.recentlyDeleted.isEmpty())
        assertFalse(restored.hideWorkSpace)
        assertTrue("Travel" in restored.getEffectiveWorkspaces())
    }

    @Test
    fun collisionsNeverOverwriteActiveEntries() {
        val deleted = vault.trashPasswords(setOf(password.id)).trashCards(setOf(wallet.id))
        val imported = deleted.copy(
            passwords = listOf(password.copy(password = "new active value")),
            cards = listOf(wallet.copy(title = "New active card"))
        )
        imported.recentlyDeleted.forEach { item ->
            assertThrows(IllegalStateException::class.java) { imported.restoreDeleted(item.trashId) }
        }
        assertEquals("new active value", imported.passwords.single().password)
        assertEquals("New active card", imported.cards.single().title)
        assertEquals(2, imported.recentlyDeleted.size)
    }

    @Test
    fun permanentRemovalCannotReturnThroughUndoOfAnUnrelatedRestore() {
        val repo = VaultRepository(folder.newFolder())
        val before = vault.trashCards(setOf(wallet.id))
        repo.savePreRestoreSnapshot(before, key)
        val after = before.permanentlyDelete(before.recentlyDeleted.single().trashId).trashPasswords(setOf(note.id))
        repo.saveVault(after, key)

        val reverted = repo.restorePreRestoreSnapshot(key)
        assertEquals(listOf(password), reverted.passwords)
        assertTrue(reverted.cards.isEmpty())
        assertEquals(listOf(note.id), reverted.recentlyDeleted.filterIsInstance<DeletedVaultItem.Entry>().map { it.item.id })
        assertEquals(reverted, repo.decryptVaultWithKey(key))
    }

    @Test
    fun olderVaultsLoadWithoutTrashAndBackupRestoreKeepsLocalTrash() {
        val legacyJson = vault.toJson()
        assertFalse(legacyJson.has("recentlyDeleted"))
        assertTrue(VaultData.fromJson(legacyJson).recentlyDeleted.isEmpty())

        val deleted = vault.trashPasswords(setOf(note.id))
        val payload = BackupPayload(passwords = emptyList(), cards = emptyList())
        assertEquals(deleted.recentlyDeleted, payload.restoreInto(deleted).recentlyDeleted)
    }

    @Test
    fun restoringTrashedItemBeforeUndoKeepsItemActiveAfterUndo() {
        val repo = VaultRepository(folder.newFolder())
        val before = vault.trashPasswords(setOf(password.id)).trashCards(setOf(wallet.id))
        repo.savePreRestoreSnapshot(before, key)

        val trashPasswordId = before.recentlyDeleted.first { it is DeletedVaultItem.Entry && it.item.id == password.id }.trashId
        val trashCardId = before.recentlyDeleted.first { it is DeletedVaultItem.Wallet && it.item.id == wallet.id }.trashId
        val importedWithKeptTrash = VaultData(
            user = before.user,
            passwords = emptyList(),
            cards = emptyList(),
            recentlyDeleted = before.recentlyDeleted,
            hideWorkSpace = true
        )
        val afterLocalRestore = importedWithKeptTrash
            .restoreDeleted(trashPasswordId)
            .restoreDeleted(trashCardId)
        repo.saveVault(afterLocalRestore, key)

        val reverted = repo.restorePreRestoreSnapshot(key)
        assertTrue(reverted.passwords.any { it.id == password.id })
        assertTrue(reverted.passwords.any { it.id == note.id })
        assertTrue(reverted.cards.any { it.id == wallet.id })
        assertTrue(reverted.recentlyDeleted.none { it.trashId == trashPasswordId || it.trashId == trashCardId })
        assertFalse(reverted.hideWorkSpace)
        assertEquals(reverted, repo.decryptVaultWithKey(key))
    }

    @Test
    fun malformedOrDuplicateTrashItemsAreSkippedOnParse() {
        val valid = vault.trashPasswords(setOf(password.id)).recentlyDeleted.single()
        val arr = org.json.JSONArray()
            .put("not-an-object")
            .put(org.json.JSONObject().put("trashId", "bad-kind").put("kind", "unknown").put("deletedAt", 10L))
            .put(org.json.JSONObject().put("trashId", "missing-item").put("kind", "password").put("deletedAt", 10L))
            .put(valid.toJson())
            .put(valid.toJson())
        val parsed = DeletedVaultItem.parse(arr)
        assertEquals(2, parsed.size)
        assertEquals(2, parsed.map { it.trashId }.toSet().size)
        assertEquals(valid.trashId, parsed.first().trashId)
    }
}
