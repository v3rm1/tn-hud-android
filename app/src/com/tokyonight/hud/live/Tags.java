package com.tokyonight.hud.live;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Tags written into music files for the library doctor (MusicAct): artist, title, album and the front cover, for
 * MP3 (ID3v2.3 and 2.4, keeping the tag's own version and every other frame) and FLAC (the Vorbis comment and a
 * PICTURE block, every other block kept). The audio is copied as it is, streamed, so a big FLAC needs no memory.
 * Other formats (M4A, Ogg) are left alone: rewrite returns false before writing anything.
 *
 * Keys in the text map: "artist", "title", "album", "albumartist"; a null value leaves that field as it is.
 */
final class Tags {
    private Tags() { }
    static final Charset UTF8 = Charset.forName("UTF-8"), UTF16 = Charset.forName("UTF-16"), LATIN1 = Charset.forName("ISO-8859-1");

    static final String[][] ID3 = {{"artist", "TPE1"}, {"title", "TIT2"}, {"album", "TALB"}, {"albumartist", "TPE2"}};
    static final String[][] VORBIS = {{"artist", "ARTIST"}, {"title", "TITLE"}, {"album", "ALBUM"}, {"albumartist", "ALBUMARTIST"}};

    static boolean supported(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return n.endsWith(".mp3") || n.endsWith(".flac");
    }

    /** the file with new tags from in to out; false (nothing written) when the format isn't one this writes */
    static boolean rewrite(InputStream in0, OutputStream out, String name, Map<String, String> text, byte[] jpeg) throws IOException {
        DataInputStream in = new DataInputStream(in0);
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".flac")) {
            byte[] magic = new byte[4]; in.readFully(magic);
            if (!new String(magic, LATIN1).equals("fLaC")) return false;
            ArrayList<byte[]> blocks = new ArrayList<byte[]>();       // each with its 4-byte header
            boolean last = false;
            while (!last) {
                byte[] h = new byte[4]; in.readFully(h);
                last = (h[0] & 0x80) != 0;
                int len = ((h[1] & 0xff) << 16) | ((h[2] & 0xff) << 8) | (h[3] & 0xff);
                byte[] b = new byte[4 + len];
                System.arraycopy(h, 0, b, 0, 4);
                in.readFully(b, 4, len);
                blocks.add(b);
            }
            out.write(magic);
            out.write(flac(blocks, text, jpeg));
            copy(in, out);
            return true;
        }
        if (n.endsWith(".mp3")) {
            byte[] h = new byte[10];
            in.readFully(h);
            byte[] tag = null;
            byte[] lead = null;
            if (h[0] == 'I' && h[1] == 'D' && h[2] == '3') {
                int size = syncsafe(h, 6);
                tag = new byte[10 + size];
                System.arraycopy(h, 0, tag, 0, 10);
                in.readFully(tag, 10, size);
                if ((h[5] & 0x10) != 0) in.readFully(new byte[10]);       // a v2.4 footer, dropped
            } else lead = h;                                               // no tag: those 10 bytes are audio
            byte[] t = id3(tag, text, jpeg);
            if (t == null) return false;
            out.write(t);
            if (lead != null) out.write(lead);
            copy(in, out);
            return true;
        }
        return false;
    }

    static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[65536]; int k;
        while ((k = in.read(b)) > 0) out.write(b, 0, k);
    }

    // ---------------------------------------------------------------- ID3v2
    static int syncsafe(byte[] b, int o) { return ((b[o] & 0x7f) << 21) | ((b[o + 1] & 0x7f) << 14) | ((b[o + 2] & 0x7f) << 7) | (b[o + 3] & 0x7f); }

    static void putSyncsafe(byte[] b, int o, int v) { b[o] = (byte) ((v >> 21) & 0x7f); b[o + 1] = (byte) ((v >> 14) & 0x7f); b[o + 2] = (byte) ((v >> 7) & 0x7f); b[o + 3] = (byte) (v & 0x7f); }

    static int be32(byte[] b, int o) { return ((b[o] & 0xff) << 24) | ((b[o + 1] & 0xff) << 16) | ((b[o + 2] & 0xff) << 8) | (b[o + 3] & 0xff); }

    /** frames of a whole tag (header included): id -> list of raw frame bodies, in order; null when it can't be read
     *  (unsynchronised as a whole, or v2.2) */
    static LinkedHashMap<String, ArrayList<byte[][]>> frames(byte[] tag) {
        LinkedHashMap<String, ArrayList<byte[][]>> m = new LinkedHashMap<String, ArrayList<byte[][]>>();
        if (tag == null) return m;
        int ver = tag[3];
        if (ver < 3 || ver > 4 || (tag[5] & 0x80) != 0) return null;
        int p = 10;
        if ((tag[5] & 0x40) != 0) p += ver == 3 ? 4 + be32(tag, 10) : syncsafe(tag, 10);     // extended header: skipped
        while (p + 10 <= tag.length) {
            if (tag[p] == 0) break;                                       // padding
            String id = new String(tag, p, 4, LATIN1);
            int size = ver == 4 ? syncsafe(tag, p + 4) : be32(tag, p + 4);
            if (size < 0 || p + 10 + size > tag.length) break;
            byte[] flags = {tag[p + 8], tag[p + 9]};
            byte[] body = new byte[size];
            System.arraycopy(tag, p + 10, body, 0, size);
            ArrayList<byte[][]> L = m.get(id);
            if (L == null) { L = new ArrayList<byte[][]>(); m.put(id, L); }
            L.add(new byte[][]{body, flags});
            p += 10 + size;
        }
        return m;
    }

    /** a new tag: the old one's frames with ours replaced; v2.3 when there was none */
    static byte[] id3(byte[] old, Map<String, String> text, byte[] jpeg) throws IOException {
        LinkedHashMap<String, ArrayList<byte[][]>> m = frames(old);
        if (m == null) return null;
        int ver = old == null ? 3 : old[3];
        for (String[] k : ID3) {
            String v = text == null ? null : text.get(k[0]);
            if (v == null) continue;
            ArrayList<byte[][]> L = new ArrayList<byte[][]>();
            L.add(new byte[][]{textFrame(v, ver), {0, 0}});
            m.put(k[1], L);
        }
        if (jpeg != null) {
            ArrayList<byte[][]> keep = new ArrayList<byte[][]>();
            ArrayList<byte[][]> old0 = m.get("APIC");
            if (old0 != null) for (byte[][] f : old0) if (apicType(f[0]) != 3) keep.add(f);   // other pictures stay
            keep.add(new byte[][]{apic(jpeg), {0, 0}});
            m.put("APIC", keep);
        }
        ByteArrayOutputStream fr = new ByteArrayOutputStream();
        for (Map.Entry<String, ArrayList<byte[][]>> e : m.entrySet()) for (byte[][] f : e.getValue()) {
            fr.write(e.getKey().getBytes(LATIN1));
            byte[] sz = new byte[4];
            if (ver == 4) putSyncsafe(sz, 0, f[0].length);
            else { sz[0] = (byte) (f[0].length >>> 24); sz[1] = (byte) (f[0].length >>> 16); sz[2] = (byte) (f[0].length >>> 8); sz[3] = (byte) f[0].length; }
            fr.write(sz); fr.write(f[1]); fr.write(f[0]);
        }
        int pad = 1024;
        byte[] out = new byte[10 + fr.size() + pad];
        out[0] = 'I'; out[1] = 'D'; out[2] = '3'; out[3] = (byte) ver; out[4] = 0; out[5] = 0;
        putSyncsafe(out, 6, fr.size() + pad);
        System.arraycopy(fr.toByteArray(), 0, out, 10, fr.size());
        return out;
    }

    static byte[] textFrame(String v, int ver) {
        byte[] s = ver == 4 ? v.getBytes(UTF8) : v.getBytes(UTF16);     // UTF-16 with its BOM (encoding 1) in v2.3
        byte[] b = new byte[1 + s.length + (ver == 4 ? 1 : 2)];
        b[0] = (byte) (ver == 4 ? 3 : 1);
        System.arraycopy(s, 0, b, 1, s.length);
        return b;
    }

    static byte[] apic(byte[] jpeg) {
        byte[] mime = "image/jpeg".getBytes(LATIN1);
        byte[] b = new byte[1 + mime.length + 1 + 1 + 1 + jpeg.length];
        int p = 0;
        b[p++] = 0;
        System.arraycopy(mime, 0, b, p, mime.length); p += mime.length;
        b[p++] = 0;
        b[p++] = 3;                                                       // front cover
        b[p++] = 0;                                                       // empty description
        System.arraycopy(jpeg, 0, b, p, jpeg.length);
        return b;
    }

    static int apicType(byte[] body) {
        int p = 1;
        while (p < body.length && body[p] != 0) p++;
        return p + 1 < body.length ? body[p + 1] & 0xff : -1;
    }

    /** a text frame's string */
    static String text(byte[] body) {
        if (body.length < 1) return "";
        int enc = body[0];
        Charset cs = enc == 0 ? LATIN1 : enc == 1 ? UTF16 : enc == 2 ? Charset.forName("UTF-16BE") : UTF8;
        String s = new String(body, 1, body.length - 1, cs);
        int z = s.indexOf('\0');
        return z >= 0 ? s.substring(0, z) : s;
    }

    // ---------------------------------------------------------------- FLAC
    static byte[] flac(ArrayList<byte[]> blocks, Map<String, String> text, byte[] jpeg) throws IOException {
        ArrayList<byte[]> keep = new ArrayList<byte[]>();
        byte[] vc = null;
        for (byte[] b : blocks) {
            int type = b[0] & 0x7f;
            if (type == 1) continue;                                      // padding: new below
            if (type == 4) { vc = b; continue; }
            if (type == 6 && jpeg != null && be32(b, 4) == 3) continue;   // the old front cover
            keep.add(b);
        }
        LinkedHashMap<String, String> fields = new LinkedHashMap<String, String>();
        ArrayList<String> rest = new ArrayList<String>();
        String vendor = "tn-hud";
        if (vc != null) {
            int p = 4;
            int vl = le32(vc, p); p += 4;
            vendor = new String(vc, p, vl, UTF8); p += vl;
            int n = le32(vc, p); p += 4;
            for (int i = 0; i < n && p + 4 <= vc.length; i++) {
                int l = le32(vc, p); p += 4;
                rest.add(new String(vc, p, l, UTF8)); p += l;
            }
        }
        for (String[] k : VORBIS) {
            String v = text == null ? null : text.get(k[0]);
            if (v == null) continue;
            for (int i = rest.size() - 1; i >= 0; i--) if (rest.get(i).toUpperCase(Locale.ROOT).startsWith(k[1] + "=")) rest.remove(i);
            fields.put(k[1], v);
        }
        for (Map.Entry<String, String> e : fields.entrySet()) rest.add(e.getKey() + "=" + e.getValue());
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] vb = vendor.getBytes(UTF8);
        le32(b, vb.length); b.write(vb); le32(b, rest.size());
        for (String s : rest) { byte[] x = s.getBytes(UTF8); le32(b, x.length); b.write(x); }
        keep.add(block(4, b.toByteArray()));
        if (jpeg != null) {
            ByteArrayOutputStream pb = new ByteArrayOutputStream();
            byte[] mime = "image/jpeg".getBytes(LATIN1);
            be32(pb, 3); be32(pb, mime.length); pb.write(mime); be32(pb, 0);
            be32(pb, 0); be32(pb, 0); be32(pb, 0); be32(pb, 0);
            be32(pb, jpeg.length); pb.write(jpeg);
            keep.add(block(6, pb.toByteArray()));
        }
        keep.add(block(1, new byte[1024]));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < keep.size(); i++) {
            byte[] x = keep.get(i).clone();
            x[0] = (byte) ((x[0] & 0x7f) | (i == keep.size() - 1 ? 0x80 : 0));
            out.write(x);
        }
        return out.toByteArray();
    }

    static byte[] block(int type, byte[] body) {
        byte[] b = new byte[4 + body.length];
        b[0] = (byte) type; b[1] = (byte) (body.length >> 16); b[2] = (byte) (body.length >> 8); b[3] = (byte) body.length;
        System.arraycopy(body, 0, b, 4, body.length);
        return b;
    }

    static int le32(byte[] b, int o) { return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8) | ((b[o + 2] & 0xff) << 16) | ((b[o + 3] & 0xff) << 24); }

    static void le32(ByteArrayOutputStream o, int v) { o.write(v); o.write(v >> 8); o.write(v >> 16); o.write(v >> 24); }

    static void be32(ByteArrayOutputStream o, int v) { o.write(v >> 24); o.write(v >> 16); o.write(v >> 8); o.write(v); }

    // ---------------------------------------------------------------- reading back (tests, checks)
    /** artist/title/album/albumartist and "cover" ("1" when a front cover is in) of a whole file's bytes */
    static Map<String, String> read(byte[] f, String name) throws IOException {
        LinkedHashMap<String, String> out = new LinkedHashMap<String, String>();
        if (name.toLowerCase(Locale.ROOT).endsWith(".mp3")) {
            if (f.length < 10 || f[0] != 'I') return out;
            byte[] tag = new byte[10 + syncsafe(f, 6)];
            System.arraycopy(f, 0, tag, 0, tag.length);
            LinkedHashMap<String, ArrayList<byte[][]>> m = frames(tag);
            if (m == null) return out;
            for (String[] k : ID3) if (m.containsKey(k[1])) out.put(k[0], text(m.get(k[1]).get(0)[0]));
            if (m.containsKey("APIC")) for (byte[][] x : m.get("APIC")) if (apicType(x[0]) == 3) out.put("cover", "1");
        } else {
            int p = 4;
            boolean last = false;
            while (!last && p + 4 <= f.length) {
                last = (f[p] & 0x80) != 0;
                int type = f[p] & 0x7f, len = ((f[p + 1] & 0xff) << 16) | ((f[p + 2] & 0xff) << 8) | (f[p + 3] & 0xff);
                if (type == 6 && be32(f, p + 4) == 3) out.put("cover", "1");
                if (type == 4) {
                    int q = p + 4;
                    int vl = le32(f, q); q += 4 + vl;
                    int n = le32(f, q); q += 4;
                    for (int i = 0; i < n; i++) {
                        int l = le32(f, q); q += 4;
                        String s = new String(f, q, l, UTF8); q += l;
                        for (String[] k : VORBIS) if (s.toUpperCase(Locale.ROOT).startsWith(k[1] + "=")) out.put(k[0], s.substring(k[1].length() + 1));
                    }
                }
                p += 4 + len;
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- reading back (tests, checks)
}
