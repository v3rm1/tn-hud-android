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
    static final int LIST = 0, RECIPE = 1, COOK = 2, DINNER = 3, GROCERIES = 4;
    static final int REQ_SEND = 61, REQ_GUEST = 62;
    V v;
    android.widget.ScrollView sv;
    int mode = LIST, step, servings;
    Recipe cur;
    final java.util.HashSet<Integer> need = new java.util.HashSet<Integer>();
    final java.util.HashSet<Integer> prepped = new java.util.HashSet<Integer>();
    boolean metricMode, quickOnly;
    String filterQ = "";
    String busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        v = new V(this);
        sv = PageView.host(this, v);
        metricMode = Prefs.bool(this, "kcMetric", false);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);    // hands in dough
        handle(getIntent());
        RecipeVault.pullFromVault(this, new Runnable() { public void run() { runOnUiThread(new Runnable() { public void run() { v.invalidate(); } }); } });
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handle(i); }

    @Override protected void onResume() { super.onResume(); v.invalidate(); }

    void handle(Intent i) {
        if (i == null) return;
        String rid = i.getStringExtra("recipeId");
        if (rid != null && !rid.isEmpty()) {
            Recipe r = Recipe.load(this, rid);
            if (r != null) { open(r); return; }
        }
        if ("dinner".equals(i.getStringExtra("page"))) { go(DINNER); return; }
        if ("groceries".equals(i.getStringExtra("page"))) { go(GROCERIES); return; }
        String t = Intent.ACTION_SEND.equals(i.getAction()) ? ShareAct.str(i.getCharSequenceExtra(Intent.EXTRA_TEXT)) : i.getDataString();
        if (t == null || t.trim().isEmpty()) return;
        java.util.regex.Matcher m = Recipe.URL.matcher(t);
        if (m.find() && t.trim().length() < 260) load(m.group());
        else {
            Recipe r = RecipeVault.fromText(t, null);
            if (r != null) {
                r.save(this);
                RecipeVault.saveToVault(this, r, null);
                Metro.toast(this, "Imported recipe: " + r.name);
                open(r);
            } else if (m.find()) load(m.group());
        }
    }

    void go(int to) {
        mode = to;
        if (to == COOK) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sv.scrollTo(0, 0); v.invalidate();
    }

    @Override public void onBackPressed() {
        if (mode == COOK) go(RECIPE);
        else if (mode != LIST) go(LIST);
        else super.onBackPressed();
    }

    void load(final String url) {
        busy = "Reading the recipe…"; v.invalidate();
        Bg.thread(new Runnable() { public void run() {
            Recipe r = null; String err = null;
            try { r = Recipe.fetch(url); if (r == null) err = "No recipe on that page (it carries no schema.org Recipe)"; }
            catch (Throwable e) { err = "Couldn't load the page"; }
            final Recipe got = r; final String why = err;
            runOnUiThread(new Runnable() { public void run() {
                busy = null;
                if (got == null) { Metro.toast(KitchenAct.this, why); v.invalidate(); return; }
                got.save(KitchenAct.this);
                RecipeVault.saveToVault(KitchenAct.this, got, null);
                open(got);
            } });
        } }).start();
    }

    void open(Recipe r) {
        cur = r; need.clear(); prepped.clear(); step = 0;
        int g = Prefs.of(this).getInt("dnGuests", 0);
        servings = Dinner.ids(this).contains(r.id) && g > 0 ? g : r.serves > 0 ? r.serves : 2;
        go(RECIPE);
    }

    void fromPaste() {
        String clip = "";
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) clip = String.valueOf(cm.getPrimaryClip().getItemAt(0).coerceToText(this));
        } catch (Throwable ignored) { }
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setText(clip); et.setTextColor(Metro.TEXT); et.setHintTextColor(Metro.DIM);
        et.setHint("Paste recipe text or Markdown\u2026");
        et.setTypeface(MetroShade.mono(this)); et.setTextSize(14);
        et.setMinLines(6); et.setMaxLines(12); et.setBackground(null);
        int pad = Math.round(14 * getResources().getDisplayMetrics().density);
        et.setPadding(pad, pad / 2, pad, pad / 2);
        new Glass(this, true, null).sheet("Paste recipe", et, new String[]{"Cancel", "Import"}, new Glass.Pick() {
            public void on(int w) {
                if (w != 1) return;
                Recipe r = RecipeVault.fromText(et.getText().toString(), null);
                if (r == null) { Metro.toast(KitchenAct.this, "Could not parse ingredients or steps"); return; }
                r.save(KitchenAct.this);
                RecipeVault.saveToVault(KitchenAct.this, r, null);
                Metro.toast(KitchenAct.this, "Saved " + r.name + (Vault.on(KitchenAct.this) ? " (+ Obsidian)" : ""));
                open(r);
            }
        }).show();
    }

    void leftovers() {
        final Recipe r = cur;
        PageView.pick(this, "Leftovers?", new String[]{"None", "Some: into the pantry (3 days)"}, new Glass.Pick() { public void on(int w) {
            if (w == 1) {
                Pantry.add(KitchenAct.this, "Leftovers: " + r.name, 3, "");
                Metro.toast(KitchenAct.this, "In the pantry until " + new java.text.SimpleDateFormat("EEEE", Locale.UK).format(new java.util.Date(System.currentTimeMillis() + 3 * 86400000L)));
            }
            go(RECIPE);
        } });
    }

    @Override protected void onActivityResult(int rc, int res, Intent d) {
        if (res != RESULT_OK || d == null || d.getData() == null) return;
        android.database.Cursor q = null;
        try {
            if (rc == REQ_GUEST) {
                q = getContentResolver().query(d.getData(), new String[]{android.provider.ContactsContract.Contacts.LOOKUP_KEY, android.provider.ContactsContract.Contacts.DISPLAY_NAME}, null, null, null);
                if (q != null && q.moveToFirst()) Guests.addGuest(this, q.getString(0), q.getString(1));
            } else if (rc == REQ_SEND) {
                q = getContentResolver().query(d.getData(), new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null);
                if (q != null && q.moveToFirst()) {
                    String name = q.getString(0), number = q.getString(1);
                    SharedList.sent(this, name);
                    startActivity(Plan.compose(this, name, number, SharedList.text(Shopping.list(this))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
            }
        } catch (Throwable t) { Metro.toast(this, "Couldn't read that contact"); }
        finally { if (q != null) q.close(); }
        v.invalidate();
    }

    void addItems() {
        PageView.ask(this, "Add to the list", "milk, ibuprofen, AA batteries, gift: card…", "", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, new PageView.Got() { public void on(String s) {
            for (String it : s.split(",")) Shopping.add(KitchenAct.this, it, "");
            v.invalidate();
        } });
    }

    void addPantry() {
        PageView.ask(this, "In the kitchen", "e.g. spinach, rice", "", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, new PageView.Got() { public void on(String s) {
            for (String it : s.split(",")) if (!it.trim().isEmpty()) Pantry.add(KitchenAct.this, it.trim(), Pantry.shelf(it), "");
            v.invalidate();
        } });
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
                        for (String[] g : Guests.fromEvent(KitchenAct.this, t)) Guests.addGuest(KitchenAct.this, g[0], g[1]);
                        v.invalidate();
                    } }, day.get(Calendar.HOUR_OF_DAY), day.get(Calendar.MINUTE), true).show();
            } }, k.get(Calendar.YEAR), k.get(Calendar.MONTH), k.get(Calendar.DAY_OF_MONTH)).show();
    }

    final class V extends PageView {
        V(Context c) { super(c); settingsGroup = "Days & notes"; }

        @Override float draw(Canvas c, float w) {
            float y;
            switch (mode) {
                case RECIPE: y = recipe(c, w); break;
                case COOK: y = cook(c, w); break;
                case DINNER: y = dinner(c, w); break;
                case GROCERIES: y = groceries(c, w); break;
                default: y = list(c, w);
            }
            if (!Kitchen.timers(getContext()).isEmpty()) postInvalidateDelayed(1000);
            return y;
        }

        /** KITCHEN · GROCERIES · DINNER · FERMENTS across the top; returns the y below */
        float tabs(Canvas c, float w, float y) {
            String[] T = {"KITCHEN", "SHOPPING", "DINNER"};
            int[] M = {LIST, GROCERIES, DINNER};
            float bx = 16 * dp;
            for (int i = 0; i < 3; i++) {
                final int to = M[i];
                Runnable r = new Runnable() { public void run() { go(to); } };
                bx = (mode == to ? solid(c, T[i], bx, y, r) : button(c, T[i], bx, y, Metro.DIM, r)) + 6 * dp;
            }
            bx = 16 * dp; y += 44 * dp;                                       // the three views on one row, the two pages they lead to on the next
            bx = button(c, "FERMENTS", bx, y, HomeData.GREEN, new Runnable() { public void run() { startActivity(new Intent(KitchenAct.this, FermentAct.class)); } }) + 6 * dp;
            button(c, "ERRANDS", bx, y, HomeData.CYAN, new Runnable() { public void run() { startActivity(new Intent(KitchenAct.this, ErrandAct.class)); } });
            return y + 34 * dp;
        }

        /** the running timers; returns the y below them */
        float timers(Canvas c, float w, float y) {
            final Context x = getContext();
            long now = System.currentTimeMillis();
            float m = 16 * dp;
            for (final String[] t : Kitchen.timers(x)) {
                long left = Long.parseLong(t[1]) - now;
                y += 34 * dp;
                text(c, Kitchen.left(left), m, y, 28, left < 60000 ? 0xFFFF7A93 : Metro.BRIGHT, Paint.Align.LEFT, false);
                text(c, t[3].toUpperCase(Locale.getDefault()), m + 110 * dp, y - 4 * dp, 11, Metro.DIM, Paint.Align.LEFT, true);
                text(c, "×", w - m, y, 22, Metro.DIM, Paint.Align.RIGHT, false);
                tap(w - 56 * dp, y - 30 * dp, w, y + 8 * dp, new Runnable() { public void run() { Kitchen.cancel(x, Integer.parseInt(t[0])); } });
            }
            return y;
        }

        float list(Canvas c, float w) {
            final Context x = getContext();
            float m = 16 * dp, y = header(c, "KITCHEN");
            y = tabs(c, w, y + 16 * dp);
            if (busy != null) { y += 30 * dp; text(c, busy, m, y, 16, Metro.DIM, Paint.Align.LEFT, false); }
            y = timers(c, w, y);
            y += 24 * dp;
            float bx = solid(c, "+ LINK", m, y, new Runnable() { public void run() { fromLink(); } });
            bx = button(c, "+ PASTE", bx + 8 * dp, y, Metro.ACCENT, new Runnable() { public void run() { fromPaste(); } });
            button(c, "GHOST CHEF", bx + 8 * dp, y, HomeData.CYAN, new Runnable() { public void run() {
                PageView.ask(KitchenAct.this, "GHOST Chef", "ingredients, scaling, or leave blank for pantry\u2026", "", android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() {
                    public void on(String s) {
                        String q = s.trim().isEmpty() ? "cook with my pantry" : "cook with " + s.trim();
                        startActivity(AskAct.open(KitchenAct.this, "text", q));
                    }
                });
            } });
            y += 40 * dp;
            float fx = button(c, filterQ.isEmpty() ? "FILTER" : "\u00d7 " + filterQ.toUpperCase(Locale.getDefault()), m, y, filterQ.isEmpty() ? Metro.DIM : HomeData.CYAN, new Runnable() { public void run() {
                if (!filterQ.isEmpty()) { filterQ = ""; v.invalidate(); return; }
                PageView.ask(KitchenAct.this, "Filter recipes", "ingredient, name, or tag\u2026", "", android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() {
                    public void on(String s) { filterQ = s.trim(); v.invalidate(); }
                });
            } });
            fx = (quickOnly ? solid(c, "< 30M", fx + 8 * dp, y, new Runnable() { public void run() { quickOnly = false; } })
                    : button(c, "< 30M", fx + 8 * dp, y, Metro.DIM, new Runnable() { public void run() { quickOnly = true; } }));
            if (Vault.on(x)) {
                button(c, "OBSIDIAN SYNC", fx + 8 * dp, y, HomeData.VIOLET, new Runnable() { public void run() {
                    Metro.toast(x, "Syncing Obsidian Recipes/\u2026");
                    RecipeVault.pullFromVault(x, new Runnable() { public void run() { runOnUiThread(new Runnable() { public void run() { Metro.toast(x, "Recipes synced"); v.invalidate(); } }); } });
                } });
            }
            y += 72 * dp;                                                  // the card's heading starts 22 dp above this: 16 dp clear of the buttons
            Calendar k = Calendar.getInstance();
            y = fold(c, "IN_SEASON", "IN SEASON · " + new java.text.SimpleDateFormat("MMMM", Locale.UK).format(k.getTime()).toUpperCase(Locale.UK), m, y, w);
            y = wrap(c, InSeason.line(k), m, y + 22 * dp, w - 2 * m, 15, Metro.TEXT, false);
            double[] h = Places.place(x, "home");
            if (h != null) {
                ArrayList<Object[]> N = InSeason.near(x, h[0], h[1], k);
                if (!N.isEmpty()) {
                    y += 16 * dp;
                    y = fold(c, "MARKETS_ASIAN_GROCERS", "MARKETS & ASIAN GROCERS", m, y, w);
                    for (int i = 0; i < Math.min(5, N.size()); i++) {
                        final String[] p = (String[]) N.get(i)[0];
                        int open = (Integer) N.get(i)[2];
                        y += 26 * dp;
                        String u = Moods.until(p[4], k);                   // "until 20:00", or "open 24/7" already saying open
                        String st = open == 1 ? (u.startsWith("open") ? u : "open " + u).trim().toUpperCase(Locale.ROOT) : open == -1 ? "CLOSED" : "";
                        row(c, p[0], m, y, 16, Metro.BRIGHT, false, Buzz.dist((Double) N.get(i)[1]) + (st.isEmpty() ? "" : " · " + st), 10, open == 1 ? Metro.ACCENT : Metro.SUB, w);
                        tap(0, y - 20 * dp, w, y + 8 * dp, new Runnable() { public void run() {
                            try {
                                startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:" + p[2] + "," + p[3] + "?q=" + p[2] + "," + p[3] + "(" + android.net.Uri.encode(p[0]) + ")")));
                            }
                            catch (Throwable t) { Metro.toast(x, "No maps app"); }
                        } });
                    }
                }
            }
            ArrayList<Recipe> allR = Recipe.all(x);
            ArrayList<Recipe> R = new ArrayList<Recipe>();
            for (Recipe r : allR) if (RecipeVault.matches(r, filterQ, quickOnly)) R.add(r);
            y += 36 * dp;
            text(c, R.isEmpty() ? "NO RECIPES MATCH" : "RECIPES \u00b7 " + R.size() + (R.size() != allR.size() ? " / " + allR.size() : ""), m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            if (R.isEmpty()) { y = wrap(c, "Share a link or text to Kitchen, tap + PASTE, or add Markdown files to Obsidian Recipes/.", m, y + 24 * dp, w - 2 * m, 15, Metro.DIM, false); return y; }
            java.util.List<String> din = Dinner.ids(x);
            ArrayList<String> pNorm = RecipeVault.pantryNorm(x);
            for (final Recipe r : R) {
                y += 34 * dp;
                int t = r.totalMin > 0 ? r.totalMin : r.prepMin + r.cookMin;
                int[] pm = RecipeVault.pantryMatch(r, pNorm);
                String pTag = pm[1] == 0 ? "" : (pm[0] == pm[1] ? "READY" : pm[0] + "/" + pm[1] + " PANTRY");
                String right = (t > 0 ? Recipe.dur(t) : "") + (!pTag.isEmpty() ? (t > 0 ? " \u00b7 " : "") + pTag : "") + (din.contains(r.id) ? " \u00b7 DINNER" : "");
                int rCol = din.contains(r.id) ? Metro.ACCENT : (pm[1] > 0 && pm[0] == pm[1] ? HomeData.GREEN : Metro.SUB);
                row(c, r.name, m, y, 18, Metro.BRIGHT, false, right, 10, rCol, w);
                tap(0, y - 24 * dp, w, y + 10 * dp, new Runnable() { public void run() { open(r); } });
            }
            return y;
        }

        float groceries(Canvas c, float w) {
            final Context x = getContext();
            long now = System.currentTimeMillis();
            float m = 16 * dp, y = header(c, "KITCHEN · SHOPPING");
            y = tabs(c, w, y + 16 * dp);
            ArrayList<String[]> L0 = Shopping.list(x);
            String shop = Pantry.orderShop(x);
            ArrayList<String[]> L = shop.isEmpty() ? L0 : Pantry.sorted(L0, Pantry.order(x, shop));
            y += 50 * dp;
            text(c, String.valueOf(L.size()), m, y, 44, Metro.BRIGHT, Paint.Align.LEFT, false);
            text(c, (L.size() == 1 ? "THING TO GET" : "THINGS TO GET") + (shop.isEmpty() || L.isEmpty() ? "" : " · GROCERIES IN " + shop.toUpperCase(Locale.getDefault()) + "'S ORDER"), m + 70 * dp, y, 10, Metro.DIM, Paint.Align.LEFT, true);
            android.content.SharedPreferences p = Prefs.of(x);
            if (!p.getString("slWho", "").isEmpty() && now - p.getLong("slAt", 0) < 3 * 86400000L) {
                y += 20 * dp;
                text(c, "SENT TO " + p.getString("slWho", "").toUpperCase(Locale.getDefault()) + " · THEIR \"GOT …\" TICKS THINGS OFF", m, y, 10, Metro.ACCENT, Paint.Align.LEFT, true);
            }
            y += 12 * dp;
            int nKinds = 0;                                          // sections by kind when the list holds more than one: groceries first, then the rest
            for (String k : Shopping.KINDS) { for (String[] f : L) if (Shopping.kindOf(f).equals(k)) { nKinds++; break; } }
            for (String kind : Shopping.KINDS) {
                boolean head = false;
                for (final String[] f : L) {
                    if (!Shopping.kindOf(f).equals(kind)) continue;
                    if (!head && nKinds > 1) { head = true; y += 34 * dp; text(c, Shopping.label(kind), m, y, 10, Metro.ACCENT, Paint.Align.LEFT, true); y -= 6 * dp; }
                    y += 40 * dp;
                    row(c, f[0], m, y, 18, Metro.BRIGHT, false, f[1].isEmpty() ? "" : "FOR " + f[1].split(" ")[0].toUpperCase(Locale.getDefault()), 10, Metro.DIM, w);
                    rule(c, y + 14 * dp, w);
                    tap(0, y - 26 * dp, w, y + 14 * dp, new Runnable() { public void run() { Pantry.ticked(x, f[0], ""); } });
                }
            }
            y += 30 * dp;
            float bx = solid(c, "+ ADD", m, y, new Runnable() { public void run() { addItems(); } });
            if (!L.isEmpty()) button(c, "SEND TO SOMEONE", bx + 8 * dp, y, Metro.ACCENT, new Runnable() { public void run() {
                try {
                    startActivityForResult(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_SEND);
                } catch (Throwable t) {
                    Metro.toast(x, "No contacts app");
                }
            } });
            y += 34 * dp;
            if (!L.isEmpty()) { y += 20 * dp; text(c, "TAP A THING ONCE IT'S IN THE BASKET: FOOD MOVES TO THE PANTRY", m, y, 10, Metro.SUB, Paint.Align.LEFT, true); }
            // pantry
            ArrayList<String[]> P = Pantry.items(x);
            y += 44 * dp;
            y = fold(c, "PANTRY", "PANTRY · " + P.size(), m, y, w);
            button(c, "+", w - m - 40 * dp, y - 24 * dp, Metro.ACCENT, new Runnable() { public void run() { addPantry(); } });
            for (final String[] f : P) {
                int dl = Pantry.daysLeft(Long.parseLong(f[2]), now);
                y += 30 * dp;
                String lab = dl < 0 ? "PAST" : dl == 0 ? "TODAY" : dl == 1 ? "TOMORROW" : dl >= 300 ? "" : dl + " DAYS";
                row(c, f[0], m, y, 16, dl <= 1 ? Metro.BRIGHT : 0xCCE2E8FF, false, lab + (f[3].isEmpty() ? "" : (lab.isEmpty() ? "" : " · ") + "FROM " + f[3].split(" ")[0].toUpperCase(Locale.getDefault())), 10, dl <= 1 ? 0xFFFF9E64 : Metro.SUB, w);
                tap(0, y - 22 * dp, w, y + 8 * dp, new Runnable() { public void run() { Pantry.remove(x, f[0]); Metro.toast(x, "Used up: " + f[0]); } });
            }
            if (!P.isEmpty()) { y += 20 * dp; text(c, "TAP WHEN IT'S USED UP", m, y, 10, Metro.SUB, Paint.Align.LEFT, true); }
            // cook from what you have
            ArrayList<Recipe> R = Recipe.all(x);
            if (!R.isEmpty() && !P.isEmpty()) {
                y += 40 * dp;
                y = fold(c, "COOK_FROM_WHAT_YOU_HAVE", "COOK FROM WHAT YOU HAVE", m, y, w);
                ArrayList<Object[]> C = Pantry.cook(R, P, now);
                for (int i = 0; i < Math.min(6, C.size()); i++) {
                    final Recipe r = (Recipe) C.get(i)[0];
                    ArrayList<?> miss = (ArrayList<?>) C.get(i)[1];
                    int soon = (Integer) C.get(i)[2];
                    y += 30 * dp;
                    text(c, r.name, m, y, 16, Metro.BRIGHT, Paint.Align.LEFT, false);
                    StringBuilder sb = new StringBuilder(miss.isEmpty() ? "NOTHING TO BUY" : "MISSING " + miss.size() + ": ");
                    for (int k = 0; k < Math.min(4, miss.size()); k++) { if (k > 0) sb.append(", "); sb.append(String.valueOf(miss.get(k)).toUpperCase(Locale.getDefault())); }
                    if (soon > 0) sb.append(" · USES ").append(soon).append(" DUE SOON");
                    float ey = wrap(c, sb.toString(), m, y + 15 * dp, w - 2 * m, 10, miss.isEmpty() ? Metro.ACCENT : Metro.DIM, true);
                    y += Math.max(0, ey - (y + 28 * dp));                       // a long list wraps instead of being cut
                    tap(0, y - 22 * dp, w, y + 20 * dp, new Runnable() { public void run() { open(r); } });
                    y += 10 * dp;
                }
            }
            return y;
        }

        float recipe(Canvas c, float w) {
            final Context x = getContext();
            final Recipe r = cur;
            float m = 16 * dp, y = header(c, "KITCHEN · RECIPE");
            y = wrap(c, r.name, m, y + 40 * dp, w - 2 * m, 26, Metro.BRIGHT, false);
            int t = r.totalMin > 0 ? r.totalMin : r.prepMin + r.cookMin;
            text(c, (t > 0 ? Recipe.dur(t) + " · " : "") + r.steps.size() + " STEPS" + (r.serves > 0 ? " · FOR " + r.serves : ""), m, y, 10, Metro.DIM, Paint.Align.LEFT, true);
            y += 40 * dp;
            text(c, "SERVES", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            text(c, String.valueOf(servings), m + 120 * dp, y + 4 * dp, 26, Metro.BRIGHT, Paint.Align.CENTER, false);
            button(c, "−", m + 64 * dp, y - 22 * dp, Metro.ACCENT, new Runnable() { public void run() { servings = Math.max(1, servings - 1); } });
            button(c, "+", m + 150 * dp, y - 22 * dp, Metro.ACCENT, new Runnable() { public void run() { servings = Math.min(40, servings + 1); } });
            if (metricMode) solid(c, "METRIC", w - m - 84 * dp, y - 22 * dp, new Runnable() { public void run() { metricMode = false; Prefs.of(x).edit().putBoolean("kcMetric", false).apply(); } });
            else button(c, "METRIC", w - m - 84 * dp, y - 22 * dp, Metro.DIM, new Runnable() { public void run() { metricMode = true; Prefs.of(x).edit().putBoolean("kcMetric", true).apply(); } });
            double k = r.serves > 0 ? servings / (double) r.serves : 1;
            y += 30 * dp;
            for (int i = 0; i < r.ingredients.size(); i++) {
                final int idx = i;
                boolean n = need.contains(i);
                y += 6 * dp;
                float top = y;
                String ingLine = Recipe.scale(r.ingredients.get(i), k);
                if (metricMode) ingLine = RecipeVault.toMetric(ingLine);
                y = wrap(c, ingLine, m, y + 18 * dp, w - 2 * m - 60 * dp, 16, n ? Metro.ACCENT : Metro.TEXT, false) - 16 * 1.3f * dp;
                if (n) text(c, "NEED", w - m, y, 10, Metro.ACCENT, Paint.Align.RIGHT, true);
                tap(0, top, w, y + 8 * dp, new Runnable() { public void run() { if (!need.remove(idx)) need.add(idx); } });
                y += 8 * dp;
            }
            if (r.serves == 0) { y += 18 * dp; text(c, "THE PAGE GIVES NO SERVINGS: AMOUNTS AS WRITTEN", m, y, 10, Metro.SUB, Paint.Align.LEFT, true); }
            y += 24 * dp;
            float bx = solid(c, "COOK", m, y, new Runnable() { public void run() { step = 0; go(COOK); } });
            final int cookT = r.cookMin > 0 ? r.cookMin : r.totalMin;
            if (cookT > 0) {
                bx = button(c, "\u25b6 " + Recipe.dur(cookT), bx + 8 * dp, y, HomeData.GREEN, new Runnable() { public void run() {
                    Kitchen.startTimer(x, r.name + " \u00b7 cook", cookT);
                    Metro.toast(x, "Cook timer: " + Recipe.dur(cookT));
                } });
            }
            if (!need.isEmpty()) bx = button(c, "TO LIST · " + need.size(), bx + 8 * dp, y, Metro.ACCENT, new Runnable() { public void run() {
                int n = 0;
                for (int i : need) if (Shopping.add(x, Recipe.item(r.ingredients.get(i)), "")) n++;
                need.clear();
                Metro.toast(x, n + " on the shopping list");
            } });
            final boolean inDinner = Dinner.ids(x).contains(r.id);
            button(c, inDinner ? "− DINNER" : "+ DINNER", bx + 8 * dp, y, Metro.ACCENT, new Runnable() { public void run() { Dinner.toggle(x, r.id); } });
            y += 44 * dp;
            float b2 = button(c, "OBSIDIAN", m, y, HomeData.VIOLET, new Runnable() { public void run() {
                RecipeVault.saveToVault(x, r, null);
                Metro.toast(x, Integrations.openObsidian(x, RecipeVault.vaultRelPath(r)));
            } });
            b2 = button(c, "CLAUDE", b2 + 8 * dp, y, Metro.ACCENT, new Runnable() { public void run() {
                Metro.toast(x, Integrations.sendToAi(x, Integrations.PKG_CLAUDE, "Claude", "Help me with this recipe:\n" + RecipeVault.toMarkdown(r)));
            } });
            if (r.url != null && !r.url.isEmpty()) {
                b2 = button(c, "PAGE", b2 + 8 * dp, y, Metro.DIM, new Runnable() { public void run() {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(r.url))); } catch (Throwable t) { Metro.toast(x, "No browser"); }
                } });
            }
            button(c, "DELETE", b2 + 8 * dp, y, Metro.DIM, new Runnable() { public void run() {
                new Glass(x, true, null).message("Delete recipe?", r.name + " will be removed from Kitchen.", new String[]{"Cancel", "Delete"}, new Glass.Pick() {
                    public void on(int w0) {
                        if (w0 != 1) return;
                        Recipe.delete(x, r.id);
                        if (Dinner.ids(x).contains(r.id)) Dinner.toggle(x, r.id);
                        go(LIST);
                    }
                }).show();
            } });
            return y + 34 * dp;
        }

        float cook(Canvas c, float w) {
            final Context x = getContext();
            final Recipe r = cur;
            float m = 16 * dp, y = header(c, "KITCHEN · " + r.name.toUpperCase(Locale.getDefault()));
            if (r.steps.isEmpty()) { wrap(c, "This recipe has no steps on its page.", m, y + 40 * dp, w - 2 * m, 18, Metro.DIM, false); return y + 60 * dp; }
            step = Math.max(0, Math.min(step, r.steps.size() - 1));
            y += 40 * dp;
            text(c, "STEP " + (step + 1) + " / " + r.steps.size(), m, y, 12, Metro.ACCENT, Paint.Align.LEFT, true);
            String stepTxt = metricMode ? RecipeVault.toMetric(r.steps.get(step)) : r.steps.get(step);
            y = wrap(c, stepTxt, m, y + 40 * dp, w - 2 * m, 24, Metro.BRIGHT, false);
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
            final int cookT = r.cookMin > 0 ? r.cookMin : r.totalMin;
            if (cookT > 0) {
                float right = bx + 24 * dp + ("COOK " + Recipe.dur(cookT)).length() * 8 * dp + 20 * dp;
                if (right > w - m && bx > m) { bx = m; y += 44 * dp; }
                bx = button(c, "\u25b6 COOK " + Recipe.dur(cookT), bx, y, HomeData.GREEN, new Runnable() { public void run() {
                    Kitchen.startTimer(x, r.name + " \u00b7 cook", cookT);
                    Metro.toast(x, "Cook timer: " + Recipe.dur(cookT).toLowerCase(Locale.ROOT));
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
                solid(c, "DONE", w - m - q.measureText("DONE") - 24 * dp, y, new Runnable() { public void run() { leftovers(); } });
            }
            y += 60 * dp;
            double k = r.serves > 0 ? servings / (double) r.serves : 1;
            y = fold(c, "INGREDIENTS", "INGREDIENTS · FOR " + servings + " (TAP TO CHECK OFF)", m, y, w);
            y += 6 * dp;
            for (int i = 0; i < r.ingredients.size(); i++) {
                final int idx = i;
                boolean done = prepped.contains(i);
                float top = y + 4 * dp;
                String ingLine = Recipe.scale(r.ingredients.get(i), k);
                if (metricMode) ingLine = RecipeVault.toMetric(ingLine);
                y = wrap(c, (done ? "\u2713 " : "\u25cb ") + ingLine, m, y + 18 * dp, w - 2 * m, 13, done ? 0x55FFFFFF : 0xCCE2E8FF, false) - 13 * 1.3f * dp;
                tap(0, top, w, y + 16 * dp, new Runnable() { public void run() { if (!prepped.remove(idx)) prepped.add(idx); } });
            }
            return y;
        }

        float dinner(Canvas c, float w) {
            final Context x = getContext();
            android.content.SharedPreferences p = Prefs.of(x);
            float m = 16 * dp, y = header(c, "KITCHEN · DINNER");
            y = tabs(c, w, y + 16 * dp);
            long serve = p.getLong("dnServe", 0), now = System.currentTimeMillis();
            y += 50 * dp;
            text(c, serve > now ? Days.hm(serve) : "--:--", m, y, 44, Metro.BRIGHT, Paint.Align.LEFT, false);
            text(c, serve > now ? ("SERVE · " + new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date(serve)).toUpperCase(Locale.UK)) : "TAP TO SET THE TIME TO SERVE",
                    m + 140 * dp, y - 6 * dp, 10, Metro.DIM, Paint.Align.LEFT, true);
            tap(0, y - 50 * dp, w, y + 10 * dp, new Runnable() { public void run() { serveTime(); } });
            String ev = p.getString("dnEvent", "");
            int guests = p.getInt("dnGuests", 0);
            y += 34 * dp;
            y = fold(c, "GUESTS", "GUESTS", m, y, w);
            text(c, guests > 0 ? String.valueOf(guests) : "–", m + 120 * dp, y + 4 * dp, 26, Metro.BRIGHT, Paint.Align.CENTER, false);
            button(c, "−", m + 64 * dp, y - 22 * dp, Metro.ACCENT, new Runnable() {
                public void run() { Prefs.of(x).edit().putInt("dnGuests", Math.max(1, Prefs.of(x).getInt("dnGuests", 2) - 1)).apply(); }
            });
            button(c, "+", m + 150 * dp, y - 22 * dp, Metro.ACCENT, new Runnable() {
                public void run() { Prefs.of(x).edit().putInt("dnGuests", Math.min(40, Math.max(1, Prefs.of(x).getInt("dnGuests", 1)) + 1)).apply(); }
            });
            if (!ev.isEmpty()) { y += 24 * dp; text(c, "FROM THE CALENDAR: " + ev.toUpperCase(Locale.getDefault()), m, y, 10, Metro.DIM, Paint.Align.LEFT, true); }
            ArrayList<String[]> G = Guests.dinner(x);
            ArrayList<Recipe> picked = Dinner.dishes(x);
            y += 34 * dp;
            y = fold(c, "AT_THE_TABLE", "AT THE TABLE · " + G.size(), m, y, w);
            for (final String[] g : G) {
                int dt = Guests.diet(x, g[0]);
                String al = Guests.allergy(x, g[0]), dl = Guests.dislike(x, g[0]);
                y += 26 * dp;
                text(c, g[1], m, y, 16, Metro.BRIGHT, Paint.Align.LEFT, false);
                text(c, "×", w - m, y, 20, Metro.SUB, Paint.Align.RIGHT, false);
                tap(w - 50 * dp, y - 24 * dp, w, y + 8 * dp, new Runnable() { public void run() { Guests.removeGuest(x, g[0]); } });
                tap(0, y - 20 * dp, w - 60 * dp, y + 8 * dp, new Runnable() { public void run() {
                    startActivity(new Intent(x, DossierAct.class).putExtra("uri", android.net.Uri.withAppendedPath(android.provider.ContactsContract.Contacts.CONTENT_LOOKUP_URI, g[0]).toString()));
                } });
                String sub = (dt > 0 ? Guests.DIETS[dt].toUpperCase(Locale.UK) : "") + (al.isEmpty() ? "" : (dt > 0 ? " · " : "") + "ALLERGIES: " + al.toUpperCase(Locale.getDefault()))
                        + (dl.isEmpty() ? "" : " · NO " + dl.toUpperCase(Locale.getDefault()));
                if (sub.isEmpty()) sub = "NOTHING NOTED · TAP FOR THE DOSSIER";
                y = wrap(c, sub, m, y + 16 * dp, w - 2 * m - 40 * dp, 10, al.isEmpty() ? Metro.DIM : 0xFFFF7A93, true) - 10 * 1.3f * dp;
                for (Recipe r : picked) {
                    ArrayList<String> cl = Guests.clash(r, dt, al, dl);
                    if (cl.isEmpty()) continue;
                    StringBuilder sb = new StringBuilder();
                    for (String z : cl) { if (sb.length() > 0) sb.append(", "); sb.append(z); }
                    y = wrap(c, "⚠ " + r.name + ": " + sb, m, y + 16 * dp, w - 2 * m, 12, 0xFFFF9E64, false) - 12 * 1.3f * dp;
                }
                ArrayList<String[]> ck = Guests.cookedFor(x, g[0]);
                for (Recipe r : picked) for (String[] k0 : ck) if (k0[1].equals(r.name)) {
                    y += 16 * dp;
                    text(c, "HAD " + r.name.toUpperCase(Locale.getDefault()) + " ON " + new java.text.SimpleDateFormat("d MMM", Locale.UK).format(new java.util.Date(Long.parseLong(k0[0]))).toUpperCase(Locale.UK), m, y, 10, 0xFFE0AF68, Paint.Align.LEFT, true);
                    break;
                }
            }
            y += 14 * dp;
            button(c, "+ GUEST", m, y, Metro.ACCENT, new Runnable() { public void run() {
                try {
                    startActivityForResult(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.Contacts.CONTENT_URI), REQ_GUEST);
                } catch (Throwable t) {
                    Metro.toast(x, "No contacts app");
                }
            } });
            y += 34 * dp;
            y += 34 * dp;
            y = fold(c, "DISHES", "DISHES · TAP TO ADD OR TAKE OFF", m, y, w);
            java.util.List<String> ids = Dinner.ids(x);
            ArrayList<Recipe> all = Recipe.all(x);
            if (all.isEmpty()) { y = wrap(c, "Save a recipe first: share its page to Kitchen deck.", m, y + 26 * dp, w - 2 * m, 15, Metro.DIM, false); return y; }
            for (final Recipe r : all) {
                boolean on = ids.contains(r.id);
                y += 30 * dp;
                text(c, (on ? "■ " : "□ ") + r.name, m, y, 16, on ? Metro.BRIGHT : Metro.SUB, Paint.Align.LEFT, false);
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
                Guests.cooked(x, Dinner.dishes(x));
                Prefs.of(x).edit().putLong("dnArmed", Prefs.of(x).getLong("dnServe", 0)).apply();
                Metro.toast(x, n + " steps will buzz");
            } });
            if (armed) button(c, "STOP", bx + 8 * dp, y, Metro.DIM, new Runnable() { public void run() {
                Kitchen.cancelKind(x, "step", null); Prefs.of(x).edit().putLong("dnArmed", 0).apply();
            } });
            y += 54 * dp;
            if (!plan.isEmpty() && (Long) plan.get(0)[0] < now) { text(c, "STARTS IN THE PAST: SOME STEPS ARE LATE", m, y, 10, 0xFFFF7A93, Paint.Align.LEFT, true); y += 10 * dp; }
            for (Object[] s : plan) {
                long at = (Long) s[0];
                y += 26 * dp;
                text(c, Days.hm(at), m, y, 14, at < now ? 0x55FFFFFF : Metro.ACCENT, Paint.Align.LEFT, true);
                text(c, ((String) s[1]).toUpperCase(Locale.getDefault()) + " · " + s[4] + " MIN", m + 64 * dp, y, 10, Metro.DIM, Paint.Align.LEFT, true);
                y = wrap(c, Dinner.gist((String) s[3]), m + 64 * dp, y + 18 * dp, w - 2 * m - 64 * dp, 14, at < now ? Metro.SUB : Metro.TEXT, false) - 14 * 1.3f * dp;
            }
            y += 30 * dp;
            text(c, Days.hm(serve), m, y, 14, Metro.BRIGHT, Paint.Align.LEFT, true);
            text(c, "SERVE", m + 64 * dp, y, 10, Metro.ACCENT, Paint.Align.LEFT, true);
            return y;
        }
    }
}
