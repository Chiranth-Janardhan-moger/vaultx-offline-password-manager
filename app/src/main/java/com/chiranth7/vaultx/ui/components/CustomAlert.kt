package com.chiranth7.vaultx.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AlertType {
    DEFAULT, DESTRUCTIVE
}

@Immutable
data class VaultAlertData(
    val title: String,
    val message: String,
    val confirmText: String = "OK",
    val cancelText: String? = null,
    val type: AlertType = AlertType.DEFAULT,
    val onConfirm: (() -> Unit)? = null,
    val onCancel: (() -> Unit)? = null
)

@Composable
fun CustomAlertDialog(
    alert: VaultAlertData?,
    onDismiss: () -> Unit
) {
    if (alert == null) return
    val theme = LocalVaultTheme.current
    val colors = theme.colors

    var visible by remember(alert) { mutableStateOf(false) }
    LaunchedEffect(alert) { visible = true }

    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.85f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = 0.7f),
        label = "alertScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(200),
        label = "alertAlpha"
    )

    VaultDialog(onDismissRequest = onDismiss, showToastOverlay = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f * alpha))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .scale(scale)
                    .alpha(alpha)
                    .widthIn(min = 280.dp, max = 340.dp)
                    .fillMaxWidth()
                    .shadow(16.dp, RoundedCornerShape(26.dp))
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.card)
                    .then(
                        if (theme.showBorders) {
                            Modifier.border(0.6.dp, colors.border, RoundedCornerShape(26.dp))
                        } else {
                            Modifier
                        }
                    )
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = alert.title,
                    color = colors.text,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = alert.message,
                    color = colors.mutedText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(24.dp))

                val hasLongConfirm = alert.cancelText != null &&
                    alert.confirmText.length > 10 &&
                    alert.cancelText.length <= 8
                val cancelWeight = if (hasLongConfirm) 0.8f else 1f
                val confirmWeight = if (hasLongConfirm) 1.2f else 1f

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (alert.cancelText != null) {
                        Box(
                            modifier = Modifier
                                .weight(cancelWeight)
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.inputBg)
                                .then(
                                    if (theme.showBorders) {
                                        Modifier.border(1.dp, colors.border, RoundedCornerShape(999.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    onDismiss()
                                    alert.onCancel?.invoke()
                                }
                                .padding(vertical = 12.dp, horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicText(
                                text = alert.cancelText,
                                style = TextStyle(
                                    color = colors.text,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 15.sp)
                            )
                        }
                    }

                    val confirmBg = if (alert.type == AlertType.DESTRUCTIVE) {
                        Color(0xFFEF4444)
                    } else {
                        colors.primary
                    }
                    Box(
                        modifier = Modifier
                            .weight(confirmWeight)
                            .clip(RoundedCornerShape(999.dp))
                            .background(confirmBg)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                onDismiss()
                                alert.onConfirm?.invoke()
                            }
                            .padding(vertical = 12.dp, horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(
                            text = alert.confirmText,
                            style = TextStyle(
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 15.sp)
                        )
                    }
                }
            }
        }
    }
}
