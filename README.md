# TN-HUD for Android

A Tokyo Night, Cyberpunk-2077-style HUD for Samsung (One UI) phones: an AMOLED-black **live wallpaper** that turns the home screen into a dashboard, the lock screen into a space-weather and sky console, and a **charging screen saver** into a GNSS / deep-space monitor. Plus a matching **icon pack** that frames your original app icons.

<p align="center">
  <img src="docs/screenshots/home-lock-v31.png" width="720" alt="Home screen dashboard and lock screen">
</p>

Built for a Galaxy S24 Ultra (1440×3120) but resolution independent. Android 8.0+ (API 26), tested design target One UI 8.

## What's in it

**Home screen** (virtual tabs, since One UI doesn't report home-screen pages to wallpapers)
- Clock (Share Tech Mono "scanline hologram"), weather with a tap-to-show 12 h strip
- Device: battery, RAM (with Device care shortcut), storage, diagnostics, network, linked Bluetooth devices with battery levels
- Sky: live star map with constellations, Moon and planets; tap a body for rise / highest / set
- Sensors: 24 h sun dial and a sensor lab (magnetometer, barometer and trend, light, tilt, accelerometer / gyro traces)
- Calendar (day / week / month), Google search bar, media controls, Notes / Keep shortcuts
- Shortcut row: up to 4 text blocks for your apps
- Per-view module selection and drag-to-reorder, automatic tab switching (headphones, charging, night, morning)

**Lock screen**
- Breach-style unlock animation, header clock and weather
- Aurora verdict (Kp, Bz, darkness, clouds) with NOAA 3-day Kp forecast, 6 h Kp trace, solar wind, GOES X-ray class, NOAA R/S/G scales, storm and flare alerts
- Visible ISS / Tiangong passes and Starlink trains (on-device SGP4), live pass plot inside the ring
- "Tonight" timeline: twilight depth, Moon, Kp forecast, cloud, passes
- Darkness window, meteor showers, moon phase / perigee, time scales (UTC, TAI, GPS, Unix, JD, LST, sundial / EoT)
- Every tile reorderable and switchable

**Launcher** (optional home app, Settings › Apps › Choose default apps › Home app → *TN-HUD Launcher*)
- The HUD becomes the home screen and owns the touches: no icons over it, no misfires from the app drawer
- Swipe left / right changes tabs, long-press for the menu
- Remappable gestures: swipe up, swipe down (left / right side), two-finger swipe down, double tap, home button while home → app drawer, notifications, quick settings, torch, camera, next tab, HUD settings or any app
- Swipe up: app drawer as an fzf-style table (flags, launches, age, name with matched letters underlined, shortcuts of the top match), icon + text list, or icon grid with or without labels (4–6 columns, original / mono / neon icons, or periodic-table "element" tiles as a separate switch), search field focused and the keyboard up; Enter opens the top match (or searches the web), A–Z rail, frequent apps (launches decayed over ~2 weeks), rename / hide / app info / uninstall, hidden apps behind a "show hidden" row, work-profile apps tagged
- Command line in the drawer search: start with `>` for T-UI style commands (`> torch`, `> wifi`, `> timer 5`, `> alarm 7:30`, `> call <name|number>`, `> wa <name>`, `> tg <name>`, `> web <query>`, `> maps <place>`, `> hide <app>`, `> info <app>`, `> help` for the full list); names match by prefix, Enter runs the top match
- App shortcuts (new chat, compose, …) at the top of an app's long-press menu
- *Metro* look, the default (Settings › Launcher › Metro › Look: Metro / HUD), in Tokyo Night with a cyan accent:
  - Drawer: big light lowercase "apps" header in Rajdhani, search as a filled light bar, letter headers as hex chips, rows tinted by item rarity, rows with a cut-corner colour tile (two-letter symbol), a light name and a mono status line (unread count, now playing, work, hidden)
  - Tap a letter header for the jump grid: ★ # a–z ⌘ in four columns, letters with apps filled in the accent with a count, empty ones dimmed; tap one to jump there (⌘ stays dim for now)
  - Notification panel (in the launcher and in the pull-down over other apps): big clock with date and uptime, battery and current, Wi-Fi / BT / DND / red-mode squares (active ones filled with a cut corner), a flat brightness bar (needs "Modify system settings"; tap ALLOW to grant), notifications grouped by app with a coloured tile and an APP · COUNT · TIME line, CLEAR ALL in red
  - Start screen: a scrolling grid of live tiles over the HUD (small, medium and wide, four columns): clock with date, week and weather; apps with their unread count, medium / wide app tiles peeking at the latest notification; aurora (Kp, 6 h sparkline against the Kp you need, Bz, clouds, next ISS pass); calendar flipping between the next two events; music with play state and progress (tap to play / pause); system (battery, free memory); and a + tile. Tile colours: solid, outline or mono (Settings › Launcher › Start tiles)
  - Hold a tile to lift it and drag it to a new place (start, sky and sys); let go without moving for its menu: the app's own shortcuts, open, app info, size, unpin, and *pin to start* for any sky or sys tile. *Freeze start* stops all edits. The music tile shows the album art (TN-HUD Link 3+); the sky weather tile opens your weather app; hold "start" or empty space to pin more, change colours or reset; *Pin to start* in an app's drawer menu. Swipe left (or the → button) for the app list, pull down for the panel; start sits between sys and sky: swipe right (or tap "sys") and the sys sheet slides in from the left over start, a neon-edged terminal sub-menu with live readouts and htop-style meters (battery, power, memory, storage, network with a traffic trace, Bluetooth, thermal, uptime, system; tap a row for its settings screen); swipe left for sky and then the app list; the page follows the finger, the next one slides in beside it and the header trails at half speed; pages slide like a Metro panorama with the header moving at a slower pace; home or back returns to start
  - Tiles and drawer squares take each app's own icon colour and show text, as Metro intended (no icons): the app's name, its unread count in big light type
  - Pivots: *sky* is the HUD's sky data as tiles (aurora with the Kp sparkline, next ISS / Tiangong / Starlink pass, solar wind, Bz, cloud and when it clears, X-ray class with R / S / G scales, tonight's darkness window, next Moon phase, meteor shower, weather with a 12-hour strip); the sys readouts are also tiles you can pin to start (battery, power, temperature, memory, storage, network, Bluetooth, uptime, thermal, steps, Android). While the launcher covers it, the wallpaper stops drawing but keeps sampling every 5 s so these stay live
  - Cyberpunk layer (Settings › Launcher › Metro › Neon glow, on by default): neon glow on tile edges, big type, the active pivot and the sys sheet's edge; motion stays smooth (no glitch effects)
  - Accent (cyan, magenta or amber) for the glow, active pivot, meters, the sys sheet and the lock screen; depth parallax (the glow shifts as you tilt the phone, sensor only while start is on screen); data rails along the bottom of live tiles (full when fresh, draining as the data ages, amber when stale); haptic ticks and optional synthesised UI sounds
  - A Photos tile (Pin a tile › Photos): the newest pictures in the gallery, one at a time, cross-fading every 9 s; asks for photo access on the first tap, then opens the gallery
  - A search bar at the bottom of start and sky, next to the apps arrow (within thumb reach), that opens the app list with the keyboard up; the list's quick-access filter highlights the matched letters and frames the top match in accent brackets
  - The sys sheet's meters ease toward each new sample with a light sweep, and a `top -d today` list shows today's busiest apps (needs Usage access)
  - Motion: tiles swing in like a turnstile when the start screen appears and swing out before an app opens, tiles tilt under the finger, the header scrolls at half speed (panorama parallax), the app list slides in from the right while the tiles drift left, its rows sweep in one after another, and the letter grid pops in cell by cell
  - The drawer's style, column and icon settings apply to the HUD look only
- *Metro* lock screen, the default (Settings › Lock › Lock screen look: Metro / HUD): live tiles that flip between two faces on their own beat and change with the time of day (by day weather, cloud and wind, when it gets dark, the next pass; at night aurora Kp and Bz, cloud, darkness, the next pass), the newest notifications sliding through a wide tile in each app's colour with a light ribbon running along its edge (app, count, time and title, no message text), and a neon holographic clock; on wake the tiles fade in from the clock outward. Configurable: what each of the four tiles shows (auto day / night, weather, cloud, wind, aurora, Bz, darkness, ISS, Tiangong, Moon, battery, steps, next event, X-ray), notifications on / off, titles or app names only, messages only, how many. Interactive through the TN-HUD pull-down service: tap a tile to flip it, swipe the notification tile to step through, tap it to open after unlocking, hold it to dismiss, hold the weather tile for the weather app. Also one detailed-status line (motion alert, geomagnetic storm, aurora GO, ISS / Tiangong overhead, next calendar event or weather), live mini tiles (weather, aurora Kp, next ISS pass, cloud cover), unread squares per app (TN-HUD Link), and a big light clock with the day and date plus the playing track, placed between One UI's notification cards and its bottom shortcuts; battery and alarm are left to the status bar; it slides up like a curtain on unlock. Redrawn once a second instead of 20 times
- Its own *Launcher* tab in the settings app: home app, look (HUD / Metro), drawer style, gestures and glyphs
- Glyphs: draw a letter on the home screen (W, M, V, N, Z, L, C, O, S, G, P, ✓, Λ, >) to open an app or run any gesture action; built-in shapes plus your own taught samples, neon trail with the recognised glyph
- Rofi-style pop-up: `>` glyph opens a terminal-style `cmd://palette` prompt with live results (most-used apps, apps by name, `>` commands); the C glyph opens it as `> call` with contact suggestions. `> wa`, `> wav` and `> tg` start WhatsApp voice / video and Telegram calls through the call entries those apps add to the system contacts (needs their contact sync; unofficial, may change)
- Pop-up extras: `= 2*pi*4` (or any arithmetic) calculates and copies the result; `$ command` runs in Termux and shows the output (Termux needs `allow-external-apps = true`); plain text also finds app shortcuts and Android settings pages; search tolerates initials ("gm") and one typo
- HUD panel: grouped notifications (tap a group to expand), swipe sideways to dismiss, inline reply for messaging apps (TN-HUD Link v2), media card with transport controls, quick toggles that really switch (auto-rotate, adaptive brightness and a brightness slider with "Modify system settings"; battery saver and location after a one-time `adb shell pm grant com.tokyonight.hud.live android.permission.WRITE_SECURE_SETTINGS`)
- Panel everywhere: optional accessibility service ("TN-HUD pull-down") puts an invisible strip over part of the status bar; tapping it opens the HUD panel over any app (swipe down stays One UI's shade, which takes that gesture itself). Reads no screen content
- Quick settings tiles: "HUD panel" and "HUD launcher"
- Icon packs (ADW / Nova format, TN-HUD-Icons included) with frame and colour on top, per-app "keep the original icon", rendered icons cached on disk
- Widget slot: a HUD module that hosts one real app widget (e.g. Samsung Music for track info); choose it with a long-press on home

**Notification link** (optional companion, `TN-HUD-Link.apk`)
- Holds notification access so the main app never has to (Play Protect blocks that permission for sideloaded apps)
- Unread badges in the drawer and on the shortcut row, track info and transport controls from any player (Samsung Music included)
- HUD notification panel in the launcher (map it to a gesture): open / dismiss / clear all, torch, Do Not Disturb, Wi-Fi, internet, Bluetooth and volume panels
- Talks only to TN-HUD Live, through a signature permission (both APKs must share the signing key); no internet permission
- Install with `adb install TN-HUD-Link.apk` or Shizuku. Installed from a browser / file manager, Android greys out notification access until you use *App info › ⋮ › Allow restricted settings*

**Screen saver** (Settings › Display › Screen saver → "TN-HUD · GNSS", charging only)
- Metro look by default (Settings › Dream › Screen saver look): one page in outlines only, so nothing solid burns in: an outlined light clock with the date, the satellite sky plot (dots by constellation, filled when used in the fix, bigger with a stronger signal) with the receiver's numbers, outline tiles that fold slowly between two faces (charging and time to full, weather and cloud, darkness and the Moon, next ISS and Tiangong pass), and the Voyagers; the page drifts a few pixels every minute
- GNSS duty cycle (on by default): the receiver runs a minute every ten minutes and the plot says how old it is, instead of GPS all night
- Sky plot of every GNSS satellite in view by constellation, C/N0 bars, dual-band flags, fix and TTFF
- Voyager 1 / 2 distance and light-time
- Burn-in protection (dim palette, offset jumps every minute)

**Everything else**
- Notifications for aurora GO, G2+ storms, visible passes and Starlink trains (quiet hours)
- Red night mode, night dimming (30–70 %), separate text sizes for home / lock / screen saver
- Taps: off / tap / double tap for system shortcuts, ignored while the app drawer is open
- Settings backup / restore / share, diagnostics page, Material 3 settings app with in-app permission management
- Aurora: where it is rarely seen (below about 55° geomagnetic latitude, e.g. most of Germany) the lock screen's automatic night tiles show the Moon instead
- Battery: live location uses passive fixes (other apps' requests) while the HUD is on screen, plus at most one network fix every 3 h when the last fix is over 2 h old, none in battery saver or below 20 %; the home HUD stops redrawing while the launcher's drawer, panel or Metro start screen covers it; the HUD lock screen drops to 4 fps in battery saver or below 20 %; alert checks wait until the battery isn't low

More screenshots in [`docs/screenshots`](docs/screenshots).

## Install

1. Download `TN-HUD-Live.apk` (and optionally `TN-HUD-Icons.apk` and `TN-HUD-Link.apk`) from the releases (the *nightly* pre-release follows `main`), or build it (below).
2. Open it on the phone and allow installs from that app.
3. **Long-press the home screen › Wallpaper and style › Change wallpapers › Live wallpapers** (or open *TN-HUD Live* and tap *Set wallpaper*). Apply to home **and** lock screen.
4. Open *TN-HUD Live* for settings. Everything that needs a permission is optional; the **Permissions** tab explains and manages each one.

Tips
- Hide Samsung's own lock-screen clock with Good Lock › ClockFace (an empty custom clock), so the HUD header shows instead.
- Removed the favourites dock? Turn on *Home › Display › No dock*.
- Icon pack: apply it with a launcher that supports ADW/Nova-format icon packs.

### Play Protect

Sideloaded apps that ask for notification access, accessibility, SMS or "display over other apps" are blocked by Play Protect's enhanced fraud protection. TN-HUD deliberately uses none of these. If you ever add such a permission, install with `adb install` instead.

## Build

No Gradle. You need a JDK (8+, tested with 17/21) and the Android SDK command-line pieces:

```sh
sdkmanager "platforms;android-23" "build-tools;34.0.0"
export ANDROID_HOME=~/Library/Android/sdk     # macOS default; ~/Android/Sdk on Linux
./build.sh          # -> dist/TN-HUD-Live.apk
./build.sh icons    # -> dist/TN-HUD-Icons.apk
./build.sh link     # -> dist/TN-HUD-Link.apk (notification companion)
./build.sh all
```

The pipeline is `javac → d8 (or dx) → aapt → zipalign → apksigner`. The code compiles against the API 23 jar on purpose; newer APIs are called by reflection or via the compile-only stubs in `app/stubs` (never packaged).

### GitHub Actions

`.github/workflows/build.yml` runs `test.sh` and builds all three APKs (wallpaper app, icon pack, notification link) on every push and pull request; each is its own artifact on the run's *Artifacts*. Every push to `main` also refreshes the *nightly* pre-release with the plain APKs. Pushing a tag such as `v32` publishes a release with the APKs attached, which Obtainium can follow; a commit pushed with a `v*` tag is built once, by the tag run.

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

### Preview and tests (desktop only)

```sh
./preview.sh                  # renders home / lock / unlock / pass / storm stills to build/preview
./preview.sh AodPreview       # the screen saver
./test.sh                     # SGP4 + pass prediction, astronomy, NOAA feed parsing
```

The renderer (`HudRenderer`) only uses `android.graphics`, so `app/shim` provides a small AWT implementation of those classes and the HUD can be drawn on any JDK. SGP4 output matches python-sgp4 to the metre; look angles match skyfield to 1e-4°; moon phases and twilight were checked against PyEphem.

## Project layout

```
app/
  AndroidManifest.xml
  src/com/tokyonight/hud/live/
    HudWallpaper.java    wallpaper engine: draws the lock screen and unlock (home is the opaque Metro start)
    HudSampler.java      all the data (phone, sensors, location, weather, space weather, orbits), run while something shows it
    HudRenderer.java     everything drawn (pure android.graphics)
    HudDream.java        charging screen saver (GNSS + Voyager)
    HudLauncher.java     optional home app: gesture shell over the wallpaper + app drawer (fzf table, icon list, grid; Metro look)
    Commands.java        drawer command line table (">" prefix)
    Rofi.java            rofi-style launcher pop-up (glyphs > and C)
    Shade.java           HUD notification / toggle panel, shared by the launcher and ShadeService
    ShadeService.java    accessibility overlay: pull-down strip, panel over any app
    Toggles.java         toggles reachable with WRITE_SETTINGS / WRITE_SECURE_SETTINGS, torch
    Tiles.java           quick settings tiles
    Calc.java            pop-up calculator
    Termux.java          "$ command" through Termux RUN_COMMAND (TermuxRx gets the result)
    IconPacks.java       ADW / Nova icon pack loader
    Glass.java           terminal-style Tokyo Night dialogs (accent header strip, square buttons)
    Metro.java           pieces of the launcher's Metro look (tiles, cut corners, icons, brightness bar)
    MetroShade.java      Metro notification panel, built by Shade when the Metro look is on
    MetroStart.java      Metro live-tile start screen (tiles read the wallpaper's data through HudBus)
    MetroLock.java       Metro lock screen, drawn by HudRenderer through its LockPainter hook
    BreachAdmin.java     breach log: device admin (login watch only) counting failed unlock attempts
    SetWallpaper.java    Material 3 settings app
    Astro.java           Sun / Moon / planets, twilight, lunar events, meteors, Voyager model
    Sgp4.java, Sat.java  SGP4 propagator, look angles, visible-pass and Starlink-train detection
    SpaceWx.java         NOAA SWPC feeds, aurora verdict
    Alerts*.java         notifications, periodic job, pass alarms
    Link*.java           receives the companion's state, sends it commands
    HudBus.java          in-process hand-off between the wallpaper and the launcher (widget slot)
    Glyph.java, Gestures.java  glyph recogniser, gesture / action mapping
    Backup.java, Shortcuts.java
  res/, assets/          resources, fonts (Rajdhani, Share Tech Mono), packed star catalogue
  stubs/                 compile-only API stubs (not packaged)
  shim/                  AWT shim + preview mains
  test/                  pure-Java checks
link/                    TN-HUD Link: notification-listener companion (badges, media, notification panel)
icons/                   icon pack (code-free APK: chamfered tile frame back / mask / upon at scale 0.92; gen-frames.py redraws them)
docs/screenshots/
third_party/             licenses of bundled third-party material
```

## Privacy

No accounts, no analytics. Network use: Open-Meteo (weather; rounded coordinates or your city), NOAA SWPC (space weather, every 15–30 min while the HUD is visible), CelesTrak (orbital elements, once a day). Those services see only your IP address; aurora, passes, twilight and everything else are computed on the phone. Calendar, steps, sensors, GNSS and Bluetooth data never leave the device.

## License

MIT, see [`LICENSE`](LICENSE). Bundled fonts and star data keep their own licenses, see [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
