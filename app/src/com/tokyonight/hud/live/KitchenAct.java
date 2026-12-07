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

/**
 * The kitchen deck (search "kitchen", Share > Kitchen deck with a recipe's link): the saved recipes, the running
 * timers, the dinner countdown, ferments, what is in season and the markets near home.
 *
 *   recipe   its ingredients for the servings you ask (Recipe.scale); tap the ones you're missing, TO LIST puts them on
 *            the shopping list (Recipe.item). COOK for the steps.
 *   cook     one step at a time in large type, the screen kept on; each time in the step is a chip that starts a
 *            timer (Kitchen), several at once, counting down here and in their notifications.
 *   dinner   dishes and a time to serve (Dinner); the plan's steps from the first, START to have each buzz.
 */
public class KitchenAct extends Activity {
    static final int LIST = 0, RECIPE = 1, COOK = 2, DINNER = 3;
    V v;
    android.widget.ScrollView sv;
    int mode = LIST, step, servings;
    Recipe cur;
    final java.util.HashSet<Integer> need = new java.util.HashSet<Integer>();
    String busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        v = new V(this);
        sv = PageView.host(this, v);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);    // hands in dough
        handle(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handle(i); }

    @Override protected void onResume() { super.onResume(); v.invalidate(); }

    void handle(Intent i) {
        if (i == null) return;
        if ("dinner".equals(i.getStringExtra("page"))) { go(DINNER); return; }
        String t = Intent.ACTION_SEND.equals(i.getAction()) ? i.getStringExtra(Intent.EXTRA_TEXT) : i.getDataString();
        if (t == null) return;
        java.util.regex.Matcher m = Recipe.URL.matcher(t);
        if (m.find()) load(m.group());
    }

    void go(int to) { mode = to; sv.scrollTo(0, 0); v.invalidate(); }

    @Override public void onBackPressed() {
        if (mode == COOK) go(RECIPE);
        else if (mode != LIST) go(LIST);
        else super.onBackPressed();
    }

    void load(final String url) {
        busy = "Reading the recipe…"; v.invalidate();
        new Thread(new Runnable() { public void run() {
            Recipe r = null; String err = null;
            try { r = Recipe.fetch(url); if (r == null) err = "No recipe on that page (it carries no schema.org Recipe)"; }
            catch (Throwable e) { err = "Couldn't load the page"; }
            final Recipe got = r; final String why = err;
            runOnUiThread(new Runnable() { public void run() {
                busy = null;
                if (got == null) { Metro.toast(KitchenAct.this, why); v.invalidate(); return; }
                got.save(KitchenAct.this);
                open(got);
            } });
        } }).start();
    }

    void open(Recipe r) {
        cur = r; need.clear(); step = 0;
        int g = Prefs.of(this).getInt("dnGuests", 0);
        servings = Dinner.ids(this).contains(r.id) && g > 0 ? g : r.serves > 0 ? r.serves : 2;
        go(RECIPE);
    }

    void fromLink() {
        String clip = null;
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm.hasPrimaryClip()) clip = String.valueOf(cm.getPrimaryClip().getItemAt(0).coerceToText(this));
        } catch (Throwable ignored) { }
        String now = clip != null && Recipe.URL.matcher(clip).find() ? clip : "";
        PageView.ask(this, "Recipe link", "https://…", now, android.text.InputType.TYPE_TEXT_VARIATION_URI | android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() { public void on(String s) {
            java.util.regex.Matcher m = Recipe.URL.matcher(s);
            if (m.find()) load(m.group()); else Metro.toast(KitchenAct.this, "Not a link");
        } });
    }

    void serveTime() {
        Calendar k = Calendar.getInstance();
        long s = Prefs.of(this).getLong("dnServe", 0);
        if (s > System.currentTimeMillis()) k.setTimeInMillis(s); else { k.set(Calendar.HOUR_OF_DAY, 19); k.set(Calendar.MINUTE, 30); }
        final Calendar day = (Calendar) k.clone();
        new android.app.DatePickerDialog(this, android.R.style.Theme_Material_Dialog_Alert, new android.app.DatePickerDialog.OnDateSetListener() {
            public void onDateSet(android.widget.DatePicker dp, int y, int mo, int d) {
                day.set(y, mo, d);
                new android.app.TimePickerDialog(KitchenAct.this, android.R.style.Theme_Material_Dialog_Alert, new android.app.TimePickerDialog.OnTimeSetListener() {
                    public void onTimeSet(android.widget.TimePicker tp, int h, int mi) {
                        day.set(Calendar.HOUR_OF_DAY, h); day.set(Calendar.MINUTE, mi); day.set(Calendar.SECOND, 0); day.set(Calendar.MILLISECOND, 0);
                        long t = day.getTimeInMillis();
                        android.content.SharedPreferences.Editor e = Prefs.of(KitchenAct.this).edit().putLong("dnServe", t);
                        Object[] ev = Dinner.event(KitchenAct.this, t);
                        if (ev != null) e.putString("dnEvent", (String) ev[0]).putInt("dnGuests", (Integer) ev[1]);
                        else e.putString("dnEvent", "");
                        e.apply();
                        if (ev != null) Metro.toast(KitchenAct.this, ev[0] + ": " + ev[1] + " people");
                        v.invalidate();
                    } }, day.get(Calendar.HOUR_OF_DAY), day.get(Calendar.MINUTE), true).show();
            } }, k.get(Calendar.YEAR), k.get(Calendar.MONTH), k.get(Calendar.DAY_OF_MONTH)).show();
    }

    final class V extends PageView {
        V(Context c) { super(c); }

        @Override float draw(Canvas c, float w) {
            float y;
            switch (mode) {
                case RECIPE: y = recipe(c, w); break;
                case COOK: y = cook(c, w); break;
                case DINNER: y = dinner(c, w); break;
                default: y = list(c, w);
            }
            if (!Kitchen.timers(getContext()).isEmpty()) postInvalidateDelayed(1000);
            return y;
        }

        /** the running timers; returns the y below them */
        float timers(Canvas c, float w, float y) {
            final Context x = getContext();
            long now = System.currentTimeMillis();
            float m = 16 * dp;
            for (final String[] t : Kitchen.timers(x)) {
                long left = Long.parseLong(t[1]) - now;
                y += 34 * dp;
                text(c, Kitchen.left(left), m, y, 28, left < 60000 ? 0xFFFF7A93 : 0xFFFFFFFF, Paint.Align.LEFT, false);
                text(c, t[3].toUpperCase(Locale.getDefault()), m + 110 * dp, y - 4 * dp, 11, 0x99FFFFFF, Paint.Align.LEFT, true);
                text(c, "×", w - m, y, 22, 0x99FFFFFF, Paint.Align.RIGHT, false);
                tap(w - 56 * dp, y - 30 * dp, w, y + 8 * dp, new Runnable() { public void run() { Kitchen.cancel(x, Integer.parseInt(t[0])); } });
            }
            return y;
        }

        float list(Canvas c, float w) {
            final Context x = getContext();
            float m = 16 * dp, y = header(c, "KITCHEN");
            if (busy != null) { y += 30 * dp; text(c, busy, m, y, 16, 0x99FFFFFF, Paint.Align.LEFT, false); }
            y = timers(c, w, y);
            y += 24 * dp;
            float bx = solid(c, "+ FROM LINK", m, y, new Runnable() { public void run() { fromLink(); } });
            bx = button(c, "DINNER", bx + 8 * dp, y, Metro.ACCENT, new Runnable() { public void run() { go(DINNER); } });
            button(c, "FERMENTS", bx + 8 * dp, y, Metro.ACCENT, new Runnable() { public void run() { startActivity(new Intent(x, FermentAct.class)); } });
            y += 64 * dp;
            Calendar k = Calendar.getInstance();
            text(c, "IN SEASON · " + new java.text.SimpleDateFormat("MMMM", Locale.UK).format(k.getTime()).toUpperCase(Locale.UK), m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            y = wrap(c, InSeason.line(k), m, y + 22 * dp, w - 2 * m, 15, 0xDDFFFFFF, false);
            double[] h = Places.place(x, "home");
            if (h != null) {
                ArrayList<Object[]> N = InSeason.near(x, h[0], h[1], k);
                if (!N.isEmpty()) {
                    y += 16 * dp;
                    text(c, "MARKETS & ASIAN GROCERS", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
                    for (int i = 0; i < Math.min(5, N.size()); i++) {
                        final String[] p = (String[]) N.get(i)[0];
                        int open = (Integer) N.get(i)[2];
                        y += 26 * dp;
                        text(c, p[0], m, y, 16, 0xFFFFFFFF, Paint.Align.LEFT, false);
                        String st = open == 1 ? "OPEN " + Moods.until(p[4], k).toUpperCase(Locale.ROOT) : open == -1 ? "CLOSED" : "";
                        text(c, Buzz.dist((Double) N.get(i)[1]) + (st.isEmpty() ? "" : " · " + st), w - m, y, 10, open == 1 ? Metro.ACCENT : 0x77FFFFFF, Paint.Align.RIGHT, true);
                        tap(0, y - 20 * dp, w, y + 8 * dp, new Runnable() { public void run() {
                            try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:" + p[2] + "," + p[3] + "?q=" + p[2] + "," + p[3] + "(" + android.net.Uri.encode(p[0]) + ")"))); }
                            catch (Throwable t) { Metro.toast(x, "No maps app"); }
                        } });
                    }
                }
            }
            ArrayList<Recipe> R = Recipe.all(x);
            y += 36 * dp;
            text(c, R.isEmpty() ? "NO RECIPES YET" : "RECIPES · " + R.size(), m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            if (R.isEmpty()) { y = wrap(c, "Share a recipe's page to Kitchen deck, or copy its link and tap + FROM LINK.", m, y + 24 * dp, w - 2 * m, 15, 0x99FFFFFF, false); return y; }
            java.util.List<String> din = Dinner.ids(x);
            for (final Recipe r : R) {
                y += 34 * dp;
                text(c, r.name, m, y, 18, 0xFFFFFFFF, Paint.Align.LEFT, false);
                int t = r.totalMin > 0 ? r.totalMin : r.prepMin + r.cookMin;
                text(c, (t > 0 ? Recipe.dur(t) : "") + (din.contains(r.id) ? " · DINNER" : ""), w - m, y, 10, din.contains(r.id) ? Metro.ACCENT : 0x77FFFFFF, Paint.Align.RIGHT, true);
                tap(0, y - 24 * dp, w, y + 10 * dp, new Runnable() { public void run() { open(r); } });
            }
            return y;
        }

        float recipe(Canvas c, float w) {
            final Context x = getContext();
            final Recipe r = cur;
            float m = 16 * dp, y = header(c, "KITCHEN · RECIPE");
            y = wrap(c, r.name, m, y + 40 * dp, w - 2 * m, 26, 0xFFFFFFFF, false);
            int t = r.totalMin > 0 ? r.totalMin : r.prepMin + r.cookMin;
            text(c, (t > 0 ? Recipe.dur(t) + " · " : "") + r.steps.size() + " STEPS" + (r.serves > 0 ? " · FOR " + r.serves : ""), m, y, 10, 0x99FFFFFF, Paint.Align.LEFT, true);
            y += 40 * dp;
            text(c, "SERVES", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            text(c, String.valueOf(servings), m + 120 * dp, y + 4 * dp, 26, 0xFFFFFFFF, Paint.Align.CENTER, false);
            button(c, "−", m + 64 * dp, y - 22 * dp, Metro.ACCENT, new Runnable() { public void run() { servings = Math.max(1, servings - 1); } });
            button(c, "+", m + 150 * dp, y - 22 * dp, Metro.ACCENT, new Runnable() { public void run() { servings = Math.min(40, servings + 1); } });
            double k = r.serves > 0 ? servings / (double) r.serves : 1;
            y += 30 * dp;
            for (int i = 0; i < r.ingredients.size(); i++) {
                final int idx = i;
                boolean n = need.contains(i);
                y += 6 * dp;
                float top = y;
                y = wrap(c, Recipe.scale(r.ingredients.get(i), k), m, y + 18 * dp, w - 2 * m - 60 * dp, 16, n ? Metro.ACCENT : 0xDDFFFFFF, false) - 16 * 1.3f * dp;
                if (n) text(c, "NEED", w - m, y, 10, Metro.ACCENT, Paint.Align.RIGHT, true);
                tap(0, top, w, y + 8 * dp, new Runnable() { public void run() { if (!need.remove(idx)) need.add(idx); } });
                y += 8 * dp;
            }
            if (r.serves == 0) { y += 18 * dp; text(c, "THE PAGE GIVES NO SERVINGS: AMOUNTS AS WRITTEN", m, y, 10, 0x77FFFFFF, Paint.Align.LEFT, true); }
            y += 24 * dp;
            float bx = solid(c, "COOK", m, y, new Runnable() { public void run() { step = 0; go(COOK); } });
            if (!need.isEmpty()) bx = button(c, "TO LIST · " + need.size(), bx + 8 * dp, y, Metro.ACCENT, new Runnable() { public void run() {
                int n = 0;
                for (int i : need) if (Shopping.add(x, Recipe.item(r.ingredients.get(i)), "")) n++;
                need.clear();
                Metro.toast(x, n + " on the shopping list");
            } });
            final boolean inDinner = Dinner.ids(x).contains(r.id);
            button(c, inDinner ? "− DINNER" : "+ DINNER", bx + 8 * dp, y, Metro.ACCENT, new Runnable() { public void run() { Dinner.toggle(x, r.id); } });
            y += 48 * dp;
            float b2 = button(c, "PAGE", m, y, 0x99FFFFFF, new Runnable() { public void run() {
                try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(r.url))); } catch (Throwable t) { Metro.toast(x, "No browser"); }
            } });
            button(c, "DELETE", b2 + 8 * dp, y, 0x99FFFFFF, new Runnable() { public void run() {
                Recipe.delete(x, r.id);
                if (Dinner.ids(x).contains(r.id)) Dinner.toggle(x, r.id);
                go(LIST);
            } });
            return y + 34 * dp;
        }

        float cook(Canvas c, float w) {
            final Context x = getContext();
            final Recipe r = cur;
            float m = 16 * dp, y = header(c, "KITCHEN · " + r.name.toUpperCase(Locale.getDefault()));
            if (r.steps.isEmpty()) { wrap(c, "This recipe has no steps on its page.", m, y + 40 * dp, w - 2 * m, 18, 0x99FFFFFF, false); return y + 60 * dp; }
            step = Math.max(0, Math.min(step, r.steps.size() - 1));
            y += 40 * dp;
            text(c, "STEP " + (step + 1) + " / " + r.steps.size(), m, y, 12, Metro.ACCENT, Paint.Align.LEFT, true);
            y = wrap(c, r.steps.get(step), m, y + 40 * dp, w - 2 * m, 24, 0xFFFFFFFF, false);
            y += 10 * dp;
            float bx = m;
            for (final Object[] t : Recipe.timers(r.steps.get(step))) {
                final String label = r.name + " · step " + (step + 1);
                float right = bx + 24 * dp + Recipe.dur((Double) t[0]).length() * 8 * dp + 20 * dp;
                if (right > w - m && bx > m) { bx = m; y += 44 * dp; }
                bx = solid(c, "▶ " + Recipe.dur((Double) t[0]), bx, y, new Runnable() { public void run() {
                    Kitchen.startTimer(x, label, (Double) t[0]);
                    Metro.toast(x, "Timer: " + Recipe.dur((Double) t[0]).toLowerCase(Locale.ROOT));
                } }) + 8 * dp;
            }
            if (bx > m) y += 44 * dp;
            y = timers(c, w, y);
            y += 30 * dp;
            if (step > 0) button(c, "◀ BACK", m, y, Metro.ACCENT, new Runnable() { public void run() { step--; } });
            if (step < r.steps.size() - 1) {
                q.setTypeface(MetroShade.mono(x)); q.setTextSize(12 * dp);
                solid(c, "NEXT ▶", w - m - q.measureText("NEXT ▶") - 24 * dp, y, new Runnable() { public void run() { step++; sv.scrollTo(0, 0); } });
            } else {
                q.setTypeface(MetroShade.mono(x)); q.setTextSize(12 * dp);
                solid(c, "DONE", w - m - q.measureText("DONE") - 24 * dp, y, new Runnable() { public void run() { go(RECIPE); } });
            }
            y += 60 * dp;
            double k = r.serves > 0 ? servings / (double) r.serves : 1;
            text(c, "INGREDIENTS · FOR " + servings, m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            y += 6 * dp;
            for (String ing : r.ingredients) y = wrap(c, Recipe.scale(ing, k), m, y + 18 * dp, w - 2 * m, 13, 0x99FFFFFF, false) - 13 * 1.3f * dp;
            return y;
        }

        float dinner(Canvas c, float w) {
            final Context x = getContext();
            android.content.SharedPreferences p = Prefs.of(x);
            float m = 16 * dp, y = header(c, "KITCHEN · DINNER");
            long serve = p.getLong("dnServe", 0), now = System.currentTimeMillis();
            y += 50 * dp;
            text(c, serve > now ? Days.hm(serve) : "--:--", m, y, 44, 0xFFFFFFFF, Paint.Align.LEFT, false);
            text(c, serve > now ? ("SERVE · " + new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date(serve)).toUpperCase(Locale.UK)) : "TAP TO SET THE TIME TO SERVE",
                    m + 140 * dp, y - 6 * dp, 10, 0x99FFFFFF, Paint.Align.LEFT, true);
            tap(0, y - 50 * dp, w, y + 10 * dp, new Runnable() { public void run() { serveTime(); } });
            String ev = p.getString("dnEvent", "");
            int guests = p.getInt("dnGuests", 0);
            y += 34 * dp;
            text(c, "GUESTS", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            text(c, guests > 0 ? String.valueOf(guests) : "–", m + 120 * dp, y + 4 * dp, 26, 0xFFFFFFFF, Paint.Align.CENTER, false);
            button(c, "−", m + 64 * dp, y - 22 * dp, Metro.ACCENT, new Runnable() { public void run() { Prefs.of(x).edit().putInt("dnGuests", Math.max(1, Prefs.of(x).getInt("dnGuests", 2) - 1)).apply(); } });
            button(c, "+", m + 150 * dp, y - 22 * dp, Metro.ACCENT, new Runnable() { public void run() { Prefs.of(x).edit().putInt("dnGuests", Math.min(40, Math.max(1, Prefs.of(x).getInt("dnGuests", 1)) + 1)).apply(); } });
            if (!ev.isEmpty()) { y += 24 * dp; text(c, "FROM THE CALENDAR: " + ev.toUpperCase(Locale.getDefault()), m, y, 10, 0x99FFFFFF, Paint.Align.LEFT, true); }
            y += 34 * dp;
            text(c, "DISHES · TAP TO ADD OR TAKE OFF", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            java.util.List<String> ids = Dinner.ids(x);
            ArrayList<Recipe> all = Recipe.all(x);
            if (all.isEmpty()) { y = wrap(c, "Save a recipe first: share its page to Kitchen deck.", m, y + 26 * dp, w - 2 * m, 15, 0x99FFFFFF, false); return y; }
            for (final Recipe r : all) {
                boolean on = ids.contains(r.id);
                y += 30 * dp;
                text(c, (on ? "■ " : "□ ") + r.name, m, y, 16, on ? 0xFFFFFFFF : 0x77FFFFFF, Paint.Align.LEFT, false);
                tap(0, y - 22 * dp, w, y + 8 * dp, new Runnable() { public void run() { Dinner.toggle(x, r.id); } });
            }
            ArrayList<Recipe> dishes = Dinner.dishes(x);
            if (dishes.isEmpty() || serve <= now) return y;
            ArrayList<Object[]> plan = Dinner.plan(dishes, serve);
            y += 40 * dp;
            boolean steps = false;
            for (String[] q0 : Kitchen.cues(x)) if ("step".equals(q0[2])) steps = true;
            final boolean armed = p.getLong("dnArmed", 0) == serve && steps;
            float bx = solid(c, armed ? "RESTART" : "START COUNTDOWN", m, y, new Runnable() { public void run() {
                int n = Dinner.arm(x);
                Prefs.of(x).edit().putLong("dnArmed", Prefs.of(x).getLong("dnServe", 0)).apply();
                Metro.toast(x, n + " steps will buzz");
            } });
            if (armed) button(c, "STOP", bx + 8 * dp, y, 0x99FFFFFF, new Runnable() { public void run() {
                Kitchen.cancelKind(x, "step", null); Prefs.of(x).edit().putLong("dnArmed", 0).apply();
            } });
            y += 54 * dp;
            if (!plan.isEmpty() && (Long) plan.get(0)[0] < now) { text(c, "STARTS IN THE PAST: SOME STEPS ARE LATE", m, y, 10, 0xFFFF7A93, Paint.Align.LEFT, true); y += 10 * dp; }
            for (Object[] s : plan) {
                long at = (Long) s[0];
                y += 26 * dp;
                text(c, Days.hm(at), m, y, 14, at < now ? 0x55FFFFFF : Metro.ACCENT, Paint.Align.LEFT, true);
                text(c, ((String) s[1]).toUpperCase(Locale.getDefault()) + " · " + s[4] + " MIN", m + 64 * dp, y, 10, 0x99FFFFFF, Paint.Align.LEFT, true);
                y = wrap(c, Dinner.gist((String) s[3]), m + 64 * dp, y + 18 * dp, w - 2 * m - 64 * dp, 14, at < now ? 0x66FFFFFF : 0xDDFFFFFF, false) - 14 * 1.3f * dp;
            }
            y += 30 * dp;
            text(c, Days.hm(serve), m, y, 14, 0xFFFFFFFF, Paint.Align.LEFT, true);
            text(c, "SERVE", m + 64 * dp, y, 10, Metro.ACCENT, Paint.Align.LEFT, true);
            return y;
        }
    }
}
