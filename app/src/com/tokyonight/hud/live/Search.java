package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One search: what a query finds besides apps, for both the app list's search field and the pop-up (Rofi).
 *   pages      TN-HUD's own screens by name (insights, paths, peak finder, settings)
 *   contacts   names in the address book (READ_CONTACTS): opens their dossier (DossierAct)
 *   events     calendar events in the next 60 days by title: opens the event
 *   units      "5 mi", "12 kg in lb", "20 c", "100 km/h": the other unit; enter copies
 *   currency   "200 eur", "50 usd to sek": into your home currency (or the one named), at the ECB rate from
 *              frankfurter.app, fetched once a day per currency (only the two currency codes are sent)
 *   scan       "scan", "nearby": the area scan (ScanAct; Wikipedia's articles around you)
 *   define     "define serendipity": meanings from the Free Dictionary API (Words; only the word is sent)
 *   settings   Android's settings pages by name
 * All of it is read on the phone except the exchange rate and definitions.
 */
final class Search {
    static final int MAX = 6;

    static final String[][] PAGES = {
            {"Insights", "where your time and battery go, privacy, habits"}, {"Paths", "where you walked, ran and rode"},
            {"Peak finder", "name the hills you look at"}, {"TN-HUD settings", "look, tiles, lock screen, permissions"},
            {"Watch accuracy", "time your wrist watch against network time, s/day"},
            {"Shopping list", "what to get; from your messages, and at the shop"},
            {"Side quests", "a place near you you've never been, every Saturday; your unlocked map"},
            {"Trip & packing", "your next trip from the calendar: brief, weather, holidays, packing list"},
            {"Weekend plan", "a walk in the dry hours, dinner, someone to ask; from the forecast and your free time"},
            {"Week ahead", "each day's events and weather, bins, bills, birthdays, trips; join buttons for online meetings"},
            {"Postcard", "a photo from your trip and a few lines, sent to someone; or Share › Postcard in the Gallery"},
            {"Film recipe", "a Fujifilm film-simulation recipe for the light outside now; the week's photo assignment; firmware"},
            {"Light meter", "the phone's light sensor as an incident meter: shutter for your aperture, ISO and ND filter"},
            {"Stars tonight", "the dark, moonless, clear hours tonight, the Milky Way's core, exposure for the X-T50"},
            {"Buzz me home", "walk home with the phone in your pocket: two short buzzes left, one long right"},
            {"Buzz me to work", "walk to work with the phone in your pocket: two short buzzes left, one long right"},
            {"Summits", "the peaks your walks reached, and the near misses"},
            {"Sun & moon lines", "where the Sun and Moon rise and set, and when they line up behind a peak or place"},
            {"Kitchen", "recipes from links, cooking steps with timers, the dinner countdown, in season, markets"},
            {"Ferments", "sourdough, kimchi, cold-proof dough, kombucha: checks for your kitchen's temperature, and a log"},
            {"Music library", "covers, artist spellings, feat., duplicates and gaps in your music files"},
            {"Rewind", "what you play: hours, top artists, albums and tracks, and albums to rediscover"},
            {"Game night", "the board games of yours that fit the people and the time (BoardGameGeek)"},
            {"Backlog roulette", "a game from your Steam library for tonight's free time"},
            {"Isochrones", "how far you get in 15, 30 and 45 minutes on foot and by tram, bus and train"},
            {"Room sense", "which room you're in, from the Wi-Fi; what each room does"},
            {"Signal map", "mobile signal where you've been, kriged between; the best spot for a call"},
            {"Max square", "the largest square of explored cells, and the cells that make it bigger"},
            {"Errands", "the quickest walk to every errand while it's open"},
            {"Groceries", "the shopping list in the shop's order, the pantry, what to cook from it"}};

    /** rows for raw (apps not included); later runs when a slow source (the exchange rate) arrives */
    static final Pattern SETTING_WISH = Pattern.compile("(?i)\\b(make|turn|stop|hide|show|change|smaller|bigger|larger|less|more|disable|enable|switch|setting|settings|don'?t|no more|without)\\b");

    static ArrayList<Rofi.Row> rows(HudLauncher l, String raw, boolean settings, Runnable later) {
        ArrayList<Rofi.Row> out = new ArrayList<Rofi.Row>();
        String r = raw == null ? "" : raw.trim();
        if (r.isEmpty()) return out;
        String q = HudLauncher.norm(r);
        actions(l, r, out);
        if (Ask.on(l) && r.split("\\s+").length >= 2 && SETTING_WISH.matcher(r).find())   // "smaller clock": the on-device model finds the setting
            out.add(new Rofi.Row(Rofi.Row.ACTION, "Find in settings: " + r, "the on-device model picks the TN-HUD setting and opens it", "askfind|" + r, null));
        Words.rows(r, later, out);
        Rofi.Row cv = convert(r);
        if (cv != null) out.add(cv);
        Rofi.Row cu = currency(l, r, later);
        if (cu != null) out.add(cu);
        if (Calc.looksLike(r)) try { String v = Calc.format(Calc.eval(r)); out.add(new Rofi.Row(Rofi.Row.CALC, "= " + v, "enter copies", v, null)); } catch (Exception ignored) { }
        for (int i = 0; i < PAGES.length && out.size() < MAX; i++) if (HudLauncher.score(PAGES[i][0], q) >= 2) out.add(new Rofi.Row(Rofi.Row.PAGE, PAGES[i][0], PAGES[i][1], String.valueOf(i), null));
        if (q.length() >= 2) {
            contacts(l, r, out);
            events(l, r, out);
        }
        if (settings) for (String[] st : Rofi.SETTINGS) { if (out.size() >= MAX) break; if (HudLauncher.score(st[0], q) >= 2) out.add(new Rofi.Row(Rofi.Row.SETTING, st[0], "settings", st[1], null)); }
        return out;
    }

    // ---------------------------------------------------------------- actions: "call anna", "text anna", "timer 10",
    //      "alarm 7:30", "note milk", "remind keys @home" (a to-do on your checklist tile; "@place" ties it to a place)
    static final Pattern TIMER = Pattern.compile("(?i)^\\s*(?:timer|tid|nedtelling)\\s+([0-9]+(?:[.,][0-9]+)?)\\s*(s|sec|secs|seconds|m|min|mins|minutes|h|hr|hours)?\\s*$");
    static final Pattern ALARM = Pattern.compile("(?i)^\\s*(?:alarm|wake|vekk)\\s+([0-9]{1,2})(?:[:.]([0-9]{2}))?\\s*(am|pm)?\\s*$");
    static final Pattern PERSON = Pattern.compile("(?i)^\\s*(call|ring|text|sms|message)\\s+(.{2,})$");
    static final Pattern ESCAPE = Pattern.compile("(?i)^\\s*(?:escape|fake ?call)(?:\\s+(.*))?$");
    static final Pattern CHRON = Pattern.compile("(?i)^\\s*(?:chronicle|day|replay)(?:\\s+(.*))?$");
    static final Pattern SCENE = Pattern.compile("(?i)^\\s*scene\\s+(bed|bedside|door|front door|desk)\\s*$");
    static final Pattern PLAN = Pattern.compile("(?i)^\\s*plan\\s+(?:with\\s+)?(.+?)\\s*$");
    static final Pattern ASK = Pattern.compile("(?i)^\\s*(?:ask|ai|llm)\\s+(.{2,})$");
    static final Pattern TODO = Pattern.compile("(?i)^\\s*(?:note|todo|to-do|remind|remember)\\s+(.+)$");

    static void actions(Context c, String r, ArrayList<Rofi.Row> out) {
        Object[] qd = Quadrate.search(c, r);
        if (qd != null) {
            String ll = String.format(Locale.US, "%.6f|%.6f", (Double) qd[1], (Double) qd[2]);
            out.add(new Rofi.Row(Rofi.Row.ACTION, qd[0] + ", Mannheim", "on the map", "qmap|" + ll + "|" + qd[0], null));
            out.add(new Rofi.Row(Rofi.Row.ACTION, "Buzz me to " + qd[0], "walk with the phone in your pocket: two short left, one long right", "qbuzz|" + ll + "|" + qd[0], null));
        }
        Matcher m = TIMER.matcher(r);
        if (m.find()) {
            double v = Double.parseDouble(m.group(1).replace(',', '.'));
            String u = m.group(2) == null ? "m" : m.group(2).toLowerCase(Locale.ROOT);
            int sec = (int) Math.round(u.startsWith("s") ? v : u.startsWith("h") ? v * 3600 : v * 60);
            if (sec > 0 && sec <= 86400) out.add(new Rofi.Row(Rofi.Row.ACTION, "Timer " + (sec >= 60 ? fmt(sec / 60.0) + " min" : sec + " s"), "starts at once", "timer|" + sec, null));
            return;
        }
        m = ALARM.matcher(r);
        if (m.find()) {
            int h = Integer.parseInt(m.group(1)), mi = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
            if (m.group(3) != null) { boolean pm = m.group(3).equalsIgnoreCase("pm"); if (h == 12) h = pm ? 12 : 0; else if (pm) h += 12; }
            if (h < 24 && mi < 60) out.add(new Rofi.Row(Rofi.Row.ACTION, String.format(Locale.ROOT, "Alarm %02d:%02d", h, mi), "set in the clock app", "alarm|" + h + "|" + mi, null));
            return;
        }
        m = PLAN.matcher(r);
        if (m.find()) {
            String[] w = m.group(1).split("\\s+");
            for (int cut = Math.max(1, w.length - 2); cut <= w.length; cut++) {      // the name, then the time words ("saturday", "next week")
                String name = android.text.TextUtils.join(" ", java.util.Arrays.copyOfRange(w, 0, cut)), when = android.text.TextUtils.join(" ", java.util.Arrays.copyOfRange(w, cut, w.length));
                int[] rg = Plan.range(when, java.util.Calendar.getInstance());
                if (rg == null) continue;
                String[] who = person(c, name);
                if (who == null) continue;
                ArrayList<Long> s = Plan.find(c, rg);
                if (s.isEmpty()) { out.add(new Rofi.Row(Rofi.Row.INFO, "Plan with " + who[1] + ": no free two hours " + (when.isEmpty() ? "this week" : when), "the calendar is full then", null, null)); return; }
                long now = System.currentTimeMillis();
                StringBuilder lab = new StringBuilder();
                for (Long t : s) { if (lab.length() > 0) lab.append(" \u00b7 "); lab.append(Plan.when(t, now)); }
                out.add(new Rofi.Row(Rofi.Row.ACTION, "Plan with " + who[1] + ": " + lab, "opens a message offering these times; you send it",
                        "plan|" + who[0] + "\u0001" + who[1] + "\u0001" + Plan.message(s, now), null));
                return;
            }
        }
        m = SCENE.matcher(r);
        if (m.find()) {
            String n = m.group(1).toLowerCase(Locale.ROOT).startsWith("bed") ? "bed" : m.group(1).toLowerCase(Locale.ROOT).contains("door") ? "door" : "desk";
            boolean sw = !n.equals("door");
            out.add(new Rofi.Row(Rofi.Row.ACTION, "Scene: " + Scenes.title(n) + (sw ? (Scenes.on(c, n) ? " off" : " on") : ""), "the same as touching its NFC tag", "scene|" + n, null));
            return;
        }
        m = ASK.matcher(r);
        if (m.find()) {
            String q = m.group(1).trim();
            if (!Ask.on(c)) out.add(new Rofi.Row(Rofi.Row.ACTION, "Ask: the on-device model is off", "switch it on and download a model: Settings \u203a Learning & model \u203a On-device model", "askset|", null));
            else Ask.warm(c);                                            // the model loads while the question is typed
            if (Ask.on(c)) out.add(new Rofi.Row(Rofi.Row.ACTION, "Ask " + Ask.model(c)[0] + ": " + q, "answered or done on this phone (llama.cpp in Termux); nothing is sent", "ask|" + q, null));
            return;
        }
        m = Pattern.compile("^\\s*\\$\\?\\s*(.{2,})$").matcher(r);
        if (m.find() && Ask.on(c)) { out.add(new Rofi.Row(Rofi.Row.ACTION, "Shell for: " + m.group(1).trim(), "a Termux command from the on-device model; it runs only when you tap RUN", "askshell|" + m.group(1).trim(), null)); return; }
        if (Ask.on(c) && r.matches("(?i)\\s*(?:vocab|words|flash ?cards)\\s*")) { out.add(new Rofi.Row(Rofi.Row.ACTION, Brain.lang(c) + " words from your day", "flash cards from your notifications, picked on this phone", "askvocab|", null)); return; }
        if (Ask.on(c) && r.matches("(?i)\\s*(brain ?dump|dump|braindump)\\s*")) out.add(new Rofi.Row(Rofi.Row.ACTION, "Brain dump", "say it all; it's sorted into shopping, to-dos, events, people, bills and notes", "askdump|", null));
        if (r.matches("(?i)\\s*(radio|morning radio|briefing|tn-hud fm)\\s*")) out.add(new Rofi.Row(Rofi.Row.ACTION, "Morning radio", "your briefing read aloud now", "radio|", null));
        if (Quests.on(c) && r.trim().length() >= 4 && (r.trim().contains(" ") || r.matches("(?i)\\s*(walk|dinner|coffee|quiet)\\s*"))) {   // a side quest for a mood
            Object[] md = Moods.parse(r);
            if (md != null) out.add(new Rofi.Row(Rofi.Row.ACTION, "Side quest: " + Moods.NAMES[(Integer) md[0]] + (md[1] == null ? "" : " \u00b7 " + md[1]),
                    "three places near you for it, open then, new ones first", "quest|" + r.trim(), null));
        }
        m = Pattern.compile("(?i)^\\s*(?:spar|practi[sc]e|role ?play)\\b[:\\s]*(.*)$").matcher(r);
        if (m.find() && Ask.on(c)) { out.add(new Rofi.Row(Rofi.Row.ACTION, "Spar in " + Brain.lang(c) + (m.group(1).trim().isEmpty() ? "" : ": " + m.group(1).trim()), "a role-play on this phone; each reply corrected, with the English", "askspar|" + m.group(1).trim(), null)); return; }
        if (Ask.on(c) && r.matches("(?i)\\s*(?:voice|listen|dictate|talk)\\s*")) { out.add(new Rofi.Row(Rofi.Row.ACTION, "Ask by voice", "on-device speech recognition; nothing is sent", "asklisten|", null)); return; }
        if (r.matches("(?i)\\s*(?:model|report card|model report|how good are (?:your|the) guesses)\\s*")) {
            out.add(new Rofi.Row(Rofi.Row.ACTION, "Model report card", "how well TN-HUD's guesses held: hit rate, calibration, habits that moved", "card|", null));
            return;
        }
        if (r.matches("(?i)\\s*(?:scan|area scan|scan area|nearby|around me|what'?s (?:here|around))\\s*")) {
            out.add(new Rofi.Row(Rofi.Row.ACTION, "Area scan", "what is around you, from Wikipedia (sends your position, rounded)", "scan|", null));
            return;
        }
        if (r.matches("(?i)\\s*(?:wind ?down|breathe|breathing)\\s*")) {
            out.add(new Rofi.Row(Rofi.Row.ACTION, "Wind down", "a minute of slow breathing, then night mode until the morning", "winddown|", null));
            return;
        }
        if (r.matches("(?i)\\s*(?:year|year in pixels|chronicle year|pixels)\\s*")) {
            out.add(new Rofi.Row(Rofi.Row.ACTION, "Year in pixels", "the last twelve months a square a day: people, photos, walks and more", "year|", null));
            return;
        }
        m = CHRON.matcher(r);
        if (m.find()) {
            int d = Chronicle.parseDay(m.group(1), java.util.Calendar.getInstance());
            if (d != Integer.MIN_VALUE) {
                String t = new java.text.SimpleDateFormat("EEE d MMM yyyy", Locale.UK).format(new java.util.Date(Days.start(d) + 3600000L));
                out.add(new Rofi.Row(Rofi.Row.ACTION, "Chronicle: " + t, "paths, people, photos and events of that day", "chronicle|" + d, null));
                return;
            }
        }
        m = ESCAPE.matcher(r);
        if (m.find()) {
            String rest = m.group(1) == null ? "" : m.group(1).trim();
            if (rest.matches("(?i)off|cancel|stop|no")) { out.add(new Rofi.Row(Rofi.Row.ACTION, "Cancel the escape call", "nothing rings", "escape|0|", null)); return; }
            Object[] e = EscapeAct.parse(rest);
            if (e != null) {
                int s = (Integer) e[0];
                String who = e[1] != null ? (String) e[1] : Prefs.of(c).getString("escName", "Home");
                out.add(new Rofi.Row(Rofi.Row.ACTION, "Escape call in " + (s >= 60 ? fmt(s / 60.0) + " min" : s + " s"), "a made-up call from " + who + "; \u201cescape off\u201d cancels it",
                        "escape|" + s + "|" + who, null));
            }
            return;
        }
        m = TODO.matcher(r);
        if (m.find()) {
            String t = m.group(1).trim();
            Matcher at = Pattern.compile("^(.+?)\\s+@(\\S.*)$").matcher(t);
            if (at.find() && !isPlace(c, at.group(2).trim())) {          // "@anna": a reminder for when you next hear from them
                String[] who = person(c, at.group(2).trim());
                if (who != null) {
                    out.add(new Rofi.Row(Rofi.Row.ACTION, "Remember with " + who[1] + ": " + at.group(1).trim(), "shown when they message or call, and in their dossier",
                            "remember|" + who[0] + "\u0001" + who[1] + "\u0001" + at.group(1).trim(), null));
                    return;
                }
            }
            out.add(new Rofi.Row(Rofi.Row.ACTION, "To-do: " + t, t.contains("@") ? "on your checklist, shown when you arrive there" : "on your checklist", "todo|" + t, null));
            return;
        }
        m = PERSON.matcher(r);
        if (m.find() && c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == 0) {
            boolean call = m.group(1).toLowerCase(Locale.ROOT).matches("call|ring");
            String q = m.group(2).trim();
            android.database.Cursor k = null;
            try {
                k = c.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER},
                        android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ? OR " + android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                        new String[]{q + "%", "% " + q + "%"}, android.provider.ContactsContract.CommonDataKinds.Phone.TIMES_CONTACTED + " DESC");
                java.util.HashSet<String> seen = new java.util.HashSet<String>();
                while (k != null && k.moveToNext() && seen.size() < 2) {
                    String nm = k.getString(0), no = k.getString(1);
                    if (no == null || !seen.add(nm)) continue;
                    out.add(new Rofi.Row(Rofi.Row.ACTION, (call ? "Call " : "Text ") + nm, no, (call ? "call|" : "sms|") + no, null));
                }
            } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
        }
    }

    /** a place you named (home, work, a named place) */
    static boolean isPlace(Context c, String w) {
        String n = w.toLowerCase(Locale.ROOT);
        if (n.equals("home") || n.equals("work")) return true;
        for (Spots.Spot s : Spots.all(c)) if (s.name != null && s.name.equalsIgnoreCase(w)) return true;
        return false;
    }

    static String[] person(Context c, String q) { return People.person(c, q); }

    static void act(HudLauncher l, String a) {
        String[] f = a.split("\\|", 3);
        if (a.startsWith("qmap|") || a.startsWith("qbuzz|")) {
            String[] g = a.split("\\|", 4);
            Object[] qd = {g[3], Double.parseDouble(g[1]), Double.parseDouble(g[2])};
            if (g[0].equals("qmap")) { try { l.startActivity(Quadrate.mapIntent(qd).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable e) { l.toast("No maps app"); } }
            else { Buzz.start(l, (Double) qd[1], (Double) qd[2], g[3]); l.toast("Buzzing you to " + g[3]); }
            return;
        }
        switch (f[0]) {
            case "timer":
                l.startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_TIMER).putExtra(android.provider.AlarmClock.EXTRA_LENGTH, Integer.parseInt(f[1]))
                        .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                l.toast("Timer started");
                break;
            case "alarm":
                l.startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_ALARM).putExtra(android.provider.AlarmClock.EXTRA_HOUR, Integer.parseInt(f[1]))
                        .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, Integer.parseInt(f[2])).putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                l.toast("Alarm set");
                break;
            case "call": {
                boolean can = l.checkSelfPermission(android.Manifest.permission.CALL_PHONE) == 0;
                l.startActivity(new Intent(can ? Intent.ACTION_CALL : Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", f[1], null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                break;
            }
            case "sms":
                l.startActivity(new Intent(Intent.ACTION_SENDTO, android.net.Uri.fromParts("smsto", f[1], null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                break;
            case "plan": {
                String[] g = a.substring(5).split("\u0001", 3);
                if (g.length < 3) break;
                Intent i = Plan.compose(l, g[1], Plan.number(l, g[0]), g[2]);
                try { l.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Throwable t) { if (i.getPackage() != null) l.startActivity(i.setPackage(null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                break;
            }
            case "scene": { String did = Scenes.run(l, f[1]); if (did != null) l.toast(did); break; }
            case "ask": l.startActivity(AskAct.open(l, "ask", a.substring(4))); break;
            case "askshell": l.startActivity(AskAct.open(l, "shell", a.substring(9))); break;
            case "askvocab": l.startActivity(AskAct.open(l, "vocab", null)); break;
            case "askspar": l.startActivity(AskAct.open(l, "spar", a.substring(8))); break;
            case "quest": l.startActivity(QuestAct.open(l, a.substring(6)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break;
            case "radio": Radio.now(l); l.toast("TN-HUD FM, on air"); break;
            case "asklisten": l.startActivity(AskAct.open(l, "listen", null)); break;
            case "askdump": l.startActivity(AskAct.open(l, "dump", null)); break;
            case "askfind": l.startActivity(new Intent(l, SetWallpaper.class).putExtra("ask", a.substring(8)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)); break;
            case "askset": l.startActivity(new Intent(l, SetWallpaper.class).putExtra("group", "Learning & model").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break;
            case "card": l.startActivity(new Intent(l, CardAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break;
            case "scan": l.startActivity(new Intent(l, ScanAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break;
            case "winddown": l.startActivity(new Intent(l, WindDownAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break;
            case "year": l.startActivity(new Intent(l, YearAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break;
            case "chronicle":
                l.startActivity(new Intent(l, ChronicleAct.class).putExtra("day", Integer.parseInt(f[1])).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                break;
            case "remember": {
                String[] g = a.substring(9).split("\u0001", 3);
                if (g.length == 3) { Bonds.remind(l, g[0], g[1], g[2]); l.toast("Kept for " + g[1]); }
                break;
            }
            case "escape": {
                int s = Integer.parseInt(f[1]);
                if (s <= 0) { EscapeAct.cancel(l); l.toast("Escape call cancelled"); break; }
                EscapeAct.schedule(l, s, f.length > 2 ? f[2] : null);
                l.toast("Escape call at " + new java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new java.util.Date(System.currentTimeMillis() + s * 1000L)));
                break;
            }
            case "define": Words.open(l, f[1]); break;
            case "todo": {
                MetroStart ms = MetroStart.self;
                if (ms != null && ms.addTodo(a.substring(5))) l.toast("Added to your checklist");
                else l.toast("No checklist tile yet: add one on a pivot (hold, Add tile, Checklist)");
                break;
            }
        }
    }

    static void contacts(Context c, String q, ArrayList<Rofi.Row> out) {
        if (c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != 0) return;
        android.database.Cursor k = null;
        try {
            k = c.getContentResolver().query(android.provider.ContactsContract.Contacts.CONTENT_URI,
                    new String[]{android.provider.ContactsContract.Contacts._ID, android.provider.ContactsContract.Contacts.LOOKUP_KEY, android.provider.ContactsContract.Contacts.DISPLAY_NAME},
                    android.provider.ContactsContract.Contacts.DISPLAY_NAME + " LIKE ? OR " + android.provider.ContactsContract.Contacts.DISPLAY_NAME + " LIKE ?",
                    new String[]{q + "%", "% " + q + "%"}, android.provider.ContactsContract.Contacts.TIMES_CONTACTED + " DESC");
            int n = 0;
            while (k != null && k.moveToNext() && n < 3 && out.size() < MAX) {
                android.net.Uri u = android.provider.ContactsContract.Contacts.getLookupUri(k.getLong(0), k.getString(1));
                out.add(new Rofi.Row(Rofi.Row.CONTACT, k.getString(2), "contact", u.toString(), null)); n++;
            }
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
    }

    static void events(Context c, String q, ArrayList<Rofi.Row> out) {
        if (c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != 0) return;
        android.database.Cursor k = null;
        try {
            long now = System.currentTimeMillis();
            android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(u, now - 86400000L); android.content.ContentUris.appendId(u, now + 60 * 86400000L);
            k = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.EVENT_ID, android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN},
                    android.provider.CalendarContract.Instances.TITLE + " LIKE ?", new String[]{"%" + q + "%"}, android.provider.CalendarContract.Instances.BEGIN);
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault());
            int n = 0;
            while (k != null && k.moveToNext() && n < 2 && out.size() < MAX) {
                out.add(new Rofi.Row(Rofi.Row.EVENT, k.getString(1), "event · " + f.format(new java.util.Date(k.getLong(2))).toLowerCase(Locale.getDefault()), String.valueOf(k.getLong(0)), k.getLong(2))); n++;
            }
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
    }

    // ---------------------------------------------------------------- units
    // {unit names (first is shown), the other unit, factor to it, offset}; temperatures are special
    static final Object[][] UNITS = {
            {new String[]{"km", "kilometre", "kilometres", "kilometer", "kilometers"}, "mi", 0.621371, 0.0},
            {new String[]{"mi", "mile", "miles"}, "km", 1.609344, 0.0},
            {new String[]{"m", "metre", "metres", "meter", "meters"}, "ft", 3.28084, 0.0},
            {new String[]{"ft", "foot", "feet"}, "m", 0.3048, 0.0},
            {new String[]{"cm"}, "in", 0.393701, 0.0},
            {new String[]{"in", "inch", "inches"}, "cm", 2.54, 0.0},
            {new String[]{"kg", "kilo", "kilos"}, "lb", 2.20462, 0.0},
            {new String[]{"lb", "lbs", "pound", "pounds"}, "kg", 0.453592, 0.0},
            {new String[]{"g", "gram", "grams"}, "oz", 0.035274, 0.0},
            {new String[]{"oz", "ounce", "ounces"}, "g", 28.3495, 0.0},
            {new String[]{"l", "litre", "litres", "liter", "liters"}, "gal", 0.264172, 0.0},
            {new String[]{"gal", "gallon", "gallons"}, "l", 3.78541, 0.0},
            {new String[]{"km/h", "kmh", "kph"}, "mph", 0.621371, 0.0},
            {new String[]{"mph"}, "km/h", 1.609344, 0.0},
            {new String[]{"m/s"}, "km/h", 3.6, 0.0},
            {new String[]{"c", "°c", "celsius"}, "°F", 1.8, 32.0},
            {new String[]{"f", "°f", "fahrenheit"}, "°C", 1 / 1.8, -32.0 / 1.8}};

    static final Pattern QTY = Pattern.compile("(?i)^\\s*(-?[0-9]+(?:[.,][0-9]+)?)\\s*([a-z°/]+)\\s*(?:(?:to|in|i|nach|til)\\s+([a-z°/]+))?\\s*$");

    static Rofi.Row convert(String r) {
        Matcher m = QTY.matcher(r);
        if (!m.find()) return null;
        double v = Double.parseDouble(m.group(1).replace(',', '.'));
        String u = m.group(2).toLowerCase(Locale.ROOT), to = m.group(3) == null ? null : m.group(3).toLowerCase(Locale.ROOT);
        for (Object[] U : UNITS) {
            for (String n : (String[]) U[0]) {
                if (!n.equals(u)) continue;
                String other = (String) U[1];
                if (to != null && !other.toLowerCase(Locale.ROOT).replace("°", "").equals(to.replace("°", ""))) return null;
                double out = v * (Double) U[2] + (Double) U[3];
                String s = fmt(out) + " " + other;
                return new Rofi.Row(Rofi.Row.CONVERT, fmt(v) + " " + ((String[]) U[0])[0] + " = " + s, "enter copies", fmt(out), null);
            }
        }
        return null;
    }

    static String fmt(double v) {
        double a = Math.abs(v);
        String s = a >= 100 ? String.format(Locale.US, "%.0f", v) : a >= 10 ? String.format(Locale.US, "%.1f", v) : String.format(Locale.US, "%.2f", v);
        return s.contains(".") ? s.replaceAll("0+$", "").replaceAll("\\.$", "") : s;
    }

    // ---------------------------------------------------------------- currency
    static final String[] CCY = {"EUR", "USD", "GBP", "NOK", "SEK", "DKK", "CHF", "PLN", "CZK", "HUF", "JPY", "CNY", "INR", "AUD", "CAD", "NZD", "ISK", "TRY", "THB", "SGD", "HKD", "KRW", "MXN", "BRL", "ZAR"};
    static final Pattern MONEY = Pattern.compile("(?i)^\\s*([0-9]+(?:[.,][0-9]+)?)\\s*([a-z]{3})\\s*(?:(?:to|in|i|nach|til)\\s+([a-z]{3}))?\\s*$");
    static volatile boolean busy;

    static boolean ccy(String c) { for (String x : CCY) if (x.equals(c)) return true; return false; }

    static Rofi.Row currency(final Context c, String r, final Runnable later) {
        Matcher m = MONEY.matcher(r);
        if (!m.find()) return null;
        final String from = m.group(2).toUpperCase(Locale.ROOT);
        String to0 = m.group(3) == null ? null : m.group(3).toUpperCase(Locale.ROOT);
        if (to0 == null) { to0 = Moments.homeCurrency(c); if (to0 == null || to0.equals(from)) to0 = "EUR".equals(from) ? "USD" : "EUR"; }
        final String to = to0;
        if (!ccy(from) || !ccy(to) || from.equals(to)) return null;
        double v = Double.parseDouble(m.group(1).replace(',', '.'));
        final SharedPreferences p = Prefs.of(c);
        final String key = "fx_" + from + to;
        int day = Moments.dayKey(java.util.Calendar.getInstance());
        float rate = p.getInt(key + "_d", 0) == day ? p.getFloat(key, -1) : -1;
        if (rate <= 0) {
            if (!busy) {
                busy = true;
                new Thread(new Runnable() { public void run() {
                    try {
                        org.json.JSONObject js = new org.json.JSONObject(SetWallpaper.get(new java.net.URL("https://api.frankfurter.app/latest?from=" + from + "&to=" + to)));
                        float fr = (float) js.getJSONObject("rates").getDouble(to);
                        p.edit().putFloat(key, fr).putInt(key + "_d", Moments.dayKey(java.util.Calendar.getInstance())).apply();
                    } catch (Throwable ignored) { } finally { busy = false; }
                    if (later != null) later.run();
                } }).start();
            }
            return new Rofi.Row(Rofi.Row.INFO, fmt(v) + " " + from + " in " + to, "fetching the rate…", null, null);
        }
        String out = String.format(Locale.US, "%.2f", v * rate);
        return new Rofi.Row(Rofi.Row.CONVERT, fmt(v) + " " + from + " = " + out + " " + to, "ECB rate today · enter copies", out, null);
    }

    // ---------------------------------------------------------------- doing it
    /** the rows only Search makes (and calculator / copy rows); true when handled */
    static boolean run(HudLauncher l, Rofi.Row r) {
        try {
            switch (r.kind) {
                case Rofi.Row.CALC: case Rofi.Row.CONVERT:
                    ((android.content.ClipboardManager) l.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("result", r.arg));
                    l.toast("Copied " + r.arg);
                    return true;
                case Rofi.Row.CONTACT:                                // the dossier, with call, text and the contact card
                    People.open(l, android.net.Uri.parse(r.arg));
                    return true;
                case Rofi.Row.EVENT: {
                    Intent i = new Intent(Intent.ACTION_VIEW, android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, Long.parseLong(r.arg)));
                    if (r.ref instanceof Long) i.putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, (Long) r.ref);
                    l.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return true;
                }
                case Rofi.Row.ACTION: act(l, r.arg); return true;
                case Rofi.Row.PAGE: {
                    int k = Integer.parseInt(r.arg);
                    Class<?> a = k == 0 ? InsightAct.class : k == 1 ? TracksAct.class : k == 2 ? PeakAct.class : k == 4 ? WatchAct.class : k == 5 ? ShopAct.class : k == 6 ? QuestAct.class : k == 7 ? TripAct.class : k == 8 ? WeekendAct.class : k == 9 ? WeekAheadAct.class : k == 10 ? PostcardAct.class : k == 11 ? FujiAct.class : k == 12 ? MeterAct.class : k == 13 ? FujiAct.class : k == 16 ? SummitAct.class : k == 17 ? AlignAct.class : k == 18 ? KitchenAct.class : k == 19 ? FermentAct.class : k == 20 ? MusicAct.class : k == 21 ? RewindAct.class : k == 22 ? GameNightAct.class : k == 23 ? RouletteAct.class : k == 24 ? IsoAct.class : k == 25 ? RoomsAct.class : k == 26 ? SignalAct.class : k == 27 ? SquareAct.class : k == 28 ? ErrandAct.class : k == 29 ? KitchenAct.class : SetWallpaper.class;
                    Intent go = new Intent(l, a);
                    if (k == 14 || k == 15) go = new Intent(l, BuzzAct.class).putExtra("to", k == 14 ? "home" : "work");
                    if (k == 29) go.putExtra("page", "groceries");
                    l.startActivity(go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return true;
                }
                case Rofi.Row.SETTING:
                    try { l.startActivity(new Intent(r.arg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                    catch (Exception e) { l.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                    return true;
                default: return false;
            }
        } catch (Throwable t) { return true; }
    }
}
