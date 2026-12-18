package app.vaakboard.core.ui

import app.vaakboard.core.autocorrect.AutoCorrector
import app.vaakboard.core.gesture.GestureConfig
import app.vaakboard.core.gesture.GestureOutput
import app.vaakboard.core.gesture.KeyGestureController
import app.vaakboard.core.gesture.ShiftState
import app.vaakboard.core.layout.*
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.predict.PredictionEngine
import app.vaakboard.core.privacy.EnterAction
import app.vaakboard.core.privacy.FieldKind
import app.vaakboard.core.session.*
import app.vaakboard.core.settings.KeyboardSettings
import app.vaakboard.core.symbols.Emoji
import app.vaakboard.core.symbols.RecentList
import app.vaakboard.core.symbols.SymbolSets
import app.vaakboard.core.theme.Palette
import app.vaakboard.core.theme.ThemeChoice
import app.vaakboard.core.theme.Themes
import app.vaakboard.core.translit.TransliterationEngine

/** Plain, Swift-friendly view of one key. Coordinates are in points (dp), relative to the keyboard view. */
class KeyVM(
    val id: String, val label: String, val subHint: String?, val hint: String?, val style: Int,
    val a11y: String, val iconId: String?, val x: Float, val y: Float, val w: Float, val h: Float,
)

class ChipVM(val text: String, val isDefault: Boolean)
class PopupVM(val items: List<String>, val selected: Int, val x: Float, val y: Float, val w: Float, val h: Float, val itemWidth: Float)
class PanelItemVM(val text: String, val isHeader: Boolean)
class PanelPageVM(val title: String, val items: List<PanelItemVM>)

/** Implemented by the platform shell (Swift on iOS). */
interface KeyboardHost {
    fun redraw()
    fun advanceToNextKeyboard()
    fun feedback()
    fun dismiss()
}

/** Swift cannot use Kotlin default arguments, so shells create the controller through this. */
object KeyboardFactory {
    fun create(editor: EditorGateway, host: KeyboardHost, globe: Boolean, compatibleEditor: Boolean): KeyboardController =
        KeyboardController(editor, host, KeyboardSettings(), UserDictionary(), compatibleEditor, globe)
}

/**
 * Everything a keyboard shell needs, behind a small surface that Swift (or any UI toolkit) can call: viewport in,
 * touches in, drawable state out. It owns the [InputSession], layer/shift state, mode switching, panels and gesture
 * routing, so a platform shell only draws and forwards events. Unit-tested end to end on the JVM.
 */
class KeyboardController(
    editor: EditorGateway,
    private val host: KeyboardHost,
    initialSettings: KeyboardSettings = KeyboardSettings(),
    val user: UserDictionary = UserDictionary(),
    /** iOS has no composing region in the text proxy: rewrite text with delete+commit. */
    compatibleEditor: Boolean = false,
    private val showGlobe: Boolean = false,
) {
    var settings: KeyboardSettings = initialSettings
        private set
    val session: InputSession
    private val shift = ShiftState()
    private var layer = Layer.ALPHA
    private var fieldCtx = FieldLayoutContext(globe = showGlobe, scholar = initialSettings.scholarMode, devanagariHints = initialSettings.devanagariHints)
    private var widthPt = 0f
    private var heightLimitPt = 0f
    private var dark = false
    private var computed: ComputedLayout? = null
    private val controllers = HashMap<Int, KeyGestureController>()
    private val emojiRecents = RecentList()
    private val symbolRecents = RecentList()

    // ---- drawable state (read by the shell) ----------------------------------------------------------------------------
    var keys: List<KeyVM> = emptyList(); private set
    var strip: List<ChipVM> = emptyList(); private set
    var preview: KeyVM? = null; private set
    var popup: PopupVM? = null; private set
    var pressedIds: Set<String> = emptySet(); private set
    var palette: Palette = Themes.light; private set
    var heightPt: Float = 0f; private set
    var stripHeightPt: Float = 0f; private set
    var panel: String = "none"; private set
    var shiftMode: Int = 0; private set
    var modeLabel: String = ""; private set
    var tip: String? = null; private set
    private var stripItems: List<StripItem> = emptyList()

    init {
        val engine = TransliterationEngine(user = user)
        val gateway = if (compatibleEditor) CompatEditor(editor) else editor
        session = InputSession(gateway, engine, PredictionEngine.bundled(user), AutoCorrector(user = user), user, initialSettings.toSession(SessionSettings())).also { it.learnFromTyping = initialSettings.learnFromTyping }
        session.autoCapitalize = initialSettings.autoCapitalize
        layer = defaultLayer()
    }

    // ---- environment -------------------------------------------------------------------------------------------------------

    fun setViewport(widthPt: Float, screenHeightPt: Float, darkMode: Boolean) {
        this.widthPt = widthPt; this.heightLimitPt = screenHeightPt; this.dark = darkMode
        palette = Themes.resolve(settings.theme, darkMode)
        refreshLayout()
    }

    fun applySettings(s: KeyboardSettings) {
        settings = s
        session.settings.apply {
            autocorrect = s.autocorrect; predictions = s.predictions; mixedLanguage = s.mixedLanguage
            smartDanda = s.smartDanda; devanagariDigits = s.devanagariDigits
        }
        session.autoCapitalize = s.autoCapitalize
        fieldCtx = fieldCtx.copy(scholar = s.scholarMode, devanagariHints = s.devanagariHints)
        palette = Themes.resolve(s.theme, dark)
        refreshLayout()
    }

    /** @param fieldKindOrdinal ordinal of [FieldKind]; @param enterOrdinal ordinal of [EnterAction]. */
    fun setField(fieldKindOrdinal: Int, enterOrdinal: Int, incognito: Boolean) {
        val kind = FieldKind.entries.getOrElse(fieldKindOrdinal) { FieldKind.TEXT }
        val enter = EnterAction.entries.getOrElse(enterOrdinal) { EnterAction.RETURN }
        session.fieldKind = kind
        session.incognito = incognito
        fieldCtx = fieldCtx.copy(field = kind, enter = enter)
        layer = if (kind == FieldKind.NUMBER || kind == FieldKind.PHONE) Layer.NUMBERS else defaultLayer()
        panel = "none"; shift.reset()
        refreshLayout()
    }

    /** Same as [setField] but by name ("TEXT", "PASSWORD", "EMAIL", "URL", "NUMBER", "PHONE", "SEARCH", "MULTILINE", "NO_SUGGESTIONS"; enter: "RETURN", "GO", "SEARCH", "SEND", "NEXT", "DONE"). */
    fun setFieldNamed(kind: String, enter: String, incognito: Boolean) =
        setField(FieldKind.entries.firstOrNull { it.name == kind }?.ordinal ?: 0, EnterAction.entries.firstOrNull { it.name == enter }?.ordinal ?: 0, incognito)

    /** False when the text field no longer ends with what we are composing, i.e. something else changed it. */
    fun isConsistent(textBefore: String): Boolean = !session.isComposing || textBefore.endsWith(session.composingText)

    fun loadDictionary(tsv: String) { user.importTsv(tsv) }
    fun dictionaryTsv(): String = user.exportTsv(true)

    /** The user moved the cursor or the host changed the text under us. */
    fun onExternalChange() { session.onExternalCursorMove(); refreshStrip(); host.redraw() }

    fun flush() { session.flush() }

    // ---- touches --------------------------------------------------------------------------------------------------------------

    fun pointerDown(id: Int, x: Float, y: Float, timeMs: Long) {
        nowHint = timeMs
        val lay = computed ?: return
        val c = KeyGestureController({ computed!! }, { enabledModes().map { it.nativeLabel } }, GestureConfig(longPressMs = settings.longPressMs.toLong()))
        controllers[id] = c
        LayoutEngine.hitTest(lay, x, y)?.let { pressedIds = pressedIds + it.def.id }
        handle(c.down(x, y, timeMs))
    }

    fun pointerMove(id: Int, x: Float, y: Float, timeMs: Long) {
        val c = controllers[id] ?: return
        val lay = computed ?: return
        LayoutEngine.hitTest(lay, x, y)?.let { pressedIds = setOf(it.def.id) }
        handle(c.move(x, y, timeMs))
    }

    fun pointerUp(id: Int, x: Float, y: Float, timeMs: Long) {
        nowHint = timeMs
        val c = controllers.remove(id) ?: return
        handle(c.up(x, y, timeMs))
        pressedIds = emptySet()
        host.redraw()
    }

    fun pointerCancel(id: Int) {
        controllers.remove(id)?.let { handle(it.cancel()) }
        pressedIds = emptySet(); host.redraw()
    }

    /** Drive long-press and key repeat. Returns ms until the next call is needed, or -1 if nothing is pending. */
    fun tick(nowMs: Long): Long {
        var next = Long.MAX_VALUE
        for (c in controllers.values.toList()) {
            handle(c.tick(nowMs))
            c.nextWakeupMs()?.let { next = minOf(next, it) }
        }
        return if (next == Long.MAX_VALUE) -1 else maxOf(8L, next - nowMs)
    }

    fun pickSuggestion(index: Int) {
        stripItems.getOrNull(index)?.let { session.pick(it); refreshStrip(); host.redraw() }
    }

    fun editorChanged() { refreshStrip(); host.redraw() }

    // ---- panels --------------------------------------------------------------------------------------------------------------------

    fun panelPages(): List<PanelPageVM> = when (panel) {
        "emoji" -> (if (emojiRecents.all().isNotEmpty()) listOf(PanelPageVM("🕘", listOf(PanelItemVM("Recent", true)) + emojiRecents.all().map { PanelItemVM(it, false) })) else emptyList()) +
            Emoji.categories.map { g -> PanelPageVM(emojiTab(g.title), g.items.map { PanelItemVM(it, false) }) }
        "symbols" -> (if (symbolRecents.all().isNotEmpty()) listOf(PanelPageVM("🕘", listOf(PanelItemVM("Recent", true)) + symbolRecents.all().map { PanelItemVM(it, false) })) else emptyList()) +
            SymbolSets.all.map { c -> PanelPageVM(c.title, c.groups.flatMap { g -> listOf(PanelItemVM(g.title, true)) + g.items.map { PanelItemVM(it, false) } }) }
        else -> emptyList()
    }

    fun openPanel(name: String) { panel = name; refreshStrip(); host.redraw() }
    fun closePanel() { panel = "none"; refreshLayout() }
    fun panelInsert(text: String) {
        session.insert(text)
        (if (panel == "emoji") emojiRecents else symbolRecents).use(text)
        host.feedback(); host.redraw()
    }
    fun panelBackspace() { session.onBackspace(); host.redraw() }

    // ---- internals ------------------------------------------------------------------------------------------------------------------

    private fun emojiTab(title: String) = when (title) {
        "Smileys" -> "😀"; "Gestures" -> "👍"; "Hearts" -> "❤️"; "Sacred & culture" -> "🕉️"; "Nature" -> "🌿"
        "Food" -> "🍎"; "Travel" -> "🚗"; "Objects" -> "💡"; else -> "✅"
    }

    private fun handle(outs: List<GestureOutput>) {
        for (o in outs) when (o) {
            is GestureOutput.Preview -> preview = o.key?.let { toVM(it) }
            is GestureOutput.PopupOpen -> popup = PopupVM(o.items, o.selected, o.anchor.left, o.anchor.top, o.anchor.width, o.anchor.height, o.itemWidthDp)
            is GestureOutput.PopupMove -> popup = popup?.let { PopupVM(it.items, o.selected, it.x, it.y, it.w, it.h, it.itemWidth) }
            is GestureOutput.PopupClose -> popup = null
            is GestureOutput.Press -> { host.feedback(); press(o.action) }
            is GestureOutput.CursorMove -> if (settings.spaceCursorSwipe) session.moveCursor(o.delta)
            is GestureOutput.DeleteWord -> session.onDeleteWord()
            is GestureOutput.ModeStep -> stepMode(o.direction)
            is GestureOutput.ModeChosen -> enabledModes().getOrNull(o.index)?.let { setMode(it) }
        }
        refreshStrip(); host.redraw()
    }

    private fun press(a: KeyAction) {
        when (a) {
            is KeyAction.Text -> {
                a.text.forEach { session.onChar(it) }
                if (a.text.length == 1 && !a.text[0].isLetterOrDigit()) symbolRecents.use(a.text)
                if (a.text.any { it.isLetter() }) { val once = shift.mode == ShiftState.Mode.ONCE; shift.charTyped(); if (once) refreshLayout() }
            }
            is KeyAction.Space -> session.onSpace()
            is KeyAction.Backspace -> session.onBackspace()
            is KeyAction.Enter -> session.onEnter()
            is KeyAction.Shift -> { shift.tap(nowHint); refreshLayout() }
            is KeyAction.GoLayer -> { layer = a.layer; refreshLayout() }
            is KeyAction.GoPanel -> openPanel(when (a.panel) { Panel.EMOJI -> "emoji"; Panel.SYMBOL_PICKER -> "symbols"; else -> "emoji" })
            is KeyAction.ModeSwitch -> stepMode(1)
            is KeyAction.NextKeyboard -> host.advanceToNextKeyboard()
            is KeyAction.DismissKeyboard -> host.dismiss()
            is KeyAction.Voice -> {}
        }
    }

    private var nowHint = 0L
    /** Lets the shell stamp time for double-tap-Shift detection. */
    fun setNow(ms: Long) { nowHint = ms }

    private fun enabledModes() = InputMode.displayOrder.filter { it in settings.enabledModes }.ifEmpty { listOf(InputMode.HINDI) }

    private fun stepMode(dir: Int) {
        val modes = enabledModes(); val i = modes.indexOf(session.settings.mode).let { if (it < 0) 0 else it }
        setMode(modes[(i + dir + modes.size) % modes.size])
    }

    private fun setMode(m: InputMode) { session.setMode(m); layer = defaultLayer(); shift.reset(); refreshLayout() }

    private fun defaultLayer() = if (session.settings.mode == InputMode.DEVANAGARI) Layer.INSCRIPT else Layer.ALPHA

    private fun refreshLayout() {
        if (widthPt <= 0f) return
        shiftMode = when (shift.mode) { ShiftState.Mode.OFF -> 0; ShiftState.Mode.ONCE -> 1; ShiftState.Mode.LOCK -> 2 }
        val effective = if (layer == Layer.ALPHA && session.settings.mode == InputMode.DEVANAGARI) Layer.INSCRIPT else layer
        val def = Layouts.forState(session.settings.mode, effective, shift.isUpper, settings.numberRow, fieldCtx)
        val lay = LayoutEngine.compute(def, DeviceMetrics(widthPt, heightLimitPt), settings.toLayoutPrefs())
        computed = lay
        keys = lay.keys.map { toVM(it) }
        heightPt = lay.heightDp; stripHeightPt = lay.stripHeightDp
        modeLabel = session.settings.mode.nativeLabel
        refreshStrip(); host.redraw()
    }

    private fun toVM(pk: PlacedKey): KeyVM {
        val k = pk.def
        val icon = when {
            k.id == "bksp" -> "backspace"; k.id == "shift" -> "shift"; k.id == "enter" && k.label == "↵" -> "enter"
            k.id == "emoji" -> "emoji"; k.id == "globe" -> "globe"; else -> null
        }
        val style = when (k.style) { KeyStyle.LETTER -> 0; KeyStyle.FUNCTION -> 1; KeyStyle.SPACE -> 2; KeyStyle.PRIMARY_ACTION -> 3 }
        return KeyVM(k.id, k.label, k.subHint, k.hint, style, k.a11yLabel, icon, pk.rect.left, pk.rect.top, pk.rect.width, pk.rect.height)
    }

    private fun refreshStrip() {
        stripItems = session.strip(12)
        strip = stripItems.map { ChipVM(it.text, it.isDefault) }
        tip = if (strip.isEmpty() && settings.predictions) "Try: namaste mera naam abhishek hai" else null
    }
}
