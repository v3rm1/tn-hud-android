package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/** Game night (search "game night"; Bgg): how many of you and how long you have, the games of yours that fit; tap one
 *  to invite someone (free evenings from the calendar, in the app you use with them) or to plan the dinner too. */
public class GameNightAct extends Activity {
    static final int REQ_CONTACT = 51;
    static final int[] TIMES = {30, 60, 90, 120, 180, 240};
    V v;
    ArrayList<Bgg.Game> games;
    String status;
    Bgg.Game inviting;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        v = new V(this);
        PageView.host(this, v);
        games = Bgg.load(this);
        if (games.isEmpty() && !Prefs.of(this).getString("bggToken", "").isEmpty()) refresh();
    }

    void setup() {
        final android.content.SharedPreferences p = Prefs.of(this);
        PageView.ask(this, "BoardGameGeek user name", "your BGG user name", p.getString("bggUser", ""), android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() { public void on(final String u) {
            PageView.ask(GameNightAct.this, "BGG application token", "from boardgamegeek.com/applications", p.getString("bggToken", ""), android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    new PageView.Got() { public void on(String t) {
                        p.edit().putString("bggUser", u).putString("bggToken", t).apply();
                        refresh();
                    } });
        } });
    }

    void refresh() {
        status = "Fetching your collection (BGG queues it; a minute or two)…"; v.invalidate();
        new Thread(new Runnable() { public void run() {
            String s;
            try { int n = Bgg.refresh(GameNightAct.this); s = n + " games"; }
            catch (SecurityException e) { s = "BGG refused the token: check it on boardgamegeek.com/applications"; }
            catch (Throwable e) { s = "Couldn't fetch: " + e.getMessage(); }
            final String said = s;
            runOnUiThread(new Runnable() { public void run() { games = Bgg.load(GameNightAct.this); status = said; v.invalidate(); } });
        } }).start();
    }

    void chosen(final Bgg.Game g) {
        PageView.pick(this, g.name, new String[]{"Invite someone", "Plan the dinner too", "Open on BGG"}, new Glass.Pick() { public void on(int w) {
            if (w == 0) {
                inviting = g;
                try { startActivityForResult(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_CONTACT); }
                catch (Throwable t) { Metro.toast(GameNightAct.this, "No contacts app"); }
            } else if (w == 1) {
                Prefs.of(GameNightAct.this).edit().putInt("dnGuests", Prefs.of(GameNightAct.this).getInt("gnPlayers", 4)).apply();
                startActivity(new Intent(GameNightAct.this, KitchenAct.class).putExtra("page", "dinner"));
            } else {
                try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://boardgamegeek.com/boardgame/" + g.id))); } catch (Throwable ignored) { }
            }
        } });
    }

    @Override protected void onActivityResult(int rc, int res, Intent d) {
        if (rc != REQ_CONTACT || res != RESULT_OK || d == null || d.getData() == null || inviting == null) return;
        String name = null, number = null;
        android.database.Cursor q = null;
        try {
            q = getContentResolver().query(d.getData(), new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null);
            if (q != null && q.moveToFirst()) { name = q.getString(0); number = q.getString(1); }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        if (name == null) return;
        int n = Prefs.of(this).getInt("gnPlayers", 4);
        String text = "Game night? I'm thinking " + inviting.name + " (" + n + " players, " + (inviting.maxT > 0 ? "about " + inviting.maxT + " min" : "an evening") + ").";
        ArrayList<Long> slots = Plan.find(this, Plan.range("this week", Calendar.getInstance()));
        if (slots != null && !slots.isEmpty()) text += " " + Plan.message(slots, System.currentTimeMillis()).replace("Free to meet? ", "");
        try { startActivity(Plan.compose(this, name, number, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable t) { Metro.toast(this, "No messaging app"); }
    }

    final class V extends PageView {
        V(Context c) { super(c); settingsGroup = "Days & notes"; }

        @Override float draw(Canvas c, float w) {
            final android.content.SharedPreferences p = Prefs.of(getContext());
            float m = 16 * dp, y = header(c, "GAME NIGHT");
            if (status != null) { y += 28 * dp; y = wrap(c, status, m, y, w - 2 * m, 14, 0x99FFFFFF, false) - 14 * 1.3f * dp; }
            if (p.getString("bggToken", "").isEmpty()) {
                y = wrap(c, "Your BoardGameGeek collection decides what fits tonight. BGG wants an application token for this: register one (free) at boardgamegeek.com/applications, then enter your user name and the token.",
                        m, y + 40 * dp, w - 2 * m, 16, 0xCCFFFFFF, false);
                solid(c, "SET UP", m, y + 10 * dp, new Runnable() { public void run() { setup(); } });
                button(c, "OPEN BGG", m + 110 * dp, y + 10 * dp, Metro.ACCENT, new Runnable() { public void run() {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://boardgamegeek.com/applications"))); } catch (Throwable ignored) { }
                } });
                return y + 50 * dp;
            }
            final int n = p.getInt("gnPlayers", 4), t = p.getInt("gnTime", 120);
            y += 56 * dp;
            text(c, String.valueOf(n), m + 60 * dp, y, 44, 0xFFFFFFFF, Paint.Align.CENTER, false);
            text(c, "PLAYERS", m + 110 * dp, y, 11, 0x99FFFFFF, Paint.Align.LEFT, true);
            button(c, "−", m, y - 28 * dp, Metro.ACCENT, new Runnable() { public void run() { p.edit().putInt("gnPlayers", Math.max(1, n - 1)).apply(); } });
            button(c, "+", w - m - 40 * dp, y - 28 * dp, Metro.ACCENT, new Runnable() { public void run() { p.edit().putInt("gnPlayers", Math.min(12, n + 1)).apply(); } });
            y += 24 * dp;
            float bx = m;
            for (final int tt : TIMES) {
                String lab = tt < 60 ? tt + "M" : tt % 60 == 0 ? (tt / 60) + "H" : (tt / 60) + "½H";
                if (bx + 60 * dp > w - m) { bx = m; y += 42 * dp; }
                Runnable r = new Runnable() { public void run() { p.edit().putInt("gnTime", tt).apply(); } };
                bx = (tt == t ? solid(c, lab, bx, y, r) : button(c, lab, bx, y, 0x99FFFFFF, r)) + 6 * dp;
            }
            y += 40 * dp;
            ArrayList<Bgg.Game> F = Bgg.fit(games, n, t);
            y += 20 * dp;
            text(c, F.size() + " OF " + games.size() + " FIT", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            for (int i = 0; i < Math.min(12, F.size()); i++) {
                final Bgg.Game g = F.get(i);
                y += 34 * dp;
                text(c, g.name, m, y, 18, 0xFFFFFFFF, Paint.Align.LEFT, false);
                String tm = g.minT == g.maxT ? g.maxT + " MIN" : g.minT + "–" + g.maxT + " MIN";
                StringBuilder sub = new StringBuilder(g.minP + "–" + g.maxP + " · " + tm);
                if (Bgg.in(g.best, n)) sub.append(" · BEST WITH ").append(n);
                else if (Bgg.in(g.rec, n)) sub.append(" · GOOD WITH ").append(n);
                if (g.weight > 0) sub.append(String.format(Locale.ROOT, " · WEIGHT %.1f", g.weight));
                sub.append(g.plays == 0 ? " · NEVER PLAYED" : " · PLAYED " + g.plays + "×");
                text(c, sub.toString(), m, y + 17 * dp, 10, 0x99FFFFFF, Paint.Align.LEFT, true);
                tap(0, y - 24 * dp, w, y + 24 * dp, new Runnable() { public void run() { chosen(g); } });
                y += 12 * dp;
            }
            y += 44 * dp;
            float b2 = button(c, "REFRESH", m, y, 0x99FFFFFF, new Runnable() { public void run() { refresh(); } });
            button(c, "ACCOUNT", b2 + 8 * dp, y, 0x99FFFFFF, new Runnable() { public void run() { setup(); } });
            long at = p.getLong("bggAt", 0);
            if (at > 0) text(c, "UPDATED " + new java.text.SimpleDateFormat("d MMM", Locale.UK).format(new java.util.Date(at)).toUpperCase(Locale.UK), w - m, y + 22 * dp, 10, 0x55FFFFFF, Paint.Align.RIGHT, true);
            return y + 34 * dp;
        }
    }
}
