package com.tokyonight.hud.live;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

/**
 * The thread's light, worked out for each pixel by the graphics chip (AGSL, Android 13): one rectangle in place of a few hundred
 * short lines, and a glow that fades evenly. DayThread says how bright each stretch is; before Android 13, or on a
 * canvas without the chip, it draws the lines itself.
 */
@android.annotation.TargetApi(33)
final class ThreadLight {
    static final float WIDE = 15;                                 // dp to each side the glow reaches

    /** row 0 of lit: the line, its glow, white; row 1: a light on its way in its own colour. at: x and top; size: height, dp, stretches */
    static final String CODE = "uniform shader hue; uniform shader lit; uniform float2 at; uniform float3 size;\n"
            + "half4 main(float2 p) {\n"
            + "  float s = 0.5 + clamp((p.y - at.y) / size.x, 0.0, 1.0) * (size.z - 1.0), d = abs(p.x - at.x) / size.y;\n"
            + "  half4 a = lit.eval(float2(s, 0.5)), l = lit.eval(float2(s, 1.5));\n"
            + "  half3 h = hue.eval(p).rgb, near = mix(h, half3(1.0), a.b) * (1.0 - l.a) + l.rgb, far = h * (1.0 - l.a) + l.rgb;\n"
            + "  float core = clamp((1.0 - d) * size.y + 0.5, 0.0, 1.0) * max(a.r, max(a.b, l.a));\n"
            + "  float glow = (0.75 * exp(-d * d / 9.0) + 0.25 * exp(-d * d / 45.0)) * clamp(1.0 - d / 15.0, 0.0, 1.0) * max(0.34 * a.g, 0.5 * max(a.b, l.a)) * (1.0 - core);\n"
            + "  return half4(near * core + far * glow, core + glow);\n"
            + "}";

    private final RuntimeShader code = new RuntimeShader(CODE);
    private final Bitmap map; private final int[] px; private final int n; private final Paint p = new Paint();
    private static boolean broken;

    private ThreadLight(int n) {
        this.n = n; px = new int[2 * n]; map = Bitmap.createBitmap(n, 2, Bitmap.Config.ARGB_8888);
        BitmapShader b = new BitmapShader(map, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP); b.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        code.setInputShader("lit", b); p.setDither(true);
    }

    /** the one there is, or a new one; null where the lines are drawn instead */
    static ThreadLight on(Canvas c, ThreadLight had, int n) {
        if (android.os.Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated() || broken) return null;
        if (had != null) return had;
        try { return new ThreadLight(n); } catch (RuntimeException e) { broken = true; Incidents.fail(Devices.app, "the thread's light", e); return null; }
    }

    private static int b(float v) { return Math.round(255 * Math.max(0, Math.min(1, v))); }

    /** stretch i: the line's strength, its glow, how white it is (0..1), and the light on it (a colour with its strength as alpha) */
    void set(int i, float line, float glow, float white, int light) { px[i] = 0xFF000000 | b(line) << 16 | b(glow) << 8 | b(white); px[n + i] = light; }

    void draw(Canvas c, Shader hue, float x, float y0, float y1, float dp) {
        map.setPixels(px, 0, n, 0, 0, n, 2);
        code.setInputShader("hue", hue); code.setFloatUniform("at", x, y0); code.setFloatUniform("size", y1 - y0, dp, n);
        p.setShader(code); c.drawRect(x - WIDE * dp, y0, x + WIDE * dp, y1, p);
    }

    /** colour b, so strong, laid over a (pure) */
    static int lay(int a, int b, float strong) {
        float k = Math.max(0, Math.min(1, strong)), was = (a >>> 24) / 255f, out = k + was * (1 - k); if (out <= 0) return 0;
        int r = Math.round(255 * out) << 24;
        for (int s = 0; s <= 16; s += 8) r |= Math.round(((b >> s & 255) * k + (a >> s & 255) * was * (1 - k)) / out) << s;
        return r;
    }
}
