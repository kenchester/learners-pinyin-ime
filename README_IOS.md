# Install Learner's Pinyin on iPhone

**Be aware first:** Apple only lets an app be installed with one tap from the App Store, and publishing there costs
$99 a year, which this project does not pay. The free alternative is to build the app yourself, which needs a
**Mac**. You do not need to know how to program, but it is a longer process than installing from an app store.

If you only want to **try it**, you can run it in the iPhone Simulator on your Mac without an iPhone (see the end).

**What you need**
- A Mac and an iPhone with iOS 15 or newer, plus a USB cable
- A free Apple ID (the one you already use for the App Store is fine)
- About 30 GB free (Xcode is large) and an internet connection
- No payment and no paid developer account

**Good to know:** apps installed this way **expire after 7 days**. When it stops opening, plug the phone in and press
Run again; your saved words stay. A free Apple ID can have 3 such apps at once.

## Part 1: Get the tools (on your Mac)

1. Install **Xcode** from the Mac App Store (free, a large download). Open it once and let it install extra components.
2. Download this project: on this GitHub page click the green **Code** button, then **Download ZIP**, and unzip it.

## Part 2: Prepare the project

1. Open the unzipped folder, then the `ios` folder, and double-click **LearnersPinyin.xcodeproj**. Xcode opens.
2. Sign in: **Xcode > Settings > Accounts**, click **+**, choose **Apple ID**, and sign in.
3. In the left sidebar click the blue **LearnersPinyin** project icon. Under **TARGETS** pick **LearnersPinyin**, open the
   **Signing & Capabilities** tab, tick **Automatically manage signing**, and set **Team** to your name (Personal Team).
4. Do the same for the other target, **LearnersKeyboard**.
5. If Xcode says the bundle identifier is not available, change `com.learnerspinyin.ios` to something unique in
   **both** targets, for example `com.yourname.pinyin` and `com.yourname.pinyin.keyboard`. The keyboard's identifier must be
   the app's identifier followed by `.keyboard`.

## Part 3: Get your iPhone ready

1. Plug the iPhone into the Mac and tap **Trust** if it asks.
2. On the iPhone open **Settings > Privacy & Security > Developer Mode**, switch it on, and restart when asked.

## Part 4: Build and install

1. At the top of the Xcode window choose your iPhone from the device menu, then press the **Run** button (a triangle).
2. The first build also downloads the dictionary and builds it. This takes a few minutes. Let it finish.
3. If the phone says "Untrusted Developer": **Settings > General > VPN & Device Management**, tap your Apple ID, tap **Trust**.

## Part 5: Turn the keyboard on

1. On the iPhone open **Settings > General > Keyboard > Keyboards > Add New Keyboard** and choose **Learner's Pinyin**.
2. In any text box, tap the **globe** key (bottom left) to switch to Learner's Pinyin.
3. Type `nihao` and tap a card. If a Chinese word appears, you are done.

You do **not** need to turn on "Allow Full Access". The keyboard works completely offline and keeps your saved words on the phone.

## Using it

- Type pinyin. Each card shows the word, its meaning and its tones as coloured numbers (1 blue, 2 green, 3 purple, 4 red).
- Tap the **top** of a card to type the word. Tap the **bottom** (or hold) for more: parts, compounds, a speaker button and a star to save it.
- **Deck** opens your saved words, with a flip-card drill, a tone drill, tone statistics, and CSV or Anki export.
  The export is typed into the text box: copy it from there into a file.
- **▼** shows every match in a grid. **Tone** lets you type tone numbers. **EN→中** finds Chinese words from English.
- Saved words come back as review prompts when you are not typing.

## If something goes wrong

| What you see | What to do |
| --- | --- |
| "Signing for ... requires a development team" | Part 2, steps 3 and 4: choose your Personal Team for both targets. |
| "Bundle identifier is not available" | Part 2, step 5: choose your own unique identifiers. |
| The iPhone is not listed | Unlock it, replug, tap Trust, and check Developer Mode is on. |
| "Dictionary build failed" | Check your internet connection and press Run again. |
| The keyboard is not in the list | Run again, then check Settings > General > Keyboard > Keyboards > Add New Keyboard. |
| It stopped opening after about a week | Free-account installs expire. Plug in and press Run again. |

**Removing:** press and hold the app icon, then Remove App. This also deletes your saved words.

## Just want to try it, with no iPhone?

In Xcode choose an **iPhone Simulator** (for example iPhone 17) in the device menu and press Run. In the simulator,
open Settings > General > Keyboard > Keyboards > Add New Keyboard > Learner's Pinyin, then switch with the globe key.
This path has been tested; installing on a real iPhone follows Apple's documented steps for free accounts but has not
yet been tried on this project's own phone.

## For developers

See [ios/README.md](ios/README.md) for the code layout, tests and the list of what is not ported yet.
