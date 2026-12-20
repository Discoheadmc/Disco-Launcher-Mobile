package com.discocock.launcher.util

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Supported UI languages. [SYSTEM] follows the device locale (Turkish when the
 * system language is Turkish, English otherwise).
 */
enum class AppLanguage(val key: String, val label: String) {
    SYSTEM("system", "Sistem"),
    TURKISH("tr", "Türkçe"),
    ENGLISH("en", "English"),
}

/**
 * Tiny in-code localization helper (Turkish is the source language, English is
 * the translation passed as the second argument).
 *
 * Persistence deliberately lives in its own SharedPreferences file
 * ("disco_locale") instead of SettingsRepository so locale changes stay
 * independent from the rest of the settings model.
 */
object Loc {
    private const val PREFS_NAME = "disco_locale"
    private const val KEY_LANGUAGE = "language"

    /**
     * Selected language. Backed by Compose snapshot state so reading it inside a
     * composable (see the top-level [t]) triggers recomposition when it changes,
     * while non-Compose code can still read it through [current]/[t].
     */
    var language: AppLanguage by mutableStateOf(AppLanguage.SYSTEM)

    /** Resolves [SYSTEM] against the device locale; explicit choices win. */
    fun resolve(lang: AppLanguage): AppLanguage = when (lang) {
        AppLanguage.SYSTEM -> if (Locale.getDefault().language == "tr") AppLanguage.TURKISH else AppLanguage.ENGLISH
        else -> lang
    }

    /** The effective language (never [AppLanguage.SYSTEM]). */
    fun current(): AppLanguage = resolve(language)

    /** Non-composable translation helper. */
    fun t(tr: String, en: String): String = if (current() == AppLanguage.ENGLISH) en else tr

    /** Reads the persisted language into [language]. Safe to call repeatedly. */
    fun load(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.key)
        language = AppLanguage.entries.firstOrNull { it.key == saved } ?: AppLanguage.SYSTEM
    }

    /** Persists [lang] and updates the live state immediately. */
    fun save(context: Context, lang: AppLanguage) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, lang.key)
            .apply()
        language = lang
    }
}

/**
 * Composable translation helper. Reads [Loc.language] (Compose state) so every
 * composable that calls it recomposes as soon as the language changes.
 */
@Composable
fun t(tr: String, en: String): String {
    val lang = Loc.resolve(Loc.language)
    return if (lang == AppLanguage.ENGLISH) en else tr
}

/** Human-readable language name for pickers (SYSTEM is localized). */
fun AppLanguage.displayLabel(): String = when (this) {
    AppLanguage.SYSTEM -> if (Loc.current() == AppLanguage.ENGLISH) "System" else "Sistem"
    else -> label
}

/** Called once from [android.app.Application.onCreate]. */
fun initLocale(context: Context) {
    Loc.load(context)
}

/** Persists the chosen language and switches the UI immediately. */
fun setLanguage(context: Context, lang: AppLanguage) {
    Loc.save(context, lang)
}
