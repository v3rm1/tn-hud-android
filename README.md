# TN-HUD for Android

A Tokyo Night shell for Samsung (One UI) phones, with live tiles and a panorama header inspired by Windows Phone's design and by neon sci-fi: a **live-tile launcher** in pure black with cut-corner tiles, a **lock screen** that is a space-weather and sky console, **notification cards** in place of the system's notification pop-ups, a **holo call screen**, a **charging screen saver** that watches GNSS and deep space, and a matching **icon pack**.

<p align="center">
  <img src="docs/screenshots/metro.png" width="900" alt="Lock screen with the media deck and quick plates, the glyph pad, start, the icons-only app list and the switcher, on a Galaxy S24 Ultra">
</p>
<p align="center"><sub>Lock screen (media deck, quick plates) · glyph pad · start · app list (icons only, outline) · switcher. Screenshots from the phone (v117); a calendar entry and album art blanked out.</sub></p>

Built for a Galaxy S24 Ultra (1440×3120) but resolution independent. Android 8.0+ (API 26), design target One UI 8. Everything TN-HUD draws is black (`#000`), in one font (JetBrains Mono, a terminal face).

## What's in it

**Start screen** (TN-HUD Launcher, set it as the home app)
- Pivots: *sys* (a side sheet) · *now* · *world* · your own pivots; only the pivot you're on is named, and its name decodes into the next one's as you swipe (the tiles slide). The same everywhere with pages: the dialler (keypad, recent, contacts) and insights show one title, swipe sideways for the others, tap the title for the next (presets: media, time, net, comms, feed, night, power, fit, focus, tools, travel, or a name of your own); reorder them, and every pivot takes new tiles through its **+** tile
- Tabs on start (home, work, …) that can open by themselves (weekdays, headphones, charging, evening, morning) and turn on Do Not Disturb while open
- Live tiles: clock and weather, apps (unread count, the latest message peeking in), aurora, calendar, music, photos, notification feed, Termux shell output, alert level, task board, directions, minimap, actions, diagnostics, replay, every sky and sys readout, and real Android widgets
- Cut tile shape: a cut corner and a notch, an edge strip and a data tag on the bottom edge; data rails show how fresh the data is (plain squares as an option)
- Motion and effects (each can be switched off): one pair throughout, parallax and decode: pivots, settings pages, the app list and start's tiles as you come back slide in layers (the far columns faster) while their text decodes; a press tilt toward the finger, text that decodes through glyphs whenever it changes and as a pivot, the app list, the sys sheet or the panel opens, acid-rain and smog chips from the air-quality index, tiles that flicker on low cells
- Number-nerd clock (Tile look, on by default): when the time read as a number is prime, a palindrome, Fibonacci, a square or cube, a power of two, a repdigit (11:11), a straight (12:34), 03:14 or 13:37, the clock tile's time slips sideways in slices for a moment as the minute starts and its label names it (CLOCK · PRIME); the detail face says why, or factorises an ordinary minute (1408 = 2^7 · 11). Worked out on the phone.
- Day / night cycle: the accent follows the sun, cyan by day and a brighter night colour after dark (accents: cyan, purple, amber, red)
- Morning boot (Look › Morning boot): the first unlock of the day opens start behind a second and a half of boot lines with the day's numbers (sleep, the next alarm, battery, the weather link, the messages queued overnight, the first event), each OK or a warning, then ALL SYSTEMS NOMINAL. A tap skips it; never with reduce motion.
- Situation accent (Tiles › Accent follows the situation): the accent turns violet in quiet hours at home, amber while saving battery, red on a low battery and teal while you are in another time zone than home's.
- Compact (Tiles › Compact): rows 80 % as tall with smaller gaps on start, shorter rows in the app list.
- Pop-ups: every menu and dialog is one panel near the bottom of the screen: a mono breadcrumb (TN-HUD // MENU), an upper-case title over an accent rule, numbered rows, mono buttons on cut-corner plates.
- Bottom of start: three buttons, each a short pill mark with its name under it. Tap the left one for your first shortcut, the middle one for the app list, the right one for your second shortcut; hold a side to change its app. The shortcuts' marks take the app's own colour, the app list's the accent.
- Outline look (Tile colours: outline): tiles, lock screen, app list, switcher, panel and dialler drawn as thin edges on black; app icons become line art in their own muted hue inside a thin chamfered edge, and the icon pack's frame is a thin quiet line
- Lock screen deck: media keys and a scrub bar under the track; hold the status line for glyphs (draw a letter to open an app); swipe a notification up to dismiss, down to snooze; tap the status line for weather, then air and space weather. No toggles at the bottom, where the fingerprint sensor is
- Lyrics on the lock screen deck: under the playing track, the line being sung types itself out in time with the track, the next one dimmed under it; from LRCLIB (the track's title, artist, album and length are sent once per track, only while it plays; tracks without synced lyrics show nothing). Lock screen › Lyrics switches it off.
- Device batteries and carry check: Bluetooth devices with the phone and their batteries on the lock screen, where and when your usual ones were last seen, and, a minute after you leave home Wi-Fi, a warning about any that aren't with you (home is learnt from where the phone spends the night; mark what you always carry in settings)
- Situational lock: navigating (the next turn as one huge arrow with distance and street), a running timer (one huge countdown) and standing at a stop (its departures in real time: Entur in Norway, EFA in Germany) take the whole lock screen; driving, listening on headphones, walking or running, a meeting on now and late at home lead the status line above your tiles; dim, muted slate at night
- Start tiles that act on the spot: a timer (drag sideways for minutes, tap to start it in Samsung Clock), ringer, speed dial (tap calls, the MSG corner messages), counters, checklists and a network tile (network, VPN, private DNS, connect times; tap to scan). Tap any tile's cut corner to turn it to a detail face; the music tile skips with its outer quarters and scrubs along its bottom; a short pull down at the top refreshes the pivot; hold a pivot title for that pivot's menu (pin, rename, refresh, move)
- Dynamic tiles: Now (the situation), Departures (the nearest stop within 500 m, live, only more than 200 m from home and work) and Devices (batteries, carry check, last seen)
- "now" (the first pivot after sys) is built, not arranged: every minute while it shows, and as soon as something changes (the situation, new data, notifications, a device), it scores every tile for the moment (time of day, weekday, home / work / out, situation, headphones, car, charging, battery, music, notifications, the next event, darkness and aurora, steps, a stop nearby, missing devices, plus what you open where and when) and lays out a hero tile, a context row, four apps for now and a few more; tiles slide to their new places, never under your finger, and a tile on the page stays unless something beats it clearly. Hold a tile for "Always here" or "Never here". Hand-arranged layouts live on your own pivots
- Your own pivots stay as you arranged them, but their stacks show the tile that fits the moment; the status bar has a live slot (a running timer, the next turn, the next bus at your stop, your walk, an event within 30 minutes, the headphones' battery); leaving work turns the ringer back on (only on the way out)
- Lock screen tiles set to Auto take the kinds that fit the moment (weather in the morning or when out, the next event within three hours, low battery, steps while walking, aurora, cloud, darkness and passes after dark, the moon at night), rechecked every minute and on wake, each keeping its slot unless clearly beaten
- now also knows: when you usually leave home and work (learnt from your departures; departures, weather and the first event come up 15 minutes before), the first 15 minutes after arriving (work: calendar and notifications; home: music, devices, timer), places you visit often (each learns its own apps and tiles), a meeting with a Teams / Zoom / Meet link (a JOIN tile 5 minutes before), a live conversation (three messages from one person in 10 minutes), rain within 30 minutes, strong wind, frost or heat, walking (fewer, larger tiles) and a low battery (a minimal page). Hold a tile for why it is there or "Less of this here"; a short banner names each change of moment; "What was here" in the pivot menu brings back the layout before the last change. The music tile takes the album art's colour, and long tracks skip 30 s instead of a track
- now also shows, only while they matter: a sign-in code from a notification (5 minutes; tap copies it; it gets through quiet hours), a parcel waiting at a Packstation, parcel shop or locker (its pickup code big, tap copies it and opens the notification), when to leave for the next event within 3 h that has a place (from the straight-line distance: walking under 1.5 km, else transit, or driving with a car connected; tap opens directions), a flight from an airline, travel or Wallet notification (boarding, departure, gate, flight number, delay), charging (when it reaches 80 % and full; on a morning at home with plans and 40 % or less, a nudge to charge), a starred contact waiting over 3 hours (a message still in the shade, or a missed call not returned), the week on Sunday evenings (steps, screen time against the same days last week, the busiest day by events; tap opens Digital Wellbeing), focus during a calendar block marked busy (one tap sets Do Not Disturb to priority through Shizuku, or with TN-HUD's own Do Not Disturb access, and hides the notification feed, conversations and unanswered tiles until the block ends; tap again to end it), golden hour (from half an hour before it until sunset, when the sky is under 40 % cloud; tap opens the camera), a parcel arriving today (the delivery window when the notification has one), a rail or transit ticket (departure, platform, delay, coach and seat from DB Navigator, Entur, Vy, bwegt and others; hero from 30 minutes before and at the stop), bedtime (late at home: the next wake-up alarm and the sleep left; Samsung Clock's bedtime reminder is skipped, and the alarm behind it is read through Shizuku), a dry spell while it rains (when it stops and for how long, from the 15-minute forecast), and travel (only when the time zone where you are differs from home's, learnt while you are at home: local time, the time at home, the exchange rate from frankfurter.app, roaming).
- now learns routines: what you usually open next (within 15 minutes of the last thing you opened; that app comes first, at medium size) and weekly habits (what you open on this weekday in this hour or the next, so it shows a little before its time).
- Tap "now" in the header while on it, or choose "Peek an hour ahead" in the top tile's menu: now as the rules see it an hour from now, for eight seconds. "Not now" at the top of any now tile's menu takes it off now in this context for three hours, and counts against it here. Pulling down on now still refreshes it, or opens notifications and quick settings.
- What arrived, moved or changed size on now gets a faint accent edge for four seconds. Under the header, "learning here" shows until a dozen opens have been counted in this context.
- Quiet hours (23:00 to 06:00 at home, nothing playing): only the clock, the next event, a timer and two apps, dimmed. Saving battery (battery saver, or 20 % and below): no map, sky or scanning tiles, and now rebuilds every three minutes instead of every minute.
- Your own pivots: hold a tile and choose "Let this move with the moment"; flexible tiles next to each other trade places by how well they fit now, and the rest stay where you put them.
- Stacks: put tiles on top of one another (hold a tile, "Stack onto…") and swipe the stack sideways to flip through; with auto-arrange, a stack shows the tile that fits the moment
- A level from steps and time away from the screen, privacy alerts while the camera or microphone is in use, a two-finger scanner over the tiles
- Sys sheet: a neon terminal side sheet (from any edge, half or full size) with htop-style meters, a traffic trace and today's busiest apps

**App list and panel**
- Clock size (Settings › Look): small by default, medium or large, for the home, lock screen, pull-down and wallpaper clocks; the screen saver keeps its large clock. With a smaller clock, the room it leaves shows what's next: on the lock screen the next event and the weather beside the time, on the home clock tile the next two events under the date
- Watch accuracy (search "watch accuracy"): tap as your wrist watch's second hand reaches 12; the offset against network time (SNTP, pool.ntp.org) is logged with how the watch rested since the last check (worn, dial up or down, crown up, down, left or right). Shows the rate in s/day since you last set it, per resting position, and the day it passes ±30 s; the home clock tile shows the rate and "set it <day>".
- Time by touch (Settings › Look, Shizuku): with the screen off, press volume down twice quickly and the phone buzzes the time to the nearest quarter hour, a long pulse per hour (1–12) and a short one per quarter. Only key codes are read, only while the screen is off; music gets its volume back.
- App list order (Settings › App drawer › Order): A–Z under letters, or by group: Samsung, social & chat, camera & photos, work, music & video, maps & travel, money, shopping & post, health & food, games, news & learning, AI & Google, tools, other; A–Z inside each. Groups are guessed on the phone (known packages, Samsung's own, the category an app declares); hold an app › Move to group… to correct one. Tap a group's header for the list of groups; hold it to move the group up or down, hide it (its apps go under "show hidden", like hidden apps) or go back to the usual order. By group, the strip down the edge lists the groups (SAM, SOC, CAM …, in your order) instead of A–Z: slide to one to see only its apps, its full name beside the thumb.
- Letter list with cut-corner chips, an A–Z strip and a jump grid; apps tinted by item rarity from how much you use them (common, uncommon, rare, epic, legendary); fzf-style matching, shortcuts, rename, hide
- App list, made for the thumb: it opens on a 4 x 2 grid of apps for this moment ("NOW // MORNING · HOME") and an A–Z strip down the right edge. Slide along the letters and the list filters to the letter under your thumb (a tick per letter, the letter big beside it); slide left onto an app and lift to open it. Back clears the letter. The keyboard comes up only when you tap the search field (or always, with "Keyboard when it opens").
- App list: hold an app and drag up to pin it to start; let go in place for its menu.
- One search (the app list's search field and the pop-up): besides apps and shortcuts, contacts (opens the contact), calendar events in the next 60 days, TN-HUD's own pages (Insights, Paths, Peak finder, settings), Android's settings pages, sums, units ("5 mi", "12 kg in lb", "20 c", "100 km/h") and money ("200 eur", "50 usd to sek": into your home currency at the ECB rate from frankfurter.app, fetched once a day per pair; only the two currency codes are sent). With no app matching, enter does the first of these.
- Home and work (Settings › Places & weather, its own page whatever look you use): set while there (one press: GPS and the network are asked, the first good fix wins, and the Wi-Fi you're on becomes the place's) or by address; otherwise learnt (home from the Wi-Fi the phone sleeps on, counted while on it; work from weekday 10-16 and its Wi-Fi). Being on a place's Wi-Fi counts as being there; otherwise within 200 m (up to 400 m for a rough fix). Settings shows how each is known. Place to-dos ("keys @home") appear on now and on the lock screen on arrival.
- Named places: "A place here…" names where you are (its fix and Wi-Fi); it is recognised like home and work, to-dos can name it ("towel @gym"), and what TN-HUD learns (tiles, apps) is kept for it on its own.
- Place profiles: per place (home, work, a named place) the ringer (leave, learn what you choose there, sound, vibrate, silent), Do Not Disturb, the pivot start opens on, and the lock look; applied on arrival, and what was there before comes back when you leave.
- Arrivals as they happen: Android's proximity alerts (no Play services) watch a 200 m circle round home, work and each named place and wake TN-HUD on crossing it; the pull-down service also checks the place every 5 minutes. Needs precise location, and "Allow all the time" while the phone sleeps.
- The Wi-Fi name on Android 12+ comes from a network callback that asks for location info (FLAG_INCLUDE_LOCATION_INFO), so recognising a place's Wi-Fi no longer needs Shizuku; Shizuku's `cmd wifi status` stays the fallback.
- Commute (Settings › Places & weather): the minute you leave home is learnt per weekday and the stop you reach within 40 minutes (within 150 m) is counted; after two mornings at one stop, on weekdays at home from 45 minutes before the usual time, Departures on now and on the lock screen show that stop (Entur), and a first bus 3 minutes late or more is a notification once a morning.
- Morning briefing on now: after the first unlock of the day when it is before noon, for 90 minutes or until tapped, the day's temperature range, the first event, when to leave and the messages that came in overnight (the weather now stays on the clock tile, and the feed leaves out a weather app's card for the weather now and labels the rest NOW, TOMORROW, a day or WARNING). Evening shutdown: at home from 20:30 until tapped, the sleep you'd get going now (bedtime folds into it and stays away for the night once it is read), tomorrow's first event, the to-dos still open, the alarm (or that none is set) and the battery.
- Wind-down: tap the evening shutdown (or search "wind down") for a minute of slow breathing: a ring grows for 4 seconds and shrinks for 6, six breaths, with a soft haptic at each turn. At the end night mode (the muted slate) is on until the first unlock of the morning, when the mode you had comes back. A tap stops it early, without night mode.
- Hold a tile on now: why it is there comes first ("a guess" when it was learnt rather than a rule). A tile placed from a learnt guess is dimmer the less sure it is (Settings: Fade guesses). When now rearranges itself while you look, the line under the title offers "put it back" for ten seconds.
- Lock screen notification stack (on by default): every notification in one card stack, the newest important one on top; swipe sideways for the next or the last (it wraps round, "3/12" shows where you are; after a minute the newest is back on top); the quiet ones are also summed up in one line on the right above your devices ("6 QUIET · SHOP, NEWS"; tap for the panel). Off, the card steps through them by itself.
- Lock screen: every notification gets its own tile while there is room (messages and urgent ones first); notifications you can't reply to and that aren't urgent that don't fit share a digest card ("6 from Shop, News") after the rest; tapping it opens the panel after the unlock. Picking the phone up drops the newest notification in again for three seconds. A moment (departures, leave by, a dry window and the rest) opens its app or page after the unlock.
- Actions in search: "call anna" and "text anna" (contacts with a number), "timer 10" (minutes; also 90 s, 1.5 h), "alarm 7:30" (or 7 pm), "note milk" and "remind keys @home" (a to-do on your first checklist tile; "@place" shows it when you arrive there).
- Area scan: search "scan" (or "nearby", "what's here") for Wikipedia's articles around you as a scanner readout: distance, an arrow to its direction, the title, its description and the first sentences; tap opens the article; 1, 5 or 10 km. Wikipedia in the phone's language first, English when that has none. Only your position rounded to about 100 m is sent, when you open it.
- Ask on this phone (optional, off by default; Settings › Learning & sensors › On-device model): search "ask why is the sky blue" (or "ai …") for an answer from a language model running on the phone, streamed and typed out, with follow-ups in the same conversation. llama.cpp's llama-server runs in Termux on 127.0.0.1 only, with a random API key only TN-HUD has; the app stays https-only: TN-HUD talks to the model over a plain socket to 127.0.0.1 (a minimal HTTP/1.1 client), so no cleartext exception is needed. "Download & set up" opens a Termux session that installs llama-cpp, downloads the chosen GGUF (Qwen 2.5 3B, 2.1 GB, the default; or Qwen 2.5 1.5B, 1.1 GB, faster) from Hugging Face and checks its SHA-256. The server starts on the first question and stops itself after 10 minutes unused; Stop and Delete all are there too, and each model on the phone is listed with its size and a Remove button. Nothing asked leaves the phone. Hold the middle of start's app bar (apps) to ask about the pivot you are on: Ask listens, and gets what each of its tiles shows as context (kept 15 minutes).
- Ask is its own app (in the app list with its own icon and its own entry in the switcher): the conversation is kept on the phone and comes back after a restart; NEW starts a fresh one. The model starts loading as soon as Ask opens or you type "ask …" in search, and stays loaded for 10 min, 30 min or 2 h after the last question (On-device model › Keep loaded). Questions about the phone see what it shows right now as well as its history: weather and the next hours, rain, sun, battery, storage, network, sound, Bluetooth devices, music, the next alarm, steps, the Kp index and the next satellite passes; asked what it can do, Ask describes itself. Clear requests (a timer, an alarm, pause or next, a question about the weather or the phone) skip the model's sorting step, and a question gets only the figures it is about, so answers start sooner. The models are the Q4_0 files, which llama.cpp runs faster on ARM phones. Until the new file is downloaded, Ask keeps using the older Q4_K_M one and offers the faster one with a tap; the download removes the older file. A dropped or stalled download resumes where it stopped (up to 30 times), and a damaged one is deleted with a note to start again.
- The on-device model reading messages (Settings › Learning & sensors › On-device model, each with its own switch; conversations only, never secret notifications or those hidden on the lock screen; one model call per new message, none under 15 % battery): a message proposing a time gets a chip in the pull-down that opens the calendar's new event filled in; a message in another language gets an English line under it; during focus or Do Not Disturb message pop-ups wait while the model reads them and only urgent ones come through, with three long buzzes; a reply sent from TN-HUD that promises something is kept as a reminder with that person.
- Gift ideas (pref mindGifts, with the on-device model): when someone writes that they want, need or would love something, it goes on a gift list in their dossier (tap to remove); a week before their birthday on the contact card, one notification lists the ideas.
- Shopping list (search "shopping list"; pref mindShopping, with the on-device model): what people ask you to buy or say has run out goes on one list, with who asked; add and tick off by hand. Staying a few minutes at a supermarket or grocer (OpenStreetMap asked once per spot, only while the list has something on it) brings a notification with the list.
- Bills and due dates (pref mindBills, with the on-device model): notifications that look like bills (Rechnung, fällig, Lastschrift, due, invoice…) are read for payee, amount and due date; a reminder two days before and a countdown on the home clock tile within a week. Secret and lock-hidden notifications are never read.
- Shops closed tomorrow (pref shopClosed): on a Saturday or the day before a public holiday (national, or your state's, e.g. Epiphany, Corpus Christi and All Saints in Baden-Württemberg; country and state from the phone's geocoder), between 14:00 and 19:00, a nudge with the shopping list; says when shops open again after a run of closed days.
- Spending so far (pref mindSpend, with the on-device model): payment notifications (Google Wallet, PayPal, a bank's card alerts) are read for amount, currency and shop; the same payment told twice counts once. Today and this week (from Monday) on the home clock tile; Ask has the last 30 days and the week by shop. A spending tile is always on now (Settings › Now › Spending tile): this week, today and this month; tap it for the week by shop and each payment.
- Return deadlines (pref mindReturns, with the on-device model): a notification that an order was delivered starts its return window (as stated, else Amazon 30 days, Zalando and About You 100, otherwise the EU's 14); a reminder three days before it closes; Ask knows them.
- Ask as your assistant (Settings › Learning & sensors › On-device model › Ask as your assistant; Android's Digital assistant app setting): holding the side key, an earbud's assistant press or the Ask quick settings tile opens Ask listening, over the lock screen too (anything that acts unlocks first), with spoken answers. Beyond to-dos, events, alarms, timers, reminders, toggles and media, Ask now opens apps and TN-HUD's pages, calls and texts people, gives directions, plays music in Samsung Music (a mood like "something calm" picks an artist from your own library), adds to-dos to Google Tasks, items to the shopping list and notes to Keep, reads your latest messages and replies to them, sets volume and brightness, and hands a question to the Claude app ("ask Claude instead" under every answer). Anything that sends, calls or changes something waits for a tap.
- Brain dump (hold Ask's MIC, search "brain dump", or type "dump: …"): say everything on your mind; dictation keeps going through pauses until you tap DONE. The on-device model sorts it into things to buy (shopping list), to-dos (Google Tasks), events (straight into your Google calendar once you allow it, else its new-event screen), things to tell someone (kept with that person), bills (with a due date) and notes (Keep); untick what's wrong, then DO THE TICKED.
- Week ahead (Settings › Places, search "week ahead"): Sunday from 17:00 a notification and a page for the coming Monday to Sunday: each day's events with a bar for how full it is and JOIN buttons for Teams, Zoom, Meet and Webex links, the daily weather (Open-Meteo), then bins, bills due, birthdays from contact cards, a trip, return deadlines and the side quest; the on-device model sums it up in one line.
- Smart alarm (Settings › Places): from 20:00 TN-HUD looks at your next alarm (Clock, Sleep Cycle or any other; it stays as it is). Snow or ice around it (Open-Meteo) means 20 minutes earlier, heavy rain 10, a first event within the hour after it enough to have an hour, and an RNV or DB disruption notification in the hour before 10 minutes; never more than 45. TN-HUD then rings itself, over the lock screen with your alarm sound (tap above to stop, below to snooze 5 min), and tells you the night before with UNDO.
- Messages in your ears (Settings › Places): with headphones on and the screen off, a new message in a conversation is read out quietly ("Anna on WhatsApp: …", the model's English line when there is one, long ones cut at a sentence); music ducks under it, a headphone press stops it. Never secret or lock-hidden notifications, not during Do Not Disturb, focus or a call, and one conversation at most once a minute.
- Quiet at venues (Settings › Busy): staying about 5 minutes at a cinema, theatre, concert hall, arts centre, place of worship or library (OpenStreetMap, asked once per spot) switches the ringer to vibrate with one notification; leaving puts it back.
- Side quests (Settings › Places, search "side quests"): every Saturday a named place within 1.5 km you've never been to (café, park, viewpoint, museum, artwork, historic site, bookshop, market, beer garden; from OpenStreetMap, your position rounded to ~100 m, once a week) becomes the week's quest, a different kind each week, with a brief in the fixer's voice (on-device model, or a template). Within 60 m it completes with a buzz and joins your map of unlocked places; one reroll a week; GO opens walking directions.
- Side quests by mood (the quest page, or search "romantic dinner", "quiet evening", "a walk", "italian tonight"…): quiet evening, romantic dinner (optionally a cuisine), a walk, coffee & a book, or something new; typed moods the presets don't catch go to the on-device model. Three places are offered, ranked by being open then (OpenStreetMap opening hours; dinner before 17:00 means 19:30), new to you, not a chain, the right feel (wine bars over sports pubs, French or Italian over burgers, nature reserves and viewpoints for walks) and distance. The one you pick is the quest for 12 hours; reaching it unlocks it on the map.
- Trips and packing (Settings › Places, search "trip"): the next trip in the calendar (multi-day all-day events, flights, trains, hotels, "to Oslo"; read by the on-device model when Ask is on) gets a packing list from the nights, the forecast there (Open-Meteo), the plug, passport outside Schengen and work trips, plus what you added on earlier trips and minus what you deleted; tap to tick, hold to drop. A brief from Wikivoyage told in five lines by the on-device model (vibe, getting around, money, a phrase, extra things to pack, which join the list), public holidays there during the trip, and chips for your installed travel apps. The day before, from 17:00, a nudge with what's left to pack. With Ask on, booking notifications from Booking, Airbnb, Skyscanner, Flixbus, the airline apps and Outlook (kept on the phone for 30 days) count too, so a trip is found without a calendar entry. Walk side quests and the weekend walk open in Komoot (KOMOOT).
- Weekend plan (Settings › Places, search "weekend"): Friday from 14:00 a notification and a page with a plan for Saturday and Sunday: a walk side quest in the driest free two hours (Open-Meteo hourly forecast, calendar busy times), dinner at a place open then (Saturday 19:30, else Sunday 19:00), and the person the reconnect suggestion picks, to ask along; each with ADD (calendar), SWAP (three options), GO and INVITE (the message ready in your usual app); the on-device model writes the headline.
- Morning radio (Settings › Places, search "radio"): the first time Bluetooth headphones connect between 05:00 and 11:00, a one-minute briefing read aloud with Android's voice: weather and what to wear, the first event, bins tonight, bills due, a trip coming up, this week's side quest; written ahead by the on-device model as a radio host (only those facts), or read plainly without it. Music pauses for it; a press on the headphones stops it.
- Weekend plan (Settings › Places, search "weekend"): Friday from 14:00 a notification and a page with a plan for Saturday and Sunday: a walk side quest in the driest free two hours (Open-Meteo hourly forecast, calendar busy times), dinner at a place open then (Saturday 19:30, else Sunday 19:00), and the person the reconnect suggestion picks, to ask along; each with ADD (calendar), SWAP (three options), GO and INVITE (the message ready in your usual app); the on-device model writes the headline.
- Morning radio (Settings › Places, search "radio"): the first time Bluetooth headphones connect between 05:00 and 11:00, a one-minute briefing read aloud with Android's voice: weather and what to wear, the first event, bins tonight, bills due, a trip coming up, this week's side quest; written ahead by the on-device model as a radio host (only those facts), or read plainly without it. Music pauses for it; a press on the headphones stops it.
- What to wear (Settings › Lock screen, pref lkWear): mornings, the weather beside the lock clock says what to wear for the rest of the day (the coldest hour with wind chill, umbrella and from when).
- Bin days (Settings › Lock screen › Bin days): Mannheim and the other cities on Insert-IT's waste calendar (Offenbach, Kassel, Krefeld, Lübeck, Herne, Hattingen) by street and house number; the evening before a collection a notification and a line on the lock screen say which bins go out; Ask knows the next ones.
- Sparring: "spar" in search or Ask (or "spar a pharmacist") starts a role-play in the language you learn; each reply is the character's line, your last message corrected and the English, using words from your own messages; "stop" ends it.
- Gig lines: in the fixer feed, the on-device model rewrites each card as a one-line gig, facts kept (Settings › Cards & pop-ups › Gig lines).
- Share › Ask and select text › Ask: a summary in up to five points and the unusual terms explained, on the phone; a shared https link is fetched and its text read (the first 6000 characters).
- Settings in plain words: with two or more words in settings search, or a wish like "smaller clock" in the app search, the on-device model picks the setting and opens it with a highlight.
- Ask does things too (the on-device model, when switched on): a request in plain words is routed by the model into a fixed JSON schema, so it can only pick one of TN-HUD's own actions: a to-do ("remind me to buy milk when I get home" becomes "milk @home"), a calendar event (opened in the calendar to save), an alarm, a timer, something to remember with a person, or a Termux command ("$? largest files in Downloads"); each is shown and runs only when you tap DO IT. Questions about you ("how did I sleep this week?") are answered from a read-only sheet of TN-HUD's own figures (the daily history, the week in review, learnt routines) and quote them.
- Ask knows TN-HUD's own features: NFC scenes, a focus session, wind-down, an escape call, plan with someone, the music keys, and switches (Wi-Fi, Bluetooth, mobile data, airplane mode through Shizuku; battery saver, location, auto-rotate, do not disturb, the torch), each confirmed with DO IT except the music keys. Questions about the calendar's next seven days and the nearest stop's departures are answered from the phone.
- Ask and the university GPU server (read-only, through eduVPN): "is the sweep done?", "how much GPU is free?", "any failed jobs?". The phone gets its own SSH key, made in Termux (Settings › Learning & sensors › On-device model › Make the phone's key); its public half is written to TN-HUD's app folder to be added on the server, where authorized_keys pins it to a forced command with a fixed list of read-only checks (status, gpu, queue, fail, disk). The address and the server's host key come from uni_host.txt in the same folder, and the host key is pinned (StrictHostKeyChecking yes). With no VPN up, Ask offers to open eduVPN. The raw output is shown, then the model's two-sentence reading of it.
- Voice for Ask: the MIC button (or search "voice", or TN-HUD as the digital assistant app / the side key) listens with Android's on-device speech recognizer only (Android 12+; no fallback to a server); answers to spoken questions are read out a little slower than the default. Language: the phone's, English, German or Norwegian.
- Explain (hold a notification in the panel › EXPLAIN): translated into English with the words worth learning and a grammar note, for the language you are learning (German, Norwegian, French or Spanish). Vocab: in the evening a now tile (or search "vocab") turns words from the day's notifications into six flash cards with an example sentence each.
- Digest in words (optional, off by default): the lock screen's "+12 QUIET" line becomes one sentence written by the on-device model; secret notifications are left out, private ones count by title only. It starts the model when needed.
- Define in search: "define serendipity" (also "meaning of …", "what does … mean") shows up to three meanings from the Free Dictionary API (English; only the word is sent, once you stop typing); enter opens the whole entry with examples and synonyms, a button that plays the pronunciation, and one that copies it.
- Escape call: search "escape 5" (minutes; "escape 30 s", "escape 5 mum" names the caller, kept for next time; "escape off" cancels) and a made-up call rings then, over the lock screen, in the call screen's look: your ringtone (only vibration in vibrate mode, nothing in silent), answer for a running call timer with the screen off at your ear, end when you like. Nothing is dialled or logged.
- NFC scenes (Settings › Start & now › Gestures): write a sticker and touch it. Bedside switches on Do Not Disturb until the alarm, night mode and the alarm check (NO ALARM SET opens the alarms); touch again in the morning to undo. Front door: one card with what you usually carry that isn't with you, when to leave and the open to-dos. Desk: 90 minutes of focus and the work tab, touch again to end. "scene bed" in search does the same without a tag.
- Focus timer (a tile on the focus pivot, pinnable anywhere): drag sideways for the minutes (5 to 180), tap to start: Do Not Disturb (priority only) and the feeds hidden on now, with the time counting down. When it ends (or on a second tap) the place you are at applies its rules again (ringer, Do Not Disturb, look, pivot) as if you had just arrived; a quiet note says focus is done. Every session is kept (start, end, unlocks during it): the tile shows the week's focused hours and the streak of days with 15 minutes or more, unlocks count while it runs, year in pixels has a FOCUS layer and the chronicle the day's focus.
- Switcher: two open apps you hopped between six times or more today become one more wide tile that opens them side by side.
- Status bar: ROAM on mobile data abroad, SAVER with Android's data saver on (METERED on a metered Wi-Fi); tap the battery figure for its time to empty (learnt drain) or to full; an event shows its countdown from 15 minutes before.
- Panel: hold a notification for chips: "@home", "@work" and your named places dismiss it and bring it back as a TN-HUD notification when you next arrive there (kept on the phone a week, left out of backups); QUIET / NOT QUIET sets how the app's notifications arrive. One person writing in two apps is one thread. An app whose notifications you swipe away eight times or more and open under 15 % of the time arrives quietly after a week (no pop-up card, no drop-in on the lock screen, in the lock digest).
- Reply later: the same chips offer 1 h, this evening (19:00 before 18:00, else 21:00 before 20:00) and tomorrow 09:00; the notification is snoozed by Android and comes back then with its reply button. Holding the feed tile on start offers the same for the card under your finger, plus "when home" and the sender's dossier.
- Calls: the call screen shows the caller's last message, an event in the next week with their first name in it and when you last spoke; an unknown number is labelled from your own history with it (declined or cut short three times or more: likely spam). Incoming: LATER 30 MIN or 1 H declines with a text ("Can't talk now, I'll call you back at 18:30.") and reminds you then.
- Screen saver: a wake light (the screen brightens from deep red to warm white over the 15 minutes before the alarm, and the window's brightness rises with it); "don't forget" on the night face (to-dos tied to a place and the devices you usually carry); on Sunday nights the week's sleep as seven bars with the average as a line.
- Insights › Week: the last seven days against the seven before (sleep, steps, screen time and daylight from the daily history), screen time by place, distance on foot and wheels, spending; and the battery forecast (likely empty time at the learnt drain per hour, and the app that used the most since the last charge, through Shizuku). On Sunday evenings a Week in review tile on now. The battery tile shows the forecast too.
- Paths: tap the title for every path of the last 120 days as one heat map (each line faint, so only the routes you repeat glow).
- Chronicle (its own entry in the app list; or search "chronicle", "chronicle yesterday", "chronicle 3 dec", "chronicle 2 years ago") for any day as one readout: the weather (Open-Meteo, home's coordinates rounded to 2 decimals), steps, sleep, screen time and daylight (60 days), your paths on a small map, the events, who you called and who wrote (a tap opens their dossier) and the photos (a tap opens one); swipe or tap the arrows for the day before or after. Mornings, now shows "a year ago" when this date in an earlier year has photos or events; tap for that day. PLAY THE DAY plays it back in 20 seconds: the clock runs from the first thing to the last, the paths draw themselves on the map, and events, calls, photos and walks appear as their time comes.
- Year in pixels (the chronicle's YEAR, or search "year"): the last twelve months, a row a month and a square a day, by one layer: people, time with people, photos, events, km walked, steps and screen time (the last two for 60 days). Tap a day for its numbers, tap again to open it in the chronicle.
- Settings search finds single rows by their title and description (all words), scrolls to the row and highlights it. Insights › Setup opens with a setup health score (what is ready out of what could be, home included) and lists each feature's CPU time today with its share of TN-HUD's battery use, with a switch for paths, the commute, arrivals, the explorer, Wi-Fi places and cell towers.
- Updates (Settings › Backup & about › Updates): checks the nightly build on GitHub (CI writes `versions.txt` beside the APKs), lists what changed since your version (from `whatsnew.txt` at that commit), downloads the newer APKs over https and checks each one (package name, a newer versionCode, the same signing key) before Android's installer asks to install it; Link and Icons too when installed, TN-HUD itself last. Every 6 hours by default (also when no sky alert is on), a notification for a version not announced before; tap it to see what changed and install; GitHub sees only your IP address.
- Backup: Export encrypted protects the file with a password (AES-256-GCM, the key from PBKDF2-HMAC-SHA256 with 210,000 rounds and a random salt); Import asks for the password when the file is encrypted.
- The app list's grid for now also counts what you open at a place whatever the time (a sixth, place-only context level).
- Insights › Places, by place over the last 7 days: time there, screen time, the apps used most and the battery drain per hour on battery (from a 14-day timeline of place changes kept on the phone).
- Model report card (search "model" or "report card"; Settings › Learning & sensors › Learning): how well TN-HUD's guesses hold. Today's hit rate of the app list's grid for now with 14 days of bars, how often the top guess, the top four and the grid held, a reliability diagram (the probability the model gave a notification being opened or a now tile being tapped, against what happened) with its expected calibration error, and the now tiles whose Beta mean moved most against a baseline kept a week earlier. Counts start with this version; on the phone only.
- Insights and Paths are entries in the app list (so also in search, the switcher, and pinnable to start).
- Split screen: hold an app › Split screen with… and pick the second app: the first opens full screen and the second beside it (Android's launch-adjacent). Pin a split pair… puts the two on start as one tile that opens them together.
- Pause before opening (hold an app): the app opens after 3 seconds, its name decoding and today's count of opens through the pause shown; Don't open, or leaving the sheet, cancels.
- Battery: an app that took 3 % or more of the battery since the last full charge says so under its name in the app list (Android's own estimate, dumpsys batterystats through Shizuku, read at most every 30 minutes).
- Apps opened from the app list or from a start tile grow out of the row or tile (clip reveal).
- Notification panel in the launcher and over any app (TN-HUD pull-down service): grouped notifications, swipe to open or dismiss, quick toggles, brightness, inline replies
- Replies: under a message (in the panel, on the cards and on the lock screen) the chips are only the replies Android suggests (the app's own choices and Android's smart replies, from TN-HUD Link 10); in the panel the conversation's earlier messages show dim above the newest and TYPE opens a box with the keyboard, then SENT.
- Each notification's own buttons sit under it in the panel (pause or disconnect a VPN, close incognito tabs, mark as read, archive), up to three, sent as if tapped in One UI's shade; a button that opens a screen closes the panel first. Needs TN-HUD Link 9 or later.
- With Shizuku the panel's squares switch directly: Wi-Fi, Bluetooth, mobile data, airplane mode, NFC, location, battery saver, auto-rotate, and Private DNS (shown when a hostname is set, such as AdGuard DNS; off and back on to the same hostname). A long press opens Android's own page for Wi-Fi, Bluetooth, data, location and battery saver.

**Notification cards and calls**
- New notifications drop in as cards in their app's colour, typing themselves out; tap opens, swipe up collects, swipe sideways clears, quick-reply chips on messages
- With the system's pop-ups switched off (below), cards replace them over every app, except fullscreen ones; TN-HUD Link sends exactly the notifications the system would have popped up
- Holo call screen: the caller's name decodes in, and the answer and reject plates act on a short hold (an upload bar fills), so a pocket brush can't take or drop a call
- Two calls at once: the call screen's HOLD becomes SWAP (the held line comes back, this one waits) and ADD becomes MERGE when the network allows a conference (the two lines join; a conference shows as one line, "conference · 3 on the line").
- Dossier: a contact found in search (or a speed-dial tile's menu) opens a scanner readout of them: the last call and the calls in 90 days, a missed call not returned, the last and the unread messages, how often you are usually in touch and whether that is overdue, the birthday and the next events together (they are invited or their first name is in the title); each channel in 90 days with a bar for its share (calls with minutes and who starts them, each messaging app by the days they wrote, counted from notifications since v221) and a 12-week strip of the days in touch; every contact detail (numbers, emails, addresses, work, website, nickname, relations, notes), where a tap calls, mails, maps or opens it; call, text or open the contact from there.
- Pager buzz: chosen people's messages and calls also buzz in their own pattern (their initial in Morse, a heartbeat, knocks and more) after the phone's own buzz, so you know who it is in a pocket. Set it in their dossier; Settings › Phone & calls lists them. Never in silent mode or with Do Not Disturb on.
- Remember with someone: search "remind ask about the job @anna" (an @name that isn't one of your places). It shows as a TN-HUD notification when Anna's message arrives, first on the call screen when she calls, as REMEMBER on her feed cards and at the top of her dossier until you tap it done. Her dossier also has notes of your own (what she likes, names, sizes, what you lent her); all kept on the phone.
- Conversation pulse: from message notifications, whose turn it is and how long each of you usually takes (you: until you reply, or open or clear their notification; them: from your reply to their next message). In the dossier ("you answer in ~12 min · they answer in ~2 h", "your turn · waiting 2 days", red when long) and on feed cards (WAITING 5 H after 3 hours). Only times are kept.
- Reconnect (now, 10:00 to 21:00): once a day the person you are most overdue with by your usual rhythm of calls and messages (starred people count more, never the same face twice in a week); tap for their dossier. Sunday from 16:00: who you were in touch with more and less this week than usual.
- Social battery (now, 8:00 to 21:00): time with people over the last 7 days (call minutes, calendar events with 2 or more attendees, 5 minutes for each person who wrote that day) against your usual week (the 4 before); 60 % at a usual week, empty at 60 % more. At 35 % or less it shows with the next free evening in 3 days; a tap blocks it as "Recharge" in the calendar's new-event screen.
- Plan with: search "plan anna saturday" ("plan anna", "plan anna weekend", "next week", "tomorrow", a weekday): three free two-hour windows from your calendar, weekday evenings and weekend days inside your waking hours, on different days where possible, and a message offering them in the app you use with them most (WhatsApp with the text filled in, else SMS). You send it.
- Public holidays (Nager.Date; only a country code and a year are sent, once a month per country): a holiday today or a long weekend in the next 10 days (three or more days off in a row) shows on now (tap for the calendar on that day); "plan with" plans a weekday holiday like a weekend day; on a public holiday where someone you're in touch with lives (the country from their number's + prefix), reconnect puts them first, once a year each. National holidays of your SIM's country only.

**Phone, alarms, switcher, status bar**
- TN-HUD as the phone app (optional): dialler with contact suggestions, recent calls and contacts, and the whole call in the holo look (mute, speaker / Bluetooth, keypad, hold, add, proximity screen-off); Telecom still rings, so nothing is lost if TN-HUD stumbles. The keypad clears once a call is placed. With nothing typed the keypad shows no people (recents and contacts have their own pages); matches appear from the second digit typed. When a call or contact can't open, it says why (airplane mode, no SIM, a locked SIM, a deleted contact) and a refused permission opens TN-HUD's settings page to allow it. Numbers from elsewhere: hold the number to paste a copied one (or copy it), a "paste number" row appears after you copy text, and select text in any app › Dial (or Share › Dial) puts the number in it on the keypad ("+49 (0)171 …" becomes +49171…).
- Contacts: the dialler's contacts page lists everyone (favourites first, search by name or number); a tap opens the dossier, the CALL plate on the right calls, hold for edit, message or copy. "Contacts" in the app list opens it, and other apps that show a contact (WhatsApp, Messages, the calendar) can open the dossier instead of Samsung Contacts (pick TN-HUD and "Always"). In the dossier the star makes a favourite (asks for write access to contacts once) and Edit opens the system's contact editor, which keeps accounts and sync.
- Dossier as its own app (in the app list, its own task in the switcher): every dossier opens there instead of on top of the TN-HUD screen that opened it; from the app list it shows the person you looked at last, or the contacts to choose from.
- Sigils: a contact without a photo gets an emblem made from their name: their initials inside two rings of lit and dark segments with ticks between, in a cut frame and their colour, always the same for the same name: in the dossier, the dialler's rows and on the call screen.
- Alarms and timers are Samsung Clock's: the clock tile opens its alarms, the Timer tile starts one without opening it
- App switcher over any app, as live tiles: all the open apps on a four-column grid (with many open, every app becomes a small tile on up to six columns, so none is left for the next visit) (a pair shows both apps); TN-HUD's own windows (settings, Ask, Dossier, the phone, Chronicle, Insights, Paths) are tiles too, each brought back or closed on its own set against the bottom of the screen, sized and lit by heat (the app used most today, recency breaking ties, is the large tile at the top, then two halves, then wide and small tiles; in the outline look the edge gets heavier instead). Each tile shows the app's symbol and name and, as room allows, where you left it (the track playing, its newest notification), when you last used it and its time today. Tiles show the apps' own icons as line art. Tap a tile to return; pull it a third of the screen sideways to terminate it; push it up a fifth of the screen to open the app in a pop-up window (Shizuku's am start --windowingMode 5, else launch options); hold it still to close all the others. Tile sizes follow use today, recency, or are all the same (Settings › Start & now › Start). Nothing is chosen by sliding, and a touch in the first 300 ms is ignored, so the swipe-up-and-hold gesture can't open an app by accident. Open it by swiping up and holding (Shizuku) or by swiping sideways along the status bar.
- HUD status bar over One UI's: clock, a square per app with notifications, call / DND / ringer / VPN flags, network, battery cells; steps aside for fullscreen apps
- Gboard theme images in `extras/gboard`

**Lock screen** (tile look by default)
- Detailed-status line, four live tiles that flip on their own beat (weather, aurora, darkness, passes, next job countdown, moon, battery, …); the four slots have no fixed kinds, they take the moments the now page would show, ranked by the same rules (leave by, departures, the dry window, the sun behind the hills, golden hour, the alarm, a walk being recorded, walked so far, the photo walk, peaks in view), never what the status line above already says, notifications with the message, quick replies and actions (mute, snooze, read)
- Recharge cells while charging, low-cells warning, a card drop for new notifications, the day name behind the clock drifting with the tilt, rain, a status line (focus tab, Do Not Disturb, scheduled Termux jobs)
- Owner card (hold the status line) and an optional count of failed unlock attempts (device admin, login watch only)
- Privacy on the lock screen follows Android's: a secret notification shows nothing, a private one only its public version (or "new notification") when the system hides sensitive content (One UI's switch for notifications on the lock screen is not followed, since TN-HUD's lock screen takes its place); sign-in codes in a message are masked. Replying, quickhacks (mute, snooze, dismiss) and swiping a notification away all ask for the unlock first, and TN-HUD Link refuses to send a reply while the phone is locked.
- The app's data (paths, places, learnt habits) is left out of Android's cloud and device-to-device backups; the settings export leaves out your places and the walked total. Codes copied from tiles are marked sensitive on the clipboard.
- The switcher never opens while an alarm, a timer or a call is ringing.
- The HUD look is still there: aurora verdict, Kp, solar wind, X-ray flares, NOAA scales, visible ISS / Tiangong passes and Starlink trains (on-device SGP4), twilight, meteors, moon

**Termux toolkit**
- Shell tiles that show a command's output, typed in place; a scheduler (every 15 min, hourly, 6-hourly, on charging, on Wi-Fi); Tokyo Night theme and config pushed over adb

**Screen saver** (charging): a nightstand at night (from two hours before your learnt bedtime, or in a dark room: a dim, muted slate clock, the alarm and the sleep you would get, sleep debt, tomorrow's first event with leave-by and frost, charging time, watts and heat, Do Not Disturb, missed calls and messages to answer by name; the moon over the hills, and optionally aurora, ISS passes and Voyager 1) and a desk deck by day (weather, rain and a dry window, the next event and when to leave, the newest notifications under the lock screen's privacy rules, music with its keys, today's steps, walking, screen time and unlocks, battery cycles and capacity, earbuds, parcels, renewals and tickets). Each block has a switch (Settings › Screen saver). The hills' skyline sits faintly behind; the room's light sets the brightness, face down it goes black, and it shifts a few pixels each minute against burn-in. Tap to brighten, then tap a notification (opens after the unlock) or the music keys; swipe up to leave. No GPS, no network.
- Screen saver face Life (Settings › Screen saver › Face: "Life", or "Life by day" to keep the nightstand at night, in a dark room and in quiet hours): Conway's Game of Life on a wrapping grid, where every notification drops a glider in its app's colour and a newborn cell takes its parents' colour; a tap drops an R-pentomino where you touched; when the colony dies down or loops, a few R-pentominoes restart it. A small clock with the generation, population and gliders sits in a corner and shifts each minute. Four generations a second, one (dimmed) in a dark room.

**Notification link** (`TN-HUD-Link.apk`): holds notification access so the main app doesn't have to; badges, media, the panel's actions, card pop-ups and the caller's name for the holo call screen. Talks only to TN-HUD through a signature permission; no internet permission

**Ringtone**: *TN-HUD Breach*, a cello-led dynamic-combat loop written in Tidal Cycles (`tones/tidal`)

### Settings

TN-HUD's settings open on a text-first list in the launcher's look (JetBrains Mono throughout, upper case, numbered rows with a status on the right), thirteen groups with similar settings together: Look (wallpaper, tile look, colour, display, haptics and sounds), Start & now, Apps, Notifications (cards and pop-ups, busy and quiet, sky alerts), Status bar & panel, Lock screen, Phone & calls, Places & weather, Learning & sensors (what it learnt, sensors, paths and the world around), Screen saver, System (Shizuku takeovers and debloat), Permissions, Backup & about. Each row opens a page of its cards; long cards are split by `// HEADINGS`. A page with several cards has a section bar of numbered tabs under its title that sticks below the status bar while you scroll: the card on screen is lit, a tap scrolls to a card. Switches are cut-corner plates reading ON or OFF, with the thumb in the accent and a faint glow when on. Look opens with a preview of start and the lock screen that redraws as you change the look. A setting that needs another one (a switch, the pull-down service, Shizuku) is dimmed and says what it needs. Reduce motion (Look › Tile look, also on when Android's animations are removed) stops the slides, decoding and parallax. The search box above the list finds any row by its title or description. Back, or tapping the breadcrumb, returns to the list.

### Learning (on the phone only)

`Learn.java` keeps what TN-HUD learns in its own preferences; nothing leaves the phone. Settings › Learning & sensors › Learning shows it and can forget it.

- Apps for now: context usage, what follows the last app, the weekly rhythm and charging added as weighted evidence; the hit rate of the grid against the next launch is tracked (and shown on the week tile).
- Now tiles: each tile's rule score is scaled by a draw from Beta(1 + taps, 1 + refusals) for that tile in that place and part of the day (Thompson sampling), so "Not now", "Less of this here" and the new "More of this here" teach it; the hand-set rule constants are only starting guesses.
- Trips: minutes from home to work and back by three-hour block, from departures and arrivals; leave-now uses them when the event is at home or work.
- Routines: a departure time that moved (the last three agree, more than 40 min from the rest) is re-learnt from the new pattern.
- Sleep: bedtime and wake-up from the night's screen-off gap, per weeknight / weekend; quiet hours run from half an hour before bedtime to wake-up once five nights are known (23:00 to 06:00 before).
- Notifications: per app, opened (faster counts more) or swiped away; the panel lists apps you open first, and apps you nearly always dismiss stop popping up.
- Battery: drain per hour of day; the charging tile says when it would run out at that pace and nudges when that is before the evening.
- Reach: the side your thumb taps on; the grid for now puts its best guesses in the lower row, on that side.
- Search: what a short query ended in ranks first next time.
- Unusual use: an app used today at least twice its daily average of the last two weeks (and for 30 min or more) gets a now tile.
- Tracking: a Kalman filter over the location fixes (position and its uncertainty), so a jittery fix isn't a departure, and a speed from the filtered track.
- Transport: still, walking, cycling, driving or on a bus or train, from the filtered speed, the step cadence and a car on Bluetooth, changing only after two agreeing readings; music leads on a bus or train, the weather while cycling, and the app list's heading names it.
- Places: the visit cells clustered (200 m) into places named by Android's geocoder; learning contexts use them.
- Quiet routines: silencing the phone at the same place and hour three times is offered on now; once allowed, TN-HUD sets vibrate there and sound again when you leave.
- Junk filter: a naive Bayes over the words of notifications you open and swipe away; likely noise folds at the bottom of the panel and doesn't pop up (never a conversation or a message you can answer).
- Senses: pocket awareness (proximity and light: pop-ups wait, the lock screen draws nothing and ignores touches), ready on pick-up (Samsung's pick-up sensor recomputes now before the unlock), steadier taps (hand shake measured while touching widens tile hit areas up to 10 dp), gait (cadence and step evenness per walk from the step detector, with a rest hint when steps get uneven), Wi-Fi crowd (access points and phone hotspots around), cell towers learnt per place (a place without GPS or Wi-Fi) and dead zones (where the signal dropped while moving: a warning ahead), Bluetooth devices as context.
- One picture of the moment for every learner (Features): part of day, weekday, place, transport mode, Bluetooth devices, charging, headphones, quiet hours, a heavy meeting day, pocket, a busy place; every open is counted against each, so the apps for now draw on all of them. Now tiles carry how sure they are (dimmer under 40 %, "N % sure" in why). Teach mode asks one short question a day for a week (name this place, is this your car, bedtime, first app in the morning).

### Attention and timing

- While away: after two hours or more with the screen off, a now tile with what came in, conversations and the apps you open first on top (Android's conversation flag and ranking, from TN-HUD Link 11).
- Scrolling nudges: from Android's usage events, a card after 30 minutes in one app, or 25 app switches in 15 minutes.
- Held pop-ups: while you are busy (a meeting or focus, walking, cycling, driving, face down), pop-ups that aren't messages, calls or important wait and come as one card at the next break.
- Free slots and place reminders: the open items of your checklists, with the next free gap of 30 min or more in the calendar (15 min kept around events, within waking hours); an item that names a learnt place ("milk @rewe") shows when you arrive there.
- Capture: tap the free-slot tile and pick a to-do to block the slot in Google Calendar (its new-event screen opens filled in). Hold a checklist to speak a to-do onto it (Android's speech recognition), speak a note straight into Samsung Notes, or copy the list into a Samsung Notes note. When a message asks when you'll be home (English or German), TYPE starts with your likely arrival, from your own trips home ("Home around 18:40."); nothing is sent until you send it.
- Rain arriving (outside Germany: MET Norway's nowcast and alerts): the German weather service's radar nowcast (Bright Sky; 5-minute frames, two hours ahead, the cell over you) says when rain starts or stops and for how long, on a tile and on the lock screen.
- Official warnings: DWD weather warnings for your district and the federal warning system's civil-protection messages (MoWaS, KATWARN, BIWAPP, flood, police; what NINA shows), each tested against where you are; severe ones lead the lock screen.
- Alertness: a two-process model (sleep pressure and the body clock) of a typical day from your learnt bedtime and wake-up: the afternoon dip and your best two hours, with today's daylight minutes (the light sensor, 1,500 lux or more, with the sun up). A model, not a measurement.
- Habit shifts: each day's bedtime, sleep, steps, screen time and daylight are kept 60 days; when 4 of the last 5 days sit the same side of the month before by more than its spread, a tile says so ("BEDTIME 40 MIN LATER · SINCE TUE").
- Spending and subscriptions: payment notifications (a payment word and an amount in euros; refunds and incoming money skipped) give the week's spending by category; the same shop and amount charged monthly or yearly is a subscription, with a heads-up three days before the next one. Read and kept on the phone only.
- Planes overhead: the nearest aircraft from the OpenSky Network and its route (adsbdb) on the lock screen and a tile, only while the screen is on.
- Mistaken opens: an app left within 2.5 s of opening counts against it where it was opened; three times, a hint to move it. Fast taps or walking calm the motion (no glitch or sweeps) for 20 s.
- Flip to quiet: face down on a table and still for 3 s switches the ringer to vibrate (or, with Shizuku, Do Not Disturb; Settings › Busy › When flipped) until picked up, with one short tick; a ringer already quiet or a Do Not Disturb you set is left alone. It works with the screen off: the proximity sensor (a wake-up sensor) starts a short gravity check.

### Maps, paths and travel

- Paths and climbing (Settings › Learning & sensors): walks, runs and rides are recorded as GPS paths while you move (4 s / 4 m, stopping after four still minutes; kept when 300 m and 5 min or more, for 90 days), and the barometer counts the metres climbed all day while you move (3 m hysteresis, so the weather's pressure drift doesn't add up); Health Connect's elevation gained is used for a day when higher. Paths (from the paths tile or Settings) draws the week's paths over each other on black, adding up where they overlap, the newest brightest, with distance, climbing, moving time and climbing per day; swipe for earlier weeks.
- Walking pace: the paths screen shows the week's walking pace and the trend over eight weeks. "Now saved you about N taps" is counted on the week tile and in Learning.
- Google Maps: navigation's arrival time and minutes left (from its notification, TN-HUD Link 12) lead now and the lock screen's navigating line, and reply chips offer "There by 18:32"; leave-now starts Maps' turn-by-turn in the mode that fits (walking, cycling, driving) or its transit route; around your usual departure from work or home a tile navigates the other way through Maps' own Home / Work shortcut; a Google Maps link as an event's place gives its coordinates (short links are followed once).
- Public transport trips: in Baden-Württemberg leave-now asks the bwegt / NVBW journey planner (EFA, free, no key) for the real trip, so it shows when to leave, the first line and platform and the arrival.
- Delays: the trip leave-now planned, or your stop's next departure around your usual departure, running late (EFA and Entur realtime).
- Wi-Fi places: the access points seen at each place are learnt; without a fresh GPS fix the best match says where you are.

### Terrain and the lock screen's background

- Topographic map (Lock screen › Topographic map; Tiles › Terrain behind the tiles): the terrain around you from the AWS open elevation tiles (Terrarium, free, no key, cached per tile) as contour lines at an interval that suits the relief and stays readable on steep slopes (every fifth heavier and labelled), softly hill-shaded by the Sun where it is now. Your line (the contour at the ground's height where you are, "YOU · 120 M"), the snow line (contours above the forecast's freezing level turn white) and today's climb (the contours your paths crossed glow). Moving: a tilt parallax, cloud shadows drifting with the wind's direction and speed as the cloud cover says, fog filling the valleys first, a light sweep at sunrise and sunset, the path recording now drawing itself, and a pulse where you are. Behind start's tiles it shows faint and fades as you scroll; on the paths screen it lies behind your paths. A flat place keeps the day's signature.
- Look at the map: hold empty space on start and the tiles fade away to show the terrain at full strength (your paths, where you are); let go to bring them back. A pivot's menu is on holding its name.
- Lock screen map style (Lock screen › Map style): ridgelines (the default) draw the terrain as stacked elevation profiles, west to east and north at the back, in the lower third below the tiles, with a dot on your row, so the clock stays on plain black; contours draw the map from above in hairlines, fading in below the clock and tiles.
- Trails and routes: OpenStreetMap's named paths and hiking routes show faint and dashed on the map with their names; your routes show on the ridgelines too (the week's faint, today's and the one recording bright). After a hike (3 km or 100 m climbed today) the map frames that whole route for the rest of the day. A route you repeat is recognised (80 % of it within 40 m of an earlier one) and named after the trail it follows: the paths screen and tile say "PHILOSOPHENWEG · 3RD TIME · 2 MIN FASTER THAN LAST TIME". The trail tile starts a recording by hand (from the first step; tap again to end it) and shows its distance, time and climb live.
- GPX and the hike summary: the paths screen's SHARE GPX (top right) writes the newest path or the week as a GPX 1.1 file (with heights and times) and shares it to Strava, Komoot or any app. After a hike the lock screen's status line reads "HIKE · 8.4 KM · ↑ 420 M · 2:35" for the rest of the day (Lock screen › Hike summary).
- Real sunrise and sunset: the skyline around you is worked out from the elevation tiles (720 directions, out to 30 km, the earth's curve and refraction allowed for); the golden-hour tile shows when the sun actually drops behind the hills ("KÖNIGSTUHL · 21 MIN BEFORE SUNSET").
- Peak finder (Peaks tile): hold the phone up and look along it; the skyline in that direction is drawn with the named peaks from OpenStreetMap, their height and distance (peaks the skyline does not hide, within 30 km), and the sun when it is in view. Labels never overlap: the most prominent peaks are named first, each on the lowest free row above it (up to ten), the rest keep a dot. The peak you point at (the centre line) is always named first.
- Floors: the barometer (corrected for the weather by the sea-level pressure) against its reading when you arrived at a place gives the floor you're on and the floors climbed today.
- Groups: related tiles sit together, the most relevant first by the same scores that build now (time and calendar; getting somewhere; sky and weather; night and space; the land around you; messages; the phone itself; body; money; media). On now, related widgets share one stack (swipe sideways for the rest), the most relevant on top. Your own pivots and world are gathered the same way on screen (not stacked), without rewriting the arrangement you saved; a tile only moves for a real change in its score.
- Colour layers (Wallpaper & display › Colour layers): colour carries a second reading on what never moves. The clocks' outline (lock screen and the clock tile) is the sun's height where you are: dark blue night, blue hour, purple twilight, orange golden hour, yellow low sun, cyan day. The date is today's calendar (green when free, orange for 3 h or more of meetings or back-to-back ones). The lock screen's day name and the clock tile's temperature are the temperature (ice, cold, plain, warm, hot). The status bar's battery turns yellow when, at your learnt drain, it won't last until your bedtime.
- World (the sky pivot and the terrain in one): a few tiles, each a stack whose face is whichever fits the moment (swipe sideways for the rest): the sky over the hills (skyline, weather, rain, season, warnings), peaks and floor, the night (darkness, moon, meteors, cloud), space weather (aurora, Bz, solar wind, X-rays), what passes overhead (ISS, Tiangong, Starlink, planes), gigs, the explorer map, where to go (photo walk, nearby story) and where you went (paths, trail).
- Explorer map: the land in blocks of about 150 m; the blocks with streets or paths (OpenStreetMap, once per area) show dim, the ones you've been in (a good GPS fix or a recorded path) lit; the share of the streets around you explored and the new blocks today.
- Ghost race: recording a route you've done before, the trail tile and the lock screen show how you stand against your best time at that point ("0:40 AHEAD OF YOUR BEST").
- Nearby stories: while you walk, the Wikipedia article about the place you're passing (English, else German; within 200 m, each at most once a month), on a tile and the lock screen.
- Gigs: three challenges a week from your own numbers (a fifth more climbing or walking than your usual week, new blocks, daylight, fewer screen hours than usual, earlier nights); each done pays its XP into the Level once.
- Dry window: the next stretch without rain in the radar nowcast, cut short by dusk (civil twilight) and by your next calendar event (less 10 minutes), e.g. "DRY NOW · TILL 14:50, THEN MODERATE RAIN FROM 14:50". Comes up when a window opens after rain, when it is dry now but rain is coming, or when the light is running out. Tap to record the walk. Uses the nowcast already fetched for the rain tile; nothing new is sent.
- Walked so far: every recorded walk and run (not rides) added up as a running total (kept even after the paths themselves are deleted at 90 days), against milestones: a marathon, straight-line distances from home to towns (Arendal, Kristiansand, Oslo, Bergen, Copenhagen and further), the length of Norway (Lindesnes to Nordkapp), round the Earth, the Moon. Shows up for a day after you pass one, and on Sunday evenings. Tap for your paths.
- Photo walk: a loop of up to about 5 km through the photographic places around you that you haven't been to: Wikimedia Commons' geotagged photos counted in ~150 m blocks, plus OpenStreetMap's viewpoints and sights; unexplored blocks score higher. Offered before golden hour; opens as walking directions in Google Maps.
- Rain heartbeat: the skyline tile draws the next two hours of rain from the radar as a heartbeat line, flat while dry, a beat for every 5 minutes of rain, taller the heavier it is.
- Sun path: the peak finder draws today's path of the sun over the skyline, golden low down, faint where the hills hide it.
- Season: the day length and its change since yesterday, the days to the solstice, the next frost and snow (16 days), and a fog-sea forecast: valley fog under an inversion (Open-Meteo's pressure levels) with the nearest peak that rises above it ("FOG SEA 07:00 · GO UP KÖNIGSTUHL (567 M)").
- Postcard: until 11 in the morning, the lock map frames yesterday's paths, drawn bright on the ridgelines, with "YESTERDAY · 8.4 KM · ↑ 420 M · 3 NEW BLOCKS".
- The day's signature: a faint flow field behind the lock screen, seeded by the day and grown by your steps, events, the wind and the temperature. The accent takes the album art's colour while music plays. Tile lines are fitted: the first ones kept, sizes stepped down before text is cut.

### Insights

- Insights (Settings › Learning & sensors › Open insights): Privacy, the last time each app used location, camera, microphone, contacts, calendar, call log or SMS and how (open, foreground, service, background; Android's app-ops record through Shizuku), background camera, microphone or location use in the last 24 h (also a now tile), permissions unused for 60 days with one-tap revoke (asks first), and apps' data between 00:00 and 06:00; Places, time spent and visits per place with a weekday rhythm, commute time this week with the usually quickest departure, the parked car (where its Bluetooth disconnected; a now tile walks you there) and trips (50 km from every known place); Phone, TN-HUD's own health (caught crashes, TN-HUD Link and Shizuku woken again), apps updated today and the permissions an update added (also a now tile), files over 100 MB and downloads untouched for 90 days, near-duplicate photos (64-bit difference hash of thumbnails), screenshots by app with tickets kept apart and old ones offered for deleting (always asks first); Habits, quick checks (screen on, one app, off within 90 s) against your usual, the next usually-quiet two-hour focus window, today's meeting load.
- Quick ways in: Insights and Paths can be pinned as tiles and put on a gesture (Settings › Start & now › Gestures: Insights, Paths).
- Pinning: the Paths, Trail and Insights tiles are in start's Pin a tile list; from a computer, `adb shell am start -n com.tokyonight.hud.live/.PinAct --es kind paths|trail|insights` pins one (PinAct is open only to the adb shell).

### From the system

- From the system: sleep and daily steps from Health Connect (Samsung Health writes them there; one permission in Settings › Learning & sensors) ahead of TN-HUD's own guesses; Android's text classifier picks the reply chips' language; Adaptive Battery's app buckets (through Shizuku) give the apps for now a first guess before a context is learnt.

### One UI takeovers (Shizuku)

With [Shizuku](https://shizuku.rikka.app/) running (shell rights, no root), Settings › System › One UI takeovers switches parts of One UI off so TN-HUD's own take over: the status bar's icons and clock, the pull-down shade and quick settings (the whole status bar then pulls TN-HUD's panel), notification pop-ups, and the recents screen. TN-HUD sets them again after a restart once Shizuku is up, and *Give everything back* returns them at once. With Shizuku the app switcher reads the system's recents list and really closes apps, and data, airplane mode and NFC switch directly. The lock screen, navigation gestures, power menu and Settings stay Samsung's.

### Debloat

`app/assets/debloat.txt` lists the packages kept switched off for user 0 (`pm disable-user`): Samsung and Google telemetry, the Privacy Sandbox ad services, the Facebook and Link to Windows preinstalls, Bixby and the AR apps. Every entry is rated Recommended or Advanced in the [Universal Android Debloater](https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation) list. Nothing is removed from the system partition, so Play Integrity is unaffected, and the state survives restarts. `scripts/debloat.sh status|apply|undo` works over adb; Settings › System › Debloat shows the same through Shizuku, and after a One UI update TN-HUD switches off again whatever the update turned back on.

### A cleaner One UI lock screen

One UI's own lock screen parts that sit under or over TN-HUD's are switched off in Settings › Lock screen and AOD (Now bar, shortcuts, contact information) and in the fingerprint settings. Over adb, the Now bar's items (the media pill, flashlight, Do Not Disturb, routines and suggestions) and Now Brief are these keys (1 turns them back on):

```
adb shell settings put system key_now_bar_servicebox_music 0
adb shell settings put system key_now_bar_flash_light 0
adb shell settings put system key_now_bar_do_not_disturb 0
adb shell settings put system key_now_bar_com_samsung_android_app_routines 0
adb shell settings put system key_now_bar_com_samsung_android_smartsuggestions 0
adb shell settings put global nowbrief_enabled 0
adb shell settings put secure fingerprint_screen_on_icon_lock 0   # the fingerprint icon while the screen is on (was 2)
```

The corner shortcuts and contact information live outside these settings tables (One UI rewrites the shortcut entry at boot), so they are switched off in Settings. The padlock at the top and the charging text have no setting.

### Cards in place of the system pop-ups

```sh
adb shell settings put global heads_up_notifications_enabled 0   # Android's pop-ups off
adb shell settings put system edge_lighting 0                    # One UI's brief pop-ups off
```

Notifications still reach the shade, the lock screen, sounds and badges. Undo with `1` for both. Turn the holo call screen on as well, since incoming calls no longer pop up while the phone is in use.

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

Sideloaded apps that ask for notification access, accessibility or device admin are restricted by Play Protect's enhanced fraud protection. Notification access lives in TN-HUD Link; the pull-down service (accessibility, reads no screen content) and the failed-unlock count (device admin) are optional. Install with `adb install`, or allow restricted settings in *App info › ⋮*.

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

`scripts/ci-install.sh [commit]` (run after a push) waits for that commit's CI run, then installs each nightly APK whose versionCode is newer than the one on the phone, over USB or wireless debugging; it then checks that the pull-down service came back, restarts Shizuku's server if debugging dropped it, and checks the swipe watcher.

`scripts/smoke.sh [out-dir]` opens every screen on the phone over adb (home, the app list, settings, each insights page, paths, the dialler and its recent calls, the switcher), screenshots each and fails on a crash or a dead process. The screenshots show personal data; they stay outside the repository.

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
    HudWallpaper.java    wallpaper engine: draws the lock screen and unlock (home is the opaque tile start screen)
    HudSampler.java      all the data (phone, sensors, location, weather, space weather, orbits), run while something shows it
    HudRenderer.java     everything drawn (pure android.graphics)
    HudDream.java        charging screen saver (sensors, brightness, taps); DreamFace.java its night and day faces
    HudLauncher.java     optional home app: gesture shell over the wallpaper + app drawer (text list or icons-only grid)
    Rofi.java            rofi-style launcher pop-up (glyphs > and C)
    Shade.java           HUD notification / toggle panel, shared by the launcher and ShadeService
    ShadeService.java    accessibility overlay: pull-down strip, panel over any app
    UpdateRx.java        after an update: brings the pull-down service back
    GlyphPad.java        lock screen glyphs: draw a letter, open its app
    Devices.java         Bluetooth devices: batteries, last seen, carry check
    Situ.java            situational lock: navigating, driving, timer, transit, moving, listening, meeting, ambient, night
    Transit.java         departures from the nearest stop (Entur, EFA)
    Morph.java           what you open where and when: context, learnt usage, scores
    Compose.java         the now page: rules, scores and the layout for the moment
    Places.java          home and work as places, and a fresh precise fix for departures
    Fences.java          proximity alerts round each place (FenceRx wakes on a crossing)
    Report.java          the week in review and the battery forecast
    Later.java           notifications snoozed to a place
    Caller.java          caller context, unknown-number labels, call later, speed dial for now
    DossierAct.java      the dossier screen
    People.java          a contact's dossier, who messaged when, the pager buzz
    EscapeAct.java       the escape call: a made-up incoming call
    Bonds.java           reminders and notes per person, conversation pulse, reconnect and drift
    Chronicle*.java      any day as one readout; "a year ago"
    Plan.java            free times to offer someone, and the message
    FocusTimer.java      the focus timer tile and the focus log
    WindDownAct.java     the wind-down breathing
    Days.java            epoch days, day starts and the clock time, one way everywhere
    HudView.java         the scanner screens' shared drawing and taps
    Prefs.java           the settings file, reached one way (PrefsTest guards its keys)
    TileMenus.java       start's hold menus
    Social.java          the social battery
    Boot.java            the morning boot
    Sigil.java           contact sigils
    YearAct.java         year in pixels
    Scenes.java          NFC scenes: run, and write a tag
    Day.java             the morning briefing and the evening shutdown
    Commute.java         the weekday commute: leaving minute, usual stop, departures before you leave, delay warning
    Toggles.java         toggles reachable with WRITE_SETTINGS / WRITE_SECURE_SETTINGS, torch
    Tiles.java           quick settings tiles
    Calc.java            pop-up calculator
    Termux.java          "$ command" through Termux RUN_COMMAND (TermuxRx gets the result)
    IconPacks.java       ADW / Nova icon pack loader
    Glass.java           terminal-style Tokyo Night dialogs (accent header strip, square buttons)
    Metro.java           pieces of the launcher's tile look (tiles, cut corners, icons, brightness bar)
    MetroShade.java      the tile-look notification panel, built by Shade
    MetroStart.java      live-tile start screen (tiles read the wallpaper's data through HudBus)
    MetroLock.java       tile lock screen, drawn by HudRenderer through its LockPainter hook
    MetroWidgets.java    Android app widgets as tiles
    MetroFx.java         synthesised UI sounds and haptic signatures
    Cyber.java           actions, diagnostics, replay, privacy alerts, level
    ShardView.java       notification card (start, over apps through ShadeService)
    HoloCall.java        holo call screen
    TermuxKit.java       Termux shell tiles and scheduler
    DialerAct.java, InCall.java, CallAct.java  phone app: dialler, in-call service, call screen
    Switcher.java        app switcher
    HudBar.java          HUD status bar
    NcPlate.java         cut-corner action plate (calls)
    Priv.java            Shizuku client (shell commands) and the One UI takeovers
    Debloat.java         the debloat list (assets/debloat.txt), checked and kept off through Shizuku
    BreachAdmin.java     failed unlocks: device admin (login watch only) counting failed unlock attempts
    SetWallpaper.java    settings app: a text-first root list of groups, a page per group, search
    Astro.java           Sun / Moon / planets, twilight, lunar events, meteors, Voyager model
    Sgp4.java, Sat.java  SGP4 propagator, look angles, visible-pass and Starlink-train detection
    SpaceWx.java         NOAA SWPC feeds, aurora verdict
    Alerts*.java         notifications, periodic job, pass alarms
    Link*.java           receives the companion's state, sends it commands
    HudBus.java          in-process hand-off between the wallpaper and the launcher (widget slot)
    Glyph.java, Gestures.java  glyph recogniser, gesture / action mapping
    Backup.java, Shortcuts.java
  res/, assets/          resources, fonts (JetBrains Mono, four weights), packed star catalogue
  stubs/                 compile-only API stubs (not packaged)
  shim/                  AWT shim + preview mains
  test/                  pure-Java checks
link/                    TN-HUD Link: notification-listener companion (badges, media, notification panel)
icons/                   icon pack (code-free APK: chamfered tile frame back / mask / upon at scale 0.92; gen-frames.py redraws them)
docs/screenshots/
third_party/             licenses of bundled third-party material
extras/gboard/           Gboard theme images and their generator
```

## Privacy

No accounts, no analytics, and nothing TN-HUD learns about you leaves the phone.

Network use, each only while something needs it:
- Open-Meteo: weather, the 15-minute rain forecast, cloud cover, wind direction, the freezing level and air quality, for your coordinates (rounded to 2 decimals, about 1 km) or city.
- Coordinates sent out are rounded: about 1 km (2 decimals) for weather, the rain nowcast, warnings and the fog sea (Open-Meteo, MET Norway, Bright Sky); about 100 m (3 decimals) for departures and trips (Entur, EFA) and nearby stories (Wikipedia).
- Entur (Norway) and NVBW's EFA (Baden-Württemberg): the nearest stop's departures, and the trip to an event when leave-now plans it (both coordinates are sent).
- AWS open elevation tiles (Terrarium): the terrain tiles around you for the topographic map, fetched once per tile and kept.
- Android's geocoder (Google's): place names for learnt places and towns, and an event's place.
- frankfurter.app: the exchange rate on the travel tile, once a day while abroad.
- A Google Maps short link in an event is followed once to read its coordinates.
- NOAA SWPC (space weather), CelesTrak (orbital elements, once a day) and OpenStreetMap's Overpass (the minimap tile, if pinned, the named trails for the terrain map and the named peaks, once per area, kept 30 and 60 days). Bright Sky (the DWD radar nowcast and weather warnings; your coordinates to about 1 km, every 10 and 15 minutes), MET Norway's nowcast and alerts outside Germany (your coordinates), the federal warning system's public lists (warnung.bund.de; nothing about you is sent, areas are tested on the phone), the OpenSky Network (a box about 17 km around you, every 3 minutes while the screen is on) adsbdb (a flight's callsign), Wikipedia's geosearch (your position, every 2 minutes while walking, for nearby stories) Overpass again for the streets of the explorer map (once per area, kept 90 days) and the sights for the photo walk, Wikimedia Commons' geosearch (the area, once a month) and Open-Meteo's pressure levels for the fog sea (every 3 hours). Each can be switched off (Learning › Sky, body and money).

On the phone only: calendar, contacts, call log, steps, sensors (including the barometer, proximity and light), GNSS, Bluetooth, Wi-Fi and cell towers seen, usage events, notifications (through TN-HUD Link), sleep and steps from Health Connect, and Android's app-ops record (read through Shizuku for the privacy audit). Everything learnt from them (places, trips, routines, sleep, habits, the notification filter, paths) stays in TN-HUD's own storage; Settings › Learning & sensors shows it and can forget it, and the backup includes it only when you leave "Include what TN-HUD learnt" on.

Not part of the app: `scripts/` helpers run on a computer (the music cover fix used Deezer and the iTunes Search API with artist and song names only).

## License

MIT, see [`LICENSE`](LICENSE). Bundled fonts and star data keep their own licenses, see [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
