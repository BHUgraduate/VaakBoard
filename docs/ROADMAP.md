# Roadmap

Ordered by value to a Sanskrit/Hindi writer, not by effort.

1. **Run it.** Build the APK in CI, install on three devices (low-end phone, large phone, tablet), fix whatever the first real run breaks,
   fill the compatibility matrix in `docs/TESTING.md`, measure real latency/memory/battery.
2. **Bigger, reviewed data.** Native-speaker review of the seed lexicons; import a large Hindi frequency list and a Sanskrit corpus
   (DCS / similar, with licences checked); grow the n-gram corpora. This is the single biggest quality lever.
3. **Sanskrit grammar engine.** Replace the ending-heuristic in `Morphology` with a table-driven vibhakti/tiṅanta generator and a
   sandhi splitter/joiner implementing the Aṣṭādhyāyī rules (ashtadhyayi.com is the suggested reference; it was not reachable when v0.1 was written).
   Use it for compound completion with real sandhi, protected-word detection, and context-aware suggestion of agreeing forms.
4. **Selection gestures** (shift-swipe to select), word-level undo history, user-defined long-press sets.
5. **iOS keyboard extension** reusing `core` via Kotlin Multiplatform (replace `java.text.Normalizer`; everything else is common Kotlin).
6. **Personalisation depth:** per-user n-gram blending with decay, learned custom transliterations from repeated manual picks.
7. **Optional neural ranker** behind the `CandidateSource` interface — on-device only; any server-side feature must be opt-in and explained.
8. Hardware-keyboard shortcuts, split/one-handed refinements, larger emoji set with search, theme polish.
