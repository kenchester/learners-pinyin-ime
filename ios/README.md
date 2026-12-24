# iOS port

Status: the **core is ported and tested**; the keyboard extension and companion app are **not started**
because they need Xcode (this repo's author has only the Command Line Tools so far).

## What exists: `LearnerCore`

A Swift package, line-for-line port of the Android engine, using the same `learner_dict.sqlite`:

| Swift | Kotlin original |
| --- | --- |
| `PinyinSegmenter` | `engine/PinyinSegmenter.kt` |
| `Lexicon` (candidates, English lookup, detail drawer) | `engine/LexiconRepository.kt` |
| `ClassifierPredictor` | `engine/ClassifierPredictor.kt` |
| `Schedule`, `WordProgress` | `companion/Review.kt` |

Build the dictionary once (`python3 -I scripts/build_dict.py`), then from `ios/`:

```sh
swift test
```

With only the Command Line Tools installed, the `Testing` framework needs explicit paths:

```sh
D=/Library/Developer/CommandLineTools/Library/Developer
swift test -Xswiftc -F -Xswiftc $D/Frameworks -Xlinker -F -Xlinker $D/Frameworks \
  -Xlinker -rpath -Xlinker $D/Frameworks -Xlinker -rpath -Xlinker $D/usr/lib
```

Tests skip themselves if the dictionary has not been built. Set `LEARNER_DICT` to use another file.

## What is left

Everything below needs Xcode (Mac App Store, several GB) and, for a real iPhone, an Apple Developer account.
The iOS Simulator is free.

1. **Xcode project** with a container app and a Keyboard Extension target that links `LearnerCore`
   and bundles `learner_dict.sqlite` (open it straight from the extension bundle; no copy needed).
2. **Keyboard UI** in UIKit: QWERTY, the composing strip, gloss cards, tone pills, the More drawer.
   The Android views in `app/src/main/java/.../ui/` are the reference.
3. **Companion app**: setup help, review deck, drills, CSV/Anki export. Store progress in SwiftData or
   Core Data, or GRDB if you want to mirror the Room tables.
4. **Speech** with `AVSpeechSynthesizer` (zh-CN), replacing Android TextToSpeech.

## iOS differences to design for

- **Globe key**: use `needsInputModeSwitchKey` / `handleInputModeList(from:with:)`; iOS provides the picker.
- **No "open the app" from a keyboard.** Extensions cannot launch their container app through a public API,
  so the Android "View deck" menu and "Deck ›" pill need another design: show the deck inside the keyboard,
  or tell the user to open the app.
- **Sharing the deck with the app** needs an App Group. Apple's documentation says a keyboard without
  "Allow Full Access" cannot share a container with its app. Check this on a device before relying on it;
  the review prompt could fall back to keyboard-only storage.
- **Password and secure fields**: iOS swaps in the system keyboard automatically.
- **Memory**: keyboard extensions have a small memory limit. SQLite reads on demand, which suits this design;
  measure on a device.
- **Long-press space menu**: iOS keyboards usually use long-press for trackpad-style cursor movement.
  Decide whether to keep the menu.
