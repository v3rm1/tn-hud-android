# TN-HUD for Android

A home app for Samsung (One UI) phones that shows the day as a thread. One fine line runs down the left of every screen, coloured by the hour, and what the screen has to say hangs on it at the time it belongs to. Home, lock screen, notifications, app switcher, volume, calls and screen saver all look and work the same way: pure black, Tokyo Night colours, words instead of icons.

<p align="center">
  <img src="docs/screenshots/home.png" width="900" alt="The home with the day's ring and thread, the notification panel, the thread over an app, and an incoming call">
</p>
<p align="center"><sub>Home · panel · the thread over an app · incoming call. Rendered on a computer with made-up data.</sub></p>

**[Features.md](Features.md) lists every feature with the gesture, word or setting that gets you to it**, a gesture table, all pages and actions, the typed commands and every switch with its default.

Built for a Galaxy S24 Ultra on One UI, but resolution independent. Android 8.0 (API 26) or newer; some features need a newer Android and say so.

## What it does

- **Home.** The whole day as a ring, and what is still to come on the thread below it: events, tasks, messages, bills, departures, rain. Four views (now, world, focus, ops) follow the situation. Drag along the ring to see another time, drag an event to move it, pull the thread aside to add something.
- **Apps and search.** The apps stand as letters along the thread. The search bar is a line above the keyboard that finds apps, people, events, files and settings, and does things with what it found. There is no app drawer.
- **Notifications.** Pop-ups and the panel are rows of the thread, with replies in place, codes to copy and an inbox across chat apps. What you never open stops popping up.
- **Over any app.** A thin line at the right edge brings the app switcher, workspaces, and what can be done with the text on the screen. Any part of the screen can be picked for its text, picture or colour.
- **Lock screen and screen saver.** The same thread and ring, with music, lyrics and the situation you are in (navigating, a timer, a stop, a meeting).
- **Calls.** A call screen, a dialler, and what the phone knows about who is calling.
- **Ask.** An assistant on the phone's own graphics chip (Gemma 4 E2B). It answers from your calendar, messages, paths and notes, does what TN-HUD can do, and learns which sources help. Off until you download the model.
- **Keyboard.** English, German and Polish, with sums, units, snippets, a clipboard and answers from the phone.
- **Days and places.** When to leave, departures, trips, errands, shopping, recorded paths, peaks, sun and moon lines, a camera page for the Fujifilm X-T50, a kitchen, a music library.
- **Privacy tools.** Audits of what apps may do, permissions for ten minutes only, one app's network cut off, ad blocking through DNS.
- **Scripts.** `tnhud` in Termux reads the phone's state, runs any action, puts rows on the thread and waits for events. Notes, tasks and rules live as text in an Obsidian vault.

What changed in each version is in [`app/assets/whatsnew.txt`](app/assets/whatsnew.txt), and on the phone under Settings › Backup & about › Updates.

## The parts

| APK | What it is | Needed |
|---|---|---|
| `TN-HUD-Live.apk` | The home app, lock screen, panel, keyboard, dialler, screen saver and Ask | Yes |
| `TN-HUD-Link.apk` | Notification companion: messages, music, badges, pop-ups | For anything with notifications or music |
| `TN-HUD-Icons.apk` | Icon pack for other launchers; TN-HUD itself shows no icons | No |

In the repository besides: a Galaxy Watch face and app (`watch`, `watch-app`), a Gboard theme (`extras/gboard`), the home in a computer's terminal (`tools/tnhome`), a command line to the PC (`tools/pcbus`) and the Obsidian sync for the phone (`tools/obsidian-phone`).

## Install

1. Download the APKs from the releases (the *nightly* pre-release follows `main`), or build them (below).
2. Install `TN-HUD-Live.apk` and `TN-HUD-Link.apk`, allowing installs from the app you opened them with.
3. Open TN-HUD's settings and make it the home app: Apps & panel › Home app.
4. Set the wallpaper: Look › Wallpaper, then choose *Home and lock screens*. It draws the lock screen.
5. Allow TN-HUD Link notification access: Security & permissions › Notification link.
6. Allow the accessibility service for the panel, the pop-ups and the thread over apps: Apps & panel › Panel everywhere.

Everything else is optional and explained where it is asked for. [Setting up](Features.md#setting-up) has the rest: Shizuku, Termux, Ask, the keyboard and the phone app. `doctor`, typed to Ask, says what works and what is missing.

Later versions come through the app itself: it checks GitHub every six hours and installs after a tap.

### Play Protect

Sideloaded apps that ask for notification access, accessibility or device admin are restricted by Play Protect's enhanced fraud protection. Install with `adb install`, or allow restricted settings in *App info › ⋮*. Device admin is only for the optional count of failed unlocks. The accessibility service reads the screen when you ask it to (the thread over an app, Ask over an app, a region, a macro), learns which app is in front for app rules and the focus shield, and, when you write in a chat with TN-HUD's keyboard, reads whose chat it is (Settings › Notifications switches that off); password managers and banking apps are left alone.

### In place of One UI

With [Shizuku](https://shizuku.rikka.app/) running (shell rights, no root), Settings › System › One UI takeovers switches off One UI's status bar icons, panel, pop-ups, recents and volume, so that TN-HUD's own take over. *Give everything back* returns them at once. Settings › System › Debloat switches off telemetry, ad services, Bixby and AR apps (`app/assets/debloat.txt`); nothing is removed from the system. `scripts/debloat.sh status|apply|undo` does the same over adb.

Without Shizuku, the system's pop-ups can be switched off over adb (`1` turns them on again):

```sh
adb shell settings put global heads_up_notifications_enabled 0   # Android's pop-ups
adb shell settings put system edge_lighting 0                    # One UI's brief pop-ups
```

Samsung's own lock screen parts (Now bar, shortcuts, contact information) are switched off in Android's Settings › Lock screen and AOD, its clock with Good Lock › ClockFace (an empty custom clock).

## Build

No Gradle. You need a JDK (8+, tested with 17/21) and the Android SDK command-line pieces:

```sh
sdkmanager "platforms;android-37.2" "build-tools;37.0.0"
export ANDROID_HOME=~/Library/Android/sdk     # macOS default; ~/Android/Sdk on Linux
./build.sh          # -> dist/TN-HUD-Live.apk
./build.sh icons    # -> dist/TN-HUD-Icons.apk
./build.sh link     # -> dist/TN-HUD-Link.apk (notification companion)
./build.sh all
```

The pipeline is `javac → d8 (or dx) → aapt → zipalign → apksigner`. The code compiles against the newest stable platform, Android 17 (API 37.2), and targets API 37 (minSdk 26). Older code still reaches newer APIs by reflection, from when the build used API 23; new code calls them directly behind a `Build.VERSION.SDK_INT` check.

### GitHub Actions

`.github/workflows/build.yml` runs `test.sh` and builds all three APKs (wallpaper app, icon pack, notification link) on every push and pull request; each is its own artifact on the run's *Artifacts*. Every push to `main` also refreshes the *nightly* pre-release with the plain APKs. Pushing a tag such as `v32` publishes a release with the APKs attached, which Obtainium can follow; a commit pushed with a `v*` tag is built once, by the tag run.

`scripts/ci-install.sh [commit]` (run after a push) waits for that commit's CI run, then installs each nightly APK whose versionCode is newer than the one on the phone, over USB or wireless debugging; it then checks that the pull-down service came back, restarts Shizuku's server if debugging dropped it, and checks the swipe watcher.

`scripts/smoke.sh [out-dir]` opens the main screens on the phone over adb, screenshots each and fails on a crash or a dead process. The screenshots show personal data; they stay outside the repository.

To sign CI builds with your key, add three repository secrets (*Settings › Secrets and variables › Actions*):

```sh
base64 -i keystore/tn-hud.jks | pbcopy     # paste as KEYSTORE_BASE64
# KS_PASS   = keystore password
# KEY_ALIAS = tnhud
```

Without the secrets the workflow signs with a throwaway key (artifact name ends in `-throwaway`): fine for testing, but it won't install over your own build, and no release is published.

### Signing

`build.sh` signs with `keystore/tn-hud.jks` (alias `tnhud`) unless you set `KEYSTORE`, `KEY_ALIAS` and `KS_PASS`. The `keystore/` folder is git-ignored: **never commit a keystore**. Android only installs an update over an existing install if it's signed with the same key, so keep a backup of yours. To make a new one:

```sh
mkdir -p keystore
keytool -genkeypair -keystore keystore/tn-hud.jks -alias tnhud -keyalg RSA -keysize 4096 -validity 36500
```

### Tests

```sh
./test.sh                     # the checks CI runs
```

The tests run on any JDK, without a phone or an emulator: what is worth testing (parsing, planning, statistics, geometry) is kept free of Android classes. SGP4 output matches python-sgp4 to the metre; look angles match skyfield to 1e-4°; moon phases and twilight were checked against PyEphem.

## Project layout

Plain Java, no Gradle and no app framework. Each class begins with a comment that says what it is for; these are the places to start.

```
app/                     TN-HUD itself
  src/com/tokyonight/hud/live/
    Actions              everything TN-HUD opens or does, once; search, Ask, gestures, tags and scripts use it
    HudLauncher, MetroStart        the home app and its page
    HomeDial, HomeThread, HomeTimeline, HomeApps    the ring, the thread under a finger, the day's rows, the apps
    HomeData, HomeOne, Options     what the home shows, short commands, what can be done with a row
    DayThread            the thread as it is drawn, on every screen
    Rofi, Search, Ways   the search bar, what it finds, what can be done with it
    ShadeService         the accessibility service: status bar, panel, pop-ups, lock touches, keys
    MetroShade, ShardView, OverThread, VolumeRail, Region    panel, pop-up, thread over apps, volume, picked region
    HudWallpaper, HudRenderer, MetroLock    the lock screen; HudDream, DreamFace the screen saver
    CallAct, CallView, DialerAct   calls
    Ask, AskAct, AskDo, Brain, Rag the model, the conversation, what it does, what a sentence means, the memory
    TnKeyboard, Kb*      the keyboard
    HudSampler, HudBus   sensors, weather, space weather and orbits, and where they are read from
    Learn, Habits, Life  what is learnt
    Priv                 Shizuku; Termux, TermuxKit, Vault the shell and the Obsidian vault; Ctl, CtlDo scripts
    SetWallpaper, Settings*        the settings: the screen, the cards, the groups
    PageBar, SubAppChrome, *Act    the pages
  assets/                fonts, word lists, star catalogue, debloat list, what's new, tnhud.sh
  test/                  the checks
link/                    TN-HUD Link, the notification listener
icons/                   the icon pack
watch/, watch-app/       Galaxy Watch face and app
tones/                   the sources of the ringtones and sounds
tools/, scripts/         for a computer: tnhome, pcbus, obsidian-phone; install, debloat, smoke test
extras/gboard/           Gboard theme
docs/Notes.md            how features work: sources, formulas and the reasons, as noted when they were built
third_party/             licences of bundled material
```

## Privacy

No accounts, no analytics, no server of its own. What TN-HUD learns about you stays on the phone, and so does what you ask on-device Ask, unless the answer has to come from the web or you hand the question to another app.

Servers it talks to, each only while a feature needs it. Positions are rounded: to about 1 km for weather, to about 100 m for departures, nearby places and stories, unless the table says otherwise.

| For | Where | What is sent |
|---|---|---|
| Weather, air, season, trip forecasts | Open-Meteo | Position or a town's name |
| Rain to the minute, weather warnings | Bright Sky (German weather service), MET Norway | Position |
| Civil warnings | warnung.bund.de | Nothing about you; areas are tested on the phone |
| Aurora, solar wind, satellites | NOAA SWPC, CelesTrak | Nothing about you |
| Planes overhead | OpenSky Network, adsbdb | A box about 17 km wide around you; a callsign |
| Departures and trips | Entur, EFA Baden-Württemberg, transport.rest | Position or station, and where an event is |
| Isochrones | Transitous | Position |
| Map, streets, trails, peaks, shops, sights | OpenStreetMap (tiles and Overpass) | The area |
| Terrain | AWS open elevation tiles | The tiles around you |
| Place names | Android's geocoder (Google) | Position, or an event's place |
| Stories, area scan, photo walk, trip brief | Wikipedia, Wikimedia Commons, Wikivoyage | Position or a destination |
| Holidays, exchange rates, bin days | Nager.Date, frankfurter.app, insert-it | A country, two currencies, your street and house number for the bins |
| Web answers in Ask, page watches | DuckDuckGo, Wikipedia, the page you name | The question |
| "To my PC" by ntfy, once you set it up | ntfy.sh or your own server, through the ntfy app | The text you send; anyone who knows the topic's name can read it |
| Words, papers, food | Datamuse, Wiktionary, dictionaryapi.dev, arXiv, Crossref, Open Food Facts | The word, number or product |
| Lyrics, covers, headphone curves | LRCLIB, MusicBrainz, Cover Art Archive, AutoEq on GitHub | Title, artist, album and length; the headphones' model |
| Games | BoardGameGeek, Steam, IGDB | Your user name and key there |
| Breached password check | Have I Been Pwned | Five characters of the password's hash |
| Network check, speed test | ipwho.is, ifconfig.co, Cloudflare | Nothing but the request, which shows your address |
| Updates, the model | GitHub, Hugging Face | Nothing about you |
| Camera firmware | fujifilm-x.com | Nothing about you |

A recipe or a map link you share to TN-HUD is opened once to read it. Links to parcel carriers, flights and maps open in your browser or their app only when you tap them. Notes in the Obsidian vault go wherever you sync the vault.

On the phone only: calendar, contacts, call log, steps, sensors, Bluetooth, Wi-Fi and cell towers seen, app usage, notifications, sleep, and everything learnt from them (places, trips, routines, habits, paths). Settings › Ask & learning › Learning shows what was learnt and can forget it. A backup includes it only while "Include what TN-HUD learnt" is on.

## License

MIT, see [`LICENSE`](LICENSE). Bundled fonts and star data keep their own licenses, see [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
