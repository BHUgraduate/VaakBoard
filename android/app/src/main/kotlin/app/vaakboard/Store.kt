package app.vaakboard

import android.content.Context
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.settings.KeyboardSettings
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * All persistence, all in app-private storage, none of it backed up (see data_extraction_rules.xml).
 * The personal dictionary is written only when the keyboard hides or the user acts — never per keystroke.
 */
class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("vaakboard", Context.MODE_PRIVATE)
    private val dictFile get() = File(context.filesDir, "user_dictionary.tsv")

    fun loadSettings(): KeyboardSettings =
        KeyboardSettings.fromMap(prefs.all.filterValues { it is String }.mapValues { it.value as String })

    fun saveSettings(s: KeyboardSettings) {
        prefs.edit().apply { s.toMap().forEach { (k, v) -> putString(k, v) } }.apply()
    }

    fun loadDictionary(): UserDictionary = UserDictionary().also { d ->
        try { if (dictFile.exists()) d.importTsv(dictFile.readText(Charsets.UTF_8)) } catch (_: Exception) { /* start empty rather than fail */ }
        savedRevision = d.revision
    }

    private val io: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "vaakboard-store").apply { isDaemon = true } }
    @Volatile private var savedRevision = -1L

    /**
     * Writes the personal dictionary only if something was learned since the last write. The text is produced on the
     * calling thread (the dictionary is not thread-safe) and written on a background thread, so hiding the keyboard never
     * waits for the disk. Pass [wait] when the process may be about to end (service destroyed).
     */
    fun saveDictionary(d: UserDictionary, wait: Boolean = false) {
        if (d.revision == savedRevision) return
        val rev = d.revision
        val tsv = d.exportTsv()
        val job = Runnable {
            try {
                // Atomic: write a temp file, then rename, so a crash mid-write cannot corrupt the dictionary.
                val tmp = File(context.filesDir, "user_dictionary.tmp")
                tmp.writeText(tsv, Charsets.UTF_8)
                if (!tmp.renameTo(dictFile)) { dictFile.delete(); tmp.renameTo(dictFile) }
                savedRevision = rev
            } catch (_: Exception) { savedRevision = -1L /* try again next time; a failed save must never disturb typing */ }
        }
        if (wait) { try { io.submit(job).get(2, TimeUnit.SECONDS) } catch (_: Exception) { } } else io.execute(job)
    }

    fun recents(key: String): List<String> = prefs.getString("recent_$key", "")!!.split('\u0001').filter { it.isNotEmpty() }
    fun saveRecents(key: String, items: List<String>) { prefs.edit().putString("recent_$key", items.joinToString("\u0001")).apply() }

    fun pinnedClips(): List<String> = recents("pinned")
    fun savePinnedClips(items: List<String>) = saveRecents("pinned", items)

    var tipsShown: Int
        get() = prefs.getInt("tips_shown", 0)
        set(v) { prefs.edit().putInt("tips_shown", v).apply() }
    var onboardingDismissed: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(v) { prefs.edit().putBoolean("onboarding_done", v).apply() }

    /** Set by the settings screen after it changes the dictionary file; the keyboard consumes it on its next show. */
    fun markDictionaryDirty() { prefs.edit().putBoolean("dict_dirty", true).apply() }
    fun consumeDictionaryDirty(): Boolean = prefs.getBoolean("dict_dirty", false).also { if (it) prefs.edit().putBoolean("dict_dirty", false).apply() }

    fun eraseEverything(d: UserDictionary) { d.clearAll(); savedRevision = d.revision; dictFile.delete(); prefs.edit().remove("recent_pinned").remove("recent_emoji").remove("recent_symbols").apply() }
}
