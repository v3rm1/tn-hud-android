package com.tokyonight.hud.live;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Locale;

/**
 * The settings' card for places, and what it asks: a place here, one by address, what a place changes, what you always carry.
 */
final class SettingsWhere {
    private final SetWallpaper wall;
    SettingsWhere(SetWallpaper wall) { this.wall = wall; }

    void placesCard() {
        final LinearLayout plc = wall.card("Places", "Home, work and the places you name: what each one changes and its Wi-Fi. Arrivals are noticed as they happen (Android\u2019s proximity alerts), whatever look you use.");
        wall.devs.addView(wall.switchItem("Device batteries", "Bluetooth devices with the phone (earbuds, watch, car) and their batteries, and where and when the usual ones were last seen. Kept on the phone only.", "dvOn", true, new Runnable() { public void run() {
            if (wall.sp.getBoolean("dvOn", true) && wall.checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != 0) wall.requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, 61);
        } }));
        wall.devs.addView(wall.switchItem("Carry check", "A minute after you leave home Wi-Fi, TN-HUD looks for your usual devices (connected, or found in a short Bluetooth scan) and warns on the lock screen about any that aren't with you. Home is learnt from where the phone spends the night. Earbuds asleep in a closed case may not be found.", "dvCarry", true, new Runnable() { public void run() {
            if (wall.sp.getBoolean("dvCarry", true) && (wall.checkSelfPermission("android.permission.BLUETOOTH_SCAN") != 0 || wall.checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != 0))
                wall.requestPermissions(new String[]{"android.permission.BLUETOOTH_SCAN", "android.permission.BLUETOOTH_CONNECT"}, 62);
        } }));
        {
            LinearLayout br = new LinearLayout(wall);
            br.setOrientation(LinearLayout.HORIZONTAL);
            br.setPadding(wall.px(16), 0, wall.px(16), wall.px(8));
            br.addView(wall.button("This Wi-Fi is home", 2, new View.OnClickListener() { public void onClick(View v) {
                String s = Devices.ssid(wall);
                if (s == null) {
                    Metro.toast(wall, Priv.ready() ? "Not on Wi-Fi" : "Android hides this Wi-Fi's name from TN-HUD (it can with a VPN on): start Shizuku, or use Home is here");
                    return;
                }
                wall.sp.edit().putString("dvHome", s).apply();
                Metro.toast(wall, "Home: " + s);
            } }));
            br.addView(wall.button("What I carry…", 2, new View.OnClickListener() { public void onClick(View v) { carryPicker(); } }));
            wall.devs.addView(br);
        }
        wall.days.addView(wall.switchItem("Side quests", "Every Saturday a named place within 1.5 km you've never been to (a caf\u00e9, park, viewpoint, museum, artwork, bookshop\u2026) becomes your quest; get within 60 m and it's unlocked on your map (search \u201cside quests\u201d). To find places, OpenStreetMap is asked once a week with your position rounded to about 100 m.", "sqOn", true, null));
        wall.days.addView(wall.switchItem("Trips and packing", "Your next trip in the calendar (multi-day events, flights, trains, hotels, \u201cto Oslo\u201d) gets a packing list from the nights, the forecast there, the plug and your past trips, and a brief from Wikivoyage told by the on-device model (search \u201ctrip\u201d). The day before, a nudge. Only the city's name and coordinates leave the phone (Open-Meteo, Wikivoyage, Nager.Date).", "tpOn", true, null));
        wall.cam.addView(wall.switchItem("Postcards", "The day after a trip, its photos: pick one and the on-device model writes a few lines from the trip; send it as a postcard (the photo on card, a stamp and a postmark, saved to Pictures/TN-HUD) or as the photo with the text, with WhatsApp, Signal or anything else. Also Share \u203a Postcard in Samsung Gallery, or search \u201cpostcard\u201d.", "pgOn", true, null));
        wall.cam.addView(wall.switchItem("Fujifilm camera", "A film-simulation recipe for the light outside now and a light meter (search \u201cfilm recipe\u201d, \u201clight meter\u201d), a weekly photo assignment with the side quest, a note when Fujifilm puts out new X-T50 firmware, and the camera kit on trip packing lists when you've shot with it in the last 60 days.", "fjOn", true, null));
        wall.cam.addView(wall.switchItem("Where each photo was taken", "The camera has no GPS: when its JPEGs (DSCF\u2026) reach the phone, TN-HUD finds where you were at each shutter time from your paths and a light log of the phone's position (kept 60 days, on the phone only) and, after Android asks you once per batch, writes it into the photos, so Samsung Gallery shows them on its map. Photos that already have a position are left alone.", "gtOn", true, null));
        wall.cam.addView(wall.switchItem("Stars tonight", "On the Photo Assist page: tonight's dark, moonless and clear hours, when the Milky Way's core is up, and the longest exposure before stars trail (NPF rule for the X-T50); a note from 15:00 when an hour or more is clear.", "fjAstro", true, null));
        wall.days.addView(wall.switchItem("Flight mode by itself", "On at take-off, off after landing, from the barometer: a plane's cabin climbs to about 2,000 m of pressure within minutes, and comes back down on landing. Only with a flight in an airline, travel or Wallet notification, or after take-off speed, so a cable car doesn't count. Switches with Shizuku; without it, a notification takes you to the setting. It is only switched off again if TN-HUD switched it on.", "afOn", true, null));
        wall.days.addView(wall.switchItem("Out of the window", "During a flight, a quiet notification names the town below and the cities, peaks and lakes to the left and right. The day before you fly, OpenStreetMap is asked once for what lies along the route (only that corridor, rounded to about 10 km, is sent); in the air the GPS does the rest, offline.", "wsOn", true, null));
        wall.days.addView(wall.switchItem("Jet-lag plan", "Before a trip 3 hours or more away in time, bed and the alarm move an hour a day towards it (up to 3 days; going east the smart alarm rings earlier). Once you're there, a morning note says when to get daylight and when to keep it dim, until your body clock has caught up.", "jlOn", true, null));
        wall.days.addView(wall.switchItem("Weekend plan", "Friday afternoon, a plan for Saturday and Sunday: a walk in the driest free hours, dinner somewhere open, and someone you haven't seen in a while to ask, with ADD, SWAP, GO and INVITE (search \u201cweekend\u201d). Your position, rounded to about 1 km, goes to Open-Meteo; places come from OpenStreetMap.", "wkOn", true, null));
        wall.days.addView(wall.switchItem("Week ahead", "Sunday from 17:00: the coming week's days, events (JOIN for Teams, Zoom and Meet links), weather, bins, bills, birthdays and trips, with one line on it (search \u201cweek ahead\u201d).", "waOn", true, null));
        wall.days.addView(wall.switchItem("Smart alarm", "When the morning needs more time (snow or ice, heavy rain, an early first event, or an RNV or DB disruption before you leave), TN-HUD rings up to 45 minutes before your alarm, which stays as it is (Clock, Sleep Cycle\u2026). The night before, a notification with UNDO.", "saOn", true, null));
        wall.ears.addView(wall.switchItem("Morning radio", "The first time Bluetooth headphones connect between 05:00 and 11:00, a one-minute briefing read aloud: weather and what to wear, your first event, bins, bills, trips, this week's side quest; written by the on-device model as a radio host when Ask is on. Music pauses for it; a press on the headphones stops it. Search \u201cradio\u201d to hear it now.", "radOn", true, null));
        wall.ears.addView(wall.switchItem("Messages in your ears", "With headphones on and the screen off, new messages are read out quietly (\u201cAnna on WhatsApp: running ten minutes late\u201d); music ducks under them, a press on the headphones stops it. Never secret or lock-hidden ones, not during Do Not Disturb, focus or a call.", "earOn", true, null));
        plc.addView(wall.switchItem("Loud outside work", "When you leave work (more than 200 m from it), the ringer goes back to sound (not silent or vibrate; the volume stays as it is). Only on the way out: silencing the phone elsewhere still sticks.", "rgLoud", true, null));
        plc.addView(wall.text("Home and work drive departures, leave-now, the carry check, loud outside work and place to-dos (\u201ckeys @home\u201d). Set them here (while you're there, or by address), or let TN-HUD learn them: home from the Wi-Fi the phone sleeps on, work from weekday hours. Being on a place's Wi-Fi counts as being there. Google's saved Home and Work can't be read by other apps.", 13, wall.onSurfaceVar, false));
        final TextView placeState = wall.text(Places.describe(wall, "home") + "\n" + Places.describe(wall, "work"), 13, wall.onSurface, false);
        placeState.setPadding(wall.px(16), wall.px(4), wall.px(16), wall.px(4));
        plc.addView(placeState);
        final Runnable placeRefresh = new Runnable() { public void run() { placeState.setText(Places.describe(wall, "home") + "\n" + Places.describe(wall, "work")); } };
        {
            LinearLayout pr = new LinearLayout(wall);
            pr.setOrientation(LinearLayout.HORIZONTAL);
            pr.setPadding(wall.px(16), 0, wall.px(16), wall.px(8));
            for (final String w : new String[]{"home", "work"}) {
                final String cap = w.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + w.substring(1);
                pr.addView(wall.button(cap + " is here", 2, new View.OnClickListener() { public void onClick(View v) {
                    Metro.toast(wall, "Finding where you are\u2026");
                    Places.now(wall, new Places.Got() { public void on(android.location.Location f) {
                        if (f == null) { Metro.toast(wall, "No location fix: is location on? Or set it by address"); return; }
                        Places.set(wall, w, f);
                        String s = Devices.ssid(wall);              // this Wi-Fi is the place's too
                        if (s != null) wall.sp.edit().putString("home".equals(w) ? "dvHome" : "plWifi_work", s).apply();
                        Metro.toast(wall, cap + " set (\u00b1" + Math.round(f.getAccuracy()) + " m)" + (s == null ? "" : " \u00b7 Wi-Fi " + s));
                        placeRefresh.run();
                    } });
                } }));
                pr.addView(wall.button(cap + " address\u2026", 2, new View.OnClickListener() { public void onClick(View v) { placeAddress(w, placeRefresh); } }));
            }
            pr.addView(wall.button("Forget both", 2, new View.OnClickListener() { public void onClick(View v) {
                wall.sp.edit().remove("pl_home").remove("pl_work").remove("plL_home").remove("plL_work").remove("plAcc_home").remove("plAcc_work")
                        .remove("plWifi_work").remove("plWN").remove("dvHome").remove("dvNights").apply();
                Metro.toast(wall, "Home and work forgotten");
                placeRefresh.run();
            } }));
            android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(wall);
            hsv.setHorizontalScrollBarEnabled(false);
            hsv.addView(pr);
            plc.addView(hsv);
            // ---- your places and what each does: tap one for its profile
            plc.addView(wall.text("Places and profiles: tap a place to choose what changes there (ringer, Do Not Disturb, the home view, the lock look); it changes back when you leave. Name other places while you're there.", 13, wall.onSurfaceVar, false));
            final LinearLayout spotBox = new LinearLayout(wall); spotBox.setOrientation(LinearLayout.VERTICAL);
            plc.addView(spotBox);
            final Runnable[] spotFill = new Runnable[1];
            spotFill[0] = new Runnable() { public void run() {
                spotBox.removeAllViews();
                for (final String pl : Spots.places(wall)) {
                    TextView t = wall.text(pl.substring(0, 1).toUpperCase(java.util.Locale.getDefault()) + pl.substring(1) + " \u00b7 " + Spots.describe(wall, pl), 14, wall.onSurface, false);
                    t.setPadding(wall.px(16), wall.px(10), wall.px(16), wall.px(10));
                    t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { profileDialog(pl, spotFill[0]); } });
                    spotBox.addView(t);
                }
            } };
            spotFill[0].run();
            LinearLayout sr = new LinearLayout(wall); sr.setPadding(wall.px(16), 0, wall.px(16), wall.px(8));
            sr.addView(wall.button("A place here\u2026", 2, new View.OnClickListener() { public void onClick(View v) { placeHere(spotFill[0]); } }));
            plc.addView(sr);
            trusted(plc);
            plc.addView(wall.switchItem("Notice arrivals at once", "Android watches a 200 m circle round each place and wakes TN-HUD when you cross it, so a place's profile and the carry check don't wait for you to open the phone. State: " + Fences.state(wall) + ".", "gfOn", true, new Runnable() { public void run() {
                Fences.arm(wall);
                if (wall.sp.getBoolean("gfOn", true) && wall.checkSelfPermission("android.permission.ACCESS_BACKGROUND_LOCATION") != 0) {
                    if (wall.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") != 0) wall.requestPermissions(new String[]{"android.permission.ACCESS_FINE_LOCATION"}, 63);
                    else wall.requestPermissions(new String[]{"android.permission.ACCESS_BACKGROUND_LOCATION"}, 64);   // Android opens its page: choose "Allow all the time"
                }
            } }));
            final TextView cm0 = wall.text(Commute.describe(wall), 13, wall.onSurfaceVar, false);
            cm0.setPadding(wall.px(16), wall.px(4), wall.px(16), wall.px(8));
            plc.addView(wall.switchItem("Commute", "TN-HUD learns the stop you leave from and when, per weekday. On those mornings the lock screen shows its next departures before you leave, and a notification warns when they run late.", "cmOn", true, null));
            plc.addView(cm0);
            plc.addView(wall.switchItem("Tomorrow card", "From 19:00 the home and lock screen show tomorrow: the first event, when you usually leave, overlapping events, what to wear and rain when you leave, and the first free hour. Needs calendar access.", "tmOn", true, null));
            plc.addView(wall.switchItem("Live Updates", "Kitchen timers, a focus session and the way to an event (from half an hour before you have to leave) count down in Android's Live Updates: Samsung's Now Bar, the lock screen and its status bar. Needs Android 16.", "luOn", true, new Runnable() {
                public void run() { LiveUp.focus(wall); Kitchen.running(wall); }
            }));
        plc.addView(wall.switchItem("Leave-by alert", "A notification \"Leave in 6 min\" for the next connection to your destination, at home and at work: the departure minus the walk to the stop. Needs a destination (below, or guessed from the time) in Norway or Baden-W\u00fcrttemberg.", "lbOn", true, null));
            final LinearLayout trd = new LinearLayout(wall);
            trd.setOrientation(LinearLayout.VERTICAL);
            trd.setPadding(0, wall.px(10), 0, wall.px(10));
            trd.addView(wall.text("Transit destination", 16, wall.onSurface, false));
            final TextView trdCur = wall.text("", 14, wall.primary, false);
            trd.addView(trdCur);
            trd.addView(wall.text("The departures become your next connections to there, with arrival times. Say home, work or a stop's name; empty guesses from the time and where you are (a weekday morning: work; the evening: home); off shows every line from the stop. Norway and Baden-W\u00fcrttemberg.", 13, wall.onSurfaceVar, false));
            final Runnable trdPaint = new Runnable() { public void run() { String v = wall.sp.getString("trDest", "").trim(); trdCur.setText(v.isEmpty() ? "guess from the time and place" : v); } };
            trdPaint.run();
            trd.setBackground(wall.ripple(new ColorDrawable(Color.TRANSPARENT), 0, wall.onSurface));
            trd.setClickable(true);
            trd.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                PageView.ask(wall, "Transit destination", "home, work, a stop's name, off, or empty", wall.sp.getString("trDest", ""), android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() { public void on(String s) {
                    wall.sp.edit().putString("trDest", s.trim()).apply(); Transit.triedAt = 0; trdPaint.run();
                } });
            } });
            plc.addView(trd);
        }
    }

    /** kind 0 filled, 1 tonal, 2 outlined; 40 dp tall, fully rounded, labelLarge */
    /** mark the devices the carry check always expects (others are learnt from your departures) */
    void carryPicker() {
        Devices.load(wall);
        try { Devices.refresh(wall); } catch (Throwable ignored) { }    // names and kinds as Bluetooth reports them now
        final java.util.ArrayList<Devices.D> all = Devices.list();
        if (all.isEmpty()) { Metro.toast(wall, "No Bluetooth devices seen yet"); return; }
        // one row per name: earbuds that use two Bluetooth addresses are one thing to carry
        final java.util.ArrayList<String> keys = new java.util.ArrayList<String>();
        final java.util.ArrayList<java.util.ArrayList<Devices.D>> groups = new java.util.ArrayList<java.util.ArrayList<Devices.D>>();
        for (Devices.D d : all) {
            String k = d.name == null ? d.addr : d.name;
            int i = keys.indexOf(k);
            if (i < 0) { keys.add(k); groups.add(new java.util.ArrayList<Devices.D>()); i = keys.size() - 1; }
            groups.get(i).add(d);
        }
        String[] names = new String[keys.size()]; final boolean[] on = new boolean[keys.size()];
        for (int i = 0; i < names.length; i++) {
            Devices.D d0 = groups.get(i).get(0);
            int kind = d0.kind; for (Devices.D d : groups.get(i)) if (d.kind != Devices.K_OTHER) kind = d.kind;
            names[i] = keys.get(i) + "  \u00b7  " + Devices.KIND[kind].toLowerCase(java.util.Locale.ROOT);
            for (Devices.D d : groups.get(i)) if (d.carry) on[i] = true;
        }
        wall.glass().multi("What I carry", names, on, new String[]{"Cancel", "Save"}, new Glass.Multi() { public void on(boolean[] ch) {
            for (int i = 0; i < ch.length; i++) for (Devices.D d : groups.get(i)) d.carry = ch[i];
            Devices.save(wall);
        } }).show();
    }

    /** several related switches as one row: "4 of 6 on"; tap for the list (the shared pop-up) */
    /** name the place you're at (its fix, and its Wi-Fi when on one) */
    /** more Wi-Fis and addresses, for home, work and the others, or only trusted (Trust) */
    private void trusted(LinearLayout plc) {
        plc.addView(wall.text("More Wi-Fis and addresses: a second home, the office's other network. Each counts as a place, or is only trusted: then Wi-Fi without a VPN is no issue there. A Wi-Fi is known by its name only, so an open one is better left out. Tap one to take it away.", 13, wall.onSurfaceVar, false));
        final LinearLayout box = new LinearLayout(wall); box.setOrientation(LinearLayout.VERTICAL); plc.addView(box);
        final Runnable[] fill = new Runnable[1];
        fill[0] = new Runnable() { public void run() {
            box.removeAllViews();
            for (final Spots.Spot s : Trust.all(wall)) {
                TextView t = wall.text(Trust.say(s), 14, wall.onSurface, false);
                t.setPadding(wall.px(16), wall.px(10), wall.px(16), wall.px(10));
                t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    wall.glass().message("Take it away?", Trust.say(s), new String[]{"Cancel", "Take away"}, new Glass.Pick() { public void on(int w) { if (w == 1) { Trust.remove(wall, s); fill[0].run(); } } }).show();
                } });
                box.addView(t);
            }
        } };
        fill[0].run();
        LinearLayout r = new LinearLayout(wall); r.setPadding(wall.px(16), 0, wall.px(16), wall.px(8));
        r.addView(wall.button("This Wi-Fi", 2, new View.OnClickListener() { public void onClick(View v) {
            String s = Devices.ssid(wall);
            if (s == null) { Metro.toast(wall, Priv.ready() ? "Not on Wi-Fi" : "Android hides this Wi-Fi's name: start Shizuku, or type it"); return; }
            countsAs(s, null, fill[0]);
        } }));
        r.addView(wall.button("A Wi-Fi\u2026", 2, new View.OnClickListener() { public void onClick(View v) {
            PageView.ask(wall, "Wi-Fi", "its name, exactly", "", android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() { public void on(String s) { if (!s.trim().isEmpty()) countsAs(s.trim(), null, fill[0]); } });
        } }));
        r.addView(wall.button("An address\u2026", 2, new View.OnClickListener() { public void onClick(View v) {
            PageView.ask(wall, "Address", "street, town", "", android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() { public void on(final String s) {
                if (s.trim().isEmpty()) return;
                Bg.thread(new Runnable() { public void run() {
                    final double[] at = Trust.find(wall, s.trim());
                    wall.runOnUiThread(new Runnable() { public void run() { if (at == null) Metro.toast(wall, "Address not found"); else countsAs(null, at, fill[0]); } });
                } }).start();
            } });
        } }));
        plc.addView(r);
    }

    private void countsAs(final String ssid, final double[] at, final Runnable after) {
        final ArrayList<String> as = Spots.places(wall);
        if (at == null) as.add(Trust.ONLY);
        String[] say = new String[as.size() + 1];
        for (int i = 0; i < as.size(); i++) say[i] = as.get(i).equals(Trust.ONLY) ? "nothing, only trusted" : as.get(i);
        say[as.size()] = "a new place\u2026";
        wall.glass().list((ssid == null ? "The address" : ssid) + " counts as", say, -1, new Glass.Pick() { public void on(int w) {
            if (w < as.size()) { put(as.get(w), ssid, at, after); return; }
            PageView.ask(wall, "A new place", "cabin, mum's\u2026", "", android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() { public void on(String s) { if (!Spots.clean(s).isEmpty()) put(s, ssid, at, after); } });
        } }).show();
    }
    private void put(String as, String ssid, double[] at, Runnable after) { Metro.toast(wall, Trust.add(wall, as, ssid, at == null ? Double.NaN : at[0], at == null ? Double.NaN : at[1])); after.run(); }

    void placeHere(final Runnable after) {
        Glass gl = wall.glass();
        final android.widget.EditText e = gl.field("");
        e.setSingleLine(true); Metro.shrinkable(e); e.setHint("gym, cabin, mum's\u2026");
        gl.sheet("Name this place", "PLACE", gl.padded(e), new String[]{"Cancel", "Save"}, new Glass.Pick() {
            public void on(int w) {
                if (w != 1) return;
                final String n = Spots.clean(e.getText().toString());
                if (n.isEmpty() || n.equals("home") || n.equals("work")) { Metro.toast(wall, "Give it another name"); return; }
                Metro.toast(wall, "Finding where you are\u2026");
                Places.now(wall, new Places.Got() { public void on(android.location.Location f) {
                    if (f == null) { Metro.toast(wall, "No location fix: is location on?"); return; }
                    String s = Devices.ssid(wall);
                    if (s != null && (s.equals(Places.wifiOf(wall, "home")) || s.equals(Places.wifiOf(wall, "work")))) s = null;   // home's Wi-Fi stays home's
                    Spots.add(wall, n, f, s);
                    Metro.toast(wall, "Saved " + n + " (\u00b1" + Math.round(f.getAccuracy()) + " m)" + (s == null ? "" : " \u00b7 Wi-Fi " + s));
                    after.run();
                } });
            }
        }).show();
    }

    /** a place's profile: each row cycles through its choices when tapped */
    void profileDialog(final String place, final Runnable after) {
        LinearLayout box = new LinearLayout(wall); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(wall.px(20), wall.px(8), wall.px(20), wall.px(8));
        final Object[][] rows = {
                {"Ringer", "Ringer", Spots.RINGER, new String[]{"leave as is", "learn what I choose here", "sound", "vibrate", "silent"}},
                {"Dnd", "Do Not Disturb", Spots.DND, new String[]{"leave as is", "on", "off"}},
                {"View", "Home shows", Spots.VIEW, new String[]{"leave as is", "NOW", "WORLD", "FOCUS", "OPS"}}};
        for (final Object[] r : rows) {
            final TextView t = wall.text("", 15, wall.onSurface, false);
            t.setPadding(0, wall.px(12), 0, wall.px(12));
            final Runnable lab = new Runnable() { public void run() {
                String[] vals = (String[]) r[2], names = (String[]) r[3];
                String v = Spots.get(wall, (String) r[0], place);
                int i = java.util.Arrays.asList(vals).indexOf(v); if (i < 0) i = 0;
                t.setText(r[1] + ": " + (names != null ? names[i] : vals[i].isEmpty() ? "leave as is" : vals[i]));
            } };
            lab.run();
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                String[] vals = (String[]) r[2];
                int i = java.util.Arrays.asList(vals).indexOf(Spots.get(wall, (String) r[0], place));
                String nv = vals[(Math.max(0, i) + 1) % vals.length];
                wall.sp.edit().putString("pf" + r[0] + "_" + place, nv).apply();
                lab.run();
            } });
            box.addView(t);
        }
        final Glass g = new Glass(wall, true, null);
        String ttl = place.substring(0, 1).toUpperCase(java.util.Locale.getDefault()) + place.substring(1);
        final boolean canForget = !"home".equals(place) && !"work".equals(place);
        String[] btns = canForget ? new String[]{"Forget place", "Done"} : new String[]{"Done"};
        g.sheet(ttl, "PLACE PROFILE", box, btns, new Glass.Pick() { public void on(int w) {
            if (canForget && w == 0) Spots.remove(wall, place);
            after.run();
        } }).show();
    }

    /** home or work from a typed address (Android's geocoder) */
    void placeAddress(final String which, final Runnable after) {
        final Glass g = new Glass(wall, true, null);
        final android.widget.EditText e = g.field("");
        e.setHint("street, town");
        e.setSingleLine(true); Metro.shrinkable(e);
        LinearLayout wrap = new LinearLayout(wall); wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(wall.px(16), wall.px(8), wall.px(16), wall.px(8)); wrap.addView(e);
        g.sheet(which.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + which.substring(1) + " address", "PLACE // ADDRESS", wrap, new String[]{"Cancel", "Set"}, new Glass.Pick() { public void on(int b) {
            if (b != 1) return;
            final String q = e.getText().toString().trim();
            if (q.isEmpty()) return;
            Bg.thread(new Runnable() { public void run() {
                android.location.Address a = null;
                try {
                    java.util.List<android.location.Address> L = new android.location.Geocoder(wall, java.util.Locale.getDefault()).getFromLocationName(q, 1);
                    if (L != null && !L.isEmpty()) a = L.get(0);
                } catch (Throwable ignored) { }
                final android.location.Address f = a;
                wall.runOnUiThread(new Runnable() { public void run() {
                    if (f == null) { Metro.toast(wall, "Address not found"); return; }
                    Places.set(wall, which, f.getLatitude(), f.getLongitude());
                    Metro.toast(wall, "Set: " + (f.getMaxAddressLineIndex() >= 0 ? f.getAddressLine(0) : q));
                    after.run();
                } });
            } }).start();
        } }).show();
    }

    void updateLocStatus() {
        if (wall.locStatus == null) return;
        boolean fg = wall.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == 0;
        boolean bgp = Build.VERSION.SDK_INT < 29 || wall.checkSelfPermission("android.permission.ACCESS_BACKGROUND_LOCATION") == 0;
        if (!wall.sp.getBoolean("liveloc", false)) { wall.locStatus.setText("Live location off · using the saved city"); wall.locStatus.setTextColor(wall.onSurfaceVar); }
        else if (!fg) { wall.locStatus.setText("Location not allowed"); wall.locStatus.setTextColor(wall.error); }
        else if (!bgp) { wall.locStatus.setText("Allowed only while in use · set “all the time” in Permissions"); wall.locStatus.setTextColor(wall.error); }
        else { wall.locStatus.setText("Live location ready"); wall.locStatus.setTextColor(wall.primary); }
    }
}
