# Testing

```bash
gradle :core:test          # 157 tests, ≈30 s
```

## What the automated suites cover (all in `core/src/test`)
| suite | what it proves |
|---|---|
| `TransliterationMatrixTest` | every IAST consonant × every vowel sign (462) and every consonant pair (>1,000) against an independent oracle; 49 everyday spellings; finals; nukta; decomposed input |
| `FoldAndLexiconTest` | spelling variants converge; headwords from the brief; **every bundled word survives IAST round-trip**; hostile input never throws |
| `SessionTest`, `QualityScenariosTest` | key-by-key typing: composing, undo, danda, mixed language, e-mail/URL, fields, incognito, shortcuts, host failure, compat mode |
| `UnicodeTest` | validator accepts/rejects, NFC, Backspace on emoji/flags/ZWJ families, every symbol is assigned Unicode, Vedic marks are combining marks |
| `PredictionTest`, `AutocorrectTest` | Sanskrit subject→object→verb, Gītā continuation, protection of compounds/mantras/names, ambiguity refusal |
| `LayoutTest` | 12 device sizes × 3 font scales × every layer × 3 hand modes: in-window, no overlap, min sizes, height budget, tablet cap/centre/split, insets, accessibility labels, required keys present, no unreachable features |
| `GestureTest` | long-press popups, slide-to-select, space-bar cursor, backspace repeat → word delete, language key tap/swipe/menu, two fingers, cancel |
| `PlatformServicesTest`, `FieldAndCompatTest` | privacy policy, clipboard filters/expiry, voice honesty, settings round-trip/corruption, theme contrast (WCAG), Android `inputType` mapping, compat editor |
| `PerformanceTest` | budgets: cold start, p50/p99 per keystroke, strip latency, memory, no slowdown over a long session |

`QualityScenariosTest` is the regression record of "actually use the keyboard": if one of its outputs changes, a person should read the new
output and decide whether it is better before updating the expectation.

## Measured performance (JVM, 4-core sandbox, JDK 21 — not a phone)
* keystroke: p50 0.06 ms, p90 0.24 ms, p99 0.47 ms (outliers up to ≈40 ms are JIT/GC on the JVM)
* suggestion strip: p50 0.1 ms, p99 4 ms
* cold load of all dictionaries: ≈0.2–0.5 s (English list skips the Roman index; it was 0.47 s before)
Phone numbers will differ (ART, slower cores). Measure on a low-end device before release; the engine is single-threaded and allocation-light in the hot path.

## Android shell: what is checked
The module is type-checked by compiling its sources against `org.robolectric:android-all` (Android 15) with stubs for `ExploreByTouchHelper`,
`ViewCompat`, `AccessibilityNodeInfoCompat`. That finds API misuse (it found one). It does not run anything.

## Manual compatibility checklist (must be run on devices; not yet done)
For each: type `namaste mera naam abhishek hai.`, then `dharmakshetre kurukshetre` (Sanskrit), then an e-mail address, then Backspace through it, then move the cursor mid-word and continue.

| app / field | composing OK | cursor jump | Enter/Send | undo | notes |
|---|---|---|---|---|---|
| WhatsApp (chat) | ☐ | ☐ | ☐ | ☐ | |
| Messages | ☐ | ☐ | ☐ | ☐ | |
| Gmail compose body / To | ☐ | ☐ | ☐ | ☐ | To = e-mail field |
| Chrome address bar / search / web form / `<textarea>` | ☐ | ☐ | ☐ | ☐ | WebView editors: try *Compatibility mode* |
| Google Docs | ☐ | ☐ | ☐ | ☐ | known source of composing-region bugs in every IME |
| Instagram / Telegram / YouTube comments | ☐ | ☐ | ☐ | ☐ | |
| Microsoft Word / Outlook / Teams | ☐ | ☐ | ☐ | ☐ | |
| Notes, password field, number field, multiline | ☐ | ☐ | ☐ | ☐ | password: nothing learned, nothing suggested |

Also: TalkBack explore-by-touch on the keys and strip; font scale 130 %/160 %; phone portrait/landscape; tablet portrait/landscape/split;
one-handed left/right; dark/light/OLED/high-contrast; rendering of `क्ष ज्ञ श्र द्य द्ध त्र` and `अ॒ग्नि॒मी॑ळे` in the host app's font.
