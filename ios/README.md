# iOS

An iPhone keyboard extension plus a small setup app, sharing the Android app's dictionary and typing logic.
It needs **no paid Apple Developer account** and **no "Allow Full Access"**.

Status: builds and runs in the iOS Simulator; the automated UI tests below pass. It has not been tried on a
physical iPhone yet.

## Run it

You need Xcode (free) and [XcodeGen](https://github.com/yonaskolb/XcodeGen) only if you change `project.yml`
(the generated `LearnersPinyin.xcodeproj` is committed).

```sh
python3 -I scripts/build_dict.py          # from the repo root: the dictionary is not in git (DATA_SOURCES.md)
cd ios
open LearnersPinyin.xcodeproj             # pick an iPhone simulator, press Run
```

Then, in the simulator or on a phone: Settings > General > Keyboard > Keyboards > Add New Keyboard >
Learner's Pinyin. In any text field, tap the globe key to switch to it.

**On your own iPhone, free:** in Xcode select each target (`LearnersPinyin` and `LearnersKeyboard`), open
Signing & Capabilities, tick Automatically manage signing and choose your Personal Team (a free Apple ID).
Builds installed this way expire after 7 days; run again to renew. The App Store, TestFlight and longer
installs need the paid program, and nothing here does.

## Tests

```sh
swift test                                 # LearnerCore: 41 tests (segmenter, lookup, typing logic, deck, schedule)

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

Pinyin typing with tone-coloured gloss cards (one tone badge per syllable); partial commits; space picks the top card;
`'` for syllable breaks; "did you mean xi'an" chips; learned ranking after two picks; tone mode (1-5 buttons);
EN→中 reverse lookup with pinyin fallback; 拼 pinyin-on-cards; 简/繁; measure-word hints; More drawer
(HSK level, components, compounds, speaker, save to deck); review prompts when a deck word is due; the deck list
(tap to type, swipe to remove); symbols layer; return-key labels; system keyboard for passwords.
The deck lives in the keyboard's own storage (a small JSON file), so no App Group is needed.

## Not yet ported

Tone drill, tone-frequency stats, CSV/Anki export, the overflow grid (the Android ▼ button),
key-press previews, and haptics (which need Full Access on iOS). The deck is not shared with the app.
iOS also has no equivalent of the Android long-press-space menu or "open the app from the keyboard",
so the Deck button opens the deck inside the keyboard instead.
