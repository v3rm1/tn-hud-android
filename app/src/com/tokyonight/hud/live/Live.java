package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Things on their way: a ride, a delivery, an oven, a long copy: a notification that shows progress or counts down to something is a mark
 * on the ring at the time it arrives, with a line from now to it, and a row of the day whose time counts down. When it arrives is the
 * countdown's own end, else what the text says ("arriving 14:32", "in 12 min"), else how fast the progress goes. It moves only when the app
 * sends an update; nothing is asked of any server. arrives(), says() and pace() are pure (LiveTest).
 */
final class Live {
    private Live() { }
    static final long MIN = 60000L, FAR = 12 * 3600000L, BRIEF = 3 * MIN;

    private static final class Seen { long first; float from; String text = ""; long at; }
    private static final HashMap<String, Seen> seen = new HashMap<String, Seen>();

    private static final Pattern CLOCK = Pattern.compile("(?:arriv\\w*|eta|ready|due|delivery|pickup|expected|estimated|lands?|landing|here|there|ankunft|ankommt|fertig|lieferung|abholung|voraussichtlich|landet)[^\\d]{0,24}?\\b([01]?\\d|2[0-3])[:.]([0-5]\\d)\\b(?!\\s*(?:km|%|\\.))", Pattern.CASE_INSENSITIVE),
            IN = Pattern.compile("(?<![\\d.,])(\\d{1,3}) ?(?:min(?:ute[ns]?|s)?\\b\\.?)(?! ?(?:late|delay|ago|sp\u00e4ter|versp\u00e4t\\w*|walk|zu fu\u00df))", Pattern.CASE_INSENSITIVE);

    /** when a text says it arrives, or 0: a time of day after a word for arriving, or so many minutes, not those it is late by or ago */
    static long says(String s, long now) {
        Matcher m = CLOCK.matcher(s);
        if (m.find()) {
            Calendar k = Calendar.getInstance();
            k.setTimeInMillis(now);
            k.set(Calendar.HOUR_OF_DAY, Integer.parseInt(m.group(1)));
            k.set(Calendar.MINUTE, Integer.parseInt(m.group(2)));
            k.set(Calendar.SECOND, 0);
            k.set(Calendar.MILLISECOND, 0);
            if (k.getTimeInMillis() < now - 5 * MIN) k.add(Calendar.DAY_OF_YEAR, 1);
            long t = k.getTimeInMillis();
            return t - now <= FAR ? t : 0;
        }
        m = IN.matcher(s);
        while (m.find()) {
            if (s.substring(0, m.start()).toLowerCase(Locale.ROOT).matches("(?s).*(versp\u00e4tung|delayed|late|vor)[^.,;]{0,12}$")) continue;
            return now + Integer.parseInt(m.group(1)) * MIN;
        }
        return 0;
    }

    /** when progress p (0..1) that was at p0 a while of ms ago is through, or 0 while that can't be told */
    static long pace(float p0, float p, long ms, long now) { return ms < MIN || p <= p0 + 0.01f || p >= 1 ? 0 : now + Math.round((1 - p) / (p - p0) * ms); }

    /** the countdown's end, else what it says, else its pace; 0 for none within twelve hours */
    static long arrives(long until, String text, float p0, float p, long ms, long now) {
        long t = until > now ? until : says(text, now); if (t == 0 && p >= 0) { t = pace(p0, p, ms, now); if (t > 0 && t - now < BRIEF) t = 0; } return t > now - MIN && t - now <= FAR ? t : 0;
    }

    /** what is on its way now, as rows of the day */
    static synchronized ArrayList<HomeData.Item> items(final Context c, final MetroStart ms) {
        ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>(); long now = System.currentTimeMillis(); java.util.HashSet<String> there = new java.util.HashSet<String>();
        for (int i = 0; i < Link.nKey.length; i++) {
            int prog = i < Link.nProg.length ? Link.nProg[i] : -1;
            long until = i < Link.nUntil.length ? Link.nUntil[i] : 0;
            String brief = i < Link.nBrief.length ? Link.nBrief[i] : "", pkg = Moments.str(Link.nPkg, i);
            if (prog == -1 && until <= now && brief.isEmpty() || Link.isPlayerCard(i) || pkg.startsWith("com.tokyonight.") || i == Situ.nav() || i < Link.nConv.length && Link.nConv[i]) continue;
            final String key = Link.nKey[i], title = Moments.str(Link.nTitle, i), text = Moments.str(Link.nText, i), sub = i < Link.nSub.length ? Link.nSub[i] : "";
            String all = brief + "\n" + title + "\n" + text + "\n" + sub;
            float p = prog < 0 ? -1 : prog / 1000f;
            there.add(key);
            Seen s = seen.get(key); if (s == null || p >= 0 && p < s.from) { seen.put(key, s = new Seen()); s.first = now; s.from = p; }
            // "in 12 min" counts from when it was said
            if (!all.equals(s.text) || until > now || p >= 0 && s.at == 0) {
                long at = arrives(until, all, s.from, p, now - s.first, now);
                if (at > 0 || !all.equals(s.text)) s.at = at;
                s.text = all;
            }
            if (s.at == 0 || s.at < now - 2 * MIN) continue;
            HomeData.Item e = new HomeData.Item();
            e.kind = HomeData.LIVE;
            e.at = s.at;
            e.note0 = key;
            e.title = title.isEmpty() ? Moments.str(Link.nApp, i) : title;
            e.sub = text;
            e.col = MetroIcons.app(c, pkg);
            e.open = new Runnable() { public void run() { int j = Options.index(key); if (j >= 0 && ms != null) ms.openNote(j); } }; L.add(e);
        }
        seen.keySet().retainAll(there); return L;
    }
}
