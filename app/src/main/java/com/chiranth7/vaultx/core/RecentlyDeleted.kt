package com.chiranth7.vaultx.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

sealed interface DeletedVaultItem {
    val trashId: String
    val deletedAt: Long
    val title: String
    val workspace: String
    val typeLabel: String

    data class Entry(
        val item: PasswordItem,
        override val deletedAt: Long,
        override val trashId: String = UUID.randomUUID().toString()
    ) : DeletedVaultItem {
        override val title get() = item.service
        override val workspace get() = item.effectiveWorkspace
        override val typeLabel get() = if (item.isNote) "Note" else "Password"
    }

    data class Wallet(
        val item: CardItem,
        override val deletedAt: Long,
        override val trashId: String = UUID.randomUUID().toString()
    ) : DeletedVaultItem {
        override val title get() = item.title
        override val workspace get() = item.effectiveWorkspace
        override val typeLabel get() = "Wallet item"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("trashId", trashId)
        put("deletedAt", deletedAt)
        when (val entry = this@DeletedVaultItem) {
            is Entry -> put("entry", entry.item.toJson())
            is Wallet -> put("wallet", entry.item.toJson())
        }
    }

    companion object {
        fun parse(items: JSONArray?): List<DeletedVaultItem> {
            if (items == null) return emptyList()
            val seenIds = mutableSetOf<String>()
            return buildList {
                for (index in 0 until items.length()) {
                    val record = items.optJSONObject(index) ?: continue
                    val rawId = if (record.isNull("trashId")) "" else record.optString("trashId", "")
                    val trashId = rawId.takeIf { it.isNotBlank() && seenIds.add(it) }
                        ?: UUID.randomUUID().toString().also(seenIds::add)
                    val deletedAt = if (record.has("deletedAt") && !record.isNull("deletedAt")) {
                        record.optLong("deletedAt", 0L)
                    } else {
                        0L
                    }
                    val parsed = runCatching {
                        when {
                            !record.isNull("entry") -> record.optJSONObject("entry")
                                ?.let { Entry(PasswordItem.fromJson(it), deletedAt, trashId) }
                            !record.isNull("wallet") -> record.optJSONObject("wallet")
                                ?.let { Wallet(CardItem.fromJson(it), deletedAt, trashId) }
                            else -> null
                        }
                    }.getOrNull()
                    if (parsed != null) add(parsed)
                }
            }
        }
    }
}

internal fun VaultData.trashPasswords(ids: Set<String>, now: Long = System.currentTimeMillis()): VaultData {
    val (removed, remaining) = passwords.partition { it.id in ids }
    return copy(passwords = remaining, recentlyDeleted = recentlyDeleted + removed.map { DeletedVaultItem.Entry(it, now) })
}

internal fun VaultData.trashCards(ids: Set<String>, now: Long = System.currentTimeMillis()): VaultData {
    val (removed, remaining) = cards.partition { it.id in ids }
    return copy(cards = remaining, recentlyDeleted = recentlyDeleted + removed.map { DeletedVaultItem.Wallet(it, now) })
}

internal fun VaultData.restoreDeleted(trashId: String): VaultData {
    val entry = recentlyDeleted.find { it.trashId == trashId } ?: return this
    val updated = when (entry) {
        is DeletedVaultItem.Entry -> {
            check(passwords.none { it.id == entry.item.id }) { "This entry already exists in the vault." }
            copy(passwords = passwords + entry.item)
        }
        is DeletedVaultItem.Wallet -> {
            check(cards.none { it.id == entry.item.id }) { "This Wallet item already exists in the vault." }
            copy(cards = cards + entry.item)
        }
    }
    return updated.copy(
        recentlyDeleted = recentlyDeleted.filterNot { it.trashId == trashId },
        restoredTrashIds = restoredTrashIds + entry.trashId,
        hideWorkSpace = hideWorkSpace && entry.workspace != "Work"
    )
}

internal fun VaultData.permanentlyDelete(trashId: String): VaultData =
    copy(recentlyDeleted = recentlyDeleted.filterNot { it.trashId == trashId })
