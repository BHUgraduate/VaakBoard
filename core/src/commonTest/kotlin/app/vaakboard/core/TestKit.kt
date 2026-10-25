package app.vaakboard.core

import app.vaakboard.core.autocorrect.AutoCorrector
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.predict.PredictionEngine
import app.vaakboard.core.session.*
import app.vaakboard.core.translit.TransliterationEngine

class Rig(mode: InputMode = InputMode.HINDI, val editor: FakeEditor = FakeEditor()) {
    val user = UserDictionary()
    val session = InputSession(
        editor, TransliterationEngine(user = user), PredictionEngine.bundled(user), AutoCorrector(user = user), user,
        SessionSettings(mode = mode),
    )

    /** Types like a person: letters via onChar, space via onSpace, Enter and Backspace as keys. */
    fun type(s: String): Rig {
        for (c in s) when (c) {
            ' ' -> session.onSpace()
            '\n' -> session.onEnter()
            '\b' -> session.onBackspace()
            else -> session.onChar(c)
        }
        return this
    }
    val text: String get() = editor.value
}
