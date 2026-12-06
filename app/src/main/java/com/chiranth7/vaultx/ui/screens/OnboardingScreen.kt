package com.chiranth7.vaultx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme

private data class OnboardingSlide(
    val icon: String,
    val title: String,
    val description: String,
    val color: Color
)

private val ONBOARDING_SLIDES = listOf(
    OnboardingSlide(
        icon = "shield-checkmark",
        title = "Military-Grade Security",
        description = "Your passwords are protected with AES-256 encryption, the same standard used by banks and governments.",
        color = Color(0xFF22C55E)
    ),
    OnboardingSlide(
        icon = "lock-closed",
        title = "100% Offline",
        description = "No internet connection required. Your data never leaves your device. No cloud, no servers, no tracking.",
        color = Color(0xFF3B82F6)
    ),
    OnboardingSlide(
        icon = "eye-off",
        title = "Complete Privacy",
        description = "Screenshots blocked. Screen recording disabled. Your passwords stay private, even from screenshots.",
        color = Color(0xFF8B5CF6)
    ),
    OnboardingSlide(
        icon = "finger-print",
        title = "Biometric Protection",
        description = "Unlock with your fingerprint. Multiple layers of security: master password and biometric authentication.",
        color = Color(0xFFF59E0B)
    )
)

@Composable
fun OnboardingScreen(controller: VaultAppController) {
    val colors = LocalVaultTheme.current.colors
    var currentIndex by remember { mutableIntStateOf(0) }

    BackHandler(enabled = currentIndex > 0) {
        currentIndex--
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.End)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { controller.replace(VaultRoute.Setup) }
                .padding(12.dp)
        ) {
            Text(
                text = "Skip",
                color = colors.mutedText,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        AnimatedContent(
            targetState = currentIndex,
            transitionSpec = {
                (fadeIn(tween(450)) + slideInVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f),
                    initialOffsetY = { 50 }
                )) togetherWith fadeOut(tween(150))
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            label = "onboardingSlide"
        ) { idx ->
            val slide = ONBOARDING_SLIDES[idx]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(140.dp)
                        .clip(CircleShape)
                        .background(slide.color.copy(alpha = 0.125f)),
                    contentAlignment = Alignment.Center
                ) {
                    IonIcon(name = slide.icon, size = 64.dp, color = slide.color)
                }

                Spacer(Modifier.height(40.dp))

                Text(
                    text = slide.title,
                    color = colors.text,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(16.dp))

                Text(
                    text = slide.description,
                    color = colors.mutedText,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ONBOARDING_SLIDES.indices.forEach { i ->
                    val isCurrent = i == currentIndex
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(if (isCurrent) 24.dp else 8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isCurrent) colors.primary else colors.border)
                    )
                }
            }

            Spacer(Modifier.height(32.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.primary)
                    .clickable {
                        if (currentIndex < ONBOARDING_SLIDES.lastIndex) {
                            currentIndex++
                        } else {
                            controller.replace(VaultRoute.Setup)
                        }
                    }
                    .padding(18.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (currentIndex == ONBOARDING_SLIDES.lastIndex) "Get Started" else "Next",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black
                )
                Spacer(Modifier.width(8.dp))
                IonIcon(name = "arrow-forward", size = 20.dp, color = Color.White)
            }
        }
    }
}
