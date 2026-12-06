package com.chiranth7.vaultx.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.chiranth7.vaultx.core.CardItem
import com.chiranth7.vaultx.core.trashCards
import com.chiranth7.vaultx.core.shareableFields
import com.chiranth7.vaultx.core.shareText
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.ActionTileCard
import com.chiranth7.vaultx.ui.components.AlertType
import com.chiranth7.vaultx.ui.components.BottomTab
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.VaultDialog
import com.chiranth7.vaultx.ui.components.VaultDivider
import com.chiranth7.vaultx.ui.components.WorkspaceHeaderPill
import com.chiranth7.vaultx.ui.components.WorkspaceSwitcherSheet
import com.chiranth7.vaultx.ui.components.clickableNoRipple
import com.chiranth7.vaultx.ui.components.parseHexColor

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CardsScreen(controller: VaultAppController) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val vault = controller.vault
    val currentWorkspace = controller.activeWorkspace

    val cards = remember(vault?.cards, currentWorkspace) {
        vault?.cards?.filter { it.effectiveWorkspace == currentWorkspace }.orEmpty()
    }

    var selectedCardId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(controller.pendingOpenCardId) {
        val pendingId = controller.consumePendingOpenCardId()
        if (pendingId != null) {
            selectedCardId = pendingId
        }
    }
    var actionCardId by remember { mutableStateOf<String?>(null) }
    var showWorkspaceSheet by remember { mutableStateOf(false) }
    var bulkMoveCardsActive by remember { mutableStateOf(false) }
    var sharingCard by remember { mutableStateOf<CardItem?>(null) }
    val revealedFields = remember { mutableStateMapOf<String, Boolean>() }
    val shareFields = remember { mutableStateMapOf<String, Boolean>() }
    val scrollState = rememberScrollState()

    val selectedCard = remember(cards, selectedCardId) {
        selectedCardId?.let { id -> cards.find { it.id == id } }
    }
    val actionCard = remember(cards, actionCardId) {
        actionCardId?.let { id -> cards.find { it.id == id } }
    }

    LaunchedEffect(controller.scrollToTopTick) {
        if (controller.scrollToTopTab == BottomTab.WALLET) {
            scrollState.animateScrollTo(0)
        }
    }

    LaunchedEffect(selectedCardId) {
        if (selectedCardId == null) {
            revealedFields.clear()
        }
    }

    LaunchedEffect(currentWorkspace) {
        revealedFields.clear()
        if (selectedCardId != null && cards.none { it.id == selectedCardId }) {
            selectedCardId = null
        }
        if (actionCardId != null && cards.none { it.id == actionCardId }) {
            actionCardId = null
        }
    }

    LaunchedEffect(controller.multiSelectSelectAllTick) {
        if (controller.multiSelectSelectAllTick > 0 && controller.multiSelectActive && controller.currentRoute == VaultRoute.Cards) {
            controller.toggleSelectAllCards(cards.map { it.id })
        }
    }

    LaunchedEffect(controller.multiSelectMoveTick) {
        if (controller.multiSelectMoveTick > 0 &&
            controller.currentRoute == VaultRoute.Cards &&
            controller.selectedCardIds.isNotEmpty()
        ) {
            val otherSpaces = vault?.getEffectiveWorkspaces().orEmpty().filter { it != currentWorkspace }
            if (otherSpaces.isEmpty()) {
                controller.showToast("Create another workspace to move cards")
            } else {
                bulkMoveCardsActive = true
            }
        }
    }

    LaunchedEffect(controller.multiSelectDeleteTick) {
        if (controller.multiSelectDeleteTick > 0 &&
            controller.currentRoute == VaultRoute.Cards &&
            controller.selectedCardIds.isNotEmpty()
        ) {
            val toRemove = controller.selectedCardIds.toSet()
            val count = toRemove.size
            controller.showAlert(
                title = "Delete $count Selected Cards?",
                message = "Move the $count selected cards to Recently Deleted from \"$currentWorkspace\".",
                cancelText = "Cancel",
                confirmText = "Delete All",
                type = AlertType.DESTRUCTIVE,
                onConfirm = {
                    controller.mutateVaultAsync(
                        errorFallback = "Failed to delete selected cards",
                        onSuccess = {
                            controller.exitMultiSelect()
                            selectedCardId = null
                            actionCardId = null
                            controller.showToast("$count ${if (count == 1) "card" else "cards"} moved to Recently Deleted")
                        }
                    ) { curVault ->
                        curVault.trashCards(toRemove)
                    }
                }
            )
        }
    }

    fun formatCardNumber(num: String, type: String, rev: Boolean): String {
        if (num.isEmpty()) return ""
        val clean = num.replace(Regex("\\s"), "")
        if (!rev) {
            val tail = clean.takeLast(4)
            return if ("card" in type) "•••• •••• •••• $tail" else "•••• •••• $tail"
        }
        return clean.chunked(4).joinToString(" ")
    }

    fun cardIconName(type: String): String = when {
        "card" in type -> "card-outline"
        type == "custom" -> "wallet-outline"
        else -> "person-outline"
    }

    fun handleDeleteCard(cardId: String) {
        controller.showAlert(
            title = "Delete Card",
            message = "Move this Wallet item to Recently Deleted?",
            cancelText = "Cancel",
            confirmText = "Delete",
            type = AlertType.DESTRUCTIVE,
            onConfirm = {
                controller.mutateVaultAsync(
                    errorFallback = "Failed to delete card",
                    onSuccess = {
                        selectedCardId = null
                        actionCardId = null
                        controller.showToast("Card moved to Recently Deleted")
                    }
                ) { curVault ->
                    curVault.trashCards(setOf(cardId))
                }
            }
        )
    }

    fun handleMoveCard(filteredIndex: Int, delta: Int) {
        val newFilteredIndex = filteredIndex + delta
        if (newFilteredIndex !in cards.indices) return
        val targetId = cards[filteredIndex].id
        val neighborId = cards[newFilteredIndex].id
        controller.mutateVaultAsync(errorFallback = "Failed to reorder card") { curVault ->
            val idxTarget = curVault.cards.indexOfFirst { it.id == targetId }
            val idxNeighbor = curVault.cards.indexOfFirst { it.id == neighborId }
            if (idxTarget == -1 || idxNeighbor == -1) return@mutateVaultAsync curVault
            val nextList = curVault.cards.toMutableList()
            val t = nextList[idxTarget]
            nextList[idxTarget] = nextList[idxNeighbor]
            nextList[idxNeighbor] = t
            curVault.copy(cards = nextList)
        }
    }

    fun initiateShare(card: CardItem) {
        selectedCardId = null
        sharingCard = card
        shareFields.clear()
        card.shareableFields().forEach { field ->
            shareFields[field.key] = !field.sensitive
        }
    }

    fun executeShare() {
        val card = sharingCard ?: return
        val selectedKeys = shareFields.filterValues { it }.keys
        controller.requestShareText(card.shareText(selectedKeys))
        sharingCard = null
    }

    @Composable
    fun CardArtworkSurface(
        card: CardItem,
        isDetail: Boolean,
        isSelected: Boolean = false
    ) {
        val isNumRevealed = revealedFields["${card.id}_number"] == true
        val numDisplay = formatCardNumber(card.number, card.type, isNumRevealed)
        val expiryIdx = card.fields.indexOfFirst {
            !it.isSensitive && (
                it.label.equals("Valid Thru", ignoreCase = true) ||
                    it.label.equals("Expiry", ignoreCase = true) ||
                    it.label.equals("Expiration", ignoreCase = true)
                )
        }
        val expiryField = card.fields.getOrNull(expiryIdx)
        val cvvIdx = card.fields.indexOfFirst { it.label.equals("cvv", ignoreCase = true) }
        val cvvField = card.fields.getOrNull(cvvIdx)
        val cleanDigits = card.number.replace(Regex("\\s"), "")
        val brand = when {
            cleanDigits.startsWith("4") -> "Visa"
            cleanDigits.startsWith("5") -> "Mastercard"
            cleanDigits.startsWith("6") -> "RuPay"
            cleanDigits.startsWith("3") -> "Amex"
            else -> null
        }

        val cardShape = RoundedCornerShape(24.dp)
        val cardElevation = if (theme.resolvedDark) 4.dp else 8.dp
        val shadowTint = if (theme.resolvedDark) Color(0x66000000) else Color(0x240F172A)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(206.dp)
                .shadow(
                    elevation = cardElevation,
                    shape = cardShape,
                    ambientColor = shadowTint,
                    spotColor = shadowTint
                )
                .clip(cardShape)
                .background(
                    Brush.linearGradient(
                        listOf(parseHexColor(card.gradient.first), parseHexColor(card.gradient.second))
                    )
                )
                .border(
                    width = if (isSelected) 2.5.dp else 1.dp,
                    color = if (isSelected) colors.primary else Color.White.copy(alpha = 0.18f),
                    shape = cardShape
                )
        ) {
            // Subtle Koda-style ambient radial light accent
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.10f),
                    radius = size.maxDimension * 0.55f,
                    center = Offset(size.width * 0.92f, size.height * 0.12f)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.05f),
                    radius = size.maxDimension * 0.42f,
                    center = Offset(size.width * 0.12f, size.height * 0.96f)
                )
            }

            if (card.type == "aadhaar") {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth().background(Color(0x24FF9933)))
                    Box(Modifier.weight(1f).fillMaxWidth().background(Color(0x24FFFFFF)))
                    Box(Modifier.weight(1f).fillMaxWidth().background(Color(0x24128807)))
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            IonIcon(cardIconName(card.type), 19.dp, Color.White)
                        }
                        Text(
                            text = card.title,
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.1).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (!isDetail && controller.multiSelectActive) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) colors.primary else Color.Black.copy(alpha = 0.28f))
                                .border(
                                    1.5.dp,
                                    if (isSelected) Color.White else Color.White.copy(alpha = 0.65f),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                IonIcon("checkmark", 15.dp, Color.White)
                            }
                        }
                    } else if ("card" in card.type || brand != null) {
                        IonIcon("wifi-outline", 20.dp, Color.White.copy(alpha = 0.78f), Modifier.rotate(90f))
                    }
                }

                // Middle Number Block
                if (card.number.isNotBlank()) {
                    Column {
                        Text(
                            text = if ("card" in card.type) "CARD NUMBER" else "NUMBER / ID",
                            color = Color.White.copy(alpha = 0.62f),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 3.dp)
                        ) {
                            Text(
                                text = numDisplay,
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.4.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isDetail) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.16f))
                                        .clickable { revealedFields["${card.id}_number"] = !isNumRevealed },
                                    contentAlignment = Alignment.Center
                                ) {
                                    IonIcon(if (isNumRevealed) "eye-off" else "eye", 15.dp, Color.White)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.16f))
                                        .clickable { controller.copySensitive(card.number, "Card Number") },
                                    contentAlignment = Alignment.Center
                                ) {
                                    IonIcon("copy-outline", 15.dp, Color.White)
                                }
                            }
                        }
                    }
                }

                // Footer Metadata Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        if (card.holderName.isNotBlank()) {
                            Text(
                                text = "CARDHOLDER",
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            )
                            Text(
                                text = card.holderName,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 1.dp)
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (expiryField != null) {
                            val expKey = "${card.id}_detail_$expiryIdx"
                            val revExp = revealedFields[expKey] == true || !expiryField.isSensitive
                            Column(
                                horizontalAlignment = Alignment.End,
                                modifier = if (expiryField.isSensitive) {
                                    Modifier.clickableNoRipple {
                                        revealedFields[expKey] = !(revealedFields[expKey] == true)
                                    }
                                } else {
                                    Modifier
                                }
                            ) {
                                Text("VALID THRU", color = Color.White.copy(alpha = 0.6f), fontSize = 8.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = if (!revExp) "••/••" else expiryField.value,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (isDetail && cvvField != null) {
                            val cvvKey = "${card.id}_detail_$cvvIdx"
                            val revCvv = revealedFields[cvvKey] == true
                            Column(
                                horizontalAlignment = Alignment.End,
                                modifier = Modifier.clickableNoRipple { revealedFields[cvvKey] = !revCvv }
                            ) {
                                Text("CVV", color = Color.White.copy(alpha = 0.6f), fontSize = 8.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = if (cvvField.isSensitive && !revCvv) "•••" else cvvField.value,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (brand != null) {
                            CardBrandBadge(brand)
                        }
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
    ) {
        // Koda-aligned Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 14.dp, bottom = 10.dp)
                .heightIn(min = 44.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Wallet",
                    color = colors.text,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp
                )
                WorkspaceHeaderPill(
                    workspace = currentWorkspace,
                    isOpen = showWorkspaceSheet,
                    onClick = { showWorkspaceSheet = true },
                    onQuickSwitch = {
                        val next = controller.quickSwitchWorkspace()
                        if (next != null) {
                            controller.showToast("Switched to $next")
                        } else {
                            showWorkspaceSheet = true
                        }
                    }
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (cards.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.card)
                            .then(if (theme.showBorders || !theme.resolvedDark) Modifier.border(colors.borderWidth, colors.border, CircleShape) else Modifier)
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "${cards.size} ${if (cards.size == 1) "card" else "cards"}",
                            color = colors.mutedText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (cards.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 32.dp)
                    .padding(top = 46.dp, bottom = 148.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .clip(CircleShape)
                        .background(colors.primary.copy(alpha = 0.085f)),
                    contentAlignment = Alignment.Center
                ) {
                    IonIcon("wallet-outline", 44.dp, colors.primary)
                }
                Spacer(Modifier.height(20.dp))
                Text("Your Wallet is Empty", color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Store payment cards, IDs, and passes cleanly offline with AES encryption.",
                    color = colors.mutedText,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 12.dp, bottom = 164.dp),
                verticalArrangement = Arrangement.spacedBy((-52).dp)
            ) {
                cards.forEachIndexed { idx, card ->
                    key(card.id) {
                        val cardInteraction = remember { MutableInteractionSource() }
                        val isPressed by cardInteraction.collectIsPressedAsState()
                        val isCardSelected = controller.multiSelectActive && controller.selectedCardIds.contains(card.id)
                        val cardScale by animateFloatAsState(
                            targetValue = when {
                                isPressed -> 0.98f
                                isCardSelected -> 0.985f
                                else -> 1f
                            },
                            animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium),
                            label = "walletCardScale"
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(idx.toFloat())
                                .scale(cardScale)
                                .combinedClickable(
                                    interactionSource = cardInteraction,
                                    indication = null,
                                    onClick = {
                                        if (controller.multiSelectActive) {
                                            controller.toggleCardMultiSelectItem(card.id)
                                        } else {
                                            selectedCardId = card.id
                                        }
                                    },
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (controller.multiSelectActive) {
                                            controller.toggleCardMultiSelectItem(card.id)
                                        } else {
                                            actionCardId = card.id
                                        }
                                    }
                                )
                        ) {
                            CardArtworkSurface(card = card, isDetail = false, isSelected = isCardSelected)
                        }
                    }
                }
            }
        }
    }

    // Single-Tap Clean Card Detail Sheet (View & Copy Fields)
    val detailCard = selectedCard
    if (detailCard != null) {
        VaultDialog(onDismissRequest = { selectedCardId = null }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { selectedCardId = null },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 720.dp)
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(colors.card)
                        .then(if (theme.showBorders) Modifier.border(colors.borderWidth, colors.border, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) else Modifier)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 12.dp, bottom = 24.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 12.dp)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.border)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = detailCard.title,
                                color = colors.text,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = detailCard.effectiveWorkspace,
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
                                .clickable { selectedCardId = null },
                            contentAlignment = Alignment.Center
                        ) { IonIcon("close", 17.dp, colors.mutedText) }
                    }

                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        CardArtworkSurface(card = detailCard, isDetail = true)

                        // Soft Grouped Card Details Container
                        val hasInfoRows = detailCard.holderName.isNotBlank() || detailCard.number.isNotBlank() || detailCard.fields.isNotEmpty()
                        if (hasInfoRows) {
                            Spacer(Modifier.height(14.dp))
                            val detailsShape = RoundedCornerShape(20.dp)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(detailsShape)
                                    .background(colors.inputBg)
                                    .then(if (theme.showBorders) Modifier.border(colors.borderWidth, colors.border, detailsShape) else Modifier)
                            ) {
                                var needsDivider = false
                                if (detailCard.number.isNotBlank()) {
                                    val numKey = "${detailCard.id}_number"
                                    val isNumRev = revealedFields[numKey] == true
                                    DetailFieldRow(
                                        label = "CARD / ID NUMBER",
                                        value = formatCardNumber(detailCard.number, detailCard.type, isNumRev),
                                        isRevealed = isNumRev,
                                        isSensitive = true,
                                        onToggleReveal = { revealedFields[numKey] = !isNumRev },
                                        onCopy = { controller.copySensitive(detailCard.number, "Card Number") }
                                    )
                                    needsDivider = true
                                }
                                if (detailCard.holderName.isNotBlank()) {
                                    if (needsDivider) VaultDivider()
                                    DetailFieldRow(
                                        label = "CARDHOLDER NAME",
                                        value = detailCard.holderName,
                                        isRevealed = true,
                                        isSensitive = false,
                                        onToggleReveal = {},
                                        onCopy = { controller.copySensitive(detailCard.holderName, "Cardholder") }
                                    )
                                    needsDivider = true
                                }
                                detailCard.fields.forEachIndexed { idx, field ->
                                    if (needsDivider) VaultDivider()
                                    val key = "${detailCard.id}_detail_$idx"
                                    val isRev = !field.isSensitive || (revealedFields[key] == true)
                                    DetailFieldRow(
                                        label = field.label.uppercase(),
                                        value = if (isRev) field.value else "••••••••",
                                        isRevealed = isRev,
                                        isSensitive = field.isSensitive,
                                        onToggleReveal = { revealedFields[key] = !(revealedFields[key] == true) },
                                        onCopy = { controller.copySensitive(field.value, field.label) }
                                    )
                                    needsDivider = true
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Long-Press Card Actions Sheet (Edit · Copy · Share · Delete + Reorder)
    val sheetCard = actionCard
    if (sheetCard != null) {
        val fIdx = cards.indexOfFirst { it.id == sheetCard.id }.coerceAtLeast(0)
        VaultDialog(onDismissRequest = { actionCardId = null }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { actionCardId = null },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(colors.card)
                        .border(colors.borderWidth, colors.border, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 12.dp, bottom = 26.dp)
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
                            .padding(bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(parseHexColor(sheetCard.gradient.first), parseHexColor(sheetCard.gradient.second))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            IonIcon(cardIconName(sheetCard.type), 20.dp, Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sheetCard.title,
                                color = colors.text,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = if (sheetCard.number.isNotBlank()) {
                                formatCardNumber(sheetCard.number, sheetCard.type, false)
                            } else {
                                sheetCard.effectiveWorkspace
                            }
                            Text(
                                text = sub,
                                color = colors.mutedText,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(colors.inputBg)
                                .clickable { actionCardId = null },
                            contentAlignment = Alignment.Center
                        ) { IonIcon("close", 17.dp, colors.mutedText) }
                    }

                    VaultDivider()
                    Spacer(Modifier.height(14.dp))

                    // Primary Actions in 2 rows x 2 columns: Edit, Copy, Share, Delete
                    data class CardSheetAction(
                        val icon: String,
                        val label: String,
                        val iconTint: Color,
                        val iconBg: Color,
                        val isDestructive: Boolean = false,
                        val onClick: () -> Unit
                    )
                    val primaryActions = buildList {
                        add(
                            CardSheetAction(
                                icon = "pencil",
                                label = "Edit",
                                iconTint = colors.primary,
                                iconBg = colors.primary.copy(alpha = 0.11f),
                                onClick = {
                                    val ws = sheetCard.effectiveWorkspace
                                    val editId = sheetCard.id
                                    actionCardId = null
                                    controller.navigate(VaultRoute.AddCard(ws, editCardId = editId))
                                }
                            )
                        )
                        if (sheetCard.number.isNotBlank()) {
                            add(
                                CardSheetAction(
                                    icon = "copy-outline",
                                    label = "Copy",
                                    iconTint = Color(0xFF0EA5E9),
                                    iconBg = Color(0x1C0EA5E9),
                                    onClick = {
                                        controller.copySensitive(sheetCard.number, "Card Number")
                                        actionCardId = null
                                    }
                                )
                            )
                        }
                        add(
                            CardSheetAction(
                                icon = "share-social-outline",
                                label = "Share",
                                iconTint = Color(0xFF10B981),
                                iconBg = Color(0x1C10B981),
                                onClick = {
                                    actionCardId = null
                                    initiateShare(sheetCard)
                                }
                            )
                        )
                        add(
                            CardSheetAction(
                                icon = "checkmark-done-outline",
                                label = "Select",
                                iconTint = Color(0xFF8B5CF6),
                                iconBg = Color(0x188B5CF6),
                                onClick = {
                                    val idToSelect = sheetCard.id
                                    actionCardId = null
                                    selectedCardId = null
                                    controller.startCardMultiSelect(idToSelect)
                                }
                            )
                        )
                        add(
                            CardSheetAction(
                                icon = "trash-outline",
                                label = "Delete",
                                iconTint = Color(0xFFEF4444),
                                iconBg = Color(0x26EF4444),
                                isDestructive = true,
                                onClick = { handleDeleteCard(sheetCard.id) }
                            )
                        )
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        primaryActions.chunked(2).forEach { rowActions ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowActions.forEach { act ->
                                    ActionTileCard(
                                        icon = act.icon,
                                        label = act.label,
                                        iconTint = act.iconTint,
                                        iconBg = act.iconBg,
                                        isDestructive = act.isDestructive,
                                        onClick = act.onClick
                                    )
                                }
                                if (rowActions.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    if (cards.size > 1) {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.inputBg)
                                    .alpha(if (fIdx > 0) 1f else 0.4f)
                                    .clickable(enabled = fIdx > 0) { handleMoveCard(fIdx, -1) }
                                    .padding(vertical = 11.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IonIcon("arrow-up-outline", 16.dp, colors.text)
                                Spacer(Modifier.width(6.dp))
                                Text("Move Up", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.inputBg)
                                    .alpha(if (fIdx < cards.lastIndex) 1f else 0.4f)
                                    .clickable(enabled = fIdx < cards.lastIndex) { handleMoveCard(fIdx, 1) }
                                    .padding(vertical = 11.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IonIcon("arrow-down-outline", 16.dp, colors.text)
                                Spacer(Modifier.width(6.dp))
                                Text("Move Down", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (bulkMoveCardsActive) {
        val otherSpaces = vault?.getEffectiveWorkspaces().orEmpty().filter { it != currentWorkspace }
        val selectedCount = controller.selectedCardIds.size
        VaultDialog(onDismissRequest = { bulkMoveCardsActive = false }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { bulkMoveCardsActive = false },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(colors.card)
                        .border(colors.borderWidth, colors.border, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 12.dp, bottom = 24.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 12.dp)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.border)
                    )
                    Text(
                        text = "Move $selectedCount ${if (selectedCount == 1) "Card" else "Cards"}",
                        color = colors.text,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Choose a destination workspace",
                        color = colors.mutedText,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 2.dp, bottom = 14.dp)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        otherSpaces.forEach { targetWs ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.inputBg)
                                    .clickable {
                                        val selectedSet = controller.selectedCardIds.toSet()
                                        bulkMoveCardsActive = false
                                        controller.mutateVaultAsync(
                                            errorFallback = "Failed to move cards",
                                            onSuccess = {
                                                controller.exitMultiSelect()
                                                controller.showToast("$selectedCount moved to $targetWs")
                                            }
                                        ) { curVault ->
                                            curVault.copy(
                                                cards = curVault.cards.map { c ->
                                                    if (c.id in selectedSet) c.copy(workspace = targetWs) else c
                                                }
                                            )
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = targetWs,
                                    color = colors.text,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                IonIcon("chevron-forward", 18.dp, colors.mutedText)
                            }
                        }
                    }
                }
            }
        }
    }

    // Koda-Styled Share Card Details Modal
    val toShare = sharingCard
    if (toShare != null) {
        VaultDialog(onDismissRequest = { sharingCard = null }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { sharingCard = null },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 620.dp)
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(colors.card)
                        .border(colors.borderWidth, colors.border, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 12.dp, bottom = 24.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 12.dp)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.border)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Share Card Details", color = colors.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(colors.inputBg)
                                .clickable { sharingCard = null },
                            contentAlignment = Alignment.Center
                        ) { IonIcon("close", 17.dp, colors.mutedText) }
                    }
                    Text(
                        "Sensitive fields stay hidden unless you choose to include them.",
                        color = colors.mutedText,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 4.dp, bottom = 14.dp)
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        toShare.shareableFields().forEach { field ->
                            ShareCheckRow(field.label, field.preview, shareFields[field.key] == true) {
                                shareFields[field.key] = shareFields[field.key] != true
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp)
                            .clip(CircleShape)
                            .background(colors.primary)
                            .clickable { executeShare() }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Share Selected Details", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showWorkspaceSheet) {
        WorkspaceSwitcherSheet(
            controller = controller,
            onDismiss = { showWorkspaceSheet = false }
        )
    }
}

@Composable
private fun DetailFieldRow(
    label: String,
    value: String,
    isRevealed: Boolean,
    isSensitive: Boolean,
    onToggleReveal: () -> Unit,
    onCopy: () -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickableNoRipple(enabled = isSensitive, onClick = onToggleReveal)
        ) {
            Text(label, color = colors.mutedText, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
            Text(
                text = value,
                color = colors.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .alpha(if (isRevealed) 1f else 0.4f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (isSensitive) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.card)
                        .clickable(onClick = onToggleReveal),
                    contentAlignment = Alignment.Center
                ) {
                    IonIcon(if (isRevealed) "eye-off" else "eye", 16.dp, colors.mutedText)
                }
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.card)
                    .clickable(onClick = onCopy),
                contentAlignment = Alignment.Center
            ) {
                IonIcon("copy-outline", 16.dp, colors.primary)
            }
        }
    }
}

@Composable
private fun CardBrandBadge(brand: String) {
    val shape = RoundedCornerShape(6.dp)
    when (brand) {
        "Visa" -> Box(
            modifier = Modifier
                .clip(shape)
                .background(Color(0xFF1A1F71))
                .border(1.dp, Color.White.copy(alpha = 0.15f), shape)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text("VISA", color = Color(0xFFF7B600), fontSize = 11.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
        }
        "Mastercard" -> Row(
            modifier = Modifier
                .clip(shape)
                .background(Color(0xFF222222))
                .border(1.dp, Color.White.copy(alpha = 0.15f), shape)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(modifier = Modifier.width(18.dp).height(11.dp)) {
                Box(Modifier.size(11.dp).clip(CircleShape).background(Color(0xFFEB001B)))
                Box(Modifier.padding(start = 7.dp).size(11.dp).clip(CircleShape).background(Color(0xCCF79E1B)))
            }
        }
        "RuPay" -> Box(
            modifier = Modifier
                .clip(shape)
                .background(Color(0xFF0A2A66))
                .border(1.dp, Color.White.copy(alpha = 0.15f), shape)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text("RuPay", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
        }
        "Amex" -> Box(
            modifier = Modifier
                .clip(shape)
                .background(Color(0xFF007BC1))
                .border(1.dp, Color.White.copy(alpha = 0.15f), shape)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text("AMEX", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun ShareCheckRow(label: String, value: String, checked: Boolean, onToggle: () -> Unit) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val rowBg by animateColorAsState(
        targetValue = if (checked) colors.primary.copy(alpha = if (theme.resolvedDark) 0.22f else 0.11f) else colors.inputBg,
        animationSpec = tween(180),
        label = "shareCheckRowBg"
    )
    val rowShape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(rowBg)
            .then(if (checked) Modifier.border(1.dp, colors.primary.copy(alpha = 0.35f), rowShape) else Modifier)
            .clickable(onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        IonIcon(if (checked) "checkbox" else "square-outline", 22.dp, if (checked) colors.primary else colors.mutedText)
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(value, color = colors.mutedText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
