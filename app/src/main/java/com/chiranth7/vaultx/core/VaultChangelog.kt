package com.chiranth7.vaultx.core

data class ChangelogFeature(
    val icon: String,
    val accentHex: Long,
    val title: String,
    val description: String
)

data class VaultReleaseNote(
    val versionName: String,
    val releaseLabel: String,
    val summary: String,
    val features: List<ChangelogFeature>
)

object VaultChangelog {
    val LOGIN_VERSION_SEQUENCE = listOf("1.4.6", "1.4.0", "1.0.0", "2.0.0")

    val RELEASES: List<VaultReleaseNote> = listOf(
        VaultReleaseNote(
            versionName = "2.0.0",
            releaseLabel = "Compact & Fast",
            summary = "89% smaller app size with faster startup, refreshed screens, and single-file auto backups.",
            features = listOf(
                ChangelogFeature(
                    icon = "rocket-outline",
                    accentHex = 0xFF3B7DED,
                    title = "89% Smaller App Size",
                    description = "Reduced from ~25 MB to ~2.9 MB per device (~96% smaller universal APK, down from ~75 MB to ~3.2 MB)."
                ),
                ChangelogFeature(
                    icon = "sparkles-outline",
                    accentHex = 0xFF8B5CF6,
                    title = "Redesigned UI Everywhere",
                    description = "Softer Unlock flow, structured Settings with top-right search, App Info bento grid, and 2x2 Wallet actions."
                ),
                ChangelogFeature(
                    icon = "timer-outline",
                    accentHex = 0xFF10B981,
                    title = "Next-Gen 2FA Authenticator",
                    description = "Live 30s countdown ring, filter search, haptic tap-to-copy, and expiring Next-code preview."
                ),
                ChangelogFeature(
                    icon = "pulse-outline",
                    accentHex = 0xFFF59E0B,
                    title = "Password Health Gauge",
                    description = "Animated security score ring, Weak/Reused filter tabs, strength bars, and one-tap Fix."
                ),
                ChangelogFeature(
                    icon = "sync-outline",
                    accentHex = 0xFF6366F1,
                    title = "Single-File Auto Backup",
                    description = "Updates one clean vaultx-auto-backup.vxb file in place instead of creating duplicate files."
                ),
                ChangelogFeature(
                    icon = "wallet-outline",
                    accentHex = 0xFF0EA5E9,
                    title = "Stacked Wallet & Secure Notes",
                    description = "Interactive card stack with custom gradients, favorites, and bouncy Password/Note switcher."
                )
            )
        )
    )
}
