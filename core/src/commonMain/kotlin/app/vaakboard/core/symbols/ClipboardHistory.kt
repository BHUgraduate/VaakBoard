package app.vaakboard.core.symbols

/**
 * Clipboard history with privacy built in.
 *
 *  - Off unless the user turns it on.
 *  - Never captures from sensitive fields, from clips the OS marks sensitive, or text that looks like a one-time
 *    code, card number or secret token.
 *  - Unpinned items live in memory only and expire (default 60 minutes); only pinned items are for the host to persist.
 */
class ClipboardHistory(
    var enabled: Boolean = false,
    private val maxItems: Int = 20,
    var ttlMs: Long = 60 * 60 * 1000L,
) {
    data class Item(val text: String, val addedAt: Long, var pinned: Boolean = false)

    private val items = ArrayList<Item>()

    /** @param sensitive the OS flag (Android `EXTRA_IS_SENSITIVE`) or a sensitive field. */
    fun add(text: String, nowMs: Long, sensitive: Boolean = false): Boolean {
        if (!enabled || sensitive || text.isBlank() || text.length > 5000 || looksSecret(text)) return false
        items.removeAll { it.text == text && !it.pinned }
        if (items.any { it.text == text }) return false
        items.add(0, Item(text, nowMs))
        trim()
        return true
    }

    fun visible(nowMs: Long): List<Item> {
        items.removeAll { !it.pinned && nowMs - it.addedAt > ttlMs }
        return items.sortedByDescending { it.pinned }
    }

    fun pin(text: String, pinned: Boolean = true) { items.firstOrNull { it.text == text }?.pinned = pinned }
    fun remove(text: String) { items.removeAll { it.text == text } }
    fun clearUnpinned() { items.removeAll { !it.pinned } }
    fun clearAll() = items.clear()
    fun pinnedTexts(): List<String> = items.filter { it.pinned }.map { it.text }
    fun loadPinned(texts: List<String>, nowMs: Long) { texts.forEach { t -> if (items.none { it.text == t }) items.add(Item(t, nowMs, true)) } }

    private fun trim() {
        while (items.size > maxItems) {
            val idx = items.indexOfLast { !it.pinned }
            if (idx < 0) break
            items.removeAt(idx)
        }
    }

    companion object {
        fun looksSecret(s: String): Boolean {
            val t = s.trim()
            if (t.length in 4..8 && t.all { it.isDigit() }) return true                            // OTP / PIN
            val digits = t.filter { it.isDigit() }
            if (digits.length in 13..19 && t.all { it.isDigit() || it == ' ' || it == '-' } && luhn(digits)) return true // card number
            if (t.length >= 20 && !t.contains(' ') && t.any { it.isDigit() } && t.any { it.isLetter() } &&
                t.all { it.isLetterOrDigit() || it in "-_=+/." } && !t.startsWith("http")) return true  // API key / token
            if (t.startsWith("-----BEGIN")) return true
            return false
        }

        private fun luhn(d: String): Boolean {
            var sum = 0; var alt = false
            for (i in d.indices.reversed()) {
                var n = d[i] - '0'
                if (alt) { n *= 2; if (n > 9) n -= 9 }
                sum += n; alt = !alt
            }
            return sum % 10 == 0
        }
    }
}
