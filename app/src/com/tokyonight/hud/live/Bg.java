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

    /** one piece of work at a time, and of those that wait only the newest: what is read for each letter typed */
    static final class Newest {
        private final String name; private Runnable next; private boolean busy;
        Newest(String name) { this.name = name; }
        void ask(Runnable r) {
            synchronized (this) { next = r; if (busy) return; busy = true; }
            thread(new Runnable() { public void run() { work(); } }, name).start();
        }
        private void work() {
            while (true) {
                Runnable r; synchronized (this) { r = next; next = null; if (r == null) { busy = false; return; } }
                try { r.run(); } catch (RuntimeException e) { Incidents.fail(Devices.app, name, e); }
            }
        }
    }
}
