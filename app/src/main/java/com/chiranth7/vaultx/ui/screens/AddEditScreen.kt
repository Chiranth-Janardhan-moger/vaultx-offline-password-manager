package com.chiranth7.vaultx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.IntOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.Categories
import com.chiranth7.vaultx.core.CustomPinField
import com.chiranth7.vaultx.core.OtpAuthParseResult
import com.chiranth7.vaultx.core.PasswordItem
import com.chiranth7.vaultx.core.PasswordStrength
import com.chiranth7.vaultx.core.ServiceIcons
import com.chiranth7.vaultx.core.TotpEngine
import com.chiranth7.vaultx.core.WorkspaceTagEntry
import com.chiranth7.vaultx.core.displayLabel
import com.chiranth7.vaultx.core.replaceEditedPassword
import com.chiranth7.vaultx.ui.QrResultEvent
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.SoftSelectableChip
import com.chiranth7.vaultx.ui.components.SwipeToGenerateButton
import com.chiranth7.vaultx.ui.components.VaultDialog
import com.chiranth7.vaultx.ui.components.VaultHeaderRow
import com.chiranth7.vaultx.ui.components.VaultTextField
import com.chiranth7.vaultx.ui.components.clickableNoRipple

@Composable
fun AddEditScreen(
    controller: VaultAppController,
    initialWorkspace: String,
    editItemId: String?
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val vault = controller.vault ?: return

    val isEdit = editItemId != null
    val existing = editItemId?.let { id -> vault.passwords.find { it.id == id } }
    val originalItem = remember(editItemId) { existing }

    val draftKey = remember(editItemId, initialWorkspace) { "${editItemId ?: "new"}::$initialWorkspace" }
    val draft = remember(draftKey) {
        controller.obtainEntryDraft(draftKey) { d ->
            val resolvedWs = existing?.effectiveWorkspace ?: initialWorkspace.ifBlank { controller.activeWorkspace }
            val eff = Categories.getEffectiveCategories(vault.getWorkspaceDeletedCategories(resolvedWs), vault.categoryOverrides)
            val preferredCat = existing?.category ?: "other"
            d.itemType = if (existing?.isNote == true) "note" else "password"
            d.service = existing?.service.orEmpty()
            d.website = existing?.website.orEmpty()
            d.username = existing?.username.orEmpty()
            d.password = existing?.password.orEmpty()
            d.notes = existing?.notes.orEmpty()
            d.totpSecret = existing?.totpSecret.orEmpty()
            d.totpBackupCodes = existing?.totpBackupCodes.orEmpty()
            d.totpAlgorithm = existing?.totpAlgorithm
            d.totpDigits = existing?.totpDigits
            d.totpPeriod = existing?.totpPeriod
            d.loginPin = existing?.loginPin.orEmpty()
            d.transactionPin = existing?.transactionPin.orEmpty()
            d.otherPins.addAll(existing?.parseCustomFields().orEmpty())
            repeat(d.otherPins.size) { d.otherPinKeys.add(java.util.UUID.randomUUID().toString()) }
            d.workspace = resolvedWs
            d.selectedCategory = eff.find { it.id == preferredCat }?.id ?: eff.firstOrNull()?.id ?: preferredCat
            d.selectedCustomTag = existing?.folder
            d.manuallySelectedTag = existing != null
        }
    }

    var itemType by remember(draft) { mutableStateOf(draft.itemType) }
    var service by remember(draft) { mutableStateOf(draft.service) }
    var website by remember(draft) { mutableStateOf(draft.website) }
    var username by remember(draft) { mutableStateOf(draft.username) }
    var password by remember(draft) { mutableStateOf(draft.password) }
    var notes by remember(draft) { mutableStateOf(draft.notes) }
    var totpSecret by remember(draft) { mutableStateOf(draft.totpSecret) }
    var totpBackupCodes by remember(draft) { mutableStateOf(draft.totpBackupCodes) }
    var totpAlgorithm by remember(draft) { mutableStateOf(draft.totpAlgorithm) }
    var totpDigits by remember(draft) { mutableStateOf(draft.totpDigits) }
    var totpPeriod by remember(draft) { mutableStateOf(draft.totpPeriod) }
    var loginPin by remember(draft) { mutableStateOf(draft.loginPin) }
    var transactionPin by remember(draft) { mutableStateOf(draft.transactionPin) }
    val otherPins = remember(draft) {
        mutableStateListOf<CustomPinField>().apply { addAll(draft.otherPins) }
    }
    val otherPinKeys = remember(draft) {
        mutableStateListOf<String>().apply { addAll(draft.otherPinKeys) }
    }

    var workspace by remember(draft) { mutableStateOf(draft.workspace) }
    val effectiveCats = remember(vault, workspace) {
        Categories.getEffectiveCategories(vault.getWorkspaceDeletedCategories(workspace), vault.categoryOverrides)
    }
    val persistedCustomTags = remember(vault, workspace) {
        vault.getWorkspaceCustomTags(workspace)
    }
    val draftCreatedTagsByWorkspace = remember(draft) {
        mutableStateMapOf<String, List<String>>().apply { putAll(draft.draftCreatedTagsByWorkspace) }
    }
    val draftCreatedTags = draftCreatedTagsByWorkspace[workspace].orEmpty()
    val workspaceCustomTags = remember(persistedCustomTags, draftCreatedTags) {
        (persistedCustomTags + draftCreatedTags).distinctBy { it.lowercase() }
    }
    var selectedCategory by remember(draft) {
        val resolved = effectiveCats.find { it.id == draft.selectedCategory }?.id
            ?: effectiveCats.firstOrNull()?.id
            ?: draft.selectedCategory
        mutableStateOf(resolved)
    }
    var selectedCustomTag by remember(draft) { mutableStateOf(draft.selectedCustomTag) }
    var manuallySelectedTag by remember(draft) { mutableStateOf(draft.manuallySelectedTag) }

    androidx.compose.runtime.SideEffect {
        draft.itemType = itemType
        draft.service = service
        draft.website = website
        draft.username = username
        draft.password = password
        draft.notes = notes
        draft.totpSecret = totpSecret
        draft.totpBackupCodes = totpBackupCodes
        draft.totpAlgorithm = totpAlgorithm
        draft.totpDigits = totpDigits
        draft.totpPeriod = totpPeriod
        draft.loginPin = loginPin
        draft.transactionPin = transactionPin
        draft.otherPins.clear()
        draft.otherPins.addAll(otherPins)
        draft.otherPinKeys.clear()
        draft.otherPinKeys.addAll(otherPinKeys)
        draft.workspace = workspace
        draft.selectedCategory = selectedCategory
        draft.selectedCustomTag = selectedCustomTag
        draft.manuallySelectedTag = manuallySelectedTag
        draft.draftCreatedTagsByWorkspace.clear()
        draft.draftCreatedTagsByWorkspace.putAll(draftCreatedTagsByWorkspace)
    }

    var showPw by remember { mutableStateOf(false) }
    var showLoginPin by remember { mutableStateOf(false) }
    var showTxPin by remember { mutableStateOf(false) }
    val showOtherPins = remember(editItemId) { mutableStateMapOf<String, Boolean>() }
    var showPinSection by rememberSaveable(editItemId) {
        mutableStateOf(
            !existing?.loginPin.isNullOrEmpty() ||
                !existing?.transactionPin.isNullOrEmpty() ||
                !existing?.otherPin.isNullOrEmpty() ||
                draft.loginPin.isNotEmpty() ||
                draft.transactionPin.isNotEmpty() ||
                draft.otherPins.isNotEmpty()
        )
    }

    var showAddTagModal by remember { mutableStateOf(false) }
    var newTagName by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var pendingQrRequestId by rememberSaveable { mutableLongStateOf(0L) }

    BackHandler(enabled = true) {
        if (!loading) {
            controller.clearEntryDraft(draftKey)
            controller.popBack()
        }
    }

    LaunchedEffect(editItemId, originalItem) {
        if (isEdit && originalItem == null) {
            controller.showToast("Item not found")
            controller.popBack()
        }
    }

    LaunchedEffect(workspace, effectiveCats, workspaceCustomTags) {
        val currentCustom = selectedCustomTag
        if (currentCustom != null && workspaceCustomTags.none { it.equals(currentCustom, ignoreCase = true) }) {
            val preserveExistingFolder = originalItem?.folder?.equals(currentCustom, ignoreCase = true) == true &&
                originalItem.effectiveWorkspace == workspace
            if (!preserveExistingFolder) {
                selectedCustomTag = null
            }
        }
        if (selectedCustomTag == null && effectiveCats.isNotEmpty() && effectiveCats.none { it.id == selectedCategory }) {
            selectedCategory = effectiveCats.find { it.id == "other" }?.id ?: effectiveCats.first().id
        }
    }
    val effectiveWorkspaces = remember(vault) {
        vault.getEffectiveWorkspaces()
    }

    val normalizedSuggestion = remember(service) {
        val norm = ServiceIcons.normalizeServiceName(service)
        if (norm.isNotEmpty() && service.trim().length >= 2 && norm != service.trim()) norm else null
    }

    val pwStrength = remember(password) {
        if (password.isEmpty()) null else PasswordStrength.checkPasswordStrength(password)
    }

    LaunchedEffect(controller.qrResultEvent) {
        val ev = controller.qrResultEvent ?: return@LaunchedEffect
        if (ev.targetTag != "add_edit_2fa" || (pendingQrRequestId != 0L && ev.requestId != pendingQrRequestId)) {
            return@LaunchedEffect
        }
        controller.consumeQrResult(ev.requestId)
        pendingQrRequestId = 0L
        if (!controller.unlocked || controller.sessionEpoch != ev.sessionEpoch) return@LaunchedEffect
        when (ev) {
            is QrResultEvent.Cancelled -> Unit
            is QrResultEvent.Error -> {
                if (ev.permanentlyDenied) {
                    controller.showAlert(
                        title = "Camera Permission Denied",
                        message = "Camera access was denied. Enable Camera permission in Android Settings to scan QR codes.",
                        confirmText = "Open Settings",
                        cancelText = "Cancel",
                        onConfirm = { controller.host.openAppSettings() }
                    )
                } else {
                    val msg = if (ev.message == "CAMERA_PERMISSION_DENIED") {
                        "Camera permission is required to scan QR codes."
                    } else {
                        ev.message
                    }
                    controller.showAlert("Scanner Unavailable", msg)
                }
            }
            is QrResultEvent.Success -> {
                when (val parsed = TotpEngine.parseOtpAuthUri(ev.qrValue)) {
                    is OtpAuthParseResult.Error -> controller.showAlert("Invalid QR Code", parsed.error)
                    is OtpAuthParseResult.Ok -> {
                        totpSecret = parsed.secret
                        totpAlgorithm = parsed.algorithm.takeIf { it != "SHA1" }
                        totpDigits = parsed.digits.takeIf { it != 6 }
                        totpPeriod = parsed.period.takeIf { it != 30 }
                        if (service.isBlank() && !parsed.issuer.isNullOrBlank()) service = parsed.issuer
                        if (username.isBlank() && !parsed.account.isNullOrBlank()) username = parsed.account
                        parsed.warning?.let { controller.showAlert("2FA Notice", it) }
                            ?: controller.showToast("2FA secret scanned")
                    }
                }
            }
        }
    }

    fun scanTotpQr() {
        if (loading || !controller.unlocked) return
        pendingQrRequestId = controller.requestQrScan("add_edit_2fa")
    }

    fun handleCreateTag() {
        if (loading) return
        val trimmed = newTagName.trim()
        if (trimmed.isEmpty()) {
            controller.showAlert("Invalid Tag", "Please enter a tag name.")
            return
        }
        val conflictBuiltIn = effectiveCats.any { it.name.equals(trimmed, ignoreCase = true) }
        val conflictCustom = workspaceCustomTags.any { it.equals(trimmed, ignoreCase = true) }
        if (conflictBuiltIn || conflictCustom) {
            controller.showAlert("Already Exists", "A tag named \"$trimmed\" already exists in this workspace.")
            return
        }
        val existingWsDrafts = draftCreatedTagsByWorkspace[workspace].orEmpty()
        if (existingWsDrafts.none { it.equals(trimmed, ignoreCase = true) }) {
            draftCreatedTagsByWorkspace[workspace] = existingWsDrafts + trimmed
        }
        selectedCustomTag = trimmed
        manuallySelectedTag = true
        showAddTagModal = false
        newTagName = ""
    }

    fun handleSave() {
        if (loading) return
        val vk = controller.vaultKey ?: return
        val trimmedService = service.trim()
        if (trimmedService.isEmpty()) {
            controller.showAlert(
                if (itemType == "note") "Note Title Required" else "Service Required",
                if (itemType == "note") "Please enter a title for your note." else "Please enter a service or website name."
            )
            return
        }
        if (itemType == "note" && notes.trim().isEmpty()) {
            controller.showAlert("Note Content Required", "Please write something in your note.")
            return
        }
        val hasPinOrCustom = loginPin.isNotBlank() || transactionPin.isNotBlank() ||
            otherPins.any { it.label.isNotBlank() && it.pin.isNotBlank() }
        if (itemType == "password" && password.isEmpty() && !hasPinOrCustom && totpSecret.isBlank()) {
            controller.showAlert("Password Required", "Please enter a password, 2FA secret, or at least one PIN / custom field.")
            return
        }

        val now = System.currentTimeMillis()
        val encodedOtherPins = PasswordItem.encodeCustomFields(otherPins)
        val normalizedTotp = if (itemType == "password" && totpSecret.isNotBlank()) {
            TotpEngine.normalizeAndValidateSecret(totpSecret) ?: run {
                controller.showAlert(
                    "Invalid 2FA Secret",
                    "Enter a valid Base32 secret key (at least 8 characters using A–Z and 2–7), or leave the field blank."
                )
                return
            }
        } else {
            null
        }

        val finalItem = if (itemType == "note") {
            PasswordItem(
                itemType = "note",
                service = trimmedService,
                username = "",
                password = "",
                notes = notes.trim(),
                category = selectedCategory,
                folder = selectedCustomTag,
                workspace = workspace,
                isFavorite = existing?.isFavorite,
                createdAt = existing?.createdAt ?: now,
                modifiedAt = now
            )
        } else {
            PasswordItem(
                itemType = "password",
                service = trimmedService,
                username = username.trim(),
                password = password,
                website = website.trim().takeIf { it.isNotEmpty() },
                notes = notes.trim().takeIf { it.isNotEmpty() },
                category = selectedCategory,
                folder = selectedCustomTag,
                workspace = workspace,
                loginPin = loginPin.trim().takeIf { it.isNotEmpty() },
                transactionPin = transactionPin.trim().takeIf { it.isNotEmpty() },
                otherPin = encodedOtherPins,
                totpSecret = normalizedTotp,
                totpBackupCodes = totpBackupCodes.trim().takeIf { it.isNotEmpty() },
                totpAlgorithm = if (normalizedTotp != null) totpAlgorithm else null,
                totpDigits = if (normalizedTotp != null) totpDigits else null,
                totpPeriod = if (normalizedTotp != null) totpPeriod else null,
                isFavorite = existing?.isFavorite,
                createdAt = existing?.createdAt ?: now,
                modifiedAt = now
            )
        }

        val draftTagsToPersist = draftCreatedTags.filter {
            it.equals(selectedCustomTag, ignoreCase = true)
        }
        loading = true
        val startEpoch = controller.sessionEpoch
        controller.mutateVaultAsync(
            onSuccess = {
                loading = false
                controller.clearEntryDraft(draftKey)
                if (!controller.unlocked || controller.sessionEpoch != startEpoch) return@mutateVaultAsync
                val label = if (itemType == "note") "Note" else "Password"
                controller.showToast(if (isEdit) "$label updated" else "$label saved")
                if (isEdit) {
                    controller.popBack()
                } else {
                    controller.replace(VaultRoute.Dashboard)
                }
            },
            onFailure = { e ->
                loading = false
                controller.showAlert("Error", e.message ?: "Failed to save item.")
            }
        ) { latestVault ->
            val withEntry = if (editItemId == null) {
                latestVault.copy(passwords = latestVault.passwords + finalItem)
            } else {
                val original = checkNotNull(originalItem) { "This entry is no longer available." }
                latestVault.replaceEditedPassword(original, finalItem)
            }
            if (draftTagsToPersist.isEmpty()) {
                withEntry
            } else {
                val currentTags = withEntry.getWorkspaceCustomTags(workspace).toMutableList()
                for (tag in draftTagsToPersist) {
                    if (currentTags.none { it.equals(tag, ignoreCase = true) }) {
                        currentTags.add(tag)
                    }
                }
                val nextWsMap = withEntry.workspaceCustomTags.toMutableMap()
                nextWsMap[workspace] = currentTags
                withEntry.copy(
                    workspaceCustomTags = nextWsMap,
                    customTags = if (workspace == "Personal") currentTags else withEntry.customTags
                )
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
            .padding(bottom = 16.dp)
    ) {
        val headerTitle = when {
            isEdit && itemType == "note" -> "Edit Secure Note"
            isEdit -> "Edit Password"
            itemType == "note" -> "Add Secure Note"
            else -> "Add Password"
        }
        VaultHeaderRow(
            title = headerTitle,
            onBack = {
                if (!loading) {
                    controller.clearEntryDraft(draftKey)
                    controller.popBack()
                }
            }
        )

        // Item Type Switcher (Add only, Bouncy Slide pill)
        if (!isEdit) {
            val haptics = LocalHapticFeedback.current
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(colors.inputBg)
                    .border(colors.borderWidth, colors.border, CircleShape)
                    .padding(4.dp)
            ) {
                val halfWidth = maxWidth / 2
                val pillOffset by animateDpAsState(
                    targetValue = if (itemType == "note") halfWidth else 0.dp,
                    animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMediumLow),
                    label = "bouncyPillOffset"
                )
                Box(
                    modifier = Modifier
                        .offset { IntOffset(pillOffset.roundToPx(), 0) }
                        .width(halfWidth)
                        .fillMaxHeight()
                        .shadow(if (theme.resolvedDark) 0.dp else 3.dp, CircleShape)
                        .clip(CircleShape)
                        .background(colors.card)
                )
                Row(modifier = Modifier.fillMaxSize()) {
                    listOf("password" to ("key-outline" to "Password"), "note" to ("document-text-outline" to "Secure Note"))
                        .forEach { (key, iconAndLabel) ->
                            val active = itemType == key
                            val tabInteraction = remember { MutableInteractionSource() }
                            val tabPressed by tabInteraction.collectIsPressedAsState()
                            val iconTint by animateColorAsState(
                                targetValue = if (active) colors.primary else colors.mutedText,
                                animationSpec = tween(180),
                                label = "addTypeIconTint"
                            )
                            val labelTint by animateColorAsState(
                                targetValue = if (active) colors.text else colors.mutedText,
                                animationSpec = tween(180),
                                label = "addTypeLabelTint"
                            )
                            val itemScale by animateFloatAsState(
                                targetValue = if (tabPressed) 0.94f else 1f,
                                animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium),
                                label = "addTypeScale"
                            )
                            val iconScale by animateFloatAsState(
                                targetValue = if (active) 1.12f else 1f,
                                animationSpec = spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMedium),
                                label = "addTypeIconScale"
                            )
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .scale(itemScale)
                                    .clickable(
                                        interactionSource = tabInteraction,
                                        indication = null
                                    ) {
                                        if (!active) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            itemType = key
                                        }
                                    },
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IonIcon(iconAndLabel.first, 16.dp, iconTint, Modifier.scale(iconScale))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = iconAndLabel.second,
                                    color = labelTint,
                                    fontSize = 14.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold
                                )
                            }
                        }
                }
            }
        }

        // Main Form Card
        val formShape = RoundedCornerShape(20.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(formShape)
                .background(colors.card)
                .then(if (theme.showBorders) Modifier.border(colors.borderWidth, colors.border, formShape) else Modifier)
                .padding(14.dp)
        ) {
            // Tags Selector
            Text("Tags *", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val orderedTags = remember(vault, workspace, selectedCustomTag, draftCreatedTags) {
                    vault.getOrderedWorkspaceTags(workspace, draftCreatedTags + listOfNotNull(selectedCustomTag))
                }
                orderedTags.forEach { tagEntry ->
                    when (tagEntry) {
                        is WorkspaceTagEntry.BuiltIn -> {
                            val cat = tagEntry.category
                            val isSel = selectedCustomTag == null && selectedCategory == cat.id
                            SoftSelectableChip(
                                label = cat.name,
                                isSelected = isSel,
                                onClick = {
                                    selectedCustomTag = null
                                    selectedCategory = cat.id
                                    manuallySelectedTag = true
                                }
                            )
                        }
                        is WorkspaceTagEntry.Custom -> {
                            val tagName = tagEntry.name
                            val isSel = selectedCustomTag?.equals(tagName, ignoreCase = true) == true
                            SoftSelectableChip(
                                label = tagEntry.displayLabel(orderedTags),
                                isSelected = isSel,
                                onClick = {
                                    selectedCustomTag = tagName
                                    manuallySelectedTag = true
                                }
                            )
                        }
                    }
                }

                // + New Tag dashed pill
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.card)
                        .clickable {
                            newTagName = ""
                            showAddTagModal = true
                        }
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        drawRoundRect(
                            color = colors.primary,
                            cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
                            style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f))
                        )
                    }
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IonIcon("add", 15.dp, colors.primary)
                        Text("New Tag", color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Title / Service
            Text(
                text = if (itemType == "note") "Note Title" else "Website / App name",
                color = colors.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            VaultTextField(
                value = service,
                onValueChange = { next ->
                    service = next
                    if (!isEdit && !manuallySelectedTag && next.trim().length >= 2) {
                        val detected = Categories.categorizeService(next)
                        if (effectiveCats.any { it.id == detected }) {
                            selectedCategory = detected
                        }
                    }
                },
                placeholder = if (itemType == "note") "e.g. Home Wi-Fi / Recovery Key" else "e.g. Google",
                modifier = Modifier.padding(bottom = 10.dp)
            )

            AnimatedContent(
                targetState = itemType,
                transitionSpec = {
                    (fadeIn(tween(200)) + expandVertically(
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                    )) togetherWith (fadeOut(tween(140)) + shrinkVertically(tween(150)))
                },
                label = "addItemTypeContent"
            ) { currentType ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (currentType == "note") {
                        Text("Note Content", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                        VaultTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            placeholder = "Write your encrypted note, license key, or memo...",
                            singleLine = false,
                            minHeight = 140.dp,
                            sensitiveInput = true,
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                    } else {
                        if (normalizedSuggestion != null) {
                            Row(
                                modifier = Modifier
                                    .padding(bottom = 10.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.primary.copy(alpha = 0.09f))
                                    .clickable { service = normalizedSuggestion }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                IonIcon("sparkles", 14.dp, colors.primary)
                                Text(
                                    "Use \"$normalizedSuggestion\" instead?",
                                    color = colors.primary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Text("Website / URL (Optional)", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                        VaultTextField(
                            value = website,
                            onValueChange = { website = it },
                            placeholder = "e.g. https://google.com",
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Uri
                            ),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )

                        Text("Username / Email", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                        VaultTextField(
                            value = username,
                            onValueChange = { username = it },
                            placeholder = "e.g. you@email.com",
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )

                        val pinPresent = loginPin.isNotBlank() || transactionPin.isNotBlank() || otherPins.isNotEmpty()
                        Text(
                            text = if (pinPresent) "Password (Optional if PIN/custom field provided)" else "Password",
                            color = colors.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        VaultTextField(
                            value = password,
                            onValueChange = { password = it },
                            placeholder = "Enter password",
                            isPassword = true,
                            passwordVisible = showPw,
                            onTogglePassword = { showPw = !showPw },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Password
                            )
                        )

                        SwipeToGenerateButton(
                            onGenerate = {
                                password = PasswordStrength.generateSecurePassword(16)
                                showPw = true
                            }
                        )

                        if (pwStrength != null) {
                            val sColor = Color(pwStrength.colorHex)
                            Column(modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(colors.border)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth((pwStrength.score.coerceAtLeast(8) / 100f))
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(sColor)
                                    )
                                }
                                Text(
                                    text = pwStrength.feedback,
                                    color = sColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }

                        Text("Notes", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                        VaultTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            placeholder = "Optional",
                            singleLine = false,
                            minHeight = 110.dp,
                            sensitiveInput = true,
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )

                        Text("2FA Secret Key (Optional)", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                        VaultTextField(
                    value = totpSecret,
                    onValueChange = { totpSecret = it.uppercase() },
                    placeholder = "e.g. JBSWY3DPEHPK3PXP",
                    sensitiveInput = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password
                    ),
                    trailingContent = {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickableNoRipple { scanTotpQr() },
                            contentAlignment = Alignment.Center
                        ) {
                            IonIcon("scan-outline", 18.dp, colors.primary, contentDescription = "Scan 2FA QR code")
                        }
                    },
                    modifier = Modifier.padding(bottom = 10.dp)
                )

                Text("2FA Backup / Recovery Codes (Optional)", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                VaultTextField(
                    value = totpBackupCodes,
                    onValueChange = { totpBackupCodes = it },
                    placeholder = "Paste one-time recovery codes (one per line)",
                    singleLine = false,
                    minHeight = 74.dp,
                    sensitiveInput = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.padding(bottom = 10.dp)
                )

                // Collapsible PINs & Custom Fields
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.inputBg)
                        .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                        .clickable { showPinSection = !showPinSection }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IonIcon("keypad", if (isEdit) 18.dp else 20.dp, colors.primary)
                        Text(
                            if (showPinSection) "Hide PINs & Custom Fields" else "Add PINs & Custom Fields",
                            color = colors.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IonIcon(if (showPinSection) "chevron-up" else "chevron-down", 18.dp, colors.mutedText)
                }

                if (showPinSection) {
                    Column(modifier = Modifier.padding(top = 12.dp)) {
                        Text("Login PIN", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                        VaultTextField(
                            value = loginPin,
                            onValueChange = { loginPin = it },
                            placeholder = "Optional",
                            isPassword = true,
                            passwordVisible = showLoginPin,
                            onTogglePassword = { showLoginPin = !showLoginPin },
                            sensitiveInput = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Password
                            ),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )

                        Text("Transaction PIN", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                        VaultTextField(
                            value = transactionPin,
                            onValueChange = { transactionPin = it },
                            placeholder = "Optional",
                            isPassword = true,
                            passwordVisible = showTxPin,
                            onTogglePassword = { showTxPin = !showTxPin },
                            sensitiveInput = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Password
                            ),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )

                        otherPins.forEachIndexed { idx, cf ->
                            val fieldKey = otherPinKeys.getOrElse(idx) { idx.toString() }
                            key(fieldKey) {
                            val isVis = showOtherPins[fieldKey] == true
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.inputBg.copy(alpha = 0.55f))
                                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    VaultTextField(
                                        value = cf.label,
                                        onValueChange = { otherPins[idx] = cf.copy(label = it) },
                                        placeholder = "Field label (e.g. ATM PIN)",
                                        minHeight = 38.dp,
                                        cornerRadius = 10.dp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (otherPins.size > 1) {
                                        if (idx > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(colors.card)
                                                    .clickable {
                                                        val tmp = otherPins[idx]
                                                        otherPins[idx] = otherPins[idx - 1]
                                                        otherPins[idx - 1] = tmp
                                                        val tmpKey = otherPinKeys[idx]
                                                        otherPinKeys[idx] = otherPinKeys[idx - 1]
                                                        otherPinKeys[idx - 1] = tmpKey
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) { IonIcon("arrow-up", 15.dp, colors.text, contentDescription = "Move field up") }
                                        }
                                        if (idx < otherPins.lastIndex) {
                                            Box(
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(colors.card)
                                                    .clickable {
                                                        val tmp = otherPins[idx]
                                                        otherPins[idx] = otherPins[idx + 1]
                                                        otherPins[idx + 1] = tmp
                                                        val tmpKey = otherPinKeys[idx]
                                                        otherPinKeys[idx] = otherPinKeys[idx + 1]
                                                        otherPinKeys[idx + 1] = tmpKey
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) { IonIcon("arrow-down", 15.dp, colors.text, contentDescription = "Move field down") }
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(colors.card)
                                            .clickable {
                                                showOtherPins.remove(fieldKey)
                                                if (idx in otherPinKeys.indices) otherPinKeys.removeAt(idx)
                                                otherPins.removeAt(idx)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) { IonIcon("trash-outline", 16.dp, Color(0xFFEF4444), contentDescription = "Remove custom field") }
                                }
                                VaultTextField(
                                    value = cf.pin,
                                    onValueChange = { otherPins[idx] = cf.copy(pin = it) },
                                    placeholder = "Value / PIN",
                                    isPassword = true,
                                    passwordVisible = isVis,
                                    onTogglePassword = { showOtherPins[fieldKey] = !isVis },
                                    sensitiveInput = true,
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.None,
                                        autoCorrectEnabled = false,
                                        keyboardType = KeyboardType.Password
                                    ),
                                    minHeight = 42.dp,
                                    cornerRadius = 10.dp
                                )
                            }
                            }
                        }

                        // Dashed Add Custom Field / PIN
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    otherPinKeys.add(java.util.UUID.randomUUID().toString())
                                    otherPins.add(CustomPinField("", ""))
                                }
                        ) {
                            Canvas(modifier = Modifier.matchParentSize()) {
                                drawRoundRect(
                                    color = colors.primary,
                                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f))
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IonIcon("add", 18.dp, colors.primary)
                                Spacer(Modifier.width(6.dp))
                                Text("Add Custom Field / PIN", color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text("Workspace", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
            Row(
                modifier = Modifier
                    .padding(bottom = 4.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                effectiveWorkspaces.forEach { ws ->
                    val isSel = workspace == ws
                    SoftSelectableChip(
                        label = ws,
                        isSelected = isSel,
                        onClick = {
                            if (workspace != ws) {
                                workspace = ws
                                selectedCustomTag = null
                            }
                        }
                    )
                }
            }

            // Submit CTA
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
                    .alpha(if (loading) 0.6f else 1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.primary)
                    .clickable(enabled = !loading) { handleSave() }
                    .padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (loading) "Saving..." else if (isEdit) "Save Changes" else "Save",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (showAddTagModal) {
        VaultDialog(onDismissRequest = { showAddTagModal = false }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .imePadding()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 380.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.dullCardBg)
                        .border(1.dp, colors.dullCardBorder, RoundedCornerShape(24.dp))
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.primary.copy(alpha = 0.094f)),
                                contentAlignment = Alignment.Center
                            ) { IonIcon("add", 20.dp, colors.primary) }
                            Text("Create New Tag", color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(colors.dullCancelBg)
                                .border(1.dp, colors.dullCancelBorder, CircleShape)
                                .clickable { showAddTagModal = false },
                            contentAlignment = Alignment.Center
                        ) { IonIcon("close", 18.dp, colors.mutedText) }
                    }

                    VaultTextField(
                        value = newTagName,
                        onValueChange = { newTagName = it.take(25) },
                        placeholder = "Tag name",
                        minHeight = 48.dp,
                        cornerRadius = 12.dp,
                        backgroundColor = colors.dullInputBg,
                        borderColor = colors.dullInputBorder,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.dullCancelBg)
                                .border(1.dp, colors.dullCancelBorder, RoundedCornerShape(12.dp))
                                .clickable { showAddTagModal = false },
                            contentAlignment = Alignment.Center
                        ) { Text("Cancel", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .alpha(if (loading) 0.5f else 1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.primary)
                                .clickable(enabled = !loading) { handleCreateTag() },
                            contentAlignment = Alignment.Center
                        ) { Text("Create", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}
