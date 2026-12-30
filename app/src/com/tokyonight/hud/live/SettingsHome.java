package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Locale;

/**
 * The settings' cards for what is on the screen: the wallpaper, the home, the lock, the panel, gestures and the screen saver.
 * They are built with the parts of SetWallpaper (wall), as before SettingsTree sorts them into groups.
 */
final class SettingsHome {
    private final SetWallpaper wall;
    SettingsHome(SetWallpaper wall) { this.wall = wall; }

    void wallpaperPage(FrameLayout host) {
        wall.page(host, "Wallpaper & data", "The live wallpaper behind start and the lock screen, and where you are");

        // ---- wallpaper
        LinearLayout c1 = wall.card("Wallpaper", "Use TN-HUD on the home and lock screen. Choose “Home and lock screens” in the preview.");
        LinearLayout r1 = wall.row();
        r1.addView(wall.button("Apply wallpaper", 0, new View.OnClickListener() { public void onClick(View v) { wall.applyWallpaper(); } }));
        c1.addView(r1);

        // ---- retired with the HUD home look (Tile start replaced it): still built so the code stays whole, never shown

        // ---- weather & location
        LinearLayout c3 = wall.card("Weather & location", null);
        final EditText city = wall.outlinedField(c3, "City", wall.sp.getString("cityQuery", ""));
        LinearLayout r3 = wall.row();
        r3.addView(wall.button("Set city", 1, new View.OnClickListener() { public void onClick(View v) { wall.geocode(city.getText().toString().trim()); } }));
        c3.addView(r3);
        wall.cityStatus = wall.text(wall.sp.contains("city") ? "Saved: " + wall.sp.getString("city", "") : "No city set", 14, wall.onSurfaceVar, false);
        wall.cityStatus.setPadding(wall.px(4), wall.px(8), 0, wall.px(8));
        c3.addView(wall.cityStatus);
        c3.addView(wall.wxAppItem());
        wall.divider(c3);
        c3.addView(wall.switchItem("Live location", "Approximate location, passive first; the saved city is the fallback.", "liveloc", false,
                new Runnable() { public void run() { if (wall.sp.getBoolean("liveloc", false)) wall.requestPermissions(new String[]{"android.permission.ACCESS_COARSE_LOCATION"}, 3); } }));
        wall.locStatus = wall.text("", 12, wall.onSurfaceVar, false);
        wall.locStatus.setPadding(wall.px(4), wall.px(4), 0, 0);
        c3.addView(wall.locStatus);
        wall.onResumeHooks.add(new Runnable() { public void run() { wall.where.updateLocStatus(); } });

        // ---- integrations (Claude, Gemini, Obsidian, Gmail, Drive, WhatsApp/Telegram)
        LinearLayout cInt = wall.card("Integrations", "Dock shortcuts: claude, gem, daily, obs, mail, drive, drive scan, wa, tg. Hold any notification in the shade to send to Claude, Gemini, or Obsidian Daily.");
        cInt.addView(wall.text("Claude, Gemini, Obsidian, Gmail, Google Drive, WhatsApp and Telegram open directly without replacing the apps.", 13, wall.onSurfaceVar, false));

        // ---- display
        LinearLayout c4 = wall.card("Display", null);
        c4.addView(wall.chipItem("Night mode", "A dim, muted slate in place of colour after dark: easy on the eyes. Applies to the lock screen and the screen saver.", "redMode", 0,
                new int[]{0, 1, 2, 3}, new String[]{"Off", "Night", "Aurora", "Always"}));
        c4.addView(wall.body("Night: sun more than 6° below the horizon. Aurora: only when the aurora verdict is GO and it's dark."));

        // ---- automatic views
    }

    void launcherCards(FrameLayout host) {
        // ================================================================ launcher
        wall.page(host, "Launcher", "Tile start, home app, app drawer, panel and gestures");
        // ---- the cards the launcher's switches are grouped into (TREE places them; the rows below pick their card)
        wall.home = wall.card("Home", "The one home, hung on the day's thread: the time, what is happening, the rest of the day; all the figures with a tap on the bright view's name.");
        wall.notes = wall.card("Notes & screen time", "Phone notes into your Obsidian vault, and a daily budget for each kind of app.");
        wall.motion = wall.card("Motion", "How things move: the boot-in, decoding text, panels drawing their edge.");
        wall.secu = wall.card("Security", "Flags in the OPS view's security row: settings, Wi-Fi, apps' permissions and special access, USB, and Termux's checks.");
        wall.look = wall.card("Behaviour", "What the home, the panel and the app list do by themselves.");
        wall.colour = wall.card("Colour", "What the accent and the clocks' colours follow.");
        wall.feel = wall.card("Haptics & sounds", null);
        wall.now = wall.card("Now", "The moments on the lock screen and the pull-down: what leads them and what they learn from.");
        wall.cards = wall.card("Cards & pop-ups", "How notifications arrive: as cards on start and over apps, and in the panel.");
        wall.busy = wall.card("Busy & quiet", "When pop-ups wait and the phone goes quiet by itself.");
        wall.sbar = wall.card("Status bar", null);
        wall.phone = wall.card("Phone & calls", null);
        wall.sens = wall.card("Sensors", "What the phone's own sensors change.");
        wall.world = wall.card("Paths & the world around", "What TN-HUD records of where you go, and fetches about it.");
        wall.devs = wall.card("Devices", "The Bluetooth devices you carry (earbuds, watch, car): their batteries, and a check that they're with you.");
        wall.ears = wall.card("Headphones", "What happens when earbuds or headphones are on.");
        wall.cam = wall.card("Photo Assist", "Your Fujifilm X-T50 and your photos: recipes, the light meter, assignments, firmware, postcards. Its own app: Photo Assist in the app list (the deck, with frame, light, sky and card as tabs).");
        wall.wrist = wall.card("Watch", "Your wrist watch: time by touch here; its accuracy log under search \u201cwatch accuracy\u201d.");
        wall.days = wall.card("Days & plans", "Trips, weekends, the week ahead and the mornings.");
        wall.errands = wall.card("Everyday", "Read from notifications and messages by the on-device model (Ask on): shopping, bills, spending, returns and gifts.");
        LinearLayout hobby = wall.card("Kitchen, music & games", "Pages in TN-HUD apps and search: kitchen, ferments, music library, rewind, game night, backlog roulette.");
        hobby.addView(wall.switchItem("Rewind", "Every track that plays for half its length (or 4 minutes) is logged on the phone, never sent: stats under search \u201crewind\u201d, and on Fridays from 18:00 an album you loved and haven't played in 6 months.", "rwOn", true, null));
        hobby.addView(wall.switchItem("In season and markets", "What grows in Germany this month, and the markets and Asian grocers within 5 km of home (OpenStreetMap, asked once with home rounded to about 5 km); near an open one with something on the shopping list, a nudge.", "isOn", true, null));
        hobby.addView(wall.button("Kitchen deck", 2, new View.OnClickListener() { public void onClick(View v) { wall.startActivity(new Intent(wall, KitchenAct.class)); } }));
        hobby.addView(wall.button("Library doctor", 2, new View.OnClickListener() { public void onClick(View v) { wall.startActivity(new Intent(wall, MusicAct.class)); } }));
        hobby.addView(wall.button("Game night", 2, new View.OnClickListener() { public void onClick(View v) { wall.startActivity(new Intent(wall, GameNightAct.class)); } }));
        hobby.addView(wall.button("Backlog roulette", 2, new View.OnClickListener() { public void onClick(View v) { wall.startActivity(new Intent(wall, RouletteAct.class)); } }));
    }

    void homeCards() {
        wall.cm = wall.card("Header & map", "The map behind the home, and what it shows.");
        LinearLayout swc = wall.card("Switcher", "The thread at the right edge is the app switcher too: pull it, or swipe sideways along the status bar, swipe up and hold, or map it to a launcher gesture. The open apps, the last one first; tap one to go there, pull it sideways to close it (4 s to take that back), hold it for more.");
        wall.look.addView(wall.button("Sync Material You accent (Shizuku)", 0, new View.OnClickListener() { public void onClick(View v) {
            Bg.thread(new Runnable() { public void run() {
                final String res = ThemeSync.syncMonet(wall);
                wall.runOnUiThread(new Runnable() { public void run() { Metro.toast(wall, res); } });
            } }).start();
        } }));
        wall.look.addView(wall.button("Export Theme Park palette PNG", 0, new View.OnClickListener() { public void onClick(View v) {
            Metro.toast(wall, ThemeSync.exportThemeParkPalette(wall));
        } }));
        wall.look.addView(wall.switchItem("Adaptive density", "The home rows tighten to 85 % when the phone lies flat or on its side, so more fit; held upright they keep their size.", "hmAdaptive", true, null));
        wall.look.addView(wall.switchItem("Shake to confirm", "While Ask is waiting for a tap on Do it, three hard shakes do it.", "askShake", true, null));
        wall.look.addView(wall.switchItem("Whisper mode", "Ask does not speak: three faint taps and the first line on screen. Also on by itself when the phone is on vibrate or silent and no headphones are connected.", "askWhisper", false, null));
        wall.look.addView(wall.switchItem("Voice from anywhere", "Hold both volume keys for a moment: Ask listens, also over the lock screen.", "vcChord", true, null));
        wall.look.addView(wall.switchItem("Usual app", "One row: the app you open at this hour, on three days or more of the last 14 (read on the phone, from launches only).", "usOn", true, null));
        wall.look.addView(wall.switchItem("Prepared answers", "Between 04:00 and 07:30, once a day (over 40 % battery or charging), the phone's own model answers the questions you usually ask in the morning, so they are ready when you ask. Nothing leaves the phone.", "paOn", true, null));
        wall.look.addView(wall.switchItem("Morning card", "Once a day, 05:00 to 11:00: one row with today (events, when to leave, what to wear, the first free hour) for 15 minutes.", "mnOn", true, null));
        wall.look.addView(wall.switchItem("Event threads", "One row joins an event with the messages and tasks that share its words; 15 minutes before it starts it becomes a brief.", "thOn", true, null));
        wall.look.addView(wall.switchItem("Unusual days", "A row on the home when steps or screen time run far from your usual (after 14:00, from five days of history).", "smBase", true, null));
        wall.look.addView(wall.switchItem("Clipboard chip", "What you just copied (a tracking number, link, address, date or phone number) gets one row with the action, for 30 seconds. Codes and passwords never do.", "smClip", true, null));
        wall.look.addView(wall.switchItem("One accent", "Rows on the home and lock screen use the accent colour; only red (needs you) and orange (changing) keep their own. Off: every row keeps its own hue.", "msOneAccent", true, null));
        wall.look.addView(wall.chipItem("Clock size", "The clocks on the home screen, lock screen, pull-down and wallpaper. Small leaves the time to your watch; the screen saver keeps its large clock.",
                "clockSize", 0, new int[]{0, 1, 2}, new String[]{"Small", "Medium", "Large"}));
        wall.wrist.addView(wall.switchItem("Time by touch", "With the screen off, press volume down twice quickly: the phone buzzes the time to the nearest quarter hour, a long pulse for each hour (1\u201312), then a short one per quarter. Needs Shizuku, to read the volume key while the screen is off (key codes only). Music keeps its volume.", "wtTouch", false, null));
        wall.look.addView(wall.chipItem("Accent", "The colour for the glow, the view bar, meters, the sys sheet's edge and the lock screen's highlights. Red glows hardest, amber softest.", "msAccent", 0, new int[]{0, 1, 2, 3}, new String[]{"Cyan", "Purple", "Amber", "Red"}));
        wall.cm.addView(wall.switchItem("Terrain behind the home", "The topographic map of where you are, faint behind start's home (fainter as you scroll), with its clouds, rain, fog and light moving.", "msTopoHome", true, null));
        wall.home.addView(wall.switchItem("Views follow the situation", "The launcher follows what you do, where you are and what is planned. The home and the lock show FOCUS while you focus or an event is on, OPS when the phone needs a look, WORLD before an event with a place and when you are out, and the view you usually pick yourself at this place and time. Rows you open here come up, and the words under the home you haven't chosen become the apps you use here. To guess better it keeps which apps you opened, where and when, for 90 days, on the phone only. A view you pick holds for 30 minutes; nothing moves under your finger. Ask \u201cwhy this view\u201d.", "homeAuto", true, null));
        wall.home.addView(wall.switchItem("The guessed day", "Below what is planned the thread goes on with what your days suggest: when you leave, where you will be, each as bright as it is likely. The ring glows where you usually leave, and a few words say when today is different. Tap one of two evenings to count on it, hold a guess to make it an event, swipe it left if it is wrong.", "hmGhosts", true, null));
        wall.home.addView(wall.switchItem("Free time that is free", "A fine line inside the ring marks the free time ahead that you can really use: less the ways to the next events and what the ones before usually run over.", "dlFree", true, null));
        wall.home.addView(wall.switchItem("A figure under the rows", "Where there is room under the last row, one figure when it has something to say, and its words above it: the departure you catch, until when it is dry, the charge at bedtime, tonight's sleep, tasks that slip, what the day went to, a day far from your usual pace, the ways the evening may go while it is open, plans that wait for each other, people gone quiet, today against your usual day, the freest evening of the week. A tap opens what it is about, a swipe to the left sends it away here for a while.", "hmFigure", true, null));
        wall.home.addView(wall.switchItem("One question a day", "In the morning about today or in the evening about tomorrow, a row asks the one thing that would settle most of what is open, such as work or home. Only when the answer matters; swiped away it is gone for the day.", "hmAsk", true, null));
        wall.home.addView(wall.switchItem("The last hour, large", "When something begins or you have to leave within the hour, the ring turns from the whole day into that hour, with the moment on top and the minutes left round it. Touch the ring for the day; the hour comes back after a minute.", "dlHour", true, null));
        wall.home.addView(wall.switchItem("What follows an event", "For twenty minutes after an event its row turns into what usually comes next: the app you mostly open then, the way home, a note, the next task.", "hmAfter", true, null));
        wall.home.addView(wall.switchItem("Seen rows shrink", "A row you have looked at a few times without doing anything about it (three, then as many as you usually take for that sort of row) shrinks to its name, and stands in full again when something about it changes. What is due and alerts never shrink.", "hmSmall", true, null));
        wall.home.addView(wall.switchItem("Room goes to what matters", "On now every row bids for the room by how near it is, how long someone waits and how often you use such rows: it gets its name, a line, or a line with what it says; the rest is named in one line at the foot, a tap brings it. It changes only as the home comes up or a row comes in. Off: every row stands there and the day scrolls.", "hmBid", true, new Runnable() { public void run() { if (MetroStart.self != null && MetroStart.self.homeView != null) MetroStart.self.homeView.refresh(true); } }));
        wall.home.addView(wall.switchItem("Found in three taps", "In the search bar, before you type: three or four words that split everything on the phone, such as \u201creach someone\u201d or \u201cget around\u201d. Each tap leaves a small part, and what you likely want stands there by name.", "sbHalves", true, null));
        wall.home.addView(wall.switchItem("Sliders with a memory", "Brightness and the volumes grow a soft notch where you usually stop, at each place its own; near one the finger is drawn in.", "ntOn", true, null));
        wall.home.addView(wall.switchItem("Early warning", "In the morning a row names the plan of today that most likely goes wrong and the small change that helps most, such as leaving ten minutes earlier. Nothing while all of them stand well.", "ewOn", true, null));
        wall.home.addView(wall.switchItem("Gestures sized to you", "How long a finger rests to hold, and how far a row is drawn to do something, follow your own taps and swipes: a hold after 0.3 to 0.65 seconds, a swipe from 36 to 72 dp. Off: the same for everyone.", "hdOwn", true, new Runnable() { public void run() { Hold.changed(); } }));
        wall.home.addView(wall.switchItem("The day fits the moment", "On foot the home shows the next three things, larger; winding down, what is left and tomorrow's first event; unlocked for a glance, one answer. It changes only while the screen is off; a tap on the line above brings back the whole day.", "hmShape", true, null));
        wall.home.addView(wall.switchItem("A pause in a loop", "Five short visits in a row to the same two or three feeds, chats or games: the next one opened here takes a second longer and says what usually ended such rounds.", "rutOn", true, null));
        wall.home.addView(wall.switchItem("What matters leads", "The home's figures put first what needs you now: what the phone is doing, alerts, then by the moment's own rules (the next event close, rain coming, chats waiting, a low cell) and by how often you open each row.", "hmRank", true, null));
        wall.home.addView(wall.switchItem("Moments on the timeline", "Just below NOW when they matter: a film recipe in good light, the week's photo assignment, golden hour, peaks in view, the skyline. A tap opens its page.", "hmMoments", true, null));
        wall.home.addView(wall.switchItem("Odds", "Each event you have to get to shows how likely you are to be there in time: the rest of the day played a thousand times, with your trips' own spread. A row warns under 85 %.", "odOn", true, null));
        wall.home.addView(wall.switchItem("How long things take", "Events that come again are timed: a call by when its app was last in front, an event at a place of its own by when you left. After three times the usual length is said, shown on the ring past the planned end, and used for free time, the way to the next event and the odds. Kept on the phone.", "evLen", true, null));
        wall.home.addView(wall.switchItem("Terminal below the ring", "All of a view\u2019s figures as rows, in place of the thread with the day. A tap on the bright view\u2019s name does the same.", "hmTerminal", false, null));
        wall.home.addView(wall.chipItem("Density", "How much the timeline packs in: compact closes it up, roomy spreads it out.", "hmDensity", 1, new int[]{0, 1, 2}, new String[]{"Compact", "Standard", "Roomy"}));
        wall.subhead(wall.notes, "Obsidian");
        wall.notes.addView(wall.switchItem("Phone notes in Obsidian", "Through Termux, into the vault's phone folder (Documents/obsidian-dashboard/phone): note, todo and buy in the dock, a brain dump as said and sorted, and its notes and to-dos. The vault syncs with GitHub after each change and each unlock; its open to-dos show under due, and OPS shows the sync.", "vtOn", true, null));
        final TextView vst = wall.text(Vault.statusLine(wall), 13, wall.onSurfaceVar, false);
        vst.setPadding(wall.px(16), wall.px(4), wall.px(16), wall.px(4));
        wall.notes.addView(vst);
        wall.onResumeHooks.add(new Runnable() { public void run() { vst.setText(Vault.statusLine(wall)); } });
        wall.notes.addView(wall.button("Sync the vault now", 1, new View.OnClickListener() { public void onClick(View v) {
            if (!Vault.on(wall)) { Metro.toast(wall, "Needs Termux, with TN-HUD allowed to run commands"); return; }
            Vault.syncAt = 0; Vault.sync(wall); Metro.toast(wall, "Syncing");
            vst.postDelayed(new Runnable() { public void run() { vst.setText(Vault.statusLine(wall)); } }, 8000);
        } }));
        wall.notes.addView(wall.switchItem("Rules in the vault", "Your \u201cwhen\u2026\u201d rules and the app rules as lines in phone/Rules.md. What you change there, on any computer, holds on the phone after the next sync, and the other way round. A line TN-HUD can't read is reported and changes nothing.", "rfOn", false, new Runnable() { public void run() {
            if (RulesFile.on(wall) && !Vault.on(wall)) { Metro.toast(wall, "Needs Termux, with TN-HUD allowed to run commands"); return; }
            RulesFile.sync(wall);
        } }));
        final TextView rst = wall.text(RulesFile.say(wall), 13, wall.onSurfaceVar, false); rst.setPadding(wall.px(16), wall.px(4), wall.px(16), wall.px(4)); wall.notes.addView(rst);
        wall.onResumeHooks.add(new Runnable() { public void run() { rst.setText(RulesFile.say(wall)); } });
        wall.subhead(wall.notes, "Screen time budgets");
        wall.notes.addView(wall.text("A daily budget for each kind of app, from the category each app declares to Android (messaging apps count as chat). Once one is 80 % used, the dock shows a screen row with what you used and a 30-minute focus, and the dial draws it as an arc inside the day ring.", 13, wall.onSurfaceVar, false));
        for (int bi = 0; bi < Budget.CATS.length; bi++)
            wall.notes.addView(wall.chipItem(Character.toUpperCase(Budget.CATS[bi].charAt(0)) + Budget.CATS[bi].substring(1), null, "bgCat_" + Budget.CATS[bi], Budget.DEF[bi],
                    new int[]{0, 30, 60, 120, 180}, new String[]{"Off", "30 min", "1 h", "2 h", "3 h"}));
        wall.home.addView(wall.button("Show the dial's gestures", 1, new View.OnClickListener() { public void onClick(View v) { HomeDial.showGuide(); wall.finish(); } }));
        wall.home.addView(wall.button("TN-HUD apps", 2, new View.OnClickListener() { public void onClick(View v) { wall.startActivity(new Intent(wall, AppsAct.class)); } }));
        wall.cm.addView(wall.chipItem("Map style", "Auto: the street map (the default): roads and named trails from OpenStreetMap, the lat/lon graticule when there are none to draw. Street: the same, always. Transit: rail, tram and subway lines with their stops. Blueprint: a latitude and longitude graticule with coordinates and a scale bar, nothing downloaded. All in one grey, behind start and behind the paths. (The lock screen has ridgelines; contour lines are gone.)", "mapStyle", 4, new int[]{4, 1, 2, 3}, new String[]{"Auto", "Street", "Transit", "Blueprint"}));
        wall.colour.addView(wall.switchItem("Accent from the music", "While something plays, the accent takes the album art's colour (lifted to read on black).", "msArtAcc", true, null));
        wall.colour.addView(wall.switchItem("Accent follows the situation", "Violet in quiet hours at home, amber while saving battery, red on a low battery, teal while you are in another time zone than home's.", "msSituAcc", true, null));
        wall.colour.addView(wall.switchItem("Colour layers", "Colour carries a second reading on what never moves: the clocks' outline is the sun's height (blue night, purple twilight, orange golden hour, cyan day), the date is today's calendar (green free, orange heavy), the lock screen's day name and the clock tile's temperature are the temperature, and the status bar's battery turns yellow when it won't last until your bedtime.", "lyOn", true, null));
        wall.colour.addView(wall.switchItem("Colours of your own day", "The ring and the thread take their colours from where you usually are at each hour: asleep, up at home, at work, out, home in the evening. A trip, days off and weeks at home shift them a little. Off: by the clock.", "lkHues", true, null));
        wall.colour.addView(wall.switchItem("Calm on a full day", "The fuller the rest of the day, the less colour on the home; only the next thing keeps its own. On a free day the times take their hour's colour.", "lkCalm", true, null));
        wall.colour.addView(wall.switchItem("Strength by the light", "While the home is in front its colours follow the light of the room: stronger in the sun, softer in the dark. The light sensor is off otherwise.", "lkGain", true, null));
        wall.colour.addView(wall.switchItem("The past as fine strokes", "The part of the ring that is over is drawn as fine strokes, dense where much was going on: apps opened, events, walks.", "dlGrain", true, null));
        wall.colour.addView(wall.switchItem("Taste, tried out", "One thing of the look at a time (space, strength, the thread's light) in two variants, the day's drawn by lot. The one you find things faster with stays, once ten days of each show a clear difference. Ask \u201ctaste\u201d.", "lkTaste", true, null));
        wall.colour.addView(wall.switchItem("Apps told apart", "When two apps with notifications at the same time have the same colour, the one known for less long takes another of the palette and keeps it.", "lkApart", true, null));
        wall.colour.addView(wall.switchItem("Music behind the lock", "While music plays, the faint field behind the lock is the figure sand would draw on a plate that sounds with it. It moves on every twenty seconds.", "lkSand", true, null));
        wall.colour.addView(wall.switchItem("Colours of today's photos", "From 17:00 the main colours of the photos you took today, moved to the nearest of the palette, tint the ring and the thread. Read on the phone.", "lkPhoto", true, null));
        wall.colour.addView(wall.switchItem("The charge as a coat", "While the phone charges, a pattern like a leopard's or a coral's grows faintly behind the lock, another each day, as far as the battery is full.", "lkCoat", true, null));
        wall.colour.addView(wall.switchItem("The film of the hour", "The ring's and the thread's colours are graded a little by the light outside, as if you loaded a film for it: portrait film while the sun is low, slide film in clear daylight, a soft one under cloud, tungsten at night. Ask \u201cwhich film\u201d.", "lkFilm", true, null));
        wall.colour.addView(wall.switchItem("Double exposure", "Behind the lock today's way over that of the same weekday a week ago, on days you have been out for more than a kilometre and a half. In place of the ridgelines.", "lkDouble", true, null));
        wall.colour.addView(wall.switchItem("The moon by the date", "On the lock, the lit edge of the moon as one thin curve, tilted as it stands in your sky; dimmer while it is below the horizon.", "lkMoon", true, null));
        wall.colour.addView(wall.switchItem("Sky tint", "The accent follows the real sky: pink at dawn, teal in the morning, cyan at midday, amber in the golden hour, blue at dusk, violet at night, and grey under a thick overcast. It is mixed into your accent; the album's colour and a low battery's red still win.", "skyTintOn", true, null));
        wall.colour.addView(wall.switchItem("Day / night cycle", "The accent follows the sun: cyan by day with a softer glow, your accent's brighter night colour after dark (cyan turns magenta), blended through dusk and dawn.", "msCycle", true, null));
        wall.cards.addView(wall.switchItem("Notification cards", "New notifications drop in at the top of start as cards: tap opens, swipe up collects, swipe sideways clears.", "msShards", true, null));
        wall.cards.addView(wall.switchItem("Cards replace pop-ups", "While Android's own pop-ups are off (adb: settings put global heads_up_notifications_enabled 0), the TN-HUD pull-down service shows each notification that would have popped up as a card over any app, with quick replies on messages. Needs TN-HUD Link 6.", "popShards", true, null));
        wall.sbar.addView(wall.switchItem("HUD status bar", "TN-HUD's own status bar over One UI's, in the home's plain words: how many notifications, what the moment is about, call / DND / ringer / VPN, the network and the battery. Takes no touches; hides while an app is fullscreen. Needs the TN-HUD pull-down service.", "sbOn", true, null));
        wall.sbar.addView(wall.switchItem("Status bar: live slot", "Between the count and the flags: a running timer, the next turn, the next bus at your stop, your walk, an event within 30 minutes, or your headphones\u2019 battery.", "sbLive", true, null));
        wall.now.addView(wall.switchItem("Situation first", "While something is happening (the next turn, a running timer, your walk or run, driving, a meeting), it is the situation the moments go by: quiet hours wait, and its moment opens what is going on. Same rules as the situational lock screen.", "msSitu", true, null));
        wall.now.addView(wall.switchItem("Learn what you open", "TN-HUD counts which apps and moments you open at which time, place and with which devices, to rank the moments and fill the app list\u2019s \u201cfor now\u201d row. Kept on the phone.", "msMorph", true, null));
        wall.now.addView(wall.switchItem("Morning briefing", "After the first unlock of the day, when it is before noon, for 90 minutes or until tapped: the day's temperature range, the first event, when to leave and the messages that came in overnight.", "dyBrief", true, null));
        wall.now.addView(wall.switchItem("Evening shutdown", "At home from 20:30 until tapped: tomorrow's first event, the to-dos still open, whether an alarm is set and the battery.", "dyShut", true, null));
        swc.addView(wall.switchItem("Switcher pairs", "Two open apps you hop between six times a day become one more row that opens them side by side.", "swPairs", true, null));
        wall.phone.addView(wall.switchItem("TN-HUD as the phone app", "Dialler (keypad with contact suggestions, recent calls, contacts) and the full call screen on the thread: pull the light up to answer or down to decline, mute, speaker / Bluetooth, keypad, hold, add, proximity screen-off. Spam and scam blocking stays with Samsung's Phone (it keeps the call-screening role, so calls it blocks never reach TN-HUD; set its spam protection to block rather than only label). Call recording and Bixby text call stay with Samsung's Phone. Off: Android asks which app; pick Phone to go back.", "tnDialer", false,
                new Runnable() { public void run() {
                    if (wall.sp.getBoolean("tnDialer", false) && !DialerAct.isDefault(wall)) {
                        try { wall.startActivityForResult(DialerAct.roleIntent(wall), 44); } catch (Throwable ignored) { }
                    }
                    else if (!wall.sp.getBoolean("tnDialer", false) && DialerAct.isDefault(wall)) {
                        try {
                            wall.startActivity(new Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS"));
                        } catch (Throwable t) {
                            try { wall.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); } catch (Throwable ignored) { }
                        }
                    }
                } }));
        wall.phone.addView(wall.chipItem("Numbers you keep refusing", "A number not in your contacts that you declined or cut short three times or more, and never called or talked to: labelled on the call screen, silenced before the phone rings, or declined. It stays in the call log. Works while TN-HUD is the phone app, beside Samsung's own spam protection.", "spamDo", Screening.SILENCE, new int[]{0, 1, 2}, new String[]{"Label", "Silence", "Decline"}));
        wall.phone.addView(wall.button("Blocked numbers", 1, new View.OnClickListener() { public void onClick(View v) { Blocked.list(wall); } }));
        wall.cards.addView(wall.switchItem("Cards over fullscreen apps", "As Android's own pop-ups. Off: games and videos that hide the status bar aren't interrupted, but for calls and alarms.", "popFull", true, null));
        wall.secu.addView(wall.switchItem("Privacy alerts", "A subtle dot in the status bar while any app has the camera or the microphone open.", "msNetwatch", true, null));
        wall.secu.addView(wall.switchItem("Security checks in Termux", "Every six hours, when Termux allows TN-HUD to run commands: new devices on your Wi-Fi (nmap), the VPN leaking through your own provider, a pinned site signed by another issuer (openssl), and files that start things in Termux changing (sha256sum). Alerts reach the security row. Install the tools with \"$ sectools\".", "gdTermux", true, null));
        wall.secu.addView(wall.body("Also flagged without a switch: a known Wi-Fi name with weaker security than before, an app that gained camera, microphone, location, contacts, SMS, call log, photos or sensors (for three days), apps that can read the screen or every notification or act as device admin (until marked as known), and a USB file-transfer connection."));
        LinearLayout sr0 = wall.row();
        sr0.addView(wall.button("Background jobs", 1, new View.OnClickListener() { public void onClick(View v) {
            final boolean ex = Jobs.exempt(wall);
            java.util.ArrayList<String> L = Jobs.lines(wall);
            if (!ex) L.add("Exempt TN-HUD from battery optimisation");
            final int ask = ex ? -1 : L.size() - 1;
            wall.glass().list("Background jobs", "SECURITY", L.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { if (w == ask) Jobs.askExempt(wall); } }).show();
        } }));
        wall.secu.addView(sr0);
        LinearLayout sr1 = wall.row();
        sr1.addView(wall.button("Access audit", 1, new View.OnClickListener() { public void onClick(View v) { Guard.audit(wall); } }));
        sr1.addView(wall.button("Breached password check", 2, new View.OnClickListener() { public void onClick(View v) { Guard.pwned(wall); } }));
        wall.secu.addView(sr1);
        LinearLayout sr2 = wall.row();
        sr2.addView(wall.button("Run Termux checks now", 2, new View.OnClickListener() { public void onClick(View v) {
            if (!Termux.installed(wall) || !Termux.allowed(wall)) { Metro.toast(wall, "Needs Termux, and TN-HUD allowed to run commands"); return; }
            wall.sp.edit().putLong("gdTxAt", 0).apply();
            Bg.thread(new Runnable() { public void run() { Guard.termux(wall.getApplicationContext()); } }, "tnhud-guard-now").start();
            Metro.toast(wall, "Running: alerts reach the security row");
        } }));
        sr2.addView(wall.button("Install the tools", 2, new View.OnClickListener() { public void onClick(View v) {
            try { Termux.session(wall, Guard.TOOLS); } catch (Throwable t) { Metro.toast(wall, "Termux refused: allow-external-apps"); }
        } }));
        wall.secu.addView(sr2);
        wall.cards.addView(wall.switchItem("Notification feed", "Notifications in the panel: swipe right to open, left to dismiss.", "msFixer", true, null));
        wall.cards.addView(wall.switchItem("Gig lines", "With the fixer feed and the on-device model on, each card gets a one-line gig in the feed's netrunner voice (\u201ccourier run, package inbound, 14:00 drop\u201d), its facts kept. Secret and lock-hidden notifications are never read.", "askGigs", true, null));
        wall.phone.addView(wall.switchItem("Call screen on the thread", "Incoming calls of another phone app full screen, as a row of the thread: pull the light up to answer, down to decline. Asks for phone, call log and answer-calls access; needs the TN-HUD pull-down service.", "hcOn", false,
                new Runnable() { public void run() { if (wall.sp.getBoolean("hcOn", false)) wall.requestPermissions(new String[]{"android.permission.READ_PHONE_STATE", "android.permission.READ_CALL_LOG", "android.permission.ANSWER_PHONE_CALLS", "android.permission.READ_CONTACTS"}, 9); } }));
    }

    void pagerCard() {
        // ---- the pager buzz: who is on it (tap for their dossier), and adding someone
        wall.phone.addView(wall.text("Pager buzz", 16, wall.onSurface, true));
        wall.phone.addView(wall.body("Chosen people's messages and calls also buzz in their own pattern (their initial in Morse, a heartbeat, knocks), after the phone's own buzz. Never in silent mode or with Do Not Disturb on. Set it in a person's dossier: search for them, or add someone here."));
        final LinearLayout pgList = new LinearLayout(wall);
        pgList.setOrientation(LinearLayout.VERTICAL);
        wall.phone.addView(pgList);
        final Runnable pgRefresh = new Runnable() { public void run() {
            pgList.removeAllViews();
            for (final People.Person p : People.pager(wall)) {
                TextView r = wall.text(p.name + "  \u00b7  " + People.PATTERNS[Math.max(0, Math.min(People.PATTERNS.length - 1, p.pattern))], 15, wall.onSurface, false);
                r.setPadding(0, wall.px(10), 0, wall.px(10));
                r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    People.open(wall, android.provider.ContactsContract.Contacts.getLookupUri(0, p.key));
                } });
                pgList.addView(r);
            }
        } };
        wall.onResumeHooks.add(pgRefresh);
        pgRefresh.run();
        wall.phone.addView(wall.button("Add someone\u2026", 1, new View.OnClickListener() { public void onClick(View v) {
            try { wall.startActivityForResult(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.Contacts.CONTENT_URI), wall.RC_PAGER); } catch (Throwable ignored) { }
        } }));
        wall.motion.addView(wall.switchItem("Reduce motion", "No sliding rows, pages or tilt; now's changes fade instead of moving. Also on whenever Android's animations are removed (Accessibility).", "msCalm", false,
                new Runnable() { public void run() { Metro.calm(wall); } }));
        wall.motion.addView(wall.switchItem("Motion", "Everything comes out of the day's thread and goes back to it: the thread runs down as a page opens, what hangs on it slides out and settles, a tap plucks it, a line runs under an app as it opens. The nearer the next event, the wider the thread parts beside it. The lock does the same as it wakes. Never with reduce motion.", "fxMotion", true, null));
        wall.motion.addView(wall.switchItem("Morning boot", "The first unlock of the day opens start behind a second and a half of boot lines with the day's numbers: sleep, alarm, battery, weather, messages, the first event. A tap skips it; never with reduce motion.", "msBoot", true, null));
        wall.feel.addView(wall.switchItem("Haptics", "A light tick when you press a tile or row, a firmer one on a pull to refresh.", "msHaptics", true, null));
        wall.feel.addView(wall.switchItem("Sounds", "Short sounds of glass, wood and air, all in the ringtones' key; pick one per event below, or turn single ones off. Quiet in silent and vibrate mode.", "msSound", false, null));
        String[] sndHelp = {"A tile, row or button press.", "A pull to refresh at the top of start.", "The sys sheet, actions, diagnostics or replay opening."};
        for (int e = 0; e < MetroFx.EVENTS.length; e++)             // each event: its own sound or off; picking one plays it
            wall.feel.addView(wall.pickItem("Sound: " + MetroFx.EVENTS[e].toLowerCase(Locale.getDefault()) + " \u00b7 " + sndHelp[e], "msSnd" + e, MetroFx.DEFAULTS[e], MetroFx.SOUNDS));
        wall.feel.addView(wall.switchItem("Motion sounds", "With Sounds on: sounds made for the home's animations and keys, each as long as what it goes with. A finger landing on the home or the lock is barely there, and unlocking steps up two tones. The player's keys clunk like a tape deck's, seeking ticks for each segment of tape, a view switch rises with the wipe, an alert pings as its ring spreads, waking rises past its note and settles like the hand, the terminal folds and unfolds, its rows type in, and a new track's tape counts up.", "msSndMotion", true, null));
        wall.feel.addView(wall.button("Hear the motion sounds", 1, new View.OnClickListener() { public void onClick(View v) {
            wall.glass().list("Motion sounds", "HAPTICS & SOUNDS", MetroFx.CUES, -1, new Glass.Pick() { public void on(int w) { MetroFx.previewCue(wall, w); } }).show();
        } }));
        wall.feel.addView(wall.button("Tone Studio: ringtones, messages, alarm", 1, new View.OnClickListener() { public void onClick(View v) {
            ToneStudio.open(wall);
        } }));
        if (wall.sndPreview == null) {
            wall.sndPreview = new SharedPreferences.OnSharedPreferenceChangeListener() {
                public void onSharedPreferenceChanged(SharedPreferences p, String k) {
                    if (k != null && k.matches("msSnd\\d+")) MetroFx.play(wall, p.getInt(k, 0));
                }
            };
            wall.sp.registerOnSharedPreferenceChangeListener(wall.sndPreview);
        }
    }

    void homeAppCard() {
        LinearLayout cln = wall.card("Home app", "Use the HUD as your home app: it owns the touches (no icons in the way), a swipe up from the shortcuts under it brings the apps, by their letters, long-press for the menu. The lock screen stays the live wallpaper, so keep TN-HUD set as wallpaper too.");
        final TextView lnState = wall.text("", 14, wall.onSurfaceVar, true);
        cln.addView(lnState);
        wall.onResumeHooks.add(new Runnable() { public void run() {
            Intent hi = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            android.content.pm.ResolveInfo ri = wall.getPackageManager().resolveActivity(hi, 0);
            boolean ours = ri != null && ri.activityInfo != null && wall.getPackageName().equals(ri.activityInfo.packageName);
            lnState.setText(ours ? "\u2713 TN-HUD is your home app" : "Not the home app");
            lnState.setTextColor(ours ? wall.primary : wall.onSurfaceVar);
        } });
        LinearLayout rln = wall.row();
        rln.addView(wall.button("Choose home app", 1, new View.OnClickListener() { public void onClick(View v) {
            try { wall.startActivity(new Intent(android.provider.Settings.ACTION_HOME_SETTINGS)); }
            catch (Exception e) { try { wall.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); } catch (Exception ignored) { } }
        } }));
        cln.addView(rln);
    }

    void panelCard() {
        // ---- pull-down, quick toggles, tiles
        LinearLayout csh = wall.card("Panel everywhere", "The HUD panel (notifications, toggles, media) over any app, and quick toggles that really switch.");
        final TextView shState = wall.text("", 14, wall.onSurfaceVar, false);
        shState.setPadding(0, wall.px(4), 0, wall.px(4));
        csh.addView(shState);
        LinearLayout rsh = wall.row();
        rsh.addView(wall.button("Accessibility settings", 1, new View.OnClickListener() { public void onClick(View v) {
            try { wall.startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception ignored) { }
        } }));
        csh.addView(rsh);
        csh.addView(wall.switchItem("Status bar tap", "Tap the status bar in any app to open the HUD panel; swiping down still opens One UI's shade. Needs \u201cTN-HUD pull-down\u201d switched on in accessibility settings.", "shOn", true, null));
        csh.addView(wall.chipItem("Panel size", "One panel, sliding in from the left: the clock and battery, SYS (the readouts, folded to a line until you open it), quick actions and your notifications, on the home and over any app. Pull it from the status bar; on the home, swipe right or hold the prompt line. Wide leaves a strip of the screen to tap closed; full covers it.", "msSysSize", 1, new int[]{0, 1, 2}, new String[]{"Half", "Wide", "Full"}));
        csh.addView(wall.chipItem("Tap area", "Part of the status bar that opens the HUD panel.", "shEdge", 0, new int[]{0, 1, 2}, new String[]{"Left half", "Whole top", "Right half"}));
        csh.addView(wall.switchItem("Show the tap area", "Tints it cyan, to check where it sits.", "shShow", false, null));
        csh.addView(wall.switchItem("Thread over apps", "A hair of the thread at the right edge of every app. Tap or pull it: what fits the screen (a time, an address, a code, an answer) and your last apps; slide along and let go to pick. The screen is read once for each pull, on the phone, never by itself, and not in password or banking apps.", "otOn", true, null));
        wall.divider(csh);
        final TextView wsState = wall.text("", 14, wall.onSurfaceVar, false);
        wsState.setPadding(0, wall.px(8), 0, wall.px(4));
        csh.addView(wsState);
        LinearLayout rws = wall.row();
        rws.addView(wall.button("Allow changing settings", 1, new View.OnClickListener() { public void onClick(View v) {
            try { wall.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + wall.getPackageName()))); } catch (Exception ignored) { }
        } }));
        csh.addView(rws);
        final TextView ssState = wall.text("", 14, wall.onSurfaceVar, false);
        ssState.setPadding(0, wall.px(8), 0, wall.px(4));
        csh.addView(ssState);
        TextView adb = wall.text(Toggles.ADB_GRANT, 12, wall.onSurface, false);
        adb.setTypeface(MetroShade.mono(wall));
        adb.setTextIsSelectable(true);
        csh.addView(adb);
        LinearLayout rss = wall.row();
        rss.addView(wall.button("Copy adb command", 2, new View.OnClickListener() { public void onClick(View v) {
            try {
                ((android.content.ClipboardManager) wall.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("adb", Toggles.ADB_GRANT));
                Metro.toast(wall, "Copied");
            } catch (Throwable ignored) { }
        } }));
        csh.addView(rss);
        wall.divider(csh);
        TextView tiles = wall.text("Quick settings tiles: open Android's quick settings, tap the edit (pencil) button and drag in \u201cHUD panel\u201d and \u201cHUD launcher\u201d.", 14, wall.onSurfaceVar, false);
        tiles.setPadding(0, wall.px(8), 0, wall.px(8));
        csh.addView(tiles);
        wall.onResumeHooks.add(new Runnable() { public void run() {
            boolean on = ShadeService.instance != null;
            shState.setText(on ? "\u2713 TN-HUD pull-down is on" : "TN-HUD pull-down is off (accessibility settings \u203A installed apps). On Android 13+, a sideloaded app may first need App info \u203A \u22EE \u203A Allow restricted settings.");
            shState.setTextColor(on ? wall.primary : wall.onSurfaceVar);
            boolean w = Toggles.canWrite(wall), sc = Toggles.canSecure(wall);
            wsState.setText((w ? "\u2713 " : "") + "Auto-rotate, adaptive brightness and the brightness slider" + (w ? " are on." : " need \u201cModify system settings\u201d."));
            wsState.setTextColor(w ? wall.primary : wall.onSurfaceVar);
            ssState.setText((sc ? "\u2713 Battery saver and location toggles are on." : "Battery saver and location need a one-time grant from a computer (USB debugging on):"));
            ssState.setTextColor(sc ? wall.primary : wall.onSurfaceVar);
        } });
    }

    void gesturesCard() {
        // ---- gestures
        LinearLayout cgs = wall.card("Gestures", "Swipes down from the top of start, a swipe up from the shortcuts at its foot, and home pressed on start. Notifications and quick settings open Android's own panels where the phone allows it.");
        cgs.addView(wall.text("NFC scenes", 16, wall.onSurface, true));
        cgs.addView(wall.body("Write a cheap NFC sticker and touch it to run a scene. Bedside: Do Not Disturb until the alarm, night mode and the alarm check (touch again in the morning to undo). Front door: what you usually carry that isn't with you, when to leave, open to-dos. Desk: 90 minutes of focus and the work tab (touch again to end). Search \u201cscene bed\u201d runs one without a tag."));
        for (int sc = 0; sc < Scenes.NAMES.length; sc++) {
            final String scn = Scenes.NAMES[sc];
            cgs.addView(wall.button("Write " + Scenes.TITLES[sc].toLowerCase(Locale.getDefault()) + " tag", 1, new View.OnClickListener() { public void onClick(View v) {
                wall.startActivity(new Intent(wall, Scenes.Write.class).putExtra("scene", scn));
            } }));
        }
        cgs.addView(wall.button("Write a tag for a page or action", 1, new View.OnClickListener() { public void onClick(View v) {   // any registry entry (Actions)
            pickAction("Which page or action?", new Glass.Pick() { public void on(int k) {
                wall.startActivity(new Intent(wall, Scenes.Write.class).putExtra("act", Actions.ALL[k].id)); } });
        } }));
        for (int gi = 0; gi < Gestures.KEYS.length; gi++) cgs.addView(gestureItem(gi));
    }

    void lockPage(FrameLayout host) {
        // ================================================================ lock
        wall.page(host, "Lock screen", "Space weather, sky events and tiles");
        LinearLayout cl = wall.card("Lock screen", "Aurora verdict, Kp trace, solar wind, X-ray flares and NOAA scales; ISS, Tiangong and Starlink-train passes; twilight, darkness, meteors, moon; time scales. Sky events need a city or live location (Places & weather).");
        cl.addView(wall.switchItem("Ridgeline map", "The terrain around you as stacked elevation profiles in the lower third, like a horizon, with a dot on your row, so the clock stays on plain black. Elevation tiles from the AWS open data set (fetched once per area). A flat place keeps the day's signature.", "lkTopo", true, null));
        cl.addView(wall.switchItem("The day's signature", "A faint flow field behind the lock screen, new every day and growing through it: the steps so far set its strands, the day's events how wild it turns, the wind its drift, the temperature its warmth.", "lkSignature", true, null));
        wall.divider(cl);
        final TextView dataStatus = wall.text("", 14, wall.onSurfaceVar, false);
        dataStatus.setPadding(0, wall.px(8), 0, wall.px(4));
        cl.addView(dataStatus);
        wall.onResumeHooks.add(new Runnable() { public void run() { dataStatus.setText(wall.onPhone.dataStatusText()); } });

        LinearLayout ct = wall.card("Layout", "The lock screen shows the one home beside the same thread, in the view the home is in (a sideways swipe steps the view for two minutes). A tap on a row shows its detail here, or opens it after the unlock.");
        final LinearLayout mBox = ct;
        mBox.addView(wall.switchItem("Lyrics", "Under the playing track: the line being sung, typing itself out, and the next one, from LRCLIB (the track's title, artist, album and length are sent once per track).", "lkLyrics", true, null));
        mBox.addView(wall.switchItem("What to wear", "Mornings, the weather beside the clock says what to wear for the rest of your day (the coldest it gets with the wind, rain and from when).", "lkWear", true, null));
        mBox.addView(wall.binItem());
        mBox.addView(wall.switchItem("Hike summary", "After a hike (3 km or 100 m climbed today) the status line shows the day's distance, climb and time.", "lkHike", true, null));
        mBox.addView(wall.chipItem("Keep the lock screen on", "One UI turns an untouched lock screen off after about 10 s, whatever the screen timeout is. With the TN-HUD pull-down service on, TN-HUD keeps it on this long after it wakes, and again after each touch.", "lkAwake", 30, new int[]{0, 15, 30, 60}, new String[]{"System", "15 s", "30 s", "60 s"}));
        mBox.addView(wall.switchItem("Names on the lock", "Off: the chats row on the lock screen says only which apps have messages waiting and how many, not who wrote or what. The home itself still shows them after the unlock.", "lkNames", false, null));
        mBox.addView(wall.text("What the phone is doing (navigating, a timer, at a stop, walking or running, a track playing) takes the dial's centre and ring and leads the rows. A track's row has previous, play and next, which work without unlocking, and dragging the ring round the dial seeks. A notification that just came in types itself into the first row; hold it to mute the app, snooze it or mark it read.", 13, wall.onSurfaceVar, false));
        mBox.addView(wall.switchItem("Raise to peek", "Picking the phone up types the newest notification into the first row again for five seconds.", "lkPeek", true, null));
        mBox.addView(wall.switchItem("Privacy mask on lock", "Keeps the home-like lock dial, corner chips and side boxes while masking event titles and messages until unlocked.", "lkPrivate", false, null));
        mBox.addView(wall.switchItem("Compact lock notifications", "Shows notification counts on the lock screen instead of full message previews.", "lkCompactNotes", true, null));
        mBox.addView(wall.switchItem("Touch the lock screen", "Needs the TN-HUD pull-down service (Permissions): a transparent layer over the lock screen takes taps, swipes and holds on the dial, the rows and the music keys; the rest of the lock screen works as before.", "lkTouch", true, null));
        wall.subhead(mBox, "Situations");
        mBox.addView(wall.switchItem("Lead with the likely reason", "The lock puts first what you most likely picked the phone up for: who wrote, the departures at a stop, the first event in the morning. Learnt from the first app you open after unlocking.", "lkLead", true, null));
        mBox.addView(wall.switchItem("Situational lock", "The lock screen becomes what the phone is doing: navigating (the next turn, full screen), driving (a car's Bluetooth: the track and the next event, no message text), listening on headphones (three huge bands for previous, play / pause and next, drag for volume), a meeting on now (its time left), late at home (a quiet clock and the one message that matters), and a dim, muted slate at night elsewhere. Nothing changes the ringer by itself.", "lkSitu", true, null));
        mBox.addView(wall.multiItem("Situations", "Which moments change the lock screen.", new String[]{"Timer: big countdown", "At a stop: departures (EFA / Entur)", "Walking or running", "Listening: transport bands", "Late at home: ambient", "Night (23\u201306): dim, muted"}, new String[]{"lkSituTimer", "lkSituTransit", "lkSituMove", "lkSituListen", "lkSituAmbient", "lkSituNight"}, null, null));
        wall.subhead(mBox, "If it is lost");
        mBox.addView(wall.switchItem("Failed unlocks", "Counts failed PIN, pattern or password attempts (not fingerprint or face misses) and shows them on the lock screen, then once on start after you unlock. Needs TN-HUD as a device admin with the login-watch policy only; while it is active Android won't uninstall TN-HUD until you turn it off here.", "lkBreach", false,
                new Runnable() { public void run() {
                    boolean on = wall.sp.getBoolean("lkBreach", false), act = BreachAdmin.active(wall);
                    if (on && !act) {
                        try { wall.startActivity(new android.content.Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                                .putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, BreachAdmin.name(wall))
                                .putExtra(android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Failed unlocks: TN-HUD counts failed unlock attempts. It can't see or change your PIN, and does nothing else.")); }
                        catch (Throwable ignored) { }
                    } else if (!on && act) {
                        try { ((android.app.admin.DevicePolicyManager) wall.getSystemService(wall.DEVICE_POLICY_SERVICE)).removeActiveAdmin(BreachAdmin.name(wall)); } catch (Throwable ignored) { }
                        wall.sp.edit().remove("brN").remove("brPendN").apply();
                    }
                } }));
        mBox.addView(wall.text("Owner card: hold the status line above the lock tiles to show it; any tap closes it.", 13, wall.onSurfaceVar, false));
        String[][] owner = {{"lkOwnerName", "Owner name"}, {"lkOwnerIce", "Emergency contact (name and number)"}, {"lkOwnerNote", "If found (e.g. reward, email)"}};
        for (final String[] of : owner) {
            final EditText oe = wall.outlinedField(mBox, of[1], wall.sp.getString(of[0], ""));
            oe.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence a, int b, int c2, int d) { }
                public void onTextChanged(CharSequence a, int b, int c2, int d) { }
                public void afterTextChanged(android.text.Editable e) { wall.sp.edit().putString(of[0], e.toString().trim()).apply(); }
            });
        }
    }

    void saverPage(FrameLayout host) {
        // ================================================================ screen saver
        wall.page(host, "Screen saver", "A nightstand at night, a desk deck by day, while charging");
        LinearLayout c4b = wall.card("TN-HUD screen saver", "While charging: at night (from two hours before your bedtime, or in a dark room) a dim, muted slate clock with the alarm, sleep, tomorrow and charging; by day the weather, what's next, notifications, music, today and the phone. The hills' skyline sits faintly behind, and the face shifts a little each minute against burn-in. Tap to brighten (then tap a notification or the music keys); swipe up to leave.");
        LinearLayout r4b = wall.row();
        r4b.addView(wall.button("Screen saver settings", 1, new View.OnClickListener() { public void onClick(View v) {
            try { wall.startActivity(new Intent(android.provider.Settings.ACTION_DREAM_SETTINGS)); }
            catch (Exception e) { try { wall.startActivity(new Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS)); } catch (Exception ignored) { } }
        } }));
        c4b.addView(r4b);
        c4b.addView(wall.body("Then pick \u201cTN-HUD\u201d. Samsung: Settings \u203a Display \u203a Screen saver."));
        c4b.addView(wall.chipItem("Face", "Life: Conway's Game of Life where every notification drops a glider in its app's colour; tap to drop one yourself. Paths: Dijkstra, A* and greedy search racing over your own streets from home to a corner (tap for another). Plant: it grows through the night until the alarm, its crown the shape of the day before. Circles: one of your walks drawn by circles turning on circles; tap for another. Movement: the wheels of a mechanical watch, on time, its spring as tight as the battery is full; tap for a tourbillon. \u201cLife by day\u201d keeps the nightstand at night and in a dark room.", "dsFaceMode", 0, new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8}, new String[]{"Nightstand & desk", "Life by day", "Life", "Paths by day", "Paths", "Plant by night", "Plant", "Circles", "Movement"}));
        wall.divider(c4b);
        c4b.addView(wall.multiItem("Night", "What the nightstand shows.", new String[]{"Alarm and the sleep you'd get", "Sleep debt this week", "Tomorrow: first event, leave-by, frost", "Charging: time to full, watts, heat", "Quiet: Do Not Disturb, missed calls, messages to answer (names only)"},
                new String[]{"dsAlarm", "dsDebt", "dsTomorrow", "dsCharge", "dsQuiet"}, null, null));
        c4b.addView(wall.multiItem("Morning", "Before and for the alarm.", new String[]{"Wake light: the screen brightens warm over the 15 minutes before the alarm", "Don't forget: to-dos tied to a place and what you carry", "Sunday night: the week's sleep as a chart"},
                new String[]{"dsSunrise", "dsForget", "dsWeek"}, null, null));
        c4b.addView(wall.multiItem("Sky at night", "Shown only when there is something to see.", new String[]{"Moon over the hills", "Aurora chance", "ISS passes", "Voyager 1's distance"},
                new String[]{"dsMoon", "dsAurora", "dsIss", "dsVoyager"}, new boolean[]{true, false, false, false}, null));
        c4b.addView(wall.multiItem("Day", "What the desk deck shows.", new String[]{"Weather, rain and a dry window", "Next event and when to leave", "The newest notifications (lock-screen privacy)", "Music and its keys", "Today: steps, walked, screen time, unlocks", "Phone: charge, battery cycles and capacity, earbuds", "Waiting: parcels, renewals, tickets"},
                new String[]{"dsWeather", "dsNext", "dsFeed", "dsMedia", "dsToday", "dsPhone", "dsWaiting"}, null, null));
        c4b.addView(wall.multiItem("Look", "Behind the face, and at night.", new String[]{"The hills' skyline behind", "Muted slate at night", "Black when face down or in a pocket"},
                new String[]{"dsSkyline", "dsRed", "dsPocket"}, null, null));
    }

    /** launcher gesture row: name, current action; tap to pick an action (and an app for "Open an app…") */
    View gestureItem(final int gi) {
        final String g = Gestures.KEYS[gi];
        LinearLayout r = new LinearLayout(wall);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setMinimumHeight(wall.px(56));
        r.setPadding(0, wall.px(8), 0, wall.px(8));
        r.addView(wall.text(Gestures.NAMES[gi], 16, wall.onSurface, false));
        final TextView v = wall.text("", 14, wall.primary, false);
        r.addView(v);
        if (Gestures.HINTS[gi] != null) r.addView(wall.text(Gestures.HINTS[gi], 12, wall.onSurfaceVar, false));
        final Runnable paint = new Runnable() { public void run() {
            int a = Gestures.get(wall.sp, g);
            String s = Gestures.ACTION_NAMES[a];
            if (a == Gestures.OPEN_APP) {
                String k = Gestures.app(wall.sp, g);
                s = "Open " + (k == null ? "(no app chosen)" : wall.appLabel(k.substring(0, k.indexOf('/') > 0 ? k.indexOf('/') : k.length()), k));
            } else if (a == Gestures.TN_ACTION) {
                Actions.A x = Actions.get(Gestures.app(wall.sp, g));
                s = x == null ? "(nothing chosen)" : x.title;
            }
            v.setText(s);
        } };
        paint.run();
        r.setBackground(wall.ripple(new ColorDrawable(Color.TRANSPARENT), 8, wall.onSurface));
        r.setClickable(true);
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
            wall.glass().list(Gestures.NAMES[gi], Gestures.ACTION_NAMES, Gestures.get(wall.sp, g), new Glass.Pick() {
                public void on(int w) {
                    if (w == Gestures.OPEN_APP) pickGestureApp("lg_" + g, paint);
                    else if (w == Gestures.TN_ACTION) pickAction("Run which?", new Glass.Pick() { public void on(int k) {
                        wall.sp.edit().putInt("lg_" + g, Gestures.TN_ACTION).putString("lg_" + g + "_app", Actions.ALL[k].id).apply(); paint.run(); } });
                    else { wall.sp.edit().putInt("lg_" + g, w).apply(); paint.run(); }
                }
            }).show();
        } });
        return r;
    }

    /** a pick from the registry (Actions): w is its index in Actions.ALL */
    void pickAction(String title, Glass.Pick p) {
        String[] names = new String[Actions.ALL.length];
        for (int i = 0; i < names.length; i++) names[i] = Actions.ALL[i].title;
        wall.glass().list(title, names, -1, p).show();
    }

    void pickGestureApp(final String key, final Runnable done) {
        android.content.pm.LauncherApps la = (android.content.pm.LauncherApps) wall.getSystemService(Context.LAUNCHER_APPS_SERVICE);
        android.os.UserManager um = (android.os.UserManager) wall.getSystemService(Context.USER_SERVICE);
        android.os.UserHandle me = android.os.Process.myUserHandle();
        final ArrayList<String[]> items = new ArrayList<String[]>();
        for (android.content.pm.LauncherActivityInfo i : la.getActivityList(null, me))
            items.add(new String[]{i.getComponentName().flattenToShortString() + "#" + um.getSerialNumberForUser(me), String.valueOf(i.getLabel())});
        java.util.Collections.sort(items, new java.util.Comparator<String[]>() { public int compare(String[] a, String[] b) { return a[1].compareToIgnoreCase(b[1]); } });
        String[] names = new String[items.size()];
        for (int i = 0; i < names.length; i++) names[i] = items.get(i)[1];
        wall.glass().list("Open which app?", names, -1, new Glass.Pick() {
            public void on(int w) {
                wall.sp.edit().putInt(key, Gestures.OPEN_APP).putString(key + "_app", items.get(w)[0]).apply();
                done.run();
            }
        }).show();
    }
}
