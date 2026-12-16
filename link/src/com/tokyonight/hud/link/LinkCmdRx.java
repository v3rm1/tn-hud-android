package com.tokyonight.hud.link;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.text.TextUtils;

/** commands from TN-HUD Live (signature permission): media, media_pick, dismiss, cancel_pkg, clear, dnd, snooze, reply, refresh */
public class LinkCmdRx extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        LinkListener l = LinkListener.instance;
        String cmd = i.getStringExtra("cmd");
        if (l == null) {                                   // unbound: auto-rebind if permission is granted
            try {
                ComponentName cn = new ComponentName(c, LinkListener.class);
                String flat = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
                if (!TextUtils.isEmpty(flat) && flat.contains(cn.flattenToString())) {
                    NotificationListenerService.requestRebind(cn);
                }
            } catch (Throwable ignored) { }
            Intent s = new Intent(LinkListener.STATE).setComponent(new ComponentName(LinkListener.HUD, LinkListener.HUD + ".LinkRx"))
                    .putExtra("v", 1).putExtra("at", System.currentTimeMillis()).putExtra("access", false);
            c.sendBroadcast(s, LinkListener.PERM);
            return;
        }
        if ("media".equals(cmd)) l.media(i.getStringExtra("key"));
        else if ("media_pick".equals(cmd)) l.pickMediaPkg(i.getStringExtra("key"));
        else if ("dismiss".equals(cmd)) l.dismiss(i.getStringExtra("key"));
        else if ("cancel_pkg".equals(cmd)) l.cancelPkg(i.getStringExtra("key"));
        else if ("clear".equals(cmd)) l.dismiss(null);
        else if ("dnd".equals(cmd)) l.dnd(i.getIntExtra("mode", 1));
        else if ("snooze".equals(cmd)) l.snooze(i.getStringExtra("key"), i.getIntExtra("mode", 60));
        else if ("reply".equals(cmd)) l.reply(i.getStringExtra("key"), i.getStringExtra("text"));
        else if ("refresh".equals(cmd)) l.refreshNow();
        else l.schedule();
    }
}
