package com.tokyonight.hud.link;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** TN-HUD Link live diagnostics & self-rebind screen (pure #000000 Tokyo Night style). */
public class LinkActivity extends Activity {
    TextView status;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);
        float dp = getResources().getDisplayMetrics().density;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(0xFF000000);
        int p = (int) (20 * dp);
        col.setPadding(p, (int) (48 * dp), p, p);

        TextView app = new TextView(this);
        app.setText("TN-HUD // LINK v16"); app.setTextColor(0xFF7AA2F7); app.setTextSize(11);
        app.setTypeface(Typeface.MONOSPACE); app.setLetterSpacing(0.10f);
        col.addView(app);

        TextView h = new TextView(this);
        h.setText("link"); h.setTextColor(0xFFC0CAF5); h.setTextSize(46);
        h.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        h.setIncludeFontPadding(false);
        col.addView(h);

        TextView t = new TextView(this);
        t.setText("Bridges notifications, reply/mark-read actions, native snooze, multi-session media controls, and DND to TN-HUD Live. Same signing key only; zero internet permission.");
        t.setTextColor(0xFF9AA5CE); t.setTextSize(13); t.setTypeface(Typeface.MONOSPACE);
        t.setPadding(0, (int) (10 * dp), 0, (int) (14 * dp));
        col.addView(t);

        status = new TextView(this);
        status.setTextColor(0xFF7DCFFF); status.setTextSize(12); status.setTypeface(Typeface.MONOSPACE);
        status.setLineSpacing(0, 1.35f);
        status.setPadding((int) (12 * dp), (int) (10 * dp), (int) (12 * dp), (int) (10 * dp));
        android.graphics.drawable.GradientDrawable box = new android.graphics.drawable.GradientDrawable();
        box.setColor(0xFF000000); box.setStroke(Math.max(1, (int) dp), 0xFF292E42);
        status.setBackground(box);
        col.addView(status);

        TextView r = button("FORCE REBIND & SYNC", 0xFF9ECE6A, dp);
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try { NotificationListenerService.requestRebind(new ComponentName(LinkActivity.this, LinkListener.class)); } catch (Throwable ignored) { }
            if (LinkListener.instance != null) LinkListener.instance.pushNow();
            refreshStatus();
        } });
        col.addView(r);

        TextView a = button("NOTIFICATION ACCESS", 0xFF7AA2F7, dp);
        a.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); } catch (Exception ignored) { }
        } });
        col.addView(a);

        TextView o = button("OPEN TN-HUD SETTINGS", 0xFFC0CAF5, dp);
        o.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try { startActivity(new Intent().setComponent(new ComponentName(LinkListener.HUD, LinkListener.HUD + ".SetWallpaper")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Exception ignored) { }
        } });
        col.addView(o);

        TextView n = new TextView(this);
        n.setText("Greyed out under Notification access? App info › ⋮ › Allow restricted settings, or install via adb / Shizuku.");
        n.setTextColor(0xFF565F89); n.setTextSize(11); n.setTypeface(Typeface.MONOSPACE);
        n.setPadding(0, (int) (14 * dp), 0, 0); n.setGravity(Gravity.START);
        col.addView(n);

        setContentView(col);
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            getWindow().getDecorView().setBackgroundColor(0xFF000000);
            findViewById(android.R.id.content).setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets in) {
                    android.graphics.Insets s = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                    v.setPadding(s.left, s.top, s.right, s.bottom);
                    return android.view.WindowInsets.CONSUMED;
                }
            });
        }
    }

    TextView button(String label, int col, float dp) {
        TextView b = new TextView(this);
        b.setText(label); b.setTextColor(col); b.setTextSize(12); b.setTypeface(Typeface.MONOSPACE);
        b.setLetterSpacing(0.08f); b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding((int) (14 * dp), 0, (int) (14 * dp), 0);
        b.setMinHeight((int) (46 * dp));
        android.graphics.drawable.GradientDrawable n = new android.graphics.drawable.GradientDrawable();
        n.setColor(0xFF000000); n.setStroke(Math.max(1, (int) dp), col);
        android.graphics.drawable.GradientDrawable pr = new android.graphics.drawable.GradientDrawable();
        pr.setColor((col & 0x00FFFFFF) | 0x33000000); pr.setStroke(Math.max(1, (int) dp), col);
        android.graphics.drawable.StateListDrawable sl = new android.graphics.drawable.StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_pressed}, pr); sl.addState(new int[0], n);
        b.setBackground(sl); b.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (10 * dp);
        b.setLayoutParams(lp);
        return b;
    }

    private void refreshStatus() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        boolean on = !TextUtils.isEmpty(flat) && flat.contains(new ComponentName(this, LinkListener.class).flattenToString());
        boolean bound = LinkListener.instance != null;
        boolean hud;
        try { getPackageManager().getPackageInfo(LinkListener.HUD, 0); hud = true; } catch (Exception e) { hud = false; }
        long ago = LinkListener.lastPushAt > 0 ? Math.max(0, (System.currentTimeMillis() - LinkListener.lastPushAt) / 1000L) : -1;
        StringBuilder sb = new StringBuilder();
        sb.append(on ? "[OK] ACCESS      granted\n" : "[!!] ACCESS      not granted\n");
        sb.append(bound ? "[OK] LISTENER    bound\n" : "[!!] LISTENER    unbound (tap rebind)\n");
        sb.append(hud ? "[OK] TN-HUD LIVE installed\n" : "[!!] TN-HUD LIVE not installed\n");
        sb.append("     NOTIFS      ").append(LinkListener.lastNoteCount).append('\n');
        sb.append("     MEDIA       ").append(LinkListener.lastMediaApp.isEmpty() ? "none" : LinkListener.lastMediaApp).append('\n');
        sb.append("     LAST PUSH   ").append(ago < 0 ? "never" : ago + "s ago");
        status.setText(sb.toString());
    }

    @Override protected void onResume() {
        super.onResume();
        refreshStatus();
        if (LinkListener.instance != null) LinkListener.instance.schedule();
    }
}
