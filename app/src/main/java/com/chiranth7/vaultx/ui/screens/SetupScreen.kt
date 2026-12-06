package com.chiranth7.vaultx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.BuildConfig
import com.chiranth7.vaultx.core.AuthEngine
import com.chiranth7.vaultx.core.PasswordStrength
import com.chiranth7.vaultx.core.ValidationUtils
import com.chiranth7.vaultx.core.VaultCrypto
import com.chiranth7.vaultx.core.VaultMeta
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.VaultTextField
import com.chiranth7.vaultx.ui.components.VaultToggleSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SetupScreen(controller: VaultAppController) {
    val colors = LocalVaultTheme.current.colors
    val scope = rememberCoroutineScope()
    val draft = controller.setupDraft
    if (draft.generatedRecoveryKey.isEmpty()) {
        draft.generatedRecoveryKey = controller.auth.generateRecoveryKey()
    }

    var showPassword by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }

    var bioSupported by remember { mutableStateOf(false) }
    var enableBio by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }

    BackHandler(enabled = draft.step > 0) {
        if (!loading) draft.step--
    }

    LaunchedEffect(Unit) {
        val exists = withContext(Dispatchers.IO) { controller.repo.vaultExists() }
        if (exists) {
            controller.replace(VaultRoute.Login)
            return@LaunchedEffect
        }
        bioSupported = controller.host.hasBiometricHardware()
    }

    fun nextFromAccount() {
        val trimmedEmail = draft.email.trim()
        if (trimmedEmail.isEmpty()) {
            controller.showAlert("Email Required", "Please enter your email address")
            return
        }
        if (!ValidationUtils.isValidEmail(trimmedEmail)) {
            controller.showAlert("Invalid Email", "Please enter a valid email address")
            return
        }
        if (!PasswordStrength.isValidNewMasterPassword(draft.password)) {
            controller.showAlert("Weak Master Password", PasswordStrength.MASTER_PASSWORD_GUIDANCE)
            return
        }
        if (draft.password != draft.confirm) {
            controller.showAlert("Passwords Don't Match", "Passwords do not match")
            return
        }
        draft.step = 1
    }

    fun nextFromRecovery() {
        if (draft.enableRecoveryKey && !draft.recoveryKeySavedConfirmed) {
            controller.showAlert(
                "Confirm Recovery Key",
                "Please copy or write down your recovery key and check the confirmation box before continuing, or disable recovery."
            )
            return
        }
        draft.step = 2
    }

    fun completeVaultCreation(
        vaultKey: String,
        rawPassword: String,
        passwordSaltHex: String,
        passwordHash: String,
        cleanEmail: String,
        biometricCipher: javax.crypto.Cipher? = null
    ) {
        val savedRecoveryKey = draft.generatedRecoveryKey
        scope.launch {
            try {
                val created = withContext(Dispatchers.IO) {
                    controller.repo.createNewVault(
                        password = rawPassword,
                        vaultKey = vaultKey,
                        saltHex = passwordSaltHex,
                        email = cleanEmail,
                        precomputedHash = passwordHash
                    ) {
                        controller.auth.saveMeta(VaultMeta(email = cleanEmail, passwordHash = passwordHash, passwordSaltHex = passwordSaltHex))
                        controller.auth.savePasswordWrap(vaultKey, rawPassword, preserveWhitespace = true)
                        if (draft.enableRecoveryKey) {
                            controller.auth.saveRecoveryWrap(vaultKey, listOf(AuthEngine.RECOVERY_KEY_PROMPT), listOf(savedRecoveryKey))
                        }
                        if (biometricCipher != null) {
                            controller.secureStore.finishBiometricEncrypt(AuthEngine.KEY_BIO_KEY, vaultKey, biometricCipher)
                            controller.auth.setBiometricEnabled(true)
                        }
                    }
                }
                loading = false
                draft.reset()
                controller.prefs.setLastSeenVersionCode(BuildConfig.VERSION_CODE)
                controller.unlock(created, vaultKey)
                controller.replace(VaultRoute.Dashboard)
            } catch (e: Exception) {
                loading = false
                controller.showAlert("Error", e.message ?: "Failed to create VaultX")
            }
        }
    }

    fun finishSetup() {
        if (loading) return
        if (controller.repo.vaultExists()) {
            controller.replace(VaultRoute.Login)
            return
        }
        if (!PasswordStrength.isValidNewMasterPassword(draft.password)) {
            controller.showAlert("Weak Master Password", PasswordStrength.MASTER_PASSWORD_GUIDANCE)
            return
        }
        val rawPassword = draft.password
        loading = true
        scope.launch {
            try {
                val (vaultKey, saltHex, hash, cleanEmail) = withContext(Dispatchers.IO) {
                    val vk = controller.auth.generateVaultKey()
                    val sh = VaultCrypto.getRandomHex(16)
                    val ph = VaultCrypto.hashPassword(rawPassword, sh)
                    val ce = draft.email.trim().lowercase()
                    listOf(vk, sh, ph, ce)
                }

                if (enableBio && bioSupported) {
                    val encryptCipher = withContext(Dispatchers.IO) {
                        runCatching { controller.secureStore.prepareBiometricEncryptCipher() }.getOrNull()
                    }
                    if (encryptCipher == null) {
                        loading = false
                        controller.showAlert("Error", "Failed to setup biometric authentication")
                        return@launch
                    }
                    controller.host.authenticateWithBiometrics(
                        title = "Authenticate to enable biometric unlock",
                        subtitle = "Secure VaultX with your device biometrics",
                        cipher = encryptCipher,
                        onSuccess = { unlockedCipher ->
                            completeVaultCreation(vaultKey, rawPassword, saltHex, hash, cleanEmail, unlockedCipher)
                        },
                        onError = { msg, cancelledOrBusy ->
                            loading = false
                            if (!cancelledOrBusy) {
                                controller.showAlert(
                                    "Error",
                                    msg.ifEmpty { "Failed to setup biometric authentication" }
                                )
                            }
                        }
                    )
                } else {
                    completeVaultCreation(vaultKey, rawPassword, saltHex, hash, cleanEmail)
                }
            } catch (e: Exception) {
                loading = false
                controller.showAlert("Error", e.message ?: "Failed to create VaultX")
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(18.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Header
            Text(
                text = "SETUP",
                color = colors.mutedText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Create your secure VaultX",
                color = colors.text,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp
            )
            Row(
                modifier = Modifier.padding(top = 12.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                (0..2).forEach { i ->
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (i == draft.step) colors.primary else colors.border)
                    )
                }
            }

            // Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.card)
                    .border(1.dp, colors.border, RoundedCornerShape(20.dp))
                    .padding(14.dp)
            ) {
                when (draft.step) {
                    0 -> {
                        Text(
                            text = "Account Credentials",
                            color = colors.text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                        Text(
                            text = "Enter your email and master password. You will use this password to log in.",
                            color = colors.mutedText,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(bottom = 16.dp)
                        )

                        VaultTextField(
                            value = draft.email,
                            onValueChange = { draft.email = it },
                            placeholder = "Email address",
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next
                            ),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )

                        VaultTextField(
                            value = draft.password,
                            onValueChange = { draft.password = it },
                            placeholder = "Master Password (15+ characters)",
                            isPassword = true,
                            passwordVisible = showPassword,
                            onTogglePassword = { showPassword = !showPassword },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Next
                            ),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )

                        if (draft.password.isNotEmpty()) {
                            val strength = PasswordStrength.checkPasswordStrength(draft.password)
                            val strengthColor = Color(strength.colorHex)
                            val barProgress = (strength.score / 100f).coerceIn(0.08f, 1f)
                            Column(modifier = Modifier.padding(bottom = 10.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.border)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(barProgress)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(strengthColor)
                                    )
                                }
                                Text(
                                    text = if (PasswordStrength.isValidNewMasterPassword(draft.password)) {
                                        "Strength: ${strength.strength.label}"
                                    } else {
                                        "Minimum ${PasswordStrength.MIN_PASSPHRASE_LENGTH} chars • ${strength.feedback}"
                                    },
                                    color = colors.mutedText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }

                        VaultTextField(
                            value = draft.confirm,
                            onValueChange = { draft.confirm = it },
                            placeholder = "Confirm Master Password",
                            isPassword = true,
                            passwordVisible = showConfirm,
                            onTogglePassword = { showConfirm = !showConfirm },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { nextFromAccount() }),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.primary)
                                .clickable { nextFromAccount() }
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Next", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    1 -> {
                        Text(
                            text = "Recovery Key (Optional)",
                            color = colors.text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Text(
                            text = "Generate a random 24-character recovery key so you can regain access if you forget your master password.",
                            color = colors.mutedText,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Enable recovery key",
                                    color = colors.text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (draft.enableRecoveryKey) "Store this key offline in a safe place." else "Only your master password & biometrics can unlock.",
                                    color = colors.mutedText,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            VaultToggleSwitch(
                                checked = draft.enableRecoveryKey,
                                onCheckedChange = { draft.enableRecoveryKey = it },
                                accessibilityLabel = "Enable recovery key"
                            )
                        }

                        if (draft.enableRecoveryKey) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.inputBg)
                                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                                    .padding(14.dp)
                            ) {
                                Text(
                                    text = draft.generatedRecoveryKey,
                                    color = colors.text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(colors.inputBg)
                                        .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                        .clickable {
                                            controller.copySensitive(draft.generatedRecoveryKey, "Recovery key")
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Copy Key", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(colors.inputBg)
                                        .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                        .clickable {
                                            draft.generatedRecoveryKey = controller.auth.generateRecoveryKey()
                                            draft.recoveryKeySavedConfirmed = false
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Regenerate", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { draft.recoveryKeySavedConfirmed = !draft.recoveryKeySavedConfirmed }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                IonIcon(
                                    name = if (draft.recoveryKeySavedConfirmed) "checkbox" else "square-outline",
                                    size = 20.dp,
                                    color = if (draft.recoveryKeySavedConfirmed) colors.primary else colors.mutedText
                                )
                                Text(
                                    text = "I have saved this recovery key somewhere safe",
                                    color = colors.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFF59E0B).copy(alpha = 0.12f))
                                    .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = "Warning: Without a recovery key, forgetting your master password means permanent loss of access to this vault.",
                                    color = colors.text,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Back",
                                color = colors.mutedText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .alpha(if (loading) 0.5f else 1f)
                                    .clickable(
                                        enabled = !loading,
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { draft.step = 0 }
                                    .padding(10.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .widthIn(min = 140.dp)
                                    .alpha(if (loading) 0.6f else 1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.primary)
                                    .clickable(enabled = !loading) { nextFromRecovery() }
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (draft.enableRecoveryKey) "Next" else "Skip & Next",
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    else -> {
                        Text(
                            text = "Biometric Unlock",
                            color = colors.text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                        Text(
                            text = "You can enable fingerprint or biometric unlock for quick access.",
                            color = colors.mutedText,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Enable biometric unlock",
                                    color = colors.text,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (bioSupported) "Uses your device biometrics." else "Not available on this device.",
                                    color = colors.mutedText,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            VaultToggleSwitch(
                                checked = enableBio,
                                onCheckedChange = { enableBio = it },
                                enabled = bioSupported && !loading,
                                accessibilityLabel = "Enable biometric unlock"
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Back",
                                color = colors.mutedText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .alpha(if (loading) 0.5f else 1f)
                                    .clickable(
                                        enabled = !loading,
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { draft.step = 1 }
                                    .padding(10.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .widthIn(min = 140.dp)
                                    .alpha(if (loading) 0.6f else 1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.primary)
                                    .clickable(enabled = !loading) { finishSetup() }
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (loading) "Creating..." else "Create Vault",
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
