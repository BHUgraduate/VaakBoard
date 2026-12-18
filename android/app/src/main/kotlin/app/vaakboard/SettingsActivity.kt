package app.vaakboard

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import app.vaakboard.core.preview.PreviewResult
import app.vaakboard.core.preview.TypingPreview
import app.vaakboard.core.session.InputMode
import app.vaakboard.core.settings.KeyboardSettings
import app.vaakboard.core.settings.SettingItem
import app.vaakboard.core.settings.SettingKind
import app.vaakboard.core.settings.SettingsSchema
import app.vaakboard.core.symbols.VoicePlanner
import app.vaakboard.core.translit.RomanToDevanagari
import app.vaakboard.core.translit.TranslitStyle
import java.io.File
import java.util.concurrent.Executors

/**
 * The VaakBoard companion app: a home screen (setup status, a live typing preview that runs the real engine, and the sections),
 * and one page per section. Setting rows are generated from [SettingsSchema], so the app cannot offer an option the keyboard does
 * not implement. Every status shown (keyboard enabled/selected, permissions, backups, speech languages) is read from the system at
 * the moment it is shown — never assumed.
 */
class SettingsActivity : Activity() {
    private enum class Page(val title: String) {
        HOME("VaakBoard"), LANGUAGES("Languages & transliteration"), LOOK("Look & feel"), TYPING("Typing & suggestions"),
        DICTIONARY("Dictionary & shortcuts"), VOICE("Voice typing"), CLIPBOARD("Clipboard"), PRIVACY("Privacy"),
        ACCESSIBILITY("Accessibility"), HELP("Help & troubleshooting"), ABOUT("About VaakBoard"),
    }

    private lateinit var store: Store
    private lateinit var settings: KeyboardSettings
    private lateinit var ui: Ui
    private val stack = ArrayList<Page>()
    private val page get() = stack.lastOrNull() ?: Page.HOME
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "vaakboard-preview").apply { isDaemon = true } }
    @Volatile private var preview: TypingPreview? = null
    private var previewMode = InputMode.HINDI
    private var previewText = "namaste mitra"
    private var scrollY = 0
    /** Where each page was scrolled to, so Back returns to the same place. */
    private val pageScroll = HashMap<Page, Int>()
    private var testFieldText = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()                                     // the page draws its own serif title; the grey system bar clashed
        store = Store(this)
        settings = store.loadSettings()
        previewMode = settings.defaultMode
        savedInstanceState?.getStringArrayList("stack")?.mapNotNull { n -> Page.entries.firstOrNull { it.name == n } }?.let { stack.addAll(it) }
        savedInstanceState?.getString("previewText")?.let { previewText = it }
        worker.execute { preview = TypingPreview() }          // loads and indexes the dictionaries off the main thread
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putStringArrayList("stack", ArrayList(stack.map { it.name })); out.putString("previewText", previewText)
    }

    override fun onResume() { super.onResume(); settings = store.loadSettings(); render() }

    /** Returning from the system keyboard picker does not pause this activity; focus does come back, so refresh then. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && page == Page.HOME) render(keepScroll = true)
    }

    override fun onDestroy() { worker.shutdownNow(); main.removeCallbacksAndMessages(null); super.onDestroy() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (stack.isNotEmpty()) { stack.removeAt(stack.size - 1); scrollY = pageScroll[page] ?: 0; render(keepScroll = true) } else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun open(p: Page) { pageScroll[page] = scrollY; stack.add(p); scrollY = 0; render() }

    // ---- frame ---------------------------------------------------------------------------------------------------------------

    private fun render(keepScroll: Boolean = false) {
        ui = Ui(this)
        window.statusBarColor = ui.page
        window.navigationBarColor = ui.page
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val light = if (ui.dark) 0 else android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(light, android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(ui.page); isFillViewport = true
            // take initial focus ourselves, so opening the app does not pop up a keyboard into the first text field
            isFocusableInTouchMode = true; descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        }
        // Android 15 draws apps edge to edge: keep content clear of the status and navigation bars.
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                v.setPadding(i.left, i.top, i.right, i.bottom)
            } else @Suppress("DEPRECATION") v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(40)) }
        scroll.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (page != Page.HOME) {
            col.addView(ui.text("‹  Back", 15f, ui.p.accent, bold = true).apply {
                minHeight = ui.dp(44); gravity = Gravity.CENTER_VERTICAL; isClickable = true
                setOnClickListener { @Suppress("DEPRECATION") onBackPressed() }
            })
            col.addView(ui.title(page.title))
        }
        title = page.title
        when (page) {
            Page.HOME -> home(col)
            Page.LANGUAGES -> languages(col)
            Page.LOOK -> settingsList(col, listOf("theme", "keyHeight", "numberRow", "keyPreview", "devanagariHints", "haptics", "keySound", "soundVolume"))
            Page.TYPING -> typing(col)
            Page.DICTIONARY -> dictionary(col)
            Page.VOICE -> voice(col)
            Page.CLIPBOARD -> clipboardPage(col)
            Page.PRIVACY -> privacy(col)
            Page.ACCESSIBILITY -> accessibility(col)
            Page.HELP -> help(col)
            Page.ABOUT -> about(col)
        }
        setContentView(scroll)
        scroll.requestFocus()
        val target = if (keepScroll) scrollY else 0          // captured now: layout may report scroll 0 before the post runs
        if (keepScroll) scroll.post { scroll.scrollTo(0, target) }
        scroll.viewTreeObserver.addOnScrollChangedListener { scrollY = scroll.scrollY }
    }

    // ---- home --------------------------------------------------------------------------------------------------------------

    private fun home(col: LinearLayout) {
        col.addView(ui.title("VaakBoard"))
        col.addView(ui.text("वाक् · language without friction", 16f, ui.p.secondaryLabel, face = ui.serif))
        setupCard(col)
        col.addView(ui.overline("Try it — no setup needed"))
        playground(col)
        col.addView(ui.overline("Make it yours"))
        val rows = listOf(
            Page.LANGUAGES to "Hindi, Sanskrit, English, IAST, Devanagari — what each mode does",
            Page.LOOK to "Theme, keyboard height, number row, sound and haptics",
            Page.TYPING to "Suggestions, autocorrect, cursor and long-press",
            Page.DICTIONARY to "Your words, text shortcuts and custom spellings",
            Page.VOICE to "Dictation languages your device offers",
            Page.CLIPBOARD to "History, pinned clips and expiry",
            Page.PRIVACY to "What VaakBoard can and cannot do with your typing",
            Page.ACCESSIBILITY to "Large keys, one-handed mode, high contrast",
            Page.HELP to "Fixes for common problems",
            Page.ABOUT to "Version, data sources and licences",
        )
        for ((pg, summary) in rows) col.addView(ui.spaced(ui.navRow(pg.title, summary) { open(pg) }, 8))
    }

    private fun imeState(): Pair<Boolean, Boolean> {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val selected = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true
        return enabled to selected
    }

    /** Two separate system steps, each with its live status. Hidden once both are done and the person dismissed the guide. */
    private fun setupCard(col: LinearLayout) {
        val (enabled, selected) = imeState()
        if (enabled && selected && store.onboardingDismissed) return
        col.addView(ui.overline("Set up"))
        val card = ui.card()
        card.addView(ui.heading(if (enabled && selected) "VaakBoard is ready" else "Two quick steps"))
        card.addView(ui.caption("Android asks twice: first you allow VaakBoard as a keyboard, then you choose it as the one to use. VaakBoard cannot do either for you."))
        card.addView(stepRow(1, "Enable VaakBoard", "In Android's keyboard list, turn VaakBoard on. Android shows a standard warning that a keyboard can see what you type — VaakBoard has no internet access, so it cannot send anything anywhere.", enabled, "Open keyboard list") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        card.addView(stepRow(2, "Switch to VaakBoard", "Choose VaakBoard as the keyboard in use. You can switch back any time from the keyboard icon in the navigation bar.", selected, "Choose keyboard", enabledOnly = enabled) {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        })
        if (enabled && selected) {
            card.addView(ui.spaced(ui.caption("Try it in a real text field (this uses the keyboard that is active right now):"), 16))
            card.addView(ui.spaced(EditText(this).apply {
                hint = "namaste mera naam … hai"; minLines = 2; setTextColor(ui.p.label); setHintTextColor(ui.p.secondaryLabel)
                setText(testFieldText)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun afterTextChanged(e: Editable?) { testFieldText = e.toString() }
                })
                background = ui.rounded(ui.page, 14f, ui.p.divider); setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
            }, 8))
            card.addView(ui.spaced(ui.button("Done — hide this", primary = false) { store.onboardingDismissed = true; render() }, 12))
        }
        col.addView(card)
    }

    private fun stepRow(n: Int, title: String, detail: String, done: Boolean, action: String, enabledOnly: Boolean = true, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, ui.dp(16), 0, 0) }
        val badge = ui.text(if (done) "✓" else n.toString(), 15f, if (done) ui.p.onAccent else ui.p.accent, bold = true).apply {
            gravity = Gravity.CENTER
            background = if (done) ui.rounded(ui.p.accent, 16f) else ui.rounded(ui.surface, 16f, ui.p.accent)
            contentDescription = if (done) "Step $n done" else "Step $n"
        }
        row.addView(badge, LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)).apply { rightMargin = ui.dp(14) })
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c.addView(ui.text(title, 16f, bold = true))
        c.addView(ui.caption(if (done) "Done." else detail))
        if (!done) c.addView(ui.spaced(ui.button(action, primary = enabledOnly, onClick = onClick).apply {
            if (!enabledOnly) { alpha = 0.5f; setOnClickListener { toast("Do step 1 first") } }
        }, 10))
        row.addView(c, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    // ---- live preview (the real engine) --------------------------------------------------------------------------------------

    private fun playground(col: LinearLayout) {
        val pills = FlowRow(this, ui.dp(8), ui.dp(8))
        val card = ui.card()
        val input = EditText(this).apply {
            setText(previewText); textSize = 18f; setTextColor(ui.p.label); setHintTextColor(ui.p.secondaryLabel)
            // The preview needs the raw Roman letters. "Visible password" makes every keyboard — VaakBoard included — type plain
            // Latin here with no autocorrect and no learning; the preview does the transliteration itself.
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            typeface = android.graphics.Typeface.DEFAULT                   // visible-password fields default to monospace
            background = ui.rounded(ui.page, 14f, ui.p.divider); setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
            hint = HINTS[previewMode]
        }
        val output = ui.text("", 30f, ui.p.label, face = ui.serif).apply { setPadding(0, ui.dp(6), 0, ui.dp(4)); setTextIsSelectable(true) }
        val chips = FlowRow(this, ui.dp(8), ui.dp(8))
        val note = ui.caption("")
        fun pillsFor() {
            pills.removeAllViews()
            for (m in InputMode.displayOrder) pills.addView(ui.pill(m.nativeLabel, m == previewMode) {
                previewMode = m; input.hint = HINTS[m]; pillsFor(); update(input.text.toString(), output, chips, note)
            })
        }
        pillsFor()
        col.addView(pills)
        card.addView(ui.text("You type", 12f, ui.p.secondaryLabel, bold = true))
        card.addView(ui.spaced(input, 6))
        card.addView(ui.spaced(ui.text("VaakBoard writes", 12f, ui.p.secondaryLabel, bold = true), 16))
        card.addView(output)
        card.addView(ui.spaced(chips, 8))
        card.addView(ui.spaced(note, 10))
        col.addView(ui.spaced(card, 12))
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { previewText = s.toString(); update(previewText, output, chips, note) }
        })
        update(previewText, output, chips, note)
    }

    private var previewGeneration = 0

    /** Renders on the worker (the session is fast, but the first call waits for the dictionaries); only the newest result is shown. */
    private fun update(text: String, output: TextView, chips: FlowRow, note: TextView) {
        val gen = ++previewGeneration
        val mode = previewMode
        if (preview == null || output.text.isNullOrBlank()) output.text = "…"
        worker.execute {
            val result = try { (preview ?: TypingPreview().also { preview = it }).render(text.take(400), mode) } catch (_: Exception) { null }
            main.post { if (gen == previewGeneration && result != null) showPreview(result, mode, output, chips, note) }
        }
    }

    private fun showPreview(r: PreviewResult, mode: InputMode, output: TextView, chips: FlowRow, note: TextView) {
        output.text = r.output.ifEmpty { " " }
        chips.removeAllViews()
        val words = r.words.takeLast(4)                          // explain the words being typed now, not the whole paragraph
        var shown = 0
        for (w in words) {
            if (w.keptLatin) { if (mode != InputMode.ENGLISH) chips.addView(ui.tag("${w.input} · kept in English")); continue }
            for (mp in w.mappings) { if (shown++ < 24) chips.addView(ui.mappingChip(mp.roman.ifEmpty { "·" }, mp.devanagari)) }
            if (w.fromDictionary) chips.addView(ui.tag("${w.output} · from the dictionary"))
        }
        note.text = MODE_NOTES[mode]
    }

    // ---- section pages --------------------------------------------------------------------------------------------------------

    private fun languages(col: LinearLayout) {
        col.addView(ui.overline("The five modes"))
        val card = ui.card()
        for ((i, m) in InputMode.displayOrder.withIndex()) {
            if (i > 0) card.addView(ui.divider())
            card.addView(ui.text("${m.nativeLabel}  ·  ${m.label}", 16f, bold = true))
            card.addView(ui.caption(MODE_NOTES[m] ?: ""))
        }
        col.addView(card)
        col.addView(ui.overline("Settings"))
        settingsList(col, listOf("defaultMode", "enabledModes", "mixedLanguage", "scholarMode", "smartDanda", "devanagariDigits"), header = false)
        col.addView(ui.overline("Spelling guide"))
        col.addView(ui.caption("Computed live by the Sanskrit rules. Everyday spellings (aa, ee, sh) and IAST (ā, ī, ś) both work, in the same word. Hold a Latin key for its IAST letters (hold t for ṭ)."))
        val sheet = FlowRow(this, ui.dp(8), ui.dp(8))
        val rules = RomanToDevanagari(TranslitStyle.SANSKRIT)
        for (e in app.vaakboard.core.translit.SpellingGuide.entries) sheet.addView(ui.mappingChip(e.label, rules.convertWord(e.typed)))
        col.addView(ui.spaced(sheet, 10))
    }

    private fun typing(col: LinearLayout) {
        col.addView(ui.caption("Suggestions are shown as chips above the keys: the bold one is what Space will type. Autocorrect never changes a word that is in a dictionary, a Sanskrit compound, a name or IAST, and Backspace right after a correction undoes it."))
        settingsList(col, listOf("predictions", "autocorrect", "autoCapitalize", "spaceCursorSwipe", "longPressMs", "compatibilityMode"))
    }

    private fun clipboardPage(col: LinearLayout) {
        col.addView(ui.caption("Copied text is kept in memory only (it disappears when the keyboard process ends) and expires. Clips copied in password fields, clips Android marks as sensitive, and anything that looks like a one-time code, card number, token or key are never kept. Pin a clip in the keyboard's clipboard panel to keep it."))
        settingsList(col, listOf("clipboardHistory", "clipboardMinutes"))
    }

    private fun accessibility(col: LinearLayout) {
        col.addView(ui.caption("Every key, suggestion and language pill is announced by TalkBack: explore by touch, lift to type. Key labels follow Android's font-size setting."))
        settingsList(col, listOf("largeKeys", "keyHeight", "handMode", "theme", "keyPreview", "longPressMs"))
    }

    private fun voice(col: LinearLayout) {
        col.addView(ui.caption("The microphone key hands dictation to your device's own speech service. VaakBoard has no microphone permission and never records; it receives only the final text, holds it until you are back in the text field, and inserts it once."))
        val card = ui.card()
        val available = try { SpeechRecognizer.isRecognitionAvailable(this) } catch (_: Exception) { false }
        val hasUi = packageManager.queryIntentActivities(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), 0).isNotEmpty()
        card.addView(ui.text(if (hasUi) "A speech service is installed" else "No speech service found", 16f, bold = true))
        card.addView(ui.caption(if (hasUi) "Dictation will open it." else "Install or enable a speech service (for example Speech Services by Google) to use the microphone key."))
        val langs = ui.caption(if (available || hasUi) "Asking the speech service which languages it offers…" else "")
        card.addView(ui.spaced(langs, 12))
        col.addView(ui.spaced(card, 16))
        if (available || hasUi) queryVoiceLanguages { set ->
            val lines = listOf(InputMode.HINDI, InputMode.SANSKRIT, InputMode.ENGLISH).joinToString("\n") { m ->
                val plan = VoicePlanner.plan(m, set)
                "${m.nativeLabel}: " + when {
                    set.isEmpty() -> "the service did not say — VaakBoard will ask for ${plan.localeTag}"
                    plan.notice == null -> "offered (${plan.localeTag})"
                    else -> "not offered — ${plan.notice}"
                }
            }
            langs.text = lines + "\n\nWhether a language works offline is decided by the speech service; many need a network connection for some languages."
        }
    }

    private fun queryVoiceLanguages(done: (Set<String>) -> Unit) {
        try {
            sendOrderedBroadcast(RecognizerIntent.getVoiceDetailsIntent(this), null, object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    val list = getResultExtras(false)?.getStringArrayList(RecognizerIntent.EXTRA_SUPPORTED_LANGUAGES)
                    done(list?.toSet() ?: emptySet())
                }
            }, null, RESULT_OK, null, null)
        } catch (_: Exception) { done(emptySet()) }
    }

    private fun privacy(col: LinearLayout) {
        val info = packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
        val perms = info.requestedPermissions?.toList().orEmpty()
        val internet = "android.permission.INTERNET" in perms
        val mic = "android.permission.RECORD_AUDIO" in perms
        val backup = (applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0
        col.addView(ui.caption("Read from this installed app just now — not a promise, a check."))
        val card = ui.card()
        fun fact(ok: Boolean, title: String, detail: String) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, ui.dp(8), 0, ui.dp(8)) }
            row.addView(ui.text(if (ok) "✓" else "!", 18f, if (ok) ui.p.accent else ui.p.label, bold = true), LinearLayout.LayoutParams(ui.dp(30), ViewGroup.LayoutParams.WRAP_CONTENT))
            val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            c.addView(ui.text(title, 15f, bold = true)); c.addView(ui.caption(detail))
            row.addView(c, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(row)
        }
        fact(!internet, if (internet) "Internet permission requested" else "No internet access", if (internet) "This build can open network connections." else "Android itself blocks every network connection for VaakBoard, so nothing you type can leave the device.")
        fact(!mic, if (mic) "Microphone permission requested" else "No microphone access", "Voice typing uses your device's speech service, which asks for its own permission.")
        fact(!backup, if (backup) "Cloud backup allowed" else "Excluded from cloud backup", "Your personal dictionary stays on this phone; it is not copied to backups or device transfer.")
        fact(perms.isEmpty(), "Permissions: " + if (perms.isEmpty()) "none" else perms.joinToString { it.substringAfterLast('.') }, "VaakBoard needs no permission to type.")
        fact(true, "No analytics, no crash reporting", "There is no SDK that could send usage data. Diagnostics are counters in memory, never text.")
        col.addView(ui.spaced(card, 12))

        col.addView(ui.overline("What is stored on this phone"))
        val dict = store.loadDictionary()
        val file = File(filesDir, "user_dictionary.tsv")
        val stored = ui.card()
        stored.addView(ui.body("Personal dictionary: ${dict.allWords().size} words, ${dict.historySize()} typed-word history entries, ${dict.allShortcuts().size} shortcuts, ${dict.allCustomTransliterations().size} custom spellings (${file.length() / 1024} KB, app-private)."))
        stored.addView(ui.spaced(ui.caption("Clipboard history is kept in memory only. Never stored or learned: anything typed in password, e-mail, URL, number or incognito fields."), 8))
        col.addView(stored)
        settingsList(col, listOf("learnFromTyping"))
        col.addView(ui.spaced(ui.button("Erase learned words", primary = false) {
            confirm("Erase everything VaakBoard has learned from your typing? Words and shortcuts you added yourself are kept.", "Erase") {
                val d = store.loadDictionary(); d.clearLearned(); store.saveDictionary(d, wait = true); store.markDictionaryDirty(); toast("Learned words erased"); render()
            }
        }, 16))
        col.addView(ui.spaced(ui.button("Erase all VaakBoard data", primary = false) {
            confirm("Erase your whole personal dictionary, shortcuts, custom spellings, pinned clips and recent emoji? Settings are kept. This cannot be undone.", "Erase all") {
                store.eraseEverything(store.loadDictionary()); store.markDictionaryDirty(); toast("All personal data erased"); render()
            }
        }, 10))
    }

    // ---- dictionary --------------------------------------------------------------------------------------------------------

    private fun dictionary(col: LinearLayout) {
        val dict = store.loadDictionary()
        fun save() { store.saveDictionary(dict, wait = true); store.markDictionaryDirty(); render(keepScroll = true) }
        col.addView(ui.caption("Everything here lives in this app's private storage. Export gives you a plain text (TSV) file you can read, keep, or import on another phone."))
        val actions = FlowRow(this, ui.dp(8), ui.dp(8))
        actions.addView(ui.button("Add a word") { prompt("Add a word, name or term", "e.g. अभिषेक or Kubernetes") { w -> dict.addWord(w); save() } })
        actions.addView(ui.button("Export", primary = false) {
            @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/tab-separated-values").putExtra(Intent.EXTRA_TITLE, "vaakboard-dictionary.tsv"), REQ_EXPORT)
        })
        actions.addView(ui.button("Import", primary = false) {
            @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT)
        })
        col.addView(ui.spaced(actions, 12))

        col.addView(ui.overline("Text shortcuts"))
        col.addView(ui.caption("Type the shortcut and press Space: it is replaced by the full text, in every mode. Example: “oms” → ॐ शान्तिः शान्तिः शान्तिः"))
        val sc = ui.card(12)
        if (dict.allShortcuts().isEmpty()) sc.addView(ui.caption("No shortcuts yet."))
        for ((k, v) in dict.allShortcuts().toSortedMap()) sc.addView(removableRow("$k  →  $v") { dict.removeShortcut(k); save() })
        col.addView(ui.spaced(sc, 8))
        col.addView(ui.spaced(ui.button("Add a shortcut", primary = false) {
            prompt2("New shortcut", "shortcut (letters, no spaces)", "full text") { a, b ->
                if (a.any { it.isWhitespace() } || a.isEmpty()) toast("A shortcut is one word") else { dict.addShortcut(a, b); save() }
            }
        }, 8))

        col.addView(ui.overline("Custom spellings"))
        col.addView(ui.caption("Tell VaakBoard how you spell a word in Roman letters and what it should write: “abhi” → अभी."))
        val cs = ui.card(12)
        if (dict.allCustomTransliterations().isEmpty()) cs.addView(ui.caption("None yet. Picking a suggestion repeatedly also teaches VaakBoard."))
        for ((k, v) in dict.allCustomTransliterations().toSortedMap()) cs.addView(removableRow("$k  →  $v") { dict.removeCustomTransliteration(k); save() })
        col.addView(ui.spaced(cs, 8))
        col.addView(ui.spaced(ui.button("Add a custom spelling", primary = false) {
            prompt2("New custom spelling", "you type (Roman)", "VaakBoard writes") { a, b -> dict.addCustomTransliteration(a, b); save() }
        }, 8))

        val words = dict.allWords().sortedByDescending { it.second.lastUsed }
        col.addView(ui.overline("Your words (${words.size})"))
        val wc = ui.card(12)
        if (words.isEmpty()) wc.addView(ui.caption("Words you add, and words VaakBoard learns while you type (if learning is on), appear here."))
        for ((w, stat) in words.take(150)) wc.addView(removableRow(w + if (stat.explicit) "" else "  · learned") { dict.removeWord(w); save() })
        if (words.size > 150) wc.addView(ui.caption("…and ${words.size - 150} more. Export to see them all."))
        col.addView(ui.spaced(wc, 8))
    }

    private fun removableRow(label: String, onRemove: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = ui.dp(44)
        addView(ui.body(label), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(ui.text("Remove", 13f, ui.p.accent, bold = true).apply {
            gravity = Gravity.CENTER; minHeight = ui.dp(44); setPadding(ui.dp(12), 0, ui.dp(4), 0); isClickable = true
            setOnClickListener { onRemove() }; contentDescription = "Remove $label"
        })
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri: Uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        try {
            val dict = store.loadDictionary()
            when (requestCode) {
                REQ_EXPORT -> { contentResolver.openOutputStream(uri)?.use { it.write(dict.exportTsv().toByteArray(Charsets.UTF_8)) }; toast("Exported") }
                REQ_IMPORT -> {
                    val n = contentResolver.openInputStream(uri)?.use { dict.importTsv(String(it.readBytes(), Charsets.UTF_8)) } ?: 0
                    store.saveDictionary(dict, wait = true); store.markDictionaryDirty(); toast("Imported $n entries"); render()
                }
            }
        } catch (e: Exception) { toast("That didn't work — nothing was changed") }
    }

    // ---- help & about ---------------------------------------------------------------------------------------------------------

    private fun help(col: LinearLayout) {
        for ((q, a) in FAQ) {
            val card = ui.card(16)
            val answer = ui.caption(a).apply { visibility = View.GONE; setPadding(0, ui.dp(8), 0, 0) }
            card.addView(ui.text(q, 16f, bold = true).apply {
                minHeight = ui.dp(32); isClickable = true
                setOnClickListener { answer.visibility = if (answer.visibility == View.GONE) View.VISIBLE else View.GONE }
            })
            card.addView(answer)
            col.addView(ui.spaced(card, 10))
        }
        col.addView(ui.spaced(ui.navRow("Compatibility mode", "For apps where Hindi text flickers or jumps") { open(Page.TYPING) }, 16))
    }

    private fun about(col: LinearLayout) {
        val v = packageManager.getPackageInfo(packageName, 0).versionName
        col.addView(ui.body("Version $v"))
        col.addView(ui.spaced(ui.caption(ABOUT_TEXT), 12))
    }

    // ---- generated settings rows ---------------------------------------------------------------------------------------------

    private fun settingsList(col: LinearLayout, keys: List<String>, header: Boolean = false) {
        val card = ui.card(16)
        val items = keys.mapNotNull { k -> SettingsSchema.items.firstOrNull { it.key == k } }
        for ((i, item) in items.withIndex()) { if (i > 0) card.addView(ui.divider()); card.addView(row(item)) }
        col.addView(ui.spaced(card, 12))
    }

    private fun row(item: SettingItem): View {
        val map = settings.toMap()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        when (item.kind) {
            SettingKind.TOGGLE -> {
                val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = ui.dp(48) }
                val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                c.addView(ui.text(item.title, 16f, bold = true))
                if (item.summary.isNotEmpty()) c.addView(ui.caption(item.summary))
                line.addView(c, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                val sw = Switch(this).apply {
                    isChecked = map[item.key] == "true"; contentDescription = item.title
                    thumbTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ui.p.accent, ui.p.functionKey))
                    trackTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ui.peach, ui.p.divider))
                    setOnCheckedChangeListener { _, on -> put(item.key, on.toString()) }
                }
                line.addView(sw)
                line.isClickable = true; line.setOnClickListener { sw.toggle() }
                box.addView(line)
            }
            SettingKind.CHOICE -> {
                box.addView(ui.text(item.title, 16f, bold = true))
                if (item.summary.isNotEmpty()) box.addView(ui.caption(item.summary))
                val flow = FlowRow(this, ui.dp(8), ui.dp(8)).apply { setPadding(0, ui.dp(10), 0, ui.dp(4)) }
                if (item.key == "enabledModes") {
                    for (m in InputMode.displayOrder) flow.addView(ui.pill(m.nativeLabel, m in settings.enabledModes) {
                        val now = settings.enabledModes.let { if (m in it) it - m else it + m }
                        if (now.isEmpty()) toast("Keep at least one mode") else { put("enabledModes", InputMode.entries.filter { it in now }.joinToString(",") { it.name }); render(keepScroll = true) }
                    })
                } else for (choice in item.choices) flow.addView(ui.pill(choiceLabel(item.key, choice), map[item.key] == choice) {
                    put(item.key, choice); render(keepScroll = true)
                })
                box.addView(flow)
            }
            SettingKind.SLIDER -> {
                val value = map[item.key]?.toFloatOrNull() ?: item.min
                val label = ui.text("${item.title}: ${format(item.key, value)}", 16f, bold = true)
                box.addView(label)
                if (item.summary.isNotEmpty()) box.addView(ui.caption(item.summary))
                box.addView(SeekBar(this).apply {
                    max = 100; progress = ((value - item.min) / (item.max - item.min) * 100).toInt().coerceIn(0, 100)
                    progressTintList = android.content.res.ColorStateList.valueOf(ui.p.accent); thumbTintList = progressTintList
                    contentDescription = item.title; minimumHeight = ui.dp(44)
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(s: SeekBar, pr: Int, fromUser: Boolean) {
                            val v = item.min + (item.max - item.min) * pr / 100f
                            label.text = "${item.title}: ${format(item.key, v)}"
                            if (fromUser) put(item.key, if (item.key.endsWith("Ms") || item.key.endsWith("Minutes")) v.toInt().toString() else v.toString())
                        }
                        override fun onStartTrackingTouch(s: SeekBar) {}
                        override fun onStopTrackingTouch(s: SeekBar) {}
                    })
                })
            }
            SettingKind.ACTION -> box.addView(ui.button(item.title, primary = false) {})
        }
        return box
    }

    private fun choiceLabel(key: String, choice: String): String = when (key) {
        "theme" -> mapOf("SYSTEM" to "Follow system", "LIGHT" to "Ivory", "DARK" to "Umber", "OLED" to "OLED black", "HIGH_CONTRAST" to "High contrast")[choice]
        "defaultMode" -> InputMode.entries.firstOrNull { it.name == choice }?.nativeLabel
        "handMode" -> mapOf("BOTH" to "Both hands", "LEFT" to "Left hand", "RIGHT" to "Right hand")[choice]
        "autocorrect" -> mapOf("OFF" to "Off", "CONSERVATIVE" to "Conservative", "NORMAL" to "Normal")[choice]
        "haptics" -> mapOf("OFF" to "Off", "LIGHT" to "Light", "MEDIUM" to "Medium", "STRONG" to "Strong")[choice]
        else -> null
    } ?: choice.lowercase().replaceFirstChar { it.uppercase() }

    private fun format(key: String, v: Float) = when {
        key == "keyHeight" -> "${(v * 100).toInt()} %"
        key == "soundVolume" -> "${(v * 100).toInt()} %"
        key.endsWith("Ms") -> "${v.toInt()} ms"
        key.endsWith("Minutes") -> if (v >= 120) "${(v / 60).toInt()} h" else "${v.toInt()} min"
        else -> "%.2f".format(v)
    }

    private fun put(key: String, value: String) {
        val m = settings.toMap().toMutableMap(); m[key] = value
        settings = KeyboardSettings.fromMap(m)
        store.saveSettings(settings)
    }

    // ---- small helpers ---------------------------------------------------------------------------------------------------------

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun confirm(msg: String, ok: String, onOk: () -> Unit) = AlertDialog.Builder(this).setMessage(msg)
        .setPositiveButton(ok) { _, _ -> onOk() }.setNegativeButton("Cancel", null).show()
    private fun field(hint: String) = EditText(this).apply { this.hint = hint; setSingleLine() }
    private fun prompt(title: String, hint: String, ok: (String) -> Unit) {
        val input = field(hint)
        AlertDialog.Builder(this).setTitle(title).setView(wrap(input))
            .setPositiveButton("Add") { _, _ -> input.text.toString().trim().takeIf { it.isNotEmpty() }?.let(ok) }
            .setNegativeButton("Cancel", null).show()
    }
    private fun prompt2(title: String, hintA: String, hintB: String, ok: (String, String) -> Unit) {
        val a = field(hintA); val b = field(hintB)
        AlertDialog.Builder(this).setTitle(title).setView(wrap(a, b))
            .setPositiveButton("Add") { _, _ ->
                val x = a.text.toString().trim(); val y = b.text.toString().trim()
                if (x.isNotEmpty() && y.isNotEmpty()) ok(x, y)
            }.setNegativeButton("Cancel", null).show()
    }
    private fun wrap(vararg v: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0); v.forEach { addView(it) }
    }

    companion object {
        private const val REQ_EXPORT = 1
        private const val REQ_IMPORT = 2

        private val HINTS = mapOf(
            InputMode.HINDI to "namaste mitra · aaj mausam accha hai",
            InputMode.SANSKRIT to "dharmakshetre kurukshetre",
            InputMode.ENGLISH to "Plain English, untouched",
            InputMode.IAST to "samskrtam · krishna",
            InputMode.DEVANAGARI to "Type Devanagari to see its IAST reading",
        )

        /** Exactly what each mode does — the same text appears in the preview and on the Languages page. */
        val MODE_NOTES = mapOf(
            InputMode.HINDI to "Roman letters become Hindi as you type: final -a is long (mera → मेरा), verbs drop the inner vowel (karna → करना), nasal endings work (hain → हैं). English words stay English.",
            InputMode.SANSKRIT to "Strict Sanskrit spelling: a final consonant keeps its virama (vidyām → विद्याम्), final h after a vowel is visarga (ramah → रमः), r between consonants is ṛ (krta → कृत). IAST is accepted in the same word. Typing two words offers their sandhi join (namah te → नमस्ते).",
            InputMode.ENGLISH to "An ordinary English keyboard: no transliteration, conservative autocorrect, capital at sentence start.",
            InputMode.IAST to "Writes scholarly Roman transliteration instead of Devanagari: samskrtam → saṃskṛtam. Diacritics you type yourself are kept exactly.",
            InputMode.DEVANAGARI to "The standard InScript Devanagari layout: each key types a Devanagari letter directly. The preview shows how Devanagari reads in IAST.",
        )

        private val FAQ = listOf(
            "VaakBoard doesn't appear when I type" to "Open VaakBoard and complete both steps on the home screen: Android needs the keyboard enabled AND selected. If it is selected and still missing, the app you are in may be forcing its own keyboard (some banking and game apps do).",
            "Why does Android warn that the keyboard may collect what I type?" to "Android shows this warning for every keyboard that is not built in. VaakBoard declares no internet permission, so Android itself prevents it from sending anything. The Privacy page shows this, checked live.",
            "A Hindi word came out wrong" to "Tap the right spelling in the suggestion chips — VaakBoard remembers your pick. Or add a custom spelling on the Dictionary page. Backspace right after a word reopens it.",
            "I want an English word inside Hindi" to "Just type it: VaakBoard keeps clearly English words in English. If it guessed wrong, tap the Latin chip in the suggestions or press Backspace right after the word to flip it.",
            "Text flickers or jumps in one app" to "Some apps handle in-progress words badly. Turn on Compatibility mode (Typing & suggestions); it writes finished text only.",
            "How do I type ā, ṣ, ṃ…?" to "Hold a Latin key: holding a gives ā, s gives ś and ṣ, and so on. Scholar mode adds a full IAST layer and Vedic marks.",
            "Voice typing says Sanskrit is not available" to "Most speech services do not offer Sanskrit yet. VaakBoard then dictates in Hindi, tells you so, and snaps recognised words to known Sanskrit spellings.",
            "Can VaakBoard join Sanskrit words (sandhi)?" to "Yes, in संस्कृतम् mode. Type two words with a space — namah te, rama ishvara — and while you type the second word the joined form (नमस्ते, रामेश्वर) appears among the suggestions. Tap it to replace both words. Vowel, visarga and the common consonant sandhis are covered; where no standard rule applies, nothing is offered.",
            "How do I move the cursor precisely?" to "Slide your thumb along the space bar: the cursor follows, one written syllable at a time. Slide left on Backspace to delete whole words.",
            "How do I switch language quickly?" to "Tap a language pill above the keys when nothing is being suggested, tap the language key, or slide on it.",
        )

        private const val ABOUT_TEXT = "VaakBoard is a keyboard for writing Hindi, Sanskrit and English naturally, with first-class IAST.\n\n" +
            "No network access, no analytics. Your personal dictionary stays in this app's private storage and is excluded from backups.\n\n" +
            "Licensed under Apache-2.0. Word lists: seed vocabularies written for this project; an English list (ISC, popular-english-words); Hindi frequencies from FrequencyWords / OpenSubtitles 2018 (CC-BY-SA-4.0, by Hermit Dave). See NOTICE in the source repository. Devanagari text is rendered by your phone's fonts."
    }
}
