package app.vaakboard.core

import app.vaakboard.core.privacy.FieldKind
import app.vaakboard.core.session.InputMode
import app.vaakboard.core.session.InputMode.*
import kotlin.test.*

/**
 * Realistic content typed key by key through the real InputSession (the brief's "actually use the keyboard" pass).
 * Each row was reviewed by eye; if one changes, a human should decide whether the new output is better.
 */
class QualityScenariosTest {
    private data class S(val label: String, val mode: InputMode, val typed: String, val expected: String, val field: FieldKind = FieldKind.TEXT)

    private val scenarios = listOf(
        S("weather", HINDI, "aaj mausam bahut accha hai.", "आज मौसम बहुत अच्छा है।"),
        S("likes sanskrit", HINDI, "mujhe sanskrit padhna accha lagta hai", "मुझे संस्कृत पढ़ना अच्छा लगता है"),
        S("temple trip", HINDI, "kal main apne doston ke saath mandir jaunga", "कल मैं अपने दोस्तों के साथ मंदिर जाऊँगा"),
        S("help", HINDI, "kya aap meri madad kar sakte hain", "क्या आप मेरी मदद कर सकते हैं"),
        S("intro", HINDI, "mera naam rahul hai aur main dilli mein rehta hoon", "मेरा नाम राहुल है और मैं दिल्ली में रहता हूँ"),
        S("greeting", HINDI, "namaste dosto, aap sab kaise hain?", "नमस्ते दोस्तो, आप सब कैसे हैं?"),
        S("past tense", HINDI, "usne kaha \"namaste\" aur chala gaya", "उसने कहा \"नमस्ते\" और चला गया"),
        S("first-time user", HINDI, "namaste mera naam abhishek hai", "नमस्ते मेरा नाम अभिषेक है"),
        S("gita 1.1", SANSKRIT, "dharmakshetre kurukshetre samaveta yuyutsavah", "धर्मक्षेत्रे कुरुक्षेत्रे समवेता युयुत्सवः"),
        S("gita 2.47", SANSKRIT, "karmanyevaadhikaaraste maa phaleshu kadaachana", "कर्मण्येवाधिकारस्ते मा फलेषु कदाचन"),
        S("simple sentence", SANSKRIT, "ramah vanam gacchati", "रामः वनम् गच्छति"),
        S("first person", SANSKRIT, "aham samskrtam pathami", "अहम् संस्कृतम् पठामि"),
        S("long compounds", SANSKRIT, "shrimadbhagavadgita bhagavadgita", "श्रीमद्भगवद्गीता भगवद्गीता"),
        S("iast direct", SANSKRIT, "dharma-kṣetre kuru-kṣetre samavetā yuyutsavaḥ", "धर्म-क्षेत्रे कुरु-क्षेत्रे समवेता युयुत्सवः"),
        S("peace mantra", SANSKRIT, "sarve bhavantu sukhinah sarve santu niraamayaah", "सर्वे भवन्तु सुखिनः सर्वे सन्तु निरामयाः"),
        S("iast output", IAST, "dharma-kshetre kuru-kshetre samaveta yuyutsavah", "dharma-kṣetre kuru-kṣetre samavetā yuyutsavaḥ"),
        S("iast names", IAST, "Shankaracharya Kalidasa Panini", "Śaṅkarācārya Kālidāsa Pāṇini"),
        S("mixed 1", HINDI, "aaj I am studying Sanskrit grammar.", "आज I am studying Sanskrit grammar."),
        S("mixed 2", HINDI, "sanskrit is one of the oldest languages", "संस्कृत is one of the oldest languages"),
        S("mixed email", HINDI, "mera email abhishek@example.com hai", "मेरा email abhishek@example.com है"),
        S("mixed meeting", HINDI, "meeting kal 10 baje hai, please join karna", "meeting कल 10 बजे है, please join करना"),
        S("urls", HINDI, "dekho https://vaakboard.app/docs aur www.example.com", "देखो https://vaakboard.app/docs और www.example.com"),
        S("dotted email", HINDI, "abhishek.sharma@gmail.com", "abhishek.sharma@gmail.com"),
        S("numbers", HINDI, "mera number 9876543210 hai aur price Rs. 500 hai", "मेरा number 9876543210 है और price Rs. 500 है"),
        S("emoji", HINDI, "bahut accha 😀🙏 dhanyavad", "बहुत अच्छा 😀🙏 धन्यवाद"),
        S("english", ENGLISH, "hello world this is a test of the keyboard. it works well", "Hello world this is a test of the keyboard. It works well"),
        S("url field", HINDI, "https://example.com/path?q=namaste", "https://example.com/path?q=namaste", FieldKind.URL),
        S("email field", HINDI, "abhishek@example.com", "abhishek@example.com", FieldKind.EMAIL),
        S("password", HINDI, "Namaste@123", "Namaste@123", FieldKind.PASSWORD),
    )

    @Test fun typedScenariosProduceTheReviewedOutput() {
        val failures = scenarios.mapNotNull { s ->
            val r = Rig(s.mode); r.session.fieldKind = s.field; r.type(s.typed)
            if (r.text == s.expected) null else "[${s.label}] typed '${s.typed}'\n    expected: ${s.expected}\n    actual:   ${r.text}"
        }
        assertTrue(failures.isEmpty(), "\n" + failures.joinToString("\n"))
    }

    @Test fun hinglishUnknownWordsFollowHindiConventions() {
        // words that are in no dictionary: the rules alone must produce natural Devanagari
        val cases = mapOf("ratna" to "रत्न", "mantra" to "मंत्र", "kitaaben" to "किताबें", "apna" to "अपना", "uska" to "उसका",
            "karte" to "करते", "bolna" to "बोलना", "dekhna" to "देखना", "chalte" to "चलते", "sabka" to "सबका", "bachcha" to "बच्चा")
        val e = app.vaakboard.core.translit.TransliterationEngine(lexicons = app.vaakboard.core.lexicon.Lexicons(
            app.vaakboard.core.lexicon.Lexicon("e", emptyList()), app.vaakboard.core.lexicon.Lexicon("e", emptyList()),
            app.vaakboard.core.lexicon.Lexicon("e", emptyList()), app.vaakboard.core.lexicon.Lexicon("e", emptyList())))
        for ((roman, expected) in cases) {
            val got = e.best(roman, app.vaakboard.core.translit.TranslitContext(app.vaakboard.core.translit.TranslitStyle.HINDI, mixedLanguage = false))
            assertEquals(expected, got, roman)
        }
    }

    @Test fun backspaceRestoresEmailWordsAndKeepsEditing() {
        val r = Rig().type("abhishek@exampl")
        r.session.onBackspace()
        assertEquals("abhishek@examp", r.text)
    }
}
