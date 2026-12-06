package com.chiranth7.vaultx.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chiranth7.vaultx.core.ThemeMode

@Immutable
data class VaultColors(
    val background: Color,
    val card: Color,
    val text: Color,
    val mutedText: Color,
    val inputBg: Color,
    val primary: Color,
    val border: Color,
    val cardBorder: Color,
    val statusBarBg: Color,
    val borderWidth: Dp,
    val cardBorderWidth: Dp,
    val dullCardBg: Color,
    val actionTileBg: Color,
    val dullCardBorder: Color,
    val dullInputBg: Color,
    val dullInputBorder: Color,
    val dullCancelBg: Color,
    val dullCancelBorder: Color
)

@Immutable
data class VaultThemeState(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val resolvedDark: Boolean = false,
    val showBorders: Boolean = false,
    val colors: VaultColors = lightVaultColors(false)
)

fun lightVaultColors(showBorders: Boolean): VaultColors {
    val borderColor = if (showBorders) Color(0xFFD0D6E2) else Color(0x0F0F172A)
    val bw = if (showBorders) 1.dp else 0.7.dp
    return VaultColors(
        background = Color(0xFFF6F7FB),      // Soft White canvas
        card = Color(0xFFFFFFFF),            // Crisp elevated white cards
        text = Color(0xFF151924),            // Soft deep slate ink
        mutedText = Color(0xFF6B7385),       // Balanced slate secondary text
        inputBg = Color(0xFFEDF0F7),         // Soft pill / input surface
        primary = Color(0xFF3B7DED),         // Soft Apple Blue accent
        border = borderColor,
        cardBorder = borderColor,
        statusBarBg = Color(0xFFF6F7FB),
        borderWidth = bw,
        cardBorderWidth = bw,
        dullCardBg = Color(0xFFFFFFFF),
        actionTileBg = Color(0xFFF4F6FA),
        dullCardBorder = Color(0xFFE5E9F0),
        dullInputBg = Color(0xFFF6F8FC),
        dullInputBorder = Color(0xFFE2E6EF),
        dullCancelBg = Color(0xFFF0F2F7),
        dullCancelBorder = Color(0xFFE2E6EF)
    )
}

fun darkVaultColors(showBorders: Boolean): VaultColors {
    val borderColor = if (showBorders) Color(0xFF3A3A3C) else Color(0x12FFFFFF)
    val bw = if (showBorders) 1.dp else 0.dp
    return VaultColors(
        background = Color(0xFF0E1015),
        card = Color(0xFF171A21),
        text = Color(0xFFF5F5F7),
        mutedText = Color(0xFF8E94A2),
        inputBg = Color(0xFF222631),
        primary = Color(0xFF4D96FF),
        border = borderColor,
        cardBorder = borderColor,
        statusBarBg = Color(0xFF0E1015),
        borderWidth = bw,
        cardBorderWidth = bw,
        dullCardBg = Color(0xFF1C2029),
        actionTileBg = Color(0x10FFFFFF),
        dullCardBorder = Color(0xFF2E3440),
        dullInputBg = Color(0xFF141820),
        dullInputBorder = Color(0xFF2E3440),
        dullCancelBg = Color(0xFF252A34),
        dullCancelBorder = Color(0xFF333A48)
    )
}

@Composable
private fun animThemeColor(target: Color, label: String): Color =
    animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = label
    ).value

@Composable
fun buildVaultThemeState(
    mode: ThemeMode,
    showBorders: Boolean
): VaultThemeState {
    val sysDark = isSystemInDarkTheme()
    val resolvedDark = when (mode) {
        ThemeMode.SYSTEM -> sysDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val target = if (resolvedDark) darkVaultColors(showBorders) else lightVaultColors(showBorders)
    val borderSpec = tween<Dp>(durationMillis = 220, easing = FastOutSlowInEasing)
    val animatedColors = VaultColors(
        background = animThemeColor(target.background, "bg"),
        card = animThemeColor(target.card, "card"),
        text = animThemeColor(target.text, "text"),
        mutedText = animThemeColor(target.mutedText, "mutedText"),
        inputBg = animThemeColor(target.inputBg, "inputBg"),
        primary = animThemeColor(target.primary, "primary"),
        border = animThemeColor(target.border, "border"),
        cardBorder = animThemeColor(target.cardBorder, "cardBorder"),
        statusBarBg = animThemeColor(target.statusBarBg, "statusBarBg"),
        borderWidth = animateDpAsState(target.borderWidth, borderSpec, label = "bw").value,
        cardBorderWidth = animateDpAsState(target.cardBorderWidth, borderSpec, label = "cbw").value,
        dullCardBg = animThemeColor(target.dullCardBg, "dullCardBg"),
        actionTileBg = animThemeColor(target.actionTileBg, "actionTileBg"),
        dullCardBorder = animThemeColor(target.dullCardBorder, "dullCardBorder"),
        dullInputBg = animThemeColor(target.dullInputBg, "dullInputBg"),
        dullInputBorder = animThemeColor(target.dullInputBorder, "dullInputBorder"),
        dullCancelBg = animThemeColor(target.dullCancelBg, "dullCancelBg"),
        dullCancelBorder = animThemeColor(target.dullCancelBorder, "dullCancelBorder")
    )
    return VaultThemeState(
        mode = mode,
        resolvedDark = resolvedDark,
        showBorders = showBorders,
        colors = animatedColors
    )
}

val LocalVaultTheme = staticCompositionLocalOf { VaultThemeState() }
