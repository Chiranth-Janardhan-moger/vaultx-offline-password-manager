package com.chiranth7.vaultx

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultAppViewModel
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.AlertType
import com.chiranth7.vaultx.ui.components.CustomAlertDialog
import com.chiranth7.vaultx.ui.components.FloatingNavDock
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalBlockScreenshots
import com.chiranth7.vaultx.ui.components.LocalDialogVisibilityCallback
import com.chiranth7.vaultx.ui.components.LocalUserActivityCallback
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.LocalVaultToastState
import com.chiranth7.vaultx.ui.components.ToastOverlay
import com.chiranth7.vaultx.ui.components.VaultAlertData
import com.chiranth7.vaultx.ui.components.applyWindowTapjackingGuards
import com.chiranth7.vaultx.ui.components.buildVaultThemeState
import com.chiranth7.vaultx.ui.components.rememberFloatingDockScrollState
import com.chiranth7.vaultx.ui.screens.AddCardScreen
import com.chiranth7.vaultx.ui.screens.AddEditScreen
import com.chiranth7.vaultx.ui.screens.AppInfoScreen
import com.chiranth7.vaultx.ui.screens.BackupSettingsScreen
import com.chiranth7.vaultx.ui.screens.CardsScreen
import com.chiranth7.vaultx.ui.screens.ChangePasswordScreen
import com.chiranth7.vaultx.ui.screens.DashboardScreen
import com.chiranth7.vaultx.ui.screens.ExportScreen
import com.chiranth7.vaultx.ui.screens.GeneralSettingsScreen
import com.chiranth7.vaultx.ui.screens.GeneratorScreen
import com.chiranth7.vaultx.ui.screens.ImportScreen
import com.chiranth7.vaultx.ui.screens.LoginScreen
import com.chiranth7.vaultx.ui.screens.OnboardingScreen
import com.chiranth7.vaultx.ui.screens.PasswordHealthScreen
import com.chiranth7.vaultx.ui.screens.RecentlyDeletedScreen
import com.chiranth7.vaultx.ui.screens.RecoverScreen
import com.chiranth7.vaultx.ui.screens.SearchScreen
import com.chiranth7.vaultx.ui.screens.SecuritySettingsScreen
import com.chiranth7.vaultx.ui.screens.SettingsIndexScreen
import com.chiranth7.vaultx.ui.screens.SetupScreen
import com.chiranth7.vaultx.ui.screens.SpacesScreen
import com.chiranth7.vaultx.ui.screens.WhatsNewScreen
import javax.crypto.Cipher

class MainActivity : AppCompatActivity() {

    private val viewModel: VaultAppViewModel by viewModels()

    private val qrLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            viewModel.onQrActivityResult(result.resultCode, result.data)
        }

    private val openDocLauncher: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            viewModel.onOpenDocumentResult(uri)
        }

    private val createDocLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.vaultx.backup")) { uri ->
            viewModel.onCreateDocumentResult(uri)
        }

    private val openTreeLauncher: ActivityResultLauncher<Uri?> =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            viewModel.onOpenDocumentTreeResult(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.AppTheme)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(false)
        }
        applyWindowTapjackingGuards(window, blockScreenshots = true) {
            viewModel.controller?.showToast("Blocked obscured touch overlay")
        }
        viewModel.attachActivity(this)

        setContent {
            val activeController = viewModel.controller
            if (viewModel.isInitializing || activeController == null) {
                val dark = isSystemInDarkTheme()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (dark) Color(0xFF0B0E14) else Color(0xFFF6F7FB)),
                    contentAlignment = Alignment.Center
                ) {
                    IonIcon(
                        name = "lock-closed",
                        size = 28.dp,
                        color = if (dark) Color(0xFF94A3B8) else Color(0xFF64748B)
                    )
                }
                return@setContent
            }

            val themeState = buildVaultThemeState(
                mode = activeController.themeMode,
                showBorders = activeController.showSolidBorders
            )
            LaunchedEffect(themeState.resolvedDark) {
                val isDark = themeState.resolvedDark
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    )
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isStatusBarContrastEnforced = false
                    window.isNavigationBarContrastEnforced = false
                }
                WindowInsetsControllerCompat(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !isDark
                    isAppearanceLightNavigationBars = !isDark
                }
            }
            CompositionLocalProvider(LocalVaultTheme provides themeState) {
                VaultXRoot(activeController) { moveTaskToBack(false) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.controller?.onActivityResumed()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        viewModel.controller?.onWindowFocusStateChanged(
            focused = hasFocus,
            multiWindow = isInMultiWindowMode
        )
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        (application as? VaultXApplication)?.onActiveUserInteraction()
    }

    override fun onDestroy() {
        viewModel.detachActivity(this)
        super.onDestroy()
    }

    fun applyScreenshotFlag(block: Boolean) {
        applyWindowTapjackingGuards(window, blockScreenshots = block) {
            viewModel.controller?.showToast("Blocked obscured touch overlay")
        }
    }

    fun launchQrIntentSafely(intent: Intent): Boolean =
        runCatching { qrLauncher.launch(intent); true }.getOrDefault(false)

    fun launchOpenDocSafely(mimeTypes: Array<String>): Boolean =
        runCatching { openDocLauncher.launch(mimeTypes); true }.getOrDefault(false)

    fun launchOpenTreeSafely(): Boolean =
        runCatching { openTreeLauncher.launch(null); true }.getOrDefault(false)

    fun launchCreateDocSafely(fileName: String): Boolean =
        runCatching { createDocLauncher.launch(fileName); true }.getOrDefault(false)

    fun showBiometricPromptInternal(
        title: String,
        subtitle: String,
        cipher: Cipher,
        onSuccess: (Cipher) -> Unit,
        onError: (message: String, cancelledOrBusy: Boolean) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(this)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val c = result.cryptoObject?.cipher
                if (c != null) onSuccess(c)
                else onError("Authentication failed", false)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                onError(errString.toString(), cancelled)
            }
        }
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText("Cancel")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setConfirmationRequired(true)
            .build()
        try {
            BiometricPrompt(this, executor, callback)
                .authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
        } catch (e: Exception) {
            onError(e.message ?: "Unable to start biometric authentication", false)
        }
    }
}

@Composable
private fun VaultXRoot(
    controller: VaultAppController,
    onMoveToBack: () -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    val route = controller.currentRoute
    val effectiveBlockScreenshots = controller.shouldEnforceScreenshotFlag()

    LaunchedEffect(effectiveBlockScreenshots) {
        controller.host.applyScreenshotSecurity(effectiveBlockScreenshots)
    }

    BackHandler {
        if (controller.currentAlert != null) {
            controller.dismissAlert()
            return@BackHandler
        }
        if (controller.multiSelectActive) {
            controller.exitMultiSelect()
            return@BackHandler
        }
        if (!controller.popBack()) {
            onMoveToBack()
        }
    }

    val requiresUnlock = route !is VaultRoute.Onboarding &&
        route !is VaultRoute.Setup &&
        route !is VaultRoute.Login &&
        route !is VaultRoute.Recover
    LaunchedEffect(route, controller.unlocked) {
        if (requiresUnlock && !controller.unlocked) {
            controller.replace(VaultRoute.Login)
        }
    }

    val dockScrollState = rememberFloatingDockScrollState()
    val activeTab = controller.activeBottomTab()
    LaunchedEffect(activeTab, controller.currentRoute, controller.showDockTick, controller.multiSelectActive) {
        dockScrollState.show()
        if (controller.currentRoute != VaultRoute.Dashboard &&
            controller.currentRoute != VaultRoute.Cards &&
            controller.multiSelectActive
        ) {
            controller.exitMultiSelect()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        CompositionLocalProvider(
            LocalUserActivityCallback provides { controller.noteUserActivity() },
            LocalBlockScreenshots provides effectiveBlockScreenshots,
            LocalDialogVisibilityCallback provides { delta -> controller.onAppDialogVisibilityChanged(delta) },
            LocalVaultToastState provides (controller.toastMessage to { controller.dismissToast() })
        ) {
            AnimatedContent(
                targetState = route,
                modifier = if (activeTab != null && controller.unlocked) {
                    Modifier.nestedScroll(dockScrollState.nestedScrollConnection)
                } else {
                    Modifier
                },
                transitionSpec = {
                    val initTab = routeTabIndex(initialState)
                    val targetTab = routeTabIndex(targetState)
                    if (initTab >= 0 && targetTab >= 0 && initTab != targetTab) {
                        val dir = if (targetTab > initTab) 1 else -1
                        (slideInHorizontally(
                            animationSpec = tween(210, easing = FastOutSlowInEasing),
                            initialOffsetX = { fullWidth -> dir * (fullWidth / 12) }
                        ) + fadeIn(tween(185, delayMillis = 25))) togetherWith
                            (slideOutHorizontally(
                                animationSpec = tween(140, easing = FastOutSlowInEasing),
                                targetOffsetX = { fullWidth -> -dir * (fullWidth / 16) }
                            ) + fadeOut(tween(105))) using SizeTransform(clip = false)
                    } else {
                        val initDepth = routeDepth(initialState)
                        val targetDepth = routeDepth(targetState)
                        if (targetDepth != initDepth) {
                            val dir = if (targetDepth > initDepth) 1 else -1
                            (slideInHorizontally(
                                animationSpec = tween(220, easing = FastOutSlowInEasing),
                                initialOffsetX = { fullWidth -> dir * (fullWidth / 8) }
                            ) + fadeIn(tween(190, delayMillis = 25))) togetherWith
                                (slideOutHorizontally(
                                    animationSpec = tween(150, easing = FastOutSlowInEasing),
                                    targetOffsetX = { fullWidth -> -dir * (fullWidth / 12) }
                                ) + fadeOut(tween(110))) using SizeTransform(clip = false)
                        } else {
                            (fadeIn(tween(200)) togetherWith fadeOut(tween(140)))
                                .using(SizeTransform(clip = false))
                        }
                    }
                },
                label = "routeTransition"
            ) { targetRoute ->
                when (targetRoute) {
                    VaultRoute.Onboarding -> OnboardingScreen(controller)
                    VaultRoute.Setup -> SetupScreen(controller)
                    VaultRoute.Login -> LoginScreen(controller)
                    VaultRoute.Recover -> RecoverScreen(controller)
                    VaultRoute.Dashboard -> if (controller.unlocked) DashboardScreen(controller)
                    VaultRoute.Cards -> if (controller.unlocked) CardsScreen(controller)
                    VaultRoute.Generate -> if (controller.unlocked) GeneratorScreen(controller)
                    VaultRoute.SettingsIndex -> if (controller.unlocked) SettingsIndexScreen(controller)
                    VaultRoute.SettingsGeneral -> if (controller.unlocked) GeneralSettingsScreen(controller)
                    VaultRoute.SettingsSecurity -> if (controller.unlocked) SecuritySettingsScreen(controller)
                    VaultRoute.RecentlyDeleted -> if (controller.unlocked) RecentlyDeletedScreen(controller)
                    VaultRoute.SettingsBackup -> if (controller.unlocked) BackupSettingsScreen(controller)
                    VaultRoute.SettingsAppInfo -> if (controller.unlocked) AppInfoScreen(controller)
                    is VaultRoute.Spaces -> if (controller.unlocked) SpacesScreen(controller, targetRoute.fromLogin)
                    is VaultRoute.Add -> if (controller.unlocked) AddEditScreen(controller, targetRoute.workspace, null)
                    is VaultRoute.Edit -> if (controller.unlocked) AddEditScreen(controller, controller.activeWorkspace, targetRoute.itemId)
                    is VaultRoute.AddCard -> if (controller.unlocked) AddCardScreen(controller, targetRoute.workspace, targetRoute.editCardId)
                    VaultRoute.Search -> if (controller.unlocked) SearchScreen(controller)
                    VaultRoute.PasswordHealth -> if (controller.unlocked) PasswordHealthScreen(controller)
                    VaultRoute.ChangePassword -> if (controller.unlocked) ChangePasswordScreen(controller)
                    VaultRoute.Export -> if (controller.unlocked) ExportScreen(controller)
                    VaultRoute.Import -> if (controller.unlocked) ImportScreen(controller)
                    is VaultRoute.WhatsNew -> if (controller.unlocked) {
                        WhatsNewScreen(controller, targetRoute.fromLogin, targetRoute.selectWorkspaceAfter)
                    }
                }
            }

            if (activeTab != null && controller.unlocked) {
                FloatingNavDock(
                    activeTab = activeTab,
                    controller = controller,
                    dockScrollState = dockScrollState,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            if (controller.showMultiWindowPrivacyCurtain && controller.unlocked) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.background),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        IonIcon("shield-checkmark", 36.dp, colors.primary)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "VaultX Protected",
                            color = colors.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Tap VaultX to resume viewing your vault",
                            color = colors.mutedText,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            ToastOverlay(
                message = controller.toastMessage,
                onDismiss = { controller.dismissToast() },
                modifier = Modifier.align(Alignment.TopCenter)
            )

            val activeAlert = controller.currentAlert ?: if (controller.showBiometricReenrollPrompt && controller.unlocked) {
                VaultAlertData(
                    title = "Re-enable Biometric Unlock?",
                    message = "Your device's biometric key changed or expired, so biometric unlock was turned off. Would you like to set up biometrics again?",
                    confirmText = "Set Up",
                    cancelText = "Later",
                    type = AlertType.DEFAULT,
                    onConfirm = { controller.requestBiometricReenrollNavigation() },
                    onCancel = { controller.dismissBiometricReenrollPrompt() }
                )
            } else {
                null
            }

            CustomAlertDialog(
                alert = activeAlert,
                onDismiss = {
                    if (controller.currentAlert != null) {
                        controller.dismissAlert()
                    } else {
                        controller.dismissBiometricReenrollPrompt()
                    }
                }
            )
        }
    }
}

private fun routeTabIndex(route: VaultRoute): Int = when (route) {
    VaultRoute.Dashboard -> 0
    VaultRoute.Cards -> 1
    VaultRoute.Generate -> 2
    VaultRoute.SettingsIndex -> 3
    else -> -1
}

private fun routeDepth(route: VaultRoute): Int = when (route) {
    VaultRoute.Onboarding, VaultRoute.Login -> 0
    VaultRoute.Setup, VaultRoute.Recover -> 1
    is VaultRoute.WhatsNew -> 1
    is VaultRoute.Spaces -> 1
    VaultRoute.Dashboard, VaultRoute.Cards, VaultRoute.Generate, VaultRoute.SettingsIndex -> 2
    VaultRoute.Search, VaultRoute.SettingsGeneral, VaultRoute.SettingsSecurity, VaultRoute.SettingsBackup,
    VaultRoute.SettingsAppInfo, VaultRoute.RecentlyDeleted, VaultRoute.PasswordHealth,
    VaultRoute.ChangePassword, VaultRoute.Export, VaultRoute.Import -> 3
    is VaultRoute.Add, is VaultRoute.Edit, is VaultRoute.AddCard -> 4
}
