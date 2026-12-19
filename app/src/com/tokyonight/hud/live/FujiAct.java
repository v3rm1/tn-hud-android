package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Camera, one page: the DECK. The film recipe for the light outside now (with the vault of your own recipes, synced with
 * Obsidian, below it), the calculators, the week's assignment, tonight's stars and the camera's firmware. The other camera
 * screens (frame, light, sky, card) are tabs beside it.
 */
public class FujiAct extends Activity implements App.FullBleed {
    private float dp;
    private Typeface mono;
    private LinearLayout recipeBox, pickBox, fwBox;
    private TextView outTv;
    private String light;
    private ArrayList<String[]> picks;
    private int pick;
    private volatile boolean checking;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        MetroShade.fonts(this);
        mono = MetroShade.mono(this);
        light = Fuji.lightNow(this);
        picks = Fuji.recipes(light);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        SubAppChrome.pad(root, 16, 14, 16, 12);

        TextView sync = chip("SYNC OBSIDIAN", HomeData.GREEN, new Runnable() { public void run() {
            new Thread(new Runnable() { public void run() {
                final String msg = FilmRecipeVault.syncObsidian(FujiAct.this);
                runOnUiThread(new Runnable() { public void run() { Metro.toast(FujiAct.this, msg); renderRecipes(); } });
            } }, "xt50-sync").start();
        } });
        root.addView(SubAppChrome.header(this, "CAMERA", HomeData.ORANGE, sync));
        root.addView(SubAppChrome.cameraTabs(this, 0));

        HudRenderer.Data d = HudBus.data;
        String now = light.toUpperCase(Locale.UK) + (d != null && !Float.isNaN(d.wxTemp) ? String.format(Locale.US, " \u00b7 %.0f\u00b0", d.wxTemp) : "");
        TextView sub = tv(Fuji.modelName(this) + "  \u00b7  THE LIGHT NOW: " + now, 10, Metro.DIM);
        sub.setLetterSpacing(0.10f);
        sub.setPadding(0, Math.round(2 * dp), 0, Math.round(10 * dp));
        root.addView(sub);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, Math.round(28 * dp));

        // today's pick for the light outside (the built-in recipes; save one to your vault below)
        body.addView(fsec("RECIPE FOR THE LIGHT NOW"));
        pickBox = new LinearLayout(this);
        pickBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(pickBox, rowLp());
        renderPick();

        // the shortcuts that moved here from the old recipe page
        LinearLayout q1 = new LinearLayout(this);
        q1.setOrientation(LinearLayout.HORIZONTAL);
        q1.addView(chip("GOLDEN HOUR", HomeData.CYAN, new Runnable() { public void run() {
            outTv.setText("Fetching Open-Meteo light forecast\u2026");
            outTv.setVisibility(View.VISIBLE);
            new Thread(new Runnable() { public void run() {
                final String res = PhotoTools.lightForecast();
                runOnUiThread(new Runnable() { public void run() { outTv.setText(res); } });
            } }, "xt50-light").start();
        } }));
        q1.addView(chip("GHOST BRIEF", HomeData.VIOLET, new Runnable() { public void run() { startActivity(AskAct.open(FujiAct.this, "text", "shoot brief")); } }));
        q1.addView(chip("PEAK FINDER", HomeData.BLUE, new Runnable() { public void run() { startActivity(new Intent(FujiAct.this, PeakAct.class)); } }));
        q1.addView(chip("SUMMITS", HomeData.GREEN, new Runnable() { public void run() { startActivity(new Intent(FujiAct.this, SummitAct.class)); } }));
        body.addView(q1, rowLp());

        // Calculators
        body.addView(fsec("FIELD CALCULATORS"));
        LinearLayout c1 = new LinearLayout(this);
        c1.setOrientation(LinearLayout.HORIZONTAL);
        c1.addView(chip("DOF / HYPER", HomeData.CYAN, new Runnable() { public void run() {
            askCalc("Depth of Field", "e.g. 23 2 3  (mm f/ dist_m)", "23 2 3", new PageView.Got() { public void on(String s) { showOut(PhotoTools.dof(s)); } });
        } }));
        c1.addView(chip("ND FILTER", HomeData.VIOLET, new Runnable() { public void run() {
            askCalc("ND Exposure", "e.g. 1/125 6  (shutter stops)", "1/125 6", new PageView.Got() { public void on(String s) { showOut(PhotoTools.nd(FujiAct.this, s)); } });
        } }));
        c1.addView(chip("SUNPATH", HomeData.ORANGE, new Runnable() { public void run() {
            askCalc("Sun Azimuth & Shadow", "HH:MM or blank for now", "", new PageView.Got() { public void on(String s) { showOut(PhotoTools.sunpath(FujiAct.this, s)); } });
        } }));
        body.addView(c1, rowLp());

        LinearLayout c2 = new LinearLayout(this);
        c2.setOrientation(LinearLayout.HORIZONTAL);
        c2.addView(chip("NPF ASTRO", HomeData.BLUE, new Runnable() { public void run() {
            askCalc("NPF Rule (40.2 MP)", "e.g. 16 1.4  (mm f/)", "16 1.4", new PageView.Got() { public void on(String s) { showOut(PhotoTools.npf(s)); } });
        } }));
        c2.addView(chip("TIMELAPSE", HomeData.GREEN, new Runnable() { public void run() {
            askCalc("Timelapse Planner", "fps clip_s interval_s", "24 10 3", new PageView.Got() { public void on(String s) { showOut(PhotoTools.timelapse(s)); } });
        } }));
        body.addView(c2, rowLp());

        outTv = tv("", 11, Metro.TEXT);
        outTv.setFontFeatureSettings("tnum");
        outTv.setBackground(new Glass.Cut(0xFF000000, HomeData.CYAN, Math.round(6 * dp), Math.max(1, Math.round(dp)), 0, 0, 0));
        outTv.setPadding(Math.round(12 * dp), Math.round(10 * dp), Math.round(12 * dp), Math.round(10 * dp));
        outTv.setVisibility(View.GONE);
        body.addView(outTv, rowLp());

        // Film Simulation Recipe Vault
        LinearLayout rHdr = new LinearLayout(this);
        rHdr.setOrientation(LinearLayout.HORIZONTAL);
        rHdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView myTitle = sec("MY RECIPES");
        rHdr.addView(myTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        SubAppChrome.foldHead(this, myTitle, rHdr, "MY RECIPES");
        rHdr.addView(chip("+ NEW", Metro.ACCENT, new Runnable() { public void run() { addRecipeDialog(); } }));
        body.addView(rHdr, rowLp());

        recipeBox = new LinearLayout(this);
        recipeBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(recipeBox);


        // the week's assignment, tonight's stars, the firmware
        body.addView(fsec("THIS WEEK'S ASSIGNMENT"));
        LinearLayout as = card(Metro.LINE);
        as.addView(tv(Fuji.theme(), 14, Metro.BRIGHT));
        final Quests.Q qu = Quests.current(this);
        if (qu != null) {
            TextView qt = tv(("Shoot it at the side quest: " + qu.name), 10, Metro.DIM);
            qt.setPadding(0, Math.round(6 * dp), 0, 0);
            as.addView(qt);
            as.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent(FujiAct.this, QuestAct.class)); } });
        }
        body.addView(as, rowLp());
        String[] st = Prefs.of(this).getBoolean("fjAstro", true) ? Fuji.astroLines(System.currentTimeMillis()) : null;
        if (st != null) {
            body.addView(fsec("STARS TONIGHT"));
            LinearLayout sc = card(Metro.LINE);
            sc.addView(tv(st[0], 14, Metro.BRIGHT));
            for (int i = 1; i < 4 && i < st.length; i++) {
                if (st[i].isEmpty()) continue;
                TextView l = tv(st[i], 10, Metro.SUB);
                l.setPadding(0, Math.round(4 * dp), 0, 0);
                sc.addView(l);
            }
            body.addView(sc, rowLp());
        }
        body.addView(fsec("FIRMWARE"));
        fwBox = card(Metro.LINE);
        body.addView(fwBox, rowLp());
        renderFirmware();

        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        renderRecipes();
        Motion.stagger(body);
    }

    private LinearLayout card(int edge) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(new Glass.Cut(0xFF000000, edge, Math.round(7 * dp), Math.max(1, Math.round(dp)), 0, 0, 0));
        c.setPadding(Math.round(12 * dp), Math.round(10 * dp), Math.round(12 * dp), Math.round(10 * dp));
        return c;
    }

    /** the built-in recipe for the light now: its settings in camera menu order, NEXT for the others, SAVE into the vault */
    private void renderPick() {
        pickBox.removeAllViews();
        final String[] r = picks.get(pick);
        LinearLayout card = card(HomeData.ORANGE);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.addView(tv(r[0].toUpperCase(Locale.UK), 12, HomeData.ORANGE), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(tv(("FOR " + r[1] + (r[1].equals(light) ? " \u00b7 TODAY'S" : "")).toUpperCase(Locale.UK), 10, HomeData.CYAN));
        card.addView(top);
        TextView why = tv(r[2], 10, Metro.DIM);
        why.setPadding(0, Math.round(4 * dp), 0, Math.round(6 * dp));
        card.addView(why);
        for (int i = 3; i + 1 < r.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, Math.round(2 * dp), 0, Math.round(2 * dp));
            row.addView(tv(r[i].toUpperCase(Locale.UK), 10, Metro.DIM), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView val = tv(r[i + 1], 10, Metro.BRIGHT);
            val.setGravity(Gravity.END);
            row.addView(val, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
            card.addView(row);
        }
        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setPadding(0, Math.round(8 * dp), 0, 0);
        acts.addView(chip("NEXT " + (pick + 1) + "/" + picks.size(), Metro.ACCENT, new Runnable() { public void run() { pick = (pick + 1) % picks.size(); renderPick(); } }));
        acts.addView(chip("SAVE TO MY RECIPES", HomeData.GREEN, new Runnable() { public void run() { saveBuiltIn(r); } }));
        card.addView(acts);
        pickBox.addView(card);
    }

    /** a built-in recipe copied into the vault (its settings fitted to the vault's fields), so it can be edited, synced and kept */
    private void saveBuiltIn(String[] r) {
        java.util.HashMap<String, String> m = new java.util.HashMap<String, String>();
        for (int i = 3; i + 1 < r.length; i += 2) m.put(r[i], r[i + 1]);
        ArrayList<FilmRecipeVault.Recipe> list = FilmRecipeVault.load(this);
        for (FilmRecipeVault.Recipe e : list) if (e.name.equalsIgnoreCase(r[0])) { Metro.toast(this, r[0] + " is already saved"); return; }
        String tone = "H " + val(m, "Highlight") + " S " + val(m, "Shadow");
        String color = "Col " + val(m, "Colour") + " \u00b7 Shp " + val(m, "Sharpness") + " \u00b7 Clar " + val(m, "Clarity");
        list.add(0, new FilmRecipeVault.Recipe(r[0], val(m, "Film simulation"), val(m, "Grain"), val(m, "White balance"), val(m, "Dynamic range"), tone, color, r[2]));
        FilmRecipeVault.save(this, list);
        renderRecipes();
        Metro.toast(this, "Saved " + r[0]);
    }

    private static String val(java.util.Map<String, String> m, String k) { String v = m.get(k); return v == null ? "-" : v; }

    private void renderFirmware() {
        fwBox.removeAllViews();
        String[] f = Prefs.of(this).getString("fjFwLatest", "").split("\t", 3);
        if (f.length >= 1 && !f[0].isEmpty()) {
            fwBox.addView(tv("Latest: Ver." + f[0] + (f.length > 1 && !f[1].isEmpty() ? "  (" + f[1] + ")" : ""), 14, Metro.BRIGHT));
            if (f.length > 2) { TextView n = tv(f[2], 10, Metro.SUB); n.setPadding(0, Math.round(4 * dp), 0, 0); fwBox.addView(n); }
            TextView how = tv("YOUR CAMERA'S: HOLD DISP/BACK WHILE SWITCHING IT ON", 10, Metro.DIM);
            how.setPadding(0, Math.round(6 * dp), 0, 0);
            fwBox.addView(how);
        } else fwBox.addView(tv(checking ? "checking\u2026" : "not checked yet", 12, Metro.DIM));
        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setPadding(0, Math.round(8 * dp), 0, 0);
        acts.addView(chip(checking ? "CHECKING\u2026" : "CHECK NOW", Metro.ACCENT, new Runnable() { public void run() { check(); } }));
        acts.addView(chip("FUJIFILM'S PAGE", Metro.SUB, new Runnable() { public void run() {
            try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Fuji.url(FujiAct.this)))); } catch (Throwable t) { Metro.toast(FujiAct.this, "No browser"); }
        } }));
        fwBox.addView(acts);
    }

    private void check() {
        if (checking) return;
        checking = true; renderFirmware();
        new Thread(new Runnable() { public void run() {
            String[] f = null;
            try { f = Fuji.parseFirmware(Bins.get(Fuji.url(FujiAct.this))); } catch (Throwable ignored) { }
            if (f != null) Prefs.of(FujiAct.this).edit().putString("fjFwLatest", f[0] + "\t" + f[1] + "\t" + Fuji.summary(FujiAct.this, f[2], true)).putLong("fjFwAt", System.currentTimeMillis()).apply();
            final boolean ok = f != null;
            runOnUiThread(new Runnable() { public void run() { checking = false; if (!ok) Metro.toast(FujiAct.this, "Couldn't reach Fujifilm's page"); renderFirmware(); } });
        } }).start();
    }

    private void showOut(String s) {
        outTv.setText(s == null || s.isEmpty() ? "No result" : s);
        outTv.setVisibility(View.VISIBLE);
    }

    private void askCalc(String title, String hint, String def, final PageView.Got got) {
        PageView.ask(this, title, hint, def, android.text.InputType.TYPE_CLASS_TEXT, got);
    }

    private void renderRecipes() {
        recipeBox.removeAllViews();
        final ArrayList<FilmRecipeVault.Recipe> list = FilmRecipeVault.load(this);
        for (int i = 0; i < list.size(); i++) {
            final int idx = i;
            final FilmRecipeVault.Recipe r = list.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(new Glass.Cut(0xFF000000, Metro.LINE, Math.round(7 * dp), Math.max(1, Math.round(dp)), 0, 0, 0));
            card.setPadding(Math.round(12 * dp), Math.round(10 * dp), Math.round(12 * dp), Math.round(10 * dp));

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.addView(tv(r.name.toUpperCase(java.util.Locale.ROOT), 12, HomeData.ORANGE), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            top.addView(tv(r.sim, 10, HomeData.CYAN));
            card.addView(top);

            TextView details = tv("WB " + r.wb + "  \u00b7  " + r.dr + "  \u00b7  GRAIN " + r.grain + "\n" + r.tone + "  \u00b7  " + r.color, 10, Metro.SUB);
            details.setPadding(0, Math.round(4 * dp), 0, Math.round(4 * dp));
            card.addView(details);
            if (!r.notes.isEmpty()) {
                TextView nt = tv(r.notes, 10, Metro.DIM);
                nt.setPadding(0, 0, 0, Math.round(6 * dp));
                card.addView(nt);
            }

            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            acts.addView(chip("COPY", Metro.ACCENT, new Runnable() { public void run() {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("recipe", FilmRecipeVault.formatCopy(r)));
                    Metro.toast(FujiAct.this, "Copied " + r.name);
                } catch (Throwable ignored) { }
            } }));
            acts.addView(chip("DELETE", HomeData.RED, new Runnable() { public void run() {
                new Glass(FujiAct.this, true, null).message("Delete Recipe", "Remove " + r.name + "?", new String[]{"Cancel", "Delete"}, new Glass.Pick() {
                    public void on(int w) {
                        if (w == 1) { list.remove(idx); FilmRecipeVault.save(FujiAct.this, list); renderRecipes(); }
                    }
                }).show();
            } }));
            card.addView(acts);
            SubAppChrome.copyOnLongPress(card, this, r.name, FilmRecipeVault.formatCopy(r));
            recipeBox.addView(card, rowLp());
        }
    }

    private void addRecipeDialog() {
        Glass g = new Glass(this, true, null);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(g.px(16), g.px(4), g.px(16), g.px(4));
        final EditText eName = field(g, form, "Recipe name (e.g. Alpine Chrome)");
        final EditText eSim = field(g, form, "Film Sim (Classic Chrome, Reala Ace\u2026)");
        final EditText eWb = field(g, form, "WB & Shift (e.g. Auto R+3 B-4)");
        final EditText eTone = field(g, form, "Tone / Grain / DR (e.g. H-1 S+1 · Weak · DR400)");
        final EditText eNotes = field(g, form, "Notes (optional)");
        g.sheet("New X-T50 Recipe", "XT50 // RECIPE", form, new String[]{"Cancel", "Save"}, new Glass.Pick() {
            public void on(int w) {
                if (w != 1) return;
                String nm = eName.getText().toString().trim();
                if (nm.isEmpty()) return;
                ArrayList<FilmRecipeVault.Recipe> list = FilmRecipeVault.load(FujiAct.this);
                list.add(0, new FilmRecipeVault.Recipe(nm, eSim.getText().toString().trim(), "Weak / Small",
                        eWb.getText().toString().trim(), "DR400", eTone.getText().toString().trim(), "Col +1", eNotes.getText().toString().trim()));
                FilmRecipeVault.save(FujiAct.this, list);
                renderRecipes();
                Metro.toast(FujiAct.this, "Saved " + nm);
            }
        }).show();
    }

    private EditText field(Glass g, LinearLayout form, String hint) {
        EditText e = g.field("");
        e.setHint(hint); e.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = g.px(8);
        form.addView(e, lp);
        return e;
    }

    private View bigBtn(String title, String sub, int col, final Runnable tap) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(Glass.tactileCut(col, Math.round(Glass.CUT * dp), Math.max(1, Math.round(1.2f * dp))));
        b.setPadding(Math.round(12 * dp), Math.round(10 * dp), Math.round(12 * dp), Math.round(10 * dp));
        b.addView(tv(title, 11.5f, col));
        TextView s = tv(sub, 9, Metro.SUB);
        s.setPadding(0, Math.round(2 * dp), 0, 0);
        b.addView(s);
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); tap.run(); } });
        return b;
    }

    private TextView chip(String label, int col, final Runnable tap) {
        TextView t = tv(label, 9.5f, col);
        t.setPadding(Math.round(9 * dp), Math.round(6 * dp), Math.round(9 * dp), Math.round(6 * dp));
        t.setBackground(Glass.tactileCut(HomeTimeline.withA(col, 0xBB), Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Math.round(6 * dp);
        t.setLayoutParams(lp);
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); tap.run(); } });
        return t;
    }

    private TextView sec(String title) {
        TextView t = tv(title, 10, Metro.DIM);
        t.setLetterSpacing(0.12f);
        t.setPadding(0, Math.round(6 * dp), 0, Math.round(6 * dp));
        return t;
    }

    /** a heading that folds the cards under it */
    private TextView fsec(String title) {
        TextView t = sec(title);
        SubAppChrome.foldHead(this, t, title);
        return t;
    }

    private LinearLayout.LayoutParams rowLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Math.round(8 * dp);
        return lp;
    }

    private LinearLayout.LayoutParams wt(boolean left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (left) lp.rightMargin = Math.round(8 * dp);
        return lp;
    }

    private TextView tv(String s, float sp, int col) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(col); t.setTypeface(mono);
        return t;
    }
}
