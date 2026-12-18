# Feature status

Classification (from the product brief): **1** implemented & verified by automated tests · **2** implemented, incomplete · **3** implemented,
unreliable · **4** UI-only / simulated · **5** missing · **6** technically problematic · **7** worth replacing architecturally.

"Verified" means verified by the automated suites (JVM) and by compiling/R8-building the Android app. **No feature has been verified on a
physical device or emulator by the author** — every Android-visible row also needs the manual matrix in `docs/COMPATIBILITY.md`.

## Typing engine
| feature | class | notes / evidence |
|---|---|---|
| Roman → Devanagari, Hindi rules (schwa, nasal endings, final -ā, -y → ी) | 1 | `TransliterationMatrixTest`, `HinglishRegressionTest`, `QualityScenariosTest` |
| Roman → Devanagari, Sanskrit rules (virama, visarga, ṛ, jñ, kṣ, anusvara before sibilants, retroflex harmony) | 1 | `RegressionTranslitTest` |
| IAST input (all letters incl. ṝ ḷ ḹ ṅ ñ, uppercase handling, NFC/NFD) | 1 | matrix test; decomposed-input cases |
| IAST output mode | 1 | `SessionTest`, `PreviewAndExplainTest` |
| Aspirates, conjuncts, nukta letters (q z f), chandrabindu, avagraha | 1 | matrix test |
| Dictionary-ranked candidates with typo tolerance | 1 | `FoldAndLexiconTest` |
| Explicit IAST never overruled by the dictionary | 1 | `RegressionTranslitTest` |
| Mixed Hindi–English, retroactive flip, e-mail/URL protection | 1 | `SessionTest`, `QualityScenariosTest` |
| Transliteration explanation (syllable mappings) | 1 | **new** — `PreviewAndExplainTest` proves explanation = conversion for every bundled word |
| InScript (Devanagari) layout | 2 | written from memory of the standard; needs comparison with the official chart |
| Vowel length / ṇ for out-of-vocabulary words | 2 | not inferable from ASCII; alternatives offered, learning remembers |
| Sandhi joining (vowel, visarga, common consonant) | 1 | `SandhiTest` (28 textbook cases), offered while typing in Sanskrit mode; verified on emulator |
| Sandhi splitting | 5 | not started; autocorrect still *protects* sandhi forms |
| Other Indic languages | 5 | architecture supports new rule tables; none shipped |

## Suggestions and personalisation
| feature | class | notes |
|---|---|---|
| Completions, transliteration alternatives, Latin option, kind-separated strip | 1 | `PredictionTest`, `UsabilityFixesTest` |
| Next-word prediction (trigram corpus, phrases, Sanskrit case/agreement heuristic, compounds) | 2 | quality bounded by small corpora (`PredictionQualityTest`) |
| Corpus word frequencies (Hindi, 6.2 k words, CC-BY-SA-4.0) | 1 | `tools/import_frequency.py`; full suite unchanged; Sanskrit corpus (DCS) still missing |
| Conservative autocorrect (never dictionary words, compounds, names, sandhi forms, IAST, Vedic) | 1 | `ConservativeCorrectionTest`; Backspace undoes and protects |
| Word history and learned vocabulary; "Learn from my typing" switch | 1 | `PrivacyTest` |
| Text shortcuts (snippets) | 1 | now also expand in English mode (**fixed** this wave); manageable in the Dictionary page (**new**) |
| Custom transliterations | 1 | manageable in the Dictionary page (**new**) |
| Import / export (TSV) | 1 | imports now obey the dictionary's size caps (**fixed**) |

## Keyboard UI (Android)
| feature | class | notes |
|---|---|---|
| QWERTY, numbers, symbols, IAST layer, InScript, number row | 1 | `LayoutTest`, `LayoutDeviceMatrixTest` (geometry); drawing unverified on device |
| Long-press alternates with magnifier, popups fit narrow windows | 1 | `GestureTest`, `PopupGeometryTest` |
| Shift / caps lock, space-bar cursor, backspace repeat → word delete, swipe-left delete word | 1 | `GestureTest`, `ForwardMoveTest` |
| Language key tap / swipe / menu | 1 | `GestureTest` |
| **Language pills in the idle strip** | 2 | **new** this wave; compiles; touch/TalkBack not yet seen on a device |
| Ivory / Umber design palettes | 2 | **new**; contrast tested; visual review on device pending |
| Emoji (≈210, recents), scholarly symbols (≈390), clipboard panel | 1/2 | panel logic tested; no emoji search |
| One-handed, height slider, large keys, tablet split | 1 | layout tests |
| Haptics / key sounds on touch-down | 2 | device-only |
| TalkBack (keys, chips, pills as virtual views) | 2 | implemented with `ExploreByTouchHelper`; not tried with TalkBack |
| Undo | 2 | Backspace undoes the last auto-commit/correction; no general undo/redo stack |
| Glide / swipe typing | 5 | not started |
| Hardware keyboard | 2 | printing keys, Space, Enter, Backspace; no shortcuts |
| Floating keyboard | 6 | Android IMEs cannot float a window; not planned |

## Voice
| feature | class | notes |
|---|---|---|
| Dictation via the system recogniser, result held until the field is back | 2 | rotation-safe, errors explained, expires after 2 min; device-only |
| Honest Sanskrit fallback (Hindi + notice + snapping) | 1 | `VoicePlanner` / `VoicePostProcessor` tests |
| Review before insertion | 5 | recogniser's own UI shows the text; no VaakBoard review step yet |
| Voice page listing the device's languages | 2 | **new**; queries `RecognizerIntent` at run time |

## Companion app
| screen | class | notes |
|---|---|---|
| Welcome + setup (enable / select, live status, refresh on return from picker) | 2 | **rebuilt**; status read from `InputMethodManager` and `Settings.Secure` |
| Live preview with language pills, output, mapping chips | 2 | **new**; runs the real `InputSession` (`TypingPreview`), learning off |
| Languages & transliteration (mode definitions, settings, live spelling guide) | 2 | **new** |
| Look & feel, Typing, Clipboard, Accessibility | 2 | generated from `SettingsSchema` (cannot offer unimplemented options) |
| Dictionary & shortcuts (words, shortcuts, custom spellings, import/export) | 2 | **new** inline management |
| Privacy dashboard (permissions, backup flag read live; stored data; erase) | 2 | **new** |
| Help & troubleshooting, About | 2 | **new** |
| Font selection, key-label configuration, custom layouts | 5 | not started |

## Platform
| item | class | notes |
|---|---|---|
| No network, no backups, no analytics | 1 | manifest; `PrivacyTest`; Privacy page shows it live |
| iOS keyboard | 5 (paused) | preserved in git history (`61bfe23`…`bc3533b`) |
| Release signing | 2 | env-var signing; no production key configured |
| Licence for the repository | 1 | Apache-2.0 (`LICENSE`); third-party data licences in `NOTICE` |
| No main-thread waits for dictionaries (ANR fix) | 1 | `NonBlockingLoadTest`, `DegradedModeTest`, emulator re-test |
