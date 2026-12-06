package com.chiranth7.vaultx.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SLIDE_TRACK_HEIGHT = 56.dp
private val SLIDE_THUMB_SIZE = 48.dp
private val SLIDE_THUMB_PADDING = 4.dp

@Composable
fun SwipeToGenerateButton(
    onGenerate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val thumbSizePx = with(density) { SLIDE_THUMB_SIZE.toPx() }
    val horizontalInsetPx = with(density) { (SLIDE_THUMB_PADDING * 2).toPx() }
    var containerWidthPx by remember { mutableFloatStateOf(0f) }
    val maxDistancePx = (containerWidthPx - thumbSizePx - horizontalInsetPx).coerceAtLeast(1f)

    val dragOffset = remember { Animatable(0f) }
    var isConfirmed by remember { mutableStateOf(false) }
    val currentOnGenerate by rememberUpdatedState(onGenerate)

    val returnSpring = spring<Float>(
        stiffness = Spring.StiffnessMediumLow,
        dampingRatio = 0.78f
    )

    fun completeGeneration() {
        if (isConfirmed) return
        scope.launch {
            isConfirmed = true
            dragOffset.animateTo(maxDistancePx, tween(130))
            currentOnGenerate()
            delay(320)
            isConfirmed = false
            dragOffset.animateTo(0f, returnSpring)
        }
    }

    val trackBg by animateColorAsState(
        targetValue = when {
            isConfirmed -> Color(0xFF10B981).copy(alpha = if (theme.resolvedDark) 0.24f else 0.16f)
            theme.resolvedDark -> Color(0xFF2B2F42)
            else -> Color(0xFFE9EEF9)
        },
        animationSpec = tween(180),
        label = "slideTrackBg"
    )
    val rimColor = when {
        isConfirmed -> Color(0xFF10B981).copy(alpha = 0.45f)
        theme.resolvedDark -> Color(0x1FFFFFFF)
        else -> Color(0x160F172A)
    }
    val thumbBg by animateColorAsState(
        targetValue = when {
            isConfirmed -> Color(0xFF10B981)
            theme.resolvedDark -> Color(0xFFC2CAFF)
            else -> colors.primary
        },
        animationSpec = tween(180),
        label = "slideThumbBg"
    )
    val thumbIconColor = when {
        isConfirmed -> Color.White
        theme.resolvedDark -> Color(0xFF1B1F33)
        else -> Color.White
    }
    val labelColor = when {
        isConfirmed -> if (theme.resolvedDark) Color(0xFF6EE7B7) else Color(0xFF047857)
        theme.resolvedDark -> Color(0xFFE2E6F3)
        else -> Color(0xFF334155)
    }
    val glowTint = when {
        isConfirmed -> Color(0x6610B981)
        theme.resolvedDark -> Color(0x55C2CAFF)
        else -> Color(0x443B7DED)
    }

    val progress = (dragOffset.value / maxDistancePx).coerceIn(0f, 1f)
    val labelAlpha = if (isConfirmed) 1f else (1f - progress * 1.8f).coerceIn(0f, 1f)
    val activeFillWidthDp = with(density) { (thumbSizePx + horizontalInsetPx + dragOffset.value).toDp() }
    val activeFillColor = if (isConfirmed) {
        Color(0xFF10B981).copy(alpha = 0.18f)
    } else if (theme.resolvedDark) {
        Color(0x24C2CAFF)
    } else {
        colors.primary.copy(alpha = 0.13f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 8.dp)
            .height(SLIDE_TRACK_HEIGHT)
            .clip(CircleShape)
            .background(trackBg)
            .border(0.8.dp, rimColor, CircleShape)
            .onSizeChanged { containerWidthPx = it.width.toFloat() }
            .pointerInput(maxDistancePx) {
                var trackedOffset = dragOffset.value
                detectHorizontalDragGestures(
                    onDragStart = {
                        trackedOffset = dragOffset.value
                    },
                    onDragEnd = {
                        if (trackedOffset >= maxDistancePx * 0.78f) {
                            completeGeneration()
                        } else if (!isConfirmed) {
                            scope.launch { dragOffset.animateTo(0f, returnSpring) }
                        }
                    },
                    onDragCancel = {
                        if (!isConfirmed) {
                            scope.launch { dragOffset.animateTo(0f, returnSpring) }
                        }
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        if (!isConfirmed) {
                            trackedOffset = (trackedOffset + dragAmount).coerceIn(0f, maxDistancePx)
                            val targetOffset = trackedOffset
                            scope.launch {
                                dragOffset.snapTo(targetOffset)
                            }
                        }
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        if (progress > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(activeFillWidthDp)
                    .clip(CircleShape)
                    .background(activeFillColor)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = SLIDE_THUMB_SIZE + 8.dp)
                .alpha(labelAlpha),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isConfirmed) "Generated!" else "Slide to generate",
                color = labelColor,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.15.sp,
                maxLines = 1
            )
        }

        Box(
            modifier = Modifier
                .padding(start = SLIDE_THUMB_PADDING)
                .offset { IntOffset(dragOffset.value.roundToInt(), 0) }
                .size(SLIDE_THUMB_SIZE)
                .shadow(
                    elevation = 8.dp,
                    shape = CircleShape,
                    ambientColor = glowTint,
                    spotColor = glowTint
                )
                .clip(CircleShape)
                .background(thumbBg)
                .semantics {
                    contentDescription = if (isConfirmed) "Generated" else "Slide or tap to generate password"
                    role = Role.Button
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { completeGeneration() },
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = isConfirmed,
                transitionSpec = {
                    (fadeIn(tween(150)) + scaleIn(initialScale = 0.75f, animationSpec = tween(150))) togetherWith
                        (fadeOut(tween(100)) + scaleOut(targetScale = 0.75f, animationSpec = tween(100)))
                },
                label = "slideThumbIcon"
            ) { done ->
                IonIcon(
                    name = if (done) "checkmark" else "arrow-forward",
                    size = 21.dp,
                    color = thumbIconColor
                )
            }
        }
    }
}
