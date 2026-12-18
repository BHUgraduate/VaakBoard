# Roadmap

Ordered by dependency and value. Each wave lists objectives, where the work lives, the tests that gate it and its acceptance criteria.
Status is kept honest: **done** means implemented *and* covered by automated tests; device verification is tracked separately (Wave 5).

## Wave 0 — Audit and foundation · **done (Dec 2026)**
`docs/PRODUCT_AUDIT.md`, `FEATURE_STATUS.md`, `COMPETITIVE_ANALYSIS.md`, `DESIGN_SYSTEM.md`, `PRIVACY_AND_SECURITY.md`; local build toolchain
(JDK 21, Gradle 8.14.3, Android SDK 35) documented in `docs/TESTING.md`. Baselines recorded in the audit.

## Wave 1 — Visual and interaction transformation · **done in code, device review pending**
* Ivory/terracotta and Umber palettes (`core/theme`), contrast-tested.
* Language pills in the keyboard's idle strip (`KeyboardView`, `VaakBoardService`), hidden in sensitive fields, TalkBack-labelled.
* Companion app rebuilt (`SettingsActivity`, `Ui`): setup with live status, live preview on the real engine, section pages, privacy
  dashboard, dictionary management, voice, help, about.
* Tests: `PreviewAndExplainTest`, `ProductWaveTest`, existing layout/contrast suites. Acceptance: all green; APK builds (debug + R8).
* Known limits: not yet seen on a screen; the reference screenshot was not available to compare against.

## Wave 2 — Linguistic engine
1. **Licensed data** — *Hindi done* (FrequencyWords/OpenSubtitles, CC-BY-SA-4.0, Dec 2026). Next: DCS Sanskrit corpus for
   frequencies and n-grams; IndicCorp for a cleaner Hindi list; provenance in `NOTICE` and `DICTIONARIES.md`. Gate: `FoldAndLexiconTest` (validity, round-trip, backspace)
   over the new data; no regression in `QualityScenariosTest`.
2. **Native-speaker review** of hand-written lexicons and the 29 scenarios; turn the reviewed set into a golden file.
3. **InScript** check against the official chart; golden test of every key.
4. Golden-file test format (`data/golden/*.tsv`: input · mode · expected) so linguists can add cases without writing Kotlin.

## Wave 3 — Intelligence and productivity
1. **Sandhi** — *joining done* (vowel, visarga, common consonant; suggestion in Sanskrit mode). Next: splitting, ṇatva/ṣatva,
   optional variants, and using the splitter for protected-word detection.
2. Table-driven vibhakti/tiṅanta generation replacing the ending heuristic in `Morphology`.
3. Per-user n-gram blending with decay; learned custom transliterations from repeated manual picks.
4. Clipboard: pinned-clip edits; shift-swipe selection; word-level undo/redo stack.

## Wave 4 — Voice and advanced capabilities
1. Review-before-insert sheet for dictation (optional), partial results via `SpeechRecognizer` where the device allows it without
   RECORD_AUDIO in VaakBoard (it does not — keep the hand-off unless a permission is justified and documented).
2. Scholar packs: Vedic accents layer, grammar terminology, prosody marks.
3. Learning mode: tap a mapping chip to hear/see the rule; transliteration quiz in the companion app.
4. **Marathi** (Devanagari, nearest to existing rules), then Bengali/Gujarati via new rule tables + lexicon groups.
5. Glide typing (evaluate cost; needs a decoder over the lexicon — only after data improves).

## Wave 5 — Production excellence (release gate)
0. *Done:* ANR fix (no main-thread dictionary waits), Apache-2.0 licence, emulator verification of IME basics and field types.
1. **Device matrix** (`docs/COMPATIBILITY.md`, `TESTING.md`): low-end phone, large phone, tablet; WhatsApp, Gmail, Chrome, Docs, Telegram,
   password/OTP fields; TalkBack; font scales; rotation; process death. Every confirmed issue becomes a regression test.
2. Measure on-device latency (key → composing update), cold start, memory, battery; set budgets from the baseline.
3. Instrumentation tests for `VaakBoardService` lifecycle (`onStartInput` restart, rotation, `onUpdateSelection` races) on an emulator in CI.
4. Licence choice; production signing key; Play listing with an accurate privacy label (no data collected).
5. iOS extension restore (paused; code in history).
