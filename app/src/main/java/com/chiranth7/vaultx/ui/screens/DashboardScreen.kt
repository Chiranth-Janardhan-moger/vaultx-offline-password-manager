package com.chiranth7.vaultx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.Categories
import com.chiranth7.vaultx.core.PasswordItem
import com.chiranth7.vaultx.core.trashPasswords
import com.chiranth7.vaultx.core.TotpEngine
import com.chiranth7.vaultx.core.WorkspaceTagEntry
import com.chiranth7.vaultx.core.displayLabel
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.ActionTileCard
import com.chiranth7.vaultx.ui.components.AuthenticatorSheet
import com.chiranth7.vaultx.ui.components.AlertType
import com.chiranth7.vaultx.ui.components.BottomTab
import com.chiranth7.vaultx.ui.components.CustomizeTagsSheet
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.ServiceIconBadge
import com.chiranth7.vaultx.ui.components.SoftSelectableChip
import com.chiranth7.vaultx.ui.components.VaultDialog
import com.chiranth7.vaultx.ui.components.VaultDivider
import com.chiranth7.vaultx.ui.components.VaultSearchClearButton
import com.chiranth7.vaultx.ui.components.VaultTextField
import com.chiranth7.vaultx.ui.components.clickableNoRipple
import com.chiranth7.vaultx.ui.components.WorkspaceHeaderPill
import com.chiranth7.vaultx.ui.components.WorkspaceSwitcherSheet
import com.chiranth7.vaultx.ui.components.segmentedRowShape
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class IndexedPassword(val item: PasswordItem, val globalIndex: Int)

private sealed interface TagManageTarget {
    data class CategoryTarget(val id: String, val name: String) : TagManageTarget
    data class CustomTagTarget(val name: String) : TagManageTarget
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DashboardScreen(controller: VaultAppController) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val vault = controller.vault ?: return
    val activeWs = controller.activeWorkspace

    var searchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var selectedPill by remember { mutableStateOf("all") }
    var expandedPasswordId by remember { mutableStateOf<String?>(null) }
    var showSecretPasswordId by remember { mutableStateOf<String?>(null) }
    val searchFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current

    BackHandler(enabled = isSearchExpanded && !controller.multiSelectActive) {
        isSearchExpanded = false
        searchQuery = ""
        focusManager.clearFocus()
    }

    LaunchedEffect(isSearchExpanded) {
        if (isSearchExpanded) {
            delay(80)
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    // Modals
    var tagActionTarget by remember { mutableStateOf<TagManageTarget?>(null) }
    var passwordActionTarget by remember { mutableStateOf<IndexedPassword?>(null) }
    var moveTarget by remember { mutableStateOf<IndexedPassword?>(null) }
    var bulkMoveActive by remember { mutableStateOf(false) }
    var moveNewTagInput by remember { mutableStateOf("") }
    var showAddTagModal by remember { mutableStateOf(false) }
    var showCustomizeTagsSheet by remember { mutableStateOf(false) }
    var newTagName by remember { mutableStateOf("") }
    var editTagTarget by remember { mutableStateOf<TagManageTarget?>(null) }
    var editTagInput by remember { mutableStateOf("") }
    var showTotpModal by remember { mutableStateOf(false) }
    var showWorkspaceSheet by remember { mutableStateOf(false) }
    var recenterTagTick by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    fun selectFilterPill(nextPill: String) {
        if (nextPill == selectedPill) {
            recenterTagTick++
        } else {
            expandedPasswordId = null
            showSecretPasswordId = null
            selectedPill = nextPill
        }
    }

    LaunchedEffect(Unit) {
        controller.resetAutoLockTimer()
    }

    val effectiveCats = remember(vault, activeWs) {
        Categories.getEffectiveCategories(vault.getWorkspaceDeletedCategories(activeWs), vault.categoryOverrides)
    }

    val workspaceIndexed = remember(vault.passwords, activeWs) {
        vault.passwords.mapIndexedNotNull { idx, item ->
            if (item.effectiveWorkspace == activeWs) IndexedPassword(item, idx) else null
        }
    }

    val favoritesCount = remember(workspaceIndexed, controller.pendingFavorites) {
        workspaceIndexed.count { controller.isFavorite(it.item) }
    }
    val notesCount = remember(workspaceIndexed) { workspaceIndexed.count { it.item.isNote } }
    val active2faAccounts = remember(workspaceIndexed) { workspaceIndexed.filter { !it.item.totpSecret.isNullOrBlank() } }

    LaunchedEffect(activeWs, selectedPill, searchQuery) {
        controller.requestShowDock()
    }

    LaunchedEffect(activeWs) {
        selectedPill = "all"
        expandedPasswordId = null
        showSecretPasswordId = null
    }

    val uniqueFolders = remember(workspaceIndexed, vault.workspaceCustomTags, vault.customTags, activeWs) {
        val seenLower = mutableSetOf<String>()
        val result = mutableListOf<String>()
        vault.getWorkspaceCustomTags(activeWs).forEach { tag ->
            val lower = tag.trim().lowercase()
            if (lower.isNotEmpty() && seenLower.add(lower)) {
                result.add(tag.trim())
            }
        }
        workspaceIndexed.forEach { (item, _) ->
            val f = item.folder?.trim().orEmpty()
            val lower = f.lowercase()
            if (lower.isNotEmpty() && seenLower.add(lower)) {
                result.add(f)
            }
        }
        result
    }
    val extraWorkspaceFolders = remember(workspaceIndexed) {
        workspaceIndexed.mapNotNull { it.item.folder?.trim()?.takeIf { f -> f.isNotEmpty() } }
    }
    val orderedTags = remember(vault, activeWs, extraWorkspaceFolders) {
        vault.getOrderedWorkspaceTags(activeWs, extraWorkspaceFolders)
    }

    LaunchedEffect(selectedPill, favoritesCount, notesCount, effectiveCats, uniqueFolders) {
        if (selectedPill == "favorites" && favoritesCount == 0) {
            delay(160)
            if (selectedPill == "favorites") {
                selectedPill = "all"
                expandedPasswordId = null
                showSecretPasswordId = null
            }
        }
        if (selectedPill == "notes" && notesCount == 0) {
            delay(160)
            if (selectedPill == "notes") {
                selectedPill = "all"
                expandedPasswordId = null
                showSecretPasswordId = null
            }
        }
        val builtInExists = effectiveCats.any { it.id == selectedPill }
        val customExists = selectedPill.startsWith("folder:") &&
            uniqueFolders.any { "folder:${it.lowercase()}" == selectedPill }
        if (selectedPill !in listOf("all", "favorites", "notes") && !builtInExists && !customExists) {
            selectedPill = "all"
            expandedPasswordId = null
            showSecretPasswordId = null
        }
    }

    val categoryCounts = remember(workspaceIndexed) {
        val map = mutableMapOf<String, Int>()
        workspaceIndexed.forEach { (p, _) ->
            if (p.folder.isNullOrBlank()) {
                val c = p.category ?: "other"
                map[c] = (map[c] ?: 0) + 1
            }
        }
        map
    }
    val folderCounts = remember(workspaceIndexed) {
        val map = mutableMapOf<String, Int>()
        workspaceIndexed.forEach { (p, _) ->
            val f = p.folder?.trim()?.lowercase().orEmpty()
            if (f.isNotEmpty()) map[f] = (map[f] ?: 0) + 1
        }
        map
    }

    fun filterItemsForPill(pill: String): List<IndexedPassword> {
        val q = searchQuery.trim().lowercase()
        val filtered = workspaceIndexed.filter { (p, _) ->
            val pillOk = when {
                pill == "all" -> true
                pill == "favorites" -> controller.isFavorite(p)
                pill == "notes" -> p.isNote
                pill.startsWith("folder:") -> {
                    val targetFolder = pill.removePrefix("folder:")
                    p.folder?.trim()?.lowercase() == targetFolder
                }
                else -> p.folder.isNullOrBlank() && (p.category ?: "other") == pill
            }
            if (!pillOk) return@filter false
            if (q.isNotEmpty()) {
                p.service.lowercase().contains(q) ||
                    p.username.lowercase().contains(q) ||
                    (p.website ?: "").lowercase().contains(q) ||
                    (p.folder ?: "").lowercase().contains(q) ||
                    (p.notes ?: "").lowercase().contains(q)
            } else true
        }
        return if (pill == "favorites") {
            filtered.sortedBy { it.item.service.lowercase() }
        } else {
            filtered.sortedWith(
                compareByDescending<IndexedPassword> { controller.isFavorite(it.item) }
                    .thenBy { it.item.service.lowercase() }
            )
        }
    }

    val displayedItems = remember(workspaceIndexed, selectedPill, searchQuery, controller.pendingFavorites) {
        filterItemsForPill(selectedPill)
    }

    fun resolveItemIndex(list: List<PasswordItem>, target: PasswordItem, fallbackIdx: Int): Int {
        if (target.id.isNotEmpty()) {
            val byId = list.indexOfFirst { it.id == target.id }
            if (byId != -1) return byId
        }
        val byRef = list.indexOfFirst { it === target }
        if (byRef != -1) return byRef
        if (fallbackIdx in list.indices && list[fallbackIdx] == target) return fallbackIdx
        return list.indexOfFirst { it == target }
    }

    fun mutateVaultWith(
        onDone: ((com.chiranth7.vaultx.core.VaultData) -> Unit)? = null,
        transform: (com.chiranth7.vaultx.core.VaultData) -> com.chiranth7.vaultx.core.VaultData
    ) {
        controller.mutateVaultAsync(
            errorFallback = "Failed to save vault changes",
            onSuccess = { onDone?.invoke(it) },
            transform = transform
        )
    }

    fun deletePassword(target: IndexedPassword) {
        controller.showAlert(
            title = if (target.item.isNote) "Delete Note" else "Delete Password",
            message = "Move \"${target.item.service}\" to Recently Deleted?",
            cancelText = "Cancel",
            confirmText = "Delete",
            type = AlertType.DESTRUCTIVE,
            onConfirm = {
                val deletedLabel = if (target.item.isNote) "Note" else "Password"
                mutateVaultWith(onDone = {
                    expandedPasswordId = null
                    showSecretPasswordId = null
                    controller.showToast("$deletedLabel moved to Recently Deleted")
                }) { latest ->
                    latest.trashPasswords(setOf(target.item.id))
                }
            }
        )
    }

    fun moveToCategory(target: IndexedPassword?, catId: String) {
        val pairs = if (bulkMoveActive) {
            controller.selectedPasswordIds.mapNotNull { id ->
                val idx = vault.passwords.indexOfFirst { it.id == id }
                if (idx != -1) idx to vault.passwords[idx] else null
            }
        } else {
            listOfNotNull(target?.let { it.globalIndex to it.item })
        }
        if (pairs.isEmpty()) return
        val wasBulk = bulkMoveActive
        mutateVaultWith(onDone = {
            moveTarget = null
            if (wasBulk) {
                bulkMoveActive = false
                controller.exitMultiSelect()
                controller.showToast("${pairs.size} moved")
            }
        }) { latest ->
            val list = latest.passwords.toMutableList()
            val now = System.currentTimeMillis()
            pairs.forEach { (idxHint, itemSnapshot) ->
                val idx = resolveItemIndex(list, itemSnapshot, idxHint)
                if (idx != -1) {
                    list[idx] = list[idx].copy(category = catId, folder = null, modifiedAt = now)
                }
            }
            latest.copy(passwords = list)
        }
    }

    fun moveToCustomTag(target: IndexedPassword?, tagName: String) {
        val pairs = if (bulkMoveActive) {
            controller.selectedPasswordIds.mapNotNull { id ->
                val idx = vault.passwords.indexOfFirst { it.id == id }
                if (idx != -1) idx to vault.passwords[idx] else null
            }
        } else {
            listOfNotNull(target?.let { it.globalIndex to it.item })
        }
        if (pairs.isEmpty()) return
        val wasBulk = bulkMoveActive
        mutateVaultWith(onDone = {
            moveTarget = null
            if (wasBulk) {
                bulkMoveActive = false
                controller.exitMultiSelect()
                controller.showToast("${pairs.size} moved")
            }
        }) { latest ->
            val list = latest.passwords.toMutableList()
            val now = System.currentTimeMillis()
            pairs.forEach { (idxHint, itemSnapshot) ->
                val idx = resolveItemIndex(list, itemSnapshot, idxHint)
                if (idx != -1) {
                    list[idx] = list[idx].copy(folder = tagName, modifiedAt = now)
                }
            }
            latest.copy(passwords = list)
        }
    }

    fun quickCreateAndMove() {
        val pairs = if (bulkMoveActive) {
            controller.selectedPasswordIds.mapNotNull { id ->
                val idx = vault.passwords.indexOfFirst { it.id == id }
                if (idx != -1) idx to vault.passwords[idx] else null
            }
        } else {
            listOfNotNull(moveTarget?.let { it.globalIndex to it.item })
        }
        if (pairs.isEmpty()) return
        val trimmed = moveNewTagInput.trim()
        if (trimmed.isEmpty()) return
        if (effectiveCats.any { it.name.equals(trimmed, ignoreCase = true) }) {
            controller.showAlert("Tag Already Exists", "\"$trimmed\" matches a built-in category.")
            return
        }
        if (uniqueFolders.any { it.equals(trimmed, ignoreCase = true) }) {
            controller.showAlert("Tag Already Exists", "A custom tag named \"$trimmed\" already exists.")
            return
        }
        val wasBulk = bulkMoveActive
        moveNewTagInput = ""
        mutateVaultWith(onDone = {
            moveTarget = null
            if (wasBulk) {
                bulkMoveActive = false
                controller.exitMultiSelect()
                controller.showToast("${pairs.size} moved")
            }
        }) { latest ->
            val list = latest.passwords.toMutableList()
            val now = System.currentTimeMillis()
            pairs.forEach { (idxHint, itemSnapshot) ->
                val idx = resolveItemIndex(list, itemSnapshot, idxHint)
                if (idx != -1) {
                    list[idx] = list[idx].copy(folder = trimmed, modifiedAt = now)
                }
            }
            val wsTags = latest.getWorkspaceCustomTags(activeWs).toMutableList()
            if (wsTags.none { it.equals(trimmed, ignoreCase = true) }) wsTags.add(trimmed)
            val nextMap = latest.workspaceCustomTags.toMutableMap().apply { put(activeWs, wsTags) }
            latest.copy(
                passwords = list,
                workspaceCustomTags = nextMap,
                customTags = if (activeWs == "Personal") wsTags else latest.customTags
            )
        }
    }

    fun createNewTag() {
        val trimmed = newTagName.trim()
        if (trimmed.isEmpty()) {
            controller.showAlert("Required", "Please enter a tag name.")
            return
        }
        val conflict = effectiveCats.any { it.name.equals(trimmed, ignoreCase = true) } ||
            uniqueFolders.any { it.equals(trimmed, ignoreCase = true) }
        if (conflict) {
            controller.showAlert("Already Exists", "A tag named \"$trimmed\" already exists.")
            return
        }
        mutateVaultWith(onDone = {
            newTagName = ""
            showAddTagModal = false
            selectedPill = "folder:${trimmed.lowercase()}"
        }) { latest ->
            val wsTags = latest.getWorkspaceCustomTags(activeWs).toMutableList().apply {
                if (none { it.equals(trimmed, ignoreCase = true) }) add(trimmed)
            }
            val nextMap = latest.workspaceCustomTags.toMutableMap().apply { put(activeWs, wsTags) }
            latest.copy(
                workspaceCustomTags = nextMap,
                customTags = if (activeWs == "Personal") wsTags else latest.customTags
            )
        }
    }

    fun renameManagedTag() {
        val target = editTagTarget ?: return
        val trimmed = editTagInput.trim()
        if (trimmed.isEmpty()) return
        val conflictBuiltIn = effectiveCats.any {
            it.id != (target as? TagManageTarget.CategoryTarget)?.id && it.name.equals(trimmed, ignoreCase = true)
        }
        val conflictCustom = uniqueFolders.any {
            !it.equals((target as? TagManageTarget.CustomTagTarget)?.name, ignoreCase = true) &&
                it.equals(trimmed, ignoreCase = true)
        }
        if (conflictBuiltIn || conflictCustom) {
            controller.showAlert("Already Exists", "A tag named \"$trimmed\" already exists.")
            return
        }
        when (target) {
            is TagManageTarget.CategoryTarget -> {
                mutateVaultWith(onDone = {
                    editTagTarget = null
                    editTagInput = ""
                }) { latest ->
                    val nextOverrides = latest.categoryOverrides.toMutableMap().apply { put(target.id, trimmed) }
                    latest.copy(categoryOverrides = nextOverrides)
                }
            }
            is TagManageTarget.CustomTagTarget -> {
                val oldName = target.name
                val oldToken = "folder:${oldName.lowercase()}"
                val newToken = "folder:${trimmed.lowercase()}"
                mutateVaultWith(onDone = {
                    if (selectedPill == oldToken) {
                        selectedPill = newToken
                    }
                    editTagTarget = null
                    editTagInput = ""
                }) { latest ->
                    val wsTags = latest.getWorkspaceCustomTags(activeWs).map {
                        if (it.equals(oldName, ignoreCase = true)) trimmed else it
                    }
                    val nextMap = latest.workspaceCustomTags.toMutableMap().apply { put(activeWs, wsTags) }
                    val nextPasswords = latest.passwords.map { p ->
                        if (p.effectiveWorkspace == activeWs && p.folder?.trim().equals(oldName, ignoreCase = true)) {
                            p.copy(folder = trimmed, modifiedAt = System.currentTimeMillis())
                        } else p
                    }
                    val nextOrderMap = latest.workspaceTagOrder.toMutableMap()
                    latest.getWorkspaceTagOrder(activeWs).takeIf { it.isNotEmpty() }?.let { curOrder ->
                        nextOrderMap[activeWs] = curOrder.map { tok ->
                            if (tok.equals(oldToken, ignoreCase = true)) newToken else tok
                        }
                    }
                    latest.copy(
                        passwords = nextPasswords,
                        workspaceCustomTags = nextMap,
                        customTags = if (activeWs == "Personal") wsTags else latest.customTags,
                        workspaceTagOrder = nextOrderMap
                    )
                }
            }
        }
    }

    fun deleteManagedTag(target: TagManageTarget) {
        val resolvedFallback = Categories.resolveDeletionTarget(controller.defaultDeleteCategory, effectiveCats)
        if (target is TagManageTarget.CategoryTarget &&
            !Categories.canDeleteCategory(target.id, resolvedFallback.id, effectiveCats)
        ) {
            controller.showAlert(
                "Protected Tag",
                "\"${target.name}\" is your current Tag Deletion Target. Change Tag Deletion Target in General Settings before deleting this tag."
            )
            return
        }
        val fallbackCat = resolvedFallback.id
        val fallbackName = resolvedFallback.name
        val count = when (target) {
            is TagManageTarget.CategoryTarget -> categoryCounts[target.id] ?: 0
            is TagManageTarget.CustomTagTarget -> folderCounts[target.name.lowercase()] ?: 0
        }
        val name = when (target) {
            is TagManageTarget.CategoryTarget -> target.name
            is TagManageTarget.CustomTagTarget -> target.name
        }
        controller.showAlert(
            title = "Delete \"$name\"?",
            message = if (count > 0) "Deleting this tag will move its $count account(s) to \"$fallbackName\"." else "Are you sure you want to delete this tag?",
            cancelText = "Cancel",
            confirmText = "Delete",
            type = AlertType.DESTRUCTIVE,
            onConfirm = {
                mutateVaultWith(onDone = {
                    when (target) {
                        is TagManageTarget.CategoryTarget -> if (selectedPill == target.id) selectedPill = "all"
                        is TagManageTarget.CustomTagTarget -> if (selectedPill == "folder:${target.name.lowercase()}") selectedPill = "all"
                    }
                    tagActionTarget = null
                }) { latest ->
                    val now = System.currentTimeMillis()
                    when (target) {
                        is TagManageTarget.CategoryTarget -> {
                            val nextDel = (latest.getWorkspaceDeletedCategories(activeWs) + target.id).distinct()
                            val nextDelMap = latest.workspaceDeletedCategories.toMutableMap().apply { put(activeWs, nextDel) }
                            val nextPasswords = latest.passwords.map { p ->
                                if (p.effectiveWorkspace == activeWs && p.folder.isNullOrBlank() && (p.category ?: "other") == target.id) {
                                    p.copy(category = fallbackCat, modifiedAt = now)
                                } else p
                            }
                            val nextOrderMap = latest.workspaceTagOrder.toMutableMap()
                            val targetToken = "cat:${target.id}"
                            latest.getWorkspaceTagOrder(activeWs).takeIf { it.isNotEmpty() }?.let { curOrder ->
                                nextOrderMap[activeWs] = curOrder.filterNot { it.equals(targetToken, ignoreCase = true) }
                            }
                            latest.copy(
                                passwords = nextPasswords,
                                workspaceDeletedCategories = nextDelMap,
                                workspaceTagOrder = nextOrderMap
                            )
                        }
                        is TagManageTarget.CustomTagTarget -> {
                            val nextTags = latest.getWorkspaceCustomTags(activeWs).filterNot { it.equals(target.name, ignoreCase = true) }
                            val nextMap = latest.workspaceCustomTags.toMutableMap().apply { put(activeWs, nextTags) }
                            val nextPasswords = latest.passwords.map { p ->
                                if (p.effectiveWorkspace == activeWs && p.folder?.trim().equals(target.name, ignoreCase = true)) {
                                    p.copy(folder = null, category = fallbackCat, modifiedAt = now)
                                } else p
                            }
                            val nextOrderMap = latest.workspaceTagOrder.toMutableMap()
                            val targetToken = "folder:${target.name.lowercase()}"
                            latest.getWorkspaceTagOrder(activeWs).takeIf { it.isNotEmpty() }?.let { curOrder ->
                                nextOrderMap[activeWs] = curOrder.filterNot { it.equals(targetToken, ignoreCase = true) }
                            }
                            latest.copy(
                                passwords = nextPasswords,
                                workspaceCustomTags = nextMap,
                                customTags = if (activeWs == "Personal") nextTags else latest.customTags,
                                workspaceTagOrder = nextOrderMap
                            )
                        }
                    }
                }
            }
        )
    }

    fun formatTimestamp(ms: Long): String {
        val calNow = Calendar.getInstance()
        val calThen = Calendar.getInstance().apply { timeInMillis = ms }
        val sameDay = calNow.get(Calendar.YEAR) == calThen.get(Calendar.YEAR) &&
            calNow.get(Calendar.DAY_OF_YEAR) == calThen.get(Calendar.DAY_OF_YEAR)
        return if (sameDay) {
            "Today, ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))}"
        } else {
            SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(ms))
        }
    }

    LaunchedEffect(controller.multiSelectSelectAllTick) {
        if (controller.multiSelectSelectAllTick > 0 && controller.multiSelectActive) {
            controller.toggleSelectAllMultiSelect(displayedItems.map { it.item.id })
        }
    }

    LaunchedEffect(controller.multiSelectMoveTick) {
        if (controller.multiSelectMoveTick > 0 && controller.selectedPasswordIds.isNotEmpty()) {
            moveNewTagInput = ""
            bulkMoveActive = true
        }
    }

    LaunchedEffect(controller.multiSelectDeleteTick) {
        if (controller.multiSelectDeleteTick > 0 && controller.selectedPasswordIds.isNotEmpty()) {
            val selectedIds = controller.selectedPasswordIds.toSet()
            val count = selectedIds.size
            if (count == 0) return@LaunchedEffect
            controller.showAlert(
                title = "Delete $count Selected Items?",
                message = "Move the $count selected items to Recently Deleted from \"$activeWs\".",
                cancelText = "Cancel",
                confirmText = "Delete All",
                type = AlertType.DESTRUCTIVE,
                onConfirm = {
                    mutateVaultWith(onDone = {
                        expandedPasswordId = null
                        showSecretPasswordId = null
                        controller.exitMultiSelect()
                        controller.showToast("$count moved to Recently Deleted")
                    }) { latest ->
                        latest.trashPasswords(selectedIds)
                    }
                }
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
    ) {
        // 1. Header with Koda-proportioned (44.dp) top-right Search expanding leftward
        val headerContentAlpha by animateFloatAsState(
            targetValue = if (isSearchExpanded) 0f else 1f,
            animationSpec = tween(150),
            label = "headerContentAlpha"
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 14.dp, bottom = 6.dp)
                .heightIn(min = 44.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 52.dp)
                    .alpha(headerContentAlpha),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "VaultX",
                        color = colors.text,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp
                    )
                    WorkspaceHeaderPill(
                        workspace = activeWs,
                        isOpen = showWorkspaceSheet,
                        onClick = { if (!isSearchExpanded) showWorkspaceSheet = true },
                        onQuickSwitch = {
                            if (!isSearchExpanded) {
                                val next = controller.quickSwitchWorkspace()
                                if (next != null) {
                                    expandedPasswordId = null
                                    showSecretPasswordId = null
                                    controller.showToast("Switched to $next")
                                } else {
                                    showWorkspaceSheet = true
                                }
                            }
                        }
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (active2faAccounts.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .height(44.dp)
                                .clip(CircleShape)
                                .background(colors.primary.copy(alpha = 0.094f))
                                .border(1.dp, colors.primary.copy(alpha = 0.25f), CircleShape)
                                .clickable(enabled = !isSearchExpanded) { showTotpModal = true }
                                .padding(horizontal = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            IonIcon("timer-outline", 16.dp, colors.primary)
                            Text("2FA", color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Right-anchored Search control (44.dp circle -> expands leftward to full width, 52.dp tall)
            val searchPillBorder by animateColorAsState(
                targetValue = if (isSearchExpanded) colors.primary.copy(alpha = 0.45f) else colors.border,
                animationSpec = tween(180),
                label = "searchPillBorder"
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .shadow(
                        elevation = if (theme.resolvedDark) 0.dp else 3.dp,
                        shape = CircleShape,
                        ambientColor = Color(0x140F172A),
                        spotColor = Color(0x120F172A)
                    )
                    .clip(CircleShape)
                    .background(colors.card)
                    .then(
                        if (theme.showBorders || !theme.resolvedDark || isSearchExpanded) {
                            Modifier.border(colors.borderWidth, searchPillBorder, CircleShape)
                        } else Modifier
                    )
                    .animateContentSize(
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow)
                    )
            ) {
                if (!isSearchExpanded) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .semantics {
                                contentDescription = "Search vault"
                                role = Role.Button
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isSearchExpanded = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        IonIcon("search", 20.dp, colors.text)
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IonIcon("search", 19.dp, colors.primary, Modifier.padding(end = 8.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text("Search passwords, services...", color = colors.mutedText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    imeAction = ImeAction.Search
                                ),
                                textStyle = TextStyle(color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                cursorBrush = SolidColor(colors.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester)
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            VaultSearchClearButton(onClick = { searchQuery = "" })
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(colors.inputBg)
                                .semantics {
                                    contentDescription = "Close search"
                                    role = Role.Button
                                }
                                .clickable {
                                    isSearchExpanded = false
                                    searchQuery = ""
                                    focusManager.clearFocus()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            IonIcon("close", 17.dp, colors.mutedText)
                        }
                    }
                }
            }
        }

        // 2. Horizontal Filter Pills
        val displayFavoritesCount = remember { mutableIntStateOf(favoritesCount.coerceAtLeast(1)) }
        if (favoritesCount > 0) displayFavoritesCount.intValue = favoritesCount
        val displayNotesCount = remember { mutableIntStateOf(notesCount.coerceAtLeast(1)) }
        if (notesCount > 0) displayNotesCount.intValue = notesCount

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterPill(
                label = "All",
                count = workspaceIndexed.size,
                isSelected = selectedPill == "all",
                modifier = Modifier.padding(end = 8.dp),
                onClick = { selectFilterPill("all") }
            )
            AnimatedVisibility(
                visible = favoritesCount > 0,
                enter = fadeIn(tween(180)) + expandHorizontally(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    expandFrom = Alignment.Start
                ),
                exit = fadeOut(tween(140)) + shrinkHorizontally(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    shrinkTowards = Alignment.Start
                )
            ) {
                FilterPill(
                    label = "",
                    icon = controller.favoriteIconStyle.filledIcon,
                    iconColor = Color(controller.favoriteAccentColor.colorHex),
                    count = displayFavoritesCount.intValue,
                    isSelected = selectedPill == "favorites",
                    modifier = Modifier.padding(end = 8.dp),
                    onClick = { selectFilterPill("favorites") }
                )
            }
            AnimatedVisibility(
                visible = notesCount > 0,
                enter = fadeIn(tween(180)) + expandHorizontally(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    expandFrom = Alignment.Start
                ),
                exit = fadeOut(tween(140)) + shrinkHorizontally(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    shrinkTowards = Alignment.Start
                )
            ) {
                FilterPill(
                    label = "Notes",
                    icon = if (selectedPill == "notes") "document-text" else "document-text-outline",
                    count = displayNotesCount.intValue,
                    isSelected = selectedPill == "notes",
                    modifier = Modifier.padding(end = 8.dp),
                    onClick = { selectFilterPill("notes") }
                )
            }
            orderedTags.forEach { tagEntry ->
                when (tagEntry) {
                    is WorkspaceTagEntry.BuiltIn -> {
                        val cat = tagEntry.category
                        FilterPill(
                            label = cat.name,
                            count = categoryCounts[cat.id] ?: 0,
                            isSelected = selectedPill == cat.id,
                            modifier = Modifier.padding(end = 8.dp),
                            onClick = { selectFilterPill(cat.id) },
                            onLongClick = { tagActionTarget = TagManageTarget.CategoryTarget(cat.id, cat.name) }
                        )
                    }
                    is WorkspaceTagEntry.Custom -> {
                        val folderName = tagEntry.name
                        val pillKey = "folder:${folderName.lowercase()}"
                        FilterPill(
                            label = tagEntry.displayLabel(orderedTags),
                            count = folderCounts[folderName.lowercase()] ?: 0,
                            isSelected = selectedPill == pillKey,
                            modifier = Modifier.padding(end = 8.dp),
                            onClick = { selectFilterPill(pillKey) },
                            onLongClick = { tagActionTarget = TagManageTarget.CustomTagTarget(folderName) }
                        )
                    }
                }
            }

            // + Tag dashed pill
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.card)
                    .clickable {
                        newTagName = ""
                        showAddTagModal = true
                    }
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawRoundRect(
                        color = colors.primary,
                        cornerRadius = CornerRadius(999.dp.toPx(), 999.dp.toPx()),
                        style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f))
                    )
                }
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IonIcon("add", 16.dp, colors.primary)
                    Text("Tag", color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 4. List or Empty State (isolated per tag with clean crossfade so tag switching starts at top without card clutter)
        AnimatedContent(
            targetState = selectedPill,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            transitionSpec = {
                fadeIn(tween(150)) togetherWith fadeOut(tween(100))
            },
            label = "tagFilterListSwitch"
        ) { currentPill ->
            val currentItems = remember(workspaceIndexed, currentPill, searchQuery, controller.pendingFavorites) {
                filterItemsForPill(currentPill)
            }
            val pillListState = remember(currentPill) { LazyListState() }
            if (currentPill == selectedPill) {
                var lastScrollTick by remember(currentPill) { mutableIntStateOf(controller.scrollToTopTick) }
                LaunchedEffect(controller.scrollToTopTick) {
                    if (controller.scrollToTopTick > lastScrollTick && controller.scrollToTopTab == BottomTab.VAULT) {
                        lastScrollTick = controller.scrollToTopTick
                        pillListState.animateScrollToItem(0)
                    } else {
                        lastScrollTick = controller.scrollToTopTick
                    }
                }
                var lastRecenterTick by remember(currentPill) { mutableIntStateOf(recenterTagTick) }
                LaunchedEffect(recenterTagTick) {
                    if (recenterTagTick > lastRecenterTick) {
                        lastRecenterTick = recenterTagTick
                        pillListState.animateScrollToItem(0)
                    } else {
                        lastRecenterTick = recenterTagTick
                    }
                }
                LaunchedEffect(expandedPasswordId) {
                    val exp = expandedPasswordId
                    if (!exp.isNullOrEmpty()) {
                        delay(160)
                        val layoutInfo = pillListState.layoutInfo
                        val targetInfo = layoutInfo.visibleItemsInfo.find { it.key == exp }
                        if (targetInfo != null) {
                            val reservePx = with(density) { 148.dp.toPx() }
                            val visibleBottom = layoutInfo.viewportEndOffset - reservePx
                            val itemBottom = targetInfo.offset + targetInfo.size
                            if (itemBottom > visibleBottom) {
                                val needed = (itemBottom - visibleBottom).coerceAtLeast(0f)
                                pillListState.animateScrollBy(
                                    value = needed,
                                    animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessLow)
                                )
                            }
                        }
                    }
                }
            }

        val isImeVisible = WindowInsets.ime.getBottom(density) > 0
        if (currentItems.isEmpty()) {
            val isSearching = searchQuery.isNotBlank()
            val isFav = !isSearching && currentPill == "favorites"
            val favStyle = controller.favoriteIconStyle
            val favColor = Color(controller.favoriteAccentColor.colorHex)
            val accent = if (isFav) favColor else colors.primary
            val subtext = when {
                isSearching -> "No accounts match \"${searchQuery.trim()}\""
                isFav -> "Tap the ${favStyle.label.lowercase()} icon on any account card to pin it to favorites."
                currentPill == "all" -> "Tap Add Password below to save your first account"
                currentPill.startsWith("folder:") -> "No passwords saved with tag \"${currentPill.removePrefix("folder:")}\" yet"
                else -> "No passwords saved with this tag yet"
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 32.dp)
                    .padding(bottom = if (isImeVisible) 16.dp else 148.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.085f)),
                    contentAlignment = Alignment.Center
                ) {
                    IonIcon(
                        name = when {
                            isSearching -> "search-outline"
                            isFav -> favStyle.outlineIcon
                            else -> "key-outline"
                        },
                        size = 44.dp,
                        color = accent
                    )
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    text = when {
                        isSearching -> "No Matches Found"
                        isFav -> "No Favorites Yet"
                        else -> "No Passwords Found"
                    },
                    color = colors.text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp
                )
                Spacer(Modifier.height(8.dp))
                Text(subtext, color = colors.mutedText, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
                if (isSearching) {
                    Spacer(Modifier.height(24.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.primary)
                            .clickable {
                                searchQuery = ""
                                isSearchExpanded = false
                                focusManager.clearFocus()
                            }
                            .padding(vertical = 12.dp, horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IonIcon("close-circle-outline", 18.dp, Color.White)
                        Text("Clear search", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            LazyColumn(
                state = pillListState,
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 8.dp,
                    bottom = if (isImeVisible) 16.dp else 148.dp
                )
            ) {
                itemsIndexed(currentItems, key = { _, indexed -> indexed.item.id }) { itemIdx, indexed ->
                    val item = indexed.item
                    val isExp = !controller.multiSelectActive && expandedPasswordId == item.id
                    val isSelectedItem = controller.multiSelectActive && controller.selectedPasswordIds.contains(item.id)
                    val isSecShown = showSecretPasswordId == item.id
                    val cardShape = segmentedRowShape(
                        index = itemIdx,
                        count = currentItems.size,
                        expanded = isExp || isSelectedItem
                    )
                    val cardElev = when {
                        theme.resolvedDark -> 0.dp
                        isExp || isSelectedItem -> 6.dp
                        else -> 3.dp
                    }
                    val cardBg = if (isSelectedItem) colors.primary.copy(alpha = 0.08f) else colors.card
                    val cardBorderColor = if (isSelectedItem) colors.primary else colors.cardBorder
                    val chevronRotation by animateFloatAsState(
                        targetValue = if (isExp) 180f else 0f,
                        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                        label = "cardChevronRot"
                    )
                    val cardInteraction = remember { MutableInteractionSource() }
                    val isCardPressed by cardInteraction.collectIsPressedAsState()
                    val pressScale by animateFloatAsState(
                        targetValue = if (isCardPressed) 0.985f else 1f,
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
                        label = "vaultCardPressScale"
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = tween(180),
                                placementSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                                fadeOutSpec = tween(140)
                            )
                            .scale(pressScale)
                            .shadow(
                                elevation = cardElev,
                                shape = cardShape,
                                ambientColor = Color(0x140F172A),
                                spotColor = Color(0x120F172A)
                            )
                            .clip(cardShape)
                            .background(cardBg)
                            .then(
                                if (theme.showBorders || !theme.resolvedDark || isSelectedItem) {
                                    Modifier.border(if (isSelectedItem) 1.5.dp else colors.cardBorderWidth, cardBorderColor, cardShape)
                                } else Modifier
                            )
                            .padding(15.dp)
                    ) {
                        // Collapsed Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    interactionSource = cardInteraction,
                                    indication = null,
                                    onClick = {
                                        controller.resetAutoLockTimer()
                                        if (controller.multiSelectActive) {
                                            controller.toggleMultiSelectItem(item.id)
                                        } else {
                                            expandedPasswordId = if (isExp) null else item.id
                                            showSecretPasswordId = null
                                        }
                                    },
                                    onLongClick = {
                                        if (controller.multiSelectActive) {
                                            controller.toggleMultiSelectItem(item.id)
                                        } else {
                                            passwordActionTarget = indexed
                                        }
                                    }
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ServiceIconBadge(service = item.service, isNote = item.isNote, badgeSize = 42.dp, iconSize = 20.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.service,
                                    color = colors.text,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.2).sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (item.isNote) "Secure Note" else item.username,
                                    color = colors.mutedText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            if (controller.multiSelectActive) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelectedItem) colors.primary else colors.inputBg)
                                        .border(
                                            1.5.dp,
                                            if (isSelectedItem) colors.primary else colors.mutedText.copy(alpha = 0.4f),
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelectedItem) {
                                        IonIcon("checkmark", 14.dp, Color.White)
                                    }
                                }
                            } else {
                                val isFavItem = controller.isFavorite(item)
                                val favStyle = controller.favoriteIconStyle
                                val favColor = Color(controller.favoriteAccentColor.colorHex)
                                val starTint = if (isFavItem) favColor else colors.mutedText.copy(alpha = 0.5f)
                                val starScale = if (isFavItem) 1.14f else 1f
                                Box(
                                    modifier = Modifier
                                        .padding(end = 2.dp)
                                        .clip(CircleShape)
                                        .semantics {
                                            contentDescription = if (isFavItem) "Remove from favorites" else "Add to favorites"
                                            role = Role.Button
                                        }
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            controller.toggleFavorite(item.id)
                                        }
                                        .padding(6.dp)
                                ) {
                                    IonIcon(
                                        name = if (isFavItem) favStyle.filledIcon else favStyle.outlineIcon,
                                        size = 18.dp,
                                        color = starTint,
                                        modifier = Modifier.scale(starScale)
                                    )
                                }
                                IonIcon(
                                    name = "chevron-down",
                                    size = 20.dp,
                                    color = colors.mutedText,
                                    modifier = Modifier.rotate(chevronRotation)
                                )
                            }
                        }

                        // Expanded Details
                        AnimatedVisibility(
                            visible = isExp,
                            enter = expandVertically(
                                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                            ) + fadeIn(tween(200)),
                            exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
                        ) {
                            Column {
                                Spacer(Modifier.height(12.dp))
                                VaultDivider()
                                Spacer(Modifier.height(12.dp))

                            if (item.username.isNotEmpty()) {
                                ExpandDetailRow(
                                    label = "USERNAME",
                                    value = item.username,
                                    onCopy = { controller.copySensitive(item.username, "Username") }
                                )
                            }
                            if (!item.website.isNullOrBlank()) {
                                ExpandDetailRow(
                                    label = "WEBSITE",
                                    value = item.website,
                                    valueColor = colors.primary,
                                    extraActionIcon = "open-outline",
                                    onExtraAction = {
                                        val rawUrl = item.website.trim()
                                        val normalized = if (rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true)) rawUrl else "https://$rawUrl"
                                        if (!controller.host.openExternalUrl(normalized)) {
                                            controller.showToast("Unable to open website")
                                        }
                                    },
                                    onCopy = { controller.copySensitive(item.website, "Website") }
                                )
                            }
                            if (item.password.isNotEmpty()) {
                                val masked = "●".repeat(minOf(item.password.length, 14))
                                ExpandDetailRow(
                                    label = "PASSWORD",
                                    value = if (isSecShown) item.password else masked,
                                    extraActionIcon = if (isSecShown) "eye-off-outline" else "eye-outline",
                                    onExtraAction = { showSecretPasswordId = if (isSecShown) null else item.id },
                                    onCopy = { controller.copySensitive(item.password, "Password") }
                                )
                            }
                            if (!item.totpSecret.isNullOrBlank()) {
                                ExpandTotpCodeRow(
                                    secret = item.totpSecret,
                                    algorithm = item.effectiveTotpAlgorithm,
                                    digits = item.effectiveTotpDigits,
                                    period = item.effectiveTotpPeriod,
                                    resumeTick = controller.resumeTick,
                                    onCopy = { code -> controller.copySensitive(code, "2FA Code") }
                                )
                            }
                            if (!item.totpBackupCodes.isNullOrBlank()) {
                                ExpandDetailRow(
                                    label = "2FA BACKUP CODES",
                                    value = if (isSecShown) item.totpBackupCodes else "●●●●-●●●●  ●●●●-●●●●",
                                    extraActionIcon = if (isSecShown) "eye-off-outline" else "eye-outline",
                                    onExtraAction = { showSecretPasswordId = if (isSecShown) null else item.id },
                                    onCopy = { controller.copySensitive(item.totpBackupCodes, "Backup Codes") }
                                )
                            }
                            if (!item.notes.isNullOrBlank()) {
                                val noteLabel = if (item.isNote) "SECURE NOTE" else "NOTES"
                                val noteDisplay = if (item.isNote && !isSecShown) "●●●●●●●●●●●●" else item.notes
                                ExpandDetailRow(
                                    label = noteLabel,
                                    value = noteDisplay,
                                    extraActionIcon = if (item.isNote) (if (isSecShown) "eye-off-outline" else "eye-outline") else null,
                                    onExtraAction = if (item.isNote) {
                                        { showSecretPasswordId = if (isSecShown) null else item.id }
                                    } else null,
                                    onCopy = { controller.copySensitive(item.notes, if (item.isNote) "Secure Note" else "Notes") }
                                )
                            }
                            if (!item.loginPin.isNullOrBlank()) {
                                ExpandDetailRow(
                                    label = "LOGIN PIN",
                                    value = if (isSecShown) item.loginPin else "●".repeat(item.loginPin.length),
                                    extraActionIcon = if (isSecShown) "eye-off-outline" else "eye-outline",
                                    onExtraAction = { showSecretPasswordId = if (isSecShown) null else item.id },
                                    onCopy = { controller.copySensitive(item.loginPin, "Login PIN") }
                                )
                            }
                            if (!item.transactionPin.isNullOrBlank()) {
                                ExpandDetailRow(
                                    label = "TRANSACTION PIN",
                                    value = if (isSecShown) item.transactionPin else "●".repeat(item.transactionPin.length),
                                    extraActionIcon = if (item.loginPin.isNullOrBlank()) {
                                        if (isSecShown) "eye-off-outline" else "eye-outline"
                                    } else null,
                                    onExtraAction = if (item.loginPin.isNullOrBlank()) {
                                        { showSecretPasswordId = if (isSecShown) null else item.id }
                                    } else null,
                                    onCopy = { controller.copySensitive(item.transactionPin, "Transaction PIN") }
                                )
                            }
                            item.parseCustomFields().forEach { cf ->
                                ExpandDetailRow(
                                    label = cf.label.uppercase(),
                                    value = if (isSecShown) cf.pin else "●".repeat(minOf(cf.pin.length, 14)),
                                    extraActionIcon = if (isSecShown) "eye-off-outline" else "eye-outline",
                                    onExtraAction = { showSecretPasswordId = if (isSecShown) null else item.id },
                                    onCopy = { controller.copySensitive(cf.pin, cf.label) }
                                )
                            }

                            if (item.createdAt != null || item.modifiedAt != null) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.inputBg)
                                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    item.createdAt?.let { created ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            IonIcon("time-outline", 12.dp, colors.mutedText)
                                            Text("Created ${formatTimestamp(created)}", color = colors.mutedText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    if (item.modifiedAt != null && item.modifiedAt != item.createdAt) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            IonIcon("create-outline", 12.dp, colors.mutedText)
                                            Text("Modified ${formatTimestamp(item.modifiedAt)}", color = colors.mutedText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            }
                        }
                    }
                }
            }
        }
        }
    }

    // 1. Tag Actions Bottom Sheet
    val tTarget = tagActionTarget
    if (tTarget != null) {
        val resolvedTarget = Categories.resolveDeletionTarget(controller.defaultDeleteCategory, effectiveCats)
        val canDeleteTarget = when (tTarget) {
            is TagManageTarget.CategoryTarget -> Categories.canDeleteCategory(tTarget.id, resolvedTarget.id, effectiveCats)
            is TagManageTarget.CustomTagTarget -> true
        }
        val (tName, tSub) = when (tTarget) {
            is TagManageTarget.CategoryTarget -> {
                val roleLabel = if (!canDeleteTarget) "Deletion Target" else "Default Tag"
                tTarget.name to "$roleLabel • ${categoryCounts[tTarget.id] ?: 0} accounts"
            }
            is TagManageTarget.CustomTagTarget -> tTarget.name to "Custom Tag • ${folderCounts[tTarget.name.lowercase()] ?: 0} accounts"
        }
        VaultDialog(onDismissRequest = { tagActionTarget = null }) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { tagActionTarget = null },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(colors.card)
                        .border(1.dp, colors.border, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 12.dp, bottom = 36.dp)
                ) {
                    Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp).width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(colors.border))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tName, color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                            Text(tSub, color = colors.mutedText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape).background(colors.actionTileBg).clickable { tagActionTarget = null },
                            contentAlignment = Alignment.Center
                        ) { IonIcon("close", 18.dp, colors.mutedText, contentDescription = "Close tag actions") }
                    }
                    VaultDivider()
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        ActionTileCard("pencil", "Rename", colors.primary, colors.primary.copy(alpha = 0.094f), onClick = {
                            tagActionTarget = null
                            editTagTarget = tTarget
                            editTagInput = tName
                        })
                        if (canDeleteTarget) {
                            ActionTileCard("trash-outline", "Delete", Color(0xFFEF4444), Color(0x33EF4444), isDestructive = true, onClick = {
                                deleteManagedTag(tTarget)
                            })
                        } else {
                            ActionTileCard("shield-checkmark-outline", "Protected", colors.mutedText, colors.actionTileBg, onClick = {
                                deleteManagedTag(tTarget)
                            })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.actionTileBg)
                            .border(colors.borderWidth, colors.border, RoundedCornerShape(16.dp))
                            .clickable {
                                tagActionTarget = null
                                showCustomizeTagsSheet = true
                            }
                            .padding(vertical = 13.dp, horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        IonIcon("swap-vertical-outline", 18.dp, Color(0xFF8B5CF6))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Reorder All Tags",
                            color = colors.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    if (showCustomizeTagsSheet) {
        CustomizeTagsSheet(
            controller = controller,
            workspace = activeWs,
            onTagRenamedOrDeleted = { nextPill -> selectedPill = nextPill },
            onDismiss = { showCustomizeTagsSheet = false }
        )
    }

    // 2. Password Card Actions 2x2 Sheet
    val pTarget = passwordActionTarget
    if (pTarget != null) {
        val catId = pTarget.item.category ?: "other"
        val catName = vault.categoryOverrides[catId] ?: Categories.getCategoryInfo(catId).name
        val liveIsFav = vault.passwords.find { it.id == pTarget.item.id }?.let(controller::isFavorite) == true
        val favStyle = controller.favoriteIconStyle
        val favColor = Color(controller.favoriteAccentColor.colorHex)
        val sheetStarBg by animateColorAsState(
            targetValue = if (liveIsFav) favColor.copy(alpha = 0.15f) else colors.actionTileBg,
            animationSpec = tween(180),
            label = "sheetFavBg"
        )
        val sheetStarTint by animateColorAsState(
            targetValue = if (liveIsFav) favColor else colors.mutedText,
            animationSpec = tween(180),
            label = "sheetFavTint"
        )
        val sheetStarScale by animateFloatAsState(
            targetValue = if (liveIsFav) 1.12f else 1f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
            label = "sheetFavScale"
        )
        VaultDialog(onDismissRequest = { passwordActionTarget = null }) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { passwordActionTarget = null },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(colors.card)
                        .border(1.dp, colors.border, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 12.dp, bottom = 32.dp)
                ) {
                    Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp).width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(colors.border))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ServiceIconBadge(pTarget.item.service, pTarget.item.isNote, badgeSize = 44.dp, iconSize = 22.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pTarget.item.service, color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${pTarget.item.username.ifEmpty { "Note" }} • ${if (!pTarget.item.folder.isNullOrBlank()) "Tag: ${pTarget.item.folder}" else catName}",
                                color = colors.mutedText,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(sheetStarBg)
                                .semantics {
                                    contentDescription = if (liveIsFav) "Remove from favorites" else "Add to favorites"
                                    role = Role.Button
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    controller.toggleFavorite(pTarget.item.id)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            IonIcon(
                                name = if (liveIsFav) favStyle.filledIcon else favStyle.outlineIcon,
                                size = 18.dp,
                                color = sheetStarTint,
                                modifier = Modifier.scale(sheetStarScale)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(colors.actionTileBg)
                                .semantics {
                                    contentDescription = "Close"
                                    role = Role.Button
                                }
                                .clickable { passwordActionTarget = null },
                            contentAlignment = Alignment.Center
                        ) { IonIcon("close", 18.dp, colors.mutedText) }
                    }
                    VaultDivider()
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        ActionTileCard("pencil", "Edit", colors.primary, colors.primary.copy(alpha = 0.094f), onClick = {
                            passwordActionTarget = null
                            controller.navigate(VaultRoute.Edit(pTarget.item.id))
                        })
                        ActionTileCard("pricetag-outline", "Move", Color(0xFF8B5CF6), Color(0x188B5CF6), onClick = {
                            passwordActionTarget = null
                            moveNewTagInput = ""
                            moveTarget = pTarget
                        })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        ActionTileCard("checkmark-done-outline", "Select", Color(0xFF10B981), Color(0x1810B981), onClick = {
                            passwordActionTarget = null
                            expandedPasswordId = null
                            controller.startMultiSelect(pTarget.item.id)
                        })
                        ActionTileCard("trash-outline", "Delete", Color(0xFFEF4444), Color(0x33EF4444), isDestructive = true, onClick = {
                            passwordActionTarget = null
                            deletePassword(pTarget)
                        })
                    }
                }
            }
        }
    }

    // 3. Move Account Bottom Sheet
    val mTarget = moveTarget
    if (mTarget != null || bulkMoveActive) {
        val dismissMove = {
            moveTarget = null
            bulkMoveActive = false
        }
        val moveSubtitle = if (bulkMoveActive) {
            "${controller.selectedPasswordIds.size} selected item(s) in $activeWs"
        } else {
            "${mTarget?.item?.service.orEmpty()} • ${mTarget?.item?.username.orEmpty()}"
        }
        VaultDialog(onDismissRequest = dismissMove) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .imePadding()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { dismissMove() },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 620.dp)
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(colors.card)
                        .border(1.dp, colors.border, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 12.dp, bottom = 32.dp)
                ) {
                    Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp).width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(colors.border))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x188B5CF6)),
                            contentAlignment = Alignment.Center
                        ) { IonIcon("folder-outline", 22.dp, Color(0xFF8B5CF6)) }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (bulkMoveActive) "Move Selected" else "Move Account", color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                            Text(moveSubtitle, color = colors.mutedText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape).background(colors.inputBg).clickable { dismissMove() },
                            contentAlignment = Alignment.Center
                        ) { IonIcon("close", 18.dp, colors.mutedText) }
                    }
                    VaultDivider()
                    Spacer(Modifier.height(12.dp))

                    VaultTextField(
                        value = moveNewTagInput,
                        onValueChange = { moveNewTagInput = it },
                        placeholder = "Create and move to new tag...",
                        minHeight = 46.dp,
                        cornerRadius = 14.dp,
                        leadingContent = { IonIcon("add-circle-outline", 20.dp, Color(0xFF8B5CF6)) },
                        trailingContent = {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (moveNewTagInput.trim().isNotEmpty()) Color(0xFF8B5CF6) else colors.border)
                                    .clickable(enabled = moveNewTagInput.trim().isNotEmpty()) { quickCreateAndMove() },
                                contentAlignment = Alignment.Center
                            ) { IonIcon("arrow-forward", 16.dp, Color.White) }
                        },
                        modifier = Modifier.padding(bottom = 12.dp)
                    )

                    Text(
                        "TAGS (${effectiveCats.size + uniqueFolders.size})",
                        color = colors.mutedText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )

                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val allEntries = orderedTags.map { entry ->
                            when (entry) {
                                is WorkspaceTagEntry.BuiltIn ->
                                    Triple(entry.name, "${categoryCounts[entry.category.id] ?: 0}", entry.category.id to false)
                                is WorkspaceTagEntry.Custom ->
                                    Triple(entry.displayLabel(orderedTags), "${folderCounts[entry.name.lowercase()] ?: 0}", entry.name to true)
                            }
                        }
                        allEntries.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { (title, cnt, keyPair) ->
                                    val (rawKey, isCustom) = keyPair
                                    val isCurrent = if (!bulkMoveActive && mTarget != null) {
                                        if (isCustom) {
                                            mTarget.item.folder?.trim().equals(rawKey, ignoreCase = true)
                                        } else {
                                            mTarget.item.folder.isNullOrBlank() && (mTarget.item.category ?: "other") == rawKey
                                        }
                                    } else false
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(if (isCurrent) colors.primary.copy(alpha = 0.08f) else colors.actionTileBg)
                                            .border(1.dp, if (isCurrent) colors.primary else colors.border, RoundedCornerShape(16.dp))
                                            .clickable {
                                                if (isCustom) moveToCustomTag(mTarget, rawKey) else moveToCategory(mTarget, rawKey)
                                            }
                                            .padding(vertical = 12.dp, horizontal = 14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(title, color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("$cnt ${if (cnt == "1") "account" else "accounts"}", color = colors.mutedText, fontSize = 12.sp)
                                        }
                                        if (isCurrent) {
                                            Box(
                                                modifier = Modifier.size(24.dp).clip(CircleShape).background(colors.primary),
                                                contentAlignment = Alignment.Center
                                            ) { IonIcon("checkmark", 14.dp, Color.White) }
                                        }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    // 4. Create / Edit Tag Modal
    if (showAddTagModal || editTagTarget != null) {
        val isEdit = editTagTarget != null
        val curText = if (isEdit) editTagInput else newTagName
        VaultDialog(
            onDismissRequest = {
                showAddTagModal = false
                editTagTarget = null
            }
        ) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).imePadding().padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 380.dp)
                        .shadow(16.dp, RoundedCornerShape(24.dp))
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.dullCardBg)
                        .border(1.dp, colors.dullCardBorder, RoundedCornerShape(24.dp))
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(colors.primary.copy(alpha = 0.094f)),
                                contentAlignment = Alignment.Center
                            ) { IonIcon(if (isEdit) "pencil" else "add", if (isEdit) 16.dp else 20.dp, colors.primary) }
                            Text(if (isEdit) "Edit Tag Name" else "Create New Tag", color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Box(
                            modifier = Modifier.size(32.dp).clip(CircleShape).background(colors.dullCancelBg).border(1.dp, colors.dullCancelBorder, CircleShape)
                                .clickable { showAddTagModal = false; editTagTarget = null },
                            contentAlignment = Alignment.Center
                        ) { IonIcon("close", 18.dp, colors.mutedText) }
                    }
                    if (!isEdit) {
                        Text(
                            "Create a custom tag to group and filter your accounts.",
                            color = colors.mutedText,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(bottom = 14.dp)
                        )
                    }
                    VaultTextField(
                        value = curText,
                        onValueChange = { next ->
                            val c = next.take(25)
                            if (isEdit) editTagInput = c else newTagName = c
                        },
                        placeholder = "Tag name",
                        minHeight = 48.dp,
                        cornerRadius = 12.dp,
                        backgroundColor = colors.dullInputBg,
                        borderColor = colors.dullInputBorder,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                                .background(colors.dullCancelBg).border(1.dp, colors.dullCancelBorder, RoundedCornerShape(12.dp))
                                .clickable { showAddTagModal = false; editTagTarget = null },
                            contentAlignment = Alignment.Center
                        ) { Text("Cancel", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                        Box(
                            modifier = Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                                .background(colors.primary)
                                .clickable { if (isEdit) renameManagedTag() else createNewTag() },
                            contentAlignment = Alignment.Center
                        ) { Text(if (isEdit) "Save" else "Create", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }

    // 5. 2FA Authenticator Bottom Sheet
    if (showTotpModal) {
        AuthenticatorSheet(
            accounts = active2faAccounts.map { it.item to it.globalIndex },
            activeWorkspace = activeWs,
            controller = controller,
            onDismiss = { showTotpModal = false }
        )
    }

    if (showWorkspaceSheet) {
        WorkspaceSwitcherSheet(
            controller = controller,
            onDismiss = { showWorkspaceSheet = false }
        )
    }
}

@Composable
private fun FilterPill(
    label: String,
    count: Int,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    icon: String? = null,
    iconColor: Color? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    SoftSelectableChip(
        label = label,
        icon = icon,
        iconColor = iconColor,
        count = count,
        isSelected = isSelected,
        modifier = modifier,
        onClick = onClick,
        onLongClick = onLongClick
    )
}

@Composable
private fun ExpandDetailRow(
    label: String,
    value: String,
    valueColor: Color? = null,
    extraActionIcon: String? = null,
    onExtraAction: (() -> Unit)? = null,
    onCopy: () -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Text(
            text = label,
            color = colors.mutedText,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = value,
                color = valueColor ?: colors.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (extraActionIcon != null && onExtraAction != null) {
                    val actionDesc = if (extraActionIcon.contains("eye-off")) "Hide $label" else "Show $label"
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickableNoRipple(onClick = onExtraAction),
                        contentAlignment = Alignment.Center
                    ) {
                        IonIcon(extraActionIcon, 18.dp, colors.primary, contentDescription = actionDesc)
                    }
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickableNoRipple(onClick = onCopy),
                    contentAlignment = Alignment.Center
                ) {
                    IonIcon("copy-outline", 18.dp, colors.primary, contentDescription = "Copy $label")
                }
            }
        }
    }
}

@Composable
private fun ExpandTotpCodeRow(
    secret: String,
    algorithm: String = "SHA1",
    digits: Int = 6,
    period: Int = 30,
    resumeTick: Int = 0,
    onCopy: (String) -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    var totpTick by remember(secret, algorithm, digits, period) { mutableIntStateOf(0) }
    LaunchedEffect(secret, algorithm, digits, period, resumeTick) {
        while (true) {
            delay(TotpEngine.millisUntilNextSecondBoundary())
            totpTick++
        }
    }
    val det = remember(secret, algorithm, digits, period, totpTick, resumeTick) {
        TotpEngine.getTOTPDetails(
            secret = secret,
            algorithm = algorithm,
            digits = digits,
            period = period
        )
    }
    Column(modifier = Modifier.padding(bottom = 10.dp)) {
        Text("2FA CODE", color = colors.mutedText, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
        if (!det.isValid) {
            Text(
                "Invalid 2FA secret",
                color = Color(0xFFEF4444),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp)
            )
        } else {
            val formatted = when (det.code.length) {
                6 -> "${det.code.substring(0, 3)} ${det.code.substring(3)}"
                7 -> "${det.code.substring(0, 3)} ${det.code.substring(3)}"
                8 -> "${det.code.substring(0, 4)} ${det.code.substring(4)}"
                else -> det.code
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(formatted, color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                    Text("${det.remainingSeconds}s", color = colors.mutedText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickableNoRipple { onCopy(det.code) },
                    contentAlignment = Alignment.Center
                ) {
                    IonIcon(
                        "copy-outline",
                        18.dp,
                        colors.primary,
                        contentDescription = "Copy 2FA code"
                    )
                }
            }
        }
    }
}
