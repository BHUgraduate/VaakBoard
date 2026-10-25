package app.vaakboard.core.privacy

enum class EnterAction { RETURN, GO, SEARCH, SEND, NEXT, DONE }

/**
 * Maps Android's `EditorInfo.inputType` / `imeOptions` integers to the core's [FieldKind]. The constants are Android's
 * documented, stable values, copied here (and unit-tested) so this security-critical decision runs and is tested on the JVM.
 * iOS would feed `UITextContentType` / `keyboardType` into an equivalent mapper.
 */
object FieldKindMapper {
    private const val CLASS_MASK = 0xf
    private const val VARIATION_MASK = 0xff0
    private const val CLASS_TEXT = 1
    private const val CLASS_NUMBER = 2
    private const val CLASS_PHONE = 3
    private const val CLASS_DATETIME = 4
    private const val V_URI = 0x10
    private const val V_EMAIL = 0x20
    private const val V_PASSWORD = 0x80
    private const val V_VISIBLE_PASSWORD = 0x90
    private const val V_WEB_EMAIL = 0xd0
    private const val V_WEB_PASSWORD = 0xe0
    private const val NUMBER_V_PASSWORD = 0x10
    private const val FLAG_MULTI_LINE = 0x20000
    private const val FLAG_NO_SUGGESTIONS = 0x80000
    private const val IME_ACTION_MASK = 0xff
    private const val IME_FLAG_NO_PERSONALIZED_LEARNING = 0x1000000
    private const val IME_FLAG_NO_ENTER_ACTION = 0x40000000

    fun fieldKind(inputType: Int, imeOptions: Int = 0): FieldKind {
        val cls = inputType and CLASS_MASK
        val variation = inputType and VARIATION_MASK
        return when (cls) {
            CLASS_NUMBER -> if (variation == NUMBER_V_PASSWORD) FieldKind.PASSWORD else FieldKind.NUMBER
            CLASS_PHONE, CLASS_DATETIME -> FieldKind.PHONE
            CLASS_TEXT -> when {
                variation == V_PASSWORD || variation == V_VISIBLE_PASSWORD || variation == V_WEB_PASSWORD -> FieldKind.PASSWORD
                variation == V_EMAIL || variation == V_WEB_EMAIL -> FieldKind.EMAIL
                variation == V_URI -> FieldKind.URL
                inputType and FLAG_NO_SUGGESTIONS != 0 -> FieldKind.NO_SUGGESTIONS
                imeOptions and IME_ACTION_MASK == 3 -> FieldKind.SEARCH
                inputType and FLAG_MULTI_LINE != 0 -> FieldKind.MULTILINE
                else -> FieldKind.TEXT
            }
            // TYPE_NULL (0): the editor does not want an IME-driven text model (games, terminals) → no suggestions, no learning.
            else -> FieldKind.NO_SUGGESTIONS
        }
    }

    fun isIncognito(imeOptions: Int) = imeOptions and IME_FLAG_NO_PERSONALIZED_LEARNING != 0

    fun enterAction(imeOptions: Int): EnterAction {
        if (imeOptions and IME_FLAG_NO_ENTER_ACTION != 0) return EnterAction.RETURN
        return when (imeOptions and IME_ACTION_MASK) {
            2 -> EnterAction.GO; 3 -> EnterAction.SEARCH; 4 -> EnterAction.SEND; 5 -> EnterAction.NEXT; 6 -> EnterAction.DONE
            else -> EnterAction.RETURN
        }
    }
}
