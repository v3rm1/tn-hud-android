package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Locale;

/**
 * One registry of what TN-HUD can open or do, by id. Search lists its entries by name, Ask's "open" and "what can you
 * do" use it, a launcher gesture can run any entry ("TN-HUD page or action…"), and an NFC tag can hold one
 * (tnhud://act/ID). Entries that need more than a tap (a timer's length, a person) stay with Search's and Ask's own
 * parsing; here is what runs as it is.
 */
final class Actions {
    private Actions() { }

    static final int PAGE = 0, DO = 1;

    static final class A {
        final String id, title, sub, words; final int kind;
        A(int kind, String id, String title, String sub, String words) { this.kind = kind; this.id = id; this.title = title; this.sub = sub; this.words = words; }
    }

    static final A[] ALL = {
            // pages: TN-HUD's own screens
            new A(PAGE, "insights", "Insights", "privacy audit, breach check, battery & thermal, places, room sense, habits, report card", "screen time battery privacy habits rooms card"),
            new A(PAGE, "paths", "Paths", "Dark OSM map & topo heatmap, walks/runs/rides, side quests, summits, isochrones, max square, signal map", "walks runs rides tracks map osm quests summits iso square signal scan"),
            new A(PAGE, "peak", "Peak finder", "name the hills you look at", "mountains hills peaks peakfinder skyline view"),
            new A(PAGE, "settings", "TN-HUD settings", "look, tiles, lock screen, permissions", "preferences options"),
            new A(PAGE, "watch", "Watch accuracy", "time your wrist watch against network time, s/day", "wristwatch timegrapher"),
            new A(PAGE, "shop", "Shopping list", "what to get, groceries or anything else (household, pharmacy, tech, clothes, gifts); from your messages, and at the right shop", "groceries buy pharmacy hardware household gifts clothes electronics diy"),
            new A(PAGE, "quests", "Side quests", "a place near you you've never been, every Saturday; your unlocked map", "explore"),
            new A(PAGE, "trip", "Trip & packing", "your next trip from the calendar: brief, weather, holidays, packing list", "travel pack"),
            new A(PAGE, "weekend", "Weekend plan", "a walk in the dry hours, dinner, someone to ask; from the forecast and your free time", "saturday sunday"),
            new A(PAGE, "weekahead", "Week ahead", "each day's events and weather, bins, bills, birthdays, trips; join buttons for online meetings", "week calendar"),
            new A(PAGE, "postcard", "Postcard", "a photo from your trip and a few lines, sent to someone", "send photo"),
            new A(PAGE, "fuji", "Photo Assist", "film recipe for the light now, your recipes, DOF, ND, sunpath, NPF, timelapse, golden hour, peak finder, summits, stars, firmware", "fuji fujifilm camera deck x-t50 xt50 photo photography recipe recipes film simulation dof nd golden hour stars firmware"),
            new A(PAGE, "meter", "Light meter", "the phone's light sensor as an incident meter: shutter for your aperture, ISO and ND filter", "exposure"),
            new A(PAGE, "stars", "Stars tonight", "the dark, moonless, clear hours tonight, the Milky Way's core, exposure for the X-T50", "astro milky way night sky"),
            new A(PAGE, "buzzhome", "Buzz me home", "walk home with the phone in your pocket: two short buzzes left, one long right", "walk home haptic"),
            new A(PAGE, "buzzwork", "Buzz me to work", "walk to work with the phone in your pocket: two short buzzes left, one long right", "walk work haptic"),
            new A(PAGE, "summits", "Summits", "the peaks your walks reached, and the near misses", "summit log"),
            new A(PAGE, "align", "Sun & moon lines", "where the Sun and Moon rise and set, and when they line up behind a peak or place", "sunrise sunset moonrise"),
            new A(PAGE, "kitchen", "Kitchen", "recipes, groceries, dinner countdown, ferments, errands, in-season produce", "cooking recipes dinner groceries ferments errands"),
            new A(PAGE, "ferments", "Ferments", "sourdough, kimchi, cold-proof dough, kombucha: checks and a log", "sourdough kimchi kombucha"),
            new A(PAGE, "terrain", "Music terrain", "your library as land: tempo east, key south, hills where you play most; draw a path and it becomes a playlist", "map playlist draw mix tempo key music"),
            new A(PAGE, "musiclib", "Music library", "covers, artist spellings, feat., duplicates and gaps in your music files", "library doctor tags"),
            new A(PAGE, "rewind", "Rewind", "what you play: hours, top artists, albums and tracks, and albums to rediscover", "music stats"),
            new A(PAGE, "gamenight", "Game night", "the board games of yours that fit the people and the time", "board games boardgamegeek"),
            new A(PAGE, "roulette", "Backlog roulette", "a game from your Steam library for tonight's free time", "steam pc games"),
            new A(PAGE, "iso", "Isochrones", "how far you get in 15, 30 and 45 minutes on foot and by tram, bus and train", "reach transit"),
            new A(PAGE, "rooms", "Room sense", "which room you're in, from the Wi-Fi; what each room does", "rooms wifi"),
            new A(PAGE, "weave", "The week as a weave", "a thread for each day through the hours: together where two days were at the same place", "week routine pattern threads places"),
            new A(PAGE, "rings", "Growth rings", "the last year as a trunk: a ring for each day, wide when much was going on", "year tree days picture"),
            new A(PAGE, "river", "The river of places", "how your time at each place widened and narrowed over thirteen weeks", "streamgraph places weeks picture"),
            new A(PAGE, "delta", "The delta of your walks", "a year of paths as one river system: the more often you went a way, the wider it is", "paths map walks bundle picture"),
            new A(PAGE, "orbit", "The orbit of your sleep", "each night a point by bedtime and wake-up, joined to a curve: tight when steady", "sleep rhythm bed picture"),
            new A(PAGE, "figures", "Focus figures", "the figure two pendulums draw for each focus session, finer for a long one, broken where you unlocked", "harmonograph focus reward picture"),
            new A(PAGE, "sundial", "The true sun", "how far the sun is from the clock today, and the figure of eight it draws over a year", "equation of time analemma watch"),
            new A(DO, "repeater", "Strike the time", "as a minute repeater: low for the hours, high and low for the quarters, high for the minutes; again: stop", "chime repeater watch clock"),
            new A(PAGE, "learnt", "What it has learnt", "each thing the launcher learns from you, how far it is, its switch, and what might go", "knows model referee switches keep unused"),
            new A(PAGE, "normal", "Is this normal", "steps, charge, screen time and spending now, beside your own days at this hour", "usual range compare"),
            new A(PAGE, "changes", "When it changed", "the day a habit shifted, and what else shifted that week", "shift habit since trend"),
            new A(PAGE, "develop", "Develop the day", "photos, people and places of a day as a print that comes up, to keep in the vault", "darkroom film diary picture evening"),
            new A(PAGE, "service", "Service intervals", "what you do every so often, by the time you usually leave between", "maintenance due often regular people"),
            new A(PAGE, "solve", "The week, solved", "your open tasks laid over the free time of seven days, what gives way, and into the calendar once you say so", "plan tasks deadlines schedule free time"),
            new A(PAGE, "stories", "Told as stories", "the last day's messages gathered by what they are about, across apps and people", "notifications chats topics summary catch up missed"),
            new A(PAGE, "hour", "Make me an hour", "time on a full day: what has to move so that it is least trouble", "free time room block reschedule calendar"),
            new A(PAGE, "month", "Month's end", "where this month's spending is likely to land, and what pushes it up", "money spending forecast budget bills"),
            new A(PAGE, "score", "The month as a score", "sleep, steps, focus, meetings and screen day by day, with a bracket where two move together", "month habits links figures days"),
            new A(PAGE, "contact", "Contact sheet", "the photos of a day in frames with their numbers; tap a number to mark one in red", "photos film camera day"),
            new A(PAGE, "phases", "Phases of the day", "what your days are made of, how long each part lasts and what follows", "markov habits routine map"),
            new A(PAGE, "signal", "Signal map", "mobile signal where you've been; the best spot for a call", "coverage reception"),
            new A(PAGE, "square", "Max square", "the largest square of explored cells, and the cells that make it bigger", "explored cells"),
            new A(PAGE, "errands", "Errands", "the quickest walk to every errand while it's open", "route shops"),
            new A(PAGE, "groceries", "Groceries", "the shopping list in the shop's order, the pantry, what to cook from it", "pantry aisle"),
            new A(PAGE, "chronicle", "Chronicle", "day replay with Dark OSM map, daily brief, week ahead, weekend plan, year in pixels, trip brief, Obsidian export", "diary day replay map osm brief week weekend year trip"),
            new A(PAGE, "year", "Year in pixels", "the last twelve months a square a day", "pixels year"),
            new A(PAGE, "card", "Model report card", "how well TN-HUD's guesses held: hit rate, calibration, habits that moved", "predictions accuracy"),
            new A(PAGE, "scan", "Area scan", "what is around you, from Wikipedia (sends your position, rounded)", "nearby around wikipedia"),
            new A(PAGE, "ask", "Ask", "GHOST AI: live web search, OSM nearby open places, Obsidian RAG, macros, voice, brain dump & phone daemons", "ghost assistant model web search nearby rag macros voice dump vocab spar"),
            new A(PAGE, "dialler", "Phone", "keypad, recent calls, contacts", "dialer dialler call contacts"),
            new A(PAGE, "routines", "Routines", "actions for Samsung's routines, privacy sensor matrix (CAM/MIC/LOC), place profiles, per-app rules, triggers and automatic modes", "samsung bixby routines privacy matrix sensors automation rules modes"),
            new A(PAGE, "plugin", "Add plug-in", "something another app does for a rule, such as a habit ticked in Loop Habit Tracker", "plugin tasker locale habit tick loop"),
            new A(PAGE, "notehistory", "Notification history", "searchable 7-day log of past notifications", "notifications history log archive"),
            new A(PAGE, "inbox", "Unified inbox", "WhatsApp, Telegram, Gmail, Signal and calls in one stream with inline reply", "inbox messages whatsapp telegram mail unread"),
            new A(PAGE, "dossier", "Dossier", "what you know about a person: last talked, notes, birthday, shared plans; opens on the last one shown, or search a name, number, email or company", "contact contacts person people who dossier profile last talked address book"),
            new A(PAGE, "exifframe", "Photo frame", "put a photo's EXIF (camera, lens, settings) in a frame under it, to share", "exif frame border caption photo metadata"),
            new A(PAGE, "apps", "TN-HUD apps", "every hub, mode and tool in one list", "apps hubs list everything launcher"),
            new A(PAGE, "brief", "Daily brief", "today's timeline, 0m gaps, weather, Obsidian tasks, VIP comms and daily export", "briefing morning evening summary"),
            new A(PAGE, "battery", "Battery & thermal", "live wattage, voltage, temperature, drain rates and 80% charge guard", "battery thermal charge wattage protect health"),
            new A(DO, "voicedaily", "Voice to Obsidian daily", "speak a note directly into today's Obsidian daily file", "voice obsidian daily dictate"),
            new A(DO, "scratchpad", "Scratchpad", "floating pure-black note overlay over any app, sends to Obsidian or Claude", "pad scratchpad note capture floating"),
            new A(DO, "power", "Power & system", "lock, screen off, 60/120 Hz, travel mode, trim caches, restart SystemUI, reboot", "power reboot lock refresh hz systemui"),
            new A(DO, "mode", "HUD modes", "switch atomic DEEP WORK, COMMUTE, HOME EVENING, PHOTO WALK, TRAVEL or NIGHTSTAND", "mode profile deep work commute nightstand"),
            new A(DO, "snapshot", "Vault config snapshot", "export or restore TN-HUD settings, recipes, snippets and rules to Obsidian", "backup snapshot export restore vault"),
            new A(DO, "privacy_kill", "Social kill switch", "strip location, clipboard, mic/cam, scans and background from all social apps via Shizuku", "privacy social kill switch tracking lockdown"),
            new A(DO, "privacy_sensors", "Block social cam/mic/loc", "block camera, audio and location for Instagram, Facebook, Bluesky, Cosmos, Mastodon, Reddit and Threads via Shizuku", "privacy camera audio mic location social sensors cosmos bluesky mastodon reddit threads"),
            new A(DO, "privacy_restore", "Restore social apps", "restore default Android permissions for social media apps via Shizuku", "privacy social restore unblock"),
            new A(DO, "adshield_on", "Ad Shield on", "enable Private DNS ad blocking, disable Android Ad-ID, Privacy Sandbox and Samsung telemetry", "ads adblock ad shield private dns tracking"),
            new A(DO, "adshield_off", "Ad Shield off", "restore automatic Private DNS and Ad-ID settings", "ads adblock off dns"),
            new A(DO, "qrwallet", "QR & Ticket Wallet", "max-brightness #000000 QR sheet for Wi-Fi, DB rail tickets, and boarding passes", "qr wallet ticket boarding pass wifi code"),
            new A(DO, "pacer", "Haptic Pacer", "screen-off cadence metronome (SPM) and HIIT interval vibration pacer", "pacer metronome cadence spm hiit run"),
            // things to do
            new A(DO, "radio", "Morning radio", "your briefing read aloud now", "briefing tn-hud fm"),
            new A(DO, "winddown", "Wind down", "a minute of slow breathing, then night mode until the morning", "breathe sleep"),
            new A(DO, "listen", "Ask by voice", "on-device speech recognition; nothing is sent", "voice dictate talk"),
            new A(DO, "dump", "Brain dump", "say it all; it's sorted into shopping, to-dos, events, people, bills and notes", "braindump"),
            new A(DO, "vocab", "Words from your day", "flash cards from your notifications in the language you learn", "vocabulary flash cards"),
            new A(DO, "spar", "Spar", "a role-play in the language you learn, each reply corrected", "practise role play language"),
            new A(DO, "map", "Show the map", "the map behind the home", "topo map"),
            new A(DO, "sys", "Sys sheet", "battery, memory, storage, network, the log", "system status"),
            new A(DO, "view_now", "Home: NOW view", "the day as a whole", "view now"),
            new A(DO, "view_world", "Home: WORLD view", "the weather, the sky, the way around", "view world weather"),
            new A(DO, "view_focus", "Home: FOCUS view", "what there is to do", "view focus tasks"),
            new A(DO, "view_ops", "Home: OPS view", "the phone, its security and who waits", "view ops security"),
            new A(DO, "scene_bed", "Scene: Bedside", "Do Not Disturb until the alarm, night mode; again: off", "bed sleep nfc"),
            new A(DO, "scene_door", "Scene: Front door", "what you usually carry that isn't with you, when to leave, open to-dos", "door leaving nfc"),
            new A(DO, "scene_desk", "Scene: Desk", "focus for 90 minutes and the FOCUS view; again: off", "desk focus nfc"),
            new A(DO, "access", "Access audit", "apps that can read your screen or notifications, act as device admin or draw over apps", "security spyware stalkerware accessibility admin"),
            new A(DO, "region", "Pick a region", "a piece of the screen: copy its text, translate, ask, take a colour, drag the picture out", "screenshot crop snip ocr colour picker select area text copy"),
            new A(DO, "yesterday", "Replay: yesterday", "where you were and what you used yesterday, in stretches (the replay, 14 days; ask \"what was I doing tuesday around 3\" for a moment)", "replay history timeline day what did i do"),
            new A(DO, "trains", "Departures as a note", "the next trains, trams and buses from the nearest stop as a notification; for a rule", "trains trams buses departures"),
            new A(DO, "leaveat", "What if I leave\u2026", "which of today's events you would make or miss if you left in 20 minutes (ask \"what if I leave at 8:40\" for a time)", "what if planner leave late early miss make"),
            new A(DO, "fork", "Fork the day", "day B: drag today's events on the dial and compare free time, clashes, rain and the way with the day as it is; keep it or drop it", "plan try out what if alternative day b compare rearrange schedule"),
            new A(DO, "ties", "What moves with what", "links across 60 days of your sleep, steps, screen time, daylight, focus, music, meetings and the weather; only those that hold up", "correlation patterns habits insight statistics"),
            new A(DO, "alike", "Days like this", "the three days most like today, by calendar, sleep and weather, and how they went", "similar day nearest past"),
            new A(DO, "pulled", "What pulled me in", "the long scrolls of the last week, each traced back to what started it", "attention scrolling feeds notifications cause"),
            new A(DO, "hindsight", "What should I hold", "holding an app's pop-ups until an hour, tried on your last days", "settings past notifications hold mute"),
            new A(DO, "moment", "Moment of the last photo", "the home turns to the hour your last photo was taken", "photo picture around memory"),
            new A(DO, "trial", "The trial", "an experiment on yourself with days dealt at random (ask \"does no phone after 22:00 help me sleep\"); how it is going", "experiment test habit randomised sleep"),
            new A(DO, "workback", "Work back from the next event", "what has to happen before it and by when: wake up, eat, get ready, plug in, leave (ask \"work back from the dentist\"; on the dial, pull an event inward)", "plan prepare backwards countdown before get ready leave wake"),
            new A(DO, "topc", "Send clipboard to PC", "the clipboard as a line in the vault's phone/ToPC.md, synced by git (ask \"send <text> to my pc\" or \"note to pc: ...\")", "pc computer laptop handoff send clipboard link vault"),
            new A(DO, "whisper", "Whisper mode", "Ask answers with three faint taps and the first line instead of speaking; on by itself on vibrate or silent", "quiet silent public voice haptic"),
            new A(DO, "focus", "Focus 25 minutes", "Do Not Disturb with the feeds hidden for 25 minutes; again: stop", "pomodoro timer concentrate work quiet"),
            new A(DO, "pwned", "Breached password check", "is a password in a known breach? Only five characters of its hash leave the phone", "password breach pwned security hibp"),
    };

    static A get(String id) { if (id != null) for (A a : ALL) if (a.id.equals(id)) return a; return null; }

    /** the best entry for a name ("peak finder", "the fuji page", "radio"), or null */
    static A match(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("^(?:the|my) |\\s+(?:app|page|screen)$", "").trim();
        if (n.isEmpty()) return null;
        A best = null; int bs = 0;
        for (A a : ALL) {
            int s = score(a, n);
            if (s > bs) { bs = s; best = a; }
        }
        return bs >= 2 ? best : null;
    }

    /** 4 the title, 3 the title starts with it (spaces or not: "peakfinder"), 2 a word of the title, its words or what
     *  it does starts with it, 1 loosely (letters in order, initials, a typo; for search only), 0 otherwise */
    static int score(A a, String n) {
        String t = a.title.toLowerCase(Locale.ROOT);
        if (t.equals(n) || a.id.equals(n)) return 4;
        String tc = t.replace(" ", ""), nc = n.replace(" ", "");
        if (t.startsWith(n) || tc.startsWith(nc) || (n.length() >= 4 && t.contains(n))) return 3;
        if (n.length() >= 3) for (String w : (t + " " + a.words + " " + a.sub.toLowerCase(Locale.ROOT)).split("[^a-z0-9\\-]+")) if (w.length() >= 3 && (w.startsWith(n) || n.equals(w))) return 2;
        if (n.length() >= 3 && (HudLauncher.score(a.title, n) >= 1 || HudLauncher.score(a.words, n) >= 2)) return 1;
        return 0;
    }

    /** the entries matching a query, best first */
    static ArrayList<A> search(String q, int max) {
        String n = q == null ? "" : q.toLowerCase(Locale.ROOT).trim();
        ArrayList<A> out = new ArrayList<A>();
        if (n.length() < 2) return out;
        for (int want = 4; want >= 1; want--) for (A a : ALL) if (out.size() < max && score(a, n) == want) out.add(a);   // loose matches last
        return out;
    }

    /** the same, with your usual picks first within each tier of match (apUse_<id>, a count halving over a month) */
    static ArrayList<A> search(Context c, String q, int max) {
        ArrayList<A> all = search(q, ALL.length);
        if (c == null || all.size() < 2) return new ArrayList<A>(all.subList(0, Math.min(max, all.size())));
        final String n = q.toLowerCase(Locale.ROOT).trim();
        final android.content.SharedPreferences sp = Prefs.of(c);
        java.util.Collections.sort(all, new java.util.Comparator<A>() { public int compare(A x, A y) {
            int t = score(y, n) - score(x, n);
            return t != 0 ? t : Float.compare(use(sp, y.id), use(sp, x.id));
        } });
        return new ArrayList<A>(all.subList(0, Math.min(max, all.size())));
    }

    static float use(android.content.SharedPreferences sp, String id) {
        long at = sp.getLong("apUseAt_" + id, 0);
        return at == 0 ? 0 : sp.getFloat("apUse_" + id, 0) * (float) Math.pow(0.5, (System.currentTimeMillis() - at) / (30 * 86400000.0));
    }

    /** the last entries opened, newest first (apRecent) */
    static ArrayList<A> recent(Context c, int max) {
        ArrayList<A> out = new ArrayList<A>();
        for (String id : Prefs.of(c).getString("apRecent", "").split(",")) { A a = get(id); if (a != null && out.size() < max) out.add(a); }
        return out;
    }

    /** an entry was opened: into the recents and its use count, and the launcher icon's shortcuts follow the most used */
    static void used(Context c, String id) {
        android.content.SharedPreferences sp = Prefs.of(c);
        StringBuilder b = new StringBuilder(id);
        int n = 1;
        for (String x : sp.getString("apRecent", "").split(",")) if (!x.isEmpty() && !x.equals(id) && n < 8) { b.append(',').append(x); n++; }
        sp.edit().putString("apRecent", b.toString()).putFloat("apUse_" + id, use(sp, id) + 1).putLong("apUseAt_" + id, System.currentTimeMillis()).apply();
        IconShortcuts.update(c);
    }

    /** the screen an entry opens, or null for one that does something instead */
    static Intent intent(Context c, A a) {
        Class<?> k;
        switch (a.id) {
            case "insights": k = InsightAct.class; break; case "paths": k = TracksAct.class; break; case "peak": k = PeakAct.class; break;
            case "settings": k = SetWallpaper.class; break; case "watch": k = WatchAct.class; break; case "shop": k = ShopAct.class; break;
            case "quests": k = QuestAct.class; break; case "trip": k = TripAct.class; break; case "weekend": k = WeekendAct.class; break;
            case "weekahead": k = WeekAheadAct.class; break; case "postcard": k = PostcardAct.class; break;
            case "fuji": case "stars": k = FujiAct.class; break; case "meter": k = MeterAct.class; break;
            case "buzzhome": return new Intent(c, BuzzAct.class).putExtra("to", "home");
            case "buzzwork": return new Intent(c, BuzzAct.class).putExtra("to", "work");
            case "summits": k = SummitAct.class; break; case "align": k = AlignAct.class; break; case "kitchen": k = KitchenAct.class; break;
            case "ferments": k = FermentAct.class; break; case "musiclib": k = MusicAct.class; break; case "terrain": k = SoundMapAct.class; break; case "rewind": k = RewindAct.class; break;
            case "gamenight": k = GameNightAct.class; break; case "roulette": k = RouletteAct.class; break; case "iso": k = IsoAct.class; break;
            case "rooms": k = RoomsAct.class; break; case "phases": k = PhasesAct.class; break; case "signal": k = SignalAct.class; break; case "square": k = SquareAct.class; break;
            case "errands": k = ErrandAct.class; break;
            case "weave": return new Intent(c, PicturesAct.class).putExtra("which", PicturesAct.WEAVE);
            case "rings": return new Intent(c, PicturesAct.class).putExtra("which", PicturesAct.RINGS);
            case "delta": return new Intent(c, PicturesAct.class).putExtra("which", PicturesAct.DELTA);
            case "orbit": return new Intent(c, PicturesAct.class).putExtra("which", PicturesAct.ORBIT);
            case "figures": return new Intent(c, PicturesAct.class).putExtra("which", PicturesAct.FIGURES);
            case "sundial": return new Intent(c, PicturesAct.class).putExtra("which", PicturesAct.SUNDIAL);
            case "learnt": return new Intent(c, KnownAct.class).putExtra("which", KnownAct.LEARNT);
            case "normal": return new Intent(c, KnownAct.class).putExtra("which", KnownAct.NORMAL);
            case "changes": return new Intent(c, KnownAct.class).putExtra("which", KnownAct.CHANGES);
            case "develop": return new Intent(c, KnownAct.class).putExtra("which", KnownAct.DEVELOP);
            case "service": return new Intent(c, KnownAct.class).putExtra("which", KnownAct.SERVICE);
            case "solve": return new Intent(c, KnownAct.class).putExtra("which", KnownAct.SOLVE);
            case "stories": return new Intent(c, TellAct.class).putExtra("which", TellAct.STORIES);
            case "hour": return new Intent(c, TellAct.class).putExtra("which", TellAct.HOUR);
            case "month": return new Intent(c, KnownAct.class).putExtra("which", KnownAct.MONTH);
            case "score": return new Intent(c, PicturesAct.class).putExtra("which", PicturesAct.SCORE);
            case "contact": return new Intent(c, PicturesAct.class).putExtra("which", PicturesAct.CONTACT);
            case "river": return new Intent(c, PicturesAct.class).putExtra("which", PicturesAct.RIVER);
            case "groceries": return new Intent(c, KitchenAct.class).putExtra("page", "groceries");
            case "chronicle": k = ChronicleAct.class; break; case "year": k = YearAct.class; break; case "card": k = CardAct.class; break;
            case "scan": k = ScanAct.class; break; case "dialler": k = DialerAct.class; break;
            case "routines": k = RoutinesAct.class; break; case "plugin": k = PlugAct.class; break; case "notehistory": k = NoteHistoryAct.class; break;
            case "dossier": k = DossierAct.class;
            break;
            case "exifframe": k = ExifFrameAct.class;
            break;
            case "apps": k = AppsAct.class;
            break;
            case "inbox": k = InboxAct.class;
            break;
            case "photodeck": k = FujiAct.class;
            break;
            case "brief": k = BriefAct.class; break; case "battery": k = BatteryAct.class; break;
            case "voicedaily": k = VoiceDailyAct.class; break;
            case "ask": return AskAct.open(c, "text", null);
            case "yesterday": return AskAct.open(c, "text", "what did I do yesterday");
            case "ties": return AskAct.open(c, "text", "what moves with what");
            case "alike": return AskAct.open(c, "text", "days like this");
            case "pulled": return AskAct.open(c, "text", "what pulled me in");
            case "hindsight": return AskAct.open(c, "text", "what should I hold");
            case "moment": return AskAct.open(c, "text", "the moment of my last photo");
            case "trial": return AskAct.open(c, "text", "how is the trial going");
            case "workback": return AskAct.open(c, "text", "work back from the next event");
            case "leaveat": return AskAct.open(c, "text", "what if I leave in 20 minutes");
            case "listen": return AskAct.open(c, "listen", null);
            case "dump": return AskAct.open(c, "dump", null);
            case "vocab": return AskAct.open(c, "vocab", null);
            case "spar": return AskAct.open(c, "spar", null);
            case "winddown": k = WindDownAct.class; break;
            default: return null;
        }
        return new Intent(c, k);
    }

    /** opens or does an entry; returns what it did in a few words (for a toast or Ask's answer), or null when it couldn't */
    static String run(final Context c, String id) {
        A a = get(id);
        if (a == null) return null;
        try {
            used(c, a.id);
            if (a.kind == DO) { try { Trigger.did(c, a.id); } catch (Throwable ignored) { } }          // by hand, not by a rule: a pattern worth proposing as one
            Intent i = intent(c, a);                              // from a page it opens on top of it, so back returns there
            if (i != null) {
                c.startActivity(c instanceof android.app.Activity && !(c instanceof HudLauncher) ? i : i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return (a.kind == PAGE ? "Opening " : "") + a.title;
            }
            final MetroStart ms = MetroStart.self;
            switch (a.id) {
                case "radio": Radio.now(c); return "TN-HUD FM, on air";
                case "fork": return Fork.begin();
                case "trains": return Foresee.trains(c);
                case "repeater": return MetroFx.repeat(c);
                case "topc": return Handoff.answer(c, "send this to my pc");
                case "whisper": { boolean on = !Prefs.of(c).getBoolean("askWhisper", false); Prefs.of(c).edit().putBoolean("askWhisper", on).apply(); return "Whisper mode " + (on ? "on" : "off"); }
                case "focus": {
                    if (FocusTimer.running(c)) { FocusTimer.finish(c, false); return "Focus ended"; }
                    FocusTimer.start(c, 25); return "Focus for 25 minutes";
                }
                case "region": return Region.start();       // nothing to say when it works: a toast would be in the picture
                case "map": if (ms == null) return null; ms.view.post(new Runnable() { public void run() { ms.showMap(); } }); return "The map";
                case "sys": if (ms == null) return null; ms.view.post(new Runnable() { public void run() { ms.openSys(); } }); return "Sys sheet";
                case "view_now": case "view_world": case "view_focus": case "view_ops": {
                    if (ms == null) return null;
                    final int v = a.id.equals("view_now") ? HomeViews.NOW : a.id.equals("view_world") ? HomeViews.WORLD : a.id.equals("view_focus") ? HomeViews.FOCUS : HomeViews.OPS;
                    ms.view.post(new Runnable() { public void run() { ms.setHomeView(v); } });
                    return a.title;
                }
                case "scene_bed": return Scenes.run(c, "bed");
                case "scene_door": return Scenes.run(c, "door");
                case "scene_desk": return Scenes.run(c, "desk");
                case "scratchpad": {
                    final android.app.Activity act = c instanceof android.app.Activity ? (android.app.Activity) c : ms != null ? ms.l : null;
                    if (act == null) { ScratchSheet.show(c); return a.title; }
                    act.runOnUiThread(new Runnable() { public void run() { ScratchSheet.show(act); } });
                    return a.title;
                }
                case "power": {
                    final android.app.Activity act = c instanceof android.app.Activity ? (android.app.Activity) c : ms != null ? ms.l : null;
                    if (act == null) { PowerSheet.show(c); return a.title; }
                    act.runOnUiThread(new Runnable() { public void run() { PowerSheet.show(act); } });
                    return a.title;
                }
                case "mode": {
                    final android.app.Activity act = c instanceof android.app.Activity ? (android.app.Activity) c : ms != null ? ms.l : null;
                    if (act == null) { ModeEngine.showSheet(c); return a.title; }
                    act.runOnUiThread(new Runnable() { public void run() { ModeEngine.showSheet(act); } });
                    return a.title;
                }
                case "snapshot": {
                    final android.app.Activity act = c instanceof android.app.Activity ? (android.app.Activity) c : ms != null ? ms.l : null;
                    if (act == null) { SnapshotSync.showSheet(c); return a.title; }
                    act.runOnUiThread(new Runnable() { public void run() { SnapshotSync.showSheet(act); } });
                    return a.title;
                }
                case "privacy_kill": return PrivacyShield.killSocial(c);
                case "privacy_sensors": return PrivacyShield.applySensorRule(c, true);
                case "privacy_restore": return PrivacyShield.restoreSocial(c);
                case "adshield_on": return PrivacyShield.adShield(c, true, null);
                case "adshield_off": return PrivacyShield.adShield(c, false, null);
                case "qrwallet": {
                    final android.app.Activity act = c instanceof android.app.Activity ? (android.app.Activity) c : ms != null ? ms.l : null;
                    if (act == null) { QrWallet.show(c); return a.title; }
                    act.runOnUiThread(new Runnable() { public void run() { QrWallet.show(act); } });
                    return a.title;
                }
                case "pacer": {
                    final android.app.Activity act = c instanceof android.app.Activity ? (android.app.Activity) c : ms != null ? ms.l : null;
                    if (act == null) { Pacer.showSheet(c); return a.title; }
                    act.runOnUiThread(new Runnable() { public void run() { Pacer.showSheet(act); } });
                    return a.title;
                }
                case "access": case "pwned": {                       // sheets: they need a screen to show on
                    final android.app.Activity act = c instanceof android.app.Activity ? (android.app.Activity) c : ms != null ? ms.l : null;
                    if (act == null) return null;
                    act.runOnUiThread(new Runnable() { public void run() { if (a.id.equals("access")) Guard.audit(act); else Guard.pwned(act); } });
                    return a.title;
                }
                default: return null;
            }
        } catch (Throwable t) { return null; }
    }

    /** "what can you do": the registry + all GHOST daemons and neural bridges in a crisp readout, for Ask */
    static String summary() {
        StringBuilder pages = new StringBuilder(), dos = new StringBuilder();
        for (A a : ALL) (a.kind == PAGE ? pages : dos).append(pages.length() > 0 && a.kind == PAGE || dos.length() > 0 && a.kind == DO ? ", " : "").append(a.title);
        return "INSTANT DAEMONS (zero-LLM, chainable with \"then\"):\n"
                + "• Modes: deep work, commute, home evening, photo walk, travel, nightstand, mode off\n"
                + "• Privacy & Ads (Shizuku): lock down social media, block/restore social sensors (cam/mic/loc on IG, FB, Bluesky, Cosmos, Mastodon, Reddit, Threads), strip/restore <app>, allow <app> <perm> for <N> min, privacy audit, turn off targeted ads, ad shield mullvad/off\n"
                + "• System (Shizuku): doctor, trim caches, rebind link, 60/120 hz, 80% charge guard on/off, force stop/freeze/clear cache <app>, bluetooth devices, power menu, volume/brightness, toggles, NetCut, Display profiles\n"
                + "• Capture & Vault: paper <arxiv|doi>, remember <fact> (phone/gemma/Memory.md), gemma memory, log research <note>, log call note <note>, export/restore snapshot, scratchpad, jot <text>\n"
                + "• Live Lookups & Web: web/search <query>, shops/cafes/pharmacies open near me (OSM live), time in <city>, unit/percent/math calc, next trains / db <station>, x-t50 recipes/stats, shoot brief, golden hour, recipe <q>, cook with <ingredients>, dossier <name>, daily brief, playbooks, open obsidian daily / wifi / bluetooth / whatsapp <person>\n"
                + "• Everyday: timers (start/list/cancel), alarms, wake me <N>m before first meeting, block <N>m focus at <HH:MM>, to-dos, calendar events, shopping list, calls/messages, directions, music mixes, saved macros, Termux commands, uni GPU server\n\n"
                + "NEURAL BRIDGES (Gemma 4 E2B + Obsidian Vault RAG):\n"
                + "• Screen & Share: Share -> Ask GHOST (summarize/translate/critique/vault), summarise/explain/translate this screen, pilot <goal>, extract receipt/bill/return\n"
                + "• Comms & Briefs: digest notifications (ACTION/FYI/NOISE + dismiss), triage inbox, draft reply to <person>, prep meeting / brief me on <person>, distill today\n"
                + "• Knowledge & Analysis: rag/vault <query> (phone/gemma/ + full vault), research <query>, run playbook <name>, travel brief, sleep/habit analysis, summarise/rewrite clipboard, why is my battery draining / phone hot / slow (dumpsys), automate <rule>\n\n"
                + "Open: " + pages + ".\nDo: " + dos + ".";
    }

    /** the titles, for the model's prompt ("open" may name any of these) */
    static String titles() {
        StringBuilder b = new StringBuilder();
        for (A a : ALL) b.append(b.length() > 0 ? ", " : "").append(a.title);
        return b.toString();
    }
}
