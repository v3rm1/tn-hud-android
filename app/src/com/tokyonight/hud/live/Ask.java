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
    static final String BASE = "http://127.0.0.1:" + PORT;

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
            + "# TN-HUD's on-device model: llama-server on 127.0.0.1:" + PORT + ", stopped after 10 minutes unused\n"
            + "M=\"$HOME/.tnhud/models/$1\"; KEY=\"$2\"\n"
            + "[ -f \"$M\" ] || { echo \"no model $1\" >&2; exit 2; }\n"
            + "pkill -f 'llama-server.*--port " + PORT + "' 2>/dev/null; sleep 0.3\n"
            + "touch \"$HOME/.tnhud/last\"\n"
            + "llama-server -m \"$M\" --host 127.0.0.1 --port " + PORT + " --api-key \"$KEY\" -c 4096 -t 6 >\"$HOME/.tnhud/server.log\" 2>&1 &\n"
            + "P=$!\n"
            + "while kill -0 $P 2>/dev/null; do\n"
            + "  sleep 30\n"
            + "  [ $(( $(date +%s) - $(stat -c %Y \"$HOME/.tnhud/last\") )) -gt 600 ] && kill $P\n"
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
    static void start(Context c) { Termux.run(c, "bash ~/.tnhud/ask-server.sh '" + model(c)[1] + "' '" + key(c) + "'", IGNORE); }

    static void stop(Context c) { Termux.run(c, "pkill -f 'llama-server.*--port " + PORT + "'", IGNORE); }

    /** a question keeps the server from stopping itself */
    static void keepAlive(Context c) { try { Termux.run(c, "touch ~/.tnhud/last", IGNORE); } catch (Throwable ignored) { } }

    static void forget(Context c) { Termux.session(c, "pkill -f 'llama-server.*--port " + PORT + "'; rm -rf ~/.tnhud/models; echo 'TN-HUD: models deleted.'"); }

    // ---------------------------------------------------------------- the server

    /** 200 when the model is loaded, 503 while it loads, -1 when nothing listens */
    static int health() {
        try {
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(BASE + "/health").openConnection();
            h.setConnectTimeout(800); h.setReadTimeout(1500);
            return h.getResponseCode();
        } catch (Throwable t) { return -1; }
    }

    interface Stream { void on(String piece); }

    /** one answer, not streamed; with a JSON schema the model can only answer in that shape */
    static String complete(Context c, org.json.JSONArray messages, org.json.JSONObject schema, int max) throws Exception {
        org.json.JSONObject body = new org.json.JSONObject();
        body.put("messages", messages); body.put("max_tokens", max); body.put("temperature", schema != null ? 0.1 : 0.4);
        if (schema != null) body.put("response_format", new org.json.JSONObject().put("type", "json_object").put("schema", schema));
        java.net.HttpURLConnection h = post(c, body);
        org.json.JSONObject o = new org.json.JSONObject(Sky.read(h));
        return o.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "");
    }

    static java.net.HttpURLConnection post(Context c, org.json.JSONObject body) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(BASE + "/v1/chat/completions").openConnection();
        h.setRequestMethod("POST"); h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/json");
        h.setRequestProperty("Authorization", "Bearer " + key(c));
        h.setConnectTimeout(3000); h.setReadTimeout(120000);
        java.io.OutputStream os = h.getOutputStream();
        os.write(body.toString().getBytes("UTF-8")); os.close();
        if (h.getResponseCode() != 200) throw new java.io.IOException("the model answered " + h.getResponseCode());
        return h;
    }

    /** stream an answer to the conversation (OpenAI-style messages); throws on failure */
    static void chat(Context c, org.json.JSONArray messages, Stream out) throws Exception {
        org.json.JSONObject body = new org.json.JSONObject();
        body.put("messages", messages); body.put("stream", true); body.put("max_tokens", 700); body.put("temperature", 0.6);
        java.net.HttpURLConnection h = post(c, body);
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(h.getInputStream(), "UTF-8"));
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
        } finally { r.close(); }
    }
}
