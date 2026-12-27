package com.tokyonight.hud.live;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Ask's setup, in the app: the model downloaded onto the phone and checked, into the app's private folder (files/ask).
 *   the model     Gemma 4 E2B (litert-community/gemma-4-E2B-it-litert-lm on Hugging Face, Apache 2.0, not gated),
 *                 2.59 GB, run on the phone's graphics chip by LiteRT-LM; checked against its SHA-256 and size.
 * Downloads resume where they stopped. What earlier setups left (Gemma 3 1B for the NPU, Qualcomm's NPU runtime, a
 * Hugging Face token) is removed. One setup at a time; its progress is in status.
 */
final class AskSetup {
    private AskSetup() { }

    static final String MODEL = "gemma-4-E2B-it.litertlm";
    static final String MODEL_URL = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/" + MODEL;
    static final long MODEL_BYTES = 2588147712L;
    static final String MODEL_SHA = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c";

    static File dir(Context c) { File d = new File(c.getFilesDir(), "ask"); d.mkdirs(); return d; }
    static File model(Context c) { return new File(dir(c), MODEL); }

    static boolean modelReady(Context c) { File f = model(c); return f.isFile() && f.length() == MODEL_BYTES; }

    static volatile String status = "";
    static volatile boolean running;

    interface Done { void on(String error); }

    /** the model downloaded and checked; done runs on this worker thread with null or what went wrong */
    static void run(final Context c, final Done done) {
        if (running) { done.on("A setup is already running."); return; }
        running = true;
        Bg.thread(new Runnable() { public void run() {
            String err = null;
            try {
                cleanOld(c);
                if (!modelReady(c)) {
                    status = "Gemma 4 E2B\u2026";
                    File part = fetch(c, MODEL_URL, new File(dir(c), MODEL + ".part"), null, MODEL_SHA, MODEL_BYTES);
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

    /** what the NPU setup left: Gemma 3 1B, Qualcomm's runtime, the Hugging Face token (kept and pushed as a file) */
    static void cleanOld(Context c) {
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) {
            if (f.isDirectory()) { File[] in = f.listFiles(); if (in != null) for (File g : in) g.delete(); f.delete(); }
            else if (!f.getName().startsWith(MODEL)) f.delete();
        }
        Prefs.of(c).edit().remove("askHfToken").apply();
        File ext = c.getExternalFilesDir(null);
        if (ext != null) new File(ext, "hf_token.txt").delete();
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
            if (code == 401 || code == 403) throw new SecurityException("Hugging Face refused the download (" + code + ")");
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
        if (want != null && want.matches("[0-9a-f]{64}") && !want.equals(sha256(part))) {
            part.delete();
            throw new java.io.IOException(part.getName() + ": the checksum doesn't match (deleted; try again)");
        }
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

    /** the model gone from the phone */
    static void forget(Context c) { cleanOld(c); model(c).delete(); new File(dir(c), MODEL + ".part").delete(); }

    /** bytes of the model on the phone (with a half-done download) */
    static long usage(Context c) {
        long m = 0;
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) if (f.isFile()) m += f.length();
        return m;
    }
}
