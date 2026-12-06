package com.chiranth7.vaultx.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.chiranth7.vaultx.core.ServiceIcons

fun parseHexColor(hex: String, fallback: Color = Color(0xFF4D96FF)): Color {
    return try {
        val clean = hex.trim().removePrefix("#")
        val value = when (clean.length) {
            6 -> 0xFF000000L or clean.toLong(16)
            8 -> clean.toLong(16)
            else -> return fallback
        }
        Color(value)
    } catch (_: Exception) {
        fallback
    }
}

private val SEGMENT_OUTER_CORNER = 18.dp
private val SEGMENT_INNER_CORNER = 6.dp

@Composable
fun segmentedRowShape(
    index: Int,
    count: Int,
    expanded: Boolean = false
): Shape {
    val safeCount = count.coerceAtLeast(1)
    val isFirst = expanded || index <= 0
    val isLast = expanded || index >= safeCount - 1
    return remember(isFirst, isLast) {
        val top = if (isFirst) SEGMENT_OUTER_CORNER else SEGMENT_INNER_CORNER
        val bottom = if (isLast) SEGMENT_OUTER_CORNER else SEGMENT_INNER_CORNER
        RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    }
}

@Composable
fun SegmentedListGroup(
    modifier: Modifier = Modifier,
    spacing: Dp = 3.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content
    )
}

@Composable
fun SegmentedCardContainer(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    rounding: Float = 0f,
    content: @Composable ColumnScope.() -> Unit
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val shape = segmentedRowShape(index = index, count = count, expanded = rounding >= 0.5f)
    val elev = if (theme.resolvedDark) 0.dp else 3.dp
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = elev,
                shape = shape,
                ambientColor = Color(0x140F172A),
                spotColor = Color(0x120F172A)
            )
            .clip(shape)
            .background(colors.card)
            .then(
                if (theme.showBorders || !theme.resolvedDark) {
                    Modifier.border(colors.cardBorderWidth, colors.cardBorder, shape)
                } else Modifier
            ),
        content = content
    )
}

@Composable
fun SettingsIconBadge(
    icon: String,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 19.dp,
    cornerRadius: Dp = 13.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(tint.copy(alpha = 0.11f)),
        contentAlignment = Alignment.Center
    ) {
        IonIcon(icon, iconSize, tint)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SoftSelectableChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String? = null,
    iconColor: Color? = null,
    count: Int? = null,
    onLongClick: (() -> Unit)? = null
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val targetBg = when {
        isSelected && theme.resolvedDark -> Color(0x2E4D96FF)
        isSelected -> colors.primary.copy(alpha = 0.14f)
        else -> colors.card
    }
    val targetBorder = when {
        isSelected && theme.showBorders && theme.resolvedDark -> Color(0xFF4D96FF)
        isSelected -> colors.primary.copy(alpha = 0.35f)
        else -> colors.border
    }
    val targetContentTint = if (isSelected) colors.primary else colors.text
    val targetIconTint = iconColor ?: if (isSelected) colors.primary else colors.mutedText
    val targetBadgeBg = when {
        isSelected && theme.resolvedDark -> Color(0x3D4D96FF)
        isSelected -> colors.primary.copy(alpha = 0.18f)
        theme.resolvedDark -> Color(0x1AFFFFFF)
        else -> Color(0x0F0F172A)
    }
    val targetBadgeTextColor = if (isSelected) colors.primary else colors.mutedText

    val chipBg by animateColorAsState(targetBg, tween(200), label = "chipBg")
    val borderCol by animateColorAsState(targetBorder, tween(200), label = "chipBorder")
    val contentTint by animateColorAsState(targetContentTint, tween(180), label = "chipText")
    val resolvedIconTint by animateColorAsState(targetIconTint, tween(180), label = "chipIcon")
    val badgeBg by animateColorAsState(targetBadgeBg, tween(200), label = "chipBadge")
    val badgeTextCol by animateColorAsState(targetBadgeTextColor, tween(180), label = "chipBadgeText")

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
        label = "chipPressScale"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (isSelected) 1.07f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "chipIconScale"
    )
    val horizontalPad by animateDpAsState(
        targetValue = if (isSelected) 15.dp else 13.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "chipHorizPad"
    )

    Row(
        modifier = modifier
            .scale(pressScale)
            .shadow(
                elevation = if (!isSelected && !theme.resolvedDark) 2.dp else 0.dp,
                shape = CircleShape,
                ambientColor = Color(0x100F172A),
                spotColor = Color(0x100F172A)
            )
            .clip(CircleShape)
            .background(chipBg)
            .then(
                if (theme.showBorders || !theme.resolvedDark || isSelected) {
                    Modifier.border(if (isSelected) 1.2.dp else colors.borderWidth, borderCol, CircleShape)
                } else Modifier
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    if (!isSelected) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onClick()
                },
                onLongClick = onLongClick
            )
            .padding(horizontal = horizontalPad, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (icon != null) {
            IonIcon(
                name = icon,
                size = 16.dp,
                color = resolvedIconTint,
                modifier = Modifier.scale(iconScale)
            )
        }
        if (label.isNotEmpty()) {
            Text(
                text = label,
                color = contentTint,
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1
            )
        }
        if (count != null) {
            Box(
                modifier = Modifier
                    .widthIn(min = 20.dp)
                    .height(20.dp)
                    .clip(CircleShape)
                    .background(badgeBg)
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = count.toString(),
                    color = badgeTextCol,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun VaultCircleBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String = "chevron-back",
    iconSize: Dp = 20.dp
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "backBtnScale"
    )
    val a11yLabel = if (icon == "close") "Close" else "Back"
    val borderColor = if (theme.resolvedDark) Color(0x26FFFFFF) else colors.border

    Box(
        modifier = modifier
            .size(44.dp)
            .scale(scale)
            .shadow(
                elevation = if (theme.resolvedDark) 0.dp else 4.dp,
                shape = CircleShape,
                ambientColor = Color(0x140F172A),
                spotColor = Color(0x120F172A)
            )
            .clip(CircleShape)
            .background(colors.card)
            .border(colors.borderWidth, borderColor, CircleShape)
            .semantics {
                contentDescription = a11yLabel
                role = Role.Button
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        IonIcon(
            name = icon,
            size = iconSize,
            color = colors.text,
            modifier = Modifier.offset(x = if (icon == "chevron-back") (-1).dp else 0.dp)
        )
    }
}

/**
 * Attaches click handling without a rectangular touch-ripple indication.
 */
@Composable
fun Modifier.clickableNoRipple(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = clickable(
    interactionSource = remember { MutableInteractionSource() },
    indication = null,
    enabled = enabled,
    onClick = onClick
)

/**
 * Circular inline search-bar clear button with a 36.dp hit target.
 */
@Composable
fun VaultSearchClearButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 18.dp
) {
    val colors = LocalVaultTheme.current.colors
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .semantics {
                contentDescription = "Clear search"
                role = Role.Button
            }
            .clickableNoRipple(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        IonIcon(
            name = "close-circle",
            size = iconSize,
            color = colors.mutedText
        )
    }
}

@Composable
fun VaultHeaderRow(
    title: String,
    onBack: (() -> Unit)? = null,
    backIcon: String = "chevron-back",
    backIconSize: Dp = 20.dp,
    titleSizeSp: Int = 20,
    rightContent: (@Composable () -> Unit)? = null
) {
    val colors = LocalVaultTheme.current.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (onBack != null) {
            VaultCircleBackButton(
                onClick = onBack,
                icon = backIcon,
                iconSize = backIconSize
            )
        } else {
            Spacer(Modifier.size(44.dp))
        }

        Text(
            text = title,
            color = colors.text,
            fontSize = titleSizeSp.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
        )

        if (rightContent != null) {
            rightContent()
        } else {
            Spacer(Modifier.size(44.dp))
        }
    }
}

@Composable
fun SectionHeaderText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color? = null
) {
    val colors = LocalVaultTheme.current.colors
    Text(
        text = text.uppercase(),
        color = color ?: colors.mutedText,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        modifier = modifier.padding(start = 4.dp, bottom = 8.dp)
    )
}

@Composable
fun GroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val shape = RoundedCornerShape(22.dp)
    val elev = if (theme.resolvedDark) 0.dp else 4.dp
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = elev,
                shape = shape,
                ambientColor = Color(0x140F172A),
                spotColor = Color(0x120F172A)
            )
            .clip(shape)
            .background(colors.card)
            .then(
                if (theme.showBorders || !theme.resolvedDark) {
                    Modifier.border(colors.cardBorderWidth, colors.cardBorder, shape)
                } else Modifier
            )
    ) {
        content()
    }
}

@Composable
fun VaultDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(LocalVaultTheme.current.colors.border)
    )
}

@Composable
fun ServiceIconBadge(
    service: String,
    isNote: Boolean = false,
    badgeSize: Dp = 42.dp,
    iconSize: Dp = 20.dp
) {
    val theme = LocalVaultTheme.current
    val fallback = if (isNote) Color(0xFFF59E0B) else theme.colors.primary
    val accent = if (isNote) Color(0xFFF59E0B) else parseHexColor(
        ServiceIcons.getServiceColor(service, theme.resolvedDark),
        fallback
    )
    val iconName = if (isNote) "document-text" else ServiceIcons.getServiceIcon(service)
    Box(
        modifier = Modifier
            .size(badgeSize)
            .clip(RoundedCornerShape((badgeSize.value * 0.30f).dp))
            .background(accent.copy(alpha = 0.094f)),
        contentAlignment = Alignment.Center
    ) {
        IonIcon(name = iconName, size = iconSize, color = accent)
    }
}

val LocalUserActivityCallback = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
fun VaultTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    minHeight: Dp = 50.dp,
    cornerRadius: Dp = 14.dp,
    singleLine: Boolean = true,
    isPassword: Boolean = false,
    passwordVisible: Boolean = false,
    onTogglePassword: (() -> Unit)? = null,
    backgroundColor: Color? = null,
    borderColor: Color? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    textStyle: TextStyle? = null,
    sensitiveInput: Boolean = false
) {
    val theme = LocalVaultTheme.current
    val onUserActivity = LocalUserActivityCallback.current
    val colors = theme.colors
    val resolvedBg = backgroundColor ?: colors.inputBg
    val resolvedBorder = borderColor ?: colors.border
    val shape = RoundedCornerShape(cornerRadius)
    val visual = if (isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None
    val resolvedTextStyle = (textStyle ?: TextStyle(
        color = colors.text,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium
    )).copy(color = colors.text)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(resolvedBg, shape)
            .then(
                if (theme.showBorders || resolvedBorder != Color.Transparent) {
                    Modifier.border(colors.borderWidth, resolvedBorder, shape)
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .padding(horizontal = 14.dp, vertical = if (singleLine) 0.dp else 12.dp)
            .then(if (singleLine) Modifier.height(minHeight) else Modifier),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top
    ) {
        if (leadingContent != null) {
            Box(modifier = Modifier.padding(end = 10.dp)) {
                leadingContent()
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .then(if (!singleLine) Modifier.heightIn(min = minHeight - 24.dp) else Modifier),
            contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = colors.mutedText,
                    fontSize = resolvedTextStyle.fontSize,
                    fontWeight = FontWeight.Normal,
                    maxLines = if (singleLine) 1 else 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            WithIncognitoKeyboard(enabled = sensitiveInput || isPassword) {
                BasicTextField(
                    value = value,
                    onValueChange = {
                        onUserActivity?.invoke()
                        onValueChange(it)
                    },
                    singleLine = singleLine,
                    visualTransformation = visual,
                    textStyle = resolvedTextStyle,
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (isPassword && onTogglePassword != null) {
            val toggleLabel = if (passwordVisible) "Hide password" else "Show password"
            Box(
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .semantics {
                        contentDescription = toggleLabel
                        role = Role.Button
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onTogglePassword
                    ),
                contentAlignment = Alignment.Center
            ) {
                IonIcon(
                    name = if (passwordVisible) "eye-off" else "eye",
                    size = 18.dp,
                    color = colors.mutedText
                )
            }
        }

        if (trailingContent != null) {
            Box(modifier = Modifier.padding(start = 8.dp)) {
                trailingContent()
            }
        }
    }
}

@Composable
fun RowScope.ActionTileCard(
    icon: String,
    label: String,
    iconTint: Color,
    iconBg: Color,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val shape = RoundedCornerShape(16.dp)
    val bgColor = if (isDestructive) Color(0x0FEF4444) else colors.actionTileBg
    val borderColor = if (isDestructive && !theme.showBorders) Color(0x33EF4444) else colors.border

    Row(
        modifier = Modifier
            .weight(1f)
            .clip(shape)
            .background(bgColor)
            .then(
                if (theme.showBorders || isDestructive) {
                    Modifier.border(
                        if (isDestructive && !theme.showBorders) 1.dp else colors.borderWidth,
                        borderColor,
                        shape
                    )
                } else Modifier
            )
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            IonIcon(icon, 18.dp, iconTint)
        }
        Text(
            text = label,
            color = if (isDestructive) Color(0xFFEF4444) else colors.text,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

val LocalBlockScreenshots = staticCompositionLocalOf { true }
val LocalVaultToastState = staticCompositionLocalOf<Pair<String?, () -> Unit>?> { null }

@Composable
fun VaultDialog(
    onDismissRequest: () -> Unit,
    showToastOverlay: Boolean = true,
    content: @Composable () -> Unit
) {
    val theme = LocalVaultTheme.current
    val blockScreenshots = LocalBlockScreenshots.current
    val toastState = LocalVaultToastState.current
    val onDialogVisibility = LocalDialogVisibilityCallback.current
    DisposableEffect(onDialogVisibility) {
        onDialogVisibility?.invoke(1)
        onDispose {
            onDialogVisibility?.invoke(-1)
        }
    }
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.let { win ->
                applyWindowTapjackingGuards(win, blockScreenshots)
                WindowCompat.setDecorFitsSystemWindows(win, false)
                win.statusBarColor = android.graphics.Color.TRANSPARENT
                win.navigationBarColor = android.graphics.Color.TRANSPARENT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    win.isStatusBarContrastEnforced = false
                    win.isNavigationBarContrastEnforced = false
                }
                win.setDimAmount(0f)
                WindowInsetsControllerCompat(win, win.decorView).apply {
                    isAppearanceLightStatusBars = !theme.resolvedDark
                    isAppearanceLightNavigationBars = !theme.resolvedDark
                }
            }
        }
        val onUserActivity = LocalUserActivityCallback.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(onUserActivity) {
                    if (onUserActivity == null) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            onUserActivity()
                        }
                    }
                }
        ) {
            content()
            if (showToastOverlay && toastState != null) {
                ToastOverlay(
                    message = toastState.first,
                    onDismiss = toastState.second,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
        }
    }
}
