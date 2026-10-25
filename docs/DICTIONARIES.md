# Dictionaries and corpora

All bundled data is small **seed data**. The engine does not depend on completeness: unknown words still transliterate by rule. Better data
improves ranking, prediction and Hinglish accuracy without code changes.

| file | entries | origin |
|---|---|---|
| `lexicon/hindi.tsv` | ≈270 | hand-written common words |
| `lexicon/hindi_more.tsv` | ≈290 | hand-written (pronoun forms, time, numbers, family, places, food, adjectives, interjections) |
| `lexicon/hindi_verbs.tsv` | ≈1,670 | **generated** by `tools/gen_hindi_verbs.py` from verb stems and paradigms (infinitive, habitual, future, subjunctive, perfective incl. irregulars) |
| `lexicon/sanskrit.tsv` | ≈420 | hand-written, tagged with case/verb class for the grammar source |
| `lexicon/names.tsv` | ≈130 | hand-written persons, deities, places |
| `lexicon/english.tsv` | 15,000 | `popular-english-words` (ISC) top 15k lowercase words, Zipf-scaled — see `NOTICE` |
| `corpus/hindi.txt`, `corpus/sanskrit.txt` | ≈60 + ≈70 lines | hand-written sentences, Gītā/Upaniṣad/Veda verses and mantras (public domain texts) |
| `corpus/phrases.txt` | ≈20 | well-known multi-word units |

Formats: `word<TAB>frequency(1–1000)<TAB>tag,tag` (tags optional; Sanskrit uses `nom acc ins dat abl gen loc voc verb adv ind pron adj cmp`);
corpora are one sentence per line. Hand-written Devanagari was proof-read by the author only — **have a native speaker review it** before release.

## Extending
1. Drop a larger frequency list in as `lexicon/hindi_extra.tsv` and add it to `Lexicons.bundled` (`Lexicon.merge`).
2. Add sentences to `corpus/*.txt` to improve next-word prediction.
3. Users extend their own at run time (Settings → Dictionary), with TSV import/export.

## Sources that would be valuable (not included; check licences first)
Hindi: a Wikipedia/IndicCorp-derived frequency list; Sanskrit: DCS (Digital Corpus of Sanskrit) and the Monier-Williams stem list for
inflection generation. Sanskrit grammar rules for a proper sandhi/vibhakti engine would come from the Aṣṭādhyāyī; ashtadhyayi.com
was suggested but could not be reached from the build environment, so nothing from it is used.
