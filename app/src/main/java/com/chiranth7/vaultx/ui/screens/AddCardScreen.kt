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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.CardField
import com.chiranth7.vaultx.core.CardItem
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.SoftSelectableChip
import com.chiranth7.vaultx.ui.components.VaultHeaderRow
import com.chiranth7.vaultx.ui.components.VaultTextField
import com.chiranth7.vaultx.ui.components.parseHexColor

private data class CardDesign(val name: String, val gradient: Pair<String, String>) {
    val brush: Brush = Brush.linearGradient(
        listOf(parseHexColor(gradient.first), parseHexColor(gradient.second))
    )
}

private val CARD_DESIGNS = listOf(
    CardDesign("Midnight", "#141e30" to "#243b55"),
    CardDesign("Obsidian", "#000000" to "#2c3440"),
    CardDesign("Sapphire", "#1e3c72" to "#2a5298"),
    CardDesign("Emerald", "#0f382c" to "#11998e"),
    CardDesign("Crimson", "#3a1c22" to "#c0392b"),
    CardDesign("Violet", "#2e1052" to "#7f00ff"),
    CardDesign("Ocean", "#1a365d" to "#00b4db"),
    CardDesign("Steel", "#232526" to "#414345"),
    CardDesign("Blaze", "#4a0e17" to "#e65c00"),
    CardDesign("Cyber", "#16222f" to "#1976d2")
)

private val QUICK_FIELD_SUGGESTIONS = listOf("CVV", "PIN", "Issue Date", "Category", "Notes", "Date of Birth")

@Composable
fun AddCardScreen(
    controller: VaultAppController,
    initialWorkspace: String,
    editCardId: String? = null
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val vault = controller.vault

    val existingCard = remember(vault?.cards, editCardId) {
        editCardId?.let { targetId -> vault?.cards?.find { it.id == targetId } }
    }
    val isEdit = existingCard != null

    val initialExpiryField = remember(existingCard) {
        existingCard?.fields?.find {
            !it.isSensitive && (
                it.label.equals("Valid Thru", ignoreCase = true) ||
                    it.label.equals("Expiry", ignoreCase = true) ||
                    it.label.equals("Expiration", ignoreCase = true)
                )
        }
    }
    val initialCustomFields = remember(existingCard) {
        existingCard?.fields?.filterNot { it === initialExpiryField }.orEmpty()
    }

    val draftKey = remember(editCardId, initialWorkspace) { "${editCardId ?: "new"}::$initialWorkspace" }
    val draft = remember(draftKey) {
        controller.obtainCardDraft(draftKey) { d ->
            d.title = existingCard?.title.orEmpty()
            d.holderName = existingCard?.holderName.orEmpty()
            d.number = existingCard?.number.orEmpty()
            d.expiry = initialExpiryField?.value.orEmpty()
            val g = existingCard?.gradient ?: CARD_DESIGNS.first().gradient
            d.selectedGradient = "${g.first}|${g.second}"
            d.customFields.addAll(initialCustomFields)
            repeat(initialCustomFields.size) { d.fieldKeys.add(java.util.UUID.randomUUID().toString()) }
            d.workspace = existingCard?.effectiveWorkspace ?: initialWorkspace.ifBlank { controller.activeWorkspace }
            d.showAdditionalSection = initialCustomFields.isNotEmpty()
        }
    }

    var title by remember(draft) { mutableStateOf(draft.title) }
    var holderName by remember(draft) { mutableStateOf(draft.holderName) }
    var number by remember(draft) { mutableStateOf(draft.number) }
    var expiry by remember(draft) { mutableStateOf(draft.expiry) }
    var selectedGradient by remember(draft) {
        val parts = draft.selectedGradient.split("|")
        val grad = if (parts.size == 2) parts[0] to parts[1] else CARD_DESIGNS.first().gradient
        mutableStateOf(grad)
    }
    val customFields = remember(draft) {
        mutableStateListOf<CardField>().apply { addAll(draft.customFields) }
    }
    val fieldKeys = remember(draft) {
        mutableStateListOf<String>().apply { addAll(draft.fieldKeys) }
    }
    val revealedCustomFields = remember(editCardId) { mutableStateMapOf<String, Boolean>() }
    var workspace by remember(draft) { mutableStateOf(draft.workspace) }
    var showAdditionalSection by remember(draft) { mutableStateOf(draft.showAdditionalSection) }
    var loading by remember { mutableStateOf(false) }

    androidx.compose.runtime.SideEffect {
        draft.title = title
        draft.holderName = holderName
        draft.number = number
        draft.expiry = expiry
        draft.selectedGradient = "${selectedGradient.first}|${selectedGradient.second}"
        draft.customFields.clear()
        draft.customFields.addAll(customFields)
        draft.fieldKeys.clear()
        draft.fieldKeys.addAll(fieldKeys)
        draft.workspace = workspace
        draft.showAdditionalSection = showAdditionalSection
    }

    BackHandler(enabled = true) {
        if (!loading) {
            controller.clearCardDraft(draftKey)
            controller.popBack()
        }
    }

    LaunchedEffect(editCardId, existingCard) {
        if (editCardId != null && existingCard == null) {
            controller.showToast("Card not found")
            controller.popBack()
        }
    }

    val previewBrush = remember(selectedGradient) {
        CARD_DESIGNS.firstOrNull { it.gradient == selectedGradient }?.brush
            ?: Brush.linearGradient(
                listOf(parseHexColor(selectedGradient.first), parseHexColor(selectedGradient.second))
            )
    }

    val effectiveWorkspaces = remember(vault) {
        vault?.getEffectiveWorkspaces() ?: listOf("Personal", "Work")
    }

    val previewNumber = remember(number) {
        val clean = number.replace(Regex("\\s"), "")
        if (clean.isEmpty()) "•••• •••• •••• ••••"
        else clean.chunked(4).joinToString(" ")
    }

    fun addCustomField(prefillLabel: String = "") {
        fieldKeys.add(java.util.UUID.randomUUID().toString())
        customFields.add(
            CardField(
                label = prefillLabel,
                value = "",
                isSensitive = prefillLabel == "CVV" || prefillLabel == "PIN"
            )
        )
    }

    fun handleSave() {
        if (loading) return
        if (!controller.unlocked) return
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) {
            controller.showAlert("Title Required", "Please enter a name or title for this card.")
            return
        }

        val incomplete = customFields.indexOfFirst { it.label.isBlank() || it.value.isBlank() }
        if (incomplete >= 0) {
            val field = customFields[incomplete]
            showAdditionalSection = true
            val message = if (field.label.isBlank()) {
                "Enter a label for field ${incomplete + 1}, or remove the field."
            } else {
                "Enter a value for \"${field.label.trim()}\", or remove the field."
            }
            controller.showAlert("Incomplete card field", message)
            return
        }

        loading = true
        val finalFields = mutableListOf<CardField>()
        if (expiry.trim().isNotEmpty()) {
            finalFields.add(
                CardField(
                    label = initialExpiryField?.label ?: "Valid Thru",
                    value = expiry.trim(),
                    isSensitive = initialExpiryField?.isSensitive ?: false
                )
            )
        }
        customFields.forEach { cf ->
            finalFields.add(cf.copy(label = cf.label.trim(), value = cf.value.trim()))
        }

        val now = System.currentTimeMillis()
        val resolvedId = existingCard?.id ?: java.util.UUID.randomUUID().toString()
        val savedCard = CardItem(
            id = resolvedId,
            type = existingCard?.type ?: "custom",
            title = trimmedTitle,
            holderName = holderName.trim(),
            number = number.trim(),
            fields = finalFields,
            gradient = selectedGradient,
            createdAt = existingCard?.createdAt ?: now,
            folder = existingCard?.folder,
            workspace = com.chiranth7.vaultx.core.VaultData.normalizeWorkspaceName(workspace)
        )

        val startEpoch = controller.sessionEpoch
        controller.mutateVaultAsync(
            onSuccess = {
                loading = false
                controller.clearCardDraft(draftKey)
                if (!controller.unlocked || controller.sessionEpoch != startEpoch) return@mutateVaultAsync
                controller.showToast(if (isEdit) "Card updated" else "Card saved")
                controller.popBack()
            },
            onFailure = { e ->
                loading = false
                controller.showAlert("Save Failed", e.message ?: "Failed to save card.")
            }
        ) { latestVault ->
            val nextCards = if (existingCard != null) {
                latestVault.cards.map { if (it.id == existingCard.id) savedCard else it }
            } else {
                latestVault.cards + savedCard
            }
            latestVault.copy(cards = nextCards)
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
            .padding(bottom = 20.dp)
    ) {
        VaultHeaderRow(
            title = if (isEdit) "Edit Card" else "Add Card",
            onBack = {
                if (!loading) {
                    controller.clearCardDraft(draftKey)
                    controller.popBack()
                }
            }
        )

        // Compact Live Gradient Card Preview
        val previewShape = RoundedCornerShape(18.dp)
        val previewShadowTint = if (theme.resolvedDark) Color(0x55000000) else Color(0x1C0F172A)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(164.dp)
                .shadow(
                    elevation = if (theme.resolvedDark) 4.dp else 5.dp,
                    shape = previewShape,
                    ambientColor = previewShadowTint,
                    spotColor = previewShadowTint
                )
                .clip(previewShape)
                .background(previewBrush)
                .padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IonIcon("wallet-outline", 18.dp, Color.White.copy(alpha = 0.85f))
                    Text(
                        text = title.trim().ifEmpty { "Card Name" },
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IonIcon("wifi-outline", 20.dp, Color.White.copy(alpha = 0.7f), Modifier.rotate(90f))
            }

            Column {
                Text(
                    text = "CARD NUMBER / ID",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = previewNumber,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CARDHOLDER",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = holderName.trim().ifEmpty { "FULL NAME" }.uppercase(),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (expiry.trim().isNotEmpty()) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "VALID THRU",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = expiry.trim(),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // Sleek Inline Color Swatch Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CARD_DESIGNS.forEach { design ->
                val isSelected = selectedGradient == design.gradient
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(design.brush)
                        .then(
                            if (isSelected) Modifier.border(2.5.dp, colors.primary, CircleShape)
                            else Modifier.border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        )
                        .semantics {
                            contentDescription = "${design.name} card style"
                            role = Role.Button
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { selectedGradient = design.gradient },
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) IonIcon("checkmark", 15.dp, Color.White)
                }
            }
        }

        // Unified Main Form Card (matches AddEditScreen density & border theme rules)
        val formShape = RoundedCornerShape(20.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(formShape)
                .background(colors.card)
                .then(if (theme.showBorders) Modifier.border(colors.borderWidth, colors.border, formShape) else Modifier)
                .padding(14.dp)
        ) {
            Text("Card Name / Title *", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
            VaultTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = "e.g. Chase Sapphire, Driver License, Gym Card",
                modifier = Modifier.padding(bottom = 10.dp)
            )

            Text("Card Number / ID", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
            VaultTextField(
                value = number,
                onValueChange = { number = it },
                placeholder = "e.g. 4532 8921 0032 1982 or DL-1234567",
                sensitiveInput = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Password
                ),
                modifier = Modifier.padding(bottom = 10.dp)
            )

            Text("Cardholder Name", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
            VaultTextField(
                value = holderName,
                onValueChange = { holderName = it },
                placeholder = "Name as it appears on the card",
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                modifier = Modifier.padding(bottom = 10.dp)
            )

            Text("Valid Thru / Expiry (Optional)", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
            VaultTextField(
                value = expiry,
                onValueChange = { expiry = it.take(10) },
                placeholder = "MM/YY or YYYY",
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false
                ),
                modifier = Modifier.padding(bottom = 12.dp)
            )

            Text("Workspace", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
            Row(
                modifier = Modifier
                    .padding(bottom = 12.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                effectiveWorkspaces.forEach { ws ->
                    SoftSelectableChip(
                        label = ws,
                        isSelected = workspace == ws,
                        onClick = { workspace = ws }
                    )
                }
            }

            // Collapsible Additional Details (CVV, PIN, Notes)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.inputBg)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .clickable { showAdditionalSection = !showAdditionalSection }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IonIcon("card-outline", 18.dp, colors.primary)
                    Text(
                        text = if (showAdditionalSection) "Hide CVV, PIN & Extra Fields" else "Add CVV, PIN & Extra Fields",
                        color = colors.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                IonIcon(if (showAdditionalSection) "chevron-up" else "chevron-down", 18.dp, colors.mutedText)
            }

            AnimatedVisibility(
                visible = showAdditionalSection,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QUICK_FIELD_SUGGESTIONS.forEach { sug ->
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.inputBg)
                                    .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                                    .clickable { addCustomField(sug) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IonIcon("add-circle-outline", 14.dp, colors.primary)
                                Text(sug, color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.primary.copy(alpha = 0.1f))
                                .clickable { addCustomField() }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IonIcon("add", 14.dp, colors.primary)
                            Text("Custom", color = colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    customFields.forEachIndexed { idx, field ->
                        val fieldKey = fieldKeys.getOrElse(idx) { idx.toString() }
                        key(fieldKey) {
                        val valueVisible = revealedCustomFields[fieldKey] == true
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.inputBg)
                                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                VaultTextField(
                                    value = field.label,
                                    onValueChange = { customFields[idx] = field.copy(label = it) },
                                    placeholder = "Field label (required)",
                                    minHeight = 36.dp,
                                    cornerRadius = 8.dp,
                                    backgroundColor = colors.card,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.card)
                                        .semantics {
                                            contentDescription = if (field.isSensitive) "Mark field as plain" else "Mark field as sensitive"
                                            role = Role.Button
                                        }
                                        .clickable { customFields[idx] = field.copy(isSensitive = !field.isSensitive) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    IonIcon(
                                        if (field.isSensitive) "lock-closed" else "lock-open",
                                        15.dp,
                                        if (field.isSensitive) colors.primary else colors.mutedText
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.card)
                                        .semantics {
                                            contentDescription = "Remove field"
                                            role = Role.Button
                                        }
                                        .clickable {
                                            revealedCustomFields.remove(fieldKey)
                                            if (idx in fieldKeys.indices) fieldKeys.removeAt(idx)
                                            customFields.removeAt(idx)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    IonIcon("trash-outline", 16.dp, Color(0xFFE53935))
                                }
                            }

                            VaultTextField(
                                value = field.value,
                                onValueChange = { customFields[idx] = field.copy(value = it) },
                                placeholder = "Value (required)",
                                isPassword = field.isSensitive,
                                passwordVisible = !field.isSensitive || valueVisible,
                                onTogglePassword = if (field.isSensitive) {
                                    { revealedCustomFields[fieldKey] = !valueVisible }
                                } else null,
                                sensitiveInput = field.isSensitive,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.None,
                                    autoCorrectEnabled = false,
                                    keyboardType = if (field.isSensitive) KeyboardType.Password else KeyboardType.Text
                                ),
                                cornerRadius = 8.dp,
                                backgroundColor = colors.card
                            )
                        }
                        }
                    }
                }
            }
        }

        // Bottom CTA
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp)
                .alpha(if (loading) 0.6f else 1f)
                .clip(CircleShape)
                .background(colors.primary)
                .clickable(enabled = !loading) { handleSave() }
                .padding(vertical = 15.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (loading) "Saving..." else "Save",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}
