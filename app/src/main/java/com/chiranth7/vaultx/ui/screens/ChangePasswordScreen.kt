package com.chiranth7.vaultx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.PasswordStrength
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.VaultHeaderRow
import com.chiranth7.vaultx.ui.components.VaultTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ChangePasswordScreen(controller: VaultAppController) {
    val colors = LocalVaultTheme.current.colors
    val scope = rememberCoroutineScope()

    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showCurrent by remember { mutableStateOf(false) }
    var showNew by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var pendingPopAfterSuccess by remember { mutableStateOf(false) }

    BackHandler(enabled = loading) {}

    LaunchedEffect(controller.currentAlert, pendingPopAfterSuccess, loading) {
        if (pendingPopAfterSuccess && !loading && controller.currentAlert == null) {
            pendingPopAfterSuccess = false
            controller.popBack()
        }
    }

    fun handleChangePassword() {
        if (loading) return
        if (currentPassword.isEmpty()) {
            controller.showAlert("Current Password Required", "Please enter your current master password")
            return
        }
        if (!PasswordStrength.isValidNewMasterPassword(newPassword)) {
            controller.showAlert("Weak New Password", PasswordStrength.MASTER_PASSWORD_GUIDANCE)
            return
        }
        if (newPassword != confirmPassword) {
            controller.showAlert("Passwords Don't Match", "New password and confirmation do not match")
            return
        }

        val currentSnapshot = currentPassword
        val newSnapshot = newPassword
        loading = true
        val startEpoch = controller.sessionEpoch
        controller.changeMasterPasswordAsync(currentSnapshot, newSnapshot) { outcome ->
            loading = false
            if (!controller.unlocked || controller.sessionEpoch != startEpoch) {
                currentPassword = ""
                newPassword = ""
                confirmPassword = ""
                if (outcome == VaultAppController.ChangePasswordOutcome.VaultLocked) {
                    controller.showAlert(
                        "Vault Locked",
                        "Too many failed current-password attempts. Please unlock your vault again."
                    )
                }
                return@changeMasterPasswordAsync
            }
            when (outcome) {
                VaultAppController.ChangePasswordOutcome.VaultLocked -> Unit
                VaultAppController.ChangePasswordOutcome.Success -> {
                    currentPassword = ""
                    newPassword = ""
                    confirmPassword = ""
                    pendingPopAfterSuccess = true
                    controller.showAlert(
                        "Success",
                        "Your master password has been changed successfully",
                        onConfirm = {
                            pendingPopAfterSuccess = false
                            if (controller.unlocked && controller.sessionEpoch == startEpoch) {
                                controller.popBack()
                            }
                        }
                    )
                }
                is VaultAppController.ChangePasswordOutcome.SaveFailed -> {
                    controller.showAlert("Error", outcome.message)
                }
                is VaultAppController.ChangePasswordOutcome.VerificationFailed -> {
                    currentPassword = ""
                    controller.showAlert("Incorrect Password", outcome.message)
                }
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
            .padding(18.dp)
    ) {
        VaultHeaderRow(
            title = "Change Master Password",
            onBack = { if (!loading) controller.popBack() }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.card)
                .border(1.dp, colors.border, RoundedCornerShape(20.dp))
                .padding(16.dp)
        ) {
            Text(
                text = "Current Password",
                color = colors.mutedText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
            )
            VaultTextField(
                value = currentPassword,
                onValueChange = { currentPassword = it },
                placeholder = "Enter current password",
                isPassword = true,
                passwordVisible = showCurrent,
                onTogglePassword = { showCurrent = !showCurrent },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Password
                ),
                modifier = Modifier.padding(bottom = 6.dp)
            )

            Text(
                text = "New Password",
                color = colors.mutedText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 10.dp, bottom = 6.dp)
            )
            VaultTextField(
                value = newPassword,
                onValueChange = { newPassword = it },
                placeholder = "Enter new password (15+ characters)",
                isPassword = true,
                passwordVisible = showNew,
                onTogglePassword = { showNew = !showNew },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Password
                ),
                modifier = Modifier.padding(bottom = 6.dp)
            )

            Text(
                text = "Confirm New Password",
                color = colors.mutedText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 10.dp, bottom = 6.dp)
            )
            VaultTextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it },
                placeholder = "Confirm new password",
                isPassword = true,
                passwordVisible = showConfirm,
                onTogglePassword = { showConfirm = !showConfirm },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Password
                ),
                modifier = Modifier.padding(bottom = 6.dp)
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
                    .alpha(if (loading) 0.6f else 1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.primary)
                    .clickable(enabled = !loading) { handleChangePassword() }
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (loading) "Changing..." else "Update Password",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
