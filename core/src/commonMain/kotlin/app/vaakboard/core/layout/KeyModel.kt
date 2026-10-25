package app.vaakboard.core.layout

import app.vaakboard.core.session.InputMode

enum class Layer { ALPHA, NUMBERS, SYMBOLS, IAST, INSCRIPT, INSCRIPT_SHIFT }

/** Full-screen pickers shown in place of the key area (progressive disclosure: never crowd the main layer). */
enum class Panel { NONE, EMOJI, SYMBOL_PICKER, CLIPBOARD, SETTINGS_QUICK }

sealed interface KeyAction {
    /** Inserts text through the input session (so letters join the Roman buffer). */
    data class Text(val text: String) : KeyAction
    data object Shift : KeyAction
    data object Backspace : KeyAction
    data object Space : KeyAction
    data object Enter : KeyAction
    data class GoLayer(val layer: Layer) : KeyAction
    data class GoPanel(val panel: Panel) : KeyAction
    /** Tap = next mode, long-press = mode menu. */
    data object ModeSwitch : KeyAction
    data object Voice : KeyAction
    data object DismissKeyboard : KeyAction
    /** iOS: the "next keyboard" globe that Apple requires every third-party keyboard to offer. */
    data object NextKeyboard : KeyAction
}

enum class KeyStyle { LETTER, FUNCTION, SPACE, PRIMARY_ACTION }

/**
 * @property weight relative width within its row
 * @property longPress alternates shown in the long-press popup, most likely first
 */
data class KeyDef(
    val id: String,
    val label: String,
    val action: KeyAction,
    val weight: Float = 1f,
    val style: KeyStyle = KeyStyle.LETTER,
    val longPress: List<String> = emptyList(),
    val hint: String? = null,           // small secondary label in the key's corner (e.g. the top-row digit)
    val subHint: String? = null,        // tiny Devanagari equivalent of a Latin letter (learning aid, optional)
    val a11yLabel: String = label,
)

/** A row: keys plus optional left/right spacer weights (the stagger of the home row). */
data class RowDef(val keys: List<KeyDef>, val leadingSpacer: Float = 0f, val trailingSpacer: Float = 0f) {
    val totalWeight: Float get() = leadingSpacer + trailingSpacer + keys.sumOf { it.weight.toDouble() }.toFloat()
}

data class LayerDef(val layer: Layer, val rows: List<RowDef>)

data class ModeInfo(val mode: InputMode, val spaceLabel: String)
