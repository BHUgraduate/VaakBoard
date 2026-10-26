# Production audit — findings, fixes and what is left

Method: read every source file, ran the engine on hundreds of inputs, measured it, compared the CI-built APK's code path with the
repository (the APK is built from this repository by CI, so the repository *is* the APK's source), then fixed root causes and turned
every defect into a regression test. Severity: **P0** crash / text corruption / privacy / broken IME lifecycle · **P1** wrong output,
broken prediction, host-app compatibility · **P2** UX, layout, performance · **P3** polish.

Nothing here was run on a physical device by the author: the Android shell is verified by compilation and R8 build in CI, the
engine by 249 automated tests. Items that need a real phone are in *Remaining* below.

## Found and fixed

| # | Sev | Area | Defect | Fix | Regression test |
|---|---|---|---|---|---|
| 1 | P0 | Unicode | Backspace deleted one code point: `क्ष` left a dangling virama `क्`, `ज़` left a bare nukta | Consonant leaves with its virama/joiner, nukta letter is one unit; vowel signs/anusvara/visarga stay individually removable | `BackspaceTest` (incl. every lexicon word unravels into valid Devanagari at every step) |
| 2 | P0 | IME | A host that never reports a composing region (`candidatesStart == -1`) made every update look like "the user moved the cursor" and cut the word in half | Decision moved into core (`onHostSelectionUpdate`): only a selected range, a reported region not ending at the cursor, or surrounding text no longer ending with the composing text ends a composition | `CompositionRobustnessTest` |
| 3 | P0 | IME | `onStartInput(restarting=true)` (WebViews, rotation) reset layer, panel and shift | State kept when the same field restarts | service logic; field-kind covered in `FieldAndCompatTest` |
| 4 | P0 | Privacy | **"Learn from my typing" did nothing** — learning could not be switched off | Setting wired into the session (`learnFromTyping`), field policy can only restrict further | `PrivacyTest` |
| 5 | P1 | Settings | "Reduce motion" had no effect (no animations exist) | Removed | `PlatformServicesTest` |
| 6 | P1 | Unicode | Hosts that expose no surrounding text: backspace deleted 1 UTF-16 unit (half an emoji) | Falls back to the host's own Backspace key | `HostQuirksTest` |
| 7 | P1 | Translit | `drishti` → द्रिश्ति, `vishnu`, `ashtami`, `rashtra`: no retroflex harmony | `sh` before t/th/n becomes ष (except `prashna`) | `RegressionTranslitTest` |
| 8 | P1 | Translit | `prakriti`, `kripa`, `smriti`, `amrit`: plain `ri` never became ऋ | `ri` between consonants is ṛ (not tri-/pri-/śri-/-riy-) | same |
| 9 | P1 | Translit | Explicit IAST was overruled by dictionary neighbours: `ṭīkā`→ठीक, `pañca`→पाँच, `ḷ`→ली | Dictionary may confirm explicit IAST, never override it | same |
| 10 | P1 | Translit | `uttar` → उतरा: doubled consonants were folded away in ranking | Geminate mismatch is penalised | same |
| 11 | P1 | Translit | `mai`, `nahi`, `toh`, `kyu`: Hinglish final nasal / final h cost too much | Cheap, not free, tail tolerance | `HinglishRegressionTest` |
| 12 | P1 | Translit | `mummy` → मुम्म्य | final `-y` after a consonant is ी | `RegressionTranslitTest` |
| 13 | P1 | Data | Rare English-list entries (`uttar`, `pradesh`, `rama`…) beat Hindi readings | Weak-evidence Latin scoring; Indic words removed from the English list | same |
| 14 | P1 | Autocorrect | A sandhi form of a known word (`धियो`, Gāyatrī) was "corrected" to its neighbour | Final-sandhi variants of known words are protected | `ConservativeCorrectionTest` (no lexicon word is ever corrected) |
| 15 | P1 | Prediction | Verbs ignored the subject (`अहं` → `असि`), unseen contexts returned the same popular words every time | Subject–verb agreement; no unigram fallback | `PredictionQualityTest` |
| 16 | P1 | Prediction | Sanskrit grammar source scanned the whole lexicon on every keystroke | Indexed candidate pools; per-tag caches | `PerformanceTest` |
| 17 | P2 | UI | Suggestion strip scrolled back to 0 and re-announced to TalkBack on every identical update | Identical strips are ignored; scroll kept when the leading suggestion is unchanged | — (device) |
| 18 | P2 | UI | Long suggestion shrank the font of every following chip (paint size leaked) | Fit never mutates shared paint | — (device) |
| 19 | P2 | UI | Chip rectangles allocated on every frame | Pooled | — |
| 20 | P2 | Layout | 10-key rows fell below 26 dp on 320 dp phones; landscape phones used up to 71 % of the height | Narrow-window gutters; landscape-phone key floor | `LayoutDeviceMatrixTest` (13 devices × 2 orientations × layers × font scales) |
| 21 | P2 | Layout | Long-press popups with many alternates ran off narrow windows / above the view | Items shrink to ≥30 dp, top clamped | `PopupGeometryTest` |
| 22 | P2 | Perf | 3–4 host reads per keystroke (each an IPC) | Text before the word is read once per word; context cached | `CompositionRobustnessTest` |
| 23 | P2 | Perf | Dictionary written on every field change, on the main thread | Written only when changed (revision counter), on a background thread | — |
| 24 | P2 | Perf | Dictionaries loaded and indexed on first keystroke | Lazy groups + background warm-up threads at service start | — |
| 25 | P2 | Memory | Personal dictionary grew without bound | Word/pair caps with eviction | `UserDictionary` bounds |
| 26 | P2 | Feel | Haptic/sound fired when the finger *lifted* | Fires on touch-down | — (device) |
| 27 | P2 | Theme | Switching system dark mode while the keyboard was alive was ignored | Re-applied on configuration change | — (device) |
| 28 | P2 | Cursor | Space-bar cursor swipe relied on DPAD events only | Falls back to explicit selection, stepping whole aksharas | `ForwardMoveTest` |
| 29 | P2 | Voice | Rotation relaunched the recogniser; error results were silent; held dictation never expired | Guarded; errors explained; dropped after 2 min | — (device) |
| 30 | P2 | Build | Release build never exercised | CI builds the R8-shrunk release APK; optional real signing via env vars | CI |

## Data architecture
`lexicon/manifest.tsv` assembles four groups (hindi, sanskrit incl. technical vocabulary, names, english) from files; generated inflected
forms come from `data/src` through `tools/build_lexicons.py` (Sanskrit: 14 noun paradigms + regular verbs in 5 tenses/moods + participles,
12.7 k forms; Hindi: direct/oblique/plural of 440 nouns and adjectives). The generator rejects structurally impossible Devanagari, so a
stem in the wrong class fails the build instead of shipping a bad word. The learned layer is `UserDictionary`. See `docs/DICTIONARIES.md`.

## Remaining (genuine limits)
* **No on-device verification by the author.** The compatibility matrix (docs/COMPATIBILITY.md) lists what must be checked by hand.
* **Sanskrit speech recognition** exists only if the device's recogniser offers it; otherwise Hindi is used and the user is told.
* **Vocabulary is still small** (≈33 k lines incl. a 15 k English list, generated forms and hand-written seeds). Frequencies are hand-set, not
  corpus-derived, and all Devanagari was written by the author without native-speaker review. A real frequency list / corpus (DCS, IndicCorp)
  is the single biggest remaining quality lever; the pipeline is ready to take it.
* **Grammar is heuristic**: no sandhi engine. ashtadhyayi.com could not be reached from the build environment and was not used.
* **Vowel length / ṇ vs n for words not in the lexicon** cannot be inferred from Roman letters (`rashtra` → रष्ट्र, `nirvana` → निर्वन); the
  candidate strip offers alternatives and learning remembers the choice.
* **No licence has been chosen** for the repository.
