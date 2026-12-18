package app.vaakboard

import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.WindowInsets
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.Toast
import app.vaakboard.core.autocorrect.AutoCorrector
import app.vaakboard.core.gesture.GestureConfig
import app.vaakboard.core.gesture.GestureOutput
import app.vaakboard.core.gesture.ShiftState
import app.vaakboard.core.layout.*
import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.predict.PredictionEngine
import app.vaakboard.core.privacy.Diagnostics
import app.vaakboard.core.privacy.FieldKind
import app.vaakboard.core.privacy.FieldKindMapper
import app.vaakboard.core.privacy.FieldPolicy
import app.vaakboard.core.session.*
import app.vaakboard.core.settings.KeyboardSettings
import app.vaakboard.core.symbols.ClipboardHistory
import app.vaakboard.core.symbols.RecentList
import app.vaakboard.core.symbols.VoicePlanner
import app.vaakboard.core.symbols.VoicePostProcessor
import app.vaakboard.core.theme.Themes
import app.vaakboard.core.theme.ThemeChoice
import app.vaakboard.core.translit.TextConverter
import app.vaakboard.core.translit.TransliterationEngine

/**
 * The thin platform shell: owns the window, forwards gestures from [KeyboardView] to the core [InputSession], and maps
 * Android lifecycle callbacks (field focus, cursor moves, hide) to core calls. Typing logic lives in :core.
 */
class VaakBoardService : InputMethodService(), KeyboardView.Listener, PickerPanel.Listener {

    private lateinit var store: Store
    private lateinit var settings: KeyboardSettings
    private lateinit var user: UserDictionary
    private lateinit var session: InputSession
    private lateinit var keyboard: KeyboardView
    private lateinit var picker: PickerPanel
    private lateinit var root: FrameLayout
    private lateinit var feedback: Feedback
    private val diagnostics = Diagnostics()
    private val shift = ShiftState()
    private val clipboard = ClipboardHistory()
    private val emojiRecents = RecentList()
    private val symbolRecents = RecentList()

    private var layer = Layer.ALPHA
    private var panel = Panel.NONE
    private var fieldCtx = FieldLayoutContext()
    private var currentInfo: EditorInfo? = null
    private var lastFieldKind: FieldKind? = null
    private var layoutHeightPx = 0
    private var clipListener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private var pasteFull: String? = null
    private var viewWidthDp = 0f
    private val ui = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        settings = store.loadSettings()
        user = store.loadDictionary()
        emojiRecents.load(store.recents("emoji")); symbolRecents.load(store.recents("symbols"))
        clipboard.loadPinned(store.pinnedClips(), System.currentTimeMillis())
        buildSession()
        warmUp()
        VoiceBridge.onResult = { insertPendingVoice() }
        updateClipboardListener()
    }

    private fun buildSession() {
        val editor = AndroidEditor({ currentInputConnection }, { currentInfo })
        val gateway: EditorGateway = if (settings.compatibilityMode) CompatEditor(editor) else editor
        val engine = TransliterationEngine(user = user)
        Lexicons.bundled.nonBlocking = true
        val predictor = PredictionEngine.bundled(user).also { it.nonBlocking = true }
        background { predictor.preload() }                 // corpora and n-grams build off the main thread, for every rebuilt session
        session = InputSession(
            gateway, engine, predictor, AutoCorrector(user = user), user,
            settings.toSession(SessionSettings()), diagnostics,
        ).also { it.autoCapitalize = settings.autoCapitalize; it.learnFromTyping = settings.learnFromTyping }
    }

    /**
     * The dictionaries are read and indexed on first use, which would stall the first keystroke. Start that work now, on
     * background threads (one per dictionary, below normal priority), so it is usually finished before the person types.
     */
    private fun warmUp() {
        // The main thread never waits for a dictionary: until a group is loaded it reads as empty (rules still transliterate),
        // and prediction stays quiet. Waiting here was an ANR on slow phones (PRODUCT_AUDIT §6).
        Lexicons.bundled.nonBlocking = true
        val started = SystemClock.uptimeMillis()
        val remaining = java.util.concurrent.atomic.AtomicInteger(Lexicons.bundled.preloadJobs().size)
        for (job in Lexicons.bundled.preloadJobs()) background {
            job()
            // timing only — never text: lets a slow device be diagnosed with `adb logcat -s VaakBoard`
            if (remaining.decrementAndGet() == 0) android.util.Log.i("VaakBoard", "dictionaries ready in ${SystemClock.uptimeMillis() - started} ms")
        }
    }

    private fun background(job: () -> Unit) = Thread {
        try { job() } catch (_: Throwable) { /* the engines load again, and degrade, on first use */ }
    }.apply { isDaemon = true; name = "vaakboard-warmup"; priority = Thread.NORM_PRIORITY - 1 }.start()

    override fun onCreateInputView(): View {
        viewWidthDp = 0f                                  // a rotated or resized window re-measures; never reuse the old orientation's width
        keyboard = KeyboardView(this).also { it.listener = this }
        picker = PickerPanel(this).also { it.listener = this; it.visibility = View.GONE }
        feedback = Feedback(keyboard)
        root = FrameLayout(this).apply {
            addView(keyboard, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
            addView(picker)
            // Draw the keyboard all the way to the bottom edge: pad by the navigation-bar inset and paint that padding
            // in the keyboard's own colour, so there is no gap or contrasting bar under the keys.
            setOnApplyWindowInsetsListener { v, insets ->
                val (l, b, r) = if (Build.VERSION.SDK_INT >= 30) {
                    val i = insets.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout())
                    Triple(i.left, i.bottom, i.right)
                } else {
                    @Suppress("DEPRECATION") Triple(insets.systemWindowInsetLeft, insets.systemWindowInsetBottom, insets.systemWindowInsetRight)
                }
                v.setPadding(l, 0, r, b)
                insets
            }
        }
        applySettings()
        return root
    }

    /** No full-screen extract UI in landscape: the user should keep seeing the text they are writing. */
    override fun onEvaluateFullscreenMode() = false

    // ---- lifecycle ------------------------------------------------------------------------------------------------------

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        currentInfo = attribute
        val kind = attribute?.let { FieldKindMapper.fieldKind(it.inputType, it.imeOptions) } ?: FieldKind.NO_SUGGESTIONS
        session.fieldKind = kind
        session.incognito = attribute?.let { FieldKindMapper.isIncognito(it.imeOptions) } ?: false
        fieldCtx = FieldLayoutContext(kind, attribute?.let { FieldKindMapper.enterAction(it.imeOptions) } ?: app.vaakboard.core.privacy.EnterAction.RETURN, settings.scholarMode, hintsFor(kind))
        // The system restarts input in the same field often (WebViews, rotation, password reveal). That must not throw away
        // the layer, the open panel or the shift state the person just chose.
        val sameKind = restarting && kind == lastFieldKind
        if (!sameKind) {
            layer = if (kind == FieldKind.NUMBER || kind == FieldKind.PHONE) Layer.NUMBERS else defaultLayer()
            panel = Panel.NONE
            shift.reset()
        }
        lastFieldKind = kind
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        reloadIfChangedElsewhere()
        if (store.tipsShown < TIPS.size * 3) store.tipsShown = store.tipsShown + 1
        applyTheme()
        pullCurrentClip()
        refreshLayout()
        ui.postDelayed({ insertPendingVoice() }, 250)         // dictation that finished while the editor was away
    }

    /** Settings (and dictionary erase/import) happen in another activity of the same process: pick up the changes here. */
    private fun reloadIfChangedElsewhere() {
        val s = store.loadSettings()
        val dictChanged = store.consumeDictionaryDirty()
        if (s != settings || dictChanged) {
            val rebuild = dictChanged || s.compatibilityMode != settings.compatibilityMode
            settings = s
            if (dictChanged) user = store.loadDictionary()
            if (rebuild) buildSession()
            applySettings()
        }
    }

    override fun onFinishInput() {
        session.flush()
        store.saveDictionary(user)
        store.saveRecents("emoji", emojiRecents.all()); store.saveRecents("symbols", symbolRecents.all())
        super.onFinishInput()
    }

    override fun onUpdateSelection(oSS: Int, oSE: Int, nSS: Int, nSE: Int, cS: Int, cE: Int) {
        super.onUpdateSelection(oSS, oSE, nSS, nSE, cS, cE)
        // Our own edits also arrive here; the session decides whether this one is the person moving the cursor.
        session.onHostSelectionUpdate(nSS, nSE, cS, cE)
        refreshStrip()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::keyboard.isInitialized) { applyTheme(); refreshLayout() }     // light/dark and orientation can both change here
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        session.flush(); store.saveDictionary(user, wait = true)
        removeClipboardListener()
        VoiceBridge.onResult = null
        super.onDestroy()
    }

    // ---- hardware keyboard ---------------------------------------------------------------------------------------------

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return super.onKeyDown(keyCode, event)
        when (keyCode) {
            KeyEvent.KEYCODE_DEL -> { session.onBackspace(); refreshStrip(); return true }
            KeyEvent.KEYCODE_SPACE -> { session.onSpace(); refreshStrip(); return true }
            KeyEvent.KEYCODE_ENTER -> { session.onEnter(); refreshStrip(); return true }
        }
        val u = event.unicodeChar
        if (u != 0 && u and KeyCharacterMapCombining == 0 && event.isPrintingKey) {
            session.onChar(u.toChar()); refreshStrip(); return true
        }
        return super.onKeyDown(keyCode, event)
    }

    // ---- gestures from the view ------------------------------------------------------------------------------------------

    private var downFeedbackGiven = false
    override fun onKeyDown(key: KeyDef) { feedback.key(key.action); downFeedbackGiven = true }

    override fun modeLabels(): List<String> = enabledModes().map { it.nativeLabel }

    override fun onModePill(index: Int) { feedback.key(null); enabledModes().getOrNull(index)?.let { setMode(it) } }

    override fun onOutputs(outputs: List<GestureOutput>) {
        for (o in outputs) when (o) {
            is GestureOutput.Press -> { if (downFeedbackGiven) downFeedbackGiven = false else feedback.key(o.action); press(o.action) }
            is GestureOutput.CursorMove -> if (settings.spaceCursorSwipe) { session.moveCursor(o.delta); feedback.longPress() }
            is GestureOutput.DeleteWord -> { session.onDeleteWord(); feedback.key(KeyAction.Backspace) }
            is GestureOutput.ModeStep -> stepMode(o.direction)
            is GestureOutput.ModeChosen -> setMode(enabledModes().getOrNull(o.index) ?: session.settings.mode)
            else -> {}
        }
        refreshStrip()
    }

    override fun onViewWidth(widthDp: Float) {
        if (kotlin.math.abs(widthDp - viewWidthDp) > 1f) { viewWidthDp = widthDp; refreshLayout() }   // responsive to the real window width
    }

    override fun onStripPick(item: StripItem) {
        feedback.key(null)
        val full = pasteFull
        if (item.text.startsWith(PASTE_PREFIX) && full != null) session.insert(full) else session.pick(item)
        refreshStrip()
    }

    private fun press(a: KeyAction) {
        when (a) {
            is KeyAction.Text -> {
                a.text.forEach { session.onChar(it) }
                if (a.text.length == 1 && !a.text[0].isLetterOrDigit()) symbolRecents.use(a.text)
                if (a.text.any { it.isLetter() }) {
                    val wasOnce = shift.mode == ShiftState.Mode.ONCE
                    shift.charTyped()
                    if (wasOnce) refreshLayout()
                }
            }
            is KeyAction.Space -> session.onSpace()
            is KeyAction.Backspace -> session.onBackspace()
            is KeyAction.Enter -> session.onEnter()
            is KeyAction.Shift -> { shift.tap(SystemClock.uptimeMillis()); refreshLayout() }
            is KeyAction.GoLayer -> { layer = a.layer; refreshLayout() }
            is KeyAction.GoPanel -> showPanel(a.panel)
            is KeyAction.ModeSwitch -> stepMode(1)
            is KeyAction.Voice -> startVoice()
            is KeyAction.DismissKeyboard -> requestHideSelf(0)
            is KeyAction.NextKeyboard -> {}                       // Android has the system switcher; this key is iOS-only
        }
    }

    // ---- modes -------------------------------------------------------------------------------------------------------------

    private fun enabledModes(): List<InputMode> =
        InputMode.displayOrder.filter { it in settings.enabledModes }.ifEmpty { listOf(InputMode.HINDI) }

    private fun stepMode(dir: Int) {
        val modes = enabledModes(); val i = modes.indexOf(session.settings.mode).let { if (it < 0) 0 else it }
        setMode(modes[(i + dir + modes.size) % modes.size])
    }

    private fun setMode(m: InputMode) {
        session.setMode(m)
        layer = defaultLayer(); shift.reset()
        refreshLayout()
    }

    /** Devanagari hints on keys only where the keys can type Devanagari (not in e-mail, URL, password or number fields). */
    private fun hintsFor(kind: FieldKind) = settings.devanagariHints && FieldPolicy.of(kind, false).transliterate

    private fun defaultLayer() = if (session.settings.mode == InputMode.DEVANAGARI) Layer.INSCRIPT else Layer.ALPHA

    // ---- layout & theme -------------------------------------------------------------------------------------------------------

    private fun applySettings() {
        feedback.settings = settings
        keyboard.keyPreview = settings.keyPreview
        keyboard.gestureConfig = GestureConfig(longPressMs = settings.longPressMs.toLong())
        applyTheme()
        session.settings.apply {
            autocorrect = settings.autocorrect; predictions = settings.predictions; mixedLanguage = settings.mixedLanguage
            smartDanda = settings.smartDanda; devanagariDigits = settings.devanagariDigits
        }
        session.autoCapitalize = settings.autoCapitalize
        session.learnFromTyping = settings.learnFromTyping
        fieldCtx = fieldCtx.copy(scholar = settings.scholarMode, devanagariHints = hintsFor(fieldCtx.field))
        clipboard.enabled = settings.clipboardHistory; clipboard.ttlMs = settings.clipboardMinutes * 60_000L
    }

    /** Follows the system light/dark setting live when the theme is "system". */
    private fun applyTheme() {
        if (!::keyboard.isInitialized) return
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val palette = Themes.resolve(settings.theme, dark)
        if (palette !== keyboard.palette) keyboard.palette = palette
        root.setBackgroundColor(palette.background)
        styleNavigationBar()
    }

    private fun refreshLayout() {
        if (!::keyboard.isInitialized) return
        val dm = resources.displayMetrics
        val widthDp = if (viewWidthDp > 0f) viewWidthDp else dm.widthPixels / dm.density
        val metrics = DeviceMetrics(
            widthDp = widthDp, heightDp = dm.heightPixels / dm.density,
            fontScale = resources.configuration.fontScale,
        )
        val shown = if (shift.isUpper) true else false
        val effectiveLayer = if (layer == Layer.ALPHA && session.settings.mode == InputMode.DEVANAGARI) Layer.INSCRIPT else layer
        val def = Layouts.forState(session.settings.mode, effectiveLayer, shown, settings.numberRow, fieldCtx)
        val computed = LayoutEngine.compute(def, metrics, settings.toLayoutPrefs())
        keyboard.shiftMode = when (shift.mode) { ShiftState.Mode.OFF -> 0; ShiftState.Mode.ONCE -> 1; ShiftState.Mode.LOCK -> 2 }
        keyboard.layout = computed
        layoutHeightPx = (computed.heightDp * dm.density).toInt()
        if (panel != Panel.NONE) showPanel(panel) else { keyboard.visibility = View.VISIBLE; picker.visibility = View.GONE }
        refreshStrip()
    }

    private fun refreshStrip() {
        if (!::keyboard.isInitialized) return
        var items = session.strip(12)
        pasteFull = null
        if (items.isEmpty() && settings.clipboardHistory && FieldPolicy.of(session.fieldKind, session.incognito).captureClipboard) {
            // a just-copied piece of text is offered as a one-tap paste chip
            clipboard.visible(System.currentTimeMillis()).firstOrNull { System.currentTimeMillis() - it.addedAt < PASTE_CHIP_MS }?.let {
                pasteFull = it.text
                items = listOf(StripItem(PASTE_PREFIX + it.text.replace('\n', ' ').take(24) + if (it.text.length > 24) "…" else "", StripKind.PREDICTION))
            }
        }
        keyboard.strip = items
        val modes = enabledModes()
        // pills only where switching language means something: not in password, e-mail, URL or number fields
        keyboard.modePills = if (FieldPolicy.of(session.fieldKind, session.incognito).transliterate) modes.map { it.nativeLabel } else emptyList()
        keyboard.activePill = modes.indexOf(session.settings.mode)
        // The idle strip shows the language pills. Discovery tips appear only where there are no pills to show.
        // (no tips in phone, e-mail, URL, number or password fields: language tips mean nothing there)
        keyboard.tip = if (keyboard.strip.isEmpty() && keyboard.modePills.size < 2 && modes.size >= 2 && FieldPolicy.of(session.fieldKind, session.incognito).transliterate &&
            settings.predictions && store.tipsShown < TIPS.size * 3) TIPS[(store.tipsShown / 3) % TIPS.size] else null
    }

    private fun showPanel(p: Panel) {
        panel = p
        try {
            picker.show(p, keyboard.palette, layoutHeightPx, emojiRecents, symbolRecents, clipboard, System.currentTimeMillis())
            keyboard.visibility = View.INVISIBLE
            picker.visibility = View.VISIBLE
        } catch (e: Exception) {
            // A broken panel must never take the keyboard down with it.
            panel = Panel.NONE; picker.visibility = View.GONE; keyboard.visibility = View.VISIBLE
            Toast.makeText(this, "Couldn't open that panel", Toast.LENGTH_SHORT).show()
        }
    }

    private fun closePanel() { panel = Panel.NONE; picker.visibility = View.GONE; keyboard.visibility = View.VISIBLE; refreshLayout() }

    // ---- picker callbacks ---------------------------------------------------------------------------------------------------------

    override fun onInsert(text: String) {
        session.insert(text)
        (if (panel == Panel.EMOJI) emojiRecents else symbolRecents).use(text)
        feedback.key(null)
    }
    override fun onBackspace() { session.onBackspace() }
    override fun onEditAction(id: Int) { currentInputConnection?.performContextMenuAction(id); if (id == android.R.id.paste) closePanel() }
    override fun onClose() = closePanel()
    override fun onSwitchPanel(panel: Panel) = showPanel(panel)
    override fun onPaste(text: String) { session.insert(text); closePanel() }
    override fun onPin(text: String, pinned: Boolean) {
        clipboard.pin(text, pinned); store.savePinnedClips(clipboard.pinnedTexts())
        showPanel(Panel.CLIPBOARD)
    }

    // ---- clipboard capture (opt-in, never from sensitive fields or clips) ------------------------------------------------------------

    private fun updateClipboardListener() {
        removeClipboardListener()
        if (!settings.clipboardHistory) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val l = ClipboardManager.OnPrimaryClipChangedListener { captureClip(cm) }
        cm.addPrimaryClipChangedListener(l); clipListener = l
    }

    private fun captureClip(cm: ClipboardManager) {
        try {
            val clip = cm.primaryClip ?: return
            if (clip.itemCount == 0) return
            val sensitive = clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
            val allowed = FieldPolicy.of(session.fieldKind, session.incognito).captureClipboard
            clipboard.add(clip.getItemAt(0).coerceToText(this).toString(), System.currentTimeMillis(), sensitive || !allowed)
            refreshStrip()
        } catch (_: Exception) { /* reading the clipboard can be refused; typing must not care */ }
    }

    /** Catch up on anything copied while another app had focus. */
    private fun pullCurrentClip() { if (settings.clipboardHistory) captureClip(getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager) }

    private fun removeClipboardListener() {
        clipListener?.let { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).removePrimaryClipChangedListener(it) }
        clipListener = null
    }

    // ---- voice ---------------------------------------------------------------------------------------------------------------------------

    /** Languages the device's recogniser reports. Empty = unknown, and the planner then never assumes Sanskrit exists. */
    private var voiceLocales: Set<String> = emptySet()

    private fun queryVoiceLanguages() {
        try {
            sendOrderedBroadcast(android.speech.RecognizerIntent.getVoiceDetailsIntent(this), null, object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    getResultExtras(false)?.getStringArrayList(android.speech.RecognizerIntent.EXTRA_SUPPORTED_LANGUAGES)?.let { voiceLocales = it.toSet() }
                }
            }, null, android.app.Activity.RESULT_OK, null, null)
        } catch (_: Exception) { /* unknown stays unknown */ }
    }

    private fun startVoice() {
        if (voiceLocales.isEmpty()) queryVoiceLanguages()
        val plan = VoicePlanner.plan(session.settings.mode, voiceLocales)
        plan.notice?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        startActivity(Intent(this, VoiceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(VoiceActivity.EXTRA_LOCALE, plan.localeTag))
    }

    /** Insert dictation once the editor is back. Held (not dropped) while there is no live input connection. */
    private fun insertPendingVoice() {
        if (VoiceBridge.pending == null) return
        if (currentInputConnection == null || !isInputViewShown) return        // try again when the field regains focus
        val raw = VoiceBridge.take() ?: return
        val text = VoicePostProcessor(user = user).process(raw, session.settings.mode)
        session.insert("$text ")
        refreshStrip()
    }

    /** The system bar under the keys takes the keyboard's colour (and light/dark icons) so the keyboard reaches the screen edge. */
    private fun styleNavigationBar() {
        val w = window?.window ?: return
        try {
            w.navigationBarColor = keyboard.palette.background
            if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
            val light = keyboard.palette === Themes.light
            if (Build.VERSION.SDK_INT >= 30) {
                w.insetsController?.setSystemBarsAppearance(
                    if (light) android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS else 0,
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                )
            }
        } catch (_: Exception) { /* cosmetic only */ }
    }

    companion object {
        private const val KeyCharacterMapCombining = 0x80000000.toInt()
        private const val PASTE_PREFIX = "📋 "
        private const val PASTE_CHIP_MS = 3 * 60_000L
        /** One-line discovery hints shown (a few times each) when the suggestion strip would otherwise be empty. */
        private val TIPS = listOf(
            "Try: namaste mera naam abhishek hai",
            "Hold a key for ā ī ū ṛ ś ṣ ṃ ḥ",
            "Slide on the space bar to move the cursor",
            "Slide on the language key to switch quickly",
        )
    }
}
