package com.tokyonight.hud.live;

import android.content.Context;

/**
 * Ink that dries: a message that just came stands in its app's colour, bright, and dries to plain text at the pace you usually answer that
 * person (Bonds' record of your answers; twenty minutes while it is not known). Still wet: you would not have answered yet either.
 * wet is pure (HuesTest).
 */
final class Ink {
    private Ink() { }
    private static final long M = 60000L;

    /** 1 just now, 0 dry. usual: how long you usually take, in ms, -1 not known */
    static float wet(long age, long usual) { long t = usual <= 0 ? 20 * M : Math.max(3 * M, Math.min(180 * M, usual)); return age < 0 ? 0 : age > 4 * t ? 0 : (float) Math.exp(-age / (double) t); }

    /** the wettest of what waits: {its colour as it stands now}, or 0 when all is dry */
    static int now(Context c, int dry) {
        long now = System.currentTimeMillis(); float most = 0; int col = dry;
        for (int i = 0; i < Link.nKey.length && i < Link.nWhen.length && i < Link.nReply.length; i++) {
            if (!Link.nReply[i]) continue;
            float w = of(c, i, now);
            if (w > most) { most = w; col = MetroIcons.app(c, Moments.str(Link.nPkg, i)); }
        }
        return most < 0.03f ? dry : SkyTint.blend(dry, MetroIcons.bright(col), most);
    }
    static float of(Context c, int i, long now) {
        String who = People.sender(Moments.str(Link.nTitle, i)); Bonds.Pulse p = who == null ? null : Bonds.pulseOf(c, who);
        return wet(now - Link.nWhen[i], p == null ? -1 : Bonds.median(p.mine));
    }
}
