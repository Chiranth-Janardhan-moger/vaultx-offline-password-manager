package com.chiranth7.vaultx.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.DeletedVaultItem
import com.chiranth7.vaultx.core.VaultData
import com.chiranth7.vaultx.ui.VaultAppController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val WORKSPACE_ACCENT_PALETTE = listOf(
    Color(0xFF10B981),
    Color(0xFFF59E0B),
    Color(0xFFEC4899),
    Color(0xFF0EA5E9),
    Color(0xFF8B5CF6)
)

private fun workspaceAccentColor(name: String, primary: Color): Color = when (name) {
    "Personal" -> primary
    "Work" -> Color(0xFF6366F1)
    else -> WORKSPACE_ACCENT_PALETTE[Math.floorMod(name.lowercase().hashCode(), WORKSPACE_ACCENT_PALETTE.size)]
}

private val minimalHomeOutlinePath by lazy {
    PathParser().parsePathString(
        "M 4 10.5 L 10.8 4.6 C 11.5 4.0 12.5 4.0 13.2 4.6 L 20 10.5 V 18.2 C 20 19.47 18.97 20.5 17.7 20.5 H 6.3 C 5.03 20.5 4 19.47 4 18.2 Z"
    ).toPath()
}

private val minimalHomeDoorPath by lazy {
    PathParser().parsePathString(
        "M 9.75 20.5 V 15 C 9.75 13.9 10.65 13 11.75 13 H 12.25 C 13.35 13 14.25 13.9 14.25 15 V 20.5"
    ).toPath()
}

@Composable
private fun MinimalHomeIcon(
    color: Color,
    size: Dp,
    strokeWidth: Float = 1.9f
) {
    Canvas(modifier = Modifier.size(size)) {
        scale(scaleX = this.size.width / 24f, scaleY = this.size.height / 24f, pivot = Offset.Zero) {
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(path = minimalHomeOutlinePath, color = color, style = stroke)
            drawPath(path = minimalHomeDoorPath, color = color, style = stroke)
        }
    }
}

@Composable
fun WorkspaceAvatarBadge(
    name: String,
    isActive: Boolean,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val theme = LocalVaultTheme.current
    val accent = workspaceAccentColor(name, theme.colors.primary)
    val bgColor = if (isActive) {
        accent
    } else {
        accent.copy(alpha = if (theme.resolvedDark) 0.22f else 0.14f)
    }
    val fgColor = if (isActive) Color.White else accent

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        when (name) {
            "Personal" -> MinimalHomeIcon(
                color = fgColor,
                size = size * 0.56f,
                strokeWidth = if (size <= 28.dp) 2.1f else 1.85f
            )
            "Work" -> IonIcon(if (isActive) "briefcase" else "briefcase-outline", size * 0.52f, fgColor)
            else -> {
                val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"
                Text(
                    text = initial,
                    color = fgColor,
                    fontSize = (size.value * 0.44f).sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WorkspaceHeaderPill(
    workspace: String,
    isOpen: Boolean,
    onClick: () -> Unit,
    onQuickSwitch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    var isExpanded by remember { mutableStateOf(true) }
    LaunchedEffect(workspace) {
        isExpanded = true
    }
    LaunchedEffect(workspace, isExpanded, isOpen) {
        if (isExpanded && !isOpen) {
            delay(2500)
            isExpanded = false
        }
    }

    val showLabel = isExpanded || isOpen
    val spatialSpring = remember {
        spring<IntSize>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
    }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "wsPillScale"
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (isOpen) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "wsPillChevron"
    )
    val pillBg by animateColorAsState(
        targetValue = if (isOpen) {
            colors.primary.copy(alpha = if (theme.resolvedDark) 0.22f else 0.12f)
        } else {
            colors.card
        },
        animationSpec = tween(180),
        label = "wsPillBg"
    )
    val borderCol = if (isOpen) colors.primary.copy(alpha = 0.35f) else colors.border

    Row(
        modifier = modifier
            .scale(scale)
            .widthIn(max = 162.dp)
            .height(34.dp)
            .shadow(
                elevation = if (theme.resolvedDark) 0.dp else 3.dp,
                shape = CircleShape,
                ambientColor = Color(0x140F172A),
                spotColor = Color(0x120F172A)
            )
            .clip(CircleShape)
            .background(pillBg)
            .then(
                if (theme.showBorders || !theme.resolvedDark || isOpen) {
                    Modifier.border(colors.borderWidth, borderCol, CircleShape)
                } else Modifier
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    if (!showLabel) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isExpanded = true
                    } else {
                        onClick()
                    }
                },
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onQuickSwitch()
                }
            )
            .animateContentSize(animationSpec = spatialSpring)
            .padding(start = 5.dp, end = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WorkspaceAvatarBadge(
            name = workspace,
            isActive = true,
            size = 24.dp
        )
        AnimatedVisibility(
            visible = showLabel,
            enter = fadeIn(tween(180)) + expandHorizontally(
                expandFrom = Alignment.Start,
                animationSpec = spatialSpring
            ),
            exit = fadeOut(tween(130)) + shrinkHorizontally(
                shrinkTowards = Alignment.Start,
                animationSpec = spatialSpring
            )
        ) {
            Text(
                text = workspace,
                color = if (isOpen) colors.primary else colors.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 7.dp)
                    .widthIn(max = 96.dp)
            )
        }
        Spacer(Modifier.width(if (showLabel) 6.dp else 4.dp))
        IonIcon(
            name = "chevron-down",
            size = 13.dp,
            color = if (isOpen) colors.primary else colors.mutedText,
            modifier = Modifier.rotate(chevronRotation)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WorkspaceRowCard(
    name: String,
    accountCount: Int,
    cardCount: Int,
    isActive: Boolean,
    onClick: () -> Unit,
    onManageClick: (() -> Unit)? = null
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "wsRowScale"
    )
    val rowBg by animateColorAsState(
        targetValue = when {
            isActive && theme.resolvedDark -> Color(0x2E4D96FF)
            isActive -> colors.primary.copy(alpha = 0.11f)
            else -> colors.inputBg
        },
        animationSpec = tween(180),
        label = "wsRowBg"
    )
    val rowShape = RoundedCornerShape(20.dp)
    val subtitle = buildString {
        append(
            when (name) {
                "Personal" -> "Default"
                "Work" -> "Workspace"
                else -> "Custom"
            }
        )
        append(" · ")
        append("$accountCount ${if (accountCount == 1) "account" else "accounts"}")
        if (cardCount > 0) {
            append(" · $cardCount ${if (cardCount == 1) "card" else "cards"}")
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(rowShape)
            .background(rowBg)
            .then(
                if (isActive) Modifier.border(1.2.dp, colors.primary.copy(alpha = 0.35f), rowShape)
                else if (theme.showBorders) Modifier.border(colors.borderWidth, colors.border, rowShape)
                else Modifier
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    if (!isActive) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
                onLongClick = if (onManageClick != null) {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onManageClick()
                    }
                } else null
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WorkspaceAvatarBadge(name = name, isActive = isActive, size = 46.dp)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                color = if (isActive) colors.primary else colors.text,
                fontSize = 16.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = colors.mutedText,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        AnimatedVisibility(
            visible = isActive,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.8f, animationSpec = tween(150)),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.8f, animationSpec = tween(120))
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(colors.primary),
                contentAlignment = Alignment.Center
            ) {
                IonIcon("checkmark", 14.dp, Color.White)
            }
        }
        if (onManageClick != null) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onManageClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                IonIcon("ellipsis-horizontal", 18.dp, colors.mutedText, contentDescription = "Manage workspace")
            }
        }
    }
}

@Composable
fun WorkspaceAddRowCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "wsAddScale"
    )
    val rowShape = RoundedCornerShape(20.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(rowShape)
            .background(colors.inputBg)
            .then(if (theme.showBorders) Modifier.border(colors.borderWidth, colors.border, rowShape) else Modifier)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(colors.primary.copy(alpha = if (theme.resolvedDark) 0.22f else 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            IonIcon("add", 22.dp, colors.primary)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "New Workspace",
                color = colors.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Keep work, personal, or side-project logins separate",
                color = colors.mutedText,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@Composable
fun WorkspaceManagementHost(
    controller: VaultAppController,
    onSelectWorkspace: (String) -> Unit,
    content: @Composable (
        effectiveSpaces: List<String>,
        itemCounts: (String) -> Pair<Int, Int>,
        onOpenCreate: () -> Unit,
        onOpenManage: (String) -> Unit
    ) -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    val scope = rememberCoroutineScope()
    val vault = controller.vault ?: return
    val effectiveSpaces = remember(vault) { vault.getEffectiveWorkspaces() }

    var showAddModal by remember { mutableStateOf(false) }
    var newSpaceName by remember { mutableStateOf("") }
    var manageTarget by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var showEditModal by remember { mutableStateOf(false) }
    var editSpaceName by remember { mutableStateOf("") }
    var savingSpace by remember { mutableStateOf(false) }

    fun moveDeletedWorkspace(items: List<DeletedVaultItem>, fromWs: String, toWs: String): List<DeletedVaultItem> =
        items.map { del ->
            if (!del.workspace.equals(fromWs, ignoreCase = true)) {
                del
            } else {
                when (del) {
                    is DeletedVaultItem.Entry -> del.copy(item = del.item.copy(workspace = toWs))
                    is DeletedVaultItem.Wallet -> del.copy(item = del.item.copy(workspace = toWs))
                }
            }
        }

    fun getItemCounts(spaceName: String): Pair<Int, Int> {
        val pCount = vault.passwords.count { it.effectiveWorkspace == spaceName }
        val cCount = vault.cards.count { it.effectiveWorkspace == spaceName }
        return pCount to cCount
    }

    fun handleCreateSpace() {
        if (savingSpace) return
        val rawTrimmed = newSpaceName.trim()
        if (rawTrimmed.isEmpty()) {
            controller.showAlert("Required", "Please enter a name for the workspace.")
            return
        }
        if (rawTrimmed.equals("all", ignoreCase = true)) {
            controller.showAlert("Reserved Name", "\"All\" is a reserved name. Please choose a different name.")
            return
        }
        val trimmed = VaultData.normalizeWorkspaceName(rawTrimmed)
        if (effectiveSpaces.any { it.equals(trimmed, ignoreCase = true) }) {
            controller.showAlert("Already Exists", "A workspace named \"$trimmed\" already exists.")
            return
        }
        savingSpace = true
        controller.mutateVaultAsync(
            errorFallback = "Failed to create workspace",
            onSuccess = {
                savingSpace = false
                controller.updateActiveWorkspace(trimmed)
                showAddModal = false
                newSpaceName = ""
                onSelectWorkspace(trimmed)
            },
            onFailure = { e ->
                savingSpace = false
                controller.showAlert("Error", e.message ?: "Failed to create workspace")
            }
        ) { latestVault ->
            if (trimmed == "Work") {
                latestVault.copy(hideWorkSpace = false)
            } else {
                val nextCustom = latestVault.customSpaces
                    .map { VaultData.normalizeWorkspaceName(it) }
                    .toMutableList()
                if (nextCustom.none { it.equals(trimmed, ignoreCase = true) }) {
                    nextCustom.add(trimmed)
                }
                latestVault.copy(customSpaces = nextCustom.distinctBy { it.lowercase() })
            }
        }
    }

    fun handleRenameSpace() {
        if (savingSpace) return
        val oldName = renameTarget ?: manageTarget ?: return
        val rawTrimmed = editSpaceName.trim()
        if (rawTrimmed.isEmpty()) {
            controller.showAlert("Required", "Please enter a name for the workspace.")
            return
        }
        if (rawTrimmed.equals("all", ignoreCase = true)) {
            controller.showAlert("Reserved Name", "\"All\" is a reserved name. Please choose a different name.")
            return
        }
        val trimmed = VaultData.normalizeWorkspaceName(rawTrimmed)
        if (effectiveSpaces.any { !it.equals(oldName, ignoreCase = true) && it.equals(trimmed, ignoreCase = true) }) {
            controller.showAlert("Already Exists", "A workspace named \"$trimmed\" already exists.")
            return
        }
        if (trimmed == oldName) {
            showEditModal = false
            return
        }
        savingSpace = true
        controller.mutateVaultAsync(
            errorFallback = "Failed to rename workspace",
            onSuccess = {
                savingSpace = false
                if (controller.activeWorkspace.equals(oldName, ignoreCase = true)) {
                    controller.updateActiveWorkspace(trimmed)
                }
                showEditModal = false
                manageTarget = null
            },
            onFailure = { e ->
                savingSpace = false
                controller.showAlert("Error", e.message ?: "Failed to rename workspace")
            }
        ) { latestVault ->
            val updatedCustomSpaces = latestVault.customSpaces
                .map { existing ->
                    if (existing.equals(oldName, ignoreCase = true)) trimmed
                    else VaultData.normalizeWorkspaceName(existing)
                }
                .toMutableList()
            if (oldName.equals("Work", ignoreCase = true) && !trimmed.equals("Work", ignoreCase = true) &&
                updatedCustomSpaces.none { it.equals(trimmed, ignoreCase = true) }
            ) {
                updatedCustomSpaces.add(trimmed)
            }
            val updatedPasswords = latestVault.passwords.map {
                if (it.effectiveWorkspace.equals(oldName, ignoreCase = true)) it.copy(workspace = trimmed) else it
            }
            val updatedCards = latestVault.cards.map {
                if (it.effectiveWorkspace.equals(oldName, ignoreCase = true)) it.copy(workspace = trimmed) else it
            }
            val updatedTags = latestVault.workspaceCustomTags.toMutableMap()
            val movedTags = updatedTags.entries
                .filter { it.key.equals(oldName, ignoreCase = true) }
                .flatMap { it.value }
            updatedTags.keys.filter { it.equals(oldName, ignoreCase = true) }.forEach { updatedTags.remove(it) }
            if (movedTags.isNotEmpty()) updatedTags[trimmed] = movedTags.distinctBy { it.lowercase() }

            val updatedDelCats = latestVault.workspaceDeletedCategories.toMutableMap()
            val movedDelCats = updatedDelCats.entries
                .filter { it.key.equals(oldName, ignoreCase = true) }
                .flatMap { it.value }
            updatedDelCats.keys.filter { it.equals(oldName, ignoreCase = true) }.forEach { updatedDelCats.remove(it) }
            if (movedDelCats.isNotEmpty()) updatedDelCats[trimmed] = movedDelCats.distinct()

            val updatedTagOrder = latestVault.workspaceTagOrder.toMutableMap()
            val movedTagOrder = updatedTagOrder.entries
                .filter { it.key.equals(oldName, ignoreCase = true) }
                .flatMap { it.value }
            updatedTagOrder.keys.filter { it.equals(oldName, ignoreCase = true) }.forEach { updatedTagOrder.remove(it) }
            if (movedTagOrder.isNotEmpty()) updatedTagOrder[trimmed] = movedTagOrder.distinctBy { it.lowercase() }

            latestVault.copy(
                customSpaces = updatedCustomSpaces.distinctBy { it.lowercase() },
                hideWorkSpace = if (oldName.equals("Work", ignoreCase = true)) true else if (trimmed == "Work") false else latestVault.hideWorkSpace,
                passwords = updatedPasswords,
                cards = updatedCards,
                recentlyDeleted = moveDeletedWorkspace(latestVault.recentlyDeleted, oldName, trimmed),
                workspaceCustomTags = updatedTags,
                workspaceDeletedCategories = updatedDelCats,
                workspaceTagOrder = updatedTagOrder
            )
        }
    }

    fun handleDeleteSpace(spaceName: String) {
        val (pCount, cCount) = getItemCounts(spaceName)
        val total = pCount + cCount
        val msg = if (total > 0) {
            val parts = buildList {
                if (pCount > 0) add("$pCount ${if (pCount == 1) "account" else "accounts"}")
                if (cCount > 0) add("$cCount ${if (cCount == 1) "card" else "cards"}")
            }.joinToString(" and ")
            "Deleting \"$spaceName\" will move its $parts to \"Personal\"."
        } else {
            "Are you sure you want to delete \"$spaceName\"?"
        }
        controller.showAlert(
            title = "Delete Workspace?",
            message = msg,
            cancelText = "Cancel",
            confirmText = "Delete",
            type = AlertType.DESTRUCTIVE,
            onConfirm = {
                controller.mutateVaultAsync(errorFallback = "Failed to delete workspace", onSuccess = {
                    if (controller.activeWorkspace.equals(spaceName, ignoreCase = true)) {
                        controller.updateActiveWorkspace("Personal")
                    }
                    manageTarget = null
                }) { latestVault ->
                    val nextSpaces = latestVault.customSpaces
                        .filterNot { it.equals(spaceName, ignoreCase = true) }
                        .map { VaultData.normalizeWorkspaceName(it) }
                        .distinctBy { it.lowercase() }
                    val nextPasswords = latestVault.passwords.map {
                        if (it.effectiveWorkspace.equals(spaceName, ignoreCase = true)) it.copy(workspace = "Personal") else it
                    }
                    val nextCards = latestVault.cards.map {
                        if (it.effectiveWorkspace.equals(spaceName, ignoreCase = true)) it.copy(workspace = "Personal") else it
                    }
                    val nextTags = latestVault.workspaceCustomTags.toMutableMap()
                    val oldTags = nextTags.entries
                        .filter { it.key.equals(spaceName, ignoreCase = true) }
                        .flatMap { it.value }
                    nextTags.keys.filter { it.equals(spaceName, ignoreCase = true) }.forEach { nextTags.remove(it) }
                    if (oldTags.isNotEmpty()) {
                        val personalTags = (nextTags["Personal"] ?: latestVault.customTags).toMutableList()
                        oldTags.forEach { tag -> if (personalTags.none { it.equals(tag, ignoreCase = true) }) personalTags.add(tag) }
                        nextTags["Personal"] = personalTags
                    }
                    val nextDelCats = latestVault.workspaceDeletedCategories.toMutableMap().apply {
                        keys.filter { it.equals(spaceName, ignoreCase = true) }.forEach { remove(it) }
                    }
                    val nextTagOrder = latestVault.workspaceTagOrder.toMutableMap().apply {
                        keys.filter { it.equals(spaceName, ignoreCase = true) }.forEach { remove(it) }
                    }
                    latestVault.copy(
                        customSpaces = nextSpaces,
                        hideWorkSpace = if (spaceName.equals("Work", ignoreCase = true)) true else latestVault.hideWorkSpace,
                        passwords = nextPasswords,
                        cards = nextCards,
                        recentlyDeleted = moveDeletedWorkspace(latestVault.recentlyDeleted, spaceName, "Personal"),
                        workspaceCustomTags = nextTags,
                        workspaceDeletedCategories = nextDelCats,
                        workspaceTagOrder = nextTagOrder
                    )
                }
            }
        )
    }

    content(
        effectiveSpaces,
        ::getItemCounts,
        {
            newSpaceName = ""
            showAddModal = true
        },
        { spaceName ->
            if (spaceName == "Personal") {
                controller.showAlert(
                    "Default Workspace",
                    "\"Personal\" is the primary default workspace and cannot be renamed or deleted."
                )
            } else {
                manageTarget = spaceName
            }
        }
    )

    val actionSpace = manageTarget
    if (actionSpace != null && !showEditModal) {
        val (pCount, cCount) = getItemCounts(actionSpace)
        VaultDialog(onDismissRequest = { manageTarget = null }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { manageTarget = null },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(colors.card)
                        .border(1.dp, colors.border, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 12.dp, bottom = 28.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 16.dp)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.border)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WorkspaceAvatarBadge(name = actionSpace, isActive = true, size = 40.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(actionSpace, color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            val countText = "$pCount accounts" + if (cCount > 0) " · $cCount cards" else ""
                            Text(countText, color = colors.mutedText, fontSize = 12.5.sp)
                        }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(colors.actionTileBg)
                                .border(1.dp, colors.border, CircleShape)
                                .clickable { manageTarget = null },
                            contentAlignment = Alignment.Center
                        ) {
                            IonIcon("close", 18.dp, colors.mutedText, contentDescription = "Close workspace actions")
                        }
                    }
                    VaultDivider()
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ActionTileCard(
                            icon = "pencil",
                            label = "Rename",
                            iconTint = colors.primary,
                            iconBg = colors.primary.copy(alpha = 0.094f),
                            onClick = {
                                renameTarget = actionSpace
                                editSpaceName = actionSpace
                                manageTarget = null
                                showEditModal = true
                            }
                        )
                        ActionTileCard(
                            icon = "trash-outline",
                            label = "Delete",
                            iconTint = Color(0xFFEF4444),
                            iconBg = Color(0x33EF4444),
                            isDestructive = true,
                            onClick = { handleDeleteSpace(actionSpace) }
                        )
                    }
                }
            }
        }
    }

    if (showAddModal || showEditModal) {
        val isEdit = showEditModal
        val title = if (isEdit) "Rename Workspace" else "New Workspace"
        val currentVal = if (isEdit) editSpaceName else newSpaceName
        VaultDialog(
            onDismissRequest = {
                if (!savingSpace) {
                    showAddModal = false
                    showEditModal = false
                    manageTarget = null
                    renameTarget = null
                }
            }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .imePadding()
                    .clickable(
                        enabled = !savingSpace,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        showAddModal = false
                        showEditModal = false
                        manageTarget = null
                        renameTarget = null
                    }
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 380.dp)
                        .shadow(16.dp, RoundedCornerShape(26.dp))
                        .clip(RoundedCornerShape(26.dp))
                        .background(colors.dullCardBg)
                        .border(1.dp, colors.dullCardBorder, RoundedCornerShape(26.dp))
                        .verticalScroll(rememberScrollState())
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(title, color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(colors.dullCancelBg)
                                .border(1.dp, colors.dullCancelBorder, CircleShape)
                                .clickable(enabled = !savingSpace) {
                                    showAddModal = false
                                    showEditModal = false
                                    manageTarget = null
                                    renameTarget = null
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            IonIcon("close", 18.dp, colors.mutedText, contentDescription = "Close workspace actions")
                        }
                    }

                    if (!isEdit) {
                        Text(
                            text = "Create a space such as Freelance, Family, or Side Project.",
                            color = colors.mutedText,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(bottom = 14.dp)
                        )
                    }

                    VaultTextField(
                        value = currentVal,
                        onValueChange = { next ->
                            val capped = next.take(25)
                            if (isEdit) editSpaceName = capped else newSpaceName = capped
                        },
                        placeholder = "Workspace name",
                        minHeight = 48.dp,
                        cornerRadius = 14.dp,
                        backgroundColor = colors.dullInputBg,
                        borderColor = colors.dullInputBorder,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(CircleShape)
                                .background(colors.dullCancelBg)
                                .border(1.dp, colors.dullCancelBorder, CircleShape)
                                .clickable(enabled = !savingSpace) {
                                    showAddModal = false
                                    showEditModal = false
                                    manageTarget = null
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Cancel", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(CircleShape)
                                .background(colors.primary)
                                .clickable(enabled = !savingSpace) {
                                    if (isEdit) handleRenameSpace() else handleCreateSpace()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (isEdit) "Save" else "Create",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WorkspaceSwitcherSheet(
    controller: VaultAppController,
    onDismiss: () -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    WorkspaceManagementHost(
        controller = controller,
        onSelectWorkspace = { onDismiss() }
    ) { effectiveSpaces, getItemCounts, onOpenCreate, onOpenManage ->
        VaultDialog(onDismissRequest = onDismiss) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    ),
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(colors.card)
                        .border(1.dp, colors.border, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp)
                        .padding(top = 12.dp, bottom = 22.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 14.dp)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.border)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Workspaces",
                                color = colors.text,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp
                            )
                            Text(
                                text = "Tap to switch · Hold top pill to quick-flip",
                                color = colors.mutedText,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(colors.inputBg)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            IonIcon("close", 17.dp, colors.mutedText, contentDescription = "Close workspace switcher")
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        effectiveSpaces.forEach { spaceName ->
                            val (pCount, cCount) = getItemCounts(spaceName)
                            WorkspaceRowCard(
                                name = spaceName,
                                accountCount = pCount,
                                cardCount = cCount,
                                isActive = controller.activeWorkspace == spaceName,
                                onClick = {
                                    controller.updateActiveWorkspace(spaceName)
                                    onDismiss()
                                },
                                onManageClick = if (spaceName == "Personal") null else {
                                    { onOpenManage(spaceName) }
                                }
                            )
                        }

                        WorkspaceAddRowCard(onClick = onOpenCreate)
                    }
                }
            }
        }
    }
}
