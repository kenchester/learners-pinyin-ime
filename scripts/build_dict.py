#!/usr/bin/env python3
"""Build learner_dict.sqlite for Learner's Pinyin IME.

Sources (downloaded on first run into build/raw/, cached afterwards):
  * CC-CEDICT            - headwords, numbered pinyin, English definitions
  * SUBTLEX-CH (Ghent)   - word frequencies (film-subtitle corpus)
  * Make Me a Hanzi      - character decomposition + etymology hints
  * complete-hsk-vocabulary (HSK 3.0 tags "new-1".."new-7") - level tags

Usage:
  python3 -I scripts/build_dict.py            # build + verify
  python3 -I scripts/build_dict.py --verify   # verify an existing build only

Output: app/src/main/assets/learner_dict.sqlite (read-only, journal_mode=DELETE)

Conventions worth knowing (the Android engine relies on them):
  * pinyin_plain is lowercase, no spaces, no tones, and writes u-umlaut as "v"
    (nv, lv, nve, lve), the same way people type it on a QWERTY keyboard.
  * pinyin_num has spaces between syllables ("tian1 qi4"); u-umlaut is "v" as well.
  * pinyin_toned has no spaces; an apostrophe is added where a syllable that starts
    with a/o/e would otherwise be ambiguous (xi'an).
  * components is "formula" or "formula\\netymology hint" (split on the first \\n).
"""
import argparse
import io
import json
import re
import sqlite3
import sys
import urllib.request
import zipfile
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RAW = ROOT / "build" / "raw"
OUT = ROOT / "app" / "src" / "main" / "assets" / "learner_dict.sqlite"

SOURCES = {
    "cedict.zip": "https://www.mdbg.net/chinese/export/cedict/cedict_1_0_ts_utf-8_mdbg.zip",
    "subtlex.zip": "https://www.ugent.be/pp/experimentele-psychologie/en/research/documents/subtlexch/subtlexchwf.zip",
    "dictionary.txt": "https://raw.githubusercontent.com/skishore/makemeahanzi/master/dictionary.txt",
    "hsk.json": "https://raw.githubusercontent.com/drkameleon/complete-hsk-vocabulary/main/complete.json",
}

MAX_GLOSS = 12
MAX_COMPOUNDS_PER_CHAR = 6

HAS_CJK = re.compile(r"[⺀-鿿豈-﫿\U00020000-\U0002ffff]")
SYLLABLE = re.compile(r"^[a-z]+[1-5]$")


# --------------------------------------------------------------------------- download
def fetch_all():
    RAW.mkdir(parents=True, exist_ok=True)
    for name, url in SOURCES.items():
        dest = RAW / name
        if dest.exists() and dest.stat().st_size > 0:
            continue
        print(f"downloading {url}")
        req = urllib.request.Request(url, headers={"User-Agent": "learners-pinyin-ime-build/1.0"})
        with urllib.request.urlopen(req, timeout=120) as r:
            dest.write_bytes(r.read())


def zip_member(zip_name, member):
    with zipfile.ZipFile(RAW / zip_name) as z:
        return z.read(member)


# --------------------------------------------------------------------------- pinyin
VOWELS = "aeiouv"
TONE_MARKS = {
    "a": "āáǎàa", "e": "ēéěèe", "i": "īíǐìi", "o": "ōóǒòo", "u": "ūúǔùu", "v": "ǖǘǚǜü",
}


def norm_syllable(s):
    return s.lower().replace("u:", "v").replace("ü", "v")


def toned(syl):
    """'tian1' -> 'tiān', 'lv4' -> 'lǜ', 'er5' -> 'er'."""
    letters, tone = syl[:-1], int(syl[-1])
    idx = None
    if "a" in letters:
        idx = letters.index("a")
    elif "e" in letters:
        idx = letters.index("e")
    elif "ou" in letters:
        idx = letters.index("ou")
    else:
        for i in range(len(letters) - 1, -1, -1):
            if letters[i] in VOWELS:
                idx = i
                break
    if idx is None:
        return letters
    ch = letters[idx]
    return letters[:idx] + TONE_MARKS[ch][tone - 1] + letters[idx + 1:].replace("v", "ü")


def join_toned(sylls):
    out = []
    for i, s in enumerate(sylls):
        if i and s[0] in "aoe":
            out.append("'")
        out.append(toned(s))
    return "".join(out)


# --------------------------------------------------------------------------- gloss distillation
REGISTER_TAGS = [
    (re.compile(r"\((?:literary|classical|archaic|formal)\)", re.I), "Literary"),
    (re.compile(r"\((?:coll\.|colloquial|slang|dialect|vulgar)\)", re.I), "Colloquial"),
]
CROSSREF = re.compile(
    r"^(?:old |archaic |erhua |Japanese |Taiwan |also written|also pr\.|also pronounced|"
    r"variant of|same as|see |see also|abbr\. for|short for|equivalent to|"
    r"used in|used for|Taiwan pr\.|corrupted form of|ellipsis for)",
    re.I,
)
VARIANT = re.compile(r"\bvariant (?:of|form of)\b|\bvariant\b.*\bof\b", re.I)
SEE_REF = re.compile(r"^see (?:also )?([^\s\[]+)(?:\[([^\]]+)\])?$")
INLINE_REF = re.compile(r"[^\s\[\](),;]*[\u2e80-\u9fff\uf900-\ufaff\U00020000-\U0002ffff][^\s\[\](),;]*(?:\[[^\]]*\])?")
SURNAME = re.compile(r"\bsurname\b", re.I)
PARENS = re.compile(r"\([^()]*\)")


def strip_parens(s):
    prev = None
    while prev != s:
        prev = s
        s = PARENS.sub("", s)
    return s


PAREN_NOISE = {"literary", "coll.", "colloquial", "dialect", "slang", "onom.", "Tw", "old", "archaic", "formal", "vulgar"}
DANGLING = {"a", "an", "the", "of", "to", "in", "for", "or", "and", "with", "on", "at", "by", "from", "as", "be"}


def squeeze(g):
    """Make an over-long phrase fit by dropping filler words, never by cutting mid-phrase."""
    if len(g) <= MAX_GLOSS:
        return g
    for rx in (r"^to ", r"^(?:a|an|the) ", r"\b(?:a|an|the) "):
        g2 = re.sub(rx, "", g, count=1)
        if g2 != g and g2:
            g = g2
        if len(g) <= MAX_GLOSS:
            break
    return g


def distill(defs):
    """defs: list of raw CEDICT definition strings.

    Returns (glosses[<=3], register_tag, has_surname, usable_defs)
    """
    glosses, usable, paren_only = [], [], []
    register = None
    has_surname = False
    for d in defs:
        d = d.strip()
        if not d or d.startswith("CL:"):
            continue
        if SURNAME.search(d):
            has_surname = True
            continue
        if CROSSREF.match(d) or VARIANT.search(d):
            continue
        # inline references to other entries ("陝西省|陕西省[Shan3 xi1 Sheng3]") are noise in a gloss
        d = re.sub(r"\s*\(CL:[^()]*\)", "", d)  # measure-word notes live in their own field
        d = INLINE_REF.sub("", d)
        d = re.sub(r"\(\s*[,;]*\s*\)", "", d)  # parens emptied by the stripping above
        d = re.sub(r"\s+", " ", d).strip()
        if not re.search(r"[A-Za-z]", d):
            continue
        if register is None:
            for rx, tag in REGISTER_TAGS:
                if rx.search(d):
                    register = tag
                    break
        usable.append(d)
        cleaned = strip_parens(d)
        added = False
        for part in re.split(r"[;；]", cleaned):
            if part.count("(") != part.count(")"):  # never let a stray bracket reach a card
                part = part.replace("(", "").replace(")", "")
            part = re.sub(r"\s+", " ", part).strip(" .,:")
            words = part.split(" ")
            while len(words) > 1 and words[-1].lower() in DANGLING:
                words.pop()
            part = " ".join(words)
            if part:
                glosses.append(part)
                added = True
        if not added:  # whole definition was parenthetical, e.g. 了: "(completed action marker)"
            groups = [re.split(r"[;,]", g)[0].strip() for g in re.findall(r"\(([^()]*)\)", d)]
            groups = [g for g in groups if g and g.lower() not in PAREN_NOISE]
            inner = groups[0] if groups else ""
            if re.search(r"particle|marker", inner, re.I):
                paren_only.append("particle")
            elif len(inner) >= 4 and inner.lower() not in PAREN_NOISE:
                paren_only.append(inner)

    if not glosses:
        glosses = paren_only
    seen, ordered = set(), []
    for g in glosses:
        k = g.lower()
        if k not in seen:
            seen.add(k)
            ordered.append(g)

    # CEDICT lists the main sense first, so keep that order (picking the literal shortest
    # phrases yields things like "God" for 天). Only phrases that fit the 12-char limit count.
    ordered = [squeeze(g) for g in ordered]
    fitting = [g for g in ordered if len(g) <= MAX_GLOSS]
    picked = fitting[:3]
    if not picked and ordered:  # nothing fits: truncate the primary sense at a word boundary
        g = re.split(r"[,:]", ordered[0])[0].strip()
        cut = g if len(g) <= MAX_GLOSS else (g[:MAX_GLOSS].rsplit(" ", 1)[0] or g[:MAX_GLOSS])
        words = cut.strip(" ,;:-").split(" ")
        while len(words) > 1 and words[-1].lower() in DANGLING:
            words.pop()
        if len(words) == 1 and words[0].lower() in ("used", "indicates", "indicating", "marks"):
            words = ["particle"]  # "used at the end of a question..." style grammar entries
        picked = [" ".join(words)]
    picked = [g.replace("(", "").replace(")", "").strip() if g.count("(") != g.count(")") else g for g in picked]
    picked = [g for g in picked if g and g.lower() not in PAREN_NOISE and g.lower().rstrip(".") not in {"onom", "literary"}] or [g for g in picked if g]
    return picked, register, has_surname, usable


# --------------------------------------------------------------------------- loaders
def load_cedict():
    """-> dict[(simp, pinyin_num)] = entry dict (merged)."""
    text = zip_member("cedict.zip", "cedict_ts.u8").decode("utf-8")
    line_rx = re.compile(r"^(\S+) (\S+) \[([^\]]+)\] /(.*)/\s*$")
    merged = {}
    skipped = 0
    for line in text.splitlines():
        if not line or line.startswith("#"):
            continue
        m = line_rx.match(line)
        if not m:
            skipped += 1
            continue
        trad, simp, py, defs = m.groups()
        if re.search(r"[A-Za-z0-9]", simp + trad) or not HAS_CJK.search(simp):
            skipped += 1  # Latin/digit headwords (A股, 3C) can't be typed as pinyin
            continue
        sylls = [norm_syllable(s) for s in py.split()]
        sylls = [s.replace("·", "") for s in sylls]
        if any(not SYLLABLE.match(s) for s in sylls) or any(s.startswith("xx") for s in sylls):
            skipped += 1
            continue
        key = (simp, " ".join(sylls))
        e = merged.get(key)
        if e is None:
            merged[key] = {"simp": simp, "trad": trad, "sylls": sylls, "defs": defs.split("/")}
        else:
            e["defs"].extend(defs.split("/"))
    print(f"CC-CEDICT: {len(merged):,} distinct (hanzi, reading) pairs ({skipped:,} lines skipped)")
    return merged


def load_subtlex():
    raw = zip_member("subtlex.zip", "SUBTLEX-CH-WF").decode("gb18030")
    counts = {}
    for line in raw.splitlines():
        cols = line.split("\t")
        if len(cols) < 2 or not cols[1].strip().isdigit():
            continue
        counts[cols[0].strip()] = int(cols[1])
    print(f"SUBTLEX-CH: {len(counts):,} words")
    return counts


def load_hsk():
    """-> (by_reading[(simp, 'tian1qi4')] = level, by_simp[simp] = level). Level 7 means 7-9."""
    data = json.loads((RAW / "hsk.json").read_text(encoding="utf-8"))
    by_reading, by_simp = {}, {}
    for item in data:
        levels = [int(t.split("-")[1]) for t in item.get("level", []) if t.startswith("new-")]
        if not levels:
            continue
        lvl = min(levels)
        simp = item["simplified"]
        by_simp[simp] = min(lvl, by_simp.get(simp, 9))
        for f in item.get("forms", []):
            num = f.get("transcriptions", {}).get("numeric", "")
            key = re.sub(r"\s+", "", norm_syllable(num)).replace("·", "")
            if key:
                k = (simp, key)
                by_reading[k] = min(lvl, by_reading.get(k, 9))
    print(f"HSK 3.0: {len(by_simp):,} words with a level")
    return by_reading, by_simp


# Ideographic description sequences, e.g. 甜 = ⿰舌甘
IDC_ARITY = {c: 2 for c in "⿰⿱⿴⿵⿶⿷⿸⿹⿺⿻"}
IDC_ARITY.update({"⿲": 3, "⿳": 3})


def parse_ids(s, i=0):
    ch = s[i]
    if ch in IDC_ARITY:
        kids, j = [], i + 1
        for _ in range(IDC_ARITY[ch]):
            node, j = parse_ids(s, j)
            kids.append(node)
        return kids, j
    return (None if ch == "？" else ch), i + 1


def leaves(node):
    if node is None:
        return []
    if isinstance(node, str):
        return [node]
    return [x for k in node for x in leaves(k)]


def load_hanzi():
    """-> dict[char] = {'definition','decomp','etymology'}"""
    out = {}
    for line in (RAW / "dictionary.txt").read_text(encoding="utf-8").splitlines():
        try:
            d = json.loads(line)
        except ValueError:
            continue
        out[d["character"]] = d
    print(f"Make Me a Hanzi: {len(out):,} characters")
    return out


def short_def(d):
    if not d:
        return ""
    first = re.split(r"[;,]", d)[0].strip()
    first = strip_parens(first).strip()
    return first if 0 < len(first) <= MAX_GLOSS else ""


def components_for(ch, hanzi):
    info = hanzi.get(ch)
    if not info or not info.get("decomposition"):
        return None
    try:
        root, _ = parse_ids(info["decomposition"])
    except IndexError:
        return None
    if not isinstance(root, list):
        return None
    parts = []
    for kid in root:
        parts.extend(leaves(kid) if not isinstance(kid, str) else [kid])
    parts = [p for p in parts if p != ch]
    if not parts:
        return None
    if len(parts) > 4:  # too deep to be useful: show top-level pieces only
        parts = [k if isinstance(k, str) else "".join(leaves(k)) for k in root if k]
    parts = parts[:4]
    pieces = []
    for p in parts:
        g = short_def(hanzi.get(p, {}).get("definition", "")) if len(p) == 1 else ""
        pieces.append(f"{p} ({g})" if g else p)
    formula = " + ".join(pieces)
    ety = info.get("etymology") or {}
    hint = ety.get("hint")
    if not hint and ety.get("type") == "pictophonetic" and ety.get("semantic") and ety.get("phonetic"):
        hint = f"Pictophonetic: {ety['semantic']} gives the meaning, {ety['phonetic']} the sound"
    return formula + ("\n" + hint if hint else "")


# --------------------------------------------------------------------------- build
STOPWORDS = set(
    "a an the of in on at to for and or be is are was by with from as it its that this "
    "not no one's someone something sb sth etc e.g. i.e.".split()
)


def build():
    fetch_all()
    cedict = load_cedict()
    subtlex = load_subtlex()
    hsk_reading, hsk_simp = load_hsk()
    hanzi = load_hanzi()

    # character-level frequency, derived from word counts (fallback for chars not listed alone)
    char_total = defaultdict(int)
    for w, c in subtlex.items():
        for ch in set(w):
            char_total[ch] += c

    readings_of = defaultdict(list)
    for (simp, py) in cedict:
        readings_of[simp].append(py)

    distilled = {k: distill(e["defs"]) for k, e in cedict.items()}

    def inherit_from_see(e):
        """Entries like 西安 only say "see 西安市[Xi1 an1 Shi4]": borrow the target's glosses."""
        for d in e["defs"]:
            m = SEE_REF.match(d.strip())
            if not m:
                continue
            target = m.group(1).split("|")[-1]
            tpy = norm_syllable(m.group(2) or "")
            for tkey in readings_by_simp.get(target, []):
                if tpy and tkey[1] != " ".join(norm_syllable(x) for x in m.group(2).split()):
                    continue
                g, reg, _, u = distilled[tkey]
                if g:
                    return g, reg, u
        return None

    readings_by_simp = defaultdict(list)
    for k in cedict:
        readings_by_simp[k[0]].append(k)

    # evidence for which reading of a character is the common one: word counts of the
    # multi-character words in which that character carries that syllable.
    evidence = defaultdict(int)
    for (simp, py), e in cedict.items():
        c = subtlex.get(simp, 0)
        if c and len(simp) >= 2 and len(simp) == len(e["sylls"]):
            for ch, syl in zip(simp, e["sylls"]):
                evidence[(ch, syl)] += c

    rows = []
    for (simp, py), e in cedict.items():
        glosses, register, has_surname, usable = distilled[(simp, py)]
        surname_only = False
        if not glosses:
            inherited = inherit_from_see(e)
            if inherited:
                glosses, register, usable = inherited
        if not glosses:
            if has_surname:
                glosses, register, surname_only = ["surname"], "Surname", True
                usable = [d for d in e["defs"] if SURNAME.search(d)]
            else:
                continue
        sylls = e["sylls"]
        key = "".join(sylls)
        lvl = hsk_reading.get((simp, key))
        if lvl is None and len(readings_of[simp]) == 1:
            lvl = hsk_simp.get(simp)

        score = float(subtlex.get(simp, 0))
        if score == 0 and len(simp) == 1:
            score = char_total.get(simp, 0) * 0.1
        # polyphonic character/word: demote readings that the HSK list doesn't back
        if lvl is None and len(readings_of[simp]) > 1 and any(
            hsk_reading.get((simp, "".join(r.split()))) for r in readings_of[simp]
        ):
            score *= 0.1
        if len(simp) == 1 and len(readings_of[simp]) > 1:
            n = len(readings_of[simp])
            tot = sum(evidence[(simp, r)] for r in readings_of[simp])
            score *= (evidence[(simp, py)] + 1) / (tot + n)
        if surname_only:
            score *= 0.01
        if lvl is not None:
            score += 1  # attested vocabulary outranks never-seen words with score 0

        defs_text = "; ".join(d for d in e["defs"] if d.strip() and not d.startswith("CL:"))
        rows.append({
            "simp": simp, "trad": e["trad"], "num": " ".join(sylls), "plain": "".join(x[:-1] for x in sylls),
            "toned": join_toned(sylls), "tone": int(sylls[0][-1]),
            "g": glosses + [None] * (3 - len(glosses)),
            "full": defs_text, "components": components_for(simp, hanzi) if len(simp) == 1 else None,
            "register": register or "Common", "hsk": lvl, "score": score,
        })

    rows.sort(key=lambda r: (-r["score"], r["hsk"] is None, len(r["simp"]), r["plain"], r["simp"]))
    for rank, r in enumerate(rows, 1):
        r["rank"] = rank
    print(f"entries kept: {len(rows):,}")

    # compounds: top-N attested multi-character words per character
    per_char = defaultdict(list)
    seen_word = set()
    for r in rows:  # already sorted by frequency
        s = r["simp"]
        if not (2 <= len(s) <= 4) or r["register"] == "Surname" or s in seen_word:
            continue
        if r["score"] < 1 or r["g"][0][0].isupper():  # unattested, or a proper noun
            continue
        seen_word.add(s)
        for ch in set(s):
            if len(per_char[ch]) < MAX_COMPOUNDS_PER_CHAR:
                per_char[ch].append(r)

    OUT.parent.mkdir(parents=True, exist_ok=True)
    if OUT.exists():
        OUT.unlink()
    db = sqlite3.connect(OUT)
    db.executescript("""
        PRAGMA page_size = 4096;
        PRAGMA journal_mode = DELETE;
        CREATE TABLE entries (
            id INTEGER PRIMARY KEY,
            simplified TEXT NOT NULL,
            traditional TEXT NOT NULL,
            pinyin_num TEXT NOT NULL,
            pinyin_plain TEXT NOT NULL,
            pinyin_toned TEXT NOT NULL,
            tone_primary INTEGER NOT NULL,
            gloss_1 TEXT NOT NULL,
            gloss_2 TEXT,
            gloss_3 TEXT,
            full_definition TEXT NOT NULL,
            components TEXT,
            register_tag TEXT,
            hsk_level INTEGER,
            freq_rank INTEGER NOT NULL
        );
        CREATE TABLE compounds (
            base_char TEXT NOT NULL,
            compound_simp TEXT NOT NULL,
            compound_trad TEXT NOT NULL,
            pinyin_toned TEXT NOT NULL,
            short_gloss TEXT NOT NULL,
            freq_rank INTEGER NOT NULL
        );
        -- English -> hanzi lookup for the ':' bridge. weight 0 = the word IS the gloss.
        CREATE TABLE gloss_index (
            word TEXT NOT NULL,
            weight INTEGER NOT NULL,
            freq_rank INTEGER NOT NULL,
            entry_id INTEGER NOT NULL,
            PRIMARY KEY (word, weight, freq_rank, entry_id)
        ) WITHOUT ROWID;
        CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
    """)
    db.executemany(
        "INSERT INTO entries VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
        [(r["rank"], r["simp"], r["trad"], r["num"], r["plain"], r["toned"], r["tone"],
          r["g"][0], r["g"][1], r["g"][2], r["full"], r["components"], r["register"],
          r["hsk"], r["rank"]) for r in rows],
    )
    # id == freq_rank on purpose: stable, unique, and cheap to join on.
    comp_rows = []
    for ch, lst in per_char.items():
        for r in lst:
            comp_rows.append((ch, r["simp"], r["trad"], r["toned"], r["g"][0], r["rank"]))
    db.executemany("INSERT INTO compounds VALUES (?,?,?,?,?,?)", comp_rows)

    gi = set()
    for r in rows:
        for pos, g in enumerate(x for x in r["g"] if x):
            low = g.lower()
            bare = re.sub(r"^to ", "", low)
            for tok in set(re.findall(r"[a-z][a-z'-]+", low)):
                if tok in STOPWORDS or len(tok) < 2:
                    continue
                weight = 0 if tok == bare else (1 if pos == 0 else 2)
                gi.add((tok, weight, r["rank"], r["rank"]))
    db.executemany("INSERT INTO gloss_index VALUES (?,?,?,?)", gi)

    db.executescript("""
        CREATE INDEX idx_pinyin_plain ON entries(pinyin_plain, freq_rank);
        CREATE INDEX idx_pinyin_num ON entries(pinyin_num, freq_rank);
        CREATE INDEX idx_gloss_search ON entries(gloss_1, gloss_2, gloss_3);
        CREATE INDEX idx_simplified ON entries(simplified);
        CREATE INDEX idx_compounds_char ON compounds(base_char, freq_rank);
    """)
    db.executemany("INSERT INTO meta VALUES (?,?)", [
        ("schema_version", "1"),
        ("sources", "CC-CEDICT; SUBTLEX-CH (Cai & Brysbaert 2010); Make Me a Hanzi; complete-hsk-vocabulary (HSK 3.0)"),
        ("pinyin_plain_umlaut", "v"),
    ])
    db.execute("PRAGMA user_version = 1")
    db.commit()
    db.execute("VACUUM")
    db.close()
    print(f"wrote {OUT} ({OUT.stat().st_size / 1e6:.1f} MB)")


# --------------------------------------------------------------------------- verification
def verify():
    db = sqlite3.connect(f"file:{OUT}?mode=ro", uri=True)
    q = lambda sql, *a: db.execute(sql, a).fetchall()
    fails = []

    def check(ok, msg):
        print(("PASS " if ok else "FAIL ") + msg)
        if not ok:
            fails.append(msg)

    n = q("SELECT COUNT(*) FROM entries")[0][0]
    check(n >= 30000, f"entries >= 30,000 (got {n:,})")
    singles = q("SELECT COUNT(*) FROM entries WHERE length(simplified)=1")[0][0]
    check(singles >= 5000, f"single characters >= 5,000 (got {singles:,})")
    check(q("SELECT COUNT(*) FROM entries WHERE length(gloss_1)>12 OR length(gloss_2)>12 OR length(gloss_3)>12")[0][0] == 0,
          "no gloss longer than 12 chars")
    check(q("SELECT COUNT(*) FROM entries WHERE gloss_1 LIKE 'CL:%' OR gloss_1 LIKE '%variant of%'")[0][0] == 0,
          "no CL:/variant glosses leak through")
    check(q("SELECT COUNT(*) FROM entries WHERE tone_primary NOT BETWEEN 1 AND 5")[0][0] == 0, "tones are 1..5")
    comps = q("SELECT COUNT(*) FROM entries WHERE length(simplified)=1 AND components IS NOT NULL")[0][0]
    check(comps >= 4000, f"characters with components >= 4,000 (got {comps:,})")

    tian = [r[0] for r in q("SELECT simplified FROM entries WHERE pinyin_plain='tian' ORDER BY freq_rank LIMIT 12")]
    print("  tian ->", " ".join(tian))
    check(tian[:2] == ["天", "田"][:2] or tian[0] == "天", "天 is the top 'tian' candidate")
    check(tian.index("田") < tian.index("恬"), "田 outranks rare 恬")
    check("恬" not in tian[:6], "rare 恬 is not in the top 6 for 'tian'")

    tq = [r[0] for r in q("SELECT simplified FROM entries WHERE pinyin_plain='tianqi' ORDER BY freq_rank LIMIT 3")]
    print("  tianqi ->", " ".join(tq))
    check(tq[:1] == ["天气"], "天气 is the top 'tianqi' candidate")

    t2 = [r[0] for r in q("SELECT simplified FROM entries WHERE pinyin_num='tian2' ORDER BY freq_rank LIMIT 8")]
    print("  tian2 ->", " ".join(t2))
    check(all(c in t2 for c in ["田", "甜", "填"]), "tian2 contains 田 甜 填")

    for ch in ["天", "田", "甜"]:
        r = q("SELECT pinyin_toned,gloss_1,gloss_2,gloss_3,hsk_level,register_tag,components FROM entries "
              "WHERE simplified=? ORDER BY freq_rank LIMIT 1", ch)[0]
        print(f"  {ch}: {r}")
    check(q("SELECT components FROM entries WHERE simplified='甜' ORDER BY freq_rank LIMIT 1")[0][0].startswith("舌"),
          "甜 decomposes as 舌 + 甘")
    check(q("SELECT pinyin_toned FROM entries WHERE simplified='西安'")[0][0] == "xī'ān", "西安 -> xī'ān")
    check(q("SELECT COUNT(*) FROM entries WHERE pinyin_plain='nv' AND simplified='女'")[0][0] == 1, "女 typed as 'nv'")

    comp = q("SELECT compound_simp, short_gloss FROM compounds WHERE base_char='填' ORDER BY freq_rank")
    print("  compounds of 填:", comp)
    check(len(comp) >= 3, "填 has >= 3 compounds")

    en = [r[0] for r in q(
        "SELECT e.simplified FROM gloss_index g JOIN entries e ON e.id=g.entry_id "
        "WHERE g.word='increase' ORDER BY g.weight, g.freq_rank LIMIT 8")]
    print("  :increase ->", " ".join(en))
    check(any(w in en for w in ("增加", "增长", "添")), ":increase finds 增加/增长/添")

    sur = q("SELECT COUNT(*) FROM entries WHERE register_tag='Surname' AND gloss_1='surname'")[0][0]
    print(f"  surname-only entries: {sur:,}")
    check(sur > 0, "surname-only fallback present")
    db.close()
    if fails:
        sys.exit(f"{len(fails)} check(s) failed")
    print("all checks passed")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--verify", action="store_true", help="only verify the existing database")
    args = ap.parse_args()
    if not args.verify:
        build()
    verify()
