package com.chiranth7.vaultx.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.Categories
import com.chiranth7.vaultx.core.PasswordItem
import com.chiranth7.vaultx.core.trashPasswords
import com.chiranth7.vaultx.core.ServiceIcons
import com.chiranth7.vaultx.core.TotpEngine
import com.chiranth7.vaultx.core.WorkspaceTagEntry
import com.chiranth7.vaultx.core.displayLabel
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.components.AlertType
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.ServiceIconBadge
import com.chiranth7.vaultx.ui.components.VaultCircleBackButton
import com.chiranth7.vaultx.ui.components.VaultDialog
import com.chiranth7.vaultx.ui.components.VaultDivider
import com.chiranth7.vaultx.ui.components.VaultSearchClearButton
import com.chiranth7.vaultx.ui.components.clickableNoRipple
import com.chiranth7.vaultx.ui.components.parseHexColor
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(controller: VaultAppController) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val vault = controller.vault ?: return
    val focusRequester = remember { FocusRequester() }

    var searchQuery by remember { mutableStateOf("") }
    var showFavoritesOnly by remember { mutableStateOf(false) }
    var expandedPasswordId by remember { mutableStateOf<String?>(null) }
    var recentSearches by remember { mutableStateOf(controller.prefs.getRecentSearches()) }
    var longPressedPasswordId by remember { mutableStateOf<String?>(null) }
    var totpTick by remember { mutableIntStateOf(0) }
    val revealedFields = remember { mutableStateMapOf<String, Boolean>() }

    val activeWs = controller.activeWorkspace
    val workspacePasswords = remember(vault.passwords, activeWs) {
        vault.passwords.filter { it.effectiveWorkspace == activeWs }
    }
    val workspaceCards = remember(vault.cards, activeWs) {
        vault.cards.filter { it.effectiveWorkspace == activeWs }
    }

    val hasExpandedTotp = remember(expandedPasswordId, workspacePasswords) {
        expandedPasswordId != null && workspacePasswords.any { item ->
            item.id == expandedPasswordId && !item.totpSecret.isNullOrBlank()
        }
    }

    LaunchedEffect(Unit) {
        delay(150)
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(hasExpandedTotp, expandedPasswordId, controller.resumeTick) {
        if (hasExpandedTotp) {
            totpTick++
            while (true) {
                delay(TotpEngine.millisUntilNextSecondBoundary())
                totpTick++
            }
        }
    }

    val filtered = remember(workspacePasswords, searchQuery, showFavoritesOnly, controller.pendingFavorites) {
        val q = searchQuery.trim().lowercase()
        workspacePasswords.filter { p ->
            if (showFavoritesOnly && !controller.isFavorite(p)) return@filter false
            if (q.isNotEmpty()) {
                val match = p.service.lowercase().contains(q) ||
                    p.username.lowercase().contains(q) ||
                    (p.website ?: "").lowercase().contains(q) ||
                    (p.notes ?: "").lowercase().contains(q)
                if (!match) return@filter false
            }
            true
        }
    }
    val filteredCards = remember(workspaceCards, searchQuery, showFavoritesOnly) {
        if (showFavoritesOnly) emptyList()
        else {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) emptyList()
            else workspaceCards.filter { card ->
                card.title.lowercase().contains(q) ||
                    card.holderName.lowercase().contains(q)
            }
        }
    }

    val quickAccessServices = remember(workspacePasswords) {
        val seenIcons = mutableSetOf<String>()
        val result = mutableListOf<String>()
        for (p in workspacePasswords) {
            val icon = ServiceIcons.getServiceIcon(p.service)
            if (icon != "globe-outline") {
                val norm = ServiceIcons.normalizeServiceName(p.service)
                if (seenIcons.add(icon)) result.add(norm)
            }
            if (result.size >= 8) break
        }
        result
    }

    fun saveSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val next = (listOf(trimmed) + recentSearches.filter { it != trimmed }).take(5)
        recentSearches = next
        controller.prefs.setRecentSearches(next)
    }

    fun highlightText(text: String): AnnotatedString {
        val q = searchQuery.trim()
        if (q.isEmpty()) return AnnotatedString(text)
        val regex = Regex(Regex.escape(q), RegexOption.IGNORE_CASE)
        return buildAnnotatedString {
            var pos = 0
            for (match in regex.findAll(text)) {
                val start = match.range.first
                val end = match.range.last + 1
                if (start > pos) append(text.substring(pos, start))
                pushStyle(SpanStyle(background = colors.primary.copy(alpha = 0.25f), fontWeight = FontWeight.Black))
                append(text.substring(start, end))
                pop()
                pos = end
            }
            if (pos < text.length) append(text.substring(pos))
        }
    }

    fun handleDelete(item: PasswordItem) {
        controller.showAlert(
            title = if (item.isNote) "Delete Note" else "Delete Password",
            message = "Move \"${item.service}\" to Recently Deleted?",
            cancelText = "Cancel",
            confirmText = "Delete",
            type = AlertType.DESTRUCTIVE,
            onConfirm = {
                val deletedLabel = if (item.isNote) "Note" else "Password"
                controller.mutateVaultAsync(
                    errorFallback = "Failed to delete item",
                    onSuccess = {
                        expandedPasswordId = null
                        revealedFields.clear()
                        controller.showToast("$deletedLabel moved to Recently Deleted")
                    }
                ) { latestVault ->
                    latestVault.trashPasswords(setOf(item.id))
                }
            }
        )
    }

    fun moveToCategory(targetId: String, catId: String) {
        controller.mutateVaultAsync(
            errorFallback = "Failed to move item",
            onSuccess = { longPressedPasswordId = null }
        ) { latestVault ->
            val list = latestVault.passwords.toMutableList()
            val idx = list.indexOfFirst { it.id == targetId }
            if (idx != -1) {
                list[idx] = list[idx].copy(category = catId, folder = null, modifiedAt = System.currentTimeMillis())
            }
            latestVault.copy(passwords = list)
        }
    }

    fun moveToCustomTag(targetId: String, tagName: String) {
        controller.mutateVaultAsync(
            errorFallback = "Failed to move item",
            onSuccess = { longPressedPasswordId = null }
        ) { latestVault ->
            val list = latestVault.passwords.toMutableList()
            val idx = list.indexOfFirst { it.id == targetId }
            if (idx != -1) {
                list[idx] = list[idx].copy(folder = tagName, modifiedAt = System.currentTimeMillis())
            }
            latestVault.copy(passwords = list)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Search Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            VaultCircleBackButton(onClick = { controller.popBack() })

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.card)
                    .then(if (theme.showBorders) Modifier.border(colors.borderWidth, colors.border, RoundedCornerShape(999.dp)) else Modifier)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IonIcon("search", 20.dp, colors.mutedText)
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (searchQuery.isEmpty()) Text("Search...", color = colors.mutedText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                        cursorBrush = SolidColor(colors.primary),
                        keyboardOptions = KeyboardOptions(
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Search
                        ),
                        keyboardActions = KeyboardActions(onSearch = { saveSearch(searchQuery) }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    VaultSearchClearButton(onClick = { searchQuery = "" }, iconSize = 20.dp)
                }
            }

            val favStyle = controller.favoriteIconStyle
            val favColor = Color(controller.favoriteAccentColor.colorHex)
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(if (showFavoritesOnly) favColor else colors.card)
                    .border(1.dp, if (showFavoritesOnly) favColor else colors.border, CircleShape)
                    .semantics {
                        contentDescription = if (showFavoritesOnly) "Show all items" else "Filter favorites"
                        role = Role.Button
                    }
                    .clickable { showFavoritesOnly = !showFavoritesOnly },
                contentAlignment = Alignment.Center
            ) {
                IonIcon(
                    name = if (showFavoritesOnly) favStyle.filledIcon else favStyle.outlineIcon,
                    size = 22.dp,
                    color = if (showFavoritesOnly) Color.White else colors.text
                )
            }
        }

        if (searchQuery.trim().isEmpty() && !showFavoritesOnly) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)
            ) {
                if (recentSearches.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Recent Searches", color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Black)
                            Text(
                                "Clear",
                                color = colors.primary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickableNoRipple {
                                    recentSearches = emptyList()
                                    controller.prefs.setRecentSearches(emptyList())
                                }
                            )
                        }
                    }
                    items(recentSearches) { q ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.card)
                                .clickable { searchQuery = q }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IonIcon("time-outline", 18.dp, colors.mutedText)
                            Text(q, color = colors.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            IonIcon("arrow-forward", 16.dp, colors.mutedText)
                        }
                    }
                }

                if (quickAccessServices.isNotEmpty()) {
                    item {
                        Text(
                            "Quick Access",
                            color = colors.text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier.padding(top = 12.dp, bottom = 12.dp)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 18.dp)
                        ) {
                            quickAccessServices.forEach { svc ->
                                val iconName = ServiceIcons.getServiceIcon(svc)
                                val svcColor = parseHexColor(ServiceIcons.getServiceColor(svc, theme.resolvedDark), colors.primary)
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(colors.card)
                                        .then(if (theme.showBorders) Modifier.border(1.dp, colors.border, RoundedCornerShape(20.dp)) else Modifier)
                                        .clickable {
                                            searchQuery = svc
                                            saveSearch(svc)
                                        }
                                        .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    IonIcon(iconName, 16.dp, svcColor)
                                    Text(svc, color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.card)
                            .then(if (theme.showBorders) Modifier.border(1.dp, colors.border, RoundedCornerShape(16.dp)) else Modifier)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IonIcon("bulb-outline", 24.dp, colors.primary)
                        Text(
                            "Search by service name, username, or notes to quickly find your passwords",
                            color = colors.mutedText,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        } else if (filtered.isEmpty() && filteredCards.isEmpty()) {
            val isSearching = searchQuery.trim().isNotEmpty()
            val favStyle = controller.favoriteIconStyle
            val favColor = Color(controller.favoriteAccentColor.colorHex)
            val accent = if (!isSearching && showFavoritesOnly) favColor else colors.primary
            val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 32.dp)
                    .padding(bottom = if (isImeVisible) 16.dp else 48.dp),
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
                        name = if (isSearching) "search-outline" else favStyle.outlineIcon,
                        size = 44.dp,
                        color = accent
                    )
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    text = if (isSearching) "No Matches Found" else "No Favorites Yet",
                    color = colors.text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (isSearching) {
                        "No items match \"${searchQuery.trim()}\"."
                    } else {
                        "Star any account to see it here."
                    },
                    color = colors.mutedText,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(24.dp))
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.primary)
                        .clickable {
                            if (isSearching) searchQuery = "" else showFavoritesOnly = false
                        }
                        .padding(vertical = 12.dp, horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IonIcon("close-circle-outline", 18.dp, Color.White)
                    Text(
                        text = if (isSearching) "Clear search" else "Show all",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)
            ) {
                item {
                    val totalCount = filtered.size + filteredCards.size
                    val headerText = if (showFavoritesOnly && searchQuery.isBlank()) "Favorites" else "$totalCount result(s)"
                    Text(
                        text = headerText.uppercase(),
                        color = colors.mutedText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                items(filteredCards, key = { "card_${it.id}" }) { card ->
                    val cardShape = RoundedCornerShape(20.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .clip(cardShape)
                            .background(colors.card)
                            .then(if (theme.showBorders) Modifier.border(colors.borderWidth, colors.cardBorder, cardShape) else Modifier)
                            .clickable { controller.openCardDetail(card.id) }
                            .padding(15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.primary.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            IonIcon("card-outline", 20.dp, colors.primary)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(highlightText(card.title), color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (card.holderName.isNotBlank()) {
                                Text(highlightText(card.holderName), color = colors.mutedText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Box(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.primary.copy(alpha = 0.09f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Wallet Card", color = colors.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        IonIcon("chevron-forward", 18.dp, colors.mutedText)
                    }
                }

                items(filtered, key = { "pw_${it.id}" }) { item ->
                    val isExp = expandedPasswordId == item.id
                    val catId = item.category ?: "other"
                    val badgeLabel = item.folder?.takeIf { it.isNotBlank() }
                        ?: vault.categoryOverrides[catId]
                        ?: Categories.getCategoryInfo(catId).name
                    val cardShape = RoundedCornerShape(20.dp)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .clip(cardShape)
                            .background(colors.card)
                            .then(if (theme.showBorders) Modifier.border(colors.borderWidth, colors.cardBorder, cardShape) else Modifier)
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    revealedFields.clear()
                                    expandedPasswordId = if (isExp) null else item.id
                                },
                                onLongClick = { longPressedPasswordId = item.id }
                            )
                            .padding(15.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ServiceIconBadge(service = item.service, isNote = item.isNote, badgeSize = 44.dp, iconSize = 20.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(highlightText(item.service), color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(highlightText(item.username.ifEmpty { if (item.isNote) "Secure Note" else "" }), color = colors.mutedText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Box(
                                    modifier = Modifier
                                        .padding(top = 4.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(colors.primary.copy(alpha = 0.09f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(badgeLabel, color = colors.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                val favStyle = controller.favoriteIconStyle
                                val favColor = Color(controller.favoriteAccentColor.colorHex)
                                val isFavorite = controller.isFavorite(item)
                                Box(
                                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable {
                                        controller.toggleFavorite(item.id)
                                        if (showFavoritesOnly) {
                                            expandedPasswordId = null
                                            revealedFields.clear()
                                        }
                                    },
                                    contentAlignment = Alignment.Center
                                ) {
                                    IonIcon(
                                        if (isFavorite) favStyle.filledIcon else favStyle.outlineIcon,
                                        17.dp,
                                        if (isFavorite) favColor else colors.mutedText,
                                        contentDescription = if (isFavorite) "Remove from favorites" else "Add to favorites"
                                    )
                                }
                                if (item.username.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier.size(32.dp).clip(CircleShape).clickable {
                                            controller.copySensitive(item.username, "Username")
                                        },
                                        contentAlignment = Alignment.Center
                                    ) { IonIcon("person", 16.dp, colors.primary, contentDescription = "Copy username") }
                                }
                                if (item.password.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier.size(32.dp).clip(CircleShape).clickable {
                                            controller.copySensitive(item.password, "Password")
                                        },
                                        contentAlignment = Alignment.Center
                                    ) { IonIcon("key", 16.dp, colors.primary, contentDescription = "Copy password") }
                                }
                            }
                        }

                        if (isExp) {
                            Spacer(Modifier.height(12.dp))
                            VaultDivider()
                            Spacer(Modifier.height(10.dp))
                            if (item.username.isNotEmpty()) {
                                SearchDetailLine("Username", item.username) { controller.copySensitive(item.username, "Username") }
                            }
                            if (item.password.isNotEmpty()) {
                                val pwKey = "${item.id}_pw"
                                val isRev = revealedFields[pwKey] == true
                                SearchDetailLine(
                                    label = "Password",
                                    value = item.password,
                                    isSensitive = true,
                                    isRevealed = isRev,
                                    onToggleReveal = { revealedFields[pwKey] = !isRev }
                                ) { controller.copySensitive(item.password, "Password") }
                            }
                            if (!item.totpSecret.isNullOrBlank()) {
                                val det = remember(
                                    item.totpSecret,
                                    item.effectiveTotpAlgorithm,
                                    item.effectiveTotpDigits,
                                    item.effectiveTotpPeriod,
                                    totpTick,
                                    controller.resumeTick
                                ) {
                                    TotpEngine.getTOTPDetails(
                                        secret = item.totpSecret,
                                        algorithm = item.effectiveTotpAlgorithm,
                                        digits = item.effectiveTotpDigits,
                                        period = item.effectiveTotpPeriod
                                    )
                                }
                                if (!det.isValid) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                                        Text("2FA CODE", color = colors.mutedText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        Text("Invalid 2FA secret", color = Color(0xFFEF4444), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                } else {
                                    val codeFormatted = when (det.code.length) {
                                        6, 7 -> "${det.code.substring(0, 3)} ${det.code.substring(3)}"
                                        8 -> "${det.code.substring(0, 4)} ${det.code.substring(4)}"
                                        else -> det.code
                                    }
                                    SearchDetailLine("2FA Code (${det.remainingSeconds}s)", codeFormatted) {
                                        controller.copySensitive(det.code, "2FA Code")
                                    }
                                }
                            }
                            if (!item.loginPin.isNullOrBlank()) {
                                val lKey = "${item.id}_login_pin"
                                val isRev = revealedFields[lKey] == true
                                SearchDetailLine(
                                    label = "Login PIN",
                                    value = item.loginPin,
                                    isSensitive = true,
                                    isRevealed = isRev,
                                    onToggleReveal = { revealedFields[lKey] = !isRev }
                                ) { controller.copySensitive(item.loginPin, "Login PIN") }
                            }
                            if (!item.transactionPin.isNullOrBlank()) {
                                val tKey = "${item.id}_tx_pin"
                                val isRev = revealedFields[tKey] == true
                                SearchDetailLine(
                                    label = "Transaction PIN",
                                    value = item.transactionPin,
                                    isSensitive = true,
                                    isRevealed = isRev,
                                    onToggleReveal = { revealedFields[tKey] = !isRev }
                                ) { controller.copySensitive(item.transactionPin, "Transaction PIN") }
                            }
                            item.parseCustomFields().forEachIndexed { cfIdx, cf ->
                                val cKey = "${item.id}_cf_$cfIdx"
                                val isRev = revealedFields[cKey] == true
                                SearchDetailLine(
                                    label = cf.label,
                                    value = cf.pin,
                                    isSensitive = true,
                                    isRevealed = isRev,
                                    onToggleReveal = { revealedFields[cKey] = !isRev }
                                ) { controller.copySensitive(cf.pin, cf.label) }
                            }
                            if (!item.notes.isNullOrBlank()) {
                                if (item.isNote) {
                                    val nKey = "${item.id}_notes"
                                    val isRev = revealedFields[nKey] == true
                                    SearchDetailLine(
                                        label = "Notes",
                                        value = item.notes,
                                        isSensitive = true,
                                        isRevealed = isRev,
                                        onToggleReveal = { revealedFields[nKey] = !isRev }
                                    ) { controller.copySensitive(item.notes, "Notes") }
                                } else {
                                    SearchDetailLine("Notes", item.notes) { controller.copySensitive(item.notes, "Notes") }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFEF4444))
                                    .clickable { handleDelete(item) }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Delete", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    val moveTargetId = longPressedPasswordId
    if (moveTargetId != null) {
        val targetItem = vault.passwords.firstOrNull { it.id == moveTargetId }
        val currentCat = targetItem?.category ?: "other"
        val currentFolder = targetItem?.folder?.trim()
        val orderedTags = remember(vault, activeWs) {
            vault.getOrderedWorkspaceTags(activeWs)
        }
        val movableEntries = orderedTags.filter { entry ->
            when (entry) {
                is WorkspaceTagEntry.BuiltIn -> !currentFolder.isNullOrEmpty() || entry.category.id != currentCat
                is WorkspaceTagEntry.Custom -> !entry.name.equals(currentFolder, ignoreCase = true)
            }
        }
        VaultDialog(onDismissRequest = { longPressedPasswordId = null }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        longPressedPasswordId = null
                    },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(colors.card)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .navigationBarsPadding()
                        .padding(20.dp)
                ) {
                    Text("Move to Tag", color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 14.dp))
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 460.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        if (movableEntries.isEmpty()) {
                            Text(
                                text = "No other tags available in this workspace.",
                                color = colors.mutedText,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                        movableEntries.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { entry ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(colors.actionTileBg)
                                            .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                                            .clickable {
                                                when (entry) {
                                                    is WorkspaceTagEntry.BuiltIn -> moveToCategory(moveTargetId, entry.category.id)
                                                    is WorkspaceTagEntry.Custom -> moveToCustomTag(moveTargetId, entry.name)
                                                }
                                            }
                                            .padding(14.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Text(entry.displayLabel(orderedTags), color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchDetailLine(
    label: String,
    value: String,
    isSensitive: Boolean = false,
    isRevealed: Boolean = false,
    onToggleReveal: (() -> Unit)? = null,
    onCopy: () -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    val displayed = if (isSensitive && !isRevealed) "••••••••" else value
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label.uppercase(), color = colors.mutedText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(displayed, color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSensitive && onToggleReveal != null) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickableNoRipple(onClick = onToggleReveal),
                    contentAlignment = Alignment.Center
                ) {
                    IonIcon(
                        name = if (isRevealed) "eye-off" else "eye",
                        size = 18.dp,
                        color = colors.mutedText,
                        contentDescription = if (isRevealed) "Hide $label" else "Show $label"
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickableNoRipple(onClick = onCopy),
                contentAlignment = Alignment.Center
            ) {
                IonIcon(
                    name = "copy-outline",
                    size = 18.dp,
                    color = colors.primary,
                    contentDescription = "Copy $label"
                )
            }
        }
    }
}
