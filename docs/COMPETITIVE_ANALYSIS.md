# Competitive analysis

Researched December 2026 from vendor help pages, store listings and press coverage (sources at the end). Store listings are vendor claims;
where a claim could not be verified it is marked as such. Nothing here was benchmarked on a device.

## The field

| | Gboard | SwiftKey | Apple keyboard | Small Sanskrit/IAST apps (Rysa, "Sanskrit Keyboard", OKeyboard IAST plugin, SanskritTypist) |
|---|---|---|---|---|
| Hindi from Roman letters | yes, strong; several Hindi layouts (Google was testing a compact Hindi layout in 2025) | yes (transliteration for 12 languages incl. Hindi) | Hindi transliteration keyboard | varies |
| Sanskrit | Devanagari script input listed; **no Sanskrit transliteration rules** found | not listed among transliteration languages | no | yes — the reason these apps exist |
| IAST typing | no diacritic layer | no | no diacritics in its Hindi transliteration (user reports) | Rysa, SanskritTypist (iOS only); the OKeyboard plugin dates from 2016 and reviews say it does not work |
| Roman ↔ IAST *output* | no | no | no | rare |
| Mixed Hindi–English in one sentence | yes | yes ("multi-script typing", several languages at once) | partly | rarely |
| Learns custom transliterations | limited | Microsoft: "does not learn new transliteration maps" | — | no |
| Privacy | cloud features; federated learning | learning stays local unless you sign in; signed-in accounts periodically send word-use fragments to Microsoft | strong on-device | mostly unknown; some listings disclose tracking |
| Explains what it did | no | no | no | no |

## What users of mainstream keyboards cannot get
1. **Sanskrit spelling rules.** Gboard and SwiftKey transliterate *Hindi*: they drop final schwas and know Hindi words. Sanskrit needs the
   opposite (final virama, visarga, vocalic ṛ, `jñ`, anusvara before sibilants). Typing `dharmakshetre kurukshetre` or `vidyām` into a
   Hindi transliterator produces Hindi spellings.
2. **IAST as a first-class script** — both typing it (long-press and a full layer) and producing it from plain ASCII.
3. **Predictability.** Statistical transliteration silently changes output; scholars need to know *why* a word came out as it did.
4. **A keyboard that provably cannot phone home.** Mainstream keyboards offer settings; none can show "Android itself blocks my network".

## Where the small Sanskrit apps fall short
Old (2016-era) plugins that require a host keyboard and no longer work; iOS-only options; little or no Hindi/English everyday support,
so nobody keeps them as their daily keyboard; no prediction or autocorrect worth the name.

## VaakBoard's position
*An everyday keyboard first, with the Indic and Sanskrit depth the big keyboards do not have.*

| Differentiator | Status in VaakBoard | Evidence |
|---|---|---|
| Separate, rule-correct Sanskrit mode (virama, visarga, ṛ, jñ, kṣ, retroflex harmony) alongside natural Hinglish | done | `TransliterationMatrixTest`, `RegressionTranslitTest`, `HinglishRegressionTest` |
| IAST in, IAST out, explicit diacritics never overruled by the dictionary | done | `RegressionTranslitTest` (`ṭīkā`, `pañca`) |
| Transliteration that explains itself (`ste → स्ते`, "from the dictionary") | done (companion preview, spelling guide) | `PreviewAndExplainTest` — the explanation is the conversion |
| Autocorrect that never touches dictionary words, compounds, names, sandhi forms, IAST | done | `ConservativeCorrectionTest` |
| Learns your picks and custom spellings, on device | done | `UserDictionary`, Dictionary page |
| No network permission; privacy checked live on screen | done | manifest; Privacy page reads the installed permission list |
| Voice honest about Sanskrit | done | `VoicePlanner` tests; Voice page queries the device's recogniser |

## Where VaakBoard is behind (be honest in any comparison)
* **Vocabulary size and frequency data** — mainstream keyboards train on web-scale corpora; VaakBoard ships ≈33 k hand-written and
  generated entries with hand-set frequencies. This is the largest quality gap.
* **Glide typing**, GIF/sticker search, cloud sync, translation — absent (GIF search and sync would need the network, which VaakBoard
  deliberately lacks).
* **Device validation** — Gboard is tested on thousands of devices; VaakBoard's host-app matrix (`docs/COMPATIBILITY.md`) is still unfilled.
* **Languages** — Gboard offers 22+ Indic languages; VaakBoard does Hindi, Sanskrit, English, IAST well and nothing else yet.

## Opportunities, ranked (feed into `docs/ROADMAP.md`)
1. Licensed Hindi frequency list + DCS Sanskrit corpus → ranking and prediction quality (biggest lever).
2. Sandhi-aware Sanskrit suggestions (joining and splitting) — no competitor has it.
3. Institutional packs (Vedic accents, grammar terminology) for Sanskrit universities.
4. Device compatibility pass and published results.
5. Marathi (same script, closest to existing rules), then other scripts via the same pipeline.

## Sources
* Google — [An easier way to type in Hindi and 10 other Indian languages](https://blog.google/topics/google-asia/an-easier-way-to-type-in-hindi-and-10/); [Gboard for Android gets new languages and tools](https://blog.google/products-and-platforms/products/search/gboard-android-gets-new-languages-and-tools/)
* Android Authority — [Gboard new Hindi layout](https://www.androidauthority.com/gboard-new-hindi-layout-3576645/)
* Unicode — [Fixing Input Methods for Abugida Scripts (slides)](https://www.unicode.org/events/utw/documents/slides/Fixing-Input-Methods-for-Abugida-Scripts.pdf)
* Apple Community — [Enhancements to Hinglish Keyboard to Support ISO 15919](https://discussions.apple.com/thread/8086171)
* Microsoft — [Transliteration in SwiftKey for Android](https://support.microsoft.com/en-us/topic/which-languages-support-transliteration-and-how-does-it-work-in-microsoft-swiftkey-for-android-00819751-f597-4f17-b38c-3d2e1a8c946e); [SwiftKey privacy questions](https://support.microsoft.com/en-gb/swiftkey-keyboard/microsoft-swiftkey-keyboard-privacy-questions-and-your-data); [Sharing your typing data FAQ](https://support.microsoft.com/en-us/topic/d737059d-8810-448e-b376-9af56171a37d); [SwiftKey 7 India features](https://news.microsoft.com/en-in/features/swiftkey-7-toolbar-launch-india-features/)
* Store listings — [Sanskrit Keyboard plugin (IAST)](https://play.google.com/store/apps/details?id=klye.plugin.sa1); [Rysa](https://play.google.com/store/apps/details?id=tech.rysa.app); [Sanskrit Keyboard stats](https://android-stats.com/d/com.sanskrit.keyboard.for.android); [Type Devanagari / SanskritTypist](https://apps.apple.com/app/type-devanagari/id6450332512)
