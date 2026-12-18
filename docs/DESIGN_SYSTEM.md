# Design system

**Direction:** warm, refined, scholarly, contemporary. An ivory page, terracotta accent, peach highlight, warm brown-grey secondary ink;
serif display type over a clean sans body; soft 1 dp borders instead of shadows; fully rounded pills. No gradients, no glass, no dark default.

The approved reference is a mock-up with a language-pill row, an input preview, a live Devanagari output, mapping chips (`n → न`) and a
keyboard. The brief's attached screenshot was **not present in the session that implemented this**; the system below is built from the
brief's written description of it. Compare against the screenshot and adjust the tokens in one place (`core/theme/Theme.kt`) if needed.

## Tokens (single source: `core/src/commonMain/kotlin/app/vaakboard/core/theme/Theme.kt`)

| role | Ivory (light, default) | Umber (dark) | used for |
|---|---|---|---|
| `background` | `#F3EBDF` ivory | `#1B1613` | keyboard tray, app page |
| `key` | `#FFFCF7` warm white | `#2E2622` | letter keys, cards, outlined pills |
| `keyPressed` | `#F5DCCB` peach | `#4D372B` | pressed key, mapping chips, ripples |
| `functionKey` | `#E8DCCB` warm neutral | `#241D1A` | shift, backspace, layer keys |
| `label` | `#2B211A` | `#F6EEE4` | primary ink |
| `secondaryLabel` | `#6E5D50` | `#C2B1A2` | hints, captions, Roman input in chips |
| `accent` | `#AD4A26` terracotta | `#E8946A` | active pill, Enter, primary buttons, overlines |
| `onAccent` | `#FFFFFF` | `#2A1409` | ink on accent |
| `stripBackground` | `#FAF5EC` | `#221C18` | suggestion strip |
| `divider` | `#D8C9B6` | `#3B302A` | 1 dp borders, key lower edge |

Contrast is enforced by `PlatformServicesTest` (label/key ≥ 7:1, secondary/key ≥ 4.5:1, label/strip ≥ 7:1, onAccent/accent ≥ 4.5:1;
measured: Ivory 15.4 / 6.1 / 14.5 / 5.6, Umber 12.9 / 7.1 / 14.7 / 7.4). OLED and High-contrast palettes remain for those who need them.

## Type
* Display / headings: system **serif** (Noto Serif + Noto Serif Devanagari on most devices), bold for titles. Gives Devanagari the
  calligraphic stroke contrast that fits a scholarly product, at zero APK cost.
* Body / keys: system sans (Roboto + Noto Sans Devanagari). Key labels scale with the row height and Android's font scale.
* Sizes (sp): title 28, heading 19, body 15, caption 13, overline 12 (bold, +8 % tracking, accent), live output 30.
* No bundled fonts: the host app renders what the keyboard types, so bundling would only change the keyboard's own labels while adding
  ≥ 300 KB and a licence to track.

## Shape and space
* Pills: fully rounded, min 44 dp tall (touch target), 16 dp horizontal padding.
* Cards: 20 dp radius, 1 dp `divider` border, `key` fill, 16–18 dp padding. Navigation rows: 16 dp radius, 64 dp min height.
* Keys: radius 22 % of the shorter side, 1.5 dp `divider` lower edge for tactility (no blur shadow).
* Page padding 20 dp; vertical rhythm 8 / 12 / 16 dp.

## Components
| component | where | notes |
|---|---|---|
| Language pills | keyboard strip (idle) and companion preview | active = terracotta fill; inactive = outlined. On the keyboard they appear only when there is nothing to suggest, so suggestions never lose space; hidden in password / e-mail / URL / number fields |
| Mapping chip | companion preview, spelling guide | `roman → देवनागरी` on peach; produced by `RomanToDevanagari.explain`, never hand-written |
| Tag | preview | "from the dictionary", "kept in English" — tells the person *why* the output differs from the rules |
| Step row | setup card | numbered badge that turns into a terracotta ✓ when Android reports the step done |
| Setting row | all section pages | generated from `SettingsSchema`; toggles, choice pills, sliders |

## Motion
None beyond the platform ripple. The keyboard draws no animations (fast, battery-friendly, and nothing to reduce for reduced-motion users).

## Do / don't
Do keep the keyboard compact: the pill row reuses the suggestion strip instead of adding height. Don't add decoration to keys; don't
introduce a second accent colour; don't use the accent for body text (it is 4.7:1 on ivory — fine for bold overlines, not paragraphs).
