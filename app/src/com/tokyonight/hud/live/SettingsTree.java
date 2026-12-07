package com.tokyonight.hud.live;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The settings' text-first tree, out of SetWallpaper: the thirteen groups (TREE) and the root list, the
 * search over every row, and the rows' and header's cut rules. Builds into the settings activity (a).
 */
final class SettingsTree {
    final SetWallpaper a;

    SettingsTree(SetWallpaper a) { this.a = a; }

    // ------------------------------------------------------------------ the settings tree (v157)
    /** {title, summary, card titles...}: Samsung-style groups, text first */
    static final String[][] TREE = {
            {"Look", "wallpaper, tile shape, colour, glow, haptics and sounds", "Preview", "Wallpaper", "Tile look", "Colour", "Display", "Haptics & sounds"},
            {"Start & now", "start's tiles, the now page, gestures", "Start", "Now", "Gestures"},
            {"Apps", "home app, app drawer, icons, badges", "Home app", "App drawer"},
            {"Notifications", "cards and pop-ups, busy and quiet, sky alerts", "Cards & pop-ups", "Busy & quiet", "Alerts"},
            {"Status bar & panel", "TN-HUD's status bar, the panel over any app", "Status bar", "Panel everywhere"},
            {"Lock screen", "look, notifications, situations, if it is lost", "Lock screen", "Arrange tiles"},
            {"Phone & calls", "dialler, call screen, caller context, speed dial", "Phone & calls"},
            {"Places & weather", "home, work, named places, commute, city and live location", "Places", "Weather & location"},
            {"Days & errands", "trips, weekends, the week ahead, mornings; shopping, bills, spending", "Days & plans", "Everyday"},
            {"Kitchen, music & games", "recipes and timers, ferments, in season; your music library and what you play; board and Steam games", "Kitchen, music & games"},
            {"Devices", "Bluetooth devices, headphones, camera and photos, watch, the phone's sensors", "Devices", "Headphones", "Camera & photos", "Watch", "Sensors"},
            {"Learning & model", "what it learnt, the on-device model, paths and the world around", "Learning", "On-device model", "Paths & the world around"},
            {"Screen saver", "a nightstand at night, a desk deck by day, while charging", "TN-HUD screen saver"},
            {"System", "One UI takeovers and debloat, through Shizuku", "One UI takeovers", "Debloat"},
            {"Permissions", "notification link, location, data on this phone", "Notification link", "Location", "Notifications", "Data on this phone", "Always granted"},
            {"Backup & about", "updates, backup, diagnostics, privacy and credits", "Updates", "Backup", "Diagnostics", "About & privacy"},
    };
    final ArrayList<TextView> groupState = new ArrayList<TextView>();
    EditText search;

    int group(String title) { for (int i = 0; i < TREE.length; i++) if (TREE[i][0].equals(title)) return i + 1; return 0; }

    /** the cards built on the old pages, moved into one page per group behind a root list; a card no group names lands in "More" */
    void tree(FrameLayout host) {
        java.util.HashSet<View> shown = new java.util.HashSet<View>(a.pageCols);
        java.util.LinkedHashMap<String, View> cards = new java.util.LinkedHashMap<String, View>();
        for (Object[] sc : a.sections) { View c = (View) sc[2]; if (c.getParent() != null && shown.contains(c.getParent())) cards.put((String) sc[1], c); }
        host.removeAllViews(); a.pageViews.clear(); a.pageCols.clear(); a.pageWraps.clear();
        java.util.ArrayList<Object[]> moved = new java.util.ArrayList<Object[]>();
        a.page(host, "", "");                                       // 0: the root list
        LinearLayout rootCol = a.col;
        ArrayList<String[]> groups = new ArrayList<String[]>(java.util.Arrays.asList(TREE));
        java.util.HashSet<String> named = new java.util.HashSet<String>();
        for (String[] g : TREE) for (int i = 2; i < g.length; i++) named.add(g[i]);
        ArrayList<String> rest = new ArrayList<String>();
        for (String t : cards.keySet()) if (!named.contains(t)) rest.add(t);
        if (!rest.isEmpty()) { rest.add(0, "everything else"); rest.add(0, "More"); groups.add(rest.toArray(new String[0])); }
        for (int gi = 0; gi < groups.size(); gi++) {
            String[] g = groups.get(gi);
            a.page(host, g[0], g[1]);
            for (int i = 2; i < g.length; i++) {
                View c = cards.get(g[i]);
                if (c == null) continue;
                ViewGroup.LayoutParams lp = c.getLayoutParams();
                ((ViewGroup) c.getParent()).removeView(c);
                a.col.addView(c, lp);
                moved.add(new Object[]{gi + 1, g[i], c});
            }
        }
        a.sections.clear(); a.sections.addAll(moved);
        // the root: search, then one row per group
        search = new EditText(a);
        search.setSingleLine(true);
        search.setHint("SEARCH SETTINGS");
        search.setHintTextColor(a.onSurfaceVar);
        search.setTextColor(a.onSurface);
        search.setTypeface(MetroShade.mono(a));
        search.setTextSize(14);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(a.px(14), a.px(12), a.px(14), a.px(12));
        search.setBackground(new Metro.Chamfer(a.outlineVar, Math.max(1, a.px(1))));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = a.px(14);
        rootCol.addView(search, slp);
        final LinearLayout list = new LinearLayout(a), hits = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL); hits.setOrientation(LinearLayout.VERTICAL);
        hits.setVisibility(View.GONE);
        rootCol.addView(list); rootCol.addView(hits);
        groupState.clear();
        for (int gi = 0; gi < groups.size(); gi++) {
            final int k = gi + 1;
            String[] g = groups.get(gi);
            groupState.add(treeRow(list, String.format(Locale.US, "%02d", k), g[0], g[1], new View.OnClickListener() { public void onClick(View v) { a.select(k); } }));
        }
        final Runnable states = new Runnable() { public void run() {
            for (int gi = 0; gi < groupState.size(); gi++) {
                int n = 0; for (Object[] sc : a.sections) if ((Integer) sc[0] == gi + 1) n++;
                String st = String.format(Locale.US, "[%02d]", n);
                if (gi + 1 == group("System")) st = Priv.ready() ? "SHIZUKU OK" : Priv.available() ? "NOT ALLOWED" : "NO SHIZUKU";
                if (gi + 1 == group("Permissions")) st = Link.installed(a) ? "LINK ON" : "NO LINK";
                groupState.get(gi).setText(st);
                groupState.get(gi).setTextColor(st.startsWith("NO") ? a.error : gi + 1 == group("System") || gi + 1 == group("Permissions") ? a.primary : a.onSurfaceVar);
            }
        } };
        a.onResumeHooks.add(states);
        // search: card titles and every text inside the cards
        final java.util.ArrayList<String> index = new java.util.ArrayList<String>();
        for (Object[] sc : a.sections) { StringBuilder b = new StringBuilder(); texts((View) sc[2], b); index.add(b.toString().toLowerCase(Locale.getDefault())); }
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            public void onTextChanged(CharSequence a, int b, int c, int d) { }
            public void afterTextChanged(android.text.Editable e) {
                String q = e.toString().trim().toLowerCase(Locale.getDefault());
                list.setVisibility(q.isEmpty() ? View.VISIBLE : View.GONE);
                hits.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                hits.removeAllViews();
                if (q.isEmpty()) return;
                int n = 0;
                String[] terms = q.split("\\s+");
                for (int i = 0; i < a.sections.size() && n < 40; i++) {   // every row of every card: its title, and its description
                    final Object[] sc = a.sections.get(i);
                    final ViewGroup card = (ViewGroup) sc[2];
                    final int pg0 = (Integer) sc[0];
                    for (int r = 0; r < card.getChildCount() && n < 40; r++) {
                        final View rowV = card.getChildAt(r);
                        StringBuilder rb = new StringBuilder(); texts(rowV, rb);
                        String rt = rb.toString().trim(), low = rt.toLowerCase(Locale.getDefault());
                        boolean all = !rt.isEmpty();
                        for (String tm : terms) if (!low.contains(tm)) { all = false; break; }
                        if (!all || r == 0) continue;                   // r 0: the card's own title (the card result below covers it)
                        String[] ln = rt.split("\n", 2);
                        String rest = ln.length > 1 ? ln[1].replace('\n', ' ').trim() : "";
                        int at = rest.toLowerCase(Locale.getDefault()).indexOf(terms[0]);
                        String snip = rest.isEmpty() ? "" : at < 0 ? (rest.length() > 70 ? rest.substring(0, 70) + "\u2026" : rest)
                                : (at > 30 ? "\u2026" : "") + rest.substring(Math.max(0, at - 30), Math.min(rest.length(), at + 50)) + (at + 50 < rest.length() ? "\u2026" : "");
                        treeRow(hits, String.format(Locale.US, "%02d", pg0), groups(pg0) + " // " + sc[1] + " // " + ln[0], snip, new View.OnClickListener() { public void onClick(View v) {
                            a.select(pg0);
                            rowV.post(new Runnable() { public void run() {
                                a.scrollUnderBar(pg0, card.getTop() + rowV.getTop() - a.px(16));
                                rowV.setBackgroundColor(0x337AA2F7);           // a moment's highlight on the row found
                                rowV.postDelayed(new Runnable() { public void run() { rowV.setBackgroundColor(0); } }, 1400);
                            } });
                        } });
                        n++;
                    }
                }
                final boolean anyRow = n > 0;
                for (int i = 0; i < a.sections.size() && !anyRow; i++) {   // nothing in a single row: whole cards, as before
                    String tx = index.get(i);
                    int at = tx.indexOf(q);
                    if (at < 0) continue;
                    final Object[] sc = a.sections.get(i);
                    int a0 = Math.max(0, at - 30), a1 = Math.min(tx.length(), at + q.length() + 40);
                    String snip = (a0 > 0 ? "…" : "") + tx.substring(a0, a1).replace('\n', ' ').trim() + (a1 < tx.length() ? "…" : "");
                    final int pg = (Integer) sc[0];
                    treeRow(hits, String.format(Locale.US, "%02d", pg), groups(pg) + " // " + sc[1], snip, new View.OnClickListener() { public void onClick(View v) {
                        a.select(pg);
                        final View card0 = (View) sc[2];
                        card0.post(new Runnable() { public void run() { a.scrollUnderBar(pg, card0.getTop() - a.px(8)); } });
                    } });
                    n++;
                }
                if (n == 0) { TextView none = a.text("NO MATCH", 12, a.onSurfaceVar, false); none.setTypeface(MetroShade.mono(a)); none.setPadding(a.px(4), a.px(12), 0, 0); hits.addView(none); }
                if (terms.length >= 2 && Ask.on(a)) {                 // in plain words: the on-device model picks the row
                    final String said = e.toString().trim();
                    treeRow(hits, "AI", "find the setting for \u201c" + said + "\u201d", "the on-device model reads the settings' names and opens the one it picks", new View.OnClickListener() { public void onClick(View v) { askFind(said); } });
                }
            }
        });
    }

    /** every row of every card: {page, card, row view, "GROUP / CARD / headline"} */
    ArrayList<Object[]> allRows() {
        ArrayList<Object[]> L = new ArrayList<Object[]>();
        for (Object[] sc : a.sections) {
            ViewGroup card = (ViewGroup) sc[2]; int pg = (Integer) sc[0];
            for (int r = 1; r < card.getChildCount(); r++) {
                View rowV = card.getChildAt(r);
                StringBuilder rb = new StringBuilder(); texts(rowV, rb);
                String head = rb.toString().trim().split("\n", 2)[0].trim();
                if (head.length() < 3 || head.length() > 60) continue;
                L.add(new Object[]{pg, card, rowV, groups(pg).toLowerCase(Locale.ROOT) + " / " + sc[1] + " / " + head});
            }
        }
        return L;
    }

    /** a wish in plain words ("smaller clock"): the on-device model picks the row, which opens with a highlight */
    void askFind(final String said) {
        final ArrayList<Object[]> L = allRows();
        if (L.isEmpty()) return;
        Metro.toast(a, "Finding the setting\u2026");
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        new Thread(new Runnable() { public void run() {
            int pick = -1; String why = null;
            try {
                if (Ask.blocker(a) != null) throw new Exception(Ask.blocker(a));
                Ask.ensure(a);
                for (int t = 0; t < 90 && Ask.health() != 200; t++) Thread.sleep(1000);
                StringBuilder b = new StringBuilder();                 // one line a card: "group / card: 12 headline; 13 headline" (short: the model's context is 4096 tokens)
                Object lastCard = null;
                for (int i = 0; i < L.size(); i++) {
                    String full = (String) L.get(i)[3]; int cut = full.lastIndexOf(" / ");
                    if (L.get(i)[1] != lastCard) { b.append(lastCard == null ? "" : "\n").append(full.substring(0, cut)).append(':'); lastCard = L.get(i)[1]; }
                    b.append(' ').append(i).append(' ').append(full.substring(cut + 3)).append(';');
                }
                org.json.JSONObject schema = new org.json.JSONObject().put("type", "object")
                        .put("properties", new org.json.JSONObject().put("pick", new org.json.JSONObject().put("type", "integer")))
                        .put("required", new org.json.JSONArray().put("pick"));
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", "These are the settings of the user's phone launcher, one card per line (group / card: number setting; ...):\n"
                                + b + "\nThe user wants something changed. Output JSON only: pick, the number of the one setting that does it, or -1 if none does."))
                        .put(new org.json.JSONObject().put("role", "user").put("content", said));
                pick = new org.json.JSONObject(Ask.complete(a, m, schema, 20)).optInt("pick", -1);
            } catch (Throwable t) { why = t.getMessage(); }
            final int k = pick; final String w = why;
            h.post(new Runnable() { public void run() {
                if (k < 0 || k >= L.size()) { Metro.toast(a, w != null ? "The model couldn't answer: " + w : "No setting does that"); return; }
                final Object[] o = L.get(k);
                final int pg = (Integer) o[0]; final View card = (View) o[1], rowV = (View) o[2];
                a.select(pg);
                rowV.post(new Runnable() { public void run() {
                    a.scrollUnderBar(pg, card.getTop() + rowV.getTop() - a.px(16));
                    rowV.setBackgroundColor(0x337AA2F7);
                    rowV.postDelayed(new Runnable() { public void run() { rowV.setBackgroundColor(0); } }, 2200);
                } });
            } });
        } }, "settings-find").start();
    }

    String groups(int page) { return page >= 1 && page <= TREE.length ? TREE[page - 1][0].toUpperCase(Locale.getDefault()) : "MORE"; }

    static void texts(View v, StringBuilder b) {
        if (v instanceof TextView) b.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) texts(((ViewGroup) v).getChildAt(i), b);
    }

    /** a root row: index, upper-case mono title with a status on the right, a dim summary, a hairline with a cut end; returns the status */
    TextView treeRow(LinearLayout parent, String idx, String title, String summary, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, a.px(14), 0, a.px(14));
        row.setBackground(a.ripple(rowLine(), 0, a.onSurface));
        Typeface mono = MetroShade.mono(a);
        TextView ix = a.text(idx, 13, a.primary, false);
        ix.setTypeface(mono);
        row.addView(ix, new LinearLayout.LayoutParams(a.px(40), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout mid = new LinearLayout(a);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView tt = a.text(title.toUpperCase(Locale.getDefault()), 16, a.onSurface, false);
        tt.setTypeface(MetroShade.semi);
        tt.setLetterSpacing(0.06f);
        mid.addView(tt);
        TextView sm = a.text(summary, 13, a.onSurfaceVar, false);
        sm.setPadding(0, a.px(2), 0, 0);
        sm.setMaxLines(2);
        mid.addView(sm);
        row.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView st = a.text("", 11, a.onSurfaceVar, false);
        st.setTypeface(mono);
        st.setLetterSpacing(0.08f);
        st.setPadding(a.px(8), a.px(3), 0, 0);
        row.addView(st);
        row.setOnClickListener(l);
        row.setContentDescription(title + ", " + summary);
        parent.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return st;
    }

    /** a row's foot: a hairline that steps up at a cut near its right end, an accent tick at its start */
    Drawable rowLine() {
        return new Drawable() {
            final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas c) {
                android.graphics.Rect r = getBounds();
                float y = r.bottom - Math.max(1, a.dp), k = 10 * a.dp;
                q.setStrokeWidth(Math.max(1, a.dp)); q.setColor(a.outlineVar);
                c.drawLine(r.left, y, r.right - 2 * k, y, q);
                c.drawLine(r.right - 2 * k, y, r.right - k, y - k * 0.6f, q);
                c.drawLine(r.right - k, y - k * 0.6f, r.right, y - k * 0.6f, q);
                q.setColor(a.primary); c.drawRect(r.left, y - Math.max(1, a.dp), r.left + 16 * a.dp, y + Math.max(1, a.dp), q);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter f) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    /** the header's rule: accent for a third, then a notch down into a hairline */
    Drawable cutRule() {
        return new Drawable() {
            final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas c) {
                android.graphics.Rect r = getBounds();
                float w = r.width() / 3f, y0 = r.top + 2 * a.dp, y1 = r.bottom - 2 * a.dp;
                q.setStrokeWidth(2 * a.dp); q.setColor(a.primary);
                c.drawLine(r.left, y0, r.left + w, y0, q);
                c.drawLine(r.left + w, y0, r.left + w + 4 * a.dp, y1, q);
                q.setStrokeWidth(Math.max(1, a.dp)); q.setColor(a.outlineVar);
                c.drawLine(r.left + w + 4 * a.dp, y1, r.right, y1, q);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter f) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

}
