package com.tokyonight.hud.live;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.provider.BlockedNumberContract;
import android.provider.BlockedNumberContract.BlockedNumbers;

import java.util.ArrayList;

/**
 * Android's own list of blocked numbers, which the phone app may read and write: Android turns such a call away before it
 * rings and holds back its text messages, and the list stays when another phone app takes over. TN-HUD keeps none of its own.
 */
final class Blocked {
    private Blocked() { }

    /** something with digits enough to be a number, not a hidden caller or a service code (pure) */
    static boolean number(String num) { return num != null && !num.contains("@") && num.replaceAll("[^0-9]", "").length() >= 5; }

    /** TN-HUD is the phone app, and this is a number */
    static boolean can(Context c, String num) { return number(num) && DialerAct.isDefault(c) && BlockedNumberContract.canCurrentUserBlockNumbers(c); }

    static boolean is(Context c, String num) {
        try { return BlockedNumberContract.isBlocked(c, num); } catch (Throwable t) { Incidents.fail(c, "blocked numbers", t); return false; }
    }

    static void set(Context c, String num, boolean on) {
        try {
            if (on) { ContentValues v = new ContentValues(); v.put(BlockedNumbers.COLUMN_ORIGINAL_NUMBER, num); c.getContentResolver().insert(BlockedNumbers.CONTENT_URI, v); }
            else BlockedNumberContract.unblock(c, num);
            Metro.toast(c, num + (on ? " is blocked" : " can call again"));
        } catch (Throwable t) { Incidents.fail(c, on ? "blocking a number" : "unblocking a number", t); Metro.toast(c, on ? "It could not be blocked" : "It could not be unblocked"); }
    }

    static Runnable go(final Context c, final String num, final boolean on) { return new Runnable() { public void run() { set(c, num, on); } }; }

    static ArrayList<String> all(Context c) {
        ArrayList<String> r = new ArrayList<String>();
        try (Cursor k = c.getContentResolver().query(BlockedNumbers.CONTENT_URI, new String[]{BlockedNumbers.COLUMN_ORIGINAL_NUMBER}, null, null, BlockedNumbers.COLUMN_ID + " DESC")) {
            while (k != null && k.moveToNext()) if (k.getString(0) != null) r.add(k.getString(0));
        } catch (Throwable t) { Incidents.fail(c, "blocked numbers", t); }
        return r;
    }

    /** the list; a tap lets a number call again */
    static void list(final Context c) {
        if (!DialerAct.isDefault(c)) { Metro.toast(c, "Only the phone app sees the blocked numbers: make TN-HUD the phone app first"); return; }
        final ArrayList<String> L = all(c);
        if (L.isEmpty()) { Metro.toast(c, "No number is blocked"); return; }
        new Glass(c, true, null).list("Blocked numbers", "tap one to unblock it", L.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { set(c, L.get(w), false); } }).show();
    }
}
