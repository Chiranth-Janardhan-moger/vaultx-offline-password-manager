package com.chiranth7.vaultx.core

data class HealthEntry(
    val item: PasswordItem,
    val globalIndex: Int,
    val strengthScore: Int
)

data class ReusedPasswordGroup(
    val password: String,
    val entries: List<HealthEntry>
)

data class PasswordHealthReport(
    val totalChecked: Int,
    val weakItems: List<HealthEntry>,
    val reusedGroups: List<ReusedPasswordGroup>,
    val reusedAccountCount: Int
)

object PasswordHealthAnalyzer {
    fun analyze(
        passwords: List<PasswordItem>?,
        workspace: String = "Personal"
    ): PasswordHealthReport {
        val list = passwords.orEmpty()
        val targetWs = VaultData.normalizeWorkspaceName(workspace)
        val weakItems = mutableListOf<HealthEntry>()
        val byPassword = linkedMapOf<String, MutableList<HealthEntry>>()
        var totalChecked = 0

        list.forEachIndexed { globalIndex, item ->
            if (item.effectiveWorkspace != targetWs) return@forEachIndexed
            if (item.isNote) return@forEachIndexed
            val pw = item.password
            if (pw.isEmpty()) return@forEachIndexed
            totalChecked++

            val strength = PasswordStrength.checkPasswordStrength(pw)
            val entry = HealthEntry(item = item, globalIndex = globalIndex, strengthScore = strength.score)

            if (strength.strength == PasswordStrengthLevel.WEAK || strength.strength == PasswordStrengthLevel.FAIR) {
                weakItems.add(entry)
            }
            byPassword.getOrPut(pw) { mutableListOf() }.add(entry)
        }

        val reusedGroups = mutableListOf<ReusedPasswordGroup>()
        var reusedAccountCount = 0
        for ((password, entries) in byPassword) {
            if (entries.size >= 2) {
                reusedGroups.add(ReusedPasswordGroup(password, entries))
                reusedAccountCount += entries.size
            }
        }

        return PasswordHealthReport(
            totalChecked = totalChecked,
            weakItems = weakItems,
            reusedGroups = reusedGroups,
            reusedAccountCount = reusedAccountCount
        )
    }
}
