package com.tokyonight.hud.live;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Ask's setup, in the app: what the NPU needs, downloaded onto the phone and checked, into the app's private folder
 * (files/ask). Nothing of it is in the APK.
 *   the model     Gemma 3 1B, int4, compiled for the Snapdragon 8 Gen 3's HTP (litert-community/Gemma3-1B-IT on Hugging
 *                 Face, sm8650 build, 690 MB). Gemma is gated: the Hugging Face read token (Settings, or hf_token.txt pushed
 *                 into the app folder, see token) goes with the
 *                 request (once you have accepted Google's Gemma terms there), and only to huggingface.co. The file is
 *                 checked against the SHA-256 Hugging Face states for it (its X-Linked-ETag) and its size.
 *   the runtime   Qualcomm's QNN runtime (com.qualcomm.qti:qnn-runtime, Maven Central, under Qualcomm's own licence) and
 *                 LiteRT's Qualcomm dispatch (com.google.ai.edge.litert:litert-npu-runtime-qualcomm, Google's Maven,
 *                 Apache 2.0): each AAR is checked against its SHA-256 below, and only the libraries this phone's HTP
 *                 (V75) needs are kept from it (about 31 MB of the 84 MB download).
 * Downloads resume where they stopped. One setup at a time; its progress is in status.
 */
final class AskSetup {
    private AskSetup() { }

    static final String MODEL = "Gemma3-1B-IT_q4_ekv1280_sm8650.litertlm";
    static final String MODEL_URL = "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/" + MODEL;
    static final long MODEL_BYTES = 690094080L;
    static final String QNN_URL = "https://repo1.maven.org/maven2/com/qualcomm/qti/qnn-runtime/2.53.0/qnn-runtime-2.53.0.aar";
    static final String QNN_SHA = "19145be81c2a0d9d067a8b9570dbda29686946757f482337cff25fd8126bccb7";
    static final String DISPATCH_URL = "https://dl.google.com/android/maven2/com/google/ai/edge/litert/litert-npu-runtime-qualcomm/2.4.1/litert-npu-runtime-qualcomm-2.4.1.aar";
    static final String DISPATCH_SHA = "bcdb085afef54baea3624fa6effc98c0535a06aad97e969f7e87b25303e8599d";
    /** in the order the model's process loads them (the skel is for the DSP and is only read from the folder) */
    static final String[] NPU_LIBS = {"libQnnSystem.so", "libQnnHtp.so", "libQnnHtpV75Stub.so", "libQnnHtpV75Skel.so", "libLiteRtDispatch_Qualcomm.so"};

    static File dir(Context c) { File d = new File(c.getFilesDir(), "ask"); d.mkdirs(); return d; }
    static File npuDir(Context c) { File d = new File(dir(c), "npu"); d.mkdirs(); return d; }
    static File model(Context c) { return new File(dir(c), MODEL); }

    static boolean modelReady(Context c) { File f = model(c); return f.isFile() && f.length() == MODEL_BYTES; }
    static boolean npuReady(Context c) { for (String l : NPU_LIBS) if (!new File(npuDir(c), l).isFile()) return false; return true; }

    /** the Hugging Face read token: from Settings, or once from hf_token.txt in TN-HUD's app folder
     *  (Android/data/com.tokyonight.hud.live/files, where adb can push it), which is then kept in Settings and deleted */
    static String token(Context c) {
        String t = Prefs.of(c).getString("askHfToken", "").trim();
        File ext = c.getExternalFilesDir(null);
        File f = ext == null ? null : new File(ext, "hf_token.txt");
        if (f != null && f.isFile()) {
            try {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
                String ln; try { ln = r.readLine(); } finally { r.close(); }
                if (ln != null && ln.trim().matches("hf_[A-Za-z0-9]{20,}")) { t = ln.trim(); Prefs.of(c).edit().putString("askHfToken", t).apply(); }
            } catch (Throwable ignored) { }
            f.delete();                                           // never left lying in shared storage
        }
        return t;
    }

    static volatile String status = "";
    static volatile boolean running;

    interface Done { void on(String error); }

    /** everything missing, downloaded and checked; done runs on this worker thread with null or what went wrong */
    static void run(final Context c, final Done done) {
        if (running) { done.on("A setup is already running."); return; }
        running = true;
        new Thread(new Runnable() { public void run() {
            String err = null;
            try {
                if (!npuReady(c)) {
                    status = "Qualcomm's NPU runtime…";
                    extract(c, fetch(c, QNN_URL, new File(dir(c), "qnn.aar.part"), null, QNN_SHA, 84395958L), "jni/arm64-v8a/");
                    status = "LiteRT's Qualcomm dispatch…";
                    extract(c, fetch(c, DISPATCH_URL, new File(dir(c), "dispatch.aar.part"), null, DISPATCH_SHA, 596163L), "jni/arm64-v8a/");
                    if (!npuReady(c)) throw new IllegalStateException("the runtime downloads didn't have every library this phone needs");
                }
                if (!modelReady(c)) {
                    String tk = token(c);
                    if (tk.isEmpty()) throw new IllegalStateException("No Hugging Face token: accept the Gemma terms on huggingface.co (litert-community/Gemma3-1B-IT), make a read token and paste it above.");
                    status = "Gemma 3 1B for the NPU…";
                    File part = fetch(c, MODEL_URL, new File(dir(c), MODEL + ".part"), tk, null, MODEL_BYTES);
                    if (!part.renameTo(model(c))) throw new java.io.IOException("couldn't keep the model file");
                }
                status = "Ready.";
            } catch (Throwable t) {
                err = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                status = "Setup stopped: " + err;
            } finally { running = false; }
            done.on(err);
        } }, "tnhud-ask-setup").start();
    }

    /** one file over HTTPS into part, resuming what is there; checked against sha (or, without one, the SHA-256 the
     *  server states as X-Linked-ETag) and the size. Returns the finished file. */
    static File fetch(Context c, String url, File part, String token, String sha, long size) throws Exception {
        String want = sha;
        for (int attempt = 0; attempt < 30; attempt++) {
            long have = part.isFile() ? part.length() : 0;
            if (have > size) { part.delete(); have = 0; }
            if (have == size) break;
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(15000); h.setReadTimeout(30000); h.setInstanceFollowRedirects(false);
            if (token != null) h.setRequestProperty("Authorization", "Bearer " + token);
            if (have > 0) h.setRequestProperty("Range", "bytes=" + have + "-");
            int code = h.getResponseCode();
            if (code / 100 == 3) {                                     // Hugging Face hands files to its CDN: the token stays behind
                String loc = h.getHeaderField("Location");
                if (want == null) { String e = h.getHeaderField("X-Linked-ETag"); if (e != null) want = e.replace("\"", "").trim(); }
                h.disconnect();
                h = (HttpURLConnection) new URL(new URL(url), loc).openConnection();
                h.setConnectTimeout(15000); h.setReadTimeout(30000);
                if (have > 0) h.setRequestProperty("Range", "bytes=" + have + "-");
                code = h.getResponseCode();
            }
            if (code == 401 || code == 403) throw new SecurityException("Hugging Face refused the token (" + code + "): accept the Gemma terms on the model's page, and check the token can read");
            if (code != 200 && code != 206) throw new java.io.IOException(url.substring(url.lastIndexOf('/') + 1) + ": HTTP " + code);
            boolean append = code == 206 && have > 0;
            InputStream in = h.getInputStream();
            FileOutputStream out = new FileOutputStream(part, append);
            long done = append ? have : 0;
            try {
                byte[] b = new byte[1 << 16]; int n;
                while ((n = in.read(b)) > 0) {
                    out.write(b, 0, n); done += n;
                    status = status.replaceAll(" \\d+ %$", "") + " " + (done * 100 / size) + " %";
                }
            } catch (java.io.IOException e) { continue; }             // dropped: resume
            finally { try { out.close(); } catch (Throwable ignored) { } try { in.close(); } catch (Throwable ignored) { } h.disconnect(); }
        }
        if (part.length() != size) throw new java.io.IOException(part.getName() + ": the download didn't finish");
        if (want != null && want.matches("[0-9a-f]{64}") && !want.equals(sha256(part))) { part.delete(); throw new java.io.IOException(part.getName() + ": the checksum doesn't match (deleted; try again)"); }
        return part;
    }

    static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new java.io.FileInputStream(f);
        try { byte[] b = new byte[1 << 16]; int n; while ((n = in.read(b)) > 0) md.update(b, 0, n); } finally { in.close(); }
        StringBuilder s = new StringBuilder();
        for (byte x : md.digest()) s.append(String.format(java.util.Locale.ROOT, "%02x", x));
        return s.toString();
    }

    /** the NPU libraries this phone needs, out of an AAR into npu/; the AAR is deleted afterwards */
    static void extract(Context c, File aar, String prefix) throws Exception {
        ZipInputStream z = new ZipInputStream(new java.io.FileInputStream(aar));
        try {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                String n = e.getName();
                if (!n.startsWith(prefix)) continue;
                String name = n.substring(prefix.length());
                boolean want = false;
                for (String l : NPU_LIBS) if (l.equals(name)) want = true;
                if (!want) continue;
                File tmp = new File(npuDir(c), name + ".tmp");
                FileOutputStream out = new FileOutputStream(tmp);
                try { byte[] b = new byte[1 << 16]; int k; while ((k = z.read(b)) > 0) out.write(b, 0, k); } finally { out.close(); }
                File lib = new File(npuDir(c), name);
                if (!tmp.renameTo(lib)) throw new java.io.IOException("couldn't keep " + name);
                lib.setReadOnly();                                    // Android 14+ loads native code only from files the app can't write
            }
        } finally { z.close(); aar.delete(); }
    }

    /** the model and the runtime, gone from the phone */
    static void forget(Context c) {
        File[] fs = npuDir(c).listFiles();
        if (fs != null) for (File f : fs) f.delete();
        fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) if (f.isFile()) f.delete();
    }

    /** bytes on the phone: {model, runtime} */
    static long[] usage(Context c) {
        long m = 0, r = 0;
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) if (f.isFile()) m += f.length();
        fs = npuDir(c).listFiles();
        if (fs != null) for (File f : fs) r += f.length();
        return new long[]{m, r};
    }
}
