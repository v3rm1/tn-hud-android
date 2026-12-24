package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Shared edge-to-edge WindowInsets, unified notched accent header, tactical corner brackets,
 * and segmented LED progress bar helpers for TN-HUD sub-apps.
 */
final class SubAppChrome {
    private SubAppChrome() { }

    static void pad(final View v, final int leftDp, final int topDp, final int rightDp, final int bottomDp) {
        if (v == null) return;
        final float dp = v.getResources().getDisplayMetrics().density;
        final int l0 = Math.round(leftDp * dp), t0 = Math.round(topDp * dp), r0 = Math.round(rightDp * dp), b0 = Math.round(bottomDp * dp);
        v.setPadding(l0, t0 + Math.round(28 * dp), r0, b0 + Math.round(16 * dp));
        v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                int top = 0, bot = 0, left = 0, right = 0;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                    top = sys.top; bot = sys.bottom; left = sys.left; right = sys.right;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bot = insets.getSystemWindowInsetBottom();
                    left = insets.getSystemWindowInsetLeft();
                    right = insets.getSystemWindowInsetRight();
                }
                view.setPadding(l0 + left, t0 + top, r0 + right, b0 + bot);
                return insets;
            }
        });
        v.requestApplyInsets();
    }

    /** unified cockpit header: tappable ‹ back arrow, 2dp accent tick, tracked uppercase mono title (tap for Hub Switcher), active mode pip, optional right action, and notched accent hairline */
    static LinearLayout header(final Activity a, String title, final int accentCol, View rightAction) {
        final float dp = a.getResources().getDisplayMetrics().density;
        final int acc = nightTint(a, accentCol);
        MetroShade.fonts(a);
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = new TextView(a);
        back.setText("\u2039");
        back.setTextColor(acc);
        back.setTypeface(MetroShade.mono(a));
        back.setTextSize(18);
        back.setPadding(0, 0, Math.round(8 * dp), 0);
        back.setMinWidth(Math.round(36 * dp)); back.setMinHeight(Math.round(44 * dp)); back.setGravity(Gravity.CENTER_VERTICAL);
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.haptic(v, MetroFx.TICK); a.onBackPressed(); } });
        row.addView(back);

        View tick = new View(a);
        tick.setBackgroundColor(acc);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(Math.max(2, Math.round(2 * dp)), Math.round(13 * dp));
        tlp.rightMargin = Math.round(8 * dp);
        row.addView(tick, tlp);

        TextView ttl = new TextView(a);
        ttl.setText(title + " \u25be");
        ttl.setTextColor(acc);
        ttl.setTypeface(MetroShade.mono(a));
        ttl.setLetterSpacing(0.14f);
        ttl.setTextSize(12);
        ttl.setMaxLines(1); ttl.setEllipsize(android.text.TextUtils.TruncateAt.END); Metro.shrinkable(ttl);            // a long title shrinks to one line, never wraps under the chips
        ttl.setMinHeight(Math.round(44 * dp)); ttl.setGravity(Gravity.CENTER_VERTICAL);
        ttl.setContentDescription(title + ", switch hub");
        ttl.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.haptic(v, MetroFx.TICK); showHubSwitcher(a); } });
        row.addView(ttl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String am = ModeEngine.active(a);
        if (am != null && !am.isEmpty()) {
            int mc = nightTint(a, ModeEngine.colorOf(am));
            TextView mp = new TextView(a);
            mp.setText("\u25cf " + (am.length() > 8 ? am.substring(0, 8) : am));
            mp.setTextColor(mc);
            mp.setTypeface(MetroShade.mono(a));
            mp.setTextSize(10f);
            mp.setLetterSpacing(0.10f);
            mp.setPadding(Math.round(6 * dp), Math.round(2 * dp), Math.round(6 * dp), Math.round(2 * dp));
            mp.setBackground(Glass.tactileCut(mc, Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
            mp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.haptic(v, MetroFx.TICK); ModeEngine.showSheet(a); } });
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.rightMargin = rightAction != null ? Math.round(6 * dp) : 0;
            row.addView(mp, mlp);
        }

        if (rightAction != null) row.addView(rightAction);
        wrap.addView(row);

        // accent-weighted header divider: 28% left accent segment transitioning into #1C2233
        View rule = new View(a) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                float w = getWidth(), h = getHeight();
                p.setColor(0xFF1C2233);
                c.drawRect(0, h - Math.max(1f, dp), w, h, p);
                p.setColor(acc);
                c.drawRect(0, h - Math.max(2f, 2f * dp), w * 0.28f, h, p);
            }
        };
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(6 * dp));
        rlp.topMargin = Math.round(4 * dp);
        rlp.bottomMargin = Math.round(4 * dp);
        wrap.addView(rule, rlp);
        wrap.setTag(ttl);                                        // deckFrame's owner can retitle it (a page with several views)
        return wrap;
    }

    /** the deck frame every screen shares: the cockpit header (back, title, hub switcher, mode pip, an optional action) over the content,
     *  so a canvas-drawn screen has the same top as the deck and needs no breadcrumb of its own */
    static LinearLayout deckFrame(Activity a, String title, int accent, View content, View rightAction) {
        float dp = a.getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        LinearLayout h = header(a, title, accent, rightAction);
        Metro.insetPadding(h, Math.round(16 * dp), Math.round(8 * dp), Math.round(16 * dp), 0);
        root.addView(h, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    static LinearLayout deckFrame(Activity a, String title, int accent, View content) { return deckFrame(a, title, accent, content, null); }

    interface TabPick { void on(int idx); }

    /** the camera hub's screens, in tab order: the deck, the EXIF frame, the light meter, sun and moon lines, postcards */
    static final Class<?>[] CAMERA = {FujiAct.class, ExifFrameAct.class, MeterAct.class, AlignAct.class, PostcardAct.class};
    static final String[] CAMERA_TABS = {"DECK", "FRAME", "LIGHT", "SKY", "CARD"};

    /** one tab strip shared by every camera screen, so they read as one hub; the deck is its root */
    static LinearLayout cameraTabs(final Activity a, final int active) {
        return tabStrip(a, CAMERA_TABS, active, HomeData.ORANGE, new TabPick() { public void on(int i) {
            if (i == active) return;
            android.content.Intent in = new android.content.Intent(a, CAMERA[i]);
            if (i == 0) in.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
            a.startActivity(in);
            if (i != 0 && active != 0) a.finish();               // siblings replace each other; the deck stays under them
        } });
    }

    // ---- foldable sections for the screens built from views: a heading folds what follows it, the state kept between visits

    private static final class FoldTag { final String key; Runnable apply; FoldTag(String k) { key = k; } }

    private static boolean shut(Activity a, String key) { return Prefs.of(a).getBoolean("fold|" + a.getClass().getSimpleName() + "|" + key, false); }

    private static void shutSet(Activity a, String key, boolean v) { Prefs.of(a).edit().putBoolean("fold|" + a.getClass().getSimpleName() + "|" + key, v).apply(); }

    private static void mark(TextView head, String base, boolean shut) {
        if (head instanceof Deck.Head) { ((Deck.Head) head).chev = shut ? "\u25b8" : "\u25be"; head.invalidate(); }      // the deck heading draws its chevron at the right
        else head.setText(base + (shut ? "  \u25b8" : "  \u25be"));
    }

    /** adds a folding section heading to body */
    static void section(android.app.Activity a, android.widget.LinearLayout body, String name) {
        android.widget.TextView t = Deck.head(a, name.toUpperCase(java.util.Locale.getDefault()));
        body.addView(t);
        foldHead(a, t, name);
    }

    /** a section heading in a flat list (anchor is the heading, or the row that holds it): a tap hides or shows every view after it up to the
     *  next heading; the views are in place a moment after this is called */
    static void foldHead(final Activity a, final TextView head, final View anchor, final String key) {
        final String base = head.getText().toString();
        final FoldTag tag = new FoldTag(key);
        anchor.setTag(tag);
        head.setClickable(true);
        head.setMinHeight(Math.round(40 * a.getResources().getDisplayMetrics().density));
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        head.setContentDescription(base + ", tap to fold or unfold");
        final java.util.ArrayList<View> hid = new java.util.ArrayList<View>();      // what this fold hid, so unfolding doesn't show what was hidden already
        final Runnable apply = new Runnable() { public void run() {
            boolean s = shut(a, key);
            mark(head, base, s);
            if (!(anchor.getParent() instanceof ViewGroup)) return;
            ViewGroup p = (ViewGroup) anchor.getParent();
            if (s) {
                for (int i = p.indexOfChild(anchor) + 1; i < p.getChildCount(); i++) {
                    View c = p.getChildAt(i);
                    if (c.getTag() instanceof FoldTag) break;
                    if (c.getVisibility() == View.VISIBLE) { c.setVisibility(View.GONE); hid.add(c); }
                }
            } else { for (View c : hid) c.setVisibility(View.VISIBLE); hid.clear(); }
        } };
        tag.apply = apply;
        head.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.haptic(v, MetroFx.TICK); shutSet(a, key, !shut(a, key)); apply.run(); } });
        head.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {       // a hold folds every section of the page, or unfolds them all
            if (!(anchor.getParent() instanceof ViewGroup)) return false;
            ViewGroup p = (ViewGroup) anchor.getParent();
            boolean target = !shut(a, key);
            MetroFx.haptic(v, MetroFx.TICK);
            for (int i = 0; i < p.getChildCount(); i++) {
                Object t = p.getChildAt(i).getTag();
                if (t instanceof FoldTag && ((FoldTag) t).apply != null) { shutSet(a, ((FoldTag) t).key, target); ((FoldTag) t).apply.run(); }
            }
            return true;
        } });
        anchor.post(apply);
    }

    static void foldHead(Activity a, TextView head, String key) { foldHead(a, head, head, key); }

    /** a card's heading folds the card's own body views */
    static void foldCard(final Activity a, final TextView head, final String key, final View... body) {
        final String base = head.getText().toString();
        head.setClickable(true);
        head.setMinHeight(Math.round(32 * a.getResources().getDisplayMetrics().density));
        head.setContentDescription(base + ", tap to fold or unfold");
        final Runnable apply = new Runnable() { public void run() {
            boolean s = shut(a, key);
            mark(head, base, s);
            for (View v : body) v.setVisibility(s ? View.GONE : View.VISIBLE);
        } };
        head.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.haptic(v, MetroFx.TICK); shutSet(a, key, !shut(a, key)); apply.run(); } });
        apply.run();
    }

    /** a camera screen without a header of its own: the shared tabs above its content */
    static LinearLayout withCameraTabs(Activity a, View content, int active) {
        float dp = a.getResources().getDisplayMetrics().density;
        LinearLayout w = new LinearLayout(a);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setBackgroundColor(0xFF000000);
        LinearLayout h = header(a, "PHOTO ASSIST", HomeData.ORANGE, null);
        Metro.insetPadding(h, Math.round(16 * dp), Math.round(8 * dp), Math.round(16 * dp), 0);
        w.addView(h, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout t = cameraTabs(a, active);
        t.setPadding(Math.round(16 * dp), 0, Math.round(16 * dp), Math.round(4 * dp));
        w.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        w.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return w;
    }

    /** Unified pure-#000000 chamfered tab strip with 2 dp bottom accent underline on active tab */
    static LinearLayout tabStrip(final Context c, String[] labels, int activeIdx, int accentCol, final TabPick onPick) {
        final float dp = c.getResources().getDisplayMetrics().density;
        final int acc = nightTint(c, accentCol);
        MetroShade.fonts(c);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            final boolean sel = i == activeIdx;
            TextView tv = new TextView(c) {
                final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas cv) {
                    super.onDraw(cv);
                    if (sel) {
                        p.setColor(acc);
                        cv.drawRect(0, getHeight() - Math.max(2f, 2f * dp), getWidth(), getHeight(), p);
                    }
                }
            };
            tv.setText(labels[i]);
            tv.setSingleLine(true);
            tv.setFontFeatureSettings("tnum");
            tv.setTypeface(MetroShade.mono(c));
            tv.setTextSize(labels.length > 5 ? 9f : 10f);
            tv.setLetterSpacing(labels.length > 5 ? 0.04f : 0.12f);                    // six tabs: tighter, so PRIVACY and PHONE are not cut
            tv.setGravity(Gravity.CENTER);
            tv.setTextColor(sel ? 0xFFE2E8FF : Metro.DIM);
            tv.setMinHeight(Math.round(44 * dp));
            tv.setContentDescription(labels[i] + (sel ? ", selected" : ""));
            int hp = Math.round((labels.length > 5 ? 2 : 6) * dp);
            tv.setPadding(hp, Math.round(7 * dp), hp, Math.round(8 * dp));
            Metro.shrinkable(tv);
            tv.setBackground(Glass.tactileCut(sel ? acc : 0xFF1C2233, Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
            tv.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { MetroFx.haptic(v, MetroFx.TICK); if (onPick != null) onPick.on(idx); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = Math.round(6 * dp);
            row.addView(tv, lp);
        }
        return row;
    }

    private static volatile long nightCheckedAt;
    private static volatile boolean nightCached;

    /** Stealth Night accent attenuation: zero-allocation 60s-cached check, ~30% softer neon accents in NIGHTSTAND or after midnight */
    static int nightTint(Context c, int col) {
        if (c == null) return col;
        long now = System.currentTimeMillis();
        if (now - nightCheckedAt > 60_000L) {
            nightCheckedAt = now;
            boolean ns = "NIGHTSTAND".equals(ModeEngine.active(c));
            boolean autoNight = Prefs.of(c).getBoolean("stealthNight", true);
            int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
            nightCached = ns || (autoNight && hr < 6);
        }
        if (!nightCached) return col;
        int a = (col >>> 24) & 0xFF;
        int r = Math.round(((col >> 16) & 0xFF) * 0.70f);
        int g = Math.round(((col >> 8) & 0xFF) * 0.70f);
        int b = Math.round((col & 0xFF) * 0.70f);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** 1-tap pure-#000000 chamfered Hub Switcher sheet accessible from any hub's header breadcrumb */
    static void showHubSwitcher(final Context c) {
        if (c == null) return;
        final Glass g = new Glass(c, true, null);
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(g.px(12), g.px(4), g.px(12), g.px(6));
        final String[] names = {"PHOTO ASSIST", "KITCHEN", "CHRONICLE", "PATHS", "INBOX", "INSIGHTS", "ASK (GHOST)", "DIALLER", "DOSSIER", "TN-HUD APPS"};
        final Class<?>[] cls = {FujiAct.class, KitchenAct.class, ChronicleAct.class, TracksAct.class, InboxAct.class, InsightAct.class, AskAct.class, DialerAct.class, DossierAct.class, AppsAct.class};
        final int[] cols = {HomeData.ORANGE, HomeData.GREEN, HomeData.CYAN, HomeData.BLUE, HomeData.CYAN, HomeData.VIOLET, Metro.ACCENT, HomeData.GREEN, HomeData.ORANGE, Metro.SUB};
        final android.app.Dialog[] ref = new android.app.Dialog[1];
        for (int i = 0; i < names.length; i += 2) {
            LinearLayout r = new LinearLayout(c);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = 0; j < 2 && i + j < names.length; j++) {
                final int idx = i + j;
                boolean cur = c.getClass().equals(cls[idx]);
                int col = nightTint(c, cols[idx]);
                TextView btn = g.text((cur ? "\u25cf " : "") + names[idx], 10.5f, col);
                btn.setLetterSpacing(0.10f);
                btn.setGravity(Gravity.CENTER);
                btn.setPadding(g.px(8), g.px(11), g.px(8), g.px(11));
                btn.setBackground(Glass.tactileCut(col, g.px(Glass.CUT), Math.max(1, g.px(cur ? 1.8f : 1.1f))));
                btn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    MetroFx.haptic(v, MetroFx.TICK);
                    if (ref[0] != null) try { ref[0].dismiss(); } catch (Throwable ignored) { }
                    try { c.startActivity(new android.content.Intent(c, cls[idx]).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
                } });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (j == 0) lp.rightMargin = g.px(8);
                r.addView(btn, lp);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = g.px(8);
            body.addView(r, rlp);
        }
        ref[0] = g.sheet("Switch Hub", "TN-HUD // JUMP", body, new String[]{"Settings", "Close"}, new Glass.Pick() {
            public void on(int w) {
                if (w == 0) try { c.startActivity(new android.content.Intent(c, SetWallpaper.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
            }
        });
        ref[0].show();
    }

    /** Actionable pure-#000000 corner-bracketed empty-state card with 1-tap next action */
    static LinearLayout emptyCard(Context c, String title, String sub, int col, String actionLabel, final Runnable action) {
        float dp = c.getResources().getDisplayMetrics().density;
        MetroShade.fonts(c);
        int ac = nightTint(c, col);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(brackets(ac, 9 * dp, Math.max(1.2f, 1.2f * dp)));
        box.setPadding(Math.round(14 * dp), Math.round(14 * dp), Math.round(14 * dp), Math.round(14 * dp));
        TextView t1 = new TextView(c);
        t1.setText(title.toUpperCase(java.util.Locale.ROOT));
        t1.setTextColor(ac); t1.setTypeface(MetroShade.mono(c)); t1.setTextSize(10f); t1.setLetterSpacing(0.14f);
        box.addView(t1);
        TextView t2 = new TextView(c);
        t2.setText(sub);
        t2.setTextColor(Metro.SUB); t2.setTypeface(MetroShade.mono(c)); t2.setTextSize(12f);
        t2.setPadding(0, Math.round(6 * dp), 0, action != null ? Math.round(12 * dp) : 0);
        box.addView(t2);
        if (action != null && actionLabel != null) {
            TextView btn = new TextView(c);
            btn.setText(actionLabel.toUpperCase(java.util.Locale.ROOT));
            btn.setTextColor(ac); btn.setTypeface(MetroShade.mono(c)); btn.setTextSize(10); btn.setLetterSpacing(0.12f);
            btn.setPadding(Math.round(12 * dp), Math.round(8 * dp), Math.round(12 * dp), Math.round(8 * dp));
            btn.setBackground(Glass.tactileCut(ac, Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
            btn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.haptic(v, MetroFx.TICK); action.run(); } });
            box.addView(btn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return box;
    }

    /** Long-press copy helper: copies value to system clipboard + ClipVault with haptic + toast */
    static void copyOnLongPress(View v, final Context c, final String label, final String value) {
        if (v == null || c == null || value == null) return;
        v.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View view) {
                MetroFx.haptic(view, MetroFx.TICK);
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText(label, value));
                    ClipVault.add(c, value, false);
                    Metro.toast(c, "Copied: " + (label != null && !label.isEmpty() ? label : value));
                } catch (Throwable ignored) { }
                return true;
            }
        });
    }

    /** Wraps a ScrollView in a FrameLayout with a floating chamfered ▲ TOP (or ▼ LATEST) jump pill */
    static android.widget.FrameLayout withScrollJump(final Context c, final android.widget.ScrollView sv, final boolean toBottom) {
        final float dp = c.getResources().getDisplayMetrics().density;
        MetroShade.fonts(c);
        android.widget.FrameLayout fl = new android.widget.FrameLayout(c);
        fl.addView(sv, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final TextView pill = new TextView(c);
        pill.setText(toBottom ? "\u25bc LATEST" : "\u25b2 TOP");
        int acc = nightTint(c, Metro.ACCENT);
        pill.setTextColor(acc);
        pill.setTypeface(MetroShade.mono(c));
        pill.setTextSize(10f);
        pill.setLetterSpacing(0.12f);
        pill.setPadding(Math.round(10 * dp), Math.round(7 * dp), Math.round(10 * dp), Math.round(7 * dp));
        pill.setBackground(Glass.tactileCut(acc, Math.round(Glass.CUT * dp), Math.max(1, Math.round(1.2f * dp))));
        pill.setVisibility(View.GONE);
        pill.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            MetroFx.haptic(v, MetroFx.TICK);
            if (toBottom) sv.fullScroll(android.widget.ScrollView.FOCUS_DOWN);
            else sv.smoothScrollTo(0, 0);
        } });
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        lp.rightMargin = Math.round(12 * dp);
        lp.bottomMargin = Math.round(14 * dp);
        fl.addView(pill, lp);
        final int thresh = Math.round(c.getResources().getDisplayMetrics().heightPixels * 1.1f);
        sv.getViewTreeObserver().addOnScrollChangedListener(new android.view.ViewTreeObserver.OnScrollChangedListener() {
            public void onScrollChanged() {
                View ch = sv.getChildCount() > 0 ? sv.getChildAt(0) : null;
                boolean show;
                if (toBottom && ch != null) {
                    int distBot = ch.getHeight() - (sv.getScrollY() + sv.getHeight());
                    show = distBot > thresh / 2;
                } else {
                    show = sv.getScrollY() > thresh;
                }
                pill.setVisibility(show ? View.VISIBLE : View.GONE);
            }
        });
        return fl;
    }

    /** crisp tactical L-shaped corner brackets on pure #000000 */
    static Drawable brackets(final int col, final float armPx, final float strokePx) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas c) {
                Rect b = getBounds();
                float l = b.left + strokePx / 2f, t = b.top + strokePx / 2f;
                float r = b.right - strokePx / 2f, bt = b.bottom - strokePx / 2f;
                p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000);
                c.drawRect(b, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(strokePx); p.setColor(col);
                // top-left
                c.drawLine(l, t, l + armPx, t, p); c.drawLine(l, t, l, t + armPx, p);
                // top-right
                c.drawLine(r - armPx, t, r, t, p); c.drawLine(r, t, r, t + armPx, p);
                // bottom-left
                c.drawLine(l, bt - armPx, l, bt, p); c.drawLine(l, bt, l + armPx, bt, p);
                // bottom-right
                c.drawLine(r - armPx, bt, r, bt, p); c.drawLine(r, bt - armPx, r, bt, p);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(ColorFilter f) { }
            @Override public int getOpacity() { return PixelFormat.OPAQUE; }
        };
    }

    /** segmented LED-style notched horizontal progress bar on pure #000000 */
    static final class SegBar extends View {
        final float dp;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int segments;
        float frac;
        int col;

        SegBar(Context c, int segments, int col) {
            super(c);
            this.dp = c.getResources().getDisplayMetrics().density;
            this.segments = Math.max(4, segments);
            this.col = col;
        }

        void set(float frac, int col) {
            this.frac = Math.max(0f, Math.min(1f, frac));
            this.col = col;
            invalidate();
        }

        @Override protected void onMeasure(int ws, int hs) {
            setMeasuredDimension(MeasureSpec.getSize(ws), Math.round(9 * dp));
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), gap = 2 * dp;
            if (w <= 0 || h <= 0) return;
            float segW = (w - gap * (segments - 1)) / segments;
            int lit = Math.round(frac * segments);
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < segments; i++) {
                float x0 = i * (segW + gap);
                p.setColor(i < lit ? col : Metro.RULE);
                c.drawRect(x0, 0, x0 + segW, h, p);
            }
        }
    }

    /** vertical 14-segment LED brightness rail inside a pure-#000000 chamfered frame */
    static final class VertLedBar extends View {
        final float dp;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final android.graphics.Path path = new android.graphics.Path();
        final android.graphics.RectF r = new android.graphics.RectF();
        float value = 0.5f;
        Metro.BarListener l;

        VertLedBar(Context c) {
            super(c);
            dp = c.getResources().getDisplayMetrics().density;
        }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), H = getHeight(), k = 6 * dp;
            if (W <= 0 || H <= 0) return;
            r.set(dp, dp, W - dp, H - dp);
            path.reset();
            path.moveTo(r.left, r.top); path.lineTo(r.right - k, r.top); path.lineTo(r.right, r.top + k);
            path.lineTo(r.right, r.bottom); path.lineTo(r.left + k, r.bottom); path.lineTo(r.left, r.bottom - k); path.close();
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(Metro.LINE); c.drawPath(path, p);

            int segs = 14;
            float padX = 8 * dp, padY = 8 * dp, gap = 2.2f * dp;
            float innerH = H - padY * 2;
            float segH = Math.max(2f, (innerH - gap * (segs - 1)) / segs);
            int lit = Math.round(Math.max(0f, Math.min(1f, value)) * segs);
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < segs; i++) {
                float by = H - padY - i * (segH + gap);
                p.setColor(i < lit ? HomeData.CYAN : Metro.RULE);
                c.drawRect(padX, by - segH, W - padX, by, p);
            }
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            int act = e.getActionMasked();
            if (act == android.view.MotionEvent.ACTION_DOWN || act == android.view.MotionEvent.ACTION_MOVE || act == android.view.MotionEvent.ACTION_UP) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                float padY = 8 * dp;
                float f = 1f - (e.getY() - padY) / Math.max(1f, getHeight() - padY * 2);
                value = Math.max(0f, Math.min(1f, f));
                invalidate();
                if (l != null) l.onBar(value, act == android.view.MotionEvent.ACTION_UP);
                return true;
            }
            return super.onTouchEvent(e);
        }
    }
}
