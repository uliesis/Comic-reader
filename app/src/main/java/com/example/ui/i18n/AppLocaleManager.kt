package com.example.ui.i18n

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogProperties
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

    private const val PREFS_NAME = "panelflow_locale_prefs"
    private const val KEY_APP_LANGUAGE = "app_language"

    @Volatile
    private var activeLanguage: AppLanguage = AppLanguage.ENGLISH

    val currentLanguage: AppLanguage
        get() = activeLanguage

    fun setLanguage(language: AppLanguage) {
        activeLanguage = language
    }

    /**
     * Reads the persisted app language synchronously for Activity [attachBaseContext].
     * Always defaults to [AppLanguage.ENGLISH], even when the device locale is Spanish.
     */
    fun readSavedLanguage(context: Context): AppLanguage {
        val stored = runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_APP_LANGUAGE, null)
        }.getOrNull()
        return stored
            ?.let { name -> runCatching { AppLanguage.valueOf(name) }.getOrNull() }
            ?: AppLanguage.ENGLISH
    }

    /**
     * Mirrors the user's language choice into lightweight SharedPreferences so cold starts
     * attach the exact chosen locale before the first frame.
     */
    fun persistLanguageSync(context: Context, language: AppLanguage) {
        activeLanguage = language
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_APP_LANGUAGE, language.name)
                .apply()
        }
    }

    fun unwrapBaseContext(context: Context): Context {
        var current = context
        while (current is LocalizedContextWrapper) {
            current = current.baseContext
        }
        return current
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
        val base = unwrapBaseContext(context)
        val config = buildLocalizedConfiguration(base.resources.configuration, language)
        return base.createConfigurationContext(config).resources
    }

    fun wrapContext(
        base: Context,
        language: AppLanguage = activeLanguage
    ): Context {
        val rawBase = unwrapBaseContext(base)
        val localizedResources = getLocalizedResources(rawBase, language)
        return LocalizedContextWrapper(rawBase, localizedResources)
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

/**
 * Re-applies the active [AppLanguage] to [LocalConfiguration] and [LocalContext].
 *
 * Compose [androidx.compose.ui.window.Dialog], [androidx.compose.ui.window.Popup],
 * [androidx.compose.material3.ModalBottomSheet], and [androidx.compose.material3.DropdownMenu]
 * host their content in a separate window whose `ProvideAndroidCompositionLocals` re-binds
 * `LocalContext` and `LocalConfiguration` from the window context. Wrapping overlay content with
 * [ProvideAppLocale] ensures strings inside dialogs, bottom sheets, and dropdown menus always
 * follow [LocalAppLanguage] and recompose immediately when the user switches language live.
 */
@Composable
fun ProvideAppLocale(
    language: AppLanguage = LocalAppLanguage.current,
    content: @Composable () -> Unit
) {
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val localizedConfig = remember(baseConfig, language) {
        AppLocaleManager.buildLocalizedConfiguration(baseConfig, language)
    }
    val localizedContext = remember(baseContext, language, localizedConfig) {
        AppLocaleManager.wrapContext(baseContext, language)
    }
    CompositionLocalProvider(
        LocalAppLanguage provides language,
        LocalConfiguration provides localizedConfig,
        LocalContext provides localizedContext,
        content = content
    )
}

/**
 * Drop-in replacement for Material 3 [AlertDialog] that guarantees every dialog slot
 * (`icon`, `title`, `text`, `confirmButton`, `dismissButton`) resolves string resources using
 * [LocalAppLanguage] instead of falling back to the device locale inside the dialog window.
 */
@Composable
fun LocalizedAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties()
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = { ProvideAppLocale(content = confirmButton) },
        modifier = modifier,
        dismissButton = dismissButton?.let { { ProvideAppLocale(content = it) } },
        icon = icon?.let { { ProvideAppLocale(content = it) } },
        title = title?.let { { ProvideAppLocale(content = it) } },
        text = text?.let { { ProvideAppLocale(content = it) } },
        shape = shape,
        containerColor = containerColor,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = tonalElevation,
        properties = properties
    )
}
