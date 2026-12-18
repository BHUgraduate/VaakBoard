# Privacy model

A keyboard sees everything. VaakBoard is built so that this is not a risk you have to take on trust.

## What the app is able to do
* **Nothing over the network.** The Android manifest declares no `INTERNET` and no `ACCESS_NETWORK_STATE` permission, so the
  operating system itself prevents any connection. Check `android/app/src/main/AndroidManifest.xml`.
* **No microphone access.** Voice typing opens the *system* speech recogniser's own screen; VaakBoard receives only the final text.
  What that recogniser sends to its provider is that provider's policy, not VaakBoard's — the app says so at the point of use.
* **No analytics, no crash reporting, no telemetry.** `Diagnostics` keeps in-memory counters and timings (never text) for local profiling.
* **No backups.** `allowBackup=false` and data-extraction rules exclude all settings and files from cloud backup and device transfer.

## What is stored, where, and why
| data | where | when written | erase |
|---|---|---|---|
| settings | app-private SharedPreferences | on change | uninstall / clear data |
| personal dictionary (words you added, words learned, **typed-word history** of up to 4,000 words with the letters you typed for them, custom transliterations, shortcuts, language choices, next-word pairs) | `files/user_dictionary.tsv`, app-private, plain text you can export and read | when the keyboard hides, never per keystroke | Settings → Privacy → Erase learned words; Dictionary → remove |
| pinned clips, recent emoji/symbols | app-private SharedPreferences | on change | remove / clear |
| clipboard history (on by default, can be turned off) | **memory only**, expires (default 60 min) | – | disappears when the keyboard process ends |

Typed text is **not** logged, cached or stored; only individual *words* the user actually committed are counted, and only when learning is allowed.

## Where learning is disabled (enforced in `core/privacy/FieldPolicy`, unit-tested)
Password (all variants, including numeric PIN), e-mail, URL, number, phone/date fields get a plain keyboard: no transliteration state,
no suggestions, no autocorrect, no learning, no clipboard capture. Search fields and `NO_SUGGESTIONS` fields do not learn.
Editors that set `IME_FLAG_NO_PERSONALIZED_LEARNING` (incognito tabs, private modes) disable learning and clipboard capture.
`TYPE_NULL` editors are treated as no-suggestion.

## Clipboard
On by default so copy/paste works out of the box (Settings → Clipboard turns it off). It skips clips marked sensitive by Android, clips copied in sensitive fields, and anything that looks like an OTP/PIN,
card number (Luhn), API token or private key. Unpinned clips expire; only clips you pin are persisted.

## Failure behaviour
If the engine ever throws, the keyboard commits the Roman text typed so far and carries on. A failed disk write is ignored.

## What is *not* protected
A user with root or a compromised device can read app-private files. The personal dictionary is plain text by design (portability,
inspectability); at-rest protection is Android file-based encryption.

## Inventory (kept in sync with the code; re-checked 2026-12)

### Network connections
**None.** No code path opens a socket, and the manifest requests no `INTERNET` / `ACCESS_NETWORK_STATE` permission, so the OS rejects any
attempt. The only component that may use the network is the *system* speech recogniser, a separate app the user chose, reached through
`RecognizerIntent` (see Voice below). The companion app's Privacy page reads the installed package's permission list at run time and
shows it, so a build that ever adds a permission would say so on screen.

### Permissions
| permission | requested | why |
|---|---|---|
| `BIND_INPUT_METHOD` | protects the service (required of every IME; held by the system, not by VaakBoard) | lets only Android bind the keyboard |
| anything else | **none** | haptics use `View.performHapticFeedback` (no `VIBRATE`), sound uses `AudioManager.playSoundEffect`, voice uses the recogniser's own UI |

`<queries>` declares `RECOGNIZE_SPEECH` and `GET_LANGUAGE_DETAILS` only, so the app can see whether a recogniser exists (package visibility).

### External SDKs and services
| dependency | purpose | network | data |
|---|---|---|---|
| Kotlin stdlib | language runtime | no | — |
| `androidx.customview` (+ `androidx.core`, transitive) | `ExploreByTouchHelper` for TalkBack on canvas-drawn keys | no | — |
| System speech recogniser (user's choice, e.g. Google) | dictation, only when the mic key is pressed | **its own policy** | audio goes to that app, VaakBoard gets text |

No analytics, crash-reporting, advertising, A/B or remote-config SDK exists in the dependency graph (`android/app/build.gradle.kts` has one
`implementation` line besides `:core`).

### Components exposed to other apps
| component | exported | guard |
|---|---|---|
| `VaakBoardService` | yes (required) | `android:permission="android.permission.BIND_INPUT_METHOD"` |
| `SettingsActivity` | yes (launcher) | shows settings; accepts no data from intents |
| `VoiceActivity` | **no** | started only by the keyboard |

### IME-specific risks and how they are handled
| risk | handling |
|---|---|
| Learning secrets typed in password / OTP fields | `FieldPolicy` disables transliteration state, suggestions, learning and clipboard capture for every password variant, e-mail, URL, number, phone, date; `IME_FLAG_NO_PERSONALIZED_LEARNING` (incognito) disables learning; unit-tested in `PrivacyTest` |
| Clipboard leakage | history is opt-out, **memory only**, expires; skips `IS_SENSITIVE` clips, clips copied in sensitive fields, OTP/PIN, Luhn-valid card numbers, API-token and private-key shapes; only pinned clips persist |
| Personal dictionary exfiltration via backup | `allowBackup=false`, `fullBackupContent=false`, `dataExtractionRules` exclude everything |
| Another app reading the dictionary | app-private `filesDir`; export only through the system file picker the user drives |
| Malicious import file | `UserDictionary.importTsv` is tolerant: malformed lines skipped, entries normalised and capped; nothing is executed |
| Live preview in the companion app learning test text | `TypingPreview` runs the session with learning off on a throw-away dictionary (`PreviewAndExplainTest`) |
| Engine exception inside a host app | `InputSession.safely` commits the typed Roman text and swallows the error; the host never sees an exception |
| Voice result inserted in the wrong field | dictation is held until the keyboard is visible in a live field, inserted once, dropped after 2 minutes |

### Data deletion
Privacy page → *Erase learned words* (keeps words the person added) or *Erase all VaakBoard data* (dictionary, shortcuts, custom spellings,
pinned clips, recents). The running keyboard reloads its dictionary the next time it is shown. Known gap: pinned clips already loaded by a
running keyboard stay in its memory until the keyboard process restarts.
