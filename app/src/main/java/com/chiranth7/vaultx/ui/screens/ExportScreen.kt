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
import com.chiranth7.vaultx.core.AutoBackupManager
import com.chiranth7.vaultx.core.PasswordStrength
import com.chiranth7.vaultx.core.VaultRepository
import com.chiranth7.vaultx.ui.ExportResultEvent
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.VaultDivider
import com.chiranth7.vaultx.ui.components.VaultHeaderRow
import com.chiranth7.vaultx.ui.components.VaultTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun ExportScreen(controller: VaultAppController) {
    val colors = LocalVaultTheme.current.colors
    val scope = rememberCoroutineScope()

    var backupPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pendingRequestId by rememberSaveable { mutableLongStateOf(0L) }
    var pendingFilename by rememberSaveable { mutableStateOf("") }

    BackHandler(enabled = busy) {}

    LaunchedEffect(controller.exportResultEvent) {
        val ev = controller.exportResultEvent ?: return@LaunchedEffect
        if (ev.requestId != pendingRequestId) return@LaunchedEffect
        controller.consumeExportResult(ev.requestId)
        pendingRequestId = 0L
        busy = false
        if (!controller.unlocked || controller.sessionEpoch != ev.sessionEpoch) return@LaunchedEffect
        when (ev) {
            is ExportResultEvent.Saved -> {
                withContext(Dispatchers.IO) {
                    controller.secureStore.setItem(
                        AutoBackupManager.KEY_LAST_BACKUP_DATE,
                        System.currentTimeMillis().toString()
                    )
                }
                backupPassword = ""
                confirmPassword = ""
                showPassword = false
                val savedName = pendingFilename.ifEmpty { "backup.vxb" }
                pendingFilename = ""
                controller.showAlert(
                    "Backup Complete!",
                    "Saved \"$savedName\". Keep your backup passphrase safe - you'll need it to restore."
                )
            }
            is ExportResultEvent.Cancelled -> {
                pendingFilename = ""
                controller.showToast("Backup save cancelled")
            }
            is ExportResultEvent.Error -> {
                pendingFilename = ""
                controller.showAlert("Export Failed", ev.message)
            }
        }
    }

    fun handleExport() {
        if (backupPassword.isEmpty()) {
            controller.showAlert("Backup Password Required", "Please enter a backup password to secure your export")
            return
        }
        if (!PasswordStrength.isValidNewBackupPassphrase(backupPassword)) {
            controller.showAlert("Weak Backup Passphrase", PasswordStrength.BACKUP_PASSPHRASE_GUIDANCE)
            return
        }
        if (backupPassword != confirmPassword) {
            controller.showAlert("Passwords Don't Match", "Please make sure both passwords match")
            return
        }
        val vk = controller.vaultKey
        if (busy) return
        if (!controller.unlocked || vk == null) {
            controller.showAlert("Error", "Not logged in. Please unlock your vault first.")
            controller.replace(VaultRoute.Login)
            return
        }

        val passwordSnapshot = backupPassword
        val captureEpoch = controller.sessionEpoch
        busy = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val data = controller.repo.decryptVaultWithKey(vk)
                    val encryptedJson = VaultRepository.encryptBackupData(
                        passwords = data.passwords,
                        cards = data.cards,
                        passphrase = passwordSnapshot,
                        customSpaces = data.customSpaces,
                        hideWorkSpace = data.hideWorkSpace,
                        workspaceCustomTags = data.backupWorkspaceCustomTags(),
                        workspaceDeletedCategories = data.backupWorkspaceDeletedCategories(),
                        categoryOverrides = data.categoryOverrides,
                        workspaceTagOrder = data.workspaceTagOrder
                    )
                    val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH-mm-ss", Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    val filename = "vaultx-backup-${sdf.format(Date())}.vxb"
                    filename to encryptedJson
                }
            }
            if (!controller.unlocked || controller.sessionEpoch != captureEpoch || controller.vaultKey != vk) {
                busy = false
                return@launch
            }
            res.onSuccess { (filename, content) ->
                pendingFilename = filename
                pendingRequestId = controller.requestExportBackup(filename, content)
            }.onFailure { e ->
                busy = false
                controller.showAlert("Export Failed", e.message ?: "Unable to create backup")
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
        VaultHeaderRow(title = "Export Backup", onBack = { if (!busy) controller.popBack() })

        // Info Card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.card)
                .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            IonIcon("shield-checkmark", 24.dp, colors.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Secure Backup",
                    color = colors.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                Text(
                    text = "Create an encrypted backup of all your passwords. You'll need your backup password to restore on any device.",
                    color = colors.mutedText,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
        }

        // Form Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.card)
                .border(1.dp, colors.border, RoundedCornerShape(20.dp))
                .padding(16.dp)
        ) {
            Text(
                text = "Backup Password",
                color = colors.mutedText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
            )
            Text(
                text = "Generate strong backup passphrase",
                color = colors.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .alpha(if (busy) 0.5f else 1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !busy) {
                        backupPassword = PasswordStrength.generateBackupPassphrase()
                        confirmPassword = backupPassword
                        showPassword = true
                    }
                    .padding(horizontal = 6.dp, vertical = 12.dp)
            )
            VaultTextField(
                value = backupPassword,
                onValueChange = { if (!busy) backupPassword = it },
                placeholder = "Create backup password (min 15 chars)",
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
                modifier = Modifier.padding(bottom = 12.dp)
            )

            Text(
                text = "Confirm Password",
                color = colors.mutedText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            VaultTextField(
                value = confirmPassword,
                onValueChange = { if (!busy) confirmPassword = it },
                placeholder = "Confirm backup password",
                isPassword = true,
                passwordVisible = showPassword,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Password
                )
            )

            Spacer(Modifier.height(16.dp))
            VaultDivider()
            Column(
                modifier = Modifier.padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                listOf(
                    "All passwords and wallet cards included",
                    "Backup passphrase encrypted (vault credentials excluded)",
                    "Restore on any device"
                ).forEach { feat ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IonIcon("checkmark-circle", 18.dp, Color(0xFF22C55E))
                        Text(feat, color = colors.mutedText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            VaultDivider()
            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (busy) 0.6f else 1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.primary)
                    .clickable(enabled = !busy) { handleExport() }
                    .padding(16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IonIcon("download-outline", 20.dp, Color.White)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (busy) "Creating Backup..." else "Create Backup",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}
