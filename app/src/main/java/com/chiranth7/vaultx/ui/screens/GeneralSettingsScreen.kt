package com.chiranth7.vaultx.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.Categories
import com.chiranth7.vaultx.core.FavoriteAccentColor
import com.chiranth7.vaultx.core.FavoriteIconStyle
import com.chiranth7.vaultx.core.ThemeMode
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.components.CustomizeTagsSheet
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.SectionHeaderText
import com.chiranth7.vaultx.ui.components.SegmentedCardContainer
import com.chiranth7.vaultx.ui.components.SegmentedListGroup
import com.chiranth7.vaultx.ui.components.SettingsIconBadge
import com.chiranth7.vaultx.ui.components.VaultDialog
import com.chiranth7.vaultx.ui.components.VaultHeaderRow
import com.chiranth7.vaultx.ui.components.VaultToggleSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun GeneralSettingsScreen(controller: VaultAppController) {
    val colors = LocalVaultTheme.current.colors
    val vault = controller.vault
    val activeWs = controller.activeWorkspace
    var showCategoryModal by remember { mutableStateOf(false) }
    var showCustomizeTagsSheet by remember { mutableStateOf(false) }
    var showFavoriteModal by remember { mutableStateOf(false) }
    var selectWorkspaceOnLogin by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        selectWorkspaceOnLogin = withContext(Dispatchers.IO) {
            controller.auth.isSelectWorkspaceOnLoginEnabled()
        }
    }

    val effectiveCats = remember(vault, activeWs) {
        Categories.getEffectiveCategories(
            vault?.getWorkspaceDeletedCategories(activeWs).orEmpty(),
            vault?.categoryOverrides.orEmpty()
        )
    }

    val fallbackCatName = remember(controller.defaultDeleteCategory, effectiveCats) {
        Categories.resolveDeletionTarget(controller.defaultDeleteCategory, effectiveCats).name
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(modifier = Modifier.padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 2.dp)) {
            VaultHeaderRow(
                title = "General",
                titleSizeSp = 24,
                backIconSize = 24.dp,
                onBack = { controller.popBack() }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp)
        ) {
            SectionHeaderText("Theme & Display", color = colors.primary, modifier = Modifier.padding(top = 4.dp))
            SegmentedListGroup {
                SegmentedCardContainer(index = 0, count = 3) {
                    // Theme 3-segment selector
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.padding(bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SettingsIconBadge(
                                icon = "color-palette-outline",
                                tint = colors.primary,
                                size = 38.dp,
                                iconSize = 18.dp,
                                cornerRadius = 12.dp
                            )
                            Column {
                                Text("Theme", color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Choose how VaultX appears on this device",
                                    color = colors.mutedText,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 1.dp)
                                )
                            }
                        }

                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.inputBg)
                                .padding(4.dp)
                        ) {
                            val segmentCount = ThemeMode.entries.size
                            val segmentWidth = maxWidth / segmentCount
                            val activeIndex = ThemeMode.entries.indexOf(controller.themeMode).coerceAtLeast(0)
                            val indicatorOffset by animateDpAsState(
                                targetValue = segmentWidth * activeIndex,
                                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                                label = "themeSegmentOffset"
                            )
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(indicatorOffset.roundToPx(), 0) }
                                    .width(segmentWidth)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.primary)
                            )
                            Row(modifier = Modifier.fillMaxWidth()) {
                                ThemeMode.entries.forEach { mode ->
                                    val isActive = controller.themeMode == mode
                                    val labelColor by animateColorAsState(
                                        targetValue = if (isActive) Color.White else colors.text,
                                        animationSpec = tween(durationMillis = 200),
                                        label = "themeLabelColor"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) { controller.updateThemeMode(mode) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = mode.name.lowercase().replaceFirstChar { it.uppercase() },
                                            color = labelColor,
                                            fontSize = 13.sp,
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SegmentedCardContainer(index = 1, count = 3) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 15.dp, horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsIconBadge(
                            icon = "square-outline",
                            tint = colors.primary,
                            size = 38.dp,
                            iconSize = 18.dp,
                            cornerRadius = 12.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Show Card Borders", color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Display solid bold borders instead of default light outlines",
                                color = colors.mutedText,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        VaultToggleSwitch(
                            checked = controller.showSolidBorders,
                            onCheckedChange = { controller.updateShowSolidBorders(it) },
                            accessibilityLabel = "Show Card Borders"
                        )
                    }
                }

                SegmentedCardContainer(index = 2, count = 3) {
                    val favColor = Color(controller.favoriteAccentColor.colorHex)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showFavoriteModal = true }
                            .padding(vertical = 15.dp, horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsIconBadge(
                            icon = controller.favoriteIconStyle.filledIcon,
                            tint = favColor,
                            size = 38.dp,
                            iconSize = 18.dp,
                            cornerRadius = 12.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Favorite Icon & Color", color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Customize pin shape and accent across your vault",
                                color = colors.mutedText,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(favColor)
                            )
                            Text(
                                controller.favoriteIconStyle.label,
                                color = favColor,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            IonIcon("chevron-forward", 16.dp, colors.mutedText)
                        }
                    }
                }
            }

            SectionHeaderText("Workspaces", color = colors.primary, modifier = Modifier.padding(top = 20.dp))
            SegmentedListGroup {
                SegmentedCardContainer(index = 0, count = 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 15.dp, horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsIconBadge(
                            icon = "grid-outline",
                            tint = Color(0xFF6366F1),
                            size = 38.dp,
                            iconSize = 18.dp,
                            cornerRadius = 12.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Select Workspace on Login", color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Prompt to choose workspace after unlocking",
                                color = colors.mutedText,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        VaultToggleSwitch(
                            checked = selectWorkspaceOnLogin,
                            onCheckedChange = { enabled ->
                                selectWorkspaceOnLogin = enabled
                                controller.auth.setSelectWorkspaceOnLoginEnabled(enabled)
                            },
                            accessibilityLabel = "Select Workspace on Login"
                        )
                    }
                }
            }

            SectionHeaderText("Tags & Categories", color = colors.primary, modifier = Modifier.padding(top = 20.dp))
            SegmentedListGroup {
                SegmentedCardContainer(index = 0, count = 2) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = vault != null) { showCustomizeTagsSheet = true }
                            .padding(vertical = 15.dp, horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsIconBadge(
                            icon = "swap-vertical-outline",
                            tint = Color(0xFF8B5CF6),
                            size = 38.dp,
                            iconSize = 18.dp,
                            cornerRadius = 12.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Customize & Reorder Tags", color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Rearrange, rename, add, or remove tags",
                                color = colors.mutedText,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        IonIcon("chevron-forward", 16.dp, colors.mutedText)
                    }
                }
                SegmentedCardContainer(index = 1, count = 2) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showCategoryModal = true }
                            .padding(vertical = 15.dp, horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsIconBadge(
                            icon = "pricetag-outline",
                            tint = Color(0xFF10B981),
                            size = 38.dp,
                            iconSize = 18.dp,
                            cornerRadius = 12.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Tag Deletion Target", color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Move items to \"$fallbackCatName\" when tag is removed",
                                color = colors.mutedText,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(fallbackCatName, color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            IonIcon("chevron-forward", 16.dp, colors.mutedText)
                        }
                    }
                }
            }
        }
    }

    if (showCustomizeTagsSheet && vault != null) {
        CustomizeTagsSheet(
            controller = controller,
            workspace = activeWs,
            onDismiss = { showCustomizeTagsSheet = false }
        )
    }

    if (showCategoryModal) {
        VaultDialog(onDismissRequest = { showCategoryModal = false }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showCategoryModal = false }
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(colors.dullCardBg)
                        .border(1.dp, colors.dullCardBorder, RoundedCornerShape(26.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .padding(20.dp)
                ) {
                    Text(
                        "Tag Deletion Target",
                        color = colors.text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp
                    )
                    Text(
                        "Select the default tag where passwords will go when you delete a tag",
                        color = colors.mutedText,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                    )

                    val resolvedSelectedId = Categories.resolveDeletionTarget(
                        controller.defaultDeleteCategory,
                        effectiveCats
                    ).id
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        effectiveCats.chunked(2).forEach { rowCats ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowCats.forEach { cat ->
                                    val isSelected = resolvedSelectedId == cat.id
                                    val label = cat.name
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) colors.primary.copy(alpha = 0.11f) else colors.inputBg)
                                            .border(
                                                1.dp,
                                                if (isSelected) colors.primary else colors.border,
                                                RoundedCornerShape(12.dp)
                                            )
                                            .clickable {
                                                controller.updateDefaultDeleteCategory(cat.id)
                                                showCategoryModal = false
                                            }
                                            .padding(vertical = 11.dp, horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (isSelected) colors.primary else colors.text,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isSelected) {
                                            Spacer(Modifier.width(6.dp))
                                            IonIcon("checkmark-circle", 18.dp, colors.primary)
                                        }
                                    }
                                }
                                if (rowCats.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .border(1.dp, colors.dullCardBorder, RoundedCornerShape(999.dp))
                            .clickable { showCategoryModal = false }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Cancel", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (showFavoriteModal) {
        val currentStyle = controller.favoriteIconStyle
        val currentAccent = controller.favoriteAccentColor
        val activeColor = Color(currentAccent.colorHex)
        VaultDialog(onDismissRequest = { showFavoriteModal = false }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showFavoriteModal = false }
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(colors.dullCardBg)
                        .border(1.dp, colors.dullCardBorder, RoundedCornerShape(26.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Favorite Style",
                                color = colors.text,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp
                            )
                            Text(
                                "Applies to Vault, Filter & Search",
                                color = colors.mutedText,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(activeColor.copy(alpha = 0.14f))
                                .border(1.dp, activeColor.copy(alpha = 0.28f), CircleShape)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IonIcon(currentStyle.filledIcon, 16.dp, activeColor)
                            Text(
                                "${currentStyle.label} \u00B7 ${currentAccent.label}",
                                color = activeColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    Text(
                        "Icon Shape",
                        color = colors.mutedText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FavoriteIconStyle.entries.forEach { style ->
                            val isSelected = style == currentStyle
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (isSelected) activeColor.copy(alpha = 0.13f) else colors.inputBg)
                                    .border(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) activeColor else colors.border,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable { controller.updateFavoriteIconStyle(style) }
                                    .padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                IonIcon(
                                    name = if (isSelected) style.filledIcon else style.outlineIcon,
                                    size = 20.dp,
                                    color = if (isSelected) activeColor else colors.text
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = style.label,
                                    color = if (isSelected) activeColor else colors.mutedText,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    Text(
                        "Accent Color",
                        color = colors.mutedText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FavoriteAccentColor.entries.forEach { accent ->
                            val swatch = Color(accent.colorHex)
                            val isSelected = accent == currentAccent
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { controller.updateFavoriteAccentColor(accent) }
                                    .padding(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .then(
                                            if (isSelected) {
                                                Modifier.border(2.5.dp, colors.text, CircleShape)
                                            } else Modifier
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        IonIcon("checkmark", 17.dp, Color.White)
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = accent.label,
                                    color = if (isSelected) swatch else colors.mutedText,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.primary)
                            .clickable { showFavoriteModal = false }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Done", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
