package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.Locale;

/** Backlog roulette (search "backlog roulette"; Steam): tonight's free time, SPIN for a game from your Steam library
 *  that fits it, why it was picked, your hours and achievements in it; the runners-up below. */
public class RouletteAct extends Activity {
    V v;
    ArrayList<Steam.Game> games;
    String status;
    int free = -1;
    Steam.Game pick;
    long spinUntil;
    final java.util.Random rnd = new java.util.Random();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        v = new V(this);
        PageView.host(this, v);
        games = Steam.load(this);
        new Thread(new Runnable() { public void run() {
            long now = System.currentTimeMillis();
            long bed = Steam.bedtime(RouletteAct.this, now);
            final int f = Steam.freeMinutes(now, bed, Plan.busy(RouletteAct.this, now, bed));
            runOnUiThread(new Runnable() { public void run() { free = f; v.invalidate(); } });
        } }).start();
        if (games.isEmpty() && !Prefs.of(this).getString("stKey", "").isEmpty()) refresh();
    }

    void setup() {
        final android.content.SharedPreferences p = Prefs.of(this);
        final int pw = android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD;
        PageView.ask(this, "Steam Web API key", "from steamcommunity.com/dev/apikey", p.getString("stKey", ""), pw, new PageView.Got() { public void on(final String k) {
            PageView.ask(RouletteAct.this, "Your Steam profile", "SteamID64, profile name or link", p.getString("stId", ""), android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() { public void on(final String id) {
                p.edit().putString("stKey", k).putString("stId", id).apply();
                PageView.pick(RouletteAct.this, "Time to beat from IGDB? (optional)", new String[]{"Add a Twitch application", "Skip"}, new Glass.Pick() { public void on(int w) {
                    if (w == 1) { refresh(); return; }
                    PageView.ask(RouletteAct.this, "Twitch client id", "dev.twitch.tv/console", p.getString("igId", ""), android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() { public void on(final String ci) {
                        PageView.ask(RouletteAct.this, "Twitch client secret", "", p.getString("igSecret", ""), pw, new PageView.Got() { public void on(String cs) {
                            p.edit().putString("igId", ci).putString("igSecret", cs).apply();
                            refresh();
                        } });
                    } });
                } });
            } });
        } });
    }

    void refresh() {
        status = "Fetching your library…"; v.invalidate();
        new Thread(new Runnable() { public void run() {
            String s;
            try { s = Steam.refresh(RouletteAct.this) + " games"; } catch (Throwable e) { s = "Couldn't fetch: " + e.getMessage(); }
            final String said = s;
            runOnUiThread(new Runnable() { public void run() { games = Steam.load(RouletteAct.this); status = said; v.invalidate(); } });
        } }).start();
    }

    void spin() {
        if (games.isEmpty() || free < 0) return;
        final Steam.Game g = Steam.spin(Steam.ranked(games, free, System.currentTimeMillis() / 1000), free, System.currentTimeMillis() / 1000, rnd);
        if (g == null) return;
        spinUntil = System.currentTimeMillis() + 1600;
        pick = g;
        v.invalidate();
        if (g.ach == -1) new Thread(new Runnable() { public void run() {
            Steam.achievements(RouletteAct.this, g);
            try { Steam.save(RouletteAct.this, games); } catch (Throwable ignored) { }
            runOnUiThread(new Runnable() { public void run() { v.invalidate(); } });
        } }).start();
    }

    final class V extends PageView {
        V(Context c) { super(c); settingsGroup = "Days & notes"; }

        @Override float draw(Canvas c, float w) {
            android.content.SharedPreferences p = Prefs.of(getContext());
            float m = 16 * dp, y = header(c, "BACKLOG ROULETTE");
            if (status != null) { y += 28 * dp; y = wrap(c, status, m, y, w - 2 * m, 14, 0x99FFFFFF, false) - 14 * 1.3f * dp; }
            if (p.getString("stKey", "").isEmpty()) {
                y = wrap(c, "Your Steam library and tonight's free time pick a game. Steam wants a Web API key for the library (steamcommunity.com/dev/apikey, any domain name will do), and your profile's game details set to public.",
                        m, y + 40 * dp, w - 2 * m, 16, 0xCCFFFFFF, false);
                solid(c, "SET UP", m, y + 10 * dp, new Runnable() { public void run() { setup(); } });
                return y + 50 * dp;
            }
            long nowSec = System.currentTimeMillis() / 1000;
            y += 56 * dp;
            text(c, free < 0 ? "…" : Steam.hours(free).toLowerCase(Locale.ROOT), m, y, 44, 0xFFFFFFFF, Paint.Align.LEFT, false);
            text(c, "FREE TONIGHT", w - m, y, 11, 0x99FFFFFF, Paint.Align.RIGHT, true);
            y += 30 * dp;
            ArrayList<Steam.Game> R = free < 0 ? new ArrayList<Steam.Game>() : Steam.ranked(games, free, nowSec);
            boolean spinning = System.currentTimeMillis() < spinUntil;
            if (pick != null) {
                y += 40 * dp;
                Steam.Game show = pick;
                if (spinning && !R.isEmpty()) { show = R.get(rnd.nextInt(Math.min(10, R.size()))); postInvalidateDelayed(70); }
                y = wrap(c, show.name, m, y, w - 2 * m, 30, spinning ? 0x99FFFFFF : Metro.ACCENT, false);
                if (!spinning) {
                    text(c, Steam.why(pick, free, nowSec), m, y, 11, 0xDDFFFFFF, Paint.Align.LEFT, true);
                    y += 20 * dp;
                    String ach = pick.ach >= 0 ? " · ACHIEVEMENTS " + pick.ach + " %" : pick.ach == -1 ? " · ACHIEVEMENTS …" : "";
                    text(c, Steam.hours(pick.playMin) + " PLAYED" + (pick.ttbMin > 0 ? " OF ~" + Steam.hours(pick.ttbMin) : "") + ach, m, y, 10, 0x99FFFFFF, Paint.Align.LEFT, true);
                    if (pick.ttbMin > 0) {
                        y += 14 * dp;
                        q.setStyle(Paint.Style.FILL); q.setColor(0x22FFFFFF); c.drawRect(m, y, w - m, y + 6 * dp, q);
                        q.setColor(Metro.ACCENT); c.drawRect(m, y, m + (w - 2 * m) * Math.min(1f, pick.playMin / (float) pick.ttbMin), y + 6 * dp, q);
                        y += 6 * dp;
                    }
                    final long app = pick.appid;
                    y += 18 * dp;
                    button(c, "STORE PAGE", m, y, 0x99FFFFFF, new Runnable() { public void run() {
                        try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://store.steampowered.com/app/" + app))); } catch (Throwable ignored) { }
                    } });
                    y += 34 * dp;
                }
            }
            y += 30 * dp;
            solid(c, pick == null ? "SPIN" : "SPIN AGAIN", m, y, new Runnable() { public void run() { spin(); } });
            y += 64 * dp;
            if (!R.isEmpty()) {
                text(c, "THE TOP OF THE WHEEL · " + games.size() + " GAMES", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
                for (int i = 0; i < Math.min(10, R.size()); i++) {
                    Steam.Game g = R.get(i);
                    y += 30 * dp;
                    text(c, g.name, m, y, 16, 0xFFFFFFFF, Paint.Align.LEFT, false);
                    text(c, Steam.why(g, free, nowSec), m, y + 15 * dp, 10, 0x77FFFFFF, Paint.Align.LEFT, true);
                    y += 8 * dp;
                }
            }
            y += 44 * dp;
            float b2 = button(c, "REFRESH", m, y, 0x99FFFFFF, new Runnable() { public void run() { refresh(); } });
            button(c, "ACCOUNT", b2 + 8 * dp, y, 0x99FFFFFF, new Runnable() { public void run() { setup(); } });
            return y + 34 * dp;
        }
    }
}
