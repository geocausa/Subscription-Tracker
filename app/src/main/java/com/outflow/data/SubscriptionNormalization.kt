package com.outflow.data

data class PresetDefinition(
    val id: String,
    val canonicalName: String,
    val defaultCategory: Category,
    val icon: String,
    val colorHex: String,
    val defaultPrice: Double,
    val defaultPeriod: BillingPeriod,
    val aliases: Set<String>
)

object SubscriptionNormalization {
    val categoryAliases: Map<Category, Set<String>> = linkedMapOf(
        Category.ENTERTAINMENT to setOf(
            Category.ENTERTAINMENT.storageValue,
            "Entertainment",
            "Entretenimiento",
            "Divertissement",
            "Unterhaltung",
            "Intrattenimento",
            "Divertisment"
        ),
        Category.SOFTWARE to setOf(
            Category.SOFTWARE.storageValue,
            "Software",
            "Logiciels"
        ),
        Category.HEALTH to setOf(
            Category.HEALTH.storageValue,
            "Health",
            "Salud",
            "Sante",
            "Gesundheit",
            "Salute",
            "Sanatate"
        ),
        Category.BILLS to setOf(
            Category.BILLS.storageValue,
            "Bills",
            "Facturas",
            "Factures",
            "Rechnungen",
            "Bollette",
            "Facturi"
        ),
        Category.GAMING to setOf(
            Category.GAMING.storageValue,
            "Gaming",
            "Juegos",
            "Jeux"
        ),
        Category.CLOUD to setOf(
            Category.CLOUD.storageValue,
            "Cloud",
            "Nube"
        ),
        Category.FITNESS to setOf(
            Category.FITNESS.storageValue,
            "Fitness"
        ),
        Category.EDUCATION to setOf(
            Category.EDUCATION.storageValue,
            "Education",
            "Educacion",
            "Bildung",
            "Istruzione",
            "Educatie"
        ),
        Category.OTHER to setOf(
            Category.OTHER.storageValue,
            "Other",
            "Otro",
            "Autre",
            "Andere",
            "Altro",
            "Altele"
        )
    )

    val presets: List<PresetDefinition> = listOf(
        PresetDefinition(
            id = "netflix",
            canonicalName = "Netflix",
            defaultCategory = Category.ENTERTAINMENT,
            icon = "🎬",
            colorHex = "#E50914",
            defaultPrice = 10.99,
            defaultPeriod = BillingPeriod.MONTHLY,
            aliases = setOf("Netflix")
        ),
        PresetDefinition(
            id = "spotify",
            canonicalName = "Spotify",
            defaultCategory = Category.ENTERTAINMENT,
            icon = "🎵",
            colorHex = "#1DB954",
            defaultPrice = 10.99,
            defaultPeriod = BillingPeriod.MONTHLY,
            aliases = setOf("Spotify")
        ),
        PresetDefinition(
            id = "amazon_prime",
            canonicalName = "Amazon Prime",
            defaultCategory = Category.BILLS,
            icon = "📦",
            colorHex = "#FF9900",
            defaultPrice = 8.99,
            defaultPeriod = BillingPeriod.MONTHLY,
            aliases = setOf("Amazon Prime")
        ),
        PresetDefinition(
            id = "disney_plus",
            canonicalName = "Disney+",
            defaultCategory = Category.ENTERTAINMENT,
            icon = "✨",
            colorHex = "#006E99",
            defaultPrice = 7.99,
            defaultPeriod = BillingPeriod.MONTHLY,
            aliases = setOf("Disney+")
        ),
        PresetDefinition(
            id = "youtube_premium",
            canonicalName = "YouTube Premium",
            defaultCategory = Category.ENTERTAINMENT,
            icon = "▶",
            colorHex = "#FF0000",
            defaultPrice = 12.99,
            defaultPeriod = BillingPeriod.MONTHLY,
            aliases = setOf("YouTube Premium")
        ),
        PresetDefinition(
            id = "apple_tv",
            canonicalName = "Apple TV+",
            defaultCategory = Category.ENTERTAINMENT,
            icon = "🍎",
            colorHex = "#3A3A3C",
            defaultPrice = 8.99,
            defaultPeriod = BillingPeriod.MONTHLY,
            aliases = setOf("Apple TV+")
        ),
        PresetDefinition(
            id = "icloud",
            canonicalName = "iCloud+",
            defaultCategory = Category.CLOUD,
            icon = "☁",
            colorHex = "#007AFF",
            defaultPrice = 0.99,
            defaultPeriod = BillingPeriod.MONTHLY,
            aliases = setOf("iCloud+")
        ),
        PresetDefinition(
            id = "gym",
            canonicalName = "Gym",
            defaultCategory = Category.FITNESS,
            icon = "💪",
            colorHex = "#4CAF50",
            defaultPrice = 25.0,
            defaultPeriod = BillingPeriod.MONTHLY,
            aliases = setOf("Gym", "Salle de sport", "Fitnessstudio", "Palestra", "Sala")
        ),
        PresetDefinition(
            id = "microsoft_365",
            canonicalName = "Microsoft 365",
            defaultCategory = Category.SOFTWARE,
            icon = "📊",
            colorHex = "#D83B01",
            defaultPrice = 59.99,
            defaultPeriod = BillingPeriod.YEARLY,
            aliases = setOf("Microsoft 365")
        ),
        PresetDefinition(
            id = "playstation_plus",
            canonicalName = "PlayStation Plus",
            defaultCategory = Category.GAMING,
            icon = "🎮",
            colorHex = "#003087",
            defaultPrice = 6.99,
            defaultPeriod = BillingPeriod.MONTHLY,
            aliases = setOf("PlayStation Plus")
        ),
        PresetDefinition(
            id = "xbox_game_pass",
            canonicalName = "Xbox Game Pass",
            defaultCategory = Category.GAMING,
            icon = "💚",
            colorHex = "#107C10",
            defaultPrice = 10.99,
            defaultPeriod = BillingPeriod.MONTHLY,
            aliases = setOf("Xbox Game Pass")
        ),
        PresetDefinition(
            id = "chatgpt_plus",
            canonicalName = "ChatGPT Plus",
            defaultCategory = Category.SOFTWARE,
            icon = "🤖",
            colorHex = "#10A37F",
            defaultPrice = 20.0,
            defaultPeriod = BillingPeriod.MONTHLY,
            aliases = setOf("ChatGPT Plus")
        )
    )

    private val normalizedCategoryLookup: Map<String, Category> = buildMap {
        categoryAliases.forEach { (category, aliases) ->
            aliases.forEach { put(it.lowercase(), category) }
        }
    }

    private val presetById: Map<String, PresetDefinition> = presets.associateBy { it.id }
    private val presetByAlias: Map<String, PresetDefinition> = buildMap {
        presets.forEach { preset ->
            preset.aliases.forEach { alias -> put(alias.lowercase(), preset) }
        }
    }

    fun normalizeCategory(value: String?): String {
        val normalized = value?.trim().orEmpty()
        if (normalized.isBlank()) return Category.OTHER.storageValue
        return normalizedCategoryLookup[normalized.lowercase()]?.storageValue ?: normalized
    }

    fun presetById(id: String?): PresetDefinition? =
        id?.let { presetById[it] }

    fun presetFromName(name: String?): PresetDefinition? =
        name?.trim()?.takeIf { it.isNotBlank() }?.lowercase()?.let { presetByAlias[it] }

    fun normalizePreset(name: String, presetId: String?): Pair<String?, String> {
        val byId = presetById(presetId)
        if (byId != null) return byId.id to byId.canonicalName

        val byName = presetFromName(name)
        if (byName != null) return byName.id to byName.canonicalName

        return null to name
    }

    fun normalizeImportedSubscription(subscription: Subscription): Subscription {
        val categoryKey = normalizeCategory(subscription.category)
        val (normalizedPresetId, normalizedName) = normalizePreset(subscription.name, subscription.presetId)
        return subscription.copy(
            name = normalizedName,
            category = categoryKey,
            presetId = normalizedPresetId
        )
    }
}
