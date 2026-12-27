package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The one line over a TN-HUD page: "‹" and the page's name on the left, which goes back as the system's back does (to the page it was
 * opened from, or the home); on the right the page's own actions, "find" (PageFind) and "apps" (TN-HUD's pages). The page's content
 * starts below it. A page says its name and actions through SubAppChrome.header, before or after the line is there; a page that has
 * none shows "back". The home, settings, the call screen and the like lay out under the bars themselves and have no such line, nor have
 * the passing screens kept out of recents: there header() draws the name and a "back" itself.
 */
final class PageBar {
    private PageBar() { }

    static final int TALL = 52;                                    // dp

    private static final class Head { TextView name; View[] own; LinearLayout bar, names, does; }
    private static final Map<Activity, Head> heads = new WeakHashMap<Activity, Head>();
    private static Head of(Activity a) { Head h = heads.get(a); if (h == null) heads.put(a, h = new Head()); return h; }

    static boolean has(Activity a) {
        if (android.os.Build.VERSION.SDK_INT < 35 || a instanceof App.FullBleed || App.translucent(a) || !(a.getWindow().getDecorView() instanceof FrameLayout)) return false;
        try { return (a.getPackageManager().getActivityInfo(a.getComponentName(), 0).flags & android.content.pm.ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS) == 0; }
        catch (android.content.pm.PackageManager.NameNotFoundException alias) { return false; }
    }

    /** the page's name (it can change its text later) and what it can do, nulls left out */
    static void head(final Activity a, TextView name, View... own) { Head h = of(a); h.name = name; h.own = own; if (h.bar != null) fill(a, h); }

    private static void fill(final Activity a, Head h) {
        final float dp = a.getResources().getDisplayMetrics().density; h.names.removeAllViews(); h.does.removeAllViews();
        TextView n = h.name == null ? word(a, label(a), Metro.TEXT, null, null) : h.name;
        n.setTextSize(21);
        n.setTypeface(MetroShade.light);
        n.setPadding(0, 0, Math.round(8 * dp), 0);
        n.setMaxLines(1);
        n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        n.setGravity(Gravity.CENTER_VERTICAL);
        n.setContentDescription("Back, from " + n.getText()); n.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.both(v, MetroFx.TICK); a.onBackPressed(); } });
        put(h.names, n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        if (h.own != null) for (View v : h.own) if (v != null) put(h.does, v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
    /** what the manifest calls it, or "back" where that is only the app's own name */
    private static String label(Activity a) {
        CharSequence t = a.getTitle(), app = a.getApplicationInfo().loadLabel(a.getPackageManager());
        return t == null || t.length() == 0 || t.toString().contentEquals(app) ? "back" : Calm.say(t.toString());
    }
    private static void put(LinearLayout to, View v, LinearLayout.LayoutParams lp) { if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v); to.addView(v, lp); }

    /** null when the page gets none */
    static View make(final Activity a) {
        if (!has(a)) return null; final float dp = a.getResources().getDisplayMetrics().density; MetroShade.fonts(a); final Head h = of(a);
        final LinearLayout bar = new LinearLayout(a); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setPadding(Math.round(16 * dp), 0, Math.round(4 * dp), 0); h.bar = bar;
        TextView mark = word(a, "\u2039", Metro.ACCENT, "Back", new View.OnClickListener() {
            public void onClick(View v) { MetroFx.both(v, MetroFx.TICK); a.onBackPressed(); }
        });
        mark.setTextSize(24);
        mark.setMinWidth(Math.round(22 * dp));
        mark.setPadding(0, 0, 0, Math.round(3 * dp));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        bar.addView(mark, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        h.names = new LinearLayout(a); h.does = new LinearLayout(a); h.does.setGravity(Gravity.CENTER_VERTICAL);
        final EditText q = new EditText(a);                          // find on this page: hidden until "find"
        q.setHint("find on this page");
        q.setHintTextColor(Metro.DIM);
        q.setTextColor(Metro.ACCENT);
        q.setTypeface(MetroShade.regular);
        q.setTextSize(16);
        q.setSingleLine(true);
        q.setBackground(null);
        q.setVisibility(View.GONE);
        q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH); q.setContentDescription("Find on this page");
        bar.addView(h.names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)); bar.addView(q, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bar.addView(h.does, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final int[] at = {-1};
        q.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int act, android.view.KeyEvent ev) {
                at[0] = PageFind.next(a, v.getText().toString(), at[0]);
                return true;
            }
        });
        q.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            public void onTextChanged(CharSequence s, int x, int y, int z) { }
            public void afterTextChanged(android.text.Editable e) { at[0] = e.length() >= 2 ? PageFind.next(a, e.toString(), -1) : -1; }
        });
        bar.addView(word(a, "find", Metro.SUB, "Find on this page", new View.OnClickListener() { public void onClick(View v) {
            MetroFx.both(v, MetroFx.TICK); boolean show = q.getVisibility() != View.VISIBLE;
            if (show && !PageFind.searchable(a)) { Metro.toast(a, "This page is drawn as one picture: nothing to find in it"); return; }
            q.setVisibility(show ? View.VISIBLE : View.GONE); h.names.setVisibility(show ? View.GONE : View.VISIBLE); h.does.setVisibility(show ? View.GONE : View.VISIBLE);
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (show) { q.requestFocus(); im.showSoftInput(q, 0); } else { q.setText(""); im.hideSoftInputFromWindow(q.getWindowToken(), 0); }
        } }));
        if (!(a instanceof AppsAct)) bar.addView(word(a, "apps", Metro.SUB, "TN-HUD apps", new View.OnClickListener() {
            public void onClick(View v) { MetroFx.both(v, MetroFx.TICK); a.startActivity(new android.content.Intent(a, AppsAct.class)); }
        }));
        fill(a, h);
        ((FrameLayout) a.getWindow().getDecorView()).addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(TALL * dp), Gravity.TOP)); return bar;
    }

    private static TextView word(Activity a, String s, int col, String desc, View.OnClickListener l) {
        float dp = a.getResources().getDisplayMetrics().density;
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextColor(col);
        t.setTypeface(MetroShade.regular);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Math.round(9 * dp), 0, Math.round(9 * dp), 0);
        t.setMinWidth(Math.round(44 * dp));
        t.setContentDescription(desc); t.setOnClickListener(l); t.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)); return t;
    }
}
