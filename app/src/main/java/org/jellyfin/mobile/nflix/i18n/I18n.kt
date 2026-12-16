package org.jellyfin.mobile.nflix.i18n

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import timber.log.Timber
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * App display language (Paramètres › Langue). French is the source language of the whole UI and of
 * the server plugins; English and Spanish come from `assets/i18n/<lang>.json`:
 *
 *  { "exact": { "<français>": "<traduction>" }, "patterns": [["Regardez {0} films.", "Watch {0} movies."], …] }
 *
 * Every text goes through [tr] when it is displayed (the [Text] wrappers, toasts, notifications), so
 * texts sent by the server (succès, quêtes, défis, messages) are translated the same way.
 */
object I18n {
    const val AUTO = "auto"
    val SUPPORTED = listOf("fr", "en", "es")
    private const val PREFS = "nflix_i18n"
    private const val KEY = "language"

    /** Language chosen in the settings: "auto", "fr", "en" or "es". */
    @Volatile
    var choice: String = AUTO
        private set

    /** Effective language: "fr", "en" or "es". */
    @Volatile
    var lang: String = "fr"
        private set

    /** Locale for dates and numbers (months, weekdays) in the effective language. */
    val locale: Locale
        get() = when (lang) {
            "en" -> Locale.US
            "es" -> Locale("es", "ES")
            else -> Locale.FRANCE
        }

    /** Word between a date and a time ("lundi 5 mai à 14:05"). */
    val at: String
        get() = when (lang) {
            "en" -> "at"
            "es" -> "a las"
            else -> "à"
        }

    private var exact: Map<String, String> = emptyMap()
    private var upper: Map<String, String> = emptyMap()
    private var patterns: List<Pair<Regex, String>> = emptyList()
    private val cache = ConcurrentHashMap<String, String>()

    fun init(context: Context) {
        choice = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, AUTO) ?: AUTO
        lang = resolve(choice)
        load(context)
        // Android strings (base Jellyfin screens, system dialogs) follow the same language.
        val tags = if (choice == AUTO) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(lang)
        runCatching { AppCompatDelegate.setApplicationLocales(tags) }
    }

    /** Saves the choice and restarts the app so that every screen and cached text uses it. */
    fun change(activity: Activity, newChoice: String) {
        if (newChoice == choice) return
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, newChoice).commit()
        val tags = if (newChoice == AUTO) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(resolve(newChoice))
        runCatching { AppCompatDelegate.setApplicationLocales(tags) }
        val intent = activity.packageManager.getLaunchIntentForPackage(activity.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity.startActivity(intent)
        activity.finishAffinity()
        Runtime.getRuntime().exit(0)
    }

    /** Label of a choice, in its own language (as language pickers do). */
    fun label(choice: String): String = when (choice) {
        "fr" -> "Français"
        "en" -> "English"
        "es" -> "Español"
        else -> tr("Automatique (langue du téléphone)")
    }

    fun resolve(choice: String): String {
        if (choice in SUPPORTED) return choice
        val sys = Locale.getDefault().language
        return if (sys in SUPPORTED) sys else if (sys == "fr") "fr" else "en"
    }

    private fun load(context: Context) {
        if (lang == "fr") return
        try {
            loadJson(context.assets.open("i18n/$lang.json").bufferedReader().use { it.readText() }, lang)
        } catch (e: Exception) {
            Timber.w(e, "i18n: no catalog for %s", lang)
        }
    }

    /** Loads a catalog (tests use it directly). */
    internal fun loadJson(json: String, language: String) {
        lang = language
        cache.clear()
        run {
            val root = Json.parseToJsonElement(json).jsonObject
            val ex = root.getValue("exact").jsonObject
            val map = HashMap<String, String>(ex.size * 2)
            val up = HashMap<String, String>(ex.size * 2)
            for ((k, e) in ex) {
                val v = e.jsonPrimitive.content
                map[k] = v
                up[k.uppercase(Locale.FRANCE)] = v.uppercase(locale)
            }
            val pats = root.getValue("patterns").jsonArray
            val list = ArrayList<Pair<Regex, String>>(pats.size)
            for (e in pats) {
                val p = e.jsonArray
                list += compile(p[0].jsonPrimitive.content) to p[1].jsonPrimitive.content
            }
            // Longest (most specific) pattern first.
            list.sortByDescending { it.first.pattern.length }
            exact = map
            upper = up
            patterns = list
        }
    }

    private fun compile(source: String): Regex {
        val sb = StringBuilder("^")
        var i = 0
        val ph = Regex("\\{(\\d+)\\}")
        var last = 0
        for (m in ph.findAll(source)) {
            sb.append(Regex.escape(source.substring(last, m.range.first)))
            sb.append("(?<p").append(m.groupValues[1]).append(">.+?)")
            last = m.range.last + 1
            i++
        }
        sb.append(Regex.escape(source.substring(last))).append("$")
        return Regex(sb.toString(), RegexOption.DOT_MATCHES_ALL)
    }

    /** Translates a French text (UI or server) into the display language; unknown texts stay as they are. */
    fun tr(text: String): String {
        if (lang == "fr" || text.isEmpty()) return text
        cache[text]?.let { return it }
        val result = lookup(text) ?: text
        if (cache.size < 20_000) cache[text] = result
        return result
    }

    private fun lookup(text: String): String? {
        exact[text]?.let { return it }
        // Same text with surrounding spaces or a different trailing colon.
        val trimmed = text.trim()
        if (trimmed != text) exact[trimmed]?.let { return text.replace(trimmed, it) }
        if (trimmed.length > 1 && trimmed == trimmed.uppercase(Locale.FRANCE) && trimmed.any { it.isLetter() }) {
            upper[trimmed]?.let { return text.replace(trimmed, it) }
        }
        if (trimmed.length > 300) return null
        for ((regex, target) in patterns) {
            val m = regex.matchEntire(trimmed) ?: continue
            var out = target
            for (g in Regex("\\{(\\d+)\\}").findAll(target).map { it.groupValues[1] }.toSet()) {
                val value = m.groups["p$g"]?.value ?: continue
                // Values can be French words too ("2 films" in "Regarder {0}").
                out = out.replace("{$g}", tr(value))
            }
            return text.replace(trimmed, out)
        }
        return null
    }
}

/** Short form for code that builds texts outside composables (toasts, notifications). */
fun tr(text: String): String = I18n.tr(text)
