package com.chiranth7.vaultx.core

data class CategoryInfo(
    val id: String,
    val name: String,
    val icon: String? = null,
    val gradient: Pair<String, String>,
    val description: String
)

sealed interface WorkspaceTagEntry {
    val token: String
    val name: String

    data class BuiltIn(val category: CategoryInfo) : WorkspaceTagEntry {
        override val token: String get() = "cat:${category.id}"
        override val name: String get() = category.name
    }

    data class Custom(override val name: String) : WorkspaceTagEntry {
        override val token: String get() = "folder:${name.lowercase()}"
    }
}

fun WorkspaceTagEntry.displayLabel(allTags: List<WorkspaceTagEntry>): String {
    if (this !is WorkspaceTagEntry.Custom) return name
    val collidesWithBuiltIn = allTags.any {
        it is WorkspaceTagEntry.BuiltIn && it.name.equals(name, ignoreCase = true)
    }
    return if (collidesWithBuiltIn) "$name (Custom)" else name
}

object Categories {
    const val DEFAULT_DELETE_CATEGORY_KEY = "default_delete_category"

    val list: List<CategoryInfo> = listOf(
        CategoryInfo(
            id = "google",
            name = "Google",
            icon = "logo-google",
            gradient = "#4285F4" to "#DB4437",
            description = "Gmail, Drive, YouTube, Photos"
        ),
        CategoryInfo(
            id = "general",
            name = "General",
            gradient = "#64748b" to "#475569",
            description = "Everyday passwords and notes"
        ),
        CategoryInfo(
            id = "banking",
            name = "Banking",
            icon = "card",
            gradient = "#10b981" to "#059669",
            description = "Banks, Credit Cards, Payments"
        ),
        CategoryInfo(
            id = "social",
            name = "Social Media",
            icon = "people",
            gradient = "#ec4899" to "#8b5cf6",
            description = "Instagram, Twitter, Facebook, LinkedIn"
        ),
        CategoryInfo(
            id = "work",
            name = "Work",
            icon = "briefcase",
            gradient = "#f59e0b" to "#d97706",
            description = "Slack, GitHub, Jira, Email"
        ),
        CategoryInfo(
            id = "entertainment",
            name = "Entertainment",
            icon = "play-circle",
            gradient = "#ef4444" to "#dc2626",
            description = "Netflix, Spotify, Gaming"
        ),
        CategoryInfo(
            id = "shopping",
            name = "Shopping",
            icon = "cart",
            gradient = "#06b6d4" to "#0891b2",
            description = "Amazon, Flipkart, eBay"
        ),
        CategoryInfo(
            id = "other",
            name = "Other",
            icon = "apps",
            gradient = "#6366f1" to "#4f46e5",
            description = "Everything else"
        )
    )

    private val byId = list.associateBy { it.id }

    fun getCategoryInfo(categoryId: String?): CategoryInfo =
        byId[categoryId ?: "other"] ?: list.last()

    fun getEffectiveCategories(
        deletedCategories: List<String> = emptyList(),
        categoryOverrides: Map<String, String> = emptyMap()
    ): List<CategoryInfo> = list
        .filter { cat -> cat.id !in deletedCategories }
        .map { cat ->
            val overrideName = categoryOverrides[cat.id]
            if (!overrideName.isNullOrBlank()) cat.copy(name = overrideName) else cat
        }

    fun resolveDeletionTarget(
        preferredCategoryId: String?,
        effectiveCats: List<CategoryInfo>
    ): CategoryInfo {
        val preferred = preferredCategoryId?.takeIf { it.isNotBlank() } ?: "google"
        return effectiveCats.find { it.id == preferred }
            ?: effectiveCats.firstOrNull()
            ?: getCategoryInfo(preferred)
    }

    fun canDeleteCategory(
        categoryId: String,
        activeTargetId: String,
        effectiveCats: List<CategoryInfo>
    ): Boolean = effectiveCats.size > 1 && categoryId != activeTargetId

    fun orderWorkspaceTags(
        effectiveCats: List<CategoryInfo>,
        customTags: List<String>,
        savedOrder: List<String> = emptyList()
    ): List<WorkspaceTagEntry> {
        val defaultEntries = effectiveCats.map { WorkspaceTagEntry.BuiltIn(it) } +
            customTags.map { WorkspaceTagEntry.Custom(it) }
        if (savedOrder.isEmpty()) return defaultEntries
        val remaining = LinkedHashMap<String, WorkspaceTagEntry>(defaultEntries.size)
        defaultEntries.forEach { remaining[it.token.lowercase()] = it }
        return buildList(defaultEntries.size) {
            savedOrder.forEach { rawToken ->
                val matched = remaining.remove(rawToken.trim().lowercase())
                if (matched != null) add(matched)
            }
            addAll(remaining.values)
        }
    }

    fun categorizeService(serviceName: String): String {
        val lower = serviceName.lowercase()
        if (listOf("google", "gmail", "youtube", "drive", "photos", "android", "chrome").any { it in lower }) {
            return "google"
        }
        if (listOf("bank", "chase", "wells", "citi", "hdfc", "icici", "sbi", "axis", "paypal", "paytm", "phonepe", "gpay", "stripe", "venmo", "card").any { it in lower }) {
            return "banking"
        }
        if (listOf("instagram", "facebook", "twitter", "x.com", "linkedin", "snapchat", "tiktok", "reddit", "discord", "whatsapp", "telegram").any { it in lower }) {
            return "social"
        }
        if (listOf("slack", "github", "gitlab", "jira", "notion", "figma", "zoom", "teams", "office", "microsoft", "aws", "azure", "work").any { it in lower }) {
            return "work"
        }
        if (listOf("netflix", "spotify", "prime", "disney", "hotstar", "hulu", "twitch", "steam", "playstation", "xbox", "gaming").any { it in lower }) {
            return "entertainment"
        }
        if (listOf("amazon", "flipkart", "ebay", "walmart", "target", "myntra", "ajio", "nykaa", "swiggy", "zomato").any { it in lower }) {
            return "shopping"
        }
        return "other"
    }
}

data class ServiceIconConfig(
    val keywords: List<String>,
    val icon: String,
    val colorLight: String,
    val colorDark: String,
    val displayName: String
)

object ServiceIcons {
    private val PALETTE = listOf(
        "#0066CC" to "#38BDF8",
        "#047857" to "#34D399",
        "#6D28D9" to "#A78BFA",
        "#B45309" to "#FBBF24",
        "#0F766E" to "#2DD4BF",
        "#BE123C" to "#FB7185",
        "#4338CA" to "#818CF8",
        "#C2410C" to "#FB923C"
    )

    val COMMON_SERVICES: List<ServiceIconConfig> = listOf(
        ServiceIconConfig(listOf("drive", "google drive"), "cloud", "#1FA463", "#34D399", "Google Drive"),
        ServiceIconConfig(listOf("google", "gmail", "google mail", "gamil"), "logo-google", "#4285F4", "#60A5FA", "Google"),
        ServiceIconConfig(listOf("youtube", "yt"), "logo-youtube", "#FF0000", "#EF4444", "YouTube"),
        ServiceIconConfig(listOf("instagram", "insta", "ig"), "logo-instagram", "#E1306C", "#F43F5E", "Instagram"),
        ServiceIconConfig(listOf("facebook", "fb", "meta"), "logo-facebook", "#1877F2", "#3B82F6", "Facebook"),
        ServiceIconConfig(listOf("twitter", "x.com"), "logo-twitter", "#1DA1F2", "#38BDF8", "Twitter"),
        ServiceIconConfig(listOf("linkedin", "in"), "logo-linkedin", "#0A66C2", "#3B82F6", "LinkedIn"),
        ServiceIconConfig(listOf("discord", "dc"), "logo-discord", "#5865F2", "#818CF8", "Discord"),
        ServiceIconConfig(listOf("whatsapp", "wa"), "logo-whatsapp", "#25D366", "#34D399", "WhatsApp"),
        ServiceIconConfig(listOf("snapchat", "snap"), "logo-snapchat", "#EAB308", "#FACC15", "Snapchat"),
        ServiceIconConfig(listOf("reddit"), "logo-reddit", "#FF4500", "#FB923C", "Reddit"),
        ServiceIconConfig(listOf("tiktok"), "logo-tiktok", "#0F172A", "#E2E8F0", "TikTok"),
        ServiceIconConfig(listOf("github", "git"), "logo-github", "#181717", "#E2E8F0", "GitHub"),
        ServiceIconConfig(listOf("gitlab"), "logo-gitlab", "#FC6D26", "#FB923C", "GitLab"),
        ServiceIconConfig(listOf("amazon", "amzn", "aws"), "logo-amazon", "#FF9900", "#FBBF24", "Amazon"),
        ServiceIconConfig(listOf("apple", "icloud"), "logo-apple", "#0F172A", "#E2E8F0", "Apple"),
        ServiceIconConfig(listOf("microsoft", "outlook", "office", "azure"), "logo-microsoft", "#00A4EF", "#38BDF8", "Microsoft"),
        ServiceIconConfig(listOf("slack"), "logo-slack", "#4A154B", "#C084FC", "Slack"),
        ServiceIconConfig(listOf("paypal"), "logo-paypal", "#003087", "#3B82F6", "PayPal"),
        ServiceIconConfig(listOf("steam"), "logo-steam", "#171A21", "#94A3B8", "Steam"),
        ServiceIconConfig(listOf("playstation", "psn"), "logo-playstation", "#003791", "#3B82F6", "PlayStation"),
        ServiceIconConfig(listOf("xbox"), "logo-xbox", "#107C10", "#4ADE80", "Xbox"),
        ServiceIconConfig(listOf("twitch"), "logo-twitch", "#9146FF", "#A78BFA", "Twitch"),
        ServiceIconConfig(listOf("netflix"), "play-circle", "#E50914", "#EF4444", "Netflix"),
        ServiceIconConfig(listOf("spotify"), "musical-notes", "#1DB954", "#34D399", "Spotify"),
        ServiceIconConfig(listOf("figma"), "logo-figma", "#F24E1E", "#FB7185", "Figma"),
        ServiceIconConfig(listOf("vercel"), "logo-vercel", "#0F172A", "#E2E8F0", "Vercel"),
        ServiceIconConfig(listOf("bank", "hdfc", "sbi", "icici", "axis", "chase", "citi", "paytm", "phonepe", "gpay"), "card", "#059669", "#34D399", "Banking"),
        ServiceIconConfig(listOf("wifi", "router"), "wifi", "#0284C7", "#38BDF8", "Wi-Fi")
    )

    private fun isKeywordMatch(lower: String, kw: String): Boolean {
        if (kw.length <= 2) {
            return Regex("(^|\\s)${Regex.escape(kw)}(\\s|\$)").containsMatchIn(lower)
        }
        return kw in lower
    }

    fun normalizeServiceName(serviceName: String?): String {
        val raw = serviceName?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        val lower = raw.lowercase()

        for (svc in COMMON_SERVICES) {
            for (kw in svc.keywords) {
                if (isKeywordMatch(lower, kw)) {
                    if (svc.displayName == "Banking") {
                        return if ("bank" in lower && !lower.startsWith("bank")) {
                            raw.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ") { w ->
                                if (w == w.uppercase()) w else w.replaceFirstChar { it.uppercase() }
                            }
                        } else {
                            svc.displayName
                        }
                    }
                    return svc.displayName
                }
            }
        }

        return raw.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ") { word ->
            if (word == word.uppercase() && word.length > 1) word else word.lowercase().replaceFirstChar { it.uppercase() }
        }
    }

    fun getServiceIcon(serviceName: String?): String {
        if (serviceName.isNullOrBlank()) return "globe-outline"
        val lower = serviceName.lowercase()
        for (svc in COMMON_SERVICES) {
            if (svc.keywords.any { isKeywordMatch(lower, it) }) {
                return svc.icon
            }
        }
        return "globe-outline"
    }

    fun getServiceColor(serviceName: String?, isDark: Boolean): String {
        if (serviceName.isNullOrBlank()) return if (isDark) "#60A5FA" else "#2563EB"
        val lower = serviceName.lowercase()
        for (svc in COMMON_SERVICES) {
            if (svc.keywords.any { isKeywordMatch(lower, it) }) {
                return if (isDark) svc.colorDark else svc.colorLight
            }
        }
        var hash = 0
        for (ch in serviceName) {
            hash = ch.code + ((hash shl 5) - hash)
        }
        val pair = PALETTE[kotlin.math.abs(hash) % PALETTE.size]
        return if (isDark) pair.second else pair.first
    }
}
