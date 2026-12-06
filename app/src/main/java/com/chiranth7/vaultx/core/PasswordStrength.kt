package com.chiranth7.vaultx.core

enum class PasswordStrengthLevel(val label: String, val colorHex: Long) {
    WEAK("Weak", 0xFFEF4444),
    FAIR("Fair", 0xFFF97316),
    GOOD("Good", 0xFFEAB308),
    STRONG("Strong", 0xFF22C55E),
    VERY_STRONG("Very Strong", 0xFF10B981)
}

data class PasswordStrengthResult(
    val strength: PasswordStrengthLevel,
    val score: Int,
    val feedback: String,
    val colorHex: Long
)

data class GeneratePasswordOptions(
    val uppercase: Boolean = true,
    val lowercase: Boolean = true,
    val numbers: Boolean = true,
    val symbols: Boolean = true
)

object PasswordStrength {
    private const val UPPERCASE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val LOWERCASE_CHARS = "abcdefghijkmnopqrstuvwxyz"
    private const val NUMBER_CHARS = "23456789"
    private const val SYMBOL_CHARS = "!@#$%^&*()_+-=[]{}|;:,.<>?"

    private val REPEAT_REGEX = Regex("(.)\\1{2,}")
    private val LOWER_REGEX = Regex("[a-z]")
    private val UPPER_REGEX = Regex("[A-Z]")
    private val DIGIT_REGEX = Regex("\\d")
    private val SYMBOL_REGEX = Regex("[^A-Za-z0-9]")

    const val MIN_PASSPHRASE_LENGTH = 15
    const val MIN_SUPPORTED_MASTER_PASSWORD_LENGTH = 64

    const val BACKUP_PASSPHRASE_GUIDANCE =
        "Use at least 15 characters and avoid common passwords and predictable sequences."
    const val MASTER_PASSWORD_GUIDANCE =
        "Use at least 15 characters and avoid common passwords and predictable sequences."

    private val commonPattern = Regex(
        """[0-9!@#$%^&*._-]*(?:password|passw0rd|qwerty|azerty|letmein|admin|welcome|iloveyou|changeme|abc123|123456|correcthorsebatterystaple)(?:[0-9!@#$%^&*._-]|(?:password|qwerty))*"""
    )
    private val repeatedPattern = Regex("""(.{1,4})\1{2,}""")
    private val predictableRows = listOf("01234567890123456789", "abcdefghijklmnopqrstuvwxyz", "qwertyuiopasdfghjklzxcvbnm")

    private fun isPredictable(password: String): Boolean {
        val normalized = password.lowercase().filterNot(Char::isWhitespace)
        if (normalized.isEmpty()) return true
        val lettersAndDigits = normalized.filter(Char::isLetterOrDigit)
        if (lettersAndDigits.isEmpty()) {
            return repeatedPattern.matches(normalized) || normalized.toSet().size < 4
        }
        return commonPattern.matches(normalized) ||
            repeatedPattern.matches(lettersAndDigits) ||
            (lettersAndDigits.length >= 4 &&
                predictableRows.any { lettersAndDigits in it || lettersAndDigits in it.reversed() })
    }

    fun isValidNewBackupPassphrase(passphrase: String): Boolean =
        passphrase.length >= MIN_PASSPHRASE_LENGTH && !isPredictable(passphrase)

    fun isValidNewMasterPassword(password: String): Boolean =
        password.length >= MIN_PASSPHRASE_LENGTH && !isPredictable(password)

    fun generateBackupPassphrase(): String = generateSecurePassword(24)

    fun generateSecurePassword(
        length: Int = 16,
        options: GeneratePasswordOptions = GeneratePasswordOptions()
    ): String {
        val targetLength = length.coerceAtLeast(1)
        val pool = StringBuilder()
        val mandatory = mutableListOf<Char>()

        if (options.uppercase) {
            pool.append(UPPERCASE_CHARS)
            mandatory.add(UPPERCASE_CHARS[VaultCrypto.randomInt(UPPERCASE_CHARS.length)])
        }
        if (options.lowercase) {
            pool.append(LOWERCASE_CHARS)
            mandatory.add(LOWERCASE_CHARS[VaultCrypto.randomInt(LOWERCASE_CHARS.length)])
        }
        if (options.numbers) {
            pool.append(NUMBER_CHARS)
            mandatory.add(NUMBER_CHARS[VaultCrypto.randomInt(NUMBER_CHARS.length)])
        }
        if (options.symbols) {
            pool.append(SYMBOL_CHARS)
            mandatory.add(SYMBOL_CHARS[VaultCrypto.randomInt(SYMBOL_CHARS.length)])
        }

        if (pool.isEmpty()) {
            pool.append(LOWERCASE_CHARS).append(NUMBER_CHARS)
        }

        val poolStr = pool.toString()
        val remainingLength = maxOf(0, targetLength - mandatory.size)
        val chars = mandatory.toMutableList()
        for (i in 0 until remainingLength) {
            chars.add(poolStr[VaultCrypto.randomInt(poolStr.length)])
        }

        for (i in chars.size - 1 downTo 1) {
            val j = VaultCrypto.randomInt(i + 1)
            val temp = chars[i]
            chars[i] = chars[j]
            chars[j] = temp
        }
        if (chars.size > targetLength) {
            return String(chars.take(targetLength).toCharArray())
        }
        return String(chars.toCharArray())
    }

    fun checkPasswordStrength(password: String): PasswordStrengthResult {
        if (password.isEmpty()) {
            return PasswordStrengthResult(PasswordStrengthLevel.WEAK, 0, "Password is required", 0xFFEF4444)
        }
        if (isPredictable(password)) {
            return PasswordStrengthResult(PasswordStrengthLevel.WEAK, 15, "Weak - avoid common passwords and patterns", 0xFFEF4444)
        }
        var score = minOf(password.length * 4, 40)
        if (LOWER_REGEX.containsMatchIn(password)) score += 15
        if (UPPER_REGEX.containsMatchIn(password)) score += 15
        if (DIGIT_REGEX.containsMatchIn(password)) score += 15
        if (SYMBOL_REGEX.containsMatchIn(password)) score += 15
        if (REPEAT_REGEX.containsMatchIn(password)) score -= 15
        score = score.coerceIn(0, 100)

        return when {
            score < 40 -> PasswordStrengthResult(PasswordStrengthLevel.WEAK, score, "Weak - add more characters", 0xFFEF4444)
            score < 60 -> PasswordStrengthResult(PasswordStrengthLevel.FAIR, score, "Fair - consider adding symbols", 0xFFF97316)
            score < 80 -> PasswordStrengthResult(PasswordStrengthLevel.GOOD, score, "Good - strong password", 0xFFEAB308)
            score < 95 -> PasswordStrengthResult(PasswordStrengthLevel.STRONG, score, "Strong - good password", 0xFF22C55E)
            else -> PasswordStrengthResult(PasswordStrengthLevel.VERY_STRONG, score, "Very strong - excellent!", 0xFF10B981)
        }
    }
}
