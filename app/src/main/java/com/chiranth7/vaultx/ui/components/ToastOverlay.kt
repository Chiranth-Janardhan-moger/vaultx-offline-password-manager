package com.chiranth7.vaultx.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ToastOverlay(
    message: String?,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit = {}
) {
    val theme = LocalVaultTheme.current
    val pillBg = if (theme.resolvedDark) Color(0xFF24262D) else Color.White
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dismissDistancePx = with(density) { 56.dp.toPx() }
    val dismissUpPx = with(density) { 28.dp.toPx() }

    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    var displayedMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(message) {
        if (message != null) {
            displayedMessage = message
            offsetX.snapTo(0f)
            offsetY.snapTo(0f)
        }
    }

    val dragAlpha = (1f - (maxOf(abs(offsetX.value), (-offsetY.value).coerceAtLeast(0f)) / (dismissDistancePx * 1.8f)))
        .coerceIn(0.25f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 8.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = message != null,
            enter = fadeIn(tween(180)) + slideInVertically { -it },
            exit = fadeOut(tween(140)) + slideOutVertically { -it }
        ) {
            Row(
                modifier = Modifier
                    .pointerInput(message) {
                        val tracker = VelocityTracker()
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                val dy = if (offsetY.value + dragAmount.y > 0f) dragAmount.y * 0.2f else dragAmount.y
                                scope.launch {
                                    offsetX.snapTo(offsetX.value + dragAmount.x)
                                    offsetY.snapTo(offsetY.value + dy)
                                }
                            },
                            onDragEnd = {
                                val vel = tracker.calculateVelocity()
                                val dismissSideways = abs(offsetX.value) >= dismissDistancePx || abs(vel.x) >= 600f
                                val dismissUpward = offsetY.value <= -dismissUpPx || vel.y <= -400f
                                if (dismissSideways || dismissUpward) {
                                    scope.launch {
                                        if (dismissUpward) {
                                            offsetY.animateTo(-dismissUpPx * 3f, tween(130))
                                        } else {
                                            val dir = if (offsetX.value >= 0f) 1f else -1f
                                            offsetX.animateTo(dir * dismissDistancePx * 3.5f, tween(130))
                                        }
                                        onDismiss()
                                    }
                                } else {
                                    val snap = spring<Float>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)
                                    scope.launch { offsetX.animateTo(0f, snap) }
                                    scope.launch { offsetY.animateTo(0f, snap) }
                                }
                            },
                            onDragCancel = {
                                val snap = spring<Float>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)
                                scope.launch { offsetX.animateTo(0f, snap) }
                                scope.launch { offsetY.animateTo(0f, snap) }
                            }
                        )
                    }
                    .offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }
                    .alpha(dragAlpha)
                    .shadow(
                        elevation = 8.dp,
                        shape = RoundedCornerShape(999.dp),
                        ambientColor = if (theme.resolvedDark) Color(0x55000000) else Color(0x1C0F172A),
                        spotColor = if (theme.resolvedDark) Color(0x77000000) else Color(0x240F172A)
                    )
                    .clip(RoundedCornerShape(999.dp))
                    .background(pillBg)
                    .border(0.6.dp, theme.colors.border, RoundedCornerShape(999.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IonIcon(
                    name = "checkmark-circle",
                    size = 16.dp,
                    color = Color(0xFF30D158)
                )
                Text(
                    text = displayedMessage.orEmpty(),
                    color = theme.colors.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
