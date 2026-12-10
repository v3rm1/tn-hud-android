package com.tokyonight.hud.live;

  import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

  /**
   * The faces of start's tiles, out of MetroStart.Grid to keep that class to its layout, touch and motion: music,
   * photos, system and sky readings, places, fast travel, the minimap, apps and the rest. Each face draws into the
   * grid's canvas with the grid's paints and text helpers (g).
   */
  final class TileFaces {
      final MetroStart.Grid g;

      TileFaces(MetroStart.Grid g) { this.g = g; }

      // ---- music: play state, title, artist, progress
    final Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final android.graphics.Rect asrc = new android.graphics.Rect();

    /** photos: the newest pictures in the gallery, one at a time, cross-fading to the next every 9 s */
    void photo(Canvas c, MetroStart.Tile t, int fg) {
        RectF r = t.r;
        if (!g.ms().photos.allowed()) {
            g.text(c, "photos", r.left + 10 * g.ms().dp, r.top + 10 * g.ms().dp + 22 * g.ms().sd, 26, MetroShade.light, fg, Paint.Align.LEFT);
            g.text(c, g.fit("tap to allow", 10, g.ms().l.mono, r.width() - 20 * g.ms().dp), r.left + 10 * g.ms().dp, r.bottom - 10 * g.ms().dp, 10, g.ms().l.mono, g.dim(fg, 0.7f), Paint.Align.LEFT);
            return;
        }
        long wait = g.ms().photos.tick(Math.round(Math.max(r.width(), r.height())));
        g.nextWake = Math.min(g.nextWake, wait);
        float f = g.ms().photos.fade();
        if (g.ms().photos.cur != null) cover(c, g.ms().photos.cur, r, 255);
        if (g.ms().photos.nxt != null && f > 0) cover(c, g.ms().photos.nxt, r, Math.round(255 * f));
        if (g.ms().photos.cur == null && g.ms().photos.nxt == null)
            g.text(c, g.ms().photos.none ? "no photos" : "\u2026", r.left + 10 * g.ms().dp, r.top + 10 * g.ms().dp + 22 * g.ms().sd, 22, MetroShade.light, fg, Paint.Align.LEFT);
        ap.setShader(new android.graphics.LinearGradient(0, r.bottom - 34 * g.ms().dp, 0, r.bottom, 0x00000000, 0x99000000, android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(r.left, r.bottom - 34 * g.ms().dp, r.right, r.bottom, ap);
        ap.setShader(null);
        g.bold(c, "PHOTOS", r.left + 8 * g.ms().dp, r.bottom - 8 * g.ms().dp, 10, 0xFFFFFFFF, Paint.Align.LEFT);
    }

    /** centre-crop a bitmap into r at the given alpha */
    void cover(Canvas c, android.graphics.Bitmap b, RectF r, int alpha) {
        if (b.isRecycled()) return;
        float s = Math.max(r.width() / b.getWidth(), r.height() / b.getHeight());
        float sw = r.width() / s, sh = r.height() / s;
        asrc.set(Math.round((b.getWidth() - sw) / 2), Math.round((b.getHeight() - sh) / 2), Math.round((b.getWidth() + sw) / 2), Math.round((b.getHeight() + sh) / 2));
        ap.setAlpha(alpha);
        c.drawBitmap(b, asrc, r, ap);
        ap.setAlpha(255);
    }

    /** music: album art (TN-HUD Link 3+) filling the tile under a dark fade, play state, title, artist, progress */
    void music(Canvas c, MetroStart.Tile t, int fg, long now) {
        RectF r = t.r;
        float x = r.left + 12 * g.ms().dp, w = r.width() - 24 * g.ms().dp;
        boolean on = Link.mediaActive();
        android.graphics.Bitmap art = on ? Link.mArt : null;
        if (art != null && !art.isRecycled()) {
            float s = Math.max(r.width() / art.getWidth(), r.height() / art.getHeight());   // centre crop
            float sw = r.width() / s, sh = r.height() / s;
            asrc.set(Math.round((art.getWidth() - sw) / 2), Math.round((art.getHeight() - sh) / 2), Math.round((art.getWidth() + sw) / 2), Math.round((art.getHeight() + sh) / 2));
            c.drawBitmap(art, asrc, r, ap);
            ap.setShader(new android.graphics.LinearGradient(0, r.top, 0, r.bottom, new int[]{0x33000000, 0x22000000, 0xCC000000}, new float[]{0f, 0.45f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(r, ap);
            ap.setShader(null);
            fg = 0xFFFFFFFF;
        } else {
            g.p.setStyle(Paint.Style.STROKE); g.p.setStrokeWidth(Math.max(1, g.ms().dp)); g.p.setColor(g.dim(fg, 0.25f));
            int k = c.save();
            c.rotate(45, r.right, r.top);
            c.drawRect(r.right - 55 * g.ms().dp, r.top - 55 * g.ms().dp, r.right + 55 * g.ms().dp, r.top + 55 * g.ms().dp, g.p);
            c.restoreToCount(k);
            g.p.setStyle(Paint.Style.FILL);
        }
        boolean keys = on && t.size != MetroStart.S_SMALL;
        if (!keys) g.bold(c, on && Link.mState == 3 ? "\u275A\u275A" : "\u25B6", x, r.top + 10 * g.ms().dp + 20 * g.ms().sd, 22, fg, Paint.Align.LEFT);
        else {                                                // the keys where the taps go: left quarter back, right quarter on, the middle plays
            boolean longForm = Link.mDur > 20 * 60000L;
            float ky = t.size == MetroStart.S_LARGE ? r.bottom - 14 * g.ms().dp - 16 * g.ms().sd - 30 * g.ms().dp - 26 * g.ms().sd : r.centerY() - 4 * g.ms().dp;
            float ks = t.size == MetroStart.S_LARGE ? 30 : 22;
            g.bold(c, longForm ? "\u221230" : "\u23EE", r.left + r.width() * 0.125f, ky, ks * (longForm ? 0.6f : 1f), fg, Paint.Align.CENTER);
            g.bold(c, Link.mState == 3 ? "\u275A\u275A" : "\u25B6", r.centerX(), ky, ks, fg, Paint.Align.CENTER);
            g.bold(c, longForm ? "+30" : "\u23ED", r.right - r.width() * 0.125f, ky, ks * (longForm ? 0.6f : 1f), fg, Paint.Align.CENTER);
        }
        String title = on ? Link.mTitle : "nothing playing";
        String artist = on ? (Link.mArtist != null ? Link.mArtist : Link.mApp != null ? Link.mApp : "") : "tap to open music";
        float by = r.bottom - 14 * g.ms().dp;
        g.text(c, g.fit(artist, 12, MetroShade.light, w), x, by - 6 * g.ms().dp, 12, MetroShade.light, fg, Paint.Align.LEFT);
        g.text(c, g.fit(title, 15, MetroShade.semi, w), x, by - 6 * g.ms().dp - 16 * g.ms().sd, 15, MetroShade.semi, fg, Paint.Align.LEFT);
        float frac = 0;
        if (on && Link.mDur > 0) {
            long pos = Link.mPos + (Link.mState == 3 && Link.mPosAt > 0 ? (long) ((SystemClock.elapsedRealtime() - Link.mPosAt) * Link.mSpeed) : 0);
            frac = Math.max(0, Math.min(1, pos / (float) Link.mDur));
            if (Link.mState == 3) g.nextWake = Math.min(g.nextWake, 5000);
        }
        g.p.setColor(g.dim(0xFF7F7F7F, 0.35f)); c.drawRect(x, r.bottom - 10 * g.ms().dp, x + w, r.bottom - 8 * g.ms().dp, g.p);
        g.p.setColor(fg); c.drawRect(x, r.bottom - 10 * g.ms().dp, x + w * frac, r.bottom - 8 * g.ms().dp, g.p);
    }

    // ---- system: battery, free memory
    void sys(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg) {
        RectF r = t.r;
        float x = r.left + 8 * g.ms().dp;
        String a = d == null ? "bat --" : "bat " + d.battery + "%" + (d.charging ? "+" : "");
        String b = d == null || d.ramAvail < 0 ? "mem --" : String.format(Locale.US, "mem %.1fG", d.ramAvail / 1073741824.0);
        g.text(c, a, x, r.top + 8 * g.ms().dp + 10 * g.ms().sd, 10, g.ms().l.mono, fg, Paint.Align.LEFT);
        g.text(c, b, x, r.top + 8 * g.ms().dp + 23 * g.ms().sd, 10, g.ms().l.mono, fg, Paint.Align.LEFT);
        g.bold(c, "SYS", x, r.bottom - 8 * g.ms().dp, 10, fg, Paint.Align.LEFT);
    }

    // ================================================================== sky and sys pivots: the HUD as tiles
    /** one value tile: label (mono caps, bottom left), big value (light, top left), up to three small lines */
    void cyberTile(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg) {
        if (t.kind == MetroStart.K_HACK) stat(c, t, fg, String.valueOf(Cyber.HACKS.length), "ACTIONS", "torch, ringer, radios");
        else if (t.kind == MetroStart.K_DOC) stat(c, t, fg, "OK", "DIAGNOSTICS", "device");
        else {
            float x = Cyber.xp(g.ms().l);
            stat(c, t, fg, "" + Cyber.level(x), "REPLAY", "last 24 h");
        }
    }

    /** What the feed tile shows: conversations always, otherwise only notifications you can clear from apps. Status the
     *  phone keeps up (charging, "1 more notification", wireless debugging, a VPN connected, Termux's session count) is
     *  from System UI or Android itself, or can't be cleared; it filled the tile's rows with no news. The pull-down
     *  still lists everything. */
    static boolean feedWorthy(int i) {
        if (i < Link.nConv.length && Link.nConv[i]) return true;
        String pkg = i < Link.nPkg.length && Link.nPkg[i] != null ? Link.nPkg[i] : "";
        if (pkg.equals("android") || pkg.equals("com.android.systemui") || pkg.startsWith("com.samsung.android.app.smartcapture")) return false;
        return i < Link.nClear.length && Link.nClear[i];
    }

    /** the messaging apps: chats, mail, calls and the inbox of a social app. Anything with an inline reply or a conversation
     *  flag counts too, so an app not named here still shows once it posts a message. */
    static final java.util.HashSet<String> COMMS = new java.util.HashSet<String>(java.util.Arrays.asList(
            "com.whatsapp", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.facebook.orca", "com.discord", "com.microsoft.teams",
            "com.microsoft.office.outlook", "com.google.android.gm", "com.google.android.apps.messaging", "com.samsung.android.messaging",
            "com.samsung.android.dialer", "com.samsung.android.incallui", "com.android.server.telecom", "com.instagram.android", "com.instagram.barcelona",
            "com.linkedin.android", "com.slack", "com.samsung.android.email.provider", "com.google.android.dialer"));

    static boolean comms(int i) {
        String pkg = i < Link.nPkg.length && Link.nPkg[i] != null ? Link.nPkg[i] : "";
        return COMMS.contains(pkg) || i < Link.nConv.length && Link.nConv[i] || i < Link.nReply.length && Link.nReply[i];
    }

    static final java.util.HashSet<String> MAIL = new java.util.HashSet<String>(java.util.Arrays.asList(
            "com.google.android.gm", "com.microsoft.office.outlook", "com.samsung.android.email.provider")),
            CALLS = new java.util.HashSet<String>(java.util.Arrays.asList(
            "com.samsung.android.dialer", "com.samsung.android.incallui", "com.android.server.telecom", "com.google.android.dialer", "com.android.dialer"));
    /** the feed's filter (pref fdFilter): 0 all, 1 chats, 2 mail, 3 calls */
    static volatile int feedFilter;
    static final String[] FEED_FILTERS = {"ALL", "CHATS", "MAIL", "CALLS"};

    /** which of the filters a notification belongs to: 2 mail and 3 calls by app, else 1 chats */
    static int feedKind(int i) {
        String pkg = i < Link.nPkg.length && Link.nPkg[i] != null ? Link.nPkg[i] : "";
        return MAIL.contains(pkg) ? 2 : CALLS.contains(pkg) ? 3 : 1;
    }

    /** the notifications the feed shows: the messaging apps' that are worth a card, by the filter */
    static java.util.ArrayList<Integer> feedShow() {
        java.util.ArrayList<Integer> show = new java.util.ArrayList<Integer>();
        for (int i = 0; i < Link.nKey.length; i++) if (!weatherNow(i) && feedWorthy(i) && comms(i) && (feedFilter == 0 || feedKind(i) == feedFilter)) show.add(i);
        return show;
    }
    static int feedCards() { return feedShow().size(); }

    /** the notification feed: one gig card per notification, newest first; feedRows maps taps to them */
    final ArrayList<float[]> feedRows = new ArrayList<float[]>();
    final ArrayList<float[]> feedChips = new ArrayList<float[]>();                 // the filter chips: {left, right, top, bottom, filter}
    void feedTile(Canvas c, MetroStart.Tile t, int fg) {
        RectF r = t.r;
        float x = r.left + 12 * g.ms().dp, w = r.width() - 24 * g.ms().dp, y = r.top + 12 * g.ms().dp, rowH = 50 * g.ms().dp;
        feedRows.clear();
        java.util.ArrayList<Integer> show = feedShow();
        int n = show.size();
        feedChips.clear();
        if (n == 0 && feedFilter == 0) { stat(c, t, fg, "0", "FEED", Link.live() ? "nothing new" : "needs TN-HUD Link"); return; }
        float dp = g.ms().dp;
        if (w >= 240 * dp) g.bold(c, "FEED \u00b7 " + n + (n == 1 ? " CARD" : " CARDS"), x, y + 10 * dp, 10, Metro.ACCENT, Paint.Align.LEFT);
        float cx = x + w;                                                      // the filter chips, right to left
        for (int f = FEED_FILTERS.length - 1; f >= 0; f--) {
            float cw = (FEED_FILTERS[f].length() * 5.8f + 10) * dp;
            g.bold(c, FEED_FILTERS[f], cx - cw / 2, y + 10 * dp, 9, f == feedFilter ? Metro.ACCENT : Metro.DIM, Paint.Align.CENTER);
            feedChips.add(new float[]{cx - cw, cx, y - 6 * dp, y + 18 * dp, f});
            cx -= cw;
        }
        y += 18 * dp;
        if (n == 0) { g.text(c, "nothing in " + FEED_FILTERS[feedFilter].toLowerCase(Locale.getDefault()), x, y + 20 * dp, 14, MetroShade.light, Metro.SUB, Paint.Align.LEFT); return; }
        for (int k = 0; k < n && y + rowH <= r.bottom - 4 * g.ms().dp; k++) {
            int i = show.get(k);
            String pkg = i < Link.nPkg.length ? Link.nPkg[i] : "";
            int col = MetroIcons.colour(g.ms().l, pkg);
            g.p.setStyle(Paint.Style.FILL); g.p.setColor(col); c.drawRect(x, y + 4 * g.ms().dp, x + 3 * g.ms().dp, y + rowH - 6 * g.ms().dp, g.p);
            String app = i < Link.nApp.length && Link.nApp[i].length() > 0 ? Link.nApp[i] : pkg;
            long at = i < Link.nWhen.length ? Link.nWhen[i] : 0;
            String title = i < Link.nTitle.length ? Link.nTitle[i] : "", body = i < Link.nText.length ? Link.nText[i] : "";
            String when = weatherWhen(app + " " + pkg, title, body);
            if (when != null && title.trim().equalsIgnoreCase(when) && body.contains("|")) {   // "Tomorrow" / "Groos | Generally clear..."
                int bar = body.indexOf('|'); title = body.substring(0, bar).trim(); body = body.substring(bar + 1).trim();
            }
            String wait = when == null ? Bonds.feedWait(g.getContext(), i) : null, who = when == null ? Bonds.partner(i) : null;
            boolean rem = who != null && !Bonds.forName(g.getContext(), who).isEmpty();
            g.bold(c, g.fit(app.toUpperCase(Locale.getDefault()) + (when != null ? " \u00b7 " + when.toUpperCase(Locale.getDefault()) : "")
                    + (at > 0 ? " \u00b7 " + g.hm(at) : "") + (rem ? " \u00b7 REMEMBER" : "") + (wait != null ? " \u00b7 " + wait : ""), 9, g.ms().l.mono, w - 12 * g.ms().dp),
                    x + 10 * g.ms().dp, y + 14 * g.ms().dp, 9, wait != null ? 0xFFF7768E : when != null || rem ? Metro.ACCENT : Metro.SUB, Paint.Align.LEFT);
            g.text(c, g.fit(title.isEmpty() ? body : title, 14, MetroShade.semi, w - 12 * g.ms().dp), x + 10 * g.ms().dp, y + 31 * g.ms().dp, 14, MetroShade.semi, fg, Paint.Align.LEFT);
            if (!title.isEmpty() && !body.isEmpty()) g.text(c, g.fit(body, 12, MetroShade.light, w - 12 * g.ms().dp), x + 10 * g.ms().dp, y + 45 * g.ms().dp, 12, MetroShade.light, Metro.SUB, Paint.Align.LEFT);
            feedRows.add(new float[]{y, y + rowH, i});
            y += rowH;
        }
    }

    static final java.util.regex.Pattern WX_DAY = java.util.regex.Pattern.compile(
            "(?i)\\b(tomorrow|tonight|monday|tuesday|wednesday|thursday|friday|saturday|sunday|i morgen|i natt)\\b"),
        WX_WARN = java.util.regex.Pattern.compile("(?i)\\b(warning|alert|farevarsel|varsel)\\b"),
        WX_TEMP = java.util.regex.Pattern.compile("\\d\\s?\u00b0");

    /** for a weather app's card, which weather it is: the day it forecasts ("Tomorrow"), "Warning", or "Now" for the
     *  conditions now (a temperature and no day); null for other apps' cards and weather cards that say neither */
    static String weatherWhen(String app, String title, String body) {
        if (!app.toLowerCase(Locale.ROOT).contains("weather") && !app.contains("com.sec.android.daemonapp")) return null;
        String t = title + " " + body;
        java.util.regex.Matcher m = WX_DAY.matcher(t);
        if (m.find()) { String d = m.group(1); return Character.toUpperCase(d.charAt(0)) + d.substring(1).toLowerCase(Locale.ROOT); }
        if (WX_WARN.matcher(t).find()) return "Warning";
        return WX_TEMP.matcher(t).find() ? "Now" : null;
    }

    /** a weather app's card for the weather now (its text has the temperature the clock tile already shows):
     *  left out of the feed. A forecast card (tomorrow, warnings) has news and stays. */
    static boolean weatherNow(int i) {
        HudRenderer.Data d = HudBus.data;
        if (d == null || Float.isNaN(d.wxTemp)) return false;
        String app = (i < Link.nApp.length ? Link.nApp[i] : "") + " " + (i < Link.nPkg.length ? Link.nPkg[i] : "");
        int imp = i < Link.nImp.length ? Link.nImp[i] : 3;
        if (!app.toLowerCase(Locale.ROOT).contains("weather") && imp > 2) return false;
        String title = i < Link.nTitle.length ? Link.nTitle[i] : "", body = i < Link.nText.length ? Link.nText[i] : "";
        int deg = Math.round(d.wxTemp);
        String key = deg + "\u0001" + app + "\u0001" + title + "\u0001" + body;   // asked per card per frame by the feed: the answer kept
        Boolean got = WX_NOW.get(key);
        if (got != null) return got;
        boolean now = "Now".equals(weatherWhen(app, title, body))          // a weather app's card for now (its figure can be a degree off the clock tile's)
                || hasDeg(title + " " + body, deg);
        if (WX_NOW.size() > 200) WX_NOW.clear();
        WX_NOW.put(key, now);
        return now;
    }

    static final java.util.HashMap<String, Boolean> WX_NOW = new java.util.HashMap<String, Boolean>();

    /** s holds the number n as a whole figure (not part of a longer one or a decimal) followed by a degree sign */
    static boolean hasDeg(String s, int n) {
        String num = Integer.toString(n);
        for (int at = s.indexOf(num); at >= 0; at = s.indexOf(num, at + 1)) {
            if (at > 0) { char b = s.charAt(at - 1); if (Character.isDigit(b) || b == '.') continue; }
            int e = at + num.length();
            if (e < s.length() && Character.isWhitespace(s.charAt(e))) e++;
            if (e < s.length() && s.charAt(e) == '\u00b0') return true;
        }
        return false;
    }

    /** a Termux command's last output, mono; refreshed on tap and every 15 minutes while on screen */
    void shellTile(Canvas c, MetroStart.Tile t, int fg) {
        final String cmd = g.ms().shellCmd(t);
        TermuxKit.refresh(g.ms().l, cmd, 15 * 60000L, redrawSoon);
        RectF r = t.r;
        float x = r.left + 10 * g.ms().dp, w = r.width() - 20 * g.ms().dp, y = r.top + 8 * g.ms().dp + 10 * g.ms().sd;
        String name = cmd;
        for (String[] sn : TermuxKit.SNIPPETS) if (sn[2].equals(cmd)) name = sn[0];
        g.bold(c, g.fit("$ " + name, 10, g.ms().l.mono, w), x, y, 10, Metro.ACCENT, Paint.Align.LEFT);
        String o = TermuxKit.out.get(cmd);
        if (o == null) o = !Termux.installed(g.ms().l) ? "termux isn't installed" : !Termux.allowed(g.ms().l) ? "tap: allow Termux commands" : "running\u2026";
        float size = t.size == MetroStart.S_SMALL ? 9 : 11;
        for (String line : o.split("\n")) {
            y += (size + 3) * g.ms().sd;
            if (y > r.bottom - 6 * g.ms().dp) break;
            g.text(c, g.fit(line, size, g.ms().l.mono, w), x, y, size, g.ms().l.mono, fg, Paint.Align.LEFT);
        }
        Long at = TermuxKit.at.get(cmd);
        if (at != null && t.size != MetroStart.S_SMALL) g.text(c, g.hm(at), r.right - 10 * g.ms().dp, r.top + 8 * g.ms().dp + 10 * g.ms().sd, 9, g.ms().l.mono, Metro.SUB, Paint.Align.RIGHT);
    }
    final Runnable redrawSoon = new Runnable() { public void run() { g.post(new Runnable() { public void run() { g.invalidate(); } }); } };

    // ---- scanner overlay: dim the tile, bracket it, and print what's known about it
    java.util.HashMap<String, long[]> usage;                    // pkg -> {ms in front today, last used}
    long usageAt;
    void scan(Canvas c, MetroStart.Tile t, HudRenderer.Data d) {
        RectF r = t.r;
        g.p.setStyle(Paint.Style.FILL); g.p.setColor(0xB3000000); c.drawRect(r, g.p);
        float s = Math.min(14 * g.ms().dp, r.width() / 4);
        g.p.setStyle(Paint.Style.STROKE); g.p.setStrokeWidth(1.5f * g.ms().dp); g.p.setColor(Metro.ACCENT);
        float[][] q = {{r.left, r.top, 1, 1}, {r.right, r.top, -1, 1}, {r.left, r.bottom, 1, -1}, {r.right, r.bottom, -1, -1}};
        for (float[] k : q) { c.drawLine(k[0], k[1], k[0] + k[2] * s, k[1], g.p); c.drawLine(k[0], k[1], k[0], k[1] + k[3] * s, g.p); }
        g.p.setStyle(Paint.Style.FILL);
        ArrayList<String> L = new ArrayList<String>();
        HudLauncher.App a = t.kind == MetroStart.K_APP ? g.ms().app(t.key) : null;
        if (a != null) {
            String pkg = a.cn.getPackageName();
            L.add(a.label.toUpperCase(Locale.getDefault()));
            long[] u = usageOf(pkg);
            L.add(u == null ? "USE  --" : "USE  " + (u[0] / 3600000) + "H " + (u[0] / 60000 % 60) + "M TODAY");
            if (u != null && u[1] > 0) L.add("LAST " + g.hm(u[1]));
            int n = 0; for (String pk : Link.nPkg) if (pkg.equals(pk)) n++;
            L.add("NOTIF " + n);
            L.add(pkg.length() > 22 ? pkg.substring(0, 22) : pkg);
        } else {
            L.add(MetroStart.kindName(t.kind).toUpperCase(Locale.getDefault()));
            L.add("CLASS " + (t.kind >= MetroStart.K_BATT && t.kind < MetroStart.K_HACK ? "SYS" : t.kind >= MetroStart.K_WIND && t.kind < MetroStart.K_BATT ? "SKY" : t.kind >= MetroStart.K_HACK ? "NET" : "CORE"));
            L.add("SIZE  " + t.w() + "\u00d7" + t.h());
            if (d != null) L.add("SYNC  " + (d.swUpd > 0 ? g.hm(d.swUpd) : "--"));
        }
        float y = r.top + 8 * g.ms().dp;
        for (int i = 0; i < L.size(); i++) {
            y += 11 * g.ms().sd;
            if (y > r.bottom - 4 * g.ms().dp) break;
            g.text(c, g.fit(L.get(i), 9, g.ms().l.mono, r.width() - 16 * g.ms().dp), r.left + 8 * g.ms().dp, y, 9, g.ms().l.mono, i == 0 ? Metro.ACCENT : Metro.TEXT, Paint.Align.LEFT);
        }
    }

    long[] usageOf(String pkg) {
        long now = System.currentTimeMillis();
        if (usage == null || now - usageAt > 60000) {
            usageAt = now; usage = new java.util.HashMap<String, long[]>();
            try {
                android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) g.ms().l.getSystemService("usagestats");
                Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0);
                for (android.app.usage.UsageStats u : um.queryAndAggregateUsageStats(k.getTimeInMillis(), now).values())
                    usage.put(u.getPackageName(), new long[]{u.getTotalTimeInForeground(), u.getLastTimeUsed()});
            } catch (Throwable ignored) { }
        }
        return usage.get(pkg);
    }

    // ---- objectives: today's top three, from the tasks, the calendar and the bills
    final ArrayList<float[]> missionRows = new ArrayList<float[]>();   // {top, bottom, index, tile top}

    /** {status 0 due / 1 pending / 2 done, text, time (ms, 0 none), type 0 task / 1 event / 2 bill, index of the task}: due first, then by time, done last */
    ArrayList<Object[]> mission(HudRenderer.Data d) {
        ArrayList<Object[]> M = new ArrayList<Object[]>();
        long now = System.currentTimeMillis();
        ArrayList<String[]> G = g.ms().gigs();
        for (int i = 0; i < G.size(); i++) {
            String[] x = G.get(i);
            long dl = 0; try { dl = Long.parseLong(x[1]); } catch (NumberFormatException ignored) { }
            boolean done = "1".equals(x[0]);
            M.add(new Object[]{done ? 2 : dl > 0 && dl - now < 3600000L ? 0 : 1, x[2], dl, 0, i});
        }
        if (d != null) for (int e = 0; e < d.calN && e < 2; e++) {
            long b = d.calB[e], en = d.calE[e] > b ? d.calE[e] : b + 3600000L;
            if (b <= 0 || d.calT[e] == null || Days.day(b) != Days.day(now)) continue;
            M.add(new Object[]{en < now ? 2 : b - now < 30 * 60000L ? 0 : 1, d.calT[e], b, 1, -1});
        }
        int today = Days.day(now);
        for (String[] b : Bills.list(g.getContext())) if (Integer.parseInt(b[0]) == today) M.add(new Object[]{0, "pay " + b[1] + (b[2].isEmpty() ? "" : " " + b[2]), 0L, 2, -1});
        java.util.Collections.sort(M, new java.util.Comparator<Object[]>() { public int compare(Object[] a, Object[] b) {
            int s = (Integer) a[0] - (Integer) b[0];
            if (s != 0) return s;
            long x = (Long) a[2] == 0 ? Long.MAX_VALUE : (Long) a[2], y = (Long) b[2] == 0 ? Long.MAX_VALUE : (Long) b[2];
            return Long.compare(x, y);
        } });
        return M;
    }

    void missionTile(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg) {
        for (int i = missionRows.size() - 1; i >= 0; i--) if (missionRows.get(i)[3] == t.r.top) missionRows.remove(i);
        ArrayList<Object[]> M = mission(d);
        int open = 0; for (Object[] m : M) if ((Integer) m[0] != 2) open++;
        RectF r = t.r;
        float dp = g.ms().dp, x = r.left + 12 * dp, y = r.top + 10 * dp, rh = 34 * dp;
        g.bold(c, "OBJECTIVES \u00b7 " + open + " OPEN", x, y + 10 * dp, 10, Metro.ACCENT, Paint.Align.LEFT);
        y += 18 * dp;
        if (M.isEmpty()) { g.text(c, "no objectives today", x, y + 22 * dp, 14, MetroShade.light, Metro.SUB, Paint.Align.LEFT); return; }
        for (int i = 0; i < M.size() && i < 3 && y + rh <= r.bottom - 2 * dp; i++, y += rh) {
            Object[] m = M.get(i);
            int st = (Integer) m[0];
            long at = (Long) m[2];
            int col = st == 0 ? 0xFFF7768E : st == 1 ? Metro.ACCENT : Metro.DIM;
            g.bold(c, st == 0 ? "DUE" : st == 1 ? "PEND" : "DONE", x, y + 20 * dp, 9, col, Paint.Align.LEFT);
            g.text(c, g.fit((String) m[1], 14, MetroShade.light, r.width() - 24 * dp - 44 * dp - (at > 0 ? 40 * dp : 0)), x + 40 * dp, y + 21 * dp, 14, MetroShade.light, st == 2 ? Metro.DIM : fg, Paint.Align.LEFT);
            if (at > 0) g.bold(c, g.hm(at), r.right - 12 * dp, y + 20 * dp, 10, Metro.DIM, Paint.Align.RIGHT);
            missionRows.add(new float[]{y, y + rh, i, r.top});
        }
    }

    // ---- threat level: 0-5 from what's wrong with the phone right now
    void threatTile(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg) {
        Condition.State cs = Condition.of(g.getContext(), d);                 // the same points as the header's condition
        ArrayList<String> why = cs.why;
        int lvl = cs.points;
        int col = lvl >= 3 ? 0xFFF7768E : lvl == 2 ? 0xFFE0AF68 : fg;
        RectF r = t.r;
        stat(c, t, col, lvl + "/5", "THREAT", lvl == 0 ? "all clear" : why.get(0), why.size() > 1 ? why.get(1) : "");
        float bw = (r.width() - 24 * g.ms().dp) / 5f;
        for (int i = 0; i < 5; i++) {
            g.p.setStyle(Paint.Style.FILL);
            g.p.setColor(i < lvl ? (lvl >= 3 ? 0xFFF7768E : Metro.ACCENT) : 0x33FFFFFF);
            c.drawRect(r.left + 12 * g.ms().dp + i * bw, r.top + 8 * g.ms().dp, r.left + 12 * g.ms().dp + (i + 1) * bw - 3 * g.ms().dp, r.top + 11 * g.ms().dp, g.p);
        }
    }

    // ---- gig board: your to-dos (pref msGigs) and the next calendar events, as fixer contracts
    final ArrayList<float[]> gigRows = new ArrayList<float[]>();   // {top, bottom, index (-1, -2 = calendar)}
    void gigsTile(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg) {
        RectF r = t.r;
        float x = r.left + 12 * g.ms().dp, w = r.width() - 24 * g.ms().dp, y = r.top + 10 * g.ms().dp, rowH = 38 * g.ms().dp;
        gigRows.clear();
        ArrayList<String[]> G = g.ms().gigs();
        int open = 0; for (String[] gg : G) if (!"1".equals(gg[0])) open++;
        g.bold(c, "TASKS \u00b7 " + open + " OPEN", x, y + 10 * g.ms().dp, 10, Metro.ACCENT, Paint.Align.LEFT);
        y += 16 * g.ms().dp;
        for (int i = 0; i < G.size() && y + rowH <= r.bottom - 2 * g.ms().dp; i++) {
            String[] gg = G.get(i);
            boolean done = "1".equals(gg[0]);
            long dl = 0; try { dl = Long.parseLong(gg[1]); } catch (Exception ignored) { }
            String head = done ? "DONE \u00b7 +25 XP" : dl > 0 ? "DEADLINE " + g.hm(dl) + (dl < System.currentTimeMillis() ? " \u00b7 OVERDUE" : "") : "OPEN";
            g.bold(c, g.fit(head, 9, g.ms().l.mono, w), x, y + 12 * g.ms().dp, 9, done ? Metro.SUB : dl > 0 && dl < System.currentTimeMillis() ? 0xFFF7768E : Metro.SUB, Paint.Align.LEFT);
            g.text(c, g.fit(gg[2], 14, MetroShade.regular, w), x, y + 29 * g.ms().dp, 14, MetroShade.regular, done ? Metro.DIM : fg, Paint.Align.LEFT);
            if (done) { g.p.setColor(Metro.DIM); c.drawRect(x, y + 24 * g.ms().dp, x + Math.min(w, g.p.measureText(gg[2]) + 0), y + 25 * g.ms().dp, g.p); }
            gigRows.add(new float[]{y, y + rowH, i});
            y += rowH;
        }
        if (d != null) for (int k = 0; k < Math.min(2, d.calN) && y + rowH <= r.bottom - 2 * g.ms().dp; k++) {
            g.bold(c, g.fit("CALENDAR \u00b7 " + (d.calAll[k] ? "ALL DAY" : g.hm(d.calB[k])), 9, g.ms().l.mono, w), x, y + 12 * g.ms().dp, 9, Metro.SUB, Paint.Align.LEFT);
            g.text(c, g.fit(d.calT[k] == null ? "" : d.calT[k], 14, MetroShade.regular, w), x, y + 29 * g.ms().dp, 14, MetroShade.regular, fg, Paint.Align.LEFT);
            gigRows.add(new float[]{y, y + rowH, -1 - k});
            y += rowH;
        }
        if (G.isEmpty() && (d == null || d.calN == 0)) g.text(c, "hold to add a task", x, y + 20 * g.ms().dp, 13, MetroShade.light, Metro.SUB, Paint.Align.LEFT);
    }

    // ---- fast travel: a saved place, its distance, tap to navigate
    void placeTile(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg) {
        String[] pl = g.ms().place(t);
        String dist = "";
        try {
            String[] ll = pl[1].split(",");
            if (ll.length == 2 && d != null && !Double.isNaN(d.obsLat)) {
                double la = Double.parseDouble(ll[0].trim()), lo = Double.parseDouble(ll[1].trim());
                float[] res = new float[1];
                android.location.Location.distanceBetween(d.obsLat, d.obsLon, la, lo, res);
                dist = res[0] >= 1000 ? String.format(Locale.US, "%.1f KM", res[0] / 1000) : Math.round(res[0]) + " M";
            }
        } catch (Exception ignored) { }
        stat(c, t, fg, dist.isEmpty() ? "\u2192" : dist, "FAST TRAVEL", pl[0], pl[1].length() > 28 ? pl[1].substring(0, 28) : pl[1]);
    }

    /** 0..1 during the 1.4 s after a call or alarm notification arrived; fires the relic haptic once */
    long relicWhen; String relicKey;
    float relic(long now) {
        String[] P = {"com.samsung.android.incallui", "com.android.server.telecom", "com.samsung.android.dialer", "com.google.android.dialer",
                "com.android.dialer", "com.sec.android.app.clockpackage", "com.google.android.deskclock", "com.android.deskclock"};
        for (int i = 0; i < Link.nPkg.length; i++) {
            for (String pk : P) if (pk.equals(Link.nPkg[i])) {
                long at = i < Link.nWhen.length ? Link.nWhen[i] : 0;
                String key = i < Link.nKey.length ? Link.nKey[i] : "";
                if (at > 0 && System.currentTimeMillis() - at < 10000 && !key.equals(relicKey)) {
                    relicKey = key; relicWhen = android.os.SystemClock.uptimeMillis(); MetroFx.pattern(g.ms().l, MetroFx.RELIC);
                }
            }
        }
        long e = android.os.SystemClock.uptimeMillis() - relicWhen;
        return relicWhen == 0 || e > 1400 ? 0 : (float) (1 - e / 1400.0) * (((e / 70) % 3 == 0) ? 0.4f : 1f);
    }

    static final java.util.regex.Pattern UNIT = java.util.regex.Pattern.compile("^(\\D{1,2}?)?([-\u2212+]?\\d[\\d.,:/]*)(\\D{1,4})?$");

    /** a figure with its unit at half size on the same baseline ("216" with a small "€", "41" with "m", "83" with "%"); a
     *  figure without a unit, or text, is drawn whole */
    void figure(Canvas c, String s, float x, float y, float z, int fg) {
        java.util.regex.Matcher m = s == null ? null : UNIT.matcher(s);
        if (m == null || !m.matches() || (m.group(1) == null && m.group(3) == null) || z < 24) { g.text(c, s, x, y, z, MetroShade.light, fg, Paint.Align.LEFT); return; }
        String pre = m.group(1) == null ? "" : m.group(1).trim(), num = m.group(2), suf = m.group(3) == null ? "" : m.group(3).trim();
        float u = z * 0.5f, sd = g.ms().sd;
        Typeface big = z >= 28 ? MetroShade.condL : MetroShade.light, small = u >= 28 ? MetroShade.condL : MetroShade.light;
        float cx = x;
        if (!pre.isEmpty()) { g.text(c, pre, cx, y, u, MetroShade.light, fg, Paint.Align.LEFT); g.p.setTypeface(small); g.p.setTextSize(u * sd); cx += g.p.measureText(pre) + 2 * g.ms().dp; }
        g.text(c, num, cx, y, z, MetroShade.light, fg, Paint.Align.LEFT);
        g.p.setTypeface(big); g.p.setTextSize(z * sd); cx += g.p.measureText(num) + 2 * g.ms().dp;
        if (!suf.isEmpty()) g.text(c, suf, cx, y, u, MetroShade.light, fg, Paint.Align.LEFT);
    }

    void stat(Canvas c, MetroStart.Tile t, int fg, String big, String label, String... lines) {
        RectF r = t.r;
        float x = r.left + (t.size == MetroStart.S_SMALL ? 8 : 12) * g.ms().dp, w = r.width() - (t.size == MetroStart.S_SMALL ? 16 : 24) * g.ms().dp;
        // the type scale: a figure (a measure: digits or a short mark), readouts at 11, the label at 10. A name or a phrase
        // in the figure's place ("NO ALARM", an app's name) is set at title size instead, so figures stay the big things
        // a figure: anything with a digit, a mark without letters ("--", "\u2302"), or two letters at most ("OK"); a word
        // like "wifi" or "off" is a name, set at title size
        boolean figure = big == null || big.matches(".*\\d.*") || !big.matches(".*\\p{L}.*") || big.trim().length() <= 2;
        float bs = t.size == MetroStart.S_SMALL ? 30 : 54;
        if (t.size != MetroStart.S_SMALL && figure) {               // a tall tile: the figure grows into the room the lines leave (up to 96)
            int n = 0;
            for (String s0 : lines) if (s0 != null && s0.length() > 0) n++;
            float sd = g.ms().sd, dp = g.ms().dp;
            float free = r.height() - 20 * dp - (Math.min(n, 3) * 14 + 16) * sd;
            bs = Math.max(bs, Math.min(96, free / (0.84f * sd) * 0.9f));
        }
        if (!figure) bs = t.size == MetroStart.S_SMALL ? 18 : 26;
        float z = fitSize(big, MetroShade.light, bs, 12, w);
        figure(c, big, x, r.top + (t.size == MetroStart.S_SMALL ? 8 : 10) * g.ms().dp + z * 0.84f * g.ms().sd, z, fg);
        float y = r.bottom - (t.size == MetroStart.S_SMALL ? 8 : 10) * g.ms().dp;
        g.bold(c, g.fit(label, 10, g.ms().l.mono, w), x, y, 10, fg, Paint.Align.LEFT);
        // fit the lines: as many as the room under the big text holds, the first ones first (they matter most);
        // a line that doesn't fit at 11 tries 10 and 9.5 before it is cut, and a crowded tile steps the size down
        java.util.ArrayList<String> want = new java.util.ArrayList<String>();
        for (String s0 : lines) if (s0 != null && s0.length() > 0) want.add(s0);
        float topY = r.top + (t.size == MetroStart.S_SMALL ? 8 : 10) * g.ms().dp + z * 0.84f * g.ms().sd + 4 * g.ms().dp;
        float sz = 11, step = 14;
        int room = (int) ((y - topY) / (step * g.ms().sd)) ;
        if (want.size() > room) { sz = 9.5f; step = 12; room = (int) ((y - topY) / (step * g.ms().sd)); }
        // a wide or large tile with more lines than rows: two columns, read down the left then the right (nothing dropped
        // that the room can hold; the big figure keeps its size)
        if ((t.size == MetroStart.S_WIDE || t.size == MetroStart.S_LARGE) && want.size() > room && room > 0 && w > 240 * g.ms().dp) {
            int rows = Math.min(room, (want.size() + 1) / 2), n2 = Math.min(want.size(), rows * 2);
            float cw = (w - 12 * g.ms().dp) / 2, top0 = y - rows * step * g.ms().sd;
            for (int i = 0; i < n2; i++) {
                float lx = x + (i < rows ? 0 : cw + 12 * g.ms().dp), ly = top0 + ((i % rows) + 1) * step * g.ms().sd - 0 * g.ms().dp;
                String key = g.memoKey('h', want.get(i), g.ms().l.mono, sz, cw, 0);
                Float got = (Float) g.memo(key);
                float s1 = sz;
                if (got != null) s1 = got;
                else {
                    g.p.setTypeface(g.ms().l.mono);
                    while (s1 > 9) { g.p.setTextSize(s1 * g.ms().sd); if (g.p.measureText(want.get(i)) <= cw) break; s1 -= 0.5f; }
                    g.memo(key, s1);
                }
                g.text(c, g.fit(want.get(i), s1, g.ms().l.mono, cw), lx, ly - step * g.ms().sd, s1, g.ms().l.mono, fg, Paint.Align.LEFT);
            }
            return;
        }
        int keep = Math.max(0, Math.min(want.size(), t.size == MetroStart.S_SMALL ? 1 : room));
        for (int i = keep - 1; i >= 0; i--) {
            y -= step * g.ms().sd;
            String key = g.memoKey('h', want.get(i), g.ms().l.mono, sz, w, 0);   // the size a line shrinks to, kept
            Float got = (Float) g.memo(key);
            float s1 = sz;
            if (got != null) s1 = got;
            else {
                g.p.setTypeface(g.ms().l.mono);
                while (s1 > 9) { g.p.setTextSize(s1 * g.ms().sd); if (g.p.measureText(want.get(i)) <= w) break; s1 -= 0.5f; }
                g.memo(key, s1);
            }
            g.text(c, g.fit(want.get(i), s1, g.ms().l.mono, w), x, y, s1, g.ms().l.mono, fg, Paint.Align.LEFT);
        }
    }

    String hmOr(long ms) { return ms > 0 ? g.hm(ms) : "--"; }

    String dur(long ms) { return Ops.dur(ms); }                   // one form everywhere (Ops.min)

    /** the darkness window (astronomical, else nautical) tonight: {big, label, line} */
    String[] dark(HudRenderer.Data d) {
        long now = d.wallMs;
        String[] kinds = {"ASTRO DARK", "NAUTICAL DARK", "NAUT TWILIGHT"};
        for (long[] tw : new long[][]{d.tw0, d.tw1}) {
            if (tw == null) continue;
            for (int k = 0; k < 3; k++) {
                long a = tw[3 - k], b = tw[4 + k];
                if (a <= 0 || b <= 0 || now >= b) continue;
                if (now >= a) return new String[]{"now", kinds[k], "until " + g.hm(b) + " \u00B7 " + dur(b - now) + " left"};
                return new String[]{g.hm(a), kinds[k], "until " + g.hm(b) + " \u00B7 in " + dur(a - now)};
            }
        }
        return new String[]{"--", "DARKNESS", Double.isNaN(d.obsLat) ? "set a location" : "white night"};
    }

    void pass(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int k, int fg) {
        Sat.Pass ps = d == null ? null : d.pass[k];
        String name = HudRenderer.PNAMES[k];
        if (ps == null || ps.visEnd < d.wallMs) {
            stat(c, t, fg, "--", name, d != null && d.satState != null ? d.satState.toLowerCase(Locale.getDefault()) : "none \u00B7 36 h");
            return;
        }
        boolean now = d.wallMs >= ps.visStart;
        String dir = Sat.compass(ps.azVisStart) + " \u2192 " + Sat.compass(ps.azVisEnd);
        String line = String.format(Locale.US, "max %.0f\u00B0 \u00B7 %s", ps.maxEl, dir);
        String l2 = now ? "visible now" : "in " + dur(ps.visStart - d.wallMs) + " \u00B7 " + Math.max(1, Math.round((ps.visEnd - ps.visStart) / 60000.0)) + " min";
        if (k == 2) name = "STARLINK \u00B7 " + ps.count + " SATS";
        stat(c, t, fg, now ? "now" : g.hm(ps.visStart), name, line, l2);
    }

    void skyTile(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg, long now) {
        if (d == null) { stat(c, t, fg, "--", "WAITING FOR THE HUD"); return; }
        switch (t.kind) {
            case MetroStart.K_WIND: stat(c, t, fg, Double.isNaN(d.swSpeed) ? "--" : String.format(Locale.US, "%.0f", d.swSpeed), "SOLAR WIND", "km/s"); break;
            case MetroStart.K_BZ: stat(c, t, fg, Double.isNaN(d.bz) ? "--" : String.format(Locale.US, "%.1f", d.bz).replace('-', '\u2212'), "BZ",
                    Double.isNaN(d.bz) ? "" : "nT \u00B7 " + (d.bz < 0 ? "south" : "north")); break;
            case MetroStart.K_CLOUD: {
                String clear = "";
                if (d.cloudT != null && d.cloudV != null)
                    for (int i = 0; i < d.cloudT.length && i < d.cloudV.length; i++)
                        if (d.cloudT[i] > d.wallMs && d.cloudV[i] < 30) { clear = "clear " + g.hm(d.cloudT[i]); break; }
                stat(c, t, fg, Double.isNaN(d.cloud) ? "--" : String.format(Locale.US, "%.0f%%", d.cloud), "CLOUD", clear);
                break;
            }
            case MetroStart.K_XRAY: {
                String cls = "--";
                if (!Double.isNaN(d.xrFlux) && d.xrFlux > 0) {
                    double f = d.xrFlux; String[] L = {"A", "B", "C", "M", "X"}; double base = 1e-8; int i = 0;
                    while (i < 4 && f >= base * 10) { base *= 10; i++; }
                    cls = L[i] + String.format(Locale.US, "%.1f", f / base);
                }
                stat(c, t, fg, cls, "X-RAY", (d.scR < 0 ? "" : "R" + d.scR + " S" + Math.max(0, d.scS) + " G" + Math.max(0, d.scG)));
                break;
            }
            case MetroStart.K_DARK: { String[] s = dark(d); stat(c, t, fg, s[0], s[1], s[2]); break; }
            case MetroStart.K_MOON: {
                String[] nm = {"NEW MOON", "FIRST QUARTER", "FULL MOON", "LAST QUARTER"};
                if (d.phK < 0 || d.phT <= 0) { stat(c, t, fg, "--", "MOON"); break; }
                stat(c, t, fg, dur(d.phT - d.wallMs), nm[d.phK], Fmt.date("EEE d MMM", d.phT).toLowerCase(Locale.getDefault()));
                break;
            }
            case MetroStart.K_METEOR: {
                if (d.met == null) { stat(c, t, fg, "--", "METEORS", "no major shower"); break; }
                int i = (int) d.met[0];
                double dp0 = d.met[3];
                String pk = Math.abs(dp0) < 0.5 ? "peak now" : dp0 > 0 ? "peak in " + Math.round(dp0) + " d" : "peak +" + Math.round(-dp0) + " d";
                stat(c, t, fg, String.valueOf(Astro.SHOWER_ZHR(i)), Astro.SHOWER_NAME(i).toUpperCase(Locale.getDefault()), "zhr \u00B7 " + pk);
                break;
            }
            case MetroStart.K_ISS: pass(c, t, d, 0, fg); break;
            case MetroStart.K_CSS: pass(c, t, d, 1, fg); break;
            case MetroStart.K_TRAIN: pass(c, t, d, 2, fg); break;
            case MetroStart.K_WX: {
                String big = Float.isNaN(d.wxTemp) ? "--\u00B0" : String.format(Locale.US, "%.0f\u00B0", d.wxTemp).replace('-', '\u2212');
                String l1 = Float.isNaN(d.wxTemp) ? "" : MetroStart.wmo(d.wxCode) + (Float.isNaN(d.wxHi) ? "" : String.format(Locale.US, " \u00B7 high %.0f\u00B0 low %.0f\u00B0", d.wxHi, d.wxLo));
                String l2 = (Float.isNaN(d.wxWind) ? "" : String.format(Locale.US, "wind %.0f m/s", d.wxWind)) + (d.wxRh < 0 ? "" : " \u00B7 humidity " + d.wxRh + "%");
                stat(c, t, fg, big, d.wxCity != null ? "WEATHER \u00B7 " + d.wxCity.toUpperCase(Locale.getDefault()) : "WEATHER", l1, l2);
                hourly(c, t, d, fg);
                break;
            }
            default: break;
        }
    }

    /** wide weather tile: the next 12 hours as bars (temperature) on the right half, rain chance as a dim fill */
    void hourly(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg) {
        if (d.hrT == null || d.hrTemp == null || t.size != MetroStart.S_WIDE) return;
        RectF r = t.r;
        float x0 = r.centerX() + 10 * g.ms().dp, x1 = r.right - 12 * g.ms().dp, y0 = r.top + 16 * g.ms().dp, y1 = r.bottom - 34 * g.ms().dp;
        int start = 0;
        while (start < d.hrT.length && d.hrT[start] < d.wallMs - 3600000L) start++;
        int n = Math.min(12, d.hrT.length - start);
        if (n < 2) return;
        float lo = 99, hi = -99;
        for (int i = 0; i < n; i++) { float v = d.hrTemp[start + i]; if (!Float.isNaN(v)) { lo = Math.min(lo, v); hi = Math.max(hi, v); } }
        if (hi < lo) return;
        float bw = (x1 - x0) / n;
        for (int i = 0; i < n; i++) {
            float v = d.hrTemp[start + i];
            if (Float.isNaN(v)) continue;
            float f = hi - lo < 0.5f ? 0.5f : (v - lo) / (hi - lo);
            float top = y1 - (0.2f + 0.8f * f) * (y1 - y0);
            if (d.hrPop != null && start + i < d.hrPop.length && d.hrPop[start + i] > 0) {
                g.p.setColor(g.dim(fg, 0.25f));
                c.drawRect(x0 + i * bw + 1, y1 - d.hrPop[start + i] / 100f * (y1 - y0), x0 + (i + 1) * bw - 2, y1, g.p);
            }
            g.p.setColor(fg);
            c.drawRect(x0 + i * bw + bw * 0.3f, top, x0 + i * bw + bw * 0.7f, top + 3 * g.ms().dp, g.p);
        }
        g.text(c, String.format(Locale.US, "%.0f\u00B0\u2013%.0f\u00B0 \u00B7 12 h", lo, hi), x1, r.bottom - 10 * g.ms().dp, 10, g.ms().l.mono, fg, Paint.Align.RIGHT);
    }

    /** sparkline of a ring buffer (newest at head - 1) across the tile's right half */
    void spark(Canvas c, RectF r, float[] a, int len, int head, int fg) {
        if (len < 2) return;
        float x0 = r.centerX(), x1 = r.right - 12 * g.ms().dp, y0 = r.top + 14 * g.ms().dp, y1 = r.bottom - 30 * g.ms().dp, mx = 1;
        for (int i = 0; i < len; i++) mx = Math.max(mx, a[(head - len + i + a.length) % a.length]);
        g.path.reset();
        for (int i = 0; i < len; i++) {
            float v = a[(head - len + i + a.length) % a.length];
            float px = x0 + (x1 - x0) * i / (len - 1), py = y1 - v / mx * (y1 - y0);
            if (i == 0) g.path.moveTo(px, py); else g.path.lineTo(px, py);
        }
        g.p.setStyle(Paint.Style.STROKE); g.p.setStrokeWidth(1.5f * g.ms().dp); g.p.setColor(fg); c.drawPath(g.path, g.p); g.p.setStyle(Paint.Style.FILL);
    }

    String bytes(double b) { return b >= 1e9 ? String.format(Locale.US, "%.1f G", b / 1073741824.0) : b >= 1e6 ? String.format(Locale.US, "%.0f M", b / 1048576.0) : String.format(Locale.US, "%.0f K", b / 1024.0); }
    String rate(float bps) { return bps >= 1e6f ? String.format(Locale.US, "%.1f MB/s", bps / 1e6f) : String.format(Locale.US, "%.0f kB/s", bps / 1e3f); }

    // ================================================================== the command centre's own tiles (Ops)
    /** security posture: the open issues as the figure (OK with none), worst first, then what is in force */
    void secTile(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg) {
        Ops.Sec s = Ops.security(g.getContext(), d);
        int n = s.issues.size();
        ArrayList<String> L = new ArrayList<String>(s.issues);
        if (n == 0) L.addAll(s.fine); else if (!s.fine.isEmpty()) L.add(android.text.TextUtils.join(" \u00b7 ", s.fine));
        stat(c, t, n > 0 ? Metro.RED : fg, n == 0 ? "OK" : String.valueOf(n), n == 0 ? "SECURITY \u00b7 SECURE" : "SECURITY \u00b7 OPEN " + (n == 1 ? "ISSUE" : "ISSUES"),
                t.size == MetroStart.S_SMALL ? new String[0] : L.toArray(new String[0]));
    }

    /** device vitals: memory, storage, battery temperature and the thermal state as bars, uptime as text */
    void vitalsTile(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg) {
        if (d == null) { stat(c, t, fg, "--", "VITALS"); return; }
        RectF r = t.r;
        float dp = g.ms().dp, sd = g.ms().sd, x = r.left + 12 * dp, w = r.width() - 24 * dp;
        float diskPct = d.total > 0 ? (float) (100 * (d.total - d.free) / d.total) : -1;
        // the fourth bar: the thermal state where Android reports one, else the battery (this phone reports none)
        boolean heat = d.thermal >= 0;
        String[] lab = {"MEM", "DISK", "TEMP", heat ? "HEAT" : "BATT"};
        float[] v = {d.ramTotal > 0 ? d.ramPct / 100f : -1, diskPct / 100f, Float.isNaN(d.tempC) ? -1 : Math.max(0, Math.min(1, (d.tempC - 20) / 30f)), heat ? d.thermal / 6f : d.battery < 0 ? -1 : d.battery / 100f};
        String[] val = {d.ramTotal > 0 ? String.format(Locale.US, "%.0f%%", d.ramPct) : "--", diskPct < 0 ? "--" : String.format(Locale.US, "%.0f%%", diskPct),
                Float.isNaN(d.tempC) ? "--" : String.format(Locale.US, "%.0f\u00b0", d.tempC), heat ? new String[]{"NONE", "LIGHT", "MOD", "SEVERE", "CRIT", "EMERG", "OFF"}[Math.min(6, d.thermal)] : d.battery < 0 ? "--" : d.battery + "%"};
        float top = r.top + 10 * dp, bot = r.bottom - 24 * dp, step = (bot - top) / lab.length;
        float bx0 = x + 40 * dp, bx1 = x + w - 52 * dp;
        for (int i = 0; i < lab.length; i++) {
            float y = top + step * (i + 0.5f);
            g.bold(c, lab[i], x, y + 3.5f * sd, 9, g.dim(fg, 0.7f), Paint.Align.LEFT);
            g.p.setStyle(Paint.Style.FILL);
            g.p.setColor(g.dim(fg, 0.18f)); c.drawRect(bx0, y - 2 * dp, bx1, y + 2 * dp, g.p);
            if (v[i] >= 0) {
                boolean batt = i == 3 && !heat;                    // the battery warns when low, the rest when full
                g.p.setColor(batt ? (v[i] <= 0.15f ? Metro.RED : v[i] <= 0.3f ? 0xFFFF9E64 : fg) : v[i] >= 0.85f ? Metro.RED : v[i] >= 0.65f ? 0xFFFF9E64 : fg);
                c.drawRect(bx0, y - 2 * dp, bx0 + (bx1 - bx0) * Math.min(1, v[i]), y + 2 * dp, g.p);
            }
            g.bold(c, val[i], x + w, y + 3.5f * sd, 9, fg, Paint.Align.RIGHT);
        }
        g.bold(c, "VITALS \u00b7 UP " + (d.uptimeMs > 0 ? dur(d.uptimeMs).toUpperCase(Locale.ROOT) : "--"), x, r.bottom - 10 * dp, 10, fg, Paint.Align.LEFT);
    }

    /** today on one line: midnight to midnight, the night shaded, sunrise and sunset ticked, the next events as bars,
     *  the rain on its way in blue, a cursor at now; the next thing to come above it */
    void daylineTile(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg, long now) {
        RectF r = t.r;
        float dp = g.ms().dp, sd = g.ms().sd, x0 = r.left + 12 * dp, x1 = r.right - 12 * dp;
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
        final long day = k.getTimeInMillis();
        float ay = r.centerY() + 6 * dp, bh = 10 * dp;
        g.p.setStyle(Paint.Style.FILL);
        long[] sn = Ops.sun(d);
        g.p.setColor(g.dim(fg, 0.14f)); c.drawRect(x0, ay - bh / 2, x1, ay + bh / 2, g.p);   // the day
        if (sn != null && sn[0] > 0 && sn[1] > 0) {                // the night either side, darker
            g.p.setColor(0x99000000);
            c.drawRect(x0, ay - bh / 2, dx(sn[0], day, x0, x1), ay + bh / 2, g.p);
            c.drawRect(dx(sn[1], day, x0, x1), ay - bh / 2, x1, ay + bh / 2, g.p);
            g.p.setColor(0xFFE0AF68); c.drawRect(dx(sn[0], day, x0, x1) - dp / 2, ay - bh, dx(sn[0], day, x0, x1) + dp / 2, ay + bh, g.p);
            g.p.setColor(0xFFFF9E64); c.drawRect(dx(sn[1], day, x0, x1) - dp / 2, ay - bh, dx(sn[1], day, x0, x1) + dp / 2, ay + bh, g.p);
        }
        long[] rn = Sky.rain;                                     // rain coming: its window in blue
        if (rn != null && rn[0] > 0) { g.p.setColor(0xCC7AA2F7); c.drawRect(dx(rn[0], day, x0, x1), ay + bh / 2 + 2 * dp, dx(rn[1] > rn[0] ? rn[1] : rn[0] + 3600000L, day, x0, x1), ay + bh / 2 + 5 * dp, g.p); }
        String next = null; long nextAt = Long.MAX_VALUE;
        if (d != null) for (int e = 0; e < d.calN && e < 2; e++) {   // the events, as bars in the accent
            if (d.calB[e] <= 0) continue;
            long b = d.calB[e], en = d.calE[e] > b ? d.calE[e] : b + 3600000L;
            if (b >= day + 86400000L) continue;
            g.p.setColor(Metro.ACCENT); c.drawRect(dx(b, day, x0, x1), ay - bh / 2 - 5 * dp, Math.max(dx(b, day, x0, x1) + 2 * dp, dx(en, day, x0, x1)), ay - bh / 2 - 2 * dp, g.p);
            if (b > now && b < nextAt && d.calT[e] != null) { nextAt = b; next = g.hm(b) + " " + d.calT[e]; }
        }
        if (sn != null && sn[1] > now && sn[1] < nextAt) { nextAt = sn[1]; next = g.hm(sn[1]) + " sunset"; }
        if (rn != null && rn[0] > now && rn[0] < nextAt) { nextAt = rn[0]; next = g.hm(rn[0]) + " rain"; }
        for (int h = 0; h <= 24; h += 6) {                        // the hours
            float hx = x0 + (x1 - x0) * h / 24f;
            g.p.setColor(g.dim(fg, 0.4f)); c.drawRect(hx - dp / 2, ay + bh / 2, hx + dp / 2, ay + bh / 2 + 3 * dp, g.p);
            g.bold(c, String.format(Locale.US, "%02d", h % 24), Math.max(x0, Math.min(x1, hx)), ay + bh / 2 + 14 * sd, 8, g.dim(fg, 0.6f), h == 0 ? Paint.Align.LEFT : h == 24 ? Paint.Align.RIGHT : Paint.Align.CENTER);
        }
        float nx = dx(now, day, x0, x1);                          // now
        g.p.setColor(fg); c.drawRect(nx - dp, ay - bh, nx + dp, ay + bh, g.p);
        float w = x1 - x0;
        g.text(c, g.fit(next == null ? "nothing more today" : next.toLowerCase(Locale.getDefault()), 14, MetroShade.light, w), x0, r.top + 10 * dp + 14 * sd, 14, MetroShade.light, fg, Paint.Align.LEFT);
        if (next != null && nextAt > now) g.bold(c, "IN " + dur(nextAt - now).toUpperCase(Locale.ROOT), x0, r.top + 10 * dp + 30 * sd, 9, g.dim(fg, 0.7f), Paint.Align.LEFT);
        g.bold(c, "TODAY", x0, r.bottom - 10 * dp, 10, fg, Paint.Align.LEFT);
        g.nextWake = Math.min(g.nextWake, 60000 - now % 60000);  // the cursor moves with the minute
    }

    /** small bars over a hairline, one per value, scaled to the largest; hi (an index) drawn at full strength */
    void bars(Canvas c, float x0, float y0, float x1, float y1, long[] v, int hi, int fg) {
        long mx = 1;
        for (long a : v) mx = Math.max(mx, a);
        float bw = (x1 - x0) / v.length, dp = g.ms().dp;
        g.p.setStyle(Paint.Style.FILL);
        g.p.setColor(g.dim(fg, 0.25f)); c.drawRect(x0, y1 - Math.max(1, dp * 0.75f), x1, y1, g.p);
        for (int i = 0; i < v.length; i++) {
            if (v[i] <= 0) continue;
            g.p.setColor(i == hi ? fg : g.dim(fg, 0.5f));
            c.drawRect(x0 + i * bw + 1, y1 - Math.max(2 * dp, (y1 - y0) * v[i] / mx), x0 + (i + 1) * bw - 2 * dp, y1, g.p);
        }
    }

    static float dx(long t, long day, float x0, float x1) { return x0 + (x1 - x0) * Math.max(0, Math.min(1, (t - day) / 86400000f)); }

    void sysTile(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg) {
        if (d == null) { stat(c, t, fg, "--", "WAITING FOR THE HUD"); return; }
        switch (t.kind) {
            case MetroStart.K_BATT: {
                String l1 = d.charging ? "charging" + (d.plug != null ? " \u00B7 " + d.plug.toLowerCase(Locale.ROOT) : "") : "on battery";
                String l2 = d.fullInMs > 0 ? "full in " + dur(d.fullInMs) : d.health != null ? "health " + d.health.toLowerCase(Locale.ROOT) : "";
                String l3 = d.voltMv > 0 ? String.format(Locale.US, "%.2f V", d.voltMv / 1000f) : "";
                String fc = d.charging ? null : Report.forecast(g.ms().l, d);   // when it runs out at today's drain, and what used the most
                if (fc != null) { l2 = fc.toLowerCase(Locale.getDefault()); }
                stat(c, t, fg, d.battery + "%", "BATTERY", l1, l2, l3);
                break;
            }
            case MetroStart.K_POWER: stat(c, t, fg, Float.isNaN(d.pwrW) ? "--" : String.format(Locale.US, "%.1f W", d.pwrW), "POWER", d.pwrIn ? "in" : "out"); break;
            case MetroStart.K_TEMP: stat(c, t, fg, Float.isNaN(d.tempC) ? "--" : String.format(Locale.US, "%.0f\u00B0", d.tempC), "BATT TEMP", d.tempC >= 40 ? "hot" : ""); break;
            case MetroStart.K_RAM: stat(c, t, fg, d.ramTotal > 0 ? String.format(Locale.US, "%.0f%%", d.ramPct) : "--", "MEMORY", d.ramAvail >= 0 ? bytes(d.ramAvail) + " free" : ""); break;
            case MetroStart.K_DISK: stat(c, t, fg, bytes(d.free), "STORAGE FREE", "of " + bytes(d.total)); break;
            case MetroStart.K_NET: {
                String big = d.net == null ? "--" : d.net.toLowerCase(Locale.ROOT);
                String l1 = (d.carrier != null ? d.carrier : "") + (d.wifiRssi != Integer.MIN_VALUE ? (d.carrier != null ? " \u00B7 " : "") + d.wifiRssi + " dBm" : "")
                        + (d.linkMbps > 0 ? " \u00B7 " + d.linkMbps + " Mbps" : "") + (d.vpn ? " \u00B7 vpn" : " \u00B7 no vpn");
                String l2 = "\u2193 " + rate(d.rxBps) + "  \u2191 " + rate(d.txBps);
                long[] nt = Ops.netToday(g.getContext());              // data used since midnight, by Wi-Fi and mobile
                String l3 = nt == null ? "" : "today wi-fi " + Ops.bytes(nt[0]).toLowerCase(Locale.ROOT) + " \u00B7 mobile " + Ops.bytes(nt[1]).toLowerCase(Locale.ROOT);
                stat(c, t, fg, big, "NETWORK", l1, l2, l3);
                spark(c, t.r, d.hRx, d.hLen, d.hHead, fg);
                break;
            }
            case MetroStart.K_BT: {
                if (d.btN <= 0) { String bs = d.btState != null ? d.btState.toLowerCase(Locale.ROOT) : "";
                stat(c, t, fg, bs.contains("off") ? "off" : "0", "BLUETOOTH", bs.contains("off") ? "" : "nothing linked"); break; }
                String[] ls = new String[Math.min(3, d.btN)];
                for (int i = 0; i < ls.length; i++) ls[i] = (d.btName[i] == null ? "?" : d.btName[i].toLowerCase(Locale.getDefault())) + (d.btLvl[i] >= 0 ? " " + d.btLvl[i] + "%" : "");
                stat(c, t, fg, String.valueOf(d.btN), "BLUETOOTH", ls);
                break;
            }
            case MetroStart.K_UP: stat(c, t, fg, d.uptimeMs > 0 ? dur(d.uptimeMs) : "--", "UPTIME", d.unlocks > 0 ? d.unlocks + " unlocks" : ""); break;
            case MetroStart.K_STEPS: stat(c, t, fg, d.steps < 0 ? "--" : String.format(Locale.US, "%,d", d.steps).replace(',', ' '), "STEPS", "today"); break;
            case MetroStart.K_OS: {                                       // "ANDROID 17 \u00B7 ONE UI 9.0" -> 17 / one ui 9.0
                String os = d.os == null ? "" : d.os.toLowerCase(Locale.ROOT);
                String[] parts = os.split(" \u00B7 ");
                String ver = parts.length > 0 ? parts[0].replace("android", "").trim() : "--";
                stat(c, t, fg, ver.length() == 0 ? "--" : ver, "ANDROID", parts.length > 1 ? parts[1] : "");
                break;
            }
            default: break;
        }
    }

    /** largest size (sp, from max down to min) at which s fits maxW on one line */
    float fitSize(String s, Typeface tf, float max, float min, float maxW) {
        g.p.setTypeface(tf);
        String key = g.memoKey('s', s, tf, max, maxW, Math.round(min * 100));
        Float got = (Float) g.memo(key);
        if (got != null) { g.p.setTextSize(got * g.ms().sd); return got; }
        float z = max;
        for (; z > min; z -= 1) { g.p.setTextSize(z * g.ms().sd); if (g.p.measureText(s) <= maxW) break; }
        if (z <= min) { z = min; g.p.setTextSize(z * g.ms().sd); }
        g.memo(key, z);
        return z;
    }

    // ---- minimap: heading-up radar of the places around you (OpenStreetMap), a view cone when the compass is live
    void mapTile(Canvas c, MetroStart.Tile t, HudRenderer.Data d, int fg) {
        RectF r = t.r;
        boolean wide = t.size == MetroStart.S_WIDE;
        float side = wide ? r.height() : Math.min(r.width(), r.height());
        float cx = wide ? r.left + side / 2 : r.centerX(), cy = r.centerY();
        float R = side / 2 - (t.size == MetroStart.S_SMALL ? 8 : 14) * g.ms().dp;
        double range = t.size == MetroStart.S_SMALL ? 300 : 500;
        g.p.setStyle(Paint.Style.STROKE); g.p.setStrokeWidth(Math.max(1, g.ms().dp));
        g.p.setColor(g.dim(fg, 0.22f)); c.drawCircle(cx, cy, R, g.p);
        g.p.setColor(g.dim(fg, 0.12f)); c.drawCircle(cx, cy, R * 0.5f, g.p);
        c.drawLine(cx - R, cy, cx + R, cy, g.p); c.drawLine(cx, cy - R, cx, cy + R, g.p);
        g.p.setStyle(Paint.Style.FILL);
        String label = "MINIMAP \u00b7 " + Math.round(range) + " M \u00b7 \u00a9 OSM";   // OpenStreetMap attribution (ODbL)
        if (d == null || Double.isNaN(d.obsLat)) {
            g.text(c, "NO FIX", cx, cy + 4 * g.ms().sd, 12, MetroShade.condS, g.dim(fg, 0.7f), Paint.Align.CENTER);
            if (t.size != MetroStart.S_SMALL) g.bold(c, label, r.left + 12 * g.ms().dp, r.bottom - 8 * g.ms().dp, 10, g.dim(fg, 0.7f), Paint.Align.LEFT);
            return;
        }
        g.ms().pois(d);
        boolean live = !Float.isNaN(g.ms().mapHead);
        double h = Math.toRadians(live ? g.ms().mapHead : 0);
        double kx = Math.cos(Math.toRadians(d.obsLat)) * 111320, ky = 110540, ch = Math.cos(h), shh = Math.sin(h);
        float sc = (float) (R / range);
        if (live) {                                            // view cone, straight up (heading up)
            g.path.reset(); g.path.moveTo(cx, cy);
            g.path.arcTo(new RectF(cx - R * 0.95f, cy - R * 0.95f, cx + R * 0.95f, cy + R * 0.95f), -120, 60);
            g.path.close();
            g.p.setShader(new android.graphics.RadialGradient(cx, cy, R, Metro.accent(0x70), Metro.accent(0), android.graphics.Shader.TileMode.CLAMP));
            c.drawPath(g.path, g.p);
            g.p.setShader(null);
        }
        float nx = cx - (float) shh * R, ny = cy - (float) ch * R;  // north on the ring
        g.p.setColor(0xFF000000); c.drawCircle(nx, ny, 6 * g.ms().dp, g.p);
        g.text(c, "N", nx, ny + 4 * g.ms().sd, 11, MetroShade.condS, live ? Metro.ACCENT : g.dim(fg, 0.6f), Paint.Align.CENTER);
        int[] near = new int[3]; double[] nd = {1e9, 1e9, 1e9};
        for (int i = 0; i < g.ms().poiLL.size(); i++) {
            double[] ll = g.ms().poiLL.get(i);
            double ex = (ll[1] - d.obsLon) * kx, ey = (ll[0] - d.obsLat) * ky, dist = Math.hypot(ex, ey);
            for (int j = 0; j < 3; j++) if (dist < nd[j]) {
                for (int m = 2; m > j; m--) { nd[m] = nd[m - 1]; near[m] = near[m - 1]; }
                nd[j] = dist; near[j] = i; break;
            }
            if (dist > range * 1.04) continue;
            float px0 = cx + (float) ((ex * ch - ey * shh) * sc), py0 = cy - (float) ((ex * shh + ey * ch) * sc);
            g.p.setColor(poiColour(g.ms().poiTN.get(i)[0]));
            c.drawCircle(px0, py0, (t.size == MetroStart.S_SMALL ? 2 : 2.6f) * g.ms().dp, g.p);
        }
        g.p.setColor(Metro.ACCENT);                               // you
        g.path.reset(); g.path.moveTo(cx, cy - 6 * g.ms().dp); g.path.lineTo(cx + 4.5f * g.ms().dp, cy + 4.5f * g.ms().dp); g.path.lineTo(cx, cy + 2 * g.ms().dp); g.path.lineTo(cx - 4.5f * g.ms().dp, cy + 4.5f * g.ms().dp); g.path.close();
        c.drawPath(g.path, g.p);
        if (t.size == MetroStart.S_SMALL) return;
        if (wide) {                                            // the three nearest, beside the radar
            float x = r.left + side + 4 * g.ms().dp, w = r.right - x - 14 * g.ms().dp, y = r.top + 22 * g.ms().dp;
            for (int j = 0; j < 3; j++) {
                if (nd[j] > 5e8) break;
                String[] tn = g.ms().poiTN.get(near[j]);
                g.p.setColor(poiColour(tn[0])); c.drawRect(x, y - 9 * g.ms().dp, x + 4 * g.ms().dp, y + 2 * g.ms().dp, g.p);
                String nm = tn[1].isEmpty() ? tn[0] : tn[1].toLowerCase(Locale.getDefault());
                g.text(c, g.fit(nm, 14, MetroShade.regular, w - 10 * g.ms().dp), x + 10 * g.ms().dp, y, 14, MetroShade.regular, fg, Paint.Align.LEFT);
                g.text(c, tn[0].toUpperCase(Locale.US) + " \u00b7 " + Math.round(nd[j]) + " M", x + 10 * g.ms().dp, y + 14 * g.ms().sd, 10, MetroShade.condS, g.dim(fg, 0.7f), Paint.Align.LEFT);
                y += 36 * g.ms().sd;
            }
            if (g.ms().poiLL.isEmpty()) g.text(c, g.ms().poiBusy ? "scanning\u2026" : "no places yet", x, y, 12, g.ms().l.mono, g.dim(fg, 0.7f), Paint.Align.LEFT);
            g.bold(c, label, x, r.bottom - 8 * g.ms().dp, 10, g.dim(fg, 0.7f), Paint.Align.LEFT);
        } else g.bold(c, label, r.left + 12 * g.ms().dp, r.bottom - 8 * g.ms().dp, 10, g.dim(fg, 0.7f), Paint.Align.LEFT);
    }

    int poiColour(String type) {
        switch (type) {
            case "food": return 0xFFFF9E64; case "shop": return 0xFF9ECE6A; case "med": return 0xFFF7768E;
            case "fuel": return 0xFFE0AF68; case "cash": return 0xFFBB9AF7; case "transit": return 0xFF7DCFFF;
            default: return Metro.DIM;
        }
    }

    // ---- app: text only, as Metro intended, on the app's own icon colour; the unread count in big light
    //      type; medium / wide tiles peek at the latest notification
    void appTile(Canvas c, MetroStart.Tile t, int fg, int bg, int idx, long now) {
        RectF r = t.r;
        HudLauncher.App a = g.ms().app(t.key);
        if (a == null) return;
        String pkg = a.cn.getPackageName();
        String name = a.label.toLowerCase(Locale.getDefault());
        int badge = a.work ? 0 : Link.badge(pkg);
        boolean playing = !a.work && Link.mediaActive() && pkg.equals(Link.mPkg);
        if (t.size == MetroStart.S_SMALL) {
            float x = r.left + 8 * g.ms().dp, w = r.width() - 16 * g.ms().dp;
            int sn = -1;                                       // live tile peek: the face slides up to show who wrote
            for (int i = 0; i < Link.nKey.length; i++) if (i < Link.nPkg.length && pkg.equals(Link.nPkg[i])) { sn = i; break; }
            float sv = sn >= 0 && !a.work ? g.phase(now, MetroStart.PEEK_MS, idx, 0.42f) : 0;
            int sk = c.save();
            c.translate(0, -sv * r.height());
            if (sn >= 0 && sv > 0) {
                String who = sn < Link.nTitle.length && Link.nTitle[sn].length() > 0 ? Link.nTitle[sn] : a.label;
                float by = r.top + r.height();
                g.text(c, String.valueOf(Math.max(1, badge)), x, by + 8 * g.ms().dp + 25 * g.ms().sd, 30, MetroShade.light, fg, Paint.Align.LEFT);
                ArrayList<String> W = g.wrap(who.toLowerCase(Locale.getDefault()), 11, MetroShade.regular, w, 2);
                for (int i = 0; i < W.size(); i++) g.text(c, W.get(i), x, by + r.height() - 8 * g.ms().dp - (W.size() - 1 - i) * 13 * g.ms().sd, 11, MetroShade.regular, fg, Paint.Align.LEFT);
            }
            if (badge > 0) g.text(c, badge > 99 ? "99+" : String.valueOf(badge), x, r.top + 8 * g.ms().dp + 25 * g.ms().sd, 30, MetroShade.light, fg, Paint.Align.LEFT);
            else if (playing) g.text(c, "\u25B8", x, r.top + 8 * g.ms().dp + 25 * g.ms().sd, 30, MetroShade.light, fg, Paint.Align.LEFT);
            else if (!a.work && !pkg.equals(g.getContext().getPackageName())) {   // nothing waiting: today's use (not TN-HUD's own pages: that is home's time)
                String u = AppUse.todayLine(AppUse.of(g.getContext(), pkg));
                if (u != null) g.bold(c, g.fit(u.replace(" TODAY", ""), 9, g.ms().l.mono, w), x, r.top + 8 * g.ms().dp + 9 * g.ms().sd, 9, g.dim(fg, 0.7f), Paint.Align.LEFT);
            }
            float z = fitSize(name, MetroShade.light, 17, 11, w);
            ArrayList<String> L = z > 11 ? null : g.wrap(name, 11, MetroShade.light, w, 2);
            if (L == null) g.text(c, name, x, r.bottom - 8 * g.ms().dp, z, MetroShade.light, fg, Paint.Align.LEFT);
            else for (int i = 0; i < L.size(); i++) g.text(c, L.get(i), x, r.bottom - 8 * g.ms().dp - (L.size() - 1 - i) * 13 * g.ms().sd, 11, MetroShade.light, fg, Paint.Align.LEFT);
            c.restoreToCount(sk);
            return;
        }
        int note = -1, count = 0;
        for (int i = 0; i < Link.nKey.length; i++) if (i < Link.nPkg.length && pkg.equals(Link.nPkg[i])) { if (note < 0) note = i; count++; }
        float v = note >= 0 && !a.work ? g.phase(now, MetroStart.PEEK_MS, idx, 0.42f) : 0;
        float x = r.left + 12 * g.ms().dp, w = r.width() - 24 * g.ms().dp, hgt = r.height();
        int k = c.save();
        c.translate(0, -v * hgt);
        // face: unread count top left, the name along the bottom
        int n = badge > 0 ? badge : count;
        if (n > 0) g.text(c, String.valueOf(Math.min(n, 999)), x, r.top + 10 * g.ms().dp + 52 * g.ms().sd, 64, MetroShade.light, fg, Paint.Align.LEFT);
        else if (!playing && !a.work && !pkg.equals(g.getContext().getPackageName())) {   // nothing waiting: today's use and the last time (not TN-HUD's own pages)
            long[] u = AppUse.of(g.getContext(), pkg);
            String tl = AppUse.todayLine(u);
            float ry = r.top + 10 * g.ms().dp + 10 * g.ms().sd;
            if (tl != null) { g.bold(c, g.fit(tl, 10, g.ms().l.mono, w), x, ry, 10, g.dim(fg, 0.8f), Paint.Align.LEFT); ry += 14 * g.ms().sd; }
            if (u != null && u[1] > 0 && now - u[1] < 86400000L) g.bold(c, g.fit("LAST " + g.hm(u[1]), 10, g.ms().l.mono, w), x, ry, 10, g.dim(fg, 0.6f), Paint.Align.LEFT);
        }
        if (playing && Link.mTitle != null) g.text(c, g.fit("\u25B8 " + Link.mTitle, 11, g.ms().l.mono, w), x, r.bottom - 38 * g.ms().dp, 11, g.ms().l.mono, fg, Paint.Align.LEFT);
        float z = fitSize(name, MetroShade.light, 24, 14, w);
        g.text(c, g.fit(name, z, MetroShade.light, w), x, r.bottom - 10 * g.ms().dp, z, MetroShade.light, fg, Paint.Align.LEFT);
        // back: latest notification
        if (note >= 0) {
            float y = r.top + hgt + 10 * g.ms().dp;
            String title = note < Link.nTitle.length ? Link.nTitle[note] : "";
            String body = note < Link.nText.length ? Link.nText[note] : "";
            if (title.length() > 0) { y += 13 * g.ms().sd; g.text(c, g.fit(title, 13, MetroShade.semi, w), x, y, 13, MetroShade.semi, fg, Paint.Align.LEFT); }
            for (String line : g.wrap(body, 13, MetroShade.light, w, 2)) { y += 16 * g.ms().sd; g.text(c, line, x, y, 13, MetroShade.light, fg, Paint.Align.LEFT); }
            long at = note < Link.nWhen.length ? Link.nWhen[note] : 0;
            String foot = (count > 1 ? "+" + (count - 1) + " MORE" : a.label.toUpperCase(Locale.getDefault())) + (at > 0 ? " \u00B7 " + g.hm(at) : "");
            g.bold(c, g.fit(foot, 10, g.ms().l.mono, w), x, r.bottom + hgt - 10 * g.ms().dp, 10, fg, Paint.Align.LEFT);
        }
        c.restoreToCount(k);
    }

}
