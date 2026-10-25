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
