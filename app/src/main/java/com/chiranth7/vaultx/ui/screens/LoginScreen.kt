package com.chiranth7.vaultx.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.BuildConfig
import com.chiranth7.vaultx.core.AuthEngine
import com.chiranth7.vaultx.core.AuthVerificationResult
import com.chiranth7.vaultx.core.SecureKeyValueStore.BiometricCipherResult
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.WithIncognitoKeyboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.roundToInt

@Composable
fun LoginScreen(controller: VaultAppController) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val fieldInteraction = remember { MutableInteractionSource() }
    val isFieldFocused by fieldInteraction.collectIsFocusedAsState()

    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var canBio by remember { mutableStateOf(false) }
    var hasUnlockMethod by remember { mutableStateOf(true) }
    var recoveryActionLabel by remember { mutableStateOf<String?>(null) }
    var lockedUntil by remember { mutableLongStateOf(0L) }
    var bioInFlight by remember { mutableStateOf(false) }
    var pendingAutoBio by remember { mutableStateOf(false) }
    var bioInvalidatedThisSession by remember { mutableStateOf(false) }
    var passwordUnlockInFlight by remember { mutableStateOf(false) }

    val fadeAnim = remember { Animatable(0f) }
    val slideYAnim = remember { Animatable(18f) }
    val scaleAnim = remember { Animatable(0.95f) }
    val shakeAnim = remember { Animatable(0f) }

    // Gentle ambient pulse for the lock emblem
    val infiniteTransition = rememberInfiniteTransition(label = "lockHalo")
    val haloScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "haloScale"
    )
    val haloAlpha by infiniteTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "haloAlpha"
    )

    fun ensureNotLocked(): Boolean {
        val st = controller.auth.getLockoutState()
        lockedUntil = st.lockedUntil
        val now = System.currentTimeMillis()
        if (st.lockedUntil > now) {
            val secs = ceil((st.lockedUntil - now) / 1000.0).toInt()
            controller.showAlert(
                "Account Locked",
                "Too many failed attempts. Please wait $secs seconds before trying again."
            )
            return false
        }
        return true
    }

    fun triggerShake() {
        scope.launch {
            for (target in listOf(-12f, 12f, -8f, 8f, -3f, 0f)) {
                shakeAnim.animateTo(target, tween(45))
            }
        }
    }

    fun unlockWithVaultKey(vaultKey: String) {
        scope.launch {
            passwordUnlockInFlight = true
            try {
                val (data, selectOnLogin) = withContext(Dispatchers.IO) {
                    controller.auth.clearLockoutState()
                    val v = controller.repo.decryptVaultWithKey(vaultKey)
                    runCatching { controller.repo.migrateToGcmIfLegacy(v, vaultKey) }
                    val s = controller.auth.isSelectWorkspaceOnLoginEnabled()
                    v to s
                }
                controller.unlock(data, vaultKey)
                if (controller.unlocked) {
                    fadeAnim.animateTo(0f, tween(160))
                    val showWhatsNew = controller.prefs.shouldShowWhatsNew(BuildConfig.VERSION_CODE)
                    when {
                        showWhatsNew -> controller.replace(
                            VaultRoute.WhatsNew(fromLogin = true, selectWorkspaceAfter = selectOnLogin)
                        )
                        selectOnLogin -> controller.replace(VaultRoute.Spaces(fromLogin = true))
                        else -> controller.replace(VaultRoute.Dashboard)
                    }
                } else {
                    loading = false
                    scaleAnim.snapTo(1f)
                    fadeAnim.snapTo(1f)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                loading = false
                scaleAnim.snapTo(1f)
                fadeAnim.snapTo(1f)
                controller.showAlert("Error", e.message ?: "Unable to unlock vault")
            } finally {
                passwordUnlockInFlight = false
            }
        }
    }

    fun unlockByBio() {
        if (bioInFlight || loading) return
        if (!controller.isProcessForeground) {
            if (!bioInvalidatedThisSession) {
                pendingAutoBio = true
            }
            return
        }
        if (!ensureNotLocked()) return
        bioInFlight = true
        scope.launch {
            val inspectResult = withContext(Dispatchers.IO) {
                controller.secureStore.inspectAndPrepareBiometricDecryptCipher(AuthEngine.KEY_BIO_KEY)
            }
            if (!controller.isProcessForeground || controller.unlocked) {
                bioInFlight = false
                if (!controller.unlocked && !bioInvalidatedThisSession) {
                    pendingAutoBio = true
                }
                return@launch
            }
            when (inspectResult) {
                is BiometricCipherResult.Ready -> {
                    controller.host.authenticateWithBiometrics(
                        title = "Unlock VaultX",
                        subtitle = "Confirm biometrics to unlock your vault",
                        cipher = inspectResult.cipher,
                        onSuccess = { unlockedCipher ->
                            bioInFlight = false
                            loading = true
                            passwordUnlockInFlight = true
                            scope.launch {
                                val vk = withContext(Dispatchers.IO) {
                                    runCatching {
                                        controller.secureStore.finishBiometricDecrypt(
                                            inspectResult.ciphertextBytes,
                                            unlockedCipher
                                        )
                                    }.getOrNull()
                                }
                                if (vk != null) {
                                    unlockWithVaultKey(vk)
                                } else {
                                    passwordUnlockInFlight = false
                                    loading = false
                                    controller.showAlert(
                                        "Biometric Failed",
                                        "Biometric verification unsuccessful. Please try again or enter your master password."
                                    )
                                }
                            }
                        },
                        onError = { _, cancelledOrBusy ->
                            bioInFlight = false
                            if (!cancelledOrBusy && controller.isProcessForeground) {
                                controller.showAlert(
                                    "Biometric Failed",
                                    "Biometric verification unsuccessful. Please try again or enter your master password."
                                )
                            }
                        }
                    )
                }
                BiometricCipherResult.PermanentlyInvalidated -> {
                    bioInFlight = false
                    canBio = false
                    bioInvalidatedThisSession = true
                    pendingAutoBio = false
                    withContext(Dispatchers.IO) {
                        controller.onBiometricKeyInvalidated(
                            "Your device biometrics changed, so biometric unlock was reset."
                        )
                    }
                    controller.showAlert(
                        "Biometrics Reset",
                        "Your device biometric enrollment changed, so biometric unlock was cleared. Unlock with your master password to set up biometrics again."
                    )
                }
                BiometricCipherResult.LegacyUnauthenticated -> {
                    bioInFlight = false
                    canBio = false
                    bioInvalidatedThisSession = true
                    pendingAutoBio = false
                    withContext(Dispatchers.IO) {
                        controller.onBiometricKeyInvalidated(
                            "Legacy biometric key must be re-enrolled for hardware security."
                        )
                    }
                    controller.showAlert(
                        "Re-enroll Biometrics",
                        "Your legacy biometric key does not enforce hardware authentication and was cleared. Unlock with your master password to re-enable biometrics."
                    )
                }
                BiometricCipherResult.NotConfigured -> {
                    bioInFlight = false
                    canBio = false
                    bioInvalidatedThisSession = true
                    pendingAutoBio = false
                    withContext(Dispatchers.IO) {
                        if (controller.auth.isBiometricEnabled()) {
                            controller.onBiometricKeyInvalidated("Biometric unlock key missing.")
                        }
                    }
                    controller.showAlert(
                        "Biometric Unavailable",
                        "Biometric key could not be found. Please unlock using your master password."
                    )
                }
                BiometricCipherResult.Unavailable -> {
                    bioInFlight = false
                    bioInvalidatedThisSession = true
                    pendingAutoBio = false
                    controller.showAlert(
                        "Biometric Unavailable",
                        "Biometric hardware is temporarily unavailable. Please try again or unlock using your master password."
                    )
                }
            }
        }
    }

    fun handleUnlock() {
        if (!ensureNotLocked() || loading) return
        if (password.isEmpty()) {
            controller.showAlert("Password Required", "Please enter your master password to unlock your vault")
            return
        }
        loading = true
        passwordUnlockInFlight = true
        val entered = password
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { controller.auth.verifyAndUnwrapWithPassword(entered) }
            }
            result.onSuccess { outcome ->
                when (outcome) {
                    is AuthVerificationResult.Success -> {
                        password = ""
                        unlockWithVaultKey(outcome.vaultKey)
                    }
                    is AuthVerificationResult.LockedOut -> {
                        passwordUnlockInFlight = false
                        loading = false
                        lockedUntil = outcome.lockout.lockedUntil
                        password = ""
                        controller.showAlert("Account Locked", outcome.message)
                    }
                    is AuthVerificationResult.Failed -> {
                        passwordUnlockInFlight = false
                        loading = false
                        lockedUntil = outcome.lockout.lockedUntil
                        triggerShake()
                        password = ""
                        controller.showAlert(
                            if (outcome.lockedOutNow) "Account Locked" else "Incorrect Password",
                            if (outcome.lockedOutNow) outcome.message else "The password you entered is incorrect. Please try again."
                        )
                    }
                }
            }.onFailure {
                passwordUnlockInFlight = false
                loading = false
                password = ""
                controller.showAlert(
                    "Incorrect Password",
                    "The password you entered is incorrect. Please try again."
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        launch { fadeAnim.animateTo(1f, tween(380)) }
        launch { slideYAnim.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.8f)) }
        launch { scaleAnim.animateTo(1f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.78f)) }

        val startup = withContext(Dispatchers.IO) {
            if (!controller.repo.vaultExists()) return@withContext null
            val st = controller.auth.getLockoutState()
            val hasPw = controller.auth.hasPasswordUnlock()
            val rq = controller.auth.loadRecoveryQuestions()
            val bioEn = controller.auth.isBiometricEnabled()
            val bioAvail = bioEn && controller.host.hasBiometricHardware() && controller.secureStore.hasBiometricKeyEntry()
            Triple(st, Pair(hasPw, rq), bioAvail)
        }
        if (startup == null) {
            controller.replace(VaultRoute.Setup)
            return@LaunchedEffect
        }
        val (state, methodPair, biometricAvailable) = startup
        val (hasPw, recoveryQuestions) = methodPair
        lockedUntil = state.lockedUntil
        hasUnlockMethod = hasPw
        recoveryActionLabel = when {
            recoveryQuestions.isNullOrEmpty() -> null
            recoveryQuestions.firstOrNull() == AuthEngine.RECOVERY_KEY_PROMPT -> "Forgot password? Use recovery key"
            else -> "Forgot password? Use Recovery Questions"
        }
        canBio = biometricAvailable

        if (canBio) {
            if (controller.isProcessForeground) {
                delay(380)
                unlockByBio()
            } else {
                pendingAutoBio = true
            }
        } else {
            delay(280)
            runCatching { focusRequester.requestFocus() }
        }
    }

    var lockNowTickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lockedUntil) {
        lockNowTickMs = System.currentTimeMillis()
        while (lockedUntil > System.currentTimeMillis()) {
            delay(500)
            lockNowTickMs = System.currentTimeMillis()
        }
        lockNowTickMs = System.currentTimeMillis()
    }

    var wasBackgrounded by remember { mutableStateOf(false) }
    LaunchedEffect(controller.isProcessForeground, controller.foregroundTick, canBio, controller.unlocked) {
        if (!controller.isProcessForeground) {
            wasBackgrounded = true
            bioInFlight = false
            if (!passwordUnlockInFlight) {
                loading = false
                scaleAnim.snapTo(1f)
                fadeAnim.snapTo(1f)
            }
            if (canBio && !bioInvalidatedThisSession && !passwordUnlockInFlight) pendingAutoBio = true
        } else if (wasBackgrounded) {
            wasBackgrounded = false
            if (!controller.unlocked && !passwordUnlockInFlight) {
                loading = false
                scaleAnim.snapTo(1f)
                fadeAnim.snapTo(1f)
            }
            if (canBio && pendingAutoBio && !bioInvalidatedThisSession && !passwordUnlockInFlight) {
                pendingAutoBio = false
                bioInFlight = false
                delay(350)
                unlockByBio()
            }
        }
    }

    val fieldBorderColor by animateColorAsState(
        targetValue = when {
            isFieldFocused -> colors.primary.copy(alpha = 0.65f)
            password.isNotEmpty() -> colors.primary.copy(alpha = 0.35f)
            else -> colors.border
        },
        animationSpec = tween(220),
        label = "loginFieldBorder"
    )
    val fieldBgColor by animateColorAsState(
        targetValue = if (isFieldFocused) colors.card else colors.inputBg,
        animationSpec = tween(220),
        label = "loginFieldBg"
    )

    val unlockBtnInteraction = remember { MutableInteractionSource() }
    val unlockPressed by unlockBtnInteraction.collectIsPressedAsState()
    val unlockBtnScale by animateFloatAsState(
        targetValue = if (unlockPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "unlockBtnScale"
    )

    val bioBtnInteraction = remember { MutableInteractionSource() }
    val bioPressed by bioBtnInteraction.collectIsPressedAsState()
    val bioBtnScale by animateFloatAsState(
        targetValue = if (bioPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "bioBtnScale"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        colors.primary.copy(alpha = if (theme.resolvedDark) 0.08f else 0.055f),
                        colors.background,
                        colors.background
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 390.dp)
                    .alpha(fadeAnim.value)
                    .scale(scaleAnim.value)
                    .offset { IntOffset(shakeAnim.value.roundToInt(), slideYAnim.value.roundToInt()) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Soft Pulsing Emblem Halo + Rounded Lock Squircle (generous container prevents clip during halo/unlock anim)
                val lockPopScale by animateFloatAsState(
                    targetValue = if (loading) 1.05f else 1f,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
                    label = "lockPopScale"
                )
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp, bottom = 18.dp)
                        .size(116.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(98.dp)
                            .scale(haloScale)
                            .clip(RoundedCornerShape(32.dp))
                            .background(colors.primary.copy(alpha = haloAlpha))
                    )
                    Box(
                        modifier = Modifier
                            .size(82.dp)
                            .scale(lockPopScale)
                            .shadow(
                                elevation = if (theme.resolvedDark) 0.dp else 10.dp,
                                shape = RoundedCornerShape(26.dp),
                                ambientColor = colors.primary.copy(alpha = 0.28f),
                                spotColor = colors.primary.copy(alpha = 0.25f)
                            )
                            .clip(RoundedCornerShape(26.dp))
                            .background(colors.card)
                            .border(1.dp, colors.primary.copy(alpha = 0.18f), RoundedCornerShape(26.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        IonIcon(
                            name = if (loading) "lock-open" else "lock-closed",
                            size = 36.dp,
                            color = colors.primary
                        )
                    }
                }

                Text(
                    text = "VaultX",
                    color = colors.text,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                )

                Text(
                    text = "Enter master password to unlock",
                    color = colors.mutedText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp, bottom = 26.dp)
                )

                if (hasUnlockMethod) {
                    // Softer Elevated Card Surface for Unlock Form
                    val cardShape = RoundedCornerShape(28.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(
                                elevation = if (theme.resolvedDark) 0.dp else 8.dp,
                                shape = cardShape,
                                ambientColor = Color(0x140F172A),
                                spotColor = Color(0x100F172A)
                            )
                            .clip(cardShape)
                            .background(colors.card)
                            .then(
                                if (theme.showBorders || !theme.resolvedDark) {
                                    Modifier.border(colors.cardBorderWidth, colors.cardBorder, cardShape)
                                } else Modifier
                            )
                            .padding(20.dp)
                    ) {
                        // Soft Password Input Pill
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(fieldBgColor)
                                .border(
                                    width = if (isFieldFocused) 1.5.dp else 1.dp,
                                    color = fieldBorderColor,
                                    shape = RoundedCornerShape(18.dp)
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.padding(start = 16.dp, end = 4.dp)) {
                                IonIcon(
                                    name = "key-outline",
                                    size = 20.dp,
                                    color = if (isFieldFocused) colors.primary else colors.mutedText
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (password.isEmpty()) {
                                    Text("Master password", color = colors.mutedText, fontSize = 15.5.sp)
                                }
                                WithIncognitoKeyboard {
                                    BasicTextField(
                                        value = password,
                                        onValueChange = { password = it },
                                        singleLine = true,
                                        interactionSource = fieldInteraction,
                                        textStyle = TextStyle(color = colors.text, fontSize = 15.5.sp, fontWeight = FontWeight.Medium),
                                        cursorBrush = SolidColor(colors.primary),
                                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.None,
                                            autoCorrectEnabled = false,
                                            keyboardType = KeyboardType.Password,
                                            imeAction = ImeAction.Go
                                        ),
                                        keyboardActions = KeyboardActions(onGo = { handleUnlock() }),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequester)
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .semantics {
                                        contentDescription = if (showPassword) "Hide password" else "Show password"
                                        role = Role.Button
                                    }
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { showPassword = !showPassword },
                                contentAlignment = Alignment.Center
                            ) {
                                IonIcon(
                                    name = if (showPassword) "eye-off" else "eye",
                                    size = 19.dp,
                                    color = colors.mutedText
                                )
                            }
                        }

                        // Primary Soft Pill Unlock Button
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp)
                                .scale(unlockBtnScale)
                                .height(54.dp)
                                .shadow(
                                    elevation = if (theme.resolvedDark) 0.dp else 6.dp,
                                    shape = CircleShape,
                                    ambientColor = colors.primary.copy(alpha = 0.35f),
                                    spotColor = colors.primary.copy(alpha = 0.3f)
                                )
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(colors.primary, Color(0xFF2563EB))
                                    )
                                )
                                .alpha(if (loading) 0.78f else 1f)
                                .clickable(
                                    enabled = !loading,
                                    interactionSource = unlockBtnInteraction,
                                    indication = null
                                ) { handleUnlock() },
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedContent(
                                targetState = loading,
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                                label = "unlockButtonLabel"
                            ) { isBusy ->
                                Text(
                                    text = if (isBusy) "Unlocking..." else "Unlock Vault",
                                    color = Color.White,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                    }
                } else {
                    Text(
                        text = "Password unlock is unavailable. Your existing vault is still stored on this device.",
                        color = colors.mutedText,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 24.dp)
                    )
                }

                // Biometric Pill Button
                if (canBio) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .scale(bioBtnScale)
                            .height(50.dp)
                            .clip(CircleShape)
                            .background(colors.primary.copy(alpha = 0.1f))
                            .clickable(
                                enabled = !loading,
                                interactionSource = bioBtnInteraction,
                                indication = null
                            ) { unlockByBio() },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        IonIcon(name = "finger-print", size = 21.dp, color = colors.primary)
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = "Unlock with Biometrics",
                            color = colors.primary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                val recoveryLabel = recoveryActionLabel
                if (recoveryLabel != null) {
                    val isLockedNow = lockedUntil > lockNowTickMs
                    Box(
                        modifier = Modifier
                            .padding(top = 18.dp, bottom = 4.dp)
                            .alpha(if (isLockedNow) 0.5f else 1f)
                            .clip(CircleShape)
                            .clickable(
                                enabled = !isLockedNow,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (ensureNotLocked()) {
                                    controller.navigate(VaultRoute.Recover)
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = recoveryLabel,
                            color = colors.mutedText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
