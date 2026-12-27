package com.tokyonight.hud.live;

import android.app.Activity;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Bundle;

import java.util.ArrayList;

/** "add plug-in": which app, then that app's own page for what it should do; what it hands back is kept (PlugIn) */
public class PlugAct extends Activity {
    private String pkg;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) { pkg = b.getString("pkg"); if (pkg != null) return; }      // back from the app's page after Android closed this one
        final ArrayList<ActivityInfo> L = PlugIn.pages(this);
        if (L.isEmpty()) { Metro.toast(this, "No app here has a plug-in"); finish(); return; }
        if (L.size() == 1) { edit(L.get(0)); return; }
        String[] names = new String[L.size()];
        for (int i = 0; i < names.length; i++) names[i] = PlugIn.label(this, L.get(i).packageName);
        Dialog d = new Glass(this, true, null).list("a plug-in", "what a rule should do in another app", names, -1, new Glass.Pick() { public void on(int w) { edit(L.get(w)); } });
        d.setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface x) { if (pkg == null) finish(); } });
        d.show();
    }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putString("pkg", pkg); }

    private void edit(ActivityInfo a) {
        pkg = a.packageName;
        try { startActivityForResult(new Intent(PlugIn.EDIT).setComponent(new ComponentName(a.packageName, a.name)).putExtra(PlugIn.CRUMB, "TN-HUD"), 1); }
        catch (Throwable t) { Incidents.fail(this, "a plug-in's page", t); Metro.toast(this, "Its page didn't open"); finish(); }
    }

    @Override protected void onActivityResult(int q, int result, Intent back) {
        super.onActivityResult(q, result, back);
        if (result == RESULT_OK) {
            try { Metro.toast(this, "Kept: " + PlugIn.keep(this, pkg, back)); }
            catch (Trigger.No no) { Metro.toast(this, no.getMessage()); }
            catch (Throwable t) { Incidents.fail(this, "keeping a plug-in", t); Metro.toast(this, "It could not be kept"); }
        }
        finish();
    }
}
