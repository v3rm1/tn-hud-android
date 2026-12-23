package sweep;

import android.app.Activity;
import android.content.Intent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** every activity of the app: onCreate/onStart/onResume/onPause/onDestroy with an empty intent, then with odd share intents */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 36)
public class Sweep {
    @Test public void all() throws Exception {
        String mf = new String(Files.readAllBytes(Paths.get("app/AndroidManifest.xml")), "UTF-8");
        Matcher m = Pattern.compile("<activity(?:-alias)?\\s[^>]*?android:name=\"\\.?([\\w$.]+)\"").matcher(mf);
        TreeSet<String> names = new TreeSet<String>();
        while (m.find()) names.add(m.group(1));
        StringBuilder out = new StringBuilder();
        int ok = 0, bad = 0;
        for (String n : names) {
            Class<?> k;
            try { k = Class.forName("com.tokyonight.hud.live." + n); } catch (Throwable t) { continue; }
            if (!Activity.class.isAssignableFrom(k)) continue;
            String[] modes = {"empty", "send-null", "send-styled", "send-long", "view-junk"};
            for (String mode : modes) {
                Intent in = new Intent(mode.equals("empty") ? Intent.ACTION_MAIN : mode.startsWith("send") ? Intent.ACTION_SEND : Intent.ACTION_VIEW).setClassName("com.tokyonight.hud.live", k.getName());
                if (mode.equals("send-styled")) in.setType("text/plain").putExtra(Intent.EXTRA_TEXT, new android.text.SpannableString("milk\neggs https://example.com/a?b=1 52.5,13.4"));
                if (mode.equals("send-long")) { StringBuilder b = new StringBuilder(); for (int i = 0; i < 20000; i++) b.append("line ").append(i).append('\n'); in.setType("text/plain").putExtra(Intent.EXTRA_TEXT, b.toString()); }
                if (mode.equals("send-null")) in.setType("text/plain");
                if (mode.equals("view-junk")) in.setData(android.net.Uri.parse("geo:abc,def?q=("));
                try {
                    org.robolectric.android.controller.ActivityController<? extends Activity> c = Robolectric.buildActivity((Class<? extends Activity>) k, in);
                    c.create().start().resume().visible(); c.pause().stop().destroy();
                    ok++;
                } catch (Throwable t) {
                    Throwable r = t; while (r.getCause() != null && r.getCause() != r) r = r.getCause();
                    StackTraceElement[] st = r.getStackTrace(); String at = "";
                    for (StackTraceElement e : st) if (e.getClassName().startsWith("com.tokyonight")) { at = e.getClassName().replace("com.tokyonight.hud.live.", "") + "." + e.getMethodName() + ":" + e.getLineNumber(); break; }
                    out.append(n).append(" [").append(mode).append("] ").append(r.getClass().getSimpleName()).append(": ").append(String.valueOf(r.getMessage()).split("\n")[0]).append(" @ ").append(at).append('\n');
                    bad++;
                }
            }
        }
        Files.write(Paths.get(System.getProperty("sweep.out", "build/sweep.txt")), (ok + " ok, " + bad + " failed\n" + out).getBytes("UTF-8"));
        org.junit.Assert.assertEquals("screens that crash:\n" + out, 0, bad);
    }
}
