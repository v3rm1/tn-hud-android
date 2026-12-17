package com.tokyonight.hud.watchapp;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.speech.RecognizerIntent;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * TN-HUD Deck — Pure-#000000 AMOLED Cyberpunk Wear OS Companion for Galaxy Watch 6.
 * Four rotary-bezel-friendly tabs:
 *   0 DECK  : Live S24 Ultra battery/watts/temp + Privacy Kill Switch, 80%/100% Cap, Ringer, Ping Phone
 *   1 GHOST : 1-tap Voice -> GHOST (Ask) reply on wrist & Voice -> Obsidian Notes.md
 *   2 APPS  : Mini Cyberdeck app launcher (map Watch 6 Home double-press here)
 *   3 TOOLS : Remote S24 Ultra Camera Shutter + Wrist Haptic Pacer (1m / 5m / 15m)
 */
public final class WatchHubAct extends Activity {
    private static final int BG = 0xFF000000;
    private static final int CARD = 0xFF000000;
    private static final int LINE = 0xFF1E2538;
    private static final int TEXT = 0xFFE2E8FF;
    private static final int DIM = 0xFF565F89;
    private static final int CYAN = 0xFF7DCFFF;
    private static final int BLUE = 0xFF7AA2F7;
    private static final int GREEN = 0xFF9ECE6A;
    private static final int ORANGE = 0xFFE0AF68;
    private static final int RED = 0xFFF7768E;

    private static final int REQ_VOICE_GHOST = 101;
    private static final int REQ_VOICE_OBSIDIAN = 102;
    private static final String[] TABS = {"DECK", "GHOST", "APPS", "TOOLS"};

    private float dp;
    private int tabIdx = 0;
    private ScrollView scroll;
    private LinearLayout content;
    private TextView[] tabViews = new TextView[TABS.length];

    private JSONObject lastStatus;
    private String lastReply = "";
    private String lastErr = "";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int pacerMin = 0;
    private final Runnable pacerTick = new Runnable() {
        public void run() {
            if (pacerMin <= 0) return;
            buzz(new long[]{0, 60, 80, 60});
            handler.postDelayed(this, pacerMin * 60_000L);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 7);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        int padH = Math.round(14 * dp);
        root.setPadding(padH, Math.round(16 * dp), padH, Math.round(18 * dp));

        // Top tab strip (4 compact Tokyo Night pills)
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            TextView tv = mono(TABS[i], 9.5f, DIM, true);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(Math.round(6 * dp), Math.round(5 * dp), Math.round(6 * dp), Math.round(5 * dp));
            tv.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { tabIdx = idx; buzz(null); rebuild(); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Math.round(2 * dp);
            lp.rightMargin = Math.round(2 * dp);
            bar.addView(tv, lp);
            tabViews[i] = tv;
        }
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, Math.round(8 * dp), 0, Math.round(28 * dp));
        scroll.addView(content, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Rotary bezel scrolling for Galaxy Watch 6
        root.setFocusable(true);
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        root.setOnGenericMotionListener(new View.OnGenericMotionListener() {
            public boolean onGenericMotion(View v, MotionEvent ev) {
                if (ev.getAction() == MotionEvent.ACTION_SCROLL && ev.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
                    float delta = -ev.getAxisValue(MotionEvent.AXIS_SCROLL) * ViewConfiguration.get(WatchHubAct.this).getScaledVerticalScrollFactor();
                    scroll.smoothScrollBy(0, Math.round(delta));
                    return true;
                }
                return false;
            }
        });

        setContentView(root);
        rebuild();
        refreshPhone();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(pacerTick);
        super.onDestroy();
    }

    private void refreshPhone() {
        WatchBridge.command("status", new WatchBridge.Callback() {
            public void onResult(JSONObject resp, String err) {
                if (resp != null) { lastStatus = resp; lastErr = ""; }
                else { lastErr = err != null ? err : "Offline"; }
                rebuild();
            }
        });
    }

    private void runCmd(String cmd) {
        buzz(null);
        WatchBridge.command(cmd, new WatchBridge.Callback() {
            public void onResult(JSONObject resp, String err) {
                if (resp != null) {
                    lastStatus = resp;
                    lastErr = "";
                    String rep = resp.optString("reply", "");
                    if (!rep.isEmpty()) { lastReply = rep; toast(rep); }
                } else {
                    lastErr = err != null ? err : "Offline";
                    toast(lastErr);
                }
                rebuild();
            }
        });
    }

    private void rebuild() {
        for (int i = 0; i < TABS.length; i++) {
            boolean sel = i == tabIdx;
            tabViews[i].setTextColor(sel ? TEXT : DIM);
            tabViews[i].setBackground(cutBg(sel ? CYAN : LINE, sel ? CYAN : 0, 0, Math.round(4 * dp)));
        }
        content.removeAllViews();
        if (tabIdx == 0) buildDeck();
        else if (tabIdx == 1) buildGhost();
        else if (tabIdx == 2) buildApps();
        else buildTools();
    }

    private void buildDeck() {
        String hdr = "S24 ULTRA // OFFLINE";
        String sub = lastErr.isEmpty() ? "Tap REFRESH to sync" : lastErr;
        int col = ORANGE;
        boolean killOn = false, cap80 = false;
        String ringer = "LOUD";
        if (lastStatus != null) {
            int bat = lastStatus.optInt("bat", -1);
            boolean chg = lastStatus.optBoolean("chg", false);
            double w = lastStatus.optDouble("w", 0);
            double temp = lastStatus.optDouble("temp", 0);
            int unread = lastStatus.optInt("unread", 0);
            killOn = lastStatus.optBoolean("kill", false);
            cap80 = lastStatus.optBoolean("cap80", false);
            ringer = lastStatus.optString("ringer", "LOUD");
            hdr = String.format(Locale.US, "S24U %d%%%s", bat, chg ? String.format(Locale.US, " +%.1fW", w) : "");
            sub = String.format(Locale.US, "%.1f\u00b0C \u00b7 %d UNREAD \u00b7 %s", temp, unread, ringer);
            col = CYAN;
        }
        addCard(hdr, sub, col, new Runnable() { public void run() { refreshPhone(); } });
        addCard(killOn ? "PRIVACY KILL: ON" : "PRIVACY KILL: OFF", "Toggle social cam/mic/loc lockdown", killOn ? RED : TEXT,
                new Runnable() { public void run() { runCmd("kill_social"); } });
        addCard(cap80 ? "CHARGE CAP: 80%" : "CHARGE CAP: 100%", "Switch Samsung Battery Protect", cap80 ? CYAN : ORANGE,
                new Runnable() { public void run() { runCmd("battery_80"); } });
        addCard("RINGER: " + ringer, "Cycle Loud / Vibrate / Silent", BLUE,
                new Runnable() { public void run() { runCmd("ringer"); } });
        addCard("PING S24 ULTRA", "Vibrate + chime to locate phone", GREEN,
                new Runnable() { public void run() { runCmd("ping"); } });
    }

    private void buildGhost() {
        addCard("VOICE \u2192 GHOST", "Speak a query (web / calc / info)", CYAN,
                new Runnable() { public void run() { startVoice(REQ_VOICE_GHOST, "Ask GHOST"); } });
        addCard("VOICE \u2192 OBSIDIAN", "Dictate quick note to Notes.md", GREEN,
                new Runnable() { public void run() { startVoice(REQ_VOICE_OBSIDIAN, "Obsidian note"); } });
        if (!lastReply.isEmpty()) {
            TextView tv = mono(lastReply, 11f, TEXT, false);
            tv.setPadding(Math.round(10 * dp), Math.round(8 * dp), Math.round(10 * dp), Math.round(8 * dp));
            tv.setBackground(cutBg(CYAN, 0, CYAN, Math.round(6 * dp)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Math.round(6 * dp);
            content.addView(tv, lp);
        }
    }

    private void buildApps() {
        PackageManager pm = getPackageManager();
        Intent q = new Intent(Intent.ACTION_MAIN, null);
        q.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list = pm.queryIntentActivities(q, 0);
        Collections.sort(list, new Comparator<ResolveInfo>() {
            public int compare(ResolveInfo a, ResolveInfo b) {
                return String.valueOf(a.loadLabel(pm)).compareToIgnoreCase(String.valueOf(b.loadLabel(pm)));
            }
        });
        for (final ResolveInfo ri : list) {
            final String pk = ri.activityInfo.packageName;
            if (pk.equals(getPackageName())) continue;
            String lbl = String.valueOf(ri.loadLabel(pm));
            addCard(lbl, pk, TEXT, new Runnable() {
                public void run() {
                    buzz(null);
                    Intent launch = pm.getLaunchIntentForPackage(pk);
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        try { startActivity(launch); } catch (Throwable ignored) { }
                    }
                }
            });
        }
    }

    private void buildTools() {
        addCard("REMOTE SHUTTER", "Fire S24 Ultra camera shutter (Shizuku)", CYAN,
                new Runnable() { public void run() { runCmd("shutter"); } });
        String pLbl = pacerMin > 0 ? ("WRIST PACER: " + pacerMin + "M") : "WRIST PACER: OFF";
        addCard(pLbl, "Subtle haptic pulse every 1 / 5 / 15 min", pacerMin > 0 ? GREEN : DIM, new Runnable() {
            public void run() {
                handler.removeCallbacks(pacerTick);
                pacerMin = pacerMin == 0 ? 1 : pacerMin == 1 ? 5 : pacerMin == 5 ? 15 : 0;
                if (pacerMin > 0) handler.postDelayed(pacerTick, pacerMin * 60_000L);
                buzz(null);
                toast(pacerMin > 0 ? ("Pacer: every " + pacerMin + " min") : "Pacer off");
                rebuild();
            }
        });
    }

    private void startVoice(int reqCode, String prompt) {
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_PROMPT, prompt);
            startActivityForResult(i, reqCode);
        } catch (Throwable t) {
            toast("Voice dictation unavailable");
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        ArrayList<String> hits = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (hits == null || hits.isEmpty()) return;
        String spoken = hits.get(0).trim();
        if (spoken.isEmpty()) return;
        if (req == REQ_VOICE_GHOST) {
            lastReply = "Querying: " + spoken + "\u2026";
            rebuild();
            WatchBridge.commandArg("ghost", "q", spoken, new WatchBridge.Callback() {
                public void onResult(JSONObject resp, String err) {
                    lastReply = resp != null ? resp.optString("reply", "Done") : ("Err: " + err);
                    buzz(null);
                    rebuild();
                }
            });
        } else if (req == REQ_VOICE_OBSIDIAN) {
            WatchBridge.commandArg("obsidian", "text", spoken, new WatchBridge.Callback() {
                public void onResult(JSONObject resp, String err) {
                    lastReply = resp != null ? resp.optString("reply", "Saved") : ("Err: " + err);
                    buzz(null);
                    toast(lastReply);
                    rebuild();
                }
            });
        }
    }

    private void addCard(String title, String sub, int accent, final Runnable onTap) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(12 * dp), Math.round(8 * dp), Math.round(10 * dp), Math.round(8 * dp));
        box.setBackground(cutBg(LINE, 0, accent, Math.round(6 * dp)));
        box.addView(mono(title, 11.5f, accent, true));
        TextView st = mono(sub, 9.5f, DIM, false);
        st.setPadding(0, Math.round(2 * dp), 0, 0);
        box.addView(st);
        box.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { onTap.run(); } });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Math.round(6 * dp);
        content.addView(box, lp);
    }

    private TextView mono(String text, float sp, int col, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(col);
        tv.setTypeface(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
        tv.setFontFeatureSettings("tnum");
        return tv;
    }

    /** Pure-#000000 chamfered plate with optional bottom tab bar or left signal rail */
    private Drawable cutBg(final int strokeCol, final int botBarCol, final int leftRailCol, final float cutPx) {
        final float sw = Math.max(1f, dp);
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Path path = new Path();
            @Override public void draw(Canvas c) {
                Rect r = getBounds();
                float h = sw / 2f, l = r.left + h, t = r.top + h, rr = r.right - h, b = r.bottom - h;
                path.reset();
                path.moveTo(l, t); path.lineTo(rr - cutPx, t); path.lineTo(rr, t + cutPx);
                path.lineTo(rr, b); path.lineTo(l, b); path.close();
                p.setStyle(Paint.Style.FILL); p.setColor(BG); c.drawPath(path, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw); p.setColor(strokeCol); c.drawPath(path, p);
                if (leftRailCol != 0) {
                    p.setStyle(Paint.Style.FILL); p.setColor(leftRailCol);
                    c.drawRect(r.left, r.top, r.left + Math.max(2f, 2.5f * dp), r.bottom, p);
                }
                if (botBarCol != 0) {
                    p.setStyle(Paint.Style.FILL); p.setColor(botBarCol);
                    c.drawRect(r.left, r.bottom - Math.max(2f, 2f * dp), r.right, r.bottom, p);
                }
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(ColorFilter cf) { }
            @Override public int getOpacity() { return PixelFormat.OPAQUE; }
        };
    }

    private void buzz(long[] pattern) {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (pattern != null) v.vibrate(pattern, -1);
            else v.vibrate(25);
        } catch (Throwable ignored) { }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
