package app.vaakboard.core.settings

import app.vaakboard.core.autocorrect.CorrectionLevel
import app.vaakboard.core.layout.HandMode
import app.vaakboard.core.layout.LayoutPrefs
import app.vaakboard.core.session.InputMode
import app.vaakboard.core.session.SessionSettings
import app.vaakboard.core.theme.ThemeChoice

enum class HapticStrength { OFF, LIGHT, MEDIUM, STRONG }

/** Every user-facing option, with defaults chosen so that almost nobody needs to open Settings. */
data class KeyboardSettings(
    // Appearance
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val keyHeight: Float = 1.0f,
    val numberRow: Boolean = false,
    val largeKeys: Boolean = false,
    val handMode: HandMode = HandMode.BOTH,
    val reduceMotion: Boolean = false,
    val keyPreview: Boolean = true,
    // Typing
    val autocorrect: CorrectionLevel = CorrectionLevel.NORMAL,
    val predictions: Boolean = true,
    val mixedLanguage: Boolean = true,
    val smartDanda: Boolean = true,
    val devanagariDigits: Boolean = false,
    val autoCapitalize: Boolean = true,
    val spaceCursorSwipe: Boolean = true,
    val longPressMs: Int = 360,
    /** For host apps with broken composing regions: rewrite text with delete+commit instead (see CompatEditor). */
    val compatibilityMode: Boolean = false,
    // Languages
    val defaultMode: InputMode = InputMode.HINDI,
    val enabledModes: Set<InputMode> = InputMode.entries.toSet(),
    val scholarMode: Boolean = false,
    // Haptics & sound
    val haptics: HapticStrength = HapticStrength.LIGHT,
    val keySound: Boolean = false,
    val soundVolume: Float = 0.3f,
    // Privacy, dictionary, clipboard
    val learnFromTyping: Boolean = true,
    val clipboardHistory: Boolean = true,
    val devanagariHints: Boolean = true,
    val clipboardMinutes: Int = 60,
) {
    fun toSession(base: SessionSettings = SessionSettings()) = base.copy(
        mode = defaultMode, autocorrect = autocorrect, predictions = predictions, mixedLanguage = mixedLanguage,
        smartDanda = smartDanda, devanagariDigits = devanagariDigits,
    )

    fun toLayoutPrefs() = LayoutPrefs(handMode = handMode, heightScale = keyHeight, numberRow = numberRow, largeKeys = largeKeys)

    /** Flat string map for any key-value store (SharedPreferences, UserDefaults). Unknown keys are ignored on load. */
    fun toMap(): Map<String, String> = linkedMapOf(
        "theme" to theme.name, "keyHeight" to keyHeight.toString(), "numberRow" to numberRow.toString(),
        "largeKeys" to largeKeys.toString(), "handMode" to handMode.name, "reduceMotion" to reduceMotion.toString(),
        "keyPreview" to keyPreview.toString(), "autocorrect" to autocorrect.name, "predictions" to predictions.toString(),
        "mixedLanguage" to mixedLanguage.toString(), "smartDanda" to smartDanda.toString(),
        "devanagariDigits" to devanagariDigits.toString(), "autoCapitalize" to autoCapitalize.toString(),
        "spaceCursorSwipe" to spaceCursorSwipe.toString(), "longPressMs" to longPressMs.toString(),
        "compatibilityMode" to compatibilityMode.toString(),
        "defaultMode" to defaultMode.name, "enabledModes" to enabledModes.joinToString(",") { it.name },
        "scholarMode" to scholarMode.toString(), "haptics" to haptics.name, "keySound" to keySound.toString(),
        "soundVolume" to soundVolume.toString(), "learnFromTyping" to learnFromTyping.toString(),
        "clipboardHistory" to clipboardHistory.toString(), "clipboardMinutes" to clipboardMinutes.toString(),
        "devanagariHints" to devanagariHints.toString(),
    )

    companion object {
        /** Tolerant: a missing or corrupt value falls back to its default rather than failing. */
        fun fromMap(m: Map<String, String>): KeyboardSettings {
            val d = KeyboardSettings()
            fun <T> get(key: String, default: T, parse: (String) -> T?): T = m[key]?.let { runCatching { parse(it) }.getOrNull() } ?: default
            val modes = get("enabledModes", d.enabledModes) { s -> s.split(',').mapNotNull { n -> InputMode.entries.firstOrNull { it.name == n } }.toSet().takeIf { it.isNotEmpty() } }
            val def = get("defaultMode", d.defaultMode) { InputMode.valueOf(it) }
            return KeyboardSettings(
                theme = get("theme", d.theme) { ThemeChoice.valueOf(it) },
                keyHeight = get("keyHeight", d.keyHeight) { it.toFloat().coerceIn(0.85f, 1.25f) },
                numberRow = get("numberRow", d.numberRow) { it.toBooleanStrict() },
                largeKeys = get("largeKeys", d.largeKeys) { it.toBooleanStrict() },
                handMode = get("handMode", d.handMode) { HandMode.valueOf(it) },
                reduceMotion = get("reduceMotion", d.reduceMotion) { it.toBooleanStrict() },
                keyPreview = get("keyPreview", d.keyPreview) { it.toBooleanStrict() },
                autocorrect = get("autocorrect", d.autocorrect) { CorrectionLevel.valueOf(it) },
                predictions = get("predictions", d.predictions) { it.toBooleanStrict() },
                mixedLanguage = get("mixedLanguage", d.mixedLanguage) { it.toBooleanStrict() },
                smartDanda = get("smartDanda", d.smartDanda) { it.toBooleanStrict() },
                devanagariDigits = get("devanagariDigits", d.devanagariDigits) { it.toBooleanStrict() },
                autoCapitalize = get("autoCapitalize", d.autoCapitalize) { it.toBooleanStrict() },
                spaceCursorSwipe = get("spaceCursorSwipe", d.spaceCursorSwipe) { it.toBooleanStrict() },
                longPressMs = get("longPressMs", d.longPressMs) { it.toInt().coerceIn(200, 800) },
                compatibilityMode = get("compatibilityMode", d.compatibilityMode) { it.toBooleanStrict() },
                defaultMode = if (def in modes) def else modes.first(),
                enabledModes = modes,
                scholarMode = get("scholarMode", d.scholarMode) { it.toBooleanStrict() },
                haptics = get("haptics", d.haptics) { HapticStrength.valueOf(it) },
                keySound = get("keySound", d.keySound) { it.toBooleanStrict() },
                soundVolume = get("soundVolume", d.soundVolume) { it.toFloat().coerceIn(0f, 1f) },
                learnFromTyping = get("learnFromTyping", d.learnFromTyping) { it.toBooleanStrict() },
                clipboardHistory = get("clipboardHistory", d.clipboardHistory) { it.toBooleanStrict() },
                devanagariHints = get("devanagariHints", d.devanagariHints) { it.toBooleanStrict() },
                clipboardMinutes = get("clipboardMinutes", d.clipboardMinutes) { it.toInt().coerceIn(5, 24 * 60) },
            )
        }
    }
}

enum class SettingKind { TOGGLE, CHOICE, SLIDER, ACTION }
data class SettingItem(
    val category: String, val key: String, val title: String, val summary: String, val kind: SettingKind,
    val choices: List<String> = emptyList(), val min: Float = 0f, val max: Float = 1f,
)

/** Single source for the Settings screen (one generic renderer builds every category from this). */
object SettingsSchema {
    val categories = listOf("Appearance", "Typing", "Languages", "Haptics & Sound", "Privacy", "Dictionary", "Clipboard", "About VaakBoard")

    val items: List<SettingItem> = listOf(
        SettingItem("Appearance", "theme", "Theme", "Follow the system, or pick light, dark, OLED black or high contrast", SettingKind.CHOICE, ThemeChoice.entries.map { it.name }),
        SettingItem("Appearance", "keyHeight", "Keyboard height", "Taller keys are easier to hit; shorter shows more of the app", SettingKind.SLIDER, min = 0.85f, max = 1.25f),
        SettingItem("Appearance", "numberRow", "Number row", "Always show 0–9 above the letters", SettingKind.TOGGLE),
        SettingItem("Appearance", "largeKeys", "Large keys", "Bigger keys and labels", SettingKind.TOGGLE),
        SettingItem("Appearance", "handMode", "One-handed mode", "Shift the keyboard toward one side (phones)", SettingKind.CHOICE, HandMode.entries.map { it.name }),
        SettingItem("Appearance", "keyPreview", "Key magnifier", "Show a larger preview of the key under your thumb", SettingKind.TOGGLE),
        SettingItem("Appearance", "devanagariHints", "Devanagari hints on keys", "Show the Devanagari letter a key types, in small print", SettingKind.TOGGLE),
        SettingItem("Appearance", "reduceMotion", "Reduce motion", "Turn off key and panel animations", SettingKind.TOGGLE),
        SettingItem("Typing", "autocorrect", "Autocorrect", "Off, conservative, or normal. Sanskrit words are protected in every mode", SettingKind.CHOICE, CorrectionLevel.entries.map { it.name }),
        SettingItem("Typing", "predictions", "Suggestions", "Next-word and completion suggestions", SettingKind.TOGGLE),
        SettingItem("Typing", "mixedLanguage", "Mixed Hindi–English", "Keep English words in English while you type Hindi", SettingKind.TOGGLE),
        SettingItem("Typing", "smartDanda", "Smart danda", "A full stop after a Devanagari word becomes ।", SettingKind.TOGGLE),
        SettingItem("Typing", "devanagariDigits", "Devanagari digits", "Type ०१२३ instead of 0123", SettingKind.TOGGLE),
        SettingItem("Typing", "autoCapitalize", "Auto-capitalise", "Capital letter at the start of English sentences", SettingKind.TOGGLE),
        SettingItem("Typing", "spaceCursorSwipe", "Space-bar cursor", "Slide on the space bar to move the cursor", SettingKind.TOGGLE),
        SettingItem("Typing", "longPressMs", "Long-press delay", "How long to hold a key for alternates (ms)", SettingKind.SLIDER, min = 200f, max = 800f),
        SettingItem("Typing", "compatibilityMode", "Compatibility mode", "Turn on if Hindi typing flickers or jumps in a particular app", SettingKind.TOGGLE),
        SettingItem("Languages", "defaultMode", "Start in", "The mode the keyboard opens in", SettingKind.CHOICE, InputMode.entries.map { it.name }),
        SettingItem("Languages", "enabledModes", "Modes in the switcher", "Hindi, Sanskrit, English, IAST, Devanagari (InScript)", SettingKind.CHOICE, InputMode.entries.map { it.name }),
        SettingItem("Languages", "scholarMode", "Scholar mode", "IAST letters, Vedic marks and scholarly symbols one tap away", SettingKind.TOGGLE),
        SettingItem("Haptics & Sound", "haptics", "Haptic feedback", "Subtle by default", SettingKind.CHOICE, HapticStrength.entries.map { it.name }),
        SettingItem("Haptics & Sound", "keySound", "Key sounds", "Off by default", SettingKind.TOGGLE),
        SettingItem("Haptics & Sound", "soundVolume", "Sound volume", "", SettingKind.SLIDER),
        SettingItem("Privacy", "learnFromTyping", "Learn from my typing", "Words you use are remembered on this device only. Never in password, email, URL or number fields", SettingKind.TOGGLE),
        SettingItem("Privacy", "clearLearned", "Erase learned words", "Removes everything VaakBoard learned (your added words stay)", SettingKind.ACTION),
        SettingItem("Dictionary", "dictionary", "Personal dictionary", "Add, remove, import and export your words and shortcuts", SettingKind.ACTION),
        SettingItem("Clipboard", "clipboardHistory", "Clipboard history", "Copied text is kept in memory only, for a limited time. Passwords, codes and sensitive clips are never kept", SettingKind.TOGGLE),
        SettingItem("Clipboard", "clipboardMinutes", "Keep clips for", "Unpinned clips expire (minutes)", SettingKind.SLIDER, min = 5f, max = 1440f),
        SettingItem("About VaakBoard", "about", "About, licences and privacy", "", SettingKind.ACTION),
    )
}
