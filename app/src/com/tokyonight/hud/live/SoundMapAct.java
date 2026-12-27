package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.HashMap;

/** Music terrain (search "music terrain"; SoundMap): the library as ridgelines, a dot a track; a tap names the track nearest, a
 *  path drawn with a finger becomes a playlist of what it passes, in its order. */
public class SoundMapAct extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        PageView.host(this, new V(this));
    }

    static final class V extends PageView {
        static final float TOP = 34, HIGH = 440, AMP = 46;           // dp: the land's top, its height, how high a hill rises
        ArrayList<SoundMap.Spot> spots; final HashMap<Long, MusicLib.Track> byId = new HashMap<Long, MusicLib.Track>();
        float[][] ground; float[][] at = new float[0][]; String[] artist = new String[0];
        final ArrayList<float[]> path = new ArrayList<float[]>(); ArrayList<Integer> picked = new ArrayList<Integer>();
        int named = -1; boolean drawing; float x0, y0; String said;
        final Path line = new Path(); android.graphics.Bitmap land; int landAcc;

        V(Context c) { super(c); load(); }

        void load() {
            final Context c = getContext().getApplicationContext();
            Bg.run(new Runnable() { public void run() {
                final HashMap<Long, MusicLib.Track> m = new HashMap<Long, MusicLib.Track>(); final ArrayList<SoundMap.Spot> S = SoundMap.read(c, m); final float[][] g = SoundMap.ground(S);
                post(new Runnable() { public void run() { byId.clear(); byId.putAll(m); spots = S; ground = g; land = null; at = new float[0][]; invalidate(); } });
            } });
        }

        float left() { return 34 * dp; }
        float wide(float w) { return w - left() - 14 * dp; }
        float ground(float y) { return (TOP + AMP + y * (HIGH - AMP)) * dp; }

        /** the ridgelines, north to south, each hiding what lies behind it; drawn once into an image */
        void land(Canvas c, float w) {
            if (land == null || land.getWidth() != (int) w || landAcc != Metro.ACCENT) {
                land = android.graphics.Bitmap.createBitmap((int) w, Math.round((TOP + HIGH + 4) * dp), android.graphics.Bitmap.Config.ARGB_8888); landAcc = Metro.ACCENT;
                Canvas k = new Canvas(land); float l = left(), ww = wide(w);
                for (int r = 0; r < SoundMap.ROWS; r++) {
                    float base = ground((r + 0.5f) / SoundMap.ROWS), hi = 0;
                    line.reset();
                    for (int i = 0; i < SoundMap.COLS; i++) {
                        float x = l + ww * i / (SoundMap.COLS - 1), y = base - ground[r][i] * AMP * dp;
                        hi = Math.max(hi, ground[r][i]);
                        if (i == 0) line.moveTo(x, y);
                        else line.lineTo(x, y);
                    }
                    Path fill = new Path(line); fill.lineTo(l + ww, base + 12 * dp); fill.lineTo(l, base + 12 * dp); fill.close();
                    q.setStyle(Paint.Style.FILL); q.setColor(0xFF000000); k.drawPath(fill, q);
                    q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1f, 0.8f * dp)); q.setColor(HomeTimeline.withA(Metro.ACCENT, Math.round(0x38 + 0x90 * hi))); k.drawPath(line, q);
                }
            }
            q.setAlpha(255); c.drawBitmap(land, 0, 0, q);
            if (at.length != spots.size() || at.length > 0 && at[0][2] != w) {
                at = new float[spots.size()][]; artist = new String[at.length];
                for (int i = 0; i < at.length; i++) {
                    SoundMap.Spot s = spots.get(i);
                    at[i] = new float[]{left() + wide(w) * s.x, ground(s.y) - SoundMap.height(ground, s.x, s.y) * AMP * dp, w};
                    artist[i] = Mix.key(s.artist);
                }
            }
        }

        @Override float draw(Canvas c, float w) {
            header(c, "MUSIC TERRAIN");
            float m = 16 * dp;
            if (spots == null) return DeckCards.state(c, q, dp, w, 20 * dp, "READING", "Your library, its keys and tempos");
            if (spots.isEmpty()) {
                float y = DeckCards.state(c, q, dp, w, 20 * dp, "NO LAND YET", said != null ? said : KeyLib.running ? KeyLib.line() : "The land is made of your tracks' keys and tempos, worked out on the phone. It takes a while the first time and runs in the background.");
                if (KeyLib.running) { postInvalidateDelayed(3000); button(c, "LOOK AGAIN", m, y + 8 * dp, Metro.ACCENT, new Runnable() { public void run() { load(); } }); }
                else solid(c, "ANALYSE MY MUSIC", m, y + 8 * dp, new Runnable() { public void run() { said = KeyLib.start(getContext()); } });
                return y + 60 * dp;
            }
            land(c, w);
            for (int t : new int[]{70, 80, 90, 100, 110, 120, 130}) text(c, String.valueOf(t), left() + wide(w) * SoundMap.east(t), 20 * dp, 10, Metro.DIM, t == 70 ? Paint.Align.LEFT : Paint.Align.CENTER, true);
            text(c, "BPM", w - 14 * dp, 20 * dp, 10, Metro.DIM, Paint.Align.RIGHT, true);
            for (int k = 1; k <= 12; k++) text(c, k + "", 24 * dp, ground((k - 0.5f) / 12) + 3 * dp, 10, Metro.DIM, Paint.Align.RIGHT, true);
            q.setStyle(Paint.Style.FILL);
            for (int i = 0; i < at.length; i++) {
                q.setColor(HomeTimeline.withA(Metro.TEXT, spots.get(i).plays > 0 ? 0xAA : 0x55));
                c.drawCircle(at[i][0], at[i][1], (spots.get(i).plays > 4 ? 2.2f : 1.4f) * dp, q);
            }
            if (path.size() > 1) {
                line.reset(); for (int i = 0; i < path.size(); i++) if (i == 0) line.moveTo(path.get(i)[0], path.get(i)[1]); else line.lineTo(path.get(i)[0], path.get(i)[1]);
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(2 * dp); q.setColor(HomeData.ORANGE); c.drawPath(line, q);
            }
            q.setStyle(Paint.Style.FILL); q.setColor(HomeData.ORANGE);
            for (int i : picked) c.drawCircle(at[i][0], at[i][1], 4 * dp, q);
            if (named >= 0) { q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(1.5f * dp); q.setColor(HomeData.CYAN); c.drawCircle(at[named][0], at[named][1], 7 * dp, q); }

            float y = (TOP + HIGH + 26) * dp;
            if (named >= 0) {
                SoundMap.Spot s = spots.get(named);
                row(c, s.title, m, y, 16, Metro.TEXT, false, s.cam + " \u00b7 " + Math.round(s.bpm) + " bpm", 10, Metro.SUB, w);
                text(c, s.artist + (s.plays > 0 ? " \u00b7 played " + s.plays + (s.plays == 1 ? " time" : " times") : ""), m, y + 18 * dp, 12, Metro.SUB, Paint.Align.LEFT, true);
                y += 46 * dp;
            } else if (picked.isEmpty()) {
                y = wrap(c, said != null ? said : "Draw a path across the land: it becomes a playlist, in that order. East is faster, up and down are keys that mix, hills are what you play most. Tap for a track.", m, y, w - 2 * m, 13, Metro.SUB, false) + 10 * dp;
                text(c, spots.size() + " TRACKS \u00b7 " + KeyLib.db.size() + " ANALYSED", m, y, 10, Metro.DIM, Paint.Align.LEFT, true);
                y += 20 * dp;
            }
            if (!picked.isEmpty() && !drawing) {
                final ArrayList<MusicLib.Track> list = tracks();
                text(c, list.size() + " TRACKS \u00b7 " + KeyLib.minutes(list) + " MIN", m, y, 10, Metro.ACCENT, Paint.Align.LEFT, true);
                float x = solid(c, "PLAY IT", m, y + 12 * dp, new Runnable() { public void run() {
                    said = "Drawn " + Day.hm(System.currentTimeMillis()) + ": " + (KeyLib.publish(getContext(), "Drawn " + Day.hm(System.currentTimeMillis()).replace(':', '.'), list).isEmpty() ? "Android didn't take the playlist." : "the playlist is in your music app.");
                    Metro.toast(getContext(), said);
                } });
                button(c, "CLEAR", x + 10 * dp, y + 12 * dp, Metro.SUB, new Runnable() { public void run() { clear(); } });
                y += 74 * dp;
                for (int i = 0; i < picked.size(); i++) {
                    SoundMap.Spot s = spots.get(picked.get(i));
                    row(c, (i + 1) + "  " + s.title, m, y, 14, Metro.TEXT, false, s.cam + " " + Math.round(s.bpm), 10, Metro.SUB, w);
                    y += 26 * dp;
                }
            }
            return y;
        }

        ArrayList<MusicLib.Track> tracks() {
            ArrayList<MusicLib.Track> L = new ArrayList<MusicLib.Track>();
            for (int i : picked) { MusicLib.Track t = byId.get(spots.get(i).id); if (t != null) L.add(t); }
            return L;
        }

        void clear() { path.clear(); picked = new ArrayList<Integer>(); named = -1; said = null; invalidate(); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            boolean on = spots != null && !spots.isEmpty() && at.length > 0;
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN && on && e.getY() > TOP * dp && e.getY() < (TOP + HIGH) * dp && e.getX() > left() - 6 * dp) {
                getParent().requestDisallowInterceptTouchEvent(true);     // a path, not a scroll
                clear(); drawing = true; x0 = e.getX(); y0 = e.getY(); path.add(new float[]{x0, y0});
                return true;
            }
            if (!drawing) return super.onTouchEvent(e);
            if (act == MotionEvent.ACTION_MOVE) {
                for (int h = 0; h < e.getHistorySize(); h++) path.add(new float[]{e.getHistoricalX(h), e.getHistoricalY(h)});
                path.add(new float[]{e.getX(), e.getY()});
                if (Math.hypot(e.getX() - x0, e.getY() - y0) > ViewConfiguration.get(getContext()).getScaledTouchSlop() || picked.size() > 0) {
                    int was = picked.size(); picked = SoundMap.along(path, at, artist, 20 * dp, 34 * dp, 40);
                    if (picked.size() > was) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                }
                invalidate();
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                drawing = false;
                if (picked.isEmpty()) {                                    // a tap: the track nearest
                    float best = 40 * dp; path.clear();
                    for (int i = 0; i < at.length; i++) { float d = (float) Math.hypot(at[i][0] - e.getX(), at[i][1] - e.getY()); if (d < best) { best = d; named = i; } }
                } else MetroFx.haptic(this, 0);
                invalidate();
            }
            return true;
        }
    }
}
