package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * Share -> EXIF Frame: Leica / Hasselblad / Polaroid-style border generator for any photo
 * (Fujifilm X-T50, Galaxy S24 Ultra, or any camera). Reads EXIF metadata, previews 3 frame
 * styles (White Gallery, True Black OLED, Polaroid Classic), saves to Pictures/TN-HUD/ in
 * Samsung Gallery, and offers 1-tap Share.
 */
public class ExifFrameAct extends Activity {
    static final int STYLE_WHITE = 0, STYLE_BLACK = 1, STYLE_POLAROID = 2, STYLE_BAR = 3;
    static final String[] STYLE_NAMES = {"WHITE", "BLACK", "POLAROID", "BAR ONLY"};

    static final class Meta {
        String camera = "", lens = "", exposure = "", date = "", filmSim = "", sig = "";
        int orientation = ExifInterface.ORIENTATION_NORMAL;
    }

    private Uri srcUri;
    private Bitmap previewSrc;
    private Meta meta = new Meta();
    private int style = STYLE_WHITE;
    private ImageView previewIv;
    private TextView metaTv;
    private LinearLayout styleSlot;
    private float dp;

    static String cleanModel(String make, String model) {
        String mk = make == null ? "" : make.trim();
        String md = model == null ? "" : model.trim();
        if ("SM-S928B".equalsIgnoreCase(md) || "SM-S928U".equalsIgnoreCase(md) || "SM-S928N".equalsIgnoreCase(md)) {
            return "GALAXY S24 ULTRA";
        }
        if (md.isEmpty()) return mk.toUpperCase(Locale.US);
        if (mk.isEmpty() || md.toLowerCase(Locale.US).startsWith(mk.toLowerCase(Locale.US))) return md.toUpperCase(Locale.US);
        return (mk + " " + md).toUpperCase(Locale.US);
    }

    static String formatShutter(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        try {
            double v = Double.parseDouble(raw.trim());
            if (v <= 0) return "";
            if (v >= 1.0) return v == Math.rint(v) ? ((long) v) + "s" : String.format(Locale.US, "%.1fs", v);
            long den = Math.round(1.0 / v);
            return "1/" + Math.max(1L, den) + "s";
        } catch (NumberFormatException e) { return raw.trim(); }
    }

    static String formatFocal(String raw, String eq35) {
        double fl = parseRational(raw);
        if (fl > 0) {
            String base = Math.abs(fl - Math.rint(fl)) < 0.05 ? ((long) Math.rint(fl)) + "mm" : String.format(Locale.US, "%.1fmm", fl);
            return base;
        }
        if (eq35 != null && !eq35.trim().isEmpty()) return eq35.trim() + "mm";
        return "";
    }

    static double parseRational(String raw) {
        if (raw == null || raw.trim().isEmpty()) return -1;
        String s = raw.trim();
        try {
            if (s.contains("/")) {
                String[] f = s.split("/", 2);
                double a = Double.parseDouble(f[0]), b = Double.parseDouble(f[1]);
                return b > 0 ? a / b : -1;
            }
            return Double.parseDouble(s);
        } catch (NumberFormatException e) { return -1; }
    }

    static String detectFujiSim(String... fields) {
        String[] sims = {"REALA ACE", "CLASSIC NEG", "CLASSIC CHROME", "NOSTALGIC NEG", "ACROS", "VELVIA", "PROVIA", "ASTIA", "ETERNA", "PRO NEG"};
        for (String f : fields) {
            if (f == null || f.isEmpty()) continue;
            String up = f.toUpperCase(Locale.US);
            for (String s : sims) if (up.contains(s)) return s;
        }
        return "";
    }

    @Override public void onBackPressed() { if (!Deck.back(this)) super.onBackPressed(); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        MetroShade.fonts(this);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);

        Intent in = getIntent();
        if (in != null && Intent.ACTION_SEND.equals(in.getAction())) {
            srcUri = in.getParcelableExtra(Intent.EXTRA_STREAM);
        }
        if (srcUri == null) { pickPhoto(); return; }          // opened from the camera hub's FRAME tab: choose the photo to frame
        build();
    }

    static final int REQ_PHOTO = 41;

    void pickPhoto() {
        try { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_PHOTO); }
        catch (Throwable t) { Metro.toast(this, "No photo picker"); finish(); }
    }

    @Override protected void onActivityResult(int rc, int res, Intent data) {
        super.onActivityResult(rc, res, data);
        if (rc != REQ_PHOTO) return;
        if (res != RESULT_OK || data == null || data.getData() == null) { finish(); return; }
        srcUri = data.getData();
        build();
    }

    void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        SubAppChrome.pad(root, 14, 10, 14, 14);
        style = Math.max(0, Math.min(3, Prefs.num(this, "efStyle", STYLE_WHITE)));

        root.addView(SubAppChrome.header(this, "PHOTO ASSIST", HomeData.ORANGE, null));
        root.addView(SubAppChrome.cameraTabs(this, 1));

        metaTv = monoTv("Reading EXIF\u2026", 10, Metro.DIM);
        metaTv.setPadding(0, px(4), 0, px(10));
        root.addView(metaTv);

        previewIv = new ImageView(this);
        previewIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        plp.bottomMargin = px(12);
        root.addView(previewIv, plp);

        styleSlot = new LinearLayout(this);
        styleSlot.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srlp.bottomMargin = px(10);
        root.addView(styleSlot, srlp);

        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView capBtn = makeBtn("CAPTION", Metro.SUB, new View.OnClickListener() { public void onClick(View v) { editCaption(); } });
        TextView saveBtn = makeBtn("SAVE", HomeData.GREEN, new View.OnClickListener() { public void onClick(View v) { export(false); } });
        TextView shareBtn = makeBtn("SHARE", Metro.ACCENT, new View.OnClickListener() { public void onClick(View v) { export(true); } });
        LinearLayout.LayoutParams blp0 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams blp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp1.leftMargin = px(8); blp2.leftMargin = px(8);
        actRow.addView(capBtn, blp0);
        actRow.addView(saveBtn, blp1);
        actRow.addView(shareBtn, blp2);
        root.addView(actRow);

        setContentView(root);
        updateStyleBtns();
        loadAsync();
    }

    private void loadAsync() {
        Bg.thread(new Runnable() { public void run() {
            meta = readMeta(srcUri);
            previewSrc = decodeSampled(srcUri, 1280);
            if (previewSrc != null) previewSrc = orient(previewSrc, meta.orientation);
            runOnUiThread(new Runnable() { public void run() {
                if (previewSrc == null) { Metro.toast(ExifFrameAct.this, "Could not decode photo"); finish(); return; }
                String mLine = (meta.camera.isEmpty() ? "CAMERA" : meta.camera) + (meta.exposure.isEmpty() ? "" : "  \u00b7  " + meta.exposure);
                metaTv.setText(mLine);
                renderPreview();
            } });
        } }).start();
    }

    private void renderPreview() {
        if (previewSrc == null) return;
        Bitmap framed = renderFrame(previewSrc, meta, style, MetroShade.mono(this), MetroShade.semi);
        previewIv.setImageBitmap(framed);
    }

    private void editCaption() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(14), px(6), px(14), px(6));
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setText(meta.filmSim); et.setTextColor(Metro.TEXT); et.setHintTextColor(Metro.DIM);
        et.setHint("Caption / Film Sim (e.g. CLASSIC NEG)");
        et.setTypeface(MetroShade.mono(this)); et.setTextSize(14); et.setBackground(null);
        final android.widget.EditText sigEt = new android.widget.EditText(this);
        sigEt.setText(meta.sig); sigEt.setTextColor(Metro.TEXT); sigEt.setHintTextColor(Metro.DIM);
        sigEt.setHint("Signature (saved, e.g. \u00a9 VARUN)");
        sigEt.setTypeface(MetroShade.mono(this)); sigEt.setTextSize(14); sigEt.setBackground(null);
        box.addView(et); box.addView(sigEt);
        new Glass(this, true, null).sheet("Caption & Signature", box, new String[]{"Clear", "Apply"}, new Glass.Pick() {
            public void on(int w) {
                meta.filmSim = w == 1 ? et.getText().toString().trim() : "";
                meta.sig = w == 1 ? sigEt.getText().toString().trim() : "";
                Prefs.of(ExifFrameAct.this).edit().putString("efSig", meta.sig).apply();
                renderPreview();
            }
        }).show();
    }

    private void export(final boolean shareAfter) {
        metaTv.setText("Rendering high-res EXIF frame\u2026");
        Bg.thread(new Runnable() { public void run() {
            Bitmap full = decodeSampled(srcUri, 3840);
            if (full == null) {
                runOnUiThread(new Runnable() { public void run() { Metro.toast(ExifFrameAct.this, "Decode failed"); } });
                return;
            }
            full = orient(full, meta.orientation);
            Bitmap framed = renderFrame(full, meta, style, MetroShade.mono(ExifFrameAct.this), MetroShade.semi);
            if (full != framed) full.recycle();
            final Uri saved = saveToGallery(framed);
            framed.recycle();
            runOnUiThread(new Runnable() { public void run() {
                if (saved == null) { Metro.toast(ExifFrameAct.this, "Save failed"); return; }
                Metro.toast(ExifFrameAct.this, "Saved to Pictures/TN-HUD");
                if (shareAfter) {
                    Intent sh = new Intent(Intent.ACTION_SEND);
                    sh.setType("image/jpeg");
                    sh.putExtra(Intent.EXTRA_STREAM, saved);
                    sh.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try { startActivity(Intent.createChooser(sh, "Share EXIF Frame")); } catch (Throwable ignored) { }
                }
            } });
        } }).start();
    }

    private Meta readMeta(Uri u) {
        Meta m = new Meta();
        InputStream in = null;
        try {
            in = getContentResolver().openInputStream(u);
            if (in == null) return m;
            ExifInterface ex = new ExifInterface(in);
            m.orientation = ex.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            m.camera = cleanModel(ex.getAttribute(ExifInterface.TAG_MAKE), ex.getAttribute(ExifInterface.TAG_MODEL));
            String lens = Build.VERSION.SDK_INT >= 29 ? ex.getAttribute("LensModel") : null;
            m.lens = lens == null ? "" : lens.trim();
            String fl = formatFocal(ex.getAttribute(ExifInterface.TAG_FOCAL_LENGTH), ex.getAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM));
            double fn = parseRational(ex.getAttribute(ExifInterface.TAG_F_NUMBER));
            String ap = fn > 0 ? String.format(Locale.US, "f/%.1f", fn).replace(".0", "") : "";
            String sh = formatShutter(ex.getAttribute(ExifInterface.TAG_EXPOSURE_TIME));
            String iso = ex.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS);
            if (iso == null || iso.isEmpty()) iso = ex.getAttribute("PhotographicSensitivity");
            StringBuilder eb = new StringBuilder();
            if (!fl.isEmpty()) eb.append(fl);
            if (!ap.isEmpty()) eb.append(eb.length() > 0 ? "  " : "").append(ap);
            if (!sh.isEmpty()) eb.append(eb.length() > 0 ? "  " : "").append(sh);
            if (iso != null && !iso.trim().isEmpty()) eb.append(eb.length() > 0 ? "  " : "").append("ISO ").append(iso.trim());
            m.exposure = eb.toString();
            String dt = ex.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);
            if (dt != null && dt.length() >= 10) m.date = dt.substring(0, 10).replace(':', '.');
            m.filmSim = detectFujiSim(ex.getAttribute(ExifInterface.TAG_USER_COMMENT),
                    ex.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION),
                    ex.getAttribute(ExifInterface.TAG_SOFTWARE));
            m.sig = Prefs.str(this, "efSig", "");
        } catch (Throwable ignored) { } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
        return m;
    }

    static Bitmap renderFrame(Bitmap src, Meta m, int style, Typeface mono, Typeface semi) {
        int sw = src.getWidth(), sh = src.getHeight();
        int shortSide = Math.min(sw, sh);
        int side = style == STYLE_BAR ? 0 : Math.max(24, Math.round(shortSide * (style == STYLE_POLAROID ? 0.055f : 0.036f)));
        int top = side;
        int bottom = Math.max(96, Math.round(shortSide * (style == STYLE_POLAROID ? 0.22f : style == STYLE_BAR ? 0.12f : 0.135f)));
        int outW = sw + side * 2, outH = sh + top + bottom;

        Bitmap out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        boolean dark = style == STYLE_BLACK;
        int bgCol = dark ? 0xFF000000 : (style == STYLE_POLAROID ? 0xFFF7F5F0 : 0xFFFFFFFF);
        int fgMain = dark ? 0xFFC0CAF5 : 0xFF14161E;
        int fgSub = dark ? 0xFF7882A4 : 0xFF6B7080;
        int accCol = m.camera.contains("FUJI") ? 0xFFD9383A : (dark ? 0xFF7AA2F7 : 0xFF2B6CB0);

        c.drawColor(bgCol);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, side, top, p);

        if (dark) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, shortSide * 0.0018f));
            p.setColor(0x557AA2F7);
            c.drawRect(side, top, side + sw, top + sh, p);
        }

        p.setStyle(Paint.Style.FILL);
        float textMain = Math.max(16f, bottom * (style == STYLE_POLAROID ? 0.145f : 0.22f));
        float textSub = Math.max(12f, textMain * 0.68f);
        String cam = m.camera.isEmpty() ? "PHOTOGRAPH" : m.camera;
        String subL = !m.filmSim.isEmpty() ? (m.lens.isEmpty() ? m.filmSim : m.lens + "  \u00b7  " + m.filmSim) : m.lens;
        String dateSig = !m.date.isEmpty() && !m.sig.isEmpty() ? m.date + "  \u00b7  " + m.sig : (!m.sig.isEmpty() ? m.sig : m.date);
        String exp = m.exposure.isEmpty() ? dateSig : m.exposure;

        if (style == STYLE_POLAROID) {
            float cy = top + sh + bottom * 0.42f;
            p.setTypeface(semi); p.setTextSize(textMain); p.setColor(fgMain); p.setTextAlign(Paint.Align.CENTER);
            c.drawText(Calm.say(cam), outW / 2f, cy, p);
            p.setTypeface(mono); p.setTextSize(textSub); p.setColor(fgSub);
            if (!exp.isEmpty()) c.drawText(Calm.say(exp), outW / 2f, cy + textMain * 1.15f, p);
            String third = !subL.isEmpty() ? subL : dateSig;
            if (!third.isEmpty()) c.drawText(Calm.say(third), outW / 2f, cy + textMain * 2.05f, p);
        } else {
            float barMid = top + sh + bottom * 0.50f;
            float leftX = Math.max(24f, side) + Math.max(6f, shortSide * 0.008f);
            float rightX = outW - Math.max(24f, side) - Math.max(6f, shortSide * 0.008f);
            float dotR = Math.max(4f, textMain * 0.22f);
            p.setColor(accCol);
            c.drawCircle(leftX + dotR, barMid - textSub * 0.25f, dotR, p);
            float camX = leftX + dotR * 3.2f;
            p.setTypeface(semi); p.setTextSize(textMain); p.setColor(fgMain); p.setTextAlign(Paint.Align.LEFT);
            c.drawText(Calm.say(cam), camX, barMid - (subL.isEmpty() ? -textMain * 0.32f : textSub * 0.15f), p);
            if (!subL.isEmpty()) {
                p.setTypeface(mono); p.setTextSize(textSub); p.setColor(fgSub);
                c.drawText(Calm.say(subL), camX, barMid + textSub * 1.15f, p);
            }
            p.setTypeface(mono); p.setTextSize(textMain * 0.82f); p.setColor(fgMain); p.setTextAlign(Paint.Align.RIGHT);
            c.drawText(Calm.say(exp), rightX, barMid - (dateSig.isEmpty() || exp.equals(dateSig) ? -textMain * 0.28f : textSub * 0.15f), p);
            if (!dateSig.isEmpty() && !exp.equals(dateSig)) {
                p.setTextSize(textSub); p.setColor(fgSub);
                c.drawText(Calm.say(dateSig), rightX, barMid + textSub * 1.15f, p);
            }
        }
        return out;
    }

    private Bitmap decodeSampled(Uri u, int maxSide) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in1 = getContentResolver().openInputStream(u);
            BitmapFactory.decodeStream(in1, null, o);
            if (in1 != null) in1.close();
            int sample = 1;
            int big = Math.max(o.outWidth, o.outHeight);
            while (big / sample > maxSide) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            InputStream in2 = getContentResolver().openInputStream(u);
            Bitmap bm = BitmapFactory.decodeStream(in2, null, o2);
            if (in2 != null) in2.close();
            return bm;
        } catch (Throwable t) { return null; }
    }

    private static Bitmap orient(Bitmap bm, int ori) {
        int deg = ori == ExifInterface.ORIENTATION_ROTATE_90 ? 90
                : ori == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                : ori == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
        if (deg == 0) return bm;
        Matrix m = new Matrix(); m.postRotate(deg);
        Bitmap rot = Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
        if (rot != bm) bm.recycle();
        return rot;
    }

    private Uri saveToGallery(Bitmap bm) {
        try {
            String name = "TNHUD_EXIF_" + System.currentTimeMillis() + ".jpg";
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            if (Build.VERSION.SDK_INT >= 29) {
                cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/TN-HUD");
            }
            Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) return null;
            OutputStream os = getContentResolver().openOutputStream(uri);
            if (os == null) return null;
            bm.compress(Bitmap.CompressFormat.JPEG, 95, os);
            os.close();
            return uri;
        } catch (Throwable t) { return null; }
    }

    private void updateStyleBtns() {
        if (styleSlot == null) return;
        styleSlot.removeAllViews();
        styleSlot.addView(SubAppChrome.tabStrip(this, STYLE_NAMES, style, HomeData.ORANGE, new SubAppChrome.TabPick() {
            public void on(int st) {
                style = st; Prefs.of(ExifFrameAct.this).edit().putInt("efStyle", st).apply();
                updateStyleBtns(); renderPreview();
            }
        }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private TextView makeBtn(String label, int col, View.OnClickListener oc) {
        TextView t = monoTv(label, 11, col);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(12), px(12), px(12), px(12));
        t.setBackground(Glass.tactileCut(col, px(Math.round(Glass.CUT)), Math.max(1, px(1))));
        t.setOnClickListener(oc);
        return t;
    }

    private TextView monoTv(String s, float sp, int col) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(col); t.setTypeface(MetroShade.mono(this));
        t.setFontFeatureSettings("tnum");
        return t;
    }

    private int px(int d) { return Math.round(d * dp); }
}
