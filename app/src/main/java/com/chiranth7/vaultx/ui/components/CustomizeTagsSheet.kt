package com.chiranth7.vaultx.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.chiranth7.vaultx.core.Categories
import com.chiranth7.vaultx.core.WorkspaceTagEntry
import com.chiranth7.vaultx.core.displayLabel
import com.chiranth7.vaultx.ui.VaultAppController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Container-level drag-and-drop list reorder state ported from webstack's CustomizeTagsSheet.
 * Uses continuous finger tracking, midpoint swap detection, boundary auto-scrolling,
 * layout anchor stability, and spring settling without losing pointer streams on row moves.
 */
private class TagDragDropState(
    val state: LazyListState,
    private val scope: CoroutineScope,
    private val density: Float,
    private val onStartHaptic: () -> Unit,
    private val onSwapHaptic: () -> Unit,
    private val onMove: (Int, Int) -> Unit,
    private val onCommit: () -> Unit
) {
    var draggingItemIndex by mutableStateOf<Int?>(null)
        private set

    var edgeScrollVelocity by mutableFloatStateOf(0f)
        private set

    private var draggingItemDraggedDelta by mutableFloatStateOf(0f)
    private var draggingItemInitialOffset by mutableIntStateOf(0)

    val draggingItemOffset: Float
        get() = draggingItemLayoutInfo?.let { item ->
            draggingItemInitialOffset + draggingItemDraggedDelta - item.offset
        } ?: 0f

    val draggingItemLayoutInfo: LazyListItemInfo?
        get() = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == draggingItemIndex }

    var previousIndexOfDraggedItem by mutableStateOf<Int?>(null)
        private set

    val previousItemOffset = Animatable(0f)

    fun onDragStart(offset: Offset) {
        val viewportWidth = state.layoutInfo.viewportSize.width
        if (viewportWidth > 0 && offset.x > viewportWidth - 54 * density) {
            return
        }

        state.layoutInfo.visibleItemsInfo
            .firstOrNull { item -> offset.y.toInt() in item.offset..(item.offset + item.size) }
            ?.also {
                draggingItemIndex = it.index
                draggingItemInitialOffset = it.offset
                draggingItemDraggedDelta = 0f
                onStartHaptic()
            }
    }

    fun onDragInterrupted() {
        if (draggingItemIndex != null) {
            previousIndexOfDraggedItem = draggingItemIndex
            val startOffset = draggingItemOffset
            scope.launch {
                previousItemOffset.snapTo(startOffset)
                previousItemOffset.animateTo(
                    0f,
                    spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 1f)
                )
                previousIndexOfDraggedItem = null
            }
        }
        draggingItemDraggedDelta = 0f
        edgeScrollVelocity = 0f
        draggingItemIndex = null
        draggingItemInitialOffset = 0
        onCommit()
    }

    fun clearEdgeScroll() {
        edgeScrollVelocity = 0f
    }

    fun checkForSwapAndEdgeScroll() {
        val draggingItem = draggingItemLayoutInfo ?: run {
            edgeScrollVelocity = 0f
            return
        }
        var currentItem = draggingItem
        val visible = state.layoutInfo.visibleItemsInfo
        val startOffset = currentItem.offset + draggingItemOffset
        val endOffset = startOffset + currentItem.size
        val middleOffset = startOffset + (endOffset - startOffset) / 2f

        val targetItem = visible.find { item ->
            middleOffset.toInt() in item.offset..item.offsetEnd && currentItem.index != item.index
        } ?: when {
            visible.isNotEmpty() && middleOffset > visible.last().offsetEnd && currentItem.index != visible.last().index -> visible.last()
            visible.isNotEmpty() && middleOffset < visible.first().offset && currentItem.index != visible.first().index -> visible.first()
            else -> null
        }

        if (targetItem != null) {
            if (
                currentItem.index == state.firstVisibleItemIndex ||
                targetItem.index == state.firstVisibleItemIndex
            ) {
                state.requestScrollToItem(
                    state.firstVisibleItemIndex,
                    state.firstVisibleItemScrollOffset
                )
            }
            onSwapHaptic()
            onMove(currentItem.index, targetItem.index)
            draggingItemIndex = targetItem.index
            currentItem = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetItem.index } ?: currentItem
        }

        val currentStart = currentItem.offset + draggingItemOffset
        val currentEnd = currentStart + currentItem.size
        val bottomOverscroll = (currentEnd - state.layoutInfo.viewportEndOffset).coerceAtLeast(0f)
        val topOverscroll = (currentStart - state.layoutInfo.viewportStartOffset).coerceAtMost(0f)
        edgeScrollVelocity = when {
            bottomOverscroll > 0f && state.canScrollForward -> {
                val maxForward = (currentItem.offsetEnd - state.layoutInfo.viewportStartOffset - 16).coerceAtLeast(0).toFloat()
                bottomOverscroll.coerceIn(2f, 20f).coerceAtMost(maxForward)
            }
            topOverscroll < 0f && state.canScrollBackward -> {
                val maxBackward = (state.layoutInfo.viewportEndOffset - currentItem.offset - 16).coerceAtLeast(0).toFloat()
                (-(-topOverscroll).coerceIn(2f, 20f)).coerceAtLeast(-maxBackward)
            }
            else -> 0f
        }
    }

    fun onDrag(offset: Offset) {
        draggingItemDraggedDelta += offset.y
        checkForSwapAndEdgeScroll()
    }

    private val LazyListItemInfo.offsetEnd: Int
        get() = this.offset + this.size
}

private fun Modifier.dragContainer(dragDropState: TagDragDropState): Modifier =
    pointerInput(dragDropState) {
        detectDragGesturesAfterLongPress(
            onDrag = { change, offset ->
                change.consume()
                dragDropState.onDrag(offset)
            },
            onDragStart = { offset ->
                dragDropState.onDragStart(offset)
            },
            onDragEnd = {
                dragDropState.onDragInterrupted()
            },
            onDragCancel = {
                dragDropState.onDragInterrupted()
            }
        )
    }

@Composable
private fun rememberTagDragDropState(
    listState: LazyListState,
    onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    onCommit: () -> Unit
): TagDragDropState {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnCommit by rememberUpdatedState(onCommit)

    val state = remember(listState) {
        TagDragDropState(
            state = listState,
            scope = scope,
            density = density,
            onStartHaptic = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
            onSwapHaptic = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
            onMove = { from, to -> currentOnMove(from, to) },
            onCommit = { currentOnCommit() }
        )
    }

    val isDragging = state.draggingItemIndex != null
    LaunchedEffect(isDragging) {
        while (state.draggingItemIndex != null) {
            val speed = state.edgeScrollVelocity
            if (speed != 0f) {
                val scrolled = listState.scrollBy(speed)
                if (scrolled == 0f) {
                    state.clearEdgeScroll()
                } else {
                    withFrameNanos {}
                    state.checkForSwapAndEdgeScroll()
                }
            }
            delay(16)
        }
    }

    return state
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CustomizeTagsSheet(
    controller: VaultAppController,
    workspace: String,
    onTagRenamedOrDeleted: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val haptics = LocalHapticFeedback.current
    val vault = controller.vault ?: return

    val workspacePasswords = remember(vault.passwords, workspace) {
        vault.passwords.filter { it.effectiveWorkspace == workspace }
    }
    val extraFolders = remember(workspacePasswords) {
        workspacePasswords.mapNotNull { it.folder?.trim()?.takeIf { f -> f.isNotEmpty() } }
    }
    val orderedTags = remember(vault, workspace, extraFolders) {
        vault.getOrderedWorkspaceTags(workspace, extraFolders)
    }
    var localTags by remember(workspace) { mutableStateOf(orderedTags) }
    var pendingOrderTokens by remember(workspace) { mutableStateOf<List<String>?>(null) }

    val categoryCounts = remember(workspacePasswords) {
        val map = mutableMapOf<String, Int>()
        workspacePasswords.forEach { p ->
            if (p.folder.isNullOrBlank()) {
                val c = p.category ?: "other"
                map[c] = (map[c] ?: 0) + 1
            }
        }
        map
    }
    val folderCounts = remember(workspacePasswords) {
        val map = mutableMapOf<String, Int>()
        workspacePasswords.forEach { p ->
            val f = p.folder?.trim()?.lowercase().orEmpty()
            if (f.isNotEmpty()) map[f] = (map[f] ?: 0) + 1
        }
        map
    }

    val effectiveCats = remember(vault, workspace) {
        Categories.getEffectiveCategories(
            vault.getWorkspaceDeletedCategories(workspace),
            vault.categoryOverrides
        )
    }
    val resolvedTarget = remember(controller.defaultDeleteCategory, effectiveCats) {
        Categories.resolveDeletionTarget(controller.defaultDeleteCategory, effectiveCats)
    }

    var expandedMenuToken by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<WorkspaceTagEntry?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var showCreateTagModal by remember { mutableStateOf(false) }
    var createTagInput by remember { mutableStateOf("") }

    fun countFor(entry: WorkspaceTagEntry): Int = when (entry) {
        is WorkspaceTagEntry.BuiltIn -> categoryCounts[entry.category.id] ?: 0
        is WorkspaceTagEntry.Custom -> folderCounts[entry.name.lowercase()] ?: 0
    }

    fun persistTagOrder(nextList: List<WorkspaceTagEntry>) {
        val tokens = nextList.map { it.token }
        pendingOrderTokens = tokens
        controller.mutateVaultAsync(
            errorFallback = "Failed to save tag order",
            onSuccess = {
                if (pendingOrderTokens == tokens) {
                    pendingOrderTokens = null
                }
            },
            onFailure = { e ->
                pendingOrderTokens = null
                localTags = orderedTags
                controller.showAlert("Error", e.message ?: "Failed to save tag order")
            }
        ) { latest ->
            val nextOrderMap = latest.workspaceTagOrder.toMutableMap()
            nextOrderMap[workspace] = tokens
            latest.copy(workspaceTagOrder = nextOrderMap)
        }
    }

    fun handleCreateTag() {
        val trimmed = createTagInput.trim()
        if (trimmed.isEmpty()) {
            controller.showAlert("Required", "Please enter a tag name.")
            return
        }
        if (localTags.any { it.name.equals(trimmed, ignoreCase = true) }) {
            controller.showAlert("Already Exists", "A tag named \"$trimmed\" already exists.")
            return
        }
        controller.mutateVaultAsync(
            errorFallback = "Failed to create tag",
            onSuccess = {
                createTagInput = ""
                showCreateTagModal = false
                controller.showToast("Tag \"$trimmed\" created")
            }
        ) { latest ->
            val wsTags = latest.getWorkspaceCustomTags(workspace).toMutableList().apply {
                if (none { it.equals(trimmed, ignoreCase = true) }) add(trimmed)
            }
            val nextMap = latest.workspaceCustomTags.toMutableMap().apply { put(workspace, wsTags) }
            val nextOrderMap = latest.workspaceTagOrder.toMutableMap()
            val latestExtraFolders = latest.passwords
                .filter { it.effectiveWorkspace == workspace }
                .mapNotNull { it.folder?.trim()?.takeIf { f -> f.isNotEmpty() } }
            val curOrder = latest.getOrderedWorkspaceTags(workspace, latestExtraFolders).map { it.token }.toMutableList()
            val newToken = WorkspaceTagEntry.Custom(trimmed).token
            if (curOrder.none { it.equals(newToken, ignoreCase = true) }) {
                curOrder.add(newToken)
            }
            nextOrderMap[workspace] = curOrder
            latest.copy(
                workspaceCustomTags = nextMap,
                customTags = if (workspace == "Personal") wsTags else latest.customTags,
                workspaceTagOrder = nextOrderMap
            )
        }
    }

    fun handleRenameTag() {
        val target = renameTarget ?: return
        val trimmed = renameInput.trim()
        if (trimmed.isEmpty()) return
        val conflict = localTags.any { existing ->
            existing.token != target.token && existing.name.equals(trimmed, ignoreCase = true)
        }
        if (conflict) {
            controller.showAlert("Already Exists", "A tag named \"$trimmed\" already exists.")
            return
        }
        when (target) {
            is WorkspaceTagEntry.BuiltIn -> {
                controller.mutateVaultAsync(
                    errorFallback = "Failed to rename tag",
                    onSuccess = {
                        renameTarget = null
                        renameInput = ""
                    }
                ) { latest ->
                    val nextOverrides = latest.categoryOverrides.toMutableMap().apply {
                        put(target.category.id, trimmed)
                    }
                    latest.copy(categoryOverrides = nextOverrides)
                }
            }
            is WorkspaceTagEntry.Custom -> {
                val oldName = target.name
                val oldToken = target.token
                val newToken = WorkspaceTagEntry.Custom(trimmed).token
                controller.mutateVaultAsync(
                    errorFallback = "Failed to rename tag",
                    onSuccess = {
                        onTagRenamedOrDeleted?.invoke("folder:${trimmed.lowercase()}")
                        renameTarget = null
                        renameInput = ""
                    }
                ) { latest ->
                    val wsTags = latest.getWorkspaceCustomTags(workspace).map {
                        if (it.equals(oldName, ignoreCase = true)) trimmed else it
                    }
                    val nextMap = latest.workspaceCustomTags.toMutableMap().apply { put(workspace, wsTags) }
                    val nextPasswords = latest.passwords.map { p ->
                        if (p.effectiveWorkspace == workspace && p.folder?.trim().equals(oldName, ignoreCase = true)) {
                            p.copy(folder = trimmed, modifiedAt = System.currentTimeMillis())
                        } else p
                    }
                    val nextOrderMap = latest.workspaceTagOrder.toMutableMap()
                    latest.getWorkspaceTagOrder(workspace).takeIf { it.isNotEmpty() }?.let { curOrder ->
                        nextOrderMap[workspace] = curOrder.map { tok ->
                            if (tok.equals(oldToken, ignoreCase = true)) newToken else tok
                        }
                    }
                    latest.copy(
                        passwords = nextPasswords,
                        workspaceCustomTags = nextMap,
                        customTags = if (workspace == "Personal") wsTags else latest.customTags,
                        workspaceTagOrder = nextOrderMap
                    )
                }
            }
        }
    }

    fun handleDeleteTag(target: WorkspaceTagEntry) {
        when (target) {
            is WorkspaceTagEntry.BuiltIn -> {
                if (!Categories.canDeleteCategory(target.category.id, resolvedTarget.id, effectiveCats)) {
                    controller.showAlert(
                        "Cannot Delete",
                        "\"${target.name}\" is your Tag Deletion Target or the last remaining tag. Change Tag Deletion Target in General Settings first."
                    )
                    return
                }
                controller.showAlert(
                    title = "Delete \"${target.name}\"?",
                    message = "Passwords in \"${target.name}\" will be moved to \"${resolvedTarget.name}\".",
                    cancelText = "Cancel",
                    confirmText = "Delete",
                    type = AlertType.DESTRUCTIVE,
                    onConfirm = {
                        controller.mutateVaultAsync(
                            errorFallback = "Failed to delete tag",
                            onSuccess = { onTagRenamedOrDeleted?.invoke("all") }
                        ) { latest ->
                            val now = System.currentTimeMillis()
                            val nextDel = (latest.getWorkspaceDeletedCategories(workspace) + target.category.id).distinct()
                            val nextDelMap = latest.workspaceDeletedCategories.toMutableMap().apply {
                                put(workspace, nextDel)
                            }
                            val nextPasswords = latest.passwords.map { p ->
                                if (p.effectiveWorkspace == workspace && p.folder.isNullOrBlank() &&
                                    (p.category ?: "other") == target.category.id
                                ) {
                                    p.copy(category = resolvedTarget.id, modifiedAt = now)
                                } else p
                            }
                            val nextOrderMap = latest.workspaceTagOrder.toMutableMap()
                            latest.getWorkspaceTagOrder(workspace).takeIf { it.isNotEmpty() }?.let { curOrder ->
                                nextOrderMap[workspace] = curOrder.filterNot { it.equals(target.token, ignoreCase = true) }
                            }
                            latest.copy(
                                passwords = nextPasswords,
                                workspaceDeletedCategories = nextDelMap,
                                workspaceTagOrder = nextOrderMap
                            )
                        }
                    }
                )
            }
            is WorkspaceTagEntry.Custom -> {
                controller.showAlert(
                    title = "Delete \"${target.name}\"?",
                    message = "Passwords tagged \"${target.name}\" will remain safely in your vault and move to \"${resolvedTarget.name}\".",
                    cancelText = "Cancel",
                    confirmText = "Delete",
                    type = AlertType.DESTRUCTIVE,
                    onConfirm = {
                        controller.mutateVaultAsync(
                            errorFallback = "Failed to delete tag",
                            onSuccess = { onTagRenamedOrDeleted?.invoke("all") }
                        ) { latest ->
                            val now = System.currentTimeMillis()
                            val wsTags = latest.getWorkspaceCustomTags(workspace).filterNot {
                                it.equals(target.name, ignoreCase = true)
                            }
                            val nextMap = latest.workspaceCustomTags.toMutableMap().apply { put(workspace, wsTags) }
                            val nextPasswords = latest.passwords.map { p ->
                                if (p.effectiveWorkspace == workspace &&
                                    p.folder?.trim().equals(target.name, ignoreCase = true)
                                ) {
                                    p.copy(category = resolvedTarget.id, folder = null, modifiedAt = now)
                                } else p
                            }
                            val nextOrderMap = latest.workspaceTagOrder.toMutableMap()
                            latest.getWorkspaceTagOrder(workspace).takeIf { it.isNotEmpty() }?.let { curOrder ->
                                nextOrderMap[workspace] = curOrder.filterNot { it.equals(target.token, ignoreCase = true) }
                            }
                            latest.copy(
                                passwords = nextPasswords,
                                workspaceCustomTags = nextMap,
                                customTags = if (workspace == "Personal") wsTags else latest.customTags,
                                workspaceTagOrder = nextOrderMap
                            )
                        }
                    }
                )
            }
        }
    }

    fun handleResetOrder() {
        controller.showAlert(
            title = "Reset Tag Order?",
            message = "Restore the default order for tags in \"$workspace\"?",
            cancelText = "Cancel",
            confirmText = "Reset Order",
            onConfirm = {
                controller.mutateVaultAsync(
                    errorFallback = "Failed to reset tag order",
                    onSuccess = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        controller.showToast("Tag order reset")
                    }
                ) { latest ->
                    val nextOrderMap = latest.workspaceTagOrder.toMutableMap().apply {
                        keys.filter { it.equals(workspace, ignoreCase = true) }.forEach { remove(it) }
                    }
                    latest.copy(workspaceTagOrder = nextOrderMap)
                }
            }
        )
    }

    val listState = rememberLazyListState()
    val dragDropState = rememberTagDragDropState(
        listState = listState,
        onMove = { fromIndex, toIndex ->
            if (fromIndex in localTags.indices && toIndex in localTags.indices) {
                val updated = localTags.toMutableList().apply {
                    val moved = removeAt(fromIndex)
                    add(toIndex.coerceIn(0, size), moved)
                }
                localTags = updated
            }
        },
        onCommit = {
            if (localTags != orderedTags) {
                persistTagOrder(localTags)
            }
        }
    )

    LaunchedEffect(orderedTags, dragDropState.draggingItemIndex) {
        if (dragDropState.draggingItemIndex != null) return@LaunchedEffect
        val pending = pendingOrderTokens
        if (pending == null) {
            localTags = orderedTags
        } else if (orderedTags.map { it.token } == pending) {
            pendingOrderTokens = null
            localTags = orderedTags
        }
    }

    VaultDialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() },
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(colors.dullCardBg)
                    .border(
                        width = colors.borderWidth,
                        color = colors.dullCardBorder,
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 12.dp, bottom = 24.dp)
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 14.dp)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.border)
                )

                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Customize & Reorder Tags",
                            color = colors.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Long-press and drag rows to rearrange • $workspace",
                            color = colors.mutedText,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.dullCancelBg)
                            .border(1.dp, colors.dullCancelBorder, CircleShape)
                            .semantics {
                                contentDescription = "Close customize tags"
                                role = Role.Button
                            }
                            .clickable { onDismiss() },
                        contentAlignment = Alignment.Center
                    ) {
                        IonIcon("close", 18.dp, colors.mutedText)
                    }
                }

                // 1. Live Preview Card
                Surface(
                    color = colors.dullInputBg,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(colors.borderWidth, colors.dullInputBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp)
                    ) {
                        Text(
                            text = "PREVIEW",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.mutedText,
                            letterSpacing = 1.2.sp,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item(key = "__preview_all__") {
                                SoftSelectableChip(
                                    label = "All",
                                    count = workspacePasswords.size,
                                    isSelected = true,
                                    onClick = {}
                                )
                            }
                            items(localTags, key = { it.token }) { tagEntry ->
                                SoftSelectableChip(
                                    label = tagEntry.displayLabel(localTags),
                                    count = countFor(tagEntry),
                                    isSelected = false,
                                    onClick = {}
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // 2. Reorderable Tag List
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.card,
                    border = BorderStroke(colors.borderWidth, colors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 300.dp)
                ) {
                    if (localTags.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No tags yet",
                                color = colors.mutedText,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .dragContainer(dragDropState)
                        ) {
                            itemsIndexed(localTags, key = { _, item -> item.token }) { index, entry ->
                                val count = countFor(entry)
                                val isBeingDragged = dragDropState.draggingItemIndex == index
                                val isPrevious = dragDropState.previousIndexOfDraggedItem == index
                                val isDeletionTarget = entry is WorkspaceTagEntry.BuiltIn &&
                                    entry.category.id == resolvedTarget.id

                                Surface(
                                    color = if (isBeingDragged) colors.inputBg else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp),
                                    border = if (isBeingDragged) BorderStroke(1.dp, colors.primary.copy(alpha = 0.55f)) else null,
                                    shadowElevation = if (isBeingDragged) 6.dp else 0.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .zIndex(if (isBeingDragged || isPrevious) 10f else 0f)
                                        .graphicsLayer {
                                            if (isBeingDragged) {
                                                translationY = dragDropState.draggingItemOffset
                                                scaleX = 1.02f
                                                scaleY = 1.02f
                                            } else if (isPrevious) {
                                                translationY = dragDropState.previousItemOffset.value
                                            }
                                        }
                                        .then(if (isBeingDragged || isPrevious) Modifier else Modifier.animateItem())
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp, horizontal = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier.size(28.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    IonIcon(
                                                        name = "reorder-three-outline",
                                                        size = 18.dp,
                                                        color = if (isBeingDragged) colors.primary else colors.mutedText,
                                                        contentDescription = "Drag to reorder ${entry.name}"
                                                    )
                                                }
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = entry.displayLabel(localTags),
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 14.5.sp,
                                                    color = colors.text,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "($count)",
                                                    fontSize = 12.5.sp,
                                                    color = colors.mutedText
                                                )
                                                if (isDeletionTarget) {
                                                    Spacer(Modifier.width(6.dp))
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(Color(0xFF10B981).copy(alpha = 0.12f))
                                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    ) {
                                                        Text(
                                                            text = "Target",
                                                            color = Color(0xFF10B981),
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                            }

                                            // 3-Dot Overflow Menu
                                            Box {
                                                Box(
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(CircleShape)
                                                        .semantics {
                                                            contentDescription = "Tag options for ${entry.name}"
                                                            role = Role.Button
                                                        }
                                                        .clickable {
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            expandedMenuToken = entry.token
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    IonIcon(
                                                        name = "ellipsis-vertical",
                                                        size = 17.dp,
                                                        color = colors.mutedText
                                                    )
                                                }

                                                DropdownMenu(
                                                    expanded = expandedMenuToken == entry.token,
                                                    onDismissRequest = { expandedMenuToken = null },
                                                    shape = RoundedCornerShape(16.dp),
                                                    containerColor = colors.dullCardBg,
                                                    tonalElevation = 0.dp,
                                                    shadowElevation = 6.dp,
                                                    border = BorderStroke(0.75.dp, colors.dullCardBorder),
                                                    modifier = Modifier.widthIn(min = 172.dp)
                                                ) {
                                                    if (localTags.size > 1) {
                                                        if (index > 0) {
                                                            DropdownMenuItem(
                                                                text = {
                                                                    Text(
                                                                        text = "Move Up",
                                                                        fontSize = 14.sp,
                                                                        fontWeight = FontWeight.Medium,
                                                                        color = colors.text
                                                                    )
                                                                },
                                                                leadingIcon = {
                                                                    IonIcon("arrow-up", 16.dp, colors.text)
                                                                },
                                                                onClick = {
                                                                    expandedMenuToken = null
                                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    val updated = localTags.toMutableList().apply {
                                                                        add(index - 1, removeAt(index))
                                                                    }
                                                                    localTags = updated
                                                                    persistTagOrder(updated)
                                                                }
                                                            )
                                                        }
                                                        if (index < localTags.lastIndex) {
                                                            DropdownMenuItem(
                                                                text = {
                                                                    Text(
                                                                        text = "Move Down",
                                                                        fontSize = 14.sp,
                                                                        fontWeight = FontWeight.Medium,
                                                                        color = colors.text
                                                                    )
                                                                },
                                                                leadingIcon = {
                                                                    IonIcon("arrow-down", 16.dp, colors.text)
                                                                },
                                                                onClick = {
                                                                    expandedMenuToken = null
                                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    val updated = localTags.toMutableList().apply {
                                                                        add(index + 1, removeAt(index))
                                                                    }
                                                                    localTags = updated
                                                                    persistTagOrder(updated)
                                                                }
                                                            )
                                                        }
                                                        VaultDivider()
                                                    }

                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                text = "Rename",
                                                                fontSize = 14.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                color = colors.text
                                                            )
                                                        },
                                                        leadingIcon = {
                                                            IonIcon("pencil", 16.dp, colors.text)
                                                        },
                                                        onClick = {
                                                            expandedMenuToken = null
                                                            renameTarget = entry
                                                            renameInput = entry.name
                                                        }
                                                    )

                                                    val canDelete = when (entry) {
                                                        is WorkspaceTagEntry.BuiltIn ->
                                                            Categories.canDeleteCategory(entry.category.id, resolvedTarget.id, effectiveCats)
                                                        is WorkspaceTagEntry.Custom -> true
                                                    }
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                text = if (canDelete) "Delete" else "Deletion Target",
                                                                fontSize = 14.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                color = if (canDelete) Color(0xFFEF4444) else colors.mutedText
                                                            )
                                                        },
                                                        leadingIcon = {
                                                            IonIcon(
                                                                name = if (canDelete) "trash-outline" else "shield-checkmark-outline",
                                                                size = 16.dp,
                                                                color = if (canDelete) Color(0xFFEF4444) else colors.mutedText
                                                            )
                                                        },
                                                        onClick = {
                                                            expandedMenuToken = null
                                                            handleDeleteTag(entry)
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        if (index < localTags.lastIndex) {
                                            VaultDivider()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // 3. Bottom Action Bar: Reset Order on Left, + New Tag on Right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hasCustomOrder = vault.getWorkspaceTagOrder(workspace).isNotEmpty()
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = hasCustomOrder) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                handleResetOrder()
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        IonIcon(
                            name = "refresh-outline",
                            size = 16.dp,
                            color = if (hasCustomOrder) colors.mutedText else colors.mutedText.copy(alpha = 0.4f)
                        )
                        Text(
                            text = "Reset Order",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (hasCustomOrder) colors.mutedText else colors.mutedText.copy(alpha = 0.4f)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.primary)
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                createTagInput = ""
                                showCreateTagModal = true
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IonIcon("add", 16.dp, Color.White)
                        Text(
                            text = "New Tag",
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    // Create Tag Modal
    if (showCreateTagModal) {
        VaultDialog(onDismissRequest = { showCreateTagModal = false }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .imePadding()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 380.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.dullCardBg)
                        .border(1.dp, colors.dullCardBorder, RoundedCornerShape(24.dp))
                        .padding(20.dp)
                ) {
                    Text(
                        text = "New Tag",
                        color = colors.text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(bottom = 14.dp)
                    )
                    VaultTextField(
                        value = createTagInput,
                        onValueChange = { createTagInput = it.take(25) },
                        placeholder = "Tag name",
                        minHeight = 48.dp,
                        cornerRadius = 12.dp,
                        backgroundColor = colors.dullInputBg,
                        borderColor = colors.dullInputBorder,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.dullCancelBg)
                                .border(1.dp, colors.dullCancelBorder, RoundedCornerShape(12.dp))
                                .clickable { showCreateTagModal = false },
                            contentAlignment = Alignment.Center
                        ) { Text("Cancel", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.primary)
                                .clickable { handleCreateTag() },
                            contentAlignment = Alignment.Center
                        ) { Text("Create", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }

    // Rename Tag Modal
    if (renameTarget != null) {
        VaultDialog(onDismissRequest = { renameTarget = null }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .imePadding()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 380.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.dullCardBg)
                        .border(1.dp, colors.dullCardBorder, RoundedCornerShape(24.dp))
                        .padding(20.dp)
                ) {
                    Text(
                        text = "Rename Tag",
                        color = colors.text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(bottom = 14.dp)
                    )
                    VaultTextField(
                        value = renameInput,
                        onValueChange = { renameInput = it.take(25) },
                        placeholder = "Tag name",
                        minHeight = 48.dp,
                        cornerRadius = 12.dp,
                        backgroundColor = colors.dullInputBg,
                        borderColor = colors.dullInputBorder,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.dullCancelBg)
                                .border(1.dp, colors.dullCancelBorder, RoundedCornerShape(12.dp))
                                .clickable { renameTarget = null },
                            contentAlignment = Alignment.Center
                        ) { Text("Cancel", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.primary)
                                .clickable { handleRenameTag() },
                            contentAlignment = Alignment.Center
                        ) { Text("Save", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}
