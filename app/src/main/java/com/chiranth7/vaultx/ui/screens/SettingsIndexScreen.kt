package com.chiranth7.vaultx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.BuildConfig
import com.chiranth7.vaultx.core.ThemeMode
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.BottomTab
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.SectionHeaderText
import com.chiranth7.vaultx.ui.components.SegmentedCardContainer
import com.chiranth7.vaultx.ui.components.SegmentedListGroup
import com.chiranth7.vaultx.ui.components.SettingsIconBadge
import com.chiranth7.vaultx.ui.components.VaultSearchClearButton
import kotlinx.coroutines.delay

private data class SettingsSearchEntry(
    val icon: String,
    val title: String,
    val subtitle: String,
    val groupLabel: String,
    val keywords: String,
    val accentHex: Long,
    val route: VaultRoute
)

private val SETTINGS_SEARCH_CATALOG = listOf(
    SettingsSearchEntry("color-palette-outline", "Theme", "System, Soft White, or Dark mode", "General", "theme dark light system soft white appearance color", 0xFF3B7DED, VaultRoute.SettingsGeneral),
    SettingsSearchEntry("square-outline", "Show Card Borders", "Solid bold borders around cards", "General", "borders cards outline", 0xFF3B7DED, VaultRoute.SettingsGeneral),
    SettingsSearchEntry("heart-outline", "Favorite Icon & Color", "Switch between star, heart & custom colors", "General", "favorite star heart icon color red yellow bookmark badge", 0xFF3B7DED, VaultRoute.SettingsGeneral),
    SettingsSearchEntry("grid-outline", "Select Workspace on Login", "Choose workspace after unlocking", "General", "workspace spaces login picker", 0xFF3B7DED, VaultRoute.SettingsGeneral),
    SettingsSearchEntry("pricetag-outline", "Tag Deletion Target", "Fallback tag when deleting a tag", "General", "tag delete category fallback", 0xFF3B7DED, VaultRoute.SettingsGeneral),
    SettingsSearchEntry("lock-closed-outline", "Change Master Password", "Update your primary vault password", "Security", "master password change update lock", 0xFF10B981, VaultRoute.ChangePassword),
    SettingsSearchEntry("finger-print-outline", "Biometric Unlock", "Unlock with strong device biometrics", "Security", "biometric fingerprint unlock", 0xFF10B981, VaultRoute.SettingsSecurity),
    SettingsSearchEntry("pulse-outline", "Password Health", "Check weak and reused passwords", "Quick Action", "password health audit weak reused score", 0xFF10B981, VaultRoute.PasswordHealth),
    SettingsSearchEntry("exit-outline", "Lock on App Exit", "Lock immediately when leaving app", "Security", "lock background exit minimize", 0xFF10B981, VaultRoute.SettingsSecurity),
    SettingsSearchEntry("timer-outline", "Auto-lock Timer", "Lock app automatically on idle", "Security", "auto lock timer idle minutes", 0xFF10B981, VaultRoute.SettingsSecurity),
    SettingsSearchEntry("clipboard-outline", "Auto-clear Clipboard", "Wipe copied passwords automatically", "Security", "clipboard clear wipe seconds copy", 0xFF10B981, VaultRoute.SettingsSecurity),
    SettingsSearchEntry("shield-checkmark-outline", "Block Screenshots", "Hide in recents and block captures", "Security", "screenshot screen capture flag secure privacy", 0xFF10B981, VaultRoute.SettingsSecurity),
    SettingsSearchEntry("trash-outline", "Recently Deleted", "Restore passwords, notes, and Wallet items", "Vault", "trash deleted undo restore", 0xFF6366F1, VaultRoute.RecentlyDeleted),
    SettingsSearchEntry("cloud-upload-outline", "Automatic Backups", "Scheduled encrypted vault backups", "Backup & Restore", "auto backup folder schedule saf", 0xFF6366F1, VaultRoute.SettingsBackup),
    SettingsSearchEntry("download-outline", "Export Vault", "Save encrypted .vxb backup", "Backup & Restore", "export backup vxb encrypted file", 0xFF6366F1, VaultRoute.Export),
    SettingsSearchEntry("cloud-download-outline", "Import Vault (.vxb)", "Restore encrypted VaultX backup file", "Backup & Restore", "import restore vxb encrypted backup", 0xFF6366F1, VaultRoute.Import),
    SettingsSearchEntry("push-outline", "Import Passwords & 2FA", "Import from CSV, Chrome, or Authenticator", "Backup & Restore", "import csv chrome authenticator 2fa json", 0xFF6366F1, VaultRoute.SettingsBackup),
    SettingsSearchEntry("sparkles-outline", "What's New & Features", "Changelog, release highlights & all features", "System", "whats new changelog features release notes 2.0.0 history", 0xFF8B5CF6, VaultRoute.WhatsNew(fromLogin = false)),
    SettingsSearchEntry("information-circle-outline", "App Info & Erase Data", "Version, cryptography specs, GitHub, wipe vault", "App Info", "version about github crypto aes erase delete reset", 0xFF3B7DED, VaultRoute.SettingsAppInfo)
)

@Composable
fun SettingsIndexScreen(controller: VaultAppController) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    var searchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }
    val scrollState = rememberScrollState()

    BackHandler(enabled = isSearchExpanded) {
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

    LaunchedEffect(isSearchExpanded, searchQuery) {
        controller.requestShowDock()
    }

    LaunchedEffect(controller.scrollToTopTick) {
        if (controller.scrollToTopTab == BottomTab.SETTINGS) {
            scrollState.animateScrollTo(0)
        }
    }

    val filteredSearch = remember(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else SETTINGS_SEARCH_CATALOG.filter {
            it.title.lowercase().contains(q) ||
                it.subtitle.lowercase().contains(q) ||
                it.groupLabel.lowercase().contains(q) ||
                it.keywords.lowercase().contains(q)
        }
    }

    // Live state summaries so users can read current configuration at a glance
    val themeSummary = when (controller.themeMode) {
        ThemeMode.SYSTEM -> "System theme"
        ThemeMode.LIGHT -> "Light theme"
        ThemeMode.DARK -> "Dark theme"
    }
    val generalSummary = buildString {
        append(themeSummary)
        append(" \u00B7 ")
        append(if (controller.showSolidBorders) "Borders on" else "Borders off")
        append(" \u00B7 ")
        append(controller.activeWorkspace)
    }

    val bioActive = controller.settingsBioActive
    val autoLockSummary = when (controller.autoLockMinutes) {
        0 -> "Idle lock off"
        1 -> "1m idle"
        else -> "${controller.autoLockMinutes}m idle"
    }
    val securitySummary = buildString {
        append(if (bioActive) "Biometrics on" else "Password only")
        append(" \u00B7 ")
        append(if (controller.lockOnBackground) "Lock on exit" else "Stay unlocked")
        append(" \u00B7 ")
        append(autoLockSummary)
    }

    LaunchedEffect(controller.currentRoute, controller.vault) {
        controller.refreshSettingsSummariesAsync()
    }
    val backupConfig = controller.settingsAutoBackupConfig
    val pwCount = controller.vault?.passwords?.size ?: 0
    val cardCount = controller.vault?.cards?.size ?: 0
    val backupSummary = buildString {
        append(if (backupConfig.enabled) "Auto-backup (${backupConfig.frequency.label})" else "Auto-backup off")
        append(" \u00B7 ")
        append("$pwCount passwords, $cardCount cards")
    }
    val appInfoSummary = "v${BuildConfig.VERSION_NAME} \u00B7 100% offline"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
    ) {
        // Header with 44.dp top-right Search button that expands leftward
        val headerTitleAlpha by animateFloatAsState(
            targetValue = if (isSearchExpanded) 0f else 1f,
            animationSpec = tween(150),
            label = "settingsHeaderTitleAlpha"
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 14.dp, bottom = 10.dp)
                .heightIn(min = 44.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = "Settings",
                color = colors.text,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                modifier = Modifier
                    .padding(end = 54.dp)
                    .alpha(headerTitleAlpha)
            )

            val searchPillBorder by animateColorAsState(
                targetValue = if (isSearchExpanded) colors.primary.copy(alpha = 0.45f) else colors.border,
                animationSpec = tween(180),
                label = "settingsSearchBorder"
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
                                contentDescription = "Search settings"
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
                                Text("Search settings...", color = colors.mutedText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp)
                .padding(bottom = 148.dp)
        ) {
            AnimatedContent(
                targetState = searchQuery.isNotBlank(),
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "settingsSearchSwitch"
            ) { isSearching ->
                if (!isSearching) {
                    Column {
                        SectionHeaderText(
                            text = "Preferences",
                            color = colors.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        SegmentedListGroup {
                            SegmentedCardContainer(index = 0, count = 1) {
                                SettingsIndexRow(
                                    icon = "options-outline",
                                    title = "General",
                                    subtitle = generalSummary,
                                    accent = colors.primary,
                                    onClick = { controller.navigate(VaultRoute.SettingsGeneral) }
                                )
                            }
                        }

                        SectionHeaderText(
                            text = "Protection & Data",
                            color = colors.primary,
                            modifier = Modifier.padding(top = 20.dp)
                        )
                        SegmentedListGroup {
                            SegmentedCardContainer(index = 0, count = 3) {
                                SettingsIndexRow(
                                    icon = "shield-checkmark-outline",
                                    title = "Security",
                                    subtitle = securitySummary,
                                    accent = Color(0xFF10B981),
                                    onClick = { controller.navigate(VaultRoute.SettingsSecurity) }
                                )
                            }
                            SegmentedCardContainer(index = 1, count = 3) {
                                SettingsIndexRow(
                                    icon = "cloud-upload-outline",
                                    title = "Backup & Restore",
                                    subtitle = backupSummary,
                                    accent = Color(0xFF6366F1),
                                    onClick = { controller.navigate(VaultRoute.SettingsBackup) }
                                )
                            }
                            SegmentedCardContainer(index = 2, count = 3) {
                                SettingsIndexRow(
                                    icon = "trash-outline",
                                    title = "Recently Deleted",
                                    subtitle = "Restore passwords, notes, and Wallet items",
                                    accent = Color(0xFF6366F1),
                                    onClick = { controller.navigate(VaultRoute.RecentlyDeleted) }
                                )
                            }
                        }

                        SectionHeaderText(
                            text = "System",
                            color = colors.primary,
                            modifier = Modifier.padding(top = 20.dp)
                        )
                        SegmentedListGroup {
                            SegmentedCardContainer(index = 0, count = 2) {
                                SettingsIndexRow(
                                    icon = "sparkles-outline",
                                    title = "What's New & Features",
                                    subtitle = "v${BuildConfig.VERSION_NAME} changelog & full feature guide",
                                    accent = Color(0xFF8B5CF6),
                                    onClick = { controller.navigate(VaultRoute.WhatsNew(fromLogin = false)) }
                                )
                            }
                            SegmentedCardContainer(index = 1, count = 2) {
                                SettingsIndexRow(
                                    icon = "information-circle-outline",
                                    title = "App Info",
                                    subtitle = appInfoSummary,
                                    accent = colors.primary,
                                    onClick = { controller.navigate(VaultRoute.SettingsAppInfo) }
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 22.dp, bottom = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { controller.navigate(VaultRoute.SettingsAppInfo) }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981))
                                )
                                Text(
                                    text = "VaultX v${BuildConfig.VERSION_NAME} \u00B7 Offline. Secure. Yours.",
                                    color = colors.mutedText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                } else if (filteredSearch.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(colors.primary.copy(alpha = 0.095f)),
                            contentAlignment = Alignment.Center
                        ) {
                            IonIcon("search", 28.dp, colors.primary)
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("No Settings Found", color = colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Try \"biometric\", \"theme\", \"backup\", or \"clipboard\"",
                            color = colors.mutedText,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                } else {
                    Column {
                        SectionHeaderText(
                            text = "Matching Settings (${filteredSearch.size})",
                            color = colors.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        SegmentedListGroup {
                            filteredSearch.forEachIndexed { idx, item ->
                                SegmentedCardContainer(index = idx, count = filteredSearch.size) {
                                    SettingsIndexRow(
                                        icon = item.icon,
                                        title = item.title,
                                        subtitle = "${item.groupLabel} \u00B7 ${item.subtitle}",
                                        accent = Color(item.accentHex),
                                        onClick = {
                                            focusManager.clearFocus()
                                            controller.navigate(item.route)
                                        }
                                    )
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
private fun SettingsIndexRow(
    icon: String,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "settingsRowScale"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 15.dp, horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsIconBadge(
            icon = icon,
            tint = accent,
            size = 42.dp,
            iconSize = 20.dp,
            cornerRadius = 13.dp
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = subtitle,
                color = colors.mutedText,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        IonIcon("chevron-forward", 18.dp, colors.mutedText)
    }
}
