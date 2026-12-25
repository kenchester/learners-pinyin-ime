# Learner's Pinyin IME

Android keyboard for Mandarin learners: vertical gloss cards, tone colours, a More drawer
(radicals, compounds), English-to-pinyin lookup, measure-word hints, and a review deck of
the words you looked up. Spec: [PRD.md](PRD.md).

## Build and run

You need JDK 17, the Android SDK (platform 35, build-tools 35.0.0) and Python 3.

The dictionary database is not in this repository (see [DATA_SOURCES.md](DATA_SOURCES.md)),
so build it first. This downloads the sources into `build/raw/`:

```sh
git clone https://github.com/kenchester/learners-pinyin-ime.git
cd learners-pinyin-ime
python3 -I scripts/build_dict.py
```

Then point Gradle at your SDK (set `ANDROID_HOME`, or put `sdk.dir=/path/to/sdk` in `local.properties`) and build:

```sh
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Open the app and follow the Setup tab (enable the keyboard, choose it, try it).
On a phone, first enable Developer options and USB debugging, plug in, and approve the prompt.

## The dictionary

```sh
python3 -I scripts/build_dict.py          # writes app/src/main/assets/learner_dict.sqlite
python3 -I scripts/build_dict.py --verify # checks an existing build
```

Conventions the engine relies on: `pinyin_plain` writes ü as `v`; `pinyin_num` is space-separated;
`components` is `formula\nhint`; `gloss_index` powers the `EN→中` lookup.

## Using it

- Type pinyin; tap a card to commit, space commits the top card, `'` forces a syllable break (`xi'an`).
- Picking a word that covers only the front of the buffer commits it and keeps composing the rest.
- **Tone: On** shows 1-5 buttons (with tone marks) in the strip; `tian2` then returns only tone-2 characters.
- **EN→中** looks up by English meaning (`increase` -> 增加 zēngjiā); if nothing matches it falls back to pinyin.
- **拼** shows tone-coloured pinyin on every card (remembered between sessions).
- After a number or 这/那/哪 the strip offers measure words.
- Tap the bottom half of a card (or long-press it) to open **More**; tap the top half to pick the word.
  The first time a word is opened it is saved to the Review deck automatically; the star toggles it.
  The drawer also has **Deck ›** (opens the app) and a speaker button (Android text-to-speech).
- Hold **space** for a menu with **View deck**; tap the globe for the keyboard picker.
- Ambiguous splits: typing `xian` offers an `xi'an 西安` chip. Words you pick twice rise to the top of their group.
- When a deck word is due and nothing is being typed, a review prompt fills the empty strip
  (reveal, then Again / Got it; "Skip 1h" snoozes). Spacing is Leitner: 1 h, 1 d, 3 d, 7 d, 14 d.
- The Review deck tab has the lookup list, tone-frequency stats, a flip drill, a tone drill, and CSV / Anki export.
- The deck and your picks are included in Android Auto Backup; the 30 MB dictionary copy is not.

## Layout

- `scripts/build_dict.py` - lexicon pipeline
- `ios/` - iPhone keyboard, Swift port of the engine (`LearnerCore`)
- `engine/` - `LexiconRepository` (SQLite + LRU), `PinyinSegmenter`, `ClassifierPredictor`
- `ui/` - keyboard container, QWERTY view, gloss-card adapter, More drawer
- `service/LearnersPinyinService.kt` - the IME
- `companion/` - setup + review app, Room `UserProgressDb`, exports

The lexicon is plain SQLite with no Android dependencies, so an iOS keyboard can reuse it unchanged.

## iOS

An iPhone keyboard (free to build and run, no paid developer account) lives in `ios/`; see [ios/README.md](ios/README.md).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

The code is under the [MIT License](LICENSE). The dictionary data you download when building
has its own terms, listed in [DATA_SOURCES.md](DATA_SOURCES.md). The MIT License does not cover it.
