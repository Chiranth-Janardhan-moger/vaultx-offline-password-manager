package com.chiranth7.vaultx.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.AuthEngine
import com.chiranth7.vaultx.core.SecureKeyValueStore.BiometricCipherResult
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.AlertType
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.SectionHeaderText
import com.chiranth7.vaultx.ui.components.SegmentedCardContainer
import com.chiranth7.vaultx.ui.components.SegmentedListGroup
import com.chiranth7.vaultx.ui.components.SettingsIconBadge
import com.chiranth7.vaultx.ui.components.VaultDialog
import com.chiranth7.vaultx.ui.components.VaultHeaderRow
import com.chiranth7.vaultx.ui.components.VaultToggleSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SecuritySettingsScreen(controller: VaultAppController) {
    val colors = LocalVaultTheme.current.colors
    val scope = rememberCoroutineScope()

    var bioEnabled by remember { mutableStateOf(controller.settingsBioActive) }
    var bioSupported by remember { mutableStateOf(false) }
    var bioInFlight by remember { mutableStateOf(false) }
    var showAutoLockModal by remember { mutableStateOf(false) }
    var showClipboardModal by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val (supported, enabled) = withContext(Dispatchers.IO) {
            val hw = controller.host.hasBiometricHardware()
            var isEn = controller.auth.isBiometricEnabled()
            if (isEn) {
                val res = controller.secureStore.inspectAndPrepareBiometricDecryptCipher(AuthEngine.KEY_BIO_KEY)
                if (res is BiometricCipherResult.PermanentlyInvalidated ||
                    res is BiometricCipherResult.LegacyUnauthenticated ||
                    res is BiometricCipherResult.NotConfigured
                ) {
                    runCatching { controller.auth.disableBiometric() }
                    isEn = false
                }
            }
            hw to isEn
        }
        bioSupported = supported
        bioEnabled = enabled
    }

    fun toggleBiometrics(next: Boolean) {
        if (!bioSupported) {
            controller.showAlert(
                "Biometrics Unavailable",
                "Biometric authentication is not set up on this device."
            )
            return
        }
        if (next) {
            if (bioInFlight) return
            val vk = controller.vaultKey
            val captureEpoch = controller.sessionEpoch
            if (!controller.unlocked || vk == null) {
                controller.showAlert("Error", "Vault is not unlocked")
                return
            }
            bioInFlight = true
            scope.launch {
                val encryptCipher = withContext(Dispatchers.IO) {
                    runCatching { controller.secureStore.prepareBiometricEncryptCipher() }.getOrNull()
                }
                if (encryptCipher == null) {
                    bioInFlight = false
                    controller.showAlert("Error", "Failed to setup biometric authentication")
                    return@launch
                }
                if (!controller.unlocked || controller.sessionEpoch != captureEpoch) {
                    bioInFlight = false
                    return@launch
                }
                controller.host.authenticateWithBiometrics(
                title = "Authenticate to enable biometric unlock",
                subtitle = "Secure VaultX with your device biometrics",
                cipher = encryptCipher,
                onSuccess = { unlockedCipher ->
                    if (!controller.unlocked || controller.sessionEpoch != captureEpoch || controller.vaultKey != vk) {
                        bioInFlight = false
                        return@authenticateWithBiometrics
                    }
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            if (!controller.unlocked || controller.sessionEpoch != captureEpoch || controller.vaultKey != vk) {
                                return@runCatching
                            }
                            controller.secureStore.finishBiometricEncrypt(AuthEngine.KEY_BIO_KEY, vk, unlockedCipher)
                            if (!controller.unlocked || controller.sessionEpoch != captureEpoch || controller.vaultKey != vk) {
                                return@runCatching
                            }
                            controller.auth.setBiometricEnabled(true)
                        }.onSuccess {
                            withContext(Dispatchers.Main) {
                                bioInFlight = false
                                if (controller.unlocked && controller.sessionEpoch == captureEpoch) {
                                    bioEnabled = true
                                    controller.refreshSettingsSummariesAsync()
                                }
                            }
                        }.onFailure { e ->
                            withContext(Dispatchers.Main) {
                                bioInFlight = false
                                if (controller.unlocked && controller.sessionEpoch == captureEpoch) {
                                    controller.showAlert("Error", e.message ?: "Failed to toggle biometric unlock")
                                }
                            }
                        }
                    }
                },
                        onError = { msg, cancelled ->
                            bioInFlight = false
                            if (!cancelled && controller.unlocked && controller.sessionEpoch == captureEpoch) {
                                controller.showAlert("Error", msg.ifEmpty { "Failed to setup biometric authentication" })
                            }
                        }
                    )
                }
            } else {
            val captureEpoch = controller.sessionEpoch
            controller.showAlert(
                title = "Disable Biometric Unlock",
                message = "Are you sure you want to disable biometric unlock?",
                cancelText = "Cancel",
                confirmText = "Disable",
                type = AlertType.DESTRUCTIVE,
                onConfirm = {
                    if (!controller.unlocked || controller.sessionEpoch != captureEpoch) return@showAlert
                    scope.launch {
                        withContext(Dispatchers.IO) { controller.auth.disableBiometric() }
                        if (controller.unlocked && controller.sessionEpoch == captureEpoch) {
                            bioEnabled = false
                            controller.refreshSettingsSummariesAsync()
                        }
                    }
                }
            )
        }
    }

    val autoLockLabel = remember(controller.autoLockMinutes) {
        when (controller.autoLockMinutes) {
            0 -> "Disabled"
            1 -> "1 minute"
            else -> "${controller.autoLockMinutes} minutes"
        }
    }
    val clipboardLabel = remember(controller.clipboardClearSeconds) {
        val s = controller.clipboardClearSeconds
        when {
            s == 0 -> "Disabled"
            s < 60 -> "${s}s"
            else -> "${s / 60} min${if (s >= 120) "s" else ""}"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(modifier = Modifier.padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 2.dp)) {
            VaultHeaderRow(
                title = "Security",
                titleSizeSp = 24,
                backIconSize = 24.dp,
                onBack = { controller.popBack() }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp)
        ) {
            SectionHeaderText("Authentication", color = colors.primary, modifier = Modifier.padding(top = 4.dp))
            SegmentedListGroup {
                SegmentedCardContainer(index = 0, count = 2) {
                    SecurityNavRow(
                        icon = "lock-closed-outline",
                        title = "Change Master Password",
                        subtitle = "Update your primary vault password",
                        tint = colors.primary,
                        onClick = { controller.navigate(VaultRoute.ChangePassword) }
                    )
                }
                SegmentedCardContainer(index = 1, count = 2) {
                    SecuritySwitchRow(
                        icon = "finger-print-outline",
                        title = "Biometric Unlock",
                        subtitle = if (bioSupported) "Unlock with strong fingerprint biometrics" else "Not supported on this device",
                        tint = Color(0xFF10B981),
                        checked = bioEnabled,
                        enabled = bioSupported,
                        onCheckedChange = { toggleBiometrics(it) }
                    )
                }
            }

            SectionHeaderText("App Locking", color = colors.primary, modifier = Modifier.padding(top = 20.dp))
            SegmentedListGroup {
                SegmentedCardContainer(index = 0, count = 2) {
                    SecuritySwitchRow(
                        icon = "exit-outline",
                        title = "Lock on App Exit",
                        subtitle = "Lock immediately when leaving the app",
                        tint = Color(0xFF6366F1),
                        checked = controller.lockOnBackground,
                        onCheckedChange = { controller.updateLockOnBackground(it) }
                    )
                }
                SegmentedCardContainer(index = 1, count = 2) {
                    SecurityBadgeRow(
                        icon = "timer-outline",
                        title = "Auto-lock Timer",
                        subtitle = "Lock app automatically on idle",
                        tint = Color(0xFF6366F1),
                        badgeText = autoLockLabel,
                        onClick = { showAutoLockModal = true }
                    )
                }
            }

            SectionHeaderText("Privacy & Protection", color = colors.primary, modifier = Modifier.padding(top = 20.dp))
            SegmentedListGroup {
                SegmentedCardContainer(index = 0, count = 2) {
                    SecurityBadgeRow(
                        icon = "clipboard-outline",
                        title = "Auto-clear Clipboard",
                        subtitle = "Wipe copied passwords from clipboard",
                        tint = Color(0xFFF59E0B),
                        badgeText = clipboardLabel,
                        onClick = { showClipboardModal = true }
                    )
                }
                SegmentedCardContainer(index = 1, count = 2) {
                    SecuritySwitchRow(
                        icon = "shield-checkmark-outline",
                        title = "Block Screenshots",
                        subtitle = "Hide app in recents & block captures",
                        tint = Color(0xFF10B981),
                        checked = controller.blockScreenshots,
                        onCheckedChange = { next ->
                            if (next) {
                                controller.updateBlockScreenshots(true)
                            } else {
                                controller.showAlert(
                                    title = "Allow Screenshots?",
                                    message = "Enabling screenshots means anyone or any app can capture sensitive passwords. Disable protection?",
                                    cancelText = "Keep Blocked",
                                    confirmText = "Allow",
                                    type = AlertType.DESTRUCTIVE,
                                    onConfirm = { controller.updateBlockScreenshots(false) }
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    if (showAutoLockModal) {
        OptionPickerDialog(
            title = "Auto-lock Timer",
            subtitle = "Lock VaultX automatically when inactive",
            options = listOf(
                0 to "Disabled (Never auto-lock)",
                1 to "1 minute",
                5 to "5 minutes (Default)",
                10 to "10 minutes",
                30 to "30 minutes"
            ),
            selectedValue = controller.autoLockMinutes,
            onSelect = { mins ->
                controller.updateAutoLockMinutes(mins)
                showAutoLockModal = false
            },
            onDismiss = { showAutoLockModal = false }
        )
    }

    if (showClipboardModal) {
        OptionPickerDialog(
            title = "Auto-clear Clipboard",
            subtitle = "Wipe copied passwords from clipboard after timeout",
            options = listOf(
                0 to "Disabled",
                15 to "15 seconds",
                30 to "30 seconds",
                45 to "45 seconds (Default)",
                60 to "1 minute",
                120 to "2 minutes"
            ),
            selectedValue = controller.clipboardClearSeconds,
            onSelect = { secs ->
                controller.updateClipboardClearSeconds(secs)
                showClipboardModal = false
            },
            onDismiss = { showClipboardModal = false }
        )
    }
}

@Composable
private fun SecurityNavRow(
    icon: String,
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 15.dp, horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsIconBadge(icon = icon, tint = tint, size = 38.dp, iconSize = 18.dp, cornerRadius = 12.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = colors.mutedText, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
        IonIcon("chevron-forward", 18.dp, colors.mutedText)
    }
}

@Composable
private fun SecuritySwitchRow(
    icon: String,
    title: String,
    subtitle: String,
    tint: Color,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 15.dp, horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsIconBadge(icon = icon, tint = tint, size = 38.dp, iconSize = 18.dp, cornerRadius = 12.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = colors.mutedText, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
        VaultToggleSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            accessibilityLabel = title
        )
    }
}

@Composable
private fun SecurityBadgeRow(
    icon: String,
    title: String,
    subtitle: String,
    tint: Color,
    badgeText: String,
    onClick: () -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 15.dp, horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsIconBadge(icon = icon, tint = tint, size = 38.dp, iconSize = 18.dp, cornerRadius = 12.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = colors.mutedText, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(badgeText, color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            IonIcon("chevron-forward", 16.dp, colors.mutedText)
        }
    }
}

@Composable
private fun <T> OptionPickerDialog(
    title: String,
    subtitle: String,
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    VaultDialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.dullCardBg)
                    .border(1.dp, colors.dullCardBorder, RoundedCornerShape(26.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(20.dp)
            ) {
                Text(title, color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp)
                Text(subtitle, color = colors.mutedText, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))

                options.forEach { (valItem, label) ->
                    val isSelected = valItem == selectedValue
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) colors.primary.copy(alpha = 0.094f) else Color.Transparent)
                            .border(1.dp, if (isSelected) colors.primary else Color.Transparent, RoundedCornerShape(12.dp))
                            .clickable { onSelect(valItem) }
                            .padding(vertical = 12.dp, horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            label,
                            color = if (isSelected) colors.primary else colors.text,
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                        if (isSelected) {
                            IonIcon("checkmark-circle", 20.dp, colors.primary)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .border(1.dp, colors.dullCardBorder, RoundedCornerShape(999.dp))
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Cancel", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
