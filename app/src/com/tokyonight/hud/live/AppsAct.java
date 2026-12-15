package com.tokyonight.hud.live;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * TN-HUD apps: every page and action TN-HUD has (the registry, Actions), in one list by what it is for, each with a
 * line on what it does, and a search field at the top that also forgives a typo. One entry in the app list ("TN-HUD
 * apps") instead of thirty icons. A tap opens or runs it. Rows are plain text views, so TalkBack reads each one with
 * its description, and each is at least 48 dp tall.
 */
public class AppsAct extends Activity {
    LinearLayout list;
    float dp;

    /** {heading, entry ids} — streamlined hubs, daemons, and standalone utilities (sub-tools live inside their parent hub and remain searchable) */
    static final String[][] GROUPS = {
        {"HUBS", "fuji kitchen chronicle paths inbox insights ask dialler settings"},
        {"MODES & PRIVACY", "mode power privacy_kill privacy_sensors adshield_on access pwned"},
        {"CAPTURE & AUTOMATION", "scratchpad voicedaily snapshot routines"},
        {"MEDIA & LEISURE", "musiclib rewind radio gamenight roulette watch winddown"},
        {"HAPTIC WALK", "buzzhome buzzwork"},
        {"HOME VIEWS & SCENES", "view_now view_world view_focus view_ops scene_bed scene_door scene_desk map sys"},
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        MetroShade.fonts(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(0xFF000000);
        Metro.insetPadding(col, px(16), px(16), px(16), px(16));
        TextView crumb = tv("TN-HUD // APPS", 11, Metro.ACCENT);
        crumb.setLetterSpacing(0.14f);
        col.addView(crumb);
        TextView title = tv("apps", 34, Metro.TEXT);
        title.setTypeface(MetroShade.light);
        col.addView(title);
        LinearLayout sRow = new LinearLayout(this);
        sRow.setOrientation(LinearLayout.HORIZONTAL);
        sRow.setGravity(Gravity.CENTER_VERTICAL);
        sRow.setBackground(new Motion.Frame(0xFF000000, Metro.LINE, Math.max(1, px(1)), px(8), 0));
        final EditText q = new EditText(this);
        q.setHint("search all tools: peaks, ferments, battery, privacy…");
        q.setHintTextColor(Metro.DIM); q.setTextColor(Metro.ACCENT); q.setTypeface(MetroShade.mono(this)); q.setTextSize(14);
        q.setSingleLine(true); Metro.shrinkable(q);
        q.setBackground(null);
        q.setPadding(px(12), px(10), px(6), px(10));
        q.setContentDescription("Search TN-HUD apps");
        sRow.addView(q, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView clr = tv("\u00d7", 18, Metro.DIM);
        clr.setPadding(px(10), px(6), px(12), px(6));
        clr.setVisibility(View.GONE);
        clr.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { q.setText(""); } });
        sRow.addView(clr);
        LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ql.topMargin = px(8); ql.bottomMargin = px(8);
        col.addView(sRow, ql);
        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(col);
        q.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            public void onTextChanged(CharSequence s, int a, int c, int d) { }
            public void afterTextChanged(Editable e) {
                String s = e.toString();
                clr.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
                fill(s);
            }
        });
        q.setOnEditorActionListener(new TextView.OnEditorActionListener() { public boolean onEditorAction(TextView v, int act, android.view.KeyEvent ev) {
            java.util.ArrayList<Actions.A> hit = Actions.search(AppsAct.this, q.getText().toString(), 1);
            if (!hit.isEmpty()) open(hit.get(0));
            return true;
        } });
        fill("");
        Motion.frameIn(list, 0);
    }

    int px(float v) { return Math.round(v * dp); }

    TextView tv(String s, float sp, int col) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextColor(col); t.setTypeface(MetroShade.mono(this));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return t;
    }

    /** the groups, or what matches a search, best first */
    void fill(String query) {
        list.removeAllViews();
        String n = query.trim();
        if (n.length() >= 2) {
            java.util.ArrayList<Actions.A> hit = Actions.search(this, n, 40);
            if (hit.isEmpty()) { TextView none = tv("nothing called that: try a word from what it does", 12, Metro.DIM); none.setPadding(0, px(12), 0, 0); list.addView(none); }
            for (Actions.A a : hit) list.addView(row(a));
            return;
        }
        java.util.ArrayList<Actions.A> rec = Actions.recent(this, 4);     // what you opened last, above the groups
        if (!rec.isEmpty()) { head("RECENT"); for (Actions.A a : rec) list.addView(row(a)); }
        for (String[] g : GROUPS) {
            head(g[0]);
            for (String id : g[1].split(" ")) { Actions.A a = Actions.get(id); if (a != null) list.addView(row(a)); }
        }
    }

    void head(String s) {
        TextView h = tv("// " + s, 11, HomeData.ORANGE);
        h.setLetterSpacing(0.14f);
        h.setPadding(0, px(18), 0, px(4));
        h.setBackground(new Motion.Rule(Metro.LINE, Math.max(1, px(1))));
        if (android.os.Build.VERSION.SDK_INT >= 28) h.setAccessibilityHeading(true);
        list.addView(h, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    View row(final Actions.A a) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setMinimumHeight(px(48));
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(8), 0, px(8));
        TextView t = tv(a.title, 16, Metro.TEXT);
        t.setTypeface(MetroShade.semi);
        TextView s = tv(a.sub, 12, Metro.SUB);
        s.setMaxLines(2); s.setEllipsize(android.text.TextUtils.TruncateAt.END);
        r.addView(t); r.addView(s);
        r.setContentDescription(a.title + ". " + a.sub);
        r.setClickable(true); r.setFocusable(true);
        android.util.TypedValue tv = new android.util.TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) r.setBackgroundResource(tv.resourceId);
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.both(v, MetroFx.TICK); open(a); } });
        return r;
    }

    void open(Actions.A a) {
        String did = Actions.run(this, a.id);
        if (did == null) Metro.toast(this, "Couldn't open " + a.title.toLowerCase(Locale.getDefault()));
        else if (Actions.intent(this, a) == null) {
            Metro.toast(this, did);
            if (a.id.startsWith("view_") || a.id.equals("map") || a.id.equals("sys")) finish();   // it happens on the home: show it
        }
    }
}
