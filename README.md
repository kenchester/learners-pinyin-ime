# Learner's Pinyin

A pinyin keyboard for people learning Mandarin. As you type, every word appears as a card with its meaning and
its tones in colour, so you learn the word while you type it. It works offline and has no ads or tracking.

## Install

| Your phone | Guide |
| --- | --- |
| **Android** | **[README_ANDROID.md](README_ANDROID.md)** |
| **iPhone** | **[README_IOS.md](README_IOS.md)** |

There is no app-store version. **Android has a ready-made download** (a few taps, no computer): see the Android guide.
**iPhone** has to be built on a Mac with free tools, because Apple only allows one-tap installs for paid developer accounts.
Both guides are written for people who do not program.

## What it does

- Vertical gloss cards: hanzi, up to three meanings, and one coloured tone badge per syllable.
- Tap the top of a card to type the word; tap the bottom for **More**: character parts, compounds, speech, save to your deck.
- Tone mode (type `tian2`), English lookup (`EN→中`), "did you mean xi'an?" chips, measure-word hints, simplified/traditional.
- Your lookups become a review deck: quick prompts while you type, a flip drill, a tone drill, tone statistics, CSV and Anki export.
- Words you pick twice rise to the top next time.

## For developers

The project is MIT licensed; the dictionary data it downloads has its own terms ([DATA_SOURCES.md](DATA_SOURCES.md)).

- Android (Kotlin): `app/`. Build: `./gradlew testDebugUnitTest assembleDebug` (the first build creates the dictionary).
- iPhone (Swift/UIKit): `ios/`, see [ios/README.md](ios/README.md).
- The dictionary pipeline is `scripts/build_dict.py`. Product spec: [PRD.md](PRD.md). Contributing: [CONTRIBUTING.md](CONTRIBUTING.md).

Conventions the engines rely on: `pinyin_plain` writes ü as `v`; `pinyin_num` is space-separated;
`components` is `formula\nhint`; `gloss_index` powers the `EN→中` lookup.

## License

The code is under the [MIT License](LICENSE). The dictionary data you download when building has its own terms,
listed in [DATA_SOURCES.md](DATA_SOURCES.md). The MIT License does not cover it.
