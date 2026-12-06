package com.chiranth7.vaultx.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chiranth7.vaultx.core.permanentlyDelete
import com.chiranth7.vaultx.core.restoreDeleted
import com.chiranth7.vaultx.ui.components.AlertType
import com.chiranth7.vaultx.ui.VaultAppController
import com.chiranth7.vaultx.ui.components.LocalVaultTheme
import com.chiranth7.vaultx.ui.components.VaultHeaderRow
import java.text.DateFormat
import java.util.Date

@Composable
fun RecentlyDeletedScreen(controller: VaultAppController) {
    val vault = controller.vault ?: return
    val colors = LocalVaultTheme.current.colors
    val entries = vault.recentlyDeleted.sortedByDescending { it.deletedAt }

    Column(
        Modifier.fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        VaultHeaderRow(title = "Recently Deleted", onBack = { controller.popBack() })
        if (entries.isEmpty()) {
            Text("No recently deleted items", color = colors.mutedText, modifier = Modifier.padding(16.dp))
            return@Column
        }

        LazyColumn(
            contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    "Restore items to their original workspace or remove them from this vault.",
                    color = colors.mutedText,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            items(entries, key = { it.trashId }) { entry ->
                Column(
                    Modifier.fillMaxWidth()
                        .background(colors.card, RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Text(entry.title, color = colors.text, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(entry.deletedAt))
                    Text(
                        listOf(entry.typeLabel, entry.workspace, date).joinToString("  ·  "),
                        color = colors.mutedText,
                        fontSize = 13.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            controller.mutateVaultAsync(
                                errorFallback = "Failed to restore item",
                                onSuccess = { controller.showToast("Item restored") }
                            ) { it.restoreDeleted(entry.trashId) }
                        }) {
                            Text("Restore", color = colors.primary)
                        }
                        TextButton(onClick = {
                            controller.showAlert(
                                title = "Delete Permanently?",
                                message = "This removes “" + entry.title + "” from this vault. Existing backups may still contain a copy.",
                                cancelText = "Cancel",
                                confirmText = "Delete Permanently",
                                type = AlertType.DESTRUCTIVE,
                                onConfirm = {
                                    controller.mutateVaultAsync(
                                        errorFallback = "Failed to permanently delete item",
                                        onSuccess = { controller.showToast("Item permanently deleted") }
                                    ) { it.permanentlyDelete(entry.trashId) }
                                }
                            )
                        }) {
                            Text("Delete Permanently", color = Color(0xFFEF4444))
                        }
                    }
                }
            }
        }
    }
}
