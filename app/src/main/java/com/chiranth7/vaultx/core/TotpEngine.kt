package com.chiranth7.vaultx.core

import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class TotpDetails(
    val code: String,
    val remainingSeconds: Int,
    val isValid: Boolean = true
)

sealed interface OtpAuthParseResult {
    data class Ok(
        val secret: String,
        val issuer: String? = null,
        val account: String? = null,
        val algorithm: String = "SHA1",
        val digits: Int = 6,
        val period: Int = 30,
        val warning: String? = null
    ) : OtpAuthParseResult

    data class Error(val error: String) : OtpAuthParseResult
}

data class MigrationAccount(
    val secret: String,
    val service: String,
    val username: String,
    val algorithm: String = "SHA1",
    val digits: Int = 6,
    val period: Int = 30,
    val warning: String? = null
)

sealed interface GoogleAuthMigrationResult {
    data class Ok(
        val accounts: List<MigrationAccount>,
        val skippedHotp: Int,
        val skippedUnsupported: Int = 0,
        val batchSize: Int? = null,
        val batchIndex: Int? = null
    ) : GoogleAuthMigrationResult

    data class Error(val error: String) : GoogleAuthMigrationResult
}

enum class AuthenticatorFileFormat {
    AEGIS, TWO_FAS, OTPAUTH_LIST
}

sealed interface AuthenticatorFileParseResult {
    data class Ok(
        val format: AuthenticatorFileFormat,
        val accounts: List<MigrationAccount>,
        val skippedHotp: Int,
        val skippedUnsupported: Int = 0
    ) : AuthenticatorFileParseResult

    data class Error(val error: String) : AuthenticatorFileParseResult
}

object TotpEngine {
    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private val BASE32_REGEX = Regex("^[A-Z2-7]+$")

    private fun base32ToBytes(base32: String): ByteArray {
        val clean = base32.replace(Regex("[\\s-]+"), "").replace(Regex("=+$"), "").uppercase()
        var bits = 0
        var value = 0
        val out = ArrayList<Byte>(clean.length * 5 / 8)
        for (ch in clean) {
            val idx = BASE32_ALPHABET.indexOf(ch)
            require(idx != -1) { "Invalid base32 char: $ch" }
            value = (value shl 5) or idx
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.add(((value ushr bits) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }

    private fun bytesToBase32(bytes: ByteArray): String {
        var bits = 0
        var value = 0
        val sb = StringBuilder()
        for (b in bytes) {
            value = (value shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                sb.append(BASE32_ALPHABET[(value ushr bits) and 31])
            }
        }
        if (bits > 0) {
            sb.append(BASE32_ALPHABET[(value shl (5 - bits)) and 31])
        }
        return sb.toString()
    }

    fun normalizeAlgorithm(raw: String?): String = when (raw?.trim()?.uppercase()) {
        null, "", "SHA1", "SHA-1" -> "SHA1"
        "SHA256", "SHA-256" -> "SHA256"
        "SHA512", "SHA-512" -> "SHA512"
        else -> "SHA1"
    }

    fun isSupportedAlgorithm(raw: String?): Boolean = when (raw?.trim()?.uppercase()) {
        null, "", "SHA1", "SHA-1", "SHA256", "SHA-256", "SHA512", "SHA-512" -> true
        else -> false
    }

    fun normalizeDigits(raw: Int?): Int = when (raw) {
        7, 8 -> raw
        else -> 6
    }

    fun isSupportedDigits(raw: Int?): Boolean = raw == null || raw in 6..8

    fun normalizePeriod(raw: Int?): Int =
        if (raw != null && raw in 1..300) raw else 30

    fun isSupportedPeriod(raw: Int?): Boolean = raw == null || raw in 1..300

    fun currentEpochSeconds(nowMs: Long = System.currentTimeMillis()): Long =
        if (nowMs >= 0L) nowMs / 1000L else (nowMs - 999L) / 1000L

    fun millisUntilNextSecondBoundary(nowMs: Long = System.currentTimeMillis()): Long {
        val rem = nowMs % 1000L
        return if (rem <= 0L) 1000L else (1000L - rem).coerceIn(1L, 1000L)
    }

    fun getTOTPCode(
        secret: String?,
        epochSeconds: Long? = null,
        algorithm: String = "SHA1",
        digits: Int = 6,
        period: Int = 30
    ): String {
        val safeDigits = normalizeDigits(digits)
        val placeholder = "-".repeat(safeDigits)
        val cleaned = normalizeAndValidateSecret(secret) ?: return placeholder
        val safePeriod = normalizePeriod(period)
        val jceAlgo = when (normalizeAlgorithm(algorithm)) {
            "SHA256" -> "HmacSHA256"
            "SHA512" -> "HmacSHA512"
            else -> "HmacSHA1"
        }
        val mod = when (safeDigits) {
            7 -> 10_000_000
            8 -> 100_000_000
            else -> 1_000_000
        }
        return try {
            val keyBytes = base32ToBytes(cleaned)
            val msg = ByteArray(8)
            var hmac: ByteArray? = null
            try {
                val epoch = epochSeconds ?: currentEpochSeconds()
                val counter = kotlin.math.floor(epoch.toDouble() / safePeriod.toDouble()).toLong()
                var v = counter
                for (i in 7 downTo 0) {
                    msg[i] = (v and 0xFF).toByte()
                    v = v ushr 8
                }
                hmac = VaultCrypto.hmac(jceAlgo, keyBytes, msg)
                val offset = hmac.last().toInt() and 0x0F
                val binary = ((hmac[offset].toInt() and 0x7F) shl 24) or
                    ((hmac[offset + 1].toInt() and 0xFF) shl 16) or
                    ((hmac[offset + 2].toInt() and 0xFF) shl 8) or
                    (hmac[offset + 3].toInt() and 0xFF)
                (binary % mod).toString().padStart(safeDigits, '0')
            } finally {
                keyBytes.fill(0)
                msg.fill(0)
                hmac?.fill(0)
            }
        } catch (_: Exception) {
            placeholder
        }
    }

    fun getTOTPDetails(
        secret: String?,
        epochSeconds: Long? = null,
        algorithm: String = "SHA1",
        digits: Int = 6,
        period: Int = 30
    ): TotpDetails {
        val safeDigits = normalizeDigits(digits)
        val safePeriod = normalizePeriod(period)
        val cleaned = normalizeAndValidateSecret(secret)
            ?: return TotpDetails(code = "-".repeat(safeDigits), remainingSeconds = 0, isValid = false)
        val epoch = epochSeconds ?: currentEpochSeconds()
        val modEpoch = ((epoch % safePeriod) + safePeriod) % safePeriod
        val remaining = (safePeriod - modEpoch).toInt()
        val code = getTOTPCode(cleaned, epoch, algorithm, safeDigits, safePeriod)
        return TotpDetails(code = code, remainingSeconds = remaining, isValid = !code.startsWith('-'))
    }

    fun normalizeAndValidateSecret(rawSecret: String?): String? {
        if (rawSecret == null) return null
        val cleaned = rawSecret.replace(Regex("[\\s-]+"), "").replace(Regex("=+$"), "").uppercase()
        if (cleaned.length < 8 || !BASE32_REGEX.matches(cleaned)) return null
        return try {
            base32ToBytes(cleaned)
            cleaned
        } catch (_: Exception) {
            null
        }
    }

    private fun safeDecodeUrlComponent(value: String, preservePlus: Boolean = false): String = try {
        val normalized = if (preservePlus) value.replace("+", "%2B") else value
        URLDecoder.decode(normalized, "UTF-8")
    } catch (_: Exception) {
        value
    }

    fun parseOtpAuthUri(raw: String?): OtpAuthParseResult {
        val input = raw?.trim().orEmpty()
        if (input.isEmpty()) {
            return OtpAuthParseResult.Error("Scanned QR code is empty.")
        }

        val lower = input.lowercase()
        if (lower.startsWith("otpauth-migration://")) {
            return OtpAuthParseResult.Error(
                "This is a Google Authenticator batch export QR code. Use \"Import from Google Authenticator\" in Settings -> Backup & Restore to import all accounts at once."
            )
        }

        if (lower.startsWith("otpauth://")) {
            val schemeRemoved = input.substring("otpauth://".length)
            val slashIdx = schemeRemoved.indexOf('/')
            val type = (if (slashIdx == -1) schemeRemoved else schemeRemoved.substring(0, slashIdx)).lowercase()

            if (type == "hotp") {
                return OtpAuthParseResult.Error(
                    "Counter-based (HOTP) 2FA codes are not supported. Only time-based (TOTP) codes are supported."
                )
            }
            if (type != "totp") {
                return OtpAuthParseResult.Error(
                    "Unsupported 2FA QR code format. Expected a TOTP authenticator URI."
                )
            }

            val rest = if (slashIdx == -1) "" else schemeRemoved.substring(slashIdx + 1)
            val qIdx = rest.indexOf('?')
            val rawLabel = if (qIdx == -1) rest else rest.substring(0, qIdx)
            val rawQuery = if (qIdx == -1) "" else rest.substring(qIdx + 1)

            val decodedLabel = safeDecodeUrlComponent(rawLabel, preservePlus = true).trim()
            var labelIssuer: String? = null
            var account: String? = null
            val colonIdx = decodedLabel.indexOf(':')
            if (colonIdx != -1) {
                val left = decodedLabel.substring(0, colonIdx).trim()
                val right = decodedLabel.substring(colonIdx + 1).trim()
                if (left.isNotEmpty()) labelIssuer = left
                if (right.isNotEmpty()) account = right
            } else if (decodedLabel.isNotEmpty()) {
                account = decodedLabel
            }

            val params = mutableMapOf<String, String>()
            if (rawQuery.isNotEmpty()) {
                for (pair in rawQuery.split('&')) {
                    if (pair.isEmpty()) continue
                    val eqIdx = pair.indexOf('=')
                    val key = (if (eqIdx == -1) pair else pair.substring(0, eqIdx)).lowercase()
                    val valStr = if (eqIdx == -1) "" else safeDecodeUrlComponent(pair.substring(eqIdx + 1))
                    params[key] = valStr
                }
            }

            val secretParam = params["secret"]
                ?: return OtpAuthParseResult.Error("The scanned 2FA QR code does not contain a secret key.")
            val secret = normalizeAndValidateSecret(secretParam)
                ?: return OtpAuthParseResult.Error("The scanned 2FA QR code contains an invalid Base32 secret key.")

            val issuer = params["issuer"]?.trim()?.takeIf { it.isNotEmpty() } ?: labelIssuer
            val rawAlgo = params["algorithm"]?.trim()
            val rawDigitsStr = params["digits"]?.trim()?.takeIf { it.isNotEmpty() }
            val parsedDigits = rawDigitsStr?.toIntOrNull()
            val rawPeriodStr = params["period"]?.trim()?.takeIf { it.isNotEmpty() }
            val parsedPeriod = rawPeriodStr?.toIntOrNull()

            val unsupportedParts = mutableListOf<String>()
            if (!isSupportedAlgorithm(rawAlgo)) {
                unsupportedParts.add("algorithm=${rawAlgo?.uppercase()}")
            }
            if (rawDigitsStr != null && (parsedDigits == null || !isSupportedDigits(parsedDigits))) {
                unsupportedParts.add("digits=$rawDigitsStr")
            }
            if (rawPeriodStr != null && (parsedPeriod == null || !isSupportedPeriod(parsedPeriod))) {
                unsupportedParts.add("period=${rawPeriodStr}s")
            }

            if (unsupportedParts.isNotEmpty()) {
                return OtpAuthParseResult.Error(
                    "Unsupported 2FA parameters (${unsupportedParts.joinToString(", ")}). Supported: SHA1/SHA256/SHA512, 6–8 digits, period 1–300s."
                )
            }

            return OtpAuthParseResult.Ok(
                secret = secret,
                issuer = issuer,
                account = account,
                algorithm = normalizeAlgorithm(rawAlgo),
                digits = normalizeDigits(parsedDigits),
                period = normalizePeriod(parsedPeriod)
            )
        }

        val rawSecret = normalizeAndValidateSecret(input)
        if (rawSecret != null) {
            return OtpAuthParseResult.Ok(secret = rawSecret)
        }

        return OtpAuthParseResult.Error("Invalid 2FA QR code. No valid TOTP secret key was found.")
    }

    private data class VarintResult(val value: Long, val next: Int)

    private fun readVarint(buf: ByteArray, start: Int): VarintResult? {
        var value = 0L
        var shift = 0
        var idx = start
        for (i in 0 until 8) {
            if (idx >= buf.size) return null
            val b = buf[idx++].toInt() and 0xFF
            value = value or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) {
                return VarintResult(value, idx)
            }
            shift += 7
        }
        return null
    }

    private fun safeBoundedEnd(bufSize: Int, len: VarintResult): Int? {
        if (len.value < 0L || len.value > (bufSize - len.next).toLong()) return null
        return len.next + len.value.toInt()
    }

    private fun skipProtoField(buf: ByteArray, offset: Int, wireType: Int): Int? = when (wireType) {
        0 -> readVarint(buf, offset)?.next
        1 -> if (offset + 8 <= buf.size) offset + 8 else null
        2 -> {
            val len = readVarint(buf, offset) ?: return null
            safeBoundedEnd(buf.size, len)
        }
        5 -> if (offset + 4 <= buf.size) offset + 4 else null
        else -> null
    }

    private data class OtpProtoParams(
        var secretBytes: ByteArray? = null,
        var name: String? = null,
        var issuer: String? = null,
        var algorithm: Int? = null,
        var digits: Int? = null,
        var type: Int? = null
    )

    private fun parseOtpParametersProto(buf: ByteArray): OtpProtoParams? {
        val out = OtpProtoParams()
        var offset = 0
        while (offset < buf.size) {
            val tag = readVarint(buf, offset) ?: return null
            offset = tag.next
            val fieldNum = (tag.value ushr 3).toInt()
            val wireType = (tag.value and 0x07).toInt()

            if (wireType == 2 && (fieldNum == 1 || fieldNum == 2 || fieldNum == 3)) {
                val len = readVarint(buf, offset) ?: return null
                val end = safeBoundedEnd(buf.size, len) ?: return null
                val slice = buf.copyOfRange(len.next, end)
                offset = end
                when (fieldNum) {
                    1 -> out.secretBytes = slice
                    2 -> out.name = String(slice, StandardCharsets.UTF_8)
                    3 -> out.issuer = String(slice, StandardCharsets.UTF_8)
                }
            } else if (wireType == 0 && (fieldNum == 4 || fieldNum == 5 || fieldNum == 6)) {
                val v = readVarint(buf, offset) ?: return null
                offset = v.next
                when (fieldNum) {
                    4 -> out.algorithm = v.value.toInt()
                    5 -> out.digits = v.value.toInt()
                    6 -> out.type = v.value.toInt()
                }
            } else {
                offset = skipProtoField(buf, offset, wireType) ?: return null
            }
        }
        return out
    }

    fun parseGoogleAuthMigrationUri(raw: String?): GoogleAuthMigrationResult {
        val input = raw?.trim().orEmpty()
        if (!input.lowercase().startsWith("otpauth-migration://")) {
            return GoogleAuthMigrationResult.Error("Not a Google Authenticator export QR code.")
        }

        val qIdx = input.indexOf('?')
        val rawQuery = if (qIdx == -1) "" else input.substring(qIdx + 1)
        var dataParam = ""
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eqIdx = pair.indexOf('=')
            if (eqIdx == -1) continue
            if (pair.substring(0, eqIdx).equals("data", ignoreCase = true)) {
                dataParam = safeDecodeUrlComponent(pair.substring(eqIdx + 1), preservePlus = true)
                break
            }
        }

        if (dataParam.isEmpty()) {
            return GoogleAuthMigrationResult.Error("Google Authenticator export QR code is missing account data.")
        }

        val payload = try {
            val normalized = dataParam.replace('-', '+').replace('_', '/').replace(Regex("\\s+"), "")
            val padLen = (4 - (normalized.length % 4)) % 4
            VaultCrypto.base64Decode(normalized + "=".repeat(padLen))
        } catch (_: Exception) {
            return GoogleAuthMigrationResult.Error("Could not decode Google Authenticator export payload.")
        }
        if (payload.isEmpty()) {
            return GoogleAuthMigrationResult.Error("Could not decode Google Authenticator export payload.")
        }

        val accounts = mutableListOf<MigrationAccount>()
        var skippedHotp = 0
        var skippedUnsupported = 0
        var batchSize: Int? = null
        var batchIndex: Int? = null

        var offset = 0
        while (offset < payload.size) {
            val tag = readVarint(payload, offset)
                ?: return GoogleAuthMigrationResult.Error("Malformed Google Authenticator export data.")
            offset = tag.next
            val fieldNum = (tag.value ushr 3).toInt()
            val wireType = (tag.value and 0x07).toInt()

            if (fieldNum == 1 && wireType == 2) {
                val len = readVarint(payload, offset)
                    ?: return GoogleAuthMigrationResult.Error("Malformed Google Authenticator export entry.")
                val end = safeBoundedEnd(payload.size, len)
                    ?: return GoogleAuthMigrationResult.Error("Malformed Google Authenticator export entry.")
                val entryBytes = payload.copyOfRange(len.next, end)
                offset = end

                val parsed = parseOtpParametersProto(entryBytes)
                    ?: return GoogleAuthMigrationResult.Error("Malformed Google Authenticator account entry.")

                if (parsed.type == 1) {
                    skippedHotp++
                    continue
                }
                val algo = when (parsed.algorithm) {
                    null, 0, 1 -> "SHA1"
                    2 -> "SHA256"
                    3 -> "SHA512"
                    else -> {
                        skippedUnsupported++
                        continue
                    }
                }
                val digits = when (parsed.digits) {
                    null, 0, 1 -> 6
                    2 -> 8
                    else -> {
                        skippedUnsupported++
                        continue
                    }
                }
                val secretBytes = parsed.secretBytes ?: continue
                if (secretBytes.isEmpty()) continue
                val secret = normalizeAndValidateSecret(bytesToBase32(secretBytes)) ?: continue

                val rawName = parsed.name?.trim().orEmpty()
                val colonIdx = rawName.indexOf(':')
                val labelIssuer = if (colonIdx != -1) rawName.substring(0, colonIdx).trim() else ""
                val account = if (colonIdx != -1) rawName.substring(colonIdx + 1).trim() else rawName

                val service = parsed.issuer?.trim()?.takeIf { it.isNotEmpty() }
                    ?: labelIssuer.takeIf { it.isNotEmpty() }
                    ?: account.takeIf { it.isNotEmpty() }
                    ?: "Imported 2FA"
                val username = account.takeIf { it.isNotEmpty() } ?: service

                accounts.add(
                    MigrationAccount(
                        secret = secret,
                        service = service,
                        username = username,
                        algorithm = algo,
                        digits = digits,
                        period = 30
                    )
                )
            } else if (wireType == 0 && (fieldNum == 3 || fieldNum == 4)) {
                val v = readVarint(payload, offset)
                    ?: return GoogleAuthMigrationResult.Error("Malformed Google Authenticator batch metadata.")
                offset = v.next
                if (fieldNum == 3) batchSize = v.value.toInt()
                else batchIndex = v.value.toInt()
            } else {
                offset = skipProtoField(payload, offset, wireType)
                    ?: return GoogleAuthMigrationResult.Error("Malformed Google Authenticator export payload.")
            }
        }

        if (accounts.isEmpty()) {
            return GoogleAuthMigrationResult.Error(
                when {
                    skippedHotp > 0 && skippedUnsupported == 0 ->
                        "Only counter-based (HOTP) accounts were found. VaultX supports time-based (TOTP) accounts."
                    skippedUnsupported > 0 ->
                        "No supported TOTP accounts were found ($skippedUnsupported unsupported skipped)."
                    else ->
                        "No valid 2FA accounts were found in this Google Authenticator QR code."
                }
            )
        }

        return GoogleAuthMigrationResult.Ok(
            accounts = accounts,
            skippedHotp = skippedHotp,
            skippedUnsupported = skippedUnsupported,
            batchSize = batchSize,
            batchIndex = batchIndex
        )
    }

    fun parseAuthenticatorExportFile(rawContent: String?): AuthenticatorFileParseResult {
        val content = rawContent?.trim()?.trimStart('\uFEFF')?.trim().orEmpty()
        if (content.isEmpty()) {
            return AuthenticatorFileParseResult.Error("The selected file is empty.")
        }

        val accounts = mutableListOf<MigrationAccount>()
        var skippedHotp = 0
        var skippedUnsupported = 0

        if (content.startsWith("[")) {
            return AuthenticatorFileParseResult.Error(
                "Unsupported JSON format. Expected an unencrypted Aegis or 2FAS export file."
            )
        }

        fun optNonNullString(obj: org.json.JSONObject?, key: String, fallback: String = ""): String =
            if (obj == null || obj.isNull(key)) fallback else obj.optString(key, fallback)

        if (content.startsWith("{")) {
            val parsed = try {
                org.json.JSONObject(content)
            } catch (_: Exception) {
                return AuthenticatorFileParseResult.Error("Invalid JSON file. Could not parse authenticator export.")
            }

            // Encrypted Aegis check
            val header = parsed.optJSONObject("header")
            if (header != null && !header.isNull("slots") && parsed.opt("db") is String) {
                return AuthenticatorFileParseResult.Error(
                    "Encrypted Aegis exports are not supported. Export as plain-text JSON in Aegis."
                )
            }

            // 1. Aegis unencrypted JSON
            val dbObj = parsed.optJSONObject("db")
            val entries = dbObj?.optJSONArray("entries")
            if (entries != null) {
                for (i in 0 until entries.length()) {
                    val entry = entries.optJSONObject(i) ?: continue
                    val type = optNonNullString(entry, "type", "").lowercase()
                    if (type == "hotp") {
                        skippedHotp++
                        continue
                    }
                    if (type.isNotEmpty() && type != "totp") continue

                    val info = entry.optJSONObject("info")
                    val rawAlgo = optNonNullString(info, "algo", "SHA1").trim()
                    val rawDigits = if (info != null && info.has("digits") && !info.isNull("digits")) info.optInt("digits", 6) else 6
                    val rawPeriod = if (info != null && info.has("period") && !info.isNull("period")) info.optInt("period", 30) else 30
                    if (!isSupportedAlgorithm(rawAlgo) || !isSupportedDigits(rawDigits) || !isSupportedPeriod(rawPeriod)) {
                        skippedUnsupported++
                        continue
                    }

                    val secret = normalizeAndValidateSecret(optNonNullString(info, "secret")) ?: continue
                    val issuer = optNonNullString(entry, "issuer", "").trim()
                    val name = optNonNullString(entry, "name", "").trim()
                    val service = issuer.ifEmpty { name.ifEmpty { "Imported 2FA" } }
                    val username = name.ifEmpty { service }
                    accounts.add(
                        MigrationAccount(
                            secret = secret,
                            service = service,
                            username = username,
                            algorithm = normalizeAlgorithm(rawAlgo),
                            digits = normalizeDigits(rawDigits),
                            period = normalizePeriod(rawPeriod)
                        )
                    )
                }
                if (accounts.isEmpty()) {
                    return AuthenticatorFileParseResult.Error(
                        when {
                            skippedHotp > 0 && skippedUnsupported == 0 ->
                                "Only counter-based (HOTP) entries were found. VaultX supports TOTP accounts."
                            skippedUnsupported > 0 ->
                                "No supported 6-digit 30s SHA1 TOTP accounts were found ($skippedUnsupported unsupported skipped)."
                            else ->
                                "No valid TOTP accounts were found in this Aegis export."
                        }
                    )
                }
                return AuthenticatorFileParseResult.Ok(
                    format = AuthenticatorFileFormat.AEGIS,
                    accounts = accounts,
                    skippedHotp = skippedHotp,
                    skippedUnsupported = skippedUnsupported
                )
            }

            // 2. 2FAS export
            val services = parsed.optJSONArray("services")
            if (services != null) {
                for (i in 0 until services.length()) {
                    val svc = services.optJSONObject(i) ?: continue
                    val otp = svc.optJSONObject("otp")
                    val tokenType = optNonNullString(otp, "tokenType", "TOTP").uppercase()
                    if (tokenType == "HOTP") {
                        skippedHotp++
                        continue
                    }
                    if (tokenType.isNotEmpty() && tokenType != "TOTP") continue

                    val rawAlgo = optNonNullString(otp, "algorithm", "SHA1").trim()
                    val rawDigits = if (otp != null && otp.has("digits") && !otp.isNull("digits")) otp.optInt("digits", 6) else 6
                    val rawPeriod = if (otp != null && otp.has("period") && !otp.isNull("period")) otp.optInt("period", 30) else 30
                    if (!isSupportedAlgorithm(rawAlgo) || !isSupportedDigits(rawDigits) || !isSupportedPeriod(rawPeriod)) {
                        skippedUnsupported++
                        continue
                    }

                    val secret = normalizeAndValidateSecret(optNonNullString(svc, "secret")) ?: continue
                    val issuer = optNonNullString(otp, "issuer", "").trim()
                    val name = optNonNullString(svc, "name", "").trim()
                    val account = (optNonNullString(otp, "account", "").takeIf { it.isNotEmpty() }
                        ?: optNonNullString(otp, "label", "")).trim()
                    val service = issuer.ifEmpty { name.ifEmpty { account.ifEmpty { "Imported 2FA" } } }
                    val username = account.ifEmpty { name.ifEmpty { service } }
                    accounts.add(
                        MigrationAccount(
                            secret = secret,
                            service = service,
                            username = username,
                            algorithm = normalizeAlgorithm(rawAlgo),
                            digits = normalizeDigits(rawDigits),
                            period = normalizePeriod(rawPeriod)
                        )
                    )
                }
                if (accounts.isEmpty()) {
                    return AuthenticatorFileParseResult.Error(
                        when {
                            skippedHotp > 0 && skippedUnsupported == 0 ->
                                "Only counter-based (HOTP) entries were found. VaultX supports TOTP accounts."
                            skippedUnsupported > 0 ->
                                "No supported 6-digit 30s SHA1 TOTP accounts were found ($skippedUnsupported unsupported skipped)."
                            else ->
                                "No valid TOTP accounts were found in this 2FAS export."
                        }
                    )
                }
                return AuthenticatorFileParseResult.Ok(
                    format = AuthenticatorFileFormat.TWO_FAS,
                    accounts = accounts,
                    skippedHotp = skippedHotp,
                    skippedUnsupported = skippedUnsupported
                )
            }

            return AuthenticatorFileParseResult.Error(
                "Unsupported JSON format. Expected an unencrypted Aegis or 2FAS export file."
            )
        }

        // 3. Ente Auth / plain-text list of otpauth://totp/ URIs
        for (rawLine in content.split(Regex("\\r?\\n"))) {
            val line = rawLine.trim().trimStart('\uFEFF').trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val lower = line.lowercase()
            if (lower.startsWith("otpauth://hotp/")) {
                skippedHotp++
                continue
            }
            if (!lower.startsWith("otpauth://totp/")) continue
            when (val res = parseOtpAuthUri(line)) {
                is OtpAuthParseResult.Ok -> {
                    val service = res.issuer?.takeIf { it.isNotBlank() } ?: res.account?.takeIf { it.isNotBlank() } ?: "Imported 2FA"
                    val username = res.account?.takeIf { it.isNotBlank() } ?: service
                    accounts.add(
                        MigrationAccount(
                            secret = res.secret,
                            service = service,
                            username = username,
                            algorithm = res.algorithm,
                            digits = res.digits,
                            period = res.period
                        )
                    )
                }
                is OtpAuthParseResult.Error -> {
                    if (res.error.contains("Unsupported", ignoreCase = true)) {
                        skippedUnsupported++
                    }
                }
            }
        }

        if (accounts.isEmpty()) {
            return AuthenticatorFileParseResult.Error(
                when {
                    skippedHotp > 0 && skippedUnsupported == 0 ->
                        "Only counter-based (HOTP) entries were found. VaultX supports TOTP accounts."
                    skippedUnsupported > 0 ->
                        "No supported TOTP accounts were found ($skippedUnsupported unsupported skipped)."
                    else ->
                        "No valid 2FA accounts found. Select an Aegis (.json), 2FAS (.2fas), or Ente Auth (.txt) export."
                }
            )
        }
        return AuthenticatorFileParseResult.Ok(
            format = AuthenticatorFileFormat.OTPAUTH_LIST,
            accounts = accounts,
            skippedHotp = skippedHotp,
            skippedUnsupported = skippedUnsupported
        )
    }
}
