package com.chiranth7.vaultx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.VaultRepository
import com.chiranth7.vaultx.ui.DocumentPickResultEvent
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.AlertType
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.VaultHeaderRow
import com.chiranth7.vaultx.ui.components.VaultTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
fun ImportScreen(controller: VaultAppController) {
    val colors = LocalVaultTheme.current.colors
    val scope = rememberCoroutineScope()

    var selectedFileName by remember { mutableStateOf<String?>(null) }
    var selectedFileContent by remember { mutableStateOf<String?>(null) }
    var backupPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var hasPreRestoreSnapshot by remember { mutableStateOf(false) }
    var pendingDocRequestId by rememberSaveable { mutableLongStateOf(0L) }

    BackHandler(enabled = busy) {}

    LaunchedEffect(Unit) {
        hasPreRestoreSnapshot = withContext(Dispatchers.IO) { controller.repo.preRestoreSnapshotExists() }
    }

    LaunchedEffect(controller.docResultEvent) {
        val ev = controller.docResultEvent ?: return@LaunchedEffect
        if (ev.purposeTag != "import_backup" || (pendingDocRequestId != 0L && ev.requestId != pendingDocRequestId)) {
            return@LaunchedEffect
        }
        controller.consumeDocumentResult(ev.requestId)
        pendingDocRequestId = 0L
        if (!controller.unlocked || controller.sessionEpoch != ev.sessionEpoch) return@LaunchedEffect
        when (ev) {
            is DocumentPickResultEvent.Success -> {
                selectedFileName = ev.fileName
                selectedFileContent = ev.content
                controller.showAlert("File Selected", ev.fileName)
            }
            is DocumentPickResultEvent.Error -> {
                controller.showAlert("Error", ev.message)
            }
            is DocumentPickResultEvent.Cancelled -> Unit
        }
    }

    fun handleUndoLastRestore() {
        val vk = controller.vaultKey
        val currentVault = controller.vault
        if (busy || !controller.unlocked || vk == null || currentVault == null) return
        val captureEpoch = controller.sessionEpoch
        busy = true
        scope.launch {
            val previewRes = withContext(Dispatchers.IO) {
                runCatching { controller.repo.peekPreRestoreSnapshot(vk) }
            }
            if (!controller.unlocked || controller.sessionEpoch != captureEpoch) return@launch
            busy = false
            previewRes.onSuccess { snapshot ->
                val message = buildString {
                    append("Pre-restore snapshot: ${snapshot.passwords.size} passwords, ${snapshot.cards.size} wallet cards.\n")
                    append("Current vault: ${currentVault.passwords.size} passwords, ${currentVault.cards.size} wallet cards.\n\n")
                    append("Any passwords, notes, or cards added or edited after your last restore will be permanently lost and replaced by the snapshot.")
                }
                controller.showAlert(
                    title = "Undo Last Restore?",
                    message = message,
                    cancelText = "Cancel",
                    confirmText = "Undo Restore",
                    type = AlertType.DESTRUCTIVE,
                    onConfirm = {
                        val captureEpoch = controller.sessionEpoch
                        busy = true
                        scope.launch {
                            val res = controller.undoLastRestore()
                            busy = false
                            res.onSuccess { restored ->
                                hasPreRestoreSnapshot = withContext(Dispatchers.IO) { controller.repo.preRestoreSnapshotExists() }
                                if (!controller.unlocked || controller.sessionEpoch != captureEpoch) return@onSuccess
                                if (controller.activeWorkspace !in restored.getEffectiveWorkspaces()) {
                                    controller.updateActiveWorkspace("Personal")
                                }
                                controller.showToast("Previous vault restored")
                                controller.replace(VaultRoute.Dashboard)
                            }.onFailure { e ->
                                if (e !is com.chiranth7.vaultx.ui.VaultLockedDuringMutationException &&
                                    controller.unlocked &&
                                    controller.sessionEpoch == captureEpoch
                                ) {
                                    controller.showAlert("Undo Failed", e.message ?: "Unable to restore snapshot")
                                }
                            }
                        }
                    }
                )
            }.onFailure { e ->
                hasPreRestoreSnapshot = withContext(Dispatchers.IO) { controller.repo.preRestoreSnapshotExists() }
                controller.showAlert("Undo Unavailable", e.message ?: "Unable to read pre-restore snapshot")
            }
        }
    }

    fun pickFile() {
        if (busy || !controller.unlocked) return
        pendingDocRequestId = controller.requestImportDocument("import_backup")
    }

    fun commitRestore(payload: com.chiranth7.vaultx.core.BackupPayload, currentVk: String) {
        if (!controller.unlocked) {
            controller.showAlert("Error", "Not logged in. Please unlock your vault first.")
            controller.replace(VaultRoute.Login)
            return
        }
        val captureEpoch = controller.sessionEpoch
        busy = true
        scope.launch {
            val res = controller.restoreBackup(payload)
            busy = false
            res.onSuccess { updated ->
                backupPassword = ""
                showPassword = false
                selectedFileName = null
                selectedFileContent = null
                hasPreRestoreSnapshot = withContext(Dispatchers.IO) { controller.repo.preRestoreSnapshotExists() }
                if (!controller.unlocked || controller.sessionEpoch != captureEpoch) return@onSuccess
                if (controller.activeWorkspace !in updated.getEffectiveWorkspaces()) {
                    controller.updateActiveWorkspace("Personal")
                }
                controller.showAlert(
                    "Restore Complete!",
                    "Restored ${updated.passwords.size} passwords and ${updated.cards.size} wallet cards. You can undo this restore from Import Backup if needed.",
                    onConfirm = { controller.replace(VaultRoute.Dashboard) }
                )
            }.onFailure { e ->
                if (e !is com.chiranth7.vaultx.ui.VaultLockedDuringMutationException &&
                    controller.unlocked &&
                    controller.sessionEpoch == captureEpoch
                ) {
                    controller.showAlert(
                        "Restore Failed",
                        e.message ?: "Unable to write restored vault"
                    )
                }
            }
        }
    }

    fun executeRestore(raw: String, passwordSnapshot: String, legacyUnverified: Boolean) {
        val currentVk = controller.vaultKey
        if (!controller.unlocked || currentVk == null) {
            controller.showAlert("Error", "Not logged in. Please unlock your vault first.")
            controller.replace(VaultRoute.Login)
            return
        }
        val captureEpoch = controller.sessionEpoch
        busy = true
        scope.launch {
            val backupResult = withContext(Dispatchers.IO) {
                runCatching {
                    VaultRepository.decryptBackupData(raw, passwordSnapshot, allowUnverifiedLegacy = legacyUnverified)
                }
            }
            if (!controller.unlocked || controller.sessionEpoch != captureEpoch || controller.vaultKey != currentVk) {
                busy = false
                return@launch
            }
            val payload = backupResult.getOrElse { e ->
                busy = false
                controller.showAlert(
                    "Incorrect Backup Password",
                    e.message ?: "The backup password you entered is incorrect or the backup is corrupted"
                )
                return@launch
            }

            val localVaultRes = withContext(Dispatchers.IO) {
                runCatching { controller.repo.decryptVaultWithKey(currentVk) }
            }
            if (!controller.unlocked || controller.sessionEpoch != captureEpoch || controller.vaultKey != currentVk) {
                busy = false
                return@launch
            }
            busy = false
            localVaultRes.onSuccess { currentVault ->
                val title = if (legacyUnverified) "Unverified Legacy Backup" else "Replace Current Vault?"
                val emptyWarning = if (payload.passwords.isEmpty() && payload.cards.isEmpty()) {
                    "\n\nWarning: This backup contains 0 passwords and 0 cards."
                } else {
                    ""
                }
                val legacyNote = if (legacyUnverified) {
                    "This older backup does not include an integrity check (HMAC) to detect tampering. Only restore it if you trust the source file.\n\n"
                } else {
                    ""
                }
                val msg = buildString {
                    append(legacyNote)
                    append("Incoming backup: ${payload.passwords.size} passwords, ${payload.cards.size} wallet cards.\n")
                    append("Current vault: ${currentVault.passwords.size} passwords, ${currentVault.cards.size} wallet cards.\n\n")
                    append("Your current entries will be replaced after an encrypted pre-restore snapshot is saved.")
                    append(emptyWarning)
                }
                controller.showAlert(
                    title = title,
                    message = msg,
                    cancelText = "Cancel",
                    confirmText = "Replace Vault",
                    type = AlertType.DESTRUCTIVE,
                    onConfirm = { commitRestore(payload, currentVk) }
                )
            }.onFailure { e ->
                controller.showAlert(
                    "Local Vault Error",
                    "Backup decrypted cleanly, but your current local vault could not be read (${e.message ?: "read error"})."
                )
            }
        }
    }

    fun handleImport() {
        val raw = selectedFileContent
        if (raw == null) {
            controller.showAlert("No File Selected", "Please select a backup file first")
            return
        }
        if (backupPassword.isEmpty()) {
            controller.showAlert("Password Required", "Enter your backup password")
            return
        }
        val vk = controller.vaultKey
        if (!controller.unlocked || vk == null) {
            controller.showAlert("Error", "Not logged in. Please unlock your vault first.")
            controller.replace(VaultRoute.Login)
            return
        }

        if (busy) return
        val passwordSnapshot = backupPassword
        val captureEpoch = controller.sessionEpoch
        busy = true
        scope.launch {
            val headerParse = withContext(Dispatchers.Default) {
                val jsonObj = runCatching { JSONObject(raw) }.getOrNull()
                val version = jsonObj?.optString("version", "").orEmpty()
                val hmac = jsonObj?.optString("hmac", "").orEmpty()
                Triple(jsonObj != null && version.isNotEmpty(), version, hmac)
            }
            if (!controller.unlocked || controller.sessionEpoch != captureEpoch || controller.vaultKey != vk) {
                return@launch
            }
            busy = false
            val (validJson, version, hmac) = headerParse
            if (!validJson) {
                controller.showAlert("Invalid Backup", "This file is not a valid VaultX backup")
                return@launch
            }
            if (version !in setOf("2.0", "2.1", "2.2")) {
                controller.showAlert("Old Backup Format", "This backup format is no longer supported. Please create a new backup.")
                return@launch
            }
            if ((version == "2.2" || version == "2.1") && hmac.isEmpty()) {
                controller.showAlert("Corrupted Backup", "This backup is missing its integrity signature (HMAC).")
                return@launch
            }

            if (hmac.isEmpty()) {
                controller.showAlert(
                    title = "Unverified Legacy Backup",
                    message = "VaultX cannot verify this backup's integrity. Continue only if you trust the source file.",
                    cancelText = "Cancel",
                    confirmText = "Inspect Legacy Backup",
                    onConfirm = { executeRestore(raw, passwordSnapshot, legacyUnverified = true) }
                )
            } else {
                executeRestore(raw, passwordSnapshot, legacyUnverified = false)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .padding(bottom = 24.dp)
    ) {
        VaultHeaderRow(title = "Import Backup", onBack = { if (!busy) controller.popBack() })

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.card)
                .border(1.dp, colors.border, RoundedCornerShape(20.dp))
                .padding(16.dp)
        ) {
            Text(
                text = "Select Backup File",
                color = colors.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.inputBg)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .clickable { pickFile() }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IonIcon("document-outline", 24.dp, colors.text)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (selectedFileName != null) "File selected ✓" else "Choose backup file",
                        color = colors.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = selectedFileName ?: "Supports .vxb and .vxb.bak backups",
                        color = colors.mutedText,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            Text(
                text = "Backup Password",
                color = colors.mutedText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            VaultTextField(
                value = backupPassword,
                onValueChange = { backupPassword = it },
                placeholder = "Enter backup password",
                isPassword = true,
                passwordVisible = showPassword,
                onTogglePassword = { showPassword = !showPassword },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Password
                ),
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Text(
                text = "Backup password is case-sensitive",
                color = colors.mutedText,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (busy) 0.6f else 1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.primary)
                    .clickable(enabled = !busy) { handleImport() }
                    .padding(16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IonIcon("cloud-upload-outline", 20.dp, Color.White)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (busy) "Restoring..." else "Restore Backup",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (hasPreRestoreSnapshot) {
            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.card)
                    .border(1.dp, colors.border, RoundedCornerShape(20.dp))
                    .padding(16.dp)
            ) {
                Text(
                    text = "Pre-Restore Snapshot Available",
                    color = colors.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Restore your vault back to the state saved before your last backup import.",
                    color = colors.mutedText,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (busy) 0.6f else 1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.inputBg)
                        .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                        .clickable(enabled = !busy) { handleUndoLastRestore() }
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IonIcon("arrow-undo-outline", 18.dp, colors.text)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Undo Last Restore",
                        color = colors.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
