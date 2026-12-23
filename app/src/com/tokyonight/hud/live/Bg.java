package com.tokyonight.hud.live;

/**
 * Background threads, named after the code that starts them (a thread dump or crash report says "tnhud-AskAct$12", not
 * "Thread-47"), with one place for what an uncaught exception does: it is written to the incident log and the app
 * carries on, instead of the whole process dying for a failed network call.
 */
final class Bg {
    private Bg() { }

    static Thread thread(Runnable r) { return thread(r, null); }

    static Thread thread(final Runnable r, String name) {
        Thread t = new Thread(r, name != null ? name : "tnhud-" + r.getClass().getName().replaceAll("^.*\\.", ""));
        t.setUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread th, Throwable e) {
                try { if (Devices.app != null) Incidents.fail(Devices.app, th.getName(), e); } catch (Throwable ignored) { }
            }
        });
        return t;
    }

    /** starts r on a named background thread */
    static void run(Runnable r) { thread(r, null).start(); }
}
