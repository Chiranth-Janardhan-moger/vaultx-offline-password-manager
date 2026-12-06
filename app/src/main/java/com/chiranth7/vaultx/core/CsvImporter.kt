package com.chiranth7.vaultx.core

enum class CsvImportFormat {
    CHROME, BITWARDEN, GENERIC
}

sealed interface CsvPasswordImportResult {
    data class Ok(
        val format: CsvImportFormat,
        val items: List<PasswordItem>,
        val skippedEmpty: Int,
        val skippedTotp: Int
    ) : CsvPasswordImportResult

    data class Error(val error: String) : CsvPasswordImportResult
}

object CsvImporter {
    fun parseCsvRows(raw: String?): List<List<String>> {
        val input = (raw ?: "").removePrefix("\uFEFF")
        if (input.trim().isEmpty()) return emptyList()

        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var closedQuote = false
        var line = 1
        var quoteLine = 1
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (inQuotes) {
                when {
                    ch == '"' && input.getOrNull(i + 1) == '"' -> {
                        field.append('"')
                        i++
                    }
                    ch == '"' -> {
                        inQuotes = false
                        closedQuote = true
                    }
                    else -> {
                        field.append(ch)
                        if (ch == '\n' || (ch == '\r' && input.getOrNull(i + 1) != '\n')) line++
                    }
                }
            } else {
                when (ch) {
                    ',', '\r', '\n' -> {
                        row.add(field.toString())
                        field.setLength(0)
                        closedQuote = false
                        if (ch != ',') {
                            if (ch == '\r' && input.getOrNull(i + 1) == '\n') i++
                            rows.add(row)
                            row = mutableListOf()
                            line++
                        }
                    }
                    '"' -> {
                        require(field.isEmpty() && !closedQuote) { "Unexpected quote on CSV line $line." }
                        inQuotes = true
                        quoteLine = line
                    }
                    else -> {
                        require(!closedQuote) { "Unexpected text after a quoted field on CSV line $line." }
                        field.append(ch)
                    }
                }
            }
            i++
        }
        require(!inQuotes) { "Unclosed quoted field beginning on CSV line $quoteLine." }
        if (field.isNotEmpty() || row.isNotEmpty() || closedQuote) {
            row.add(field.toString())
            rows.add(row)
        }
        return rows.filter { r -> r.any { it.trim().isNotEmpty() } }
    }

    internal data class DuplicateKey(
        val isNote: Boolean,
        val workspace: String,
        val serviceLower: String,
        val usernameLower: String,
        val password: String,
        val websiteTrimmed: String,
        val notes: String,
        val normalizedTotp: String,
        val totpAlgorithm: String,
        val totpDigits: Int,
        val totpPeriod: Int
    )

    internal fun duplicateKey(item: PasswordItem): DuplicateKey {
        val normTotp = TotpEngine.normalizeAndValidateSecret(item.totpSecret)
            ?: item.totpSecret.orEmpty().trim().uppercase()
        return DuplicateKey(
            isNote = item.isNote,
            workspace = item.effectiveWorkspace,
            serviceLower = item.service.trim().lowercase(),
            usernameLower = item.username.trim().lowercase(),
            password = item.password,
            websiteTrimmed = item.website.orEmpty().trim(),
            notes = item.notes.orEmpty(),
            normalizedTotp = normTotp,
            totpAlgorithm = item.effectiveTotpAlgorithm,
            totpDigits = item.effectiveTotpDigits,
            totpPeriod = item.effectiveTotpPeriod
        )
    }

    internal fun isDuplicate(existing: PasswordItem, imported: PasswordItem): Boolean =
        duplicateKey(existing) == duplicateKey(imported)

    private fun normalizeHeader(h: String): String =
        h.trim().lowercase().replace(Regex("[\\s_-]+"), "_")

    private fun extractHostLabel(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val withoutScheme = trimmed.replace(Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://"), "")
        val authority = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val hostPart = authority.substringAfterLast('@')
        val hostOnly = if (hostPart.startsWith("[")) {
            hostPart.substringAfter('[').substringBefore(']')
        } else {
            hostPart.substringBefore(':')
        }
        return hostOnly.replace(Regex("^www\\.", RegexOption.IGNORE_CASE), "")
    }

    fun parsePasswordCsv(
        rawCsv: String?,
        workspace: String = "Personal",
        now: Long = System.currentTimeMillis()
    ): CsvPasswordImportResult {
        val rows = try {
            parseCsvRows(rawCsv)
        } catch (e: IllegalArgumentException) {
            return CsvPasswordImportResult.Error(e.message ?: "Malformed CSV.")
        }
        if (rows.size < 2) {
            return CsvPasswordImportResult.Error("CSV file is empty or missing data rows.")
        }

        val headers = rows[0].map { normalizeHeader(it) }
        fun findCol(vararg candidates: String): Int {
            for (c in candidates) {
                val idx = headers.indexOf(c)
                if (idx != -1) return idx
            }
            return -1
        }

        val typeIdx = findCol("type")
        val nameIdx = findCol("name", "service", "title", "account")
        val urlIdx = findCol("url", "login_uri", "website", "uri", "origin")
        val userIdx = findCol("username", "login_username", "email", "login", "user")
        val passIdx = findCol("password", "login_password", "pass")
        val notesIdx = findCol("note", "notes", "extra", "comment")
        val totpIdx = findCol("login_totp", "totp", "totp_secret", "2fa")

        if (passIdx == -1 && userIdx == -1) {
            return CsvPasswordImportResult.Error(
                "Unrecognized CSV headers. Expected Chrome, Edge, or Bitwarden password export columns."
            )
        }

        val format = when {
            "login_username" in headers || "login_password" in headers -> CsvImportFormat.BITWARDEN
            "name" in headers && "url" in headers && "username" in headers -> CsvImportFormat.CHROME
            else -> CsvImportFormat.GENERIC
        }

        val targetWs = VaultData.normalizeWorkspaceName(workspace)
        val items = mutableListOf<PasswordItem>()
        var skippedEmpty = 0
        var skippedTotp = 0

        for (i in 1 until rows.size) {
            val r = rows[i]
            fun cell(idx: Int): String = if (idx in r.indices) r[idx].trim() else ""

            val rowType = cell(typeIdx).lowercase()
            val rawName = cell(nameIdx)
            val website = cell(urlIdx)
            val username = cell(userIdx)
            val password = if (passIdx in r.indices) r[passIdx] else ""
            val notes = cell(notesIdx)
            val rawTotp = cell(totpIdx)

            if (rowType == "note") {
                if (rawName.isEmpty() && notes.isEmpty()) {
                    skippedEmpty++
                    continue
                }
                val noteTitle = rawName.ifEmpty { "Imported Note" }
                items.add(
                    PasswordItem(
                        service = noteTitle,
                        username = "",
                        password = "",
                        notes = notes.takeIf { it.isNotEmpty() },
                        category = Categories.categorizeService(noteTitle),
                        itemType = "note",
                        workspace = targetWs,
                        createdAt = now,
                        modifiedAt = now
                    )
                )
                continue
            }
            if (rowType.isNotEmpty() && rowType != "login" && rowType != "password") {
                skippedEmpty++
                continue
            }

            if (rawName.isEmpty() && website.isEmpty() && username.isEmpty() && password.isEmpty()) {
                skippedEmpty++
                continue
            }

            val service = rawName.ifEmpty { extractHostLabel(website).ifEmpty { username.ifEmpty { "Imported Account" } } }
            var totpSecret: String? = null
            var totpAlgo: String? = null
            var totpDigits: Int? = null
            var totpPeriod: Int? = null
            if (rawTotp.isNotEmpty()) {
                val res = TotpEngine.parseOtpAuthUri(rawTotp)
                if (res is OtpAuthParseResult.Ok) {
                    totpSecret = res.secret
                    totpAlgo = res.algorithm.takeIf { it != "SHA1" }
                    totpDigits = res.digits.takeIf { it != 6 }
                    totpPeriod = res.period.takeIf { it != 30 }
                } else {
                    skippedTotp++
                }
            }

            items.add(
                PasswordItem(
                    service = service,
                    username = username,
                    password = password,
                    website = website.takeIf { it.isNotEmpty() },
                    notes = notes.takeIf { it.isNotEmpty() },
                    totpSecret = totpSecret,
                    totpAlgorithm = totpAlgo,
                    totpDigits = totpDigits,
                    totpPeriod = totpPeriod,
                    category = Categories.categorizeService(service),
                    workspace = targetWs,
                    createdAt = now,
                    modifiedAt = now
                )
            )
        }

        if (items.isEmpty()) {
            return CsvPasswordImportResult.Error("No valid password rows found in the selected CSV file.")
        }
        return CsvPasswordImportResult.Ok(format = format, items = items, skippedEmpty = skippedEmpty, skippedTotp = skippedTotp)
    }
}
