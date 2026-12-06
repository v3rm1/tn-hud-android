package com.tokyonight.hud.live;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import java.util.ArrayList;

/** No screen of its own: Android's "Allow TN-HUD to modify these photos?" for the pending camera photos (Geotag),
 *  then the positions are written. */
public class GeotagAct extends Activity {
    static final int REQ = 7811;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) return;
        ArrayList<Uri> L = uris();
        if (L.isEmpty()) { finish(); return; }
        if (checkSelfPermission("android.permission.ACCESS_MEDIA_LOCATION") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.ACCESS_MEDIA_LOCATION"}, REQ + 1);   // to see positions already in photos
            return;
        }
        ask(L);
    }

    @Override public void onRequestPermissionsResult(int req, String[] p, int[] r) {
        ArrayList<Uri> L = uris();
        ask(L);
    }

    ArrayList<Uri> uris() {
        ArrayList<Uri> L = new ArrayList<Uri>();
        for (String e : Geotag.pending(this)) {
            try { L.add(Geotag.uri(Long.parseLong(e.trim().split(" ")[0]))); } catch (Throwable ignored) { }
        }
        return L;
    }

    void ask(ArrayList<Uri> L) {
        try {
            PendingIntent pi = (PendingIntent) android.provider.MediaStore.class
                    .getMethod("createWriteRequest", android.content.ContentResolver.class, java.util.Collection.class)
                    .invoke(null, getContentResolver(), L);
            startIntentSenderForResult(pi.getIntentSender(), REQ, null, 0, 0, 0);
        } catch (Throwable t) { run(); }                             // before Android 11: writable as it is
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ && res == RESULT_OK) run(); else finish();
    }

    void run() {
        new Thread(new Runnable() { public void run() {
            final int n = Geotag.write(GeotagAct.this);
            runOnUiThread(new Runnable() { public void run() {
                Metro.toast(GeotagAct.this, n == 0 ? "No photos changed" : "Location added to " + n + (n == 1 ? " photo" : " photos"));
                ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(Geotag.NOTE_ID);
                finish();
            } });
        } }).start();
    }
}
