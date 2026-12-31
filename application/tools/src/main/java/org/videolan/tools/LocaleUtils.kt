package org.videolan.tools

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale
import java.util.TreeMap

object LocaleUtils {

    fun Context.getLocales(): List<Locale> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
            ArrayList<Locale>().apply {
                for (i in 0..resources.configuration.locales.size() - 1)
                    add(resources.configuration.locales[i])
            } else
            listOf(resources.configuration.locale)

    /**
     * Get locales used in project (the one the app has translations for), prepend the given locales if provided
     *
     * @param projectLocales project locales
     * @param defaultLocaleText the default string to use for the default locale
     * @param localesToPrepend locales to prepend to the list of project locales
     * @return a [LocalePair] containing the entries and entry values for the list of locales
     */
    fun getLocalesUsedInProject(
        projectLocales: Array<String>,
        defaultLocaleText: String,
        localesToPrepend: List<Locale>? = null
    ): LocalePair {

        val localesEntry = arrayOfNulls<String>(projectLocales.size)
        for (i in projectLocales.indices) {

            val localesEntryValue = projectLocales[i]

            val locale = getLocaleFromString(localesEntryValue)

            val displayLanguage = locale.getDisplayLanguage(locale)
            val displayCountry = locale.getDisplayCountry(locale)
            if (displayCountry.isEmpty()) {
                localesEntry[i] = displayLanguage.firstLetterUppercase()
            } else {
                localesEntry[i] =
                    "${displayLanguage.firstLetterUppercase()} - ${displayCountry.firstLetterUppercase()}"
            }
        }

        //sort
        val localeTreeMap = TreeMap<String, String>()
        for (i in projectLocales.indices) {
            localeTreeMap[localesEntry[i]!!] = projectLocales[i]
        }

        val finalLocaleEntries =
            ArrayList<String>(localeTreeMap.size + 1).apply { add(0, defaultLocaleText) }
        val finalLocaleEntryValues = ArrayList<String>(localeTreeMap.size + 1).apply { add(0, "") }

        var i = 1
        for ((key, value) in localeTreeMap) {
            finalLocaleEntries.add(i, key)
            finalLocaleEntryValues.add(i, value)
            i++
        }

        localesToPrepend?.reversed()?.forEach {
            if (finalLocaleEntryValues.contains(it.language)) {
                val indexToRemove = finalLocaleEntryValues.indexOf(it.language)
                finalLocaleEntryValues.removeAt(indexToRemove)
                finalLocaleEntries.removeAt(indexToRemove)
            }
            finalLocaleEntries.add(1, it.getDisplayLanguage(it).firstLetterUppercase())
            finalLocaleEntryValues.add(1, it.language)
        }

        return LocalePair(finalLocaleEntries.toTypedArray(), finalLocaleEntryValues.toTypedArray())
    }

    /** The process default may already be overridden by the app. */
    @Suppress("DEPRECATION")
    fun systemLocale(): Locale = Resources.getSystem().configuration.let {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) it.locales[0] else it.locale
    }

    fun getLocaleFromString(string: String): Locale {
        val tag = string.trim().replace('_', '-')
        return if (tag.isEmpty()) systemLocale() else Locale.forLanguageTag(tag)
    }

    /** Only the application locale owner should change process-wide formatting defaults. */
    fun syncProcessLocale(locale: Locale, followSystem: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val locales = if (followSystem) Resources.getSystem().configuration.locales else LocaleList(locale)
            LocaleList.setDefault(locales)
        } else {
            Locale.setDefault(locale)
        }
    }
}

class LocalePair(val localeEntries: Array<String>, val localeEntryValues: Array<String>)

fun Configuration.applyLocale(locale: Locale) {
    setLocale(locale)
    setLayoutDirection(locale)
}

fun ContextWrapper.wrap(language: String): ContextWrapper =
    ContextWrapper(baseContext.getContextWithLocale(language))

@Suppress("DEPRECATION")
fun Context.getLocaleLanguages(): List<String> {
    val locales = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        val locales = ArrayList<Locale>()
        for (i in 0 until resources.configuration.locales.size()) {
            locales.add(resources.configuration.locales.get(i))
        }
        locales
    } else arrayListOf(resources.configuration.locale)
    return locales.map { it.language }
}

fun Context.getContextWithLocale(appLocale: String?): Context {
    if (appLocale.isNullOrBlank()) return this
    val locale = LocaleUtils.getLocaleFromString(appLocale)
    return createConfigurationContext(Configuration().apply {
        // Only override locale and direction. Leave density, night mode and font scale inherited.
        fontScale = 0f
        applyLocale(locale)
    })
}

fun String.substrlng(value: Int): String {
    return this.map {
        '$' + ((it + value % 45) - '$' + 45) % 90
    }.joinToString("")
}