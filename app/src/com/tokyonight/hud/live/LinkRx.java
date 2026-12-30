package com.tokyonight.hud.live;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** state pushes from TN-HUD Link (protected by the LINK signature permission in the manifest) */
public class LinkRx extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (i.getIntExtra("v", 0) < 1) return;
        // who is calling
        if ("com.tokyonight.hud.LINK_CALL".equals(i.getAction())) {
            HoloCall.fromNote(c, i.getStringExtra("name"), i.getStringExtra("number"));
            People.call(c, i.getStringExtra("name"), i.getStringExtra("number"));
            return;
        }
        if ("com.tokyonight.hud.LINK_RING".equals(i.getAction())) { ShadeService s = ShadeService.instance; if (s != null) Ring.on(s, i); return; }   // a call or an alarm: its own screen
        if ("com.tokyonight.hud.LINK_POP".equals(i.getAction())) { ShadeService s = ShadeService.instance; if (s != null) s.pop(i); return; }   // a pop-up, as a shard
        if ("com.tokyonight.hud.LINK_GONE".equals(i.getAction())) { Learn.noteGone(c, i.getStringExtra("pkg"), i.getIntExtra("why", 0), i.getLongExtra("when", 0)); return; }
        Link.update(i); Pops.seen();
        try { Money.scan(c); } catch (Throwable ignored) { }
        try { People.onLink(c); } catch (Throwable ignored) { }   // the pager buzz, and who messaged when
        try { Mind.seen(c); } catch (Throwable ignored) { }
        Named.seen(c);
        Asked.seen(c); Awaited.seen(c); Hues.seen(c);
        try { NoteLog.seen(c); } catch (Throwable ignored) { }      // a week of notifications, searchable
        try { Trigger.ensureWatch(c); } catch (Throwable ignored) { }   // rules on the app in front
        try { Plays.onLink(c); } catch (Throwable ignored) { }    // Rewind: what played
        try { SharedList.seen(c); } catch (Throwable ignored) { }   // "got milk and eggs"
        try { Bills.seen(c); } catch (Throwable ignored) { }
        try { Ears.seen(c); } catch (Throwable ignored) { }
        try { Trips.seen(c); } catch (Throwable ignored) { }      // bookings from travel apps and mail, for the trip finder       // headphones on, screen off: new messages read out       // notifications that look like bills: payee, amount, due date       // the on-device model reads new messages (plans, English, urgency)
    }
}
