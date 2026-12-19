#!/usr/bin/env python3
"""Imports a word-frequency list into a VaakBoard lexicon file, with provenance.

    python3 tools/import_frequency.py hi_full.txt --min-count 5 \
        --out core/src/commonMain/resources/lexicon/hindi_freq.tsv

Input: one "word<SPACE>count" per line, most frequent first (the FrequencyWords format).
Source used for hindi_freq.tsv: FrequencyWords by Hermit Dave, content/2018/hi/hi_full.txt
(https://github.com/hermitdave/FrequencyWords), built from OpenSubtitles 2018 (http://opus.nlpl.eu/OpenSubtitles2018.php).
Content licence: CC-BY-SA-4.0 — the generated file is therefore CC-BY-SA-4.0 too (see NOTICE); VaakBoard's code is not affected.

Kept: NFC, Devanagari letters only, structurally valid (no two vowel signs in a row, no matra after virama, no leading sign),
count >= --min-count, 1..20 characters. Two noise filters apply to words that are NOT already in the curated lexicon:
  * spelling variants: same letters as a curated word up to vowel length, anusvara/candrabindu and nukta (मै for मैं,
    धन्यवद for धन्यवाद) — subtitle corpora are full of these, and admitting them would stop autocorrect from fixing them;
  English written in Devanagari (ई "I", मीटिंग "meeting") is NOT filtered here — a phonetic filter cannot tell मालिक from
  "malik" or बीच from "beach". Instead every imported word is tagged `corpus`, and the engine treats a corpus-only match
  as weak evidence against an English reading (TransliterationEngine, CORPUS_ENGLISH_COST).
Frequencies are squared-log-scaled to 1..1000 (the most frequent word gets 1000) so they
merge with hand-set seed frequencies; where a word is in both, the higher value wins (manifest rule).
"""
import argparse
import math
import re
import sys
import unicodedata

LETTERS = re.compile(r"^[ऀ-ॣॱ-ॿ]+$")          # Devanagari block without danda/digits/abbreviation sign
BAD_SEQUENCE = re.compile(
    "[\u093e-\u094c\u0962\u0963\u0955-\u0957][\u093e-\u094c\u0962\u0963\u0955-\u0957]"   # two vowel signs
    "|\u094d[\u093e-\u094c]|[\u093e-\u094c]\u094d"                                        # sign next to virama
    "|^[\u093e-\u094d\u0901-\u0903\u093c]"                                                # starts with a sign
    "|[\u0901-\u0903]{2}|\u094d$"                                                         # doubled marks, trailing virama (Hindi)
)


SKELETON = str.maketrans({"ी": "ि", "ू": "ु", "ई": "इ", "ऊ": "उ", "आ": "अ", "ा": None, "ं": None, "ँ": None, "़": None,
                          "ै": "े", "ौ": "ो", "ऐ": "ए", "औ": "ओ"})


def skeleton(w):
    return unicodedata.normalize("NFD", w).translate(SKELETON)


CONS = dict(zip("कखगघङचछजझञटठडढणतथदधनपफबभमयरलवशषसह",
                ["k", "kh", "g", "gh", "n", "ch", "chh", "j", "jh", "n", "t", "th", "d", "dh", "n", "t", "th", "d", "dh", "n",
                 "p", "f", "b", "bh", "m", "y", "r", "l", "v", "sh", "sh", "s", "h"]))
VOW = {"अ": "a", "आ": "a", "इ": "i", "ई": "i", "उ": "u", "ऊ": "u", "ए": "e", "ऐ": "e", "ओ": "o", "औ": "o", "ऑ": "o", "ऋ": "ri"}
MAT = {"ा": "a", "ि": "i", "ी": "i", "ु": "u", "ू": "u", "े": "e", "ै": "e", "ो": "o", "ौ": "o", "ॉ": "o", "ॅ": "e", "ृ": "ri"}


def loose_roman(w):
    """A rough phonetic spelling for matching against English (schwa dropped before consonants and at the end)."""
    w = unicodedata.normalize("NFD", w).replace("़", "")
    out = []
    for i, ch in enumerate(w):
        nxt = w[i + 1] if i + 1 < len(w) else ""
        if ch in CONS:
            out.append({"ज़": "z"}.get(ch, CONS[ch]))
            if nxt and nxt not in MAT and nxt != "्" and nxt not in "ंँः" and nxt in VOW:
                out.append("a")
        elif ch in VOW:
            out.append(VOW[ch])
        elif ch in MAT:
            out.append(MAT[ch])
        elif ch in "ंँ":
            out.append("n")
    return fold("".join(out))


def fold(s):
    s = s.lower().replace("z", "j").replace("ph", "f").replace("w", "v").replace("ck", "k").replace("q", "k").replace("x", "ks")
    for a, b in (("ee", "i"), ("ea", "i"), ("ie", "i"), ("oo", "u"), ("ou", "u"), ("ay", "e"), ("ai", "e"), ("ey", "e"), ("y", "i"), ("c", "k")):
        s = s.replace(a, b)
    s = re.sub(r"(.)\1+", r"\1", s)
    return s.rstrip("e") if len(s) > 3 else s


def read_words(paths):
    words = set()
    for p in paths:
        with open(p, encoding="utf-8") as f:
            for line in f:
                if line.startswith("#") or not line.strip():
                    continue
                words.add(unicodedata.normalize("NFC", line.split("\t")[0].strip()))
    return words


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("source")
    ap.add_argument("--out", required=True)
    ap.add_argument("--min-count", type=int, default=5)
    ap.add_argument("--curated", nargs="*", default=[], help="curated lexicon files of the same language")
    ap.add_argument("--english", help="English word list (word<TAB>…) for the English-in-Devanagari filter")
    ap.add_argument("--title", default="Hindi word frequencies from FrequencyWords (OpenSubtitles 2018), CC-BY-SA-4.0")
    a = ap.parse_args()

    curated = read_words(a.curated)
    skeletons = {skeleton(w) for w in curated}
    english = {fold(w) for w in read_words([a.english])} if a.english else set()
    dropped = {"variant": 0, "english": 0}
    rows = []
    with open(a.source, encoding="utf-8") as f:
        for line in f:
            parts = line.split()
            if len(parts) != 2 or not parts[1].isdigit():
                continue
            word, count = unicodedata.normalize("NFC", parts[0]), int(parts[1])
            if count < a.min_count or not (1 <= len(word) <= 20):
                continue
            if not LETTERS.match(word) or BAD_SEQUENCE.search(word):
                continue
            if word not in curated:
                if skeleton(word) in skeletons:
                    dropped["variant"] += 1; continue
            rows.append((word, count))
    if not rows:
        sys.exit("nothing imported")
    top = max(c for _, c in rows)
    seen = {}
    for word, count in rows:
        # squared log: the head of the list keeps its rank, rare words stay rare (plain log lifted a 26-count word to 312)
        freq = max(1, min(1000, round(1000 * (math.log(1 + count) / math.log(1 + top)) ** 2)))
        seen[word] = max(seen.get(word, 0), freq)
    with open(a.out, "w", encoding="utf-8", newline="\n") as f:
        f.write(f"# {a.title}\n")
        f.write("# GENERATED by tools/import_frequency.py — do not edit by hand. Licence: CC-BY-SA-4.0 (see NOTICE).\n")
        f.write("# word<TAB>frequency(1-1000)<TAB>tags\n")
        for word in sorted(seen):
            # only words the curated lexicon lacks are tagged `corpus`; for curated words this file contributes frequency only
            f.write(f"{word}\t{seen[word]}\t{'' if word in curated else 'corpus'}\n")
    print(f"{len(seen)} words written to {a.out}; dropped {dropped}")


if __name__ == "__main__":
    main()
