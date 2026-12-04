package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Bills and due dates (pref mindBills, with the on-device model). A notification from any app whose words look like a
 * bill (due, Rechnung, fällig, Lastschrift, invoice, payment…) is read once by the on-device model for payee, amount and
 * due date; secret and lock-hidden notifications never are. Kept as pref bills "epochDay\tpayee\tamount\n" (past ones
 * drop off). Two days before (from 09:00) one notification reminds; the home clock tile counts down the next one
 * within a week, and Ask knows them. Nothing leaves the phone.
 */
final class Bills {
    private Bills() { }
    static final int NOTE_ID = 4792;
    static final Pattern WORDS = Pattern.compile("(?iu)\\b(due|bill|invoice|statement|payment|pay by|direct debit|amount|rechnung|fällig|faellig|zahlung|zahlbar|"
            + "lastschrift|abbuchung|mahnung|zahlungserinnerung|beitrag|abrechnung|betrag|überweis|forfall|faktura|regning)");
    static final java.util.Set<String> looked = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
    static final java.util.Map<String, Long> lastByKey = java.util.Collections.synchronizedMap(new java.util.HashMap<String, Long>());
    static final ArrayList<Object[]> queue = new ArrayList<Object[]>();   // {Context, id, app, title, text, kind}
    static volatile boolean running;

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    /** every Link push: notifications that look like bills, payments (Spend) or deliveries (Returns) go to the model, one
     *  worker for all three */
    static void seen(Context c) {
        boolean bills = Mind.on(c, "mindBills"), spend = Mind.on(c, "mindSpend"), ret = Mind.on(c, "mindReturns");
        if (!bills && !spend && !ret) return;
        for (int i = 0; i < Link.nKey.length; i++) {
            if ((i < Link.nVis.length && Link.nVis[i] < 0) || Link.hiddenOnLock(c, i)) continue;
            if (i < Link.nPkg.length && c.getPackageName().equals(Link.nPkg[i])) continue;   // not our own reminders
            if (i < Link.nClear.length && !Link.nClear[i]) continue;     // ongoing ones (players, downloads, navigation, calls) update all the time: never bills
            String title = i < Link.nTitle.length && Link.nTitle[i] != null ? Link.nTitle[i] : "", text = i < Link.nText.length && Link.nText[i] != null ? Link.nText[i] : "";
            String all = title + " " + text;
            if (all.trim().length() < 12) continue;
            String app = i < Link.nApp.length ? Link.nApp[i] : "";
            for (String kind : new String[]{"bill", "spend", "ret"}) {
                boolean want = kind.equals("bill") ? bills && WORDS.matcher(all).find() : kind.equals("spend") ? spend && Spend.match(all) : ret && Returns.WORDS.matcher(all).find();
                if (!want) continue;
                String id = kind + "\u0001" + Link.nKey[i] + "\u0001" + all.hashCode(), byKey = kind + "\u0001" + Link.nKey[i];
                Long lastK = lastByKey.get(byKey);
                if (lastK != null && System.currentTimeMillis() - lastK < 6 * 3600000L) continue;   // an updating notification is read once in 6 h
                if (!looked.add(id)) continue;
                lastByKey.put(byKey, System.currentTimeMillis());
                if (looked.size() > 900) looked.clear();
                if (lastByKey.size() > 900) lastByKey.clear();
                synchronized (queue) { queue.add(new Object[]{c.getApplicationContext(), id, app, title, text, kind}); }
            }
            if (!queue.isEmpty() && !running) { running = true; new Thread(new Runnable() { public void run() { work(); } }, "mind-bills").start(); }
        }
    }

    static void work() {
        while (true) {
            Object[] q;
            synchronized (queue) { if (queue.isEmpty()) { running = false; return; } q = queue.remove(0); }
            try {
                String k = (String) q[5];
                if (k.equals("bill")) look((Context) q[0], (String) q[2], (String) q[3], (String) q[4]);
                else if (k.equals("spend")) Spend.look((Context) q[0], (String) q[2], (String) q[3], (String) q[4]);
                else Returns.look((Context) q[0], (String) q[2], (String) q[3], (String) q[4]);
            } catch (Throwable ignored) { }
        }
    }

    static void look(final Context c, String app, String title, String text) throws Exception {
        if (!Mind.ready(c)) return;
        String sys = "You read one phone notification." + " Is it a bill, invoice, direct debit or payment the user must make or that will be "
                + "taken from their account, with a due or collection date? Output JSON only: bill (true/false), payee (who is paid, short), amount (with currency, "
                + "like \"€54.20\", or empty), due (the due date as ISO date like 2026-12-15, or empty). Receipts for payments already made are not bills.";
        sys += "\nNow: " + Brain.now() + ".";   // last, so the start of the prompt stays the same and the model reuses its cache
        org.json.JSONObject p = new org.json.JSONObject()
                .put("bill", new org.json.JSONObject().put("type", "boolean"))
                .put("payee", new org.json.JSONObject().put("type", "string"))
                .put("amount", new org.json.JSONObject().put("type", "string"))
                .put("due", new org.json.JSONObject().put("type", "string"));
        org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", p).put("required", new org.json.JSONArray().put("bill").put("due"));
        org.json.JSONArray m = new org.json.JSONArray()
                .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                .put(new org.json.JSONObject().put("role", "user").put("content", (app == null || app.isEmpty() ? "" : "App: " + app + "\n") + title + "\n" + text));
        org.json.JSONObject r = new org.json.JSONObject(Ask.complete(c, m, schema, 90));
        if (!r.optBoolean("bill", false)) return;
        String due = r.optString("due", "").trim();
        int day = isoDay(due);
        if (day < Days.day(System.currentTimeMillis()) || day > Days.day(System.currentTimeMillis()) + 120) return;
        final String payee = Bonds.clean(r.optString("payee", "")).isEmpty() ? (app == null ? "bill" : app) : Bonds.clean(r.optString("payee", ""));
        final String amount = Bonds.clean(r.optString("amount", ""));
        if (add(c, day, payee, amount))
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() {
                Metro.toast(c, "Bill kept: " + payee + (amount.isEmpty() ? "" : " " + amount));
            } });
    }

    /** "2026-12-15" as an epoch day, or -1 */
    static int isoDay(String s) {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
            return Days.day(f.parse(s.substring(0, 10)).getTime() + 12 * 3600000L);
        } catch (Throwable t) { return -1; }
    }

    /** {epoch day, payee, amount}, soonest first, today and later */
    static ArrayList<String[]> list(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        int today = Days.day(System.currentTimeMillis());
        for (String ln : sp(c).getString("bills", "").split("\n")) {
            String[] f = ln.split("\t", -1);
            try { if (f.length >= 3 && Integer.parseInt(f[0]) >= today) L.add(f); } catch (NumberFormatException ignored) { }
        }
        java.util.Collections.sort(L, new java.util.Comparator<String[]>() { public int compare(String[] a, String[] b) { return Integer.parseInt(a[0]) - Integer.parseInt(b[0]); } });
        return L;
    }

    static synchronized boolean add(Context c, int day, String payee, String amount) {
        ArrayList<String[]> L = list(c);
        for (String[] f : L) if (f[0].equals(String.valueOf(day)) && f[1].equalsIgnoreCase(payee)) return false;
        L.add(new String[]{String.valueOf(day), payee, amount});
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, L.size() - 40); i < L.size(); i++) b.append(L.get(i)[0]).append('\t').append(L.get(i)[1]).append('\t').append(L.get(i)[2]).append('\n');
        sp(c).edit().putString("bills", b.toString()).apply();
        tileAt = 0;
        return true;
    }

    static String when(int day) {
        int d = day - Days.day(System.currentTimeMillis());
        if (d <= 0) return "today";
        if (d == 1) return "tomorrow";
        return "in " + d + " d";
    }

    /** AlertJob: two days before (or less, if it was found late), from 09:00, once per bill */
    static void remind(Context c) {
        if (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) < 9) return;
        SharedPreferences p = sp(c);
        String told = p.getString("billTold", "");
        int today = Days.day(System.currentTimeMillis());
        for (String[] f : list(c)) {
            int day = Integer.parseInt(f[0]);
            if (day - today > 2) break;
            String id = f[0] + "|" + f[1];
            if (told.contains("\n" + id + "\n")) continue;
            told = ("\n" + id + "\n" + told);
            if (told.length() > 2000) told = told.substring(0, 2000);
            Alerts.notify(c, NOTE_ID + (id.hashCode() & 0xFF), "Due " + when(day) + ": " + f[1] + (f[2].isEmpty() ? "" : " " + f[2]), "Kept from a notification. Pay it, or check it's a direct debit.");
        }
        p.edit().putString("billTold", told).apply();
    }

    static String tileVal; static long tileAt;

    /** the home clock tile: "due in 3 d · stadtwerke €54.20" within a week, else null; cached for a minute */
    static String line(Context c) {
        long t = System.currentTimeMillis();
        if (t - tileAt < 60000) return tileVal;
        tileAt = t; tileVal = null;
        ArrayList<String[]> L = list(c);
        if (!L.isEmpty() && Integer.parseInt(L.get(0)[0]) - Days.day(t) <= 7)
            tileVal = "due " + when(Integer.parseInt(L.get(0)[0])) + " · " + L.get(0)[1].toLowerCase(Locale.getDefault()) + (L.get(0)[2].isEmpty() ? "" : " " + L.get(0)[2]);
        return tileVal;
    }

    static String facts(Context c) {
        ArrayList<String[]> L = list(c);
        if (L.isEmpty()) return null;
        StringBuilder b = new StringBuilder("Bills due:");
        for (int i = 0; i < L.size() && i < 8; i++)
            b.append(i == 0 ? " " : "; ").append(L.get(i)[1]).append(L.get(i)[2].isEmpty() ? "" : " " + L.get(i)[2]).append(' ').append(when(Integer.parseInt(L.get(i)[0])));
        return b.toString();
    }
}
