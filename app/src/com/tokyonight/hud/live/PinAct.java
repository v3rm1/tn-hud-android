package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Pins a tile from adb: am start -n com.tokyonight.hud.live/.PinAct --es kind paths|trail|insights|peaks|rain|warnings|alertness|spending|subscriptions|skyline|explorer|story|gigs|photowalk|season|drywindow|walked
 * Exported only to holders of DUMP (the adb shell has it; apps can't get it). The tile goes onto start's tab on show.
 */
public class PinAct extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String k = getIntent().getStringExtra("kind");
        int kind = "paths".equals(k) ? MetroStart.K_PATHS : "trail".equals(k) ? MetroStart.K_TRAIL : "insights".equals(k) ? MetroStart.K_INSIGHT : "peaks".equals(k) ? MetroStart.K_PEAKS : "rain".equals(k) ? MetroStart.K_RAIN : "warnings".equals(k) ? MetroStart.K_WARN : "alertness".equals(k) ? MetroStart.K_ENERGY : "spending".equals(k) ? MetroStart.K_SPEND : "subscriptions".equals(k) ? MetroStart.K_SUBS : "skyline".equals(k) ? MetroStart.K_SKYLINE : "explorer".equals(k) ? MetroStart.K_EXPLORE : "story".equals(k) ? MetroStart.K_STORY : "gigs".equals(k) ? MetroStart.K_GIG : "photowalk".equals(k) ? MetroStart.K_DRIFT : "season".equals(k) ? MetroStart.K_SEASON : "drywindow".equals(k) ? MetroStart.K_WINDOW : "walked".equals(k) ? MetroStart.K_WALKED : -1;
        if (kind >= 0) {
            MetroStart.pendingPin = kind;
            startActivity(new Intent(this, HudLauncher.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        }
        finish();
    }
}
