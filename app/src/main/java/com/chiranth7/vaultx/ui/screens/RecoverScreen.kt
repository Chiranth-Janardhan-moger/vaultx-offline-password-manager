package com.chiranth7.vaultx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.AuthEngine
import com.chiranth7.vaultx.core.AuthVerificationResult
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.VaultTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil

@Composable
fun RecoverScreen(controller: VaultAppController) {
    val colors = LocalVaultTheme.current.colors
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var questions by remember { mutableStateOf<List<String>?>(null) }
    val answers = remember { mutableStateListOf("") }
    var loading by remember { mutableStateOf(false) }

    BackHandler(enabled = loading) {}

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { controller.auth.loadRecoveryQuestions() }
        if (loaded.isNullOrEmpty()) {
            controller.showAlert(
                "Recovery not configured",
                "Please unlock using your password or biometric.",
                onConfirm = { controller.popBack() }
            )
        } else {
            answers.clear()
            repeat(loaded.size) { answers.add("") }
            questions = loaded
        }
    }

    fun recoverWithQuestions() {
        if (loading) return
        val qList = questions ?: return
        val isRecoveryKey = qList.firstOrNull() == AuthEngine.RECOVERY_KEY_PROMPT
        val hasEmpty = if (isRecoveryKey) {
            answers.firstOrNull().orEmpty().trim().isEmpty()
        } else {
            qList.indices.any { idx -> answers.getOrNull(idx).orEmpty().trim().isEmpty() }
        }
        if (hasEmpty) {
            controller.showAlert(
                "Required",
                when {
                    isRecoveryKey -> "Please enter your recovery key"
                    qList.size == 1 -> "Please answer the security question"
                    else -> "Please answer all security questions"
                }
            )
            return
        }
        val lockout = controller.auth.getLockoutState()
        val now = System.currentTimeMillis()
        if (lockout.lockedUntil > now) {
            val secs = ceil((lockout.lockedUntil - now) / 1000.0).toInt()
            controller.showAlert(
                "Account Locked",
                "Too many failed attempts. Please wait $secs seconds before trying again."
            )
            return
        }

        val submittedAnswers = if (isRecoveryKey) {
            listOf(answers.firstOrNull().orEmpty())
        } else {
            qList.indices.map { idx -> answers.getOrNull(idx).orEmpty() }
        }
        loading = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    when (val verification = controller.auth.verifyAndUnwrapWithRecovery(submittedAnswers)) {
                        is AuthVerificationResult.Success -> {
                            val vault = controller.repo.decryptVaultWithKey(verification.vaultKey)
                            runCatching { controller.repo.migrateToGcmIfLegacy(vault, verification.vaultKey) }
                            Triple<com.chiranth7.vaultx.core.VaultData?, String?, AuthVerificationResult>(
                                vault, verification.vaultKey, verification
                            )
                        }
                        else -> Triple(null, null, verification)
                    }
                }
            }
            loading = false
            res.onSuccess { (vault, vk, verification) ->
                if (verification is AuthVerificationResult.Success && vault != null && vk != null) {
                    answers.indices.forEach { answers[it] = "" }
                    controller.unlock(vault, vk)
                    if (controller.unlocked) {
                        controller.replace(VaultRoute.Dashboard)
                    }
                } else if (verification is AuthVerificationResult.LockedOut) {
                    controller.showAlert("Account Locked", verification.message)
                } else if (verification is AuthVerificationResult.Failed) {
                    controller.showAlert(
                        if (verification.lockedOutNow) "Account Locked" else "Incorrect Answer",
                        verification.message
                    )
                }
            }.onFailure { e ->
                val msg = e.message.orEmpty()
                if (msg.contains("malformed", ignoreCase = true) || msg.contains("utf-8", ignoreCase = true)) {
                    controller.showAlert(
                        "Recovery Error",
                        "Your answer is incorrect. Make sure to type it exactly as you set it up."
                    )
                } else {
                    controller.showAlert("Error", msg.ifEmpty { "Incorrect answer" })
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
            .padding(18.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.card)
                    .border(1.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                IonIcon(name = "help-circle", size = 20.dp, color = colors.text)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Recovery",
                color = colors.text,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp
            )
            Spacer(Modifier.height(6.dp))
            val isRecoveryKeyMode = questions?.firstOrNull() == com.chiranth7.vaultx.core.AuthEngine.RECOVERY_KEY_PROMPT
            Text(
                text = if (isRecoveryKeyMode) {
                    "Enter your 24-character recovery key to unlock."
                } else {
                    "Answer your security question to unlock."
                },
                color = colors.mutedText,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.card)
                .border(1.dp, colors.border, RoundedCornerShape(20.dp))
                .padding(14.dp)
        ) {
            val qList = questions
            if (!qList.isNullOrEmpty()) {
                val isKeyPrompt = qList[0] == com.chiranth7.vaultx.core.AuthEngine.RECOVERY_KEY_PROMPT
                if (isKeyPrompt) {
                    Text(
                        text = "Recovery Key",
                        color = colors.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    VaultTextField(
                        value = answers.getOrElse(0) { "" },
                        onValueChange = { if (answers.isNotEmpty()) answers[0] = it },
                        placeholder = "XXXX-XXXX-XXXX-XXXX-XXXX-XXXX",
                        sensitiveInput = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { recoverWithQuestions() }),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                } else {
                    qList.forEachIndexed { idx, questionText ->
                        val isLast = idx == qList.lastIndex
                        Text(
                            text = questionText,
                            color = colors.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        VaultTextField(
                            value = answers.getOrElse(idx) { "" },
                            onValueChange = { value ->
                                if (idx < answers.size) answers[idx] = value
                            },
                            placeholder = "Your answer",
                            sensitiveInput = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Password,
                                imeAction = if (isLast) ImeAction.Done else ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                                onDone = { recoverWithQuestions() }
                            ),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .alpha(if (loading) 0.6f else 1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.primary)
                    .clickable(enabled = !loading) { recoverWithQuestions() }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (loading) "Unlocking..." else "Unlock",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (loading) 0.5f else 1f)
                    .clickable(
                        enabled = !loading,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { controller.popBack() }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Back",
                    color = colors.mutedText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
