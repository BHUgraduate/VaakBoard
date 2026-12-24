# VaakBoard — वाक् → विचार → लेखन

**The keyboard for writing Hindi and Sanskrit naturally.** Type the way you already do — `namaste mera naam abhishek hai`,
`saṃskṛtam`, `shaanti`, `jnanam` — and get correct Devanagari. Switch to IAST for scholarly text. Mix in English without
fighting the keyboard. Nothing you type ever leaves your device.

## Download

**[⬇ Download VaakBoard 0.3.0 (APK, 395 KB)](https://github.com/BHUgraduate/VaakBoard/releases/download/v0.3.0/VaakBoard-0.3.0.apk)** · [all releases](https://github.com/BHUgraduate/VaakBoard/releases)

Android 8.0 or newer. Open the file on your phone, allow your browser or file manager to install unknown apps, then open VaakBoard and follow the two set-up steps. This is a test build signed with a debug key, not a Play Store release.

> **Status: v0.3 — tested engine, Android app run on an emulator, not yet on a physical phone.**
> The engine (`core/`) has 266 automated tests. The app builds (debug and R8 release) and was exercised on an Android 14 emulator by
> tapping real keys in real text fields (see `docs/PRODUCT_AUDIT.md` §6–7 and `docs/COMPATIBILITY.md`). Third-party chat and browser
> apps, TalkBack and real-device performance are still to be verified on a phone.

## What it does

| | |
|---|---|
| **Latin → Devanagari** | Lenient: `shanti`, `shaanti`, `śānti`, `shānti` all give शान्ति/शांति. No scheme to memorise. |
| **Hindi / Hinglish aware** | Schwa deletion in verbs (`karna`→करना, `lagta`→लगता), nasal endings (`hain`→हैं, `doston`→दोस्तों), final-ā (`mera`→मेरा). |
| **Sandhi** | In Sanskrit mode the joined form of the last two words is offered as you type (`namah te` → नमस्ते, `rama ishvara` → रामेश्वर); vowel, visarga and common consonant sandhi. |
| **Sanskrit** | Strict mode: virama on final consonants, visarga (`ramah`→रामः), ṛ between consonants (`krta`→कृत), anusvara before sibilants, `jñ`, `kṣ`, conjuncts. |
| **IAST** | First-class: every IAST letter on its own layer *and* long-press on the Latin keys; an IAST **output** mode (`samskrtam`→saṃskṛtam). |
| **Five input modes** | Hindi · Sanskrit · English · IAST · Devanagari (standard InScript). One tap or swipe on the language key to switch. |
| **Mixed typing** | `aaj I am studying Sanskrit grammar.` → आज I am studying Sanskrit grammar. English stays English; e-mails and URLs are restored to Latin automatically. |
| **Prediction & word history** | Pluggable sources: n-gram, known phrases/verses, Sanskrit case/verb grammar, compound completion, personal vocabulary. Every word you type is remembered on-device and offered again from its first letters (Latin or Devanagari). A scrollable chip strip shows up to 12 suggestions; ⌄ opens them all. |
| **Autocorrect that does little** | Never touches dictionary words, compounds, names, Vedic marks or long words. Ambiguous fixes are skipped. Backspace undoes any correction and teaches it to leave the word alone. |
| **Gestures** | Slide on space to move the cursor · slide left on ⌫ to delete words · hold ⌫ to repeat (then word-wise) · slide on the language key to change language · long-press with magnifier for IAST/alternates · double-space → । |
| **Layers & panels** | Letters, numbers, symbols, IAST, InScript · emoji (≈210), ≈390 scholarly symbols in 9 categories (Indic & Vedic marks, IAST/ISO letters, punctuation, currency, math, arrows, Greek, IPA, sub/superscripts), clipboard history with Select all / Cut / Copy / Paste and a one-tap paste chip. |
| **Phone → tablet** | Adaptive geometry: one-handed, key-width caps and centring on tablets, optional split on landscape tablets, font-scale aware. |
| **Voice** | Hands off to the device's speech recogniser; the result is held until the text field is back, then inserted. Honest about Sanskrit: if the device has no Sanskrit recogniser it says so, dictates in Hindi, and snaps unknown words to known Sanskrit ones. |
| **Companion app** | Set-up with live status (enabled / selected), a live preview that runs the real engine before you enable anything — language pills, output, and chips explaining each syllable (`ste → स्ते`) — plus pages for languages, look & feel, typing, dictionary & shortcuts, voice, clipboard, a privacy dashboard that reads the app's permissions live, accessibility and help. |
| **Privacy** | No INTERNET permission. Password/e-mail/URL/number fields get a plain keyboard with no learning. No backups. See [docs/PRIVACY_AND_SECURITY.md](docs/PRIVACY_AND_SECURITY.md). |

## Repository layout

```
core/       Kotlin Multiplatform (JVM + Apple targets). All typing intelligence. No Android imports. 249 tests. This is the product.
android/    Thin Android IME shell: InputMethodService, canvas keyboard view, panels, settings/onboarding.
docs/       Architecture, transliteration & Unicode decisions, privacy, dictionaries, testing, roadmap.
tools/      gen_hindi_verbs.py — generates the Hindi verb-inflection lexicon.
```

`core` is deliberately platform-free so the identical engine can be reused by an iOS keyboard extension (via Kotlin
Multiplatform or a Swift port) — see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Build and test

```bash
# the engine (needs JDK 17+; tested with 21)
gradle :core:test

# the Android app (needs the Android SDK, JDK 17) — NOT yet verified end to end
cd android && gradle :app:assembleDebug
```

CI (`.github/workflows/ci.yml`) runs both. The Android job is the first real build of that module: expect to fix small
problems the first time it runs (resource linking and manifest merging are the parts no one has exercised).

## What is and isn't verified

Verified by automated tests on the JVM (`gradle :core:jvmTest`, 249 tests):

* ≈1,500 generated consonant×vowel and consonant×consonant transliteration cases against an independent oracle; 49 hand-written
  everyday spellings plus the Hindi/Sanskrit headword suites; every bundled word round-trips Devanagari→IAST→Devanagari; spelling variants converge on one key.
* The full `InputSession` against a faithful fake editor: composing, commit, undo-on-backspace, selection, multiline, Enter, cursor
  moves, password/e-mail/URL/number fields, incognito, host failure (the session never throws and never loses typed text).
* 29 realistic typed scenarios (Hindi, Gītā verses, mantras, IAST, mixed language, URLs, e-mails, numbers, emoji) with reviewed expected output.
* Layout geometry on 12 device sizes × 3 font scales × every layer × all hand modes (>3,000 combinations): keys stay in the window,
  never overlap, never shrink below minimum sizes. Gesture state machines under a fake clock. Theme contrast (WCAG).
* Latency on the JVM (this sandbox, 4 cores): median keystroke **0.06 ms**, p99 **0.47 ms**; suggestion strip median 0.1 ms; cold
  dictionary load ≈ 0.2–0.5 s. **These are not phone numbers** — see [docs/TESTING.md](docs/TESTING.md).

Verified less strongly, or with a known gap:

* The Android module **type-checks** against Android 15's framework API (using stubs for three AndroidX classes). That catches API
  misuse; it does not prove the app installs, renders, or behaves. Nobody has seen it on a screen.

**Not verified at all** (needs a device): behaviour in WhatsApp, Gmail, Chrome, Google Docs, Instagram, Telegram, Microsoft apps;
TalkBack; haptics; real-device latency, memory and battery; font rendering of conjuncts and Vedic marks across OEM fonts;
the voice hand-off. [docs/TESTING.md](docs/TESTING.md) contains the compatibility checklist to run before any release.

## Known platform limitations (and what VaakBoard does instead)

* **No Sanskrit speech recognition** in mainstream recognisers → falls back to Hindi and tells the user.
* **Fonts**: a keyboard emits Unicode, never fonts; the host app picks the font. Rare Vedic marks may show as boxes in apps
  whose font lacks them — nothing a keyboard can fix. VaakBoard emits only canonical, valid sequences (tested).
* **Floating keyboard**: Android does not let an IME window float. Split layout on landscape tablets is supported; floating is not.
* **GIF search** is intentionally absent: it requires sending queries to a server.
* **Clipboard**: Android only lets the active keyboard read the clipboard; history is opt-in, in-memory, expiring, and skips sensitive clips.
* **InScript** table was written from memory of the government-standard layout; compare it against the official chart before relying on it.
* **Hardware keyboards**: basic printing keys, Space, Enter, Backspace; no shortcuts yet.
* **iOS / iPad**: paused until a Mac is available. The engine is already Kotlin Multiplatform (it compiles natively for iOS and macOS and its tests passed natively in CI), and a Swift keyboard extension that archived successfully was written, then removed from this branch; it is preserved in git history (commits `61bfe23` … `bc3533b`) and can be restored with `git revert` of the commit that removed `ios/`. Apple limits to plan for: no microphone in keyboards, Full Access needed for clipboard and haptics, no composing region, and an unsigned `.ipa` must be re-signed with your own Apple ID.
* **Word lists are small seeds** (≈2,100 Hindi of which ≈1,650 are generated verb inflections, ≈420 Sanskrit, ≈130 names, 15,000 English). Out-of-dictionary words still
  transliterate by rule; prediction quality is bounded by the corpus. See [docs/DICTIONARIES.md](docs/DICTIONARIES.md).
* **Sanskrit grammar**: case/verb tendencies are a heuristic over endings; there is no sandhi engine. ashtadhyayi.com was suggested as a
  reference but was not reachable from the build environment, so it was not used (see roadmap).

## Documentation

* [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — modules, data flow, how to plug in a better model
* [docs/TRANSLITERATION.md](docs/TRANSLITERATION.md) — the rules, the decisions behind them, Unicode behaviour
* [docs/PRIVACY_AND_SECURITY.md](docs/PRIVACY_AND_SECURITY.md) — threat model and exactly what is stored
* [docs/DICTIONARIES.md](docs/DICTIONARIES.md) — data sources, licences, formats, how to extend
* [docs/AUDIT.md](docs/AUDIT.md) — production audit: every defect found, how it was fixed, what is left
* [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md) — per-field behaviour and the manual host-app matrix
* [docs/TESTING.md](docs/TESTING.md) — what the tests cover, performance, manual compatibility matrix
* [docs/ROADMAP.md](docs/ROADMAP.md) — waves, acceptance criteria, what is next
* [docs/PRODUCT_AUDIT.md](docs/PRODUCT_AUDIT.md) — product audit against the brief, decisions (package name), baselines
* [docs/FEATURE_STATUS.md](docs/FEATURE_STATUS.md) — every feature classified: verified / incomplete / missing
* [docs/COMPETITIVE_ANALYSIS.md](docs/COMPETITIVE_ANALYSIS.md) — Gboard, SwiftKey, Apple, Sanskrit apps; where VaakBoard leads and lags
* [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) — ivory/terracotta tokens, type, components

Licensed under the **Apache License 2.0** (`LICENSE`). Third-party data keeps its own licence — see `NOTICE` (the Hindi frequency
list `hindi_freq.tsv` is CC-BY-SA-4.0).
