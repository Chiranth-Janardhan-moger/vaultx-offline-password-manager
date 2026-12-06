package com.chiranth7.vaultx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.AutoBackupConfig
import com.chiranth7.vaultx.core.AutoBackupFrequency
import com.chiranth7.vaultx.core.AutoBackupManager
import com.chiranth7.vaultx.core.AutoBackupResult
import com.chiranth7.vaultx.core.AutoBackupTrigger
import com.chiranth7.vaultx.core.PasswordStrength
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.GroupedCard
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.SectionHeaderText
import com.chiranth7.vaultx.ui.components.SegmentedCardContainer
import com.chiranth7.vaultx.ui.components.SegmentedListGroup
import com.chiranth7.vaultx.ui.components.SettingsIconBadge
import com.chiranth7.vaultx.ui.components.VaultDialog
import com.chiranth7.vaultx.ui.components.VaultDivider
import com.chiranth7.vaultx.ui.components.VaultHeaderRow
import com.chiranth7.vaultx.ui.components.VaultTextField
import com.chiranth7.vaultx.ui.components.VaultToggleSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun BackupSettingsScreen(controller: VaultAppController) {
    val colors = LocalVaultTheme.current.colors
    val scope = rememberCoroutineScope()
    val vault = controller.vault

    val config = controller.settingsAutoBackupConfig
    var backingUp by remember { mutableStateOf(false) }
    val importing = controller.isBackupImportRunning
    var showFrequencyModal by remember { mutableStateOf(false) }
    var showPasswordModal by remember { mutableStateOf(false) }
    var pendingEnableAfterPw by remember { mutableStateOf(false) }
    var pendingEnableAfterFolder by rememberSaveable { mutableStateOf(false) }
    var pendingDirRequestId by rememberSaveable { mutableLongStateOf(0L) }
    var pendingDocRequestId by rememberSaveable { mutableLongStateOf(0L) }
    var pendingQrRequestId by rememberSaveable { mutableLongStateOf(0L) }
    var pwInput by remember { mutableStateOf("") }
    var pwConfirm by remember { mutableStateOf("") }
    var showPw by remember { mutableStateOf(false) }

    BackHandler(enabled = importing || backingUp) {}

    LaunchedEffect(Unit) {
        controller.refreshSettingsSummariesAsync()
    }

    LaunchedEffect(controller.pendingBackupPasswordPrompt) {
        if (controller.consumePendingBackupPasswordPrompt()) {
            pendingEnableAfterPw = true
            pwInput = ""
            pwConfirm = ""
            showPasswordModal = true
        }
    }

    suspend fun reloadConfig(): AutoBackupConfig {
        val next = withContext(Dispatchers.IO) { controller.autoBackup.getConfig() }
        controller.refreshSettingsSummariesAsync()
        return next
    }

    fun performImmediateBackup(silent: Boolean) {
        if (backingUp || importing || !controller.unlocked) return
        val captureEpoch = controller.sessionEpoch
        backingUp = true
        scope.launch {
            try {
                val res = controller.runManualAutoBackupNow()
                if (!controller.unlocked || controller.sessionEpoch != captureEpoch) return@launch
                val latest = reloadConfig()
                if (!silent) {
                    when (res) {
                        is AutoBackupResult.Written -> controller.showAlert(
                            "Backup Complete",
                            "Encrypted backup saved to ${AutoBackupManager.formatSafDirectoryName(latest.directoryUri)}."
                        )
                        is AutoBackupResult.Failed -> controller.showAlert("Auto Backup Failed", res.error)
                        is AutoBackupResult.Skipped -> controller.showToast("Backup skipped because the vault changed; please try again.")
                    }
                }
            } finally {
                backingUp = false
            }
        }
    }

    fun handleSelectFolder(enableAfterPick: Boolean = false) {
        if (backingUp || importing || !controller.unlocked) return
        pendingEnableAfterFolder = enableAfterPick
        pendingDirRequestId = controller.requestBackupDirectory("auto_backup_folder")
    }

    fun toggleAutoBackup(next: Boolean) {
        if (backingUp || importing) return
        if (!next) {
            scope.launch {
                withContext(Dispatchers.IO) { controller.autoBackup.setEnabled(false) }
                reloadConfig()
            }
            return
        }
        val current = config
        if (current.directoryUri.isNullOrEmpty()) {
            handleSelectFolder(enableAfterPick = true)
            return
        }
        val hasVaultPw = !controller.vault?.autoBackupPassphrase.isNullOrEmpty() || current.hasPassword
        if (!hasVaultPw) {
            pendingEnableAfterPw = true
            pwInput = ""
            pwConfirm = ""
            showPasswordModal = true
            return
        }
        scope.launch {
            withContext(Dispatchers.IO) { controller.autoBackup.setEnabled(true) }
            reloadConfig()
            performImmediateBackup(silent = true)
        }
    }

    fun handleSaveAutoBackupPassword() {
        if (!PasswordStrength.isValidNewBackupPassphrase(pwInput)) {
            controller.showAlert("Weak Backup Passphrase", PasswordStrength.BACKUP_PASSPHRASE_GUIDANCE)
            return
        }
        if (pwInput != pwConfirm) {
            controller.showAlert("Passwords Don't Match", "Please make sure both passwords match.")
            return
        }
        val pwSnapshot = pwInput
        val shouldEnable = pendingEnableAfterPw
        pendingEnableAfterPw = false
        pwInput = ""
        pwConfirm = ""
        showPw = false
        showPasswordModal = false
        scope.launch {
            val saveRes = controller.mutateVault { latest ->
                latest.copy(autoBackupPassphrase = pwSnapshot)
            }
            saveRes.onSuccess {
                withContext(Dispatchers.IO) {
                    controller.autoBackup.updatePassphraseConfiguredStatus(true)
                    if (shouldEnable) {
                        controller.autoBackup.setEnabled(true)
                    }
                }
                val updated = reloadConfig()
                if (updated.enabled && !updated.directoryUri.isNullOrEmpty()) {
                    performImmediateBackup(silent = false)
                }
            }.onFailure { e ->
                controller.showAlert("Error", e.message ?: "Unable to save backup passphrase")
            }
        }
    }

    LaunchedEffect(controller.dirResultEvent) {
        val ev = controller.dirResultEvent ?: return@LaunchedEffect
        if (ev.purposeTag != "auto_backup_folder" || (pendingDirRequestId != 0L && ev.requestId != pendingDirRequestId)) {
            return@LaunchedEffect
        }
        pendingDirRequestId = 0L
        val enableAfter = pendingEnableAfterFolder
        pendingEnableAfterFolder = false
        controller.submitAutoBackupDirectorySelection(ev, enableAfter)
    }

    LaunchedEffect(controller.qrResultEvent) {
        val ev = controller.qrResultEvent ?: return@LaunchedEffect
        if (ev.targetTag != "google_auth" || (pendingQrRequestId != 0L && ev.requestId != pendingQrRequestId)) {
            return@LaunchedEffect
        }
        pendingQrRequestId = 0L
        controller.submitGoogleAuthImport(ev, controller.activeWorkspace)
    }

    LaunchedEffect(controller.docResultEvent) {
        val ev = controller.docResultEvent ?: return@LaunchedEffect
        if (ev.purposeTag !in setOf("auth_file", "csv") ||
            (pendingDocRequestId != 0L && ev.requestId != pendingDocRequestId)
        ) {
            return@LaunchedEffect
        }
        pendingDocRequestId = 0L
        controller.submitBackupDocumentImport(ev, controller.activeWorkspace)
    }

    fun handleImportGoogleAuth() {
        if (importing || backingUp || !controller.unlocked) return
        pendingQrRequestId = controller.requestQrScan("google_auth")
    }

    fun handleImportAuthenticatorFile() {
        if (importing || backingUp || !controller.unlocked) return
        pendingDocRequestId = controller.requestImportDocument("auth_file")
    }

    fun handleImportCsv() {
        if (importing || backingUp || !controller.unlocked) return
        pendingDocRequestId = controller.requestImportDocument("csv")
    }

    val cleanupPending = controller.legacyPassphraseCleanupPending || config.legacyPassphraseCleanupPending
    val baseBackupSubtitle = when {
        backingUp -> "Writing encrypted backup..."
        config.lastError != null && config.lastBackupAt > 0L ->
            "Last backup: ${DateFormat.getDateTimeInstance().format(Date(config.lastBackupAt))} • Pending changes failed: ${config.lastError}"
        config.lastError != null -> "Error: ${config.lastError}"
        config.lastBackupAt == 0L -> "No automatic backup taken yet"
        config.pendingChange || config.unstagedChanges ->
            "Last backup: ${DateFormat.getDateTimeInstance().format(Date(config.lastBackupAt))} • Newer changes pending"
        else -> "Last backup: ${DateFormat.getDateTimeInstance().format(Date(config.lastBackupAt))}"
    }
    val lastBackupSubtitle = if (cleanupPending && !backingUp) {
        "$baseBackupSubtitle • Legacy passphrase cleanup pending"
    } else {
        baseBackupSubtitle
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
                title = "Backup & Restore",
                titleSizeSp = 24,
                backIconSize = 24.dp,
                onBack = { if (!importing && !backingUp) controller.popBack() }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp)
        ) {
            SectionHeaderText("Auto Backup", color = colors.primary, modifier = Modifier.padding(top = 4.dp))
            GroupedCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 15.dp, horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SettingsIconBadge(
                        icon = "sync-outline",
                        tint = Color(0xFF6366F1),
                        size = 38.dp,
                        iconSize = 18.dp,
                        cornerRadius = 12.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Automatic Backup", color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Save encrypted .vxb backups to a folder automatically",
                            color = colors.mutedText,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    VaultToggleSwitch(
                        checked = config.enabled,
                        onCheckedChange = { toggleAutoBackup(it) },
                        accessibilityLabel = "Automatic Backup"
                    )
                }

                AnimatedVisibility(
                    visible = config.enabled,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column {
                        VaultDivider()
                        BackupNavRow(
                            icon = "folder-open-outline",
                            tint = Color(0xFF6366F1),
                            title = "Backup Folder",
                            subtitle = AutoBackupManager.formatSafDirectoryName(config.directoryUri),
                            subtitleColor = if (config.directoryUri != null) colors.primary else colors.mutedText,
                            onClick = { handleSelectFolder() }
                        )
                        VaultDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !importing && !backingUp) { showFrequencyModal = true }
                                .padding(vertical = 15.dp, horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SettingsIconBadge(
                                icon = "time-outline",
                                tint = Color(0xFF6366F1),
                                size = 38.dp,
                                iconSize = 18.dp,
                                cornerRadius = 12.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Backup Schedule", color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text("When automatic backups run", color = colors.mutedText, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(config.frequency.label, color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                IonIcon("chevron-forward", 16.dp, colors.mutedText)
                            }
                        }
                        VaultDivider()
                        BackupNavRow(
                            icon = "key-outline",
                            tint = Color(0xFF6366F1),
                            title = "Backup Password",
                            subtitle = if (config.hasPassword) "Configured (tap to update)" else "Required to encrypt auto-backups",
                            onClick = {
                                if (!importing && !backingUp) {
                                    pendingEnableAfterPw = false
                                    pwInput = ""
                                    pwConfirm = ""
                                    showPasswordModal = true
                                }
                            }
                        )
                        VaultDivider()
                        BackupNavRow(
                            icon = "cloud-done-outline",
                            tint = Color(0xFF10B981),
                            title = if (backingUp) "Backing Up..." else "Back Up Now",
                            subtitle = lastBackupSubtitle,
                            subtitleColor = if (config.lastError != null) Color(0xFFEF4444) else colors.mutedText,
                            onClick = {
                                if (!backingUp) {
                                    when {
                                        config.directoryUri.isNullOrEmpty() -> controller.showAlert("Folder Required", "Please select a backup folder first.")
                                        !config.hasPassword -> {
                                            pendingEnableAfterPw = false
                                            pwInput = ""
                                            pwConfirm = ""
                                            showPasswordModal = true
                                        }
                                        else -> performImmediateBackup(silent = false)
                                    }
                                }
                            }
                        )
                    }
                }
            }

            SectionHeaderText("Manual Backup", color = colors.primary, modifier = Modifier.padding(top = 20.dp))
            SegmentedListGroup {
                SegmentedCardContainer(index = 0, count = 3) {
                    BackupNavRow(
                        icon = "download-outline",
                        tint = colors.primary,
                        title = "Export Backup",
                        subtitle = "Save encrypted .vxb backup file",
                        onClick = { if (!importing && !backingUp) controller.navigate(VaultRoute.Export) }
                    )
                }
                SegmentedCardContainer(index = 1, count = 3) {
                    BackupNavRow(
                        icon = "cloud-upload-outline",
                        tint = colors.primary,
                        title = "Import Backup",
                        subtitle = "Restore vault items from a .vxb file",
                        onClick = { if (!importing && !backingUp) controller.navigate(VaultRoute.Import) }
                    )
                }
                SegmentedCardContainer(index = 2, count = 3) {
                    BackupNavRow(
                        icon = "document-outline",
                        tint = Color(0xFFF59E0B),
                        title = "Import Passwords (CSV)",
                        subtitle = "Chrome, Edge, or Bitwarden CSV export",
                        onClick = { handleImportCsv() }
                    )
                }
            }

            SectionHeaderText("Import 2FA Accounts", color = colors.primary, modifier = Modifier.padding(top = 20.dp))
            SegmentedListGroup {
                SegmentedCardContainer(index = 0, count = 2) {
                    BackupNavRow(
                        icon = "qr-code-outline",
                        tint = Color(0xFF10B981),
                        title = "Google Authenticator (QR)",
                        subtitle = "Scan export QR to move 2FA at once",
                        onClick = { handleImportGoogleAuth() }
                    )
                }
                SegmentedCardContainer(index = 1, count = 2) {
                    BackupNavRow(
                        icon = "document-text-outline",
                        tint = Color(0xFF10B981),
                        title = "Authenticator File (JSON / TXT)",
                        subtitle = "Import from Aegis, 2FAS, or Ente Auth",
                        onClick = { handleImportAuthenticatorFile() }
                    )
                }
            }
        }
    }

    if (showFrequencyModal) {
        VaultDialog(onDismissRequest = { showFrequencyModal = false }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showFrequencyModal = false }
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
                    Text("Backup Schedule", color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Choose when automatic backups are created", color = colors.mutedText, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
                    AutoBackupFrequency.entries.forEach { freq ->
                        val isSel = config.frequency == freq
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSel) colors.primary.copy(alpha = 0.094f) else Color.Transparent)
                                .border(1.dp, if (isSel) colors.primary else Color.Transparent, RoundedCornerShape(12.dp))
                                .clickable {
                                    showFrequencyModal = false
                                    scope.launch {
                                        withContext(Dispatchers.IO) { controller.autoBackup.setFrequency(freq) }
                                        reloadConfig()
                                    }
                                }
                                .padding(vertical = 12.dp, horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(freq.label, color = if (isSel) colors.primary else colors.text, fontSize = 14.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium)
                                Text(freq.sub, color = colors.mutedText, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                            if (isSel) IonIcon("checkmark-circle", 20.dp, colors.primary)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .border(1.dp, colors.dullCardBorder, RoundedCornerShape(999.dp))
                            .clickable { showFrequencyModal = false }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Cancel", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (showPasswordModal) {
        VaultDialog(
            onDismissRequest = {
                pendingEnableAfterPw = false
                showPw = false
                showPasswordModal = false
            }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .imePadding()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(colors.dullCardBg)
                        .border(1.dp, colors.dullCardBorder, RoundedCornerShape(26.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    Text("Auto-Backup Password", color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Used to encrypt your automatic .vxb backups. Remember this password to restore on another device.",
                        color = colors.mutedText,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                    )
                    Text(
                        text = "Generate strong backup passphrase",
                        color = colors.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                pwInput = PasswordStrength.generateBackupPassphrase()
                                pwConfirm = pwInput
                                showPw = true
                            }
                            .padding(horizontal = 6.dp, vertical = 12.dp)
                    )
                    VaultTextField(
                        value = pwInput,
                        onValueChange = { pwInput = it },
                        placeholder = "Backup password (min 15 chars)",
                        isPassword = true,
                        passwordVisible = showPw,
                        onTogglePassword = { showPw = !showPw },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Password
                        ),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    VaultTextField(
                        value = pwConfirm,
                        onValueChange = { pwConfirm = it },
                        placeholder = "Confirm backup password",
                        isPassword = true,
                        passwordVisible = showPw,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Password
                        ),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .border(1.dp, colors.dullCardBorder, RoundedCornerShape(999.dp))
                                .clickable {
                                    pendingEnableAfterPw = false
                                    showPw = false
                                    showPasswordModal = false
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Cancel", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.primary)
                                .clickable { handleSaveAutoBackupPassword() }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Save", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupNavRow(
    icon: String,
    tint: Color,
    title: String,
    subtitle: String,
    subtitleColor: Color? = null,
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
            Text(
                subtitle,
                color = subtitleColor ?: colors.mutedText,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        IonIcon("chevron-forward", 18.dp, colors.mutedText)
    }
}
