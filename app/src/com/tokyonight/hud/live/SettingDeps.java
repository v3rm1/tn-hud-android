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
 * Settings that depend on others, out of SetWallpaper: what each needs (DEPS), the rows registered by key,
 * and dimming a row with a line saying what it needs while that is unmet.
 */
final class SettingDeps {
    final SetWallpaper a;

    SettingDeps(SetWallpaper a) { this.a = a; }

    // ------------------------------------------------------------------ settings that depend on others
    /**
     * {setting's key, what it needs, why}: "key:1" a switch on (default on), "key:0" (default off), "!key:0" a switch
     * off, "@shade" the pull-down service running, "@shizuku" Shizuku allowed; "&" joins. While unmet, the row is
     * dimmed, takes no taps and says what it needs.
     */
    static final String[][] DEPS = {
            {"sbLive", "sbOn:1", "Needs HUD status bar, above"},
            {"popShards", "@shade", "Needs the TN-HUD pull-down service (Status bar & panel \u203a Panel everywhere)"},
            {"popFull", "popShards:1&@shade", "Needs Cards replace pop-ups and the pull-down service"},
            {"msParallax", "msCyber:1&!msCalm:0", "Needs Neon glow, and Reduce motion off"},
            {"msSnd0", "msSound:0", "Needs Sounds, above"}, {"msSnd1", "msSound:0", "Needs Sounds, above"}, {"msSnd2", "msSound:0", "Needs Sounds, above"},
            {"shEdge", "shOn:1&@shade", "Needs Status bar tap and the pull-down service"},
            {"shShow", "shOn:1&@shade", "Needs Status bar tap and the pull-down service"},
            {"tkBar", "@shizuku", "Needs Shizuku, above"}, {"tkShade", "@shizuku&@shade", "Needs Shizuku and the pull-down service"},
            {"tkPeek", "@shizuku", "Needs Shizuku, above"}, {"tkRecents", "@shizuku", "Needs Shizuku, above"}, {"tkSwipe", "@shizuku", "Needs Shizuku, above"},
            {"flFlip", "@shizuku", "Needs Shizuku (System \u203a One UI takeovers)"},
            {"clSpeed", "tnDialer:0", "Needs TN-HUD as the phone app, above"},
            {"clContext", "hcOn:0", "Needs Holo call screen, above"},
            {"lkNoteTitle", "lkNotes:1", "Needs Notification tile"}, {"lkNoteText", "lkNotes:1&lkNoteTitle:1", "Needs Notification tile and Show titles"},
            {"lkReply", "lkNotes:1", "Needs Notification tile"}, {"lkShard", "lkNotes:1", "Needs Notification tile"},
            {"lkNoteMsgs", "lkNotes:1", "Needs Notification tile"}, {"lkNoteN", "lkNotes:1", "Needs Notification tile"},
            {"lkDigest", "lkNotes:1", "Needs Notification tile"}, {"lkPeek", "lkNotes:1", "Needs Notification tile"},
            {"lkDepth", "lockMotion:1&!msCalm:0", "Needs Motion alert (Lock screen card), and Reduce motion off"},
            {"lkTouch", "@shade", "Needs the TN-HUD pull-down service"}, {"lkAwake", "@shade", "Needs the TN-HUD pull-down service"},
            {"lkSituTimer", "lkSitu:1", "Needs Situational lock"},
            {"dvCarry", "dvOn:1", "Needs Device batteries, above"},
            {"alQuietFrom", "alQuiet:1", "Needs Quiet hours"}, {"alQuietTo", "alQuiet:1", "Needs Quiet hours"},
            {"cmOn", "trOn:1", "Needs Paths and climbing (Learning & sensors)"},
    };
    LookPreview lookPreview;
    final java.util.HashMap<String, View[]> rowOf = new java.util.HashMap<String, View[]>();   // key -> {row, its text column}
    final java.util.HashMap<String, TextView> needOf = new java.util.HashMap<String, TextView>();
    final java.util.HashSet<String> depKeys = new java.util.HashSet<String>();

    void reg(String key, View row, LinearLayout col) { if (key != null && !rowOf.containsKey(key)) rowOf.put(key, new View[]{row, col}); }

    boolean met(String cond) {
        for (String part : cond.split("&")) {
            if (part.equals("@shade")) { if (ShadeService.instance == null) return false; continue; }
            if (part.equals("@shizuku")) { if (!Priv.ready()) return false; continue; }
            boolean neg = part.startsWith("!");
            String[] kv = (neg ? part.substring(1) : part).split(":");
            boolean on = a.sp.getBoolean(kv[0], kv.length > 1 && kv[1].equals("1"));
            if (on == neg) return false;
        }
        return true;
    }

    void applyDeps() {
        if (depKeys.isEmpty()) for (String[] d : DEPS) for (String part : d[1].split("&")) if (!part.startsWith("@")) depKeys.add(part.replace("!", "").split(":")[0]);
        for (String[] d : DEPS) {
            View[] rv = rowOf.get(d[0]);
            if (rv == null) continue;
            boolean ok = met(d[1]);
            rv[0].setAlpha(ok ? 1f : 0.42f);
            enableDeep(rv[0], ok);
            TextView need = needOf.get(d[0]);
            if (!ok && need == null) {
                need = a.text(d[2], 12, a.error, false);
                need.setTypeface(MetroShade.mono(a));
                need.setPadding(0, a.px(2), 0, 0);
                ((LinearLayout) rv[1]).addView(need, rv[1] == rv[0] ? 1 : ((LinearLayout) rv[1]).getChildCount());
                needOf.put(d[0], need);
            }
            if (need != null) need.setVisibility(ok ? View.GONE : View.VISIBLE);
            rv[0].setContentDescription((ok ? "" : d[2] + ". ") + (rv[0].getContentDescription() == null ? "" : rv[0].getContentDescription().toString().replaceFirst("^Needs [^.]*\\. ", "")));
        }
    }

    static void enableDeep(View v, boolean on) {
        v.setEnabled(on);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) enableDeep(((ViewGroup) v).getChildAt(i), on);
    }

}
