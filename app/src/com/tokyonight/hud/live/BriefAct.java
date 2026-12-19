package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Interactive Daily Command Brief: pure-#000000 Tokyo Night morning/evening telemetry dashboard
 * combining today's timeline + 0m GAP alerts, weather/light, Obsidian open tasks, VIP unreads,
 * focus/doomscroll telemetry, and 1-tap EXPORT › OBSIDIAN DAILY.
 */
public class BriefAct extends Activity implements App.FullBleed {
    private float dp;
    private Typeface mono;
    private StringBuilder mdExport = new StringBuilder();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        MetroShade.fonts(this);
        mono = MetroShade.mono(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        SubAppChrome.pad(root, 16, 14, 16, 12);

        int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String slot = hr < 12 ? "MORNING BRIEF" : hr < 18 ? "MIDDAY BRIEF" : "EVENING BRIEF";
        String dateStr = new SimpleDateFormat("EEE d MMM yyyy", Locale.UK).format(new Date()).toUpperCase(Locale.ROOT);

        root.addView(SubAppChrome.header(this, slot, HomeData.CYAN,
                chip("EXPORT \u203a DAILY", HomeData.GREEN, new Runnable() { public void run() {
                    Metro.toast(BriefAct.this, Integrations.appendDaily(BriefAct.this, mdExport.toString()));
                } })));

        String mode = ModeEngine.active(this);
        TextView sub = tv(dateStr + (mode.isEmpty() ? "" : "  \u00b7  MODE: " + mode), 9f, Metro.SUB);
        sub.setLetterSpacing(0.14f);
        sub.setFontFeatureSettings("tnum");
        sub.setPadding(0, Math.round(2 * dp), 0, Math.round(10 * dp));
        root.addView(sub);

        mdExport.append("\n### ").append(slot).append(" (").append(new SimpleDateFormat("HH:mm", Locale.UK).format(new Date())).append(")\n");

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, Math.round(28 * dp));

        // 1. Timeline & 0m GAPs
        StringBuilder calSb = new StringBuilder();
        HudRenderer.Data d = HudBus.data;
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.UK);
        long now = System.currentTimeMillis();
        int evCount = 0;
        if (d != null && d.calN > 0) {
            long prevEnd = 0;
            for (int i = 0; i < d.calN; i++) {
                if (d.calE[i] < now && !d.calAll[i]) continue;
                evCount++;
                String t0 = d.calAll[i] ? "ALL DAY" : hm.format(new Date(d.calB[i]));
                String gap = "";
                if (!d.calAll[i] && prevEnd > 0) {
                    long gMin = (d.calB[i] - prevEnd) / 60000L;
                    if (gMin < 0) gap = " [OVERLAP]";
                    else if (gMin == 0) gap = " [0M GAP]";
                }
                if (!d.calAll[i]) prevEnd = d.calE[i];
                String line = t0 + "  " + (d.calT[i] == null ? "Event" : d.calT[i]) + gap;
                if (calSb.length() > 0) calSb.append('\n');
                calSb.append(line);
                mdExport.append("- ").append(line).append("\n");
            }
        }
        View tlCard = card("TIMELINE (" + evCount + ")", HomeData.CYAN,
                calSb.length() == 0 ? "No remaining events today." : calSb.toString(),
                null, null);
        tlCard.setBackground(SubAppChrome.brackets(HomeData.CYAN, 9 * dp, Math.max(1.2f, 1.3f * dp)));
        body.addView(tlCard);

        // 2. Weather & Light
        String wx = (d == null || Float.isNaN(d.wxTemp)) ? "Weather waiting for sync"
                : Math.round(d.wxTemp) + "\u00b0C  \u00b7  " + HudRenderer.wmo(d.wxCode)
                + (d.wxCity != null && !d.wxCity.isEmpty() ? "  (" + d.wxCity + ")" : "");
        mdExport.append("- Weather: ").append(wx).append("\n");
        body.addView(card("WEATHER & LIGHT", HomeData.ORANGE, wx, "X-T50 DECK", new Runnable() { public void run() {
            try { startActivity(new Intent(BriefAct.this, FujiAct.class)); } catch (Throwable ignored) { }
        } }));

        // 3. Obsidian Open Tasks
        ArrayList<String> todos = Vault.todos(this);
        StringBuilder tSb = new StringBuilder();
        for (int i = 0; i < Math.min(6, todos.size()); i++) {
            if (tSb.length() > 0) tSb.append('\n');
            tSb.append("\u25a1 ").append(todos.get(i));
            mdExport.append("- [ ] ").append(todos.get(i)).append("\n");
        }
        if (todos.size() > 6) tSb.append("\n+ ").append(todos.size() - 6).append(" more");
        body.addView(card("OBSIDIAN TASKS (" + todos.size() + ")", HomeData.GREEN,
                todos.isEmpty() ? "All open tasks cleared." : tSb.toString(),
                "OBSIDIAN", new Runnable() { public void run() { ObsidianSheet.show(BriefAct.this, "Todos.md"); } }));

        // 4. Comms & VIPs
        int totalN = Link.nKey.length, vipN = 0;
        StringBuilder vipNames = new StringBuilder();
        for (int i = 0; i < totalN; i++) {
            String title = i < Link.nTitle.length ? Link.nTitle[i] : "";
            if (Vip.is(this, title)) {
                vipN++;
                if (vipNames.length() > 0) vipNames.append(", ");
                vipNames.append(title);
            }
        }
        String commsTxt = totalN + " active notifications" + (vipN > 0 ? "  \u00b7  VIP: " + vipNames : "");
        body.addView(card("COMMS & VIP", HomeData.VIOLET, commsTxt, "OPEN INBOX", new Runnable() { public void run() {
            try { startActivity(new Intent(BriefAct.this, InboxAct.class)); } catch (Throwable ignored) { }
        } }));

        // 5. Focus & Mode
        int shielded = FocusShield.blockedToday(this);
        String focTxt = (FocusTimer.running(this) ? "Focus active now" : "No active focus timer")
                + "  \u00b7  Mode: " + (mode.isEmpty() ? "NORMAL" : mode)
                + (shielded > 0 ? "\nShielded " + shielded + (shielded == 1 ? " distraction" : " distractions") + " today" : "");
        body.addView(card("FOCUS & MODE", HomeData.BLUE, focTxt, "SWITCH MODE", new Runnable() { public void run() {
            ModeEngine.showSheet(BriefAct.this);
        } }));

        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        Motion.stagger(body);
    }

    private View card(String title, int col, String content, String actLabel, final Runnable act) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(new Glass.Cut(0xFF000000, HomeTimeline.withA(col, 0x99), Math.round(7 * dp), Math.max(1, Math.round(dp)), 0, 0, 0));
        box.setPadding(Math.round(12 * dp), Math.round(10 * dp), Math.round(12 * dp), Math.round(10 * dp));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Math.round(10 * dp);
        box.setLayoutParams(lp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = tv(title, 9f, col);
        h.setLetterSpacing(0.14f);
        top.addView(h, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (actLabel != null && act != null) top.addView(chip(actLabel, col, act));
        box.addView(top);

        TextView b = tv(content, 11.5f, Metro.TEXT);
        b.setFontFeatureSettings("tnum");
        b.setLineSpacing(0, 1.25f);
        b.setPadding(0, Math.round(6 * dp), 0, 0);
        box.addView(b);
        SubAppChrome.foldCard(this, h, title.replaceAll("\\s*\\(\\d+\\)$", ""), b);
        return box;
    }

    private TextView chip(String label, int col, final Runnable tap) {
        TextView t = tv(label, 9, col);
        t.setPadding(Math.round(8 * dp), Math.round(4 * dp), Math.round(8 * dp), Math.round(4 * dp));
        t.setBackground(Glass.tactileCut(HomeTimeline.withA(col, 0xBB), Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); tap.run(); } });
        return t;
    }

    private TextView tv(String s, float sp, int col) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(col); t.setTypeface(mono);
        return t;
    }
}
