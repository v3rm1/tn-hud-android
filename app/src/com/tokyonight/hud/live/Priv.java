package com.tokyonight.hud.live;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;

/**
 * Shell-level access through Shizuku (no root), for the One UI takeovers, the real app switcher and quick actions that
 * switch directly. A small hand-written client of Shizuku's binder API (TN-HUD has no build system to pull in its
 * library): Shizuku's server pushes its binder to Priv.Rx (authority com.tokyonight.hud.live.shizuku) when TN-HUD's
 * process starts, TN-HUD attaches and asks for permission once (Shizuku shows the dialog), then runs shell commands.
 */
final class Priv {
    static final String DESC = "moe.shizuku.server.IShizukuService", APP_DESC = "moe.shizuku.server.IShizukuApplication";
    static final String PROC_DESC = "moe.shizuku.server.IRemoteProcess";
    static final int FIRST = IBinder.FIRST_CALL_TRANSACTION;
    // IShizukuService transaction ids (the AIDL's explicit numbers)
    static final int T_VERSION = FIRST + 2, T_NEW_PROCESS = FIRST + 7, T_REQUEST = FIRST + 14, T_CHECK_SELF = FIRST + 15, T_ATTACH = FIRST + 17;
    // IRemoteProcess, in declaration order
    static final int P_IN = FIRST + 1, P_WAIT = FIRST + 3, P_DESTROY = FIRST + 5;

    static volatile IBinder binder;
    static volatile boolean attached;
    static final java.util.List<Runnable> listeners = new java.util.concurrent.CopyOnWriteArrayList<Runnable>();
    static Context app;

    /** a binder Shizuku can call back on (permission results, bind); nothing to do with them, polling does */
    static final Binder appStub = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (code == INTERFACE_TRANSACTION) { reply.writeString(APP_DESC); return true; }
            if (code == FIRST + 10001) for (Runnable r : listeners) r.run();   // dispatchRequestPermissionResult
            return true;
        }
    };

    static void onBinder(IBinder b) {
        binder = b; attached = false;
        try { b.linkToDeath(new IBinder.DeathRecipient() { public void binderDied() { binder = null; attached = false; for (Runnable r : listeners) r.run(); } }, 0); } catch (Throwable ignored) { }
        attach();
        for (Runnable r : listeners) r.run();
    }

    static boolean available() { IBinder b = binder; return b != null && b.pingBinder(); }

    static void attach() {
        IBinder b = binder;
        if (b == null || attached || app == null) return;
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(DESC);
            d.writeStrongBinder(appStub);
            Bundle args = new Bundle();
            args.putInt("shizuku:attach-api-version", 13);
            args.putString("shizuku:attach-package-name", app.getPackageName());
            d.writeInt(1); args.writeToParcel(d, 0);
            b.transact(T_ATTACH, d, r, 0);
            r.readException();
            attached = true;
        } catch (Throwable ignored) { } finally { d.recycle(); r.recycle(); }
    }

    /** shell access granted to TN-HUD */
    static boolean granted() {
        IBinder b = binder;
        if (b == null) return false;
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try { d.writeInterfaceToken(DESC); b.transact(T_CHECK_SELF, d, r, 0); r.readException(); return r.readInt() != 0; }
        catch (Throwable t) { return false; } finally { d.recycle(); r.recycle(); }
    }

    /** ask once; Shizuku shows its own dialog */
    static void request() {
        IBinder b = binder;
        if (b == null) return;
        attach();
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try { d.writeInterfaceToken(DESC); d.writeInt(7); b.transact(T_REQUEST, d, r, 0); r.readException(); }
        catch (Throwable ignored) { } finally { d.recycle(); r.recycle(); }
    }

    static boolean ready() { return available() && granted(); }

    /** run a shell command as Shizuku's user (shell); its output, or null. Blocking: call off the main thread. */
    static String run(String cmd) {
        IBinder b = binder;
        if (b == null) return null;
        IBinder proc = null;
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(DESC);
            d.writeStringArray(new String[]{"sh", "-c", cmd});
            d.writeStringArray(null);
            d.writeString(null);
            b.transact(T_NEW_PROCESS, d, r, 0);
            r.readException();
            proc = r.readStrongBinder();
        } catch (Throwable t) { return null; } finally { d.recycle(); r.recycle(); }
        if (proc == null) return null;
        StringBuilder out = new StringBuilder();
        Parcel d2 = Parcel.obtain(), r2 = Parcel.obtain();
        try {
            d2.writeInterfaceToken(PROC_DESC);
            proc.transact(P_IN, d2, r2, 0);
            r2.readException();
            if (r2.readInt() != 0) {
                ParcelFileDescriptor pfd = ParcelFileDescriptor.CREATOR.createFromParcel(r2);
                java.io.InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(pfd);
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) out.append(new String(buf, 0, n, "UTF-8"));
                in.close();
            }
        } catch (Throwable ignored) { } finally { d2.recycle(); r2.recycle(); }
        Parcel d3 = Parcel.obtain(), r3 = Parcel.obtain();
        try { d3.writeInterfaceToken(PROC_DESC); proc.transact(P_WAIT, d3, r3, 0); } catch (Throwable ignored) { } finally { d3.recycle(); r3.recycle(); }
        return out.toString();
    }

    interface Line { void on(String line); }

    /** a long-running shell command whose output arrives line by line on a worker thread; destroy() the returned handle */
    static final class Stream {
        volatile IBinder proc; volatile boolean stopped, ended;   // ended: the process is gone (exited, or Shizuku died)
        void destroy() {
            stopped = true;
            IBinder p = proc;
            if (p == null) return;
            Parcel d = Parcel.obtain(), r = Parcel.obtain();
            try { d.writeInterfaceToken(PROC_DESC); p.transact(P_DESTROY, d, r, 0); } catch (Throwable ignored) { } finally { d.recycle(); r.recycle(); }
        }
    }

    /** run cmd and hand each output line to cb on a worker thread; onEnd (may be null) runs on that thread once the stream ends */
    static Stream stream(final String cmd, final Line cb, final Runnable onEnd) {
        final Stream st = new Stream();
        new Thread(new Runnable() { public void run() {
            try { read(st, cmd, cb); } finally { st.ended = true; if (onEnd != null) try { onEnd.run(); } catch (Throwable ignored) { } }
        } }).start();
        return st;
    }

    static void read(Stream st, String cmd, Line cb) {
            IBinder b = binder;
            if (b == null) return;
            Parcel d = Parcel.obtain(), r = Parcel.obtain();
            try {
                d.writeInterfaceToken(DESC);
                d.writeStringArray(new String[]{"sh", "-c", cmd}); d.writeStringArray(null); d.writeString(null);
                b.transact(T_NEW_PROCESS, d, r, 0);
                r.readException();
                st.proc = r.readStrongBinder();
            } catch (Throwable t) { return; } finally { d.recycle(); r.recycle(); }
            if (st.proc == null || st.stopped) { st.destroy(); return; }
            Parcel d2 = Parcel.obtain(), r2 = Parcel.obtain();
            try {
                d2.writeInterfaceToken(PROC_DESC);
                st.proc.transact(P_IN, d2, r2, 0);
                r2.readException();
                if (r2.readInt() == 0) return;
                java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(new ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.CREATOR.createFromParcel(r2))));
                String ln;
                while (!st.stopped && (ln = in.readLine()) != null) cb.on(ln);
                in.close();
            } catch (Throwable ignored) { } finally { d2.recycle(); r2.recycle(); }
    }

    /** fire and forget, on a worker thread */
    static void runAsync(final String cmd, final Runnable done) {
        new Thread(new Runnable() { public void run() { Priv.run(cmd); if (done != null) done.run(); } }).start();
    }

    // ---- One UI takeovers: StatusBarManager disable flags, set through "cmd statusbar send-disable-flag". They last until
    //      a reboot or a call with other flags, so TN-HUD applies them again whenever it gets Shizuku back and on screen-on.
    //      Each one is a pref (tkBar, tkShade, tkPeek, tkRecents); the shade is only taken while TN-HUD's panel is reachable.
    static String flags(Context c) {
        android.content.SharedPreferences sp = Prefs.of(c);
        StringBuilder f = new StringBuilder();
        if (sp.getBoolean("tkBar", false)) f.append(" system-icons clock notification-icons");
        if (sp.getBoolean("tkShade", false) && ShadeService.instance != null && sp.getBoolean("shOn", true)) f.append(" statusbar-expansion quick-settings");
        if (sp.getBoolean("tkPeek", false)) f.append(" notification-peek");
        if (sp.getBoolean("tkRecents", false) || sp.getBoolean("tkSwipe", false)) f.append(" recents");   // the swipe opens TN-HUD's switcher instead
        return f.length() == 0 ? "none" : f.toString().trim();
    }

    static volatile String applied;

    static void takeovers(final Context c) {
        if (!ready()) return;
        final boolean peekOff = Prefs.of(c).getBoolean("tkPeek", false);
        final String f = flags(c), key = f + "|" + (peekOff ? 0 : 1);
        if (key.equals(applied)) return;
        String cmd = "cmd statusbar send-disable-flag " + f + "; settings put global heads_up_notifications_enabled " + (peekOff ? 0 : 1);
        runAsync(cmd, new Runnable() { public void run() { applied = key; } });
    }

    /** on screen-on: SystemUI may have restarted and dropped them */
    static void reapply(Context c) { applied = null; takeovers(c); }

    /** everything back to One UI */
    static void release() { if (ready()) runAsync("cmd statusbar send-disable-flag none; settings put global heads_up_notifications_enabled 1", null); applied = "none|1"; }

    /** Shizuku's server pushes its binder here (sendBinder) */
    public static class Rx extends ContentProvider {
        @Override public boolean onCreate() { app = getContext().getApplicationContext(); return true; }

        @Override public Bundle call(String method, String arg, Bundle extras) {
            if ("sendBinder".equals(method) && extras != null) {
                extras.setClassLoader(moe.shizuku.api.BinderContainer.class.getClassLoader());
                Object o = extras.getParcelable("moe.shizuku.privileged.api.intent.extra.BINDER");
                if (o instanceof moe.shizuku.api.BinderContainer) {
                    final IBinder b = ((moe.shizuku.api.BinderContainer) o).binder;
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() {
                        onBinder(b);
                        if (app != null) takeovers(app);
                    } });
                }
            }
            return new Bundle();
        }

        @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
        @Override public String getType(Uri u) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int delete(Uri u, String s, String[] a) { return 0; }
        @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
    }
}
