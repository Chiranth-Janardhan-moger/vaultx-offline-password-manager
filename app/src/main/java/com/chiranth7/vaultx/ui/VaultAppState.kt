package com.chiranth7.vaultx.ui

import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chiranth7.vaultx.core.AuthEngine
import com.chiranth7.vaultx.core.AuthVerificationResult
import com.chiranth7.vaultx.core.AuthenticatorFileParseResult
import com.chiranth7.vaultx.core.AutoBackupConfig
import com.chiranth7.vaultx.core.AutoBackupFrequency
import com.chiranth7.vaultx.core.AutoBackupManager
import com.chiranth7.vaultx.core.AutoBackupResult
import com.chiranth7.vaultx.core.AutoBackupStageResult
import com.chiranth7.vaultx.core.AutoBackupTrigger
import com.chiranth7.vaultx.core.Categories
import com.chiranth7.vaultx.core.CsvImporter
import com.chiranth7.vaultx.core.CsvPasswordImportResult
import com.chiranth7.vaultx.core.FavoriteAccentColor
import com.chiranth7.vaultx.core.FavoriteIconStyle
import com.chiranth7.vaultx.core.GoogleAuthMigrationResult
import com.chiranth7.vaultx.core.MigrationAccount
import com.chiranth7.vaultx.core.PasswordItem
import com.chiranth7.vaultx.core.SecureKeyValueStore
import com.chiranth7.vaultx.core.ThemeMode
import com.chiranth7.vaultx.core.TotpEngine
import com.chiranth7.vaultx.core.VaultCrypto
import com.chiranth7.vaultx.core.VaultData
import com.chiranth7.vaultx.core.VaultPreferences
import com.chiranth7.vaultx.core.VaultRepository
import com.chiranth7.vaultx.ui.components.AlertType
import com.chiranth7.vaultx.ui.components.BottomTab
import com.chiranth7.vaultx.ui.components.VaultAlertData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.crypto.Cipher

class VaultLockedDuringMutationException :
    CancellationException("Vault locked before save completed")

internal fun executeMasterPasswordUpdate(
    currentVault: VaultData,
    updatedVault: VaultData,
    vaultKey: String,
    verifiedVaultKey: String,
    currentPassword: String,
    newPassword: String,
    newHash: String,
    newSaltHex: String,
    repo: VaultRepository,
    auth: AuthEngine,
    onMarkPendingBackup: () -> Unit
) {
    val previousMeta = auth.loadMeta()
    var wrapAttempted = false
    var metaAttempted = false
    repo.saveVault(updatedVault, vaultKey)
    try {
        wrapAttempted = true
        auth.savePasswordWrap(verifiedVaultKey, newPassword, preserveWhitespace = true)
        previousMeta?.let { meta ->
            metaAttempted = true
            auth.saveMeta(
                meta.copy(passwordHash = newHash, passwordSaltHex = newSaltHex)
            )
        }
    } catch (e: Exception) {
        val rollbackFailures = mutableListOf<String>()
        if (metaAttempted && previousMeta != null) {
            runCatching { auth.saveMeta(previousMeta) }
                .onFailure { rollbackFailures += "metadata" }
        }
        if (wrapAttempted) {
            runCatching { auth.savePasswordWrap(verifiedVaultKey, currentPassword, preserveWhitespace = false) }
                .onFailure { rollbackFailures += "unlock password" }
        }
        runCatching { repo.saveVault(currentVault, vaultKey) }
            .onFailure { rollbackFailures += "vault file" }

        if (rollbackFailures.isNotEmpty()) {
            val canUnlockNew = runCatching { auth.unwrapWithPassword(newPassword) == verifiedVaultKey }.getOrDefault(false)
            val canUnlockOld = runCatching { auth.unwrapWithPassword(currentPassword) == verifiedVaultKey }.getOrDefault(false)
            val activeHint = when {
                canUnlockNew && !canUnlockOld -> "Your NEW password is currently required to unlock VaultX."
                canUnlockOld -> "Your PREVIOUS password is still required to unlock VaultX."
                else -> "Unlock state could not be verified automatically."
            }
            throw IllegalStateException(
                "Password change failed and rollback could not restore ${rollbackFailures.joinToString(", ")}. $activeHint " +
                    "Export a backup before locking. (${e.message ?: "Write error"})",
                e
            )
        }
        throw IllegalStateException(
            "Failed to save updated master password. Your existing password remains unchanged.",
            e
        )
    }
    runCatching { onMarkPendingBackup() }
}

sealed interface VaultRoute {
    data object Onboarding : VaultRoute
    data object Setup : VaultRoute
    data object Login : VaultRoute
    data object Recover : VaultRoute
    data object Dashboard : VaultRoute
    data object Cards : VaultRoute
    data object Generate : VaultRoute
    data object SettingsIndex : VaultRoute
    data object SettingsGeneral : VaultRoute
    data object SettingsSecurity : VaultRoute
    data object RecentlyDeleted : VaultRoute
    data object SettingsBackup : VaultRoute
    data object SettingsAppInfo : VaultRoute
    data class Spaces(val fromLogin: Boolean = false) : VaultRoute
    data class Add(val workspace: String) : VaultRoute
    data class Edit(val itemId: String) : VaultRoute
    data class AddCard(val workspace: String, val editCardId: String? = null) : VaultRoute
    data object Search : VaultRoute
    data object PasswordHealth : VaultRoute
    data object ChangePassword : VaultRoute
    data object Export : VaultRoute
    data object Import : VaultRoute
    data class WhatsNew(val fromLogin: Boolean = false, val selectWorkspaceAfter: Boolean = false) : VaultRoute

    fun requiresRecentsProtectionOnLegacyApi(): Boolean = when (this) {
        Onboarding, Setup, Login, Recover, Export, ChangePassword, SettingsBackup,
        is Add, is Edit, is AddCard -> true
        else -> false
    }
}

data class StartupSnapshot(
    val hasAuthKeys: Boolean = false,
    val vaultExists: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val showSolidBorders: Boolean = false,
    val favoriteIconStyle: FavoriteIconStyle = FavoriteIconStyle.STAR,
    val favoriteAccentColor: FavoriteAccentColor = FavoriteAccentColor.AMBER,
    val autoLockMinutes: Int = 5,
    val lockOnBackground: Boolean = true,
    val activeWorkspace: String = "Personal",
    val clipboardClearSeconds: Int = VaultPreferences.DEFAULT_CLIPBOARD_CLEAR_SECONDS,
    val blockScreenshots: Boolean = true,
    val defaultDeleteCategory: String = "google",
    val interruptedExport: Boolean = false
)

class SetupDraftState {
    var step by mutableIntStateOf(0)
    var email by mutableStateOf("")
    var phone by mutableStateOf("")
    var password by mutableStateOf("")
    var confirm by mutableStateOf("")
    var recoveryMode by mutableIntStateOf(0) // 0 = generated recovery key, 1 = security questions
    var generatedRecoveryKey by mutableStateOf("")
    var enableRecoveryKey by mutableStateOf(true)
    var recoveryKeySavedConfirmed by mutableStateOf(false)
    val selectedQuestions = mutableStateListOf(0, 1, 2)
    val securityAnswers = mutableStateListOf("", "", "")

    fun reset() {
        step = 0
        email = ""
        phone = ""
        password = ""
        confirm = ""
        recoveryMode = 0
        generatedRecoveryKey = ""
        enableRecoveryKey = true
        recoveryKeySavedConfirmed = false
        selectedQuestions.clear()
        selectedQuestions.addAll(listOf(0, 1, 2))
        securityAnswers.clear()
        securityAnswers.addAll(listOf("", "", ""))
    }
}

class EntryDraftState(
    val draftKey: String
) {
    var itemType by mutableStateOf("password")
    var service by mutableStateOf("")
    var website by mutableStateOf("")
    var username by mutableStateOf("")
    var password by mutableStateOf("")
    var notes by mutableStateOf("")
    var totpSecret by mutableStateOf("")
    var totpBackupCodes by mutableStateOf("")
    var totpAlgorithm by mutableStateOf<String?>(null)
    var totpDigits by mutableStateOf<Int?>(null)
    var totpPeriod by mutableStateOf<Int?>(null)
    var loginPin by mutableStateOf("")
    var transactionPin by mutableStateOf("")
    val otherPins = mutableStateListOf<com.chiranth7.vaultx.core.CustomPinField>()
    val otherPinKeys = mutableStateListOf<String>()
    var workspace by mutableStateOf("Personal")
    var selectedCategory by mutableStateOf("other")
    var selectedCustomTag by mutableStateOf<String?>(null)
    var manuallySelectedTag by mutableStateOf(false)
    val draftCreatedTagsByWorkspace = mutableStateMapOf<String, List<String>>()
    var showMoreDetails by mutableStateOf(false)
    var showBackupCodes by mutableStateOf(false)
    var showSecondaryPin by mutableStateOf(false)
}

class CardDraftState(
    val draftKey: String
) {
    var title by mutableStateOf("")
    var holderName by mutableStateOf("")
    var number by mutableStateOf("")
    var expiry by mutableStateOf("")
    var selectedGradient by mutableStateOf("")
    val customFields = mutableStateListOf<com.chiranth7.vaultx.core.CardField>()
    val fieldKeys = mutableStateListOf<String>()
    var workspace by mutableStateOf("Personal")
    var showAdditionalSection by mutableStateOf(false)
}

sealed interface QrResultEvent {
    val requestId: Long
    val targetTag: String
    val sessionEpoch: Long
    data class Success(
        override val requestId: Long,
        override val targetTag: String,
        override val sessionEpoch: Long,
        val qrValue: String
    ) : QrResultEvent
    data class Error(
        override val requestId: Long,
        override val targetTag: String,
        override val sessionEpoch: Long,
        val message: String,
        val permanentlyDenied: Boolean = false
    ) : QrResultEvent
    data class Cancelled(
        override val requestId: Long,
        override val targetTag: String,
        override val sessionEpoch: Long
    ) : QrResultEvent
}

sealed interface DocumentPickResultEvent {
    val requestId: Long
    val purposeTag: String
    val sessionEpoch: Long
    data class Success(
        override val requestId: Long,
        override val purposeTag: String,
        override val sessionEpoch: Long,
        val fileName: String,
        val content: String
    ) : DocumentPickResultEvent
    data class Error(
        override val requestId: Long,
        override val purposeTag: String,
        override val sessionEpoch: Long,
        val message: String
    ) : DocumentPickResultEvent
    data class Cancelled(
        override val requestId: Long,
        override val purposeTag: String,
        override val sessionEpoch: Long
    ) : DocumentPickResultEvent
}

sealed interface DirectoryPickResultEvent {
    val requestId: Long
    val purposeTag: String
    val sessionEpoch: Long
    data class Selected(
        override val requestId: Long,
        override val purposeTag: String,
        override val sessionEpoch: Long,
        val treeUri: String
    ) : DirectoryPickResultEvent
    data class Cancelled(
        override val requestId: Long,
        override val purposeTag: String,
        override val sessionEpoch: Long
    ) : DirectoryPickResultEvent
}

sealed interface ExportResultEvent {
    val requestId: Long
    val sessionEpoch: Long
    data class Saved(override val requestId: Long, override val sessionEpoch: Long) : ExportResultEvent
    data class Cancelled(override val requestId: Long, override val sessionEpoch: Long) : ExportResultEvent
    data class Error(
        override val requestId: Long,
        override val sessionEpoch: Long,
        val message: String
    ) : ExportResultEvent
}

private data class ScopedExternalException(
    val requestId: Long,
    val sessionEpoch: Long,
    val expiryElapsedMs: Long,
    val clearOnForeground: Boolean = false
)

@Immutable
interface PlatformHostActions {
    fun hasBiometricHardware(): Boolean
    fun authenticateWithBiometrics(
        title: String,
        subtitle: String,
        cipher: Cipher,
        onSuccess: (Cipher) -> Unit,
        onError: (message: String, cancelledOrBusy: Boolean) -> Unit
    )
    fun launchQrScanner(requestId: Long, targetTag: String, sessionEpoch: Long, blockScreenshots: Boolean)
    fun launchOpenDocument(requestId: Long, purposeTag: String, sessionEpoch: Long)
    fun launchOpenDocumentTree(requestId: Long, purposeTag: String, sessionEpoch: Long)
    fun launchShareText(requestId: Long, sessionEpoch: Long, text: String): Boolean
    fun launchCreateBackupDocument(requestId: Long, sessionEpoch: Long, fileName: String, content: String)
    fun openExternalUrl(url: String): Boolean
    fun openAppSettings(): Boolean
    fun applyScreenshotSecurity(block: Boolean)
    fun copyWithAutoClear(text: String)
    fun onWindowFocusGained()
    fun clearExportCacheAndPermissions()
}

class VaultAppController(
    val secureStore: SecureKeyValueStore,
    val auth: AuthEngine,
    val repo: VaultRepository,
    val prefs: VaultPreferences,
    val autoBackup: AutoBackupManager,
    private val scope: CoroutineScope,
    val host: PlatformHostActions,
    initialSnapshot: StartupSnapshot? = null,
    private val elapsedClockMs: () -> Long = {
        runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
    },
    private val scheduleStagedPublish: (Long) -> Unit = { delayMs ->
        scope.launch {
            if (delayMs > 0L) delay(delayMs)
            autoBackup.publishStagedBackup()
        }
    },
    private val cancelStagedPublish: () -> Unit = {},
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main
) {
    private val backStack = mutableStateListOf<VaultRoute>(
        run {
            val snap = initialSnapshot
            val exists = snap?.vaultExists ?: run {
                val hasAuth = auth.hasPasswordUnlock() ||
                    auth.hasRecovery() ||
                    auth.loadMeta() != null ||
                    auth.isBiometricEnabled()
                if (!hasAuth) {
                    repo.cleanupIncompleteSetupTmp()
                }
                repo.vaultExists()
            }
            if (exists) VaultRoute.Login else VaultRoute.Onboarding
        }
    )

    val currentRoute: VaultRoute get() = backStack.lastOrNull() ?: VaultRoute.Login

    val setupDraft = SetupDraftState()
    private var activeEntryDraft: EntryDraftState? = null
    private var activeCardDraft: CardDraftState? = null

    fun obtainEntryDraft(draftKey: String, init: (EntryDraftState) -> Unit): EntryDraftState {
        val current = activeEntryDraft
        if (current != null && current.draftKey == draftKey) return current
        return EntryDraftState(draftKey).also {
            init(it)
            activeEntryDraft = it
        }
    }

    fun clearEntryDraft(draftKey: String? = null) {
        if (draftKey == null || activeEntryDraft?.draftKey == draftKey) {
            activeEntryDraft = null
        }
    }

    fun obtainCardDraft(draftKey: String, init: (CardDraftState) -> Unit): CardDraftState {
        val current = activeCardDraft
        if (current != null && current.draftKey == draftKey) return current
        return CardDraftState(draftKey).also {
            init(it)
            activeCardDraft = it
        }
    }

    fun clearCardDraft(draftKey: String? = null) {
        if (draftKey == null || activeCardDraft?.draftKey == draftKey) {
            activeCardDraft = null
        }
    }

    var themeMode by mutableStateOf(initialSnapshot?.themeMode ?: ThemeMode.SYSTEM)
        private set
    var showSolidBorders by mutableStateOf(initialSnapshot?.showSolidBorders ?: false)
        private set
    var favoriteIconStyle by mutableStateOf(initialSnapshot?.favoriteIconStyle ?: FavoriteIconStyle.STAR)
        private set
    var favoriteAccentColor by mutableStateOf(initialSnapshot?.favoriteAccentColor ?: FavoriteAccentColor.AMBER)
        private set

    var vault by mutableStateOf<VaultData?>(null)
        private set
    var pendingFavorites by mutableStateOf(emptyMap<String, Boolean>())
        private set

    fun isFavorite(item: PasswordItem): Boolean = pendingFavorites[item.id] ?: (item.isFavorite == true)

    fun toggleFavorite(id: String) {
        val item = vault?.passwords?.find { it.id == id } ?: return
        val alreadySaving = id in pendingFavorites
        pendingFavorites = pendingFavorites + (id to !isFavorite(item))
        if (alreadySaving) return

        val epoch = sessionEpoch
        scope.launch {
            while (sessionEpoch == epoch) {
                val wanted = pendingFavorites[id] ?: break
                val result = mutateVault { latest ->
                    if (sessionEpoch != epoch) throw VaultLockedDuringMutationException()
                    val index = latest.passwords.indexOfFirst { it.id == id }
                    check(index >= 0) { "This entry is no longer available." }
                    val current = latest.passwords[index]
                    if ((current.isFavorite == true) == wanted) return@mutateVault latest
                    val updated = latest.passwords.toMutableList()
                    updated[index] = current.copy(isFavorite = wanted, modifiedAt = System.currentTimeMillis())
                    latest.copy(passwords = updated)
                }
                if (sessionEpoch != epoch) break
                if (pendingFavorites[id] == wanted) {
                    pendingFavorites = pendingFavorites - id
                    result.onFailure { showAlert("Favorite update failed", it.message ?: "Unable to save favorite.") }
                    break
                }
            }
        }
    }

    var vaultKey by mutableStateOf<String?>(null)
        private set

    val unlocked: Boolean get() = vault != null && vaultKey != null

    var autoLockMinutes by mutableIntStateOf(initialSnapshot?.autoLockMinutes ?: 5)
        private set
    var lockOnBackground by mutableStateOf(initialSnapshot?.lockOnBackground ?: true)
        private set
    var activeWorkspace by mutableStateOf(initialSnapshot?.activeWorkspace ?: "Personal")
        private set
    var previousWorkspace by mutableStateOf<String?>(null)
        private set
    var clipboardClearSeconds by mutableIntStateOf(
        initialSnapshot?.clipboardClearSeconds ?: VaultPreferences.DEFAULT_CLIPBOARD_CLEAR_SECONDS
    )
        private set
    var blockScreenshots by mutableStateOf(initialSnapshot?.blockScreenshots ?: true)
        private set
    var defaultDeleteCategory by mutableStateOf(initialSnapshot?.defaultDeleteCategory ?: "google")
        private set

    var currentAlert by mutableStateOf<VaultAlertData?>(null)
    var toastMessage by mutableStateOf<String?>(null)
        private set

    private var idleDeadlineElapsedMs by mutableLongStateOf(Long.MAX_VALUE)
    private var lastActivityNoteElapsedMs by mutableLongStateOf(0L)
    var isProcessForeground by mutableStateOf(true)
        private set
    var foregroundTick by mutableIntStateOf(0)
        private set
    var resumeTick by mutableIntStateOf(0)
        private set

    var isWindowFocused by mutableStateOf(true)
        private set
    var isInMultiWindow by mutableStateOf(false)
        private set
    var appOwnedDialogCount by mutableIntStateOf(0)
        private set
    var isBiometricPromptActive by mutableStateOf(false)
        private set
    var showMultiWindowPrivacyCurtain by mutableStateOf(false)
        private set

    private var activeExternalException by mutableStateOf<ScopedExternalException?>(null)
    private var nextRequestId = 1L

    var qrResultEvent by mutableStateOf<QrResultEvent?>(null)
        private set
    var docResultEvent by mutableStateOf<DocumentPickResultEvent?>(null)
        private set
    var dirResultEvent by mutableStateOf<DirectoryPickResultEvent?>(null)
        private set
    var exportResultEvent by mutableStateOf<ExportResultEvent?>(null)
        private set

    var pendingOpenCardId by mutableStateOf<String?>(null)
        private set

    var showBiometricReenrollPrompt by mutableStateOf(false)
        private set
    private var pendingBiometricReenrollNotice by mutableStateOf<String?>(null)

    var activeGeneratedPassword by mutableStateOf("")
        private set
    var generatedCopiedRecently by mutableStateOf(false)
        private set
    var generatorLength by mutableIntStateOf(16)
        private set
    var generatorUseUpper by mutableStateOf(true)
        private set
    var generatorUseLower by mutableStateOf(true)
        private set
    var generatorUseNumbers by mutableStateOf(true)
        private set
    var generatorUseSymbols by mutableStateOf(true)
        private set

    var settingsBioActive by mutableStateOf(false)
        private set
    var settingsAutoBackupConfig by mutableStateOf(AutoBackupConfig())
        private set
    var lastAutoBackupStagingDurationMs by mutableLongStateOf(0L)
        private set
    private var activeImportOwner by mutableStateOf<Pair<Long, Long>?>(null)
    val isBackupImportRunning: Boolean get() = activeImportOwner != null
    var pendingBackupPasswordPrompt by mutableStateOf(false)
        private set
    var legacyPassphraseCleanupPending by mutableStateOf(false)
        private set

    fun consumePendingBackupPasswordPrompt(): Boolean {
        if (!pendingBackupPasswordPrompt) return false
        pendingBackupPasswordPrompt = false
        return true
    }

    var scrollToTopTab by mutableStateOf<BottomTab?>(null)
        private set
    var showDockTick by mutableIntStateOf(0)
        private set

    fun requestShowDock() {
        showDockTick++
    }
    var scrollToTopTick by mutableIntStateOf(0)
        private set

    var multiSelectActive by mutableStateOf(false)
        private set
    val selectedPasswordIds = mutableStateListOf<String>()
    val selectedCardIds = mutableStateListOf<String>()
    var multiSelectMoveTick by mutableIntStateOf(0)
        private set
    var multiSelectDeleteTick by mutableIntStateOf(0)
        private set
    var multiSelectSelectAllTick by mutableIntStateOf(0)
        private set

    private var toastJob: Job? = null
    private var autoLockJob: Job? = null
    private var generatedCopiedJob: Job? = null
    private var suppressionExpiryJob: Job? = null
    private val vaultMutationMutex = Mutex()
    @Volatile
    var sessionEpoch: Long = 0L
        private set

    init {
        if (initialSnapshot?.interruptedExport == true) {
            showAlert(
                "Export Interrupted",
                "The backup export was interrupted when Android closed the app. Please export again."
            )
        }
    }

    fun consumePendingOpenCardId(): String? {
        val id = pendingOpenCardId
        pendingOpenCardId = null
        return id
    }

    fun openCardDetail(cardId: String) {
        pendingOpenCardId = cardId
        replace(VaultRoute.Cards)
    }

    fun refreshPreferencesFromStore() {
        defaultDeleteCategory = prefs.getDefaultDeleteCategory()
        blockScreenshots = prefs.isBlockScreenshotsEnabled()
        clipboardClearSeconds = prefs.getClipboardClearSeconds()
        autoLockMinutes = prefs.getAutoLockMinutes()
        lockOnBackground = auth.isLockOnBackgroundEnabled()
        activeWorkspace = prefs.getActiveWorkspace()
        themeMode = prefs.getThemeMode()
        showSolidBorders = prefs.getShowSolidBorders()
        favoriteIconStyle = prefs.getFavoriteIconStyle()
        favoriteAccentColor = prefs.getFavoriteAccentColor()
        host.applyScreenshotSecurity(shouldEnforceScreenshotFlag())
        refreshSettingsSummariesAsync()
    }

    fun shouldEnforceScreenshotFlag(): Boolean =
        blockScreenshots ||
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && currentRoute.requiresRecentsProtectionOnLegacyApi())

    fun refreshSettingsSummariesAsync() {
        scope.launch(Dispatchers.IO) {
            val bioActive = runCatching {
                auth.isBiometricEnabled() && host.hasBiometricHardware()
            }.getOrDefault(false)
            val backupCfg = runCatching {
                autoBackup.getConfig()
            }.getOrDefault(AutoBackupConfig())
            withContext(mainDispatcher) {
                settingsBioActive = bioActive
                settingsAutoBackupConfig = backupCfg
            }
        }
    }

    fun showToast(msg: String) {
        toastJob?.cancel()
        toastMessage = msg
        toastJob = scope.launch {
            delay(1800)
            toastMessage = null
        }
    }

    fun dismissToast() {
        toastJob?.cancel()
        toastMessage = null
    }

    fun showAlert(
        title: String,
        message: String,
        confirmText: String = "OK",
        cancelText: String? = null,
        type: AlertType = AlertType.DEFAULT,
        onConfirm: (() -> Unit)? = null,
        onCancel: (() -> Unit)? = null
    ) {
        currentAlert = VaultAlertData(
            title = title,
            message = message,
            confirmText = confirmText,
            cancelText = cancelText,
            type = type,
            onConfirm = onConfirm,
            onCancel = onCancel
        )
    }

    fun dismissAlert() {
        currentAlert = null
    }

    fun navigate(route: VaultRoute) {
        backStack.add(route)
        resetAutoLockTimer()
    }

    fun replace(route: VaultRoute) {
        backStack.clear()
        backStack.add(route)
        resetAutoLockTimer()
    }

    fun popBack(): Boolean {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
            resetAutoLockTimer()
            return true
        }
        return false
    }

    fun selectTab(tab: BottomTab) {
        val target = when (tab) {
            BottomTab.VAULT -> VaultRoute.Dashboard
            BottomTab.WALLET -> VaultRoute.Cards
            BottomTab.GENERATE -> VaultRoute.Generate
            BottomTab.SETTINGS -> VaultRoute.SettingsIndex
        }
        if (currentRoute != target) {
            if (multiSelectActive) exitMultiSelect()
            backStack.clear()
            backStack.add(target)
        } else {
            scrollToTopTab = tab
            scrollToTopTick++
        }
        resetAutoLockTimer()
    }

    fun startMultiSelect(initialPasswordId: String) {
        selectedCardIds.clear()
        multiSelectActive = true
        if (!selectedPasswordIds.contains(initialPasswordId)) {
            selectedPasswordIds.add(initialPasswordId)
        }
    }

    fun startCardMultiSelect(initialCardId: String) {
        selectedPasswordIds.clear()
        multiSelectActive = true
        if (!selectedCardIds.contains(initialCardId)) {
            selectedCardIds.add(initialCardId)
        }
    }

    fun toggleCardMultiSelectItem(cardId: String) {
        if (!multiSelectActive) return
        if (selectedCardIds.contains(cardId)) {
            selectedCardIds.remove(cardId)
            if (selectedCardIds.isEmpty()) {
                multiSelectActive = false
            }
        } else {
            selectedCardIds.add(cardId)
        }
    }

    fun toggleSelectAllCards(visibleIds: List<String>) {
        if (visibleIds.isEmpty()) return
        val allSelected = visibleIds.all { selectedCardIds.contains(it) }
        selectedCardIds.clear()
        if (!allSelected) {
            selectedCardIds.addAll(visibleIds)
        }
    }

    fun toggleMultiSelectItem(passwordId: String) {
        if (!multiSelectActive) return
        if (selectedPasswordIds.contains(passwordId)) {
            selectedPasswordIds.remove(passwordId)
            if (selectedPasswordIds.isEmpty()) {
                multiSelectActive = false
            }
        } else {
            selectedPasswordIds.add(passwordId)
        }
    }

    fun toggleSelectAllMultiSelect(visibleIds: List<String>) {
        if (visibleIds.isEmpty()) return
        val allSelected = visibleIds.all { selectedPasswordIds.contains(it) }
        selectedPasswordIds.clear()
        if (!allSelected) {
            selectedPasswordIds.addAll(visibleIds)
        }
    }

    fun exitMultiSelect() {
        multiSelectActive = false
        selectedPasswordIds.clear()
        selectedCardIds.clear()
    }

    fun triggerMultiSelectMove() {
        if (selectedPasswordIds.isNotEmpty() || selectedCardIds.isNotEmpty()) {
            multiSelectMoveTick++
        }
    }

    fun triggerMultiSelectDelete() {
        if (selectedPasswordIds.isNotEmpty() || selectedCardIds.isNotEmpty()) {
            multiSelectDeleteTick++
        }
    }

    fun triggerMultiSelectSelectAll() {
        multiSelectSelectAllTick++
    }

    fun activeBottomTab(): BottomTab? = when (currentRoute) {
        VaultRoute.Dashboard -> BottomTab.VAULT
        VaultRoute.Cards -> BottomTab.WALLET
        VaultRoute.Generate -> BottomTab.GENERATE
        VaultRoute.SettingsIndex -> BottomTab.SETTINGS
        else -> null
    }

    fun updateThemeMode(mode: ThemeMode) {
        themeMode = mode
        prefs.setThemeMode(mode)
    }

    fun updateShowSolidBorders(show: Boolean) {
        showSolidBorders = show
        prefs.setShowSolidBorders(show)
    }

    fun updateFavoriteIconStyle(style: FavoriteIconStyle) {
        favoriteIconStyle = style
        prefs.setFavoriteIconStyle(style)
    }

    fun updateFavoriteAccentColor(color: FavoriteAccentColor) {
        favoriteAccentColor = color
        prefs.setFavoriteAccentColor(color)
    }

    fun updateAutoLockMinutes(minutes: Int) {
        autoLockMinutes = minutes
        prefs.setAutoLockMinutes(minutes)
        resetAutoLockTimer()
    }

    fun updateLockOnBackground(enabled: Boolean) {
        lockOnBackground = enabled
        auth.setLockOnBackgroundEnabled(enabled)
    }

    fun updateClipboardClearSeconds(seconds: Int) {
        clipboardClearSeconds = seconds
        prefs.setClipboardClearSeconds(seconds)
    }

    fun updateBlockScreenshots(block: Boolean) {
        blockScreenshots = block
        prefs.setBlockScreenshotsEnabled(block)
        host.applyScreenshotSecurity(shouldEnforceScreenshotFlag())
    }

    fun updateDefaultDeleteCategory(catId: String) {
        defaultDeleteCategory = catId
        prefs.setDefaultDeleteCategory(catId)
    }

    fun updateActiveWorkspace(ws: String) {
        if (ws != activeWorkspace) {
            previousWorkspace = activeWorkspace
            exitMultiSelect()
        }
        activeWorkspace = ws
        prefs.setActiveWorkspace(ws)
    }

    fun quickSwitchWorkspace(): String? {
        val available = vault?.getEffectiveWorkspaces().orEmpty()
        if (available.size < 2) return null
        val target = previousWorkspace?.takeIf { it != activeWorkspace && available.contains(it) }
            ?: available.firstOrNull { it != activeWorkspace }
            ?: return null
        updateActiveWorkspace(target)
        return target
    }

    fun onBiometricKeyInvalidated(message: String) {
        runCatching { auth.disableBiometric() }
        settingsBioActive = false
        pendingBiometricReenrollNotice = message
    }

    fun dismissBiometricReenrollPrompt() {
        showBiometricReenrollPrompt = false
        pendingBiometricReenrollNotice = null
    }

    fun requestBiometricReenrollNavigation() {
        showBiometricReenrollPrompt = false
        pendingBiometricReenrollNotice = null
        navigate(VaultRoute.SettingsSecurity)
    }

    @JvmName("updateBiometricPromptActive")
    fun setBiometricPromptActive(active: Boolean) {
        isBiometricPromptActive = active
        evaluateMultiWindowPrivacy()
    }

    fun onAppDialogVisibilityChanged(delta: Int) {
        appOwnedDialogCount = (appOwnedDialogCount + delta).coerceAtLeast(0)
        if (appOwnedDialogCount == 0 && isInMultiWindow && !isWindowFocused && unlocked) {
            evaluateMultiWindowPrivacy()
        }
    }

    private fun evaluateMultiWindowPrivacy() {
        if (!unlocked) {
            showMultiWindowPrivacyCurtain = false
            return
        }
        val shouldCurtain = isInMultiWindow &&
            !isWindowFocused &&
            appOwnedDialogCount == 0 &&
            !isBiometricPromptActive &&
            !hasValidExternalException()
        showMultiWindowPrivacyCurtain = shouldCurtain
    }

    fun onWindowFocusStateChanged(focused: Boolean, multiWindow: Boolean) {
        isWindowFocused = focused
        isInMultiWindow = multiWindow
        if (focused) {
            host.onWindowFocusGained()
            if (enforceIdleDeadlineIfExpired()) return
            showMultiWindowPrivacyCurtain = false
            if (unlocked) scheduleIdleCheckCoroutine()
        } else {
            evaluateMultiWindowPrivacy()
        }
    }

    fun hasValidExternalException(nowElapsed: Long = elapsedClockMs()): Boolean {
        val ex = activeExternalException ?: return false
        if (!unlocked || ex.sessionEpoch != sessionEpoch || nowElapsed >= ex.expiryElapsedMs) {
            activeExternalException = null
            suppressionExpiryJob?.cancel()
            suppressionExpiryJob = null
            return false
        }
        return true
    }

    fun beginExternalException(
        requestId: Long,
        ttlMs: Long = EXTERNAL_EXCEPTION_TTL_MS,
        clearOnForeground: Boolean = false
    ) {
        val boundedTtl = ttlMs.coerceIn(5_000L, MAX_EXTERNAL_EXCEPTION_TTL_MS)
        val epoch = sessionEpoch
        val expiry = elapsedClockMs() + boundedTtl
        activeExternalException = ScopedExternalException(
            requestId = requestId,
            sessionEpoch = epoch,
            expiryElapsedMs = expiry,
            clearOnForeground = clearOnForeground
        )
        suppressionExpiryJob?.cancel()
        suppressionExpiryJob = scope.launch {
            delay(boundedTtl)
            if (activeExternalException?.requestId == requestId &&
                activeExternalException?.sessionEpoch == epoch
            ) {
                clearExternalException(requestId)
            }
        }
    }

    fun clearExternalException(requestId: Long? = null) {
        val current = activeExternalException ?: return
        if (requestId != null && current.requestId != requestId) return
        activeExternalException = null
        suppressionExpiryJob?.cancel()
        suppressionExpiryJob = null
        showMultiWindowPrivacyCurtain = false
        if (unlocked) {
            if (enforceIdleDeadlineIfExpired()) return
            if (!isProcessForeground && lockOnBackground) {
                lock(navigateToLogin = true)
            }
        }
    }

    fun requestQrScan(targetTag: String): Long {
        val id = nextRequestId++
        qrResultEvent = null
        host.launchQrScanner(id, targetTag, sessionEpoch, shouldEnforceScreenshotFlag())
        return id
    }

    fun requestImportDocument(purposeTag: String): Long {
        val id = nextRequestId++
        docResultEvent = null
        beginExternalException(id)
        host.launchOpenDocument(id, purposeTag, sessionEpoch)
        return id
    }

    fun requestBackupDirectory(purposeTag: String): Long {
        val id = nextRequestId++
        dirResultEvent = null
        beginExternalException(id)
        host.launchOpenDocumentTree(id, purposeTag, sessionEpoch)
        return id
    }

    fun requestExportBackup(fileName: String, content: String): Long {
        val id = nextRequestId++
        exportResultEvent = null
        beginExternalException(id)
        host.launchCreateBackupDocument(id, sessionEpoch, fileName, content)
        return id
    }

    fun requestShareText(text: String): Boolean {
        val id = nextRequestId++
        beginExternalException(id, ttlMs = SHARE_EXCEPTION_TTL_MS, clearOnForeground = true)
        val launched = host.launchShareText(id, sessionEpoch, text)
        if (!launched) {
            clearExternalException(id)
            showAlert("Unable to Share", "No compatible sharing app was found on this device.")
        }
        return launched
    }

    fun postQrResult(event: QrResultEvent) {
        qrResultEvent = event
    }

    fun postDocumentResult(event: DocumentPickResultEvent) {
        clearExternalException(event.requestId)
        docResultEvent = event
    }

    fun postDirectoryResult(event: DirectoryPickResultEvent) {
        clearExternalException(event.requestId)
        dirResultEvent = event
    }

    fun postExportResult(event: ExportResultEvent) {
        clearExternalException(event.requestId)
        exportResultEvent = event
    }

    fun consumeQrResult(requestId: Long) {
        if (qrResultEvent?.requestId == requestId) qrResultEvent = null
    }

    fun consumeDocumentResult(requestId: Long) {
        if (docResultEvent?.requestId == requestId) docResultEvent = null
    }

    fun consumeDirectoryResult(requestId: Long) {
        if (dirResultEvent?.requestId == requestId) dirResultEvent = null
    }

    fun consumeExportResult(requestId: Long) {
        if (exportResultEvent?.requestId == requestId) exportResultEvent = null
    }

    fun cancelAutoBackup() {
        cancelStagedPublish()
    }

    suspend fun mutateVault(transform: (VaultData) -> VaultData): Result<VaultData> =
        vaultMutationMutex.withLock {
            val current = vault ?: return@withLock Result.failure(IllegalStateException("Vault is not unlocked"))
            val vk = vaultKey ?: return@withLock Result.failure(IllegalStateException("Vault key unavailable"))
            val startEpoch = sessionEpoch
            runCatching {
                val next = withContext(Dispatchers.Default) { transform(current) }
                var stagedDurationMs: Long? = null
                withContext(NonCancellable) {
                    withContext(Dispatchers.IO) {
                        if (next != current) {
                            repo.saveVault(next, vk)
                            autoBackup.markPendingChange()
                            val cfg = autoBackup.getConfig()
                            if (cfg.enabled &&
                                cfg.frequency == AutoBackupFrequency.ON_CHANGE &&
                                !cfg.directoryUri.isNullOrEmpty() &&
                                !next.autoBackupPassphrase.isNullOrEmpty()
                            ) {
                                val stage = autoBackup.stageBackup(
                                    passwordsSnapshot = next.passwords,
                                    cardsSnapshot = next.cards,
                                    trigger = AutoBackupTrigger.CHANGE,
                                    vaultMetadata = next,
                                    snapshotSequence = autoBackup.captureChangeSequence(),
                                    passphrase = next.autoBackupPassphrase
                                )
                                if (stage is AutoBackupStageResult.Staged) {
                                    stagedDurationMs = stage.durationMs
                                }
                            }
                        }
                    }
                    stagedDurationMs?.let { lastAutoBackupStagingDurationMs = it }
                    refreshSettingsSummariesAsync()
                    if (!unlocked || sessionEpoch != startEpoch || vaultKey != vk) {
                        // Even if the vault just locked while saving, still publish the durably staged ciphertext
                        if (next != current) {
                            scheduleStagedPublish(0L)
                        }
                        throw VaultLockedDuringMutationException()
                    }
                    updateVaultData(next)
                }
                next
            }
        }

    fun mutateVaultAsync(
        errorTitle: String = "Error",
        errorFallback: String = "Failed to save vault changes",
        onSuccess: (VaultData) -> Unit = {},
        onFailure: (Throwable) -> Unit = { e -> showAlert(errorTitle, e.message ?: errorFallback) },
        transform: (VaultData) -> VaultData
    ) {
        scope.launch {
            mutateVault(transform)
                .onSuccess(onSuccess)
                .onFailure { err ->
                    if (err !is VaultLockedDuringMutationException && unlocked) {
                        onFailure(err)
                    }
                }
        }
    }

    sealed interface ChangePasswordOutcome {
        data object Success : ChangePasswordOutcome
        data class VerificationFailed(val message: String) : ChangePasswordOutcome
        data class SaveFailed(val message: String) : ChangePasswordOutcome
        data object VaultLocked : ChangePasswordOutcome
    }

    fun changeMasterPasswordAsync(
        currentPassword: String,
        newPassword: String,
        onComplete: (ChangePasswordOutcome) -> Unit
    ) {
        scope.launch {
            val outcome = updateMasterPassword(currentPassword, newPassword)
            onComplete(outcome)
        }
    }

    internal suspend fun updateMasterPassword(
        currentPassword: String,
        newPassword: String
    ): ChangePasswordOutcome = vaultMutationMutex.withLock {
        val current = vault ?: return@withLock ChangePasswordOutcome.VaultLocked
        val vk = vaultKey ?: return@withLock ChangePasswordOutcome.VaultLocked
        val startEpoch = sessionEpoch
        val verification = withContext(Dispatchers.IO) {
            auth.verifyAndUnwrapWithPassword(currentPassword)
        }
        val verifiedVk = when (verification) {
            is AuthVerificationResult.Success -> verification.vaultKey
            is AuthVerificationResult.LockedOut -> {
                lock(navigateToLogin = true)
                return@withLock ChangePasswordOutcome.VaultLocked
            }
            is AuthVerificationResult.Failed -> {
                if (verification.lockedOutNow) {
                    lock(navigateToLogin = true)
                    return@withLock ChangePasswordOutcome.VaultLocked
                }
                return@withLock ChangePasswordOutcome.VerificationFailed(verification.message)
            }
        }
        if (!unlocked || sessionEpoch != startEpoch || vaultKey != vk) {
            return@withLock ChangePasswordOutcome.VaultLocked
        }
        return@withLock try {
            val (newSaltHex, newHash) = withContext(Dispatchers.IO) {
                val salt = VaultCrypto.getRandomHex(16)
                salt to VaultCrypto.hashPassword(newPassword, salt)
            }
            if (!unlocked || sessionEpoch != startEpoch || vaultKey != vk) {
                return@withLock ChangePasswordOutcome.VaultLocked
            }
            val updatedVault = current.copy(
                user = current.user.copy(
                    passwordHash = newHash,
                    passwordSaltHex = newSaltHex
                )
            )
            withContext(NonCancellable + Dispatchers.IO) {
                executeMasterPasswordUpdate(
                    currentVault = current,
                    updatedVault = updatedVault,
                    vaultKey = vk,
                    verifiedVaultKey = verifiedVk,
                    currentPassword = currentPassword,
                    newPassword = newPassword,
                    newHash = newHash,
                    newSaltHex = newSaltHex,
                    repo = repo,
                    auth = auth,
                    onMarkPendingBackup = { autoBackup.markPendingChange() }
                )
            }
            if (unlocked && sessionEpoch == startEpoch && vaultKey == vk) {
                updateVaultData(updatedVault)
                ChangePasswordOutcome.Success
            } else {
                ChangePasswordOutcome.VaultLocked
            }
        } catch (e: Exception) {
            if (e is VaultLockedDuringMutationException || !unlocked || sessionEpoch != startEpoch) {
                ChangePasswordOutcome.VaultLocked
            } else {
                ChangePasswordOutcome.SaveFailed(
                    e.message ?: "Failed to save updated master password. Your existing password remains unchanged."
                )
            }
        }
    }

    private suspend fun stageOnChangeIfEnabled(snapshot: VaultData): Boolean {
        val cfg = autoBackup.getConfig()
        if (!cfg.enabled ||
            cfg.frequency != AutoBackupFrequency.ON_CHANGE ||
            cfg.directoryUri.isNullOrEmpty() ||
            snapshot.autoBackupPassphrase.isNullOrEmpty()
        ) {
            return false
        }
        val stageResult = autoBackup.stageBackup(
            passwordsSnapshot = snapshot.passwords,
            cardsSnapshot = snapshot.cards,
            trigger = AutoBackupTrigger.CHANGE,
            vaultMetadata = snapshot,
            snapshotSequence = autoBackup.captureChangeSequence(),
            passphrase = snapshot.autoBackupPassphrase
        )
        if (stageResult is AutoBackupStageResult.Staged) {
            lastAutoBackupStagingDurationMs = stageResult.durationMs
            refreshSettingsSummariesAsync()
            return true
        }
        refreshSettingsSummariesAsync()
        return false
    }

    suspend fun undoLastRestore(): Result<VaultData> =
        vaultMutationMutex.withLock {
            val vk = vaultKey ?: return@withLock Result.failure(IllegalStateException("Vault is not unlocked"))
            val startEpoch = sessionEpoch
            runCatching {
                withContext(NonCancellable) {
                    var staged = false
                    val restored = withContext(Dispatchers.IO) {
                        repo.restorePreRestoreSnapshot(vk).also { restoredVault ->
                            autoBackup.markPendingChange()
                            staged = stageOnChangeIfEnabled(restoredVault)
                        }
                    }
                    if (!unlocked || sessionEpoch != startEpoch || vaultKey != vk) {
                        throw VaultLockedDuringMutationException()
                    }
                    updateVaultData(restored)
                    if (staged) {
                        scheduleStagedPublish(1_500L)
                    }
                    restored
                }
            }
        }

    suspend fun restoreBackup(payload: com.chiranth7.vaultx.core.BackupPayload): Result<VaultData> =
        vaultMutationMutex.withLock {
            val current = vault ?: return@withLock Result.failure(IllegalStateException("Vault is not unlocked"))
            val vk = vaultKey ?: return@withLock Result.failure(IllegalStateException("Vault key unavailable"))
            val startEpoch = sessionEpoch
            runCatching {
                val next = payload.restoreInto(current)
                withContext(NonCancellable) {
                    var staged = false
                    withContext(Dispatchers.IO) {
                        repo.savePreRestoreSnapshot(current, vk)
                        repo.saveVault(next, vk)
                        autoBackup.markPendingChange()
                        staged = stageOnChangeIfEnabled(next)
                    }
                    if (!unlocked || sessionEpoch != startEpoch || vaultKey != vk) {
                        throw VaultLockedDuringMutationException()
                    }
                    updateVaultData(next)
                    if (staged) {
                        scheduleStagedPublish(1_500L)
                    }
                    next
                }
            }
        }

    fun unlock(loadedVault: VaultData, key: String) {
        sessionEpoch++
        pendingFavorites = emptyMap()
        vault = loadedVault
        vaultKey = key
        showMultiWindowPrivacyCurtain = false
        if (!isProcessForeground && lockOnBackground && !hasValidExternalException()) {
            lock(navigateToLogin = true)
            return
        }
        resetAutoLockTimer()
        if (pendingBiometricReenrollNotice != null) {
            showBiometricReenrollPrompt = true
        }
        refreshSettingsSummariesAsync()
        val unlockEpoch = sessionEpoch
        scope.launch {
            var activeVault = loadedVault
            vaultMutationMutex.withLock {
                if (!unlocked || sessionEpoch != unlockEpoch || vaultKey != key) return@withLock
                val (legacyPw, cleanupPending) = withContext(Dispatchers.IO) {
                    autoBackup.getLegacyPassphrase() to autoBackup.isLegacyPassphraseCleanupPending()
                }
                if (legacyPw != null || cleanupPending) {
                    if (legacyPw != null && activeVault.autoBackupPassphrase.isNullOrEmpty()) {
                        val migrated = activeVault.copy(autoBackupPassphrase = legacyPw)
                        val verified = withContext(NonCancellable + Dispatchers.IO) {
                            runCatching {
                                repo.saveVault(migrated, key)
                                repo.decryptVaultWithKey(key).autoBackupPassphrase == legacyPw
                            }.getOrDefault(false)
                        }
                        if (verified) {
                            val cleanupError = withContext(NonCancellable + Dispatchers.IO) {
                                runCatching { autoBackup.markLegacyPassphraseMigrated() }.exceptionOrNull()
                            }
                            activeVault = migrated
                            if (unlocked && sessionEpoch == unlockEpoch && vaultKey == key) {
                                vault = migrated
                                legacyPassphraseCleanupPending = cleanupError != null
                                if (cleanupError != null) {
                                    showAlert(
                                        "Legacy Passphrase Cleanup Pending",
                                        "Your backup passphrase was saved inside your encrypted vault, but removing the older local copy failed (${cleanupError.message ?: "storage error"}). VaultX will retry automatically on next unlock."
                                    )
                                }
                            }
                        }
                    } else {
                        val cleanupError = withContext(NonCancellable + Dispatchers.IO) {
                            runCatching { autoBackup.markLegacyPassphraseMigrated() }.exceptionOrNull()
                        }
                        if (unlocked && sessionEpoch == unlockEpoch && vaultKey == key) {
                            legacyPassphraseCleanupPending = cleanupError != null
                            if (cleanupError != null) {
                                showAlert(
                                    "Legacy Passphrase Cleanup Pending",
                                    "Your backup passphrase is saved inside your encrypted vault, but removing the older local copy failed (${cleanupError.message ?: "storage error"}). VaultX will retry automatically on next unlock."
                                )
                            }
                        }
                    }
                } else if (!activeVault.autoBackupPassphrase.isNullOrEmpty()) {
                    withContext(Dispatchers.IO) {
                        autoBackup.updatePassphraseConfiguredStatus(true)
                    }
                }

                val cfg = withContext(Dispatchers.IO) { autoBackup.getConfig() }
                if (cfg.enabled && !cfg.directoryUri.isNullOrEmpty() && !activeVault.autoBackupPassphrase.isNullOrEmpty()) {
                    if (cfg.hasStagedBackup && !cfg.unstagedChanges) {
                        scheduleStagedPublish(0L)
                    } else if (autoBackup.isDue(cfg, AutoBackupTrigger.UNLOCK)) {
                        val snapshotSequence = autoBackup.captureChangeSequence()
                        val stage = withContext(Dispatchers.IO) {
                            autoBackup.stageBackup(
                                passwordsSnapshot = activeVault.passwords,
                                cardsSnapshot = activeVault.cards,
                                trigger = AutoBackupTrigger.UNLOCK,
                                vaultMetadata = activeVault,
                                snapshotSequence = snapshotSequence,
                                passphrase = activeVault.autoBackupPassphrase
                            )
                        }
                        if (stage is AutoBackupStageResult.Staged) {
                            lastAutoBackupStagingDurationMs = stage.durationMs
                            scheduleStagedPublish(0L)
                        }
                    }
                }
            }
            if (unlocked && sessionEpoch == unlockEpoch) refreshSettingsSummariesAsync()
        }
    }

    fun onStagedBackupPublishResult(result: AutoBackupResult) {
        refreshSettingsSummariesAsync()
    }

    suspend fun runManualAutoBackupNow(): AutoBackupResult {
        val snapshotVault: VaultData
        val snapshotSeq: Long
        val passphrase: String?
        vaultMutationMutex.withLock {
            val current = vault ?: return AutoBackupResult.Skipped("locked")
            snapshotVault = current
            snapshotSeq = autoBackup.captureChangeSequence()
            passphrase = current.autoBackupPassphrase
                ?: withContext(Dispatchers.IO) { autoBackup.getLegacyPassphrase() }
        }
        val res = autoBackup.runBackup(
            passwordsSnapshot = snapshotVault.passwords,
            cardsSnapshot = snapshotVault.cards,
            trigger = AutoBackupTrigger.MANUAL,
            vaultMetadata = snapshotVault,
            snapshotSequence = snapshotSeq,
            passphrase = passphrase
        )
        refreshSettingsSummariesAsync()
        return res
    }

    fun submitAutoBackupDirectorySelection(
        ev: DirectoryPickResultEvent,
        enableAfter: Boolean
    ) {
        consumeDirectoryResult(ev.requestId)
        if (!unlocked || sessionEpoch != ev.sessionEpoch) return
        if (ev !is DirectoryPickResultEvent.Selected) return
        scope.launch {
            withContext(Dispatchers.IO) { autoBackup.setDirectoryUri(ev.treeUri) }
            val updated = withContext(Dispatchers.IO) { autoBackup.getConfig() }
            settingsAutoBackupConfig = updated
            if (!unlocked || sessionEpoch != ev.sessionEpoch) return@launch
            val currentVault = vault ?: return@launch
            val hasVaultPw = !currentVault.autoBackupPassphrase.isNullOrEmpty() || updated.hasPassword
            if (enableAfter) {
                if (!hasVaultPw) {
                    pendingBackupPasswordPrompt = true
                } else {
                    withContext(Dispatchers.IO) { autoBackup.setEnabled(true) }
                    refreshSettingsSummariesAsync()
                    runManualAutoBackupNow()
                }
            } else if (updated.enabled && hasVaultPw) {
                runManualAutoBackupNow()
            }
        }
    }

    fun submitGoogleAuthImport(ev: QrResultEvent, workspace: String) {
        consumeQrResult(ev.requestId)
        if (!unlocked || sessionEpoch != ev.sessionEpoch) return
        when (ev) {
            is QrResultEvent.Cancelled -> Unit
            is QrResultEvent.Error -> {
                if (ev.permanentlyDenied) {
                    showAlert(
                        title = "Camera Permission Denied",
                        message = "Camera access was denied. Enable Camera permission in Android Settings to scan QR codes.",
                        confirmText = "Open Settings",
                        cancelText = "Cancel",
                        onConfirm = { host.openAppSettings() }
                    )
                } else {
                    val msg = if (ev.message == "CAMERA_PERMISSION_DENIED") {
                        "Camera permission is required to scan QR codes."
                    } else {
                        ev.message
                    }
                    showAlert("Scanner Unavailable", msg)
                }
            }
            is QrResultEvent.Success -> {
                if (isBackupImportRunning) return
                val owner = ev.requestId to ev.sessionEpoch
                activeImportOwner = owner
                scope.launch {
                    try {
                        val parsed = withContext(Dispatchers.Default) {
                            TotpEngine.parseGoogleAuthMigrationUri(ev.qrValue)
                        }
                        if (!unlocked || sessionEpoch != ev.sessionEpoch) return@launch
                        when (parsed) {
                            is GoogleAuthMigrationResult.Error -> showAlert("Import Failed", parsed.error)
                            is GoogleAuthMigrationResult.Ok -> {
                                val batchNote = if (parsed.batchSize != null && parsed.batchSize > 1) {
                                    "\n\nBatch ${(parsed.batchIndex ?: 0) + 1} of ${parsed.batchSize} scanned. If Google Authenticator showed multiple QR codes, scan the next one too."
                                } else ""
                                importTotpAccountsInternal(
                                    accounts = parsed.accounts,
                                    workspace = workspace,
                                    sessionEpochSnapshot = ev.sessionEpoch,
                                    skippedHotp = parsed.skippedHotp,
                                    skippedUnsupported = parsed.skippedUnsupported,
                                    extraNote = batchNote
                                )
                            }
                        }
                    } finally {
                        if (activeImportOwner == owner) activeImportOwner = null
                    }
                }
            }
        }
    }

    fun submitBackupDocumentImport(ev: DocumentPickResultEvent, workspace: String) {
        consumeDocumentResult(ev.requestId)
        if (!unlocked || sessionEpoch != ev.sessionEpoch) return
        when (ev) {
            is DocumentPickResultEvent.Cancelled -> Unit
            is DocumentPickResultEvent.Error -> {
                val title = if (ev.purposeTag == "csv") "CSV Import Error" else "Import Error"
                showAlert(title, ev.message)
            }
            is DocumentPickResultEvent.Success -> {
                if (isBackupImportRunning) return
                val owner = ev.requestId to ev.sessionEpoch
                if (ev.purposeTag == "auth_file") {
                    activeImportOwner = owner
                    scope.launch {
                        try {
                            val parsed = withContext(Dispatchers.Default) {
                                TotpEngine.parseAuthenticatorExportFile(ev.content)
                            }
                            if (!unlocked || sessionEpoch != ev.sessionEpoch) return@launch
                            when (parsed) {
                                is AuthenticatorFileParseResult.Error -> showAlert("Import Failed", parsed.error)
                                is AuthenticatorFileParseResult.Ok -> importTotpAccountsInternal(
                                    accounts = parsed.accounts,
                                    workspace = workspace,
                                    sessionEpochSnapshot = ev.sessionEpoch,
                                    skippedHotp = parsed.skippedHotp,
                                    skippedUnsupported = parsed.skippedUnsupported
                                )
                            }
                        } finally {
                            if (activeImportOwner == owner) activeImportOwner = null
                        }
                    }
                } else if (ev.purposeTag == "csv") {
                    activeImportOwner = owner
                    scope.launch {
                        try {
                            val parsed = withContext(Dispatchers.Default) {
                                CsvImporter.parsePasswordCsv(ev.content, workspace)
                            }
                            if (!unlocked || sessionEpoch != ev.sessionEpoch) return@launch
                            when (parsed) {
                                is CsvPasswordImportResult.Error -> showAlert("CSV Import Failed", parsed.error)
                                is CsvPasswordImportResult.Ok -> {
                                    var added = 0
                                    var duplicates = 0
                                    val res = mutateVault { latestVault ->
                                        val nextPasswords = latestVault.passwords.toMutableList()
                                        val seenKeys = HashSet<CsvImporter.DuplicateKey>(
                                            nextPasswords.size + parsed.items.size
                                        ).apply {
                                            nextPasswords.forEach { add(CsvImporter.duplicateKey(it)) }
                                        }
                                        val effCats = Categories.getEffectiveCategories(
                                            latestVault.getWorkspaceDeletedCategories(workspace),
                                            latestVault.categoryOverrides
                                        )
                                        val fallbackCategory = effCats.find { it.id == "other" }?.id
                                            ?: effCats.firstOrNull()?.id ?: "other"
                                        added = 0
                                        duplicates = 0
                                        for (rawItem in parsed.items) {
                                            val rawCat = rawItem.category ?: "other"
                                            val safeItem = if (effCats.any { it.id == rawCat }) rawItem
                                            else rawItem.copy(category = fallbackCategory)
                                            if (!seenKeys.add(CsvImporter.duplicateKey(safeItem))) {
                                                duplicates++
                                            } else {
                                                nextPasswords.add(safeItem)
                                                added++
                                            }
                                        }
                                        if (added > 0) latestVault.copy(passwords = nextPasswords) else latestVault
                                    }
                                    if (!unlocked || sessionEpoch != ev.sessionEpoch) return@launch
                                    res.onSuccess {
                                        val parts = buildList {
                                            if (added > 0) add("$added imported")
                                            if (duplicates > 0) add("$duplicates duplicates skipped")
                                            if (parsed.skippedTotp > 0) add("${parsed.skippedTotp} unsupported or invalid 2FA configurations omitted")
                                            if (parsed.skippedEmpty > 0) add("${parsed.skippedEmpty} empty skipped")
                                        }
                                        showAlert(
                                            title = if (added > 0) "CSV Passwords Imported" else "Nothing New Imported",
                                            message = "${parts.joinToString(", ")}."
                                        )
                                    }.onFailure { e ->
                                        if (e !is VaultLockedDuringMutationException && unlocked) {
                                            showAlert("CSV Import Failed", e.message ?: "Unable to save imported passwords")
                                        }
                                    }
                                }
                            }
                        } finally {
                            if (activeImportOwner == owner) activeImportOwner = null
                        }
                    }
                }
            }
        }
    }

    private suspend fun importTotpAccountsInternal(
        accounts: List<MigrationAccount>,
        workspace: String,
        sessionEpochSnapshot: Long,
        skippedHotp: Int,
        skippedUnsupported: Int = 0,
        extraNote: String = ""
    ) {
        if (!unlocked || sessionEpoch != sessionEpochSnapshot) return
        val now = System.currentTimeMillis()
        var added = 0
        var linked = 0
        var duplicates = 0
        val res = mutateVault { latestVault ->
            val nextPasswords = latestVault.passwords.toMutableList()
            added = 0
            linked = 0
            duplicates = 0
            val effCats = Categories.getEffectiveCategories(
                latestVault.getWorkspaceDeletedCategories(workspace),
                latestVault.categoryOverrides
            )
            val fallbackCategory = effCats.find { it.id == "other" }?.id ?: effCats.firstOrNull()?.id ?: "other"
            for (acc in accounts) {
                val normalizedTargetSecret = acc.secret.replace(Regex("[\\s-]+"), "").uppercase()
                val exactMatch = nextPasswords.any {
                    it.effectiveWorkspace == workspace &&
                        it.totpSecret.orEmpty().replace(Regex("[\\s-]+"), "").uppercase() == normalizedTargetSecret &&
                        it.effectiveTotpAlgorithm == acc.algorithm &&
                        it.effectiveTotpDigits == acc.digits &&
                        it.effectiveTotpPeriod == acc.period
                }
                if (exactMatch) {
                    duplicates++
                    continue
                }
                val existingIdx = nextPasswords.indexOfFirst {
                    it.effectiveWorkspace == workspace &&
                        it.totpSecret.isNullOrEmpty() &&
                        it.service.trim().equals(acc.service.trim(), ignoreCase = true) &&
                        it.username.trim().equals(acc.username.trim(), ignoreCase = true)
                }
                val algoToSave = acc.algorithm.takeIf { it != "SHA1" }
                val digitsToSave = acc.digits.takeIf { it != 6 }
                val periodToSave = acc.period.takeIf { it != 30 }
                if (existingIdx != -1) {
                    nextPasswords[existingIdx] = nextPasswords[existingIdx].copy(
                        totpSecret = acc.secret,
                        totpAlgorithm = algoToSave,
                        totpDigits = digitsToSave,
                        totpPeriod = periodToSave,
                        modifiedAt = now
                    )
                    linked++
                } else {
                    val detectedCat = Categories.categorizeService(acc.service)
                    val resolvedCat = if (effCats.any { it.id == detectedCat }) detectedCat else fallbackCategory
                    nextPasswords.add(
                        PasswordItem(
                            service = acc.service,
                            username = acc.username,
                            password = "",
                            category = resolvedCat,
                            totpSecret = acc.secret,
                            totpAlgorithm = algoToSave,
                            totpDigits = digitsToSave,
                            totpPeriod = periodToSave,
                            workspace = workspace,
                            createdAt = now,
                            modifiedAt = now
                        )
                    )
                    added++
                }
            }
            if (added + linked > 0) latestVault.copy(passwords = nextPasswords) else latestVault
        }
        if (!unlocked || sessionEpoch != sessionEpochSnapshot) return
        res.onSuccess {
            val totalImported = added + linked
            val parts = buildList {
                if (added > 0) add("$added new")
                if (linked > 0) add("$linked linked")
                if (duplicates > 0) add("$duplicates already in vault")
                if (skippedHotp > 0) add("$skippedHotp HOTP skipped")
                if (skippedUnsupported > 0) add("$skippedUnsupported unsupported skipped")
            }
            showAlert(
                title = if (totalImported > 0) "2FA Accounts Imported" else "Nothing New Imported",
                message = "${parts.joinToString(", ")}.$extraNote"
            )
        }.onFailure { e ->
            if (e !is VaultLockedDuringMutationException && unlocked) {
                showAlert("Import Failed", e.message ?: "Unable to save imported 2FA accounts")
            }
        }
    }

    fun updateVaultData(updated: VaultData) {
        if (!unlocked) return
        vault = updated
        resetAutoLockTimer()
        val cfg = settingsAutoBackupConfig
        if (cfg.hasStagedBackup || (cfg.enabled && cfg.frequency == AutoBackupFrequency.ON_CHANGE)) {
            scheduleStagedPublish(1_500L)
        }
    }

    fun lock(navigateToLogin: Boolean = true) {
        sessionEpoch++
        pendingFavorites = emptyMap()
        suppressionExpiryJob?.cancel()
        suppressionExpiryJob = null
        activeExternalException = null
        qrResultEvent = null
        docResultEvent = null
        dirResultEvent = null
        exportResultEvent = null
        autoLockJob?.cancel()
        autoLockJob = null
        idleDeadlineElapsedMs = Long.MAX_VALUE
        showMultiWindowPrivacyCurtain = false
        showBiometricReenrollPrompt = false
        dismissAlert()
        dismissToast()
        exitMultiSelect()
        activeGeneratedPassword = ""
        generatedCopiedRecently = false
        activeImportOwner = null
        pendingBackupPasswordPrompt = false
        legacyPassphraseCleanupPending = false
        activeEntryDraft = null
        activeCardDraft = null
        vault = null
        vaultKey = null
        if (navigateToLogin && repo.vaultExists()) {
            replace(VaultRoute.Login)
        }
    }

    fun eraseAllVaultDataAsync(onComplete: (Result<Unit>) -> Unit) {
        scope.launch {
            val res = vaultMutationMutex.withLock {
                cancelAutoBackup()
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching {
                        repo.deleteVaultFile()
                        autoBackup.clearConfig()
                        auth.clearAllSecure()
                        prefs.clearAllPreferencesAndSearch()
                        host.clearExportCacheAndPermissions()
                    }
                }
            }
            onComplete(res)
        }
    }

    fun resetAfterEraseAll() {
        generatedCopiedJob?.cancel()
        generatedCopiedJob = null
        activeGeneratedPassword = ""
        generatedCopiedRecently = false
        generatorLength = 16
        generatorUseUpper = true
        generatorUseLower = true
        generatorUseNumbers = true
        generatorUseSymbols = true
        previousWorkspace = null
        setupDraft.reset()
        lock(navigateToLogin = false)
        refreshPreferencesFromStore()
    }

    fun noteUserActivity() {
        if (!unlocked || autoLockMinutes <= 0) return
        val nowElapsed = elapsedClockMs()
        if (nowElapsed >= idleDeadlineElapsedMs) {
            lock(navigateToLogin = true)
            return
        }
        if (nowElapsed - lastActivityNoteElapsedMs >= 1_000L) {
            lastActivityNoteElapsedMs = nowElapsed
            resetAutoLockTimer()
        }
    }

    fun resetAutoLockTimer() {
        autoLockJob?.cancel()
        autoLockJob = null
        if (autoLockMinutes > 0 && unlocked) {
            val nowElapsed = elapsedClockMs()
            lastActivityNoteElapsedMs = nowElapsed
            idleDeadlineElapsedMs = nowElapsed + autoLockMinutes * 60_000L
            scheduleIdleCheckCoroutine()
        } else {
            idleDeadlineElapsedMs = Long.MAX_VALUE
        }
    }

    private fun scheduleIdleCheckCoroutine() {
        autoLockJob?.cancel()
        if (!unlocked || autoLockMinutes <= 0) return
        val remaining = (idleDeadlineElapsedMs - elapsedClockMs()).coerceAtLeast(1L)
        autoLockJob = scope.launch {
            delay(remaining)
            enforceIdleDeadlineIfExpired()
        }
    }

    fun enforceIdleDeadlineIfExpired(): Boolean {
        if (!unlocked || autoLockMinutes <= 0) return false
        if (elapsedClockMs() >= idleDeadlineElapsedMs) {
            lock(navigateToLogin = true)
            return true
        }
        return false
    }

    fun onScreenOff() {
        if (unlocked) {
            lock(navigateToLogin = true)
        }
    }

    fun onAppBackground() {
        isProcessForeground = false
        showMultiWindowPrivacyCurtain = false
        if (lockOnBackground && unlocked && !hasValidExternalException()) {
            autoLockJob?.cancel()
            autoLockJob = null
            lock(navigateToLogin = true)
        } else if (unlocked) {
            scheduleIdleCheckCoroutine()
        }
    }

    fun onAppForeground() {
        isProcessForeground = true
        foregroundTick++
        if (!unlocked) {
            if (repo.vaultExists() && currentRoute !is VaultRoute.Login &&
                currentRoute !is VaultRoute.Recover && currentRoute !is VaultRoute.Setup &&
                currentRoute !is VaultRoute.Onboarding
            ) {
                replace(VaultRoute.Login)
            }
            return
        }
        if (enforceIdleDeadlineIfExpired()) return
        activeExternalException?.takeIf { it.clearOnForeground }?.let { ex ->
            clearExternalException(ex.requestId)
        }
        evaluateMultiWindowPrivacy()
        scheduleIdleCheckCoroutine()
    }

    fun onActivityResumed() {
        resumeTick++
        if (unlocked) {
            if (enforceIdleDeadlineIfExpired()) return
            evaluateMultiWindowPrivacy()
            scheduleIdleCheckCoroutine()
        }
    }

    fun copySensitive(text: String, toastLabel: String? = null) {
        if (text.isEmpty()) return
        host.copyWithAutoClear(text)
        if (toastLabel != null) {
            showToast("$toastLabel copied")
        }
    }

    fun updateGeneratorOptions(
        length: Int = generatorLength,
        useUpper: Boolean = generatorUseUpper,
        useLower: Boolean = generatorUseLower,
        useNumbers: Boolean = generatorUseNumbers,
        useSymbols: Boolean = generatorUseSymbols
    ) {
        generatorLength = length
        generatorUseUpper = useUpper
        generatorUseLower = useLower
        generatorUseNumbers = useNumbers
        generatorUseSymbols = useSymbols
    }

    fun updateActiveGeneratedPassword(password: String) {
        if (activeGeneratedPassword != password) {
            activeGeneratedPassword = password
            generatedCopiedJob?.cancel()
            generatedCopiedRecently = false
        }
    }

    fun copyGeneratedPassword() {
        val password = activeGeneratedPassword
        if (password.isEmpty()) return
        copySensitive(password, "Password")
        generatedCopiedJob?.cancel()
        generatedCopiedRecently = true
        generatedCopiedJob = scope.launch {
            delay(1800)
            generatedCopiedRecently = false
        }
    }

    companion object {
        private const val EXTERNAL_EXCEPTION_TTL_MS = 120_000L
        private const val SHARE_EXCEPTION_TTL_MS = 60_000L
        private const val MAX_EXTERNAL_EXCEPTION_TTL_MS = 180_000L
    }
}
