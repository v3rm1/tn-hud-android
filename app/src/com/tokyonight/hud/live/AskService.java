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
 * Ask's model, in a process of its own (":ask", see the manifest): LiteRT-LM running Gemma 3 1B on the phone's NPU
 * (Qualcomm's HTP, through LiteRT's Qualcomm dispatch and the QNN runtime that Ask's setup downloads onto the phone).
 * TN-HUD binds to it while Ask is in use; when the last binding goes (the idle time is up) the model is closed and the
 * process ends, so its memory comes back at once and never weighs on the home screen.
 *
 * It answers on 127.0.0.1:Ask.PORT in the small subset of the OpenAI chat API that llama-server used to answer, so
 * Ask's clients didn't change: GET /health (200 loaded, 503 loading, 500 failed, with the reason), GET /props
 * ({model_path}), POST /v1/chat/completions (messages, max_tokens, stream, response_format with a JSON schema). The
 * key goes with every request but /health. One answer at a time; each request is its own conversation, its earlier
 * turns given as the conversation's opening, cut from the oldest to fit the model's 1,280-token window.
 */
public final class AskService extends Service {
    static final String EX_MODEL = "model", EX_NPU = "npu", EX_KEY = "key";
    static final int WINDOW = 1280;                               // the NPU build's KV cache (ekv1280)

    volatile Engine engine;
    volatile String state = "loading", error;
    String key, modelPath;
    ServerSocket server;
    final Object lock = new Object();

    @Override public IBinder onBind(Intent i) {
        if (server == null) {
            key = i.getStringExtra(EX_KEY);
            modelPath = i.getStringExtra(EX_MODEL);
            final String npu = i.getStringExtra(EX_NPU);
            serve();
            new Thread(new Runnable() { public void run() { load(npu); } }, "tnhud-ask-load").start();
        }
        return new android.os.Binder();
    }

    /** the last binding gone: the model closed and the process ended, so all its memory is free again */
    @Override public boolean onUnbind(Intent i) {
        try { if (server != null) server.close(); } catch (Throwable ignored) { }
        synchronized (lock) { try { if (engine != null) engine.close(); } catch (Throwable ignored) { } engine = null; }
        stopSelf();
        android.os.Process.killProcess(android.os.Process.myPid());
        return false;
    }

    /** Qualcomm's libraries from the folder Ask's setup filled, loaded by full path before the engine needs them (an
     *  app can't put its own folder on the library path), with the folder on the DSP's search path for the HTP skel */
    void load(String npu) {
        try {
            if (modelPath == null || !new java.io.File(modelPath).isFile()) throw new IllegalStateException("the model file isn't on the phone");
            try { android.system.Os.setenv("ADSP_LIBRARY_PATH", npu + ";/vendor/lib/rfsa/adsp;/vendor/dsp/cdsp;/system/lib/rfsa/adsp;/vendor/dsp", true); } catch (Throwable ignored) { }
            for (String lib : AskSetup.NPU_LIBS) {
                if (lib.contains("Skel")) { new java.io.File(npu, lib).setReadOnly(); continue; }                   // the skel runs on the DSP, not in this process
                java.io.File f = new java.io.File(npu, lib);
                if (!f.isFile()) throw new IllegalStateException(lib + " is missing: Download & set up again");
                if (f.canWrite() && !f.setReadOnly()) throw new IllegalStateException(lib + " couldn't be made read-only");   // Android 14+ won't load a writable library
                System.load(f.getAbsolutePath());
            }
            Engine e = new Engine(new EngineConfig(modelPath, new Backend.NPU(npu), null, null, null, null, getCacheDir().getPath()));
            e.initialize();
            synchronized (lock) { engine = e; }
            state = "ready";
        } catch (Throwable t) {
            error = "the NPU didn't start: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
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
                reply(out, code, new org.json.JSONObject().put("status", state).put("error", error == null ? "" : error).toString());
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
        synchronized (lock) {
            if (engine == null) { reply(out, 503, "{\"error\":\"closed\"}"); return; }
            Contents sc = system.isEmpty() ? null : Contents.Companion.of(system);
            ConversationConfig cc = new ConversationConfig(sc, opening, Collections.<com.google.ai.edge.litertlm.ToolProvider>emptyList(), null, true, null,
                    Collections.<String, Object>emptyMap(), null, false, max, null, rf != null);
            Conversation conv = engine.createConversation(cc);
            try {
                if (!stream) {
                    Message a;
                    try { a = conv.sendMessage(Message.Companion.user(question), Collections.<String, Object>emptyMap(), null, null, null, max, null, rf); }
                    catch (Throwable t) {
                        if (rf == null) throw t;                     // the schema couldn't be held to on this backend: the prompt asks for the shape anyway
                        a = conv.sendMessage(Message.Companion.user(question), Collections.<String, Object>emptyMap(), null, null, null, max, null, null);
                    }
                    String text = a.toString();
                    org.json.JSONObject r = new org.json.JSONObject().put("choices", new org.json.JSONArray().put(new org.json.JSONObject()
                            .put("message", new org.json.JSONObject().put("role", "assistant").put("content", text))));
                    reply(out, 200, r.toString());
                    return;
                }
                out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n".getBytes("UTF-8"));
                out.flush();
                final CountDownLatch done = new CountDownLatch(1);
                final Throwable[] err = new Throwable[1];
                conv.sendMessageAsync(Message.Companion.user(question), new MessageCallback() {
                    public void onMessage(Message m) {
                        String piece = m.toString();
                        if (piece.isEmpty()) return;
                        try { chunk(out, "data: " + new org.json.JSONObject().put("choices", new org.json.JSONArray().put(new org.json.JSONObject()
                                .put("delta", new org.json.JSONObject().put("content", piece)))) + "\n\n"); }
                        catch (Throwable t) { err[0] = t; }
                    }
                    public void onDone() { done.countDown(); }
                    public void onError(Throwable t) { err[0] = t; done.countDown(); }
                }, Collections.<String, Object>emptyMap(), null, null, null, max);
                if (!done.await(120, TimeUnit.SECONDS)) conv.cancelProcess();
                chunk(out, "data: [DONE]\n\n");
                out.write("0\r\n\r\n".getBytes("UTF-8")); out.flush();
                if (err[0] != null) android.util.Log.w("tnhud", "ask: stream", err[0]);
            } finally { try { conv.close(); } catch (Throwable ignored) { } }
        }
    }

    static void chunk(OutputStream out, String s) throws java.io.IOException {
        byte[] b = s.getBytes("UTF-8");
        out.write((Integer.toHexString(b.length) + "\r\n").getBytes("UTF-8")); out.write(b); out.write("\r\n".getBytes("UTF-8")); out.flush();
    }
}
