package com.tokyonight.hud.live;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The notification panel, built by Shade: the launcher and ShadeService (over any app) show the same thing, in the home's look.
 *
 *   header    the time, the date and the charge on one line; under it the phone's own state, only what is out of the ordinary
 *             (a tap unfolds SysSheet)
 *   list      notifications as plain rows on the day's thread: the app, when it came, the title. The first is open with what can be
 *             done about it and parts the thread, the rest fold to a line; "more" opens one
 *   bottom    within the thumb's reach: brightness, five switches as marks and names, the others with "more"
 */
final class MetroShade {
    static final int FG = Metro.TEXT, DIM = Metro.DIM, SUB = Metro.SUB, LINE = Metro.LINE, RED = Metro.RED;

    /** the letters: the phone's plain face in four weights; JetBrains Mono (code) only in the keyboard's strip */
    static Typeface light, regular, semi, condM; private static Typeface code;
    static Typeface mono(Context c) { fonts(c); return regular; }
    static Typeface code(Context c) { if (code == null) code = font(c, "JetBrainsMono-Regular.ttf"); return code; }

    final Context c;
    final Shade.Host host;
    static volatile boolean sysWanted;                             // the next open shows the phone's readouts unfolded (a drag right on start, the memory row)
    TextView sysHead, sysLine; View sysBody;
    boolean overApp;                                              // this panel is over another app (the overlay), not the home's: the readouts remember their fold for each

    /** the phone's readouts open or folded; the one line says what is out of the ordinary either way */
    void sysUnfold(boolean on) {
        if (sysBody == null) return;
        sysBody.setVisibility(on ? View.VISIBLE : View.GONE);
        sysHead.setTextColor(on ? Metro.ACCENT : DIM);
        sysHead.setContentDescription(on ? "phone, readouts shown" : "phone, tap for its readouts");
        if (on && sysBody instanceof SysSheet) { ((SysSheet) sysBody).openedAt = android.os.SystemClock.uptimeMillis(); sysBody.invalidate(); }
    }
    final SharedPreferences sp;
    final Typeface mono;
    final float dp;
    final LinearLayout view; final Threaded notes;
    final QuickGrid quick;
    final TextView clock, date, charge, barVal, more;
    TextView nCount; LinearLayout nWords;                         // how many notifications, and the words at the right of that line
    final Metro.Bar bar;
    final HashSet<String> expanded = new HashSet<String>();
    String openItem;                                              // the notification shown open; null: the first, "": none

    static Typeface font(Context c, String f) {
        try { return Typeface.createFromAsset(c.getAssets(), f); } catch (Exception e) { return Typeface.DEFAULT; }
    }

    static void fonts(Context c) {
        if (light != null) return;
        light = android.os.Build.VERSION.SDK_INT >= 28 ? Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 300, false) : Typeface.create("sans-serif-light", Typeface.NORMAL);
        regular = Typeface.create("sans-serif", Typeface.NORMAL);
        condM = semi = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    MetroShade(Context ctx, Shade.Host h, Typeface tf, boolean overlay, int topPad) {
        c = ctx; host = h; fonts(ctx); mono = mono(ctx); overApp = overlay;
        sp = Prefs.of(c);
        Metro.loadAccent(sp);
        dp = c.getResources().getDisplayMetrics().density;

        view = new LinearLayout(c);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setBackgroundColor(0xFF000000);                       // pure #000000 AMOLED black
        if (!overlay) Metro.insetPadding(view, px(16), topPad, px(16), 0); else view.setPadding(px(16), topPad, px(16), 0);
        view.setClickable(true);

        // ---- one line: the time, the date, the charge
        LinearLayout top = new LinearLayout(c);
        clock = tv("", 26, FG); clock.setIncludeFontPadding(false); clock.setFontFeatureSettings("tnum");
        top.addView(clock);
        date = tv("", 12, DIM);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); dl.leftMargin = px(12);
        top.addView(date, dl);
        charge = tv("", 13, FG); charge.setFontFeatureSettings("tnum");
        charge.setMinHeight(px(44)); charge.setGravity(Gravity.BOTTOM); charge.setPadding(px(12), 0, 0, 0);
        charge.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            MetroFx.haptic(v, MetroFx.TICK);
            host.closeShade();
            try { c.startActivity(new Intent(c, BatteryAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
        } });
        charge.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {   // stop at 80 %, or not
            if (!Priv.ready()) return false;
            v.performHapticFeedback(0);
            Bg.thread(new Runnable() { public void run() {
                final String msg = BatteryGuard.toggleProtect80(c);
                charge.post(new Runnable() { public void run() { Metro.toast(c, msg); status(); } });
            } }).start();
            return true;
        } });
        top.addView(charge);
        view.addView(top);

        // ---- the phone: what is out of the ordinary, its readouts on a tap (411: one panel, from the left)
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        final MetroStart ms0 = MetroStart.self;
        if (ms0 != null) {
            LinearLayout shd = new LinearLayout(c);
            shd.setGravity(Gravity.CENTER_VERTICAL);
            sysHead = tv("phone", 12, DIM);
            shd.addView(sysHead, new LinearLayout.LayoutParams(px(76), ViewGroup.LayoutParams.WRAP_CONTENT));
            sysLine = tv("", 12, FG);
            sysLine.setSingleLine(true); sysLine.setEllipsize(TextUtils.TruncateAt.END);
            shd.addView(sysLine, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            shd.setMinimumHeight(px(44));
            shd.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    v.performHapticFeedback(1);
                    boolean on = sysBody.getVisibility() != View.VISIBLE;
                    sysUnfold(on);
                    sp.edit().putBoolean(overApp ? "sysFoldApp" : "sysFoldHome", on).apply();
                }
            });
            view.addView(shd);
            SysSheet ss = new SysSheet(ms0);
            ss.onAct = new Runnable() { public void run() { host.closeShade(); } };
            sysBody = ss;
            ss.setVisibility(View.GONE);
            list.addView(ss, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // ---- the notifications
        LinearLayout nh = new LinearLayout(c);
        nh.setGravity(Gravity.CENTER_VERTICAL);
        nCount = tv("", 12, DIM);
        nCount.setFontFeatureSettings("tnum");
        nh.addView(nCount, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        nWords = new LinearLayout(c);
        nh.addView(nWords);
        nh.setMinimumHeight(px(40));
        list.addView(nh);
        notes = new Threaded(c);
        notes.setPadding(notes.getPaddingLeft(), 0, 0, px(16));
        // each where it came in the day, the open one apart
        notes.beside = new Threaded.Beside() {
            public void read(DayThread.Marks m) {
                for (int i = 0; i < notes.getChildCount(); i++) {
                    View v = notes.getChildAt(i);
                    if (v.getTag() instanceof float[]) {
                        float[] f = (float[]) v.getTag();
                        m.add(v.getTop(), v.getBottom(), f[1], f[0]);
                        if (f[1] == 1) hang(m, (ViewGroup) v, f[0]);
                    }
                }
            }
        };
        list.addView(notes);
        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(list);
        sv.setOnTouchListener(new View.OnTouchListener() {         // swipe up from the end of the list closes the panel
            float y0; int sy0; boolean end0;
            public boolean onTouch(View v, MotionEvent e) {
                ScrollView s = (ScrollView) v;
                boolean atEnd = s.getChildCount() == 0 || s.getScrollY() + s.getHeight() >= s.getChildAt(0).getHeight() - 2;
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { y0 = e.getRawY(); sy0 = s.getScrollY(); end0 = atEnd; }
                else if (e.getActionMasked() == MotionEvent.ACTION_UP && end0 && atEnd && s.getScrollY() == sy0 && y0 - e.getRawY() > 140 * dp) { host.closeShade(); return true; }
                return false;
            }
        });
        view.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- the bottom, for the thumb: brightness, the switches, and three words
        LinearLayout br = new LinearLayout(c);
        br.setGravity(Gravity.CENTER_VERTICAL);
        bar = new Metro.Bar(c, dp);
        bar.setContentDescription("brightness"); bar.slider = "brightness";
        bar.l = new Metro.BarListener() { public void onBar(float v, boolean done) { brightness(v, done); } };
        br.addView(bar, new LinearLayout.LayoutParams(0, px(44), 1f));
        barVal = tv("", 12, DIM);
        barVal.setFontFeatureSettings("tnum");
        barVal.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        barVal.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (!Toggles.canWrite(c)) askWrite(); } });
        br.addView(barVal, new LinearLayout.LayoutParams(px(52), px(44)));
        view.addView(br, lp(4));

        quick = new QuickGrid(c, 5, px(52));
        view.addView(quick, lp(4));

        LinearLayout foot = new LinearLayout(c);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        more = word("more", DIM, new Runnable() { public void run() { quick.open(!quick.open); moreSays(); } });
        foot.addView(more, new LinearLayout.LayoutParams(0, px(44), 1f));
        foot.addView(word("android", DIM, new Runnable() {
            public void run() { host.closeShade(); Shade.statusBar(c, false); }
        }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(44)));
        TextView set = word("settings", DIM, new Runnable() { public void run() {
            try { c.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); host.closeShade(); } catch (Exception ignored) { }
        } });
        set.setPadding(px(18), 0, 0, 0);
        foot.addView(set, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(44)));
        view.addView(foot);

        final Runnable tick = new Runnable() { public void run() {
            if (view.isAttachedToWindow() && view.getVisibility() == View.VISIBLE) status();
            view.postDelayed(this, 20000);
        } };
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) { view.removeCallbacks(tick); view.postDelayed(tick, 20000); }
            public void onViewDetachedFromWindow(View v) { view.removeCallbacks(tick); }
        });
    }

    /** the panel is about to show: folded, the first notification open */
    void opened() { quick.open(false); openItem = null; lead = null; }
    private ArrayList<String> lead;                               // switches from under "more" that stand in the first row here and now, read once as the panel opens

    /** the switches you usually touch here take the last places of the first row; the ones that stood there go to theirs, all others stay */
    private void leads() {
        if (lead == null) {
            lead = new ArrayList<String>(); ArrayList<String> all = new ArrayList<String>();
            for (int i = 0; i < quick.getChildCount(); i++) all.add(name(i));
            double[] n = Wont.counts(c, "switch", all); int[] at = Wont.order(n);
            for (int i = 0; i < at.length && lead.size() < 2; i++) if (at[i] >= quick.cols && n[at[i]] >= Wont.SEEN) lead.add(all.get(at[i]));
        }
        for (int k = 0; k < lead.size(); k++) for (int i = quick.cols; i < quick.getChildCount(); i++) if (name(i).equals(lead.get(k))) {
            int to = quick.cols - 1 - k; View a = quick.getChildAt(i), b = quick.getChildAt(to);
            quick.removeView(a); quick.removeView(b);
            quick.addView(a, to); quick.addView(b, i);
            break;
        }
    }
    private String name(int i) { String s = String.valueOf(quick.getChildAt(i).getContentDescription()); int k = s.indexOf(','); return k < 0 ? s : s.substring(0, k); }

    /** the first column, as in the home's rows */
    static final int KEY = 72;

    /** a word that does something: no box, a finger's height */
    TextView word(String label, int col, final Runnable r) {
        TextView t = tv(label, 12, col);
        t.setSingleLine(true); Metro.shrinkable(t); t.setEllipsize(TextUtils.TruncateAt.END); t.setGravity(Gravity.CENTER_VERTICAL);
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.both(v, MetroFx.TICK); r.run(); } });
        return t;
    }

    /** a word in a row of them: what can be done here */
    TextView chip(String label, Runnable r) { return chip(label, Metro.ACCENT, r); }
    TextView chip(String label, int col, Runnable r) {
        TextView t = word(label, col, r);
        t.setPadding(0, 0, px(20), 0);
        t.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(40)));
        return t;
    }

    /** words that may not fit the width: they slide sideways */
    View slide(LinearLayout row) {
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        return hs;
    }

    /** what "more" holds back that is worth knowing: a switch you would not leave on */
    void moreSays() {
        StringBuilder b = new StringBuilder(quick.open ? "less" : "more");
        if (!quick.open) for (int i = quick.cols; i < quick.getChildCount(); i++) { Object t = quick.getChildAt(i).getTag(); if (t != null) b.append(" \u00b7 ").append(t).append(" on"); }
        more.setText(b);
    }

    /** a notification button that marks the message read ("Mark as read", "Als gelesen markieren", "Merk som lest", "Read") */
    static boolean markRead(String t) {
        String s = t == null ? "" : t.toLowerCase(Locale.ROOT).trim();
        return s.contains("mark as read") || s.equals("read") || s.contains("gelesen") || s.contains("som lest") || s.contains("marquer comme lu") || s.contains("segna come letto");
    }

    int px(float v) { return Math.round(v * dp); }

    LinearLayout.LayoutParams lp(int topDp) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = px(topDp);
        return l;
    }

    TextView tv(String s, float sp_, int col) { TextView t = Cyber.text(c, "", sp_, col, mono); t.setText(s); return t; }          // (what others wrote stays as they wrote it)

    void status() {
        java.util.Date now = new java.util.Date();
        boolean h24 = android.text.format.DateFormat.is24HourFormat(c);
        String ck = new java.text.SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault()).format(now);
        if (!ck.contentEquals(clock.getText())) clock.setText(ck);
        date.setText(new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(now));
        try {
            Intent b = c.registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b == null) return;
            int lvl = b.getIntExtra("level", -1), pct = lvl < 0 ? -1 : Math.round(100f * lvl / Math.max(1, b.getIntExtra("scale", 100)));
            boolean plugged = b.getIntExtra("plugged", 0) != 0;
            float t = b.getIntExtra("temperature", 0) / 10f;
            HudRenderer.Data d = HudBus.data;
            StringBuilder s = new StringBuilder(pct < 0 ? "" : pct + "%");      // the watts while it charges, the temperature once it is warm
            if (plugged && d != null && !Float.isNaN(d.pwrW)) s.append(String.format(Locale.US, " \u00b7 %.1f W", Math.abs(d.pwrW)));
            if (t >= 37f) s.append(String.format(Locale.US, " \u00b7 %.0f\u00b0", t));
            charge.setText(s);
            charge.setContentDescription("battery " + s + (BatteryGuard.isProtect80(c) ? ", stops at 80 percent" : ""));
            charge.setTextColor(t >= 39f || pct >= 0 && pct <= 15 && !plugged ? HomeData.RED : t >= 37f || pct >= 0 && pct <= 30 && !plugged ? HomeData.ORANGE : plugged ? Metro.GREEN : FG);
        } catch (Throwable ignored) { }
    }

    boolean btOn() {
        try { android.bluetooth.BluetoothAdapter b = android.bluetooth.BluetoothAdapter.getDefaultAdapter(); return b != null && b.isEnabled(); }
        catch (Throwable t) { return false; }
    }

    void askWrite() {
        try {
            c.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + c.getPackageName()))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            host.closeShade();
        } catch (Exception ignored) { }
    }

    void brightness(float v, boolean done) {
        if (!Toggles.canWrite(c)) { if (done) askWrite(); fillBrightness(); return; }
        Toggles.setBrightness(c, Math.round(v * 255));
        barVal.setText(Math.round(v * 100) + "%");
    }

    void fillBrightness() {
        bar.value = Math.max(0f, Math.min(1f, Toggles.brightness(c) / 255f));
        bar.invalidate();
        boolean w = Toggles.canWrite(c);
        barVal.setText(w ? Math.round(bar.value * 100) + "%" : "allow");
        barVal.setTextColor(w ? DIM : Metro.ACCENT);
    }

    View.OnClickListener panelIntent(final String action) {
        return new View.OnClickListener() { public void onClick(View v) {
            try { c.startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); host.closeShade(); } catch (Exception e) { Shade.statusBar(c, true); }
        } };
    }

    /** The switches in columns: one row, and the others under it once opened, on a spring. */
    static final class QuickGrid extends ViewGroup {
        final int cols, cellH; boolean open; private final Spring tall = new Spring(0, 260, 26);
        QuickGrid(Context c, int cols, int cellH) { super(c); this.cols = cols; this.cellH = cellH; }

        void open(boolean on) { open = on; if (!Motion.on(getContext())) tall.set(on ? 1 : 0); requestLayout(); }

        private final Runnable step = new Runnable() { public void run() { requestLayout(); } };

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), rows = (getChildCount() + cols - 1) / cols; float to = open ? 1 : 0;
            for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w / cols, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY));
            tall.to(to, Motion.now());
            if (!tall.still(to)) { removeCallbacks(step); postOnAnimation(step); }
            setMeasuredDimension(w, rows == 0 ? 0 : Math.max(cellH, Math.round(cellH * (1 + (rows - 1) * tall.v))));
        }
        @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
            int cw = (r - l) / cols;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i); int x = i % cols * cw, y = i / cols * cellH;
                v.layout(x, y, x + cw, y + cellH);
                v.setVisibility(i < cols || tall.v > 0.02f ? VISIBLE : INVISIBLE);      // (folded away: not for TalkBack either)
            }
        }
    }

    /** the next switch's state in words (else on / off); square() uses it once */
    String st;

    void square(String label, boolean on, final View.OnClickListener l) { square(label, on, on ? Metro.ACCENT : DIM, l); }

    /** One switch: a short mark over its name, as in the dock; bright while on. */
    void square(final String label, boolean on, int col, final View.OnClickListener l) {
        String state = st != null ? st : on ? "on" : "off";
        st = null;
        LinearLayout q = new LinearLayout(c);
        q.setOrientation(LinearLayout.VERTICAL);
        q.setGravity(Gravity.CENTER);
        View mark = new View(c);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(on ? col : 0xFF3B4261); g.setCornerRadius(px(2));
        mark.setBackground(g);
        q.addView(mark, new LinearLayout.LayoutParams(px(18), Math.max(3, px(3))));
        TextView t = tv(label, 11, col);
        t.setMaxLines(1); t.setEllipsize(TextUtils.TruncateAt.END); t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); tl.topMargin = px(7);
        q.addView(t, tl);
        q.setContentDescription(label + ", " + state);
        q.setOnClickListener(new View.OnClickListener() { public void onClick(final View v) {
            v.setAlpha(0.45f);                                       // asked: the radio takes a moment, the mark shows it is working
            v.postDelayed(new Runnable() { public void run() { v.setAlpha(1f); } }, 3500);
            Wont.note(c, "switch", label);
            l.onClick(v);
        } });
        quick.addView(q);
    }

    /** the switch just added is one you would not leave on by mistake: "more" says so while it is folded away */
    void odd(boolean on, String name) { if (on) quick.getChildAt(quick.getChildCount() - 1).setTag(name); }

    // ---- replies in the panel: a box with the keyboard, and suggestions for this message, sent as they stand
    String replyKey, replyDraft = "", sentKey; long sentAt;
    String shadeFilter = "", firstItem;

    /** "reply" and the suggestions, among what can be done about a notification */
    void replyWords(final int i, LinearLayout chips) {
        final String key = Link.nKey[i];
        if (key.equals(sentKey) && android.os.SystemClock.uptimeMillis() - sentAt < 4000) {
            chips.addView(chip("sent", Metro.GREEN, new Runnable() { public void run() { } }));
            return;
        }
        String[] sug = Moments.replies(c, sp, i, null);
        boolean typing = key.equals(replyKey), draft = !typing && ShadeExtras.hasDraft(key);
        chips.addView(chip(typing ? "close" : draft ? "draft" : "reply", draft ? HomeData.ORANGE : Metro.ACCENT, new Runnable() { public void run() {
            replyKey = key.equals(replyKey) ? null : key;
            String saved = ShadeExtras.getDraft(key), hr = !saved.isEmpty() ? saved : Life.homeReply(c, i < Link.nText.length ? Link.nText[i] : null);
            replyDraft = hr == null ? "" : hr;
            fill();
        } }));
        for (final String t : sug) chips.addView(chip("\u201c" + t + "\u201d", FG, new Runnable() { public void run() { send(key, t); } }));   // sent as it stands
    }

    /** the box to type a reply in */
    View replyBox(int i) {
        final String key = Link.nKey[i];
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(6), 0, px(2));
        final android.widget.EditText e = new android.widget.EditText(c);
        e.setTypeface(mono); e.setTextColor(Metro.TEXT); e.setHintTextColor(DIM);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        e.setHint("reply to " + (i < Link.nTitle.length ? Link.nTitle[i] : ""));
        e.setText(replyDraft); e.setSelection(e.length());
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        e.setMaxLines(4);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        e.setBackground(new Motion.Rule(Metro.ACCENT, Math.max(1, px(1))));
        e.setPadding(0, px(8), 0, px(8));
        e.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int n) { }
            public void onTextChanged(CharSequence s, int a, int b, int n) { }
            public void afterTextChanged(android.text.Editable s) { replyDraft = s.toString(); ShadeExtras.saveDraft(key, replyDraft); }
        });
        r.addView(e, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView go = chip("send", new Runnable() { public void run() { } });
        go.setPadding(px(14), 0, 0, 0);
        final Runnable sendIt = new Runnable() { public void run() {
            String t = e.getText().toString().trim();
            if (t.isEmpty()) return;
            ((android.view.inputmethod.InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(e.getWindowToken(), 0);
            send(key, t);
        } };
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { sendIt.run(); } });
        e.setOnEditorActionListener(new TextView.OnEditorActionListener() { public boolean onEditorAction(TextView v, int id, android.view.KeyEvent ev) { sendIt.run(); return true; } });
        r.addView(go);
        TextView later = chip("later", new Runnable() { public void run() { } });
        later.setPadding(px(14), 0, 0, 0);
        later.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String t = e.getText().toString().trim();
            if (!t.isEmpty()) SendLater.of(c, key, t, new Runnable() { public void run() { ShadeExtras.clearDraft(key); replyKey = null; replyDraft = ""; fill(); } });
        } });
        r.addView(later);
        e.post(new Runnable() { public void run() {
            e.requestFocus();
            ((android.view.inputmethod.InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(e, 0);
        } });
        return r;
    }

    void send(String key, String text) {
        Link.reply(c, key, text);
        MetroFx.pattern(c, MetroFx.SENT);
        sentKey = key; sentAt = android.os.SystemClock.uptimeMillis();
        ShadeExtras.clearDraft(key);
        replyKey = null; replyDraft = "";
        fill();
        view.postDelayed(refill, 4200);                            // "sent" goes, the suggestions for the next message come
    }

    /** a long press on the switch just added opens Android's own page for it */
    void hold(final String action) {
        if (quick.getChildCount() == 0) return;
        quick.getChildAt(quick.getChildCount() - 1).setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
            v.performHapticFeedback(0);
            panelIntent(action).onClick(v);
            return true;
        } });
    }

    /** the Wi-Fi radio is on (connected or not) */
    boolean wifiEnabled() {
        try {
            android.net.wifi.WifiManager w = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            return w != null ? w.isWifiEnabled() : Tracker.onWifi(c);
        }
        catch (Throwable t) { return Tracker.onWifi(c); }
    }

    /** a shell command through Shizuku, then the switches again */
    View.OnClickListener shell(final String cmd) {
        return new View.OnClickListener() { public void onClick(View v) {
            // radios take a second or more to settle
            Priv.runAsync(cmd, new Runnable() {
                public void run() { view.postDelayed(refill, 600); view.postDelayed(refill, 1600); view.postDelayed(refill, 3200); }
            });
        } };
    }

    /** an action of the pull-down service after the panel has closed: -1 the app switcher, else a global action */
    View.OnClickListener global(final int action) {
        return new View.OnClickListener() { public void onClick(View v) {
            final ShadeService s = ShadeService.instance;
            if (s == null) { Metro.toast(c, "Needs the TN-HUD pull-down service (HUD settings \u203a Permissions)"); return; }
            host.closeShade();
            v.postDelayed(new Runnable() { public void run() { if (action < 0) s.showSwitcher(); else s.performGlobalAction(action); } }, 450);
        } };
    }

    final Runnable refill = new Runnable() { public void run() { fill(); } };
    void refillSoon() { view.removeCallbacks(refill); view.postDelayed(refill, 300); }

    void fill() {
        status();
        if (sysBody != null) {                                       // the readouts: unfolded when asked for, else one line
            sysUnfold(sysWanted || sp.getBoolean(overApp ? "sysFoldApp" : "sysFoldHome", false)); sysWanted = false;   // the fold you left on this surface comes back
            HudRenderer.Data d0 = HudBus.data;
            String mode = ModeEngine.active(c), says = d0 == null ? "" : HomeClean.phone(d0.ramPct, d0.total > 0 ? d0.free / (float) d0.total : 1, d0.net);
            boolean quiet = says.isEmpty();
            if (mode != null && !mode.isEmpty()) says = mode.toLowerCase(Locale.getDefault()) + (quiet ? "" : " \u00b7 " + says);
            sysLine.setText(says.isEmpty() ? "all quiet" : says);
            sysLine.setTextColor(!quiet ? HomeData.ORANGE : says.isEmpty() ? DIM : SubAppChrome.nightTint(c, ModeEngine.colorOf(mode)));
        }
        fillBrightness();
        quick.removeAllViews();
        // Wi-Fi and Bluetooth switch directly with Shizuku (svc as shell); without it, or on a long press, Android's own page
        final boolean wifi = wifiEnabled(), bt = btOn(), sh = Priv.ready();
        st = !wifi ? "off" : Devices.wifiNow != null ? Devices.wifiNow.replace("\"", "") : "no network";
        square("wifi", wifi, sh ? shell("svc wifi " + (wifi ? "disable" : "enable")) : panelIntent("android.settings.panel.action.WIFI"));
        quick.getChildAt(quick.getChildCount() - 1).setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { WifiSheet.show(c); return true; } });
        square("bt", bt, sh ? shell("svc bluetooth " + (bt ? "disable" : "enable")) : panelIntent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
        quick.getChildAt(quick.getChildCount() - 1).setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { BtSheet.show(c); return true; } });
        final boolean dndOn = Link.live() && Link.dnd > 1;
        square("dnd", dndOn, new View.OnClickListener() { public void onClick(View v) {
            if (Link.live()) { Link.send(c, "dnd", null, dndOn ? 1 : 2); refillSoon(); }
            else Metro.toast(c, "DND needs TN-HUD Link with notification access");
        } });
        quick.getChildAt(quick.getChildCount() - 1).setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { QuietSheet.show(c); return true; } });
        // ringer: sound -> vibrate -> silent (silent needs Do Not Disturb access, as Android asks)
        final android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        final int rm = am == null ? 2 : am.getRingerMode();
        st = "ringer";
        square(rm == 2 ? "sound" : rm == 1 ? "vibrate" : "silent", rm != 2, new View.OnClickListener() { public void onClick(View v) {
            int next = rm == 2 ? 1 : rm == 1 ? 0 : 2;
            try { am.setRingerMode(next); }
            catch (SecurityException e) {
                Metro.toast(c, "Silent needs Do Not Disturb access for TN-HUD");
                try {
                    c.startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    host.closeShade();
                } catch (Throwable ignored) { }
            }
            refillSoon();
        } });
        quick.getChildAt(quick.getChildCount() - 1).setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { QuietSheet.show(c); return true; } });
        square("torch", Toggles.torchOn, new View.OnClickListener() { public void onClick(View v) { Toggles.torch(c); refillSoon(); } });
        quick.getChildAt(quick.getChildCount() - 1).setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { TorchSheet.show(c); return true; } });
        final boolean rot = Toggles.autoRotate(c);
        square("rotate", rot, new View.OnClickListener() { public void onClick(View v) {
            if (Toggles.canWrite(c)) { Toggles.setAutoRotate(c, !rot); refillSoon(); }
            else if (Priv.ready()) shell("settings put system accelerometer_rotation " + (rot ? 0 : 1)).onClick(v);
            else try {
                c.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + c.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                host.closeShade();
            } catch (Throwable ignored) { }
        } });
        final boolean saver = Toggles.saver(c);
        square("saver", saver, new View.OnClickListener() { public void onClick(View v) {
            if (Toggles.canSecure(c) && Toggles.setSaver(c, !saver)) refillSoon();
            else if (Priv.ready()) shell("cmd power set-mode " + (saver ? 0 : 1)).onClick(v);
            else panelIntent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS).onClick(v);
        } });
        hold(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS);
        odd(saver, "saver");
        final boolean loc = Toggles.location(c);
        square("location", loc, new View.OnClickListener() { public void onClick(View v) {
            if (Toggles.canSecure(c) && Toggles.setLocation(c, !loc)) refillSoon();
            else if (Priv.ready()) shell("cmd location set-location-enabled " + !loc).onClick(v);
            else panelIntent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS).onClick(v);
        } });
        hold(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS);
        // with Shizuku these switch directly (svc / cmd as shell); without, they open Android's own panel
        final boolean data = android.provider.Settings.Global.getInt(c.getContentResolver(), "mobile_data", 1) == 1;
        square("data", data, Priv.ready() ? shell("svc data " + (data ? "disable" : "enable")) : panelIntent("android.settings.panel.action.INTERNET_CONNECTIVITY"));
        hold("android.settings.DATA_USAGE_SETTINGS");
        // Private DNS (an ad and tracker filter such as AdGuard DNS): off, or back to the hostname set before
        final String dnsHost = android.provider.Settings.Global.getString(c.getContentResolver(), "private_dns_specifier");
        final boolean dns = "hostname".equals(android.provider.Settings.Global.getString(c.getContentResolver(), "private_dns_mode"));
        if (dnsHost != null && !dnsHost.isEmpty()) {
            st = dns ? dnsHost.replaceFirst("^dns\\.", "").replaceFirst("\\..*$", "") : "off";
            square("dns", dns, new View.OnClickListener() { public void onClick(View v) {
                String to = dns ? "off" : "hostname";
                if (Toggles.canSecure(c)) { android.provider.Settings.Global.putString(c.getContentResolver(), "private_dns_mode", to); refillSoon(); }
                else if (Priv.ready()) shell("settings put global private_dns_mode " + to).onClick(v);
                else panelIntent(android.provider.Settings.ACTION_WIRELESS_SETTINGS).onClick(v);
            } });
        }
        final boolean plane = android.provider.Settings.Global.getInt(c.getContentResolver(), "airplane_mode_on", 0) == 1;
        square("airplane", plane, Priv.ready() ? shell("cmd connectivity airplane-mode " + (plane ? "disable" : "enable")) : panelIntent(android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS));
        odd(plane, "airplane");
        st = "opens its settings";
        square("hotspot", false, new View.OnClickListener() { public void onClick(View v) {
            try { c.startActivity(new Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); host.closeShade(); }
            catch (Throwable t) { panelIntent(android.provider.Settings.ACTION_WIRELESS_SETTINGS).onClick(v); }
        } });
        boolean nfc0 = false;
        try { android.nfc.NfcAdapter na = android.nfc.NfcAdapter.getDefaultAdapter(c); nfc0 = na != null && na.isEnabled(); } catch (Throwable ignored) { }
        final boolean nfc = nfc0;
        square("nfc", nfc, Priv.ready() ? shell("svc nfc " + (nfc ? "disable" : "enable")) : panelIntent("android.settings.NFC_SETTINGS"));
        hold("android.settings.NFC_SETTINGS");
        final int red = sp.getInt("redMode", 0);
        square("red", red != 0, red != 0 ? RED : DIM, new View.OnClickListener() { public void onClick(View v) {
            if (red != 0) sp.edit().putInt("redModeLast", red).putInt("redMode", 0).apply();     // off; remembers the mode
            else sp.edit().putInt("redMode", sp.getInt("redModeLast", 3)).apply();               // back on (first time: always)
            fill();
        } });
        odd(red != 0, "red");
        st = "runs"; square("switcher", false, global(-1));
        st = "runs"; square("capture", false, global(9));      // GLOBAL_ACTION_TAKE_SCREENSHOT (the panel closes first)
        st = "runs"; square("lock", false, global(8));            // GLOBAL_ACTION_LOCK_SCREEN
        st = "opens"; square("qr", false, new View.OnClickListener() { public void onClick(View v) { QrWallet.show(c); } });
        leads();
        moreSays();
        firstItem = null;
        if (openItem != null && !openItem.isEmpty() && !java.util.Arrays.asList(Link.nKey).contains(openItem)) openItem = null;   // the open one is gone: the next opens

        notes.removeAllViews();
        if (Link.mediaActive() && Link.mTitle != null && !Link.mTitle.isEmpty()) {
            LinearLayout body = row(notes, "playing", 0, Metro.ACCENT, true);
            body.addView(line(Link.mTitle, 15, FG, 1));
            if (Link.mArtist != null && !Link.mArtist.isEmpty()) body.addView(line(Link.mArtist, 12, DIM, 1));
            if (Link.mDur > 0) {
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(34));
                plp.topMargin = px(6);
                body.addView(new Track(c), plp);
            }
            LinearLayout mr = new LinearLayout(c);
            mr.addView(chip(Link.mState == 3 ? "pause" : "play", new Runnable() { public void run() { Link.send(c, "media", "toggle", 0); refillSoon(); } }));
            mr.addView(chip("next", new Runnable() { public void run() { Link.send(c, "media", "next", 0); } }));
            mr.addView(chip("back", new Runnable() { public void run() { Link.send(c, "media", "prev", 0); } }));
            mr.addView(chip("speaker", new Runnable() { public void run() { MediaOut.show(c); } }));
            body.addView(mr);
        }
        if (!Link.installed(c) || !Link.live()) {
            nCount.setText("notifications"); nWords.removeAllViews();
            TextView m = tv(!Link.installed(c) ? "Install TN-HUD Link to see notifications here. It holds notification access so this app doesn't have to (HUD settings \u203a Permissions)."
                    : "TN-HUD Link is installed but has no notification access, or hasn't reported yet.", 13, SUB);
            m.setLineSpacing(0, 1.2f);
            notes.addView(m);
            notes.addView(chip("open hud settings", new Runnable() { public void run() {
                host.closeShade();
                try { c.startActivity(new Intent(c, SetWallpaper.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
            } }));
            return;
        }
        int n = Link.nKey.length, nShown = n;
        for (int i = 0; i < n; i++) if (Link.isPlayerCard(i)) nShown--;      // the player above is that card
        nCount.setText(nShown == 0 ? "no notifications" : nShown == 1 ? "1 notification" : nShown + " notifications");
        nWords.removeAllViews();
        if (nShown == 0) return;
        if (nShown >= 2) headWord("digest", DIM, new Runnable() { public void run() {
            host.closeShade();
            try { c.startActivity(AskAct.open(c, "text", "digest notifications").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
        } });
        if (nShown >= 8 || !shadeFilter.isEmpty()) headWord(shadeFilter.isEmpty() ? "filter" : "\u00d7 " + shadeFilter, shadeFilter.isEmpty() ? DIM : Metro.ACCENT, new Runnable() { public void run() {
            if (!shadeFilter.isEmpty()) { shadeFilter = ""; fill(); return; }
            final android.widget.EditText et = new android.widget.EditText(c);
            et.setHint("app, sender, or word\u2026"); et.setTextColor(Metro.TEXT); et.setHintTextColor(Metro.DIM);
            et.setTypeface(mono); et.setTextSize(14); et.setSingleLine(true); et.setBackground(null);
            et.setPadding(px(14), px(8), px(14), px(8));
            new Glass(c, true, null).sheet("Filter notifications", et, new String[]{"Cancel", "Filter"}, new Glass.Pick() {
                public void on(int w0) { if (w0 == 1) { shadeFilter = et.getText().toString().trim(); fill(); } }
            }).show();
        } });
        if (shadeFilter.isEmpty()) headWord("clear", DIM, new Runnable() { public void run() { Link.send(c, "clear", null, 0); } });
        else headWord("clear these", DIM, new Runnable() { public void run() {
            String fq = shadeFilter.toLowerCase(Locale.getDefault());
            ArrayList<String> keys = new ArrayList<String>();
            for (int i = 0; i < Link.nKey.length; i++) {
                if (i < Link.nClear.length && !Link.nClear[i]) continue;
                String hay = (Moments.str(Link.nApp, i) + " " + Moments.str(Link.nTitle, i) + " " + Moments.str(Link.nText, i)).toLowerCase(Locale.getDefault());
                if (hay.contains(fq)) keys.add(Link.nKey[i]);
            }
            for (String k : keys) Link.send(c, "dismiss", k, 0);
            shadeFilter = "";
            Metro.toast(c, "Cleared " + keys.size() + " matching");
            fill();
        } });
        if (QuietDigest.ready(c)) {
            int[] qc = QuietDigest.counts(c);
            StringBuilder qsb = new StringBuilder();
            if (qc[0] > 0) qsb.append(qc[0]).append(" vip");
            if (qc[1] > 0) qsb.append(qsb.length() > 0 ? " \u00b7 " : "").append(qc[1]).append(qc[1] == 1 ? " chat" : " chats");
            if (qc[2] > 0) qsb.append(qsb.length() > 0 ? " \u00b7 " : "").append(qc[2]).append(" other");
            LinearLayout body = row(notes, "quiet", 0, Metro.ACCENT, false);
            body.addView(line("while quiet " + QuietDigest.minutes(c) + " min", 15, FG, 1));
            if (qsb.length() > 0) body.addView(line(qsb.toString(), 12, DIM, 1));
            LinearLayout qbtns = new LinearLayout(c);
            if (qc[1] + qc[2] > 0) qbtns.addView(chip("clear all but vip", new Runnable() { public void run() {
                int cleared = QuietDigest.clearNonVip(c);
                Metro.toast(c, "Cleared " + cleared + " non-VIP notifications");
                fill();
            } }));
            qbtns.addView(chip("dismiss", new Runnable() { public void run() { QuietDigest.dismiss(c); fill(); } }));
            body.addView(qbtns);
        }
        LinkedHashMap<String, ArrayList<Integer>> groups = new LinkedHashMap<String, ArrayList<Integer>>();   // newest app first
        final ArrayList<Integer> noise = new ArrayList<Integer>();   // likely noise (its words): folded at the bottom
        // a person writing in two apps (WhatsApp and SMS, say) is one thread: conversations are grouped by who, across apps
        HashMap<String, java.util.HashSet<String>> personApps = new HashMap<String, java.util.HashSet<String>>();
        boolean byPerson = sp.getBoolean("shPerson", true);
        if (byPerson) for (int i = 0; i < n; i++) {
            String who = person(i);
            if (who == null) continue;
            java.util.HashSet<String> s = personApps.get(who);
            if (s == null) { s = new java.util.HashSet<String>(); personApps.put(who, s); }
            s.add(i < Link.nPkg.length ? Link.nPkg[i] : "");
        }
        for (int i = 0; i < n; i++) {
            if (!shadeFilter.isEmpty()) {
                String hay = (Moments.str(Link.nApp, i) + " " + Moments.str(Link.nTitle, i) + " " + Moments.str(Link.nText, i)).toLowerCase(Locale.getDefault());
                if (!hay.contains(shadeFilter.toLowerCase(Locale.getDefault()))) continue;
            }
            if (Link.isPlayerCard(i)) continue;
            if (Habits.noise(c, i)) { noise.add(i); continue; }
            String p = i < Link.nPkg.length ? Link.nPkg[i] : "";
            String who = byPerson ? person(i) : null;
            if (who != null && personApps.get(who).size() >= 2) p = "\u0001" + who;
            ArrayList<Integer> g = groups.get(p);
            if (g == null) { g = new ArrayList<Integer>(); groups.put(p, g); }
            g.add(i);
        }
        ArrayList<Map.Entry<String, ArrayList<Integer>>> order = new ArrayList<Map.Entry<String, ArrayList<Integer>>>(groups.entrySet());
        if (sp.getBoolean("lnNoteLearn", true)) {                   // apps you open first, the ones you swipe away last (stable: newest within a level)
            final HashMap<String, Float> pr = new HashMap<String, Float>();
            for (Map.Entry<String, ArrayList<Integer>> e : order) {
                int f0 = e.getValue().get(0);
                boolean vip = Vip.is(c, Moments.str(Link.nTitle, f0));
                pr.put(e.getKey(), vip ? 2f : e.getKey().startsWith("\u0001") ? 1f : Math.round(Learn.notePriority(c, e.getKey()) * 4) / 4f);
            }
            java.util.Collections.sort(order, new java.util.Comparator<Map.Entry<String, ArrayList<Integer>>>() {
                public int compare(Map.Entry<String, ArrayList<Integer>> a, Map.Entry<String, ArrayList<Integer>> b) {
                    return Float.compare(pr.get(b.getKey()), pr.get(a.getKey()));
                }
            });
        }
        for (Map.Entry<String, ArrayList<Integer>> e : order) {
            final String pkg = e.getKey();
            ArrayList<Integer> idx = e.getValue();
            int first = idx.get(0);
            String tKey = (first < Link.nPkg.length ? Link.nPkg[first] : "") + "|" + (first < Link.nTitle.length ? Link.nTitle[first] : "");
            if (Integrations.isThreadMuted(c, tKey)) continue;
            boolean thread = pkg.startsWith("\u0001");
            String app = thread ? Link.nTitle[first].replaceAll("\\s*\\(\\d+.*\\)\\s*$", "").trim()
                    : first < Link.nApp.length && Link.nApp[first].length() > 0 ? Link.nApp[first] : pkg;
            java.util.LinkedHashSet<String> via = new java.util.LinkedHashSet<String>();      // which apps the person wrote in
            if (thread) for (int i : idx) via.add(i < Link.nApp.length && Link.nApp[i].length() > 0 ? Link.nApp[i] : Link.nPkg[i]);
            boolean isVip = Vip.is(c, Moments.str(Link.nTitle, first));
            String name = app.toLowerCase(Locale.getDefault());
            int hue = isVip ? HomeData.ORANGE : MetroIcons.app(c, thread ? Link.nPkg[first] : pkg); LinearLayout body = null;
            if (thread) { body = row(notes, name, 0, hue, false); body.addView(line("in " + TextUtils.join(" and ", via), 11, DIM, 1)); name = ""; }
            if (idx.size() >= 4) {
                final ArrayList<Integer> grpIdx = new ArrayList<Integer>(idx);
                final String grpName = app;
                TextView sumChip = chip("summarise " + idx.size(), new Runnable() { public void run() {
                    StringBuilder sb = new StringBuilder("Summarise these " + grpIdx.size() + " notifications from " + grpName + ":\n");
                    for (int gi : grpIdx) sb.append("- ").append(Moments.str(Link.nTitle, gi)).append(": ").append(Moments.str(Link.nText, gi)).append('\n');
                    final String bundle = sb.toString();
                    host.closeShade();
                    if (Ask.on(c)) UnlockAct.run(c, new Runnable() { public void run() { c.startActivity(AskAct.open(c, "explain", bundle)); } });
                    else Metro.toast(c, Integrations.sendToAi(c, Integrations.PKG_CLAUDE, "Claude", bundle));
                } });
                sumChip.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
                    StringBuilder sb = new StringBuilder("Summarise these " + grpIdx.size() + " notifications from " + grpName + ":\n");
                    for (int gi : grpIdx) sb.append("- ").append(Moments.str(Link.nTitle, gi)).append(": ").append(Moments.str(Link.nText, gi)).append('\n');
                    final String bundle = sb.toString();
                    new Glass(c, true, null).list("Summarise with", grpName, new String[]{"Claude", "Gemini"}, -1, new Glass.Pick() { public void on(int w) {
                        host.closeShade();
                        Metro.toast(c, w == 0 ? Integrations.sendToAi(c, Integrations.PKG_CLAUDE, "Claude", bundle) : Integrations.sendToAi(c, Integrations.PKG_GEMINI, "Gemini", bundle));
                    } }).show();
                    return true;
                } });
                body = row(notes, name, 0, hue, false); name = ""; body.addView(sumChip);
            }
            int shown = expanded.contains(pkg) ? idx.size() : Math.min(3, idx.size());
            for (int k = 0; k < shown; k++) {
                int i = idx.get(k);
                boolean op = opens(i);
                body = row(notes, k == 0 ? name : "", i < Link.nWhen.length ? Link.nWhen[i] : 0, hue, op);
                body.addView(item(i, op));
            }
            if (shown < idx.size()) body.addView(chip(idx.size() - shown + " more", DIM, new Runnable() { public void run() { expanded.add(pkg); fill(); } }));
        }
        if (!noise.isEmpty()) {
            final boolean open = expanded.contains("\u0000noise");
            notes.addView(chip(noise.size() + " likely noise", open ? Metro.ACCENT : DIM, new Runnable() {
                public void run() { if (open) expanded.remove("\u0000noise"); else expanded.add("\u0000noise"); fill(); }
            }));
            if (open) for (int i : noise) {
                boolean op = opens(i);
                row(notes, i < Link.nApp.length ? Link.nApp[i].toLowerCase(Locale.getDefault()) : "", i < Link.nWhen.length ? Link.nWhen[i] : 0, DIM, op).addView(item(i, op));
            }
        }
    }

    void headWord(String s, int col, Runnable r) {
        TextView t = word(s, col, r);
        t.setPadding(px(18), 0, 0, 0);
        nWords.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(40)));
    }

    /** a row on the thread: the key and when it came in the first column, the rest beside it; returns the rest, to be filled */
    LinearLayout row(LinearLayout to, String key, long at, int col, boolean open) {
        LinearLayout r = new LinearLayout(c), body = new LinearLayout(c), left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL); left.setPadding(0, px(3), px(10), 0);
        if (!key.isEmpty()) left.addView(line(key, 12, col, 2));
        if (at > 0) { TextView w = tv(came(at), 12, SUB); w.setFontFeatureSettings("tnum"); w.setContentDescription("came " + came(at)); left.addView(w); }
        r.addView(left, new LinearLayout.LayoutParams(px(KEY), ViewGroup.LayoutParams.WRAP_CONTENT));
        body.setOrientation(LinearLayout.VERTICAL);
        r.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.setTag(new float[]{at > 0 ? DayThread.hour(at) : -1, open ? 1 : 0});
        to.addView(r, lp(12));
        return body;
    }

    /** the time, with the day when it wasn't today */
    static String came(long at) { return at >= HomeData.dayStart() ? Day.hm(at) : new java.text.SimpleDateFormat("EEE HH:mm", Locale.UK).format(new java.util.Date(at)); }

    /** this one is shown open: the first, unless you chose another; one you are answering */
    boolean opens(int i) {
        String k = i < Link.nKey.length ? Link.nKey[i] : ""; if (firstItem == null) firstItem = k;
        return k.equals(openItem == null ? firstItem : openItem) || k.equals(replyKey) || k.equals(sentKey) && android.os.SystemClock.uptimeMillis() - sentAt < 4000;
    }

    TextView line(String s, float sp_, int col, int most) {
        TextView t = tv(s, sp_, col);
        if (most == 1) { t.setSingleLine(true); Metro.shrinkable(t); } else t.setMaxLines(most);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** the track as the home draws it: one line, bright as far as it has played; a finger on it seeks */
    static final class Track extends View {
        private final Reach line = new Reach(); private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); private final float dp;
        Track(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setContentDescription("how far the track is"); }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float at = Link.mDur > 0 ? Math.max(0, Math.min(1, Stage.position() / (float) Link.mDur)) : 0; byte[] w = SongWave.now(getContext()); int col = Stage.trackCol(getContext());
            if (w != null) { SongWave.draw(c, p, w, 0, getHeight() / 2f, getWidth(), Math.min(getHeight(), 24 * dp), at, col, dp); if (Link.mState == 3) postInvalidateDelayed(1000); }
            else if (line.draw(c, p, getWidth(), getHeight() / 2f, at, col, Motion.on(getContext()), dp, Motion.now())) postInvalidateDelayed(16);
            else if (Link.mState == 3) postInvalidateDelayed(1000);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
            if (e.getActionMasked() == MotionEvent.ACTION_UP) { MetroFx.both(this, MetroFx.TICK); Stage.seek(getContext(), e.getX() / Math.max(1, getWidth())); }
            return true;
        }
    }

    /** who a conversation notification is from (its title, lower case, without "(3 messages)"), or null when it isn't one */
    String person(int i) {
        boolean conv = (i < Link.nConv.length && Link.nConv[i]) || (i < Link.nReply.length && Link.nReply[i]);
        if (!conv || i >= Link.nTitle.length || Link.nTitle[i] == null) return null;
        String t = Link.nTitle[i].replaceAll("\\s*\\(\\d+.*\\)\\s*$", "").trim().toLowerCase(Locale.getDefault());
        return t.length() < 2 ? null : t;
    }

    /** the swipe's meaning over a card being dragged: right-aligned, on black at its middle */
    static final class SwipeHint extends android.graphics.drawable.Drawable {
        final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        String text; int col;
        SwipeHint(Typeface tf, float size) { p.setTypeface(tf); p.setTextSize(size); p.setTextAlign(android.graphics.Paint.Align.RIGHT); }
        void set(String t, int c) { if (t == null ? text == null : t.equals(text) && c == col) return; text = t; col = c; invalidateSelf(); }
        @Override public void draw(android.graphics.Canvas c) {
            if (text == null) return;
            android.graphics.Rect b = getBounds();
            float w = p.measureText(text), pad = p.getTextSize() * 0.6f, y = b.exactCenterY() + p.getTextSize() * 0.35f, x = b.right - pad;
            p.setColor(0xE0000000);
            c.drawRect(x - w - pad, y - p.getTextSize() - pad * 0.5f, b.right, y + pad * 0.8f, p);
            p.setColor(col);
            c.drawText(text, x, y, p);
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** true when the model's gig line only repeats the notification ("termux: termux", "android: wireless debugging
     *  connected" over a card titled so): without its "app:" lead, its words are all in the title and text */
    static boolean echoes(String gl, int i) {
        String body = ((i < Link.nTitle.length ? Link.nTitle[i] : "") + " " + (i < Link.nText.length ? Link.nText[i] : "") + " "
                + (i < Link.nPkg.length ? Link.nPkg[i] : "")).toLowerCase(Locale.ROOT);
        String g = gl.replaceFirst("^[^:]{1,24}:\\s*", "").replace("\u2026", "").toLowerCase(Locale.ROOT);
        for (String w : g.split("[^\\p{L}\\p{N}]+")) if (w.length() > 2 && !body.contains(w)) return false;
        return true;
    }

    /** an open notification hangs off the thread by one leaf, from under its app and time to the first thing below its text: an earlier message, or what can be done (DayThread.Tree) */
    private void hang(DayThread.Marks m, ViewGroup r, float hour) {
        if (r.getChildCount() < 2 || !(r.getChildAt(1) instanceof ViewGroup)) return;
        ViewGroup body = (ViewGroup) r.getChildAt(1);
        float from = r.getTop() + r.getChildAt(0).getTop() + ((ViewGroup) r.getChildAt(0)).getChildAt(((ViewGroup) r.getChildAt(0)).getChildCount() - 1).getBottom();
        DayThread.Tree t = new DayThread.Tree(from, (Threaded.ROOM + Threaded.LANE) * dp, notes.getPaddingLeft() + body.getLeft() - 8 * dp, hour < 0 ? Stage.trackCol(c) : DayThread.ink(hour));
        for (int q = 0; q < body.getChildCount() && t.at.isEmpty(); q++) if (body.getChildAt(q) instanceof ViewGroup) {
            ViewGroup it = (ViewGroup) body.getChildAt(q);
            for (int k = 1; k < it.getChildCount() && t.at.isEmpty(); k++) {
                View x = it.getChildAt(k);
                float y = r.getTop() + body.getTop() + it.getTop() + (x.getTop() + x.getBottom()) / 2f;
                if (x.getHeight() > 0 && y > from + 16 * dp) t.at.add(y);
            }
        }
        if (!t.at.isEmpty()) { t.from = Math.max(from + 3 * dp, t.at.get(0) - 20 * dp); m.trees.add(t); }
    }

    /** one notification: its title, a line of its text; open, all of it and what can be done about it. A tap opens
     *  it in its app, a sideways swipe dismisses, a hold brings more */
    View item(final int i, final boolean open) {
        final LinearLayout item = new LinearLayout(c);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setBackgroundColor(0xFF000000);
        item.setPadding(0, 0, 0, px(8));
        final String iKey = i < Link.nKey.length ? Link.nKey[i] : "";
        String nPkg = i < Link.nPkg.length && Link.nPkg[i] != null ? Link.nPkg[i] : "";
        String nTi = i < Link.nTitle.length && Link.nTitle[i] != null ? Link.nTitle[i] : "";
        String nTx = i < Link.nText.length && Link.nText[i] != null ? Link.nText[i] : "";
        final boolean fixer = sp.getBoolean("msFixer", true);
        LinearLayout hd = new LinearLayout(c);
        hd.addView(line(nTi.isEmpty() ? nTx : nTi, 15, FG, open ? 3 : 1), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView when = tv(open ? "less" : "more", 11, open ? Metro.ACCENT : DIM);
        when.setGravity(Gravity.END); when.setPadding(px(16), px(4), 0, 0);
        when.setContentDescription((open ? "fold, " : "open here, ") + nTi);
        when.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                MetroFx.both(v, MetroFx.TICK);
                openItem = open ? "" : iKey;
                if (open && iKey.equals(replyKey)) replyKey = null;
                fill();
            }
        });
        item.addView(hd);
        hd.addView(when);
        when.addOnLayoutChangeListener(new View.OnLayoutChangeListener() { public void onLayoutChange(View v, int l, int t, int rt, int b, int a0, int a1, int a2, int a3) {   // a finger's height for it, over the text below
            item.setTouchDelegate(new android.view.TouchDelegate(new android.graphics.Rect(Math.min(l, rt - px(56)), 0, rt, px(44)), v));
        } });
        if (open && i < Link.nThread.length && Link.nThread[i].length > 1) for (int k = 0; k < Link.nThread[i].length - 1; k++) {   // the conversation so far, dim, before the newest message
            String m = Link.nThread[i][k]; int s0 = m.indexOf('\u0001');
            item.addView(line((s0 > 0 ? m.substring(0, s0) + ": " : "") + (s0 >= 0 ? m.substring(s0 + 1) : m), 12, DIM, 2));
        }
        if (!nTx.isEmpty() && !nTi.isEmpty()) item.addView(line(nTx, 13, open ? SUB : DIM, open ? 6 : 1));
        String gl = open && fixer ? Mind.gig(c, i) : null;           // the on-device model's line for it, when it says more than the notification
        if (gl != null && !echoes(gl, i)) item.addView(line(gl, 12, DIM, 2));
        final Mind.Info mi = Mind.of(i);                           // what the on-device model made of it: English, a plan
        if (mi != null && mi.english != null) item.addView(line("en: " + mi.english, 13, Metro.ACCENT, open ? 6 : 2));
        if (mi != null && mi.plan != null) item.addView(chip(Mind.planLabel(mi), new Runnable() { public void run() { Mind.addPlan(c, mi); } }));
        if (HudFrame.isMissedCall(nPkg, nTi, nTx)) {
            LinearLayout mcr = new LinearLayout(c);
            final String whoCall = nTi;
            mcr.addView(chip("call back", new Runnable() { public void run() {
                host.closeShade();
                try { c.startActivity(new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + Integrations.cleanPhone(whoCall))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Throwable ignored) { }
            } }));
            mcr.addView(chip("text back", new Runnable() { public void run() {
                host.closeShade();
                Metro.toast(c, Integrations.write(c, whoCall, "I'll call you right back."));
            } }));
            item.addView(mcr);
        }
        final String otp = OtpHelper.extract(i < Link.nTitle.length ? Link.nTitle[i] : "", i < Link.nText.length ? Link.nText[i] : "");
        if (otp != null) {
            LinearLayout or = new LinearLayout(c);
            or.addView(chip("copy " + otp, new Runnable() { public void run() { OtpHelper.copySensitive(c, otp); } }));
            item.addView(or);
        }
        final String[] extLink = LinkExtract.find(i < Link.nTitle.length ? Link.nTitle[i] : "", i < Link.nText.length ? Link.nText[i] : "");
        if (extLink != null) {
            LinearLayout lr = new LinearLayout(c);
            lr.addView(chip(extLink[0].toLowerCase(Locale.ROOT), new Runnable() { public void run() {
                host.closeShade();
                try { c.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(extLink[1])).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Throwable ignored) { }
            } }));
            item.addView(lr);
        }
        final Object[] qd = i < Link.nText.length ? Quadrate.find(c, (i < Link.nTitle.length ? Link.nTitle[i] : "") + "\n" + Link.nText[i]) : null;
        if (qd != null) {                                          // a Mannheim Quadrate address: the map, or buzz guidance there
            LinearLayout qr = new LinearLayout(c);
            qr.addView(chip(qd[0] + " map", new Runnable() { public void run() {
                try { c.startActivity(Quadrate.mapIntent(qd).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable e) { Metro.toast(c, "No maps app"); } } }));
            TextView bz = chip("buzz me there", new Runnable() { public void run() { Buzz.start(c, (Double) qd[1], (Double) qd[2], (String) qd[0]); Metro.toast(c, "Buzzing you to " + qd[0]); } });
            qr.addView(bz);
            item.addView(qr);
        }
        LinearLayout acts = new LinearLayout(c);
        boolean replies = open && i < Link.nReply.length && Link.nReply[i];
        if (replies) replyWords(i, acts);
        if (open && i < Link.nActT.length && Link.nActT[i].length > 0) {     // the app's own buttons: pause the VPN, close incognito tabs, mark as read
            for (int k = 0; k < Link.nActT[i].length; k++) {
                final PendingIntent api = k < Link.nActI[i].length ? Link.nActI[i][k] : null;
                if (api == null) continue;
                final boolean read = markRead(Link.nActT[i][k]);
                final String rkey = i < Link.nKey.length ? Link.nKey[i] : null;
                acts.addView(chip(Link.nActT[i][k], new Runnable() { public void run() {
                    boolean act = false;
                    if (android.os.Build.VERSION.SDK_INT >= 31) act = api.isActivity();
                    try { Shade.sendPending(c, api); } catch (Throwable t) { Metro.toast(c, "That button no longer works"); }
                    // read: gone, as One UI does (some apps only update theirs)
                    if (read && rkey != null) view.postDelayed(new Runnable() {
                        public void run() { Link.send(c, "dismiss", rkey, 0); refillSoon(); }
                    }, 700);
                    if (act) host.closeShade(); else refillSoon();   // a screen of its own: the panel steps aside
                } }));
            }
        }
        if (open) acts.addView(chip("options", DIM, new Runnable() { public void run() { item.performLongClick(); } }));      // later, at a place, explain, quiet: what a hold brings
        if (acts.getChildCount() > 0) item.addView(slide(acts));
        if (replies && iKey.equals(replyKey)) item.addView(replyBox(i));
        // "open" or "dismiss" shows only while the row is dragged, drawn over it
        final SwipeHint hint = fixer ? new SwipeHint(mono, px(10)) : null;
        if (hint != null) item.setForeground(hint);
        item.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            PendingIntent pi = i < Link.nIntent.length ? Link.nIntent[i] : null;
            try {
                if (pi != null || Shade.clear(i)) Shade.open(c, Shade.pkg(i), Shade.clear(i), pi);
                else c.startActivity(c.getPackageManager().getLaunchIntentForPackage(Link.nPkg[i]).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                Learn.noteOpen(c, Link.nPkg[i], i < Link.nWhen.length ? Link.nWhen[i] : System.currentTimeMillis()); if (i < Link.nWhen.length) Pops.went(c, Link.nPkg[i], Link.nWhen[i], 1, 0);
                Habits.learnWords(c, Moments.str(Link.nTitle, i) + " " + Moments.str(Link.nText, i), true);
                if (i < Link.nClear.length && Link.nClear[i]) Link.send(c, "dismiss", Link.nKey[i], 0);
                host.closeShade();
            } catch (Throwable ignored) { }
        } });
        final boolean clearable = i < Link.nClear.length && Link.nClear[i];
        item.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {   // hold: later at a place, quiet or not
            if (item.getTag() != null) { item.removeView((View) item.getTag()); item.setTag(null); return true; }
            MetroFx.both(v, MetroFx.TICK);
            final String pk = i < Link.nPkg.length ? Link.nPkg[i] : "", key = i < Link.nKey.length ? Link.nKey[i] : null;
            LinearLayout row = new LinearLayout(c);
            ArrayList<String> places = new ArrayList<String>();
            for (String w : new String[]{"home", "work"}) if (Places.place(c, w) != null || Places.wifiOf(c, w) != null) places.add(w);
            for (String s0 : Spots.places(c)) if (!places.contains(s0) && !s0.equals("home") && !s0.equals("work")) places.add(s0);
            for (final Object[] tm : Later.times(java.util.Calendar.getInstance())) row.addView(chip(tm[0].toString(), new Runnable() { public void run() {   // reply later: snoozed till then
                if (Later.snooze(c, i, (Integer) tm[1])) Metro.toast(c, "Back at " + Day.hm(System.currentTimeMillis() + (Integer) tm[1] * 60000L));
                refillSoon();
            } }));
            for (final String pl : places) row.addView(chip("at " + pl, new Runnable() { public void run() {
                Later.add(c, pl, pk, i < Link.nApp.length ? Link.nApp[i] : "", Moments.str(Link.nTitle, i), Moments.str(Link.nText, i));
                if (clearable && key != null) Link.send(c, "dismiss", key, 0);
                Metro.toast(c, "Back when you arrive at " + pl);
                refillSoon();
            } }));
            final String all = Moments.str(Link.nText, i);
            if (!all.isEmpty()) {                                  // pressed and pulled: its text goes with the finger into the app under the panel
                final TextView dg = chip("drag out", new Runnable() { public void run() { Metro.toast(c, "Hold it and pull it into the app"); } });
                dg.setOnLongClickListener(new View.OnLongClickListener() {
                    public boolean onLongClick(View q) {
                        if (Takeout.start(q, all, Metro.ACCENT)) q.postDelayed(new Runnable() { public void run() { host.closeShade(); } }, 120);
                        return true;
                    }
                });
                row.addView(dg);
            }
            if (Ask.on(c)) row.addView(chip("explain", new Runnable() { public void run() {   // translate and explain it, on this phone
                final String txt = (Moments.str(Link.nTitle, i) + "\n" + Moments.str(Link.nText, i)).trim();
                host.closeShade();
                UnlockAct.run(c, new Runnable() { public void run() { c.startActivity(AskAct.open(c, "explain", txt)); } });
            } }));
            final String noteTxt = (Moments.str(Link.nTitle, i) + "\n" + Moments.str(Link.nText, i)).trim();
            if (!noteTxt.isEmpty()) {
                row.addView(chip("claude", new Runnable() { public void run() {
                    host.closeShade();
                    Metro.toast(c, Integrations.sendToAi(c, Integrations.PKG_CLAUDE, "Claude", noteTxt));
                } }));
                row.addView(chip("gemini", new Runnable() { public void run() {
                    host.closeShade();
                    Metro.toast(c, Integrations.sendToAi(c, Integrations.PKG_GEMINI, "Gemini", noteTxt));
                } }));
                if (Vault.on(c)) row.addView(chip("daily", new Runnable() { public void run() {
                    Metro.toast(c, Integrations.appendDaily(c, noteTxt));
                } }));
            }
            final String vipWho = Moments.str(Link.nTitle, i);
            if (!vipWho.isEmpty()) {
                final boolean wasVip = Vip.is(c, vipWho);
                row.addView(chip(wasVip ? "not vip" : "vip", new Runnable() { public void run() {
                    boolean nowV = Vip.toggle(c, vipWho);
                    Metro.toast(c, nowV ? "Pinned as VIP: " + vipWho : "Removed VIP: " + vipWho);
                    refillSoon();
                } }));
            }
            final String mKey = pk + "|" + Moments.str(Link.nTitle, i);
            if (!places.contains("home")) row.addView(chip("at home", new Runnable() { public void run() {
                PlaceSnooze.snooze(c, "Home", key, Moments.str(Link.nApp, i), Moments.str(Link.nTitle, i), Moments.str(Link.nText, i));
                Metro.toast(c, "Snoozed until you arrive at Home");
                refillSoon();
            } }));
            if (!places.contains("work")) row.addView(chip("at work", new Runnable() { public void run() {
                PlaceSnooze.snooze(c, "Work", key, Moments.str(Link.nApp, i), Moments.str(Link.nTitle, i), Moments.str(Link.nText, i));
                Metro.toast(c, "Snoozed until you arrive at Work");
                refillSoon();
            } }));
            row.addView(chip("mute 1h", new Runnable() { public void run() {
                Integrations.muteThread(c, mKey, 60 * 60000L);
                if (clearable && key != null) Link.send(c, "dismiss", key, 0);
                Metro.toast(c, "Muted thread for 1 hour");
                refillSoon();
            } }));
            if (!clearable && Priv.ready() && !pk.isEmpty() && !pk.equals(c.getPackageName()) && !pk.startsWith("com.android.") && !pk.equals("android") && pk.matches("[A-Za-z0-9_.]+"))   // stuck: an app's "ongoing" one left behind (F-Droid's finished repo update, a task that never ended)
                row.addView(chip("stop app", new Runnable() { public void run() {
                    Priv.runAsync("am force-stop " + pk, null);       // stopping the app takes its notifications with it; it starts normally next time
                    Metro.toast(c, "Stopped " + (i < Link.nApp.length ? Link.nApp[i] : pk) + ": its stuck notification is gone");
                    refillSoon();
                } }));
            if (!pk.isEmpty()) {
                final boolean sl = ShadeExtras.isSilentLog(c, pk);
                row.addView(chip(sl ? "sound again" : "silent", new Runnable() { public void run() {
                    boolean nowOn = ShadeExtras.toggleSilentLog(c, pk);
                    Metro.toast(c, nowOn ? "Silent-Log on: no buzz/pop-up, kept in shade & history" : "Silent-Log off for " + pk);
                    refillSoon();
                } }));
            }
            final boolean q = Learn.quietSender(c, pk);
            row.addView(chip(q ? "not quiet" : "quiet", new Runnable() { public void run() {
                Learn.setQuiet(c, pk, !q);
                Metro.toast(c, q ? "This app's notifications arrive as usual again" : "This app's notifications arrive quietly: no pop-up, in the lock digest");
                refillSoon();
            } }));
            View hs = slide(row);
            item.addView(hs); item.setTag(hs);
            return true;
        } });
        item.setOnTouchListener(new View.OnTouchListener() {
            float x0, y0; boolean drag, edge, crossed;
            final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x0 = e.getRawX(); y0 = e.getRawY(); drag = false; crossed = false;
                        edge = PageSwipe.isEdge(x0, c.getResources().getDisplayMetrics().widthPixels, dp);
                        return false;
                    case MotionEvent.ACTION_MOVE: {
                        if (edge) return false;
                        float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                        if (!drag && (clearable || (fixer && dx > 0)) && Math.abs(dx) > slop && Math.abs(dx) > 1.5f * Math.abs(dy)) {
                            drag = true; v.getParent().requestDisallowInterceptTouchEvent(true); v.setPressed(false);
                        }
                        if (drag) {
                            if (fixer && !clearable) dx = Math.max(0, dx);
                            v.setTranslationX(dx); v.setAlpha(1 - Math.min(1f, Math.abs(dx) / Math.max(1f, v.getWidth())) * (fixer ? 0.5f : 1f));
                            boolean nowCross = Math.abs(dx) >= v.getWidth() * PageSwipe.DISMISS_FRAC;
                            if (nowCross != crossed) { crossed = nowCross; MetroFx.haptic(v, MetroFx.TICK); }
                            if (fixer) {                            // green for opening, red for dismissing
                                int a = Math.min(0x40, Math.round(Math.abs(dx) / Math.max(1f, v.getWidth()) * 0x80));
                                v.setBackgroundColor((a << 24) | (dx > 0 ? 0x9ECE6A : 0xF7768E));
                                hint.set(dx > 0 ? "open" : clearable ? "dismiss" : null, dx > 0 ? 0xFF9ECE6A : 0xFFF7768E);
                            }
                            return true;
                        }
                        return false;
                    }
                    case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                        if (!drag) return false;
                        float dx = e.getRawX() - x0;
                        if (e.getActionMasked() == MotionEvent.ACTION_UP && fixer && dx > v.getWidth() * PageSwipe.DISMISS_FRAC) {
                            v.animate().translationX(v.getWidth()).alpha(0).setDuration(140).start();
                            MetroFx.both(v, MetroFx.TICK);
                            v.performClick();                       // open it
                        } else if (e.getActionMasked() == MotionEvent.ACTION_UP && clearable && Math.abs(dx) > v.getWidth() * PageSwipe.DISMISS_FRAC) {
                            String dKey = i < Link.nKey.length ? Link.nKey[i] : null;
                            String dPkg = i < Link.nPkg.length ? Link.nPkg[i] : null;
                            long dWhen = i < Link.nWhen.length ? Link.nWhen[i] : 0;
                            String dWords = Moments.str(Link.nTitle, i) + " " + Moments.str(Link.nText, i);
                            v.animate().translationX(Math.signum(dx) * v.getWidth()).alpha(0).setDuration(140).start();
                            if (dKey != null) Link.send(c, "dismiss", dKey, 0);
                            Learn.noteDismiss(c, dPkg); Pops.went(c, dPkg, dWhen, 0, 1);
                            Cmd.unopened(c, dPkg, dWhen);
                            Habits.learnWords(c, dWords, false);
                        } else {
                            v.animate().translationX(0).alpha(1).setDuration(140).start();
                            if (fixer) { v.setBackgroundColor(0); hint.set(null, 0); }
                        }
                        drag = false; crossed = false;
                        return true;
                    }
                }
                return false;
            }
        });
        return item;
    }
}
