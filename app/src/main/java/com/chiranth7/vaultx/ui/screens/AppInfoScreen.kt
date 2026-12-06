package com.chiranth7.vaultx.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.BuildConfig
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.AlertType
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.SectionHeaderText
import com.chiranth7.vaultx.ui.components.SettingsIconBadge
import com.chiranth7.vaultx.ui.components.VaultDivider
import com.chiranth7.vaultx.ui.components.VaultHeaderRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val REPO_URL = "https://github.com/Chiranth-Janardhan-moger/vaultx-offline-password-manager"
private const val SPONSOR_URL = "https://github.com/sponsors/Chiranth-Janardhan-moger"
private const val WEBSTACK_URL = "https://chiranth.vercel.app/app/webstack"
private const val FEEDBACK_EMAIL = "chiranthmoger7@gmail.com"

@Composable
fun AppInfoScreen(controller: VaultAppController) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    val emerald = Color(0xFF10B981)
    val indigo = Color(0xFF6366F1)
    val amber = Color(0xFFF59E0B)
    val dangerRed = Color(0xFFEF4444)

    val vault = controller.vault
    val totalPasswords = vault?.passwords?.size ?: 0
    val totalCards = vault?.cards?.size ?: 0
    val totalSpaces = vault?.getEffectiveWorkspaces()?.size ?: 1

    var securityExpanded by remember { mutableStateOf(false) }
    var erasing by remember { mutableStateOf(false) }
    var bioKeyPoint by remember {
        mutableStateOf(
            when {
                controller.settingsBioActive && controller.host.hasBiometricHardware() -> "Strong Biometric"
                controller.host.hasBiometricHardware() -> "KeyStore Ready"
                else -> "Master Key Lock"
            }
        )
    }

    LaunchedEffect(Unit) {
        val (bioEnabled, hasHardware) = withContext(Dispatchers.IO) {
            controller.auth.isBiometricEnabled() to controller.host.hasBiometricHardware()
        }
        bioKeyPoint = when {
            bioEnabled && hasHardware -> "Strong Biometric"
            hasHardware -> "KeyStore Ready"
            else -> "Master Key Lock"
        }
    }

    BackHandler(enabled = erasing) {}

    fun openExternal(url: String) {
        if (!controller.host.openExternalUrl(url)) {
            controller.showAlert("Unable to open link", url)
        }
    }

    fun copyVersion() {
        clipboard.setText(AnnotatedString("VaultX v${BuildConfig.VERSION_NAME}"))
        controller.showToast("Version copied")
    }

    fun handleEraseAllData() {
        if (erasing) return
        controller.showAlert(
            title = "Erase All Vault Data?",
            message = "This will permanently delete ALL saved passwords, identity cards, master keys, and preferences from this device. This action cannot be undone.",
            cancelText = "Cancel",
            confirmText = "Erase Everything",
            type = AlertType.DESTRUCTIVE,
            onConfirm = {
                if (erasing) return@showAlert
                erasing = true
                controller.eraseAllVaultDataAsync { res ->
                    erasing = false
                    res.onSuccess {
                        controller.resetAfterEraseAll()
                        controller.replace(VaultRoute.Onboarding)
                    }.onFailure { e ->
                        controller.showAlert("Error", e.message ?: "Failed to erase vault data")
                    }
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(modifier = Modifier.padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 4.dp)) {
            val sponsorRose = Color(0xFFFF2D55)
            VaultHeaderRow(
                title = "App Info",
                titleSizeSp = 24,
                backIconSize = 24.dp,
                onBack = { if (!erasing) controller.popBack() },
                rightContent = {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(sponsorRose.copy(alpha = 0.12f))
                            .border(1.dp, sponsorRose.copy(alpha = 0.22f), CircleShape)
                            .clickable { openExternal(SPONSOR_URL) },
                        contentAlignment = Alignment.Center
                    ) {
                        IonIcon("heart", 19.dp, sponsorRose)
                    }
                }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 44.dp)
        ) {
            // 1. Showcase Identity Hero Card
            val heroShape = RoundedCornerShape(28.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .shadow(
                        elevation = if (theme.resolvedDark) 0.dp else 6.dp,
                        shape = heroShape,
                        ambientColor = Color(0x180F172A),
                        spotColor = Color(0x140F172A)
                    )
                    .clip(heroShape)
                    .background(colors.card)
                    .border(
                        width = if (theme.showBorders || !theme.resolvedDark) 1.dp else 0.7.dp,
                        color = colors.cardBorder,
                        shape = heroShape
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    colors.primary.copy(alpha = if (theme.resolvedDark) 0.14f else 0.09f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(horizontal = 20.dp, vertical = 22.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(78.dp)
                                .shadow(
                                    elevation = if (theme.resolvedDark) 0.dp else 8.dp,
                                    shape = RoundedCornerShape(24.dp),
                                    ambientColor = colors.primary.copy(alpha = 0.35f),
                                    spotColor = colors.primary.copy(alpha = 0.3f)
                                )
                                .clip(RoundedCornerShape(24.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(colors.primary, Color(0xFF2563EB))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            IonIcon("shield-checkmark", 40.dp, Color.White)
                        }

                        Spacer(Modifier.height(14.dp))

                        Text(
                            text = "VaultX",
                            color = colors.text,
                            fontSize = 27.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp
                        )
                        Text(
                            text = "Offline. Secure. Yours.",
                            color = colors.mutedText,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(top = 3.dp)
                        )

                        Spacer(Modifier.height(14.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.primary.copy(alpha = 0.12f))
                                    .clickable { copyVersion() }
                                    .padding(horizontal = 13.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME}",
                                    color = colors.primary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(emerald.copy(alpha = 0.12f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(emerald)
                                )
                                Text(
                                    text = "Zero Network Access",
                                    color = emerald,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                VaultDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp, horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeroStatColumn(
                        value = totalPasswords.toString(),
                        label = "Passwords",
                        accent = colors.text,
                        modifier = Modifier.weight(1f)
                    )
                    HeroStatDivider()
                    HeroStatColumn(
                        value = totalCards.toString(),
                        label = "Wallet Cards",
                        accent = colors.text,
                        modifier = Modifier.weight(1f)
                    )
                    HeroStatDivider()
                    HeroStatColumn(
                        value = totalSpaces.toString(),
                        label = if (totalSpaces == 1) "Workspace" else "Workspaces",
                        accent = colors.text,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 2. Security Architecture (Collapsible Dropdown)
            Spacer(Modifier.height(18.dp))
            SecurityArchitectureDropdownCard(
                expanded = securityExpanded,
                onToggle = { securityExpanded = !securityExpanded },
                primaryTint = colors.primary,
                indigoTint = indigo,
                emeraldTint = emerald,
                bioKeyPoint = bioKeyPoint
            )

            // 3. Project Links
            SectionHeaderText(
                text = "Project",
                color = colors.primary,
                modifier = Modifier.padding(top = 22.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BentoLinkTile(
                    icon = "logo-github",
                    tint = indigo,
                    title = "Source Code",
                    onClick = { openExternal(REPO_URL) },
                    modifier = Modifier.weight(1f)
                )
                BentoLinkTile(
                    icon = "bug-outline",
                    tint = amber,
                    title = "Report Bug",
                    onClick = { openExternal("$REPO_URL/issues/new") },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(10.dp))

            CompactSupportCard(
                icon = "mail-outline",
                tint = colors.primary,
                title = "Feedback & Support",
                onClick = {
                    val subject = Uri.encode("VaultX v${BuildConfig.VERSION_NAME}")
                    openExternal("mailto:$FEEDBACK_EMAIL?subject=$subject")
                }
            )

            // 4. Try Other Apps
            SectionHeaderText(
                text = "Try Other Apps",
                color = colors.primary,
                modifier = Modifier.padding(top = 22.dp)
            )
            CompactSupportCard(
                icon = "bookmark-outline",
                tint = amber,
                title = "WebStack",
                subtitle = "Bookmark Manager \u00B7 Try our other app",
                trailingIcon = "open-outline",
                onClick = { openExternal(WEBSTACK_URL) }
            )

            // 4. Danger Zone
            SectionHeaderText(
                text = "Danger Zone",
                color = dangerRed,
                modifier = Modifier.padding(top = 24.dp)
            )
            val dangerShape = RoundedCornerShape(22.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(dangerShape)
                    .background(dangerRed.copy(alpha = 0.06f))
                    .border(1.dp, dangerRed.copy(alpha = 0.25f), dangerShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Wipes your local encrypted vault file, Android KeyStore keys, auto-backup schedule, and saved preferences permanently.",
                    color = colors.mutedText,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp
                )
                DangerEraseButton(onClick = { handleEraseAllData() })
            }
        }
    }
}

@Composable
private fun HeroStatColumn(
    value: String,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val colors = LocalVaultTheme.current.colors
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            color = accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            color = colors.mutedText,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun HeroStatDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(26.dp)
            .background(LocalVaultTheme.current.colors.border)
    )
}

@Composable
private fun SecurityKeyPointTile(
    icon: String,
    tint: Color,
    keyPoint: String,
    label: String,
    modifier: Modifier = Modifier
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .shadow(
                elevation = if (theme.resolvedDark) 0.dp else 3.dp,
                shape = shape,
                ambientColor = Color(0x140F172A),
                spotColor = Color(0x120F172A)
            )
            .clip(shape)
            .background(colors.card)
            .then(
                if (theme.showBorders || !theme.resolvedDark) {
                    Modifier.border(colors.cardBorderWidth, colors.cardBorder, shape)
                } else Modifier
            )
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsIconBadge(
                icon = icon,
                tint = tint,
                size = 36.dp,
                iconSize = 18.dp,
                cornerRadius = 11.dp
            )
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.7f))
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = keyPoint,
            color = colors.text,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = label,
            color = colors.mutedText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun BentoLinkTile(
    icon: String,
    tint: Color,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.965f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "bentoLinkScale"
    )
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .scale(scale)
            .shadow(
                elevation = if (theme.resolvedDark) 0.dp else 3.dp,
                shape = shape,
                ambientColor = Color(0x140F172A),
                spotColor = Color(0x120F172A)
            )
            .clip(shape)
            .background(colors.card)
            .then(
                if (theme.showBorders || !theme.resolvedDark) {
                    Modifier.border(colors.cardBorderWidth, colors.cardBorder, shape)
                } else Modifier
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsIconBadge(icon = icon, tint = tint, size = 36.dp, iconSize = 18.dp, cornerRadius = 11.dp)
            IonIcon("open-outline", 15.dp, colors.mutedText)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = title,
            color = colors.text,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SecurityArchitectureDropdownCard(
    expanded: Boolean,
    onToggle: () -> Unit,
    primaryTint: Color,
    indigoTint: Color,
    emeraldTint: Color,
    bioKeyPoint: String
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val shape = RoundedCornerShape(22.dp)
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "securityChevron"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (theme.resolvedDark) 0.dp else 4.dp,
                shape = shape,
                ambientColor = Color(0x140F172A),
                spotColor = Color(0x140F172A)
            )
            .clip(shape)
            .background(colors.card)
            .then(
                if (theme.showBorders || !theme.resolvedDark) {
                    Modifier.border(colors.cardBorderWidth, colors.cardBorder, shape)
                } else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsIconBadge(
                icon = "shield-checkmark-outline",
                tint = emeraldTint,
                size = 38.dp,
                iconSize = 19.dp,
                cornerRadius = 12.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Security Architecture",
                    color = colors.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Encryption, KeyStore & offline details",
                    color = colors.mutedText,
                    fontSize = 12.sp
                )
            }
            IonIcon(
                name = "chevron-down",
                size = 18.dp,
                color = colors.mutedText,
                modifier = Modifier.rotate(chevronAngle)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                VaultDivider()
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SecurityKeyPointTile(
                            icon = "lock-closed-outline",
                            tint = primaryTint,
                            keyPoint = "AES-256-GCM",
                            label = "Vault Cipher",
                            modifier = Modifier.weight(1f)
                        )
                        SecurityKeyPointTile(
                            icon = "key-outline",
                            tint = indigoTint,
                            keyPoint = "PBKDF2 \u00B7 600k",
                            label = "Key Stretching",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SecurityKeyPointTile(
                            icon = "finger-print-outline",
                            tint = emeraldTint,
                            keyPoint = bioKeyPoint,
                            label = "KeyStore AES-GCM",
                            modifier = Modifier.weight(1f)
                        )
                        SecurityKeyPointTile(
                            icon = "cloud-offline-outline",
                            tint = emeraldTint,
                            keyPoint = "100% Offline",
                            label = "Zero Internet",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactSupportCard(
    icon: String,
    tint: Color,
    title: String,
    subtitle: String? = null,
    trailingIcon: String = "chevron-forward",
    onClick: () -> Unit
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "compactSupportScale"
    )
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .shadow(
                elevation = if (theme.resolvedDark) 0.dp else 3.dp,
                shape = shape,
                ambientColor = Color(0x140F172A),
                spotColor = Color(0x120F172A)
            )
            .clip(shape)
            .background(colors.card)
            .then(
                if (theme.showBorders || !theme.resolvedDark) {
                    Modifier.border(colors.cardBorderWidth, colors.cardBorder, shape)
                } else Modifier
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsIconBadge(icon = icon, tint = tint, size = 38.dp, iconSize = 18.dp, cornerRadius = 12.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = colors.mutedText,
                    fontSize = 12.sp
                )
            }
        }
        IonIcon(trailingIcon, 17.dp, colors.mutedText)
    }
}

@Composable
private fun DangerEraseButton(onClick: () -> Unit) {
    val dangerRed = Color(0xFFEF4444)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "eraseBtnScale"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(14.dp))
            .background(dangerRed.copy(alpha = 0.13f))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IonIcon("trash-outline", 17.dp, dangerRed)
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Erase All Vault Data",
            color = dangerRed,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
