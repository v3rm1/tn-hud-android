package com.tokyonight.hud.live;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

import com.google.ai.edge.litertlm.Backend;
import com.google.ai.edge.litertlm.Contents;
import com.google.ai.edge.litertlm.ConversationConfig;
import com.google.ai.edge.litertlm.Conversation;
import com.google.ai.edge.litertlm.Engine;
import com.google.ai.edge.litertlm.EngineConfig;
import com.google.ai.edge.litertlm.Message;
import com.google.ai.edge.litertlm.MessageCallback;
import com.google.ai.edge.litertlm.ResponseFormat;
import com.google.ai.edge.litertlm.SamplerConfig;
import com.google.ai.edge.litertlm.ThinkingConfig;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Ask's model, in a process of its own (":ask", see the manifest): LiteRT-LM running Gemma 4 E2B on the phone's graphics
 * chip (LiteRT's OpenCL accelerator; Ask's setup downloads the model onto the phone). An NPU build of the right age for
 * this chip doesn't exist (Gemma 3 1B's from 2025 loses the prompt on the current runtime), and LiteRT-LM's Android API
 * can't compile one on the phone.
 * TN-HUD binds to it while Ask is in use; when the last binding goes (the idle time is up) the model is closed and the
 * process ends, so its memory comes back at once and never weighs on the home screen.
 *
 * It answers on 127.0.0.1:Ask.PORT in the small subset of the OpenAI chat API that llama-server used to answer, so
 * Ask's clients didn't change: GET /health (200 loaded, 503 loading, 500 failed, with the reason), GET /props
 * ({model_path}), POST /v1/chat/completions (messages, max_tokens, stream, response_format with a JSON schema). The
 * key goes with every request but /health. One answer at a time; each request is its own conversation, its earlier
 * turns given as the conversation's opening, cut from the oldest to fit the 8,192-token window.
 * The temperature asked for is used (Gemma's sampling: top-k 64, top-p 0.95). Two conversations are kept so the model
 * doesn't read the same text twice: the last chat, after its answer (a follow-up that carries the same turns goes on
 * from it), and a fresh one-shot with its system text (cloned for each request with that text). Each answer carries
 * its timings (time to the first word, tokens per second, tokens read and reused, the process's memory).
 */
public final class AskService extends Service {
    static final String EX_MODEL = "model", EX_KEY = "key";
    static final int WINDOW = 8192;                               // the window asked for (the model takes up to 32k; memory grows with it): GHOST's instructions and a long chat fit

    volatile Engine engine;
    volatile String state = "loading", error;
    String key, modelPath;
    ServerSocket server;
    final Object lock = new Object();

    // what is kept between requests (under lock); each flag is set once when this LiteRT-LM build turns the feature down
    Conversation lastConv, baseConv;
    String lastKey, baseKey;
    static boolean noSampler, noClone, oneOnly;

    void dropKept() {
        try { if (lastConv != null) lastConv.close(); } catch (Throwable ignored) { }
        try { if (baseConv != null) baseConv.close(); } catch (Throwable ignored) { }
        lastConv = null; baseConv = null; lastKey = null; baseKey = null;
    }

    static String turnsKey(List<String[]> t) {
        StringBuilder b = new StringBuilder();
        for (String[] x : t) b.append('\u0001').append(x[0]).append('\u0002').append(x[1].trim());
        return b.toString();
    }

    /** a new conversation; without the sampler, or with nothing else alive, when this build refuses either */
    Conversation open(Contents sc, List<Message> opening, double temp, int max, boolean json, boolean think) {
        RuntimeException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            SamplerConfig smp = noSampler ? null : new SamplerConfig(32, 0.85, temp, (int) (System.nanoTime() & 0x7FFFFFFF));
            try {
                return engine.createConversation(new ConversationConfig(sc, opening, Collections.<com.google.ai.edge.litertlm.ToolProvider>emptyList(), smp, true, null,
                        Collections.<String, Object>emptyMap(), null, false, max, new ThinkingConfig(think && !json, think && !json ? 512 : -1), json));
            } catch (RuntimeException t) {
                last = t;
                if (lastConv != null || baseConv != null) { oneOnly = true; dropKept(); android.util.Log.w("tnhud", "ask: one conversation at a time", t); }
                else if (!noSampler) { noSampler = true; android.util.Log.w("tnhud", "ask: the sampler was refused", t); }
                else throw t;
            }
        }
        throw last;
    }

    @Override public IBinder onBind(Intent i) {
        if (server == null) {
            key = i.getStringExtra(EX_KEY);
            modelPath = i.getStringExtra(EX_MODEL);
            serve();
            new Thread(new Runnable() { public void run() { load(); } }, "tnhud-ask-load").start();
        }
        return new android.os.Binder();
    }

    /** the last binding gone: the model closed and the process ended, so all its memory is free again */
    @Override public boolean onUnbind(Intent i) {
        try { if (server != null) server.close(); } catch (Throwable ignored) { }
        synchronized (lock) { dropKept(); try { if (engine != null) engine.close(); } catch (Throwable ignored) { } engine = null; }
        stopSelf();
        android.os.Process.killProcess(android.os.Process.myPid());
        return false;
    }

    /** the model onto the graphics chip; its compiled kernels are kept in the cache folder, so later loads are quicker */
    void load() {
        try {
            if (modelPath == null || !new java.io.File(modelPath).isFile()) throw new IllegalStateException("the model file isn't on the phone");
            Engine e = new Engine(new EngineConfig(modelPath, new Backend.GPU(), null, null, WINDOW, null, getCacheDir().getPath()));
            e.initialize();
            synchronized (lock) { engine = e; }
            state = "ready";
        } catch (Throwable t) {
            error = "the graphics chip didn't start the model: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
            state = "error";
            android.util.Log.w("tnhud", "ask: " + error, t);
        }
    }

    // ---------------------------------------------------------------- the local server

    void serve() {
        try {
            server = new ServerSocket();
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), Ask.PORT), 8);
        } catch (Throwable t) { error = "the port is taken: " + t.getMessage(); state = "error"; return; }
        new Thread(new Runnable() { public void run() {
            while (!server.isClosed()) {
                try {
                    final Socket s = server.accept();
                    new Thread(new Runnable() { public void run() { handle(s); } }, "tnhud-ask-req").start();
                } catch (Throwable t) { if (server.isClosed()) return; }
            }
        } }, "tnhud-ask-accept").start();
    }

    void handle(Socket s) {
        try {
            s.setSoTimeout(15000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();
            String req = Ask.Local.line(in);
            if (req == null) return;
            String[] rq = req.split(" ");
            String auth = null; int len = 0; String h;
            while ((h = Ask.Local.line(in)) != null && !h.isEmpty()) {
                String l = h.toLowerCase(Locale.ROOT);
                if (l.startsWith("authorization:")) auth = h.substring(14).trim();
                else if (l.startsWith("content-length:")) try { len = Integer.parseInt(l.substring(15).trim()); } catch (NumberFormatException ignored) { }
            }
            String path = rq.length > 1 ? rq[1] : "/";
            if (path.equals("/health")) {
                int code = "ready".equals(state) ? 200 : "error".equals(state) ? 500 : 503;
                reply(out, code, new org.json.JSONObject().put("status", state).put("error", error == null ? "" : error).put("pss_mb", pssMb()).toString());
                return;
            }
            if (key == null || !("Bearer " + key).equals(auth)) { reply(out, 401, "{\"error\":\"key\"}"); return; }
            if (path.equals("/props")) { reply(out, 200, new org.json.JSONObject().put("model_path", modelPath).toString()); return; }
            if (!path.equals("/v1/chat/completions") || len <= 0 || len > 4 << 20) { reply(out, 404, "{}"); return; }
            byte[] b = new byte[len]; int n = 0;
            while (n < len) { int k = in.read(b, n, len - n); if (k < 0) break; n += k; }
            org.json.JSONObject body = new org.json.JSONObject(new String(b, 0, n, "UTF-8"));
            s.setSoTimeout(0);
            if (engine == null) { reply(out, 503, new org.json.JSONObject().put("error", error == null ? "loading" : error).toString()); return; }
            complete(body, out);
        } catch (Throwable t) {
            android.util.Log.w("tnhud", "ask: request failed", t);
        } finally { try { s.close(); } catch (Throwable ignored) { } }
    }

    static void reply(OutputStream out, int code, String json) throws java.io.IOException {
        byte[] b = json.getBytes("UTF-8");
        out.write(("HTTP/1.1 " + code + " X\r\nContent-Type: application/json\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
        out.write(b); out.flush();
    }

    /** a rough token count (about 3.5 characters a token for English and German) */
    static int tokens(String s) { return s == null ? 0 : (int) Math.ceil(s.length() / 3.5) + 4; }

    void complete(org.json.JSONObject body, final OutputStream out) throws Exception {
        org.json.JSONArray msgs = body.optJSONArray("messages");
        if (msgs == null || msgs.length() == 0) { reply(out, 400, "{\"error\":\"no messages\"}"); return; }
        int max = Math.max(16, Math.min(body.optInt("max_tokens", 400), 600));
        boolean stream = body.optBoolean("stream", false);
        org.json.JSONObject rfo = body.optJSONObject("response_format");
        org.json.JSONObject schema = rfo == null ? null : rfo.optJSONObject("schema");
        // system text first, then the turns; the last user turn is the question
        StringBuilder sys = new StringBuilder();
        List<String[]> turns = new ArrayList<String[]>();
        for (int i = 0; i < msgs.length(); i++) {
            org.json.JSONObject m = msgs.getJSONObject(i);
            String role = m.optString("role", "user"), text = m.optString("content", "");
            if (role.equals("system")) { if (sys.length() > 0) sys.append("\n\n"); sys.append(text); }
            else turns.add(new String[]{role, text});
        }
        if (turns.isEmpty() || !turns.get(turns.size() - 1)[0].equals("user")) { reply(out, 400, "{\"error\":\"no question\"}"); return; }
        String question = turns.remove(turns.size() - 1)[1];
        // the window: the answer's room, the question, the system text, then as many recent turns as fit
        int budget = WINDOW - max - 24 - tokens(question);
        String system = sys.toString();
        if (tokens(system) > budget * 2 / 3) system = system.substring(0, Math.max(0, (int) ((budget * 2 / 3 - 4) * 3.5)));   // a long system text is cut, never the question
        budget -= tokens(system);
        List<Message> opening = new ArrayList<Message>();
        for (int i = turns.size() - 1; i >= 0 && budget > 0; i--) {
            String[] t = turns.get(i);
            int k = tokens(t[1]);
            if (k > budget) break;
            budget -= k;
            opening.add(0, t[0].equals("assistant") ? Message.Companion.model(t[1]) : Message.Companion.user(t[1]));
        }
        ResponseFormat rf = schema == null ? null : ResponseFormat.json(schema.toString());
        double temp = Math.max(0, Math.min(1.5, body.optDouble("temperature", 0.45)));
        boolean think = body.optBoolean("think", false) && rf == null;
        String prefix = (rf != null ? "J" : think ? "R" : "T") + Math.round(temp * 10) + "\u0000" + system;
        boolean whole = opening.size() == turns.size();             // nothing cut: a kept chat can go on from here
        synchronized (lock) {
            if (engine == null) { reply(out, 503, "{\"error\":\"closed\"}"); return; }
            long t0 = System.currentTimeMillis();
            Contents sc = system.isEmpty() ? null : Contents.Companion.of(system);
            Conversation conv = null;
            int reused = 0;
            // 1. a follow-up: the kept chat already holds these turns
            if (whole && lastConv != null && (prefix + turnsKey(turns)).equals(lastKey)) {
                try { reused = lastConv.getTokenCount(); } catch (Throwable ignored) { }
                if (reused + tokens(question) + max + 24 < WINDOW) { conv = lastConv; lastConv = null; lastKey = null; }
                else reused = 0;
            }
            // 2. a one-shot: a clone of the kept fresh conversation with this system text
            if (conv == null && opening.isEmpty() && !noClone && !oneOnly) {
                String bk = prefix;
                if (baseConv == null || !bk.equals(baseKey)) {
                    try { if (baseConv != null) baseConv.close(); } catch (Throwable ignored) { }
                    baseConv = null; baseKey = null;
                    baseConv = open(sc, opening, temp, max, rf != null, think); baseKey = bk;
                }
                if (baseConv != null) {
                    try { conv = baseConv.clone(); try { reused = baseConv.getTokenCount(); } catch (Throwable ignored) { } }
                    catch (Throwable t) { noClone = true; conv = baseConv; baseConv = null; baseKey = null; android.util.Log.w("tnhud", "ask: no clone", t); }
                }
            }
            if (conv == null) {
                if (oneOnly) dropKept();
                conv = open(sc, opening, temp, max, rf != null, think);
            }
            boolean keep = false;
            final long[] first = {0};
            final int[] pieces = {0};
            String text;
            try {
                if (!stream) {
                    Message a;
                    try { a = conv.sendMessage(Message.Companion.user(question), Collections.<String, Object>emptyMap(), null, null, null, max, null, rf); }
                    catch (Throwable t) {
                        if (rf == null) throw t;                     // the schema couldn't be held to on this backend: the prompt asks for the shape anyway
                        android.util.Log.w("tnhud", "ask: schema refused, answering without it: " + t);
                        a = conv.sendMessage(Message.Companion.user(question), Collections.<String, Object>emptyMap(), null, null, null, max, null, null);
                    }
                    text = a.toString();
                    org.json.JSONObject r = new org.json.JSONObject().put("choices", new org.json.JSONArray().put(new org.json.JSONObject()
                            .put("message", new org.json.JSONObject().put("role", "assistant").put("content", text))))
                            .put("timings", timings(conv, t0, 0, tokens(text), reused));
                    reply(out, 200, r.toString());
                } else {
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n".getBytes("UTF-8"));
                    out.flush();
                    final CountDownLatch done = new CountDownLatch(1);
                    final Throwable[] err = new Throwable[1];
                    final StringBuilder all = new StringBuilder();
                    conv.sendMessageAsync(Message.Companion.user(question), new MessageCallback() {
                        public void onMessage(Message m) {
                            String piece = m.toString();
                            if (piece.isEmpty()) return;
                            if (first[0] == 0) first[0] = System.currentTimeMillis();
                            pieces[0]++; all.append(piece);
                            try { chunk(out, "data: " + new org.json.JSONObject().put("choices", new org.json.JSONArray().put(new org.json.JSONObject()
                                    .put("delta", new org.json.JSONObject().put("content", piece)))) + "\n\n"); }
                            catch (Throwable t) { err[0] = t; }
                        }
                        public void onDone() { done.countDown(); }
                        public void onError(Throwable t) { err[0] = t; done.countDown(); }
                    }, Collections.<String, Object>emptyMap(), null, null, null, max);
                    boolean finished = done.await(120, TimeUnit.SECONDS);
                    if (!finished) conv.cancelProcess();
                    text = all.toString();
                    chunk(out, "data: " + new org.json.JSONObject().put("timings", timings(conv, t0, first[0], pieces[0], reused)) + "\n\n");
                    try { chunk(out, "data: [DONE]\n\n"); out.write("0\r\n\r\n".getBytes("UTF-8")); out.flush(); }
                    catch (java.io.IOException gone) { }                 // Ask stops reading at [DONE] and closes: nothing lost
                    if (err[0] != null) android.util.Log.w("tnhud", "ask: stream", err[0]);
                    keep = finished && err[0] == null;
                }
                // a chat is kept for its follow-up, under the key the follow-up will carry (the answer as Ask keeps it)
                if (rf == null && whole && (stream ? keep : true) && !text.isEmpty()) {
                    keep = true;
                    try { if (lastConv != null) lastConv.close(); } catch (Throwable ignored) { }
                    List<String[]> next = new ArrayList<String[]>(turns);
                    String prev = null;
                    for (String[] x : turns) if (x[0].equals("assistant")) prev = x[1];
                    next.add(new String[]{"user", question}); next.add(new String[]{"assistant", Ask.clean(text, prev)});
                    lastConv = conv; lastKey = prefix + turnsKey(next);
                    if (oneOnly) { try { if (baseConv != null) baseConv.close(); } catch (Throwable ignored) { } baseConv = null; baseKey = null; }
                } else keep = false;
            } finally { if (!keep) try { conv.close(); } catch (Throwable ignored) { } }
        }
    }

    /** the answer's timings: time to the first word, decode speed, tokens read now and reused, the process's memory */
    static org.json.JSONObject timings(Conversation conv, long t0, long first, int outTokens, int reused) throws org.json.JSONException {
        long end = System.currentTimeMillis();
        org.json.JSONObject j = new org.json.JSONObject().put("total_ms", end - t0).put("reused_tokens", reused).put("pss_mb", pssMb());
        double ttft = first > 0 ? (first - t0) / 1000.0 : -1, tps = first > 0 && end > first ? outTokens / ((end - first) / 1000.0) : -1;
        int prefill = -1;
        try {
            com.google.ai.edge.litertlm.BenchmarkInfo bi = conv.getBenchmarkInfo();
            if (bi != null) {
                if (bi.getTimeToFirstTokenInSecond() > 0) ttft = bi.getTimeToFirstTokenInSecond();
                if (bi.getLastDecodeTokensPerSecond() > 0) tps = bi.getLastDecodeTokensPerSecond();
                prefill = bi.getLastPrefillTokenCount();
            }
        } catch (Throwable ignored) { }                               // benchmarking off in this build: the measured times stand
        if (ttft < 0) ttft = (end - t0) / 1000.0;
        return j.put("ttft_s", Math.round(ttft * 100) / 100.0).put("tok_s", Math.round(Math.max(0, tps) * 10) / 10.0).put("prefill_tokens", prefill);
    }

    static int pssMb() { try { return (int) (android.os.Debug.getPss() / 1024); } catch (Throwable t) { return -1; } }

    static void chunk(OutputStream out, String s) throws java.io.IOException {
        byte[] b = s.getBytes("UTF-8");
        out.write((Integer.toHexString(b.length) + "\r\n").getBytes("UTF-8")); out.write(b); out.write("\r\n".getBytes("UTF-8")); out.flush();
    }
}
