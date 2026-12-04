package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/** The shopping list (search "shopping list"; Shopping): tap a thing when it's in the basket, ADD for one by hand. */
public class ShopAct extends Activity {
    V v;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        v = new V(this);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);   // a long list scrolls
        sv.setFillViewport(true); sv.setBackgroundColor(0xFF000000);
        sv.addView(v);
        setContentView(sv);
    }

    @Override protected void onResume() { super.onResume(); v.requestLayout(); v.invalidate(); }

    void addDialog() {
        final android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true); e.setHint("milk, 2 lemons…");
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        android.widget.FrameLayout f = new android.widget.FrameLayout(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        f.setPadding(pad, pad / 2, pad, 0); f.addView(e);
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setTitle("Add to the list").setView(f)
                .setPositiveButton("Add", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface di, int w) {
                    for (String s : e.getText().toString().split(",")) Shopping.add(ShopAct.this, s, "");
                    v.requestLayout(); v.invalidate();
                } }).setNegativeButton("Cancel", null).show();
    }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();   // {RectF, item or "+add"}

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); }

        @Override protected void onMeasure(int ws, int hs) {
            int n = Shopping.list(getContext()).size();
            setMeasuredDimension(MeasureSpec.getSize(ws), Math.max(MeasureSpec.getSize(hs), (int) ((200 + 48 * n) * dp)));
        }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) {
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(al);
            c.drawText(s, x, y, q);
        }

        @Override protected void onDraw(Canvas c) {
            hits.clear();
            float w = getWidth(), m = 16 * dp, y = 40 * dp;
            int acc = Metro.ACCENT;
            text(c, "TN-HUD // SHOPPING", m, y, 11, acc, Paint.Align.LEFT, true);
            ArrayList<String[]> L = Shopping.list(getContext());
            y += 44 * dp;
            text(c, L.isEmpty() ? "nothing to get" : L.size() + (L.size() == 1 ? " thing" : " things"), m, y, 30, 0xFFFFFFFF, Paint.Align.LEFT, false);
            y += 34 * dp;
            for (String[] f : L) {
                RectF r = new RectF(0, y - 8 * dp, w, y + 40 * dp);
                text(c, f[0], m, y + 20 * dp, 18, 0xFFFFFFFF, Paint.Align.LEFT, false);
                String sub = f[1].isEmpty() ? "" : "FOR " + f[1].toUpperCase(Locale.getDefault());
                if (!sub.isEmpty()) text(c, sub, w - m, y + 20 * dp, 10, 0x99FFFFFF, Paint.Align.RIGHT, true);
                q.setColor(0x22FFFFFF); c.drawRect(m, y + 38 * dp, w - m, y + 38 * dp + Math.max(1, dp), q);
                hits.add(new Object[]{r, f[0]});
                y += 48 * dp;
            }
            y += 16 * dp;
            q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
            RectF a = new RectF(m, y, m + q.measureText("+ ADD") + 24 * dp, y + 34 * dp);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(dp); q.setColor(acc); c.drawRect(a, q);
            text(c, "+ ADD", a.left + 12 * dp, a.top + 22 * dp, 12, acc, Paint.Align.LEFT, true);
            hits.add(new Object[]{a, "+add"});
            text(c, "TAP A THING ONCE IT'S IN THE BASKET", m, a.bottom + 28 * dp, 10, 0x77FFFFFF, Paint.Align.LEFT, true);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            for (Object[] h : hits) {
                if (!((RectF) h[0]).contains(e.getX(), e.getY())) continue;
                String s = (String) h[1];
                if (s.equals("+add")) addDialog();
                else { Shopping.remove(getContext(), s); MetroFx.haptic(this, 0); requestLayout(); invalidate(); }
                break;
            }
            return true;
        }
    }
}
