# Install Learner's Pinyin on Android

**You do not need to know how to program.** It is free, works offline, and collects nothing.

## The easy way: download it (about 5 minutes, no computer needed)

1. On your Android phone, open this link in Chrome:
   **<https://github.com/kenchester/learners-pinyin-ime/releases/latest>**
2. Scroll to **Assets** and tap **learners-pinyin-0.5.0.apk** (the file name ends in `.apk`). If the number differs, take the newest.
3. Chrome may say the file "can harm your device". That message appears for every app that is not from the Play Store.
   Tap **Download anyway** (or **OK**).
4. When the download finishes, tap **Open**. If you miss it, open the **Downloads** app and tap the file.
5. Android may say your phone is not allowed to install unknown apps from Chrome. Tap **Settings**, switch on
   **Allow from this source**, press back, and tap **Install**.
6. Google Play Protect may say **"App blocked"** or **"Unrecognised app"** because the app is new and not in the Play Store.
   Tap **More details**, then **Install anyway**. If a **Scan app** option appears, you can use it first.
7. Tap **Open**. Go to **[Turn the keyboard on](#turn-the-keyboard-on)** below.

**Updating:** download the newest file the same way and install it over the old one. Your saved words stay.
**Removing:** uninstall it like any app. This also deletes your saved words.

## Turn the keyboard on

1. In the app, open the **Setup** tab. Press **Open keyboard settings** and switch on Learner's Pinyin, then come back and press **Choose keyboard** and select it.
2. Open any app where you type, tap a text box, and pick **Learner's Pinyin** from the keyboard menu
   (the keyboard icon at the bottom right, or the globe key).
3. Type `nihao` and tap a card. If a Chinese word appears, you are done.

Prefer to do it by hand? Settings > System > Keyboard > On-screen keyboard > Manage on-screen keyboards, and turn on Learner's Pinyin.

## Using it

- Type pinyin. Each card shows the word, its meaning, and its tones as coloured numbers (1 blue, 2 green, 3 purple, 4 red).
- Tap the **top** of a card to type that word. Tap the **bottom** (or hold) to see more: parts, example compounds, a speaker button, and a star to save the word.
- Saved words come back as quick review prompts when you are not typing. Open the app for the full review deck, drills and exports.
- Hold the **space bar** for the "View deck" shortcut. The globe key lists your keyboards.

## If something goes wrong

| What you see | What to do |
| --- | --- |
| "Can't install" or "App not installed" | If you had an older copy that was built differently, uninstall it first (this deletes its saved words; export them first from the Review deck tab), then install again. |
| Chrome will not let you open the file | Open the Downloads app and tap the file there. |
| The keyboard does not appear | Finish "Turn the keyboard on". Then tap a text box and use the keyboard icon at the bottom right to switch. |

## The harder way: build it yourself

Only needed if you want to change the app. The steps below use a computer.

## Part 1: Get the tools (on your computer)

1. **Android Studio** (free): download from <https://developer.android.com/studio>, install it, and open it once.
   Accept the default choices. It brings everything else Android needs.
2. **Python 3** (free): download from <https://www.python.org/downloads/> and install it.
   - On **Windows**, tick **"Add python.exe to PATH"** on the first installer screen.
   - On a **Mac**, if you already have Xcode or are asked to install "command line tools", that is enough.
3. **This project**: on this GitHub page click the green **Code** button, then **Download ZIP**, and unzip it.

## Part 2: Get your phone ready

1. Open **Settings > About phone** and tap **Build number** 7 times. It says "You are now a developer".
2. Open **Settings > System > Developer options** and turn on **USB debugging**.
   (On some phones Developer options is under Settings > Additional settings.)
3. Plug the phone into the computer. When the phone asks "Allow USB debugging?", tap **Allow**.

## Part 3: Build it and put it on your phone

1. In Android Studio choose **Open** and pick the unzipped project folder.
2. Wait for the bar at the bottom to finish ("Gradle sync"). The first time takes several minutes. If a message offers
   to install something (an "SDK platform" or licences), click it and accept.
3. At the top, check that your phone's name is shown in the device menu, then press the green **Run** button (a triangle).
4. The first build also downloads the dictionary and builds it. This takes a few minutes. Let it finish.
5. **Learner's Pinyin** now opens on your phone.

### Build troubleshooting

| What you see | What to do |
| --- | --- |
| Your phone is not in the device menu | Replug the cable, accept "Allow USB debugging" on the phone, try another cable, or choose "File transfer" mode in the USB notification. |
| "SDK location not found" | Open Android Studio once and let it finish its first-run setup, then open the project again. |
| "Dictionary missing" or a Python error | Install Python (Part 1; on Windows tick "Add python.exe to PATH"), restart Android Studio, press Run again. |
| The build stops while downloading | Check your internet connection and press Run again. It continues where it left off. |

After building, continue with [Turn the keyboard on](#turn-the-keyboard-on).

## For developers: command line

```sh
./gradlew testDebugUnitTest assembleDebug     # builds the dictionary on the first run
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Needs JDK 17 and the Android SDK (`ANDROID_HOME`, or `sdk.dir` in `local.properties`). See [README.md](README.md).
