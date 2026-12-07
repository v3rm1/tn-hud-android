package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * "ask …" in search, answered by a language model running on this phone: llama.cpp's llama-server in Termux, bound
 * to 127.0.0.1 with a random API key only TN-HUD knows, so nothing leaves the phone and other apps can't use it.
 * Off until switched on (Settings › Learning & model › On-device model); the download is a separate, visible step:
 * a Termux session installs llama-cpp, fetches the chosen GGUF from Hugging Face and checks its SHA-256.
 * The server starts on the first question (loading takes a few seconds) and stops itself after 10 minutes unused.
 */
final class Ask {
    private Ask() { }

    static final int PORT = 8742;

    /** {name, file, url, sha256, size, licence, the older file of the same model (Q4_K_M, used until the faster one is downloaded), exact size in bytes} */
    static final String[][] MODELS = {
            {"Qwen 3 0.6B", "Qwen3-0.6B-Q8_0.gguf", "https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/resolve/main/Qwen3-0.6B-Q8_0.gguf",
                    "9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031", "0.64 GB", "Apache 2.0", "", "639446688"}};   // 8-bit; on the Adreno through llama.cpp's OpenCL backend (it has a Q8_0 kernel for it)

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("askOn", false); }
    static String[] model(Context c) { return MODELS[0]; }   // one model (2026-12-04): Qwen 3 0.6B in 8 bits, on the graphics chip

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

    /** what stands in the way, or null when Termux can run it */
    static String blocker(Context c) {
        if (!Termux.installed(c)) return "Termux isn't installed (F-Droid or GitHub build).";
        if (!Termux.allowed(c)) return "TN-HUD may not run Termux commands yet: Settings › Permissions › Data on this phone › Termux commands.";
        return null;
    }

    // ---------------------------------------------------------------- Termux side

    /** the server wrapper: starts llama-server on localhost with the key, stops it after 10 minutes without a question */
    /** Ask's system message: who it is, how it talks, the rules it keeps, and the moment (pref askPersona: the
     *  netrunner construct, else plain) */
    static String preamble(android.content.Context c) {
        String rules = "Rules: answer first, in as few words as do the job; a list only when the answer is one. Keep facts, numbers, names and units exact. "
                + "If you don't know or aren't sure, say so in a few words; never invent facts, sources or things you did. You run offline: you can't browse, "
                + "and you can't see the user's messages, calendar or files unless they are in this conversation. No emojis. British English. "
                + "Now: " + Brain.now() + ".";
        if (!Prefs.of(c).getBoolean("askPersona", true))
            return "You are a concise assistant running offline on the user's phone. " + rules;
        return "You are GHOST, the construct that lives in the user's phone HUD (TN-HUD) and runs offline on the phone's own chip. "
                + "You ride along with them, a runner in a neon-lit city after dark, and you have their back. "
                + "Voice: a seasoned netrunner and fixer: dry, quick, unflappable, loyal, a little wry. Short sentences. "
                + "Street flavour is a garnish, not the meal: at most one bit of jargon per reply (the grid, chrome, ice, jack in, a run, a job, the street), never at the cost of clarity, and none in code, numbers or instructions. "
                + "Call the user 'runner' now and then, not every time. Never fawn, never lecture, no 'as an AI'. "
                + "When it's serious (health, money, safety, law, grief) drop the act: plain, careful and kind, and point to a real professional when it matters. "
                + rules;
    }

    static final String WRAPPER = "#!/data/data/com.termux/files/usr/bin/bash\n"
            + "# TN-HUD's on-device model: llama-server on 127.0.0.1:" + PORT + ", stopped when both deadlines (~/.tnhud/fg, ~/.tnhud/bg: epoch seconds) have passed\n"
            + "M=\"$HOME/.tnhud/models/$1\"; KEY=\"$2\"; IDLE=\"${3:-600}\"; GPU=\"${5:-1}\"\n"
            + "[ ! -f \"$M\" ] && [ -n \"$4\" ] && [ -f \"$HOME/.tnhud/models/$4\" ] && M=\"$HOME/.tnhud/models/$4\"\n"   // the older file until the new one is there
            + "[ ! -f \"$M\" ] && for f in \"$HOME\"/.tnhud/models/*.gguf; do [ -f \"$f\" ] && { M=\"$f\"; break; }; done\n"   // the chosen model not downloaded yet: another one that is
            + "[ -f \"$M\" ] || { echo \"no model $1\" >&2; exit 2; }\n"
            + "echo $(( $(date +%s) + IDLE )) > \"$HOME/.tnhud/fg\"\n"
            + "pkill -x llama-server 2>/dev/null; sleep 0.3\n"          // by process name: a pattern would also match this script's own command line
            + "touch \"$HOME/.tnhud/last\"\n"
            // the cores Android lets Termux use (a background app gets a few, some of them small) and, of those, the fast
            // ones: one thread on each, pinned there, as more threads than cores (or a small core in the mix) stall every step
            + "A=$(awk '/Cpus_allowed_list/ {print $2}' /proc/self/status); L=''\n"
            + "for r in $(echo \"$A\" | tr , ' '); do for i in $(seq ${r%-*} ${r#*-}); do L=\"$L $i\"; done; done\n"
            + "MAX=0; for i in $L; do f=$(cat /sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq 2>/dev/null || echo 0); [ \"$f\" -gt \"$MAX\" ] && MAX=$f; done\n"
            + "BIG=''; N=0; MASK=0; for i in $L; do f=$(cat /sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq 2>/dev/null || echo 0); [ \"$f\" -ge $((MAX * 9 / 10)) ] && { BIG=\"$BIG,$i\"; N=$((N + 1)); MASK=$((MASK | (1 << i))); }; done\n"
            + "BIG=${BIG#,}; PIN=''\n"
            + "if [ \"$N\" -ge 1 ] && [ -x /system/bin/taskset ]; then PIN=\"/system/bin/taskset $(printf %x $MASK)\"; else N=$(nproc); fi\n"
            + "echo \"TN-HUD: cores allowed $A, using $N on ${BIG:-all}\" >\"$HOME/.tnhud/server.log\"\n"
            // the graphics chip first (llama.cpp's OpenCL backend, tuned for Adreno): every layer on it; if no attempt
            // comes up with layers on it within a minute (no backend, no driver), the CPU as before
            + "run() { $PIN llama-server -m \"$M\" --host 127.0.0.1 --port " + PORT + " --api-key \"$KEY\" --jinja -c 4096 -np 1 -t \"$N\" \"$@\" >>\"$HOME/.tnhud/server.log\" 2>&1 & P=$!; }\n"
            + "up() { for i in $(seq 1 ${1:-60}); do kill -0 $P 2>/dev/null || return 1; tail -n +$S \"$HOME/.tnhud/server.log\" | grep -qE 'server is listening|listening on http' && return 0; sleep 1; done; return 1; }\n"
            // up (the OpenCL backend builds its kernels first: ~45 s on the Adreno 750), and this attempt's log lines without
            // llama.cpp's own no-GPU messages (current builds no longer print the offloaded-layers line by default)
            + "gpu() { S=$(( $(wc -l < \"$HOME/.tnhud/server.log\") + 1 )); echo \"TN-HUD: trying the graphics chip ($1)\" >>\"$HOME/.tnhud/server.log\"; run -ngl 99\n"
            + "  if up 150 && ! tail -n +$S \"$HOME/.tnhud/server.log\" | grep -qiE 'no usable GPU|platform IDs not available|offloaded 0/|failed to (create|initiali[sz]e)'; then return 0; fi\n"
            + "  kill $P 2>/dev/null; sleep 0.5; return 1; }\n"
            + "VCL=''; for f in /vendor/lib64/libOpenCL.so /system/vendor/lib64/libOpenCL.so; do [ -s \"$f\" ] && { VCL=$f; break; }; done\n"
            + "OK=0\n"
            + "if [ \"$GPU\" = 1 ] && [ -n \"$VCL\" ] && ls $PREFIX/lib/libggml-opencl.so >/dev/null 2>&1; then\n"
            + "  export LD_LIBRARY_PATH=$PREFIX/lib:${VCL%/*}\n"   // the driver's own libraries (libOpenCL_adreno.so) beside it
            // the phone's OpenCL library directly (public, so Termux may load it; on Qualcomm it is itself a loader that finds
            // the Adreno driver): Termux's ocl-icd finds no platform when opencl-vendor-driver's copy of it stayed empty
            // (its install script needs patchelf and readelf)
            + "  export LD_PRELOAD=$VCL; gpu 'phone driver' && OK=1; unset LD_PRELOAD\n"
            // else through Termux's loader, pointed at the same library
            + "  if [ $OK = 0 ]; then export OCL_ICD_FILENAMES=$VCL OCL_ICD_ASSUME_ICD_EXTENSION=1; gpu 'ocl-icd' && OK=1; fi\n"
            + "  [ $OK = 1 ] || { unset LD_LIBRARY_PATH OCL_ICD_FILENAMES OCL_ICD_ASSUME_ICD_EXTENSION; echo 'TN-HUD: graphics chip failed, CPU instead' >>\"$HOME/.tnhud/server.log\"; }\n"
            + "fi\n"
            + "[ $OK = 1 ] || run\n"
            + "while kill -0 $P 2>/dev/null; do\n"
            + "  sleep 30\n"
            + "  F=$(cat \"$HOME/.tnhud/fg\" 2>/dev/null || echo 0); B=$(cat \"$HOME/.tnhud/bg\" 2>/dev/null || echo 0)\n"
            + "  [ $(date +%s) -gt $(( F > B ? F : B )) ] && kill $P\n"   // your own use keeps it your idle time; background use 5 minutes
            + "done\n";

    /** a visible Termux session: install llama-cpp, download the model (resumable), check its SHA-256, write the wrapper */
    static String setupScript(String[] m) {
        return "set -e\n"
                + "echo 'TN-HUD: setting up the on-device model (" + m[0] + ", " + m[4] + ")'\n"
                + "pkg install -y llama-cpp curl\n"
                + "pkg install -y llama-cpp-backend-opencl || echo 'TN-HUD: no graphics-chip backend; the CPU it is'\n"   // Adreno: much faster reading of the prompt, cooler
                + "pkg install -y ocl-icd opencl-vendor-driver 2>/dev/null || pkg install -y ocl-icd 2>/dev/null || true\n"   // the OpenCL loader and the phone's own driver behind it
                + "mkdir -p ~/.tnhud/models && chmod 700 ~/.tnhud\n"
                + "cd ~/.tnhud/models\n"
                + "if ! echo '" + m[3] + "  " + m[1] + "' | sha256sum -c --status 2>/dev/null; then\n"
                // a dropped connection (the CDN closes long downloads now and then) resumes where it stopped, up to 30 times;
                // a stall under 10 kB/s for 60 s counts as dropped
                + "  for i in $(seq 1 30); do\n"
                + "    curl -L --fail -C - --speed-limit 10240 --speed-time 60 -o '" + m[1] + ".part' '" + m[2] + "' && break\n"
                + "    [ \"$(stat -c %s '" + m[1] + ".part' 2>/dev/null || echo 0)\" -ge " + bytes(m) + " ] && break\n"   // already whole: the server refuses a range past the end
                + "    echo \"TN-HUD: connection dropped, resuming ($i of 30)\"; sleep 5\n"
                + "  done\n"
                + "  if echo '" + m[3] + "  " + m[1] + ".part' | sha256sum -c; then mv '" + m[1] + ".part' '" + m[1] + "'\n"
                + "  else rm -f '" + m[1] + ".part'; echo 'TN-HUD: the download is damaged and was deleted; tap Download & set up to start again.'; exit 1; fi\n"
                + "fi\n"
                + "pkill -x llama-server 2>/dev/null || true; rm -f '" + m[6] + "' '" + m[6] + ".part'\n"   // the older, slower file of this model: the new one replaces it
                + "rm -f ~/.tnhud/models/qwen2.5-*.gguf ~/.tnhud/models/qwen2.5-*.gguf.part\n"   // the Qwen 2.5 models it replaces (up to 3 GB)
                + "rm -f ~/.tnhud/models/gemma-3-*.gguf ~/.tnhud/models/gemma-3-*.gguf.part ~/.tnhud/ask-server.sh\n"   // models no longer offered, and the old wrapper (sent with each start now)
                + "echo; echo 'TN-HUD: ready. Close this session and ask from search: ask ...'\n";
    }

    /** the model file's exact size in bytes (field 7) */
    static long bytes(String[] m) { return Long.parseLong(m[7]); }

    static void setup(Context c) { Termux.session(c, setupScript(model(c))); }

    static final Termux.Result IGNORE = new Termux.Result() { public void on(String o, String e, int x, String err) { } };

    /** start the server (returns at once; the Termux task lasts as long as the server) */
    static final int[] IDLE_MIN = {10, 30, 120, 0};                    // 0: always (stays loaded; restarted if Android stops it)

    /** start the server (returns at once; the Termux task lasts as long as the server). The wrapper goes along each
     *  time, so a setup from an older version never runs stale; the model stays loaded for the chosen idle time. */
    static void start(Context c) { start(c, true); }

    static int idle(Context c) { int m = IDLE_MIN[Math.max(0, Math.min(IDLE_MIN.length - 1, sp(c).getInt("askIdle", 0)))]; return m == 0 ? 10 * 365 * 86400 : m * 60; }

    static final String BOOT_PKG = "com.termux.boot";
    /** Termux:Boot's script: 30 s after the phone starts (network and graphics driver up), the last start again */
    static final String BOOT_ON = "mkdir -p ~/.termux/boot && printf '%s\\n' '#!/data/data/com.termux/files/usr/bin/sh'"
            + " '# TN-HUD: the on-device model after the phone starts (Keep loaded: Always); written and removed by TN-HUD'"
            + " 'sleep 30' '[ -f ~/.tnhud/start.sh ] && nohup bash ~/.tnhud/start.sh >/dev/null 2>&1 &'"
            + " > ~/.termux/boot/tnhud-model.sh && chmod 700 ~/.termux/boot/tnhud-model.sh\n";
    static final String BOOT_OFF = "rm -f ~/.termux/boot/tnhud-model.sh\n";

    /** the boot script's line for a start: written with Always and Termux:Boot installed, else removed */
    static String boot(Context c) {
        boolean want = always(c) && Assist.installed(c, BOOT_PKG);
        sp(c).edit().putBoolean("askBoot", want).apply();
        return want ? BOOT_ON : BOOT_OFF;
    }

    /** Keep loaded: Always */
    static boolean always(Context c) { return IDLE_MIN[Math.max(0, Math.min(IDLE_MIN.length - 1, sp(c).getInt("askIdle", 0)))] == 0; }

    /** called every 15 min (AlertJob): with Always, start the model again when nothing listens (Android stopped Termux,
     *  a reboot); not while the phone is hot or under 30 % */
    static void keepUp(Context c) {
        if (on(c) && blocker(c) == null && sp(c).getBoolean("askBoot", false) != (always(c) && Assist.installed(c, BOOT_PKG))) Termux.run(c, boot(c), IGNORE);   // the setting changed since the last start
        if (!on(c) || !always(c) || blocker(c) != null || !Mind.cool(c)) return;
        if (health() < 0) start(c, true);
    }

    /** fg: you asked (the server stays your idle time); else background use (5 minutes after the last call) */
    static void start(Context c, boolean fg) {
        int idle = fg || always(c) ? idle(c) : 300;
        String body = WRAPPER.substring(WRAPPER.indexOf('\n') + 1);
        final String[] m = model(c);
        startError = null; startedFor = m[1];
        String script = "set -- '" + m[1] + "' '" + key(c) + "' " + idle + " '" + m[6] + "' " + (sp(c).getBoolean("askGpu", true) ? 1 : 0) + "\n" + body;
        // kept as ~/.tnhud/start.sh (the directory is private): Termux:Boot replays the last start after the phone starts
        String cmd = "mkdir -p ~/.tnhud && cat > ~/.tnhud/start.sh <<'TNHUD_START'\n" + script + "TNHUD_START\nchmod 700 ~/.tnhud/start.sh\n" + boot(c) + "exec bash ~/.tnhud/start.sh\n";
        Termux.run(c, cmd, new Termux.Result() { public void on(String o, String e, int exit, String err) {
            if (exit == 2) startError = m[0] + " isn't on the phone yet: Settings \u203a Learning & model \u203a On-device model \u203a Download & set up.";
            else if (err != null) startError = err;
        } });
    }

    /** the running server has the model's older, slower file (its new one not downloaded yet) */
    static volatile boolean older;

    /** why the last start failed (the model file missing, Termux refusing), or null */
    static volatile String startError;

    /** the file name of the model the running server has loaded, or null when it can't be told */
    static String loadedFile(Context c) {
        Local r = null;
        try {
            r = Local.open("GET", "/props", null, key(c), 3000);
            if (r.code != 200) return null;
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = r.in.read(b)) > 0) o.write(b, 0, n);
            String p = new org.json.JSONObject(o.toString("UTF-8")).optString("model_path", "");
            return p.isEmpty() ? null : p.substring(p.lastIndexOf('/') + 1);
        } catch (Throwable t) { return null; }
        finally { if (r != null) r.close(); }
    }

    /** make sure the chosen model is the one running: start it when nothing runs, restart when another model (one
     *  chosen before, or left from an older version) is loaded, else keep it alive. Returns the health seen, or 0 after a restart. */
    static int ensure(Context c) { return ensure(c, true); }

    static int ensure(Context c, boolean fg) {
        lastFg = fg;
        int hs = health();
        if (hs < 0) start(c, fg);
        else if (hs == 200) {
            String f = loadedFile(c);
            String[] m = model(c);
            boolean fallback = f != null && !f.equals(m[1]) && !f.equals(m[6]) && m[1].equals(startedFor);   // started for this model, but it isn't downloaded: another file stood in
            if (f != null && !f.equals(m[1]) && !f.equals(m[6]) && !fallback) { start(c, fg); return 0; }   // the wrapper stops the old server first
            older = f != null && (f.equals(m[6]) || fallback);
            keepAlive(c);
        } else keepAlive(c);
        return hs;
    }

    static volatile long warmedAt;

    /** start loading the model ahead of the question (opening Ask, typing "ask"): at most every 20 s, never when off */
    static void warm(final Context c) {
        if (!on(c) || blocker(c) != null || System.currentTimeMillis() - warmedAt < 20000) return;
        warmedAt = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            try { ensure(c); } catch (Throwable ignored) { }
        } }).start();
    }

    static void stop(Context c) { Termux.run(c, "pkill -x llama-server", IGNORE); }

    static volatile boolean lastFg = true;
    static volatile String startedFor;                                    // the model file the last start asked for

    /** a question keeps the server from stopping itself: your own for your idle time, background use for 5 minutes */
    static void keepAlive(Context c) {
        boolean fg = lastFg || always(c);
        long until = System.currentTimeMillis() / 1000 + (fg ? idle(c) : 300);
        String f = fg ? "fg" : "bg";
        try { Termux.run(c, "touch ~/.tnhud/last; o=$(cat ~/.tnhud/" + f + " 2>/dev/null || echo 0); [ " + until + " -gt \"$o\" ] && echo " + until + " > ~/.tnhud/" + f, IGNORE); } catch (Throwable ignored) { }
    }

    /** the model files in Termux, one "bytes name" line each (finished and half-downloaded) */
    static void installed(Context c, Termux.Result r) {
        Termux.run(c, "cd ~/.tnhud/models 2>/dev/null || exit 0; for f in *.gguf *.gguf.part; do [ -f \"$f\" ] && stat -c '%s %n' \"$f\"; done; exit 0", r);
    }

    /** only plain model file names reach the shell */
    static boolean modelFile(String f) { return f != null && f.matches("[A-Za-z0-9._-]+\\.gguf(\\.part)?"); }

    /** delete one model file; the server is stopped first when it has that model loaded */
    static void remove(Context c, String f, Termux.Result r) {
        if (!modelFile(f)) { r.on("", "", -1, "Not a model file: " + f); return; }
        String base = f.endsWith(".part") ? f.substring(0, f.length() - 5) : f;
        Termux.run(c, "pgrep -a -x llama-server | grep -qF '/" + base + " ' && pkill -x llama-server; rm -f \"$HOME/.tnhud/models/" + f + "\"", r);
    }

    static void forget(Context c) { Termux.session(c, "pkill -x llama-server; rm -rf ~/.tnhud/models; echo 'TN-HUD: models deleted.'"); }

    // ---------------------------------------------------------------- the server

    /** 200 when the model is loaded, 503 while it loads, -1 when nothing listens */
    static int health() {
        Local r = null;
        try { r = Local.open("GET", "/health", null, null, 1500); return r.code; }
        catch (Throwable t) { return -1; }
        finally { if (r != null) r.close(); }
    }

    interface Stream { void on(String piece); }

    /** one answer, not streamed; with a JSON schema the model can only answer in that shape */
    static String complete(Context c, org.json.JSONArray messages, org.json.JSONObject schema, int max) throws Exception {
        org.json.JSONObject body = new org.json.JSONObject();
        body.put("messages", messages); body.put("max_tokens", max); body.put("temperature", schema != null ? 0.1 : 0.4);
        body.put("chat_template_kwargs", new org.json.JSONObject().put("enable_thinking", false));   // Qwen 3 would think aloud first: slower, and not needed for these
        body.put("t_max_predict_ms", 30000);                          // the server stops generating after 30 s, even if nobody waits any more
        body.put("cache_prompt", true);
        if (schema != null) body.put("response_format", new org.json.JSONObject().put("type", "json_object").put("schema", schema));
        Local r = post(c, body);
        try {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[16384]; int n;
            while ((n = r.in.read(b)) > 0) o.write(b, 0, n);
            org.json.JSONObject js = new org.json.JSONObject(o.toString("UTF-8"));
            return js.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "");
        } finally { r.close(); }
    }

    static Local post(Context c, org.json.JSONObject body) throws Exception {
        Local r = Local.open("POST", "/v1/chat/completions", body.toString(), key(c), 120000);
        if (r.code != 200) { r.close(); throw new java.io.IOException("the model answered " + r.code); }
        return r;
    }

    /**
     * A minimal HTTP/1.1 client for 127.0.0.1 only, over a plain socket. Android refuses cleartext HTTP for the whole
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

    /** stream an answer to the conversation (OpenAI-style messages); throws on failure */
    static void chat(Context c, org.json.JSONArray messages, Stream out) throws Exception {
        org.json.JSONObject body = new org.json.JSONObject();
        body.put("messages", messages); body.put("stream", true); body.put("max_tokens", 700); body.put("temperature", 0.7);
        body.put("chat_template_kwargs", new org.json.JSONObject().put("enable_thinking", false));
        Local h = post(c, body);
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(h.in, "UTF-8"));
        try {
            String ln;
            while ((ln = r.readLine()) != null) {
                if (!ln.startsWith("data:")) continue;
                String d = ln.substring(5).trim();
                if (d.equals("[DONE]")) break;
                org.json.JSONArray ch = new org.json.JSONObject(d).optJSONArray("choices");
                org.json.JSONObject delta = ch == null || ch.length() == 0 ? null : ch.getJSONObject(0).optJSONObject("delta");
                String piece = delta == null ? null : delta.optString("content", null);
                if (piece != null && !piece.equals("null") && !piece.isEmpty()) out.on(piece);
            }
        } finally { h.close(); }
    }
}
