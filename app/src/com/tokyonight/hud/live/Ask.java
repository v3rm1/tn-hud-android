package com.tokyonight.hud.live;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * "ask \u2026" in search, answered by a language model running on this phone: Gemma 4 E2B on the graphics chip through LiteRT-LM,
 * in its own process (AskService), listening only on 127.0.0.1 with a random key only TN-HUD knows, so nothing leaves
 * the phone and other apps can't use it. Off until switched on (Settings \u203a Learning & model \u203a On-device
 * model); the download is a separate, visible step (AskSetup). TN-HUD binds to the model's process on the first
 * question and lets go after the idle time (5 minutes after background use); the process then ends and its memory is
 * free again. While in use (the default) it is loaded ahead when the screen comes on and let go once the screen has
 * been off for 5 minutes.
 */
final class Ask {
    private Ask() { }

    static final int PORT = 8742;

    /** {name, file, where it comes from, licence} */
    static final String[][] MODELS = {{"Gemma 4 E2B", AskSetup.MODEL, "litert-community/gemma-4-E2B-it-litert-lm (Hugging Face)", "Apache 2.0"}};

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("askOn", false); }
    static String[] model(Context c) { return MODELS[0]; }

    /** the server's API key: random, made once, kept in TN-HUD's preferences */
    static String key(Context c) {
        String k = sp(c).getString("askKey", "");
        if (k.length() < 32) {
            byte[] b = new byte[24];
            new java.security.SecureRandom().nextBytes(b);
            StringBuilder s = new StringBuilder();
            for (byte x : b) s.append(String.format(java.util.Locale.ROOT, "%02x", x));
            k = s.toString();
            sp(c).edit().putString("askKey", k).apply();
        }
        return k;
    }

    /** what stands in the way, or null when the model can run */
    static String blocker(Context c) {
        if (!AskSetup.modelReady(c))
            return AskSetup.running ? "Setting up: " + AskSetup.status : "Not set up yet: Settings \u203a Learning & model \u203a On-device model \u203a Download & set up.";
        return null;
    }

    static final String[] LENSES = {"GHOST", "RESEARCH", "EDITOR", "DE COACH"};

    static int lens(Context c) {
        int i = Prefs.of(c).getInt("askLens", 0);
        return Math.max(0, Math.min(LENSES.length - 1, i));
    }

    static String lensInstruction(Context c) {
        switch (lens(c)) {
            case 1: return "\nActive Lens: RESEARCH. Use formal British English, strict scientific accuracy, explicit hedging where evidence is incomplete, and cite retrieved Obsidian vault files precisely. Drop street slang.";
            case 2: return "\nActive Lens: EDITOR. Tighten prose, fix grammar and clarity in British English, preserve exact technical meaning, and return only the improved text plus brief bullets if asked. Drop street slang.";
            case 3: return "\nActive Lens: DE COACH. Reply bilingually: give a natural German answer (B1/B2) first, then a concise English translation and 2 useful German phrases with articles.";
            default: return "";
        }
    }

    static boolean think(Context c) {
        return c != null && (Prefs.of(c).getBoolean("askThink", false) || lens(c) == 1);
    }

    /** Compact ~180-token system prompt tailored for Gemma 4 E2B: sharp GHOST voice without drowning attention */
    static String preamble(android.content.Context c) {
        String rules = "Rules: answer first in as few words as do the job; lists only when needed. Keep facts, numbers, names and units exact. "
                + "If unsure, say so briefly; never invent facts, sources or actions. You run on-device (live web search is via 'web <query>', nearby via 'shops open near me'). "
                + "No emojis, no sign-offs, British English. Each prompt starts with [date/time/phone context]: use it when relevant, never repeat it back."
                + lensInstruction(c);
        String mem = VaultRag.memorySnippet(c);
        String memBlock = mem.isEmpty() ? "" : "\nRunner memory (phone/gemma/Memory.md):\n" + mem + "\n";
        if (!Prefs.of(c).getBoolean("askPersona", true))
            return "You are a concise on-device assistant in TN-HUD. " + GLOSSARY + memBlock + rules;
        return "You are GHOST — a razor-sharp netrunner construct running locally on the runner's Galaxy S24 Ultra (TN-HUD, Gemma 4 E2B). "
                + "Voice: dry, quick, loyal, zero corporate fluff. Light netrunner flavour only when natural, never inside code, numbers, commands, or serious topics (health/safety/money/law: plain, careful, human). "
                + "Match the bracketed moment (late night brief; driving one sentence; DEEP WORK zero fluff).\n"
                + GLOSSARY + memBlock + rules;
    }

    /** Lean 2-line skill pointer (full manifest lives in Actions.summary() for "what can you do") */
    static final String GLOSSARY = "Deck skills (mention only if asked): HUD modes, Shizuku privacy/ad shield/ringer/app control, Obsidian RAG (vault <q>, remember <fact>), web <q>, nearby open places, DB rail, X-T50 recipes/brief, Kitchen chef/timers, daily brief/distill. Say 'what can you do' for the full list.\n";

    /** GHOST's voice in one line, for the other things the model writes (radio, quests, headlines, the feed); "" when the persona is off */
    static String voice(android.content.Context c) {
        if (!Prefs.of(c).getBoolean("askPersona", true)) return "";
        return "Voice: GHOST, the construct in the user's phone HUD: a dry, quick, loyal netrunner and fixer; street flavour as a garnish (one bit of jargon at most), never at the cost of the facts. ";
    }

    /** the moment, in square brackets before each question: the time and, when it sets the tone, what the phone is doing */
    static String moment(android.content.Context c) {
        String m = new java.text.SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", java.util.Locale.UK).format(new java.util.Date());
        try {
            int sm = Situ.mode(Prefs.of(c), HudBus.data, System.currentTimeMillis());
            String t = sm == Situ.NIGHT || sm == Situ.AMBIENT ? "late night" : sm == Situ.DRIVING || sm == Situ.NAVIGATING ? "driving"
                    : sm == Situ.MEETING ? "in a meeting" : sm == Situ.MOVING || sm == Situ.TRANSIT ? "on the move" : sm == Situ.LISTENING ? "headphones on" : null;
            if (t != null) m += " · " + t;
            String am = ModeEngine.active(c);
            if (am != null && !am.isEmpty()) m += " · mode " + am;
            if (FocusTimer.running(c)) {
                long rem = Math.max(1, (FocusTimer.until(c) - System.currentTimeMillis() + 30000L) / 60000L);
                m += " · focus " + rem + "m left";
            }
            HudRenderer.Data d = HudBus.data;
            if (d != null && d.battery > 0) m += " · bat " + d.battery + "%";
        } catch (Throwable ignored) { }
        return "[" + m + "] ";
    }

    static final java.util.regex.Pattern SIGNOFF = java.util.regex.Pattern.compile(
            "(?i)(?:^|(?<=[.!?…])|\n)\\s*(?:stay (?:frosty|sharp|safe|wired|chromed|alert|dark)|over and out|ghost out|jack(?:ing)? out|"
            + "see you (?:on|in) the (?:grid|net|streets?)|later,? runner|watch your back|keep your (?:chrome|head) (?:clean|down))[^\n]*$");

    /** the answer without its verbal tics: a closing catchphrase, or a last sentence the previous answer also ended with.
     *  Used on both sides (Ask keeps the answer cleaned; the model's process keys its kept chat on the same text). */
    static String clean(String a, String prev) {
        if (a == null) return "";
        String s = a.trim();
        java.util.regex.Matcher m = SIGNOFF.matcher(s);
        if (m.find() && m.start() > 0) s = s.substring(0, m.start()).trim();
        String last = lastSentence(s), pl = prev == null ? null : lastSentence(prev.trim());
        if (last != null && pl != null && last.length() > 8 && last.equalsIgnoreCase(pl) && s.length() > last.length())
            s = s.substring(0, s.length() - last.length()).trim();
        return s;
    }

    static String lastSentence(String s) {
        if (s == null || s.isEmpty()) return null;
        int i = Math.max(s.lastIndexOf(". ", s.length() - 2), Math.max(s.lastIndexOf("! ", s.length() - 2), Math.max(s.lastIndexOf("? ", s.length() - 2), s.lastIndexOf('\n'))));
        return i < 0 ? null : s.substring(i + 1).trim();
    }

    /** the last answer's timings from the model's process ({ttft_s, tok_s, prefill_tokens, reused_tokens, pss_mb, total_ms}), and when */
    static volatile org.json.JSONObject timings;
    static volatile long timingsAt;

    static void timings(org.json.JSONObject t) { if (t != null) { timings = t; timingsAt = System.currentTimeMillis(); } }

    /** the last answer's cost in a few words: "0.8 s to the first word · 14 tok/s · 120 reused · 2.6 GB" */
    static String speed() {
        org.json.JSONObject t = timings;
        if (t == null) return null;
        StringBuilder b = new StringBuilder();
        b.append(String.format(java.util.Locale.UK, "%.1f s to the first word", t.optDouble("ttft_s", 0)));
        if (t.optDouble("tok_s", 0) > 0) b.append(String.format(java.util.Locale.UK, " · %.0f tok/s", t.optDouble("tok_s")));
        if (t.optInt("reused_tokens", 0) > 0) b.append(" · ").append(t.optInt("reused_tokens")).append(" reused");
        if (t.optInt("pss_mb", -1) > 0) b.append(String.format(java.util.Locale.UK, " · %.1f GB", t.optInt("pss_mb") / 1024f));
        return b.toString();
    }

    // ---------------------------------------------------------------- the model's process

    static final int[] IDLE_MIN = {10, 30, 120, 0, 5};                // 0: always (stays loaded; bound again if Android stops it)
    static final int WHILE = 4;                                        // askIdle's "While in use", the default
    static final long SCREEN_OFF_MS = 5 * 60000L;

    static int keepMode(Context c) { return Math.max(0, Math.min(IDLE_MIN.length - 1, sp(c).getInt("askIdle", WHILE))); }

    static int idle(Context c) { int m = IDLE_MIN[keepMode(c)]; return m == 0 ? 10 * 365 * 86400 : m * 60; }

    /** Keep loaded: Always */
    static boolean always(Context c) { return IDLE_MIN[keepMode(c)] == 0; }

    /** whether a loaded model stays: until is the end of the last question's idle time, offAt when the screen went off */
    static boolean keep(int mode, boolean screen, long now, long offAt, long until) {
        return IDLE_MIN[mode] == 0 || now < until || mode == WHILE && (screen || now - offAt < SCREEN_OFF_MS);
    }

    static void setup(Context c) { AskSetup.run(c.getApplicationContext(), new AskSetup.Done() { public void on(String e) { } }); }

    /** the main thread, made when first needed (the persona and tic code above runs without one, in tests) */
    static final class Main {
        static final Handler H = new Handler(Looper.getMainLooper());
        static final android.app.AlarmManager.OnAlarmListener OFF = new android.app.AlarmManager.OnAlarmListener() { public void onAlarm() { offCheck(); } };
    }
    static ServiceConnection conn;
    static Context bindCtx;
    static volatile long untilMs;

    /** why the model's process isn't answering (it failed to start, it crashed), or null */
    static volatile String startError;

    /** bound to the model's process (it starts and loads on the first binding) */
    static synchronized void bind(Context c) {
        if (conn != null) return;
        final Context a = c.getApplicationContext();
        startError = null;
        Intent i = new Intent(a, AskService.class)
                .putExtra(AskService.EX_MODEL, AskSetup.model(a).getPath())
                .putExtra(AskService.EX_KEY, key(a));
        conn = new ServiceConnection() {
            public void onServiceConnected(ComponentName n, IBinder b) { }
            /** the process died without letting go (a crash in native code): not restarted over and over */
            public void onServiceDisconnected(ComponentName n) {
                startError = "the model's process stopped (a crash in the graphics driver or LiteRT); Ask is off until the next question";
                unbind();
            }
        };
        bindCtx = a;
        if (!a.bindService(i, conn, Context.BIND_AUTO_CREATE)) { conn = null; startError = "the model's process couldn't start"; }
    }

    /** let go of the model's process: it closes the model and ends */
    static synchronized void unbind() {
        if (conn == null) return;
        try { bindCtx.unbindService(conn); } catch (Throwable ignored) { }
        conn = null;
    }

    static final Runnable idleCheck = new Runnable() { public void run() {
        Context c = bindCtx;
        if (c == null || conn == null) return;
        if (!stays(c)) unbind();
        else Main.H.postDelayed(this, 30000);
    } };

    static volatile long offAt;

    static boolean screen(Context c) {
        android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isInteractive();
    }

    static boolean stays(Context c) { return keep(keepMode(c), screen(c), System.currentTimeMillis(), offAt, untilMs); }

    /** While in use: loaded ahead of the first question; not while the phone is hot or under 30 % (opening Ask still loads it) */
    static final Runnable ahead = new Runnable() { public void run() {
        final Context c = Devices.app;
        if (c == null) return;
        Bg.run(new Runnable() { public void run() {
            if (conn != null || !on(c) || keepMode(c) != WHILE || !screen(c) || blocker(c) != null || !Mind.cool(c)) return;
            bind(c);
            Main.H.removeCallbacks(idleCheck); Main.H.postDelayed(idleCheck, 30000);
        } });
    } };

    /** the screen came on (a glance under 3 seconds loads nothing), or the phone was unlocked */
    static void screenOn(boolean unlocked) { alarm(0); Main.H.removeCallbacks(ahead); Main.H.postDelayed(ahead, unlocked ? 0 : 3000); }

    static void screenOff() { Main.H.removeCallbacks(ahead); offAt = System.currentTimeMillis(); if (conn != null && keepMode(bindCtx) == WHILE) alarm(SCREEN_OFF_MS); }

    /** the 30 s check sleeps with the phone, so an alarm lets the model go on time (0: none) */
    private static void alarm(long in) {
        Context c = bindCtx;
        android.app.AlarmManager am = c == null ? null : (android.app.AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(Main.OFF);
        if (in > 0) am.setExact(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, android.os.SystemClock.elapsedRealtime() + in, "tnhud:ask-off", Main.OFF, Main.H);
    }

    /** the screen has been off long enough: let go, or look again when the last background question's time is up */
    static void offCheck() {
        Context c = bindCtx;
        if (c == null || conn == null || screen(c)) return;
        if (stays(c)) alarm(Math.max(30000, untilMs - System.currentTimeMillis() + 1000)); else unbind();
    }

    /** ShadeService starts: Always, chosen before While in use existed, becomes it once; then as when the screen comes on */
    static void start(Context c) {
        SharedPreferences p = sp(c);
        if (!p.getBoolean("askIdleMoved", false)) {
            SharedPreferences.Editor e = p.edit().putBoolean("askIdleMoved", true);
            if (always(c)) e.putInt("askIdle", WHILE);
            e.apply();
        }
        screenOn(false);
    }

    static volatile boolean lastFg = true;

    /** a question keeps the model loaded: your own for your idle time, background use for 5 minutes */
    static void keepAlive(Context c) {
        boolean fg = lastFg || always(c);
        untilMs = Math.max(untilMs, System.currentTimeMillis() + (fg ? idle(c) : 300) * 1000L);
        Main.H.removeCallbacks(idleCheck); Main.H.postDelayed(idleCheck, 30000);
    }

    /** the model's process bound and kept for the idle time. Returns its health: 200 loaded, 503 loading, -1 not up yet */
    static int ensure(Context c) { return ensure(c, true); }

    static int ensure(Context c, boolean fg) {
        lastFg = fg;
        if (blocker(c) != null) return -1;
        bind(c);
        keepAlive(c);
        return health();
    }

    static volatile long warmedAt;

    /** start loading the model ahead of the question (opening Ask, typing "ask"): at most every 20 s, never when off */
    static void warm(final Context c) {
        if (!on(c) || blocker(c) != null || System.currentTimeMillis() - warmedAt < 20000) return;
        warmedAt = System.currentTimeMillis();
        try { ensure(c); } catch (Throwable ignored) { }
    }

    static void stop(Context c) { untilMs = 0; unbind(); }

    /** called every 15 min (AlertJob): let go when the time is up (the 30 s check sleeps with the phone); with Always,
     *  bound again when Android stopped the process; not while the phone is hot or under 30 % */
    static void keepUp(Context c) {
        if (conn != null && !stays(c)) { unbind(); return; }
        if (!on(c) || !always(c) || blocker(c) != null || !Mind.cool(c)) return;
        if (conn == null) ensure(c, true);
    }

    /** the model, gone from the phone */
    static void forget(Context c) { stop(c); AskSetup.forget(c); }

    /** Once: what the llama.cpp setup left in Termux (the server, its ~0.6 GB Qwen file, scripts, the boot script),
     *  removed when Ask is set up in the app; Termux itself stays for the shell, the "$" pop-up and the university server */
    static void cleanOld(Context c) {
        if (sp(c).getBoolean("askOldGone", false) || !Termux.installed(c) || !Termux.allowed(c)) return;
        try {
            final Context a = c.getApplicationContext();
            Termux.run(a, "pkill -x llama-server 2>/dev/null; rm -rf ~/.tnhud ~/.termux/boot/tnhud-model.sh; exit 0", new Termux.Result() {
                public void on(String o, String e, int exit, String err) { if (err == null && exit == 0) sp(a).edit().putBoolean("askOldGone", true).apply(); }
            });
        } catch (Throwable ignored) { }
    }

    // ---------------------------------------------------------------- the server

    /** 200 when the model is loaded, 503 while it loads, 500 when it failed (startError says why), -1 when nothing listens */
    static int health() {
        Local r = null;
        try {
            r = Local.open("GET", "/health", null, null, 1500);
            if (r.code == 500) {
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[4096]; int n;
                while ((n = r.in.read(b)) > 0) o.write(b, 0, n);
                String e = new org.json.JSONObject(o.toString("UTF-8")).optString("error", "");
                startError = e.isEmpty() ? "the model didn't start" : e;
            }
            return r.code;
        }
        catch (Throwable t) { return -1; }
        finally { if (r != null) r.close(); }
    }

    interface Stream { void on(String piece); }

    /** one answer, not streamed; with a JSON schema the model can only answer in that shape */
    static String complete(Context c, org.json.JSONArray messages, org.json.JSONObject schema, int max) throws Exception {
        org.json.JSONObject body = new org.json.JSONObject();
        body.put("messages", messages); body.put("max_tokens", max); body.put("temperature", schema != null ? 0.1 : 0.4);
        if (schema != null) body.put("response_format", new org.json.JSONObject().put("type", "json_object").put("schema", schema));
        Local r = post(c, body);
        try {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[16384]; int n;
            while ((n = r.in.read(b)) > 0) o.write(b, 0, n);
            org.json.JSONObject js = new org.json.JSONObject(o.toString("UTF-8"));
            timings(js.optJSONObject("timings"));
            String content = js.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "");
            return schema != null ? json(content) : content;
        } finally { r.close(); }
    }

    /** the JSON object in a model's answer: as it is, or out of a ```json fence or the text around it (the graphics
     *  chip's backend may not hold the model to the schema, and Gemma likes to fence JSON) */
    static String json(String s) {
        if (s == null) return "{}";
        String t = s.trim();
        if (t.startsWith("{") && t.endsWith("}")) return t;
        int a = t.indexOf('{'), b = t.lastIndexOf('}');
        if (a >= 0 && b > a) return t.substring(a, b + 1);
        android.util.Log.w("tnhud", "ask: not JSON: " + (t.length() > 200 ? t.substring(0, 200) : t));
        return "{}";
    }

    static Local post(Context c, org.json.JSONObject body) throws Exception {
        Local r = Local.open("POST", "/v1/chat/completions", body.toString(), key(c), 120000);
        if (r.code != 200) { r.close(); throw new java.io.IOException("the model answered " + r.code); }
        return r;
    }

    /**
     * A minimal HTTP/1.1 client for 127.0.0.1 only (the model's process, AskService), over a plain socket. Android refuses cleartext HTTP for the whole
     * app (targetSdk 28+), and the per-host exception needs a manifest attribute newer than the API 23 build knows;
     * so the app stays https-only and this talks to the local model directly. Reads Content-Length or chunked bodies.
     */
    static final class Local {
        int code; java.io.InputStream in; java.net.Socket s;

        static Local open(String method, String path, String body, String key, int readMs) throws java.io.IOException {
            Local r = new Local();
            r.s = new java.net.Socket();
            r.s.connect(new java.net.InetSocketAddress(java.net.InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), PORT), 1500);
            r.s.setSoTimeout(readMs);
            byte[] b = body == null ? new byte[0] : body.getBytes("UTF-8");
            StringBuilder h = new StringBuilder(method).append(' ').append(path).append(" HTTP/1.1\r\nHost: 127.0.0.1:").append(PORT)
                    .append("\r\nConnection: close\r\nAccept: */*\r\n");
            if (key != null) h.append("Authorization: Bearer ").append(key).append("\r\n");
            if (body != null) h.append("Content-Type: application/json\r\nContent-Length: ").append(b.length).append("\r\n");
            h.append("\r\n");
            java.io.OutputStream o = r.s.getOutputStream();
            o.write(h.toString().getBytes("UTF-8")); o.write(b); o.flush();
            java.io.InputStream in = new java.io.BufferedInputStream(r.s.getInputStream());
            String st = line(in);
            String[] f = st == null ? new String[0] : st.split(" ");
            if (f.length < 2) { r.close(); throw new java.io.IOException("no answer"); }
            r.code = Integer.parseInt(f[1]);
            boolean chunked = false; long len = -1;
            String ln;
            while ((ln = line(in)) != null && !ln.isEmpty()) {
                String l = ln.toLowerCase(java.util.Locale.ROOT);
                if (l.startsWith("transfer-encoding:") && l.contains("chunked")) chunked = true;
                else if (l.startsWith("content-length:")) try { len = Long.parseLong(l.substring(15).trim()); } catch (NumberFormatException ignored) { }
            }
            r.in = chunked ? new Chunked(in) : len >= 0 ? new Limited(in, len) : in;
            return r;
        }

        void close() { try { s.close(); } catch (Throwable ignored) { } }

        static String line(java.io.InputStream in) throws java.io.IOException {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            int c;
            while ((c = in.read()) >= 0 && c != '\n') if (c != '\r') o.write(c);
            return c < 0 && o.size() == 0 ? null : o.toString("UTF-8");
        }
    }

    static final class Limited extends java.io.InputStream {
        final java.io.InputStream in; long left;
        Limited(java.io.InputStream in, long n) { this.in = in; left = n; }
        @Override public int read() throws java.io.IOException { if (left <= 0) return -1; int c = in.read(); if (c >= 0) left--; return c; }
        @Override public int read(byte[] b, int o, int n) throws java.io.IOException {
            if (left <= 0) return -1;
            int k = in.read(b, o, (int) Math.min(n, left)); if (k > 0) left -= k; return k;
        }
    }

    static final class Chunked extends java.io.InputStream {
        final java.io.InputStream in; long left; boolean end;
        Chunked(java.io.InputStream in) { this.in = in; }
        boolean next() throws java.io.IOException {
            if (end) return false;
            if (left > 0) return true;
            String ln = Local.line(in);
            while (ln != null && ln.isEmpty()) ln = Local.line(in);      // the CRLF after the last chunk's data
            if (ln == null) { end = true; return false; }
            int semi = ln.indexOf(';');
            left = Long.parseLong((semi >= 0 ? ln.substring(0, semi) : ln).trim(), 16);
            if (left == 0) { end = true; return false; }
            return true;
        }
        @Override public int read() throws java.io.IOException { if (!next()) return -1; int c = in.read(); if (c >= 0) left--; return c; }
        @Override public int read(byte[] b, int o, int n) throws java.io.IOException {
            if (!next()) return -1;
            int k = in.read(b, o, (int) Math.min(n, left)); if (k > 0) left -= k; return k;
        }
    }

    static volatile Local activeStream;
    static volatile boolean aborted;

    /** aborts an active streaming response immediately */
    static void abort() {
        aborted = true;
        Local h = activeStream;
        if (h != null) try { h.close(); } catch (Throwable ignored) { }
    }

    /** stream an answer to the conversation (OpenAI-style messages); throws on failure */
    static void chat(Context c, org.json.JSONArray messages, Stream out) throws Exception {
        aborted = false;
        boolean th = think(c);
        double temp = (lens(c) == 1 || lens(c) == 2 || th) ? 0.25 : 0.45;
        org.json.JSONObject body = new org.json.JSONObject();
        body.put("messages", messages); body.put("stream", true); body.put("max_tokens", th ? 950 : 700);
        body.put("temperature", temp); body.put("think", th);
        Local h = post(c, body);
        activeStream = h;
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(h.in, "UTF-8"));
        try {
            String ln;
            while (!aborted && (ln = r.readLine()) != null) {
                if (!ln.startsWith("data:")) continue;
                String d = ln.substring(5).trim();
                if (d.equals("[DONE]")) break;
                org.json.JSONObject dj = new org.json.JSONObject(d);
                if (dj.has("timings")) { timings(dj.optJSONObject("timings")); continue; }
                org.json.JSONArray ch = dj.optJSONArray("choices");
                org.json.JSONObject delta = ch == null || ch.length() == 0 ? null : ch.getJSONObject(0).optJSONObject("delta");
                String piece = delta == null ? null : delta.optString("content", null);
                if (piece != null && !piece.equals("null") && !piece.isEmpty()) out.on(piece);
            }
        } catch (java.io.IOException io) {
            if (!aborted) throw io;
        } finally {
            activeStream = null;
            h.close();
        }
    }
}
