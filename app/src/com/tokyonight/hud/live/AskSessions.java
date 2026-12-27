package com.tokyonight.hud.live;

import android.view.ViewGroup;
import android.widget.LinearLayout;

/**
 * The conversations kept on the phone: the one that goes on after a restart, and the earlier ones to go back to.
 */
final class AskSessions {
    private final AskAct talk;
    AskSessions(AskAct talk) { this.talk = talk; }

    // ---------------------------------------------------------------- multi-session thread switcher
    java.io.File sessionsArchive() { return new java.io.File(talk.getFilesDir(), "ask_sessions.json"); }

    void archiveCurrentThread() {
        if (talk.turns.isEmpty()) return;
        try {
            org.json.JSONArray arr = sessionsArchive().exists() ? new org.json.JSONArray(Uni.read(sessionsArchive())) : new org.json.JSONArray();
            org.json.JSONArray T = new org.json.JSONArray();
            for (AskAct.Turn t : talk.turns) T.put(new org.json.JSONObject().put("q", t.q).put("a", t.a).put("sys", t.sys == null ? "" : t.sys).put("spoken", t.spoken));
            String title = talk.turns.get(0).q;
            if (title.length() > 36) title = title.substring(0, 35) + "\u2026";
            org.json.JSONObject entry = new org.json.JSONObject().put("title", title).put("at", System.currentTimeMillis()).put("turns", T);
            org.json.JSONArray next = new org.json.JSONArray().put(entry);
            for (int i = 0; i < arr.length() && next.length() < 12; i++) next.put(arr.get(i));
            java.io.FileOutputStream o = new java.io.FileOutputStream(sessionsArchive());
            o.write(next.toString().getBytes("UTF-8")); o.close();
        } catch (Throwable ignored) { }
    }

    void showSessions() {
        try {
            final org.json.JSONArray arr = sessionsArchive().exists() ? new org.json.JSONArray(Uni.read(sessionsArchive())) : new org.json.JSONArray();
            if (arr.length() == 0) { Metro.toast(talk, "No archived threads yet — tap NEW after a chat to save it."); return; }
            final float dp = talk.getResources().getDisplayMetrics().density;
            final Glass gl = new Glass(talk, true, null);
            final LinearLayout col = new LinearLayout(talk);
            col.setOrientation(LinearLayout.VERTICAL);
            final android.app.Dialog[] dlgRef = new android.app.Dialog[1];
            for (int i = 0; i < arr.length(); i++) {
                final int idx = i;
                org.json.JSONObject o = arr.getJSONObject(i);
                int n = o.optJSONArray("turns") == null ? 0 : o.optJSONArray("turns").length();
                String lbl = o.optString("title", "Thread") + "  (" + n + ")";
                LinearLayout row = new LinearLayout(talk);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(Math.round(8 * dp), Math.round(8 * dp), Math.round(4 * dp), Math.round(8 * dp));
                android.widget.TextView tv = new android.widget.TextView(talk);
                tv.setText(lbl);
                tv.setTextColor(Metro.TEXT);
                tv.setTypeface(MetroShade.mono(talk));
                tv.setTextSize(12f);
                tv.setSingleLine(true);
                tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tv.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View v0) {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    openArchivedThread(idx);
                } });
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                android.widget.TextView del = new android.widget.TextView(talk);
                del.setText("\u00d7");
                del.setTextColor(HomeData.RED);
                del.setTypeface(MetroShade.mono(talk));
                del.setTextSize(14f);
                del.setPadding(Math.round(12 * dp), Math.round(4 * dp), Math.round(12 * dp), Math.round(4 * dp));
                del.setBackground(Glass.tactileCut(HomeData.RED, Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
                del.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View v0) {
                    MetroFx.haptic(v0, MetroFx.TICK);
                    deleteArchivedThread(idx);
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    showSessions();
                } });
                row.addView(del);
                col.addView(row);
            }
            dlgRef[0] = gl.sheet("Saved Threads", "GHOST // SESSIONS", col, new String[]{"Clear all", "Close"}, new Glass.Pick() {
                public void on(int w) {
                    if (w == 0) {
                        sessionsArchive().delete();
                        Metro.toast(talk, "Cleared all saved threads");
                    }
                }
            });
            dlgRef[0].show();
        } catch (Throwable ignored) { }
    }

    void openArchivedThread(int w) {
        try {
            org.json.JSONArray arr = sessionsArchive().exists() ? new org.json.JSONArray(Uni.read(sessionsArchive())) : new org.json.JSONArray();
            if (w < 0 || w >= arr.length()) return;
            if (!talk.turns.isEmpty()) archiveCurrentThread();
            org.json.JSONObject sel = arr.getJSONObject(w);
            org.json.JSONArray T = sel.getJSONArray("turns");
            talk.turns.clear(); talk.resetMsgs();
            for (int i = 0; i < T.length(); i++) {
                org.json.JSONObject x = T.getJSONObject(i);
                AskAct.Turn t = new AskAct.Turn(); t.q = x.optString("q"); t.a = x.optString("a");
                t.sys = x.optString("sys").isEmpty() ? null : x.optString("sys");
                t.spoken = x.optBoolean("spoken"); t.done = true;
                talk.turns.add(t);
                talk.remember(t.q, t.a);
            }
            save(); talk.redraw();
        } catch (Throwable ignored) { }
    }

    void deleteArchivedThread(int idx) {
        try {
            org.json.JSONArray arr = sessionsArchive().exists() ? new org.json.JSONArray(Uni.read(sessionsArchive())) : new org.json.JSONArray();
            org.json.JSONArray next = new org.json.JSONArray();
            for (int i = 0; i < arr.length(); i++) if (i != idx) next.put(arr.get(i));
            if (next.length() == 0) { sessionsArchive().delete(); return; }
            java.io.FileOutputStream o = new java.io.FileOutputStream(sessionsArchive());
            o.write(next.toString().getBytes("UTF-8")); o.close();
        } catch (Throwable ignored) { }
    }

    // ---------------------------------------------------------------- the session: kept on the phone, back after a restart

    java.io.File sessionFile() { return new java.io.File(talk.getFilesDir(), "ask_session.json"); }

    synchronized void save() {
        try {
            org.json.JSONArray T = new org.json.JSONArray();
            for (int i = Math.max(0, talk.turns.size() - 40); i < talk.turns.size(); i++) {
                AskAct.Turn t = talk.turns.get(i);
                T.put(new org.json.JSONObject().put("q", t.q).put("a", t.a).put("sys", t.sys == null ? "" : t.sys).put("spoken", t.spoken)
                        .put("open", t.act != null && !t.ran));
            }
            org.json.JSONArray M = new org.json.JSONArray();
            for (int i = 0; i < talk.msgs.length(); i++) if (i == 0 || i > talk.msgs.length() - 24) M.put(talk.msgs.get(i));   // the system line and the last turns
            java.io.FileOutputStream o = new java.io.FileOutputStream(sessionFile());
            o.write(new org.json.JSONObject().put("turns", T).put("msgs", M).toString().getBytes("UTF-8")); o.close();
        } catch (Throwable ignored) { }
    }

    boolean load() {
        try {
            java.io.File f = sessionFile();
            if (!f.exists()) return false;
            org.json.JSONObject o = new org.json.JSONObject(Uni.read(f));
            org.json.JSONArray T = o.getJSONArray("turns"), M = o.getJSONArray("msgs");
            for (int i = 0; i < T.length(); i++) {
                org.json.JSONObject x = T.getJSONObject(i);
                AskAct.Turn t = new AskAct.Turn(); t.q = x.optString("q"); t.a = x.optString("a"); t.sys = x.optString("sys").isEmpty() ? null : x.optString("sys");
                t.spoken = x.optBoolean("spoken"); t.done = true;
                if (x.optBoolean("open")) t.a += "\n(not done: ask again to do it)";   // a confirmation never survives a restart
                talk.turns.add(t);
            }
            for (int i = 0; i < M.length(); i++) talk.msgs.put(M.get(i));
            if (talk.msgs.length() > 0 && "system".equals(talk.msgs.getJSONObject(0).optString("role")))   // the persona and the clock as they are now
                talk.msgs.put(0, new org.json.JSONObject().put("role", "system").put("content", Ask.preamble(talk)));
            return talk.msgs.length() > 0;
        } catch (Throwable t) { return false; }
    }

    void clearSession() {
        archiveCurrentThread();
        talk.spar = null; Prefs.of(talk).edit().remove("askSpar").apply();
        talk.turns.clear(); talk.resetMsgs(); talk.state = null;
        sessionFile().delete();
        talk.redraw();
    }
}
