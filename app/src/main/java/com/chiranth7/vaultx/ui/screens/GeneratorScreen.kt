package com.chiranth7.vaultx.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.GeneratePasswordOptions
import com.chiranth7.vaultx.core.PasswordStrength
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.components.BottomTab
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.VaultDivider
import com.chiranth7.vaultx.ui.components.VaultToggleSwitch
import kotlin.math.roundToInt

private const val MIN_PW_LENGTH = 8
private const val MAX_PW_LENGTH = 64
private val SLIDER_TICKS = listOf(8, 16, 24, 32, 40, 48, 56, 64)

private val RightArrowShape = GenericShape { size, _ ->
    moveTo(0f, 0f)
    lineTo(size.width, size.height / 2f)
    lineTo(0f, size.height)
    close()
}

@Composable
fun GeneratorScreen(controller: VaultAppController) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors

    val length = controller.generatorLength
    val useUpper = controller.generatorUseUpper
    val useLower = controller.generatorUseLower
    val useNumbers = controller.generatorUseNumbers
    val useSymbols = controller.generatorUseSymbols
    val generatedPassword = controller.activeGeneratedPassword
    var isDragging by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    LaunchedEffect(controller.scrollToTopTick) {
        if (controller.scrollToTopTab == BottomTab.GENERATE) {
            scrollState.animateScrollTo(0)
        }
    }

    fun regenerate(
        targetLen: Int = length,
        u: Boolean = useUpper,
        l: Boolean = useLower,
        n: Boolean = useNumbers,
        s: Boolean = useSymbols
    ) {
        val next = PasswordStrength.generateSecurePassword(
            length = targetLen,
            options = GeneratePasswordOptions(uppercase = u, lowercase = l, numbers = n, symbols = s)
        )
        controller.updateActiveGeneratedPassword(next)
    }

    LaunchedEffect(Unit) {
        if (controller.activeGeneratedPassword.isEmpty()) {
            regenerate()
        }
    }

    val strength = remember(generatedPassword) {
        PasswordStrength.checkPasswordStrength(generatedPassword)
    }
    val strengthColor = Color(strength.colorHex)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(scrollState, enabled = !isDragging)
            .padding(horizontal = 20.dp)
            .padding(top = 14.dp, bottom = 148.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Generator",
                color = colors.text,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp
            )
        }

        // Generated Password Card
        val cardShape = RoundedCornerShape(22.dp)
        val cardElev = if (theme.resolvedDark) 0.dp else 4.dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .heightIn(min = 188.dp)
                .shadow(cardElev, cardShape, ambientColor = Color(0x140F172A), spotColor = Color(0x120F172A))
                .clip(cardShape)
                .background(colors.card)
                .then(
                    if (theme.showBorders || !theme.resolvedDark) Modifier.border(colors.cardBorderWidth, colors.cardBorder, cardShape)
                    else Modifier.border(0.6.dp, colors.border, cardShape)
                )
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IonIcon("key", 16.dp, colors.primary)
                    Text(
                        text = "GENERATED PASSWORD",
                        color = colors.mutedText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { regenerate() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IonIcon("refresh", 16.dp, colors.primary)
                    Text("Regenerate", color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Monospace password box
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 84.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.inputBg)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { controller.copyGeneratedPassword() }
                ) {
                    Text(
                        text = generatedPassword,
                        color = colors.text,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.5.sp
                    )
                }
                val isCopied = controller.generatedCopiedRecently
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isCopied) Color(0xFF10B981) else colors.primary)
                        .clickable { controller.copyGeneratedPassword() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    IonIcon(if (isCopied) "checkmark" else "copy-outline", 16.dp, Color.White)
                    Text(
                        text = if (isCopied) "Copied" else "Copy",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Strength Meter
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Strength", color = colors.mutedText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(strength.strength.label, color = strengthColor, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            }
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.border)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((strength.score.coerceAtLeast(10) / 100f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(strengthColor)
                )
            }
        }

        // 2-Column Options Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp)
                .shadow(cardElev, cardShape, ambientColor = Color(0x140F172A), spotColor = Color(0x120F172A))
                .clip(cardShape)
                .background(colors.card)
                .then(
                    if (theme.showBorders || !theme.resolvedDark) Modifier.border(colors.cardBorderWidth, colors.cardBorder, cardShape)
                    else Modifier.border(0.6.dp, colors.border, cardShape)
                )
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
            ) {
                // Left column: Character Types
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp)
                ) {
                    Text(
                        text = "Character Types",
                        color = colors.text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    CharTypeRow(
                        glyph = "A",
                        label = "Uppercase",
                        sample = "A, B, C, D...",
                        checked = useUpper,
                        onCheckedChange = {
                            if (!it && listOf(useLower, useNumbers, useSymbols).count { b -> b } == 0) {
                                controller.showAlert("Requirement", "At least one character type must remain selected.")
                            } else {
                                controller.updateGeneratorOptions(useUpper = it)
                                regenerate(length, it, useLower, useNumbers, useSymbols)
                            }
                        }
                    )
                    VaultDivider()
                    CharTypeRow(
                        glyph = "a",
                        label = "Lowercase",
                        sample = "a, b, c, d...",
                        checked = useLower,
                        onCheckedChange = {
                            if (!it && listOf(useUpper, useNumbers, useSymbols).count { b -> b } == 0) {
                                controller.showAlert("Requirement", "At least one character type must remain selected.")
                            } else {
                                controller.updateGeneratorOptions(useLower = it)
                                regenerate(length, useUpper, it, useNumbers, useSymbols)
                            }
                        }
                    )
                    VaultDivider()
                    CharTypeRow(
                        glyph = "1",
                        label = "Numbers",
                        sample = "0, 1, 2, 3...",
                        checked = useNumbers,
                        onCheckedChange = {
                            if (!it && listOf(useUpper, useLower, useSymbols).count { b -> b } == 0) {
                                controller.showAlert("Requirement", "At least one character type must remain selected.")
                            } else {
                                controller.updateGeneratorOptions(useNumbers = it)
                                regenerate(length, useUpper, useLower, it, useSymbols)
                            }
                        }
                    )
                    VaultDivider()
                    CharTypeRow(
                        glyph = "#",
                        label = "Symbols",
                        sample = "! @ # $ % & *",
                        checked = useSymbols,
                        onCheckedChange = {
                            if (!it && listOf(useUpper, useLower, useNumbers).count { b -> b } == 0) {
                                controller.showAlert("Requirement", "At least one character type must remain selected.")
                            } else {
                                controller.updateGeneratorOptions(useSymbols = it)
                                regenerate(length, useUpper, useLower, useNumbers, it)
                            }
                        }
                    )
                }

                // Vertical Divider
                Box(
                    modifier = Modifier
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                        .width(1.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(1.dp))
                        .background(colors.border)
                )

                // Right column: M2 Vertical Length Slider
                Column(
                    modifier = Modifier
                        .width(88.dp)
                        .fillMaxHeight()
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "LENGTH",
                            color = colors.mutedText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp
                        )
                        Box(
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.primary.copy(alpha = 0.094f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = length.toString(),
                                color = colors.primary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }

                    Text("64", color = colors.mutedText, fontSize = 10.sp, fontWeight = FontWeight.Bold)

                    Material2VerticalLengthSlider(
                        value = length,
                        isDragging = isDragging,
                        onDragChange = { isDragging = it },
                        onValueChange = { nextLen ->
                            if (nextLen != length) {
                                controller.updateGeneratorOptions(length = nextLen)
                                regenerate(nextLen, useUpper, useLower, useNumbers, useSymbols)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 4.dp)
                    )

                    Text("8", color = colors.mutedText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun CharTypeRow(
    glyph: String,
    label: String,
    sample: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.primary.copy(alpha = 0.094f)),
            contentAlignment = Alignment.Center
        ) {
            Text(glyph, color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Black)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(sample, color = colors.mutedText, fontSize = 10.sp)
        }
        VaultToggleSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            accessibilityLabel = label
        )
    }
}

@Composable
private fun Material2VerticalLengthSlider(
    value: Int,
    isDragging: Boolean,
    onDragChange: (Boolean) -> Unit,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalVaultTheme.current.colors
    val density = LocalDensity.current
    var trackHeightPx by remember { mutableFloatStateOf(with(density) { 148.dp.toPx() }) }
    val insetPx = with(density) { 10.dp.toPx() }
    val usableHeightPx = (trackHeightPx - insetPx * 2f).coerceAtLeast(20f)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnDragChange by rememberUpdatedState(onDragChange)
    val currentTrackHeightPx by rememberUpdatedState(trackHeightPx)
    val currentUsableHeightPx by rememberUpdatedState(usableHeightPx)

    fun lengthFromY(yPx: Float): Int {
        val ratio = ((currentTrackHeightPx - insetPx - yPx) / currentUsableHeightPx).coerceIn(0f, 1f)
        return (MIN_PW_LENGTH + (ratio * (MAX_PW_LENGTH - MIN_PW_LENGTH)).roundToInt())
            .coerceIn(MIN_PW_LENGTH, MAX_PW_LENGTH)
    }

    val progress = ((value - MIN_PW_LENGTH).toFloat() / (MAX_PW_LENGTH - MIN_PW_LENGTH)).coerceIn(0f, 1f)
    val thumbCenterFromBottomPx = insetPx + progress * usableHeightPx
    val thumbBottomOffsetDp = with(density) { (thumbCenterFromBottomPx - 11.dp.toPx()).toDp() }
    val activeTrackHeightDp = with(density) { (insetPx + progress * usableHeightPx).coerceAtLeast(4.dp.toPx()).toDp() }

    Box(
        modifier = modifier
            .width(60.dp)
            .heightIn(min = 148.dp)
            .onSizeChanged { trackHeightPx = it.height.toFloat() }
            .pointerInput(usableHeightPx) {
                detectTapGestures { offset ->
                    currentOnValueChange(lengthFromY(offset.y))
                }
            }
            .pointerInput(usableHeightPx) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        currentOnDragChange(true)
                        currentOnValueChange(lengthFromY(offset.y))
                    },
                    onDragEnd = { currentOnDragChange(false) },
                    onDragCancel = { currentOnDragChange(false) },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        currentOnValueChange(lengthFromY(change.position.y))
                    }
                )
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        // Inactive Track
        Box(
            modifier = Modifier
                .padding(vertical = 10.dp)
                .width(4.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(colors.border)
        )

        // Active Track
        Box(
            modifier = Modifier
                .padding(bottom = 10.dp)
                .width(4.dp)
                .height(activeTrackHeightDp - 10.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colors.primary)
        )

        // Discrete Ticks
        SLIDER_TICKS.forEach { t ->
            val tRatio = (t - MIN_PW_LENGTH).toFloat() / (MAX_PW_LENGTH - MIN_PW_LENGTH)
            val tickBottomDp = with(density) { (insetPx + tRatio * usableHeightPx - 2.dp.toPx()).toDp() }
            val passed = value >= t
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = -tickBottomDp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(if (passed) Color.White.copy(alpha = 0.9f) else colors.mutedText.copy(alpha = 0.35f))
            )
        }

        // Halo when dragging
        if (isDragging) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = -(thumbBottomOffsetDp - 7.dp))
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.16f))
            )
        }

        // Thumb Knob
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = -thumbBottomOffsetDp)
                .size(22.dp)
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(colors.primary)
                .border(2.dp, Color.White, CircleShape)
        )

        // Floating Value Pin Tooltip
        if (isDragging) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset { IntOffset(x = with(density) { (-44).dp.roundToPx() }, y = with(density) { -(thumbBottomOffsetDp - 4.dp).roundToPx() }) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.primary)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(value.toString(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
                Box(
                    modifier = Modifier
                        .size(width = 5.dp, height = 8.dp)
                        .clip(RightArrowShape)
                        .background(colors.primary)
                )
            }
        }
    }
}
