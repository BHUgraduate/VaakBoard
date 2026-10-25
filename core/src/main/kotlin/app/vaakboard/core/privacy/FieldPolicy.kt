package app.vaakboard.core.privacy

/** What kind of text field the host app has focused. Derived from Android `inputType` / iOS traits by the platform shell. */
enum class FieldKind { TEXT, MULTILINE, SEARCH, PASSWORD, EMAIL, URL, NUMBER, PHONE, NO_SUGGESTIONS }

/**
 * The single place that decides what VaakBoard may do with what is typed in a field.
 * Sensitive fields get a plain, dumb keyboard: no transliteration state, no suggestions, no learning, no
 * clipboard capture, no history. This is enforced here, in the core, so no UI code can forget it.
 */
data class FieldPolicy(
    val transliterate: Boolean,
    val suggest: Boolean,
    val learn: Boolean,
    val autocorrect: Boolean,
    val captureClipboard: Boolean,
) {
    companion object {
        private val OPEN = FieldPolicy(transliterate = true, suggest = true, learn = true, autocorrect = true, captureClipboard = true)
        private val LOCKED = FieldPolicy(transliterate = false, suggest = false, learn = false, autocorrect = false, captureClipboard = false)

        fun of(kind: FieldKind, incognito: Boolean = false): FieldPolicy {
            val base = when (kind) {
                FieldKind.PASSWORD, FieldKind.EMAIL, FieldKind.URL, FieldKind.NUMBER, FieldKind.PHONE -> LOCKED
                FieldKind.NO_SUGGESTIONS -> OPEN.copy(suggest = false, learn = false, autocorrect = false)
                FieldKind.SEARCH -> OPEN.copy(learn = false)
                FieldKind.TEXT, FieldKind.MULTILINE -> OPEN
            }
            return if (incognito) base.copy(learn = false, captureClipboard = false) else base
        }
    }
}

/**
 * Counters only — never text. Used for local performance work (latency, error counts). Nothing here is
 * transmitted; the Android module declares no INTERNET permission at all.
 */
class Diagnostics {
    private val counters = HashMap<String, Long>()
    private val maxNanos = HashMap<String, Long>()
    fun count(name: String) { counters[name] = (counters[name] ?: 0L) + 1 }
    fun timing(name: String, nanos: Long) { if (nanos > (maxNanos[name] ?: 0L)) maxNanos[name] = nanos; count(name) }
    fun snapshot(): Map<String, Long> = counters.toMap()
    fun worstMillis(name: String): Double = (maxNanos[name] ?: 0L) / 1e6
}
