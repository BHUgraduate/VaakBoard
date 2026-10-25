# Transliteration and Unicode decisions

## Principle
Users do not choose a scheme; they type, and the engine reads *all* of ITRANS-style capitals, IAST diacritics, and everyday
spellings in the same word. IAST (any diacritic present) switches the word to strict IAST semantics.

## Two styles
| | HINDI | SANSKRIT |
|---|---|---|
| word-final consonant | bare (`ghar`→घर) | with virama (`sat`→सत्) |
| final single `a` | long (`mera`→मेरा), except after a conjunct (`ratna`→रत्न) | short; `aa` for ा |
| nasal before consonant | anusvara before stops/sibilants (`mandir`→मंदिर) | only before sibilants/h (`hamsa`→हंस); `anya`→अन्य stays conjunct |
| final `h` after vowel | ह | visarga ः (`ramah`→रामः) |
| verb endings `-na/-ne/-ta/-te/-ka` after a cluster | inner schwa kept (`karna`→करना) | literal conjunct |
| `ei`/`ain`/`oon`/`on` finals | में, हैं, हूँ, दोस्तों | literal |
| `ṛ` | explicit `ṛ`/`RRi` only | also an `r` between two consonants (`krta`→कृत, `prthvi`→पृथ्वी) |

The literal reading is always offered as a lower-ranked alternative; users can pick it from the strip.

## Ambiguities that cannot be solved by rules (and what is done)
* `ch`: च (everyday) vs छ (IAST). Everyday by default; IAST semantics when the word contains any IAST letter; `chh` and `cch` (च्छ) always unambiguous.
* `jn`/`jñ` → ज्ञ (the conventional reading) even in IAST-flavoured words.
* `sh` → श; ष needs `Sh`/`shh`/`ṣ`; the dictionary usually resolves it (`abhishek`→अभिषेक).
* Hiatus (`o`+`o`) reads as ऊ; ड़/ढ़ have no IAST letter (printed as ḍ/ḍh, which is lossy in the Devanagari→IAST direction).
* The retroflex/dental difference (`varenyam`→वरेण्यम्) is unknowable without a dictionary entry.
* Hindi medial schwa (`lagta` vs `shakti`) is decided by a small whitelist of verb-ending patterns; everything else is a conjunct.

## Fold (`RomanFold`)
Lexicon lookup does not compare spellings; it compares **folded keys** — length-less vowels (`aa`→`a`, `ee`→`i`), ṛ→`ri`, ṃ/ṅ/ñ/ṇ→`n`,
ṭ/ḍ→`t`/`d`, ś/ṣ/`sh`→`sh`, `gy`/`jñ`→`jn`, `w`→`v`, `f`→`ph`. Candidates are retrieved by a schwa-less, h-less skeleton plus one
deletion (SymSpell-style) and then re-scored by a weighted edit distance in which schwa and `h` are cheap to drop (Hindi: 0.15,
Sanskrit: 0.35) and a↔e is cheap (`rehna`/`rahna`).

## InScript
The on-screen and hardware Devanagari layout follows the standard INSCRIPT arrangement, entered from memory of the official chart; it has not been
compared against the standard, and the on-screen version omits `, .` (reachable from the punctuation key and the number layer).

## Unicode output rules
* All output is **NFC**. Nukta letters are **base + U+093C** (क़ = क + ़), never the precomposed U+0958–095F compatibility forms.
* Conjuncts are written as consonant + **virama** + consonant (U+094D); rendering them as ligatures is the font's job.
* No ZWJ/ZWNJ is ever inserted automatically (they change rendering and break search/copy).
* IAST letters are precomposed (ṛ U+1E5B, ṝ U+1E5D, ṣ U+1E63 …); decomposed input is accepted and normalised. `m̐` is m + U+0310.
* Danda ।, double danda ॥, avagraha ऽ, Om ॐ, Vedic accents U+0951–0954, Vedic extensions U+1CD0–1CFA and Devanagari Extended U+A8E0–A8FF are emitted as their proper code points.
* Every string produced by the transliterator is checked by `DevanagariValidator` in tests (no dangling matra, double matra, virama after vowel, …).
* **Backspace** removes one code point in Devanagari (so a wrong vowel sign can be fixed without retyping the consonant), a whole emoji
  (ZWJ sequences, skin tones, flags, variation selectors), and base+marks for decomposed Latin.
* **Digits** stay ASCII unless "Devanagari digits" is on.

## Smart punctuation
`.` directly after a Devanagari word → `।`; a second `.` → `॥`; `|` → `।`, `||` → `॥`; double space after a Devanagari word → `। `.
Not applied in IAST/English modes, after Latin or digits (`2.5`, `Rs.`, `www.`), or inside e-mails and URLs.
