package app.vaakboard.core.session

import app.vaakboard.core.autocorrect.AutoCorrector
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.predict.ContextExtractor
import app.vaakboard.core.predict.PredictLang
import app.vaakboard.core.predict.PredictionContext
import app.vaakboard.core.predict.PredictionEngine
import app.vaakboard.core.privacy.Diagnostics
import app.vaakboard.core.privacy.FieldKind
import app.vaakboard.core.privacy.FieldPolicy
import app.vaakboard.core.translit.*
import app.vaakboard.core.unicode.Dev
import app.vaakboard.core.unicode.UnicodeText
import kotlin.time.TimeSource

/**
 * The input method proper: turns key events into edits on an [EditorGateway] and exposes the suggestion strip.
 *
 * Composition model — while a Roman word is being typed it lives in the editor as a *composing region*
 * showing the current best Devanagari (or IAST) reading. Space or punctuation commits it. Backspace edits
 * the Roman buffer, so a mistyped letter never costs the whole word; Backspace right after an automatic
 * commit or correction reopens it (undo). If anything throws, the Roman text typed so far is committed
 * as-is — typed text is never lost and the host app never sees an exception.
 */
class InputSession(
    private val editor: EditorGateway,
    private val engine: TransliterationEngine,
    private val predictor: PredictionEngine,
    private val corrector: AutoCorrector,
    val user: UserDictionary,
    val settings: SessionSettings = SessionSettings(),
    private val diagnostics: Diagnostics? = null,
) {
    /** The focused field's kind; set by the platform shell on every `onStartInput`. */
    var fieldKind: FieldKind = FieldKind.TEXT
        set(v) { safely { flushAll() }; field = v; applyPolicy() }
    var incognito: Boolean = false
        set(v) { field = v; applyPolicy() }
    var autoCapitalize: Boolean = true
    /** The person's "Learn from my typing" switch; the field policy can only restrict it further. */
    var learnFromTyping: Boolean = true
        set(v) { field = v; applyPolicy() }

    private val policy: FieldPolicy get() = FieldPolicy.of(fieldKind, incognito)
    private val direct: Boolean get() = !policy.transliterate

    private val roman = StringBuilder()
    private var candidates: List<Candidate> = emptyList()
    private var forcedDefault: Candidate? = null
    private var composingShown = ""
    /** Text before the word being composed. It cannot change while the word is open, so it is read from the editor once. */
    private var wordBase: String? = null
    private var wordCtx: WordContext? = null
    private val english = StringBuilder()
    private var last: CommitRecord? = null

    /** Everything typed since the last whitespace, exactly as typed — lets an e-mail or URL be restored to Latin. */
    private val tokenRaw = StringBuilder()
    private var latinRun = false

    private class WordContext(val prev: PrevScript, val englishRun: Boolean, val extracted: ContextExtractor.Extracted)

    private data class CommitRecord(
        val roman: String, val committed: String, val trailing: String,
        val correctionFrom: String?, val wasLatin: Boolean, val alternatives: List<Candidate>,
        /** The Latin reading was nearly as likely as the Devanagari one that was committed. */
        val latinNearTie: Boolean = false,
    ) { val length get() = committed.length + trailing.length }

    init { applyPolicy() }

    private companion object {
        val SCHEMES = setOf("http", "https", "ftp", "file", "mailto")
        const val NEAR_TIE = 0.45
        const val MAX_CANDIDATES = 6
        val WHITESPACE = Regex("\\s+")
    }

    private val learning: Boolean get() = policy.learn && learnFromTyping

    private fun applyPolicy() { user.learningEnabled = learning }

    /** True while a Roman word is being composed (the shell uses it to tell its own edits from the user moving the cursor). */
    val isComposing: Boolean get() = roman.isNotEmpty() || english.isNotEmpty()

    /** The text currently shown for the word being composed. */
    val composingText: String get() = composingShown

    /** Commit anything pending; call when the keyboard hides or the field loses focus. */
    fun flush() = safely("flush") { flushAll(); endToken() }

    // ===== key events ==============================================================================================

    fun onChar(c: Char) = safely("onChar") {
        when {
            direct -> { flushAll(); editor.commit(c.toString()) }
            settings.mode == InputMode.DEVANAGARI -> { flushAll(); editor.commit(InscriptMap.map(c)) }
            settings.mode == InputMode.ENGLISH -> typeEnglish(c)
            else -> typeTransliterated(c)
        }
    }

    /** Insert arbitrary text (symbol, emoji, IAST letter, pasted text). Pending composition is committed first. */
    fun insert(text: String) = safely("insert") {
        flushAll(); editor.commit(UnicodeText.normalize(text)); last = null; tokenRaw.clear()
    }

    fun onSpace() = safely("onSpace") {
        when {
            direct -> editor.commit(" ")
            roman.isNotEmpty() -> commitRoman(" ")
            english.isNotEmpty() -> commitEnglish(" ")
            settings.mode == InputMode.DEVANAGARI && correctDevanagariWordBefore() -> {}
            else -> spaceAfterWord()
        }
        endToken()
    }

    fun onEnter() = safely("onEnter") {
        flushAll(); last = null; endToken(); editor.performEnter()
    }

    fun onBackspace() = safely("onBackspace") {
        when {
            editor.selectedText()?.isNotEmpty() == true -> { flushAll(); editor.deleteSelection(); last = null }
            roman.isNotEmpty() -> {
                roman.setLength(roman.length - 1); forcedDefault = null
                if (tokenRaw.isNotEmpty()) tokenRaw.setLength(tokenRaw.length - 1)
                if (roman.isEmpty()) clearComposing() else refresh()
            }
            english.isNotEmpty() -> {
                english.setLength(english.length - 1)
                if (english.isEmpty()) clearComposing() else { composingShown = english.toString(); editor.setComposing(composingShown) }
            }
            else -> if (!revertLastCommit()) deleteBackward()
        }
    }

    /** One logical unit back (see [UnicodeText.backspaceLength]); if the host exposes no text, let it delete by its own rules. */
    private fun deleteBackward() {
        val before = editor.textBefore(16)
        if (before.isEmpty()) editor.deleteBackwardKey() else editor.deleteBefore(UnicodeText.backspaceLength(before).coerceAtLeast(1))
        last = null; tokenRaw.clear()
    }

    /** Delete back to the start of the previous word (swipe-left-on-delete gesture). */
    fun onDeleteWord() = safely("onDeleteWord") {
        flushAll(); last = null; endToken()
        val before = editor.textBefore(64)
        var i = before.length
        while (i > 0 && before[i - 1].isWhitespace()) i--
        while (i > 0 && !before[i - 1].isWhitespace()) i--
        val n = before.length - i
        if (n > 0) editor.deleteBefore(n)
    }

    /**
     * The editor reported a selection change (our own edits report too). Ends the composition only on strong evidence:
     * a selected range, a host-reported composing region whose end is not the cursor, or — for hosts that never report
     * a region — surrounding text that no longer ends with what we are composing. A host that merely stays silent about
     * the composing region must not cut a word in half.
     */
    fun onHostSelectionUpdate(selStart: Int, selEnd: Int, hostComposingStart: Int, hostComposingEnd: Int) = safely("selection") {
        if (!isComposing) return@safely
        val external = when {
            selStart != selEnd -> true
            hostComposingStart >= 0 -> selStart != hostComposingEnd
            else -> !compositionIntact()
        }
        if (external) onExternalCursorMove()
    }

    /** True while the editor still shows our composing text right before the cursor. Unknown (no text exposed) counts as intact. */
    fun compositionIntact(): Boolean {
        if (composingShown.isEmpty()) return true
        val b = editor.textBefore(composingShown.length)
        return b.isEmpty() || b == composingShown
    }

    /** The user moved the cursor or tapped elsewhere: composition must end where it is. */
    fun onExternalCursorMove() = safely("cursorMove") {
        if (composingShown.isNotEmpty()) editor.finishComposing()
        resetBuffers(); last = null; endToken()
    }

    fun setMode(mode: InputMode) = safely("setMode") { flushAll(); settings.mode = mode; last = null; endToken() }

    fun moveCursor(delta: Int) = safely("moveCursor") { flushAll(); last = null; editor.moveCursor(delta) }

    // ===== suggestion strip ========================================================================================

    fun strip(limit: Int = 12): List<StripItem> = try {
        when {
            direct -> emptyList()
            roman.isNotEmpty() -> composingStrip(limit)
            english.isNotEmpty() -> englishStrip(limit)
            !settings.predictions || !policy.suggest -> emptyList()
            else -> predictionStrip(limit)
        }
    } catch (e: Exception) { diagnostics?.count("strip.error"); emptyList() }

    fun pick(item: StripItem) = safely("pick") {
        val space = if (settings.autoSpaceAfterPick) " " else ""
        if (roman.isNotEmpty() && item.kind == StripKind.SANDHI) {
            val prev = sandhiPrevious()
            if (prev != null) {
                editor.setComposing("")                            // drop the word being typed …
                editor.deleteBefore(prev.length + 1)               // … and the previous word with its space
                editor.commit(item.text + space)
                if (learning) user.learnWord(item.text)
                last = null; resetBuffers(); return@safely
            }
        }
        if (roman.isNotEmpty()) {
            val r = roman.toString()
            val top = defaultCandidate()
            if (item.kind == StripKind.LATIN) user.recordLanguageChoice(r, true)
            else if (top?.isLatin == true && item.kind == StripKind.CANDIDATE) user.recordLanguageChoice(r, false)
            val alts = candidates
            val prevWord = previousWord(beforeComposing())
            if (learning) user.recordHistory(item.text, r)
            editor.commit(item.text + space)
            if (item.kind != StripKind.LATIN) learnSequence(item.text, prevWord)
            last = CommitRecord(r, item.text, space, null, item.kind == StripKind.LATIN, alts)
            resetBuffers()
        } else if (english.isNotEmpty()) {
            if (learning) user.recordHistory(item.text, english.toString())
            editor.commit(item.text + space); resetBuffers(); last = null
        } else {
            val ctx = ContextExtractor.fromTextBefore(editor.textBefore(120))
            if (ctx.prefix.isNotEmpty() && item.text.startsWith(ctx.prefix)) editor.deleteBefore(ctx.prefix.length)
            editor.commit(item.text + space)
            learnSequence(item.text, ctx.previousWords.lastOrNull())
            last = null
        }
    }

    // ===== transliteration typing ==================================================================================

    private fun typeTransliterated(c: Char) {
        if (latinRun) {                                         // inside an e-mail address or URL: everything stays Latin
            if (c.isWhitespace()) { latinRun = false; tokenRaw.clear(); if (c == ' ') onSpace() else editor.commit(c.toString()) }
            else { editor.commit(c.toString()); tokenRaw.append(c) }
            return
        }
        if (startsLatinRun(c)) return
        tokenRaw.append(c)
        val inWord = TransliterationEngine.isRomanWordChar(c) && !(roman.isEmpty() && c in "'’ʼ~^")
        when {
            inWord -> { roman.append(c); forcedDefault = null; refresh() }
            c == ' ' -> onSpace()
            else -> {
                commitRoman("")
                if (c.isDigit()) editor.commit(if (settings.devanagariDigits && settings.mode != InputMode.IAST) Dev.toDevanagariDigits(c.toString()) else c.toString())
                else insertPunctuation(c)
                last = null
            }
        }
    }

    /**
     * "@", "https:" and "www." cannot be Hindi. When one arrives, the word(s) already converted in this token are
     * put back exactly as typed and the rest of the token stays Latin.
     */
    private fun startsLatinRun(c: Char): Boolean {
        val raw = tokenRaw.toString()
        val trigger = (c == '@' && raw.isNotEmpty()) ||
            (c == ':' && raw.lowercase() in SCHEMES) ||
            (c == '.' && raw.equals("www", ignoreCase = true))
        if (!trigger || raw.any { it !in ' '..'~' }) return false
        if (roman.isNotEmpty() || composingShown.isNotEmpty()) { editor.setComposing(""); resetBuffers() }
        val before = editor.textBefore(256)
        val produced = before.takeLastWhile { !it.isWhitespace() }
        if (produced.any { !(it in ' '..'~' || Dev.isDevanagari(it)) }) return false
        if (produced.isNotEmpty()) editor.deleteBefore(produced.length)
        editor.commit(raw + c)
        tokenRaw.append(c); latinRun = true; last = null
        return true
    }

    private fun endToken() { tokenRaw.clear(); latinRun = false }

    /** DEVANAGARI (InScript) mode types Devanagari directly, so a typo is a Devanagari typo: correct it on Space. */
    private fun correctDevanagariWordBefore(): Boolean {
        if (!policy.autocorrect) return false
        val word = editor.textBefore(48).takeLastWhile { Dev.isWordChar(it) }
        if (word.length < 4) return false
        corrector.level = settings.autocorrect
        val fix = corrector.correctDevanagari(word, sanskritMode = false) ?: return false
        editor.deleteBefore(word.length)
        editor.commit(fix.replacement + " ")
        last = CommitRecord(word, fix.replacement, " ", correctionFrom = word, wasLatin = false, alternatives = emptyList())
        return true
    }

    private fun insertPunctuation(c: Char) {
        val devContext = settings.mode != InputMode.IAST && settings.smartDanda
        if (devContext && (c == '|' || (c == '.' && endsWithDevanagariWord()) || (c == '.' && editor.textBefore(1).firstOrNull() == Dev.DANDA))) {
            if (editor.textBefore(1).firstOrNull() == Dev.DANDA) { editor.deleteBefore(1); editor.commit(Dev.DOUBLE_DANDA.toString()) }
            else editor.commit(Dev.DANDA.toString())
        } else editor.commit(c.toString())
    }

    private fun endsWithDevanagariWord(): Boolean = editor.textBefore(1).firstOrNull()?.let { Dev.isWordChar(it) } == true

    private fun spaceAfterWord() {
        val before = editor.textBefore(3)
        val tailIsWord = before.length >= 2 && before.endsWith(" ") && Dev.isWordChar(before[before.length - 2])
        if (settings.smartDanda && settings.mode != InputMode.ENGLISH && settings.mode != InputMode.IAST && tailIsWord) {
            editor.deleteBefore(1); editor.commit("${Dev.DANDA} ")
        } else editor.commit(" ")
        last = null
    }

    private fun refresh() {
        val t0 = TimeSource.Monotonic.markNow()
        val r = roman.toString()
        candidates = computeCandidates(r)
        val shown = when (settings.livePreview) {
            LivePreview.LATIN -> r
            LivePreview.RULES -> candidates.firstOrNull { it.source == Source.RULES }?.text ?: defaultCandidate()?.text ?: r
            LivePreview.BEST -> defaultCandidate()?.text ?: r
        }
        composingShown = shown
        editor.setComposing(shown)
        diagnostics?.timing("refresh", t0.elapsedNow().inWholeNanoseconds)
    }

    private fun computeCandidates(r: String): List<Candidate> {
        val wc = wordContext()
        val style = if (settings.mode == InputMode.HINDI) TranslitStyle.HINDI else TranslitStyle.SANSKRIT
        val ctx = TranslitContext(style, settings.mixedLanguage, wc.prev, wc.englishRun, forceLatin = false)
        val base = engine.candidates(r, ctx, 8)
        if (settings.mode != InputMode.IAST) return base
        val hasIast = r.any { it in "āīūṛṝḷḹṅñṭḍṇśṣṃṁḥ" } || r.contains('̐')
        val capital = r.firstOrNull()?.isUpperCase() == true
        val mapped = base.map { c ->
            if (c.isLatin) c else {
                var iast = DevanagariToIast.convert(c.text, keepFinalSchwa = true)
                if (capital) iast = iast.replaceFirstChar { it.uppercase() }
                c.copy(text = iast)
            }
        }
        val all = if (hasIast) listOf(Candidate(r, Source.LATIN, 100.0, true)) + mapped else mapped
        return all.distinctBy { it.text }
    }

    private fun defaultCandidate(): Candidate? = forcedDefault ?: candidates.firstOrNull()

    private fun commitRoman(trailing: String) {
        if (roman.isEmpty()) return
        val r = roman.toString()
        val chosen = defaultCandidate() ?: Candidate(r, Source.LATIN, 0.0, true)
        var text = chosen.text
        user.shortcutFor(r)?.let { text = it }
        // Typo tolerance for Roman input lives in the transliteration engine (fuzzy lexicon lookup), so the Devanagari
        // that comes out of it is never "autocorrected" again: a valid form like "दोस्तो" must not become "दोस्त".
        val alts = candidates
        val nearTie = !chosen.isLatin && alts.any { it.isLatin && it.score > -1.0 && it.score >= chosen.score - NEAR_TIE }
        val prevWord = previousWord(beforeComposing())
        if (learning && user.shortcutFor(r) == null) user.recordHistory(if (chosen.isLatin) r else text, r)
        val flipPrev = chosen.isLatin && user.shortcutFor(r) == null && isUnambiguouslyEnglish(alts) && canFlipPrevious()
        if (flipPrev) {
            val prev = last!!
            editor.setComposing("")                                   // drop the word being typed
            editor.deleteBefore(prev.length)                          // …and the previous word, converted too eagerly
            editor.commit(prev.roman + prev.trailing + text + trailing)
        } else editor.commit(text + trailing)
        if (!chosen.isLatin) learnSequence(text, prevWord)
        last = CommitRecord(r, text, trailing, null, chosen.isLatin, alts, latinNearTie = nearTie)
        resetBuffers()
    }

    /** "sanskrit [is] one of…": the English word that follows shows the ambiguous word before it was English. */
    private fun canFlipPrevious(): Boolean {
        val prev = last ?: return false
        if (!prev.latinNearTie || prev.wasLatin || prev.correctionFrom != null || settings.mode == InputMode.IAST) return false
        val b = beforeComposing()
        return b.endsWith(prev.committed + prev.trailing)
    }

    private fun isUnambiguouslyEnglish(alts: List<Candidate>) =
        alts.isNotEmpty() && alts.none { it.source == Source.LEXICON || it.source == Source.USER_DICTIONARY }

    private fun previousWord(textBefore: String): String? = ContextExtractor.fromTextBefore(textBefore + " ").previousWords.lastOrNull()

    private fun learnSequence(word: String, prev: String?) {
        if (!learning || word.any { !Dev.isDevanagari(it) }) return
        user.learnWord(word)
        if (prev != null) user.learnPair(prev, word)
    }

    /** Backspace right after a commit: restore what the user typed instead of deleting characters. */
    private fun revertLastCommit(): Boolean {
        val rec = last ?: return false
        val n = rec.length
        if (!editor.textBefore(n).endsWith(rec.committed + rec.trailing)) { last = null; return false }
        editor.deleteBefore(n)
        last = null
        if (rec.correctionFrom != null) {                     // undo autocorrect: keep the original, never fix it again
            editor.commit(rec.correctionFrom + rec.trailing)
            user.protectFromCorrection(rec.correctionFrom)
            return true
        }
        // undo transliteration choice: reopen the Roman word and flip the language decision
        roman.append(rec.roman)
        candidates = rec.alternatives.ifEmpty { computeCandidates(rec.roman) }
        forcedDefault = if (rec.wasLatin) candidates.firstOrNull { !it.isLatin } else Candidate(rec.roman, Source.LATIN, 99.0, true)
        if (forcedDefault != null) user.recordLanguageChoice(rec.roman, !rec.wasLatin)
        composingShown = forcedDefault?.text ?: rec.roman
        editor.setComposing(composingShown)
        return true
    }

    // ===== English typing ===========================================================================================

    private fun typeEnglish(c: Char) {
        if (c.isLetter() || (c == '\'' && english.isNotEmpty())) {
            val ch = if (english.isEmpty() && autoCapitalize && atSentenceStart()) c.uppercaseChar() else c
            english.append(ch); composingShown = english.toString(); editor.setComposing(composingShown)
        } else {
            commitEnglish("")
            if (c == ' ') onSpace() else { editor.commit(c.toString()); last = null }
        }
    }

    private fun atSentenceStart(): Boolean {
        val b = editor.textBefore(8)
        if (b.isEmpty()) return true
        val t = b.trimEnd()
        return (b.last().isWhitespace() || b.last() == '\n') && (t.isEmpty() || t.last() in ".!?\n${Dev.DANDA}") || b.last() == '\n'
    }

    private fun commitEnglish(trailing: String) {
        if (english.isEmpty()) return
        val w = english.toString()
        var text = w; var from: String? = null
        val expansion = user.shortcutFor(w)                     // personal text shortcuts work in English mode too
        if (expansion != null) text = expansion
        else if (policy.autocorrect) {
            corrector.level = settings.autocorrect
            corrector.correctEnglish(w)?.let { from = w; text = it.replacement }
        }
        if (learning && from == null && expansion == null) user.recordHistory(text, w)
        editor.commit(text + trailing)
        last = CommitRecord(w, text, trailing, from, true, emptyList())
        resetBuffers()
    }

    // ===== strips ===================================================================================================

    private fun composingStrip(limit: Int): List<StripItem> {
        val out = ArrayList<StripItem>()
        fun add(item: StripItem) { if (out.size < limit && out.none { it.text == item.text }) out += item }
        val def = defaultCandidate()
        val ordered = listOfNotNull(def) + candidates.filter { it != def }
        for ((i, c) in ordered.withIndex()) {
            if (out.size >= MAX_CANDIDATES) break
            if (c.isLatin && c.score < -2.0 && c !== def) continue     // never offered unless plausible English or chosen
            add(StripItem(c.text, if (c.isLatin) StripKind.LATIN else StripKind.CANDIDATE, isDefault = i == 0))
        }
        // Sanskrit: offer the previous word and this one joined by sandhi, right after the default reading
        if (settings.mode == InputMode.SANSKRIT && policy.suggest) {
            val lead = ordered.firstOrNull { !it.isLatin }?.text
            val prev = sandhiPrevious()
            if (lead != null && prev != null) app.vaakboard.core.grammar.Sandhi.join(prev, lead)?.let { joined ->
                if (out.size < limit && out.none { it.text == joined }) out.add(minOf(1, out.size), StripItem(joined, StripKind.SANDHI))
            }
        }
        if (out.none { it.kind == StripKind.LATIN } && settings.mixedLanguage) add(StripItem(roman.toString(), StripKind.LATIN))
        // words this person has typed before that start like what is being typed
        if (policy.suggest) for (h in user.historyFor(roman.toString(), 6)) add(StripItem(h.text, StripKind.COMPLETION))
        if (settings.predictions && policy.suggest && settings.mode != InputMode.IAST) {
            val lead = ordered.firstOrNull { !it.isLatin }?.text
            if (lead != null) {
                val ctx = wordContext().extracted
                for (p in predictor.predict(PredictionContext(ctx.previousWords, lead, lang()), 8)) add(StripItem(p.text, StripKind.COMPLETION))
            }
        }
        return out
    }

    private fun englishStrip(limit: Int): List<StripItem> {
        val w = english.toString()
        val items = ArrayList<StripItem>()
        items += StripItem(w, StripKind.LATIN, true)
        if (policy.suggest) user.historyFor(w, 5).forEach { items += StripItem(it.text, StripKind.COMPLETION) }
        predictor.englishCompletions(w, 10).forEach { items += StripItem(it, StripKind.COMPLETION) }
        return items.distinctBy { it.text }.take(limit)
    }

    private fun predictionStrip(limit: Int): List<StripItem> {
        if (settings.mode == InputMode.ENGLISH) return emptyList()
        val ctx = ContextExtractor.fromTextBefore(editor.textBefore(120))
        if (ctx.previousWords.isEmpty() && ctx.prefix.isEmpty()) return emptyList()
        val out = ArrayList<StripItem>()
        if (ctx.prefix.isNotEmpty()) user.historyFor(ctx.prefix, 5).forEach { out += StripItem(it.text, StripKind.PREDICTION) }
        predictor.predict(PredictionContext(ctx.previousWords, ctx.prefix, lang()), limit).forEach { out += StripItem(it.text, StripKind.PREDICTION) }
        return out.distinctBy { it.text }.take(limit)
    }

    /** The Devanagari word just before the one being composed, if exactly one space separates them (else null). */
    private fun sandhiPrevious(): String? {
        val before = beforeComposing()
        if (!before.endsWith(" ") || before.endsWith("  ")) return null
        val word = before.dropLast(1).takeLastWhile { !it.isWhitespace() }
        return word.takeIf { it.isNotEmpty() && it.all { c -> Dev.isWordChar(c) } }
    }

    private fun lang() = if (settings.mode == InputMode.SANSKRIT) PredictLang.SANSKRIT else PredictLang.HINDI

    // ===== plumbing =================================================================================================

    private fun beforeComposing(): String = wordBase ?: run {
        val b = editor.textBefore(120)
        (if (composingShown.isNotEmpty() && b.endsWith(composingShown)) b.dropLast(composingShown.length) else b).also { wordBase = it }
    }

    private fun wordContext(): WordContext = wordCtx ?: run {
        val before = beforeComposing()
        val toks = before.split(WHITESPACE).filter { it.isNotEmpty() }
        fun script(t: String) = if (Dev.containsDevanagari(t)) PrevScript.DEVANAGARI else if (t.any { it.isLetter() }) PrevScript.LATIN else PrevScript.NONE
        val prev = toks.lastOrNull()?.let(::script) ?: PrevScript.NONE
        val run = toks.size >= 2 && toks.takeLast(2).all { script(it) == PrevScript.LATIN }
        WordContext(prev, run, ContextExtractor.fromTextBefore(before)).also { wordCtx = it }
    }

    private fun flushAll() {
        if (roman.isNotEmpty()) commitRoman("")
        if (english.isNotEmpty()) commitEnglish("")
    }

    private fun clearComposing() { editor.setComposing(""); resetBuffers() }

    private fun resetBuffers() {
        roman.clear(); english.clear(); candidates = emptyList(); forcedDefault = null; composingShown = ""
        wordBase = null; wordCtx = null
    }

    /** Runs [block]; on failure commits whatever Roman text is pending, so nothing typed is ever lost. */
    private inline fun safely(where: String = "op", block: () -> Unit) {
        try { block() } catch (e: Exception) {
            diagnostics?.count("error.$where")
            try {
                val raw = if (roman.isNotEmpty()) roman.toString() else english.toString()
                resetBuffers(); last = null
                if (raw.isNotEmpty()) editor.commit(raw) else editor.finishComposing()
            } catch (_: Exception) { /* host gone; nothing more to do */ }
        }
    }
}
