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

/**
 * Fujifilm X-T50 Field Companion: unifies PhotoTools calculators (DOF, ND+Bulb, Sunpath, NPF,
 * Timelapse, Open-Meteo Golden/Blue Hour), MeterAct, ExifFrameAct, and the X-T50 Film Simulation
 * Recipe Vault (two-way Obsidian sync).
 */
public class PhotoDeckAct extends Activity implements App.FullBleed {
    private float dp;
    private Typeface mono;
    private LinearLayout recipeBox;
    private TextView outTv;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        MetroShade.fonts(this);
        mono = MetroShade.mono(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        SubAppChrome.pad(root, 16, 14, 16, 12);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.addView(tv("TN-HUD // X-T50 FIELD DECK", 11, HomeData.ORANGE), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView sync = chip("SYNC OBSIDIAN", HomeData.GREEN, new Runnable() { public void run() {
            new Thread(new Runnable() { public void run() {
                final String msg = FilmRecipeVault.syncObsidian(PhotoDeckAct.this);
                runOnUiThread(new Runnable() { public void run() { Metro.toast(PhotoDeckAct.this, msg); renderRecipes(); } });
            } }, "xt50-sync").start();
        } });
        hdr.addView(sync);
        root.addView(hdr);

        TextView sub = tv("40.2 MP APS-C (1.5x)  \u00b7  TOOLS & FILM RECIPES", 9.5f, Metro.DIM);
        sub.setPadding(0, Math.round(2 * dp), 0, Math.round(10 * dp));
        root.addView(sub);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, Math.round(28 * dp));

        // Quick Launch Row: Light Meter, EXIF Frame, Golden Hour
        LinearLayout qRow = new LinearLayout(this);
        qRow.setOrientation(LinearLayout.HORIZONTAL);
        qRow.addView(bigBtn("LIGHT METER", "EV \u00b7 BULB", HomeData.ORANGE, new Runnable() { public void run() {
            try { startActivity(new Intent(PhotoDeckAct.this, MeterAct.class)); } catch (Throwable ignored) { }
        } }), wt(true));
        qRow.addView(bigBtn("GOLDEN HOUR", "LIVE LIGHT", HomeData.CYAN, new Runnable() { public void run() {
            outTv.setText("Fetching Open-Meteo light forecast\u2026");
            outTv.setVisibility(View.VISIBLE);
            new Thread(new Runnable() { public void run() {
                final String res = PhotoTools.lightForecast();
                runOnUiThread(new Runnable() { public void run() { outTv.setText(res); } });
            } }, "xt50-light").start();
        } }), wt(false));
        body.addView(qRow, rowLp());

        // Calculators Grid
        body.addView(sec("FIELD CALCULATORS"));
        LinearLayout c1 = new LinearLayout(this);
        c1.setOrientation(LinearLayout.HORIZONTAL);
        c1.addView(chip("DOF / HYPER", HomeData.CYAN, new Runnable() { public void run() {
            askCalc("Depth of Field", "e.g. 23 2 3  (mm f/ dist_m)", "23 2 3", new PageView.Got() { public void on(String s) { showOut(PhotoTools.dof(s)); } });
        } }));
        c1.addView(chip("ND FILTER", HomeData.VIOLET, new Runnable() { public void run() {
            askCalc("ND Exposure", "e.g. 1/125 6  (shutter stops)", "1/125 6", new PageView.Got() { public void on(String s) { showOut(PhotoTools.nd(PhotoDeckAct.this, s)); } });
        } }));
        c1.addView(chip("SUNPATH", HomeData.ORANGE, new Runnable() { public void run() {
            askCalc("Sun Azimuth & Shadow", "HH:MM or blank for now", "", new PageView.Got() { public void on(String s) { showOut(PhotoTools.sunpath(PhotoDeckAct.this, s)); } });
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
        rHdr.addView(sec("X-T50 FILM RECIPES"), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rHdr.addView(chip("+ NEW", Metro.ACCENT, new Runnable() { public void run() { addRecipeDialog(); } }));
        body.addView(rHdr, rowLp());

        recipeBox = new LinearLayout(this);
        recipeBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(recipeBox);

        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        renderRecipes();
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
                    Metro.toast(PhotoDeckAct.this, "Copied " + r.name);
                } catch (Throwable ignored) { }
            } }));
            acts.addView(chip("DELETE", HomeData.RED, new Runnable() { public void run() {
                new Glass(PhotoDeckAct.this, true, null).message("Delete Recipe", "Remove " + r.name + "?", new String[]{"Cancel", "Delete"}, new Glass.Pick() {
                    public void on(int w) {
                        if (w == 1) { list.remove(idx); FilmRecipeVault.save(PhotoDeckAct.this, list); renderRecipes(); }
                    }
                }).show();
            } }));
            card.addView(acts);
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
                ArrayList<FilmRecipeVault.Recipe> list = FilmRecipeVault.load(PhotoDeckAct.this);
                list.add(0, new FilmRecipeVault.Recipe(nm, eSim.getText().toString().trim(), "Weak / Small",
                        eWb.getText().toString().trim(), "DR400", eTone.getText().toString().trim(), "Col +1", eNotes.getText().toString().trim()));
                FilmRecipeVault.save(PhotoDeckAct.this, list);
                renderRecipes();
                Metro.toast(PhotoDeckAct.this, "Saved " + nm);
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
        b.setBackground(new Glass.Cut(0xFF000000, col, Math.round(7 * dp), Math.max(1, Math.round(1.2f * dp)), 0, 0, 0));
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
        t.setBackground(new Glass.Cut(0xFF000000, HomeTimeline.withA(col, 0x99), Math.round(4 * dp), Math.max(1, Math.round(dp)), 0, 0, 0));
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
