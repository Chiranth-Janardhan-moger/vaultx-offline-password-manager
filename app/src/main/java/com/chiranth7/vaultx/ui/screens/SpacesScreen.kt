package com.chiranth7.vaultx.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.VaultRoute
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.VaultHeaderRow
import com.chiranth7.vaultx.ui.components.WorkspaceAddRowCard
import com.chiranth7.vaultx.ui.components.WorkspaceManagementHost
import com.chiranth7.vaultx.ui.components.WorkspaceRowCard

@Composable
fun SpacesScreen(
    controller: VaultAppController,
    fromLogin: Boolean
) {
    val colors = LocalVaultTheme.current.colors

    fun leaveAfterSelect() {
        if (fromLogin) controller.replace(VaultRoute.Dashboard) else controller.popBack()
    }

    WorkspaceManagementHost(
        controller = controller,
        onSelectWorkspace = { leaveAfterSelect() }
    ) { effectiveSpaces, getItemCounts, onOpenCreate, onOpenManage ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 14.dp)
        ) {
            VaultHeaderRow(
                title = "Workspaces",
                backIcon = if (fromLogin) "close" else "chevron-back",
                onBack = { leaveAfterSelect() },
                rightContent = if (fromLogin) {
                    {
                        Text(
                            text = "Skip",
                            color = colors.primary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { controller.replace(VaultRoute.Dashboard) }
                                .padding(vertical = 6.dp, horizontal = 8.dp)
                        )
                    }
                } else null
            )

            Text(
                text = "Choose a soft workspace to open",
                color = colors.mutedText,
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 4.dp, bottom = 16.dp)
            )

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 36.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(effectiveSpaces, key = { it }) { spaceName ->
                    val (pCount, cCount) = getItemCounts(spaceName)
                    WorkspaceRowCard(
                        name = spaceName,
                        accountCount = pCount,
                        cardCount = cCount,
                        isActive = controller.activeWorkspace == spaceName,
                        onClick = {
                            controller.updateActiveWorkspace(spaceName)
                            leaveAfterSelect()
                        },
                        onManageClick = if (spaceName == "Personal") null else {
                            { onOpenManage(spaceName) }
                        }
                    )
                }

                item(key = "__add_space__") {
                    WorkspaceAddRowCard(onClick = onOpenCreate)
                }
            }
        }
    }
}
