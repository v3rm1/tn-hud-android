package com.tokyonight.hud.link;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** status screen: is notification access granted, is TN-HUD Live installed; one button each */
public class LinkActivity extends Activity {
    TextView status;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        float dp = getResources().getDisplayMetrics().density;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(0xFF000000);
        int p = (int) (24 * dp);
        col.setPadding(p, (int) (64 * dp), p, p);
        TextView h = new TextView(this);
        h.setText("link"); h.setTextColor(0xFFFFFFFF); h.setTextSize(56); h.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));   // Metro: big light lowercase title
        h.setIncludeFontPadding(false);
        TextView app = new TextView(this);
        app.setText("TN-HUD"); app.setTextColor(0xFF9AA0B8); app.setTextSize(13); app.setLetterSpacing(0.08f);
        col.addView(app);
        col.addView(h);
        TextView t = new TextView(this);
        t.setText("Gives TN-HUD Live notification badges, track info from any player (Samsung Music included), "
                + "media controls, a HUD notification panel and Do Not Disturb. It only talks to TN-HUD Live "
                + "(same signing key) and has no internet permission.");
        t.setTextColor(0xFFC0CAF5); t.setTextSize(15); t.setPadding(0, (int) (12 * dp), 0, (int) (12 * dp));
        col.addView(t);
        status = new TextView(this);
        status.setTextColor(0xFF7DCFFF); status.setTextSize(15); status.setTypeface(Typeface.MONOSPACE);
        col.addView(status);
        TextView a = button("notification access", dp);
        a.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); } catch (Exception ignored) { }
        } });
        col.addView(a);
        TextView o = button("open TN-HUD settings", dp);
        o.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try { startActivity(new Intent().setComponent(new ComponentName(LinkListener.HUD, LinkListener.HUD + ".SetWallpaper")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Exception ignored) { }
        } });
        col.addView(o);
        TextView n = new TextView(this);
        n.setText("Greyed out under Notification access? Android blocks this for apps installed from a browser or file manager: "
                + "App info › ⋮ › Allow restricted settings, or install with adb / Shizuku.");
        n.setTextColor(0xFF565F89); n.setTextSize(13); n.setPadding(0, (int) (16 * dp), 0, 0); n.setGravity(Gravity.START);
        col.addView(n);
        setContentView(col);
        if (android.os.Build.VERSION.SDK_INT >= 35) {                  // edge to edge (targetSdk 37): keep clear of the bars
            getWindow().getDecorView().setBackgroundColor(0xFF000000);
            findViewById(android.R.id.content).setOnApplyWindowInsetsListener(new android.view.View.OnApplyWindowInsetsListener() {
                public android.view.WindowInsets onApplyWindowInsets(android.view.View v, android.view.WindowInsets in) {
                    android.graphics.Insets s = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                    v.setPadding(s.left, s.top, s.right, s.bottom);
                    return android.view.WindowInsets.CONSUMED;
                }
            });
        }
    }

    /** Metro button: a 2 dp white outline, lowercase text, filled with the accent while pressed */
    TextView button(String label, float dp) {
        TextView b = new TextView(this);
        b.setText(label); b.setTextColor(0xFFFFFFFF); b.setTextSize(16);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding((int) (14 * dp), 0, (int) (14 * dp), 0);
        b.setMinHeight((int) (48 * dp));
        android.graphics.drawable.GradientDrawable n = new android.graphics.drawable.GradientDrawable(); n.setStroke((int) Math.max(1, 2 * dp), 0xFFFFFFFF);
        android.graphics.drawable.GradientDrawable pr = new android.graphics.drawable.GradientDrawable(); pr.setColor(0xFF7DCFFF); pr.setStroke((int) Math.max(1, 2 * dp), 0xFF7DCFFF);
        android.graphics.drawable.StateListDrawable sl = new android.graphics.drawable.StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_pressed}, pr); sl.addState(new int[0], n);
        b.setBackground(sl);
        b.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (10 * dp);
        b.setLayoutParams(lp);
        return b;
    }

    @Override protected void onResume() {
        super.onResume();
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        boolean on = !TextUtils.isEmpty(flat) && flat.contains(new ComponentName(this, LinkListener.class).flattenToString());
        boolean hud;
        try { getPackageManager().getPackageInfo(LinkListener.HUD, 0); hud = true; } catch (Exception e) { hud = false; }
        status.setText((on ? "✓ notification access" : "✗ notification access: not granted") + "\n"
                + (hud ? "✓ TN-HUD Live installed" : "✗ TN-HUD Live not installed") + "\n");
        if (on && LinkListener.instance != null) LinkListener.instance.schedule();
    }
}
