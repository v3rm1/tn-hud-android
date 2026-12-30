package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Locale;

/**
 * The settings' cards for the phone and TN-HUD itself: Ask, what it learnt, One UI's parts, alerts, permissions, the keyboard,
 * scripts, the PC, updates, backup, diagnostics and about.
 */
final class SettingsPhone {
    private final SetWallpaper wall;
    SettingsPhone(SetWallpaper wall) { this.wall = wall; }

    void takeoverCard() {
        // ---- One UI takeovers through Shizuku (shell rights, no root)
        LinearLayout tk = wall.card("One UI takeovers", "With Shizuku running, TN-HUD switches parts of One UI off so its own take over: the status bar's icons and clock, the pull-down shade and quick settings (TN-HUD's panel opens from the whole status bar instead), notification pop-ups and the recents screen. They are set again after every restart once Shizuku is up, and \u201cGive everything back\u201d (or turning a switch off) returns them at once. With Shizuku the app switcher really closes apps, and data, airplane mode and NFC switch directly.");
        final TextView tkState = wall.text("", 14, wall.onSurfaceVar, false);
        tkState.setPadding(0, wall.px(4), 0, wall.px(8));
        tk.addView(tkState);
        final Runnable tkRefresh = new Runnable() { public void run() {
            tkState.setText(!Priv.available() ? "Shizuku: not running \u00b7 start it in the Shizuku app (wireless debugging), then come back"
                    : !Priv.granted() ? "Shizuku: running \u00b7 TN-HUD isn't allowed yet" : "Shizuku: ready \u00b7 shell access granted");
        } };
        wall.onResumeHooks.add(tkRefresh);
        tkRefresh.run();
        tk.addView(wall.button("Allow TN-HUD in Shizuku", 1, new View.OnClickListener() { public void onClick(View v) {
            if (!Priv.available()) { try { wall.startActivity(wall.getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api")); } catch (Throwable ignored) { } return; }
            Priv.request();
            v.postDelayed(tkRefresh, 1500);
        } }));
        tk.addView(wall.switchItem("Status bar", "One UI's icons, clock and notification icons off: TN-HUD's status bar is the only one.", "tkBar", false, null));
        tk.addView(wall.switchItem("Shade and quick settings", "Pulling down opens TN-HUD's panel only (needs the pull-down service on; if it stops, One UI's shade comes back).", "tkShade", false, null));
        tk.addView(wall.switchItem("Notification pop-ups", "One UI's pop-ups off at the source; TN-HUD's notification cards take their place.", "tkPeek", false, null));
        tk.addView(wall.switchItem("Recents screen", "Swipe up and hold does nothing; use TN-HUD's switcher (edge swipe or along the status bar).", "tkRecents", false, null));
        tk.addView(wall.switchItem("Swipe up and hold \u2192 TN-HUD switcher", "Replaces One UI's recents gesture (recents is switched off with it). TN-HUD reads the touchscreen's raw coordinates through Shizuku to spot the gesture; nothing else. A quick swipe up still goes home.", "tkSwipe", false, null));
        tk.addView(wall.switchItem("Volume on the thread", "In place of One UI's volume pop-up: a piece of the thread at the right edge, lit up to how loud it is. Slide along it to set it; tap the words for music, ringing, alarm and call, a line each. With the screen off the keys stay with Time by touch.", "tkVol", false, null));
        tk.addView(wall.switchItem("OLED neon edge pulse", "Replaces Samsung Edge Lighting with a 2.5 dp chamfered perimeter pulse in the notifying app's Tokyo Night colour when a notification card drops in.", "tkEdgePulse", false, null));
        tk.addView(wall.switchItem("Tokyo Night toast mirror", "Mirrors system toasts in TN-HUD's chamfered pure-black mono pill at the bottom of the screen.", "tkToast", false, null));
        tk.addView(wall.switchItem("S-Pen detach quick sheet", "Shows a compact Tokyo Night action sheet when you pull out the S-Pen.", "spenSheet", true, null));
        tk.addView(wall.button("Give everything back to One UI", 0, new View.OnClickListener() { public void onClick(View v) {
            wall.sp.edit().putBoolean("tkBar", false).putBoolean("tkShade", false).putBoolean("tkPeek", false).putBoolean("tkRecents", false).putBoolean("tkSwipe", false).putBoolean("tkVol", false).putBoolean("tkEdgePulse", false).putBoolean("tkToast", false).apply();
            Priv.release();
            wall.recreate();
        } }));
    }

    void debloatCard() {
        // ---- debloat: the list in assets/debloat.txt, kept off through Shizuku
        LinearLayout db = wall.card("Debloat", "Telemetry, ad services, Bixby and AR apps switched off for your user (pm disable-user): nothing is removed from the system, Play Integrity is unaffected, and it survives restarts. The list is checked against the Universal Android Debloater's ratings. After a One UI update TN-HUD checks it through Shizuku and switches off whatever came back on. scripts/debloat.sh does the same over adb.");
        final TextView dbState = wall.text("", 14, wall.onSurfaceVar, false);
        dbState.setPadding(0, wall.px(4), 0, wall.px(8));
        db.addView(dbState);
        final Runnable dbRefresh = new Runnable() { public void run() {
            if (!Priv.ready()) { dbState.setText("Needs Shizuku (see One UI takeovers)"); return; }
            dbState.setText("Checking\u2026");
            Bg.thread(new Runnable() { public void run() {
                final java.util.List<java.util.List<String>> s = Debloat.state(wall);
                dbState.post(new Runnable() { public void run() {
                    if (s == null) { dbState.setText("Shizuku didn't answer"); return; }
                    StringBuilder b = new StringBuilder(s.get(0).size() + " off \u00b7 " + s.get(1).size() + " on \u00b7 " + s.get(2).size() + " not on this phone");
                    for (String p : s.get(1)) b.append("\non: ").append(p);
                    dbState.setText(b);
                } });
            } }).start();
        } };
        wall.onResumeHooks.add(dbRefresh);
        dbRefresh.run();
        db.addView(wall.button("Switch the list off again", 1, new View.OnClickListener() { public void onClick(View v) {
            dbState.setText("Switching off\u2026");
            Bg.thread(new Runnable() { public void run() { Debloat.reapply(wall); dbState.post(dbRefresh); } }).start();
        } }));
        db.addView(wall.button("Restore all", 0, new View.OnClickListener() { public void onClick(View v) {
            dbState.setText("Switching on\u2026");
            Bg.thread(new Runnable() { public void run() { Debloat.restore(wall); dbState.post(dbRefresh); } }).start();
        } }));
    }

    void learningCard() {
        // ---- what has been learnt (Learn): on the phone only
        wall.lr = wall.card("Learning", "TN-HUD learns from how you use the phone, on the phone only: which apps you open where and when, which now tiles you tap or turn away, your sleep window (quiet hours follow it), trips between home and work, the battery's drain by hour, which side your thumb taps, what short searches end in, and which apps' notifications you open or swipe away.");
        final TextView lrState = wall.text("", 14, wall.onSurfaceVar, false);
        lrState.setTypeface(MetroShade.mono(wall));
        lrState.setPadding(0, wall.px(4), 0, wall.px(8));
        wall.lr.addView(lrState);
        wall.lrRefresh = new Runnable() { public void run() { lrState.setText(Learn.summary(wall)); } };
        wall.onResumeHooks.add(wall.lrRefresh);
        wall.lrRefresh.run();
        wall.world.addView(wall.switchItem("Paths and climbing", "Walks, runs and rides are recorded as paths (GPS while you move, nothing sent anywhere), and the barometer counts the metres you climb. Kept 90 days.", "trOn", true, null));
        wall.world.addView(wall.switchItem("Clean paths", "Each path smoothed (a Kalman filter: GPS jumps ignored, the wobble taken out) and put on the streets and paths it went along (a hidden Markov model over OpenStreetMap’s streets), for true distances and the explorer’s cells. The streets are fetched once per 2 km square the path crosses: only the square is sent, not the path. Off the streets the smoothed path stays. Off: the raw GPS path.", "pcOn", true, null));
        wall.world.addView(wall.switchItem("Signal map", "Each minute with a good location, the mobile signal's strength is logged when you've moved 40 m (on the phone only, a year): search \u201csignal map\u201d for it kriged between the samples, and the best spot near you for a call.", "sgOn", true, null));
        wall.world.addView(wall.switchItem("Room sense", "At home, with the screen on, which room you're in from the Wi-Fi signals (k-nearest neighbours over the rooms you taught under search \u201croom sense\u201d): a room can open an app on unlock or start focus.", "rmOn", true, null));
        wall.world.addView(wall.switchItem("Summit log", "Peaks your recorded walks reach (within 50 m of OpenStreetMap's peaks, the peak finder's list) are logged with the date and the metres climbed, with a note after the walk; peaks passed within 400 m are near misses (search \u201csummits\u201d).", "smOn", true, null));
        wall.world.addView(wall.switchItem("Turn back by", "On a walk being recorded, after 45 minutes and 1 km out: when to turn round to be back before dusk the way you came, at your own pace (with the climbing back). A note 30 minutes before, and a long buzz when it's time.", "tbOn", true, null));
        wall.world.addView(wall.multiItem("Sky, body and money", "Rain from the DWD radar (Bright Sky), official warnings (DWD and NINA), planes overhead (OpenSky), daylight minutes, floors from the barometer, and spending read from payment notifications (on the phone only).", new String[]{"Rain arriving", "Official warnings", "Planes overhead", "Daylight minutes", "Floors", "Spending and subscriptions"}, new String[]{"skRain", "skWarn", "skPlanes", "bdDaylight", "bdFloors", "mnOn"}, null, null));
        wall.world.addView(wall.multiItem("Terrain and play", "The explorer map (streets from OpenStreetMap, once per area), nearby stories while you walk (Wikipedia, your position every 2 minutes while walking) and weekly gigs from your own numbers.", new String[]{"Explorer map", "Nearby stories", "Gigs", "Season and fog sea (Open-Meteo)", "Lock: yesterday's postcard until 11"}, new String[]{"exOn", "stOn", "ggOn", "seOn", "lkPostcard"}, null, null));
        wall.world.addView(wall.button("Open paths", 2, new View.OnClickListener() { public void onClick(View v) { wall.startActivity(new Intent(wall, TracksAct.class)); } }));
        wall.lr.addView(wall.button("Open insights", 1, new View.OnClickListener() { public void onClick(View v) { wall.startActivity(new Intent(wall, InsightAct.class)); } }));
    }

    void modelCard() {
        LinearLayout ai = wall.card("On-device model", "Search \u201cask \u2026\u201d answered by a language model on this phone: Gemma 4 E2B on the phone's graphics chip (LiteRT-LM), in a process of its own that listens only on 127.0.0.1 with a key only TN-HUD has. Nothing you ask leaves the phone. Off until you switch it on; Download & set up fetches the model from Hugging Face once, checked against its SHA-256. It loads on the first question and is let go after the time below; its memory is free again at once.");
        ai.addView(wall.switchItem("Ask on this phone", "Needs Download & set up once (below).", "askOn", false, null));
        ai.addView(wall.body("Model: Gemma 4 E2B (litert-community/gemma-4-E2B-it-litert-lm, 2.59 GB, Apache 2.0), on the graphics chip: no Hugging Face account or token needed. Window: 8,192 tokens; long conversations keep their latest turns. The first load compiles the chip's kernels and takes longer; they are kept, so later loads are quicker."));
        final TextView aiState = wall.body("");
        ai.addView(aiState);
        final Runnable aiRefresh = new Runnable() { public void run() {
            final String why = Ask.blocker(wall);
            Bg.thread(new Runnable() { public void run() {
                final int hs = why == null ? Ask.health() : -2;
                final long u = AskSetup.usage(wall);
                wall.runOnUiThread(new Runnable() { public void run() {
                    String st = why != null ? why : hs == 200 ? "Running: " + Ask.model(wall)[0] + " is loaded on the graphics chip." : hs == 500 ? "Didn't start: " + Ask.startError : hs > 0 ? "Loading the model\u2026" : "Not running: it loads on the first question.";
                    aiState.setText(st + String.format(java.util.Locale.UK, "\nOn the phone: model %.2f GB.", u / 1e9));
                } });
            } }).start();
        } };
        wall.onResumeHooks.add(aiRefresh);
        ai.addView(wall.chipItem("Keep loaded", "How long the model stays in memory (about 2.6 GB while loaded; loading takes about 10 seconds). In use (while the phone is) loads it when the screen comes on and lets it go once the screen has been off for 5 minutes. A time counts from the last question; background use keeps it 5 minutes. Always keeps it loaded and loads it again if Android stops it.", "askIdle", Ask.WHILE, new int[]{Ask.WHILE, 0, 1, 2, 3}, new String[]{"In use", "10 min", "30 min", "2 h", "Always"}));
        ai.addView(wall.chipItem("Learning", "The language for explain and the vocab cards.", "askLang", 0, new int[]{0, 1, 2, 3}, new String[]{"German", "Norwegian", "French", "Spanish"}));
        ai.addView(wall.chipItem("Voice", "Speech recognition on the phone only (Android 12+); the language's model is downloaded by Android if missing.", "askVoice", 0, new int[]{0, 1, 2, 3}, new String[]{"Phone's", "English", "German", "Norwegian"}));
        ai.addView(wall.assistantItem());
        ai.addView(wall.switchItem("Ask: questions for now", "On Ask's first page, the questions you usually ask around this hour and on this kind of day (asked at least twice, lately), one tap to ask. A cross hides one for good. The top one also shows as a row on the home and the lock screen when nothing else is on.", "askSug", true, null));
        ai.addView(wall.switchItem("Ask's persona", "GHOST: Ask answers as a dry, quick netrunner construct riding along in your phone, a little street slang at most, plain whenever it's serious (health, money, safety). Off: a plain, concise assistant.", "askPersona", true, null));
        ai.addView(wall.switchItem("Speak the answers", "When you asked by voice, the answer is read out, a little slower than usual.", "askSpeak", true, null));
        ai.addView(wall.switchItem("Plans in messages", "A message that proposes a time (\u201cdinner Friday 7?\u201d) gets a chip in the pull-down that opens your calendar's new event, filled in. Nothing is added until you save it there.", "mindPlans", true, null));
        ai.addView(wall.switchItem("Messages in English", "A message in another language gets an English line under it in the pull-down.", "mindTranslate", true, null));
        ai.addView(wall.switchItem("Only urgent while you focus", "During focus or Do Not Disturb, message pop-ups wait while the model reads them; only urgent ones (\u201ccall me asap\u201d, \u201cI'm outside\u201d) come through, with three long buzzes. The rest come at the next break.", "mindUrgent", true, null));
        ai.addView(wall.switchItem("Keep your promises", "A reply you send from TN-HUD that promises something (\u201cI'll send it tomorrow\u201d) is kept with that person and shown when they next get in touch.", "mindPromises", true, null));
        wall.errands.addView(wall.switchItem("Overdue nudge", "Once an evening, one notification when people in your dossier groups are past their usual rhythm of calls and messages (each person at most once a week).", "ndOn", true, null));
        wall.errands.addView(wall.switchItem("Gift ideas", "When someone writes that they want, need or would love something (\u201cI really need new running shoes\u201d), it goes on a gift list in their dossier; a week before their birthday you get the list. Tap an idea in the dossier to remove it.", "mindGifts", true, null));
        wall.errands.addView(wall.switchItem("Shopping list", "When someone asks you to buy or pick something up (\u201ccan you get milk?\u201d, \u201cwe need batteries\u201d) or says it has run out, it goes on the shopping list (search \u201cshopping list\u201d): groceries, household, health, tech, clothes or gifts, each in its own section. Stay a few minutes at a shop and a notification lists what that kind of shop sells; to know the shop, OpenStreetMap is asked once for that spot, only while the list has something on it.", "mindShopping", true, null));
        wall.errands.addView(wall.switchItem("Shops closed tomorrow", "On a Saturday or the day before a public holiday (your state's too), between 14:00 and 19:00, a nudge when the shopping list has something on it.", "shopClosed", true, null));
        wall.errands.addView(wall.switchItem("Bills and due dates", "A notification that looks like a bill (\u201cRechnung\u201d, \u201cdue\u201d, \u201cLastschrift\u201d\u2026) is read for payee, amount and due date. Two days before, a reminder; within a week, a countdown on the home clock tile. Secret and lock-hidden notifications are never read.", "mindBills", true, null));
        wall.errands.addView(wall.switchItem("Spending so far", "Payment notifications (Google Wallet, PayPal, your bank's card alerts) are read for amount and shop: today and this week on the home clock tile, the week by shop in Ask. The same payment told twice counts once.", "mindSpend", true, null));
        wall.errands.addView(wall.switchItem("Return deadlines", "A notification that an order was delivered starts the return window (as stated, else Amazon 30 days, Zalando 100, otherwise 14); three days before it closes, a reminder.", "mindReturns", true, null));
        ai.addView(wall.body("As the assistant: set TN-HUD as the digital assistant app (Settings \u203a Apps \u203a Default apps \u203a Digital assistant app), or the side key's double press to open TN-HUD Ask; it starts listening at once."));
        ai.addView(wall.body("University server (read-only, through eduVPN): Ask can check the GPU server (\u201cis the sweep done?\u201d, \u201chow much GPU is free?\u201d). The phone gets its own SSH key, made in Termux; its private half never leaves Termux. The server pins that key to a fixed list of read-only checks, and the phone pins the server's host key."));
        final TextView uniState = wall.body("");
        ai.addView(uniState);
        wall.onResumeHooks.add(new Runnable() { public void run() {
            String h = Uni.host(wall);
            uniState.setText(h == null ? "Server address: not set (uni_host.txt in TN-HUD's app folder)." : "Server: " + h + (Prefs.of(wall).getBoolean("uniKey", false) ? " \u00b7 phone key made" : " \u00b7 no phone key yet")
                    + (Uni.vpnUp(wall) ? " \u00b7 VPN up" : " \u00b7 VPN down"));
        } });
        LinearLayout runi = wall.row();
        runi.addView(wall.button("Make the phone's key", 2, new View.OnClickListener() { public void onClick(View v) {
            uniState.setText("Making the key in Termux\u2026");
            Uni.setup(wall, new Termux.Result() { public void on(final String out, String err, final int exit, final String e2) {
                wall.runOnUiThread(new Runnable() { public void run() {
                    uniState.setText(e2 != null ? e2 : exit != 0 ? "Termux failed (exit " + exit + ")" : "Key made. Its public half is in TN-HUD's app folder (tnhud_uni.pub), to add on the server from a computer:\n" + out.trim());
                } });
            } });
        } }));
        runi.addView(wall.button("eduVPN", 2, new View.OnClickListener() { public void onClick(View v) {
            Intent vi = Uni.vpnApp(wall);
            if (vi != null) wall.startActivity(vi);
            else {
                try {
                    wall.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=org.eduvpn.app")));
                } catch (Throwable ignored) { }
            }
        } }));
        ai.addView(runi);
        LinearLayout rai = wall.row();
        rai.addView(wall.button("Download & set up", 1, new View.OnClickListener() { public void onClick(View v) {
            Ask.cleanOld(wall);                         // the llama.cpp setup's leftovers in Termux
            AskSetup.run(wall.getApplicationContext(), new AskSetup.Done() { public void on(final String err) {
                wall.runOnUiThread(new Runnable() { public void run() { aiRefresh.run(); if (err == null) Metro.toast(wall, "Ask is set up"); } });
            } });
            final Runnable poll = new Runnable() { public void run() {
                if (!AskSetup.running) { aiRefresh.run(); return; }
                aiState.setText(AskSetup.status);
                aiState.postDelayed(this, 1000);
            } };
            aiState.post(poll);
        } }));
        rai.addView(wall.button("Stop", 2, new View.OnClickListener() { public void onClick(View v) { Ask.stop(wall); aiState.setText("Stopped."); } }));
        rai.addView(wall.button("Delete all", 2, new View.OnClickListener() { public void onClick(View v) {
            if (AskSetup.running) { aiState.setText("A setup is running."); return; }
            Ask.forget(wall); aiRefresh.run();
        } }));
        ai.addView(rai);
        wall.lr.addView(wall.button("Model report card", 2, new View.OnClickListener() { public void onClick(View v) { wall.startActivity(new Intent(wall, CardAct.class)); } }));
        wall.sens.addView(wall.switchItem("Pocket awareness", "Proximity covered and dark: pop-ups wait, the lock screen draws nothing and ignores touches.", "snPocket", true, null));
        wall.sens.addView(wall.switchItem("Ready when picked up", "Samsung's pick-up sensor: now and the apps for now are worked out before you unlock.", "snPickup", true, null));
        wall.sens.addView(wall.switchItem("Steadier taps", "When your hand shakes (cold, walking, tired), tiles take taps that land just beside them. The motion sensor runs only while a finger is on the screen.", "snTremor", true, null));
        final boolean teachOn = Features.teaching(wall);
        wall.lr.addView(wall.button(teachOn ? "Teach mode: on" : "Teach mode for 7 days", 2, new View.OnClickListener() { public void onClick(View v) {
            wall.sp.edit().putLong("lnTeachUntil", Features.teaching(wall) ? 0 : System.currentTimeMillis() + 7 * 86400000L).remove("lnAskedDay").apply();
            ((TextView) v).setText(Calm.say(Features.teaching(wall) ? "TEACH MODE: ON" : "TEACH MODE FOR 7 DAYS"));
        } }));
        wall.busy.addView(wall.switchItem("Hold pop-ups while busy", "In a meeting or focus, walking, cycling, driving or with the phone face down, pop-ups that aren't messages, calls or important wait and come as one card at the next break.", "flHold", true, null));
        wall.busy.addView(wall.switchItem("An allowance for each app", "Each app has a purse of your attention. A pop-up is paid for from it and comes in full, in one line or as a mark, by what is left; opening one fills it again, swiping one away does not, and it fills slowly by itself. People, calls, alarms, routes and codes always come in full.", "popPurse", true, null));
        wall.busy.addView(wall.switchItem("Pop-ups at a pause", "While you are in the middle of something in an app, pop-ups that aren't urgent wait until you go to another app or home, unlock, get up, or ten minutes have passed. Learnt from which ones you act on when they break in; messages wait only from people whose pop-ups you mostly let go. Calls, alarms, codes and people marked as important always come at once, and the panel has everything at once. Ask \u201cpauses\u201d.", "popPause", true, null));
        wall.busy.addView(wall.switchItem("Face-down ledger", "After a flip of 90 seconds or more, a dock row for half an hour says what came in while the phone was face down, and five minutes or more counts as focus time. Needs the notification history (Feel and history).", "flLedger", true, null));
        wall.busy.addView(wall.switchItem("Focus turns the screen grey", "While a focus session runs, everything is shown without colour. Focus, timed silence, quiet places and face down are modes of their own in Android's settings, so one ending leaves a Do Not Disturb you set alone. Needs Do Not Disturb access and Android 15.", "fcGrey", false, null));
        wall.busy.addView(wall.switchItem("Flip to quiet", "Face down on a table and still for 3 seconds: a short tick, and the ringer goes to vibrate (or Do Not Disturb comes on) until you pick it up. A ringer already quiet, or a Do Not Disturb you set, is left alone.", "flFlip", true, null));
        wall.busy.addView(wall.chipItem("When flipped", "Vibrate works on its own; Do Not Disturb needs its access, or Shizuku.", "flFlipMode", 0, new int[]{0, 1}, new String[]{"Vibrate", "Do Not Disturb"}));
        wall.busy.addView(wall.switchItem("Quiet at venues", "Staying at a cinema, theatre, concert hall, arts centre, place of worship or library switches the ringer to vibrate; leaving puts it back. OpenStreetMap is asked once per spot (its position only).", "vqOn", true, null));
        wall.busy.addView(wall.switchItem("Quiet routines", "Where and when you usually silence the phone (three times at the same place and hour), TN-HUD sets vibrate on arrival and sound again when you leave.", "lnAutoQuiet", false, null));
        wall.busy.addView(wall.switchItem("Scrolling nudges", "A card after 30 minutes in one app, or a burst of app switching (from Android's usage events).", "lnScroll", true, null));
        if (Health.available()) wall.lr.addView(wall.button(Health.granted(wall) ? "Health Connect: allowed" : "Use sleep and steps from Health Connect", 2, new View.OnClickListener() { public void onClick(View v) {
            // Samsung Health writes sleep and steps to Health Connect when its sync is on; Android 14 asks like any permission
            try { wall.requestPermissions(new String[]{Health.SLEEP, Health.STEPS, Health.ELEV}, 77); }
            catch (Throwable t) {
                try {
                    wall.startActivity(new Intent("android.health.connect.action.MANAGE_HEALTH_PERMISSIONS").putExtra("android.intent.extra.PACKAGE_NAME", wall.getPackageName()));
                } catch (Throwable ignored) { }
            }
        } }));
        wall.cards.addView(wall.switchItem("Questions still open", "A question someone asked you in a chat of two that is still open after a day comes back on the thread once, with reply. TN-HUD sees your answer when you send it from TN-HUD or write it with its keyboard, else tap answered. Kept on the phone for three days.", "askQ", true, null));
        wall.cards.addView(wall.switchItem("Waiting for an answer", "A question you asked in a chat of two that has no answer after two days comes back once, with ask again and drop it. TN-HUD knows what you send from it and what you write with its keyboard; for that the name at the top of the chat is read off the screen when you begin to write. Kept on the phone for five days.", "awOn", true, null));
        wall.cards.addView(wall.switchItem("Messages begun", "A message you began with TN-HUD's keyboard in a chat of two and didn't send stands on the thread after ten minutes, until the next day; a tap opens the chat with it. Kept on the phone for a day.", "bgOn", true, null));
        wall.cards.addView(wall.switchItem("ntfy messages", "What a script or your PC sends to a topic you follow in the ntfy app stands on the thread, one row to a topic, and can start a rule. Android does not say who sent such a message, so another app could make one up. Ask \u201cntfy setup\u201d makes the topics.", "nfOn", true, null));
        wall.cards.addView(wall.switchItem("A look back on Sunday", "On Sunday from 18:00 one row: what started most of your long scrolls that week, or an app whose pop-ups could have waited, with \u201chold until\u201d. Worked out on the phone; nothing changes until you tap it.", "hsOn", true, null));
        wall.cards.addView(wall.switchItem("Notifications learn from you", "The panel lists the apps whose notifications you open first; apps you nearly always swipe away stop popping up.", "lnNoteLearn", true, null));
        wall.cards.addView(wall.switchItem("Conversations across apps", "In the panel, one person writing in two apps (WhatsApp and SMS, say) shows as one thread.", "shPerson", true, null));
        wall.phone.addView(wall.switchItem("Caller context", "The call screen shows their last message, an event in the next week with their name in it, and when you last spoke; an unknown number is labelled from your own call history (declined or cut short three times: likely spam).", "clContext", true, null));
        wall.lr.addView(wall.button("Forget what was learnt", 2, new View.OnClickListener() { public void onClick(View v) {
            wall.glass().message("Forget what was learnt", "Usage, tile feedback, sleep, trips, battery, reach, search and notification learning all start again from nothing. Your tiles, pins and settings stay.", new String[]{"Cancel", "Forget"}, new Glass.Pick() { public void on(int w) {
                if (w != 1) return;
                SharedPreferences.Editor e = wall.sp.edit();
                String[] learnt = {"lnAB", "lnAcc", "lnBat", "lnBed", "lnWake", "lnSleepN", "lnOffAt", "lnDrain", "lnLeft", "lnTrip_", "lnNo_", "lnNx_", "lnTapX", "lnQ_", "lnZ_", "mfUse", "mfLast",
                        "lnRq", "lnWords", "lnDocs", "lnPlaceNames", "lnHc", "lnScroll" + "Nudged", "lnSwitchNudged"};
                for (String k : wall.sp.getAll().keySet()) for (String pre : learnt) if (k.startsWith(pre)) { e.remove(k); break; }   // only what was learnt, never a setting
                e.apply();
                Learn.ab = null; Thumb.forget(); Found.forget(); Pace.forget(); Pops.forget(); Hold.forget(); Notch.forget(); Order.forget(); Purse.forget(); Stale.forget(); Morph.use = null; Habits.words = null; Habits.places = null;
                wall.lrRefresh.run();
                Metro.toast(wall, "Forgotten");
            } }).show();
        } }));
    }

    void alertsCard() {
        // ---- alerts
        LinearLayout cal = wall.card("Alerts", "Notifications, checked every 15 minutes in the background (needs a connection). Satellite alerts arrive about 10 minutes before the visible part of the pass; Android may delay them a few minutes to save battery.");
        Runnable job = new Runnable() { public void run() { Alerts.ensureJob(wall); } };
        cal.addView(wall.multiItem("Sky alerts", "Aurora GO at most once a night; storms G2 or stronger; visible passes only; fresh Starlink trains.", new String[]{"Aurora GO", "Geomagnetic storms", "ISS & Tiangong passes", "Starlink trains"}, new String[]{"alAurora", "alStorm", "alPass", "alStarlink"}, new boolean[]{false, false, false, false}, job));
        wall.divider(cal);
        cal.addView(wall.switchItem("Quiet hours", null, "alQuiet", true, null));
        cal.addView(wall.chipItem("Quiet from", null, "alQuietFrom", 23, new int[]{21, 22, 23, 0}, new String[]{"21:00", "22:00", "23:00", "00:00"}));
        cal.addView(wall.chipItem("Quiet until", null, "alQuietTo", 7, new int[]{5, 6, 7, 8}, new String[]{"05:00", "06:00", "07:00", "08:00"}));
        final TextView alNote = wall.text("", 14, wall.error, false);
        cal.addView(alNote);
        wall.onResumeHooks.add(new Runnable() { public void run() {
            boolean need = Build.VERSION.SDK_INT >= 33 && wall.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0;
            alNote.setText(need ? "Notifications are not allowed: see Settings \u203a Permissions." : "");
            alNote.setVisibility(need ? View.VISIBLE : View.GONE);
        } });
        LinearLayout ra2 = wall.row();
        ra2.addView(wall.button("Send test alert", 2, new View.OnClickListener() { public void onClick(View v) {
            Alerts.notify(wall, Alerts.N_TEST, "TN-HUD test alert", "Sky alerts will look like this.");
        } }));
        cal.addView(ra2);
    }

    void permissionsPage(FrameLayout host) {
        // ================================================================ permissions
        wall.page(host, "Permissions", "Everything is optional; modules show a hint when access is missing");
        LinearLayout pl = wall.card("Location", "Weather for where you are, sky events (aurora, twilight, passes), paths and the terrain.");
        pl.addView(permRow("Approximate", "Live location for weather and sky events.", new String[]{wall.P_COARSE}, wall.P_COARSE, 3));
        pl.addView(permRow("Precise", "Paths, the explorer map and the peaks: where you walk, to about 10 m.", new String[]{wall.P_FINE, wall.P_COARSE}, wall.P_FINE, 7));
        if (Build.VERSION.SDK_INT >= 29)
            pl.addView(permRow("All the time", "The wallpaper and screen saver run in the background. Android opens its own page for this one.",
                    new String[]{"android.permission.ACCESS_BACKGROUND_LOCATION"}, "android.permission.ACCESS_BACKGROUND_LOCATION", 4));
        // ---- companion: notification access lives in a separate app
        LinearLayout lk = wall.card("Notification link", "Badges, track info from any player (Samsung Music too), media controls, the HUD notification panel and Do Not Disturb need notification access. Play Protect blocks that for sideloaded apps, so it lives in a tiny companion, TN-HUD Link, which only talks to this app (same signing key) and has no internet access.");
        final TextView lkState = wall.text("", 14, wall.onSurfaceVar, true);
        lk.addView(lkState);
        wall.onResumeHooks.add(new Runnable() { public void run() {
            boolean inst = Link.installed(wall);
            if (inst) Link.send(wall, "refresh", null, 0);
            String st = !inst ? "TN-HUD Link not installed"
                    : Link.live() ? "\u2713 Linked \u00B7 last update " + wall.ago(System.currentTimeMillis() - Link.at) + " ago"
                    : Link.at > 0 && !Link.access ? "Installed \u00B7 notification access not granted" : "Installed \u00B7 waiting for it to report";
            lkState.setText(st);
            lkState.setTextColor(Link.live() ? wall.primary : inst ? wall.error : wall.onSurfaceVar);
        } });
        LinearLayout rlk = wall.row();
        rlk.addView(wall.button("Open TN-HUD Link", 1, new View.OnClickListener() { public void onClick(View v) {
            Intent i = wall.getPackageManager().getLaunchIntentForPackage(Link.PKG);
            if (i != null) wall.startActivity(i);
            else { try { wall.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/v3rm1/tn-hud-android/releases"))); } catch (Exception ignored) { } }
        } }));
        lk.addView(rlk);
        lk.addView(wall.body("Install: adb install TN-HUD-Link.apk from a computer, or through Shizuku. Installed from a browser or file manager, Android greys out notification access: App info \u203A \u22EE \u203A Allow restricted settings, then grant it in TN-HUD Link."));

        if (Build.VERSION.SDK_INT >= 33) {
            LinearLayout pn = wall.card("Notifications", null);
            pn.addView(permRow("Notifications", "Sky alerts (aurora, storms, satellite passes).", new String[]{"android.permission.POST_NOTIFICATIONS"}, "android.permission.POST_NOTIFICATIONS", 8));
        }
        LinearLayout pd = wall.card("Data on this phone", null);
        pd.addView(permRow("Calendar", "Calendar module and next-event tile.", new String[]{"android.permission.READ_CALENDAR"}, "android.permission.READ_CALENDAR", 6));
        pd.addView(permRow("Termux commands", "Launcher pop-up: \u201c$ command\u201d runs in Termux. Termux also needs allow-external-apps = true in ~/.termux/termux.properties.", new String[]{"com.termux.permission.RUN_COMMAND"}, "com.termux.permission.RUN_COMMAND", 10));
        pd.addView(permRow("Contacts", "The phone app, speed dial tiles and caller names.", new String[]{"android.permission.READ_CONTACTS"}, "android.permission.READ_CONTACTS", 9));
        if (Build.VERSION.SDK_INT >= 29)
            pd.addView(permRow("Physical activity", "Step count on the lock screen.", new String[]{"android.permission.ACTIVITY_RECOGNITION"}, "android.permission.ACTIVITY_RECOGNITION", 5));
        if (Build.VERSION.SDK_INT >= 31)
            pd.addView(permRow("Nearby devices", "Battery levels of connected Bluetooth devices.", new String[]{"android.permission.BLUETOOTH_CONNECT"}, "android.permission.BLUETOOTH_CONNECT", 1));
        LinearLayout fa = wall.card("Every file", "The search bar finds files by name. Android shows TN-HUD only pictures and music until you allow it all files; it reads names and dates, and a file only when you open or share it.");
        final TextView faS = wall.body(""); wall.onResumeHooks.add(new Runnable() { public void run() { faS.setText(Files.all() ? "Allowed." : "Not allowed."); Files.forget(); } }); fa.addView(faS);
        fa.addView(wall.button("Android's switch", 1, new View.OnClickListener() { public void onClick(View v) { Files.allow(wall); } }));
        LinearLayout ps = wall.card("Always granted", "Internet and network state (weather, NOAA, CelesTrak) are install-time permissions and can't be switched off per app.");
        LinearLayout rs = wall.row();
        rs.addView(wall.button("System app settings", 2, new View.OnClickListener() { public void onClick(View v) { wall.appSettings(); } }));
        ps.addView(rs);
        if (Build.VERSION.SDK_INT >= 33)
            ps.addView(wall.body("Revoking from here restarts TN-HUD (the wallpaper reloads by itself): Android only removes an app's own permission when its process stops."));
    }

    void aboutPage(FrameLayout host) {
        // ================================================================ about
        wall.page(host, "About", "Appearance, privacy and credits");

        // ---- appearance

        // ---- backup
        LinearLayout cup = wall.card("Updates", "New builds from GitHub (every push to main): what changed, then Android installs them after asking. TN-HUD Link and Icons are updated too when you use them. GitHub sees only your IP address.");
        final TextView upState = wall.body(installedLine());
        cup.addView(upState);
        cup.addView(wall.switchItem("Install without asking", "With Shizuku allowed, an update you start with Install goes in as the shell does it, with no Android question (not on a call, not under 20 % battery unless charging). Otherwise Android asks as before.", "upSilent", true, null));
        cup.addView(wall.switchItem("Check for updates", "Every 6 hours: a notification when a new version is out, once per version. Tap it to see what changed and install.", "upAuto", true, new Runnable() {
            public void run() { Alerts.ensureJob(wall); }
        }));
        final Updates.Info[] upInfo = new Updates.Info[1];
        final boolean[] upMobile = {false};                        // told that it goes over mobile data
        final Updates.Progress upSay = new Updates.Progress() { public void on(final String st) {
            wall.runOnUiThread(new Runnable() { public void run() { upState.setText(st); } });
        } };
        LinearLayout rup = wall.row();
        rup.addView(wall.button("Check now", 1, new View.OnClickListener() { public void onClick(View v) {
            upState.setText("Checking GitHub\u2026");
            Bg.thread(new Runnable() { public void run() {
                Updates.Info in = Updates.check(wall);
                upInfo[0] = in;
                String s = Updates.summary(in);
                if (in != null && in.changes != null) s += "\n\nWhat's new:\n" + in.changes;
                upSay.on(s);
            } }).start();
        } }));
        rup.addView(wall.button("Install", 2, new View.OnClickListener() { public void onClick(View v) {
            final Updates.Info in = upInfo[0];
            if (in == null || in.newer.isEmpty()) { upState.setText(in == null ? "Check first." : "Up to date."); return; }
            if (!upMobile[0] && !DataUse.unmetered(wall)) {
                upMobile[0] = true;
                upState.setText("Not on Wi-Fi: this downloads about 14 MB of mobile data. Tap Install again to go on.");
                return;
            }
            Bg.thread(new Runnable() { public void run() { Updates.install(wall, in, upSay); } }).start();
        } }));
        cup.addView(rup);
    }

    void pcHomeCard() {
        LinearLayout pc = wall.card("Home on your PC", "The home rows in a terminal on your computer (tools/tnhome in the repository), over your own Wi-Fi. Off until you switch it on; served only while the phone is at home, read only, and encrypted with the key below. Sign-in codes, the clipboard and messages' words stay on the phone.");
        final TextView state = wall.body("");
        final Runnable paint = new Runnable() { public void run() {
            String a = PcHome.address();
            state.setText(!PcHome.on(wall) ? "Off." : "Address: " + (a != null ? a : "opens within a minute at home on the Wi-Fi") + "\nKey: " + PcHome.shown(PcHome.key(wall)) + (PcHome.askedAt > 0 ? "\nLast asked " + Day.hm(PcHome.askedAt) : ""));
        } };
        pc.addView(wall.switchItem("Serve the home rows", "Opens a port on the phone's home Wi-Fi address that answers only someone with the key.", "pcHome", false, new Runnable() { public void run() {
            Bg.run(new Runnable() { public void run() { PcHome.tick(wall); wall.runOnUiThread(paint); } });
        } }));
        pc.addView(state); paint.run();
        LinearLayout r = wall.row();
        r.addView(wall.button("Copy the key", 1, new View.OnClickListener() { public void onClick(View v) {
            android.content.ClipData d = android.content.ClipData.newPlainText("key", PcHome.key(wall));
            if (Build.VERSION.SDK_INT >= 24) {
                android.os.PersistableBundle x = new android.os.PersistableBundle();
                x.putBoolean("android.content.extra.IS_SENSITIVE", true);
                d.getDescription().setExtras(x);
            }
            ((android.content.ClipboardManager) wall.getSystemService(wall.CLIPBOARD_SERVICE)).setPrimaryClip(d);
            Metro.toast(wall, "Copied: paste it into tnhome.py pair");
        } }));
        r.addView(wall.button("New key", 1, new View.OnClickListener() {
            public void onClick(View v) {
                PcHome.newKey(wall);
                Metro.toast(wall, "The old key no longer works: pair again");
                paint.run();
            }
        }));
        pc.addView(r);
    }

    void scriptsCard() {
        LinearLayout sc = wall.card("Scripts", "The command \"tnhud\" in Termux: a script reads the phone's state and the home's rows, does what TN-HUD can do, puts rows of its own on the thread and waits for things to happen (arriving, a song, an app). Off until you switch it on. It works on the phone itself, never over a network, and only with the key the set-up puts into Termux. Sign-in codes, the clipboard and messages' words are not told.");
        final TextView state = wall.body(CtlDo.on(wall) ? "On." : "Off.");
        sc.addView(wall.switchItem("Let scripts in Termux talk to TN-HUD", "Whoever has the key can do anything TN-HUD's actions can.", "ctlOn", false, new Runnable() {
            public void run() { CtlDo.tick(wall); state.setText(CtlDo.on(wall) ? "On." : "Off."); }
        }));
        sc.addView(state);
        LinearLayout r = wall.row();
        r.addView(wall.button("Set up in Termux", 1, new View.OnClickListener() { public void onClick(View v) {
            if (!CtlDo.on(wall)) { state.setText("Switch it on first."); return; }
            state.setText("Setting up\u2026");
            CtlDo.install(wall, new Vault.Done() { public void on(final String said) { wall.runOnUiThread(new Runnable() { public void run() { state.setText(said); } }); } });
        } }));
        r.addView(wall.button("New key", 1, new View.OnClickListener() {
            public void onClick(View v) {
                CtlDo.newKey(wall);
                CtlDo.tick(wall);
                state.setText("The old key no longer works: set up in Termux again.");
            }
        }));
        sc.addView(r);
    }

    void keyboardCard() {
        LinearLayout ckb = wall.card("Keyboard", "TN-HUD's own keyboard: English and German, accents on a long press, your own words in the strip, a rewrite with the model on the phone, and Google Password Manager's logins in the strip as in Gboard. It learns nothing in password fields and sends nothing anywhere. Gboard stays installed: the key left of the comma, or the keys line in SYS, switches back.");
        final TextView kbState = wall.body("Keyboard in use: " + TnKeyboard.name(TnKeyboard.current(wall)));
        ckb.addView(kbState);
        ckb.addView(wall.chipItem("Key height", "Taller keys are easier to hit; the keyboard is capped at half the screen.", "kbHeight", 1, new int[]{0, 1, 2}, new String[]{"Small", "Medium", "Large"}));
        ckb.addView(wall.switchItem("Autocorrect", "A finished word that no word list knows becomes the nearest word, when there is one a slip of a key away; backspace right after puts it back and the word is left alone from then on. English, German and Polish lists. Off by default.", "kbAuto", false, null));
        ckb.addView(wall.switchItem("Keys that fit your thumbs", "The keyboard learns where you really hit each letter; near the edge of a key the letter that fits better counts, also by how the word may go on. Only an average per letter is kept, never what you type; not in password fields.", "kbThumb", true, null));
        ckb.addView(wall.switchItem("Smart punctuation", "A second space types a full stop and a space; the space a suggestion leaves comes off before a comma, full stop or question mark; \"dont\" becomes \"don't\" and \"i\" becomes \"I\" (English); in German \"koennen\" becomes \"k\u00f6nnen\" when the plain spelling is no word. Backspace right after puts back what you typed. Never in password, address, number or Termux fields.", "kbPunct", true, null));
        ckb.addView(wall.switchItem("Typographic quotes and dots", "Straight double quotes become the language's own (\u201cEnglish\u201d, \u201eGerman\u201c) and three full stops become \u2026. Off by default: code and commands want the plain ones.", "kbTypo", false, null));
        ckb.addView(wall.switchItem("Answers from the phone", "When the last message in a chat asks something (when, where, are you free), the strip offers what the phone knows: calendar, contacts, plans, places, saved notes. Tap to insert, or DRAFT for a reply written on the phone. Needs the TN-HUD Link notification access; nothing leaves the phone.", "kbFacts", true, null));
        ckb.addView(wall.switchItem("Names from contacts", "Once a day the keyboard reads the first names and surnames in your contacts (nothing else), so it offers \"Anna\" with its capital and never \"corrects\" a name. Stays on the phone.", "kbNames", true, null));
        ckb.addView(wall.switchItem("Next words from the model", "After you stop typing for a moment, a blue chip offers the next words from Ask's model on the phone. Only when the model is already loaded (Ask on, always ready); at most 150 a hour, never in a password field, never under 20 % battery unless charging. Off by default.", "kbModel", false, null));
        ckb.addView(wall.switchItem("Number row", "A row of digits above the letters. Off by default: the top row of letters gives its digit on a long press (the small figure in the corner), and ?123 has them all.", "kbNumRow", false, null));
        ckb.addView(wall.switchItem("Key-press preview bubble", "Chamfered pop-up letter above tapped keys (never shown in password fields).", "kbPreview", true, null));
        ckb.addView(wall.switchItem("Two spaces make a full stop", "A second space after a word becomes \". \" and the next letter is capital.", "kbDotSpace", true, null));
        LinearLayout rkb = wall.row();
        rkb.addView(wall.button("Use TN-HUD keyboard", 1, new View.OnClickListener() { public void onClick(View v) {
            Bg.thread(new Runnable() {
                public void run() {
                    final String r = TnKeyboard.use(wall, true);
                    wall.runOnUiThread(new Runnable() { public void run() { kbState.setText(r); } });
                }
            }).start();
        } }));
        rkb.addView(wall.button("Back to Gboard", 2, new View.OnClickListener() { public void onClick(View v) {
            Bg.thread(new Runnable() {
                public void run() {
                    final String r = TnKeyboard.use(wall, false);
                    wall.runOnUiThread(new Runnable() { public void run() { kbState.setText(r); } });
                }
            }).start();
        } }));
        ckb.addView(rkb);
    }

    void feelCard() {
        LinearLayout cfl = wall.card("Feel and history", "How a card feels in the hand, and a week of notifications you can search.");
        cfl.addView(wall.switchItem("A vibration for each kind of app", "On a TN-HUD pop-up card: a chat, mail, the calendar, money, a delivery and a social app each have their own, so the phone in a pocket says which it was.", "feelOn", true, null));
        cfl.addView(wall.switchItem("A short tone with it", "Only with the ringer on.", "feelTone", false, null));
        cfl.addView(wall.switchItem("Keep a week of notifications", "On the phone only, to search with Ask (\"search notifications for dentist\"). Not kept: secret ones, sign-in codes and the phone's own status. \"forget notification history\" empties it.", "noteLog", true, null));
        cfl.addView(wall.switchItem("Keep two months", "Notifications, the day replay and the places you were at are kept for 60 days instead of 7 and 14, so questions about your days reach further back. On the phone only.", "histLong", false, null));
        cfl.addView(wall.switchItem("Stealth night accents", "Softly attenuates neon accent brightness ~30% in NIGHTSTAND mode or after midnight while keeping pure #000000 black.", "stealthNight", true, null));
        LinearLayout rfl = wall.row();
        rfl.addView(wall.button("Routines", 1, new View.OnClickListener() { public void onClick(View v) { wall.startActivity(new Intent(wall, RoutinesAct.class)); } }));
        rfl.addView(wall.button("Note history", 2, new View.OnClickListener() { public void onClick(View v) { wall.startActivity(new Intent(wall, NoteHistoryAct.class)); } }));
        cfl.addView(rfl);
    }

    void backupCard() {
        LinearLayout cb = wall.card("Backup", "Save every setting (layouts, tile order, shortcuts, sizes, taps, alerts) to a file, or load one. Your city and location are left out. With \"Include what TN-HUD learnt\" on, the file also carries what it learnt and your own data (people, money, recipes, rooms, summits, play log): keep that one private or use Export encrypted; with it off, the file is safe to share with friends.");
        cb.addView(wall.switchItem("Include what TN-HUD learnt", "Places, trips, sleep, habits, the notification filter, Wi-Fi and cell maps, climbing and your recorded paths go into the backup too, so a new install keeps them. Off: settings only.", "bkLearnt", true, null));
        wall.backupStatus = wall.text("", 14, wall.onSurfaceVar, false);
        cb.addView(wall.backupStatus);
        LinearLayout rb = wall.row();
        rb.addView(wall.button("Export", 1, new View.OnClickListener() { public void onClick(View v) {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, "tn-hud-settings.json");
            try { wall.startActivityForResult(i, wall.RC_EXPORT); } catch (Exception e) { wall.backupStatus.setText("No file picker available."); }
        } }));
        rb.addView(wall.button("Export encrypted", 2, new View.OnClickListener() { public void onClick(View v) {
            wall.askPassword("Protect the backup", true, new Backup.Pass() { public void on(char[] pw) {
                wall.backupPass = pw;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream")
                        .putExtra(Intent.EXTRA_TITLE, "tn-hud-settings.tnhud");
                try { wall.startActivityForResult(i, wall.RC_EXPORT_ENC); } catch (Exception e) { wall.backupStatus.setText("No file picker available."); }
            } });
        } }));
        rb.addView(wall.button("Import", 2, new View.OnClickListener() { public void onClick(View v) {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { wall.startActivityForResult(i, wall.RC_IMPORT); } catch (Exception e) { wall.backupStatus.setText("No file picker available."); }
        } }));
        rb.addView(wall.button("Share", 2, new View.OnClickListener() { public void onClick(View v) {
            try {
                Intent i = new Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_TEXT, Backup.export(wall, wall.sp))
                        .putExtra(Intent.EXTRA_SUBJECT, "TN-HUD settings");
                wall.startActivity(Intent.createChooser(i, "Share TN-HUD settings"));
            } catch (Exception e) { wall.backupStatus.setText("Could not share: " + e.getMessage()); }
        } }));
        cb.addView(rb);
    }

    void diagnosticsCard() {
        // ---- diagnostics
        LinearLayout cdg = wall.card("Diagnostics", null);
        final TextView dg = wall.text("", 14, wall.onSurfaceVar, false);
        dg.setTypeface(MetroShade.mono(wall));
        dg.setTextIsSelectable(true);
        cdg.addView(dg);
        wall.onResumeHooks.add(new Runnable() { public void run() { dg.setText(wall.diagText()); } });
        LinearLayout rdg = wall.row();
        rdg.addView(wall.button("Refresh", 2, new View.OnClickListener() { public void onClick(View v) { dg.setText(wall.diagText()); } }));
        rdg.addView(wall.button("Copy report", 2, new View.OnClickListener() { public void onClick(View v) {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) wall.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("TN-HUD diagnostics", wall.diagText()));
            dg.setText(wall.diagText() + "\n\nCopied.");
        } }));
        cdg.addView(rdg);
        LinearLayout rdg2 = wall.row();
        rdg2.addView(wall.button("Save debug bundle", 2, new View.OnClickListener() { public void onClick(View v) { DebugBundle.save(wall, wall.diagText()); } }));
        cdg.addView(rdg2);
        cdg.addView(wall.body("A zip in Downloads for reporting a fault: this report, TN-HUD's own log, every setting's name (text only as its length) and a picture of the home as drawn now. The picture shows what your home shows; look at it before sending it on."));
    }

    void aboutCard() {
        // ---- about
        LinearLayout c7 = wall.card("About & privacy", null);
        c7.addView(wall.body("Network use, each only while something needs it: weather, rain, cloud, wind, freezing level and air quality from Open-Meteo (rounded coordinates or your city); departures and trips from Entur (Norway), NVBW's EFA (Baden-W\u00fcrttemberg) and Transitous (elsewhere); terrain tiles for the map from the AWS open elevation data (once per tile); place names via Android\u2019s geocoder; the exchange rate from frankfurter.app while abroad; new versions from GitHub once a day (Updates); public holidays from Nager.Date (a country code and a year); Wikipedia's articles near you for the area scan (your position rounded to about 100 m); song lyrics from LRCLIB for the track playing on the lock screen (title, artist, album, length); the on-device model's file from Hugging Face, once, when you set it up; a word\u2019s meanings from the Free Dictionary API when you search \u201cdefine \u2026\u201d; space weather from NOAA SWPC and orbital elements from CelesTrak (these two receive only your IP address). Aurora, twilight, meteors, moon and satellite passes are computed on the phone. No analytics, no accounts."));
        c7.addView(wall.body("On the phone only: calendar, contacts, call log, steps, sensors, GNSS, Bluetooth, Wi-Fi and cell towers seen, usage events, notifications (through TN-HUD Link), Health Connect, and Android\u2019s app-ops record (through Shizuku, for the privacy audit). What TN-HUD learns from them never leaves the phone; Settings \u203a Learning & model \u203a Learning shows it and can forget it."));
        c7.addView(wall.body("On the home screen, taps work like widgets: clock \u2192 alarms, events \u2192 calendar, + \u2192 new event, search \u2192 Google; weather \u2192 weather app if switched on; battery / storage / diagnostics \u2192 settings, devices \u2192 Bluetooth, network \u2192 internet panel as set under Taps (off, tap or double tap). Chips switch views: UTC, DAY / WEEK / MONTH, NOW / 22:00 / PLANETS; the 24 h dial toggles Sun / Moon and the motion graphs 15 s / 60 s."));
        c7.addView(wall.body("Credits: weather Open-Meteo.com (CC BY 4.0). Star data d3-celestial © Olaf Frohn (BSD-3-Clause), Hipparcos / Yale Bright Star. Font JetBrains Mono © The JetBrains Mono Project Authors (SIL OFL 1.1, licence bundled). Space weather: NOAA Space Weather Prediction Center (public domain). Orbital elements: CelesTrak. SGP4 after Vallado et al. (2006). Voyager distances: linear model calibrated to NASA/JPL figures."));
    }

    /** row: headline, what it powers, live status; Allow (runtime dialog, or system page after "don't ask again") / Revoke */
    View permRow(String headline, String what, final String[] req, final String check, final int rc) {
        final LinearLayout r = new LinearLayout(wall);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(wall.px(88));
        r.setPadding(0, wall.px(8), 0, wall.px(8));
        LinearLayout tx = new LinearLayout(wall); tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(wall.text(headline, 16, wall.onSurface, false));
        tx.addView(wall.text(what, 14, wall.onSurfaceVar, false));
        final TextView st = wall.text("", 12, wall.onSurfaceVar, true);
        st.setPadding(0, wall.px(4), 0, 0);
        tx.addView(st);
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final FrameLayout slot = new FrameLayout(wall);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.leftMargin = wall.px(16);
        r.addView(slot, sl);
        wall.onResumeHooks.add(new Runnable() { public void run() {
            boolean on = wall.has(check);
            boolean blocked = !on && wall.sp.getBoolean("asked_" + check, false) && !wall.shouldShowRequestPermissionRationale(check);
            boolean needsCoarse = !on && check.endsWith("BACKGROUND_LOCATION") && !wall.has(wall.P_COARSE);
            st.setText(on ? "✓ Allowed" : needsCoarse ? "Needs approximate location first" : blocked ? "Denied · Allow opens system settings" : "Not allowed");
            st.setTextColor(on ? wall.primary : blocked ? wall.error : wall.onSurfaceVar);
            slot.removeAllViews();
            if (!on) {
                slot.addView(wall.button("Allow", 1, new View.OnClickListener() { public void onClick(View v) {
                    if (check.endsWith("BACKGROUND_LOCATION") && !wall.has(wall.P_COARSE)) { wall.requestPermissions(new String[]{wall.P_COARSE}, 3); return; }
                    boolean blk = wall.sp.getBoolean("asked_" + check, false) && !wall.shouldShowRequestPermissionRationale(check);
                    wall.sp.edit().putBoolean("asked_" + check, true).apply();
                    if (blk) wall.appSettings(); else wall.requestPermissions(req, rc);
                } }));
            } else {
                slot.addView(wall.button(Build.VERSION.SDK_INT >= 33 ? "Revoke" : "Manage", 2, new View.OnClickListener() { public void onClick(View v) {
                    if (Build.VERSION.SDK_INT >= 33) confirmRevoke(revokeSet(check)); else wall.appSettings();
                } }));
            }
        } });
        return r;
    }

    /** revoking a location level also revokes the levels that depend on it */
    String[] revokeSet(String p) {
        if (p.equals(wall.P_COARSE)) return new String[]{wall.P_COARSE, wall.P_FINE, "android.permission.ACCESS_BACKGROUND_LOCATION"};
        return new String[]{p};
    }

    void confirmRevoke(final String[] perms) {
        wall.glass().message("Revoke access?", "TN-HUD will close and restart to apply this; the wallpaper reloads by itself.",
                new String[]{"Cancel", "Revoke"}, new Glass.Pick() {
            public void on(int w) {
                if (w != 1) return;
                try {
                    java.util.List<String> l = new java.util.ArrayList<String>();
                    for (String p : perms) if (wall.has(p)) l.add(p);
                    wall.revokeSelfPermissionsOnKill(l);
                    new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() { public void run() {
                        wall.finishAffinity();
                        android.os.Process.killProcess(android.os.Process.myPid());
                    } }, 400);
                } catch (Throwable e) { wall.appSettings(); }
            }
        }).show();
    }

    String dataStatusText() {
        long now = System.currentTimeMillis();
        long sw = wall.sp.getLong("swUpd", 0);
        java.io.File tf = new java.io.File(wall.getFilesDir(), "tle.txt");
        String a = sw == 0 ? "Space weather (NOAA): not fetched yet; it updates while the HUD is visible and online."
                : "Space weather (NOAA): updated " + wall.ago(now - sw) + " ago.";
        String b = !tf.exists() ? "Orbit data (CelesTrak): not fetched yet; it downloads once a day."
                : "Orbit data (CelesTrak): " + wall.ago(now - tf.lastModified()) + " old.";
        boolean loc = wall.sp.contains("city") || wall.sp.getBoolean("liveloc", false);
        String c = loc ? "Location for sky events: " + (wall.sp.getBoolean("liveloc", false) ? "live" : wall.sp.getString("city", "")) + "."
                : "Location for sky events: none; set a city in Places & weather.";
        return a + "\n" + b + "\n" + c;
    }

    String installedLine() {
        int l = Updates.installed(wall, Link.PKG), i = Updates.installed(wall, Updates.ICONS);
        return "Installed: TN-HUD " + Updates.installed(wall, wall.getPackageName()) + (l >= 0 ? " \u00b7 Link " + l : "") + (i >= 0 ? " \u00b7 Icons " + i : "");
    }
}
