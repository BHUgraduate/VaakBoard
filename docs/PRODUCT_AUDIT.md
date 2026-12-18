# Product audit (Wave 0) — December 2026

Scope: the whole repository at `9a2467c` (v0.2.0) against the "Ultimate Keyboard" product brief. Companion documents:
`FEATURE_STATUS.md` (per-feature classification), `ARCHITECTURE.md`, `COMPETITIVE_ANALYSIS.md`, `DESIGN_SYSTEM.md`, `PRIVACY_AND_SECURITY.md`,
`ROADMAP.md`. The earlier defect register (`AUDIT.md`, 30 fixed defects) is kept as the engineering history.

## 1. What exists
* **`core/` (Kotlin Multiplatform, ≈4.5 k lines, ≈250 tests):** the entire typing brain — Unicode, transliteration, lexicons, prediction,
  autocorrect, personal dictionary, input session, layouts, gestures, privacy policy, settings schema, themes. No Android imports.
  This is sound architecture and is **preserved**.
* **`android/` (≈1.8 k lines):** a thin IME shell — `InputMethodService`, a canvas-drawn `KeyboardView`, picker panels, voice hand-off,
  settings activity. Built into debug and R8 release APKs by CI.
* **`data/`, `tools/`:** sources and generators for 12.7 k Sanskrit and 1.8 k Hindi inflected forms; generator validates structure.

## 2. Findings against the brief

| # | Area | Finding | Severity | Action (this wave) |
|---|---|---|---|---|
| A1 | Design | Keyboard palette was warm grey + saffron; companion app was a plain, unstyled settings list with framework widgets | P1 product | Ivory/terracotta design system (`DESIGN_SYSTEM.md`); palettes replaced in core; app rebuilt with cards, pills, serif display type |
| A2 | Language switching | Only via the language key (tap/swipe/menu); the brief's pill row did not exist | P2 | Language pills in the idle suggestion strip — no extra keyboard height |
| A3 | Live preview | Onboarding "Try it" was an `EditText` driven by whatever keyboard was active; no preview of the engine before enabling | P1 | `TypingPreview`: runs the real `InputSession` on an in-memory field; works before the keyboard is enabled |
| A4 | Explanations | No way to see *why* a word was written as it was | P2 | `RomanToDevanagari.explain` returns syllable mappings from the same code path as the conversion (tested to be identical for every bundled word) |
| A5 | Onboarding | Correct enabled/selected detection, but status did not refresh after the system picker (activity is not paused) | P2 | Refresh on window focus; two clearly separated steps with honest copy about Android's warning |
| A6 | Dictionary UI | Shortcuts and custom transliterations existed in core but had **no UI** (dead capability) | P1 | Dictionary page manages words, shortcuts, custom spellings, import/export |
| A7 | Shortcuts | Shortcuts expanded only in transliterating modes, not in English mode | P2 bug | Fixed in `InputSession.commitEnglish`; test added |
| A8 | Import | Importing a large TSV bypassed the dictionary's size caps | P2 bug | Caps applied after import; test added |
| A9 | Privacy UI | Privacy claims were static text | P2 | Privacy page reads requested permissions and the backup flag from the installed package at run time |
| A10 | Voice UI | No place to see which dictation languages the device offers | P3 | Voice page queries `RecognizerIntent` language details |
| A11 | Docs | Brief's required docs missing (`PRODUCT_AUDIT`, `FEATURE_STATUS`, `COMPETITIVE_ANALYSIS`, `PRIVACY_AND_SECURITY`) | P2 | Written; `PRIVACY.md` extended into `PRIVACY_AND_SECURITY.md` with a full inventory |
| A12 | Package name | Brief names `com.vaakboard.ui`; the app is `app.vaakboard.keyboard` (namespace `app.vaakboard`) | decision | **Kept.** Changing `applicationId` creates a different app: existing installs would not upgrade and would lose their dictionary. Rule 16 ("preserve package compatibility") outweighs the brief's label. If no build has been distributed, change `applicationId` in `android/app/build.gradle.kts` only (one line) before the first public release. |
| A13 | Device verification | No run on device/emulator, by design of the earlier environment | P0 for release | Unchanged — compatibility matrix remains the release gate |
| A14 | Data | Small, hand-written vocabulary with hand-set frequencies | P1 quality | Unchanged — needs licensed corpora (roadmap item 2) |
| A15 | Licence | Repository has no licence | P1 release | Owner decision; flagged |

## 3. Root causes rather than symptoms
* The engine was built test-first and is strong; the **product surface** (visual identity, companion app, discoverability of existing
  capabilities) lagged far behind it. Several capabilities (shortcuts, custom spellings, sandhi protection, IAST output) were invisible.
  The migration strategy is therefore *surface the engine*, not rewrite it.
* The absence of device testing is environmental, not architectural; the core/shell split keeps the untested surface small.

## 4. Migration strategy
No rewrite. All new behaviour goes into `core` first (testable on the JVM), the shell stays thin, and the companion app talks to the same
classes the keyboard uses. Waves are ordered by dependency: design tokens (core) → preview/explanation (core) → app and keyboard surfaces
(shell) → docs. See `ROADMAP.md`.

## 5. Baselines
* Tests: 249 before this wave (all green in CI at `9a2467c`); 252+ after.
* Engine latency (JVM): p50 ≈ 0.06 ms, p99 ≈ 0.5 ms per keystroke on a quiet machine (`PerformanceTest`). Phone numbers unknown.
* Linguistic accuracy: ≈1,500 generated oracle cases + headword suites + 29 reviewed scenarios, all passing. No external gold standard
  (native-speaker-reviewed corpus) exists yet — the largest validation gap.

## 6. On-device verification (Android 14 emulator, Pixel 6 profile, software GPU) — Dec 2026
Verified by tapping real keys in a real text field with VaakBoard as the system keyboard:
* Companion app renders the design system; live preview shows नमस्ते मित्र with chips na→न, ma→म, ste→स्ते, mi→मि, tra→त्र before setup.
* Setup card shows Android's real enabled/selected state (it correctly reported "not selected" after Android fell back to Gboard).
* Keyboard: Ivory theme, language pills in the idle strip, Hindi composing (मित्र underlined, candidates), commit on Space;
  संस्कृतम् pill → धर्मक्षेत्रे कुरुक्षेत्रे with Sanskrit predictions. Privacy page live checks correct.
* Found and fixed on device: redundant system action bar; pills hidden behind first-run tips; Back lost scroll position; spelling guide
  taught `Ta → त` (word-initial capitals are plain capitals) — guide moved to core and tested (`SpellingGuideTest`).

**P0 found and fixed — keyboard freeze (ANR).** "VaakBoard isn't responding" appeared once right after a reinstall. Android's log:
*Input dispatching timed out … waited 5006 ms for MotionEvent UP*. Root cause: dictionaries load lazily behind a lock; the background
warm-up thread held it while indexing, and the first keystroke that needed a dictionary waited on the main thread. Measured on the
emulator after the fix: cold dictionary load **13.8 s** (software-rendered emulator; ≈0.6–1.0 s on a JVM workstation), during which the
keyboard now never waits. Fix: `Lexicons.nonBlocking` / `PredictionEngine.nonBlocking` (a loading group reads as empty, the rules
transliterate, English evidence is ignored until the Indic groups are ready, prediction stays quiet instead of caching half-loaded
indexes). Regression tests: `NonBlockingLoadTest`, `DegradedModeTest`. Re-tested on the emulator: cold start + immediate typing,
mode switches and long-press — no ANR. `adb logcat -s VaakBoard` prints the load time (a duration only, never text).

## 7. Second wave (Dec 2026) — closing the remaining items
| item | outcome | evidence |
|---|---|---|
| Freeze (ANR) | fixed (above) | `NonBlockingLoadTest`, emulator |
| Licence | **Apache-2.0** for code and hand-written data (`LICENSE`, `NOTICE`) | — |
| Corpus frequencies | 6,245 Hindi words from FrequencyWords/OpenSubtitles 2018 (CC-BY-SA-4.0, attributed in `NOTICE`); 4,755 new words, the rest re-rank curated words. Spelling variants of curated words are filtered (443); corpus-only matches are weak evidence against English (ई vs "I"); compounds and the strict round-trip use curated words only; merging keeps curated grammar tags | full suite incl. `QualityScenariosTest` unchanged |
| Sandhi | `grammar/Sandhi`: vowel (dīrgha, guṇa, vṛddhi, yaṇ, pūrvarūpa, ayādi), visarga and common consonant sandhi; offered as a suggestion in Sanskrit mode, picking it replaces both words | `SandhiTest` (28 textbook examples), `SandhiTypingTest`; emulator: राम ईश्वर → रामेश्वर, नमः ते → नमस्ते |
| Host fields | Contacts app on the emulator: phone → number layer; e-mail → Latin, `@` key, no hints/pills; Enter shows the app's "Next" | screenshots in the session |
| App polish | no keyboard pops up on launch; preview input takes raw Latin with any keyboard; ivory/umber window theme and splash | emulator |
| Still open | third-party chat/browser apps (WhatsApp, Gmail, Chrome) on a real phone; TalkBack walk-through; real-device latency | `COMPATIBILITY.md` |
