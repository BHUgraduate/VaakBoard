"""Sanskrit noun and verb inflection for the VaakBoard lexicon generator.

Forms are produced in *pausa* (isolated) shape, without external sandhi, which is how a keyboard sees a word being typed.
Only regular, textbook paradigms are generated (Whitney / Macdonell style). Irregular words are listed explicitly in
data/src/sanskrit_irregular.tsv instead of being forced through a rule.

Strings are NFC Devanagari. A noun stem is written the way it is quoted in a dictionary; the helpers cut it back to
its consonant base and add endings as vowel signs, so no transliteration is involved.
"""
import unicodedata

VIRAMA = "्"
MATRAS = "ािीुूृॄेैोौ"
CONSONANTS = set("कखगघङचछजझञटठडढणतथदधनपफबभमयरलवशषसह")
RETROFLEX_TRIGGERS = set("रऋॠष") | {"ृ", "ॄ"}
# consonants (and the dental/palatal/retroflex series) that stop the spread of retroflexion (ṇatva)
BLOCKERS = set("चछजझञटठडढणतथदधनलशस")


def nfc(s):
    return unicodedata.normalize("NFC", s)


def retroflex(prefix, ending):
    """ṇatva: a dental n in *ending* becomes ṇ after r / ṛ / ṣ unless a coronal consonant intervenes and
    when it is followed by a vowel, n, m, y or v (so a final न् like acc.pl. -ān stays)."""
    state = any_trigger(prefix)
    out = []
    for i, ch in enumerate(ending):
        nxt = ending[i + 1] if i + 1 < len(ending) else ""
        if ch == "न" and state and nxt != VIRAMA and (nxt == "" or nxt in MATRAS or nxt in "ंः" or nxt in "मयवन"):
            out.append("ण")
            state = False
            continue
        if ch in RETROFLEX_TRIGGERS:
            state = True
        elif ch in BLOCKERS:
            state = False
        out.append(ch)
    return "".join(out)


def any_trigger(text):
    state = False
    for ch in text:
        if ch in RETROFLEX_TRIGGERS:
            state = True
        elif ch in BLOCKERS:
            state = False
    return state


def base_of(stem):
    """Cut the final vowel sign (if any): हरि → हर, रमा → रम. A bare consonant is an a-stem and is kept."""
    return stem[:-1] if stem and stem[-1] in MATRAS else stem


def add(stem_base, ending):
    return nfc(stem_base + retroflex(stem_base, ending))


CASES = ["nom", "acc", "ins", "dat", "abl", "gen", "loc", "voc"]
NUMBER_WEIGHT = {"sg": 1.0, "du": 0.18, "pl": 0.55}
CASE_WEIGHT = {"nom": 1.0, "acc": 0.75, "ins": 0.5, "dat": 0.35, "abl": 0.35, "gen": 0.7, "loc": 0.55, "voc": 0.25}


# Each paradigm is {(case, number): [endings...]}; endings are attached to the *base* (see base_of).
def _table(rows):
    t = {}
    for case, (sg, du, pl) in zip(CASES, rows):
        t[(case, "sg")] = sg.split("/")
        t[(case, "du")] = du.split("/")
        t[(case, "pl")] = pl.split("/")
    return t


PARADIGMS = {
    # a-stem masculine: राम
    "a_m": _table([
        ("ः", "ौ", "ाः"), ("म्", "ौ", "ान्"), ("ेन", "ाभ्याम्", "ैः"), ("ाय", "ाभ्याम्", "ेभ्यः"),
        ("ात्", "ाभ्याम्", "ेभ्यः"), ("स्य", "योः", "ानाम्"), ("े", "योः", "ेषु"), ("", "ौ", "ाः"),
    ]),
    # a-stem neuter: फल
    "a_n": _table([
        ("म्", "े", "ानि"), ("म्", "े", "ानि"), ("ेन", "ाभ्याम्", "ैः"), ("ाय", "ाभ्याम्", "ेभ्यः"),
        ("ात्", "ाभ्याम्", "ेभ्यः"), ("स्य", "योः", "ानाम्"), ("े", "योः", "ेषु"), ("", "े", "ानि"),
    ]),
    # ā-stem feminine: रमा
    "aa_f": _table([
        ("ा", "े", "ाः"), ("ाम्", "े", "ाः"), ("या", "ाभ्याम्", "ाभिः"), ("ायै", "ाभ्याम्", "ाभ्यः"),
        ("ायाः", "ाभ्याम्", "ाभ्यः"), ("ायाः", "योः", "ानाम्"), ("ायाम्", "योः", "ासु"), ("े", "े", "ाः"),
    ]),
    # i-stem masculine: हरि
    "i_m": _table([
        ("िः", "ी", "यः"), ("िम्", "ी", "ीन्"), ("िना", "िभ्याम्", "िभिः"), ("ये", "िभ्याम्", "िभ्यः"),
        ("ेः", "िभ्याम्", "िभ्यः"), ("ेः", "्योः", "ीनाम्"), ("ौ", "्योः", "िषु"), ("े", "ी", "यः"),
    ]),
    # i-stem feminine: मति
    "i_f": _table([
        ("िः", "ी", "यः"), ("िम्", "ी", "ीः"), ("्या/िना", "िभ्याम्", "िभिः"), ("ये/्यै", "िभ्याम्", "िभ्यः"),
        ("ेः/्याः", "िभ्याम्", "िभ्यः"), ("ेः/्याः", "्योः", "ीनाम्"), ("ौ/्याम्", "्योः", "िषु"), ("े", "ी", "यः"),
    ]),
    # ī-stem feminine: नदी
    "ii_f": _table([
        ("ी", "्यौ", "्यः"), ("ीम्", "्यौ", "ीः"), ("्या", "ीभ्याम्", "ीभिः"), ("्यै", "ीभ्याम्", "ीभ्यः"),
        ("्याः", "ीभ्याम्", "ीभ्यः"), ("्याः", "्योः", "ीनाम्"), ("्याम्", "्योः", "ीषु"), ("ि", "्यौ", "्यः"),
    ]),
    # u-stem masculine: गुरु
    "u_m": _table([
        ("ुः", "ू", "वः"), ("ुम्", "ू", "ून्"), ("ुणा", "ुभ्याम्", "ुभिः"), ("वे", "ुभ्याम्", "ुभ्यः"),
        ("ोः", "ुभ्याम्", "ुभ्यः"), ("ोः", "्वोः", "ूनाम्"), ("ौ", "्वोः", "ुषु"), ("ो", "ू", "वः"),
    ]),
    # u-stem neuter: मधु
    "u_n": _table([
        ("ु", "ुनी", "ूनि"), ("ु", "ुनी", "ूनि"), ("ुना", "ुभ्याम्", "ुभिः"), ("ुने", "ुभ्याम्", "ुभ्यः"),
        ("ुनः", "ुभ्याम्", "ुभ्यः"), ("ुनः", "ुनोः", "ूनाम्"), ("ुनि", "ुनोः", "ुषु"), ("ु/ो", "ुनी", "ूनि"),
    ]),
    # ṛ-stem (agent nouns, kinship) masculine: पितृ ; feminine differs only in the accusative plural
    "r_m": _table([
        ("ा", "रौ", "रः"), ("रम्", "रौ", "ॄन्"), ("्रा", "ृभ्याम्", "ृभिः"), ("्रे", "ृभ्याम्", "ृभ्यः"),
        ("ुः", "ृभ्याम्", "ृभ्यः"), ("ुः", "्रोः", "ॄणाम्"), ("रि", "्रोः", "ृषु"), ("ः", "रौ", "रः"),
    ]),
    "r_f": _table([
        ("ा", "रौ", "रः"), ("रम्", "रौ", "ॄः"), ("्रा", "ृभ्याम्", "ृभिः"), ("्रे", "ृभ्याम्", "ृभ्यः"),
        ("ुः", "ृभ्याम्", "ृभ्यः"), ("ुः", "्रोः", "ॄणाम्"), ("रि", "्रोः", "ृषु"), ("ः", "रौ", "रः"),
    ]),
    # in-stem (possessors, agents): योगिन्
    "in_m": _table([
        ("ी", "िनौ", "िनः"), ("िनम्", "िनौ", "िनः"), ("िना", "िभ्याम्", "िभिः"), ("िने", "िभ्याम्", "िभ्यः"),
        ("िनः", "िभ्याम्", "िभ्यः"), ("िनः", "िनोः", "िनाम्"), ("िनि", "िनोः", "िषु"), ("िन्", "िनौ", "िनः"),
    ]),
}

def an_forms(stem, neuter=False):
    """n-stems: राजन् (rājan), आत्मन् (ātman), कर्मन् (karman, n.), नामन् (nāman, n.).

    Three behaviours, all textbook: -jan contracts to -jñ- (राज्ञा); -man/-van after a vowel contracts to -mn- (नाम्ना);
    after a conjunct the stem is kept whole (आत्मना, कर्मणा).
    """
    core = stem[: -len("न्")]
    weak = None
    if core.endswith("ज"):
        weak = core + "्ञ"
    elif core.endswith("म") and not (len(core) >= 2 and core[-2] == VIRAMA):
        weak = core + "्न"
    out = {}
    if neuter:
        out[("nom", "sg")] = [core]; out[("acc", "sg")] = [core]; out[("voc", "sg")] = [core, core + "न्"]
        out[("nom", "du")] = [(weak + "ी") if weak else add(core, "नी")]
        out[("acc", "du")] = list(out[("nom", "du")]); out[("voc", "du")] = list(out[("nom", "du")])
        out[("nom", "pl")] = [add(core, "ानि")]; out[("acc", "pl")] = [add(core, "ानि")]; out[("voc", "pl")] = [add(core, "ानि")]
    else:
        out[("nom", "sg")] = [core + "ा"]; out[("acc", "sg")] = [add(core, "ानम्")]; out[("voc", "sg")] = [core + "न्"]
        out[("nom", "du")] = [add(core, "ानौ")]; out[("acc", "du")] = [add(core, "ानौ")]; out[("voc", "du")] = [add(core, "ानौ")]
        out[("nom", "pl")] = [add(core, "ानः")]; out[("voc", "pl")] = [add(core, "ानः")]
        out[("acc", "pl")] = [(weak + "ः") if weak else add(core, "नः")]
    if weak:
        out[("ins", "sg")] = [weak + "ा"]; out[("dat", "sg")] = [weak + "े"]
        out[("abl", "sg")] = [weak + "ः"]; out[("gen", "sg")] = [weak + "ः"]
        out[("loc", "sg")] = [weak + "ि", add(core, "नि")]
        out[("gen", "du")] = [weak + "ोः"]; out[("loc", "du")] = [weak + "ोः"]
        out[("gen", "pl")] = [weak + "ाम्"]
    else:
        out[("ins", "sg")] = [add(core, "ना")]; out[("dat", "sg")] = [add(core, "ने")]
        out[("abl", "sg")] = [add(core, "नः")]; out[("gen", "sg")] = [add(core, "नः")]
        out[("loc", "sg")] = [add(core, "नि")]
        out[("gen", "du")] = [add(core, "नोः")]; out[("loc", "du")] = [add(core, "नोः")]
        out[("gen", "pl")] = [add(core, "नाम्")]
    for c in ("ins", "dat", "abl"):
        out[(c, "du")] = [core + "भ्याम्"]
    out[("ins", "pl")] = [core + "भिः"]; out[("dat", "pl")] = [core + "भ्यः"]; out[("abl", "pl")] = [core + "भ्यः"]
    out[("loc", "pl")] = [core + "सु"]
    return {k: [nfc(x) for x in v] for k, v in out.items()}


def as_forms(stem):
    """मनस् (neuter -as): मनः, मनसा, मनांसि, मनोभिः …"""
    core = stem[: -len("स्")]
    out = {
        ("nom", "sg"): [core + "ः"], ("acc", "sg"): [core + "ः"], ("voc", "sg"): [core + "ः"],
        ("ins", "sg"): [core + "सा"], ("dat", "sg"): [core + "से"], ("abl", "sg"): [core + "सः"],
        ("gen", "sg"): [core + "सः"], ("loc", "sg"): [core + "सि"],
        ("nom", "du"): [core + "सी"], ("acc", "du"): [core + "सी"], ("voc", "du"): [core + "सी"],
        ("gen", "du"): [core + "सोः"], ("loc", "du"): [core + "सोः"],
        ("nom", "pl"): [core + "ांसि"], ("acc", "pl"): [core + "ांसि"], ("voc", "pl"): [core + "ांसि"],
        ("gen", "pl"): [core + "साम्"], ("loc", "pl"): [core + "ःसु"],
    }
    # stems ending in -as take -o- before bh: the vowel sign for "a + o" is the o-matra on the last consonant
    o = core + "ो"
    for c in ("ins", "dat", "abl"):
        out[(c, "du")] = [o + "भ्याम्"]
    out[("ins", "pl")] = [o + "भिः"]
    out[("dat", "pl")] = [o + "भ्यः"]
    out[("abl", "pl")] = [o + "भ्यः"]
    return {k: [nfc(x) for x in v] for k, v in out.items()}


def noun_forms(stem, cls):
    """All forms of one noun stem as a list of (form, case, number)."""
    if cls == "an_m":
        table = an_forms(stem, neuter=False)
    elif cls == "an_n":
        table = an_forms(stem, neuter=True)
    elif cls == "as_n":
        table = as_forms(stem)
    else:
        base = stem[: -len("िन्")] if cls == "in_m" else base_of(stem)
        par = PARADIGMS[cls]
        table = {}
        for key, endings in par.items():
            table[key] = [add(base, e) for e in endings]
        if cls == "r_m" or cls == "r_f":
            # ṛ-stems: the strong stem has guṇa (-ar-): पितरम्, पितरौ, पितरः; weak -ṛ-/-r-
            b = stem[:-1]
            table[("acc", "sg")] = [nfc(b + "रम्")]
            table[("nom", "du")] = [nfc(b + "रौ")]; table[("acc", "du")] = [nfc(b + "रौ")]; table[("voc", "du")] = [nfc(b + "रौ")]
            table[("nom", "pl")] = [nfc(b + "रः")]; table[("voc", "pl")] = [nfc(b + "रः")]
            table[("loc", "sg")] = [nfc(b + "रि")]
            table[("nom", "sg")] = [nfc(b + "ा")]
            table[("voc", "sg")] = [nfc(b + "ः")]
            table[("dat", "sg")] = [nfc(b + "्रे")]; table[("ins", "sg")] = [nfc(b + "्रा")]
            table[("abl", "sg")] = [nfc(b + "ुः")]; table[("gen", "sg")] = [nfc(b + "ुः")]
            for c in ("ins", "dat", "abl"):
                table[(c, "du")] = [nfc(b + "ृभ्याम्")]
            table[("gen", "du")] = [nfc(b + "्रोः")]; table[("loc", "du")] = [nfc(b + "्रोः")]
            table[("ins", "pl")] = [nfc(b + "ृभिः")]
            table[("dat", "pl")] = [nfc(b + "ृभ्यः")]; table[("abl", "pl")] = [nfc(b + "ृभ्यः")]
            table[("gen", "pl")] = [nfc(b + "ॄणाम्")]
            table[("loc", "pl")] = [nfc(b + "ृषु")]
            table[("acc", "pl")] = [nfc(b + ("ॄन्" if cls == "r_m" else "ॄः"))]
    out = []
    for (case, number), forms in table.items():
        for f in forms:
            out.append((f, case, number))
    return out


# ---- verbs ---------------------------------------------------------------------------------------------------------
PARASMAI_PRESENT = [("ति", "तः", "न्ति"), ("सि", "थः", "थ"), ("ामि", "ावः", "ामः")]
ATMANE_PRESENT = [("ते", "ेते", "न्ते"), ("से", "ेथे", "ध्वे"), ("े", "ावहे", "ामहे")]
PARASMAI_IMPERFECT = [("त्", "ताम्", "न्"), ("ः", "तम्", "त"), ("म्", "ाव", "ाम")]
ATMANE_IMPERFECT = [("त", "ेताम्", "न्त"), ("थाः", "ेथाम्", "ध्वम्"), ("े", "ावहि", "ामहि")]
PARASMAI_IMPERATIVE = [("तु", "ताम्", "न्तु"), ("", "तम्", "त"), ("ानि", "ाव", "ाम")]
ATMANE_IMPERATIVE = [("ताम्", "ेताम्", "न्ताम्"), ("स्व", "ेथाम्", "ध्वम्"), ("ै", "ावहै", "ामहै")]
PARASMAI_OPTATIVE = [("ेत्", "ेताम्", "ेयुः"), ("ेः", "ेतम्", "ेत"), ("ेयम्", "ेव", "ेम")]
ATMANE_OPTATIVE = [("ेत", "ेयाताम्", "ेरन्"), ("ेथाः", "ेयाथाम्", "ेध्वम्"), ("ेय", "ेवहि", "ेमहि")]
FUTURE_P = [("ति", "तः", "न्ति"), ("सि", "थः", "थ"), ("ामि", "ावः", "ामः")]


def _person_forms(base, table):
    out = []
    for person, row in enumerate(table, 1):
        for number, ending in zip(("sg", "du", "pl"), row):
            out.append((nfc(base + ending), person, number))
    return out


def verb_forms(root, voice, present, future, kta, ktva, tumun, shatr):
    """Regular thematic conjugation (classes 1, 4, 6, 10). Returns {tense: [(form, person, number)]} plus participles."""
    out = {}
    pres = ATMANE_PRESENT if voice == "A" else PARASMAI_PRESENT
    out["laT"] = _person_forms(present, pres)
    out["loT"] = _person_forms(present, ATMANE_IMPERATIVE if voice == "A" else PARASMAI_IMPERATIVE)
    out["vidhiliN"] = _person_forms(present, ATMANE_OPTATIVE if voice == "A" else PARASMAI_OPTATIVE)
    if future:
        out["lRT"] = _person_forms(future, ATMANE_PRESENT if voice == "A" else FUTURE_P)
    if present[0] not in "अआइईउऊऋएऐओऔ":
        out["laN"] = [(nfc("अ" + f), p, n) for f, p, n in _person_forms(present, ATMANE_IMPERFECT if voice == "A" else PARASMAI_IMPERFECT)]
    forms = []
    for tense, rows in out.items():
        forms += [(f, tense, p, n) for f, p, n in rows]
    if kta:
        forms.append((nfc(kta), "kta", 0, ""))
        # the past passive participle is an a-stem adjective; its nominative forms are what is typed most
        for f, case, number in noun_forms(kta, "a_m"):
            if (case, number) in (("nom", "sg"), ("nom", "pl"), ("acc", "sg")):
                forms.append((f, "kta", 0, ""))
        forms.append((nfc(kta + "वान्"), "ktavatu", 0, ""))
    if ktva:
        forms.append((nfc(ktva), "ktvA", 0, ""))
    if tumun:
        forms.append((nfc(tumun), "tumun", 0, ""))
    if shatr:
        forms.append((nfc(shatr), "shatR", 0, ""))
    return forms
