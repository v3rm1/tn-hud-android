package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * "ask …" in search, answered by a language model running on this phone: llama.cpp's llama-server in Termux, bound
 * to 127.0.0.1 with a random API key only TN-HUD knows, so nothing leaves the phone and other apps can't use it.
 * Off until switched on (Settings › Learning & sensors › On-device model); the download is a separate, visible step:
 * a Termux session installs llama-cpp, fetches the chosen GGUF from Hugging Face and checks its SHA-256.
 * The server starts on the first question (loading takes a few seconds) and stops itself after 10 minutes unused.
 */
final class Ask {
    private Ask() { }

    static final int PORT = 8742;

    /** {name, file, url, sha256, size, licence} */
    static final String[][] MODELS = {
            {"Gemma 3 1B", "gemma-3-1b-it-Q4_K_M.gguf", "https://huggingface.co/ggml-org/gemma-3-1b-it-GGUF/resolve/main/gemma-3-1b-it-Q4_K_M.gguf",
                    "8ccc5cd1f1b3602548715ae25a66ed73fd5dc68a210412eea643eb20eb75a135", "0.8 GB", "Gemma terms"},
            {"Qwen 2.5 1.5B", "qwen2.5-1.5b-instruct-q4_k_m.gguf", "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
                    "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e", "1.1 GB", "Apache 2.0"},
            {"Gemma 3 4B", "gemma-3-4b-it-Q4_K_M.gguf", "https://huggingface.co/ggml-org/gemma-3-4b-it-GGUF/resolve/main/gemma-3-4b-it-Q4_K_M.gguf",
                    "882e8d2db44dc554fb0ea5077cb7e4bc49e7342a1f0da57901c0802ea21a0863", "2.5 GB", "Gemma terms"}};

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("askOn", false); }
    static String[] model(Context c) { return MODELS[Math.max(0, Math.min(MODELS.length - 1, sp(c).getInt("askModel", 0)))]; }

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
    static final String WRAPPER = "#!/data/data/com.termux/files/usr/bin/bash\n"
            + "# TN-HUD's on-device model: llama-server on 127.0.0.1:" + PORT + ", stopped after $3 seconds unused (default 600)\n"
            + "M=\"$HOME/.tnhud/models/$1\"; KEY=\"$2\"; IDLE=\"${3:-600}\"\n"
            + "[ -f \"$M\" ] || { echo \"no model $1\" >&2; exit 2; }\n"
            + "pkill -f 'llama-server.*--port " + PORT + "' 2>/dev/null; sleep 0.3\n"
            + "touch \"$HOME/.tnhud/last\"\n"
            + "llama-server -m \"$M\" --host 127.0.0.1 --port " + PORT + " --api-key \"$KEY\" -c 4096 -t 6 >\"$HOME/.tnhud/server.log\" 2>&1 &\n"
            + "P=$!\n"
            + "while kill -0 $P 2>/dev/null; do\n"
            + "  sleep 30\n"
            + "  [ $(( $(date +%s) - $(stat -c %Y \"$HOME/.tnhud/last\") )) -gt \"$IDLE\" ] && kill $P\n"
            + "done\n";

    /** a visible Termux session: install llama-cpp, download the model (resumable), check its SHA-256, write the wrapper */
    static String setupScript(String[] m) {
        return "set -e\n"
                + "echo 'TN-HUD: setting up the on-device model (" + m[0] + ", " + m[4] + ")'\n"
                + "pkg install -y llama-cpp curl\n"
                + "mkdir -p ~/.tnhud/models && chmod 700 ~/.tnhud\n"
                + "cd ~/.tnhud/models\n"
                + "if ! echo '" + m[3] + "  " + m[1] + "' | sha256sum -c --status 2>/dev/null; then\n"
                + "  curl -L --fail -C - -o '" + m[1] + ".part' '" + m[2] + "'\n"
                + "  echo '" + m[3] + "  " + m[1] + ".part' | sha256sum -c && mv '" + m[1] + ".part' '" + m[1] + "'\n"
                + "fi\n"
                + "cat > ~/.tnhud/ask-server.sh <<'TNHUD_EOF'\n" + WRAPPER + "TNHUD_EOF\n"
                + "chmod 700 ~/.tnhud/ask-server.sh\n"
                + "echo; echo 'TN-HUD: ready. Close this session and ask from search: ask ...'\n";
    }

    static void setup(Context c) { Termux.session(c, setupScript(model(c))); }

    static final Termux.Result IGNORE = new Termux.Result() { public void on(String o, String e, int x, String err) { } };

    /** start the server (returns at once; the Termux task lasts as long as the server) */
    static final int[] IDLE_MIN = {10, 30, 120};

    /** start the server (returns at once; the Termux task lasts as long as the server). The wrapper goes along each
     *  time, so a setup from an older version never runs stale; the model stays loaded for the chosen idle time. */
    static void start(Context c) {
        int idle = IDLE_MIN[Math.max(0, Math.min(IDLE_MIN.length - 1, sp(c).getInt("askIdle", 0)))] * 60;
        String body = WRAPPER.substring(WRAPPER.indexOf('\n') + 1);
        Termux.run(c, "set -- '" + model(c)[1] + "' '" + key(c) + "' " + idle + "\n" + body, IGNORE);
    }

    static volatile long warmedAt;

    /** start loading the model ahead of the question (opening Ask, typing "ask"): at most every 20 s, never when off */
    static void warm(final Context c) {
        if (!on(c) || blocker(c) != null || System.currentTimeMillis() - warmedAt < 20000) return;
        warmedAt = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            try { if (health() < 0) start(c); else keepAlive(c); } catch (Throwable ignored) { }
        } }).start();
    }

    static void stop(Context c) { Termux.run(c, "pkill -f 'llama-server.*--port " + PORT + "'", IGNORE); }

    /** a question keeps the server from stopping itself */
    static void keepAlive(Context c) { try { Termux.run(c, "touch ~/.tnhud/last", IGNORE); } catch (Throwable ignored) { } }

    static void forget(Context c) { Termux.session(c, "pkill -f 'llama-server.*--port " + PORT + "'; rm -rf ~/.tnhud/models; echo 'TN-HUD: models deleted.'"); }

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
        body.put("messages", messages); body.put("stream", true); body.put("max_tokens", 700); body.put("temperature", 0.6);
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
