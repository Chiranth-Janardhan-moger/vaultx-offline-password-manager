package com.chiranth7.vaultx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.BuildConfig
import com.chiranth7.vaultx.core.VaultChangelog
import com.chiranth7.vaultx.core.VaultReleaseNote
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.SectionHeaderText
import com.chiranth7.vaultx.ui.components.SegmentedCardContainer
import com.chiranth7.vaultx.ui.components.SegmentedListGroup
import com.chiranth7.vaultx.ui.components.SettingsIconBadge
import com.chiranth7.vaultx.ui.components.VaultHeaderRow
import kotlinx.coroutines.delay

@Composable
fun WhatsNewScreen(
    controller: VaultAppController,
    fromLogin: Boolean = false,
    selectWorkspaceAfter: Boolean = false
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors

    // Stage 0 = animated version sequence (1.4.6 -> 1.4.0 -> 1.0.0 -> 2.0.0)
    // Stage 1 = full changelog & features list
    var showChangelogDetails by remember(fromLogin) { mutableStateOf(!fromLogin) }
    var versionStepIndex by remember { mutableIntStateOf(0) }
    var selectedReleaseIdx by remember { mutableIntStateOf(0) }

    fun finishFlow() {
        if (fromLogin) {
            controller.prefs.setLastSeenVersionCode(BuildConfig.VERSION_CODE)
            if (selectWorkspaceAfter) {
                controller.replace(VaultRoute.Spaces(fromLogin = true))
            } else {
                controller.replace(VaultRoute.Dashboard)
            }
        } else {
            controller.popBack()
        }
    }

    BackHandler {
        if (!showChangelogDetails) {
            showChangelogDetails = true
        } else {
            finishFlow()
        }
    }

    // Play 1.4.6 -> 1.4.0 -> 1.0.0 -> 2.0.0 digit sequence like a digital clock
    LaunchedEffect(showChangelogDetails) {
        if (!showChangelogDetails) {
            versionStepIndex = 0
            for (step in 1 until VaultChangelog.LOGIN_VERSION_SEQUENCE.size) {
                delay(650)
                versionStepIndex = step
            }
        }
    }

    AnimatedContent(
        targetState = showChangelogDetails,
        transitionSpec = {
            (fadeIn(tween(320)) + slideInVertically { it / 14 }) togetherWith
                (fadeOut(tween(220)) + slideOutVertically { -it / 14 })
        },
        label = "whatsNewStageSwitch"
    ) { inDetails ->
        if (!inDetails) {
            VersionTransitionIntro(
                stepIndex = versionStepIndex,
                onNext = { showChangelogDetails = true }
            )
        } else {
            ChangelogDetailsView(
                releases = VaultChangelog.RELEASES,
                selectedReleaseIdx = selectedReleaseIdx,
                onSelectRelease = { selectedReleaseIdx = it },
                fromLogin = fromLogin,
                onReplayIntro = { showChangelogDetails = false },
                onBack = { controller.popBack() },
                onDone = { finishFlow() }
            )
        }
    }
}

@Composable
private fun VersionTransitionIntro(
    stepIndex: Int,
    onNext: () -> Unit
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val versions = VaultChangelog.LOGIN_VERSION_SEQUENCE
    val currentVersion = versions.getOrElse(stepIndex) { versions.last() }
    val isLatest = stepIndex == versions.lastIndex

    val digitColor by animateColorAsState(
        targetValue = if (isLatest) colors.primary else colors.text,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "digitalClockColor"
    )

    val nextInteraction = remember { MutableInteractionSource() }
    val nextPressed by nextInteraction.collectIsPressedAsState()
    val nextScale by animateFloatAsState(
        targetValue = if (nextPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "nextPillScale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(1f))

        // Digital-clock style per-digit roll (only changing digits animate)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            currentVersion.forEachIndexed { slotIdx, ch ->
                if (ch == '.') {
                    Text(
                        text = ".",
                        color = digitColor,
                        fontSize = 68.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .widthIn(min = 46.dp)
                            .clipToBounds(),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = ch,
                            transitionSpec = {
                                (slideInVertically(
                                    animationSpec = tween(280, easing = FastOutSlowInEasing)
                                ) { height -> height } + fadeIn(tween(180))) togetherWith
                                    (slideOutVertically(
                                        animationSpec = tween(280, easing = FastOutSlowInEasing)
                                    ) { height -> -height } + fadeOut(tween(140)))
                            },
                            label = "clockDigit_$slotIdx"
                        ) { digitChar ->
                            Text(
                                text = digitChar.toString(),
                                color = digitColor,
                                fontSize = 68.sp,
                                fontWeight = FontWeight.Black,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))

        // Reveal Next CTA cleanly after reaching 2.0.0 without shifting the centered digits
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = isLatest,
                enter = fadeIn(tween(360)) + slideInVertically { it / 3 },
                exit = fadeOut(tween(150))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .scale(nextScale)
                        .height(56.dp)
                        .shadow(
                            elevation = if (theme.resolvedDark) 0.dp else 8.dp,
                            shape = CircleShape,
                            ambientColor = colors.primary.copy(alpha = 0.35f),
                            spotColor = colors.primary.copy(alpha = 0.3f)
                        )
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(colors.primary, Color(0xFF2563EB))))
                        .clickable(
                            interactionSource = nextInteraction,
                            indication = null,
                            onClick = onNext
                        ),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Next",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(8.dp))
                    IonIcon("arrow-forward", 18.dp, Color.White)
                }
            }
        }
    }
}

@Composable
private fun ChangelogDetailsView(
    releases: List<VaultReleaseNote>,
    selectedReleaseIdx: Int,
    onSelectRelease: (Int) -> Unit,
    fromLogin: Boolean,
    onReplayIntro: () -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val activeRelease = releases.getOrElse(selectedReleaseIdx) { releases.first() }
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(modifier = Modifier.padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 4.dp)) {
            VaultHeaderRow(
                title = "What's New",
                titleSizeSp = 24,
                backIconSize = 24.dp,
                onBack = if (fromLogin) null else onBack,
                rightContent = {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.primary.copy(alpha = 0.11f))
                            .border(1.dp, colors.primary.copy(alpha = 0.22f), CircleShape)
                            .clickable(onClick = onReplayIntro),
                        contentAlignment = Alignment.Center
                    ) {
                        IonIcon("sparkles-outline", 18.dp, colors.primary, contentDescription = "Replay version intro")
                    }
                }
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
        ) {
            // Release Selector Pills (shown when multiple 2.0.0+ releases exist)
            if (releases.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    releases.forEachIndexed { idx, rel ->
                        val isSelected = idx == selectedReleaseIdx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(if (isSelected) colors.primary else colors.card)
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) colors.primary else colors.border,
                                    shape = CircleShape
                                )
                                .clickable { onSelectRelease(idx) }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = rel.versionName,
                                color = if (isSelected) Color.White else colors.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(6.dp))
            }

            // Release Hero Card
            val heroShape = RoundedCornerShape(24.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = if (theme.resolvedDark) 0.dp else 4.dp,
                        shape = heroShape,
                        ambientColor = Color(0x140F172A),
                        spotColor = Color(0x120F172A)
                    )
                    .clip(heroShape)
                    .background(colors.card)
                    .border(
                        width = if (theme.showBorders || !theme.resolvedDark) 1.dp else 0.7.dp,
                        color = colors.cardBorder,
                        shape = heroShape
                    )
                    .padding(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.primary.copy(alpha = 0.12f))
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "v${activeRelease.versionName}",
                            color = colors.primary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = activeRelease.releaseLabel,
                        color = colors.text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = activeRelease.summary,
                    color = colors.mutedText,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            SectionHeaderText(
                text = "Features & Highlights",
                color = colors.primary,
                modifier = Modifier.padding(top = 20.dp)
            )

            AnimatedContent(
                targetState = activeRelease,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "releaseFeatureSwitch"
            ) { release ->
                SegmentedListGroup {
                    release.features.forEachIndexed { idx, feature ->
                        SegmentedCardContainer(index = idx, count = release.features.size) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(13.dp)
                            ) {
                                SettingsIconBadge(
                                    icon = feature.icon,
                                    tint = Color(feature.accentHex),
                                    size = 38.dp,
                                    iconSize = 18.dp,
                                    cornerRadius = 12.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = feature.title,
                                        color = colors.text,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = feature.description,
                                        color = colors.mutedText,
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.sp,
                                        modifier = Modifier.padding(top = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (fromLogin) {
            val doneInteraction = remember { MutableInteractionSource() }
            val donePressed by doneInteraction.collectIsPressedAsState()
            val doneScale by animateFloatAsState(
                targetValue = if (donePressed) 0.97f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                label = "doneWhatsNewScale"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 18.dp, top = 6.dp)
                    .scale(doneScale)
                    .height(54.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(colors.primary, Color(0xFF2563EB))))
                    .clickable(
                        interactionSource = doneInteraction,
                        indication = null,
                        onClick = onDone
                    ),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Continue to Vault",
                    color = Color.White,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                IonIcon("arrow-forward", 17.dp, Color.White)
            }
        }
    }
}
