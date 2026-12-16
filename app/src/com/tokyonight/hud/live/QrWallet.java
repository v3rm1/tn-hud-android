package com.tokyonight.hud.live;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Max-Brightness QR & Ticket Wallet Sheet:
 *   - Pure-#000000 sheet for Wi-Fi QR, DB train tickets, boarding passes, or saved codes
 *   - Boosts dialog window brightness to 100% while visible, automatically restoring on close
 *   - Pure-Java ISO 18004 Byte-mode QR encoder (Versions 1..6, ECC-L, GF(256) Reed-Solomon) — zero deps
 */
final class QrWallet {
    private QrWallet() { }

    static ArrayList<String[]> load(Context c) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        try {
            Moments.Rail rl = Moments.rail();
            if (rl != null && rl.title != null) {
                out.add(new String[]{"ACTIVE RAIL · " + rl.title, rl.title + (rl.dep > 0 ? " @ " + Day.hm(rl.dep) : "")});
            }
        } catch (Throwable ignored) { }
        try {
            String raw = Prefs.of(c).getString("qrWalletCards", "");
            if (raw != null && !raw.trim().isEmpty()) {
                org.json.JSONArray arr = new org.json.JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    org.json.JSONObject o = arr.getJSONObject(i);
                    String t = o.optString("title", "").trim(), p = o.optString("payload", "").trim();
                    if (!t.isEmpty() && !p.isEmpty()) out.add(new String[]{t, p});
                }
            }
        } catch (Throwable ignored) { }
        return out;
    }

    static void addCard(Context c, String title, String payload) {
        try {
            String raw = Prefs.of(c).getString("qrWalletCards", "");
            org.json.JSONArray arr = (raw == null || raw.trim().isEmpty()) ? new org.json.JSONArray() : new org.json.JSONArray(raw);
            arr.put(new org.json.JSONObject().put("title", title.trim()).put("payload", payload.trim()));
            Prefs.of(c).edit().putString("qrWalletCards", arr.toString()).apply();
        } catch (Throwable ignored) { }
    }

    static void show(final Context c) {
        final ArrayList<String[]> cards = load(c);
        if (cards.isEmpty()) {
            addDialog(c);
            return;
        }
        String[] labels = new String[cards.size() + 1];
        for (int i = 0; i < cards.size(); i++) labels[i] = cards.get(i)[0];
        labels[cards.size()] = "+ ADD QR / WIFI / TICKET";
        new Glass(c, true, null).list("QR & Ticket Wallet", "MAX BRIGHTNESS", labels, -1, new Glass.Pick() {
            public void on(int w) {
                if (w < 0) return;
                if (w == cards.size()) addDialog(c);
                else showCard(c, cards.get(w)[0], cards.get(w)[1]);
            }
        }).show();
    }

    static void addDialog(final Context c) {
        Glass g = new Glass(c, true, null);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        final android.widget.EditText title = g.field("");
        title.setHint("Label (e.g. Home Wi-Fi, DB Ticket, Gate Pass)");
        final android.widget.EditText payload = g.field("");
        payload.setHint("Text, URL, or WIFI:T:WPA;S:SSID;P:PASS;;");
        payload.setMinLines(2);
        col.addView(g.padded(title));
        col.addView(g.padded(payload));
        g.sheet("Add QR Card", "WALLET", col, new String[]{"Cancel", "Save & Show"}, new Glass.Pick() {
            public void on(int w) {
                if (w != 1) return;
                String t = title.getText().toString().trim(), p = payload.getText().toString().trim();
                if (t.isEmpty() || p.isEmpty()) { Metro.toast(c, "Enter label and payload"); return; }
                addCard(c, t, p);
                showCard(c, t, p);
            }
        }).show();
    }

    static void showCard(Context c, String title, String payload) {
        float dp = c.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Math.round(16 * dp), Math.round(12 * dp), Math.round(16 * dp), Math.round(12 * dp));

        Bitmap qr = encodeQr(payload, Math.round(240 * dp));
        if (qr != null) {
            ImageView iv = new ImageView(c);
            iv.setImageBitmap(qr);
            iv.setBackgroundColor(0xFFFFFFFF);
            int pad = Math.round(12 * dp);
            iv.setPadding(pad, pad, pad, pad);
            box.addView(iv, new LinearLayout.LayoutParams(Math.round(256 * dp), Math.round(256 * dp)));
        }
        TextView txt = new TextView(c);
        txt.setText(payload);
        txt.setTextColor(Metro.SUB);
        txt.setTypeface(MetroShade.mono(c));
        txt.setTextSize(11f);
        txt.setGravity(Gravity.CENTER);
        txt.setPadding(0, Math.round(12 * dp), 0, Math.round(4 * dp));
        box.addView(txt);

        Dialog d = new Glass(c, true, null).sheet(title, "100% BRIGHTNESS", box, new String[]{"Close"}, new Glass.Pick() { public void on(int w) { } });
        Window win = d.getWindow();
        if (win != null) {
            WindowManager.LayoutParams lp = win.getAttributes();
            lp.screenBrightness = 1.0f;
            win.setAttributes(lp);
        }
        d.show();
    }

    // ---------------------------------------------------------------- Minimal ISO 18004 QR Encoder (Byte Mode, ECC-L, V1..V6)

    private static final int[] V_CAP = {0, 17, 32, 53, 78, 106, 134};
    private static final int[] V_DATA = {0, 19, 34, 55, 80, 108, 136};
    private static final int[] V_ECC = {0, 7, 10, 15, 20, 26, 18};     // V6 uses 2 blocks of 68 data + 18 ecc
    private static final int[] V_BLOCKS = {0, 1, 1, 1, 1, 1, 2};
    private static final int[] ALIGN = {0, 0, 18, 22, 26, 30, 34};

    static Bitmap encodeQr(String text, int pxSize) {
        try {
            byte[] data = text.getBytes("UTF-8");
            if (data.length > V_CAP[6]) data = java.util.Arrays.copyOf(data, V_CAP[6]);
            int ver = 1;
            while (ver < 6 && data.length > V_CAP[ver]) ver++;
            int size = 17 + ver * 4;
            int totalData = V_DATA[ver];
            int blocks = V_BLOCKS[ver];
            int eccLen = V_ECC[ver];

            // Build bit stream: 0100 (byte mode) + 8-bit length + bytes + terminator + pad bytes
            boolean[] bits = new boolean[totalData * 8];
            int bp = 0;
            bp = putBits(bits, bp, 0x4, 4);
            bp = putBits(bits, bp, data.length, 8);
            for (byte b : data) bp = putBits(bits, bp, b & 0xFF, 8);
            bp = Math.min(bits.length, bp + 4);
            while (bp % 8 != 0 && bp < bits.length) bp++;
            int padIdx = 0;
            while (bp < bits.length) { bp = putBits(bits, bp, (padIdx++ % 2 == 0) ? 0xEC : 0x11, 8); }

            byte[] codewords = new byte[totalData];
            for (int i = 0; i < totalData; i++) {
                int v = 0;
                for (int k = 0; k < 8; k++) v = (v << 1) | (bits[i * 8 + k] ? 1 : 0);
                codewords[i] = (byte) v;
            }

            // Reed-Solomon ECC per block + interleave
            int blkData = totalData / blocks;
            byte[][] dBlks = new byte[blocks][blkData];
            byte[][] eBlks = new byte[blocks][eccLen];
            for (int b = 0; b < blocks; b++) {
                System.arraycopy(codewords, b * blkData, dBlks[b], 0, blkData);
                eBlks[b] = rsCompute(dBlks[b], eccLen);
            }
            byte[] finalCw = new byte[totalData + blocks * eccLen];
            int fp = 0;
            for (int i = 0; i < blkData; i++) for (int b = 0; b < blocks; b++) finalCw[fp++] = dBlks[b][i];
            for (int i = 0; i < eccLen; i++) for (int b = 0; b < blocks; b++) finalCw[fp++] = eBlks[b][i];

            boolean[][] mod = new boolean[size][size];
            boolean[][] func = new boolean[size][size];
            drawFinder(mod, func, 0, 0);
            drawFinder(mod, func, size - 7, 0);
            drawFinder(mod, func, 0, size - 7);
            if (ALIGN[ver] > 0) drawAlign(mod, func, ALIGN[ver], ALIGN[ver]);
            for (int i = 8; i < size - 8; i++) {
                setFunc(mod, func, i, 6, i % 2 == 0);
                setFunc(mod, func, 6, i, i % 2 == 0);
            }
            setFunc(mod, func, 8, size - 8, true);
            // Reserve format areas
            for (int i = 0; i <= 8; i++) {
                if (i != 6) { func[8][i] = true; func[i][8] = true; }
            }
            for (int i = 0; i < 8; i++) { func[8][size - 1 - i] = true; func[size - 1 - i][8] = true; }

            // Place data bits with mask 0 ((r + c) % 2 == 0)
            int bitIdx = 0, totalBits = finalCw.length * 8;
            boolean up = true;
            for (int right = size - 1; right >= 1; right -= 2) {
                if (right == 6) right = 5;
                for (int step = 0; step < size; step++) {
                    int r = up ? (size - 1 - step) : step;
                    for (int dx = 0; dx < 2; dx++) {
                        int col = right - dx;
                        if (func[r][col]) continue;
                        boolean bit = false;
                        if (bitIdx < totalBits) bit = ((finalCw[bitIdx >> 3] >> (7 - (bitIdx & 7))) & 1) != 0;
                        bitIdx++;
                        mod[r][col] = ((r + col) % 2 == 0) ? !bit : bit;
                    }
                }
                up = !up;
            }
            // Write format bits for ECC-L (01) + Mask 0 (000) -> 01000 -> BCH+mask = 0x77C4
            int fmt = 0x77C4;
            for (int i = 0; i <= 5; i++) setFunc(mod, func, 8, i, ((fmt >> i) & 1) != 0);
            setFunc(mod, func, 8, 7, ((fmt >> 6) & 1) != 0);
            setFunc(mod, func, 8, 8, ((fmt >> 7) & 1) != 0);
            setFunc(mod, func, 7, 8, ((fmt >> 8) & 1) != 0);
            for (int i = 9; i < 15; i++) setFunc(mod, func, 14 - i, 8, ((fmt >> i) & 1) != 0);
            for (int i = 0; i < 8; i++) setFunc(mod, func, size - 1 - i, 8, ((fmt >> i) & 1) != 0);
            for (int i = 8; i < 15; i++) setFunc(mod, func, 8, size - 15 + i, ((fmt >> i) & 1) != 0);

            int cell = Math.max(4, pxSize / (size + 4));
            int dim = cell * (size + 4);
            Bitmap bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bmp);
            cv.drawColor(0xFFFFFFFF);
            Paint p = new Paint();
            p.setColor(0xFF000000);
            for (int r = 0; r < size; r++) {
                for (int col = 0; col < size; col++) {
                    if (mod[r][col]) cv.drawRect((col + 2) * cell, (r + 2) * cell, (col + 3) * cell, (r + 3) * cell, p);
                }
            }
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    private static int putBits(boolean[] dst, int pos, int val, int n) {
        for (int i = n - 1; i >= 0 && pos < dst.length; i--) dst[pos++] = ((val >> i) & 1) != 0;
        return pos;
    }

    private static void setFunc(boolean[][] m, boolean[][] f, int r, int c, boolean v) {
        if (r >= 0 && c >= 0 && r < m.length && c < m.length) { m[r][c] = v; f[r][c] = true; }
    }

    private static void drawFinder(boolean[][] m, boolean[][] f, int r0, int c0) {
        for (int dr = -1; dr <= 7; dr++) {
            for (int dc = -1; dc <= 7; dc++) {
                int r = r0 + dr, c = c0 + dc;
                if (r < 0 || c < 0 || r >= m.length || c >= m.length) continue;
                boolean on = (dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6)
                        && (dr == 0 || dr == 6 || dc == 0 || dc == 6 || (dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4));
                setFunc(m, f, r, c, on);
            }
        }
    }

    private static void drawAlign(boolean[][] m, boolean[][] f, int r0, int c0) {
        for (int dr = -2; dr <= 2; dr++) {
            for (int dc = -2; dc <= 2; dc++) {
                boolean on = Math.max(Math.abs(dr), Math.abs(dc)) != 1;
                setFunc(m, f, r0 + dr, c0 + dc, on);
            }
        }
    }

    private static int gfMul(int a, int b) {
        int r = 0;
        for (int i = 7; i >= 0; i--) {
            r = (r << 1) ^ ((r >>> 7) * 0x11D);
            if (((b >>> i) & 1) != 0) r ^= a;
        }
        return r & 0xFF;
    }

    private static byte[] rsCompute(byte[] data, int deg) {
        byte[] gen = new byte[deg];
        gen[deg - 1] = 1;
        int root = 1;
        for (int i = 0; i < deg; i++) {
            for (int j = 0; j < deg; j++) {
                gen[j] = (byte) (gfMul(gen[j] & 0xFF, root) ^ (j + 1 < deg ? (gen[j + 1] & 0xFF) : 0));
            }
            root = gfMul(root, 2);
        }
        byte[] rem = new byte[deg];
        for (byte b : data) {
            int factor = (b ^ rem[0]) & 0xFF;
            System.arraycopy(rem, 1, rem, 0, deg - 1);
            rem[deg - 1] = 0;
            for (int j = 0; j < deg; j++) rem[j] ^= (byte) gfMul(gen[j] & 0xFF, factor);
        }
        return rem;
    }
}
