package com.chiranth7.vaultx.core

import org.json.JSONArray
import org.json.JSONObject

data class CustomPinField(
    val label: String,
    val pin: String
)

data class PasswordItem(
    val itemType: String? = null, // null / "password" / "note"
    val service: String = "",
    val username: String = "",
    val password: String = "",
    val website: String? = null,
    val notes: String? = null,
    val category: String? = null,
    val loginPin: String? = null,
    val transactionPin: String? = null,
    val otherPin: String? = null, // JSON array string [{label, pin}]
    val createdAt: Long? = null,
    val modifiedAt: Long? = null,
    val isFavorite: Boolean? = null,
    val folder: String? = null,
    val workspace: String? = null,
    val totpSecret: String? = null,
    val totpBackupCodes: String? = null,
    val totpAlgorithm: String? = null,
    val totpDigits: Int? = null,
    val totpPeriod: Int? = null,
    val id: String = java.util.UUID.randomUUID().toString()
) {
    val isNote: Boolean get() = itemType == "note"
    val effectiveWorkspace: String get() = VaultData.normalizeWorkspaceName(workspace)
    val effectiveTotpAlgorithm: String get() = TotpEngine.normalizeAlgorithm(totpAlgorithm)
    val effectiveTotpDigits: Int get() = TotpEngine.normalizeDigits(totpDigits)
    val effectiveTotpPeriod: Int get() = TotpEngine.normalizePeriod(totpPeriod)

    fun parseCustomFields(): List<CustomPinField> {
        val raw = otherPin?.trim().orEmpty()
        if (raw.isEmpty()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val label = obj.optString("label", "")
                    val pin = obj.optString("pin", "")
                    if (label.isNotEmpty() || pin.isNotEmpty()) {
                        add(CustomPinField(label = label, pin = pin))
                    }
                }
            }
        } catch (_: Exception) {
            listOf(CustomPinField(label = "Other PIN", pin = raw))
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        itemType?.let { put("itemType", it) }
        put("service", service)
        put("username", username)
        put("password", password)
        website?.let { put("website", it) }
        notes?.let { put("notes", it) }
        category?.let { put("category", it) }
        loginPin?.let { put("loginPin", it) }
        transactionPin?.let { put("transactionPin", it) }
        otherPin?.let { put("otherPin", it) }
        createdAt?.let { put("createdAt", it) }
        modifiedAt?.let { put("modifiedAt", it) }
        isFavorite?.let { put("isFavorite", it) }
        folder?.let { put("folder", it) }
        workspace?.let { put("workspace", it) }
        totpSecret?.let { put("totpSecret", it) }
        totpBackupCodes?.let { put("totpBackupCodes", it) }
        totpAlgorithm?.let { put("totpAlgorithm", it) }
        totpDigits?.let { put("totpDigits", it) }
        totpPeriod?.let { put("totpPeriod", it) }
    }

    companion object {
        fun encodeCustomFields(fields: List<CustomPinField>): String? {
            val valid = fields.filter { it.label.isNotBlank() && it.pin.isNotBlank() }
            if (valid.isEmpty()) return null
            val arr = JSONArray()
            valid.forEach { f ->
                arr.put(JSONObject().apply {
                    put("label", f.label.trim())
                    put("pin", f.pin.trim())
                })
            }
            return arr.toString()
        }

        fun fromJson(obj: JSONObject): PasswordItem {
            fun optNonEmpty(key: String): String? =
                if (obj.isNull(key)) null else obj.optString(key).takeIf { obj.has(key) }

            return PasswordItem(
                itemType = if (obj.isNull("itemType")) null else obj.optString("itemType").takeIf { it.isNotEmpty() },
                service = obj.optString("service", ""),
                username = obj.optString("username", ""),
                password = obj.optString("password", ""),
                website = optNonEmpty("website"),
                notes = optNonEmpty("notes"),
                category = if (obj.isNull("category")) null else obj.optString("category").takeIf { it.isNotEmpty() },
                loginPin = optNonEmpty("loginPin"),
                transactionPin = optNonEmpty("transactionPin"),
                otherPin = optNonEmpty("otherPin"),
                createdAt = if (obj.has("createdAt") && !obj.isNull("createdAt")) obj.optLong("createdAt") else null,
                modifiedAt = if (obj.has("modifiedAt") && !obj.isNull("modifiedAt")) obj.optLong("modifiedAt") else null,
                isFavorite = if (obj.has("isFavorite") && !obj.isNull("isFavorite")) obj.optBoolean("isFavorite") else null,
                folder = optNonEmpty("folder"),
                workspace = if (obj.isNull("workspace")) null else obj.optString("workspace").takeIf { it.isNotEmpty() },
                totpSecret = optNonEmpty("totpSecret"),
                totpBackupCodes = optNonEmpty("totpBackupCodes"),
                totpAlgorithm = if (obj.isNull("totpAlgorithm")) null else obj.optString("totpAlgorithm").takeIf { it.isNotEmpty() },
                totpDigits = if (obj.has("totpDigits") && !obj.isNull("totpDigits")) obj.optInt("totpDigits").takeIf { it > 0 } else null,
                totpPeriod = if (obj.has("totpPeriod") && !obj.isNull("totpPeriod")) obj.optInt("totpPeriod").takeIf { it > 0 } else null,
                id = optNonEmpty("id")?.takeIf { it.isNotBlank() } ?: java.util.UUID.randomUUID().toString()
            )
        }
    }
}

internal fun VaultData.replaceEditedPassword(original: PasswordItem, updated: PasswordItem): VaultData {
    val index = passwords.indexOfFirst { it.id == original.id }
    check(index >= 0) { "This entry was removed. Close the editor and refresh the vault." }
    check(passwords[index] == original) { "This entry changed. Reopen it before saving." }
    val next = passwords.toMutableList()
    next[index] = updated.copy(id = original.id)
    return copy(passwords = next)
}

data class CardField(
    val label: String,
    val value: String,
    val isSensitive: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("label", label)
        put("value", value)
        put("isSensitive", isSensitive)
    }

    companion object {
        fun fromJson(obj: JSONObject): CardField = CardField(
            label = obj.optString("label", ""),
            value = obj.optString("value", ""),
            isSensitive = obj.optBoolean("isSensitive", false)
        )
    }
}

data class CardItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val type: String = "custom", // aadhaar | pan | voter_id | credit_card | debit_card | custom
    val title: String,
    val holderName: String,
    val number: String,
    val fields: List<CardField> = emptyList(),
    val gradient: Pair<String, String> = "#141e30" to "#243b55",
    val createdAt: Long = System.currentTimeMillis(),
    val folder: String? = null,
    val workspace: String? = null
) {
    val effectiveWorkspace: String get() = VaultData.normalizeWorkspaceName(workspace)

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type)
        put("title", title)
        put("holderName", holderName)
        put("number", number)
        put("fields", JSONArray().apply { fields.forEach { put(it.toJson()) } })
        put("gradient", JSONArray().apply { put(gradient.first); put(gradient.second) })
        put("createdAt", createdAt)
        folder?.let { put("folder", it) }
        workspace?.let { put("workspace", it) }
    }

    companion object {
        fun fromJson(obj: JSONObject): CardItem {
            val fieldsArr = obj.optJSONArray("fields")
            val fields = buildList {
                if (fieldsArr != null) {
                    for (i in 0 until fieldsArr.length()) {
                        fieldsArr.optJSONObject(i)?.let { add(CardField.fromJson(it)) }
                    }
                }
            }
            val gradArr = obj.optJSONArray("gradient")
            val c1 = gradArr?.optString(0)?.takeIf { it.isNotEmpty() } ?: "#141e30"
            val c2 = gradArr?.optString(1)?.takeIf { it.isNotEmpty() } ?: "#243b55"
            val resolvedId = if (obj.isNull("id")) {
                null
            } else {
                obj.optString("id", "").takeIf { it.isNotBlank() }
            } ?: java.util.UUID.randomUUID().toString()
            return CardItem(
                id = resolvedId,
                type = obj.optString("type", "custom"),
                title = obj.optString("title", ""),
                holderName = obj.optString("holderName", ""),
                number = obj.optString("number", ""),
                fields = fields,
                gradient = c1 to c2,
                createdAt = obj.optLong("createdAt", 0L),
                folder = if (obj.isNull("folder")) null else obj.optString("folder").takeIf { it.isNotEmpty() },
                workspace = if (obj.isNull("workspace")) null else obj.optString("workspace").takeIf { it.isNotEmpty() }
            )
        }
    }
}

data class VaultUser(
    val email: String? = null,
    val phone: String? = null,
    val passwordHash: String,
    val passwordSaltHex: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        email?.let { put("email", it) }
        phone?.let { put("phone", it) }
        put("passwordHash", passwordHash)
        passwordSaltHex?.let { put("passwordSaltHex", it) }
    }

    companion object {
        fun fromJson(obj: JSONObject): VaultUser = VaultUser(
            email = if (obj.isNull("email")) null else obj.optString("email").takeIf { it.isNotEmpty() },
            phone = if (obj.isNull("phone")) null else obj.optString("phone").takeIf { it.isNotEmpty() },
            passwordHash = obj.optString("passwordHash", ""),
            passwordSaltHex = if (obj.isNull("passwordSaltHex")) null else obj.optString("passwordSaltHex").takeIf { it.isNotEmpty() }
        )
    }
}

data class VaultData(
    val user: VaultUser,
    val passwords: List<PasswordItem> = emptyList(),
    val cards: List<CardItem> = emptyList(),
    val customTags: List<String> = emptyList(),
    val workspaceCustomTags: Map<String, List<String>> = emptyMap(),
    val deletedCategories: List<String> = emptyList(),
    val workspaceDeletedCategories: Map<String, List<String>> = emptyMap(),
    val categoryOverrides: Map<String, String> = emptyMap(),
    val workspaceTagOrder: Map<String, List<String>> = emptyMap(),
    val customSpaces: List<String> = emptyList(),
    val hideWorkSpace: Boolean = false,
    val recentlyDeleted: List<DeletedVaultItem> = emptyList(),
    val restoredTrashIds: Set<String> = emptySet(),
    val autoBackupPassphrase: String? = null
) {
    fun getWorkspaceCustomTags(workspace: String?): List<String> {
        val ws = normalizeWorkspaceName(workspace)
        val merged = buildList {
            workspaceCustomTags[ws]?.let { addAll(it) }
            workspaceCustomTags.forEach { (k, v) ->
                if (!k.equals(ws, ignoreCase = false) && k.equals(ws, ignoreCase = true)) {
                    addAll(v)
                }
            }
        }.distinctBy { it.lowercase() }
        if (merged.isNotEmpty()) return merged
        if (ws == "Personal") return customTags
        return emptyList()
    }

    fun getWorkspaceDeletedCategories(workspace: String?): List<String> {
        val ws = normalizeWorkspaceName(workspace)
        workspaceDeletedCategories[ws]?.let { return it }
        workspaceDeletedCategories.entries.firstOrNull { it.key.equals(ws, ignoreCase = true) }?.value?.let { return it }
        return deletedCategories
    }

    fun getWorkspaceTagOrder(workspace: String?): List<String> {
        val ws = normalizeWorkspaceName(workspace)
        workspaceTagOrder[ws]?.let { return it }
        workspaceTagOrder.entries.firstOrNull { it.key.equals(ws, ignoreCase = true) }?.value?.let { return it }
        return emptyList()
    }

    fun getOrderedWorkspaceTags(
        workspace: String?,
        extraCustomFolders: List<String> = emptyList()
    ): List<WorkspaceTagEntry> {
        val effectiveCats = Categories.getEffectiveCategories(
            deletedCategories = getWorkspaceDeletedCategories(workspace),
            categoryOverrides = categoryOverrides
        )
        val seenLower = mutableSetOf<String>()
        val customList = buildList {
            getWorkspaceCustomTags(workspace).forEach { raw ->
                val trimmed = raw.trim()
                val lower = trimmed.lowercase()
                if (lower.isNotEmpty() && seenLower.add(lower)) {
                    add(trimmed)
                }
            }
            extraCustomFolders.forEach { raw ->
                val trimmed = raw.trim()
                val lower = trimmed.lowercase()
                if (lower.isNotEmpty() && seenLower.add(lower)) {
                    add(trimmed)
                }
            }
        }
        return Categories.orderWorkspaceTags(
            effectiveCats = effectiveCats,
            customTags = customList,
            savedOrder = getWorkspaceTagOrder(workspace)
        )
    }

    internal fun backupWorkspaceCustomTags(): Map<String, List<String>> =
        if (customTags.isEmpty()) workspaceCustomTags
        else workspaceCustomTags + ("Personal" to getWorkspaceCustomTags("Personal"))

    internal fun backupWorkspaceDeletedCategories(): Map<String, List<String>> =
        if (deletedCategories.isEmpty()) workspaceDeletedCategories
        else (getEffectiveWorkspaces() + passwords.map { it.effectiveWorkspace } + cards.map { it.effectiveWorkspace })
            .associateWith(::getWorkspaceDeletedCategories) + workspaceDeletedCategories

    fun getEffectiveWorkspaces(): List<String> {
        val seenLower = mutableSetOf("personal")
        val result = mutableListOf("Personal")
        if (!hideWorkSpace) {
            result.add("Work")
            seenLower.add("work")
        }
        fun addNormalized(raw: String?) {
            if (raw.isNullOrBlank()) return
            val norm = normalizeWorkspaceName(raw)
            if (norm == "Work" && hideWorkSpace) return
            if (seenLower.add(norm.lowercase())) {
                result.add(norm)
            }
        }
        for (space in customSpaces) addNormalized(space)
        for (item in passwords) addNormalized(item.effectiveWorkspace)
        for (card in cards) addNormalized(card.effectiveWorkspace)
        return result
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("user", user.toJson())
        put("passwords", JSONArray().apply { passwords.forEach { put(it.toJson()) } })
        put("cards", JSONArray().apply { cards.forEach { put(it.toJson()) } })
        if (recentlyDeleted.isNotEmpty()) {
            put("recentlyDeleted", JSONArray().apply { recentlyDeleted.forEach { put(it.toJson()) } })
        }
        if (restoredTrashIds.isNotEmpty()) {
            put("restoredTrashIds", JSONArray().apply { restoredTrashIds.forEach { put(it) } })
        }
        put("customTags", JSONArray().apply { customTags.forEach { put(it) } })
        put("workspaceCustomTags", JSONObject().apply {
            workspaceCustomTags.forEach { (ws, tags) ->
                put(ws, JSONArray().apply { tags.forEach { put(it) } })
            }
        })
        if (deletedCategories.isNotEmpty()) {
            put("deletedCategories", JSONArray().apply { deletedCategories.forEach { put(it) } })
        }
        put("workspaceDeletedCategories", JSONObject().apply {
            workspaceDeletedCategories.forEach { (ws, cats) ->
                put(ws, JSONArray().apply { cats.forEach { put(it) } })
            }
        })
        if (categoryOverrides.isNotEmpty()) {
            put("categoryOverrides", JSONObject().apply {
                categoryOverrides.forEach { (k, v) -> put(k, v) }
            })
        }
        if (workspaceTagOrder.isNotEmpty()) {
            put("workspaceTagOrder", JSONObject().apply {
                workspaceTagOrder.forEach { (ws, order) ->
                    put(ws, JSONArray().apply { order.forEach { put(it) } })
                }
            })
        }
        if (customSpaces.isNotEmpty()) {
            put("customSpaces", JSONArray().apply { customSpaces.forEach { put(it) } })
        }
        if (hideWorkSpace) {
            put("hideWorkSpace", true)
        }
        autoBackupPassphrase?.takeIf { it.isNotEmpty() }?.let { put("autoBackupPassphrase", it) }
    }

    companion object {
        fun normalizeWorkspaceName(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty() || trimmed.equals("personal", ignoreCase = true)) return "Personal"
            if (trimmed.equals("work", ignoreCase = true)) return "Work"
            return trimmed.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase() else ch.toString()
            }
        }

        fun fromJson(obj: JSONObject): VaultData {
            val userObj = obj.optJSONObject("user")
                ?: throw IllegalStateException("Corrupted vault - missing user")
            val user = VaultUser.fromJson(userObj)
            if (user.passwordHash.isEmpty()) {
                throw IllegalStateException("Corrupted vault")
            }
            val passwords = parsePasswordArray(obj.optJSONArray("passwords"))
            val cards = parseCardArray(obj.optJSONArray("cards"))
            val customTags = parseStringArray(obj.optJSONArray("customTags"))
            val workspaceCustomTags = parseStringListMap(obj.optJSONObject("workspaceCustomTags"))
            val deletedCategories = parseStringArray(obj.optJSONArray("deletedCategories"))
            val workspaceDeletedCategories = parseStringListMap(obj.optJSONObject("workspaceDeletedCategories"))
            val categoryOverrides = buildMap {
                val ov = obj.optJSONObject("categoryOverrides")
                if (ov != null) {
                    val keys = ov.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        put(k, ov.optString(k, ""))
                    }
                }
            }
            val workspaceTagOrder = parseStringListMap(obj.optJSONObject("workspaceTagOrder"))
            val customSpaces = parseStringArray(obj.optJSONArray("customSpaces"))
            val hideWorkSpace = obj.optBoolean("hideWorkSpace", false)
            return VaultData(
                user = user,
                passwords = passwords,
                cards = cards,
                customTags = customTags,
                workspaceCustomTags = workspaceCustomTags,
                deletedCategories = deletedCategories,
                workspaceDeletedCategories = workspaceDeletedCategories,
                categoryOverrides = categoryOverrides,
                workspaceTagOrder = workspaceTagOrder,
                customSpaces = customSpaces,
                hideWorkSpace = hideWorkSpace,
                recentlyDeleted = DeletedVaultItem.parse(obj.optJSONArray("recentlyDeleted")),
                restoredTrashIds = parseStringArray(obj.optJSONArray("restoredTrashIds")).toSet(),
                autoBackupPassphrase = if (obj.isNull("autoBackupPassphrase")) null else obj.optString("autoBackupPassphrase").takeIf { it.isNotEmpty() }
            )
        }

        internal fun parsePasswordArray(arr: JSONArray?): List<PasswordItem> {
            if (arr == null) return emptyList()
            return buildList {
                val ids = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i)?.let(PasswordItem::fromJson) ?: continue
                    val unique = if (ids.add(item.id)) item else item.copy(id = java.util.UUID.randomUUID().toString())
                    ids.add(unique.id)
                    add(unique)
                }
            }
        }

        internal fun parseCardArray(arr: JSONArray?): List<CardItem> {
            if (arr == null) return emptyList()
            return buildList {
                val ids = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i)?.let(CardItem::fromJson) ?: continue
                    val unique = if (ids.add(item.id)) item else item.copy(id = java.util.UUID.randomUUID().toString())
                    ids.add(unique.id)
                    add(unique)
                }
            }
        }

        internal fun parseStringArray(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "")
                    if (s.isNotEmpty()) add(s)
                }
            }
        }

        internal fun parseStringListMap(obj: JSONObject?): Map<String, List<String>> {
            if (obj == null) return emptyMap()
            return buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, parseStringArray(obj.optJSONArray(key)))
                }
            }
        }
    }
}

data class LockoutState(
    val failedAttempts: Int = 0,
    val lockedUntil: Long = 0L
)

object ValidationUtils {
    private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    fun isValidEmail(email: String?): Boolean {
        if (email.isNullOrBlank()) return false
        return EMAIL_REGEX.matches(email.trim())
    }
}
