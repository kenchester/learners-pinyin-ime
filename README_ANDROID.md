# Install Learner's Pinyin on Android

**You do not need to know how to program.** There is no ready-made download yet, so you build the app once on a
computer and send it to your phone. Expect about 30 minutes, most of it waiting. You do this once.

**What you need**
- An Android phone (Android 8 or newer) and a USB cable
- A computer: Windows, Mac or Linux, with an internet connection and about 10 GB free
- No accounts and nothing to pay for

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

## Part 4: Turn the keyboard on

1. In the app, open the **Setup** tab and press the buttons in order: **enable**, then **choose**.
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
| Your phone is not in the device menu | Replug the cable, accept "Allow USB debugging" on the phone, try another cable, or choose "File transfer" mode in the USB notification. |
| "SDK location not found" | Open Android Studio once and let it finish its first-run setup, then open the project again. |
| "Dictionary missing" or a Python error | Install Python (step 2 above; on Windows tick "Add python.exe to PATH"), restart Android Studio, press Run again. |
| The build stops while downloading | Check your internet connection and press Run again. It continues where it left off. |
| The keyboard does not appear | Finish Part 4. Then tap a text box and use the keyboard icon at the bottom right to switch. |

**Updating:** download the new ZIP and press Run again. Your saved words stay.
**Removing:** uninstall "Learner's Pinyin" like any app. This also deletes your saved words.

## For developers: command line

```sh
./gradlew testDebugUnitTest assembleDebug     # builds the dictionary on the first run
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Needs JDK 17 and the Android SDK (`ANDROID_HOME`, or `sdk.dir` in `local.properties`). See [README.md](README.md).
