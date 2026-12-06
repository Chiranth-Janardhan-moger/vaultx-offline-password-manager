package com.chiranth7.vaultx.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.PasswordItem
import com.chiranth7.vaultx.core.ServiceIcons
import com.chiranth7.vaultx.core.TotpEngine
import com.chiranth7.vaultx.ui.VaultAppController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AuthenticatorSheet(
    accounts: List<Pair<PasswordItem, Int>>,
    activeWorkspace: String,
    controller: VaultAppController,
    onDismiss: () -> Unit
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val copiedState = remember { mutableStateMapOf<Int, Boolean>() }
    val copyResetJobs = remember { mutableMapOf<Int, kotlinx.coroutines.Job>() }
    var filterQuery by remember { mutableStateOf("") }
    var sheetTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(controller.resumeTick) {
        sheetTick++
        while (true) {
            delay(TotpEngine.millisUntilNextSecondBoundary())
            sheetTick++
        }
    }
    val epochSeconds = remember(sheetTick, controller.resumeTick) {
        TotpEngine.currentEpochSeconds()
    }
    val displayPeriod = remember(accounts) {
        accounts.firstOrNull()?.first?.effectiveTotpPeriod ?: 30
    }
    val globalRemaining = (displayPeriod - (((epochSeconds % displayPeriod) + displayPeriod) % displayPeriod)).toInt()

    val filteredAccounts = remember(accounts, filterQuery) {
        val q = filterQuery.trim().lowercase()
        if (q.isEmpty()) accounts
        else accounts.filter { (item, _) ->
            item.service.lowercase().contains(q) || item.username.lowercase().contains(q)
        }
    }

    VaultDialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.52f))
                .imePadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 680.dp)
                    .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .background(colors.background)
                    .border(0.6.dp, colors.border, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .navigationBarsPadding()
                    .padding(top = 12.dp, bottom = 22.dp)
            ) {
                // Drag Handle
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 14.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.border)
                )

                // Sheet Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsIconBadge(
                            icon = "timer-outline",
                            tint = colors.primary,
                            size = 40.dp,
                            iconSize = 20.dp,
                            cornerRadius = 13.dp
                        )
                        Column {
                            Text(
                                text = "Authenticator",
                                color = colors.text,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp
                            )
                            Text(
                                text = "${accounts.size} code${if (accounts.size == 1) "" else "s"} \u00B7 $activeWorkspace",
                                color = colors.mutedText,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TotpCountdownRing(remainingSeconds = globalRemaining, periodSeconds = displayPeriod)
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(colors.card)
                                .border(0.6.dp, colors.border, CircleShape)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            IonIcon("close", 18.dp, colors.mutedText, contentDescription = "Close authenticator")
                        }
                    }
                }

                // Inline filter when multiple 2FA accounts exist
                if (accounts.size >= 4) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 12.dp)
                            .height(46.dp)
                            .clip(CircleShape)
                            .background(colors.card)
                            .border(colors.borderWidth, colors.border, CircleShape)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IonIcon("search", 17.dp, colors.mutedText, Modifier.padding(end = 8.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (filterQuery.isEmpty()) {
                                Text("Filter 2FA accounts...", color = colors.mutedText, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                            }
                            BasicTextField(
                                value = filterQuery,
                                onValueChange = { filterQuery = it },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    imeAction = ImeAction.Search
                                ),
                                textStyle = TextStyle(color = colors.text, fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
                                cursorBrush = SolidColor(colors.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (filterQuery.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickableNoRipple { filterQuery = "" },
                                contentAlignment = Alignment.Center
                            ) {
                                IonIcon(
                                    name = "close-circle",
                                    size = 18.dp,
                                    color = colors.mutedText,
                                    contentDescription = "Clear filter"
                                )
                            }
                        }
                    }
                }

                // Account Cards List
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                ) {
                    if (filteredAccounts.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            SettingsIconBadge(
                                icon = "timer-outline",
                                tint = colors.primary,
                                size = 56.dp,
                                iconSize = 26.dp,
                                cornerRadius = 18.dp
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = if (accounts.isEmpty()) "No 2FA Accounts Yet" else "No Matching Accounts",
                                color = colors.text,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (accounts.isEmpty()) "Add a 2FA secret or scan a QR code inside any password item"
                                else "Try a different service or username",
                                color = colors.mutedText,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    } else {
                        SegmentedListGroup(spacing = 4.dp) {
                            filteredAccounts.forEachIndexed { idx, (item, globalIndex) ->
                                SegmentedCardContainer(index = idx, count = filteredAccounts.size) {
                                    TotpAccountCardContent(
                                        item = item,
                                        epochSeconds = epochSeconds,
                                        isCopied = copiedState[globalIndex] == true,
                                        onCopy = { code ->
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            controller.copySensitive(code, null)
                                            copiedState[globalIndex] = true
                                            copyResetJobs[globalIndex]?.cancel()
                                            copyResetJobs[globalIndex] = scope.launch {
                                                delay(1800)
                                                copiedState[globalIndex] = false
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IonIcon("finger-print-outline", 13.dp, colors.mutedText)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Tap any card to copy its 6-digit verification code",
                                color = colors.mutedText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TotpCountdownRing(
    remainingSeconds: Int,
    periodSeconds: Int = 30
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val wavePhaseState = rememberInfiniteTransition(label = "m3Wave").animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "m3WavePhase"
    )
    val isUrgent = remainingSeconds <= 5
    val ringColor by animateColorAsState(
        targetValue = if (isUrgent) Color(0xFFEF4444) else colors.primary,
        animationSpec = tween(240),
        label = "ringColor"
    )
    val safePeriod = periodSeconds.coerceAtLeast(1)
    val sweepFraction by animateFloatAsState(
        targetValue = (remainingSeconds / safePeriod.toFloat()).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 900, easing = LinearEasing),
        label = "ringSweep"
    )
    val trackColor = if (theme.resolvedDark) Color(0xFF2B303C) else Color(0xFFE5EAF3)

    Box(
        modifier = Modifier.size(40.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
            val strokeWidth = 2.6.dp.toPx()
            val ampPx = 1.6.dp.toPx()
            val cx = size.width / 2f
            val cy = size.height / 2f
            val baseRadius = (size.minDimension / 2f) - ampPx - strokeWidth / 2f

            drawCircle(
                color = trackColor,
                radius = baseRadius,
                center = Offset(cx, cy),
                style = Stroke(width = 2.dp.toPx())
            )

            if (sweepFraction > 0.01f) {
                val steps = 110
                val startRad = -PI / 2.0
                val sweepRad = (sweepFraction.toDouble() * 2.0 * PI)
                val path = Path()
                for (i in 0..steps) {
                    val t = i.toDouble() / steps
                    val angle = startRad + sweepRad * t
                    // Taper wave near arc endpoints so StrokeCap.Round closes cleanly
                    val edgeTaper = if (sweepFraction < 0.99f) {
                        sin(t * PI).toFloat().coerceIn(0f, 1f)
                    } else 1f
                    val phase = wavePhaseState.value
                    val r = baseRadius + ampPx * edgeTaper * sin(9.0 * angle + phase).toFloat()
                    val x = cx + r * cos(angle).toFloat()
                    val y = cy + r * sin(angle).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = ringColor,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
        }
        Text(
            text = "$remainingSeconds",
            color = ringColor,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun TotpAccountCardContent(
    item: PasswordItem,
    epochSeconds: Long,
    isCopied: Boolean,
    onCopy: (String) -> Unit
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val algorithm = item.effectiveTotpAlgorithm
    val digits = item.effectiveTotpDigits
    val period = item.effectiveTotpPeriod
    val details = remember(item.totpSecret, algorithm, digits, period, epochSeconds) {
        TotpEngine.getTOTPDetails(
            secret = item.totpSecret,
            epochSeconds = epochSeconds,
            algorithm = algorithm,
            digits = digits,
            period = period
        )
    }
    val nextCode = remember(item.totpSecret, algorithm, digits, period, epochSeconds / period.toLong()) {
        if (details.isValid) {
            TotpEngine.getTOTPCode(
                secret = item.totpSecret,
                epochSeconds = epochSeconds + period.toLong(),
                algorithm = algorithm,
                digits = digits,
                period = period
            )
        } else {
            "-".repeat(digits)
        }
    }

    val isUrgent = details.isValid && details.remainingSeconds <= 5
    val formattedCode = if (details.isValid) formatSixDigitCode(details.code) else "Invalid 2FA secret"
    val formattedNext = formatSixDigitCode(nextCode)

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "totpPressScale"
    )

    val svcColor = parseHexColor(ServiceIcons.getServiceColor(item.service, theme.resolvedDark), colors.primary)
    val emerald = Color(0xFF10B981)
    val urgentRed = Color(0xFFEF4444)

    val codeColor by animateColorAsState(
        targetValue = when {
            !details.isValid -> urgentRed
            isCopied -> emerald
            isUrgent -> urgentRed
            else -> colors.text
        },
        animationSpec = tween(220),
        label = "totpCodeColor"
    )
    val pillBg by animateColorAsState(
        targetValue = if (isCopied) emerald.copy(alpha = 0.14f) else colors.primary.copy(alpha = 0.11f),
        animationSpec = tween(200),
        label = "totpPillBg"
    )
    val pillTint by animateColorAsState(
        targetValue = if (isCopied) emerald else colors.primary,
        animationSpec = tween(200),
        label = "totpPillTint"
    )
    val barProgress by animateFloatAsState(
        targetValue = (details.remainingSeconds / period.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 920, easing = LinearEasing),
        label = "totpBarProgress"
    )
    val barColor by animateColorAsState(
        targetValue = if (isUrgent) urgentRed else colors.primary,
        animationSpec = tween(220),
        label = "totpBarColor"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .scale(pressScale)
            .clickable(
                enabled = details.isValid,
                interactionSource = interactionSource,
                indication = null
            ) { onCopy(details.code) }
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)
    ) {
        // Service Info Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsIconBadge(
                icon = ServiceIcons.getServiceIcon(item.service),
                tint = svcColor,
                size = 38.dp,
                iconSize = 19.dp,
                cornerRadius = 12.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.service,
                    color = colors.text,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.username.isNotBlank()) {
                    Text(
                        text = item.username,
                        color = colors.mutedText,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp)
                    )
                }
            }

            if (isUrgent) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(urgentRed.copy(alpha = 0.12f))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${details.remainingSeconds}s left",
                        color = urgentRed,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // OTP Code & Copy Action Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = formattedCode,
                    color = codeColor,
                    fontSize = if (details.isValid) 29.sp else 16.sp,
                    fontWeight = if (details.isValid) FontWeight.ExtraBold else FontWeight.SemiBold,
                    fontFamily = if (details.isValid) FontFamily.Monospace else FontFamily.Default,
                    letterSpacing = if (details.isValid) 2.4.sp else 0.sp
                )
                AnimatedVisibility(
                    visible = isUrgent,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Text(
                        text = "Next: $formattedNext",
                        color = colors.mutedText,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            if (details.isValid) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(pillBg)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    IonIcon(
                        name = if (isCopied) "checkmark" else "copy-outline",
                        size = 14.dp,
                        color = pillTint
                    )
                    Text(
                        text = if (isCopied) "Copied" else "Copy",
                        color = pillTint,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Standard line progress indicator
        if (details.isValid) {
            val trackColor = if (theme.resolvedDark) Color(0xFF2B303C) else Color(0xFFEAF0F8)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(trackColor)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(barProgress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(barColor)
                )
            }
        }
    }
}

private fun formatSixDigitCode(code: String): String =
    when (code.length) {
        6 -> "${code.substring(0, 3)} ${code.substring(3)}"
        7 -> "${code.substring(0, 3)} ${code.substring(3)}"
        8 -> "${code.substring(0, 4)} ${code.substring(4)}"
        else -> code
    }
