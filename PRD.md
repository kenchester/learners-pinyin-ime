# Product Requirements Document (PRD): Learner's Pinyin IME (Android v1.0)

## 1. Product Overview & Objective
Build a native Android Input Method Editor (IME) in Kotlin (`InputMethodService`) designed specifically for Mandarin Chinese learners, optimized for immediate local testing and daily driving on a Google Pixel. Unlike standard Pinyin keyboards that present an unannotated list of homophones, this IME displays vertical candidate cards pairing each Hanzi character or compound with stacked 1–3 word English micro-glosses, tone color-coding, and an expandable `More` drawer for radical decomposition, common compounds, and reverse English-to-Pinyin lookup.

* **Target Platform (v1.0):** Android (`minSdk 26` / `targetSdk 35`), tested on Google Pixel via USB `adb install`.
* **Architecture Philosophy:** 100% offline-first, deterministic SQLite lookup (<15ms keystroke-to-candidate latency), zero network dependency for core typing, and modular separation of the lexicon database (`learner_dict.sqlite`) so it can be shared verbatim with a future iOS `UIInputViewController` target.

---

## 2. Core User Stories & Functional Requirements

### 2.1 Vertical Gloss-Card Candidate Strip (Primary Differentiator)
* **Layout:** Above the QWERTY keyboard, render a horizontal scrolling `RecyclerView` of vertical candidate cards (6–7 visible at once on a Pixel portrait viewport) plus a right-anchored expand/collapse toggle (`▲`/`▼`) to view a full-grid overflow of homophones.
* **Card Anatomy (Top to Bottom):**
  1. **Tone Pill / Badge:** Subtle top-right tone indicator (`1`, `2`, `3`, `4`, `5`) and color-coded accent bar:
     * Tone 1: Blue (`#2563EB`)
     * Tone 2: Green (`#16A34A`)
     * Tone 3: Purple (`#9333EA`)
     * Tone 4: Red (`#DC2626`)
     * Tone 5 (Neutral): Gray (`#6B7280`)
  2. **Primary Hanzi:** Large, crisp sans-serif character or 2–4 character compound (`22sp`–`24sp`).
  3. **Stacked Micro-Glosses:** 1 to 3 concise English meanings stacked vertically (`10sp`–`11sp`, max 12 chars per line, e.g., for `天`: `day` / `sky` / `nature`; for `田`: `field` / `farm`).
  4. **`More` Footer Trigger:** Dedicated bottom strip on each card labeled `More`.
* **Interactions:**
  * **Tap Card Body:** Commits the Hanzi to the active `InputConnection`, clears the composing buffer, logs selection telemetry, and surfaces next-word/classifier predictions.
  * **Tap `More` (or Long-Press Card):** Opens an inline **Detail Drawer** overlaying the top two rows of the QWERTY keyboard without closing the IME.

### 2.2 Progressive-Disclosure `More` Detail Drawer
When triggered on any candidate card, display:
* **Header:** Large Hanzi + tone-marked Pinyin (`tiān`) + HSK level tag (e.g., `HSK 1`) + Register tag (`[Common]`, `[Literary]`, `[Colloquial]`, `[Surname]`) + `✕` close button.
* **Radical & Component Breakdown:** Character etymology/components sourced from *Make Me a Hanzi* (e.g., `甜` = `舌` tongue + `甘` sweet).
* **Common Compounds (Tap-to-Insert Pills):** Top 4–6 high-frequency words containing that character with mini-glosses (e.g., `填写` *fill out*, `填空` *fill in blank*). Tapping a pill commits the full compound immediately.
* **"Save to Review Deck" Toggle:** Bookmarks the character into the companion app's local SRS review table (also auto-triggered whenever a user opens `More` on a character).

### 2.3 Pinyin Input, Segmentation & Learner Modes
* **Multi-Syllable Greedy Max-Match Segmentation:** Typing `tianqi` automatically segments into `tian'qi` and ranks compound words (`天气` *weather*) above single-character combinations. Support apostrophe manual syllable breaks (`xi'an`).
* **Tone-Filter Mode (Toggleable Toolbar Pill):**
  * **Standard Mode (Default):** Toneless input (`tian`) shows all tones sorted by corpus frequency.
  * **Strict Tone Mode:** Appending `1`–`5` (`tian2`) filters candidates strictly to that tone (`田`, `甜`, `填`).
* **English-to-Pinyin Bridge Search (`:` prefix):**
  * Typing `:increase` queries the English gloss index and displays matching Hanzi (`增加`, `添`) with their tone-marked Pinyin (`zēngjiā`, `tiān`) inside the candidate cards so learners can discover words mid-sentence without switching apps.
* **Measure Word (Classifier) Whisperer:**
  * Immediately after committing a number (`一`–`十`, `两`, `几`, digits `1`–`9`) or demonstrative (`这`, `那`, `哪`), automatically populate the candidate bar with the top 8 general and high-frequency classifiers (`个`, `本`, `张`, `杯`, `条`, `件`, `家`, `只`) annotated with their object category (`general`, `books`, `flat/paper`, `cups`, `long/thin`, `clothing`).

### 2.4 Keyboard Controls & Pixel Ergonomics
* **Rows:**
  * **Composing / Pinyin Buffer Strip:** Shows raw segmented Pinyin (`tian'qi`) + quick mode toggles (`[Tone: Off/On]`, `[:EN]`, `[简/繁]`).
  * **Horizontal Gloss-Card Candidate Strip.**
  * **Standard 3-row QWERTY layout:** `Q–P`, `A–L`, `Shift + Z–M + Backspace`.
  * **Bottom Action Row:** `123` (Symbols/Numbers layer), **Globe Key** (calls `switchToNextInputMethod(false)` so user can switch back to Gboard in one tap), `Space` (commits top candidate when composing; inserts space when buffer is empty), `Return` (honors `EditorInfo.imeOptions` such as Send/Search/Next).
* **Haptics & Popups:** Subtle key-press vibration (`HapticFeedbackConstants.KEYBOARD_TAP`) and key preview popups matching Pixel system feel.

---

## 3. Data Pipeline & SQLite Schema (`learner_dict.sqlite`)

Include a standalone Python build script (`scripts/build_dict.py`) in the repository that downloads/ingests open-source datasets and outputs a pre-indexed, read-only SQLite database bundled into `app/src/main/assets/learner_dict.sqlite`.

### 3.1 Source Datasets
1. **CC-CEDICT:** Simplified, Traditional, numbered Pinyin, English definitions.
2. **SUBTLEX-CH (or Leiden Weibo Corpus):** Word and character frequency rankings to ensure common words (`天`, `田`) outrank rare surnames (`恬`).
3. **Make Me a Hanzi (`dictionary.txt`):** Radical decomposition and etymology hints.
4. **HSK 3.0 Word Lists:** Level tags (`1`–`6`, `7-9`).

### 3.2 Database Schema
```sql
CREATE TABLE entries (
    id INTEGER PRIMARY KEY,
    simplified TEXT NOT NULL,
    traditional TEXT NOT NULL,
    pinyin_num TEXT NOT NULL,       -- e.g., "tian1" or "tian1 qi4"
    pinyin_plain TEXT NOT NULL,     -- e.g., "tian" or "tianqi" (indexed)
    pinyin_toned TEXT NOT NULL,     -- e.g., "tiān" or "tiānqì"
    tone_primary INTEGER NOT NULL,  -- 1..5
    gloss_1 TEXT NOT NULL,          -- max 12 chars, e.g., "day"
    gloss_2 TEXT,                   -- e.g., "sky"
    gloss_3 TEXT,                   -- e.g., "nature"
    full_definition TEXT NOT NULL,
    components TEXT,                -- e.g., "大 (big) + 一 (one)"
    register_tag TEXT,              -- e.g., "Common", "Literary", "Surname"
    hsk_level INTEGER,              -- 1..7, NULL if outside HSK
    freq_rank INTEGER NOT NULL      -- lower = more frequent
);

CREATE INDEX idx_pinyin_plain ON entries(pinyin_plain, freq_rank);
CREATE INDEX idx_pinyin_num ON entries(pinyin_num, freq_rank);
CREATE INDEX idx_gloss_search ON entries(gloss_1, gloss_2, gloss_3);

CREATE TABLE compounds (
    base_char TEXT NOT NULL,
    compound_simp TEXT NOT NULL,
    compound_trad TEXT NOT NULL,
    pinyin_toned TEXT NOT NULL,
    short_gloss TEXT NOT NULL,
    freq_rank INTEGER NOT NULL
);

CREATE INDEX idx_compounds_char ON compounds(base_char, freq_rank);
```

### 3.3 Gloss Distillation Rules (`build_dict.py`)
* Strip parenthetical classifier notes (`CL:...`), variant cross-references (`variant of ...`), and surname entries unless no common meaning exists (if only a surname exists, set `register_tag = 'Surname'` and `gloss_1 = 'surname'`).
* Split remaining definitions on `/` and `;`, trim whitespace, and select up to 3 shortest phrases `<= 12` characters each.

---

## 4. Android Technical Architecture

### 4.1 Project Structure
```text
learners-pinyin-ime/
├── PRD.md
├── scripts/
│   └── build_dict.py                 # Downloads CC-CEDICT + MakeMeAHanzi -> builds SQLite
├── app/
│   ├── src/main/
│   │   ├── assets/
│   │   │   └── learner_dict.sqlite   # Pre-built read-only lexicon
│   │   ├── java/com/learnerspinyin/ime/
│   │   │   ├── service/
│   │   │   │   └── LearnersPinyinService.kt   # InputMethodService lifecycle & InputConnection
│   │   │   ├── engine/
│   │   │   │   ├── PinyinSegmenter.kt         # Syllable splitter & tone parser
│   │   │   │   ├── LexiconRepository.kt       # SQLite query layer + LRU cache
│   │   │   │   └── ClassifierPredictor.kt     # Post-number/demonstrative measure words
│   │   │   ├── ui/
│   │   │   │   ├── KeyboardContainerView.kt   # Root view coordinating bar, drawer, QWERTY
│   │   │   │   ├── CandidateCardAdapter.kt    # RecyclerView adapter for vertical gloss cards
│   │   │   │   ├── DetailDrawerView.kt        # Overlay for radicals, compounds & SRS save
│   │   │   │   └── QwertyKeyboardView.kt      # Custom View / Compose key grid + symbol layer
│   │   │   └── companion/
│   │   │       ├── MainActivity.kt            # Setup wizard, Pixel enable deep-link, SRS deck
│   │   │       └── UserProgressDb.kt          # Room DB tracking lookup friction & saved words
│   │   ├── res/xml/
│   │   │   └── method.xml                     # Input method subtype configuration (zh-CN)
│   │   └── AndroidManifest.xml
```

### 4.2 Companion App (`MainActivity.kt`)
Because Android requires an Activity launcher to guide first-time IME setup and house learner review data:
1. **3-Step Pixel Setup Wizard:**
   * Button 1: Deep-links directly to `Settings.ACTION_INPUT_METHOD_SETTINGS` so the user can toggle **Learner's Pinyin** ON.
   * Button 2: Triggers `InputMethodManager.showInputMethodPicker()` to select it as default.
   * Embedded sandbox `EditText` right below so the user can test typing immediately without leaving the app.
2. **Lookup Friction / Review Deck Tab:**
   * Displays characters the user inspected via `More` (sorted by lookup count and recency) with tone badges, glosses, and a simple flashcard flip drill or CSV/Anki export.

---

## 5. Non-Functional Requirements & Edge Cases
* **Performance:** SQLite database copied from `assets/` to `context.getDatabasePath()` on first run; all candidate queries run on `Dispatchers.IO` with an in-memory `LruCache<String, List<LexiconEntry>>(500)` guaranteeing `<10ms` repeat lookups.
* **Dark / Light Theme:** Follow Android system `Configuration.UI_MODE_NIGHT_MASK` automatically (clean off-white `#F3F4F6` cards in Light Mode, `#1F2937` cards in Dark Mode, preserving legible tone-color accents in both).
* **Edge Cases:**
  * **Password / numeric input types** (`InputType.TYPE_TEXT_VARIATION_PASSWORD`, `TYPE_CLASS_NUMBER`): Automatically switch to raw ASCII/numeric mode without Pinyin interception.
  * **Backspace while composing:** Deletes the last Pinyin character from the composing buffer rather than deleting committed text in the host app; only deletes host app text once the composing buffer is empty.
  * **Empty candidate state** (e.g., typo `xqz`): Show raw Pinyin as fallback commit option and clear message `No Hanzi match`.

---

## 6. Phased Implementation Plan for Claude Code

Execute in the following sequential milestones so each step compiles and is testable on the connected Google Pixel:

1. **Milestone 1 — Lexicon Pipeline:** Write and run `scripts/build_dict.py` to generate a verified `learner_dict.sqlite` containing at least 30,000 single-character and compound entries with clean 1–3 line glosses, tone numbers, radicals, and compound mappings.
2. **Milestone 2 — Core Android IME & Vertical Gloss Cards:** Scaffold the Android Gradle project (Kotlin, `minSdk 26`, `targetSdk 35`), `AndroidManifest.xml`, `method.xml`, `LearnersPinyinService`, `QwertyKeyboardView`, and the `RecyclerView` vertical gloss-card candidate strip. Verify `adb install` on Pixel and basic typing (`tian` -> `天 / day / sky / nature`).
3. **Milestone 3 — `More` Detail Drawer & Learner Superpowers:** Implement `DetailDrawerView` (radical breakdown + tap-to-insert compound pills), `PinyinSegmenter` (multi-syllable + `tian1` tone filtering), `:english` reverse lookup, and `ClassifierPredictor`.
4. **Milestone 4 — Companion App & SRS Friction Log:** Build `MainActivity` with the one-tap Android IME settings launcher, live test text box, and `UserProgressDb` (Room) logging every `More` tap into a reviewable vocabulary list.