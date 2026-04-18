package com.outflow.data

/**
 * Stable, language-independent category identifiers.
 *
 * The `storageValue` is what we persist to the database and CSV exports. UI layers
 * translate these keys to localized labels at display time (see CategoryLabel.kt).
 *
 * Declaration order intentionally matches the order shown in the add/edit dropdown,
 * with OTHER last so it acts as a catch-all at the bottom of the list.
 */
enum class Category(val storageValue: String) {
    ENTERTAINMENT("entertainment"),
    SOFTWARE("software"),
    HEALTH("health"),
    BILLS("bills"),
    GAMING("gaming"),
    CLOUD("cloud"),
    FITNESS("fitness"),
    EDUCATION("education"),
    OTHER("other");

    companion object {
        fun fromStorage(value: String?): Category =
            entries.firstOrNull { it.storageValue == value } ?: OTHER
    }
}
