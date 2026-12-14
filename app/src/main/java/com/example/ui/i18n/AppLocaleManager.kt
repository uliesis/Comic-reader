package com.example.ui.i18n

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.compose.runtime.compositionLocalOf
import com.example.model.AppLanguage

val LocalAppLanguage = compositionLocalOf { AppLanguage.ENGLISH }

/**
 * ContextWrapper that overrides [getResources] with a configuration locked to the user's chosen
 * [AppLanguage] while delegating Activity/Service/ContentResolver lookups to [base].
 */
class LocalizedContextWrapper(
    base: Context,
    private val localizedResources: Resources
) : ContextWrapper(base) {

    override fun getResources(): Resources = localizedResources

    override fun getAssets(): AssetManager = localizedResources.assets
}

object AppLocaleManager {

    @Volatile
    private var activeLanguage: AppLanguage = AppLanguage.ENGLISH

    val currentLanguage: AppLanguage
        get() = activeLanguage

    fun setLanguage(language: AppLanguage) {
        activeLanguage = language
    }

    fun buildLocalizedConfiguration(
        baseConfig: Configuration,
        language: AppLanguage
    ): Configuration {
        val locale = language.locale
        val config = Configuration(baseConfig)
        config.setLocale(locale)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            // Explicitly replace the entire LocaleList so a Spanish system locale cannot leak
            // into resource resolution when English is selected.
            config.setLocales(LocaleList(locale))
        }
        config.setLayoutDirection(locale)
        return config
    }

    fun getLocalizedResources(
        context: Context,
        language: AppLanguage = activeLanguage
    ): Resources {
        val config = buildLocalizedConfiguration(context.resources.configuration, language)
        return context.createConfigurationContext(config).resources
    }

    fun wrapContext(
        base: Context,
        language: AppLanguage = activeLanguage
    ): Context {
        val localizedResources = getLocalizedResources(base, language)
        return LocalizedContextWrapper(base, localizedResources)
    }

    fun getString(
        context: Context,
        @StringRes resId: Int,
        vararg formatArgs: Any,
        language: AppLanguage = activeLanguage
    ): String {
        val resources = getLocalizedResources(context, language)
        return if (formatArgs.isEmpty()) {
            resources.getString(resId)
        } else {
            resources.getString(resId, *formatArgs)
        }
    }
}
