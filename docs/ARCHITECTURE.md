# Architecture

VaakBoard is a platform-independent **engine** (`core`) wrapped by a thin platform **shell** (`android`). Everything that
decides what text appears lives in the engine and is unit-tested on a laptop; the shell only draws rectangles, forwards touches,
and talks to the host app's text field.

```
 touch ──► KeyboardView ──► KeyGestureController ──► GestureOutput ──► VaakBoardService
 (shell)   (draws layout)    (core, pure, per-finger)  (Press/Cursor/…)      │
                                                                             ▼
 host app ◄── AndroidEditor ◄── EditorGateway ◄──────────────────────── InputSession  (core)
 text field   (InputConnection)   (core interface)                              │
                                          ┌─────────────┬──────────────┬────────┴───────┬──────────────┐
                                          ▼             ▼              ▼                ▼              ▼
                              TransliterationEngine  PredictionEngine  AutoCorrector  UserDictionary  FieldPolicy
                              (rules + lexicons)     (pluggable        (protective)    (local, TSV)    (privacy)
                                                      sources + ranker)
```

## core packages

| package | responsibility | notable types |
|---|---|---|
| `unicode` | code-point classes, NFC normalisation, structural validator, grapheme-aware Backspace | `Dev`, `UnicodeText`, `DevanagariValidator` |
| `translit` | Roman↔Devanagari/IAST rules, folding for fuzzy match, candidate ranking, mixed-language decision | `RomanToDevanagari`, `RomanFold`, `TransliterationEngine`, `DevanagariToIast`, `TextConverter` |
| `lexicon` | word lists with exact / fuzzy-Roman / prefix indexes | `Lexicon`, `Lexicons` |
| `predict` | candidate sources + ranker; Sanskrit morphology heuristic; n-gram | `PredictionEngine`, `CandidateSource`, `Ranker`, `Morphology` |
| `autocorrect` | conservative corrector, compound segmenter | `AutoCorrector`, `CompoundSegmenter` |
| `personal` | on-device vocabulary, shortcuts, language preferences, import/export | `UserDictionary` |
| `session` | **the input method**: key events → editor edits, composing, undo, suggestion strip | `InputSession`, `EditorGateway`, `CompatEditor`, `InscriptMap` |
| `layout` | key model, layer definitions, adaptive geometry, long-press maps, hit-testing | `Layouts`, `LayoutEngine`, `LongPress` |
| `gesture` | per-finger touch state machine, shift state | `KeyGestureController`, `ShiftState` |
| `symbols` | emoji, scholarly symbol sets, clipboard history, voice planning | `SymbolSets`, `ClipboardHistory`, `VoicePlanner` |
| `privacy` | field policy, Android `inputType` mapping, counters-only diagnostics | `FieldPolicy`, `FieldKindMapper`, `Diagnostics` |
| `settings`, `theme` | settings model + schema that generates the settings screen; palettes (Ivory/Umber design system) + WCAG contrast | `KeyboardSettings`, `SettingsSchema`, `Themes` |
| `preview` | the companion app's live preview: replays text through a real `InputSession` on a `BufferEditor`, explains each word | `TypingPreview`, `WordExplanation` |

## How a word is typed

1. `InputSession.onChar('n')`… letters accumulate in a Roman buffer shown as a **composing region** (best Devanagari reading).
2. Each key recomputes candidates: user dictionary → lexicons (fuzzy on a folded Roman key) → rule output (always present) → Latin
   option when the word is probably English. Scores combine frequency, spelling distance, agreement between dictionary and rules,
   and context (previous word's script).
3. Space/punctuation commits the best candidate. Backspace edits the Roman buffer; right after a commit it reopens the word and flips
   the Hindi/English decision. If the *next* word is plainly English, an ambiguous earlier word ("is") is flipped back to Latin.
4. `@`, `https:` or `www.` restores the whole token to the Latin the user typed and keeps the rest Latin.
5. The suggestion strip shows candidates (while composing) or predictions (between words).

If anything throws, the Roman text typed so far is committed unchanged. The host app never sees an exception.

## Explanations come from the conversion itself

`RomanToDevanagari.explain(word)` returns the word as syllables with the typed letters behind each (`ste → स्ते`), computed by the *same*
tokenizer, spelling rules and assembler as `convertWord` — `convertWord` is literally the joined explanation. Each internal unit carries its
source text through every rule (vocalic ṛ, retroflex harmony, Hindi schwa/nasal rules, anusvara), so the explanation can never drift from
the behaviour. `TypingPreview` adds whether the dictionary overrode the rule reading or the word was kept in English.

## Companion app

`SettingsActivity` is one activity with a small page stack (home + 10 section pages) built from framework views and the `Ui` helper
(design tokens from `core/theme`). Setting rows are generated from `SettingsSchema`; statuses (keyboard enabled/selected, permissions,
backup flag, speech languages) are read from the system when shown. The live preview renders on a single worker thread, newest result wins.

## Plugging in a better model

Prediction is a list of `CandidateSource`s combined by a `Ranker` with per-source weights:

```kotlin
class MyNeuralSource : CandidateSource {
    override val id = "neural"
    override fun suggest(ctx: PredictionContext, limit: Int): List<Hit> = /* score 0..1 */
}
PredictionEngine(listOf(NgramSource(...), MyNeuralSource()), Ranker(mapOf("neural" to 1.2, "ngram" to 1.0)))
```

Dictionaries are TSV (`word<TAB>frequency<TAB>tags`); loading a 100k-word file requires no code change. Transliteration
candidates, autocorrect and prediction share the same `Lexicons`. A failing source is skipped, never fatal.

## Platform shells

The shell implements `EditorGateway` (≈10 methods), maps field types with `FieldKindMapper`, draws a `ComputedLayout`, and feeds
`GestureOutput`s to `InputSession`. An iOS extension needs the same four things; the engine can be shared via Kotlin Multiplatform
(the core already avoids JVM-only APIs beyond `java.text.Normalizer`, which has a KMP replacement) or ported.
