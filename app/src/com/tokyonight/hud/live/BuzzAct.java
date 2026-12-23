package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** No screen of its own: starts or stops Buzz guidance. From search (extra "to": home or work), a geo: link, or a
 *  place shared from a maps app (its coordinates, or a short link followed to them). */
public class BuzzAct extends Activity {
    static final Pattern URL = Pattern.compile("https?://\\S+");

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        if (b != null || i == null) { finish(); return; }
        if (i.getBooleanExtra("stop", false)) { Buzz.stop(this, true); finish(); return; }
        String to = i.getStringExtra("to");
        if (to != null) {
            double[] p = Places.place(this, to);
            if (p == null) Metro.toast(this, "TN-HUD doesn't know your " + to + " yet");
            else go(p, "home".equals(to) ? "home" : "work");
            finish(); return;
        }
        Uri u = i.getData();
        if (Intent.ACTION_VIEW.equals(i.getAction()) && u != null) {
            String s = Uri.decode(u.toString());
            double[] p = Buzz.coords(s);
            Matcher m = Pattern.compile("[?&]q=[^(]*\\(([^)]+)\\)").matcher(s);
            if (p != null) go(p, m.find() ? m.group(1) : "the place");
            else Metro.toast(this, "No coordinates in that link");
            finish(); return;
        }
        final CharSequence cs = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (cs == null) { finish(); return; }
        final String text = cs.toString();
        String first = text.split("\n")[0].trim();
        final String name = first.isEmpty() || first.startsWith("http") ? "the place" : first.length() > 40 ? first.substring(0, 40) : first;
        double[] p = Buzz.coords(text.replace("%2C", ","));
        if (p != null) { go(p, name); finish(); return; }
        final Matcher m = URL.matcher(text);
        if (!m.find()) { Metro.toast(this, "No place in what was shared"); finish(); return; }
        final String link = m.group();
        final android.content.Context app = getApplicationContext();
        new Thread(new Runnable() { public void run() {
            final double[] q = follow(link);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() {
                if (q == null) Metro.toast(app, "Couldn't find where that link points");
                else { Buzz.start(app, q[0], q[1], name); Metro.toast(app, "Buzzing you to " + name); }
            } });
        } }).start();
        finish();
    }

    void go(double[] p, String name) { Buzz.start(this, p[0], p[1], name); Metro.toast(this, "Buzzing you to " + name); }

    /** a short maps link's redirects, up to 6, until one carries coordinates */
    static double[] follow(String link) {
        String u = link;
        for (int n = 0; n < 6 && u != null; n++) {
            double[] p = Buzz.coords(decode(u), true);
            if (p != null) return p;
            try {
                java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
                h.setInstanceFollowRedirects(false); h.setConnectTimeout(8000); h.setReadTimeout(8000);
                h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14)");
                int code = h.getResponseCode();
                String loc = h.getHeaderField("Location");
                if (code >= 300 && code < 400 && loc != null) { u = new java.net.URL(new java.net.URL(u), loc).toString(); h.disconnect(); continue; }
                String body = Sky.read(h);
                return Buzz.coords(decode(body.length() > 200000 ? body.substring(0, 200000) : body), true);
            } catch (Throwable t) { return null; }
        }
        return null;
    }

    static String decode(String s) {
        try { return java.net.URLDecoder.decode(java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8"), "UTF-8"); } catch (Throwable t) { return s; }
    }
}
