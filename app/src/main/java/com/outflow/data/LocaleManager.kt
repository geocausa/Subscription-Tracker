package com.outflow.data

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

object LocaleManager {
    fun wrap(context: Context, language: AppLanguage): Context {
        val locale = Locale.forLanguageTag(language.storageValue)
        Locale.setDefault(locale)
        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        return context.createConfigurationContext(configuration)
    }

    fun currentLanguageTag(context: Context): String {
        val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
        return locale.language
    }
}
