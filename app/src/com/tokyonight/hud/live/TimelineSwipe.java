package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Context-smart swipe-right quick actions for HomeTimeline cards (kept out of the outer 32 dp edge zone so it never
 * conflicts with Android's system Back gesture):
 *   TASK / PLAN   defer +1 hour (or tomorrow 09:00 on a deeper pull past 76 dp)
 *   EVENT         JOIN if a meeting URL is present, GO (directions) if a place is set, else SNOOZE 1H
 *   CHAT / CALL   SNOOZE 1H
 *   other cards   SNOOZE 1H
 */
final class TimelineSwipe {
    private TimelineSwipe() { }

    static final Pattern URL = Pattern.compile("https?://[^\\s)]+", Pattern.CASE_INSENSITIVE);

    static String label(HomeData.Item it, boolean deep) {
        if (it == null || HomeData.slim(it.kind) || it.kind == HomeData.FOUND || it.kind == HomeData.GUESS || it.kind == HomeData.LATER || it.kind == HomeData.SCRIPT) return null;
        if (it.kind == HomeData.COOK) return "+5 MIN";
        if (it.kind == HomeData.TASK || it.kind == HomeData.PLAN) return deep ? "TOMORROW" : "DEFER +1H";
        if (it.kind == HomeData.EVENT) {
            if (meetingUrl(it) != null) return "JOIN";
            if (it.loc != null && !it.loc.trim().isEmpty()) return "GO";
            return "SNOOZE 1H";
        }
        return "SNOOZE 1H";
    }

    static String meetingUrl(HomeData.Item it) {
        if (it == null) return null;
        String[] src = {it.loc, it.sub, it.title};
        for (String s : src) {
            if (s == null || s.isEmpty()) continue;
            Matcher m = URL.matcher(s);
            if (m.find()) return m.group();
        }
        return null;
    }

    /** what a swipe does here because you usually do: {word, Runnable}, or null for the usual. A deeper pull is the usual one again */
    static Object[] own(MetroStart ms, HomeTimeline tl, HomeData.Item it) {
        if (label(it, false) == null || it.own != null || it.note0 != null) return null;
        Options.Opts o = Options.item(ms, tl, it); int i = Wont.swipe(o.word, Wont.counts(ms.l, "o" + it.kind, o.word));
        return i < 0 ? null : new Object[]{o.word.get(i), took("o" + it.kind + ":" + Wont.plain(o.word.get(i)), o.word.get(i), o.does.get(i))};
    }

    private static Runnable took(final String id, final String word, final Runnable does) { return new Runnable() { public void run() { does.run(); Rue.took(id, "\u201c" + word + "\u201d"); } }; }

    static boolean run(MetroStart ms, HomeView owner, HomeData.Item it, boolean deep) {
        if (it == null || HomeData.slim(it.kind) || it.kind == HomeData.FOUND || it.kind == HomeData.SCRIPT) return false;
        Context c = ms.l;
        if (it.kind == HomeData.COOK) {
            if (Kitchen.extend(c, (int) it.id, 5)) { Metro.toast(c, it.title + " +5 min"); owner.refresh(true); return true; }
            return false;
        }
        if (it.kind == HomeData.TASK || it.kind == HomeData.PLAN) {
            long target = deep ? HomeData.dayAt(1) + 9 * 3600000L : Math.max(System.currentTimeMillis(), it.deadline > 0 ? it.deadline : it.at) + 3600000L;
            if (Tasks.defer(c, it.title, target)) {
                Metro.toast(c, deep ? "Deferred to tomorrow 09:00" : "Deferred to " + Day.hm(target));
                owner.refresh(true);
                return true;
            }
            HomeMenu.snooze(Prefs.of(c), "c:" + it.kind + ":" + it.title, it.sub, 0);
            Metro.toast(c, "Snoozed 1 h");
            owner.refresh(true);
            return true;
        }
        if (it.kind == HomeData.EVENT) {
            String url = meetingUrl(it);
            if (url != null) {
                try { c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; }
                catch (Throwable ignored) { }
            }
            if (it.loc != null && !it.loc.trim().isEmpty()) {
                try {
                    c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(it.loc.trim()))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return true;
                } catch (Throwable ignored) { }
            }
        }
        HomeMenu.snooze(Prefs.of(c), "c:" + it.kind + ":" + it.title, it.sub, 0);
        Metro.toast(c, "Snoozed 1 h");
        owner.refresh(true);
        return true;
    }
}
