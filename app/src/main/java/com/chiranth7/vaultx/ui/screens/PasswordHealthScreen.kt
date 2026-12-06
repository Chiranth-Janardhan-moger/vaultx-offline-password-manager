package com.chiranth7.vaultx.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.PasswordHealthAnalyzer
import com.chiranth7.vaultx.core.PasswordStrength
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.IonIcon
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.SectionHeaderText
import com.chiranth7.vaultx.ui.components.SegmentedCardContainer
import com.chiranth7.vaultx.ui.components.SegmentedListGroup
import com.chiranth7.vaultx.ui.components.ServiceIconBadge
import com.chiranth7.vaultx.ui.components.SettingsIconBadge
import com.chiranth7.vaultx.ui.components.VaultDivider
import com.chiranth7.vaultx.ui.components.VaultHeaderRow
import kotlin.math.roundToInt

private enum class HealthFilter {
    ALL, WEAK, REUSED
}

@Composable
fun PasswordHealthScreen(controller: VaultAppController) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val vault = controller.vault
    val activeWs = controller.activeWorkspace
    var activeFilter by remember { mutableStateOf(HealthFilter.ALL) }
    var gaugeRevealed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        gaugeRevealed = true
    }

    val report = remember(vault?.passwords, activeWs) {
        PasswordHealthAnalyzer.analyze(vault?.passwords, activeWs)
    }

    val healthMetrics = remember(vault?.passwords, report, activeWs) {
        val wsPasswords = vault?.passwords.orEmpty()
            .filter { it.effectiveWorkspace == activeWs && !it.isNote && it.password.isNotEmpty() }
        val nonEmptyCount = wsPasswords.size
        val weakIds = report.weakItems.map { it.globalIndex }.toSet()
        val reusedIds = report.reusedGroups.flatMap { g -> g.entries.map { it.globalIndex } }.toSet()
        val problemIds = weakIds + reusedIds
        val healthyCount = (report.totalChecked - problemIds.size).coerceAtLeast(0)
        val avgStrength = if (nonEmptyCount == 0) 0f else {
            wsPasswords.sumOf { PasswordStrength.checkPasswordStrength(it.password).score }.toFloat() / nonEmptyCount
        }
        val overallScore = if (report.totalChecked == 0) {
            0
        } else {
            val uniqueRatio = healthyCount.toFloat() / report.totalChecked.toFloat()
            ((uniqueRatio * 70f) + (avgStrength / 100f * 30f)).roundToInt().coerceIn(0, 100)
        }
        Triple(healthyCount, problemIds.size, overallScore)
    }
    val (healthyCount, totalProblemAccounts, healthScore) = healthMetrics

    val emerald = Color(0xFF10B981)
    val amber = Color(0xFFF59E0B)
    val dangerRed = Color(0xFFEF4444)

    val scoreColor by animateColorAsState(
        targetValue = when {
            report.totalChecked == 0 -> colors.primary
            healthScore >= 80 && report.weakItems.isEmpty() && report.reusedGroups.isEmpty() -> emerald
            healthScore >= 70 -> colors.primary
            healthScore >= 45 -> amber
            else -> dangerRed
        },
        animationSpec = tween(350),
        label = "healthScoreColor"
    )

    val gradeLabel = when {
        report.totalChecked == 0 -> "Ready"
        report.weakItems.isEmpty() && report.reusedGroups.isEmpty() -> "Excellent"
        healthScore >= 75 -> "Good"
        healthScore >= 50 -> "Fair"
        else -> "At Risk"
    }

    val weakestTarget = remember(report) {
        report.weakItems.minByOrNull { it.strengthScore }
            ?: report.reusedGroups.firstOrNull()?.entries?.firstOrNull()
    }

    val sortedWeak = remember(report.weakItems) {
        report.weakItems.sortedBy { it.strengthScore }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(modifier = Modifier.padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 4.dp)) {
            VaultHeaderRow(
                title = "Password Health",
                titleSizeSp = 24,
                backIconSize = 24.dp,
                onBack = { controller.popBack() }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 44.dp)
        ) {
            if (report.totalChecked == 0) {
                EmptyHealthState(activeWorkspace = activeWs)
            } else {
                // 1. Hero Score Ring Card
                val heroShape = RoundedCornerShape(26.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .shadow(
                            elevation = if (theme.resolvedDark) 0.dp else 6.dp,
                            shape = heroShape,
                            ambientColor = Color(0x180F172A),
                            spotColor = Color(0x140F172A)
                        )
                        .clip(heroShape)
                        .background(colors.card)
                        .border(
                            width = if (theme.showBorders || !theme.resolvedDark) 1.dp else 0.7.dp,
                            color = colors.cardBorder,
                            shape = heroShape
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        scoreColor.copy(alpha = if (theme.resolvedDark) 0.12f else 0.08f),
                                        Color.Transparent
                                    )
                                )
                            )
                            .padding(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            HealthScoreRing(
                                score = if (gaugeRevealed) healthScore else 0,
                                accentColor = scoreColor,
                                grade = gradeLabel
                            )

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (totalProblemAccounts == 0) "Vault Secured" else "$totalProblemAccounts Account${if (totalProblemAccounts == 1) "" else "s"} Need Action",
                                    color = colors.text,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.3).sp
                                )
                                Text(
                                    text = if (totalProblemAccounts == 0) {
                                        "All ${report.totalChecked} accounts in $activeWs use strong, unique passwords."
                                    } else {
                                        "Audited ${report.totalChecked} accounts in $activeWs offline."
                                    },
                                    color = colors.mutedText,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    modifier = Modifier.padding(top = 4.dp)
                                )

                                if (weakestTarget != null) {
                                    Spacer(Modifier.height(12.dp))
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(scoreColor.copy(alpha = 0.14f))
                                            .clickable {
                                                controller.navigate(VaultRoute.Edit(weakestTarget.item.id))
                                            }
                                            .padding(horizontal = 13.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        IonIcon("flash-outline", 14.dp, scoreColor)
                                        Text(
                                            text = "Fix ${weakestTarget.item.service}",
                                            color = scoreColor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    VaultDivider()

                    // 3-Column Audit Breakdown Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp, horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AuditMetricCell(
                            value = healthyCount.toString(),
                            label = "Strong & Unique",
                            color = emerald,
                            modifier = Modifier.weight(1f)
                        )
                        AuditMetricDivider()
                        AuditMetricCell(
                            value = report.weakItems.size.toString(),
                            label = "Weak",
                            color = if (report.weakItems.isNotEmpty()) dangerRed else emerald,
                            modifier = Modifier.weight(1f)
                        )
                        AuditMetricDivider()
                        AuditMetricCell(
                            value = report.reusedAccountCount.toString(),
                            label = "Reused",
                            color = if (report.reusedAccountCount > 0) amber else emerald,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 2. All Clear State vs Issue Sections
                if (report.weakItems.isEmpty() && report.reusedGroups.isEmpty()) {
                    AllClearShowcase(totalChecked = report.totalChecked)
                } else {
                    // Interactive Filter Pills
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val allCount = totalProblemAccounts
                        HealthFilterChip(
                            label = "All ($allCount)",
                            selected = activeFilter == HealthFilter.ALL,
                            accent = colors.primary,
                            onClick = { activeFilter = HealthFilter.ALL }
                        )
                        if (sortedWeak.isNotEmpty()) {
                            HealthFilterChip(
                                label = "Weak (${sortedWeak.size})",
                                selected = activeFilter == HealthFilter.WEAK,
                                accent = dangerRed,
                                onClick = { activeFilter = HealthFilter.WEAK }
                            )
                        }
                        if (report.reusedAccountCount > 0) {
                            HealthFilterChip(
                                label = "Reused (${report.reusedAccountCount})",
                                selected = activeFilter == HealthFilter.REUSED,
                                accent = amber,
                                onClick = { activeFilter = HealthFilter.REUSED }
                            )
                        }
                    }

                    LaunchedEffect(sortedWeak.size, report.reusedAccountCount) {
        if (activeFilter == HealthFilter.WEAK && sortedWeak.isEmpty()) {
            activeFilter = HealthFilter.ALL
        } else if (activeFilter == HealthFilter.REUSED && report.reusedAccountCount == 0) {
            activeFilter = HealthFilter.ALL
        }
    }

    // Weak Passwords Section
                    if (sortedWeak.isNotEmpty() && (activeFilter == HealthFilter.ALL || activeFilter == HealthFilter.WEAK)) {
                        SectionHeaderText(
                            text = "Weak Passwords",
                            color = dangerRed,
                            modifier = Modifier.padding(top = 14.dp)
                        )
                        SegmentedListGroup {
                            sortedWeak.forEachIndexed { idx, entry ->
                                SegmentedCardContainer(index = idx, count = sortedWeak.size) {
                                    WeakPasswordCardRow(
                                        service = entry.item.service,
                                        username = entry.item.username.ifEmpty { "No username" },
                                        strengthScore = entry.strengthScore,
                                        onClick = { controller.navigate(VaultRoute.Edit(entry.item.id)) }
                                    )
                                }
                            }
                        }
                    }

                    // Reused Password Groups
                    if (report.reusedGroups.isNotEmpty() && (activeFilter == HealthFilter.ALL || activeFilter == HealthFilter.REUSED)) {
                        SectionHeaderText(
                            text = "Reused Passwords",
                            color = amber,
                            modifier = Modifier.padding(top = 18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            report.reusedGroups.forEachIndexed { groupIdx, group ->
                                Column {
                                    Row(
                                        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        IonIcon("repeat-outline", 14.dp, amber)
                                        Text(
                                            text = "Group ${groupIdx + 1} \u00B7 Shared by ${group.entries.size} accounts",
                                            color = colors.mutedText,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    SegmentedListGroup {
                                        group.entries.forEachIndexed { idx, entry ->
                                            SegmentedCardContainer(index = idx, count = group.entries.size) {
                                                ReusedAccountRow(
                                                    service = entry.item.service,
                                                    username = entry.item.username.ifEmpty { "No username" },
                                                    sharedCount = group.entries.size,
                                                    onClick = { controller.navigate(VaultRoute.Edit(entry.item.id)) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthScoreRing(
    score: Int,
    accentColor: Color,
    grade: String
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val sweepFraction by animateFloatAsState(
        targetValue = (score / 100f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow),
        label = "healthRingSweep"
    )
    val trackColor = if (theme.resolvedDark) Color(0xFF2B303C) else Color(0xFFE7ECF5)

    Box(
        modifier = Modifier.size(106.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val stroke = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke
            )
            drawArc(
                color = accentColor,
                startAngle = -90f,
                sweepAngle = 360f * sweepFraction,
                useCenter = false,
                style = stroke
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$score%",
                color = colors.text,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = grade,
                color = accentColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun AuditMetricCell(
    value: String,
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    val colors = LocalVaultTheme.current.colors
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            color = color,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            color = colors.mutedText,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun AuditMetricDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(26.dp)
            .background(LocalVaultTheme.current.colors.border)
    )
}

@Composable
private fun HealthFilterChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    val bg = if (selected) accent.copy(alpha = 0.14f) else colors.card
    val borderCol = if (selected) accent.copy(alpha = 0.4f) else colors.border
    val textColor = if (selected) accent else colors.mutedText

    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, borderCol, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun WeakPasswordCardRow(
    service: String,
    username: String,
    strengthScore: Int,
    onClick: () -> Unit
) {
    val theme = LocalVaultTheme.current
    val colors = theme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "weakRowScale"
    )
    val barColor = if (strengthScore < 40) Color(0xFFEF4444) else Color(0xFFF97316)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 15.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ServiceIconBadge(service = service, badgeSize = 40.dp, iconSize = 19.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = service,
                    color = colors.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = username,
                    color = colors.mutedText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.11f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "Fix",
                    color = colors.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (theme.resolvedDark) Color(0xFF2B303C) else Color(0xFFEAF0F8))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((strengthScore / 100f).coerceIn(0.08f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(barColor)
                )
            }
            Text(
                text = "$strengthScore/100",
                color = barColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ReusedAccountRow(
    service: String,
    username: String,
    sharedCount: Int,
    onClick: () -> Unit
) {
    val colors = LocalVaultTheme.current.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "reusedRowScale"
    )
    val amber = Color(0xFFF59E0B)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 15.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ServiceIconBadge(service = service, badgeSize = 40.dp, iconSize = 19.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = service,
                color = colors.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$username \u00B7 Used ${sharedCount}x",
                color = colors.mutedText,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp)
            )
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(amber.copy(alpha = 0.13f))
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = "Change",
                color = amber,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun AllClearShowcase(totalChecked: Int) {
    val colors = LocalVaultTheme.current.colors
    val emerald = Color(0xFF10B981)
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
            .clip(shape)
            .background(emerald.copy(alpha = 0.085f))
            .border(1.dp, emerald.copy(alpha = 0.24f), shape)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsIconBadge(
            icon = "checkmark-circle-outline",
            tint = emerald,
            size = 44.dp,
            iconSize = 23.dp,
            cornerRadius = 14.dp
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "All Passwords Strong & Unique",
                color = colors.text,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Every one of your $totalChecked accounts passed offline strength and uniqueness checks.",
                color = colors.mutedText,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@Composable
private fun EmptyHealthState(activeWorkspace: String) {
    val colors = LocalVaultTheme.current.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 72.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SettingsIconBadge(
            icon = "shield-checkmark-outline",
            tint = colors.primary,
            size = 76.dp,
            iconSize = 38.dp,
            cornerRadius = 24.dp
        )
        Spacer(Modifier.height(16.dp))
        Text("No Passwords to Audit", color = colors.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Add passwords to $activeWorkspace to inspect strength scores and duplicate usage offline.",
            color = colors.mutedText,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center
        )
    }
}
