# Host-app compatibility

## What the keyboard adapts to (automatic, unit-tested)
| Field (EditorInfo) | Transliteration | Suggestions | Learning | Autocorrect | Clipboard chip | Layout |
|---|---|---|---|---|---|---|
| Text / multiline | yes | yes | yes | yes | yes | letters |
| Search | yes | yes | no | yes | yes | Search action |
| Password (all variants) | no — keys pass through | no | no | no | no | letters |
| E-mail address | no | no | no | no | no | `@` key |
| URL | no | no | no | no | no | `/` and `.com` keys |
| Number / phone | no | no | no | no | no | numbers layer |
| `NO_SUGGESTIONS` / no-learning flag / incognito | yes | per flag | no | per flag | no | letters |
Enter honours the app's IME action (Go / Search / Send / Next / Done); multiline fields get a newline.

## Editor behaviours covered by simulated hosts (`HostQuirksTest`, `CompositionRobustnessTest`)
composing region ignored by the host · host never reports a composing region · no surrounding text available · cursor moved by tapping
mid-word · selection replaced on typing · host throws mid-word · fall-back mode that never uses a composing region (Settings → Compatibility mode).

## Verified on the Android 14 emulator (Dec 2026)
| app / field | result |
|---|---|
| VaakBoard's own test field (plain text) | composing, candidates, commit, pills, Sanskrit/IAST, sandhi pick ✓ |
| Contacts → name | letters, pills, Enter = "Next" ✓ |
| Contacts → phone | number layer, no pills/tips ✓ |
| Contacts → e-mail | Latin only, `@` key, no Devanagari hints, no pills ✓ (`naman@g` typed as is) |

## Must be verified by hand on a device (not yet done by the author)
| App / field | What to check |
|---|---|
| WhatsApp, Telegram, Instagram message box | compose Hindi word, backspace, suggestion tap, rotate, app switch and return |
| Gmail compose (subject, body, address) | address field is plain; body composes normally |
| Chrome address bar / forms, Google Search | URL field plain; form fields compose; WebView restarts do not drop the layer |
| Google Docs / Keep / notes | long text, cursor taps mid-word, space-bar cursor swipe |
| YouTube comments | emoji panel, suggestions |
| Password and OTP fields | no suggestions, no learning, no clipboard chip |
| Apps with custom editors (some games, remote desktops) | turn on Compatibility mode if text flickers |
Report a mismatch with the app, Android version and what happened; every confirmed issue becomes a regression test.
