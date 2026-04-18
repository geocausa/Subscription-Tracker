package com.outflow.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.outflow.R
import com.outflow.data.Category

@StringRes
fun categoryLabelRes(category: Category): Int = when (category) {
    Category.ENTERTAINMENT -> R.string.category_entertainment
    Category.SOFTWARE -> R.string.category_software
    Category.HEALTH -> R.string.category_health
    Category.BILLS -> R.string.category_bills
    Category.GAMING -> R.string.category_gaming
    Category.CLOUD -> R.string.category_cloud
    Category.FITNESS -> R.string.category_fitness
    Category.EDUCATION -> R.string.category_education
    Category.OTHER -> R.string.category_other
}

/**
 * Looks up the stable storage key against the known Category enum. Returns null
 * when the value doesn't match any known category — callers treat that as a
 * signal to show the raw value rather than silently mapping it to OTHER, so an
 * unexpected value is visible instead of hidden.
 */
private fun knownCategoryOrNull(storageValue: String): Category? =
    Category.entries.firstOrNull { it.storageValue == storageValue }

@Composable
fun localizedCategory(storageValue: String): String {
    val known = knownCategoryOrNull(storageValue) ?: return storageValue
    return stringResource(categoryLabelRes(known))
}

fun localizedCategory(context: Context, storageValue: String): String {
    val known = knownCategoryOrNull(storageValue) ?: return storageValue
    return context.getString(categoryLabelRes(known))
}
