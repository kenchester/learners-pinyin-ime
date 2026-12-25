# iOS

An iPhone keyboard extension plus a small setup app, sharing the Android app's dictionary and typing logic.
It needs **no paid Apple Developer account** and **no "Allow Full Access"**.

Status: builds and runs in the iOS Simulator; the automated UI tests below pass. It has not been tried on a
physical iPhone yet.

> **Installing it?** Read [../README_IOS.md](../README_IOS.md). This file is for developers.

## Run it

You need Xcode (free). [XcodeGen](https://github.com/yonaskolb/XcodeGen) is only needed if you change `project.yml`
(the generated `LearnersPinyin.xcodeproj` is committed).

```sh
cd ios
open LearnersPinyin.xcodeproj             # pick an iPhone simulator, press Run
```

The first build creates the dictionary (`scripts/build_dict.py`, needs internet; see `../DATA_SOURCES.md`).
Then, in the simulator or on a phone: Settings > General > Keyboard > Keyboards > Add New Keyboard > Learner's Pinyin.
To run on your own iPhone with a free Apple ID, see `../README_IOS.md`.

## Tests

```sh
swift test                                 # LearnerCore: 47 tests (segmenter, lookup, typing logic, deck, schedule, drills, export)

xcodebuild test -project LearnersPinyin.xcodeproj -scheme LearnersPinyin \
  -destination 'platform=iOS Simulator,name=iPhone 17' CODE_SIGNING_ALLOWED=NO
```

The UI tests add the keyboard to the simulator, switch to it, type, pick cards, open More and the deck,
and save screenshots to `$TEST_RUNNER_SHOT_DIR`. To add the keyboard to a simulator by hand:

```sh
xcrun simctl spawn booted defaults write .GlobalPreferences AppleKeyboards -array \
  "en_US@sw=QWERTY;hw=Automatic" "emoji@sw=Emoji" "com.learnerspinyin.ios.keyboard"
```
then restart the simulator.

## Layout

| Path | What |
| --- | --- |
| `Sources/LearnerCore` | Platform-independent Swift package: `PinyinSegmenter`, `Lexicon` (SQLite), `Composer` (the typing state machine), `DeckStore`, `Schedule`, `ClassifierPredictor`. Ports of the Kotlin engine. |
| `Keyboard/` | The keyboard extension (UIKit): QWERTY, gloss-card strip, More drawer, review prompt, deck list, speech. |
| `App/` | The container app (SwiftUI): setup steps and a text field to try it. |
| `UITests/` | Simulator UI tests. |
| `project.yml` | XcodeGen spec for the project. |

## What works

Everything on the Android keyboard except the items below: pinyin typing with tone-coloured gloss cards (one badge per
syllable); partial commits; `'` for syllable breaks; "did you mean xi'an" chips; learned ranking; tone mode; EN→中 lookup
with pinyin fallback; 拼; 简/繁; measure-word hints; More drawer (HSK, components, compounds, speaker, save);
review prompts; the deck (tap to type, swipe to remove) with tone statistics, flip drill, tone drill, and CSV/Anki export;
the ▼ card grid; key-press previews; symbols layer; return-key labels; system keyboard for passwords.
The deck lives in the keyboard's own storage (a small JSON file), so no App Group or paid account is needed.
Export is typed into the text field (a keyboard cannot open the share sheet); copy it from there.

## Not ported

Haptics (they need Full Access on iOS). The deck is not shared with the container app, and iOS has no equivalent of the
Android long-press-space menu or "open the app from the keyboard"; the Deck button opens the deck inside the keyboard.
