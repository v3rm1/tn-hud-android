package com.tokyonight.hud.live;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.Locale;

/**
 * The faces of the now page's moment tiles (bedtime, sign-in codes, parcels, trips, flights, charging, the week,
 * focus, places, privacy, teach mode and the rest): drawn with the start grid's helpers, kept out of MetroStart so
 * that file stays about the start screen itself. Each tile's rule is in Compose, its tap in MetroStart.tap.
 */
final class NowFaces {
    static android.graphics.Bitmap exploreBmp; static String exploreKey;   // the explorer tile's cells (K_EXPLORE)

    /** draws t when it is one of these kinds; false for any other kind */
    static boolean draw(MetroStart s, MetroStart.Grid g, Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg) {
        final float dp = s.dp, sd = s.sd;
        final HudLauncher l = s.l;
        final SharedPreferences sp = s.sp;
        RectF r = t.r;
        Typeface mono = MetroShade.mono(g.getContext());
        switch (t.kind) {
                case MetroStart.K_BED: {                                      // the next alarm, and the sleep you'd get going now
                    long al = Moments.nextAlarm(g.getContext()), m = (al - System.currentTimeMillis()) / 60000;
                    if (al <= 0) { g.faces.stat(c, t, fg, "--", "BEDTIME", "no alarm set"); return true; }
                    g.faces.stat(c, t, fg, g.hm(al), "ALARM", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{Ops.MIN(m) + " SLEEP", "IF YOU GO NOW"});
                    return true;
                }
                case MetroStart.K_CODE: {                                     // a sign-in code: big, tap copies
                    String[] cd = Moments.code();
                    if (cd == null) { g.faces.stat(c, t, fg, "--", "CODE", "gone"); return true; }
                    g.text(c, cd[0], r.left + 12 * dp, r.top + 12 * dp + (t.size == MetroStart.S_SMALL ? 22 : 44) * sd, t.size == MetroStart.S_SMALL ? 22 : 44, MetroShade.light, Metro.ACCENT, Paint.Align.LEFT);
                    g.text(c, g.fit((cd[1] == null ? "" : cd[1].toUpperCase(Locale.getDefault())) + " \u00b7 TAP TO COPY", 9, mono, r.width() - 24 * dp), r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, Metro.DIM, Paint.Align.LEFT);
                    return true;
                }
                case MetroStart.K_PARCEL: {                                   // a delivery today, or a parcel to pick up
                    int pi = Moments.parcel();
                    if (pi < 0) { g.faces.stat(c, t, fg, "--", "PARCEL", "nothing on its way"); return true; }
                    if (Moments.pickupNote(pi)) {                  // the pickup code big (tap copies it), the station under it
                        String[] pk = Moments.pickup(pi);
                        String ap = Moments.str(Link.nApp, pi).toUpperCase(Locale.getDefault());
                        float bz = t.size == MetroStart.S_SMALL ? 22 : 40;
                        g.text(c, g.fit(pk[0] != null ? pk[0] : "PICK UP", bz, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, r.top + 12 * dp + bz * sd, bz, MetroShade.light, pk[0] != null ? Metro.ACCENT : fg, Paint.Align.LEFT);
                        if (t.size != MetroStart.S_SMALL) g.text(c, g.fit(pk[1] != null ? pk[1] : Moments.str(Link.nText, pi).replace('\n', ' '), 13, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, r.top + 26 * dp + bz * sd, 13, MetroShade.light, Metro.SUB, Paint.Align.LEFT);
                        g.text(c, g.fit(ap + " \u00b7 PICKUP" + (pk[0] != null ? " \u00b7 TAP TO COPY" : ""), 9, mono, r.width() - 24 * dp), r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, Metro.ACCENT, Paint.Align.LEFT);
                        return true;
                    }
                    String app = Moments.str(Link.nApp, pi), win = Moments.window(pi);
                    g.text(c, g.fit(win != null ? win : "today", 26, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, r.top + 38 * dp, 26, MetroShade.light, fg, Paint.Align.LEFT);
                    if (t.size != MetroStart.S_SMALL) g.text(c, g.fit(Moments.str(Link.nText, pi).replace('\n', ' '), 13, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, r.top + 60 * dp, 13, MetroShade.light, Metro.SUB, Paint.Align.LEFT);
                    g.text(c, g.fit(app.toUpperCase(Locale.getDefault()) + " \u00b7 PARCEL", 9, mono, r.width() - 24 * dp), r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, Metro.ACCENT, Paint.Align.LEFT);
                    return true;
                }
                case MetroStart.K_RAIL: {                                     // a trip: departure, platform, delay, coach and seat
                    Moments.Rail rl = Moments.rail();
                    if (rl == null) { g.faces.stat(c, t, fg, "--", "TICKET", "no trip"); return true; }
                    String big = rl.dep > 0 ? g.hm(rl.dep) : "GL " + rl.platform;
                    g.text(c, big, r.left + 12 * dp, r.top + 12 * dp + 34 * sd, 34, MetroShade.light, fg, Paint.Align.LEFT);
                    if (rl.delay > 0) g.text(c, "+" + rl.delay, r.right - 12 * dp, r.top + 12 * dp + 26 * sd, 26, MetroShade.light, Metro.RED, Paint.Align.RIGHT);
                    StringBuilder b = new StringBuilder();
                    if (rl.platform != null && rl.dep > 0) b.append("PLATFORM ").append(rl.platform);
                    if (rl.coach != null) b.append(b.length() > 0 ? " \u00b7 " : "").append("COACH ").append(rl.coach);
                    if (rl.seat != null) b.append(b.length() > 0 ? " \u00b7 " : "").append("SEAT ").append(rl.seat);
                    if (t.size != MetroStart.S_SMALL) g.text(c, g.fit(rl.title, 14, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, r.top + 70 * dp, 14, MetroShade.light, Metro.SUB, Paint.Align.LEFT);
                    g.text(c, g.fit(b.length() > 0 ? b.toString() : "TICKET", 9, mono, r.width() - 24 * dp), r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, Metro.ACCENT, Paint.Align.LEFT);
                    return true;
                }
                case MetroStart.K_LEAVE: {                                    // the next event with a place: when to set off
                    Moments.Leave lv = Moments.leave(g.getContext(), d, false);
                    if (lv == null) { g.faces.stat(c, t, fg, "--", "LEAVE NOW", "no trip ahead"); return true; }
                    long m = (lv.by - System.currentTimeMillis()) / 60000;
                    String km = lv.km < 10 ? String.format(Locale.US, "%.1f KM", lv.km) : Math.round(lv.km) + " KM";
                    String how = lv.trip != null && lv.trip.summary != null ? lv.trip.summary + (lv.trip.platform != null ? " \u00b7 GL " + lv.trip.platform : "") + " \u00b7 ARR " + g.hm(lv.trip.arrive)
                            : km + " \u00b7 " + lv.mode.toUpperCase(Locale.ROOT) + " ~" + Ops.MIN(lv.min);
                    g.faces.stat(c, t, fg, g.hm(lv.by), "LEAVE BY \u00b7 TAP TO GO", t.size == MetroStart.S_SMALL ? new String[0]
                            : new String[]{m <= 0 ? "LEAVE NOW" : "IN " + Ops.MIN(m), how, (lv.title == null ? "" : lv.title.toUpperCase(Locale.getDefault())) + " " + g.hm(lv.start)});
                    return true;
                }
                case MetroStart.K_FLIGHT: {                                   // boarding or departure, gate, flight number, delay
                    Moments.Flight fl = Moments.flight();
                    if (fl == null) { g.faces.stat(c, t, fg, "--", "FLIGHT", "no flight"); return true; }
                    String big = fl.board > 0 ? g.hm(fl.board) : fl.dep > 0 ? g.hm(fl.dep) : "GATE " + fl.gate;
                    java.util.ArrayList<String> L = new java.util.ArrayList<String>();
                    if (fl.gate != null && (fl.board > 0 || fl.dep > 0)) L.add("GATE " + fl.gate);
                    if (fl.board > 0 && fl.dep > 0) L.add("DEPARTS " + g.hm(fl.dep));
                    if (fl.delayed) L.add("DELAYED");
                    g.faces.stat(c, t, fl.delayed ? Metro.RED : fg, big, (fl.board > 0 ? "BOARDING" : fl.dep > 0 ? "DEPARTS" : "FLIGHT") + (fl.no != null ? " \u00b7 " + fl.no : ""),
                            t.size == MetroStart.S_SMALL ? new String[0] : L.toArray(new String[0]));
                    return true;
                }
                case MetroStart.K_CHARGE: {                                   // charging: 80 % and full; else a low battery before a day out
                    if (d == null) { g.faces.stat(c, t, fg, "--", "CHARGING"); return true; }
                    if (!d.charging) {
                        long until = Learn.batteryUntil(g.getContext(), d);
                        g.faces.stat(c, t, d.battery <= 20 ? Metro.RED : fg, d.battery + " %", "CHARGE NOW", t.size == MetroStart.S_SMALL ? new String[0]
                                : new String[]{until > 0 ? "LASTS UNTIL ABOUT " + g.hm(until) : "BEFORE YOU HEAD OUT", d.calN > 0 && !d.calAll[0] ? "FIRST " + g.hm(d.calB[0]) : ""});
                        return true;
                    }
                    long a80 = Moments.at80(g.getContext(), d), full = Moments.toFull(g.getContext());
                    g.faces.stat(c, t, fg, d.battery + " %", "CHARGING", t.size == MetroStart.S_SMALL ? new String[0]
                            : new String[]{a80 == 0 ? "PAST 80 %" : a80 > 0 ? "80 % AT " + g.hm(a80) : "", full > 0 ? "FULL AT " + g.hm(System.currentTimeMillis() + full) : ""});
                    return true;
                }
                case MetroStart.K_UNANS: {                                    // a starred contact waiting for an answer
                    Moments.Unans u = Moments.unanswered(g.getContext());
                    java.util.ArrayList<String[]> wt = Ops.waiting();       // everyone waiting, oldest first: "ANNA 2H · MUM 25M"
                    StringBuilder wl = new StringBuilder();
                    for (String[] w : wt) { if (wl.length() > 0) wl.append(" \u00b7 "); wl.append(w[0]).append(' ').append(w[1]); }
                    if (u == null) {
                        if (wt.isEmpty()) { g.faces.stat(c, t, fg, "--", "UNANSWERED"); return true; }
                        g.faces.stat(c, t, fg, String.valueOf(wt.size()), wt.size() == 1 ? "CHAT WAITING" : "CHATS WAITING", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{wl.toString()});
                        return true;
                    }
                    long h = (System.currentTimeMillis() - u.when) / 3600000L;
                    g.faces.stat(c, t, fg, u.name, u.how, t.size == MetroStart.S_SMALL ? new String[0] : wt.size() > 1 ? new String[]{u.text, Ops.MIN(h * 60) + " AGO", wl.toString()} : new String[]{u.text, Ops.MIN(h * 60) + " AGO"});
                    return true;
                }
                case MetroStart.K_GOLDEN: {                                   // golden hour, and sunset
                    long[] gh = Moments.golden(d);
                    if (gh == null) { g.faces.stat(c, t, fg, "--", "GOLDEN HOUR"); return true; }
                    long nw = System.currentTimeMillis();
                    double cl = Moments.cloudAt(d, gh[1]);
                    long[] rs = Terrain.sun(g.getContext());               // the sun behind the hills, when they hide it earlier
                    boolean hills = rs != null && rs[1] > 0 && rs[3] > 0 && rs[3] - rs[1] >= 2 * 60000L;
                    String bh = Terrain.setBehind;
                    g.faces.stat(c, t, Metro.blend(fg, 0xFFFF9E64, 0.6f), g.hm(hills ? rs[1] : gh[1]), hills ? "SUN BEHIND THE HILLS" : "SUNSET", t.size == MetroStart.S_SMALL ? new String[0]
                            : new String[]{nw >= gh[0] ? "GOLDEN HOUR NOW" : "GOLDEN FROM " + g.hm(gh[0]),
                            hills ? (bh == null ? "" : bh.toUpperCase(Locale.getDefault()) + " \u00b7 ") + (rs[3] - rs[1]) / 60000 + " MIN BEFORE SUNSET" : Double.isNaN(cl) ? "" : "CLOUD " + Math.round(cl) + " %"});
                    return true;
                }
                case MetroStart.K_SKYLINE: {                       // the sun and the moon against the hills
                    long[] su = Terrain.sun(g.getContext()), mo = Terrain.moon(g.getContext());
                    long nw = System.currentTimeMillis();
                    if (t.size != MetroStart.S_SMALL) {                // the next two hours of rain, as a heartbeat over the hills
                        RectF hb = new RectF(r.centerX(), r.top + 12 * dp, r.right - 12 * dp, r.top + 46 * dp);
                        Sky.heartbeat(c, hb, 0xFF7AA2F7, dp);
                        g.text(c, Sky.rainLine() != null ? "RAIN 2 H" : "DRY 2 H", hb.right, hb.bottom + 10 * dp, 8, mono, 0x997AA2F7, Paint.Align.RIGHT);
                    }
                    if (su == null) { g.faces.stat(c, t, fg, "--", "SKYLINE \u00b7 " + Terrain.state); return true; }
                    boolean before = su[1] > nw;
                    String sl = su[1] > 0 ? (before ? "SUN BEHIND THE HILLS " : "SUN WENT BEHIND THE HILLS ") + g.hm(su[1]) + (su[3] > su[1] ? " (" + (su[3] - su[1]) / 60000 + " MIN EARLY)" : "") : "";
                    String ml = mo == null ? "" : mo[0] > 0 && (mo[1] == 0 || mo[0] < mo[1]) ? "MOON OVER THE HILLS " + g.hm(mo[0]) + (mo[2] > 0 && mo[0] > mo[2] ? " (" + (mo[0] - mo[2]) / 60000 + " MIN LATE)" : "")
                            : mo[1] > 0 ? "MOON BEHIND THE HILLS " + g.hm(mo[1]) : "";
                    g.faces.stat(c, t, Metro.blend(fg, 0xFFFF9E64, 0.5f), g.hm(before && su[1] > 0 ? su[1] : su[0] > nw ? su[0] : su[1]), before ? "SUN BEHIND THE HILLS" : "SKYLINE",
                            t.size == MetroStart.S_SMALL ? new String[0] : new String[]{ml, Terrain.setBehind != null && before ? Terrain.setBehind.toUpperCase(Locale.getDefault()) : sl});
                    return true;
                }
                case MetroStart.K_SEASON: {                        // day length, the solstice, frost, snow, a fog sea
                    android.location.Location fx = Places.fix;
                    if (fx == null) { g.faces.stat(c, t, fg, "--", "SEASON"); return true; }
                    long[] dl = Season.daylight(fx.getLatitude(), fx.getLongitude());
                    String fl = Season.fogLine();
                    java.text.SimpleDateFormat dw = Fmt.of("EEE");
                    String fr = (Season.frostAt > 0 ? "FROST " + dw.format(new java.util.Date(Season.frostAt)).toUpperCase(Locale.getDefault()) + String.format(Locale.US, " %.0f\u00b0", Season.frostT) : "NO FROST IN 16 DAYS")
                            + (Season.snowAt > 0 ? " \u00b7 SNOW " + dw.format(new java.util.Date(Season.snowAt)).toUpperCase(Locale.getDefault()) : "");
                    g.faces.stat(c, t, fl != null ? 0xFFC0CAF5 : fg, Season.change(dl[1]), "DAYLIGHT \u00b7 " + Ops.MIN(dl[0] / 60000) + " \u00b7 " + dl[2] + " DAYS TO THE SOLSTICE",
                            t.size == MetroStart.S_SMALL ? new String[0] : new String[]{fr, fl != null ? fl : ""});
                    return true;
                }
                case MetroStart.K_DRIFT: {                         // a photo walk through places you haven't been
                    java.util.ArrayList<Photo.Spot> W = Photo.walk(g.getContext());
                    if (W == null || W.isEmpty()) { g.faces.stat(c, t, fg, "--", W == null ? "PHOTO WALK \u00b7 FINDING SPOTS" : "PHOTO WALK \u00b7 NO SPOTS NEAR"); return true; }
                    long[] gh = Moments.golden(d);
                    java.util.ArrayList<String> L = new java.util.ArrayList<String>();
                    for (int k = 0; k < Math.min(2, W.size()); k++) L.add((W.get(k).view ? "\u25b2 " : "\u25c6 ") + W.get(k).name.toUpperCase(Locale.getDefault()));
                    if (gh != null && gh[0] > System.currentTimeMillis()) L.set(L.size() - 1, "GOLDEN HOUR " + g.hm(gh[0]) + " \u00b7 " + L.get(L.size() - 1));
                    java.util.Collections.reverse(L);
                    g.faces.stat(c, t, fg, String.format(Locale.US, "%.1f KM", Photo.walkKm), "PHOTO WALK \u00b7 " + W.size() + " SPOTS", t.size == MetroStart.S_SMALL ? new String[0] : L.toArray(new String[0]));
                    return true;
                }
                case MetroStart.K_EXPLORE: {                       // the fog of war: blocks with streets, the ones you've been in lit
                    android.location.Location fx = Places.fix;
                    java.util.HashSet<Long> st = fx == null ? null : Explore.streets(g.getContext(), fx.getLatitude(), fx.getLongitude());
                    java.util.HashSet<Long> se = Explore.seen(g.getContext());
                    if (fx != null && t.size != MetroStart.S_SMALL) {
                        long c0 = Explore.cell(fx.getLatitude(), fx.getLongitude());
                        float cs = 4.5f * dp; int nx = (int) ((r.width() - 20 * dp) / cs), ny = (int) ((r.height() - 40 * dp) / cs);
                        float ox = r.centerX() - nx * cs / 2, oy = r.top + 10 * dp;
                        // the cells as an image, drawn again only when you move a cell, see a new one, the streets come in or
                        // the accent changes: looking up thousands of cells on every frame made world stutter
                        String key = c0 + "," + nx + "," + ny + "," + cs + "," + se.size() + "," + System.identityHashCode(st) + "," + Metro.ACCENT;
                        if (exploreBmp == null || !key.equals(exploreKey)) {
                            android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(Math.max(1, Math.round(nx * cs)), Math.max(1, Math.round(ny * cs)), android.graphics.Bitmap.Config.ARGB_8888);
                            Canvas bc = new Canvas(bm);
                            Paint cp = new Paint();
                            for (int yy = 0; yy < ny; yy++) for (int xx = 0; xx < nx; xx++) {
                                long k = (Explore.cy(c0) + ny / 2 - yy) * Explore.M + (Explore.cx(c0) - nx / 2 + xx + 200000L);
                                boolean been = se.contains(k), street = st != null && st.contains(k);
                                if (!been && !street) continue;
                                cp.setColor(been ? (street ? Metro.ACCENT : (Metro.ACCENT & 0x00FFFFFF) | 0x80000000) : 0x22FFFFFF);
                                bc.drawRect(xx * cs + 0.5f, yy * cs + 0.5f, (xx + 1) * cs - 0.5f, (yy + 1) * cs - 0.5f, cp);
                            }
                            cp.setColor(Metro.GREEN); bc.drawCircle((nx / 2 + 0.5f) * cs, (ny / 2 + 0.5f) * cs, 2.6f * dp, cp);
                            if (exploreBmp != null) exploreBmp.recycle();
                            exploreBmp = bm; exploreKey = key;
                        }
                        c.drawBitmap(exploreBmp, ox, oy, null);
                    }
                    int[] sh = Explore.share(g.getContext());
                    String ln = (sh == null ? "READING THE STREETS" : Math.round(sh[0] * 100f / Math.max(1, sh[1])) + " % OF THE STREETS AROUND") + " \u00b7 +" + Explore.newToday(g.getContext()) + " TODAY";
                    if (t.size == MetroStart.S_SMALL) g.faces.stat(c, t, fg, sh == null ? "--" : Math.round(sh[0] * 100f / Math.max(1, sh[1])) + "%", "EXPLORED");
                    else g.text(c, g.fit(ln, 9, mono, r.width() - 24 * dp), r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, Metro.ACCENT, Paint.Align.LEFT);
                    return true;
                }
                case MetroStart.K_STORY: {                         // the place you're passing, from Wikipedia
                    Stories.Story st = Stories.story;
                    if (st == null) { g.faces.stat(c, t, fg, "--", "NEARBY STORY \u00b7 WHILE YOU WALK"); return true; }
                    g.faces.stat(c, t, fg, Math.round(st.dist) + " M", st.title.toUpperCase(Locale.getDefault()), t.size == MetroStart.S_SMALL ? new String[0] : new String[]{st.line, "WIKIPEDIA \u00b7 TAP TO READ"});
                    return true;
                }
                case MetroStart.K_RECIPE: {                        // the film recipe for the light now
                    String lt = Fuji.lightNow(g.getContext());
                    String[] rc = Fuji.recipes(lt).get(0);
                    java.util.HashMap<String, String> v = new java.util.HashMap<String, String>();
                    for (int i = 3; i + 1 < rc.length; i += 2) v.put(rc[i], rc[i + 1]);
                    g.faces.stat(c, t, fg, rc[0], "FILM RECIPE \u00b7 " + lt.toUpperCase(Locale.UK), t.size == MetroStart.S_SMALL ? new String[0] : new String[]{
                            (v.get("Film simulation") + " \u00b7 " + v.get("Dynamic range")).toUpperCase(Locale.UK),
                            ("WB " + v.get("White balance") + " \u00b7 H " + v.get("Highlight") + " S " + v.get("Shadow")).toUpperCase(Locale.UK)});
                    return true;
                }
                case MetroStart.K_ASSIGN: {                        // this week's photo assignment
                    Quests.Q q = Quests.current(g.getContext());
                    g.faces.stat(c, t, fg, Fuji.theme(), "PHOTO ASSIGNMENT \u00b7 THIS WEEK", t.size == MetroStart.S_SMALL ? new String[0]
                            : new String[]{q != null ? ("AT THE SIDE QUEST: " + q.name).toUpperCase(Locale.getDefault()) : "ANYWHERE YOU GO"});
                    return true;
                }
                case MetroStart.K_METER: {                         // an exposure from the light outside (tap to meter for real)
                    String lt = Fuji.lightNow(g.getContext());
                    android.content.SharedPreferences p = Prefs.of(g.getContext());
                    double f = MeterAct.APERTURES[Math.max(0, Math.min(MeterAct.APERTURES.length - 1, p.getInt("mtAp", 4)))];
                    int iso = MeterAct.ISOS[Math.max(0, Math.min(MeterAct.ISOS.length - 1, p.getInt("mtIso", 0)))];
                    double ev = Fuji.evGuess(lt);
                    String fs = f == Math.rint(f) ? String.valueOf((int) f) : String.valueOf(f);
                    g.faces.stat(c, t, fg, Fuji.speed(Fuji.shutter(ev, f, iso, 0)), "LIGHT METER \u00b7 ESTIMATE", t.size == MetroStart.S_SMALL ? new String[0]
                            : new String[]{"F/" + fs + " \u00b7 ISO " + iso + " \u00b7 EV " + Math.round(ev) + " (" + lt.toUpperCase(Locale.UK) + ")", "TAP TO METER WITH THE PHONE"});
                    return true;
                }
                case MetroStart.K_GIG: {                           // this week's three challenges
                    java.util.ArrayList<Gigs.Gig> G = Gigs.shown(g.getContext());
                    int done = 0; for (Gigs.Gig x : G) if (x.done) done++;
                    java.util.ArrayList<String> L = new java.util.ArrayList<String>();
                    for (Gigs.Gig x : G) L.add((x.done ? "\u2713 " : Math.round(Math.min(1, x.have / Math.max(1e-6f, x.need)) * 100) + "% ") + x.text.toUpperCase(Locale.getDefault()));
                    java.util.Collections.reverse(L);
                    g.faces.stat(c, t, done == G.size() && done > 0 ? Metro.GREEN : fg, done + "/" + G.size(), "GIGS THIS WEEK", t.size == MetroStart.S_SMALL ? new String[0] : L.toArray(new String[0]));
                    return true;
                }
                case MetroStart.K_PEAKS: {                         // the most prominent peak in view
                    String tp = Terrain.topPeak(g.getContext());
                    g.faces.stat(c, t, fg, String.valueOf(Terrain.visibleCount()), "PEAKS IN VIEW", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{tp == null ? Terrain.state : tp, "TAP AND LOOK ALONG THE PHONE"});
                    return true;
                }
                case MetroStart.K_PAIR: {                          // two apps that open side by side
                    String[] ks = MetroStart.dec(t.key).split("\\|", 2);
                    HudLauncher.App a = s.app(ks[0]), b = ks.length > 1 ? s.app(ks[1]) : null;
                    String na = a == null ? "?" : a.label.toUpperCase(Locale.getDefault()), nb = b == null ? "?" : b.label.toUpperCase(Locale.getDefault());
                    g.faces.stat(c, t, fg, "\u21C4", "SPLIT", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{na, nb});
                    return true;
                }
                case MetroStart.K_WINDOW: {                        // the next dry stretch, cut by dusk or the next event
                    Outside.Win w = Outside.window(g.getContext(), d);
                    if (w == null) { g.faces.stat(c, t, fg, "--", "DRY WINDOW", Sky.series == null ? "NO RADAR NOWCAST" : "NONE IN 2 H"); return true; }
                    long nw = System.currentTimeMillis(), len = (w.to - w.from) / 60000;
                    String head = w.from <= nw + 60000L ? "DRY NOW \u00b7 TILL " + g.hm(w.to) : "DRY " + g.hm(w.from) + "\u2013" + g.hm(w.to);
                    String why = "rain".equals(w.until) ? "THEN " + Sky.rainSub().toUpperCase(Locale.getDefault())
                            : "dark".equals(w.until) ? "DARK FROM " + g.hm(w.to)
                            : "event".equals(w.until) ? "BUSY FROM " + g.hm(w.to + 10 * 60000L) + (w.event == null ? "" : " \u00b7 " + w.event.toUpperCase(Locale.getDefault()))
                            : "NO RAIN IN SIGHT" + (w.dark ? " \u00b7 DARK" : "");
                    g.faces.stat(c, t, w.rainNow ? 0xFF7AA2F7 : Metro.GREEN, ("open".equals(w.until) ? "2 H+" : len + "'"), head,
                            t.size == MetroStart.S_SMALL ? new String[0] : new String[]{why, Tracker.manual ? "RECORDING" : "TAP TO RECORD THE WALK"});
                    return true;
                }
                case MetroStart.K_RECON: {                         // someone you're overdue with, or Sunday's drift
                    Bonds.Pick p = Bonds.pick(g.getContext());
                    if (p == null) { g.faces.stat(c, t, fg, "--", "RECONNECT"); return true; }
                    String big = p.drift ? p.name : p.name.split("\\s+")[0].toUpperCase(Locale.getDefault());
                    g.faces.stat(c, t, fg, big, p.drift ? "THIS WEEK \u00b7 PEOPLE" : "RECONNECT \u00b7 TAP FOR THEIR DOSSIER", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{p.line1, p.line2});
                    return true;
                }
                case MetroStart.K_VOCAB:                           // flash cards from the day's words
                    g.faces.stat(c, t, fg, "VOCAB", Brain.lang(g.getContext()).toUpperCase(Locale.getDefault()) + " \u00b7 FROM YOUR DAY",
                            t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"SIX WORDS, PICKED ON THIS PHONE", "TAP FOR THE CARDS"});
                    return true;
                case MetroStart.K_HOLIDAY: {                       // a public holiday today, or the next long weekend
                    Holidays.Off o = Holidays.next(g.getContext());
                    if (o == null) { g.faces.stat(c, t, fg, "--", "HOLIDAYS"); return true; }
                    String nm = o.day.name.toUpperCase(Locale.getDefault());
                    if (o.today) {
                        g.faces.stat(c, t, Metro.GREEN, "OFF", "PUBLIC HOLIDAY", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{nm, o.day.local.equals(o.day.name) ? "TAP FOR THE CALENDAR" : o.day.local.toUpperCase(Locale.getDefault())});
                        return true;
                    }
                    java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE d MMM", Locale.UK);
                    long end = o.start + (o.days - 1) * 86400000L;
                    boolean now0 = Days.day(o.start) == Days.day(System.currentTimeMillis());
                    g.faces.stat(c, t, Metro.GREEN, o.days + " DAYS", now0 ? "LONG WEEKEND \u00b7 NOW" : "LONG WEEKEND AHEAD", t.size == MetroStart.S_SMALL ? new String[0]
                            : new String[]{nm, (f.format(new java.util.Date(o.start)) + " \u2013 " + f.format(new java.util.Date(end))).toUpperCase(Locale.UK)});
                    return true;
                }
                case MetroStart.K_SOCIAL: {                        // time with people this week against your usual week
                    Social.Read so = Social.read(g.getContext());
                    if (so == null) { g.faces.stat(c, t, fg, "--", "SOCIAL BATTERY"); return true; }
                    int col = so.battery <= 20 ? 0xFFF7768E : so.battery <= 35 ? 0xFFE0AF68 : fg;
                    g.faces.stat(c, t, col, so.battery + " %", "SOCIAL BATTERY", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{
                            Social.hours(so.weekMin) + " WITH PEOPLE \u00b7 USUAL " + Social.hours(so.usualMin),
                            so.freeFrom > 0 ? "KEEP " + Social.evening(so.freeFrom) + " FREE \u00b7 TAP" : "NO FREE EVENING IN 3 DAYS"});
                    return true;
                }
                case MetroStart.K_YEAR: {                          // this date in earlier years: photos, events, where you walked
                    Chronicle.Year y = Chronicle.yearAgo(g.getContext());
                    if (y == null) { g.faces.stat(c, t, fg, "--", "A YEAR AGO"); return true; }
                    g.faces.stat(c, t, fg, y.big, y.label, t.size == MetroStart.S_SMALL ? new String[0] : new String[]{y.line1, y.line2});
                    return true;
                }
                case MetroStart.K_REPORT: {                        // Sunday: the week against the one before
                    java.util.ArrayList<String[]> R = Report.week(g.getContext());
                    String[] a = R.size() > 0 ? R.get(0) : null, b = R.size() > 1 ? R.get(1) : null;
                    g.faces.stat(c, t, fg, a == null ? "--" : a[1].toUpperCase(Locale.getDefault()), "YOUR WEEK \u00b7 " + (a == null ? "TAP FOR MORE" : a[0].toUpperCase(Locale.getDefault())),
                            t.size == MetroStart.S_SMALL ? new String[0] : new String[]{a == null || a[2].isEmpty() ? "" : a[2].toUpperCase(Locale.getDefault()) + " ON LAST WEEK", b == null ? "" : (b[0] + " " + b[1]).toUpperCase(Locale.getDefault())});
                    return true;
                }
                case MetroStart.K_BRIEF: {                         // the first unlock before noon: the day's range, first event, leaving, overnight
                    String[] b = Day.brief(g.getContext(), d);
                    g.faces.stat(c, t, Metro.ACCENT, b[0], b[1], t.size == MetroStart.S_SMALL ? new String[0] : new String[]{b[2], b[3]});
                    return true;
                }
                case MetroStart.K_SHUT: {                          // evening at home: alarm and sleep left, tomorrow, open to-dos, battery
                    MetroStart ms0 = MetroStart.self;
                    String[] b = Day.shut(g.getContext(), d, ms0 == null ? 0 : ms0.todo().size());
                    g.faces.stat(c, t, b[0].equals("NO ALARM") ? 0xFFE0AF68 : fg, b[0], b[1], t.size == MetroStart.S_SMALL ? new String[0] : new String[]{b[2], b[3], b[4]});
                    return true;
                }
                case MetroStart.K_WALKED: {                        // every walk and run, added up, against places
                    float km = Outside.walked(g.getContext());
                    Outside.Mark ps = Outside.passed(g.getContext(), km), nx = Outside.next(g.getContext(), km);
                    long sn = Outside.since(g.getContext());
                    String big = km >= 100 ? String.format(Locale.US, "%,.0f KM", km) : String.format(Locale.US, "%.1f KM", km);
                    String lab = "ON FOOT" + (sn > 0 ? " SINCE " + Fmt.date("d MMM yyyy", sn).toUpperCase(Locale.getDefault()) : "");
                    g.faces.stat(c, t, Outside.justPassed(g.getContext()) ? Metro.GREEN : fg, big, lab, t.size == MetroStart.S_SMALL ? new String[0] : new String[]{
                            ps == null ? "NO MILESTONE YET" : "PASSED " + ps.name.toUpperCase(Locale.getDefault()) + (km >= 2 * ps.km ? String.format(Locale.US, " \u00d7%d", (int) (km / ps.km)) : ""),
                            nx == null ? "BEYOND THE MOON" : "NEXT " + nx.name.toUpperCase(Locale.getDefault()) + " \u00b7 " + Outside.pct(km, nx)});
                    return true;
                }
                case MetroStart.K_RAIN: {
                    String rl = Sky.rainLine(); long[] rn = Sky.rain;
                    long nw = System.currentTimeMillis();
                    String big = rn == null ? "--" : rn[0] <= nw + 60000L ? (rn[1] == 0 ? "1 H+" : (rn[1] - nw) / 60000 + "'") : (rn[0] - nw) / 60000 + "'";
                    g.faces.stat(c, t, 0xFF7AA2F7, big, rn == null ? "NO RAIN IN 2 H" : rn[0] <= nw + 60000L ? "UNTIL DRY" : "UNTIL RAIN", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{rl == null ? "DRY" : rl, (Places.fix != null && !Sky.germany(Places.fix.getLatitude(), Places.fix.getLongitude()) ? "MET NORWAY" : "DWD") + " RADAR \u00b7 NEXT 2 H"});
                    return true;
                }
                case MetroStart.K_WARN: {
                    java.util.ArrayList<Object[]> W = Sky.warns;
                    if (W.isEmpty()) { g.faces.stat(c, t, fg, "0", "WARNINGS HERE"); return true; }
                    int sv = (Integer) W.get(0)[2];
                    g.faces.stat(c, t, sv >= 3 ? Metro.RED : sv == 2 ? 0xFFFF9E64 : 0xFFE0AF68, String.valueOf(W.size()), "WARNING" + (W.size() == 1 ? "" : "S") + " \u00b7 " + W.get(0)[1],
                            t.size == MetroStart.S_SMALL ? new String[0] : new String[]{String.valueOf(W.get(0)[0]).toUpperCase(Locale.getDefault()), W.size() > 1 ? String.valueOf(W.get(1)[0]).toUpperCase(Locale.getDefault()) : ""});
                    return true;
                }
                case MetroStart.K_ENERGY: {
                    long[] al = Body.alertness(g.getContext());
                    if (al == null || al[0] < 0) { g.faces.stat(c, t, fg, "--", "ALERTNESS"); return true; }
                    g.faces.stat(c, t, fg, al[0] + "", "ALERTNESS \u00b7 MODEL", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"DIP " + g.hm(al[1]) + " \u00b7 BEST " + g.hm(al[2]), "DAYLIGHT " + Body.daylightToday(g.getContext()) + " MIN TODAY"});
                    return true;
                }
                case MetroStart.K_SHIFT: {
                    Object[] sh = Body.shift(g.getContext());
                    if (sh == null) { g.faces.stat(c, t, fg, "--", "HABITS STEADY"); return true; }
                    g.faces.stat(c, t, 0xFFE0AF68, "\u0394", "HABIT SHIFT", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{(String) sh[0], (String) sh[1]});
                    return true;
                }
                case MetroStart.K_FLOOR: {
                    g.faces.stat(c, t, fg, (Body.floor > 0 ? "+" : "") + Body.floor, "FLOOR", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{Body.floorAt == null ? "" : Body.floorAt.toUpperCase(Locale.getDefault()), Body.floorsToday(g.getContext()) + " FLOORS CLIMBED TODAY"});
                    return true;
                }
                case MetroStart.K_SPEND: {
                    Object[] st = Prefs.of(g.getContext()).getBoolean("mindSpend", true) ? Spend.totals(g.getContext()) : null;
                    if (st != null) {                                  // from the on-device model's reading of payment notifications
                        String cu = (String) st[0];
                        g.faces.stat(c, t, fg, Spend.money((Long) st[2], cu), "SPENT THIS WEEK", t.size == MetroStart.S_SMALL ? new String[0]
                                : new String[]{("TODAY " + Spend.money((Long) st[1], cu)).toUpperCase(Locale.getDefault()), ("MONTH " + Spend.money((Long) st[3], cu)).toUpperCase(Locale.getDefault())});
                        if (t.size != MetroStart.S_SMALL) {               // the week day by day: seven bars right of centre, today bright
                            android.graphics.RectF tr = t.r;
                            float tdp = g.ms().dp;
                            int today = (int) ((Spend.dayStart(System.currentTimeMillis()) - Spend.weekStart(System.currentTimeMillis())) / 86400000L);
                            g.faces.bars(c, tr.left + tr.width() * 0.55f, tr.centerY() - 12 * tdp, tr.right - 12 * tdp, tr.centerY() + 12 * tdp, Spend.byDay(g.getContext(), cu), today, fg);
                        }
                        return true;
                    }
                    Object[] ws = Money.weekSum(g.getContext()); java.util.ArrayList<?> cs = (java.util.ArrayList<?>) ws[1];
                    g.faces.stat(c, t, fg, Money.eur((Float) ws[0]), "SPENT THIS WEEK", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{cs.size() > 0 ? String.valueOf(cs.get(0)).toUpperCase(Locale.getDefault()) : "FROM PAYMENT NOTIFICATIONS", cs.size() > 1 ? String.valueOf(cs.get(1)).toUpperCase(Locale.getDefault()) : ""});
                    return true;
                }
                case MetroStart.K_SUBS: {
                    Money.Sub sb = Money.soon(g.getContext());
                    java.util.ArrayList<Money.Sub> all = Money.subs(g.getContext());
                    if (sb == null) { g.faces.stat(c, t, fg, String.valueOf(all.size()), "SUBSCRIPTIONS"); return true; }
                    long dd = Math.max(0, (sb.next - System.currentTimeMillis()) / 86400000L);
                    g.faces.stat(c, t, 0xFFFF9E64, Money.eur(sb.eur), dd == 0 ? "DUE TODAY" : "IN " + dd + " DAY" + (dd == 1 ? "" : "S"), t.size == MetroStart.S_SMALL ? new String[0] : new String[]{sb.shop.toUpperCase(Locale.getDefault()), all.size() + " SUBSCRIPTIONS"});
                    return true;
                }
                case MetroStart.K_PLANE: {
                    Sky.Plane pl = Sky.plane;
                    if (pl == null) { g.faces.stat(c, t, fg, "--", "PLANE OVERHEAD"); return true; }
                    g.faces.stat(c, t, fg, String.format(Locale.US, "%.1f", pl.altKm), "KM UP \u00b7 " + Math.round(pl.km) + " KM AWAY", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"\u2708 " + (pl.route == null || pl.route.isEmpty() ? pl.call : pl.route), "OPENSKY"});
                    return true;
                }
                case MetroStart.K_INSIGHT: {                       // the way into insights
                    g.faces.stat(c, t, fg, "\u25c8", "INSIGHTS", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"SETUP \u00b7 PRIVACY \u00b7 PLACES", "PHONE \u00b7 HABITS"});
                    return true;
                }
                case MetroStart.K_TRAIL: {                         // a trail: live distance, time and climb; else an offer to start one
                    float[] lv = Tracker.live();
                    if (lv == null) { g.faces.stat(c, t, fg, "\u25b6", "TRAIL \u00b7 TAP TO RECORD", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"FROM THE FIRST STEP", "TAP AGAIN TO END"}); return true; }
                    int mn = Math.round(lv[1]);
                    g.faces.stat(c, t, Tracker.manual ? Metro.GREEN : fg, String.format(Locale.US, "%.2f KM", lv[0]), (Tracker.manual ? "TRAIL" : "RECORDING") + " \u00b7 " + mn / 60 + ":" + String.format(Locale.US, "%02d", mn % 60),
                            t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"\u2191 " + Math.round(lv[2]) + " M", Trails.ghost(g.getContext()) != null ? Trails.ghost(g.getContext()) : Tracker.manual ? "TAP TO END" : "AUTO \u00b7 TAP TO KEEP IT GOING"});
                    return true;
                }
                case MetroStart.K_PARK: {                                     // where the car is
                    double[] pk = Life.parked();
                    if (pk == null) { g.faces.stat(c, t, fg, "--", "PARKED"); return true; }
                    long ago = (System.currentTimeMillis() - (long) pk[2]) / 60000;
                    g.faces.stat(c, t, fg, pk[3] >= 1000 ? String.format(Locale.US, "%.1f KM", pk[3] / 1000) : Math.round(pk[3]) + " M", "YOUR CAR \u00b7 TAP TO WALK THERE", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"PARKED " + (ago >= 60 ? ago / 60 + " H " : "") + ago % 60 + " MIN AGO"});
                    return true;
                }
                case MetroStart.K_TRIP: {                                     // far from home
                    String tw = Life.trip(g.getContext());
                    g.faces.stat(c, t, fg, tw == null ? "--" : tw.toUpperCase(Locale.getDefault()), "TRIP", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"FAR FROM HOME", "TAP: YOUR PLACES"});
                    return true;
                }
                case MetroStart.K_LOAD: {                                     // the day's meetings
                    Life.Load ld = Life.load(g.getContext());
                    if (ld == null) { g.faces.stat(c, t, fg, "--", "MEETINGS"); return true; }
                    g.faces.stat(c, t, ld.backToBack >= 2 ? Metro.ORANGE : fg, String.format(Locale.US, "%.1f H", ld.hours), "IN MEETINGS TODAY", t.size == MetroStart.S_SMALL ? new String[0]
                            : new String[]{ld.events + " EVENTS \u00b7 " + ld.backToBack + " BACK-TO-BACK", ld.longestRun >= 2 * 3600000L ? "LONGEST RUN " + ld.longestRun / 3600000L + " H: KEEP A BREAK" : ""});
                    return true;
                }
                case MetroStart.K_FOCUSWIN: {                                 // a stretch that is usually quiet
                    long[] fw = Life.nextFocus(g.getContext());
                    if (fw == null) { g.faces.stat(c, t, fg, "--", "FOCUS WINDOW"); return true; }
                    g.faces.stat(c, t, fg, g.hm(fw[0]), "FOCUS WINDOW \u00b7 UNTIL " + g.hm(fw[1]), t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"USUALLY FEW INTERRUPTIONS", "A GOOD TIME FOR DEEP WORK"});
                    return true;
                }
                case MetroStart.K_SNOOP: {                                    // background use of camera, microphone, location
                    java.util.ArrayList<Privacy.Access> sn = Privacy.snooping(g.getContext());
                    if (sn.isEmpty()) { g.faces.stat(c, t, fg, "--", "PRIVACY"); return true; }
                    Privacy.Access a = sn.get(0);
                    g.faces.stat(c, t, Metro.RED, Privacy.label(g.getContext(), a.pkg), Privacy.opName(a.op).toUpperCase(Locale.ROOT) + " IN THE BACKGROUND", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"AT " + g.hm(a.at) + (sn.size() > 1 ? " \u00b7 +" + (sn.size() - 1) + " MORE" : ""), "TAP: THE AUDIT"});
                    return true;
                }
                case MetroStart.K_UPDATES: {                                  // an update that asks for more
                    Care.Update up = null;
                    for (Care.Update u : Care.updates(g.getContext())) if (!u.added.isEmpty()) { up = u; break; }
                    if (up == null) { g.faces.stat(c, t, fg, "--", "UPDATES"); return true; }
                    g.faces.stat(c, t, Metro.ORANGE, up.label, "UPDATED \u00b7 NEW PERMISSIONS", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{android.text.TextUtils.join(", ", up.added).toLowerCase(Locale.ROOT)});
                    return true;
                }
                case MetroStart.K_ASK: {                                      // teach mode
                    String[] qq = Features.question(g.getContext());
                    g.faces.stat(c, t, Metro.ACCENT, "?", "TEACH \u00b7 TAP TO ANSWER", t.size == MetroStart.S_SMALL || qq == null ? new String[0] : new String[]{qq[1].toUpperCase(Locale.getDefault())});
                    return true;
                }
                case MetroStart.K_DEAD: {                                     // the signal usually drops ahead
                    int m = Senses.deadAhead(g.getContext());
                    g.faces.stat(c, t, Metro.ORANGE, m > 0 ? m + " M" : "--", "NO SIGNAL AHEAD", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"LOAD WHAT YOU NEED NOW"});
                    return true;
                }
                case MetroStart.K_LOOPS: {                                    // quick checks today
                    Life.Loops lp = Life.loops(g.getContext());
                    if (lp == null || lp.top == null) { g.faces.stat(c, t, fg, "--", "QUICK CHECKS"); return true; }
                    g.faces.stat(c, t, fg, lp.topN + "\u00d7", Privacy.label(g.getContext(), lp.top).toUpperCase(Locale.getDefault()) + " CHECKS TODAY", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{String.format(Locale.US, "USUALLY %.0f A DAY", lp.topUsual), "SCREEN ON, ONE APP, OFF AGAIN"});
                    return true;
                }
                case MetroStart.K_SLOT: {                                     // a gap in the calendar, and what is left to do
                    Flow.Slot sl = Flow.slot(g.getContext(), s.todo());
                    if (sl == null) { g.faces.stat(c, t, fg, "--", "FREE SLOT"); return true; }
                    long mn = (sl.to - sl.from) / 60000;
                    g.faces.stat(c, t, fg, g.hm(sl.from), "FREE \u00b7 " + Ops.MIN(mn) + " \u00b7 " + sl.todo.size() + " TO DO",
                            t.size == MetroStart.S_SMALL ? new String[0] : new String[]{sl.todo.get(0), sl.todo.size() > 1 ? sl.todo.get(1) : ""});
                    return true;
                }
                case MetroStart.K_REMIND: {                                   // arrived where a to-do belongs
                    java.util.ArrayList<String> rm = Flow.reminders;
                    if (rm.isEmpty()) { g.faces.stat(c, t, fg, "--", "HERE"); return true; }
                    g.faces.stat(c, t, Metro.ACCENT, rm.get(0), "HERE \u00b7 " + (Flow.lastPlace == null ? "" : Flow.lastPlace.toUpperCase(Locale.getDefault())), t.size == MetroStart.S_SMALL ? new String[0] : new String[]{rm.size() > 1 ? rm.get(1) : "", rm.size() > 2 ? "+" + (rm.size() - 2) + " MORE" : ""});
                    return true;
                }
                case MetroStart.K_DELAY: {                                    // your connection is running late
                    long[] dl = Flow.delay(g.getContext(), Moments.leave(g.getContext(), d, false));
                    if (dl == null) { g.faces.stat(c, t, fg, "--", "ON TIME"); return true; }
                    g.faces.stat(c, t, Metro.RED, "+" + dl[0], "MIN LATE \u00b7 " + Flow.delayLine(Moments.leave(g.getContext(), d, false)).toUpperCase(Locale.getDefault()),
                            t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"DEPARTS " + g.hm(dl[2]), dl[1] == 0 ? "LEAVE A LITTLE LATER" : "AT YOUR STOP"});
                    return true;
                }
                case MetroStart.K_GO: {                                       // about to leave work (or home): one tap to navigate the other way
                    String to = "work".equals(Places.leavingSoon(g.getContext())) ? "HOME" : "WORK";
                    int tm = Learn.trip(g.getContext(), "work".equals(to.toLowerCase(Locale.ROOT)) ? "home" : "work", to.toLowerCase(Locale.ROOT), System.currentTimeMillis());
                    g.faces.stat(c, t, fg, to.equals("HOME") ? "\u2302" : "\u25a3", "GO " + to + " \u00b7 TAP", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{tm > 0 ? "USUALLY " + tm + " MIN" : "", "MAPS NAVIGATION"});
                    return true;
                }
                case MetroStart.K_NAV: {                                      // on the way: the navigation's arrival
                    long[] nv = Moments.navEta();
                    if (nv == null) { g.faces.stat(c, t, fg, "--", "ARRIVAL"); return true; }
                    g.faces.stat(c, t, fg, g.hm(nv[0]), "ARRIVE", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{Ops.MIN(nv[1]) + (nv[2] > 0 ? String.format(Locale.US, " \u00b7 %.1f KM", nv[2] / 1000f) : ""), Situ.nav() >= 0 ? Moments.str(Link.nTitle, Situ.nav()) : ""});
                    return true;
                }
                case MetroStart.K_PATHS: {                                    // the latest path, drawn, and the week's climbing
                    java.util.ArrayList<Tracker.Track> wk = Tracker.week(g.getContext(), 0);
                    float gain = 0; java.util.Calendar kk = java.util.Calendar.getInstance(); kk.setTimeInMillis(Moments.weekStart());
                    for (int q = 0; q < 7; q++) { gain += Tracker.logged(g.getContext(), Moments.dayKey(kk)); kk.add(java.util.Calendar.DAY_OF_YEAR, 1); }
                    if (!wk.isEmpty() && t.size != MetroStart.S_SMALL) {
                        RectF ar = new RectF(r.left + 10 * dp, r.top + 10 * dp, r.right - 10 * dp, r.bottom - 34 * dp);
                        Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG); pp.setStyle(Paint.Style.STROKE); pp.setStrokeWidth(1.6f * dp); pp.setStrokeCap(Paint.Cap.ROUND);
                        pp.setColor((Metro.ACCENT & 0x00FFFFFF) | 0x60000000);
                        double[] bx = Tracker.box(wk);
                        Tracker.draw(c, ar, wk, pp, bx);
                        pp.setColor(Metro.ACCENT); pp.setStrokeWidth(2.2f * dp);
                        Tracker.draw(c, ar, wk.subList(0, 1), pp, bx);
                    }
                    float km = 0; for (Tracker.Track tk : wk) km += tk.km;
                    String rl = Trails.latestLine(g.getContext());   // a route done before: how this run compares
                    g.text(c, g.fit(rl != null ? rl : String.format(Locale.US, "%.1f KM \u00b7 \u2191 %d M THIS WEEK", km, Math.round(gain)), 9, mono, r.width() - 24 * dp), r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, rl != null ? Metro.GREEN : Metro.ACCENT, Paint.Align.LEFT);
                    if (wk.isEmpty() || t.size == MetroStart.S_SMALL) g.text(c, String.valueOf(Math.round(gain)), r.left + 12 * dp, r.top + 44 * dp, 34, MetroShade.light, fg, Paint.Align.LEFT);
                    return true;
                }
                case MetroStart.K_AWAY: {                                     // what came in while away, most important first
                    java.util.ArrayList<Integer> dg = Habits.digest(g.getContext());
                    if (dg.isEmpty()) { g.faces.stat(c, t, fg, "--", "WHILE AWAY"); return true; }
                    java.util.ArrayList<String> L = new java.util.ArrayList<String>();
                    for (int k = 0; k < Math.min(3, dg.size()); k++) {
                        int ni = dg.get(k);
                        L.add(Moments.str(Link.nApp, ni).toUpperCase(Locale.getDefault()) + " \u00b7 " + Moments.str(Link.nTitle, ni) + (Moments.str(Link.nText, ni).isEmpty() ? "" : ": " + Moments.str(Link.nText, ni).replace('\n', ' ')));
                    }
                    java.util.Collections.reverse(L);                 // stat draws its lines bottom-up: the most important on top
                    g.faces.stat(c, t, fg, String.valueOf(dg.size()), "WHILE AWAY \u00b7 TAP FOR THE PANEL", t.size == MetroStart.S_SMALL ? new String[0] : L.toArray(new String[0]));
                    return true;
                }
                case MetroStart.K_ROUTINE: {                                  // a learnt quiet routine, offered once
                    g.faces.stat(c, t, fg, "\u224b", "QUIET ROUTINE", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"YOU SILENCE IT HERE NOW", "TAP: DO IT FOR ME"});
                    return true;
                }
                case MetroStart.K_UNUSUAL: {                                  // an app far beyond its usual today
                    Learn.Unusual u = Learn.unusual(g.getContext());
                    if (u == null) { g.faces.stat(c, t, fg, "--", "UNUSUAL USE"); return true; }
                    long mn = u.today / 60000;
                    // the figure is the time; the app names the label (its name as the big text grew to fill the tile)
                    g.faces.stat(c, t, fg, (mn / 60 > 0 ? (mn / 60) + "h" + (mn % 60 < 10 ? "0" : "") : "") + (mn % 60) + (mn / 60 > 0 ? "" : "m"),
                            u.label.toUpperCase(Locale.getDefault()) + " \u00b7 UNUSUAL TODAY", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{String.format(Locale.US, "%.1f\u00d7 YOUR USUAL DAY", u.ratio)});
                    return true;
                }
                case MetroStart.K_WEEK: {                                     // the week so far
                    Moments.Week wk = Moments.week(g.getContext(), d);
                    if (wk == null) { g.faces.stat(c, t, fg, "--", "THIS WEEK", "adding it up"); return true; }
                    String big = wk.steps >= 10000 ? String.format(Locale.US, "%.1fK", wk.steps / 1000f) : String.valueOf(wk.steps);
                    java.util.ArrayList<String> L = new java.util.ArrayList<String>();
                    if (wk.screen >= 0) {
                        long mn = wk.screen / 60000;
                        String ch = wk.screenPrev > 0 ? String.format(Locale.US, " (%+d %%)", Math.round((wk.screen - wk.screenPrev) * 100f / wk.screenPrev)) : "";
                        L.add("SCREEN " + Ops.MIN(mn) + ch);
                    }
                    if (wk.busiest != null) L.add("BUSIEST " + wk.busiest + " \u00b7 " + wk.busiestN + " EVENTS");
                    float acc = Learn.accuracy(g.getContext());
                    if (acc >= 0) L.add("APPS FOR NOW RIGHT " + Math.round(acc * 100) + " %");
                    int sv = Flow.savedThisWeek(g.getContext());
                    if (sv > 0) L.add("NOW SAVED YOU ~" + sv + " TAPS");
                    g.faces.stat(c, t, fg, big, "STEPS THIS WEEK" + (wk.stepDays > 0 && wk.stepDays < 7 ? " \u00b7 " + wk.stepDays + " DAYS" : ""), t.size == MetroStart.S_SMALL ? new String[0] : L.toArray(new String[0]));
                    return true;
                }
                case MetroStart.K_FOCUS: {                                    // a busy block: focus on, or tap to set it
                    Moments.Busy bz = Moments.busyNow(g.getContext());
                    boolean on = Moments.focusing(g.getContext());
                    long end = on ? Moments.focusUntil(g.getContext()) : bz != null ? bz.end : 0;
                    if (end == 0) { g.faces.stat(c, t, fg, "--", "FOCUS"); return true; }
                    long m = Math.max(0, (end - System.currentTimeMillis()) / 60000);
                    g.faces.stat(c, t, on ? Metro.ACCENT : fg, g.hm(end), on ? "FOCUS ON" : "FOCUS", t.size == MetroStart.S_SMALL ? new String[0]
                            : new String[]{bz != null && bz.title != null ? bz.title.toUpperCase(Locale.getDefault()) : "", on ? m + " MIN LEFT \u00b7 TAP TO END" : "TAP: SILENCE AND HIDE FEEDS"});
                    return true;
                }
                case MetroStart.K_DRY: {                                      // raining now: when it stops
                    if (d == null || d.dryAt == 0) { g.faces.stat(c, t, fg, "--", "DRY SPELL", "not raining"); return true; }
                    if (d.dryAt < 0) { g.faces.stat(c, t, fg, "6 H+", "RAIN", "no dry spell soon"); return true; }
                    long m = Math.max(0, (d.dryAt - System.currentTimeMillis()) / 60000);
                    g.faces.stat(c, t, fg, g.hm(d.dryAt), "DRY FROM", t.size == MetroStart.S_SMALL ? new String[0] : new String[]{"IN " + Ops.MIN(m), "FOR " + (d.dryMin >= 180 ? "3H+" : Ops.MIN(d.dryMin))});
                    return true;
                }
                case MetroStart.K_TRAVEL: {                                   // another time zone than home's: the time here and at home
                    if (d == null || d.locTz == null) { g.faces.stat(c, t, fg, "--", "TRAVEL"); return true; }
                    java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault());
                    f.setTimeZone(java.util.TimeZone.getTimeZone(d.locTz));
                    String here = f.format(new java.util.Date());
                    String zone = d.locTz.substring(d.locTz.lastIndexOf('/') + 1).replace('_', ' ');
                    float rt = Moments.rate(g.getContext());
                    String h = Moments.homeCurrency(g.getContext()), lc = Moments.localCurrency(g.getContext());
                    java.util.ArrayList<String> L = new java.util.ArrayList<String>();
                    java.text.SimpleDateFormat hf = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault());
                    hf.setTimeZone(java.util.TimeZone.getTimeZone(Moments.homeTz(g.getContext())));
                    L.add("HOME " + hf.format(new java.util.Date()));
                    if (!Float.isNaN(rt)) L.add(String.format(Locale.US, "1 %s = %.2f %s", h, rt, lc));
                    if (Moments.roaming(g.getContext())) L.add("ROAMING");
                    g.faces.stat(c, t, fg, here, zone.toUpperCase(Locale.getDefault()), t.size == MetroStart.S_SMALL ? new String[0] : L.toArray(new String[0]));
                    return true;
                }
        }
        return false;
    }
}
