package com.tokyonight.hud.live;

import android.content.ContentUris;
import android.content.Context;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * A new event from the home timeline: a hold on empty space between the cards opens a sheet at the time held (to the quarter hour, on the day the
 * timeline shows): a title, the start (earlier or later by an hour or a quarter), the length (30 minutes, an hour, two) and "Add". With calendar
 * access the event goes straight into the calendar TN-HUD already uses for moving events (Cal.target), the timeline refreshes and an undo deletes it;
 * without it, or on "Calendar", the calendar app's new-event screen opens filled in (Cal.screen).
 */
final class NewEvent {
    private NewEvent() { }

    static long quarter(long t) { long q = 15 * 60000L; return Math.round(t / (double) q) * q; }

    static String when(long start, int min) {
        java.text.SimpleDateFormat d = new java.text.SimpleDateFormat("EEE d MMM", Locale.UK), h = new java.text.SimpleDateFormat("HH:mm", Locale.UK);
        return d.format(new java.util.Date(start)).toUpperCase(Locale.UK) + "  " + h.format(new java.util.Date(start)) + " - " + h.format(new java.util.Date(start + min * 60000L));
    }

    static void show(final MetroStart ms, final HomeView owner, long at) {
        final Glass g = ms.l.glass();
        final long[] st = {quarter(at)};
        final int[] dur = {60};
        LinearLayout body = new LinearLayout(ms.l);
        body.setOrientation(LinearLayout.VERTICAL);
        final EditText title = g.field("");
        title.setHint("title"); title.setSingleLine(true); Metro.shrinkable(title);
        body.addView(g.padded(title));
        final TextView w = ms.l.tv(when(st[0], dur[0]), 14, Metro.ACCENT);
        w.setPadding(ms.px(18), ms.px(12), ms.px(18), ms.px(6));
        body.addView(w);
        final Runnable upd = new Runnable() { public void run() { w.setText(when(st[0], dur[0])); } };
        body.addView(chips(ms, new String[]{"-1 H", "-15", "+15", "+1 H"}, new int[]{-60, -15, 15, 60}, new Chip() { public void on(int v) { st[0] += v * 60000L; upd.run(); } }));
        body.addView(chips(ms, new String[]{"30 MIN", "1 H", "2 H"}, new int[]{30, 60, 120}, new Chip() { public void on(int v) { dur[0] = v; upd.run(); } }));
        android.app.Dialog d = g.sheet("New event", "TIMELINE", body, new String[]{"Calendar", "Cancel", "Add"}, new Glass.Pick() { public void on(int which) {
            String t = title.getText().toString().trim();
            if (which == 1) return;
            if (t.isEmpty()) t = "Event";
            if (which == 0 || !Cal.can(ms.l)) {                                      // the calendar app's own screen, filled in
                try { ms.l.startActivity(Cal.screen(t, st[0], dur[0], "").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable x) { Metro.toast(ms.l, "No calendar app"); }
                return;
            }
            final long id = Cal.insert(ms.l, t, st[0], dur[0], "");
            if (id < 0) {
                Metro.toast(ms.l, "The calendar refused it; its own screen is open");
                try {
                    ms.l.startActivity(Cal.screen(t, st[0], dur[0], "").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable ignored) { }
                return;
            }
            final Context c = ms.l;
            Undo.offer(ms, "added: " + t + " " + new java.text.SimpleDateFormat("EEE HH:mm", Locale.UK).format(new java.util.Date(st[0])), new Runnable() { public void run() {
                try { c.getContentResolver().delete(ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, id), null, null); } catch (Throwable ignored) { }
                HomeData.momRowsAt = 0; owner.refresh(true);
            } });
            HomeData.momRowsAt = 0;
            owner.refresh(true);
        } });
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
    }

    interface Chip { void on(int v); }

    static View chips(MetroStart ms, String[] labels, final int[] vals, final Chip c) {
        LinearLayout row = new LinearLayout(ms.l);
        row.setPadding(ms.px(14), ms.px(2), ms.px(14), ms.px(4));
        for (int i = 0; i < labels.length; i++) {
            final int v = vals[i];
            TextView t = ms.l.tv(labels[i], 12, Metro.SUB);
            t.setPadding(ms.px(10), ms.px(10), ms.px(10), ms.px(10));
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { x.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); c.on(v); } });
            row.addView(t);
        }
        return row;
    }
}
