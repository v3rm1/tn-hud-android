package com.tokyonight.hud.live;

import java.io.File;

/** Whole small files (caches, logs, saved pages) read and written as UTF-8 text. */
final class Disk {
    private Disk() { }

    static byte[] bytes(File f) throws java.io.IOException {
        byte[] b = new byte[(int) f.length()];
        java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f));
        try { in.readFully(b); } finally { in.close(); }
        return b;
    }

    static String text(File f) throws java.io.IOException { return new String(bytes(f), "UTF-8"); }

    static void write(File f, String s) throws java.io.IOException {
        java.io.FileOutputStream o = new java.io.FileOutputStream(f);
        try { o.write(s.getBytes("UTF-8")); } finally { o.close(); }
    }
}
