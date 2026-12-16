package de.peuqui.mundwerk

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** The language of the app's own texts; [SYSTEM] follows the phone. */
enum class UiLanguage(val tag: String?) { SYSTEM(null), DE("de"), EN("en") }

/** A context whose texts are in the language set in the app. */
fun Context.inUiLanguage(): Context {
    val tag = Settings(this).uiLanguage.tag ?: return this
    val configuration = Configuration(resources.configuration)
    configuration.setLocale(Locale.forLanguageTag(tag))
    return createConfigurationContext(configuration)
}
