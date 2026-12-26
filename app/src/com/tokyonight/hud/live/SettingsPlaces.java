package com.tokyonight.hud.live;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Locale;

/**
 * Assistant role picker, Insert-IT bin-days address lookup, weather app picker, and city geocoding,
 * extracted from SetWallpaper.
 */
final class SettingsPlaces {
    private SettingsPlaces() { }

    static View assistantItem(final SetWallpaper a) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setMinimumHeight(a.px(72));
        r.setPadding(0, a.px(10), 0, a.px(10));
        r.addView(a.text("Ask as your assistant", 16, a.onSurface, false));
        String holder = android.provider.Settings.Secure.getString(a.getContentResolver(), "assistant");
        boolean ours = holder != null && holder.startsWith(a.getPackageName());
        r.addView(a.text(AskOver.active(a) ? "On: holding the side key or your earbuds' assistant press brings Ask over the app you are in. It is given that screen's text and picture then (Android's own switches, \"Use text from screen\" and \"Use screenshot\"), but nothing of banking and password apps"
                : ours ? "Half on: tap, choose another digital assistant app, then TN-HUD again. Ask then comes over the app you are in; now it opens as a page of its own"
                : "Tap, then Digital assistant app \u203a TN-HUD: holding the side key and your earbuds' assistant press bring Ask over the app you are in. Add the Ask tile to quick settings too", 14, a.onSurfaceVar, false));
        r.setBackground(a.ripple(new ColorDrawable(Color.TRANSPARENT), 8, a.onSurface));
        r.setClickable(true);
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            for (String act : new String[]{"android.settings.MANAGE_DEFAULT_APPS_SETTINGS", "android.settings.VOICE_INPUT_SETTINGS", android.provider.Settings.ACTION_SETTINGS}) {
                try { a.startActivity(new Intent(act)); return; } catch (Throwable ignored) { }
            }
        } });
        return r;
    }

    static View binItem(final SetWallpaper a) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setMinimumHeight(a.px(72));
        r.setPadding(0, a.px(10), 0, a.px(10));
        r.addView(a.text("Bin days", 16, a.onSurface, false));
        final TextView sub = a.text(binLabel(a), 14, a.onSurfaceVar, false);
        r.addView(sub);
        r.setBackground(a.ripple(new ColorDrawable(Color.TRANSPARENT), 8, a.onSurface));
        r.setClickable(true);
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { binCity(a, sub); } });
        return r;
    }

    static String binLabel(SetWallpaper a) {
        if (!Bins.on(a)) return "Off \u00b7 the evening before a collection, which bins go out (Mannheim and other Insert-IT cities)";
        int n = Bins.dates(a).size();
        return a.sp.getString("binAddr", "") + " \u00b7 " + Bins.CITIES[Math.min(Bins.CITIES.length - 1, a.sp.getInt("binCity", 0))][0] + (n > 0 ? " \u00b7 " + n + " collections ahead" : "");
    }

    static void binCity(final SetWallpaper a, final TextView sub) {
        final String[] names = new String[Bins.CITIES.length + 1];
        for (int i = 0; i < Bins.CITIES.length; i++) names[i] = Bins.CITIES[i][0];
        names[names.length - 1] = "Off";
        a.glass().list("Bin days \u00b7 city", names, Bins.on(a) ? a.sp.getInt("binCity", 0) : -1, new Glass.Pick() { public void on(int w) {
            if (w == names.length - 1) { Bins.off(a); sub.setText(binLabel(a)); return; }
            binAddress(a, w, sub);
        } }).show();
    }

    static void binAddress(final SetWallpaper a, final int city, final TextView sub) {
        final Glass g = a.glass();
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
        final EditText st = g.field(""), hn = g.field("");
        st.setHint("STREET (MANNHEIM: E.G. \u201cA 3\u201d OR \u201cSECKENHEIMER STR.\u201d)"); st.setSingleLine(true); Metro.shrinkable(st);
        hn.setHint(Calm.say("HOUSE NUMBER")); hn.setSingleLine(true); Metro.shrinkable(hn);
        box.addView(g.padded(st)); box.addView(g.padded(hn));
        g.sheet("Bin days \u00b7 " + Bins.CITIES[city][0], box, new String[]{"Cancel", "Find"}, new Glass.Pick() { public void on(int w) {
            if (w != 1) return;
            final String street = st.getText().toString().trim(), num = hn.getText().toString().trim();
            if (street.isEmpty() || num.isEmpty()) { Metro.toast(a, "Street and house number"); return; }
            Bg.thread(new Runnable() { public void run() {
                try {
                    final ArrayList<String[]> S = Bins.streets(city, street);
                    a.runOnUiThread(new Runnable() { public void run() {
                        if (S.isEmpty()) { Metro.toast(a, "No street like \u201c" + street + "\u201d"); return; }
                        String[] exact = null;
                        for (String[] s : S) if (s[1].equalsIgnoreCase(street)) exact = s;
                        if (exact != null || S.size() == 1) { binNumber(a, city, exact != null ? exact : S.get(0), num, sub); return; }
                        String[] nm = new String[Math.min(S.size(), 40)];
                        for (int i = 0; i < nm.length; i++) nm[i] = S.get(i)[1];
                        a.glass().list("Which street?", nm, -1, new Glass.Pick() { public void on(int k) { binNumber(a, city, S.get(k), num, sub); } }).show();
                    } });
                } catch (final Throwable t) { a.runOnUiThread(new Runnable() { public void run() { Metro.toast(a, "Couldn't reach the waste calendar"); } }); }
            } }).start();
        } }).show();
    }

    static void binNumber(final SetWallpaper a, final int city, final String[] street, final String num, final TextView sub) {
        Bg.thread(new Runnable() { public void run() {
            try {
                final ArrayList<String[]> H = Bins.locations(city, street[0], num);
                String[] pick = null;
                for (String[] h : H) if (h[1].equalsIgnoreCase(num)) pick = h;
                if (pick == null && H.size() == 1) pick = H.get(0);
                if (pick == null) {
                    a.runOnUiThread(new Runnable() { public void run() { Metro.toast(a, H.isEmpty() ? "No house " + num + " on " + street[1] : "More than one match: try the exact number"); } });
                    return;
                }
                Bins.set(a, city, Integer.parseInt(pick[0]), street[1] + " " + pick[1]);
                final boolean ok = Bins.refresh(a, true);
                a.runOnUiThread(new Runnable() { public void run() {
                    sub.setText(binLabel(a));
                    ArrayList<String[]> D = Bins.dates(a);
                    Metro.toast(a, !ok ? "Saved; the calendar comes later" : D.isEmpty() ? "No collections found" : "Next: " + D.get(0)[1] + " " + D.get(0)[0].substring(6) + "." + D.get(0)[0].substring(4, 6) + ".");
                } });
            } catch (Throwable t) { a.runOnUiThread(new Runnable() { public void run() { Metro.toast(a, "Couldn't reach the waste calendar"); } }); }
        } }).start();
    }

    static View wxAppItem(final SetWallpaper a) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setMinimumHeight(a.px(72));
        r.setPadding(0, a.px(10), 0, a.px(10));
        r.addView(a.text("Weather app", 16, a.onSurface, false));
        final TextView sub = a.text(appLabel(a, a.sp.getString("wxApp", null), "Samsung Weather (default)"), 14, a.onSurfaceVar, false);
        r.addView(sub);
        r.setBackground(a.ripple(new ColorDrawable(Color.TRANSPARENT), 8, a.onSurface));
        r.setClickable(true);
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickApp(a, sub); } });
        return r;
    }

    static String appLabel(SetWallpaper a, String pkg, String def) {
        if (pkg == null) return def;
        try { return a.getPackageManager().getApplicationLabel(a.getPackageManager().getApplicationInfo(pkg, 0)).toString(); }
        catch (Exception e) { return def; }
    }

    static void pickApp(final SetWallpaper a, final TextView sub) {
        Intent q = new Intent(Intent.ACTION_MAIN); q.addCategory(Intent.CATEGORY_LAUNCHER);
        java.util.List<android.content.pm.ResolveInfo> apps = a.getPackageManager().queryIntentActivities(q, 0);
        final ArrayList<String[]> items = new ArrayList<String[]>();
        items.add(new String[]{null, "Samsung Weather (default)"});
        for (android.content.pm.ResolveInfo ri : apps) items.add(new String[]{ri.activityInfo.packageName, ri.loadLabel(a.getPackageManager()).toString()});
        java.util.Collections.sort(items.subList(1, items.size()), new java.util.Comparator<String[]>() {
            public int compare(String[] x, String[] y) { return x[1].compareToIgnoreCase(y[1]); }
        });
        String cur = a.sp.getString("wxApp", null);
        String[] names = new String[items.size()]; int sel = 0;
        for (int i = 0; i < names.length; i++) { names[i] = items.get(i)[1]; if (cur == null ? items.get(i)[0] == null : cur.equals(items.get(i)[0])) sel = i; }
        a.glass().list("Open weather in", names, sel, new Glass.Pick() { public void on(int w) {
            String[] it = items.get(w);
            if (it[0] == null) a.sp.edit().remove("wxApp").apply(); else a.sp.edit().putString("wxApp", it[0]).apply();
            sub.setText(it[1]);
        } }).show();
    }

    static void geocode(final SetWallpaper a, final String q) {
        if (q.length() == 0) return;
        a.cityStatus.setText("Searching\u2026"); a.cityStatus.setTextColor(a.onSurfaceVar);
        Bg.thread(new Runnable() {
            public void run() {
                String msg; int colr;
                try {
                    URL u = new URL("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name="
                            + URLEncoder.encode(q, "UTF-8"));
                    JSONObject js = new JSONObject(get(u));
                    JSONArray r = js.optJSONArray("results");
                    if (r == null || r.length() == 0) { msg = "Not found: " + q; colr = a.error; }
                    else {
                        JSONObject o = r.getJSONObject(0);
                        String name = o.getString("name").toUpperCase(Locale.US);
                        double lat = o.getDouble("latitude"), lon = o.getDouble("longitude");
                        a.sp.edit().putString("cityQuery", q).putString("city", name)
                                .putString("lat", Double.toString(lat)).putString("lon", Double.toString(lon)).apply();
                        msg = String.format(Locale.US, "Saved: %s, %s (%.2f, %.2f)", name, o.optString("country_code", "?"), lat, lon);
                        colr = a.primary;
                    }
                } catch (Throwable e) { msg = "Lookup failed (" + e.getClass().getSimpleName() + ")"; colr = a.error; }
                final String m = msg; final int cc = colr;
                a.runOnUiThread(new Runnable() { public void run() { a.cityStatus.setText(m); a.cityStatus.setTextColor(cc); } });
            }
        }).start();
    }

    static String get(URL u) throws Exception {
        HttpURLConnection con = (HttpURLConnection) u.openConnection();
        con.setConnectTimeout(8000); con.setReadTimeout(8000);
        con.setRequestProperty("User-Agent", "TN-HUD-Live (Android live wallpaper)");
        try {
            InputStream in = con.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            Cost.net(bo.size());
            return bo.toString("UTF-8");
        } finally { con.disconnect(); }
    }
}
