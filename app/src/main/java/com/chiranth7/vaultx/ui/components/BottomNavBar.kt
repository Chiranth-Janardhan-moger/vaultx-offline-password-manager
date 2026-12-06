package com.chiranth7.vaultx.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class BottomTab(val label: String, val icon: String, val inactiveIcon: String) {
    VAULT("Vault", "shield-checkmark", "shield-checkmark-outline"),
    WALLET("Wallet", "wallet", "wallet-outline"),
    GENERATE("Generate", "sparkles", "sparkles-outline"),
    SETTINGS("Settings", "settings", "settings-outline")
}

private val EXPRESSIVE_TOOLBAR_HEIGHT = 64.dp
private val EXPRESSIVE_BOTTOM_MARGIN = 20.dp
private val MINI_RESTING_GAP = 16.dp
private val FAB_ABOVE_TOOLBAR_GAP = 12.dp
private val MINI_BUBBLE_COLLAPSE_SCROLL = 56.dp
private val MINI_BUBBLE_EXPAND_SCROLL = 200.dp

class NavBarScrubState {
    private var bar: LayoutCoordinates? = null
    private val items = mutableMapOf<BottomTab, LayoutCoordinates>()

    internal var tabs: List<BottomTab> = emptyList()
    internal var onHoverChange: () -> Unit = {}
    internal var onCommit: (BottomTab) -> Unit = {}

    var hoveredTab by mutableStateOf<BottomTab?>(null)
        private set

    internal fun registerBar(coordinates: LayoutCoordinates) {
        bar = coordinates
    }

    internal fun registerItem(tab: BottomTab, coordinates: LayoutCoordinates) {
        items[tab] = coordinates
    }

    internal fun tabAt(xPos: Float): BottomTab? {
        val bar = bar?.takeIf { it.isAttached } ?: return null
        return tabs.mapNotNull { tab ->
            val item = items[tab]?.takeIf { it.isAttached } ?: return@mapNotNull null
            val centre = bar.localBoundingBoxOf(item).center
            tab to abs(centre.x - xPos)
        }.minByOrNull { it.second }?.first
    }

    internal fun hover(tab: BottomTab?) {
        hoveredTab = tab
    }
}

@Composable
fun rememberNavBarScrubState(
    tabs: List<BottomTab>,
    onHoverChange: () -> Unit,
    onCommit: (BottomTab) -> Unit
): NavBarScrubState = remember { NavBarScrubState() }.also {
    it.tabs = tabs
    it.onHoverChange = onHoverChange
    it.onCommit = onCommit
}

fun Modifier.navBarScrubItem(state: NavBarScrubState, tab: BottomTab): Modifier =
    onGloballyPositioned { state.registerItem(tab, it) }

fun Modifier.navBarScrub(state: NavBarScrubState): Modifier =
    onGloballyPositioned { state.registerBar(it) }
        .pointerInput(state) {
            var current: BottomTab? = null
            detectHorizontalDragGestures(
                onDragStart = { offset ->
                    current = state.tabAt(offset.x)
                    state.hover(current)
                },
                onDragEnd = {
                    val destination = current
                    current = null
                    state.hover(null)
                    if (destination != null) state.onCommit(destination)
                },
                onDragCancel = {
                    current = null
                    state.hover(null)
                },
                onHorizontalDrag = { change, _ ->
                    change.consume()
                    val next = state.tabAt(change.position.x)
                    if (next != null && next != current) {
                        current = next
                        state.hover(next)
                        state.onHoverChange()
                    }
                }
            )
        }

@Stable
class FloatingDockScrollState(
    private val scope: CoroutineScope,
    private val hideThresholdPx: Float,
    private val collapseThresholdPx: Float,
    private val expandThresholdPx: Float
) {
    private var hiddenFractionState by mutableFloatStateOf(0f)
    private var snapAnimJob: Job? = null
    private var contentOffset = 0f
    private var turn = 0f
    private var downRunStart = 0f

    var isFabBubbleCollapsed by mutableStateOf(false)
        private set

    val hiddenFraction: Float
        get() = hiddenFractionState

    private val snapSpec = spring<Float>(
        dampingRatio = 0.85f,
        stiffness = Spring.StiffnessMediumLow
    )

    private fun animateTo(target: Float) {
        snapAnimJob?.cancel()
        val start = hiddenFractionState
        if (start == target) return
        snapAnimJob = scope.launch {
            animate(initialValue = start, targetValue = target, animationSpec = snapSpec) { value, _ ->
                hiddenFractionState = value
            }
        }
    }

    val nestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            val deltaDown = -consumed.y
            if (deltaDown != 0f && hideThresholdPx > 0f) {
                snapAnimJob?.cancel()
                hiddenFractionState = (hiddenFractionState + deltaDown / hideThresholdPx).coerceIn(0f, 1f)

                contentOffset = (contentOffset + consumed.y).coerceAtMost(0f)
                if (!isFabBubbleCollapsed) {
                    if (contentOffset > turn) turn = contentOffset
                    if (turn - contentOffset >= collapseThresholdPx) {
                        downRunStart = turn
                        turn = contentOffset
                        isFabBubbleCollapsed = true
                    }
                } else {
                    if (contentOffset < turn) turn = contentOffset
                    if (contentOffset - turn >= expandThresholdPx ||
                        contentOffset >= downRunStart ||
                        contentOffset >= -4f
                    ) {
                        turn = contentOffset
                        isFabBubbleCollapsed = false
                    }
                }
            }
            return Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            val target = when {
                available.y < -250f -> 1f
                available.y > 250f -> 0f
                hiddenFractionState > 0.45f -> 1f
                else -> 0f
            }
            animateTo(target)
            return Velocity.Zero
        }
    }

    fun show() {
        contentOffset = 0f
        turn = 0f
        downRunStart = 0f
        isFabBubbleCollapsed = false
        animateTo(0f)
    }
}

@Composable
fun rememberFloatingDockScrollState(): FloatingDockScrollState {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thresholdPx = with(density) { 72.dp.toPx() }
    val collapsePx = with(density) { MINI_BUBBLE_COLLAPSE_SCROLL.toPx() }
    val expandPx = with(density) { MINI_BUBBLE_EXPAND_SCROLL.toPx() }
    return remember(scope, thresholdPx, collapsePx, expandPx) {
        FloatingDockScrollState(
            scope = scope,
            hideThresholdPx = thresholdPx,
            collapseThresholdPx = collapsePx,
            expandThresholdPx = expandPx
        )
    }
}

@Composable
fun FloatingNavDock(
    activeTab: BottomTab,
    controller: VaultAppController,
    dockScrollState: FloatingDockScrollState,
    modifier: Modifier = Modifier
) {
    val showSelectionDeck = controller.multiSelectActive &&
        (activeTab == BottomTab.VAULT || activeTab == BottomTab.WALLET)
    val haptics = LocalHapticFeedback.current
    val navScrub = rememberNavBarScrubState(
        tabs = BottomTab.entries,
        onHoverChange = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
        onCommit = { target ->
            if (target != activeTab) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                controller.selectTab(target)
            }
        }
    )

    DisposableEffect(showSelectionDeck, navScrub) {
        if (showSelectionDeck) navScrub.hover(null)
        onDispose { navScrub.hover(null) }
    }

    AnimatedContent(
        targetState = showSelectionDeck,
        transitionSpec = {
            (fadeIn(tween(200)) + scaleIn(initialScale = 0.92f, animationSpec = tween(200))) togetherWith
                (fadeOut(tween(150)) + scaleOut(targetScale = 0.92f, animationSpec = tween(150)))
        },
        modifier = modifier.fillMaxWidth(),
        label = "dockSelectionDeckSwitch"
    ) { isSelectionDeck ->
        if (isSelectionDeck) {
            MultiSelectActionDeck(controller = controller)
        } else {
            val density = LocalDensity.current
            val slideOffPx = with(density) { (EXPRESSIVE_TOOLBAR_HEIGHT + EXPRESSIVE_BOTTOM_MARGIN + 28.dp).toPx() }
            val aboveTravelPx = with(density) {
                (EXPRESSIVE_BOTTOM_MARGIN + EXPRESSIVE_TOOLBAR_HEIGHT + FAB_ABOVE_TOOLBAR_GAP - MINI_RESTING_GAP).toPx()
            }
            val showExpandedPill = !dockScrollState.isFabBubbleCollapsed

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                FloatingBottomNavBar(
                    activeTab = activeTab,
                    navScrub = navScrub,
                    onSelectTab = { controller.selectTab(it) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = EXPRESSIVE_BOTTOM_MARGIN)
                        .graphicsLayer {
                            translationY = slideOffPx * dockScrollState.hiddenFraction
                        }
                )
                DetachedDockFab(
                    activeTab = activeTab,
                    controller = controller,
                    fabSize = 56.dp,
                    showExpandedLabel = showExpandedPill,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 20.dp, bottom = MINI_RESTING_GAP)
                        .graphicsLayer {
                            translationY = -aboveTravelPx * (1f - dockScrollState.hiddenFraction)
                        }
                )
            }
        }
    }
}

@Composable
private fun MultiSelectActionDeck(controller: VaultAppController) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val barBackground = if (theme.resolvedDark) Color(0xF2191C24) else Color(0xF7FFFFFF)
    val barRim = if (theme.resolvedDark) Color(0x1FFFFFFF) else Color(0x160F172A)
    val shadowAmbient = if (theme.resolvedDark) Color(0x66000000) else Color(0x200F172A)
    val shadowSpot = if (theme.resolvedDark) Color(0x88000000) else Color(0x2A0F172A)
    val count = if (controller.currentRoute == com.chiranth7.vaultx.ui.VaultRoute.Cards) {
        controller.selectedCardIds.size
    } else {
        controller.selectedPasswordIds.size
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = EXPRESSIVE_BOTTOM_MARGIN),
        contentAlignment = Alignment.BottomCenter
    ) {
        Row(
            modifier = Modifier
                .height(EXPRESSIVE_TOOLBAR_HEIGHT)
                .shadow(
                    elevation = 18.dp,
                    shape = CircleShape,
                    ambientColor = shadowAmbient,
                    spotColor = shadowSpot
                )
                .clip(CircleShape)
                .background(barBackground)
                .border(0.8.dp, barRim, CircleShape)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.inputBg)
                    .semantics {
                        contentDescription = "Close selection"
                        role = Role.Button
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { controller.exitMultiSelect() },
                contentAlignment = Alignment.Center
            ) {
                IonIcon("close", 20.dp, colors.text)
            }

            Text(
                text = "$count",
                color = colors.primary,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 3.dp)
            )

            Row(
                modifier = Modifier
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(colors.inputBg)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { controller.triggerMultiSelectSelectAll() }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                IonIcon("checkmark-done-outline", 18.dp, colors.text)
                Text("All", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }

            Row(
                modifier = Modifier
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.14f))
                    .clickable(
                        enabled = count > 0,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { controller.triggerMultiSelectMove() }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                IonIcon("pricetag-outline", 17.dp, colors.primary)
                Text("Move", color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }

            Row(
                modifier = Modifier
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(Color(0x1AEF4444))
                    .clickable(
                        enabled = count > 0,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { controller.triggerMultiSelectDelete() }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                IonIcon("trash-outline", 17.dp, Color(0xFFEF4444))
                Text("Delete", color = Color(0xFFEF4444), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

@Composable
fun FloatingBottomNavBar(
    activeTab: BottomTab,
    onSelectTab: (BottomTab) -> Unit,
    modifier: Modifier = Modifier,
    navScrub: NavBarScrubState? = null,
    toolbarHeight: Dp = 64.dp,
    pillHeight: Dp = 48.dp,
    iconSize: Dp = 24.dp,
    selectedHorizontalPad: Dp = 20.dp,
    unselectedHorizontalPad: Dp = 12.dp,
    labelSpacer: Dp = 8.dp,
    capsuleInnerPad: Dp = 8.dp,
    itemSpacing: Dp = 4.dp
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val barBackground = if (theme.resolvedDark) Color(0xF2191C24) else Color(0xF7FFFFFF)
    val barRim = if (theme.resolvedDark) Color(0x1FFFFFFF) else Color(0x160F172A)
    val shadowAmbient = if (theme.resolvedDark) Color(0x66000000) else Color(0x200F172A)
    val shadowSpot = if (theme.resolvedDark) Color(0x88000000) else Color(0x2A0F172A)
    val displayedTab = navScrub?.hoveredTab ?: activeTab

    Row(
        modifier = modifier
            .height(toolbarHeight)
            .shadow(
                elevation = 18.dp,
                shape = CircleShape,
                ambientColor = shadowAmbient,
                spotColor = shadowSpot
            )
            .clip(CircleShape)
            .background(barBackground)
            .border(0.8.dp, barRim, CircleShape)
            .then(if (navScrub != null) Modifier.navBarScrub(navScrub) else Modifier)
            .padding(capsuleInnerPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(itemSpacing)
    ) {
        BottomTab.entries.forEach { tab ->
            val isActive = tab == displayedTab
            val targetPillBg = when {
                isActive && theme.resolvedDark -> Color(0x2E4D96FF)
                isActive -> colors.primary.copy(alpha = 0.13f)
                else -> Color.Transparent
            }
            val pillBg by animateColorAsState(
                targetValue = targetPillBg,
                animationSpec = tween(durationMillis = 220),
                label = "navPillBg"
            )
            val iconTint by animateColorAsState(
                targetValue = if (isActive) colors.primary else colors.mutedText,
                animationSpec = tween(durationMillis = 200),
                label = "navIconTint"
            )
            val iconScale by animateFloatAsState(
                targetValue = if (isActive) 1.06f else 1f,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
                label = "navIconScale"
            )

            Row(
                modifier = Modifier
                    .then(if (navScrub != null) Modifier.navBarScrubItem(navScrub, tab) else Modifier)
                    .height(pillHeight)
                    .defaultMinSize(minWidth = pillHeight)
                    .clip(CircleShape)
                    .background(pillBg)
                    .semantics(mergeDescendants = true) {
                        contentDescription = tab.label
                        selected = isActive
                        role = Role.Tab
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelectTab(tab) }
                    .padding(horizontal = if (isActive) selectedHorizontalPad else unselectedHorizontalPad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                IonIcon(
                    name = if (isActive) tab.icon else tab.inactiveIcon,
                    size = iconSize,
                    color = iconTint,
                    modifier = Modifier.scale(iconScale)
                )
                AnimatedVisibility(
                    visible = isActive,
                    enter = fadeIn(tween(200)) + expandHorizontally(
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                    ),
                    exit = fadeOut(tween(140)) + shrinkHorizontally(tween(160))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(labelSpacer))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DetachedDockFab(
    activeTab: BottomTab,
    controller: VaultAppController,
    modifier: Modifier = Modifier,
    fabSize: Dp = 56.dp,
    showExpandedLabel: Boolean = false
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
        label = "fabPressScale"
    )
    val isCopied = activeTab == BottomTab.GENERATE && controller.generatedCopiedRecently
    val fabBg by animateColorAsState(
        targetValue = if (isCopied) Color(0xFF10B981) else colors.primary,
        animationSpec = tween(durationMillis = 200),
        label = "fabBg"
    )
    val fabIcon = when (activeTab) {
        BottomTab.VAULT -> "add"
        BottomTab.WALLET -> "add"
        BottomTab.GENERATE -> if (isCopied) "checkmark" else "copy-outline"
        BottomTab.SETTINGS -> "pulse-outline"
    }
    val fabLabel = when (activeTab) {
        BottomTab.VAULT -> "Add Password"
        BottomTab.WALLET -> "Add Wallet"
        BottomTab.GENERATE -> if (isCopied) "Copied!" else "Copy Password"
        BottomTab.SETTINGS -> "Password Health"
    }
    val shadowAmbient = if (theme.resolvedDark) Color(0x66000000) else Color(0x280F172A)
    val shadowSpot = if (theme.resolvedDark) Color(0x88000000) else Color(0x360F172A)
    val spatialSpring = spring<androidx.compose.ui.unit.IntSize>(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMediumLow
    )

    Row(
        modifier = modifier
            .scale(pressScale)
            .height(fabSize)
            .defaultMinSize(minWidth = fabSize)
            .shadow(
                elevation = 12.dp,
                shape = CircleShape,
                ambientColor = shadowAmbient,
                spotColor = shadowSpot
            )
            .clip(CircleShape)
            .background(fabBg)
            .semantics(mergeDescendants = true) {
                contentDescription = fabLabel
                role = Role.Button
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                controller.resetAutoLockTimer()
                when (activeTab) {
                    BottomTab.VAULT -> controller.navigate(VaultRoute.Add(controller.activeWorkspace))
                    BottomTab.WALLET -> controller.navigate(VaultRoute.AddCard(controller.activeWorkspace))
                    BottomTab.GENERATE -> controller.copyGeneratedPassword()
                    BottomTab.SETTINGS -> controller.navigate(VaultRoute.PasswordHealth)
                }
            }
            .animateContentSize(animationSpec = spatialSpring),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .padding(start = if (showExpandedLabel) 18.dp else 0.dp)
                .size(if (showExpandedLabel) 24.dp else fabSize),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = fabIcon,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.8f, animationSpec = tween(180))) togetherWith
                        (fadeOut(tween(120)) + scaleOut(targetScale = 0.8f, animationSpec = tween(120)))
                },
                label = "fabIconMorph"
            ) { iconName ->
                IonIcon(
                    name = iconName,
                    size = 24.dp,
                    color = Color.White
                )
            }
        }

        AnimatedVisibility(
            visible = showExpandedLabel,
            enter = fadeIn(tween(180)) + expandHorizontally(
                expandFrom = Alignment.Start,
                animationSpec = spatialSpring
            ),
            exit = fadeOut(tween(130)) + shrinkHorizontally(
                shrinkTowards = Alignment.Start,
                animationSpec = spatialSpring
            )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 10.dp, end = 20.dp)
            ) {
                AnimatedContent(
                    targetState = fabLabel,
                    transitionSpec = {
                        fadeIn(tween(150)) togetherWith fadeOut(tween(100))
                    },
                    label = "fabLabelMorph"
                ) { text ->
                    Text(
                        text = text,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
